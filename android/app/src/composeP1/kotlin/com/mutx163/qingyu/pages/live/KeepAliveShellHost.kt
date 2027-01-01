package com.mutx163.qingyu.pages.live

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.mutx163.qingyu.KeepAliveAccessibilityStatus
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.pages.ShellWiring

@Composable
internal fun KeepAliveShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
) {
    val appSnackbar = LocalAppSnackbar.current
    val context = LocalContext.current
    val initialHideFromRecents = remember {
        context.getSharedPreferences("native_runtime_prefs", android.content.Context.MODE_PRIVATE)
            .getBoolean("hide_from_recents", false)
    }
    LiveKeepAliveSettingsPage(
        initialState = com.mutx163.qingyu.pages.live.LiveKeepAliveState(
            hideFromRecents = initialHideFromRecents,
        ),
        onBack = onBack,
        onPersistHideFromRecents = { hidden ->
            // Lead 授权例外科改（行为接线，仅本函数体）：开关值同时写 settings，
            // 保证备份/导出与运行时一致（否则导出永远读到旧的 false）。
            wiring.timetable.writeRawSettingsPatch(mapOf("liveHideFromRecents" to hidden))
            // `apply()` 是异步写，失败拿不到结果：会出现「开关看着关了、实际没关」。
            // 改成 `commit()` 并检查返回值；失败交回页面（页面会把开关弹回原值），这里补 toast。
            val prefs = context.getSharedPreferences("native_runtime_prefs", android.content.Context.MODE_PRIVATE)
            val saved = runCatching {
                prefs.edit().putBoolean("hide_from_recents", hidden).commit()
            }.getOrDefault(false)
            if (saved) {
                // appTasks 是尽力而为：拿不到任务栈不算落盘失败——下次冷启动会按同一份 prefs 重放。
                runCatching {
                    val am = context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
                    am?.appTasks?.forEach { it.setExcludeFromRecents(hidden) }
                }.onFailure { Log.w("ShellPageIndex", "hideFromRecents: 应用到 appTasks 失败", it) }
            } else {
                appSnackbar.show(com.mutx163.qingyu.pages.live.LiveKeepAliveStrings.saveFailed.text)
            }
            saved
        },
        onProbeAccessibilityEnabled = { KeepAliveAccessibilityStatus.isEnabled(context) },
        onOpenAccessibilitySettings = {
            // 壳里点「去开启」也要真的能跳到系统无障碍设置页，否则对照不了
            // 「点完回来状态变了」这条路径。取不到目标页时静默失败，不崩壳。
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        },
    )
}
