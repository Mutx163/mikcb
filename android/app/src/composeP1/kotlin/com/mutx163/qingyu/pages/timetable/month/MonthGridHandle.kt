package com.mutx163.qingyu.pages.timetable.month

import androidx.compose.ui.draw.rotate
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

@Composable
fun MonthGridHandle(
    barColor: Color,
    onDragStart: () -> Unit,
    onDragUpdate: (dy: Float) -> Unit,
    onDragEnd: (velocityDy: Float) -> Unit,
    modifier: Modifier = Modifier,
    calendarExpanded: () -> Boolean,
    onToggleCalendar: () -> Unit,
) {
    // 回调一律经 `rememberUpdatedState` 取最新值，手势协程 key 恒定：
    // 以前 `pointerInput(density)` 直接捕获首帧的回调，旋转 / 分屏后（Manifest 声明了
    // configChanges，Activity 不重建）拉杆拖动还在用旧的可用高度与行高，日历不再 1:1 跟手。
    val latestDragStart by rememberUpdatedState(onDragStart)
    val latestDragUpdate by rememberUpdatedState(onDragUpdate)
    val latestDragEnd by rememberUpdatedState(onDragEnd)
    val expanded = calendarExpanded()
    IconButton(
        onClick = onToggleCalendar,
        modifier = modifier
            .height(MonthMetrics.CALENDAR_HANDLE_HEIGHT.dp)
            .pointerInput(Unit) {
                val sampler = DragVelocitySampler()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    sampler.reset()
                    // 先过 slop 再接管：轻点拉杆不应该取消正在跑的吸附，也不应该夺走横向滑动。
                    var overSlop = 0f
                    val crossing = awaitVerticalTouchSlopOrCancellation(down.id) { change, over ->
                        change.consume()
                        overSlop = over
                    }
                    if (crossing == null) return@awaitEachGesture
                    // 按下点作时间锚，越阈值那段位移才算进速度（第一个样本只当锚点）。
                    sampler.add(down.uptimeMillis, 0f)
                    sampler.add(crossing.uptimeMillis, overSlop)
                    MonthScrollProbe.beginDrag("handle")
                    latestDragStart()
                    // 阈值内的位移补上，避免「起手丢几像素」。
                    if (overSlop != 0f) latestDragUpdate(overSlop.toDp().value)
                    drag(crossing.id) { change ->
                        // 位移取「本次事件相对上次事件」的差，与 Dart 那份
                        // `_onPointerMove` 的 dy 口径一致（不是相对按下点的累计）。
                        val dyPx = change.position.y - change.previousPosition.y
                        sampler.add(change.uptimeMillis, dyPx)
                        change.consume()
                        if (dyPx != 0f) {
                            latestDragUpdate(dyPx.toDp().value)
                        }
                    }
                    // 抬手：速度交给吸附判据（px/s → dp/s，判据常量是 dp 口径）。
                    // 以抬手事件的时刻为准：停住一会儿再松手，速度归零，不沿用停之前那一甩。
                    val upTime = currentEvent.changes.firstOrNull()?.uptimeMillis ?: Long.MAX_VALUE
                    val velocityDp = sampler.velocityPerSecond(nowMillis = upTime).toDp().value
                    latestDragEnd(velocityDp)
                }
            },
    ) {
        Icon(
            imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
            contentDescription = if (expanded) MonthViewStrings.monthViewCollapseCalendar.text
                else MonthViewStrings.monthViewExpandCalendar.text,
            tint = barColor,
            modifier = Modifier.size(20.dp).rotate(if (expanded) -90f else 90f),
        )
    }
}
