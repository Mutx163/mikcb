package com.mutx163.qingyu

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

/**
 * Schedules a periodic weekly-report notification (default Sunday evening).
 *
 * Flutter owns the report content and pushes {enabled, fireAtMillis, title,
 * body} whenever the toggle or the timetable changes. Native persists the
 * next fire time so boot / time-zone changes can re-arm the alarm; after a
 * successful post the fire point automatically rolls forward one week.
 */
object WeeklyReportScheduler {
    private const val TAG = "WeeklyReport"
    private const val PREFS_NAME = "weekly_report_prefs"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_FIRE_AT = "fire_at_millis"
    private const val KEY_TITLE = "title"
    private const val KEY_BODY = "body"
    const val CHANNEL_ID = "weekly_report_channel"
    const val ACTION_FIRE = "com.mutx163.qingyu.ACTION_WEEKLY_REPORT_FIRE"
    private const val REQUEST_CODE = 0x5701
    private const val WEEK_MILLIS = 7L * 24L * 60L * 60L * 1000L

    /**
     * 这条通知系统是否真的可能投递。三个条件缺一，`notify()` 就会被静默丢弃：
     * POST_NOTIFICATIONS 未授予、用户在系统设置里关掉本应用通知、
     * 或把「周报」这个渠道调成"不显示/静默"。
     *
     * 原先只看第一项（同仓的 `ExamReminderScheduler.kt:33-49` 与
     * `LiveUpdateService.kt:184-200` 都是三处都查，只有这里没跟上）。
     * Android 13+ 上用户关掉通知或渠道时权限依旧是 granted，于是
     * `notify()` 什么也不做而 `postNotification` 照样返回 true，
     * 调用方 :163-170 按"投递成功"把 `KEY_FIRE_AT` 往后推一整周并重排闹钟 ——
     * 这一周的周报就永久消失，用户重新打开通知也要等下周才收到。
     */
    internal fun weeklyReportCanPostNotification(
        permissionGranted: Boolean,
        appNotificationsEnabled: Boolean,
        channelImportance: Int,
    ): Boolean = permissionGranted &&
        appNotificationsEnabled &&
        channelImportance > NotificationManager.IMPORTANCE_NONE

    private data class ScheduledReport(
        val enabled: Boolean,
        val fireAtMillis: Long,
        val title: String,
        val body: String,
    )

    private fun readPrefs(context: Context): ScheduledReport {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return ScheduledReport(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            fireAtMillis = prefs.getLong(KEY_FIRE_AT, 0L),
            title = prefs.getString(KEY_TITLE, "").orEmpty(),
            body = prefs.getString(KEY_BODY, "").orEmpty(),
        )
    }

    /**
     * 周报开关当前是否开启——**供界面读取初始状态**（2026-10-28 补）。
     *
     * ## 为什么必须由本对象提供，而不是让界面自己读 prefs
     *
     * `PREFS_NAME` / `KEY_ENABLED` 都是 `private`。界面若为了省一个访问器而**复制键名**去读，
     * 两边就形成了一份**无守卫的隐式契约**：哪天这里改了键名或改了默认值，
     * 界面会**静默读成 `false`**——用户明明开着周报，设置页却显示「关」，
     * 而编译、单测、日志**全都正常**。这类漂移只有真机能发现。
     *
     * 所以：**读同一个对象**，不要复制键名。
     */
    fun isEnabled(context: Context): Boolean = readPrefs(context).enabled

