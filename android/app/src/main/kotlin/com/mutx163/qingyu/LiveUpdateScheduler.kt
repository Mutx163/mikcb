package com.mutx163.qingyu

import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.calendar.HolidayPreferences
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import com.mutx163.qingyu.pages.live.LiveNativeSnapshotBuilder
import com.mutx163.qingyu.pages.live.LiveSnapshotBuilder
import com.mutx163.qingyu.widgetdata.LiveTestingFixtureData
import com.mutx163.qingyu.infra.AppLogStore
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import org.json.JSONObject
import java.util.Calendar

/** FGS 后台启动被拒后的重试参数：指数退避（60s→120s→240s→…），封顶 15 分钟；
 *  超过次数上限后放弃本次 FGS 拉起、降级为普通通知，链条交由下一课节闹钟自愈。 */
private const val FGS_RETRY_BASE_DELAY_MILLIS = 60_000L
private const val FGS_RETRY_MAX_DELAY_MILLIS = 15 * 60_000L
const val FGS_RETRY_MAX_ATTEMPTS = 3

/// 第 [attempt] 次重试（从 1 计）前的退避时长；纯函数，单测与调度共用。
fun liveSchedulerFgsRetryDelayMillis(attempt: Int): Long =
    (FGS_RETRY_BASE_DELAY_MILLIS shl (attempt - 1).coerceAtMost(4))
        .coerceAtMost(FGS_RETRY_MAX_DELAY_MILLIS)

/// [LiveUpdateScheduler.rescheduleDetailed] 的结果：调用方据其决定超级岛的生死。
enum class LiveUpdateRescheduleOutcome {
    /// 本次已成功拉起/刷新前台服务。
    STARTED,

    /// 拉起被拒，退避重试闹钟已排（岛必须保持，等重试送达新负载）。
    RETRY_PENDING,

    /// 当前无活跃课节，已排下一次课节闹钟（岛应停止）。
    SCHEDULED,

    /// 无快照/假期/无后续课节（岛应停止）。
    IDLE,

    /// 测试会话接管调度（岛保持现状）。
    SUSPENDED,
}

object LiveUpdateScheduler {
    private const val TAG = "LiveUpdateScheduler"
    private const val PREFS_NAME = "live_update_scheduler"
    private const val KEY_SNAPSHOT_JSON = "snapshot_json"
    private const val KEY_SNAPSHOT_VERSION = "snapshot_version"
    private const val KEY_SUSPEND_UNTIL_MILLIS = "suspend_until_millis"

    private const val KEY_FGS_RETRY_COUNT = "fgs_retry_count"
    private const val KEY_FGS_LAST_ATTEMPT_MILLIS = "fgs_last_attempt_millis"

    const val ACTION_TRIGGER = "com.mutx163.qingyu.ACTION_TRIGGER_LIVE_UPDATE"

    // 自检只替换用于显示的快照，正式闹钟始终从磁盘上的真实课程读取动作。
    private data class SelfCheck(val snapshot: NativeScheduleSnapshot, val untilMillis: Long)

    @Volatile
    private var selfCheck: SelfCheck? = null

    // 自检切换阶段和退出时都可能重排，不能借此补做测试开始前已错过的动作。
    @Volatile
    private var testStartedAtMillis = Long.MIN_VALUE

    private fun activeSelfCheck(now: Long): SelfCheck? = selfCheck?.takeIf { now < it.untilMillis }

    val selfCheckActive: Boolean get() = activeSelfCheck(System.currentTimeMillis()) != null

