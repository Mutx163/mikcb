package com.mutx163.qingyu.pages.timetable.month

import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import com.mutx163.qingyu.pages.timetable.HomeTopBarActionBall
import com.mutx163.qingyu.pages.timetable.HomeTopBarBallSize
import com.mutx163.qingyu.pages.timetable.WeekdayHeaderMetrics
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.pages.timetable.day.DayViewStrings
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.LocalDate
import java.time.LocalDateTime
import com.mutx163.qingyu.pages.course.CourseFollowupStrings

/** 顶栏与月历共享一份翻页状态，离开月页时解绑。 */
class MonthNavigation internal constructor(
    val pager: PagerState,
    val weekStart: LocalDateTime?,
    val showToday: Boolean,
    val weekIndex: Int?,
    val counts: MonthOverviewCounts,
    internal val scroll: MonthScrollConnection,
    val shift: (Int) -> Unit,
    val today: () -> Unit,
)

internal val LocalMonthNavigation = staticCompositionLocalOf<MutableState<MonthNavigation?>?> { null }

@Composable
internal fun MonthViewHeading(
    navigation: MonthNavigation,
    ink: Color,
    subtitle: String,
    onTitleClick: (() -> Unit)?,
) {
    val muted = ink.copy(alpha = MonthInk.SECONDARY.toFloat())
    val weekStart = navigation.weekStart
    Row(
        modifier = Modifier.fillMaxWidth()
            .height(WeekdayHeaderMetrics.HEIGHT_DP.dp + WeekdayHeaderMetrics.DIVIDER_DP.dp)
            .then(onTitleClick?.let { Modifier.clickable(onClick = it) } ?: Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (weekStart == null) {
            val page = navigation.pager.currentPage.toDouble() + navigation.pager.currentPageOffsetFraction
            val (year, month) = MonthPagerModel.monthOfPage(MonthPagerModel.pagerPage(page))
            MonthNavTitle(
                year = year,
                month = month,
                ink = ink,
                muted = muted,
                fraction = MonthPagerModel.pageFraction(page).toFloat(),
                modifier = Modifier.width(120.dp),
            )
        }
        if (weekStart != null) {
            val end = weekStart.plusDays(6)
            val firstLabel = MonthText.dayLabel(weekStart.monthValue, weekStart.dayOfMonth)
            val lastLabel = MonthText.dayLabel(end.monthValue, end.dayOfMonth)
            Text(
                text = "$firstLabel – $lastLabel",
                style = MiuixTheme.textStyles.body2.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                color = ink,
                maxLines = 1,
            )
        }
        navigation.weekIndex?.let { week ->
            Text(
                text = MonthText.weekRail(week),
                modifier = Modifier.padding(horizontal = 8.dp),
                style = MiuixTheme.textStyles.footnote1,
                color = muted,
                maxLines = 1,
            )
        }
        Text(
            text = subtitle,
            modifier = Modifier.weight(1f),
            style = MiuixTheme.textStyles.footnote2,
            textAlign = TextAlign.End,
            color = muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onTitleClick != null) {
            Icon(
                imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
                contentDescription = null,
                tint = muted,
                modifier = Modifier.size(14.dp).rotate(90f),
            )
        }
    }
}

@Composable
internal fun MonthViewToolbar(
    navigation: MonthNavigation,
    ink: Color,
    modifier: Modifier,
    backdrop: Backdrop?,
    gridMenu: Boolean,
) {
    val counts = navigation.counts
    val summary = buildList {
        add(MonthViewStrings.monthOverviewScheduledDays.filled("count", counts.scheduledDayCount.toString()))
        if (counts.courseCount > 0) add(MonthText.courseCount(counts.courseCount))
        if (counts.examCount > 0) add(MonthText.examCount(counts.examCount))
        if (counts.scheduleCount > 0) add(MonthText.scheduleCount(counts.scheduleCount))
    }
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = summary.joinToString(" · "),
            modifier = Modifier.weight(1f),
            style = MiuixTheme.textStyles.footnote1,
            color = ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (navigation.showToday) {
            MonthAction(backdrop, gridMenu, navigation.today) {
                Text(
                    text = MonthText.backToCurrentMonthShort.text,
                    style = MiuixTheme.textStyles.footnote2.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                    color = ink,
                    maxLines = 1,
                )
            }
        }
        val monthly = navigation.weekStart == null
        MonthAction(backdrop, gridMenu, { navigation.shift(-1) }) {
            Icon(
                imageVector = MiuixIcons.Symbol.ChevronBackward.toImageVector(),
                contentDescription = if (monthly) MonthText.previousMonth.text
                    else CourseFollowupStrings.reschedulePreviousWeekAction.text,
                tint = ink,
                modifier = Modifier.size(20.dp),
            )
        }
        MonthAction(backdrop, gridMenu, { navigation.shift(1) }) {
            Icon(
                imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
                contentDescription = if (monthly) MonthText.nextMonth.text
                    else CourseFollowupStrings.rescheduleNextWeekAction.text,
                tint = ink,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun MonthAction(
    backdrop: Backdrop?,
    gridMenu: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Spacer(Modifier.width(6.dp))
    if (gridMenu) {
        HomeTopBarActionBall(isSystemInDarkTheme(), backdrop, onClick, content)
        return
    }
    GlassIconButton(
        onClick = onClick,
        backdrop = backdrop,
        modifier = Modifier.size(HomeTopBarBallSize),
        size = HomeTopBarBallSize,
    ) { content() }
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
