package com.mutx163.qingyu.pages.timetable.month

import androidx.compose.foundation.background
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.pages.timetable.TimetableStrings
import com.mutx163.qingyu.pages.timetable.day.DayViewStrings
import com.mutx163.qingyu.pages.timetable.day.parseHexColorOrFallback
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.LocalDateTime

/**
 * 当日议程卡内部的**行内尺寸**（Dart `month_day_agenda.dart` 的实测值）。
 *
 * 与 [MonthOverviewMetrics] 同一套理由：这些是「一张卡内部」的行内间距，不进
 * 整页栅格的 [MonthMetrics]。逐条注明出处，避免 3 / 30 / 44 这类数字散进布局。
 */
internal object MonthAgendaMetrics {

    /** 强调竖条宽度。 */
    const val ACCENT_WIDTH = 3.0

    /** 强调竖条高度。 */
    const val ACCENT_HEIGHT = 30.0

    /** 竖条圆角。 */
    const val ACCENT_RADIUS = 2.0

    /** 竖条与标题之间。 */
    const val ACCENT_GAP = 12.0

    /** 钟点列的固定宽度（左对齐，让所有标题的起始横线对齐）。 */
    const val CLOCK_WIDTH = 56.0

    const val ROW_HEIGHT = 56.0
    const val COMPACT_ROW_HEIGHT = 48.0

    const val ROW_RADIUS = 12.0

    /** 标题与副行之间。 */
    const val SUBTITLE_GAP = 2.0

    /** 正文区与右侧箭头之间。 */
    const val CHEVRON_GAP = 6.0

    /** 右侧箭头尺寸。 */
    const val CHEVRON_SIZE = 18.0

    const val EMPTY_ACTION_GAP = 12.0

    /** 「加课」胶囊的左右内边距。 */
    const val ACTION_PADDING_HORIZONTAL = 12.0

    /** 「加课」胶囊的上下内边距。 */
    const val ACTION_PADDING_VERTICAL = 6.0

    /** 「加课」胶囊圆角（999 = 全圆）。 */
    const val ACTION_RADIUS = 999.0

    /** 「加课」图标尺寸。 */
    const val ACTION_ICON_SIZE = 15.0

    /** 「加课」图标与文字之间。 */
    const val ACTION_ICON_GAP = 4.0

    /** 标题与「停 / 假」角标之间。 */
    const val BADGE_GAP = 6.0
}

/**
 * 月视图选中日的**当日议程**（课程 + 考试 + 日程混排）。
 *
 * @param rows 由 [MonthDayAgendaModel.build] 组装好并按钟点排过序的行。
 * @param onAddCourse 空态卡里的「加课」入口。null = 只留说明文字。
 *   空态是用户最可能想「补点什么」的时刻：这一天什么都没排，说一句「这天没有
 *   安排」然后就没了 —— 手里有活儿要记的人还得自己回首页找加课入口。
 */
@Composable
fun MonthDayAgenda(
    date: LocalDateTime,
    rows: List<MonthAgendaRow>,
    onRowTap: (MonthAgendaRow) -> Unit,
    onOverview: () -> Unit,
    modifier: Modifier = Modifier,
    onAddCourse: (() -> Unit)? = null,
    dayAction: @Composable () -> Unit = {},
) {
    val ink = MonthPanelSurface.ink()
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val rowHeight = if (maxHeight < 220.dp) MonthAgendaMetrics.COMPACT_ROW_HEIGHT.dp
            else MonthAgendaMetrics.ROW_HEIGHT.dp
        MonthPanelCard(
            title = DayViewStrings.dateWithWeekday(date.monthValue, date.dayOfMonth, date.dayOfWeek.value),
            actionLabel = MonthViewStrings.monthOverviewTitle.text,
            onAction = onOverview,
            extraAction = dayAction,
            listMaxHeight = if (rows.isEmpty()) 80.dp else rowHeight * rows.size,
        ) {
            if (MonthDayAgendaModel.isEmpty(rows)) {
                item { EmptyDayBody(ink = ink, onAddCourse = onAddCourse) }
                return@MonthPanelCard
            }
            items(rows.size) { index ->
                val row = rows[index]
                AgendaRow(row = row, ink = ink, minHeight = rowHeight, onTap = { onRowTap(row) })
            }
        }
    }
}

/** 选中日什么都没有：一句说明 + 一个加课入口（都在卡内，不再另起一张卡）。 */
@Composable
private fun EmptyDayBody(
    ink: Color,
    onAddCourse: (() -> Unit)?,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = MonthText.agendaEmpty.text,
            style = MiuixTheme.textStyles.footnote1,
            color = MonthPanelSurface.muted(ink),
        )
        if (onAddCourse != null) {
            Spacer(Modifier.height(MonthAgendaMetrics.EMPTY_ACTION_GAP.dp))
            AddCourseAction(ink = ink, onTap = onAddCourse)
        }
    }
}

