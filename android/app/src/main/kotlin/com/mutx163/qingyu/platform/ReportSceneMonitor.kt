package com.mutx163.qingyu.platform

import android.app.ActivityManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import com.mutx163.qingyu.BuildConfig
import com.mutx163.qingyu.HomeWidgetStorage
import com.mutx163.qingyu.LiveUpdateScheduler
import com.mutx163.qingyu.WidgetSystemActions
import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.infra.ReportActionTrail
import com.mutx163.qingyu.infra.ReportCapture
import com.mutx163.qingyu.pages.NavigationBackPrefs
import com.mutx163.qingyu.pages.ShellWiring
import com.mutx163.qingyu.pages.diagnostics.ReportFrameStats
import com.mutx163.qingyu.pages.diagnostics.ReportRecording
import com.mutx163.qingyu.pages.diagnostics.ReportSceneWriter
import com.mutx163.qingyu.pages.diagnostics.ReportScenes
import com.mutx163.qingyu.pages.diagnostics.reportDisplaySettings
import com.mutx163.qingyu.pages.live.LiveDisplayCodec
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

internal object ReportSceneMonitor {
    private val io = Executors.newSingleThreadExecutor { Thread(it, "report-environment") }
    @Volatile private var source: ShellWiring? = null
    private var current: File? = null
    private var writer: ReportSceneWriter? = null
    var frames by mutableStateOf<ReportFrameStats?>(null)
        private set

    @Composable
    fun Bind(wiring: ShellWiring) {
        DisposableEffect(wiring) {
            source = wiring
            onDispose { if (source === wiring) source = null }
        }
        if (!ReportMonitor.active) return
        DisposableEffect(wiring) {
            val holidayChanged = { ReportCapture.captureScene("calendar") }
            wiring.holiday.addListener(holidayChanged)
            val subscription = wiring.timetable.observe { snapshot ->
                val token = ReportCapture.screenshotToken() ?: return@observe
                enqueue(token.recording, "change", wiring, snapshot)
            }
            onDispose {
                wiring.holiday.removeListener(holidayChanged)
                subscription.close()
            }
        }
        LaunchedEffect(wiring.settingsRevision, wiring.homeSelectedWeek, wiring.homeSelectedDayOfWeek,
            wiring.homeViewMode, LocalConfiguration.current) {
            ReportCapture.captureScene("change")
        }
    }

    private lateinit var application: Application

    fun record(app: Application, file: File, event: String) {
        application = app
        if (event == "start") {
            frames = ReportFrameStats(ReportSystemMonitor.resolveRefreshRateHz(app).toDouble())
        }
        if (event == "navigation") frames?.markNavigation()
        val wiring = source
        enqueue(file, event, wiring, wiring?.takeUnless { event == "discard_pending" }?.timetable?.snapshot)
        if (event == "stop" || event == "discard_pending") frames = null
    }

