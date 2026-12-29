package com.mutx163.qingyu.pages.statistics.charts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuCardDefaults
import com.mutx163.qingyu.components.QingyuSectionGap
import com.mutx163.qingyu.components.QingyuSectionTitle
import com.mutx163.qingyu.components.QingyuSheet
import com.mutx163.qingyu.pages.statistics.CourseStatisticsLogic
import com.mutx163.qingyu.pages.statistics.StatisticsMetricView
import com.mutx163.qingyu.pages.statistics.StatisticsMetricsRow
import com.mutx163.qingyu.pages.statistics.StatisticsStrings
import com.mutx163.qingyu.pages.statistics.StatisticsWeekSummary
import com.mutx163.qingyu.pages.timetable.TimetableStrings
import com.mutx163.qingyu.statistics.CourseStat
import com.mutx163.qingyu.statistics.TimeUtilizationStats
import com.mutx163.qingyu.statistics.WeeklyComparison
import com.mutx163.qingyu.statistics.WeeklyStats
import com.mutx163.qingyu.theme.QingyuTheme
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ExpandMore1
import top.yukonga.miuix.kmp.icon.symbol.Months
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun WeekStatsView(
    stats: WeeklyStats,
    currentSemesterWeek: Int?,
    comparison: WeeklyComparison,
    dark: Boolean,
    modifier: Modifier = Modifier,
    timeUtilization: TimeUtilizationStats? = null,
    dateRange: String? = null,
    onWeekSelectorClick: (() -> Unit)? = null,
    onBackToCurrentWeek: (() -> Unit)? = null,
) {
    val isCurrent = WeekStatsModel.isCurrentWeek(stats.weekNumber, currentSemesterWeek)
    val primary = Color(QingyuTheme.primary(dark = dark))
    val secondary = Color(QingyuTheme.secondaryText(dark))
    val summary = CourseStatisticsLogic.buildComparison(comparison, stats.weekNumber)
    var selectedCourse by remember(stats.weekNumber) { mutableStateOf<CourseStat?>(null) }
    var lastCourse by remember { mutableStateOf<CourseStat?>(null) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(QingyuSectionGap),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            QingyuCard(
                modifier = Modifier.weight(1f),
                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                onClick = onWeekSelectorClick,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChartIconBadge(MiuixIcons.Symbol.Months.toImageVector(), primary, dark)
                    Text(WeekStatsModel.weekSelectorLabel(stats.weekNumber), modifier = Modifier.weight(1f))
                    Icon(MiuixIcons.Symbol.ExpandMore1.toImageVector(), contentDescription = null, tint = secondary)
                }
            }
            if (isCurrent) {
                Text(WeekStatsModel.currentWeekHint, style = MiuixTheme.textStyles.footnote1, color = primary)
            }
            if (!isCurrent && onBackToCurrentWeek != null) {
                TextButton(text = TimetableStrings.backToCurrentWeekAction.text, onClick = onBackToCurrentWeek)
            }
        }

        QingyuCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = QingyuCardDefaults.SettingsGroupCorner,
            insideMargin = QingyuCardDefaults.ContentInsideMargin,
            colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer),
        ) {
            StatisticsWeekSummary(view = summary, dark = dark, dateRange = dateRange)
            val chart = DailyChartModel.weekSpec(stats.dailyStats)
            if (chart != null) {
                Spacer(Modifier.height(18.dp))
                Text(ChartsStrings.statisticsDailyDistribution.text, style = MiuixTheme.textStyles.footnote1, color = secondary)
                Spacer(Modifier.height(8.dp))
                DailyChartBody(chart, dark, DailyChartModel.WEEK_CHART_HEIGHT_DP, DailyChartModel.WEEK_LEFT_RESERVE_DP, showValues = true)
            }
            Spacer(Modifier.height(14.dp))
            StatisticsMetricsRow(
                metrics = listOf(
                    StatisticsMetricView(
                        value = stats.busiestDay?.let(StatisticsStrings::weekdayFull) ?: "—",
                        label = StatisticsStrings.storyBusiestDayTitle.text,
                    ),
                    StatisticsMetricView(stats.totalCourses.toString(), ChartsStrings.statisticsCourseCount.text),
                    StatisticsMetricView(stats.dailyStats.count { it.sectionCount == 0 }.toString(), StatisticsStrings.statisticsWeekFreeDays.text),
                ),
                dark = dark,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            QingyuSectionTitle(
                text = ChartsStrings.statisticsNatureRatio.text,
                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            )
            NatureRatioCard(stats = stats.natureStats, dark = dark)
        }

        if (timeUtilization != null && !timeUtilization.isEmpty) {
            TimeUtilizationCard(stats = timeUtilization, dark = dark, weekSections = stats.totalSections)
        }

        if (stats.courseStats.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                QingyuSectionTitle(
                    text = ChartsStrings.statisticsCourseList.text,
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                )
                QingyuCard(modifier = Modifier.fillMaxWidth()) {
                    stats.courseStats.forEach { course ->
                        val row = WeekStatsModel.courseRow(course)
                        val accent = if (row.isRequired) primary else ChartPalette.Purple
                        ArrowPreference(
                            title = row.name,
                            summary = listOf(
                                listOf(row.natureLabel, row.teacher).filter { it.isNotBlank() }.joinToString(" · "),
                                row.slots.joinToString(" · ") { it.short },
                            ).filter { it.isNotEmpty() }.joinToString("\n"),
                            onClick = {
                                lastCourse = course
                                selectedCourse = course
                            },
                            startAction = {
                                Text(row.name.take(1), style = MiuixTheme.textStyles.title4, color = accent)
                            },
                            endActions = {
                                Text("${row.weeklySections} ${ChartsStrings.statisticsSectionsUnit.text}", color = primary)
                            },
                        )
                    }
                }
            }
        }
    }

    QingyuSheet(show = selectedCourse != null, title = lastCourse?.name, onDismissRequest = { selectedCourse = null }) {
        val course = lastCourse ?: return@QingyuSheet
        val row = WeekStatsModel.courseRow(course)
        Column(modifier = Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(listOf(row.natureLabel, row.teacher).filter { it.isNotBlank() }.joinToString(" · "), color = secondary)
            course.slots.zip(row.slots).forEach { (slot, labels) ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(labels.detail, style = MiuixTheme.textStyles.body1)
                    if (slot.location.isNotBlank()) Text(slot.location, style = MiuixTheme.textStyles.footnote1, color = secondary)
                }
            }
        }
    }
}
