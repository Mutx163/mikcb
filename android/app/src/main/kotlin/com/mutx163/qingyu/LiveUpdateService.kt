package com.mutx163.qingyu

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import com.mutx163.qingyu.LiveUpdateLifecycle.isServiceRunning
import com.mutx163.qingyu.LiveUpdateLifecycle.lastStartedLogSignature
import com.mutx163.qingyu.LiveUpdateLifecycle.foregroundServiceRef
import com.mutx163.qingyu.LiveUpdateLifecycle.markServiceStopped
import com.mutx163.qingyu.LiveUpdateLifecycle.markServiceRunning
import com.mutx163.qingyu.LiveUpdateLifecycle.notifyNotificationPosted

class LiveUpdateService : Service() {
    companion object {
        private const val TAG = "LiveUpdateService"
        // 供 LiveUpdateScheduler 的降级普通通知复用同一渠道（跨文件需 internal）。
        // 升级为 v2 渠道：安卓底层禁止同一渠道 ID 由低提权至高，故通过换新 ID 确保老安装设备能获取 IMPORTANCE_HIGH 权限。
        internal const val CHANNEL_ID = "live_update_channel_v2"
        private const val NOTIFICATION_ID = 2001
        private const val PREFS_NAME = "native_runtime_prefs"
        private const val KEY_HIDE_FROM_RECENTS = "hide_from_recents"
        internal const val ACTION_ENABLE_SILENT_MODE =
            "com.mutx163.qingyu.action.ENABLE_SILENT_MODE"
        internal const val ACTION_ENABLE_DO_NOT_DISTURB =
            "com.mutx163.qingyu.action.ENABLE_DO_NOT_DISTURB"
        internal const val ACTION_ENABLE_PRIORITY_ONLY =
            "com.mutx163.qingyu.action.ENABLE_PRIORITY_ONLY"
        internal const val ACTION_CANCEL_SILENT_MODE =
            "com.mutx163.qingyu.action.CANCEL_SILENT_MODE"
        internal const val ACTION_CANCEL_DO_NOT_DISTURB =
            "com.mutx163.qingyu.action.CANCEL_DO_NOT_DISTURB"
        internal const val ACTION_DISMISS_STATUS_BAR_STAGE =
            "com.mutx163.qingyu.action.DISMISS_STATUS_BAR_STAGE"
        /**
         * ticker 走进 reschedule 分支且结果为 RETRY_PENDING/SUSPENDED 时的兜底
         * 心跳间隔：这些状态下无人接管 ticker，固定 60s 后重新评估一次；
         * 测试会话的 suspend 到期收尾（≤20s）由闹钟先行完成，本回调随后被
         * stopTicker 移除。
         */
        private const val KEEP_ALIVE_TICK_DELAY_MILLIS = 60_000L

        fun awaitNotificationPosted(callback: () -> Unit) =
            LiveUpdateLifecycle.awaitNotificationPosted(callback)

        fun cancelNotificationPostedWait(callback: () -> Unit) =
            LiveUpdateLifecycle.cancelNotificationPostedWait(callback)

        fun buildDebugStatus(context: Context): Map<String, Any?> =
            LiveUpdateLifecycle.buildDebugStatus(context)

        fun ensureBackgroundFloatRefreshRegistered(application: Application) =
            LiveUpdateLifecycle.ensureBackgroundFloatRefreshRegistered(application)
    }

