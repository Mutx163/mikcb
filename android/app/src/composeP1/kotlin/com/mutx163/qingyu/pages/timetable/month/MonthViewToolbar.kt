package com.mutx163.qingyu.pages.timetable.month

import androidx.compose.foundation.background
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.pages.timetable.day.DayViewStrings
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.LocalDate
import java.time.LocalDateTime
import com.mutx163.qingyu.pages.course.CourseFollowupStrings

/** 展开时月份标题随页移动，收起时显示本周起止日。 */
@Composable
fun MonthViewToolbar(
    year: Int,
    month: Int,
    weekStart: LocalDateTime?,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onBackToCurrentMonth: () -> Unit,
    modifier: Modifier = Modifier,
    pageFraction: Float = 0f,
) {
    val ink = MiuixTheme.colorScheme.onSurfaceContainer
    val muted = ink.copy(alpha = MonthInk.SECONDARY.toFloat())

    Row(
        modifier = modifier
            .fillMaxWidth()
            // 与网格内容同一条左右边线（卡内 11dp = GRID_INNER_PADDING − CELL_GAP）：
            // 左箭头从网格左沿起、标题从第一列日期起，右端的「今天」也停在网格右沿。
            .padding(horizontal = (MonthMetrics.GRID_INNER_PADDING - MonthMetrics.CELL_GAP).dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (weekStart != null) {
            val end = weekStart.plusDays(6)
            val firstLabel = MonthText.dayLabel(weekStart.monthValue, weekStart.dayOfMonth)
            val lastLabel = MonthText.dayLabel(end.monthValue, end.dayOfMonth)
            Text(
                text = "$firstLabel – $lastLabel",
                style = MiuixTheme.textStyles.body2.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                color = ink,
                modifier = Modifier.weight(1f),
                maxLines = 2,
            )
        }
        if (weekStart == null) {
            MonthNavTitle(
                year = year,
                month = month,
                ink = ink,
                muted = muted,
                fraction = pageFraction,
                modifier = Modifier.weight(1f).height(MonthMetrics.CALENDAR_NAV_HEIGHT.dp),
            )
        }
        MonthTodayPill(
            label = MonthText.backToCurrentMonthShort.text,
            ink = MiuixTheme.colorScheme.primary,
            onTap = onBackToCurrentMonth,
        )
        MonthNavArrow(
            forward = false,
            contentDescription = if (weekStart == null) MonthText.previousMonth.text
                else CourseFollowupStrings.reschedulePreviousWeekAction.text,
            tint = muted,
            onTap = onPreviousMonth,
        )
        MonthNavArrow(
            forward = true,
            contentDescription = if (weekStart == null) MonthText.nextMonth.text
                else CourseFollowupStrings.rescheduleNextWeekAction.text,
            tint = muted,
            onTap = onNextMonth,
        )
    }
}

object MonthViewToolbarMetrics {

    /** 左右箭头的**命中**尺寸（正方形）。视觉图标只有 20，命中区 40。 */
    const val ARROW_SIZE = 40.0

    /** 视觉图标尺寸。 */
    const val ICON_SIZE = 20.0

    const val TODAY_PILL_RADIUS = 13.0
}

/**
 * 卡内箭头：**无底**的可点图标（小米日历 / 系统日历在这一行都是裸箭头）。
 *
 * 卡本身已经是一块明确容器，再垫一圈圆底会在白卡顶部画出一排灰点。
 * 用 miuix `IconButton`（组件优先规范；以前是 `Box + clip + clickable` 自拼）。
 */
@Composable
private fun MonthNavArrow(
    forward: Boolean,
    contentDescription: String,
    tint: Color,
    onTap: () -> Unit,
) {
    IconButton(
        onClick = onTap,
        modifier = Modifier.size(MonthViewToolbarMetrics.ARROW_SIZE.dp),
    ) {
        Icon(
            imageVector = if (forward) MiuixIcons.Symbol.ChevronForward.toImageVector() else MiuixIcons.Symbol.ChevronBackward.toImageVector(),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(MonthViewToolbarMetrics.ICON_SIZE.dp),
        )
    }
}

/**
 * 月份标题：有翻页进度时同时画「当前页 / 下一页」两段，按比例横向平移。
 *
 * 两段都在 [clipToBounds] 里：进度为 0 时下一页整段落在裁剪区外，看不见；
 * 滑到一半时两个月各露一半 —— 翻页不是突变。
 */
@Composable
private fun MonthNavTitle(
    year: Int,
    month: Int,
    ink: Color,
    muted: Color,
    fraction: Float,
    modifier: Modifier = Modifier,
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val next = nextMonthOf(year, month)
    BoxWithConstraints(
        modifier = modifier.clipToBounds(),
    ) {
        val slotWidth = maxWidth
        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset(x = -slotWidth * clamped),
            contentAlignment = Alignment.CenterStart,
        ) {
            MonthNavTitleLabel(year, month, ink, muted)
        }
        if (clamped > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .offset(x = slotWidth * (1f - clamped)),
                contentAlignment = Alignment.CenterStart,
            ) {
                MonthNavTitleLabel(next.first, next.second, ink, muted)
            }
        }
    }
}

