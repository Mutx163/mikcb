package com.mutx163.qingyu

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.concurrent.atomic.AtomicInteger

internal object LiveUpdateLifecycle {
    private const val PREFS_NAME = "native_runtime_prefs"
    private const val KEY_HIDE_FROM_RECENTS = "hide_from_recents"
    private const val TAG = "LiveUpdateService"
    // service_started 是状态迁移事件：仅 停止→运行 或负载变化 时记录。
    // 同签名去重跨 onStartCommand 复用（一次打开 App 有多个启动入口）。
    var lastStartedLogSignature: String? = null
    private const val POST_PROMOTED_NOTIFICATIONS_PERMISSION =
        "android.permission.POST_PROMOTED_NOTIFICATIONS"

    // 小米官方焦点通知能力口径（dev.mi.com 澎湃 OS 开发者平台「常见 Q&A」）。
    private const val XIAOMI_FOCUS_PROTOCOL_SETTING = "notification_focus_protocol"
    private const val XIAOMI_FOCUS_PROVIDER_URI = "content://miui.statusbar.notification.public"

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

    fun notifyNotificationPosted() {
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
    var isServiceRunning = false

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

    fun updateDebugSnapshot(snapshot: Map<String, Any?>) {
        lastDebugSnapshot = snapshot
        lastDebugUpdatedAtMillis = System.currentTimeMillis()
        lastStopReason = null
    }

    fun markServiceRunning() {
        isServiceRunning = true
        lastStopReason = null
        lastDebugUpdatedAtMillis = System.currentTimeMillis()
    }

    fun markServiceStopped(reason: String) {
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
    fun areNotificationsEnabledCompat(context: Context): Boolean {
        return context.getSystemService(NotificationManager::class.java)
            ?.areNotificationsEnabled() == true
    }

    // 渠道级开关：live_update_channel 被单独关闭（importance = NONE）时同样无法出通知。
    // 渠道尚未创建时视为开启，由 ensureNotificationChannel 在服务启动阶段兜底创建。
    fun isLiveUpdateChannelEnabledCompat(context: Context): Boolean {
        val channel = context.getSystemService(NotificationManager::class.java)
            ?.getNotificationChannel(LiveUpdateService.CHANNEL_ID) ?: return true
        return channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun isPromotedPermissionDeclaredCompat(context: Context): Boolean {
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

    fun canPostPromotedNotificationsCompat(context: Context): Boolean {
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

    fun isXiaomiFocusCapableCompat(context: Context): Boolean {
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

    /** 当前运行中的服务实例；转后台补发时用它调实例方法。 */
    @Volatile
    var foregroundServiceRef: LiveUpdateService? = null
}
