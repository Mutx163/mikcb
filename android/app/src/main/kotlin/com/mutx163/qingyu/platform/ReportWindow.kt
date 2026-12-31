package com.mutx163.qingyu.platform

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.FrameMetrics
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.infra.ReportActionTrail as Trail
import kotlin.math.abs

internal val LocalReportWindow = staticCompositionLocalOf<ReportWindow?> { null }

internal class ReportWindow(private val activity: Activity) {
    private val handler = Handler(Looper.getMainLooper())
    private val slop = ViewConfiguration.get(activity).scaledTouchSlop
    private val id = Trail.nextOperation()
    private var page = "unknown_page"
    private var origin = page
    private var startX = 0f
    private var startY = 0f
    private var multiple = false
    private var moved = false
    var operation: Long? = null
        private set
    var dayPage: (() -> Int)? = null
    private var lastTouchOperation: Long? = null
    private var lastTouchEndedAtMs = 0L
    private var initialDay: Int? = null
    private var dayScrolling = false
    fun markNavigationWindow() {
        ReportSceneMonitor.frames?.markNavigation()
    }

    @Composable fun ObserveFrames() {
        if (!ReportMonitor.active) return
        val frames = ReportSceneMonitor.frames ?: return
        DisposableEffect(this, frames) {
            frames.beginPage(page)
            val worker = android.os.HandlerThread("report-frames").apply { start() }
            val listener = Window.OnFrameMetricsAvailableListener { _, metrics, dropped ->
                if (ReportSceneMonitor.frames !== frames) return@OnFrameMetricsAvailableListener
                fun micros(id: Int) = metrics.getMetric(id).coerceAtLeast(0L) / 1_000L
                val total = micros(FrameMetrics.TOTAL_DURATION)
                val ui = micros(FrameMetrics.ANIMATION_DURATION) + micros(FrameMetrics.LAYOUT_MEASURE_DURATION) +
                    micros(FrameMetrics.DRAW_DURATION)
                val gpu = micros(FrameMetrics.SYNC_DURATION) + micros(FrameMetrics.COMMAND_ISSUE_DURATION)
                val swap = micros(FrameMetrics.SWAP_BUFFERS_DURATION)
                val vsync = micros(FrameMetrics.INTENDED_VSYNC_TIMESTAMP).takeIf { it > 0 }
                if (dropped > 0) Trail.dataGap("frame_metrics_dropped", "count_$dropped")
                val bucket = frames.record(total, ui, gpu + swap, vsync, dropped)
                    ?: return@OnFrameMetricsAvailableListener
                val detail = "total_${total / 1000}ms.ui_${ui / 1000}ms.gpu_${gpu / 1000}ms." +
                    "swap_${swap / 1000}ms.nav_${if (frames.inNavigation()) 1 else 0}"
                Trail.frameStall(bucket, detail)
            }
            activity.window.addOnFrameMetricsAvailableListener(listener, Handler(worker.looper))
            onDispose {
                activity.window.removeOnFrameMetricsAvailableListener(listener)
                worker.quitSafely()
                operation = null
                handler.removeCallbacksAndMessages(null)
            }
        }
    }

    fun visible(value: String) {
        val next = Trail.safePageId(value)
        val changed = next != page
        page = next
        AppLogStore.setReportSensitivePaused(page in SENSITIVE_PAUSE_PAGES)
        if (changed) {
            markNavigationWindow()
            ReportSceneMonitor.frames?.beginPage(page)
            Trail.pageVisible(page)
        }
    }

    fun focus(focused: Boolean) {
        if (focused) Trail.setVisiblePage(page)
        Trail.action("window", page, "focus", if (focused) "gained" else "lost", "window_$id")
    }

    fun recentOperation(): Long? {
        if (operation != null) return operation
        val now = android.os.SystemClock.uptimeMillis()
        return lastTouchOperation.takeIf { now - lastTouchEndedAtMs in 0L..2_000L }
    }

    fun onDayScroll(): Long? {
        if (page != "c3.day") return null
        dayScrolling = true
        return recentOperation()
    }

    fun dispatch(event: MotionEvent, forward: () -> Boolean): Boolean {
        if (!AppLogStore.isReportRecordingActive() || AppLogStore.isReportSensitivePaused()) return forward()
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            operation?.let { Trail.touchCancel(origin, it) }
            val next = Trail.nextOperation()
            operation = next
            origin = page
            multiple = false
            moved = false
            startX = event.x
            startY = event.y
            initialDay = dayPage?.invoke()
            dayScrolling = false
            Trail.touchStart(origin, next)
        }
        val op = operation ?: return forward()
        if (action == MotionEvent.ACTION_POINTER_DOWN) multiple = true
        val dx = event.x - startX
        val dy = event.y - startY
        if (!moved && maxOf(abs(dx), abs(dy)) > slop) {
            moved = true
            Trail.action("drag_threshold", origin, "input", "observed", operation = op)
        }
        val handled = Trail.during(op, forward)
        if (action == MotionEvent.ACTION_CANCEL) {
            Trail.touchCancel(origin, op)
            operation = null
        }
        if (action == MotionEvent.ACTION_UP) {
            val gesture = when {
                multiple -> "multi_touch"
                moved && abs(dx) > abs(dy) -> if (dx < 0) "left" else "right"
                moved -> if (dy < 0) "up" else "down"
                event.eventTime - event.downTime >= ViewConfiguration.getLongPressTimeout() -> "long_press_candidate"
                else -> "tap_candidate"
            }
            Trail.touchEnd(origin, gesture, handled, op)
            lastTouchOperation = op
            lastTouchEndedAtMs = android.os.SystemClock.uptimeMillis()
            if (origin == "c3.day" && gesture in setOf("left", "right")) observeDayResult(op)
            operation = null
        }
        return handled
    }

    private fun observeDayResult(op: Long) {
        val before = initialDay
        val started = dayScrolling
        handler.postDelayed({
            val read = dayPage
            val result = when {
                before == null || read == null || page != "c3.day" -> "unknown"
                before == read() -> "date_unchanged"
                else -> "date_changed"
            }
            Trail.action("day_after_900ms", "c3.day", "observation", result,
                if (started) "pager_started_during_touch" else "handler_unknown", op)
        }, 900)
    }

    companion object {
        val SENSITIVE_PAUSE_PAGES: Set<String> = setOf(
            "g2.webLogin", "g2.customDebug", "g2.aiImageImport", "g3.pickupCodes",
            "g3.qrScan", "g3.qrSend", "g3.lanEdit", "f.couple", "h.log",
        )
    }
}