    fun scheduleStatus(context: Context): Map<String, Any?> {
        val report = readPrefs(context)
        val deliverable = canDeliver(context)
        return mapOf("enabled" to report.enabled, "canDeliver" to deliverable,
            "persistedFireAtMillis" to report.fireAtMillis.takeIf { report.enabled && it > 0 },
            "alarmRegistrationVerified" to false,
            "unavailableReason" to when { !report.enabled -> "disabled"; !deliverable -> "notifications_unavailable"; report.fireAtMillis <= 0 -> "not_scheduled"; else -> null })
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) {
            return
        }
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_weekly_report_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notification_channel_weekly_report_desc)
        }
        manager.createNotificationChannel(channel)
    }

    fun scheduleNext(
        context: Context,
        enabled: Boolean,
        fireAtMillis: Long,
        title: String,
        body: String,
    ) {
        ensureChannel(context)
        val appContext = context.applicationContext
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .putLong(KEY_FIRE_AT, fireAtMillis)
            .putString(KEY_TITLE, title)
            .putString(KEY_BODY, body)
            .apply()
        if (enabled && fireAtMillis > 0L) {
            scheduleAlarm(appContext, fireAtMillis)
            Log.d(TAG, "scheduled next report at $fireAtMillis")
        } else {
            cancelAlarm(appContext)
            Log.d(TAG, "weekly report disabled")
        }
    }

    fun cancel(context: Context) {
        val appContext = context.applicationContext
        cancelAlarm(appContext)
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, false)
            .remove(KEY_FIRE_AT)
            .remove(KEY_TITLE)
            .remove(KEY_BODY)
            .apply()
    }

    /** Boot / time change: re-arm the persisted fire point, rolling past dates forward. */
    fun handleBootReschedule(context: Context) {
        ensureChannel(context)
        val appContext = context.applicationContext
        val report = readPrefs(appContext)
        if (!report.enabled || report.fireAtMillis <= 0L) {
            return
        }
        var fireAt = report.fireAtMillis
        val nowMillis = System.currentTimeMillis()
        // Missed while the app was closed: roll forward to the next occurrence.
        if (fireAt <= nowMillis) {
            val skipped = (nowMillis - fireAt) / WEEK_MILLIS + 1
            fireAt += skipped * WEEK_MILLIS
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putLong(KEY_FIRE_AT, fireAt)
                .apply()
        }
        scheduleAlarm(appContext, fireAt)
        Log.d(TAG, "boot reschedule fireAt=$fireAt")
    }

    /**
     * 用户在系统对话框里刚授予通知权限时的补投重排：按**存量 fireAt 原值**重排闹钟。
     *
     * 为什么不能直接调 [handleBootReschedule]：它一进来就把 `fireAt <= now` 的待投
     * 时间点直接 `+N 周` 顺延（:135-143），而 `handleFire` 投不出去时是**故意不推进**
     * `KEY_FIRE_AT` 的（:158-162 保留条目等重试）—— 也就是说用户刚点"允许"，
     * 这一次该补的周报会被顺延到下周，等于授权白给。
     *
     * 重排后 AlarmManager 对已过期的触发点会立刻回调 `handleFire`，
     * "还能不能补投"（24h 窗口）与"过期就顺延"仍由 `handleFire` 自己判（:138-144），
     * 这里不把窗口边界抄成第二份。
     */
    fun handlePermissionGranted(context: Context) {
        ensureChannel(context)
        val appContext = context.applicationContext
        val report = readPrefs(appContext)
        val fireAt = pendingFireMillisForGrant(
            enabled = report.enabled,
            fireAtMillis = report.fireAtMillis,
        ) ?: return
        scheduleAlarm(appContext, fireAt)
        Log.d(TAG, "permission granted; re-arm pending fireAt=$fireAt")
    }

    /** 补投重排的决策：只对"开着且确实排过一次"的周报重排，且**不顺延**。 */
    internal fun pendingFireMillisForGrant(
        enabled: Boolean,
        fireAtMillis: Long,
    ): Long? {
        if (!enabled || fireAtMillis <= 0L) return null
        return fireAtMillis
    }

    fun handleFire(context: Context, intent: Intent) {
        ensureChannel(context)
        val appContext = context.applicationContext
        // Never trust Intent extras alone: exported receiver must verify state.
        val report = readPrefs(appContext)
        if (!report.enabled) {
            Log.w(TAG, "drop fire: weekly report disabled")
            return
        }
        val nowMillis = System.currentTimeMillis()
        val fireWindowStart = report.fireAtMillis - 30L * 60L * 1000L
        val fireWindowEnd = report.fireAtMillis + 24L * 60L * 60L * 1000L
        if (nowMillis < fireWindowStart || nowMillis > fireWindowEnd) {
            Log.w(TAG, "drop fire: outside window fireAt=${report.fireAtMillis} now=$nowMillis")
            handleBootReschedule(appContext)
            return
        }

        val title = report.title.takeIf { it.isNotBlank() }
            ?: appContext.getString(R.string.notification_weekly_report_default_title)
        val body = report.body.ifBlank {
            appContext.getString(R.string.notification_weekly_report_default_body)
        }
        val posted = postNotification(
            context = appContext,
            notificationId = REQUEST_CODE,
            title = title,
            body = body,
        )
        if (!posted) {
            // POST_NOTIFICATIONS denied: keep the entry; next schedule pass retries.
            Log.w(TAG, "keep report after notify failure")
            return
        }

        // Success: roll forward one week so the report repeats.
        val nextFireAt = report.fireAtMillis + WEEK_MILLIS
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_FIRE_AT, nextFireAt)
            .apply()
        scheduleAlarm(appContext, nextFireAt)
        Log.d(TAG, "posted weekly report; next=$nextFireAt")
    }

    private fun scheduleAlarm(context: Context, fireAtMillis: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = buildPendingIntent(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    fireAtMillis,
                    pendingIntent,
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    fireAtMillis,
                    pendingIntent,
                )
            }
        } else {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                fireAtMillis,
                pendingIntent,
            )
        }
    }

    private fun cancelAlarm(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(buildPendingIntent(context))
    }

    private fun buildPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, WeeklyReportReceiver::class.java).apply {
            action = ACTION_FIRE
            component = android.content.ComponentName(context, WeeklyReportReceiver::class.java)
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * 此刻系统**真的**能不能投递周报通知——供开关在「打开」前先查（2026-11-05）。
     *
     * 判据只有一份：[weeklyReportCanPostNotification]（权限 / 应用通知开关 / 渠道重要度），
     * 本函数与 [postNotification] 都走它，不许在壳里再抄第三份。
     *
     * 先 [ensureChannel]：渠道还没建时 `getNotificationChannel` 返回 null，会被误判成
     * 「渠道被静默」——那会让第一次开周报的用户被错误地叫去开权限。
     */
    fun canDeliver(context: Context): Boolean {
        ensureChannel(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return notificationDeliverability(context, manager).canPost
    }

    /** 三个投递前提的读数（[canPost] 就是唯一判据的结论）。 */
    private data class Deliverability(
        val permissionGranted: Boolean,
        val appNotificationsEnabled: Boolean,
        val channelImportance: Int,
    ) {
        val canPost: Boolean
            get() = weeklyReportCanPostNotification(
                permissionGranted = permissionGranted,
                appNotificationsEnabled = appNotificationsEnabled,
                channelImportance = channelImportance,
            )
    }

    private fun notificationDeliverability(
        context: Context,
        manager: NotificationManager,
    ): Deliverability {
        val permissionGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.checkSelfPermission(
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val channelImportance = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.getNotificationChannel(CHANNEL_ID)?.importance
                ?: NotificationManager.IMPORTANCE_NONE
        } else {
            NotificationManager.IMPORTANCE_DEFAULT
        }
        return Deliverability(
            permissionGranted = permissionGranted,
            appNotificationsEnabled = manager.areNotificationsEnabled(),
            channelImportance = channelImportance,
        )
    }

    private fun postNotification(
        context: Context,
        notificationId: Int,
        title: String,
        body: String,
    ): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        val deliverability = notificationDeliverability(context, manager)
        if (!deliverability.canPost) {
            Log.w(
                TAG,
                "skip notify: not deliverable " +
                    "granted=${deliverability.permissionGranted} " +
                    "appEnabled=${deliverability.appNotificationsEnabled} " +
                    "importance=${deliverability.channelImportance}",
            )
            return false
        }

        val contentIntent = PendingIntent.getActivity(
            context,
            notificationId,
            NotificationLaunchTarget.intent(context).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = Notification.Builder(context, CHANNEL_ID)
        val notification = builder
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()

        return try {
            manager.notify(notificationId, notification)
            true
        } catch (e: Exception) {
            Log.w(TAG, "notify failed: ${e.message}")
            false
        }
    }

}

// Manifest declares ".WeeklyReportReceiver": keep this a top-level class in this
// package. A nested class compiles to "WeeklyReportScheduler$WeeklyReportReceiver"
// and broadcast delivery crashes with ClassNotFoundException.
class WeeklyReportReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            WeeklyReportScheduler.ACTION_FIRE ->
                WeeklyReportScheduler.handleFire(context, intent)
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            -> WeeklyReportScheduler.handleBootReschedule(context)
        }
    }
}