    private fun enqueue(file: File, event: String, wiring: ShellWiring?, snapshot: TimetableSnapshot?) {
        val now = System.currentTimeMillis()
        val page = ReportActionTrail.visiblePage()
        val week = wiring?.homeSelectedWeek
        val day = wiring?.homeSelectedDayOfWeek
        val view = wiring?.homeViewMode?.name
        val recordingFrames = frames
        // 必须在入队时取值，快速连续选择时后台读偏好只会看到最后一次。
        val mode = wiring?.backAnimationMode
        val direction = wiring?.backExitDirection
        val predictive = wiring?.enablePredictiveBack
        val swipe = wiring?.enableSwipeBack
        io.execute {
            if (event == "start") {
                current = file
                writer = ReportSceneWriter(file, now, recordingFrames)
            }
            if (current != file) return@execute
            val session = writer ?: return@execute
            try {
                if (event == "discard_pending" || !AppLogStore.hasRecordingConsent()) return@execute
                val raw = wiring?.loadRawSettingsJson().orEmpty()
                val model = wiring?.settingsModel?.load()
                val display = model?.let(::reportDisplaySettings).orEmpty()
                val navigation = NavigationBackPrefs(application)
                val live = with(LiveDisplayCodec) {
                    reminderTimingPatch(readReminderTiming(raw)) + beforeClassPatch(readBeforeClass(raw)) +
                        duringEndPatch(readDuringEnd(raw))
                }.filterValues { it is Boolean || it is Number }
                val settings = display + live + mapOf(
                    "homeViewMode" to view,
                    "hideWeekends" to model?.timetableHideWeekends,
                    "liveLocalLogEnabled" to model?.liveEnableLocalDiagnostics,
                    "semesterWeekCount" to snapshot?.settings?.semesterWeekCount,
                    "hasSemesterStartDate" to (snapshot?.settings?.semesterStartDate != null),
                    "sectionCount" to snapshot?.settings?.sections?.size,
                    "classReminderCount" to snapshot?.settings?.classReminders?.size,
                    "buildType" to BuildConfig.BUILD_TYPE,
                    "homeBandGlassMaterial" to model?.homeBandGlassMaterial,
                    "usesWallpaper" to !model?.homePageWallpaperPath.isNullOrEmpty(),
                    "usesBackgroundImage" to !model?.homePageBackgroundImagePath.isNullOrEmpty(),
                    "backAnimationMode" to (mode ?: navigation.backAnimationMode).name.lowercase(),
                    "backExitDirection" to (direction ?: navigation.backExitDirection).name.lowercase(),
                    "enablePredictiveBack" to (predictive ?: navigation.enablePredictiveBack),
                    "enableSwipeBack" to (swipe ?: navigation.enableSwipeBack),
                    "runtimeShaderSupported" to top.yukonga.miuix.kmp.material.isRuntimeShaderSupported(),
                )
                session.capture(event, now, page, Build.MODEL, settings, system(application), snapshot,
                    display + live, week, day, wiring?.holiday?.mergedData())
            } catch (failure: IOException) {
                Log.w("ReportScene", "Snapshot write failed")
            } catch (failure: RuntimeException) {
                // A platform service or corrupt preference must not interrupt the log recorder.
                try {
                    session.gap(now, failure.javaClass.simpleName)
                } catch (_: IOException) {
                    Log.w("ReportScene", "Snapshot unavailable")
                }
            } finally {
                if (event == "stop" || event == "discard_pending") {
                    writer = null
                    current = null
                }
            }
        }
    }

    fun read(file: File): ReportRecording {
        // Both stop buttons and the history sheet run this on Dispatchers.IO, outside the log lock.
        io.submit {}.get()
        val recording = ReportRecording.completed(file.readText()) ?: throw IOException("Invalid recording")
        return recording.copy(scenes = ReportScenes.read(file))
    }

    private fun system(app: Application): Map<String, Any?> {
        val config = app.resources.configuration
        val metrics = app.resources.displayMetrics
        val notifications = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val activity = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val power = app.getSystemService(Context.POWER_SERVICE) as PowerManager
        val runtime = Runtime.getRuntime()
        val refresh = HomeWidgetStorage.getRefreshTimesJson(app)?.let { MiniJson.tryParse(it) as? List<*> }
            ?.filterIsInstance<Number>()?.map { it.toLong() }.orEmpty()
        val widgets = HomeWidgetStorage.collectWidgetIds(app)
        return ReportSystemMonitor.snapshot(app) + LiveUpdateScheduler.reportState(app) + mapOf(
            "version" to BuildConfig.VERSION_NAME,
            "manufacturer" to Build.MANUFACTURER,
            "androidRelease" to Build.VERSION.RELEASE,
            "elapsedRealtime" to SystemClock.elapsedRealtime(),
            "screenPx" to "${metrics.widthPixels}x${metrics.heightPixels}",
            "windowDp" to "${config.screenWidthDp}x${config.screenHeightDp}",
            "orientation" to config.orientation,
            "fontScale" to config.fontScale,
            "nightMode" to (config.uiMode and Configuration.UI_MODE_NIGHT_MASK),
            "notifications" to notifications.areNotificationsEnabled(),
            "blockedChannels" to notifications.notificationChannels.count { it.importance == NotificationManager.IMPORTANCE_NONE },
            "exactAlarms" to WidgetSystemActions.canScheduleExactAlarms(app),
            "deviceIdle" to power.isDeviceIdleMode,
            "backgroundRestricted" to if (Build.VERSION.SDK_INT >= 28) activity.isBackgroundRestricted else null,
            "foreground" to ReportMonitor.foreground,
            "heapUsedBytes" to runtime.totalMemory() - runtime.freeMemory(),
            "heapMaxBytes" to runtime.maxMemory(),
            "widgetInstances" to widgets.entries.associate { it.key.simpleName to it.value.size },
            "widgetSnapshotPresent" to !HomeWidgetStorage.getSnapshotJson(app).isNullOrEmpty(),
            "widgetOverrides" to widgets.values.sumOf { ids ->
                ids.count { !HomeWidgetStorage.getWidgetSnapshotJson(app, it).isNullOrEmpty() }
            },
            "widgetRefreshCount" to refresh.size,
            "widgetRefreshPending" to refresh.count { it > System.currentTimeMillis() },
        )
    }
}
