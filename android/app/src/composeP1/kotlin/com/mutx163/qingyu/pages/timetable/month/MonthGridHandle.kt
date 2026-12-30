package com.mutx163.qingyu.pages.timetable.month

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.draw.rotate
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
fun MonthGridHandle(
    barColor: Color,
    modifier: Modifier = Modifier,
    calendarExpanded: () -> Boolean,
    onToggleCalendar: () -> Unit,
) {
    val expanded = calendarExpanded()
    IconButton(
        onClick = onToggleCalendar,
        modifier = modifier
            .height(MonthMetrics.CALENDAR_HANDLE_HEIGHT.dp),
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

/** 列表使用自身的滚动与惯性。顶栏、网格和空白区也驱动同一个列表。 */
internal class MonthScrollConnection(
    val list: LazyListState,
    private val density: Float,
    private val progress: () -> Float,
    private val onStart: () -> Unit,
    private val onProgress: (Float) -> Unit,
    private val onRelease: (Float, Float) -> Unit,
) : NestedScrollConnection {
    var collapseDistance = 0.0
    var fullscreenDistance = 0.0
    private var dragStart: Float? = null

    private fun move(dy: Float): Offset {
        if (dy == 0f) return Offset.Zero
        val current = progress()
        val drag = MonthPanelModel.dragCalendar(
            current.toDouble(), dy / density.toDouble(), collapseDistance, fullscreenDistance,
            listAtTop = !list.canScrollBackward,
        )
        if (drag.consumed == 0.0) return Offset.Zero
        if (dragStart == null) {
            dragStart = current
            onStart()
            MonthScrollProbe.beginDrag("page")
        }
        onProgress(drag.progress.toFloat())
        MonthScrollProbe.onDragEvent(drag.consumed.toFloat())
        return Offset(0f, drag.consumed.toFloat() * density)
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        return move(available.y)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
        // 列表刚好在本次移动中到顶，余量不用等下一次触摸。
        return move(available.y)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        val start = dragStart ?: return Velocity.Zero
        dragStart = null
        val velocity = available.y / density
        val end = progress()
        MonthScrollProbe.endDrag(velocity.toDouble(), start, end)
        onRelease(start, velocity)
        if (end == 0f && velocity <= 0f) return Velocity.Zero
        return Velocity(0f, available.y)
    }
}

internal fun Modifier.monthScroll(connection: MonthScrollConnection): Modifier =
    nestedScroll(connection).scrollable(
        state = connection.list,
        orientation = Orientation.Vertical,
        reverseDirection = true,
    )