    private val state = LiveUpdateState(this)
    private val notificationRenderer = LiveUpdateNotification(this, state)
    private var lastTickerStage: String? = null
    private val handler = Handler(Looper.getMainLooper())
    private var ticker: Runnable? = null

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * App 转后台瞬间由生命周期回调调用：立即重发当前通知，让 HyperOS 在
     * 回桌面时立刻浮出超级岛，而不是等下一次倒计时文本变化（分钟精度下
     * 最长可拖 1~2 分钟）。见 [Companion.ensureBackgroundFloatRefreshRegistered]。
     */
    fun refreshNotificationForIslandFloat() {
        try {
            if (!state.hasStartedForeground || !isServiceRunning) {
                return
            }
            val now = System.currentTimeMillis()
            val text = state.computeRemainingText(now)
            getSystemService(NotificationManager::class.java)
                ?.notify(NOTIFICATION_ID, notificationRenderer.buildNotification(text, notificationRenderer.resolveStageChrome(now)))
            UmengDiagnosticReporter.record(
                context = applicationContext,
                category = "live_update_island_background_refresh",
                message = DiagnosticLogMessages.LIVE_UPDATE_ISLAND_BACKGROUND_REFRESH,
            )
        } catch (e: Exception) {
            Log.w(TAG, DiagnosticLogMessages.LOG_ISLAND_BACKGROUND_REFRESH_FAILED, e)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return try {
            val quickActionResult = when (intent?.action) {
                ACTION_ENABLE_SILENT_MODE -> {
                    readQuickActionTimingExtra(intent)
                    handleBeforeClassQuickAction(BeforeClassQuickActionRestore.ACTION_SILENT)
                    START_NOT_STICKY
                }
                ACTION_ENABLE_DO_NOT_DISTURB -> {
                    readQuickActionTimingExtra(intent)
                    handleBeforeClassQuickAction(
                        BeforeClassQuickActionRestore.ACTION_DO_NOT_DISTURB
                    )
                    START_NOT_STICKY
                }
                ACTION_ENABLE_PRIORITY_ONLY -> {
                    readQuickActionTimingExtra(intent)
                    handleBeforeClassQuickAction(
                        BeforeClassQuickActionRestore.ACTION_PRIORITY_ONLY
                    )
                    START_NOT_STICKY
                }
                ACTION_CANCEL_SILENT_MODE -> {
                    handleCancelQuickAction(BeforeClassQuickActionRestore.ACTION_SILENT)
                    START_NOT_STICKY
                }
                ACTION_CANCEL_DO_NOT_DISTURB -> {
                    handleCancelQuickAction(BeforeClassQuickActionRestore.ACTION_DO_NOT_DISTURB)
                    START_NOT_STICKY
                }
                ACTION_DISMISS_STATUS_BAR_STAGE -> {
                    dismissStatusBarStage()
                    START_NOT_STICKY
                }
                else -> null
            }
            if (quickActionResult != null) {
                return quickActionResult
            }

            try {
                startForegroundSafely(intent)
            } catch (e: Exception) {
                // B 类失败：ContextImpl.startForegroundService 已放行（A 类未触发），
                // 服务进程已创建，但 startForeground() 执行时前台豁免窗口已失效——
                // 与 A 类（后台禁止起服务）是两套系统限制，单独留痕，不混入下方
                // live_update_service_start_failed（那里还混着 payload 解析/通知构建失败）。
                state.hasStartedForeground = false
                markServiceStopped(getString(R.string.stop_service_start_failed))
                UmengDiagnosticReporter.report(
                    context = applicationContext,
                    category = "live_update_service_fgs_start_denied",
                    message = DiagnosticLogMessages.LIVE_UPDATE_SERVICE_FGS_START_DENIED,
                    throwable = e,
                    dedupeKey = "live_update_service_fgs_start_denied",
                    bypassThrottle = true,
                    extras = mapOf(
                        "intentIsNull" to (intent == null),
                        "hasCourseName" to (!intent?.getStringExtra("courseName").isNullOrBlank()),
                        "hasStage" to (!intent?.getStringExtra("stage").isNullOrBlank()),
                    ),
                )
                // 无条件自愈：排下一次课节闹钟（B 类时立即重拉大概率再被拒）。
                // stopSelf 后 onDestroy 在 validateAgainstSchedule=true 时会再调一次
                // onLiveUpdateStopped，reschedule 幂等（先 cancel 再排），仅多一条事件。
                LiveUpdateScheduler.onLiveUpdateStopped(applicationContext)
                stopSelf()
                return START_NOT_STICKY
            }

            if (!hasCompleteLivePayload(intent)) {
                UmengDiagnosticReporter.record(
                    context = applicationContext,
                    category = "live_update_service_missing_payload",
                    message = DiagnosticLogMessages.LIVE_UPDATE_SERVICE_MISSING_PAYLOAD,
                    extras = mapOf(
                        "intentIsNull" to (intent == null),
                        "hasCourseName" to (!intent?.getStringExtra("courseName").isNullOrBlank()),
                        "hasStage" to (!intent?.getStringExtra("stage").isNullOrBlank()),
                        "hasStartAtMillis" to ((intent?.getLongExtra("startAtMillis", 0L) ?: 0L) > 0L),
                        "hasEndAtMillis" to ((intent?.getLongExtra("endAtMillis", 0L) ?: 0L) > 0L),
                    )
                )
                val outcome = LiveUpdateScheduler.rescheduleDetailed(
                    applicationContext,
                    allowImmediateStart = true,
                    stopStaleSessions = true,
                )
                return when (outcome) {
                    // 新负载已送达，或退避重试闹钟已排（重试会补全 payload）：保持服务
                    LiveUpdateRescheduleOutcome.STARTED,
                    LiveUpdateRescheduleOutcome.RETRY_PENDING,
                    LiveUpdateRescheduleOutcome.SUSPENDED,
                    -> START_STICKY
                    // 无活跃课节/已排下一课节：岛已无内容可展示，停服自愈
                    LiveUpdateRescheduleOutcome.SCHEDULED,
                    LiveUpdateRescheduleOutcome.IDLE,
                    -> {
                        stopAndRemoveNotification()
                        START_NOT_STICKY
                    }
                }
            }

            state.readIntent(intent)

            state.lastRemainingText = "-1"
            state.lastProgressUnits = -1
            state.lastCriticalTimeText = ""
            val wasRunning = isServiceRunning
            markServiceRunning()
            foregroundServiceRef = this

            // 转后台补发岛浮出通知的生命周期回调是应用级的，注册一次即可；
            // 服务实例会被重建，Application 不会。
            (application as? Application)?.let(::ensureBackgroundFloatRefreshRegistered)

            // 一次打开 App 有多个启动入口（Flutter startLiveUpdate /
            // syncSnapshot→reschedule / 测试路径）各自投递 payload，若每次
            // onStartCommand 都记录，同一动作会被放大 2~4 条（2026-09 日志
            // 卫生审计）。仅在 停止→运行 或负载变化 时记录。
            val startedLogSignature = "${state.courseName}|${state.activityStage}|${state.startAtMillis}"
            if (!wasRunning || startedLogSignature != lastStartedLogSignature) {
                UmengDiagnosticReporter.record(
                    context = applicationContext,
                    category = "live_update_service_started",
                    message = DiagnosticLogMessages.LIVE_UPDATE_SERVICE_STARTED,
                    extras = mapOf(
                        "courseName" to state.courseName,
                    "stage" to state.activityStage,
                    "startAtMillis" to state.startAtMillis,
                    "endAtMillis" to state.endAtMillis,
                    "enableBeforeClass" to state.enableBeforeClass,
                    "enableDuringClass" to state.enableDuringClass,
                    "enableBeforeEnd" to state.enableBeforeEnd,
                    "promoteDuringClass" to state.promoteDuringClass,
                    "showNotificationDuringClass" to state.showNotificationDuringClass,
                    "showCourseNameInIsland" to state.showCourseNameInIsland,
                    "showLocationInIsland" to state.showLocationInIsland,
                    "enableMiuiIslandLabelImage" to state.enableMiuiIslandLabelImage,
                    "miuiIslandLabelFontSize" to state.miuiIslandLabelFontSize,
                    "miuiIslandLabelOffsetX" to state.miuiIslandLabelOffsetX,
                    "miuiIslandLabelOffsetY" to state.miuiIslandLabelOffsetY,
                    "hasMiuiIslandLabelLogoPath" to (!state.miuiIslandLabelLogoPath.isNullOrBlank()),
                    "miuiIslandLabelLogoCornerRadius" to state.miuiIslandLabelLogoCornerRadius,
                    "miuiIslandExpandedIconMode" to state.miuiIslandExpandedIconMode,
                    ),
                )
                lastStartedLogSignature = startedLogSignature
            }

            val startNow = System.currentTimeMillis()
            val initialText = state.computeRemainingText(startNow)
            state.lastRemainingText = initialText
            updateForegroundNotification(notificationRenderer.buildNotification(initialText, notificationRenderer.resolveStageChrome(startNow)))
            startTicker()
            // 通知此刻已交给系统：唤醒还在等的通道调用，让 Flutter 侧可以安全退后台。
            notifyNotificationPosted()
            START_STICKY
        } catch (e: Exception) {
            markServiceStopped(getString(R.string.stop_service_start_failed))
            UmengDiagnosticReporter.report(
                context = applicationContext,
                category = "live_update_service_start_failed",
                message = DiagnosticLogMessages.LIVE_UPDATE_SERVICE_START_FAILED,
                throwable = e,
                dedupeKey = "live_update_service_start_failed",
                extras = mapOf(
                    "courseName" to state.courseName,
                    "stage" to state.activityStage,
                )
            )
            if (state.hasStartedForeground) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } else {
                    @Suppress("DEPRECATION")
                    stopForeground(true)
                }
                state.hasStartedForeground = false
            }
            stopSelf()
            START_NOT_STICKY
        }
    }

    override fun onDestroy() {
        stopTicker()
        if (isServiceRunning) {
            markServiceStopped(getString(R.string.stop_service_destroyed))
        }
        if (state.hasStartedForeground) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
            state.hasStartedForeground = false
        }
        if (state.validateAgainstSchedule) {
            LiveUpdateScheduler.onLiveUpdateStopped(applicationContext)
        }
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val keepAliveExperimentEnabled = isTaskRemovalKeepAliveEnabled()
        val keepAliveAccessibilityEnabled = isKeepAliveAccessibilityEnabled()
        getSharedPreferences("native_runtime_prefs", Context.MODE_PRIVATE)
            .edit()
            .putLong("last_task_removed_at", System.currentTimeMillis())
            .apply()
        UmengDiagnosticReporter.record(
            context = applicationContext,
            category = "live_update_task_removed",
            message = DiagnosticLogMessages.LIVE_UPDATE_TASK_REMOVED,
            extras = mapOf(
                "courseName" to state.courseName,
                "stage" to state.activityStage,
                "keepAliveExperimentEnabled" to keepAliveExperimentEnabled,
                "hideFromRecentsEnabled" to isHideFromRecentsEnabled(),
                "keepAliveAccessibilityEnabled" to keepAliveAccessibilityEnabled,
            )
        )
        val outcome = LiveUpdateScheduler.rescheduleDetailed(
            applicationContext,
            allowImmediateStart = true,
            stopStaleSessions = state.validateAgainstSchedule,
        )
        when (outcome) {
            // 岛保持：新负载已送达（STARTED）或退避重试闹钟已排（RETRY_PENDING）
            LiveUpdateRescheduleOutcome.STARTED,
            LiveUpdateRescheduleOutcome.RETRY_PENDING,
            LiveUpdateRescheduleOutcome.SUSPENDED,
            -> {
                UmengDiagnosticReporter.record(
                    context = applicationContext,
                    category = "live_update_task_removed_resumed",
                    message = DiagnosticLogMessages.LIVE_UPDATE_TASK_REMOVED_RESUMED,
                    extras = mapOf(
                        "courseName" to state.courseName,
                        "stage" to state.activityStage,
                        "keepAliveExperimentEnabled" to keepAliveExperimentEnabled,
                        "keepAliveAccessibilityEnabled" to keepAliveAccessibilityEnabled,
                    )
                )
            }
            // 已排下一课节/无后续课节：岛应随任务移除而停止
            LiveUpdateRescheduleOutcome.SCHEDULED,
            LiveUpdateRescheduleOutcome.IDLE,
            -> stopAndRemoveNotification()
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun isTaskRemovalKeepAliveEnabled(): Boolean {
        return isHideFromRecentsEnabled() || isKeepAliveAccessibilityEnabled()
    }

    private fun startForegroundSafely(intent: Intent?) {
        notificationRenderer.ensureNotificationChannel()
        if (state.hasStartedForeground) {
            return
        }

        val bootstrapTitle = intent?.getStringExtra("courseName")
            ?.takeIf { it.isNotBlank() }
            ?.let { getString(R.string.notification_course_reminder_title, it) }
            ?: getString(R.string.app_display_name)
        val notification = notificationRenderer.buildBootstrapNotification(bootstrapTitle)
        // 先用普通 notify() 把这条通知的「记录」建出来，再让 startForeground 认领它。
        // 真机 events 对照（2026-10-15）：让 startForeground 自己建记录时，系统要等约
        // 10.00 秒才收下（notification_enqueue 比应用侧交付晚 10 秒，纯参数、纯内容都
        // 无关，去掉小米焦点参数后依旧如此）；唯一一次秒出的那次，是先落了这条不含
        // 提升请求的普通记录、随后才更新成实时活动（创建后的更新是毫秒级）。
        // 所以这里把「建记录」和「登记前台服务」拆开：建记录走应用侧普通路径，
        // 实时活动/小米岛随后的更新就只是对已存在记录的更新。
        val manager = getSystemService(NotificationManager::class.java)
        try {
            manager?.notify(NOTIFICATION_ID, notification)
            // FOREGROUND_SERVICE_TYPE_SPECIAL_USE is API 34+.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            // 前台服务被拒时把预建的通知撤掉，别留下一条没人管的常驻通知。
            try {
                manager?.cancel(NOTIFICATION_ID)
            } catch (cancelError: Exception) {
                Log.w(TAG, "cancel pre-built notification after foreground rejection failed", cancelError)
            }
            throw e
        }
        state.hasStartedForeground = true
    }

    private fun updateForegroundNotification(notification: Notification) {
        if (!state.hasStartedForeground) {
            startForeground(NOTIFICATION_ID, notification)
            state.hasStartedForeground = true
            return
        }

        getSystemService(NotificationManager::class.java)
            ?.notify(NOTIFICATION_ID, notification)
            ?: startForeground(NOTIFICATION_ID, notification)
    }

    private fun handleCancelQuickAction(quickAction: String) {
        val applied = if (quickAction == BeforeClassQuickActionRestore.ACTION_SILENT) {
            BeforeClassQuickActionRestore.cancelSilentMode(applicationContext)
        } else {
            BeforeClassQuickActionRestore.cancelDoNotDisturbMode(applicationContext)
        }
        if (!applied) {
            // 后台服务 startActivity 在 Android 10+ 常被系统直接拦掉，不做任何提示的
            // 话用户点「取消」就像没反应；先给一条立即可见的 Toast 再尝试引导授权。
            showQuickActionFailureToast(
                if (quickAction == BeforeClassQuickActionRestore.ACTION_DO_NOT_DISTURB) {
                    R.string.quick_action_dnd_failed
                } else {
                    R.string.quick_action_silent_failed
                },
            )
            if (quickAction == BeforeClassQuickActionRestore.ACTION_DO_NOT_DISTURB) {
                openNotificationPolicyAccessSettings()
            } else {
                openSoundSettings()
            }
        }
        // 与手动打开一致：一次手动取消即代表本节课不再自动执行
        BeforeClassQuickActionRestore.markTriggerHandled(applicationContext, state.startAtMillis)
        UmengDiagnosticReporter.record(
            context = applicationContext,
            category = "live_update_before_class_quick_action",
            message = DiagnosticLogMessages.LIVE_UPDATE_BEFORE_CLASS_QUICK_ACTION,
            extras = mapOf(
                "action" to "cancel_$quickAction",
                "applied" to applied,
                "courseName" to state.courseName,
                "stage" to state.activityStage,
            )
        )
        refreshQuickActionNotification()
    }

    /** 通知按钮跟随真实铃声/勿扰状态；状态翻转后立即重建通知并更新缓存签名。 */
    private fun refreshQuickActionNotification() {
        if (state.hasStartedForeground) {
            val now = System.currentTimeMillis()
            updateForegroundNotification(
                notificationRenderer.buildNotification(state.computeRemainingText(now), notificationRenderer.resolveStageChrome(now))
            )
        }
        state.lastQuickActionState = notificationRenderer.currentQuickActionButtons().toString()
    }

    private fun handleBeforeClassQuickAction(action: String) {
        val restoreAtMillis = state.endAtMillis.takeIf { it > 0L }
            ?: (System.currentTimeMillis() + 2 * 60 * 60_000L)
        val applied = when (action) {
            BeforeClassQuickActionRestore.ACTION_SILENT ->
                applyQuickActionMode(enableDoNotDisturb = false, restoreAtMillis)
            BeforeClassQuickActionRestore.ACTION_DO_NOT_DISTURB ->
                applyQuickActionMode(enableDoNotDisturb = true, restoreAtMillis)
            BeforeClassQuickActionRestore.ACTION_PRIORITY_ONLY ->
                applyPriorityOnlyQuickActionMode(restoreAtMillis)
            BeforeClassQuickActionRestore.ACTION_BOTH -> {
                val silentApplied =
                    applyQuickActionMode(enableDoNotDisturb = false, restoreAtMillis)
                val dndApplied =
                    applyQuickActionMode(enableDoNotDisturb = true, restoreAtMillis)
                silentApplied || dndApplied
            }
            else -> false
        }
        // A manual tap settles the whole quick action for this course session,
        // so the scheduled auto run must not re-apply it mid-session.
        BeforeClassQuickActionRestore.markTriggerHandled(
            applicationContext,
            state.startAtMillis,
        )
        UmengDiagnosticReporter.record(
            context = applicationContext,
            category = "live_update_before_class_quick_action",
            message = DiagnosticLogMessages.LIVE_UPDATE_BEFORE_CLASS_QUICK_ACTION,
            extras = mapOf(
                "action" to action,
                "applied" to applied,
                "courseName" to state.courseName,
                "stage" to state.activityStage,
            )
        )
        refreshQuickActionNotification()
    }

    private fun applyQuickActionMode(
        enableDoNotDisturb: Boolean,
        restoreAtMillis: Long,
    ): Boolean {
        return if (enableDoNotDisturb) {
            val enabled = BeforeClassQuickActionRestore.enableDoNotDisturbMode(
                this,
                restoreAtMillis,
            )
            if (!enabled) {
                showQuickActionFailureToast(R.string.quick_action_dnd_failed)
                openNotificationPolicyAccessSettings()
            }
            enabled
        } else {
            val enabled = BeforeClassQuickActionRestore.enableSilentMode(
                this,
                restoreAtMillis,
            )
            if (!enabled) {
                showQuickActionFailureToast(R.string.quick_action_silent_failed)
                openSoundSettings()
            }
            enabled
        }
    }

    /** 「仅允许优先通知」档：与免打扰同权限门槛，失败提示也共用一条。 */
    private fun applyPriorityOnlyQuickActionMode(restoreAtMillis: Long): Boolean {
        val enabled = BeforeClassQuickActionRestore.enablePriorityOnlyMode(
            this,
            restoreAtMillis,
        )
        if (!enabled) {
            showQuickActionFailureToast(R.string.quick_action_dnd_failed)
            openNotificationPolicyAccessSettings()
        }
        return enabled
    }

    private fun maybeApplyAutoQuickAction(nowMillis: Long) {
        // 时间窗交给 liveSchedulerAutoQuickActionIsDue 判：它和调度侧
        // liveSchedulerQuickActionIsDue 一样带上界，课后起岛不再补做课前动作。
        if (!liveSchedulerAutoQuickActionIsDue(
                leadMillis = state.quickActionAutoLeadMillis,
                action = state.beforeClassQuickAction,
                startAtMillis = state.startAtMillis,
                nowMillis = nowMillis,
            )
        ) {
            return
        }
        BeforeClassQuickActionRestore.applyAutoQuickAction(
            context = applicationContext,
            action = state.beforeClassQuickAction,
            triggerKeyMillis = state.startAtMillis,
            restoreAtMillis = state.endAtMillis,
        )
    }

    private fun dismissStatusBarStage() {
        markServiceStopped(getString(R.string.stop_status_bar_dismissed))
        UmengDiagnosticReporter.record(
            context = applicationContext,
            category = "live_update_status_bar_dismissed",
            message = DiagnosticLogMessages.LIVE_UPDATE_STATUS_BAR_DISMISSED,
            extras = mapOf(
                "courseName" to state.courseName,
                "stage" to state.activityStage,
            )
        )
        stopTicker()
        if (state.hasStartedForeground) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
            state.hasStartedForeground = false
        }
        stopSelf()
    }

    private fun readQuickActionTimingExtra(intent: Intent?) {
        val restoreAtMillis = intent?.getLongExtra("endAtMillis", 0L) ?: 0L
        if (restoreAtMillis > 0L) {
            state.endAtMillis = restoreAtMillis
        }
    }

    private fun restoreBeforeClassQuickActionIfClassEnded() {
        BeforeClassQuickActionRestore.restoreIfClassEnded(applicationContext)
    }

    private fun showQuickActionFailureToast(messageRes: Int) {
        try {
            Toast.makeText(applicationContext, getString(messageRes), Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Log.w(TAG, DiagnosticLogMessages.LOG_OPEN_SETTINGS_INTENT_FAILED, e)
        }
    }

    private fun openNotificationPolicyAccessSettings() {
        openSettingsIntent(
            Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        )
    }

    private fun openSoundSettings() {
        openSettingsIntent(Intent(Settings.ACTION_SOUND_SETTINGS))
    }

    private fun openSettingsIntent(intent: Intent) {
        try {
            startActivity(intent.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
        } catch (e: Exception) {
            Log.w(TAG, DiagnosticLogMessages.LOG_OPEN_SETTINGS_INTENT_FAILED, e)
            try {
                startActivity(
                    Intent(Settings.ACTION_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            } catch (fallbackError: Exception) {
                Log.w(TAG, DiagnosticLogMessages.LOG_OPEN_FALLBACK_SETTINGS_FAILED, fallbackError)
            }
        }
    }

    private fun isHideFromRecentsEnabled(): Boolean {
        return getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_HIDE_FROM_RECENTS, false)
    }

    private fun isKeepAliveAccessibilityEnabled(): Boolean {
        return KeepAliveAccessibilityStatus.isEnabled(this)
    }

    private fun startTicker() {
        stopTicker()
        ticker = object : Runnable {
            override fun run() {
                val now = System.currentTimeMillis()
                BeforeClassQuickActionRestore.restoreIfClassEnded(applicationContext, now)
                maybeApplyAutoQuickAction(now)
                if (state.validateAgainstSchedule &&
                    !LiveUpdateScheduler.hasActiveLiveSelection(applicationContext, now)
                ) {
                    when (LiveUpdateScheduler.rescheduleDetailed(
                        applicationContext,
                        allowImmediateStart = true,
                        stopStaleSessions = true,
                    )) {
                        LiveUpdateRescheduleOutcome.SCHEDULED,
                        LiveUpdateRescheduleOutcome.IDLE,
                        -> stopAndRemoveNotification()
                        // STARTED：新负载已送达，onStartCommand 会 startTicker 顶替本
                        // ticker（stopTicker 移除下方兜底回调）；RETRY_PENDING/
                        // SUSPENDED：无人接管 ticker，静默 return 会把通知冻结在旧
                        // 文本（测试会话到点收尾尤其明显）。续排一次心跳兜底，
                        // suspend 到期由闹钟收尾，停止路径会移除本回调不泄漏。
                        else -> handler.postDelayed(this, KEEP_ALIVE_TICK_DELAY_MILLIS)
                    }
                    return
                }
                val stageChrome = notificationRenderer.resolveStageChrome(now)
                val stage = stageChrome.stage
                if (state.autoDismissAfterStartMinutes > 0 &&
                    now >= state.startAtMillis + state.autoDismissAfterStartMinutes * 60_000L
                ) {
                    when (LiveUpdateScheduler.rescheduleDetailed(
                        applicationContext,
                        allowImmediateStart = true,
                        stopStaleSessions = state.validateAgainstSchedule,
                    )) {
                        LiveUpdateRescheduleOutcome.SCHEDULED,
                        LiveUpdateRescheduleOutcome.IDLE,
                        -> stopAndRemoveNotification()
                        // STARTED：新负载已送达，onStartCommand 会 startTicker 顶替本
                        // ticker（stopTicker 移除下方兜底回调）；RETRY_PENDING/
                        // SUSPENDED：无人接管 ticker，静默 return 会把通知冻结在旧
                        // 文本（测试会话到点收尾尤其明显）。续排一次心跳兜底，
                        // suspend 到期由闹钟收尾，停止路径会移除本回调不泄漏。
                        else -> handler.postDelayed(this, KEEP_ALIVE_TICK_DELAY_MILLIS)
                    }
                    return
                }

                if (stage == null) {
                    when (LiveUpdateScheduler.rescheduleDetailed(
                        applicationContext,
                        allowImmediateStart = true,
                        stopStaleSessions = state.validateAgainstSchedule,
                    )) {
                        LiveUpdateRescheduleOutcome.SCHEDULED,
                        LiveUpdateRescheduleOutcome.IDLE,
                        -> stopAndRemoveNotification()
                        // STARTED：新负载已送达，onStartCommand 会 startTicker 顶替本
                        // ticker（stopTicker 移除下方兜底回调）；RETRY_PENDING/
                        // SUSPENDED：无人接管 ticker，静默 return 会把通知冻结在旧
                        // 文本（测试会话到点收尾尤其明显）。续排一次心跳兜底，
                        // suspend 到期由闹钟收尾，停止路径会移除本回调不泄漏。
                        else -> handler.postDelayed(this, KEEP_ALIVE_TICK_DELAY_MILLIS)
                    }
                    return
                }

                // When stage transitions, reschedule so onStartCommand re-reads
                // the correct displaySettings for the new stage.
                if (lastTickerStage != null && stage != lastTickerStage) {
                    lastTickerStage = stage
                    when (LiveUpdateScheduler.rescheduleDetailed(
                        applicationContext,
                        allowImmediateStart = true,
                        stopStaleSessions = state.validateAgainstSchedule,
                    )) {
                        LiveUpdateRescheduleOutcome.SCHEDULED,
                        LiveUpdateRescheduleOutcome.IDLE,
                        -> stopAndRemoveNotification()
                        // STARTED：新负载已送达，onStartCommand 会 startTicker 顶替本
                        // ticker（stopTicker 移除下方兜底回调）；RETRY_PENDING/
                        // SUSPENDED：无人接管 ticker，静默 return 会把通知冻结在旧
                        // 文本（测试会话到点收尾尤其明显）。续排一次心跳兜底，
                        // suspend 到期由闹钟收尾，停止路径会移除本回调不泄漏。
                        else -> handler.postDelayed(this, KEEP_ALIVE_TICK_DELAY_MILLIS)
                    }
                    return
                }
                lastTickerStage = stage

                if (now >= state.endAtMillis + 30_000L) { // Auto-remove 30s after class end, especially for tests.
                    when (LiveUpdateScheduler.rescheduleDetailed(
                        applicationContext,
                        allowImmediateStart = true,
                        stopStaleSessions = state.validateAgainstSchedule,
                    )) {
                        LiveUpdateRescheduleOutcome.SCHEDULED,
                        LiveUpdateRescheduleOutcome.IDLE,
                        -> stopAndRemoveNotification()
                        // STARTED：新负载已送达，onStartCommand 会 startTicker 顶替本
                        // ticker（stopTicker 移除下方兜底回调）；RETRY_PENDING/
                        // SUSPENDED：无人接管 ticker，静默 return 会把通知冻结在旧
                        // 文本（测试会话到点收尾尤其明显）。续排一次心跳兜底，
                        // suspend 到期由闹钟收尾，停止路径会移除本回调不泄漏。
                        else -> handler.postDelayed(this, KEEP_ALIVE_TICK_DELAY_MILLIS)
                    }
                    return
                }

                // 标准通知：整句文案（尊重 showCountdown/hidePrefixText），按分钟重发、不逐秒；
                // 岛上：逐秒重绘（红线）。`stageChrome` 是本轮唯一一次求值，tick 间隔与
                // buildNotification 共用，杜绝「两处各判」的窄窗口。
                val promotedFormActive = stageChrome.promotedFormActive
                val currentText = state.computeRemainingText(now)
                val currentDuringClassProgress = if (stage == "duringClass") {
                    state.buildDuringClassProgress(now)
                } else {
                    null
                }
                val currentCriticalTimeText = currentDuringClassProgress?.criticalTimeText ?: currentText
                val shouldRefreshProgressThisTick =
                    currentDuringClassProgress?.updatesEverySecond == true
                val currentProgress =
                    if (shouldRefreshProgressThisTick) {
                        currentDuringClassProgress.progressUnits
                    } else {
                        -1
                    }
                val currentQuickActionState = notificationRenderer.currentQuickActionButtons().toString()
                val currentSignature = NotificationContentSignature(
                    remainingText = currentText,
                    criticalTimeText = currentCriticalTimeText,
                    quickActionState = currentQuickActionState,
                    progressUnits = currentProgress,
                )
                val previousSignature = NotificationContentSignature(
                    remainingText = state.lastRemainingText,
                    criticalTimeText = state.lastCriticalTimeText,
                    quickActionState = state.lastQuickActionState,
                    progressUnits = state.lastProgressUnits,
                )
                // 内容签名去抖：四字段与上次发出去的完全一致就不重发
                //（用户报的 95.8% 空发即在此处被挡掉）。判据在 NotificationDedupe，可 JVM 直测。
                if (NotificationDedupe.shouldPost(previous = previousSignature, next = currentSignature)) {
                    state.lastRemainingText = currentText
                    state.lastProgressUnits = currentProgress
                    state.lastCriticalTimeText = currentCriticalTimeText
                    state.lastQuickActionState = currentQuickActionState
                    getSystemService(NotificationManager::class.java)
                        ?.notify(NOTIFICATION_ID, notificationRenderer.buildNotification(currentText, stageChrome))
                }

                handler.postDelayed(
                    this,
                    state.computeNextTickDelayMillis(now, stage, currentDuringClassProgress, promotedFormActive),
                )
            }
        }
        handler.post(ticker!!)
    }

    private fun stopTicker() {
        ticker?.let { runnable ->
            handler.removeCallbacks(runnable)
        }
        ticker = null
    }

    private fun stopAndRemoveNotification() {
        restoreBeforeClassQuickActionIfClassEnded()
        markServiceStopped(getString(R.string.stop_reminder_ended))
        UmengDiagnosticReporter.record(
            context = applicationContext,
            category = "live_update_service_stopped",
            message = DiagnosticLogMessages.LIVE_UPDATE_SERVICE_STOPPED,
            extras = mapOf(
                "courseName" to state.courseName,
                "stage" to state.activityStage,
            )
        )
        stopTicker()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        LiveUpdateScheduler.onLiveUpdateStopped(applicationContext)
        stopSelf()
    }

}