    internal fun reportState(context: Context): Map<String, Any> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return mapOf(
            "liveSelfCheck" to selfCheckActive,
            "liveSuspended" to (suspendedUntilMillis(context) > System.currentTimeMillis()),
            "liveSnapshotPresent" to prefs.contains(KEY_SNAPSHOT_JSON),
            "liveSnapshotCurrentVersion" to (prefs.getString(KEY_SNAPSHOT_VERSION, null) == resolveAppVersionToken(context)),
            "liveServiceRetries" to prefs.getInt(KEY_FGS_RETRY_COUNT, 0),
        )
    }

    fun startSelfCheck(context: Context, snapshotJson: String, untilMillis: Long, repository: TimetableRepository) {
        suspendScheduleTriggers(context, 0)
        testStartedAtMillis = System.currentTimeMillis()
        selfCheck = SelfCheck(parseLiveSnapshot(JSONObject(snapshotJson)), untilMillis)
        syncTimetable(context, repository)
    }

    // 课表刷新与设置写回串行，避免旧课程在读改写之间覆盖刚同步的课表。
    @Synchronized
    fun syncTimetable(context: Context, repository: TimetableRepository) {
        val snapshot = repository.snapshot
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = LiveNativeSnapshotBuilder.buildJson(
            courses = snapshot.scheduledCourses,
            settingsJson = repository.settingsJson(),
            currentWeek = snapshot.currentWeek,
            semesterStartMillis = LiveNativeSnapshotBuilder.semesterStartMillis(snapshot),
            existingSnapshotJson = prefs.getString(KEY_SNAPSHOT_JSON, null),
            holidays = LiveNativeSnapshotBuilder.readHolidays(HolidayPreferences(PrefsKeyValueStore(context))) { year ->
                context.assets.open("holidays/$year.json").bufferedReader().use { it.readText() }
            },
        )
        syncSnapshot(context, json)
    }

    @Synchronized
    fun syncSettings(context: Context, settings: Map<String, Any?>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val merged = LiveSnapshotBuilder.withSettings(prefs.getString(KEY_SNAPSHOT_JSON, null), settings) ?: return
        syncSnapshot(context, merged)
    }

    private fun syncSnapshot(context: Context, snapshotJson: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SNAPSHOT_JSON, snapshotJson)
            .putString(KEY_SNAPSHOT_VERSION, resolveAppVersionToken(context))
            .apply()
        // Diagnostic: log key settings from the synced snapshot
        try {
            val settingsJson = JSONObject(snapshotJson).optJSONObject("settings")
            if (settingsJson != null) {
                UmengDiagnosticReporter.record(
                    context = context.applicationContext,
                    category = "live_update_snapshot_settings",
                    message = DiagnosticLogMessages.LIVE_UPDATE_SNAPSHOT_SETTINGS,
                    extras = mapOf(
                        "liveEnableDuringClass" to settingsJson.optBoolean("liveEnableDuringClass", true),
                        "liveEnableBeforeEnd" to settingsJson.optBoolean("liveEnableBeforeEnd", true),
                        "liveEnableBeforeClass" to settingsJson.optBoolean("liveEnableBeforeClass", true),
                        "livePromoteDuringClass" to settingsJson.optBoolean("livePromoteDuringClass", true),
                    )
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "record live snapshot settings diagnostics failed", e)
        }
        UmengDiagnosticReporter.record(
            context = context.applicationContext,
            category = "live_update_snapshot_synced",
            message = DiagnosticLogMessages.LIVE_UPDATE_SNAPSHOT_SYNCED,
            extras = mapOf(
                "snapshotLength" to snapshotJson.length
            )
        )
        // Allow immediate start: syncing inside an already-open before-class
        // window must show the island right away. Otherwise resolveNextTrigger
        // only finds future triggers and the reminder is silently skipped
        // until the next stage boundary.
        // stopStaleSessions=true: a holiday/empty selection snapshot must stop
        // any session still showing courses from before the holiday sync.
        reschedule(
            context,
            allowImmediateStart = true,
            stopStaleSessions = true,
        )
        // WorkManager backup: ensures live update can still trigger
        // when AlarmManager is suppressed (e.g. MIUI + accessibility).
        LiveUpdateRefreshWorker.ensureScheduled(context)
    }

    fun clearSnapshot(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_SNAPSHOT_JSON)
            .remove(KEY_SNAPSHOT_VERSION)
            .apply()
        UmengDiagnosticReporter.record(
            context = context.applicationContext,
            category = "live_update_snapshot_cleared",
            message = DiagnosticLogMessages.LIVE_UPDATE_SNAPSHOT_CLEARED,
        )
        cancelPendingTriggers(context)
        LiveUpdateRefreshWorker.cancel(context)
    }

    /** Cancel AlarmManager triggers without clearing the schedule snapshot. */
    fun cancelPendingTriggers(context: Context) {
        cancelScheduledAlarm(context)
    }

    fun handleAlarm(context: Context) {
        UmengDiagnosticReporter.record(
            context = context.applicationContext,
            category = "live_update_alarm_triggered",
            message = DiagnosticLogMessages.LIVE_UPDATE_ALARM_TRIGGERED,
        )
        val now = System.currentTimeMillis()
        if (suspendedUntilMillis(context) > now || activeSelfCheck(now) != null) {
            BeforeClassQuickActionRestore.restoreIfClassEnded(context, now)
            loadSnapshot(context)?.let { processAutoQuickActions(context, it, now, true, testStartedAtMillis) }
        }
        reschedule(context, allowImmediateStart = true, stopStaleSessions = true)
    }

    /** Pause scheduler-driven session management until [untilMillis] (used by live-update tests). */
    fun suspendScheduleTriggers(context: Context, untilMillis: Long) {
        selfCheck = null
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_SUSPEND_UNTIL_MILLIS, untilMillis)
            .apply()
        cancelScheduledAlarm(context)
        val now = System.currentTimeMillis()
        if (untilMillis > now) {
            testStartedAtMillis = now
            scheduleAlarm(context, untilMillis)
        }
    }

    private fun suspendedUntilMillis(context: Context): Long {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_SUSPEND_UNTIL_MILLIS, 0L)
    }

    /** Whether the persisted schedule snapshot still has a course to show right now. */
    fun hasActiveLiveSelection(context: Context, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val test = activeSelfCheck(nowMillis)
        val snapshot = test?.snapshot ?: loadSnapshot(context) ?: return false
        return snapshot.activeLiveSelection(nowMillis, selfCheck = test != null) != null
    }

    /** Stop the foreground live-update service without clearing the schedule snapshot. */
    fun stopRunningLiveUpdate(context: Context) {
        context.stopService(Intent(context, LiveUpdateService::class.java))
    }

    fun handleBootReschedule(context: Context) {
        BeforeClassQuickActionRestore.restoreOnBoot(context.applicationContext)
        reschedule(context, allowImmediateStart = true, stopStaleSessions = true)
    }

    fun handleTimeReschedule(context: Context) {
        testStartedAtMillis = Long.MIN_VALUE
        reschedule(context, allowImmediateStart = true, stopStaleSessions = true)
    }

    fun onLiveUpdateStopped(context: Context) {
        UmengDiagnosticReporter.record(
            context = context.applicationContext,
            category = "live_update_scheduler_resume",
            message = DiagnosticLogMessages.LIVE_UPDATE_SCHEDULER_RESUME,
        )
        reschedule(context, allowImmediateStart = false)
    }

    fun buildServiceIntentFromMethodPayload(
        context: Context,
        data: Map<String, Any>,
    ): Intent {
        val payload = liveMethodPayload(data)
        return buildServiceIntent(context, payload)
    }

    // 兼容旧布尔语义：仅当本次成功拉起前台服务时为 true。
    fun reschedule(
        context: Context,
        allowImmediateStart: Boolean,
        stopStaleSessions: Boolean = false,
    ): Boolean {
        return rescheduleDetailed(context, allowImmediateStart, stopStaleSessions) ==
            LiveUpdateRescheduleOutcome.STARTED
    }

    // 重排调度并返回结构化结果；岛的生死由结果决定（详见 [LiveUpdateRescheduleOutcome]）。
    fun rescheduleDetailed(
        context: Context,
        allowImmediateStart: Boolean,
        stopStaleSessions: Boolean = false,
    ): LiveUpdateRescheduleOutcome {
        cancelScheduledAlarm(context)
        val recording = AppLogStore.isReportRecordingActive()
        val suspendUntil = suspendedUntilMillis(context)
        if (suspendUntil > System.currentTimeMillis()) {
            // A live-update test session owns the island right now; defer any
            // scheduler-driven start/stop so it cannot overwrite the test.
            scheduleAlarm(context, suspendUntil)
            if (recording) AppLogStore.recordScheduleDecision("suspended")
            return LiveUpdateRescheduleOutcome.SUSPENDED
        }
        val test = activeSelfCheck(System.currentTimeMillis())
        val snapshot = test?.snapshot ?: loadSnapshot(context) ?: run {
            if (recording) AppLogStore.recordScheduleDecision("no_snapshot")
            if (stopStaleSessions) {
                stopRunningLiveUpdate(context)
            }
            resetFgsRetryCountIfNoActiveClass(context)
            return LiveUpdateRescheduleOutcome.IDLE
        }
        val trace = if (recording) ScheduleTrace(snapshot) else null
        if (test == null && stopStaleSessions && snapshot.semesterStartMillis == null) {
            trace?.finish("semester_start_missing")
            stopRunningLiveUpdate(context)
            UmengDiagnosticReporter.record(
                context = context.applicationContext,
                category = "live_update_semester_start_missing",
                message = DiagnosticLogMessages.LIVE_UPDATE_SEMESTER_START_MISSING,
            )
            resetFgsRetryCountIfNoActiveClass(context)
            return LiveUpdateRescheduleOutcome.IDLE
        }
        // 日期列表由当前课、快捷动作和未来候选各自按日期过滤，今天放假也要排节后的闹钟。
        val nowCalendar = Calendar.getInstance()
        if (isLegacyHolidayFlagActive(snapshot, nowCalendar)) {
            trace?.finish("holiday")
            if (stopStaleSessions) {
                stopRunningLiveUpdate(context)
            }
            UmengDiagnosticReporter.record(
                context = context.applicationContext,
                category = "live_update_reschedule_holiday",
                message = DiagnosticLogMessages.LIVE_UPDATE_RESCHEDULE_HOLIDAY,
            )
            resetFgsRetryCountIfNoActiveClass(context)
            return LiveUpdateRescheduleOutcome.IDLE
        }
        val now = System.currentTimeMillis()
        val activeSelection = findActiveSelection(snapshot, now, trace)
        if (activeSelection == null) {
            // 课节已结束/未开始：本课节的退避计数失去意义，复位，避免残留计数
            // 让下一课节继承缩短的重试预算、甚至首次被拒即放弃（2026-09 审计修复）。
            resetFgsRetryCountIfNoActiveClass(context)
        }
        if (allowImmediateStart) {
            if (activeSelection != null) {
                trace?.finish("selected_active", activeSelection)
                UmengDiagnosticReporter.record(
                    context = context.applicationContext,
                    category = "live_update_reschedule_active",
                    message = DiagnosticLogMessages.LIVE_UPDATE_RESCHEDULE_ACTIVE,
                    extras = mapOf(
                        "courseName" to activeSelection.currentCourse.name,
                        "stage" to activeSelection.stage,
                    )
                )
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val attempts = prefs.getInt(KEY_FGS_RETRY_COUNT, 0)
                val lastAttemptAt = prefs.getLong(KEY_FGS_LAST_ATTEMPT_MILLIS, 0L)
                // 退避窗口内不重复尝试：ticker 每秒会重入本函数，若无此闸，
                // 保持岛的同时会演变成每秒一次的 startForegroundService 风暴。
                // 本函数开头已 cancel 旧闹钟，必须把退避重试闹钟补排回来。
                if (attempts > 0 &&
                    now - lastAttemptAt < liveSchedulerFgsRetryDelayMillis(attempts)
                ) {
                    scheduleAlarm(
                        context,
                        lastAttemptAt + liveSchedulerFgsRetryDelayMillis(attempts),
                    )
                    return LiveUpdateRescheduleOutcome.RETRY_PENDING
                }
                val started = startLiveUpdateService(
                    context,
                    selectionToPayload(context, snapshot, activeSelection, testStartedAtMillis),
                )
                if (started) {
                    prefs.edit().putInt(KEY_FGS_RETRY_COUNT, 0).apply()
                    if (test != null) scheduleAlarm(context, test.untilMillis)
                    return LiveUpdateRescheduleOutcome.STARTED
                }
                // FGS start can be blocked in the background（A 类：ContextImpl 拒绝，
                // 服务根本没起来）。旧实现固定 60s 无限重试，且假设"闹钟广播授予临时
                // 豁免"——在 HyperOS 3 (sdkInt>=36) 上实测不成立。改为指数退避 +
                // 次数上限，耗尽后降级为普通通知，本课节提醒不丢。
                val nextAttempt = attempts + 1
                prefs.edit()
                    .putInt(KEY_FGS_RETRY_COUNT, nextAttempt)
                    .putLong(KEY_FGS_LAST_ATTEMPT_MILLIS, now)
                    .apply()
                if (nextAttempt <= FGS_RETRY_MAX_ATTEMPTS) {
                    val backoff = liveSchedulerFgsRetryDelayMillis(nextAttempt)
                    UmengDiagnosticReporter.record(
                        context = context.applicationContext,
                        category = "live_update_fgs_retry_scheduled",
                        message = DiagnosticLogMessages.LIVE_UPDATE_FGS_RETRY_SCHEDULED,
                        extras = mapOf(
                            "courseName" to activeSelection.currentCourse.name,
                            "attempt" to nextAttempt,
                            "backoffMillis" to backoff,
                        )
                    )
                    scheduleAlarm(context, now + backoff)
                    return LiveUpdateRescheduleOutcome.RETRY_PENDING
                }
                // 退避耗尽：放弃本次 FGS，降级普通通知；计数复位，继续走下方
                // 下一课节闹钟调度（返回 SCHEDULED/IDLE，岛由调用方停止）。
                prefs.edit().putInt(KEY_FGS_RETRY_COUNT, 0).apply()
                UmengDiagnosticReporter.record(
                    context = context.applicationContext,
                    category = "live_update_fgs_start_gave_up",
                    message = DiagnosticLogMessages.LIVE_UPDATE_FGS_START_GAVE_UP,
                    extras = mapOf(
                        "courseName" to activeSelection.currentCourse.name,
                        "stage" to activeSelection.stage,
                    )
                )
                postFallbackNotification(context, activeSelection)
            } else if (stopStaleSessions) {
                stopRunningLiveUpdate(context)
                UmengDiagnosticReporter.record(
                    context = context.applicationContext,
                    category = "live_update_stopped_no_active_selection",
                    message = DiagnosticLogMessages.LIVE_UPDATE_STOPPED_NO_ACTIVE_SELECTION,
                )
            }
        }

        // Restore overdue quick actions first so a new apply for the next
        // course extends rather than swallows the pending restore window.
        BeforeClassQuickActionRestore.restoreIfClassEnded(context)
        if (test == null) processAutoQuickActions(context, snapshot, now, true, testStartedAtMillis)

        val nextSelection = findNextSelection(snapshot, now, trace)
        if (nextSelection == null) {
            if (test != null) scheduleAlarm(context, test.untilMillis)
            trace?.finish("no_future_trigger")
            return LiveUpdateRescheduleOutcome.IDLE
        }
        trace?.finish("selected_earliest", nextSelection)
        UmengDiagnosticReporter.record(
            context = context.applicationContext,
            category = "live_update_reschedule_scheduled",
            message = DiagnosticLogMessages.LIVE_UPDATE_RESCHEDULE_SCHEDULED,
            extras = mapOf(
                "courseName" to nextSelection.currentCourse.name,
                "stage" to nextSelection.stage,
                "triggerAtMillis" to nextSelection.triggerAtMillis,
            )
        )
        scheduleAlarm(context, nextSelection.triggerAtMillis)
        return LiveUpdateRescheduleOutcome.SCHEDULED
    }

    /** 课节已不存在时清除残留的 FGS 退避计数：计数是每课节语义，跨课节残留
     *  会让下一课节继承缩短的重试预算、甚至首次被拒即放弃；已为 0 时不写盘。 */
    private fun resetFgsRetryCountIfNoActiveClass(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getInt(KEY_FGS_RETRY_COUNT, 0) != 0) {
            prefs.edit().putInt(KEY_FGS_RETRY_COUNT, 0).apply()
        }
    }

    private fun loadSnapshot(context: Context): NativeScheduleSnapshot? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val snapshotJson = prefs.getString(KEY_SNAPSHOT_JSON, null) ?: return null
        val snapshotVersion = prefs.getString(KEY_SNAPSHOT_VERSION, null)
        val currentVersion = resolveAppVersionToken(context)
        if (snapshotVersion.isNullOrBlank() || (
                !currentVersion.isNullOrBlank() &&
                    snapshotVersion != currentVersion
                )
        ) {
            invalidateSnapshotForVersionChange(
                context = context,
                storedSnapshotVersion = snapshotVersion,
                currentVersion = currentVersion,
            )
            return null
        }
        return try {
            // 旧版曾把自检预设课写到正式快照，升级后不能把它们当成真课。
            val snapshot = parseLiveSnapshot(JSONObject(snapshotJson), TodayWidgetSupport.readActiveProfileRawJson(context))
            snapshot.copy(courses = snapshot.courses.filterNot { LiveTestingFixtureData.isPresetCourseId(it.id) })
        } catch (e: Exception) {
            Log.w(TAG, DiagnosticLogMessages.LOG_PARSE_SNAPSHOT_FAILED, e)
            UmengDiagnosticReporter.report(
                context = context.applicationContext,
                category = "live_update_snapshot_parse_failed",
                message = DiagnosticLogMessages.LIVE_UPDATE_SNAPSHOT_PARSE_FAILED,
                throwable = e,
                dedupeKey = "live_update_snapshot_parse_failed",
            )
            null
        }
    }

    private fun invalidateSnapshotForVersionChange(
        context: Context,
        storedSnapshotVersion: String?,
        currentVersion: String?,
    ) {
        // 版本令牌不匹配只说明"旧版写入"，不代表新版解析器读不懂：先尝试解析旧
        // JSON，通过则保留数据、仅刷新版本令牌——升级后闹钟/Worker 可立即用旧快照
        // 恢复上岛，无需等用户打开 App 重新同步（此前直接清空导致升级后空转）。
        // 解析失败（格式真漂移）才维持原样作废，保留格式漂移安全性。
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val salvaged = if (currentVersion != null) {
            prefs.getString(KEY_SNAPSHOT_JSON, null)?.let { raw ->
                try {
                    parseLiveSnapshot(JSONObject(raw))
                } catch (e: Exception) {
                    Log.w(TAG, DiagnosticLogMessages.LOG_PARSE_SNAPSHOT_FAILED, e)
                    null
                }
            }
        } else {
            // 版本令牌解析失败时无法回写有效令牌，保持旧路径（作废），
            // 避免 loadSnapshot 反复进入失效分支。
            null
        }
        if (salvaged != null) {
            prefs.edit().putString(KEY_SNAPSHOT_VERSION, currentVersion).apply()
            UmengDiagnosticReporter.record(
                context = context.applicationContext,
                category = "live_update_snapshot_salvaged_after_upgrade",
                message = DiagnosticLogMessages.LIVE_UPDATE_SNAPSHOT_SALVAGED,
                extras = mapOf(
                    "storedSnapshotVersion" to (storedSnapshotVersion ?: "missing"),
                    "currentVersion" to (currentVersion ?: "unknown"),
                )
            )
            // 外层 loadSnapshot 正常返回快照，reschedule 继续执行：闹钟与上岛自恢复。
        } else {
            prefs.edit()
                .remove(KEY_SNAPSHOT_JSON)
                .remove(KEY_SNAPSHOT_VERSION)
                .apply()
            cancelScheduledAlarm(context)
            context.stopService(Intent(context, LiveUpdateService::class.java))
            UmengDiagnosticReporter.record(
                context = context.applicationContext,
                category = "live_update_snapshot_invalidated_after_upgrade",
                message = DiagnosticLogMessages.LIVE_UPDATE_SNAPSHOT_INVALIDATED,
                extras = mapOf(
                    "storedSnapshotVersion" to (storedSnapshotVersion ?: "missing"),
                    "currentVersion" to (currentVersion ?: "unknown"),
                )
            )
        }
        // 升级后兜底 Worker 必须在位：UPDATE 策略幂等。
        LiveUpdateRefreshWorker.ensureScheduled(context)
    }

    private fun resolveAppVersionToken(context: Context): String? {
        return try {
            val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                packageInfo.versionCode.toLong()
            }
            "${packageInfo.versionName ?: ""}:$versionCode"
        } catch (e: Exception) {
            Log.w(TAG, DiagnosticLogMessages.LOG_RESOLVE_APP_VERSION_FAILED, e)
            null
        }
    }

    private fun scheduleAlarm(context: Context, requestedAtMillis: Long) {
        val now = System.currentTimeMillis()
        val testEnd = activeSelfCheck(now)?.untilMillis ?: suspendedUntilMillis(context)
        val triggerAtMillis = testEnd.takeIf { it > now }?.let { until ->
            val nextAction = loadSnapshot(context)?.let { processAutoQuickActions(context, it, now, false, testStartedAtMillis) }
            val restoreAt = BeforeClassQuickActionRestore.pendingRestoreAtMillis(context)
            minOf(
                requestedAtMillis, until, nextAction ?: Long.MAX_VALUE,
                restoreAt.takeIf { it > now } ?: Long.MAX_VALUE,
            )
        } ?: requestedAtMillis
        setLiveUpdateAlarm(context, triggerAtMillis)
    }
}

class LiveUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED ->
                LiveUpdateScheduler.handleBootReschedule(context)
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED ->
                LiveUpdateScheduler.handleTimeReschedule(context)
            LiveUpdateScheduler.ACTION_TRIGGER -> LiveUpdateScheduler.handleAlarm(context)
        }
    }
}
