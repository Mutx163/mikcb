package com.mutx163.qingyu.pages.timetable.month

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** 星期、日期和底部拉杆共享卡面。 */
@Composable
fun MonthCalendarCard(
    modifier: Modifier = Modifier,
    calendarExpanded: () -> Boolean,
    onToggleCalendar: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    MonthSurface(modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = MonthMetrics.GRID_INNER_PADDING.dp),
            content = content,
        )
        MonthGridHandle(
            barColor = MonthPanelSurface.muted(MonthPanelSurface.ink()),
            calendarExpanded = calendarExpanded,
            onToggleCalendar = onToggleCalendar,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