/** 卡内的加课小按钮（描边胶囊，不抢卡内其它行）。 */
@Composable
private fun AddCourseAction(
    ink: Color,
    onTap: () -> Unit,
) {
    val secondary = MonthPanelSurface.muted(ink)
    MonthPanelRow(
        onClick = onTap,
        cornerRadius = MonthAgendaMetrics.ACTION_RADIUS.dp,
    ) {
        Row(
            modifier = Modifier
                .border(
                    width = 1.dp,
                    color = ink.copy(alpha = MonthInk.HAIRLINE.toFloat()),
                    shape = RoundedCornerShape(MonthAgendaMetrics.ACTION_RADIUS.dp),
                )
                .padding(
                    horizontal = MonthAgendaMetrics.ACTION_PADDING_HORIZONTAL.dp,
                    vertical = MonthAgendaMetrics.ACTION_PADDING_VERTICAL.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                contentDescription = null,
                tint = secondary,
                modifier = Modifier.size(MonthAgendaMetrics.ACTION_ICON_SIZE.dp),
            )
            Spacer(Modifier.width(MonthAgendaMetrics.ACTION_ICON_GAP.dp))
            Text(
                text = MonthViewStrings.monthViewAgendaAddCourse.text,
                style = MiuixTheme.textStyles.footnote1.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                color = secondary,
                maxLines = 1,
            )
        }
    }
}

/**
 * 卡内的一行议程：钟点 + 色条 + 标题/副行 + 箭头。
 *
 * ⚠️ 它**不再是一张卡**（卡由外面那层提供）：所以这里只画水波纹与内容，
 * 自带一个可点区域保证每行仍能独立点击。
 */
@Composable
private fun AgendaRow(
    row: MonthAgendaRow,
    minHeight: Dp,
    ink: Color,
    onTap: () -> Unit,
) {
    // 竖条：考试固定红、其余用课程/日程自身色（与网格色带同一套语义色）。
    val accent = if (row.kind == MonthAgendaKind.EXAM) {
        MonthPanelAccents.examInk()
    } else {
        parseHexColorOrFallback(
            hex = row.colorHex,
            fallback = MiuixTheme.colorScheme.primary,
        )
    }
    val secondary = MonthPanelSurface.muted(ink)

    MonthPanelRow(
        onClick = onTap,
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = MonthAgendaMetrics.ROW_RADIUS.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.width(MonthAgendaMetrics.CLOCK_WIDTH.dp)) {
                Text(
                    text = row.clockText ?: CLOCK_PLACEHOLDER,
                    style = MiuixTheme.textStyles.footnote1.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                    color = ink,
                    maxLines = 1,
                )
                val end = row.course?.endTime ?: row.exam?.endTime ?: row.schedule?.item?.endTime
                if (!end.isNullOrBlank()) {
                    Text(text = end, style = MiuixTheme.textStyles.footnote2, color = secondary, maxLines = 1)
                }
            }
            Box(
                modifier = Modifier
                    .width(MonthAgendaMetrics.ACCENT_WIDTH.dp)
                    .height(MonthAgendaMetrics.ACCENT_HEIGHT.dp)
                    .background(
                        color = accent,
                        shape = RoundedCornerShape(MonthAgendaMetrics.ACCENT_RADIUS.dp),
                    ),
            )
            Spacer(Modifier.width(MonthAgendaMetrics.ACCENT_GAP.dp))
            Column(modifier = Modifier.weight(1f)) {
                // 假期优先于停课（与周视图 `CourseGridCard` 同一优先级、同一枚 ARB 文案）；
                // 不上的课标题降到副行墨色，与周视图「压淡」同义。
                val badge = when {
                    row.kind == MonthAgendaKind.EXAM -> MonthPanelLabels.exam
                    row.isHoliday -> TimetableStrings.holidayBadgeLabel.text
                    row.isSuspended -> TimetableStrings.suspendedBadgeLabel.text
                    else -> null
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = row.title,
                        style = MiuixTheme.textStyles.body2.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                        color = if (row.isHoliday || row.isSuspended) secondary else ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (badge != null) {
                        Spacer(Modifier.width(MonthAgendaMetrics.BADGE_GAP.dp))
                        Text(
                            text = badge,
                            style = MiuixTheme.textStyles.footnote2.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                            color = secondary,
                            maxLines = 1,
                        )
                    }
                }
                val subtitle = row.subtitle
                if (!subtitle.isNullOrEmpty()) {
                    Spacer(Modifier.height(MonthAgendaMetrics.SUBTITLE_GAP.dp))
                    Text(
                        text = subtitle,
                        style = MiuixTheme.textStyles.footnote1,
                        color = secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(MonthAgendaMetrics.CHEVRON_GAP.dp))
            Icon(
                imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
                contentDescription = null,
                tint = MonthPanelSurface.muted(ink, MonthInk.TERTIARY),
                modifier = Modifier.size(MonthAgendaMetrics.CHEVRON_SIZE.dp),
            )
        }
    }
}

/**
 * 钟点缺失时的占位。
 *
 * 不是文案、不进 ARB：它是「没有值」的排版符号（Dart 原件同样写死 `'--:--'`），
 * 换成任何语言都不变。
 */
private const val CLOCK_PLACEHOLDER = "--:--"
