package com.mutx163.qingyu.platform

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.mutx163.qingyu.R
import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.infra.ReportActionTrail
import com.mutx163.qingyu.infra.ReportCapture
import com.mutx163.qingyu.pages.diagnostics.DiagnosticsStrings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

internal object ReportMonitor {
    private const val CHANNEL = "local_problem_recording"
    private const val ID = 61029
    private val main = Handler(Looper.getMainLooper())
    private val watcher = Executors.newSingleThreadScheduledExecutor { Thread(it, "report-watchdog") }
    private var timer: ScheduledFuture<*>? = null
    private var receiver: BroadcastReceiver? = null
    @Volatile var foreground = false
    var active by androidx.compose.runtime.mutableStateOf(false)
        private set

    fun install(app: Application) {
        ReportCapture.onScene = { file, event -> ReportSceneMonitor.record(app, file, event) }
        ReportCapture.onStateChange = { state ->
            if (state == "started") {
                startWatchdog()
                ReportSystemMonitor.start(app)
                ReportLogcatReader.start()
            } else {
                timer?.cancel(false)
                ReportSystemMonitor.stop()
                ReportLogcatReader.stop()
            }
            main.post {
                active = AppLogStore.isReportRecordingActive()
                val notifications = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (state == "started" && active) {
                    showMarker(app, notifications, null)
                } else {
                    receiver?.let { app.unregisterReceiver(it) }
                    receiver = null
                    val reason = if (state == "write_failed") DiagnosticsStrings.problemReportWriteFailed.text
                        else DiagnosticsStrings.problemReportStopped.text
                    showStopped(app, notifications, reason)
                }
            }
        }
    }

    private fun startWatchdog() {
        val acknowledged = java.util.concurrent.atomic.AtomicBoolean(true)
        var sent = 0L
        var stalled = false
        timer = watcher.scheduleWithFixedDelay({
            val now = SystemClock.uptimeMillis()
            when {
                !foreground -> sent = 0L
                acknowledged.compareAndSet(true, false) -> {
                    if (stalled) ReportActionTrail.lifecycle("main_recovered")
                    stalled = false
                    sent = now
                    main.post { acknowledged.set(true) }
                }
                sent == 0L -> sent = now
                !stalled && now - sent >= 1500 -> {
                    stalled = true
                    ReportActionTrail.frameStall("main_unresponsive_1500ms")
                }
            }
        }, 0, 300, TimeUnit.MILLISECONDS)
    }

    private fun baseNotification(app: Application, notifications: NotificationManager, title: String, body: String): Notification.Builder {
        val mark = DiagnosticsStrings.problemReportMark.text
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, mark, NotificationManager.IMPORTANCE_LOW))
        val launch = app.packageManager.getLaunchIntentForPackage(app.packageName)
        val contentIntent = launch?.let {
            PendingIntent.getActivity(app, ID + 1, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        return Notification.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification).setContentTitle(title)
            .setContentText(body)
            .setVisibility(Notification.VISIBILITY_SECRET).setOngoing(true)
            .setTimeoutAfter(AppLogStore.REPORT_RECORDING_MAX_MILLIS)
            .apply { contentIntent?.let(::setContentIntent) }
    }

    private fun showStopped(app: Application, notifications: NotificationManager, reason: String) {
        if (!notifications.areNotificationsEnabled()) return
        try {
            notifications.notify(ID, baseNotification(app, notifications, DiagnosticsStrings.problemReportStop.text, reason)
                .setOngoing(false).build())
        } catch (_: SecurityException) {
            ReportActionTrail.dataGap("marker_notification_update_denied")
        }
    }

    private fun showMarker(app: Application, notifications: NotificationManager, markedAt: String?) {
        if (!notifications.areNotificationsEnabled()) {
            if (markedAt == null) ReportActionTrail.dataGap("marker_notifications_disabled")
            return
        }
        val mark = DiagnosticsStrings.problemReportMark.text
        val body = if (markedAt == null) DiagnosticsStrings.problemReportMarkHint.text
            else "${DiagnosticsStrings.problemReportMarked.text} $markedAt"
        val action = "${app.packageName}.MARK_PROBLEM"
        val listener = if (markedAt == null) {
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (ReportActionTrail.markProblem()) {
                        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
                        showMarker(app, notifications, time)
                    }
                }
            }.also { registered ->
                try {
                    app.registerReceiver(registered, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
                    receiver = registered
                } catch (_: SecurityException) {
                    ReportActionTrail.dataGap("marker_permission_denied")
                }
            }
        } else {
            receiver
        }
        val markIntent = PendingIntent.getBroadcast(
            app, ID, Intent(action).setPackage(app.packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        try {
            val builder = baseNotification(app, notifications, mark, body)
                .addAction(0, mark, markIntent)
            notifications.notify(ID, builder.build())
        } catch (_: SecurityException) {
            ReportActionTrail.dataGap("marker_permission_denied")
        }
    }
}
