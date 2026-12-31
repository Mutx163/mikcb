package com.mutx163.qingyu.platform

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.provider.Settings
import android.view.Display
import com.mutx163.qingyu.BuildConfig
import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.infra.ReportActionTrail
import com.mutx163.qingyu.infra.ReportCapture
import java.util.Locale
import java.util.TimeZone

internal object ReportSystemMonitor {
    @Volatile private var networkCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var receiver: BroadcastReceiver? = null
    @Volatile private var app: Context? = null
    private const val POWER_SAVE_ACTION = "android.os.action.POWER_SAVE_MODE_CHANGED"

    fun snapshot(context: Context): Map<String, String> {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
        val powerSaving = pm?.isPowerSaveMode ?: false
        val batteryOptIgnored = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
        val netType = networkTypeOf(cm)
        val freeStorageMb = runCatching { StatFs(Environment.getDataDirectory().absolutePath).availableBytes / (1024 * 1024) }.getOrDefault(-1L)
        val dm = context.resources.displayMetrics
        val refreshRateHz = resolveRefreshRateHz(context)
        val animatorScale = runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(-1f)
        return linkedMapOf(
            "buildType" to BuildConfig.BUILD_TYPE,
            "networkType" to netType,
            "powerSaveMode" to powerSaving.toString(),
            "batteryOptIgnored" to batteryOptIgnored.toString(),
            "availMemMb" to (mi.availMem / (1024 * 1024)).toString(),
            "freeStorageMb" to freeStorageMb.toString(),
            "densityDpi" to dm.densityDpi.toString(),
            "screenDp" to "${(dm.widthPixels / dm.density).toInt()}x${(dm.heightPixels / dm.density).toInt()}",
            "refreshRateHz" to if (refreshRateHz > 0f) String.format(Locale.US, "%.1f", refreshRateHz) else "unknown",
            "animatorScale" to if (animatorScale >= 0f) String.format(Locale.US, "%.2f", animatorScale) else "unknown",
            "timezone" to TimeZone.getDefault().id.replace('/', '_').filter { it.isLetterOrDigit() || it == '_' || it == '+' || it == '-' }.take(32),
            "localeLanguage" to Locale.getDefault().language.take(8),
            "sdkInt" to Build.VERSION.SDK_INT.toString(),
        )
    }

    private fun resolveRefreshRateHz(context: Context): Float = runCatching {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        dm?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate ?: -1f
    }.getOrDefault(-1f)

    fun start(context: Context) {
        if (networkCallback != null) return
        val appContext = context.applicationContext
        app = appContext
        snapshot(appContext).forEach { (k, v) ->
            ReportActionTrail.action("sys_" + k, phase = "state", result = v.takeIf { s -> s.length <= 80 } ?: "unknown")
        }
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm != null) {
            val cb = object : ConnectivityManager.NetworkCallback() {
                private var lastType = networkTypeOf(cm)
                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    val t = networkTypeOf(capabilities)
                    if (t != lastType) {
                        lastType = t
                        ReportActionTrail.action("network_change", phase = "state", result = t)
                        ReportCapture.captureScene("network")
                    }
                }
                override fun onLost(network: Network) {
                    val t = networkTypeOf(cm)
                    lastType = t
                    ReportActionTrail.action("network_change", phase = "state", result = t)
                    ReportCapture.captureScene("network")
                }
            }
            networkCallback = cb
            runCatching { cm.registerDefaultNetworkCallback(cb) }
        }
        val br = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (!AppLogStore.isReportRecordingActive()) return
                val action = intent?.action ?: return
                when (action) {
                    POWER_SAVE_ACTION -> {
                        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                        ReportActionTrail.action("power_save_mode", phase = "state", result = (pm?.isPowerSaveMode ?: false).toString())
                    }
                    Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> {
                        ReportActionTrail.action("clock_change", phase = "state", result = if (action == Intent.ACTION_TIME_CHANGED) "manual_time" else "timezone")
                    }
                }
                ReportCapture.captureScene("system")
            }
        }
        val filter = IntentFilter().apply {
            addAction(POWER_SAVE_ACTION)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        receiver = br
        runCatching { appContext.registerReceiver(br, filter, Context.RECEIVER_NOT_EXPORTED) }
    }

    fun stop() {
        val context = app
        val cm = context?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        networkCallback?.let { cb -> if (cm != null) runCatching { cm.unregisterNetworkCallback(cb) } }
        networkCallback = null
        receiver?.let { br -> if (context != null) runCatching { context.unregisterReceiver(br) } }
        receiver = null
        app = null
    }

    private fun networkTypeOf(cm: ConnectivityManager?): String {
        val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) } ?: return "offline"
        return networkTypeOf(caps)
    }

    private fun networkTypeOf(caps: NetworkCapabilities): String = when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "vpn"
        else -> "other"
    }

    fun onTrimMemory(level: Int) {
        if (!AppLogStore.isReportRecordingActive()) return
        val bucket = when {
            level >= ComponentCallbacks2Compat.TRIM_MEMORY_COMPLETE -> "complete"
            level >= ComponentCallbacks2Compat.TRIM_MEMORY_MODERATE -> "moderate"
            level >= ComponentCallbacks2Compat.TRIM_MEMORY_BACKGROUND -> "background"
            level >= ComponentCallbacks2Compat.TRIM_MEMORY_UI_HIDDEN -> "ui_hidden"
            level >= ComponentCallbacks2Compat.TRIM_MEMORY_RUNNING_CRITICAL -> "running_critical"
            else -> "running_low"
        }
        ReportActionTrail.action("trim_memory", phase = "state", result = bucket)
    }

    private object ComponentCallbacks2Compat {
        const val TRIM_MEMORY_RUNNING_LOW = 10
        const val TRIM_MEMORY_RUNNING_CRITICAL = 15
        const val TRIM_MEMORY_UI_HIDDEN = 20
        const val TRIM_MEMORY_BACKGROUND = 40
        const val TRIM_MEMORY_MODERATE = 60
        const val TRIM_MEMORY_COMPLETE = 80
    }
}
