package com.mutx163.qingyu.pages.timetable.month

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.LocalDateTime

/** 星期和日期使用同一组列宽，折叠后只组合当前自然周。 */
@Composable
fun MonthGrid(
    grid: MonthGrid,
    today: LocalDateTime,
    selectedDate: LocalDateTime?,
    onDayTap: (LocalDateTime) -> Unit,
    rowHeight: Dp,
    modifier: Modifier = Modifier,
    /** 窗口露几行（**含小数**：拖拽时直线插值，收起态≈1）。**在测量阶段才读**（见 [heightDeferred]）。 */
    visibleRows: () -> Float = { grid.rowsInMonth.toFloat() },
    /**
     * 内容上移量（收起时把保留行顶到窗口顶端）。**在绘制阶段才读**（`graphicsLayer` lambda）。
     *
     * 这两个量都是拖拽进度的函数；写成普通参数会让页面每帧重组（并把版面账重算一遍），
     * 改成 lambda 后进度变化只让测量的那几层重新测量 / 重放绘图层，数值不变。
     */
    rowOffset: () -> Dp = { 0.dp },
    weekRow: Int? = null,
    showWeekNumbers: Boolean = true,
) {
    // 诊断探针：拖拽时这一层应为 0 次（42 格的状态都由参数驱动，不该每帧重组）。
    SideEffect { MonthScrollProbe.bump(MonthScrollProbe.C_GRID_COMPOSE) }

    val headerInk = MiuixTheme.colorScheme.onSurfaceContainer.copy(alpha = MonthInk.SECONDARY.toFloat())
    val weekNumberColumnVisible = showWeekNumbers && grid.hasSemester
    val todayDay = dayOnly(today)
    val selectedDay = selectedDate?.let { dayOnly(it) }

    // 诊断探针：只数「这一页网格画了几次」。非诊断包不挂这一层，正式包的绘制链不变。
    val probedModifier = if (MonthScrollProbe.enabled) {
        modifier.drawWithContent {
            MonthScrollProbe.bump(MonthScrollProbe.C_GRID_DRAW)
            drawContent()
        }
    } else {
        modifier
    }

    Column(modifier = probedModifier) {
        // 表头：钉在固定高度（与页面行高预算、裁剪窗口上沿同一个数）。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(MonthGridMetrics.HEADER_HEIGHT.dp),
        ) {
            if (weekNumberColumnVisible) {
                Box(
                    modifier = Modifier.width(MonthGridMetrics.WEEK_LABEL_WIDTH.dp).fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = MonthViewStrings.monthOverviewRailLabel.text,
                        style = MiuixTheme.textStyles.footnote2,
                        color = headerInk,
                        maxLines = 1,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
            }
            for (dayOfWeek in 1..MonthGridModel.DAYS_PER_ROW) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = MonthText.weekday(dayOfWeek),
                        style = MiuixTheme.textStyles.footnote2.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                        color = headerInk,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
            }
        }

        if (weekRow != null) {
            val week = grid.weeks[weekRow]
            MonthWeekRow(
                week = week.copy(days = week.days.map { it.copy(isOutsideMonth = false) }),
                weekNumberColumnVisible = weekNumberColumnVisible,
                railInk = headerInk,
                rowHeight = rowHeight,
                today = todayDay,
                selectedDate = selectedDay,
                onDayTap = onDayTap,
            )
            return@Column
        }

        val windowRows = { visibleRows().coerceIn(1f, grid.rowsInMonth.toFloat()) }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                // 高度在**测量阶段**才读进度（见 [heightDeferred]）：拖拽时只重测这一层。
                .heightDeferred { rowHeight * windowRows() }
                .clipToBounds(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight(Alignment.Top, unbounded = true)
                    .requiredHeight(rowHeight * grid.rowsInMonth)
                    // 平移用 graphicsLayer（绘制期变换，不触发子项重新测量/布局）：
                    // 每帧只改这一个平移量，42 格不必逐帧重排；位移量同样在**绘制阶段**才读。
                    .graphicsLayer { translationY = -rowOffset().toPx() },
            ) {
                for (row in 0 until grid.rowsInMonth) {
                    MonthWeekRow(
                        week = grid.weeks[row],
                        weekNumberColumnVisible = weekNumberColumnVisible,
                        railInk = headerInk,
                        rowHeight = rowHeight,
                        today = todayDay,
                        selectedDate = selectedDay,
                        onDayTap = onDayTap,
                    )
                }
            }
        }
    }
}

