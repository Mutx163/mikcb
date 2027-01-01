package com.mutx163.qingyu.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import com.mutx163.qingyu.pages.diagnostics.PerfProbeCore
import com.mutx163.qingyu.platform.PerfProbe
import java.time.LocalDate

// 每种启动只记录首次尝试，避免重建或回前台补齐上次中断的阶段。
internal class ShellStartup private constructor(private val prefix: String) {
    companion object {
        fun begin(restored: Boolean, firstAttach: Boolean): ShellStartup? {
            if (!PerfProbe.isInstalled) return null
            val prefix = when {
                restored -> "restore."
                firstAttach -> ""
                else -> "warm."
            }
            if (PerfProbeCore.currentStartup?.elapsedUs(prefix + "windowStart") != null) return null
            return ShellStartup(prefix)
        }
    }

    private val pendingTasks = mutableSetOf("analytics", "liveSync", "weatherAndHoliday")
    private var started = false
    var pendingWindow by mutableStateOf<String?>(null)
    private var rulesDate by mutableStateOf<LocalDate?>(null)
    private var skipTimetable = false

    fun startWindow() {
        val window = if (started) "resume." else prefix
        started = true
        val start = window + "windowStart"
        if (window == "resume." && PerfProbeCore.currentStartup?.elapsedUs(start) != null) return
        PerfProbe.markStartup(start)
        skipTimetable = false
        pendingWindow = window
    }

    fun mark(phase: String) = PerfProbe.markStartup(prefix + phase)

    fun checkRules(today: LocalDate, valid: Boolean) {
        rulesDate = today.takeIf { valid }
        val window = pendingWindow ?: return
        PerfProbe.markStartup(window + if (valid) "rulesChecked" else "rulesFailed")
        if (!valid) skipTimetable = true
    }

    fun skipLanding() {
        val window = pendingWindow ?: return
        if (skipTimetable) return
        skipTimetable = true
        PerfProbe.markStartup(window + "timetableSkipped")
    }

    // 仅在各自的 IO 块返回主线程后记账，不串行等待三个分支，也不从工作线程写探针。
    fun finished(task: String) {
        if (!pendingTasks.remove(task)) return
        mark(task + "Done")
        if (pendingTasks.isEmpty()) mark("backgroundDone")
    }

    @Composable
    fun ObserveFrame(timetable: Boolean) {
        val window = pendingWindow ?: return
        val view = LocalView.current
        if (timetable && (skipTimetable || rulesDate != LocalDate.now() || !LocalWindowInfo.current.isWindowFocused)) return
        DisposableEffect(view, window) {
            val observer = view.viewTreeObserver
            var active = true
            val callback = Runnable {
                if (!active || pendingWindow != window) return@Runnable
                if (!timetable) {
                    PerfProbe.markStartup(window + "firstFrameCommitted")
                    return@Runnable
                }
                if (skipTimetable || !view.hasWindowFocus() || ShellExternalEntryHub.pendingPageId != null) return@Runnable
                PerfProbe.markStartup(window + "timetableInteractive")
                pendingWindow = null
            }
            observer.registerFrameCommitCallback(callback)
            // 当天作息无变化时，检查结束不会让课表重绘，仍需一帧确认此时可交互。
            if (timetable) view.invalidate()
            onDispose {
                active = false
                if (observer.isAlive) observer.unregisterFrameCommitCallback(callback)
            }
        }
    }
}
