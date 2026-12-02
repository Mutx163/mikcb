package com.mutx163.qingyu

import com.mutx163.qingyu.app.LiveUpdateStageLogic
import com.mutx163.qingyu.app.liveNotificationCourseName
import com.mutx163.qingyu.app.liveNotificationSubText
import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.TextPaint
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.widget.Toast
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.util.Calendar
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.ceil

class LiveUpdateService : Service() {
    companion object {
        private const val TAG = "LiveUpdateService"
        // 供 LiveUpdateScheduler 的降级普通通知复用同一渠道（跨文件需 internal）。
        // 升级为 v2 渠道：安卓底层禁止同一渠道 ID 由低提权至高，故通过换新 ID 确保老安装设备能获取 IMPORTANCE_HIGH 权限。
        internal const val CHANNEL_ID = "live_update_channel_v2"
        private const val OLD_CHANNEL_ID = "live_update_channel"
        private const val NOTIFICATION_ID = 2001
        // service_started 是状态迁移事件：仅 停止→运行 或负载变化 时记录。
        // 同签名去重跨 onStartCommand 复用（一次打开 App 有多个启动入口）。
        private var lastStartedLogSignature: String? = null
        private const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
        private const val PREFS_NAME = "native_runtime_prefs"
        private const val KEY_HIDE_FROM_RECENTS = "hide_from_recents"
        private const val ACTION_ENABLE_SILENT_MODE =
            "com.mutx163.qingyu.action.ENABLE_SILENT_MODE"
        private const val ACTION_ENABLE_DO_NOT_DISTURB =
            "com.mutx163.qingyu.action.ENABLE_DO_NOT_DISTURB"
        private const val ACTION_ENABLE_PRIORITY_ONLY =
            "com.mutx163.qingyu.action.ENABLE_PRIORITY_ONLY"
        private const val ACTION_CANCEL_SILENT_MODE =
            "com.mutx163.qingyu.action.CANCEL_SILENT_MODE"
        private const val ACTION_CANCEL_DO_NOT_DISTURB =
            "com.mutx163.qingyu.action.CANCEL_DO_NOT_DISTURB"
        private const val ACTION_DISMISS_STATUS_BAR_STAGE =
            "com.mutx163.qingyu.action.DISMISS_STATUS_BAR_STAGE"
        private const val POST_PROMOTED_NOTIFICATIONS_PERMISSION =
            "android.permission.POST_PROMOTED_NOTIFICATIONS"

        // 小米官方焦点通知能力口径（dev.mi.com 澎湃 OS 开发者平台「常见 Q&A」）。
        private const val XIAOMI_FOCUS_PROTOCOL_SETTING = "notification_focus_protocol"
        private const val XIAOMI_FOCUS_PROVIDER_URI = "content://miui.statusbar.notification.public"
        // 能力查询走 Settings + ContentProvider 跨进程，逐秒 tick 里只按此间隔重查。
        private const val XIAOMI_FOCUS_CAPABILITY_TTL_MILLIS = 60_000L
        private val miuiSequenceCounter = AtomicLong(System.currentTimeMillis() / 1000)

        private const val BACKGROUND_FLOAT_REFRESH_DELAY_MILLIS = 500L

        private val startedActivityCount = AtomicInteger(0)

        // 「前台服务已把通知交给系统」的一次性等待者。只在主线程读写：注册来自
        // MainActivity 的方法通道回调，触发来自 onStartCommand 主线程。
        private val pendingNotificationPostedCallbacks = mutableListOf<() -> Unit>()

        /**
         * 注册一次性回调：本服务本次 [onStartCommand] 把前台通知交给系统之后触发。
         *
         * 存在的理由：App 一回桌面就会被 HyperOS 冻住，而通知是由后起的本服务
         * 在主线程上发的；若 Flutter 不等这个回执就退后台，通知只能等解冻才发
         * 出去（真机实测拖约 10 秒）。等回执能把发通知锁在 App 仍在前台的窗口内。
         * 详见 MainActivity.startLiveUpdateServiceAwaitingNotification 的说明。
         */
        fun awaitNotificationPosted(callback: () -> Unit) {
            pendingNotificationPostedCallbacks.add(callback)
        }

        /** 放弃等待（调用方超时收尾时必须调用，否则滞留回调会误触发）。 */
        fun cancelNotificationPostedWait(callback: () -> Unit) {
            pendingNotificationPostedCallbacks.remove(callback)
        }

        private fun notifyNotificationPosted() {
            if (pendingNotificationPostedCallbacks.isEmpty()) {
                return
            }
            val callbacks = pendingNotificationPostedCallbacks.toList()
            pendingNotificationPostedCallbacks.clear()
            callbacks.forEach { it() }
        }

        @Volatile
        private var backgroundRefreshCallbacksRegistered = false

        @Volatile
        private var isServiceRunning = false

        @Volatile
        private var lastDebugSnapshot: Map<String, Any?> = emptyMap()

        @Volatile
        private var lastDebugUpdatedAtMillis = 0L

        @Volatile
        private var lastStopReason: String? = null

        fun buildDebugStatus(context: Context): Map<String, Any?> {
            val snapshot = lastDebugSnapshot
            val summary = copyStringKeyMap(snapshot["summary"]).apply {
                this["serviceRunning"] = isServiceRunning
                this["statusText"] = when {
                    isServiceRunning -> this["statusText"] ?: context.getString(R.string.debug_status_running)
                    else -> context.getString(R.string.debug_status_not_running)
                }
                this["isExpectedToShowIsland"] =
                    (this["isExpectedToShowIsland"] as? Boolean == true) && isServiceRunning
                this["isActuallyPromotable"] =
                    (this["isActuallyPromotable"] as? Boolean == true) && isServiceRunning
                this["notIslandReason"] =
                    if (isServiceRunning) {
                        this["notIslandReason"] ?: ""
                    } else {
                        lastStopReason ?: context.getString(R.string.debug_service_not_running)
                    }
            }

            val service = copyStringKeyMap(snapshot["service"]).apply {
                this["serviceRunning"] = isServiceRunning
                this["lastDebugUpdatedAtMillis"] = lastDebugUpdatedAtMillis
                this["lastStopReason"] = lastStopReason
            }
            val recentDiagnostics = linkedMapOf<String, Any?>(
                "enabled" to UmengDiagnosticReporter.isLiveDiagnosticsEnabled(context),
                "tail" to UmengDiagnosticReporter.readLiveDiagnosticsTail(context),
            )

            return linkedMapOf(
                "generatedAtMillis" to System.currentTimeMillis(),
                "summary" to summary,
                "environment" to buildEnvironmentSnapshot(context),
                "service" to service,
                "course" to copyStringKeyMap(snapshot["course"]),
                "timing" to copyStringKeyMap(snapshot["timing"]),
                "switches" to copyStringKeyMap(snapshot["switches"]),
                "display" to copyStringKeyMap(snapshot["display"]),
                "notification" to copyStringKeyMap(snapshot["notification"]),
                "recentDiagnostics" to recentDiagnostics,
            )
        }

        private fun copyStringKeyMap(value: Any?): LinkedHashMap<String, Any?> {
            val source = value as? Map<*, *> ?: return linkedMapOf()
            val result = linkedMapOf<String, Any?>()
            source.forEach { (key, item) ->
                if (key is String) {
                    result[key] = item
                }
            }
            return result
        }

        private fun buildEnvironmentSnapshot(context: Context): Map<String, Any?> {
            return linkedMapOf(
                "androidVersion" to Build.VERSION.SDK_INT,
                "brand" to Build.BRAND,
                "manufacturer" to Build.MANUFACTURER,
                "device" to Build.DEVICE,
                "model" to Build.MODEL,
                "isXiaomiFamilyDevice" to isXiaomiFamilyDeviceCompat(),
                "xiaomiFocusProtocol" to xiaomiFocusProtocolCompat(context),
                "xiaomiFocusCapable" to isXiaomiFocusCapableCompat(context),
                "hasNotificationPermission" to hasNotificationPermissionCompat(context),
                "hasPromotedPermissionDeclared" to isPromotedPermissionDeclaredCompat(context),
                "canPostPromotedNotifications" to canPostPromotedNotificationsCompat(context),
                "ignoringBatteryOptimizations" to isIgnoringBatteryOptimizationsCompat(context),
                "keepAliveAccessibilityEnabled" to KeepAliveAccessibilityStatus.isEnabled(context),
                "hideFromRecentsEnabled" to context
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getBoolean(KEY_HIDE_FROM_RECENTS, false),
            )
        }

        private fun updateDebugSnapshot(snapshot: Map<String, Any?>) {
            lastDebugSnapshot = snapshot
            lastDebugUpdatedAtMillis = System.currentTimeMillis()
            lastStopReason = null
        }

        private fun markServiceRunning() {
            isServiceRunning = true
            lastStopReason = null
            lastDebugUpdatedAtMillis = System.currentTimeMillis()
        }

        private fun markServiceStopped(reason: String) {
            isServiceRunning = false
            lastStopReason = reason
            lastDebugUpdatedAtMillis = System.currentTimeMillis()
            // 停止后同负载再启动应重新记录（状态迁移恢复）。
            lastStartedLogSignature = null
            foregroundServiceRef = null
        }

        private fun hasNotificationPermissionCompat(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }

        // 应用级通知总开关：Android 13+ 与运行时通知权限联动，13 以下反映系统设置里的
        // 「显示通知」开关。两种状态为关时 notify() 都会被系统静默丢弃。
        private fun areNotificationsEnabledCompat(context: Context): Boolean {
            return context.getSystemService(NotificationManager::class.java)
                ?.areNotificationsEnabled() == true
        }

        // 渠道级开关：live_update_channel 被单独关闭（importance = NONE）时同样无法出通知。
        // 渠道尚未创建时视为开启，由 ensureNotificationChannel 在服务启动阶段兜底创建。
        private fun isLiveUpdateChannelEnabledCompat(context: Context): Boolean {
            val channel = context.getSystemService(NotificationManager::class.java)
                ?.getNotificationChannel(CHANNEL_ID) ?: return true
            return channel.importance != NotificationManager.IMPORTANCE_NONE
        }

        private fun isPromotedPermissionDeclaredCompat(context: Context): Boolean {
            return try {
                val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getPackageInfo(
                        context.packageName,
                        PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                    )
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.getPackageInfo(
                        context.packageName,
                        PackageManager.GET_PERMISSIONS
                    )
                }
                packageInfo.requestedPermissions
                    ?.contains(POST_PROMOTED_NOTIFICATIONS_PERMISSION) == true
            } catch (e: Exception) {
                Log.w(TAG, DiagnosticLogMessages.LOG_INSPECT_PROMOTED_PERMISSION_FAILED, e)
                false
            }
        }

        private fun canPostPromotedNotificationsCompat(context: Context): Boolean {
            return Build.VERSION.SDK_INT >= 36 &&
                context.getSystemService(NotificationManager::class.java)
                    ?.canPostPromotedNotifications() == true
        }