/** `2026年` + `10月`：年份弱色小一号，月份是主体。 */
@Composable
private fun MonthNavTitleLabel(
    year: Int,
    month: Int,
    ink: Color,
    muted: Color,
) {
    Row {
        Text(
            text = MonthText.yearLabel(year),
            style = MiuixTheme.textStyles.footnote1.shiftWeight(QingyuWeightDelta.SEMIBOLD),
            color = muted,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier.alignByBaseline(),
        )
        Spacer(modifier = Modifier.width(3.dp))
        Text(
            text = MonthText.monthLabel(month),
            style = MiuixTheme.textStyles.title3.shiftWeight(QingyuWeightDelta.BOLD),
            color = ink,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier.alignByBaseline(),
        )
    }
}

/** 「今天」药丸：非本月时出现，点一下回到本月。 */
@Composable
private fun MonthTodayPill(
    label: String,
    ink: Color,
    onTap: () -> Unit,
) {
    Box(
        modifier = Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(MonthViewToolbarMetrics.TODAY_PILL_RADIUS.dp))
            .background(ink.copy(alpha = MonthInk.FILL.toFloat()))
            .clickable(onClick = onTap)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1.shiftWeight(QingyuWeightDelta.SEMIBOLD),
            color = ink,
            maxLines = 1,
        )
    }
}

/** [year]/[month] 的下一个月（12 月 → 次年 1 月）。 */
private fun nextMonthOf(year: Int, month: Int): Pair<Int, Int> {
    val first = LocalDate.of(year, month, 1).plusMonths(1)
    return first.year to first.monthValue
}

/**
 * 月视图的 ARB 文案句柄（渲染层统一出口）。
 *
 * `MonthViewStrings` 已由 Lead 补上**逐键 accessor**（`monthViewTitle` 等），
 * 这里只做两件事：① 把渲染层常用的调用点收成好念的名字；② 提供带占位符的
 * 格式化函数（`yearLabel(2026)` → `2026年`），避免各卡片自己 `filled(...)`。
 *
 * **屏上不许出现中文字面量**：除语义标签的分隔标点外，所有文案都从这里出。
 * 共享层是只读的（Lead 生成），缺键只能在这里补映射。
 */
internal object MonthText {

    val title: ArbText get() = MonthViewStrings.monthViewTitle
    val previousMonth: ArbText get() = MonthViewStrings.monthViewPreviousMonth
    val nextMonth: ArbText get() = MonthViewStrings.monthViewNextMonth
    val backToCurrentMonthShort: ArbText get() = MonthViewStrings.monthViewBackToCurrentMonthShort
    val holidayBadge: ArbText get() = MonthViewStrings.monthViewHolidayBadge
    val adjustedWorkdayBadge: ArbText get() = MonthViewStrings.monthViewAdjustedWorkdayBadge
    val agendaEmpty: ArbText get() = MonthViewStrings.monthViewAgendaEmpty
    val emptyMonthTitle: ArbText get() = MonthViewStrings.monthViewEmptyMonthTitle
    val emptyMonthHint: ArbText get() = MonthViewStrings.monthViewEmptyMonthHint

    /** `2026年` */
    fun yearLabel(year: Int): String =
        MonthViewStrings.monthViewYearSegment.filled("year", year.toString())

    /** `10月` */
    fun monthLabel(month: Int): String =
        MonthViewStrings.monthViewMonthSegment.filled("month", month.toString())

    /** `10月5日`（格子无障碍标签的第一段）。 */
    fun dayLabel(month: Int, day: Int): String =
        MonthViewStrings.monthViewDaySemantics.filled(
            "month" to month.toString(),
            "day" to day.toString(),
        )

    /** `3节课` */
    fun courseCount(count: Int): String =
        MonthViewStrings.monthViewCourseCountSemantics.filled("count", count.toString())

    /** `1场考试` */
    fun examCount(count: Int): String =
        MonthViewStrings.monthViewExamCountSemantics.filled("count", count.toString())

    /** `2个日程` */
    fun scheduleCount(count: Int): String =
        MonthViewStrings.monthViewScheduleCountSemantics.filled("count", count.toString())

    /** 星期表头（`周一`…`周日`）：ARB 里是共享键，日视图那份句柄已经逐字对拍过。 */
    fun weekday(dayOfWeek: Int): String = DayViewStrings.weekdayLabel(dayOfWeek)

    /** `第 17 周`：周次轨文案，复用既有 ARB 键，不新增文案。 */
    fun weekRail(week: Int): String = DayViewStrings.weekLabel(week)
}