/** 一行 7 格（含左侧周次行标）。 */
@Composable
private fun MonthWeekRow(
    week: MonthWeek,
    weekNumberColumnVisible: Boolean,
    railInk: Color,
    rowHeight: Dp,
    today: LocalDateTime,
    selectedDate: LocalDateTime?,
    onDayTap: (LocalDateTime) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(rowHeight),
    ) {
        if (weekNumberColumnVisible) {
            Box(
                modifier = Modifier
                    .width(MonthGridMetrics.WEEK_LABEL_WIDTH.dp)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                val weekIndex = week.weekIndex
                if (weekIndex != null) {
                    Text(
                        text = weekIndex.toString(),
                        style = MiuixTheme.textStyles.footnote2,
                        color = railInk,
                        maxLines = 1,
                        modifier = Modifier
                            .padding(bottom = MonthMetrics.CELL_MARK_SLOT_HEIGHT.dp)
                            .semantics { contentDescription = MonthText.weekRail(weekIndex.toInt()) },
                    )
                }
            }
        }
        for (day in week.days) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                MonthDayCell(
                    entry = day,
                    isToday = day.date == today,
                    isSelected = selectedDate != null && day.date == selectedDate,
                    onTap = { onDayTap(day.date) },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/** 网格的几何常量（与 [MonthMetrics] 同源，不另发明数值）。 */
object MonthGridMetrics {

    /**
     * 星期表头行高度。
     *
     * 取 40 = 周/日视图星期栏高度（`WeekdayHeaderMetrics.HEIGHT_DP`），三视图顶栏不分家
     * ——2026-10-20 卡顶导航行同款口径（用户报过「顶栏不一样高」），2026-12-04 用户又报
     * 「月视图星期栏比其他小很多」：表头沿用旧版 Dart 的 24dp，独立月视图页因此矮一截。
     *
     * 页面算「可用高度 → 行高」时要扣掉它；收起态裁剪窗口的上沿也是它。
     */
    const val HEADER_HEIGHT = 40.0

    const val WEEK_LABEL_WIDTH = 32.0

    /** 行高可读下限：再矮日号与色带会挤在一起。 */
    const val MIN_ROW_HEIGHT = 44.0

    /** 行高舒适上限：屏幕很高时别把格子拉成大方块。 */
    const val MAX_ROW_HEIGHT = 78.0

    /** 按可用宽度算行高（正方形目标），并钳在可读区间内。 */
    fun rowHeightFor(availableWidthDp: Double): Double =
        MonthMetrics.gridRowHeight(availableWidthDp, WEEK_LABEL_WIDTH)
            .coerceIn(MIN_ROW_HEIGHT, MAX_ROW_HEIGHT)
}

/** 日历卡的一行需要多少高度（表头 + N 行），页面算卡片高度时用。 */
fun monthCalendarGridHeight(rows: Int, rowHeight: Dp): Dp =
    MonthGridMetrics.HEADER_HEIGHT.dp + rowHeight * rows

/** 归一到当天 00:00（日历日口径）。 */
private fun dayOnly(value: LocalDateTime): LocalDateTime =
    LocalDateTime.of(value.year, value.monthValue, value.dayOfMonth, 0, 0)

/**
 * 与 `Modifier.height(...)` 在**测量与摆放上等价**、但高度在**测量阶段才读**的高度修饰器。
 *
 * 月视图的卡高 / 表格窗口高都是拖拽进度的函数。写成 `Modifier.height(dp)`（组合期读值）
 * 会让每个指针事件都重组整页；换成这里的 measure lambda 之后，进度变化只让这几处
 * 重新测量 / 布局，不再牵连组合。测量/摆放语义与 `height(...)` 对齐：同样按父约束
 * 夹在 minHeight/maxHeight 之间，同样把子项钉成这个固定高，摆放尺寸同样取子项实测值。
 *
 * ## 限制：不参与 intrinsic 测量
 *
 * `Modifier.height` 是 `SizeElement`，它的布局节点会如实回答 intrinsic 查询；这里是
 * `Modifier.layout {}`，**不提供 intrinsic 查询能力**——上层若有 intrinsics 需求
 *（`IntrinsicSize.Min/Max`、`Modifier.height(IntrinsicSize.*)`、`Row`/`Column` 的
 * intrinsic 布局等），拿到的答案不可依赖。当前调用链（卡片与表格窗口的直接高度）
 * 没有任何 intrinsic 查询，所以安全；**新增用法时必须确认所在位置不做 intrinsic 查询**。
 *
 * 只用于「值由 lambda 给出」的场景；普通固定高度继续用 `Modifier.height`。
 */
internal fun Modifier.heightDeferred(height: () -> Dp): Modifier = layout { measurable, constraints ->
    // 按父约束夹一下（等价 `Modifier.height(...)` 的 constrain 行为）。这里用内联
    // `coerceIn` 而不是 `Constraints.constrainHeight`：本仓这个 Compose 版本的
    // `Constraints` 没有那个成员。
    val h = height().roundToPx().coerceIn(constraints.minHeight, constraints.maxHeight)
    val placeable = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}