        private fun isIgnoringBatteryOptimizationsCompat(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
                return true
            }
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            return powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
        }

        private fun isXiaomiFamilyDeviceCompat(): Boolean {
            val brand = Build.BRAND.lowercase()
            val manufacturer = Build.MANUFACTURER.lowercase()
            return manufacturer.contains("xiaomi") ||
                brand.contains("xiaomi") ||
                brand.contains("redmi") ||
                brand.contains("poco")
        }

        /** ROM 声明的焦点通知协议版本（3 = HyperOS 3 超级岛）；读不到为 0 = 不支持。 */
        private fun xiaomiFocusProtocolCompat(context: Context): Int =
            runCatching {
                Settings.System.getInt(context.contentResolver, XIAOMI_FOCUS_PROTOCOL_SETTING, 0)
            }.getOrDefault(0)

        /** 本应用焦点通知权限；null = 查询失败（老 ROM 没有这个 provider），不据此否决。 */
        private fun canShowXiaomiFocusCompat(context: Context): Boolean? =
            runCatching {
                val extras = Bundle().apply { putString("package", context.packageName) }
                context.contentResolver.call(
                    android.net.Uri.parse(XIAOMI_FOCUS_PROVIDER_URI),
                    "canShowFocus",
                    null,
                    extras,
                )?.getBoolean("canShowFocus", false)
            }.getOrNull()

        private fun isXiaomiFocusCapableCompat(context: Context): Boolean {
            if (!isXiaomiFamilyDeviceCompat()) return false
            return PromotedFormPolicy.isXiaomiFocusCapable(
                isXiaomiFamily = true,
                focusProtocol = xiaomiFocusProtocolCompat(context),
                focusAllowed = canShowXiaomiFocusCompat(context),
            )
        }

        /**
         * App 转后台的瞬间补发一次超级岛通知。
         *
         * HyperOS 的焦点通知只在「发通知时 App 处于后台」才浮出岛：点击测试 /
         * 起岛都发生在 App 前台，用户随后回桌面时通知早已发过，岛要等下一次
         * ticker 刷新（分钟精度的倒计时文本最长 1~2 分钟不变）才浮出。此处
         * 监听最后一个 Activity stop，防抖后仍在后台则立即 notify 一次，
         * 让岛在回桌面的瞬间就出现。
         */
        fun ensureBackgroundFloatRefreshRegistered(application: Application) {
            if (backgroundRefreshCallbacksRegistered) {
                return
            }
            backgroundRefreshCallbacksRegistered = true
            // 注册发生在服务启动（首个 Activity 已 onStart 之后），计数从 0 起会
            // 偏低 1：先补上当前前台的 Activity，App 内导航才不会提前归零误判。
            startedActivityCount.incrementAndGet()
            application.registerActivityLifecycleCallbacks(
                object : Application.ActivityLifecycleCallbacks {
                    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                    override fun onActivityStarted(activity: Activity) {
                        startedActivityCount.incrementAndGet()
                    }

                    override fun onActivityResumed(activity: Activity) = Unit
                    override fun onActivityPaused(activity: Activity) = Unit

                    override fun onActivityStopped(activity: Activity) {
                        val remaining = startedActivityCount.decrementAndGet().coerceAtLeast(0)
                        if (remaining > 0 || !isServiceRunning) {
                            return
                        }
                        // 防抖：Activity 切换瞬间 stopped 计数可能短暂归零，
                        // 确认真的转后台再补发；补发本身幂等（同一条通知刷新）。
                        Handler(Looper.getMainLooper()).postDelayed(
                            {
                                if (startedActivityCount.get() <= 0 && isServiceRunning) {
                                    val service = foregroundServiceRef
                                    service?.refreshNotificationForIslandFloat()
                                }
                            },
                            BACKGROUND_FLOAT_REFRESH_DELAY_MILLIS,
                        )
                    }

                    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                    override fun onActivityDestroyed(activity: Activity) = Unit
                },
            )
        }

        /**
         * ticker 走进 reschedule 分支且结果为 RETRY_PENDING/SUSPENDED 时的兜底
         * 心跳间隔：这些状态下无人接管 ticker，固定 60s 后重新评估一次；
         * 测试会话的 suspend 到期收尾（≤20s）由闹钟先行完成，本回调随后被
         * stopTicker 移除。
         */
        private const val KEEP_ALIVE_TICK_DELAY_MILLIS = 60_000L

        /** 当前运行中的服务实例；转后台补发时用它调实例方法。 */
        @Volatile
        private var foregroundServiceRef: LiveUpdateService? = null
    }

    private val handler = Handler(Looper.getMainLooper())
    private var ticker: Runnable? = null
    private var courseName = ""
    private var shortCourseNameRaw = ""
    private var location = ""
    private var teacher = ""
    private var note = ""
    private var startTimeText = ""
    private var endTimeText = ""
    private var nextName = ""
    private var autoDismissAfterStartMinutes = 0
    private var activityStage = ""
    private var endSecondsCountdownThreshold = 60
    private var showCountdown = true
    private var countdownTextStyle = "smart"
    private var showStageText = true
    private var showCourseNameInIsland = true
    private var showLocationInIsland = true
    private var useShortNameInIsland = false
    private var hidePrefixText = false
    private var duringClassTimeDisplayMode = "nearest"
    private var enableMiuiIslandLabelImage = false
    private var miuiIslandLabelStyle = "text_only"
    private var miuiIslandLabelContent = "course_name"
    private var miuiIslandLabelFontColor = "#FFFFFF"
    private var miuiIslandLabelFontWeight = "bold"
    private var miuiIslandLabelRenderQuality = "standard"
    private var miuiIslandLabelFontSize = 14f
    private var miuiIslandLabelOffsetX = 0f
    private var miuiIslandLabelOffsetY = 0f
    private var miuiIslandLabelLogoPath: String? = null
    private var miuiIslandLabelLogoCornerRadius = 8f
    private var miuiIslandExpandedIconMode = "app_icon"
    private var miuiIslandExpandedIconPath: String? = null
    private var expandedDetailFields: List<String>? = null
    private var startAtMillis = 0L
    private var endAtMillis = 0L
    private var beforeClassLeadMillis = 0L
    private var endReminderLeadMillis = 600_000L
    private var liveClassReminderStartMinutes = 0
    private var enableBeforeClass = true
    private var enableDuringClass = true
    private var enableBeforeEnd = true
    private var promoteDuringClass = true
    private var showNotificationDuringClass = true
    private var beforeClassQuickAction = "none"
    private var quickActionAutoLeadMillis = 0L
    private var lastQuickActionState = ""
    private var progressBreakOffsetsMillis = longArrayOf()
    private var progressMilestoneLabels = emptyList<String>()
    private var progressMilestoneTimeTexts = emptyList<String>()
    private var lastRemainingText = "-1"
    private var lastProgressUnits = -1
    private var lastCriticalTimeText = ""
    private var cachedIslandBitmapKey: String? = null
    private var cachedIslandBitmap: Bitmap? = null
    private var cachedExpandedIconKey: String? = null
    private var cachedExpandedIconBitmap: Bitmap? = null
    private var hasStartedForeground = false
    private var lastTickerStage: String? = null
    private var validateAgainstSchedule = true

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * App 转后台瞬间由生命周期回调调用：立即重发当前通知，让 HyperOS 在
     * 回桌面时立刻浮出超级岛，而不是等下一次倒计时文本变化（分钟精度下
     * 最长可拖 1~2 分钟）。见 [Companion.ensureBackgroundFloatRefreshRegistered]。
     */
    fun refreshNotificationForIslandFloat() {
        try {
            if (!hasStartedForeground || !isServiceRunning) {
                return
            }
            val now = System.currentTimeMillis()
            val text = computeRemainingText(now)
            getSystemService(NotificationManager::class.java)
                ?.notify(NOTIFICATION_ID, buildNotification(text, resolveStageChrome(now)))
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
                hasStartedForeground = false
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

            courseName = sanitizeTextExtra(intent?.getStringExtra("courseName"))
            shortCourseNameRaw = sanitizeTextExtra(intent?.getStringExtra("shortName"))
            location = sanitizeTextExtra(intent?.getStringExtra("location"))
            teacher = sanitizeTextExtra(intent?.getStringExtra("teacher"))
            note = sanitizeTextExtra(intent?.getStringExtra("note"))
            startTimeText = sanitizeTextExtra(intent?.getStringExtra("startTime"))
            endTimeText = sanitizeTextExtra(intent?.getStringExtra("endTime"))
            nextName = sanitizeTextExtra(intent?.getStringExtra("nextName"))
            autoDismissAfterStartMinutes = intent?.getIntExtra("autoDismissAfterStartMinutes", 0) ?: 0
            activityStage = intent?.getStringExtra("stage").orEmpty()
            endSecondsCountdownThreshold =
                intent?.getIntExtra("endSecondsCountdownThreshold", 60) ?: 60
            showCountdown = intent?.getBooleanExtra("showCountdown", true) ?: true
            countdownTextStyle = intent?.getStringExtra("countdownTextStyle") ?: "smart"
            showStageText = intent?.getBooleanExtra("showStageText", true) ?: true
            showCourseNameInIsland = intent?.getBooleanExtra("showCourseNameInIsland", true) ?: true
            showLocationInIsland = intent?.getBooleanExtra("showLocationInIsland", true) ?: true
            useShortNameInIsland = intent?.getBooleanExtra("useShortNameInIsland", false) ?: false
            hidePrefixText = intent?.getBooleanExtra("hidePrefixText", false) ?: false
            duringClassTimeDisplayMode =
                intent?.getStringExtra("duringClassTimeDisplayMode") ?: "nearest"
            enableMiuiIslandLabelImage =
                intent?.getBooleanExtra("enableMiuiIslandLabelImage", false) ?: false
            miuiIslandLabelStyle = intent?.getStringExtra("miuiIslandLabelStyle") ?: "text_only"
            miuiIslandLabelContent =
                intent?.getStringExtra("miuiIslandLabelContent") ?: "course_name"
            miuiIslandLabelFontColor =
                intent?.getStringExtra("miuiIslandLabelFontColor") ?: "#FFFFFF"
            miuiIslandLabelFontWeight =
                intent?.getStringExtra("miuiIslandLabelFontWeight") ?: "bold"
            miuiIslandLabelRenderQuality =
                intent?.getStringExtra("miuiIslandLabelRenderQuality") ?: "standard"
            miuiIslandLabelFontSize =
                intent?.getFloatExtra("miuiIslandLabelFontSize", 14f) ?: 14f
            miuiIslandLabelOffsetX =
                intent?.getFloatExtra("miuiIslandLabelOffsetX", 0f) ?: 0f
            miuiIslandLabelOffsetY =
                intent?.getFloatExtra("miuiIslandLabelOffsetY", 0f) ?: 0f
            miuiIslandLabelLogoPath =
                intent?.getStringExtra("miuiIslandLabelLogoPath")?.takeIf { it.isNotBlank() }
            miuiIslandLabelLogoCornerRadius =
                intent?.getFloatExtra("miuiIslandLabelLogoCornerRadius", 8f) ?: 8f
            miuiIslandExpandedIconMode =
                intent?.getStringExtra("miuiIslandExpandedIconMode") ?: "app_icon"
            miuiIslandExpandedIconPath =
                intent?.getStringExtra("miuiIslandExpandedIconPath")?.takeIf { it.isNotBlank() }
            expandedDetailFields = intent?.getStringArrayListExtra("expandedDetailFields")
            beforeClassLeadMillis =
                intent?.getLongExtra("beforeClassLeadMillis", 0L)
                    ?.coerceAtLeast(0L)
                    ?: 0L
            endReminderLeadMillis =
                intent?.getLongExtra("endReminderLeadMillis", 600_000L)
                    ?.coerceAtLeast(0L)
                    ?: 600_000L
            liveClassReminderStartMinutes =
                intent?.getIntExtra("liveClassReminderStartMinutes", 0)?.coerceAtLeast(0) ?: 0
            enableBeforeClass = intent?.getBooleanExtra("enableBeforeClass", true) ?: true
            enableDuringClass = intent?.getBooleanExtra("enableDuringClass", true) ?: true
            enableBeforeEnd = intent?.getBooleanExtra("enableBeforeEnd", true) ?: true
            promoteDuringClass = intent?.getBooleanExtra("promoteDuringClass", true) ?: true
            showNotificationDuringClass =
                intent?.getBooleanExtra("showNotificationDuringClass", true) ?: true
            beforeClassQuickAction =
                intent?.getStringExtra("beforeClassQuickAction") ?: "none"
            quickActionAutoLeadMillis =
                intent?.getLongExtra("quickActionAutoLeadMillis", 0L) ?: 0L
            validateAgainstSchedule =
                intent?.getBooleanExtra("validateAgainstSchedule", true) ?: true
            progressBreakOffsetsMillis =
                intent?.getLongArrayExtra("progressBreakOffsetsMillis") ?: longArrayOf()
            progressMilestoneLabels =
                intent?.getStringArrayListExtra("progressMilestoneLabels")
                    ?.map { localizeLiveMilestoneLabel(this, it) }
                    ?: emptyList()
            progressMilestoneTimeTexts =
                intent?.getStringArrayListExtra("progressMilestoneTimeTexts") ?: emptyList()
            startAtMillis =
                intent?.getLongExtra("startAtMillis", 0L)?.takeIf { it > 0L }
                    ?: buildCourseTimeMillis(startTimeText)
                    ?: System.currentTimeMillis()
            endAtMillis =
                intent?.getLongExtra("endAtMillis", 0L)?.takeIf { it > 0L }
                    ?: buildCourseTimeMillis(endTimeText)
                    ?: startAtMillis

            lastRemainingText = "-1"
            lastProgressUnits = -1
            lastCriticalTimeText = ""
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
            val startedLogSignature = "$courseName|$activityStage|$startAtMillis"
            if (!wasRunning || startedLogSignature != lastStartedLogSignature) {
                UmengDiagnosticReporter.record(
                    context = applicationContext,
                    category = "live_update_service_started",
                    message = DiagnosticLogMessages.LIVE_UPDATE_SERVICE_STARTED,
                    extras = mapOf(
                        "courseName" to courseName,
                    "stage" to activityStage,
                    "startAtMillis" to startAtMillis,
                    "endAtMillis" to endAtMillis,
                    "enableBeforeClass" to enableBeforeClass,
                    "enableDuringClass" to enableDuringClass,
                    "enableBeforeEnd" to enableBeforeEnd,
                    "promoteDuringClass" to promoteDuringClass,
                    "showNotificationDuringClass" to showNotificationDuringClass,
                    "showCourseNameInIsland" to showCourseNameInIsland,
                    "showLocationInIsland" to showLocationInIsland,
                    "enableMiuiIslandLabelImage" to enableMiuiIslandLabelImage,
                    "miuiIslandLabelFontSize" to miuiIslandLabelFontSize,
                    "miuiIslandLabelOffsetX" to miuiIslandLabelOffsetX,
                    "miuiIslandLabelOffsetY" to miuiIslandLabelOffsetY,
                    "hasMiuiIslandLabelLogoPath" to (!miuiIslandLabelLogoPath.isNullOrBlank()),
                    "miuiIslandLabelLogoCornerRadius" to miuiIslandLabelLogoCornerRadius,
                    "miuiIslandExpandedIconMode" to miuiIslandExpandedIconMode,
                    ),
                )
                lastStartedLogSignature = startedLogSignature
            }

            val startNow = System.currentTimeMillis()
            val initialText = computeRemainingText(startNow)
            lastRemainingText = initialText
            updateForegroundNotification(buildNotification(initialText, resolveStageChrome(startNow)))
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
                    "courseName" to courseName,
                    "stage" to activityStage,
                )
            )
            if (hasStartedForeground) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } else {
                    @Suppress("DEPRECATION")
                    stopForeground(true)
                }
                hasStartedForeground = false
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
        if (hasStartedForeground) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
            hasStartedForeground = false
        }
        if (validateAgainstSchedule) {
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
                "courseName" to courseName,
                "stage" to activityStage,
                "keepAliveExperimentEnabled" to keepAliveExperimentEnabled,
                "hideFromRecentsEnabled" to isHideFromRecentsEnabled(),
                "keepAliveAccessibilityEnabled" to keepAliveAccessibilityEnabled,
            )
        )
        val outcome = LiveUpdateScheduler.rescheduleDetailed(
            applicationContext,
            allowImmediateStart = true,
            stopStaleSessions = validateAgainstSchedule,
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
                        "courseName" to courseName,
                        "stage" to activityStage,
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
        ensureNotificationChannel()
        if (hasStartedForeground) {
            return
        }

        val bootstrapTitle = intent?.getStringExtra("courseName")
            ?.takeIf { it.isNotBlank() }
            ?.let { getString(R.string.notification_course_reminder_title, it) }
            ?: getString(R.string.app_display_name)
        val notification = buildBootstrapNotification(bootstrapTitle)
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
        hasStartedForeground = true
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }

        val manager = getSystemService(NotificationManager::class.java) ?: return
        // 清理老版本低优先级渠道，避免系统通知设置页残留两套重名渠道
        try {
            manager.deleteNotificationChannel(OLD_CHANNEL_ID)
        } catch (e: Exception) {
            Log.w(TAG, "delete old live update channel failed", e)
        }

        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_live_update_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.notification_channel_live_update_desc)
            setShowBadge(true)
            setBypassDnd(true)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildBootstrapNotification(title: String): Notification {
        val builder = Notification.Builder(this, CHANNEL_ID)

        return builder
            .setContentTitle(title)
            .setContentText(getString(R.string.notification_preparing_reminder))
            .setSmallIcon(R.drawable.ic_course)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
    }

    private fun updateForegroundNotification(notification: Notification) {
        if (!hasStartedForeground) {
            startForeground(NOTIFICATION_ID, notification)
            hasStartedForeground = true
            return
        }

        getSystemService(NotificationManager::class.java)
            ?.notify(NOTIFICATION_ID, notification)
            ?: startForeground(NOTIFICATION_ID, notification)
    }

    private fun buildBeforeClassQuickActions(): List<Notification.Action> {
        val buttons = currentQuickActionButtons()
        val actions = mutableListOf<Notification.Action>()
        if (buttons.silentEnable) {
            actions += buildQuickActionNotificationAction(
                ACTION_ENABLE_SILENT_MODE,
                getString(R.string.action_enable_silent),
            )
        }
        if (buttons.silentCancel) {
            actions += buildQuickActionNotificationAction(
                ACTION_CANCEL_SILENT_MODE,
                getString(R.string.action_cancel_silent),
            )
        }
        // 「仅允许优先通知」档复用同一组开关位，但点的不是完全勿扰：
        // intent 与文案都要跟着配置走，否则用户选了优先档却被静默改成完全勿扰。
        val priorityOnly =
            beforeClassQuickAction == BeforeClassQuickActionRestore.ACTION_PRIORITY_ONLY
        if (buttons.dndEnable) {
            actions += buildQuickActionNotificationAction(
                if (priorityOnly) ACTION_ENABLE_PRIORITY_ONLY else ACTION_ENABLE_DO_NOT_DISTURB,
                getString(
                    if (priorityOnly) R.string.action_enable_priority_only
                    else R.string.action_enable_dnd,
                ),
            )
        }
        if (buttons.dndCancel) {
            actions += buildQuickActionNotificationAction(
                ACTION_CANCEL_DO_NOT_DISTURB,
                getString(
                    if (priorityOnly) R.string.action_cancel_priority_only
                    else R.string.action_cancel_dnd,
                ),
            )
        }
        return actions
    }

    private fun buildQuickActionNotificationAction(
        intentAction: String,
        label: String,
    ): Notification.Action {
        val pendingIntent = PendingIntent.getService(
            this,
            intentAction.hashCode(),
            Intent(this, LiveUpdateService::class.java).apply {
                this.action = intentAction
                putExtra("endAtMillis", endAtMillis)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_notification),
            label,
            pendingIntent,
        ).build()
    }

    private fun currentQuickActionButtons(): BeforeClassQuickActionButtons {
        if (beforeClassQuickAction == BeforeClassQuickActionRestore.ACTION_NONE) {
            return BeforeClassQuickActionButtons()
        }
        return beforeClassQuickActionButtons(
            action = beforeClassQuickAction,
            silentCurrentlyActive =
                BeforeClassQuickActionRestore.isSilentModeActive(applicationContext),
            dndCurrentlyActive =
                BeforeClassQuickActionRestore.isDoNotDisturbModeActive(applicationContext),
        )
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
        BeforeClassQuickActionRestore.markTriggerHandled(applicationContext, startAtMillis)
        UmengDiagnosticReporter.record(
            context = applicationContext,
            category = "live_update_before_class_quick_action",
            message = DiagnosticLogMessages.LIVE_UPDATE_BEFORE_CLASS_QUICK_ACTION,
            extras = mapOf(
                "action" to "cancel_$quickAction",
                "applied" to applied,
                "courseName" to courseName,
                "stage" to activityStage,
            )
        )
        refreshQuickActionNotification()
    }

    /** 通知按钮跟随真实铃声/勿扰状态；状态翻转后立即重建通知并更新缓存签名。 */
    private fun refreshQuickActionNotification() {
        if (hasStartedForeground) {
            val now = System.currentTimeMillis()
            updateForegroundNotification(
                buildNotification(computeRemainingText(now), resolveStageChrome(now))
            )
        }
        lastQuickActionState = currentQuickActionButtons().toString()
    }

    private fun buildDismissStatusBarAction(): Notification.Action {
        val pendingIntent = PendingIntent.getService(
            this,
            ACTION_DISMISS_STATUS_BAR_STAGE.hashCode(),
            Intent(this, LiveUpdateService::class.java).apply {
                action = ACTION_DISMISS_STATUS_BAR_STAGE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
            getString(R.string.action_close),
            pendingIntent,
        ).build()
    }

    private fun handleBeforeClassQuickAction(action: String) {
        val restoreAtMillis = endAtMillis.takeIf { it > 0L }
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
            startAtMillis,
        )
        UmengDiagnosticReporter.record(
            context = applicationContext,
            category = "live_update_before_class_quick_action",
            message = DiagnosticLogMessages.LIVE_UPDATE_BEFORE_CLASS_QUICK_ACTION,
            extras = mapOf(
                "action" to action,
                "applied" to applied,
                "courseName" to courseName,
                "stage" to activityStage,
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
                leadMillis = quickActionAutoLeadMillis,
                action = beforeClassQuickAction,
                startAtMillis = startAtMillis,
                nowMillis = nowMillis,
            )
        ) {
            return
        }
        BeforeClassQuickActionRestore.applyAutoQuickAction(
            context = applicationContext,
            action = beforeClassQuickAction,
            triggerKeyMillis = startAtMillis,
            restoreAtMillis = endAtMillis,
        )
    }

    private fun dismissStatusBarStage() {
        markServiceStopped(getString(R.string.stop_status_bar_dismissed))
        UmengDiagnosticReporter.record(
            context = applicationContext,
            category = "live_update_status_bar_dismissed",
            message = DiagnosticLogMessages.LIVE_UPDATE_STATUS_BAR_DISMISSED,
            extras = mapOf(
                "courseName" to courseName,
                "stage" to activityStage,
            )
        )
        stopTicker()
        if (hasStartedForeground) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
            hasStartedForeground = false
        }
        stopSelf()
    }

    private fun readQuickActionTimingExtra(intent: Intent?) {
        val restoreAtMillis = intent?.getLongExtra("endAtMillis", 0L) ?: 0L
        if (restoreAtMillis > 0L) {
            endAtMillis = restoreAtMillis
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

    private fun hasCompleteLivePayload(intent: Intent?): Boolean {
        if (intent == null) {
            return false
        }
        val courseName = intent.getStringExtra("courseName")
        val stage = intent.getStringExtra("stage")
        val startAtMillis = intent.getLongExtra("startAtMillis", 0L)
        val endAtMillis = intent.getLongExtra("endAtMillis", 0L)
        return !courseName.isNullOrBlank() &&
            !stage.isNullOrBlank() &&
            startAtMillis > 0L &&
            endAtMillis > 0L &&
            endAtMillis >= startAtMillis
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
                if (validateAgainstSchedule &&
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
                val stageChrome = resolveStageChrome(now)
                val stage = stageChrome.stage
                if (autoDismissAfterStartMinutes > 0 &&
                    now >= startAtMillis + autoDismissAfterStartMinutes * 60_000L
                ) {
                    when (LiveUpdateScheduler.rescheduleDetailed(
                        applicationContext,
                        allowImmediateStart = true,
                        stopStaleSessions = validateAgainstSchedule,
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
                        stopStaleSessions = validateAgainstSchedule,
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
                        stopStaleSessions = validateAgainstSchedule,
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

                if (now >= endAtMillis + 30_000L) { // Auto-remove 30s after class end, especially for tests.
                    when (LiveUpdateScheduler.rescheduleDetailed(
                        applicationContext,
                        allowImmediateStart = true,
                        stopStaleSessions = validateAgainstSchedule,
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
                val currentText = computeRemainingText(now)
                val currentDuringClassProgress = if (stage == "duringClass") {
                    buildDuringClassProgress(now)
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
                val currentQuickActionState = currentQuickActionButtons().toString()
                val currentSignature = NotificationContentSignature(
                    remainingText = currentText,
                    criticalTimeText = currentCriticalTimeText,
                    quickActionState = currentQuickActionState,
                    progressUnits = currentProgress,
                )
                val previousSignature = NotificationContentSignature(
                    remainingText = lastRemainingText,
                    criticalTimeText = lastCriticalTimeText,
                    quickActionState = lastQuickActionState,
                    progressUnits = lastProgressUnits,
                )
                // 内容签名去抖：四字段与上次发出去的完全一致就不重发
                //（用户报的 95.8% 空发即在此处被挡掉）。判据在 NotificationDedupe，可 JVM 直测。
                if (NotificationDedupe.shouldPost(previous = previousSignature, next = currentSignature)) {
                    lastRemainingText = currentText
                    lastProgressUnits = currentProgress
                    lastCriticalTimeText = currentCriticalTimeText
                    lastQuickActionState = currentQuickActionState
                    getSystemService(NotificationManager::class.java)
                        ?.notify(NOTIFICATION_ID, buildNotification(currentText, stageChrome))
                }

                handler.postDelayed(
                    this,
                    computeNextTickDelayMillis(now, stage, currentDuringClassProgress, promotedFormActive),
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

    /**
     * 「这条通知实际会不会上岛」的**权威判定**（与诊断页 `isActuallyPromotable` 同源）。
     *
     * 小米 HyperOS 的焦点通知由 `miui.focus.param` 决定能否上岛，**不看 SDK**；
     * 上一版只查 `canPostPromotedNotificationsCompat`（SDK>=36+授权），于是小米设备上
     * 策略判「非 promoted」而通知实际已上岛 ⇒ 启用走字 ⇒ **岛内逐秒文本被冻结**。
     *
     * 构建通知时拿不到通知本体（`hasPromotableCharacteristics` 需要 Notification 对象），
     * 所以这里取**保守上界**：只要「可能上岛」就按上岛处理。误判为「会走岛」的代价是
     * 少省电；误判为「不走岛」的代价是岛观感冻结 —— 后者是红线，不能赌。
     */
    /** 同一次求值里得到的「阶段 + 是否要求上岛 + 是否真会上岛」，供 ticker 与通知构建共用。 */
    private data class StageChrome(
        val now: Long,
        val stage: String?,
        val shouldPromote: Boolean,
        val promotedFormActive: Boolean,
    )

    /**
     * 每轮循环**只调一次**：把 `stage` / `shouldPromote` / `promotedFormActive` 收成单份结果，
     * ticker 的 tick 间隔与 `buildNotification` 消费同一份 —— 避免「两处各判、状态翻转的窄窗口
     * 里岛形态 + 60 秒心跳同时成立」（上岛设备被降频 = 冻岛，红线）。
     */
    private fun resolveStageChrome(now: Long): StageChrome {
        val stage = resolveStage(now)
        val shouldPromote = when {
            stage == "duringClassStatusBar" -> false
            stage == "duringClass" -> promoteDuringClass
            else -> true
        }
        return StageChrome(
            now = now,
            stage = stage,
            shouldPromote = shouldPromote,
            promotedFormActive = computedPromotedFormActive(stage, shouldPromote),
        )
    }

    private fun computedPromotedFormActive(stage: String?, shouldPromote: Boolean): Boolean =
        PromotedFormPolicy.isPromotedFormActive(
            stage = stage,
            shouldPromote = shouldPromote,
            isXiaomiFocusCapable = isXiaomiFocusCapable(),
            sdkInt = Build.VERSION.SDK_INT,
            notificationsAllowed = areNotificationsEnabledCompat(this),
            channelEnabled = isLiveUpdateChannelEnabledCompat(this),
            canPostPromoted = canPostPromotedNotificationsCompat(this),
        )

    private fun computeRemainingText(now: Long): String {
        val stage = resolveStage(now)
        val timeUntilEnd = endAtMillis - now

        val prefixTextStart = if (hidePrefixText) "" else getString(R.string.prefix_until_class_start)
        val prefixTextEnd = if (hidePrefixText) "" else getString(R.string.prefix_until_class_end)

        return if (!showCountdown) {
            ""
        } else {
            when (stage) {
                "beforeClass" -> {
                    val timeUntilStart = (startAtMillis - now).coerceAtLeast(0L)
                    "${prefixTextStart}${formatCountdownDuration(
                        durationMillis = timeUntilStart,
                        secondsThresholdMillis = 60_000L,
                    )}"
                }
                "beforeEnd" -> {
                    "${prefixTextEnd}${formatCountdownDuration(
                        durationMillis = timeUntilEnd,
                        secondsThresholdMillis = endSecondsCountdownThreshold * 1000L,
                    )}"
                }
                "duringClass",
                "duringClassStatusBar" -> getString(R.string.stage_in_class)
                else -> ""
            }
        }
    }

    private fun resolveStage(now: Long): String? {
        // P1-13：算法唯一一份在 `app/LiveUpdateStageLogic`，调度侧同一份。
        // 服务侧没有「连堂课屏蔽点」概念 ⇒ blockedUntil 传 null（**行为差异保留**，
        // 是否让服务也吃屏蔽点属用户可见的阶段变化，留后续真机专项）。
        // beforeClassLeadMillis > 0 才是窗口；0 = 调用方没给窗口，信任 start ⇒ 传 null。
        return LiveUpdateStageLogic.resolveStage(
            nowMillis = now,
            startAtMillis = startAtMillis,
            endAtMillis = endAtMillis,
            blockedUntilMillis = null,
            beforeClassLeadMillis = beforeClassLeadMillis.takeIf { it > 0L },
            liveClassReminderStartMinutes = liveClassReminderStartMinutes,
            endReminderLeadMillis = endReminderLeadMillis,
            enableBeforeClass = enableBeforeClass,
            enableDuringClass = enableDuringClass,
            enableBeforeEnd = enableBeforeEnd,
            promoteDuringClass = promoteDuringClass,
            showDuringClassNotification = showNotificationDuringClass,
        )
    }

    private fun isXiaomiFamilyDevice(): Boolean {
        val brand = Build.BRAND.lowercase()
        val manufacturer = Build.MANUFACTURER.lowercase()
        return manufacturer.contains("xiaomi") ||
            brand.contains("xiaomi") ||
            brand.contains("redmi") ||
            brand.contains("poco")
    }

    private var xiaomiFocusCapableCache: Boolean? = null
    private var xiaomiFocusCapableCheckedAt = 0L

    /**
     * 小米系且 ROM 真支持焦点通知（R19）。只判品牌会把 MIUI 12–14 / 精简 ROM / 关了焦点通知
     * 的机器也算成「会上岛」⇒ 逐秒 notify 只换来一条普通通知。`miui.focus.param` 照发，
     * 只有「是否按上岛节奏逐秒刷新」与自检结论看这里。
     */
    private fun isXiaomiFocusCapable(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        val cached = xiaomiFocusCapableCache
        if (cached != null && now - xiaomiFocusCapableCheckedAt < XIAOMI_FOCUS_CAPABILITY_TTL_MILLIS) {
            return cached
        }
        return isXiaomiFocusCapableCompat(this).also {
            xiaomiFocusCapableCache = it
            xiaomiFocusCapableCheckedAt = now
        }
    }

    /**
     * 设备是否具备承载「左侧自定义图标位」的系统能力。
     *
     * 两条承载路径：
     * 1. 小米系：超级岛左侧槽位由 miui.focus.param 与 smallIcon 共同驱动；
     * 2. 原生 Live Updates（Android 16 / SDK 36，OPPO ColorOS 15+ 等）：
     *    胶囊左侧同样取通知 smallIcon，只要系统放行 promoted 即可展示自定义位图。
     *
     * 注意：这里只判断「系统是否可能承载」，最终能否上岛仍由
     * canPostPromotedNotifications() / hasPromotableCharacteristics() 等运行时条件决定。
     */
    private fun supportsIslandLabelImage(): Boolean {
        if (isXiaomiFamilyDevice()) {
            return true
        }
        return Build.VERSION.SDK_INT >= 36 && canPostPromotedNotificationsCompat(this)
    }

    /**
     * 原生 Live Updates（非小米）的岛左侧槽位比小米窄，位图过宽会被系统裁切。
     * 这里给出按承载方区分的位图宽度上限。
     */
    private fun islandLabelMaxWidthDp(includeAppIcon: Boolean): Float {
        if (isXiaomiFamilyDevice()) {
            return if (includeAppIcon) 132f else 112f
        }
        // 原生岛槽位紧凑，收敛到约 72dp，避免课程名被硬裁。
        return if (includeAppIcon) 96f else 72f
    }

    private fun dp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

    private fun resolveIslandLabelBitmap(text: String): Bitmap? {
        if (!enableMiuiIslandLabelImage || !supportsIslandLabelImage() || text.isBlank()) {
            return null
        }

        val cacheKey = listOf(
            text,
            miuiIslandLabelStyle,
            miuiIslandLabelFontColor,
            miuiIslandLabelFontWeight,
            miuiIslandLabelRenderQuality,
            miuiIslandLabelFontSize.toString(),
            miuiIslandLabelOffsetX.toString(),
            miuiIslandLabelOffsetY.toString(),
            miuiIslandLabelLogoPath.orEmpty(),
            miuiIslandLabelLogoCornerRadius.toString(),
        ).joinToString("|")
        if (cacheKey == cachedIslandBitmapKey && cachedIslandBitmap != null) {
            return cachedIslandBitmap
        }

        val bitmap = buildIslandLabelBitmap(
            text = text,
            includeAppIcon = miuiIslandLabelStyle == "icon_and_text",
            customIconPath = miuiIslandLabelLogoPath,
            customIconCornerRadiusDp = miuiIslandLabelLogoCornerRadius,
            fontColorHex = miuiIslandLabelFontColor,
            fontWeight = miuiIslandLabelFontWeight,
            renderQuality = miuiIslandLabelRenderQuality,
            fontSizeSp = miuiIslandLabelFontSize,
            offsetXDp = miuiIslandLabelOffsetX,
            offsetYDp = miuiIslandLabelOffsetY,
        )
        cachedIslandBitmapKey = cacheKey
        cachedIslandBitmap = bitmap
        return bitmap
    }

    private fun buildIslandLabelBitmap(
        text: String,
        includeAppIcon: Boolean,
        customIconPath: String?,
        customIconCornerRadiusDp: Float,
        fontColorHex: String,
        fontWeight: String,
        renderQuality: String,
        fontSizeSp: Float,
        offsetXDp: Float,
        offsetYDp: Float,
    ): Bitmap? {
        val resolvedFontSizeSp = fontSizeSp.coerceIn(1f, 32f)
        val renderScale = when (renderQuality) {
            "high" -> 3f
            "ultra" -> 4f
            else -> 2f
        }
        val textColor = parseColorHexOrDefault(fontColorHex, 0xFFFFFFFF.toInt())
        val typeface = resolveIslandLabelTypeface(fontWeight)
        val baseTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textSize = sp(resolvedFontSizeSp)
            this.typeface = typeface
            // 粗细档位说明：真实 Typeface 的 BOLD 样式对拉丁字形有效，
            // 但中文字形走系统回退字体（MiSans 等），样式请求常不生效，
            // 可见的加粗主要依赖 isFakeBoldText 描边实现，故 bold 档必须保留。
            isFakeBoldText = fontWeight == "bold"
            isSubpixelText = true
            isLinearText = true
        }
        val iconSizeDp = if (includeAppIcon) 24f else 0f
        val iconGapDp = if (includeAppIcon) 3f else 0f
        val horizontalPaddingDp = if (includeAppIcon) 3f else 0.75f
        val verticalPaddingDp = 0.5f
        val maxWidthDp = islandLabelMaxWidthDp(includeAppIcon)
        val maxTextWidthPx = dp(
            maxWidthDp - horizontalPaddingDp * 2f - iconSizeDp - iconGapDp
        ).coerceAtLeast(dp(28f))

        var fittedSizeSp = resolvedFontSizeSp
        while (fittedSizeSp > 1f) {
            baseTextPaint.textSize = sp(fittedSizeSp)
            if (baseTextPaint.measureText(text) <= maxTextWidthPx) {
                break
            }
            fittedSizeSp -= 1f
        }

        // 清晰度修正（在保留字重档位可见性的前提下）：
        // 1) bold 档保留 isFakeBoldText——中文字形走系统回退字体，
        //    真实 Bold 样式请求常不生效，假粗体是“粗”的唯一可靠来源；
        // 2) 去掉 setShadowLayer 文字投影——半透明阴影经系统缩小后
        //    晕成灰色光晕包住笔画，是小字观感“完全模糊”的主要来源；
        // 3) 字号取整到整数物理像素，避免轮廓被分数像素缩放软化。
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textSize = Math.round(sp(fittedSizeSp) * renderScale).toFloat()
            this.typeface = typeface
            isFakeBoldText = fontWeight == "bold"
            isSubpixelText = true
            isLinearText = true
        }

        val displayText = if (baseTextPaint.measureText(text) <= maxTextWidthPx) {
            text
        } else {
            TextUtils.ellipsize(
                text,
                baseTextPaint,
                maxTextWidthPx,
                TextUtils.TruncateAt.END
            ).toString()
        }

        val glyphBounds = Rect()
        textPaint.getTextBounds(displayText, 0, displayText.length, glyphBounds)
        val textWidthPx = textPaint.measureText(displayText)
        val textHeightPx = glyphBounds.height().toFloat().coerceAtLeast(sp(1f) * renderScale)
        val iconSizePx = (dp(iconSizeDp) * renderScale).toInt()
        val iconGapPx = dp(iconGapDp) * renderScale
        val horizontalPaddingPx = dp(horizontalPaddingDp) * renderScale
        val verticalPaddingPx = dp(verticalPaddingDp) * renderScale
        val textOnlyMinHeightPx = dp(18f) * renderScale
        val clampedOffsetXDp = offsetXDp.coerceIn(-2f, 2f)
        val clampedOffsetYDp = offsetYDp.coerceIn(-2f, 2f)
        val horizontalOffsetPx = dp(clampedOffsetXDp) * renderScale
        val verticalOffsetPx = dp(clampedOffsetYDp) * renderScale

        val contentWidth = (
            horizontalPaddingPx * 2f +
                textWidthPx +
                if (includeAppIcon) iconSizePx + iconGapPx else 0f
            )
        val width = maxOf(
            ceil(contentWidth).toInt(),
            if (includeAppIcon) (dp(20f) * renderScale).toInt() else 1
        )
        val contentHeight = (
            verticalPaddingPx * 2f + maxOf(textHeightPx, iconSizePx.toFloat())
            )
        val height = maxOf(
            contentHeight,
            if (includeAppIcon) sp(1f) * renderScale else textOnlyMinHeightPx
        ).toInt()
        if (width <= 0 || height <= 0) {
            return null
        }

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        var textStartX = horizontalPaddingPx
        val centerY = height / 2f

        if (includeAppIcon) {
            val iconTop = ((height - iconSizePx) / 2f).toInt()
            val customBitmap = customIconPath?.let {
                decodeSquareBitmap(it, iconSizePx.coerceAtLeast(1))
            }
            if (customBitmap != null) {
                drawRoundedBitmap(
                    canvas = canvas,
                    bitmap = customBitmap,
                    left = horizontalPaddingPx,
                    top = iconTop.toFloat(),
                    sizePx = iconSizePx.toFloat(),
                    cornerRadiusPx = (dp(customIconCornerRadiusDp.coerceIn(0f, 12f)) * renderScale)
                        .coerceAtMost(iconSizePx / 2f),
                )
            } else {
                val appIcon = packageManager.getApplicationIcon(packageName)
                appIcon.setBounds(
                    horizontalPaddingPx.toInt(),
                    iconTop,
                    horizontalPaddingPx.toInt() + iconSizePx,
                    iconTop + iconSizePx
                )
                appIcon.draw(canvas)
            }
            textStartX += iconSizePx + iconGapPx
        } else {
            textStartX = (
                (width - textWidthPx) / 2f + horizontalOffsetPx
            ).coerceIn(horizontalPaddingPx, width - horizontalPaddingPx - textWidthPx)
        }
        if (includeAppIcon) {
            textStartX = (
                textStartX + horizontalOffsetPx
            ).coerceIn(horizontalPaddingPx, width - horizontalPaddingPx - textWidthPx)
        }
        val baseline = centerY - (glyphBounds.top + glyphBounds.bottom) / 2f + verticalOffsetPx
        // 绘制坐标取整到整数物理像素，消除子像素抗锯齿造成的整体发蒙。
        canvas.drawText(
            displayText,
            Math.round(textStartX).toFloat(),
            Math.round(baseline).toFloat(),
            textPaint,
        )
        return bitmap
    }

    private fun drawRoundedBitmap(
        canvas: Canvas,
        bitmap: Bitmap,
        left: Float,
        top: Float,
        sizePx: Float,
        cornerRadiusPx: Float,
    ) {
        if (cornerRadiusPx <= 0f) {
            canvas.drawBitmap(bitmap, left, top, null)
            return
        }
        val rect = RectF(left, top, left + sizePx, top + sizePx)
        val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.shader = shader
            isFilterBitmap = true
        }
        canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, paint)
    }

    private fun parseColorHexOrDefault(colorHex: String?, fallback: Int): Int {
        val normalized = colorHex?.trim()?.removePrefix("#")?.takeIf { it.isNotBlank() } ?: return fallback
        return try {
            when (normalized.length) {
                6 -> (0xFF000000 or normalized.toLong(16)).toInt()
                8 -> normalized.toLong(16).toInt()
                else -> fallback
            }
        } catch (_: Exception) {
            fallback
        }
    }

    private fun resolveIslandLabelTypeface(fontWeight: String): Typeface {
        return when (fontWeight) {
            "regular" -> Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            "medium" -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            else -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
    }

    private fun buildMiuiFocusParam(
        title: String,
        /**
         * 超级岛标题下方的副标题槽：放阶段前缀（即将上课 / 即将下课 / 上课中）。
         *
         * 2026-11-15 用户口径：标题只放课名（原样、不截断），阶段文案挪到这里。
         * 空串 = 不显示副标题。
         */
        islandSubTitle: String,
        remainingText: String,
        timeRangeText: String,
        bodyContent: String,
        visibleLocation: String,
        stage: String?,
        classProgress: DuringClassProgress?,
        startAtMillis: Long,
        endAtMillis: Long,
        islandName: String,
        progressBreakOffsetsMillis: LongArray,
        progressMilestoneLabels: List<String>,
        progressMilestoneTimeTexts: List<String>,
    ): String? {
        if (!isXiaomiFamilyDevice()) {
            return null
        }

        return try {
            val extraInfo = JSONObject().apply {
                if (visibleLocation.isNotBlank()) put("location", visibleLocation)
                if (teacher.isNotBlank()) put("teacher", teacher)
                if (timeRangeText.isNotBlank()) put("time", timeRangeText)
                if (nextName.isNotBlank()) put("nextCourse", nextName)
            }

            // 摘要态：岛内容
            val paramIsland = buildIslandSummary(
                stage = stage,
                classProgress = classProgress,
                islandName = islandName,
                visibleLocation = visibleLocation,
                startAtMillis = startAtMillis,
                endAtMillis = endAtMillis,
                progressBreakOffsetsMillis = progressBreakOffsetsMillis,
                progressMilestoneLabels = progressMilestoneLabels,
                progressMilestoneTimeTexts = progressMilestoneTimeTexts,
            )

            val now = System.currentTimeMillis()
            val isBeforeClassCounting = stage == "beforeClass" && startAtMillis > now
            val isBeforeEndCounting = stage == "beforeEnd" && endAtMillis > now
            val isCountingDown = isBeforeClassCounting || isBeforeEndCounting
            val targetMillis = when {
                isBeforeClassCounting -> startAtMillis
                isBeforeEndCounting -> endAtMillis
                else -> 0L
            }

            val paramV2 = JSONObject().apply {
                put("protocol", 1)
                put("business", "class_schedule")
                put("updatable", true)
                put("enableFloat", true)
                put("islandFirstFloat", true)
                put("outEffectSrc", "outer_glow")
                put("reopen", "reopen")
                put("sequence", miuiSequenceCounter.incrementAndGet())
                put("ticker", title)
                put("aodTitle", islandName.ifBlank { title })
                // 展开态：焦点通知卡片
                put(
                    "baseInfo",
                    JSONObject().apply {
                        put("type", 2)
                        put("title", title)
                        put("content", bodyContent.ifBlank { remainingText })
                        // 阶段前缀（即将上课 / 即将下课 / 上课中）落在副标题槽：标题只放课名。
                        put("subTitle", islandSubTitle)
                        put("extraTitle", "")
                        put("specialTitle", "")
                        put("subContent", "")
                        put("picFunction", "")
                        put("showDivider", true)
                        put("showContentDivider", false)
                        put("colorTitle", "#111111")
                        put("colorTitleDark", "#ffffff")
                        put("colorContent", "#333333")
                        put("colorContentDark", "#cccccc")
                    }
                )
                put(
                    "picInfo",
                    JSONObject().apply {
                        put("type", 1)
                        put("pic", "")
                    }
                )
                put(
                    "hintInfo",
                    JSONObject().apply {
                        put("type", 2)
                        if (isCountingDown) {
                            put("content", when (stage) {
                                "beforeClass" -> getString(R.string.stage_before_class)
                                "beforeEnd" -> getString(R.string.stage_before_end)
                                else -> remainingText
                            })
                            put("title", "")
                            put(
                                "timerInfo",
                                JSONObject().apply {
                                    put("timerType", -1)
                                    put("timerWhen", targetMillis)
                                    put("timerTotal", 0L)
                                    put("timerSystemCurrent", now)
                                }
                            )
                        } else {
                            put("content", "")
                            put("title", remainingText.ifBlank {
                                when (stage) {
                                    "duringClass" -> getString(R.string.stage_in_class)
                                    else -> title
                                }
                            })
                            put(
                                "timerInfo",
                                JSONObject().apply {
                                    put("timerType", 0)
                                    put("timerWhen", 0L)
                                    put("timerTotal", 0L)
                                    put("timerSystemCurrent", 0L)
                                }
                            )
                        }
                        if (visibleLocation.isNotBlank()) {
                            put("subContent", getString(R.string.notification_location_label))
                            put("subTitle", visibleLocation)
                        }
                        put("colorContent", "#666666")
                        put("colorContentDark", "#aaaaaa")
                        put("colorTitle", "#222222")
                        put("colorTitleDark", "#eeeeee")
                        put("colorSubContent", "#666666")
                        put("colorSubContentDark", "#aaaaaa")
                        put("colorSubTitle", "#222222")
                        put("colorSubTitleDark", "#eeeeee")
                        put(
                            "actionInfo",
                            JSONObject().apply {
                                put("actionTitle", getString(R.string.notification_action_view_timetable))
                                put("actionIntentType", 1)
                                // 跳转目标统一走 [NotificationLaunchTarget]：正式包 / dev / perf
                                // 解析到 Compose 壳（Flutter 入口在这些包里已禁用 / 不再是启动页）。
                                // 壳不读页面参数，冷启动落在默认课表主屏（周视图或月视图），见该类注释。
                                // flags 与旧字符串一致：NEW_TASK | CLEAR_TOP（合并成 0x14000000）。
                                put(
                                    "actionIntent",
                                    NotificationLaunchTarget.intent(this@LiveUpdateService).apply {
                                        addFlags(
                                            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                                        )
                                    }.toUri(Intent.URI_INTENT_SCHEME)
                                )
                            }
                        )
                    }
                )
                if (extraInfo.length() > 0) {
                    put("extraInfo", extraInfo)
                }
                put("param_island", paramIsland)
            }

            JSONObject().apply {
                put("param_v2", paramV2)
            }.toString()
        } catch (e: Exception) {
            Log.w(TAG, DiagnosticLogMessages.LOG_BUILD_MIUI_FOCUS_PARAM_FAILED, e)
            null
        }
    }

    private fun buildIslandSummary(
        stage: String?,
        classProgress: DuringClassProgress?,
        islandName: String,
        visibleLocation: String,
        startAtMillis: Long,
        endAtMillis: Long,
        progressBreakOffsetsMillis: LongArray,
        progressMilestoneLabels: List<String>,
        progressMilestoneTimeTexts: List<String>,
    ): JSONObject {
        val totalMillis = (endAtMillis - startAtMillis).coerceAtLeast(1L)
        val now = System.currentTimeMillis()
        val elapsedMillis = (now - startAtMillis).coerceIn(0L, totalMillis)
        val progressPercent = classProgress?.progressPercent
            ?: ((elapsedMillis.toDouble() / totalMillis.toDouble()) * 100).toInt().coerceIn(0, 100)

        val islandContentText = when (stage) {
            "beforeClass" -> remainingTextForIsland(stage, startAtMillis, endAtMillis)
            "beforeEnd" -> remainingTextForIsland(stage, startAtMillis, endAtMillis)
            else -> classProgress?.compactDisplayText ?: getString(R.string.stage_in_class)
        }

        val isBeforeClassCounting = stage == "beforeClass" && startAtMillis > now
        val isBeforeEndCounting = stage == "beforeEnd" && endAtMillis > now

        val bigIslandArea = JSONObject().apply {
            put("templateNo", 2)

            // A 区：图文组件1
            val imageTextInfoLeft = JSONObject().apply {
                put("type", 1)
                put(
                    "textInfo",
                    JSONObject().apply {
                        put("title", islandName)
                        put("content", "")
                        put("showHighlightColor", false)
                        put("narrowFont", false)
                    }
                )
                // 上课中阶段显示环形进度
                if (stage == "duringClass" && classProgress != null) {
                    put(
                        "progressInfo",
                        JSONObject().apply {
                            put("progress", progressPercent)
                            put("colorReach", "#4CAF50")
                            put("colorUnReach", "#33FFFFFF")
                        }
                    )
                }
            }
            put("imageTextInfoLeft", imageTextInfoLeft)

            // B 区：
            if (isBeforeClassCounting) {
                put(
                    "sameWidthDigitInfo",
                    JSONObject().apply {
                        put("content", getString(R.string.island_digit_class_start))
                        put("showHighlightColor", false)
                        put(
                            "timerInfo",
                            JSONObject().apply {
                                put("timerType", -1)
                                put("timerWhen", startAtMillis)
                                put("timerTotal", 0L)
                                put("timerSystemCurrent", now)
                            }
                        )
                    }
                )
                put(
                    "textInfo",
                    JSONObject().apply {
                        put("frontTitle", "")
                        put("title", "")
                        put("content", "")
                        put("showHighlightColor", false)
                        put("narrowFont", false)
                    }
                )
            } else if (isBeforeEndCounting) {
                put(
                    "sameWidthDigitInfo",
                    JSONObject().apply {
                        put("content", getString(R.string.island_digit_class_end))
                        put("showHighlightColor", false)
                        put(
                            "timerInfo",
                            JSONObject().apply {
                                put("timerType", -1)
                                put("timerWhen", endAtMillis)
                                put("timerTotal", 0L)
                                put("timerSystemCurrent", now)
                            }
                        )
                    }
                )
                put(
                    "textInfo",
                    JSONObject().apply {
                        put("frontTitle", "")
                        put("title", "")
                        put("content", "")
                        put("showHighlightColor", false)
                        put("narrowFont", false)
                    }
                )
            } else if (stage == "duringClass" && classProgress != null) {
                // 上课中阶段显示线性进度+节点
                val milestonePoints = buildMilestonePoints(
                    progressBreakOffsetsMillis,
                    progressMilestoneLabels,
                    progressMilestoneTimeTexts,
                    totalMillis,
                )
                val progressTextInfo = JSONObject().apply {
                    put(
                        "progressInfo",
                        JSONObject().apply {
                            put("progress", progressPercent)
                            put("colorReach", "#4CAF50")
                            put("colorUnReach", "#33FFFFFF")
                            if (milestonePoints.isNotEmpty()) {
                                put("picMiddle", milestonePoints.first().picKey)
                            }
                        }
                    )
                    put(
                        "textInfo",
                        JSONObject().apply {
                            val nextMilestone = classProgress.nextMilestoneDisplayText
                            if (nextMilestone != null) {
                                put("title", nextMilestone)
                            } else {
                                put("title", classProgress.finalDismissDisplayText)
                            }
                        }
                    )
                }
                put("progressTextInfo", progressTextInfo)
            } else {
                put(
                    "textInfo",
                    JSONObject().apply {
                        put("frontTitle", "")
                        put("title", islandContentText)
                        put("content", "")
                        put("showHighlightColor", false)
                        put("narrowFont", false)
                    }
                )
            }
        }

        val smallIslandArea = JSONObject().apply {
            put(
                "picInfo",
                JSONObject().apply {
                    put("type", 1)
                    put("pic", "miui.focus.pic_small")
                    put("picDark", "miui.focus.pic_small_dark")
                }
            )
        }

        return JSONObject().apply {
            put("islandProperty", 1)
            put("islandTimeout", 3600)
            put("bigIslandArea", bigIslandArea)
            put("smallIslandArea", smallIslandArea)
        }
    }

    private fun remainingTextForIsland(
        stage: String?,
        startAtMillis: Long,
        endAtMillis: Long,
    ): String {
        val now = System.currentTimeMillis()
        return when (stage) {
            "beforeClass" -> {
                val remaining = startAtMillis - now
                if (remaining > 0) {
                    getString(R.string.remaining_until_class_start, formatCountdownDuration(remaining))
                } else {
                    getString(R.string.stage_before_class)
                }
            }
            "beforeEnd" -> {
                val remaining = endAtMillis - now
                if (remaining > 0) {
                    getString(R.string.remaining_until_class_end, formatCountdownDuration(remaining))
                } else {
                    getString(R.string.stage_before_end)
                }
            }
            else -> getString(R.string.stage_in_class)
        }
    }

    private data class MilestonePoint(
        val position: Int,
        val picKey: String,
    )

    private fun buildMilestonePoints(
        progressBreakOffsetsMillis: LongArray,
        progressMilestoneLabels: List<String>,
        progressMilestoneTimeTexts: List<String>,
        totalMillis: Long,
    ): List<MilestonePoint> {
        if (progressBreakOffsetsMillis.isEmpty() || totalMillis <= 0) return emptyList()
        val points = mutableListOf<MilestonePoint>()
        for (index in progressBreakOffsetsMillis.indices) {
            val offsetMillis = progressBreakOffsetsMillis[index]
            val position = ((offsetMillis.toDouble() / totalMillis.toDouble()) * 100)
                .toInt().coerceIn(1, 99)
            val label = progressMilestoneLabels.getOrNull(index) ?: continue
            points.add(MilestonePoint(position = position, picKey = "miui.focus.pic_milestone_$index"))
        }
        return points.distinctBy { it.position }.sortedBy { it.position }
    }

    private fun decodeSquareBitmap(path: String, targetSize: Int): Bitmap? {
        val resolvedTargetSize = targetSize.coerceAtLeast(1)
        // 先只读边界，再按目标尺寸取 2 的幂采样。
        // 原来直接 BitmapFactory.decodeFile(path)：超级岛的大图标是
        // dp(56)（≈96-168px）的一张小方图，却要先把用户相册里
        // 4000×3000 的原件（ARGB_8888 约 46MB）整张解进内存，
        // 而 computeNextTickDelayMillis 在课前/课末的一分钟里返回 1000L
        // （:2613），:2135 每次重建通知都会再解一遍 —— 主线程每秒一次全尺寸解码。
        // 解码失败（含 OOM 守卫返回 null）时 BitmapFactory 不抛异常，只返回 null，
        // 表现就是图标静默消失。
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = computeSquareBitmapSampleSize(
                bounds.outWidth,
                bounds.outHeight,
                resolvedTargetSize,
            )
        }
        val source = BitmapFactory.decodeFile(path, options) ?: return null
        val side = minOf(source.width, source.height)
        if (side <= 0) {
            source.recycle()
            return null
        }
        val offsetX = ((source.width - side) / 2).coerceAtLeast(0)
        val offsetY = ((source.height - side) / 2).coerceAtLeast(0)
        val cropped = Bitmap.createBitmap(source, offsetX, offsetY, side, side)
        if (cropped != source) {
            source.recycle()
        }
        if (cropped.width == resolvedTargetSize && cropped.height == resolvedTargetSize) {
            return cropped
        }
        val scaled = Bitmap.createScaledBitmap(
            cropped,
            resolvedTargetSize,
            resolvedTargetSize,
            true,
        )
        if (scaled != cropped) {
            cropped.recycle()
        }
        return scaled
    }

    private fun decodeExpandedIconBitmap(path: String): Bitmap? {
        val targetSize = dp(56f).toInt().coerceAtLeast(96)
        val cacheKey = "$path|$targetSize"
        // 与同文件 resolveIslandLabelBitmap 的 cacheKey 同款做法：
        // 每秒重建通知时不该反复解码同一张图。只留一份、按引用替换，
        // 不 recycle —— 旧图可能仍被已 posted 的通知引用着。
        // 与同文件 resolveIslandLabelBitmap 的守卫同款（:1310 的
        // `&& cachedIslandBitmap != null`）：**解码失败（null）不许进缓存**。
        // 只比 key 的话，一次瞬时失败（文件正被写入、解码器忙）会被钉成整个
        // Service 生命周期都没有大图标 —— 缓存命中时直接返回 null，连重试的机会
        // 都没有，用户看到的是通知大图标一直空着，直到杀进程重开。
        if (cachedExpandedIconKey == cacheKey && cachedExpandedIconBitmap != null) {
            return cachedExpandedIconBitmap
        }
        val bitmap = decodeSquareBitmap(path, targetSize)
        cachedExpandedIconKey = cacheKey
        cachedExpandedIconBitmap = bitmap
        return bitmap
    }

    private fun applyExpandedLargeIcon(builder: Notification.Builder) {
        when (miuiIslandExpandedIconMode) {
            "hidden" -> return
            "custom_image" -> {
                val path = miuiIslandExpandedIconPath ?: return
                decodeExpandedIconBitmap(path)?.let(builder::setLargeIcon)
            }
            else -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    builder.setLargeIcon(Icon.createWithResource(this, R.mipmap.ic_launcher))
                }
            }
        }
    }

    /**
     * 展开通知的详情行构建器：按 [order] 逐个字段输出已格式化的行。
     * [order] 由调用方在 [expandedDetailFields] 为空时补默认顺序传入；
     * 字段值空缺时自动跳过，空的 order 即「全部隐藏」。
     *
     * 每行都套上字段名前缀（`简称:` / `状态:` / `时间:` / `地点:` / `教师:` /
     * `下一节:` / `备注:` / `下一节点:` / `整节下课:`），与设置页「展开态预览」
     * `liveExpandedDetailLine*` 文案一一对应。**只有 stage 行例外**：它取
     * 阶段词原文（即将上课 / 上课中 / 下课提醒），历史如此，预览同规则。
     *
     * 注意：[R.string.label_location] 是地点，[R.string.detail_location] 不存在。
     */
    private fun expandedDetailLineList(
        order: List<String>,
        stageTitle: String?,
        shortNameLabel: String?,
        progressNextText: String?,
        progressFinalText: String?,
        showProgressBlock: Boolean,
        statusText: String?,
        timeRangeText: String,
        locationText: String,
        teacherText: String,
        nextText: String,
        noteText: String,
    ): List<String> {
        val lines = mutableListOf<String>()
        for (key in order) {
            when (key) {
                "stage" -> stageTitle?.takeIf { it.isNotBlank() }?.let(lines::add)
                "shortName" -> shortNameLabel?.takeIf { it.isNotBlank() }?.let {
                    lines.add(getString(R.string.detail_short_name, it))
                }
                "progress" -> {
                    if (showProgressBlock) {
                        progressNextText?.takeIf { it.isNotBlank() }?.let {
                            lines.add(getString(R.string.detail_next_milestone, it))
                        }
                        progressFinalText?.takeIf { it.isNotBlank() }?.let {
                            lines.add(getString(R.string.detail_final_dismiss, it))
                        }
                    }
                }
                "status" -> statusText?.takeIf { it.isNotBlank() }?.let {
                    lines.add(getString(R.string.detail_status, it))
                }
                "time" -> timeRangeText.takeIf { it.isNotBlank() }?.let {
                    lines.add(getString(R.string.detail_time, it))
                }
                "location" -> locationText.takeIf { it.isNotBlank() }?.let {
                    lines.add(getString(R.string.label_location, it))
                }
                "teacher" -> teacherText.takeIf { it.isNotBlank() }?.let {
                    lines.add(getString(R.string.detail_teacher, it))
                }
                "next" -> nextText.takeIf { it.isNotBlank() }?.let {
                    lines.add(getString(R.string.detail_next_course, it))
                }
                "note" -> noteText.takeIf { it.isNotBlank() }?.let {
                    lines.add(getString(R.string.detail_note, it))
                }
            }
        }
        return lines
    }

    private fun buildRoundedLauncherIcon(targetSizePx: Int, cornerRadiusPx: Float): Icon? {
        val size = targetSizePx.coerceAtLeast(1)
        return try {
            val drawable = packageManager.getApplicationIcon(packageName)
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val clipPath = Path().apply {
                addRoundRect(
                    RectF(0f, 0f, size.toFloat(), size.toFloat()),
                    cornerRadiusPx,
                    cornerRadiusPx,
                    Path.Direction.CW
                )
            }
            canvas.save()
            canvas.clipPath(clipPath)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
            canvas.restore()
            Icon.createWithBitmap(bitmap)
        } catch (e: Exception) {
            Log.w(TAG, DiagnosticLogMessages.LOG_BUILD_ROUNDED_LAUNCHER_ICON_FAILED, e)
            null
        }
    }

    /**
     * 展开详情默认行序兜底（非提升态）。
     *
     * [expandedDetailFields] 正常情况下由 scheduler 的 parseExpandedDetailFields
     * 给出（含默认顺序补齐），为 null 只可能是异常/旧路径：此时回退历史固定
     * 顺序，保证展开态与加自定义功能之前完全一致。
     * 改这里必须同步 LiveUpdateScheduler.EXPANDED_DETAIL_DEFAULT_ORDER。
     */
    private val expandedDetailDefaultOrder = listOf(
        "stage", "shortName", "progress", "status",
        "time", "location", "teacher", "next", "note",
    )

    /** 提升态（超级岛展开）默认行序兜底，语义同上但历史默认无 stage 首行。 */
    private val promotedExpandedDetailDefaultOrder = listOf(
        "progress", "status", "time", "location",
        "teacher", "shortName", "next", "note",
    )

    private fun buildNotification(remainingText: String, stageChrome: StageChrome): Notification {
        val now = stageChrome.now
        val stage = stageChrome.stage
        val isUpcoming = stage == "beforeClass"
        val isDuringClassStatusBar = stage == "duringClassStatusBar"
        val isEndingSoon = stage == "beforeEnd"
        val isDuringClass = stage == "duringClass" || isDuringClassStatusBar
        val shouldPromote = stageChrome.shouldPromote
        val showStandardNotification = when {
            isDuringClassStatusBar -> true
            isDuringClass -> showNotificationDuringClass
            else -> true
        }
        val classProgress = if (stage == "duringClass") buildDuringClassProgress(now) else null
        val usesProgressExpandedStyle = Build.VERSION.SDK_INT >= 36 && classProgress != null

        // ── 标题只放课名，前缀进副标题槽（2026-11-15）──
        // 原来课名在这里被截成 8 字 + ".."，岛上再截成 5 字：括号里的教室号会被吃掉，
        // 用户读到的课名与输入不一致。现在两处截断都删了，放不下交给系统末尾省略
        //（`liveNotificationCourseName`）。阶段前缀（即将上课 / 即将下课 / 上课中）
        // 在下面的 `subText` 与岛的 `baseInfo.subTitle` 里。
        val titleCourseName = liveNotificationCourseName(
            courseName = courseName,
            shortName = shortCourseNameRaw,
            useShortName = useShortNameInIsland,
        )
        val nameToUse = titleCourseName
        val islandCourseName = if (showCourseNameInIsland) nameToUse else ""
        val visibleLocation = if (showLocationInIsland) location else ""
        val islandLocation = visibleLocation
        val miuiIslandLabelText = when (miuiIslandLabelContent) {
            "location" -> location
            "course_name_and_location" -> listOf(
                nameToUse.takeIf { it.isNotBlank() },
                location.takeIf { it.isNotBlank() }
            ).filterNotNull().joinToString(" ")
            else -> nameToUse
        }
        // 左侧自定义图标位仅在「确实要上岛/吸附胶囊」时才注入：
        // 普通状态栏通知沿用系统矢量小图标，避免宽位图在状态栏被硬裁成怪图。
        val miuiIslandLabelBitmap = if (shouldPromote) {
            resolveIslandLabelBitmap(miuiIslandLabelText)
        } else {
            null
        }

        val stageTitle = when (stage) {
            "beforeClass" -> getString(R.string.stage_before_class)
            "beforeEnd" -> getString(R.string.stage_before_end)
            else -> getString(R.string.stage_in_class)
        }
        val visibleStatusText = when {
            !showCountdown && showStageText -> stageTitle
            !showCountdown -> ""
            else -> remainingText.ifBlank { stageTitle }
        }
        // 标题只剩**课名**（原样，不截断）：阶段前缀挪进副标题槽，见下面 `subText`
        // 与超级岛 `baseInfo.subTitle`（2026-11-15 用户口径）。
        val title = titleCourseName
        val shortNameLabel = shortCourseNameRaw.takeIf { it.isNotBlank() && it != courseName }
        val timeRangeText = if (startTimeText.isNotBlank() || endTimeText.isNotBlank()) {
            "$startTimeText - $endTimeText".trim()
        } else {
            ""
        }
        val subTextDetail = if (isUpcoming) {
            listOf(
                timeRangeText.takeIf { it.isNotBlank() }?.let { getString(R.string.label_class_start_time, it) },
                visibleLocation.takeIf { it.isNotBlank() }?.let { getString(R.string.label_location, it) }
            ).filterNotNull().joinToString("  ·  ")
        } else if (isEndingSoon) {
            listOf(
                timeRangeText.takeIf { it.isNotBlank() }?.let { getString(R.string.label_class_end_time, it) },
                visibleLocation.takeIf { it.isNotBlank() }?.let { getString(R.string.label_location, it) }
            ).filterNotNull().joinToString("  ·  ")
        } else {
            ""
        }
        // 阶段前缀（即将上课 / 即将下课 / 上课中）进副标题槽：标题只放课名（用户口径 2026-11-15）。
        val subText = liveNotificationSubText(prefix = stageTitle, detail = subTextDetail)
        val summaryText = if ((isDuringClass || isEndingSoon) && classProgress != null && showCountdown) {
            listOf(
                classProgress.nextMilestoneDisplayText,
                classProgress.finalDismissDisplayText,
                visibleLocation.takeIf { it.isNotBlank() }
            ).filterNotNull().joinToString(" · ")
        } else {
            listOf(
                visibleLocation.takeIf { it.isNotBlank() },
                teacher.takeIf { it.isNotBlank() },
                visibleStatusText.takeIf { it.isNotBlank() }
            ).filterNotNull().joinToString(" · ")
        }

        val notificationIntent = NotificationLaunchTarget.intent(this).apply {
            this.action = Intent.ACTION_MAIN
            this.addCategory(Intent.CATEGORY_LAUNCHER)
            this.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            notificationIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val detailStatusText = when {
            (isDuringClass || isEndingSoon) && classProgress != null && showCountdown -> null
            visibleStatusText.isNotBlank() && !shouldPromote -> visibleStatusText
            else -> null
        }

        val expandedDetailText = buildString {
            val order = expandedDetailFields ?: expandedDetailDefaultOrder
            append(
                expandedDetailLineList(
                    order = order,
                    stageTitle = stageTitle,
                    shortNameLabel = shortNameLabel,
                    progressNextText = classProgress?.nextMilestoneDisplayText,
                    progressFinalText = classProgress?.finalDismissDisplayText,
                    showProgressBlock =
                        (isDuringClass || isEndingSoon) && classProgress != null && showCountdown,
                    statusText = detailStatusText,
                    timeRangeText = timeRangeText,
                    locationText = location,
                    teacherText = teacher,
                    nextText = nextName,
                    noteText = note,
                ).joinToString("\n"),
            )
        }

        val promotedContentText = if ((isDuringClass || isEndingSoon) && classProgress != null && showCountdown) {
            listOf(
                classProgress.compactDisplayText,
                visibleLocation.takeIf { it.isNotBlank() }
            ).filterNotNull().joinToString(" · ")
        } else {
            listOf(
                visibleStatusText.takeIf { it.isNotBlank() },
                timeRangeText.takeIf { it.isNotBlank() },
                visibleLocation.takeIf { it.isNotBlank() },
                teacher.takeIf { it.isNotBlank() }
            ).filterNotNull().joinToString(" · ")
        }
        val promotedExpandedDetailText = buildString {
            val order = expandedDetailFields ?: promotedExpandedDetailDefaultOrder
            append(
                expandedDetailLineList(
                    order = order,
                    stageTitle = null,
                    shortNameLabel = shortNameLabel,
                    progressNextText = classProgress?.nextMilestoneDisplayText,
                    progressFinalText = classProgress?.finalDismissDisplayText,
                    showProgressBlock =
                        (isDuringClass || isEndingSoon) && classProgress != null && showCountdown,
                    statusText = detailStatusText,
                    timeRangeText = timeRangeText,
                    locationText = location,
                    teacherText = teacher,
                    nextText = nextName,
                    noteText = note,
                ).joinToString("\n"),
            )
        }

        val contentText = if (!showStandardNotification) {
            ""
        } else if ((isDuringClass || isEndingSoon) && classProgress != null) {
            promotedContentText
        } else if (shouldPromote && !showCourseNameInIsland && !showLocationInIsland) {
            visibleStatusText
        } else {
            listOf(islandCourseName, islandLocation, teacher, visibleStatusText)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
        }
        val miuiFocusHintText = if (
            liveShouldMirrorStatusIntoMiuiFocusHint(
                sdkInt = Build.VERSION.SDK_INT,
                shouldPromote = shouldPromote,
            )
        ) {
            visibleStatusText
        } else {
            ""
        }

        val miuiFocusParam = if (!shouldPromote || isDuringClassStatusBar) {
            null
        } else {
            buildMiuiFocusParam(
                title = title,
                // 阶段前缀进副标题槽（用户口径 2026-11-15）：标题只放课名。
                islandSubTitle = stageTitle,
                remainingText = miuiFocusHintText,
                timeRangeText = timeRangeText,
                bodyContent = promotedContentText,
                visibleLocation = visibleLocation,
                stage = stage,
                classProgress = classProgress,
                startAtMillis = startAtMillis,
                endAtMillis = endAtMillis,
                islandName = nameToUse,
                progressBreakOffsetsMillis = progressBreakOffsetsMillis,
                progressMilestoneLabels = progressMilestoneLabels,
                progressMilestoneTimeTexts = progressMilestoneTimeTexts,
            )
        }

        val islandCriticalStatusText = if ((isDuringClass || isEndingSoon) && classProgress != null && showCountdown) {
            classProgress.criticalTimeText
        } else {
            visibleStatusText
        }

        val islandCriticalText = if (shouldPromote && !showCourseNameInIsland && !showLocationInIsland) {
            islandCriticalStatusText
        } else {
            listOf(islandCourseName, islandLocation, islandCriticalStatusText)
                .filter { it.isNotBlank() }
                .joinToString(" ")
        }

        val iconRes = when (stage) {
            "beforeClass" -> R.drawable.ic_upcoming
            "beforeEnd" -> R.drawable.ic_countdown
            else -> R.drawable.ic_course
        }
        val builder = Notification.Builder(this, CHANNEL_ID)

        val notificationTitle = if (shouldPromote || showStandardNotification) {
            title
        } else {
            ""
        }
        val notificationContentText = if (shouldPromote) {
            promotedContentText
        } else if (!showStandardNotification) {
            ""
        } else {
            contentText
        }
        val notificationExpandedText = if (shouldPromote) {
            promotedExpandedDetailText
        } else if (!showStandardNotification) {
            ""
        } else {
            expandedDetailText
        }

        builder.apply {
            setContentTitle(notificationTitle)
            setContentText(notificationContentText)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && miuiIslandLabelBitmap != null) {
                setSmallIcon(Icon.createWithBitmap(miuiIslandLabelBitmap))
            } else {
                setSmallIcon(iconRes)
            }
            applyExpandedLargeIcon(this)
            setContentIntent(pendingIntent)
            setOngoing(true)
            setAutoCancel(false)
            setOnlyAlertOnce(true)
            setCategory(
                if (isDuringClassStatusBar) {
                    Notification.CATEGORY_REMINDER
                } else {
                    Notification.CATEGORY_PROGRESS
                }
            )
            setColorized(false)
            // chrome 决策统一走 LiveUpdateChromePolicy：只看「是否真走 promoted（超级岛）形态」
            // 决定 when 区显隐（原来用 shouldPromote 这个本地意图位，导致开课前 when 被恒藏）。
            val chrome = LiveUpdateChromePolicy.chromeFor(
                // 单一求值源：promoted 判定在 resolveStageChrome 里算过一次，这里直接消费，
                // 不再自己 computedPromotedFormActive（两处各判会在状态翻转窄窗口里打架）。
                promotedFormActive = stageChrome.promotedFormActive,
            )
            setShowWhen(chrome.showWhen)
            setWhen(if (isUpcoming) startAtMillis else endAtMillis)
            // 走字方案已撤（静态前缀是悬空句、且会架空 showCountdown 设置）：
            // 标准通知回到整句文案 + 按分钟重发（见 computeNextTickDelayMillis），
            // 岛上仍逐秒重绘。这里显式写 false，防止任何上游再把它打开。
            setUsesChronometer(false)
            if (usesProgressExpandedStyle) {
                val progress = requireNotNull(classProgress)
                setProgress(progress.progressMax, progress.progressUnits, false)
            } else {
                setProgress(0, 0, false)
            }

            if (showStandardNotification && !shouldPromote && subText.isNotBlank()) {
                setSubText(subText)
            }

            if (Build.VERSION.SDK_INT >= 36) {
                if (isDuringClassStatusBar) {
                    setShortCriticalText("")
                    setExtras(Bundle())
                } else if (shouldPromote) {
                    setShortCriticalText(islandCriticalText)
                    setExtras(
                        Bundle().apply {
                            putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true)
                        }
                    )
                } else {
                    setShortCriticalText("")
                    setExtras(Bundle())
                }
            }
        }

        if (isUpcoming) {
            buildBeforeClassQuickActions().forEach(builder::addAction)
        }
        if (isDuringClassStatusBar) {
            builder.addAction(buildDismissStatusBarAction())
        }

        if (usesProgressExpandedStyle) {
            val progress = requireNotNull(classProgress)
            builder.setStyle(
                Notification.ProgressStyle()
                    .setStyledByProgress(true)
                    .setProgress(progress.progressUnits)
                    .setProgressSegments(
                        listOf(
                            Notification.ProgressStyle.Segment(
                                progress.progressMax
                            )
                        )
                    )
                    .setProgressTrackerIcon(
                        buildRoundedLauncherIcon(dp(28f).toInt(), dp(9f))
                            ?: Icon.createWithResource(this, R.mipmap.ic_launcher)
                    )
                    .setProgressPoints(
                        progress.breakPointUnits.map { point ->
                            Notification.ProgressStyle.Point(point)
                        }
                    )
            )
        } else {
            // 展开详情字段被全部关掉时 notificationExpandedText 会是空串；
            // BigTextStyle 收到空正文会出现「能展开但无内容」的怪通知，回退
            // summaryText → contentText → title 保证始终有一行可读文本。
            val bigTextFallback =
                notificationExpandedText.ifBlank {
                    summaryText.ifBlank {
                        notificationContentText.ifBlank { notificationTitle }
                    }
                }
            builder.setStyle(
                Notification.BigTextStyle()
                    .setBigContentTitle(notificationTitle)
                    .bigText(bigTextFallback)
                    .setSummaryText(if (showStandardNotification) summaryText else "")
            )
        }

        val notification = builder.build()
        if (miuiFocusParam != null) {
            notification.extras.putString("miui.focus.param", miuiFocusParam)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && isXiaomiFamilyDevice()) {
                val appIcon = Icon.createWithResource(this, R.mipmap.ic_launcher)
                val smallIcon = if (miuiIslandLabelBitmap != null) {
                    Icon.createWithBitmap(miuiIslandLabelBitmap)
                } else {
                    appIcon
                }
                val picsBundle = Bundle().apply {
                    putParcelable("miui.focus.pic_app_icon", appIcon)
                    putParcelable("miui.focus.pic_app_icon_dark", appIcon)
                    putParcelable("miui.focus.pic_small", smallIcon)
                    putParcelable("miui.focus.pic_small_dark", smallIcon)
                }
                notification.extras.putBundle("miui.focus.pics", picsBundle)
            }
        }

        val canPostPromoted = if (Build.VERSION.SDK_INT >= 36) {
            getSystemService(NotificationManager::class.java)?.canPostPromotedNotifications() == true
        } else {
            false
        }
        val hasPromotableCharacteristics = if (Build.VERSION.SDK_INT >= 36) {
            notification.hasPromotableCharacteristics()
        } else {
            null
        }
        val isMiuiFocusIslandReady =
            isXiaomiFocusCapable() &&
                miuiFocusParam != null &&
                shouldPromote &&
                !isDuringClassStatusBar
        // 应用级或渠道级通知任一被关时 notify() 都会被系统静默丢弃，
        // 必须先于两条就绪路径拦截，否则自检页会误报「已满足上岛条件」而实际无法上岛。
        val notificationsAllowed = areNotificationsEnabledCompat(this)
        val liveChannelEnabled = isLiveUpdateChannelEnabledCompat(this)
        val isActuallyPromotable = when {
            isDuringClassStatusBar || !shouldPromote -> false
            !notificationsAllowed || !liveChannelEnabled -> false
            Build.VERSION.SDK_INT >= 36 &&
                canPostPromoted &&
                hasPromotableCharacteristics == true -> true
            isMiuiFocusIslandReady -> true
            else -> false
        }
        val notIslandReason = when {
            !hasStartedForeground -> getString(R.string.debug_foreground_not_started)
            stage == null -> getString(R.string.debug_stage_not_displayable)
            isDuringClassStatusBar -> getString(R.string.debug_status_bar_only)
            !shouldPromote && isDuringClass && !promoteDuringClass ->
                getString(R.string.debug_during_class_normal_notification)
            !shouldPromote -> getString(R.string.debug_promote_not_requested)
            !notificationsAllowed -> getString(R.string.debug_notification_permission_off)
            !liveChannelEnabled -> getString(R.string.debug_notification_channel_disabled)
            isActuallyPromotable -> ""
            Build.VERSION.SDK_INT >= 36 && !isPromotedPermissionDeclaredCompat(this) ->
                getString(R.string.debug_promoted_permission_not_declared)
            Build.VERSION.SDK_INT >= 36 && !canPostPromoted && !isMiuiFocusIslandReady ->
                getString(R.string.debug_system_denied_promoted)
            Build.VERSION.SDK_INT >= 36 && hasPromotableCharacteristics == false && !isMiuiFocusIslandReady ->
                getString(R.string.debug_notification_not_promotable)
            isXiaomiFamilyDevice() && miuiFocusParam == null ->
                getString(R.string.debug_miui_focus_param_missing)
            // 小米系但 ROM 不支持焦点通知（或用户关了本应用焦点通知）。
            isXiaomiFamilyDevice() && !isXiaomiFocusCapable() ->
                getString(R.string.debug_os_not_supported)
            Build.VERSION.SDK_INT < 36 && !isXiaomiFamilyDevice() ->
                getString(R.string.debug_os_not_supported)
            else -> getString(R.string.debug_try_return_home)
        }

        updateDebugSnapshot(
            linkedMapOf(
                "summary" to linkedMapOf(
                    "serviceRunning" to true,
                    "currentStage" to activityStage,
                    "resolvedStage" to stage,
                    "isExpectedToShowIsland" to shouldPromote,
                    "isActuallyPromotable" to isActuallyPromotable,
                    "statusText" to if (isActuallyPromotable) {
                        getString(R.string.debug_island_ready)
                    } else {
                        getString(R.string.debug_island_not_ready)
                    },
                    "notIslandReason" to notIslandReason,
                ),
                "service" to linkedMapOf(
                    "serviceRunning" to true,
                    "hasStartedForeground" to hasStartedForeground,
                    "activityStage" to activityStage,
                    "resolvedStage" to stage,
                    "lastRemainingText" to remainingText,
                    "lastProgressUnits" to lastProgressUnits,
                    "lastCriticalTimeText" to lastCriticalTimeText,
                ),
                "course" to linkedMapOf(
                    "courseName" to courseName,
                    "shortCourseNameRaw" to shortCourseNameRaw,
                    "nextCourseName" to nextName,
                    "location" to location,
                    "teacher" to teacher,
                    "note" to note,
                    "startTimeText" to startTimeText,
                    "endTimeText" to endTimeText,
                ),
                "timing" to linkedMapOf(
                    "nowMillis" to now,
                    "startAtMillis" to startAtMillis,
                    "endAtMillis" to endAtMillis,
                    "remainingToStartMillis" to (startAtMillis - now).coerceAtLeast(0L),
                    "remainingToEndMillis" to (endAtMillis - now).coerceAtLeast(0L),
                    "endReminderLeadMillis" to endReminderLeadMillis,
                    "liveClassReminderStartMinutes" to liveClassReminderStartMinutes,
                    "endSecondsCountdownThreshold" to endSecondsCountdownThreshold,
                    "autoDismissAfterStartMinutes" to autoDismissAfterStartMinutes,
                ),
                "switches" to linkedMapOf(
                    "enableBeforeClass" to enableBeforeClass,
                    "enableDuringClass" to enableDuringClass,
                    "enableBeforeEnd" to enableBeforeEnd,
                    "promoteDuringClass" to promoteDuringClass,
                    "showNotificationDuringClass" to showNotificationDuringClass,
                ),
                "display" to linkedMapOf(
                    "showCountdown" to showCountdown,
                    "countdownTextStyle" to countdownTextStyle,
                    "showStageText" to showStageText,
                    "showCourseNameInIsland" to showCourseNameInIsland,
                    "showLocationInIsland" to showLocationInIsland,
                    "useShortNameInIsland" to useShortNameInIsland,
                    "hidePrefixText" to hidePrefixText,
                    "duringClassTimeDisplayMode" to duringClassTimeDisplayMode,
                    "enableMiuiIslandLabelImage" to enableMiuiIslandLabelImage,
                    "miuiIslandLabelStyle" to miuiIslandLabelStyle,
                    "miuiIslandLabelContent" to miuiIslandLabelContent,
                    "miuiIslandLabelFontColor" to miuiIslandLabelFontColor,
                    "miuiIslandLabelFontWeight" to miuiIslandLabelFontWeight,
                    "miuiIslandLabelRenderQuality" to miuiIslandLabelRenderQuality,
                    "miuiIslandLabelFontSize" to miuiIslandLabelFontSize,
                    "miuiIslandLabelOffsetX" to miuiIslandLabelOffsetX,
                    "miuiIslandLabelOffsetY" to miuiIslandLabelOffsetY,
                    "miuiIslandLabelLogoPath" to miuiIslandLabelLogoPath,
                    "miuiIslandLabelLogoCornerRadius" to miuiIslandLabelLogoCornerRadius,
                    "miuiIslandExpandedIconMode" to miuiIslandExpandedIconMode,
                    "miuiIslandExpandedIconPath" to miuiIslandExpandedIconPath,
                    "beforeClassQuickAction" to beforeClassQuickAction,
                    "quickActionAutoLeadMillis" to quickActionAutoLeadMillis,
                ),
                "notification" to linkedMapOf(
                    "shouldPromote" to shouldPromote,
                    "showStandardNotification" to showStandardNotification,
                    "isDuringClassStatusBar" to isDuringClassStatusBar,
                    "notificationsAllowed" to notificationsAllowed,
                    "liveUpdateChannelEnabled" to liveChannelEnabled,
                    "canPostPromotedNotifications" to canPostPromoted,
                    "hasPromotableCharacteristics" to hasPromotableCharacteristics,
                    "miuiFocusParamPresent" to (miuiFocusParam != null),
                    "notificationTitle" to notificationTitle,
                    "notificationContentText" to notificationContentText,
                    "notificationExpandedText" to notificationExpandedText,
                    "visibleStatusText" to visibleStatusText,
                    "islandCriticalText" to islandCriticalText,
                    "promotedContentText" to promotedContentText,
                ),
            )
        )

        if (Build.VERSION.SDK_INT >= 36) {
            if (shouldPromote && (hasPromotableCharacteristics != true || !canPostPromoted)) {
                UmengDiagnosticReporter.record(
                    context = applicationContext,
                    category = "live_update_not_promoted",
                    message = DiagnosticLogMessages.LIVE_UPDATE_NOT_PROMOTED,
                    extras = mapOf(
                        "courseName" to courseName,
                        "stage" to stage,
                        "canPostPromoted" to canPostPromoted,
                        "hasPromotableCharacteristics" to hasPromotableCharacteristics,
                        "notificationsAllowed" to notificationsAllowed,
                        "liveChannelEnabled" to liveChannelEnabled,
                        "miuiIslandExpandedIconMode" to miuiIslandExpandedIconMode,
                    )
                )
                UmengDiagnosticReporter.report(
                    context = applicationContext,
                    category = "live_update_promoted_not_shown",
                    message = DiagnosticLogMessages.LIVE_UPDATE_PROMOTED_NOT_SHOWN,
                    dedupeKey = "live_update_promoted_not_shown:${courseName}:${activityStage}",
                    extras = mapOf(
                        "courseName" to courseName,
                        "stage" to stage,
                        "canPostPromoted" to canPostPromoted,
                        "hasPromotableCharacteristics" to hasPromotableCharacteristics,
                        "notificationsAllowed" to notificationsAllowed,
                        "liveChannelEnabled" to liveChannelEnabled,
                        "showStandardNotification" to showStandardNotification,
                        "remainingText" to remainingText,
                        "miuiIslandExpandedIconMode" to miuiIslandExpandedIconMode,
                    )
                )
            }
        }

        return notification
    }

    private fun sanitizeTextExtra(value: String?): String {
        val normalized = value?.trim().orEmpty()
        return if (normalized.equals("null", ignoreCase = true)) "" else normalized
    }

    private fun stopAndRemoveNotification() {
        restoreBeforeClassQuickActionIfClassEnded()
        markServiceStopped(getString(R.string.stop_reminder_ended))
        UmengDiagnosticReporter.record(
            context = applicationContext,
            category = "live_update_service_stopped",
            message = DiagnosticLogMessages.LIVE_UPDATE_SERVICE_STOPPED,
            extras = mapOf(
                "courseName" to courseName,
                "stage" to activityStage,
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

    private fun buildCourseTimeMillis(timeText: String): Long? =
        LiveClock.toTodayMillis(timeText)

    private fun formatCountdownDuration(
        durationMillis: Long,
        secondsThresholdMillis: Long = 60_000L,
    ): String = formatCountdownWithLocalizedUnits(
        context = this,
        durationMillis = durationMillis,
        style = countdownTextStyle,
        secondsThresholdMillis = secondsThresholdMillis,
    )

    private data class DuringClassProgress(
        val progressMax: Int,
        val progressUnits: Int,
        val progressPercent: Int,
        val nextMilestoneDisplayText: String?,
        val finalDismissDisplayText: String,
        val compactDisplayText: String,
        val criticalTimeText: String,
        val breakPointUnits: List<Int>,
        val updatesEverySecond: Boolean,
    )

    private fun buildDuringClassProgress(now: Long): DuringClassProgress? {
        val totalMillis = (endAtMillis - startAtMillis).coerceAtLeast(1L)
        val elapsedMillis = (now - startAtMillis).coerceIn(0L, totalMillis)
        val remainingMillis = (endAtMillis - now).coerceAtLeast(0L)
        val progressMax = 1000
        val progressUnits =
            ((elapsedMillis.toDouble() / totalMillis.toDouble()) * progressMax)
                .toInt()
                .coerceIn(0, progressMax)
        val progressPercent = ((progressUnits * 100L) / progressMax).toInt().coerceIn(0, 100)
        val breakPointUnits = progressBreakOffsetsMillis
            .map { offsetMillis ->
                ((offsetMillis.coerceIn(0L, totalMillis).toDouble() / totalMillis.toDouble()) * progressMax)
                    .toInt()
                    .coerceIn(1, progressMax - 1)
            }
            .distinct()
            .sorted()
        val nextMilestoneIndex =
            progressBreakOffsetsMillis.indexOfFirst { it > elapsedMillis }.takeIf { it >= 0 }
        val nextMilestoneLabel =
            nextMilestoneIndex?.let { progressMilestoneLabels.getOrNull(it)?.takeIf { label -> label.isNotBlank() } }
        val nextMilestoneRemainingText =
            nextMilestoneIndex?.let { formatCountdownDuration(progressBreakOffsetsMillis[it] - elapsedMillis) }
        val finalDismissRemainingText = formatCountdownDuration(remainingMillis)
        val nextMilestoneDisplayText =
            if (nextMilestoneLabel != null && nextMilestoneRemainingText != null) {
                "$nextMilestoneLabel $nextMilestoneRemainingText"
            } else if (nextMilestoneRemainingText != null) {
                nextMilestoneRemainingText
            } else {
                null
            }
        val finalDismissDisplayText = getString(R.string.final_dismiss_with_time, finalDismissRemainingText)
        val compactDisplayText = if (duringClassTimeDisplayMode == "total") {
            finalDismissDisplayText
        } else {
            nextMilestoneDisplayText ?: finalDismissDisplayText
        }
        val criticalTimeText = if (duringClassTimeDisplayMode == "total") {
            finalDismissRemainingText
        } else {
            nextMilestoneRemainingText ?: finalDismissRemainingText
        }
        return DuringClassProgress(
            progressMax = progressMax,
            progressUnits = progressUnits,
            progressPercent = progressPercent,
            nextMilestoneDisplayText = nextMilestoneDisplayText,
            finalDismissDisplayText = finalDismissDisplayText,
            compactDisplayText = compactDisplayText,
            criticalTimeText = criticalTimeText,
            breakPointUnits = breakPointUnits,
            updatesEverySecond = shouldRefreshEverySecond(
                durationMillis = nextMilestoneIndex?.let { progressBreakOffsetsMillis[it] - elapsedMillis }
                    ?: remainingMillis,
                secondsThresholdMillis = 60_000L,
            ),
        )
    }

    private fun shouldRefreshEverySecond(
        durationMillis: Long,
        secondsThresholdMillis: Long,
    ): Boolean {
        if (!showCountdown) {
            return false
        }
        return when (countdownTextStyle) {
            "minute_second_cn",
            "minute_second_colon",
            "minute_second_min_s",
            "minute_second_min_slash_s",
            "second_only_cn",
            "second_only_short",
            "second_only_slash" -> true
            "smart",
            "smart_min_s" -> durationMillis <= secondsThresholdMillis
            else -> false
        }
    }

    private fun nextCountdownTextChangeDelayMillis(
        durationMillis: Long,
        secondsThresholdMillis: Long,
    ): Long {
        if (!showCountdown) {
            return 60_000L
        }
        val safeDurationMillis = durationMillis.coerceAtLeast(0L)
        val totalSeconds = (safeDurationMillis / 1000L).coerceAtLeast(0L)
        return when (countdownTextStyle) {
            "minute_second_cn",
            "minute_second_colon",
            "minute_second_min_s",
            "minute_second_min_slash_s",
            "second_only_cn",
            "second_only_short",
            "second_only_slash" -> 1_000L
            "minute_only_cn",
            "minute_only_min",
            "minute_only_slash" -> {
                val currentMinutes = (totalSeconds / 60L).coerceAtLeast(1L)
                if (currentMinutes <= 1L) {
                    safeDurationMillis.coerceAtLeast(1_000L)
                } else {
                    (safeDurationMillis - currentMinutes * 60_000L + 1L).coerceAtLeast(1_000L)
                }
            }
            else -> {
                when {
                    safeDurationMillis <= secondsThresholdMillis -> 1_000L
                    totalSeconds > 120L -> {
                        val currentMinutes = (totalSeconds / 60L).coerceAtLeast(1L)
                        (safeDurationMillis - currentMinutes * 60_000L + 1L).coerceAtLeast(1_000L)
                    }
                    totalSeconds > 60L -> {
                        (safeDurationMillis - secondsThresholdMillis + 1L).coerceAtLeast(1_000L)
                    }
                    else -> 1_000L
                }
            }
        }
    }

    private fun computeNextTickDelayMillis(
        now: Long,
        stage: String?,
        duringClassProgress: DuringClassProgress?,
        promotedFormActive: Boolean,
    ): Long {
        // 标准通知（不上岛）：整句倒计时文案按分钟重发一次（文本真变，去抖放行；
        // 一小时 60 次 vs 逐秒 3600 次）。不逐秒、不用 chronometer —— 对齐发布版形态，
        // 且沿用原文案计算，天然尊重 showCountdown / hidePrefixText。
        // 范围仅 beforeClass / beforeEnd；**上课中（duringClass）的进度条仍逐秒**（观感，不降频）。
        // 非上岛设备的秒级样式最多滞后 ≤59 秒 —— 这是「按分钟」设计的自然结果（真机验点）。
        if (!promotedFormActive && (stage == "beforeClass" || stage == "beforeEnd")) {
            val untilFlip = when (stage) {
                "beforeClass" -> startAtMillis - now
                else -> endAtMillis - now
            }.coerceAtLeast(1_000L)
            return minOf(untilFlip, 60_000L).coerceAtLeast(1_000L)
        }
        val refreshEverySecond = when (stage) {
            "beforeClass" -> shouldRefreshEverySecond(
                durationMillis = (startAtMillis - now).coerceAtLeast(0L),
                secondsThresholdMillis = 60_000L,
            )
            "beforeEnd" -> shouldRefreshEverySecond(
                durationMillis = (endAtMillis - now).coerceAtLeast(0L),
                secondsThresholdMillis = endSecondsCountdownThreshold * 1000L,
            )
            "duringClass" -> duringClassProgress?.updatesEverySecond == true
            else -> false
        }
        if (refreshEverySecond) {
            return 1000L
        }
        val stageDelay = when (stage) {
            "beforeClass" -> minOf(
                (startAtMillis - now).coerceAtLeast(1_000L),
                nextCountdownTextChangeDelayMillis(
                    durationMillis = (startAtMillis - now).coerceAtLeast(0L),
                    secondsThresholdMillis = 60_000L,
                ),
            )
            "beforeEnd" -> minOf(
                (endAtMillis - now).coerceAtLeast(1_000L),
                nextCountdownTextChangeDelayMillis(
                    durationMillis = (endAtMillis - now).coerceAtLeast(0L),
                    secondsThresholdMillis = endSecondsCountdownThreshold * 1000L,
                ),
            )
            "duringClass" -> {
                val elapsedMillis = (now - startAtMillis).coerceAtLeast(0L)
                val nextMilestoneDelay = progressBreakOffsetsMillis
                    .firstOrNull { it > elapsedMillis }
                    ?.minus(elapsedMillis)
                listOfNotNull(
                    nextMilestoneDelay?.takeIf { it > 0L },
                    (endAtMillis - now).takeIf { it > 0L },
                    nextCountdownTextChangeDelayMillis(
                        durationMillis = nextMilestoneDelay ?: (endAtMillis - now).coerceAtLeast(0L),
                        secondsThresholdMillis = 60_000L,
                    ),
                ).minOrNull() ?: 60_000L
            }
            "duringClassStatusBar" -> {
                val beforeEndStartMillis = maxOf(
                    startAtMillis,
                    endAtMillis - liveClassReminderStartMinutes * 60_000L,
                )
                listOfNotNull(
                    (beforeEndStartMillis - now).takeIf { it > 0L },
                    (endAtMillis - now).takeIf { it > 0L },
                ).minOrNull() ?: 60_000L
            }
            else -> 60_000L
        }
        return stageDelay.coerceIn(1_000L, 60_000L)
    }
}

/**
 * 方图缩略采样比（2 的幂，BitmapFactory 只认 2 的幂）。
 *
 * 按**短边**算，因为调用方会先裁成正方形：长边被裁掉，短边才是有效信息量。
 * 返回值保证 `side / sample >= targetSize`，即采样后仍不小于目标尺寸，
 * 不会出现放大导致的模糊；已经够小的图返回 1（不采样）。
 */
internal fun computeSquareBitmapSampleSize(
    sourceWidth: Int,
    sourceHeight: Int,
    targetSize: Int,
): Int {
    if (sourceWidth <= 0 || sourceHeight <= 0 || targetSize <= 0) {
        return 1
    }
    val side = minOf(sourceWidth, sourceHeight)
    if (side <= targetSize) {
        return 1
    }
    var sample = 1
    while (side / (sample * 2) >= targetSize) {
        sample *= 2
    }
    return sample
}
