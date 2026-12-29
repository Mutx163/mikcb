package com.mutx163.qingyu.pages.statistics

import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.mutx163.qingyu.pages.statistics.charts.WeekStatsView
import com.mutx163.qingyu.pages.timetable.WeekSelectorSheet
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuCardDefaults
import com.mutx163.qingyu.components.QingyuEmptyState
import com.mutx163.qingyu.components.QingyuPageCardMargin
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageScaffold
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.components.QingyuSectionTitle
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.pages.course.CourseFollowupStrings
import com.mutx163.qingyu.pages.statistics.charts.AchievementModel
import com.mutx163.qingyu.pages.statistics.charts.ChartCardHeader
import com.mutx163.qingyu.pages.statistics.charts.ChartIconBadge
import com.mutx163.qingyu.pages.statistics.charts.DailyChartCard
import com.mutx163.qingyu.pages.statistics.charts.ChartPalette
import com.mutx163.qingyu.pages.statistics.charts.DonutRingCanvas
import com.mutx163.qingyu.pages.statistics.charts.achievementAccentColor
import com.mutx163.qingyu.theme.QingyuTheme
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Community
import top.yukonga.miuix.kmp.icon.symbol.Location
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Replace
import top.yukonga.miuix.kmp.icon.symbol.Report
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.icon.symbol.TopDownloads
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 课程统计主页 · Compose 渲染层（Phase 3）。
 *
 * 对应 Flutter `lib/screens/course_statistics_screen.dart`（账单式：学期 / 周 双视图）：
 * - 顶栏：返回 + "课程统计"；**有数据时**才出现设置与分享两个动作；
 * - 学期视图：学期进度和总览 → 本周小结 → 每日平均课时 → 勋章 → 数据故事 → 必修 / 选修 → 深度分析；
 * - 周视图：分段 → 完整周视图（周选择器 + 本周小结 + 每日课时分布 + 必/选修比例 + 时间利用 + 课程明细）；
 * - 成就徽章：点击徽章呼出详情弹层（OverlayBottomSheet）；
 * - 无课程时是空态（图标 + "暂无课程数据" + "添加课程后即可查看统计"）。
 *
 * 数据口径全部来自 [CourseStatisticsViewState]（模型层已算好），这里只画。
 *
 * ## 版式（2026-10-28 按页面样式规则 R1..R6 重排）
 *
 * 原先自己 `Scaffold + TopAppBar + Column + verticalScroll`，并写了 36 处字面量字号
 * 与 4 处写死颜色。现在：顶栏/返回键/折叠行为走 [QingyuPageScaffold]（R1）；
 * 主滚动走 [QingyuPageList]（R2，惰性列表 + 滚动条 + 末端触感）；
 * 卡片走 [QingyuCard]（R3，按压反馈 + 语义圆角）；分组标题走 [QingyuSectionTitle]（R6）。
 *
 * ### 字号映射（R4）
 *
 * 官方字阶只有 11 / 13 / 14 / 16 / 17 / 18 / 20 / 24 / 32 这几档，本页原先用的
 * 10 / 11 / 12 / 13 / 14 / 15 / 16 / 18 / 24 里有几个不在档上，按下表就近落到字阶：
 *
 * | 原值 | 字阶 | 说明 |
 * |---|---|---|
 * | 10 / 11 / 12 | `footnote2`(11) | 卡内说明、轴标签、徽标小字 |
 * | 13 | `footnote1`(13) | 空态提示、无数据文案 |
 * | 14 | `body2`(14) | 正文、图例、故事内容 |
 * | 15 | `main`(17) | 卡片/行标题：Dart 对应 `listTitle` = 17（`hyperos_miuix_spec.dart:80`），
 * 且本仓行标题的既有约定也是 `main` |
 * | 16 | `body1`(16) | 空态标题、徽章星标 |
 * | 18 | `title4`(18) | 中号读数（Dart `metricMedium` = 18） |
 * | 24 | `title2`(24) | 大号读数（Dart `metricLarge` = 24） |
 */
@Composable
fun CourseStatisticsPage(
    viewState: CourseStatisticsViewState,
    onBack: () -> Unit,
    onTabSelected: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    /**
     * 分享统计成果图；`null` = 宿主没接 ⇒ **不画**入口（不画点了没反应的假按钮）。
     *
     * 能力本身**已在**（2026-11-14 核对）：光栅化 `StatisticsShareImageRender.renderPng`、
     * `FileProvider`、`ACTION_SEND` 全在 `StatisticsShareIntent.kt`；壳 `e.statistics` 传的是
     * `onOpenShare = { showExportSheet = true }`（`ShellPageIndex.kt:1862`，先弹「导出模块」
     * 弹层、选完再渲染长图）。早先这里写「当前 Kotlin 侧缺光栅化 + 系统分享」，已不符。
     *
     * 2026-10-30 质量审核 P0-4：原先壳传 `onOpenShare = {}`，图标照常显示、点了什么都不发生。
     * 按本仓既定口径（`CourseActionSheetModel` 对「单节课提醒」一行同款）：
     * **与其画一个点了没反应的入口，不如诚实地不画**。
     */
    onOpenShare: (() -> Unit)? = null,
    onWeekChanged: (Int) -> Unit,
    onOpenAnalysis: (StatisticsAnalysisModule) -> Unit,
    onOpenSessions: () -> Unit,
    isExporting: Boolean = false,
) {
    val dark = isSystemInDarkTheme()
    val currentSelectableWeek = viewState.currentWeek.takeIf { it in 1..viewState.semesterWeekCount }
    var activeAchievementDetail by remember { mutableStateOf<AchievementView?>(null) }
    // 周次选择弹层（2026-11-05 审核修复：复用 timetable 域现成的 [WeekSelectorSheet]，
    // 替换「点一下 +1、到头回 1」的循环——卡片右侧箭头本来就是「展开选周」的语义，
    // 与 Dart `_showPicker`（`week_selector_picker_sheet.dart`）同口径）。
    var showWeekPicker by remember { mutableStateOf(false) }
    // 分段切换时列表会保留滚动位置：学期视图滚到深处再切到周视图，
    // 周视图只剩 1 个 item，会停在中段而不是从头看。切分段就回到顶部。
    val listState = rememberLazyListState()
    LaunchedEffect(viewState.selectedTabIndex) { listState.scrollToItem(0) }

    // 顶栏 / 返回键 / 折叠行为 / 容器底色统一走共享骨架（规则 R1）。
    // Dart 原件 lib/screens/course_statistics_screen.dart:122 走 HyperosSubpage，
    // collapsibleLargeTitle 默认 true ⇒ 用骨架的默认变体（可折叠大标题）。
    QingyuPageScaffold(
        title = viewState.title,
        onBack = onBack,
        actions = {
            if (viewState.showHeaderActions) {
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Settings.toImageVector(),
                        contentDescription = StatisticsStrings.statisticsSettingsTitle.text,
                        tint = Color(QingyuTheme.actionIcon(dark)),
                    )
                }
                if (onOpenShare != null) {
                    IconButton(onClick = { if (!isExporting) onOpenShare.invoke() }) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Share.toImageVector(),
                            contentDescription = StatisticsStrings.statisticsShareLabel.text,
                            tint = Color(QingyuTheme.actionIcon(dark)),
                        )
                    }
                }
            }
        },
    ) {
        if (!viewState.hasData) {
            // 空态自己不吃内边距，这里补一层，免得内容钻到顶栏底下。
            // 方案 C09：发布版 `course_statistics_screen.dart:336-345` 走共享构件（17/14）。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                QingyuEmptyState(
                    icon = MiuixIcons.Symbol.Report.toImageVector(),
                    title = viewState.emptyTitle,
                    description = viewState.emptyHint,
                )
            }
        } else {
            // 官方页面骨架（规则 R2）：惰性列表 + 右侧滚动条 + 末端触感 + 顶栏折叠联动。
            // 横向 12dp 是卡片外边距；卡内统一 16dp、分组标题也传 16dp 横向，
            // 于是「卡片文字 / 分组标题」左缘都是 12+16=28（官方轴线）。
            QingyuPageList(
                innerPadding = innerPadding,
                state = listState,
                scrollBehavior = scrollBehavior,
                horizontalPadding = QingyuPageCardMargin,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "tabs") {
                    // Dart `course_statistics_screen.dart:194-207` 用 HyperosTabRow，
                    // 默认 contour 样式 ⇒ 官方 `TabRowWithContour`（超椭圆轨道 +
                    // 连续滑动指示器 + 「第几个/共几个」语义）。原先手拼 Box+clickable
                    // 属于自研交互，热区也只有约 36dp。
                    TabRowWithContour(
                        tabs = viewState.tabs,
                        selectedTabIndex = viewState.selectedTabIndex,
                        onTabSelected = onTabSelected,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                    )
                }

                val semester = viewState.semester
                if (viewState.selectedTabIndex == 0 && semester != null) {
                    item(key = "semesterProgress") {
                        SemesterProgressCard(view = semester.progress, metrics = semester.overview, dark = dark)
                    }
                    item(key = "weeklyComparison") {
                        QingyuCard(
                            modifier = Modifier.fillMaxWidth(),
                            insideMargin = QingyuCardDefaults.ContentInsideMargin,
                        ) {
                            StatisticsWeekSummary(view = semester.comparison, dark = dark)
                        }
                    }
                    item(key = "dailyDistribution") {
                        DailyChartCard(
                            spec = semester.dailyChart,
                            dark = dark,
                            title = StatisticsStrings.statisticsDailyAverageTitle.text,
                            showValues = true,
                        )
                    }
                    if (semester.achievements.isNotEmpty()) {
                        item(key = "achievements") {
                            QingyuCard(
                                modifier = Modifier.fillMaxWidth(),
                                insideMargin = QingyuCardDefaults.ContentInsideMargin,
                            ) {
                                ChartCardHeader(
                                    title = StatisticsStrings.statisticsAchievementsTitle.text,
                                    icon = MiuixIcons.Symbol.TopDownloads.toImageVector(),
                                    accent = ChartPalette.Orange,
                                    dark = dark,
                                    trailing = StatisticsStrings.statisticsMedalUnlockedCount.filled(
                                        "done" to semester.achievements.count { it.isUnlocked }.toString(),
                                        "total" to semester.achievements.size.toString(),
                                    ),
                                )
                                Spacer(Modifier.height(12.dp))
                                AchievementGrid(
                                    achievements = semester.achievements,
                                    dark = dark,
                                    onAchievementClick = { activeAchievementDetail = it },
                                )
                            }
                        }
                    }
                    if (semester.showStoriesSection) {
                        item(key = "stories") {
                            SectionBlock(StatisticsStrings.statisticsStoriesTitle.text) {
                                StoryList(stories = semester.stories, dark = dark)
                            }
                        }
                    }
                    item(key = "natureRatio") {
                        SectionBlock(StatisticsStrings.statisticsNatureRatio.text) {
                            NatureRatioBlock(view = semester.nature, dark = dark)
                        }
                    }
                    item(key = "more") {
                        // 行内是官方 ArrowPreference（自带 16dp 内边距与按压反馈），
                        // 卡片只留 2dp 呼吸位，避免叠成 32dp。
                        SectionBlock(
                            title = StatisticsStrings.statisticsMoreTitle.text,
                            insideMargin = PaddingValues(vertical = 2.dp),
                        ) {
                            AnalysisEntryList(
                                entries = viewState.analysisEntries,
                                onOpenAnalysis = onOpenAnalysis,
                                onOpenSessions = onOpenSessions,
                                dark = dark,
                            )
                        }
                    }
                } else {
                    val week = viewState.week
                    if (week != null) {
                        item(key = "week") {
                            val weeklyStats = week.weeklyStats
                            val comparison = week.comparison
                            if (weeklyStats != null && comparison != null) {
                                WeekStatsView(
                                    stats = weeklyStats,
                                    currentSemesterWeek = currentSelectableWeek,
                                    comparison = comparison,
                                    dark = dark,
                                    timeUtilization = week.timeUtilization,
                                    dateRange = week.dateRange,
                                    onWeekSelectorClick = { showWeekPicker = true },
                                    onBackToCurrentWeek = currentSelectableWeek?.let { week -> { onWeekChanged(week) } },
                                )
                            } else {
                                WeekOverviewCard(
                                    week = week,
                                    currentWeek = viewState.currentWeek,
                                    onWeekChanged = onWeekChanged,
                                    dark = dark,
                                )
                            }
                        }
                    }
                }
            }
        }

        AchievementDetailSheet(
            achievement = activeAchievementDetail,
            achievements = viewState.semester?.achievements.orEmpty(),
            dark = dark,
            onSelect = { activeAchievementDetail = it },
            onDismiss = { activeAchievementDetail = null },
        )

        // 周次选择弹层：可选周 = 1..学期总周数（Dart `settings.availableWeeks` 同口径），
        // 「回本周」由弹层内部按 currentSemesterWeek 自行显隐（TimetableWeekPage 同款接线）。
        WeekSelectorSheet(
            show = showWeekPicker,
            availableWeeks = (1..viewState.semesterWeekCount).toList(),
            visibleWeek = viewState.selectedWeek,
            currentSemesterWeek = currentSelectableWeek,
            onDismiss = { showWeekPicker = false },
            onSelect = { week ->
                showWeekPicker = false
                if (week != viewState.selectedWeek) onWeekChanged(week)
            },
        )
    }
}

// ── 分组块（HyperosSettingsBlock = 块头 + 卡片） ──

/**
 * 一个「分组块」：官方 `SmallTitle` 分组标题 + 一张卡片。
 *
 * 标题不再自己拼 `Text(13sp) + padding(start = 4.dp)`——那对不齐官方那条
 * 「页面 0 → Card 12 → Preference 16 = 文字左缘 28」的轴线（规则 R6），
 * 改走 [QingyuSectionTitle]（内部就是官方 `SmallTitle`，自带 28dp 左缘）。
 */
@Composable
private fun SectionBlock(
    title: String,
    insideMargin: PaddingValues = PaddingValues(16.dp),
    content: @Composable () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        // 列表已统一加 12dp：标题再缩 16dp ⇒ 文字左缘 28，与卡内 16dp 对齐。
        QingyuSectionTitle(
            text = title,
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        )
        QingyuCard(modifier = Modifier.fillMaxWidth(), insideMargin = insideMargin) {
            content()
        }
    }
}

@Composable
private fun SemesterProgressCard(
    view: SemesterProgressView,
    metrics: List<StatisticsMetricView>,
    dark: Boolean,
) {
    val primary = Color(QingyuTheme.primary(dark = dark))
    val secondary = Color(QingyuTheme.secondaryText(dark))
    QingyuCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = QingyuCardDefaults.SettingsGroupCorner,
        insideMargin = QingyuCardDefaults.ContentInsideMargin,
        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.primary.copy(alpha = if (dark) 0.13f else 0.08f)
            .compositeOver(MiuixTheme.colorScheme.surfaceContainer)),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(modifier = Modifier.weight(0.42f), contentAlignment = Alignment.Center) {
                BoxWithConstraints(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { view.percent.toFloat() },
                        size = maxWidth.coerceAtMost(132.dp),
                        strokeWidth = 9.dp,
                        colors = ProgressIndicatorDefaults.progressIndicatorColors(
                            foregroundColor = primary,
                            backgroundColor = primary.copy(alpha = 0.16f),
                        ),
                    )
                    Text(
                        text = view.percentText,
                        style = MiuixTheme.textStyles.title2.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                        color = primary,
                        maxLines = 1,
                    )
                }
            }
            Column(
                modifier = Modifier.weight(0.58f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(view.title, style = MiuixTheme.textStyles.body2, color = secondary)
                Text(view.weekLabel, style = MiuixTheme.textStyles.title3.shiftWeight(QingyuWeightDelta.SEMIBOLD))
                view.factLabel?.let { Text(it, style = MiuixTheme.textStyles.footnote2, color = secondary) }
                Text(view.detailLabel, style = MiuixTheme.textStyles.footnote1)
                view.remainingLabel?.let { Text(it, style = MiuixTheme.textStyles.footnote1, color = primary) }
            }
        }
        if (metrics.isNotEmpty()) {
            val (courses, sections, _, streak) = metrics
            Spacer(Modifier.height(16.dp))
            StatisticsMetricsRow(
                listOf(courses, sections.copy(label = StatisticsStrings.statisticsWeekScheduledToDate.text), streak),
                dark,
            )
        }
        view.rangeLabel?.let { range ->
            Text(
                text = range,
                style = MiuixTheme.textStyles.footnote2,
                color = secondary,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

@Composable
internal fun StatisticsMetricsRow(metrics: List<StatisticsMetricView>, dark: Boolean) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        metrics.forEach { metric ->
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = metric.value,
                    style = MiuixTheme.textStyles.title4.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                    color = if (metric.highlight) Color(QingyuTheme.primary(dark = dark)) else Color(QingyuTheme.primaryText(dark)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(metric.label, style = MiuixTheme.textStyles.footnote2, color = Color(QingyuTheme.secondaryText(dark)))
            }
        }
    }
}

@Composable
internal fun StatisticsWeekSummary(view: WeeklyComparisonView, dark: Boolean, dateRange: String? = null) {
    val secondary = Color(QingyuTheme.secondaryText(dark))
    val primary = Color(QingyuTheme.primary(dark = dark))
    val deltaColor = when (view.deltaTone) {
        DeltaTone.UP -> Color(QingyuTheme.error(dark))
        DeltaTone.DOWN -> Color(QingyuTheme.success(dark))
        DeltaTone.FLAT -> secondary
    }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(dateRange ?: view.weekLabel, style = MiuixTheme.textStyles.footnote1, color = secondary)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
            Column(modifier = Modifier.weight(1f)) {
                Text(view.weekSectionsValue, style = MiuixTheme.textStyles.title1.shiftWeight(QingyuWeightDelta.SEMIBOLD), color = primary)
                Text(view.weekSectionsLabel, style = MiuixTheme.textStyles.footnote1)
            }
            Column(modifier = Modifier.weight(1.15f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(view.newSemesterHint ?: view.deltaLabel, style = MiuixTheme.textStyles.body2, color = deltaColor)
                Text(
                    text = "${view.averageLabel} ${view.averageValue} ${StatisticsStrings.statisticsSectionsUnit.text}",
                    style = MiuixTheme.textStyles.footnote1,
                    color = secondary,
                )
            }
        }
    }
}

// ── 成就徽章（4 列） ──

@Composable
private fun AchievementGrid(
    achievements: List<AchievementView>,
    dark: Boolean,
    onAchievementClick: (AchievementView) -> Unit,
) {
    if (achievements.isEmpty()) return
    val columns = 4
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        achievements.chunked(columns).forEach { rowItems ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                rowItems.forEach { item ->
                    AchievementBadge(
                        item = item,
                        dark = dark,
                        onClick = { onAchievementClick(item) },
                        modifier = Modifier.weight(1f),
                    )
                }
                // 补齐末行，保持列宽一致
                repeat(columns - rowItems.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun AchievementBadge(
    item: AchievementView,
    dark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = achievementAccentColor(AchievementModel.accentOf(item.id))
    QingyuCard(
        modifier = modifier,
        insideMargin = PaddingValues(vertical = 6.dp, horizontal = 2.dp),
        onClick = onClick,
        colors = CardDefaults.defaultColors(color = accent.copy(alpha = 0.07f).compositeOver(MiuixTheme.colorScheme.surfaceContainer)),
    ) {
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            StatisticsMedalThumbnail(id = item.id, unlocked = item.isUnlocked)
            Text(
                text = item.name,
                style = MiuixTheme.textStyles.footnote2.shiftWeight(QingyuWeightDelta.MEDIUM),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                text = item.progressLabel ?: item.statusLabel,
                style = MiuixTheme.textStyles.footnote2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                color = if (item.isUnlocked) accent else Color(QingyuTheme.secondaryText(dark)),
            )
        }
    }
}

// ── 数据故事（** 片段加粗） ──

@Composable
private fun StoryList(stories: List<StoryView>, dark: Boolean) {
    Column(modifier = Modifier.fillMaxWidth()) {
        stories.forEachIndexed { index, story ->
            if (index > 0) {
                // 原行间细线删掉（官方 demo 行列表无线），块间用 20dp 间距承接原线上下的 10+10dp。
                Spacer(modifier = Modifier.height(20.dp))
            }
            Text(
                text = story.title,
                style = MiuixTheme.textStyles.footnote2,
                color = Color(QingyuTheme.secondaryText(dark)),
            )
            Text(
                text = boldSegments(story.content),
                style = MiuixTheme.textStyles.body2,
                lineHeight = 19.sp,
                color = Color(QingyuTheme.primaryText(dark)),
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/** ARB 正文里的 `**text**` 加粗片段（对齐 Dart `_buildRichContent`）。 */
// 顶层预编译：boldSegments 直接写在 Text(text = …) 的组合路径里，原先每次重组
// 都重新 new 一个 Regex 再全文扫描；正则与输入无关，提为常量只编一次。
private val BOLD_SEGMENT_PATTERN = Regex("""\*\*(.*?)\*\*""")

/** 把 ARB 正文里的 `**text**` 解析成加粗片段（对齐 Dart `_buildRichContent`）。 */
private fun boldSegments(content: String): AnnotatedString = buildAnnotatedString {
    var lastEnd = 0
    for (match in BOLD_SEGMENT_PATTERN.findAll(content)) {
        if (match.range.first > lastEnd) {
            append(content.substring(lastEnd, match.range.first))
        }
        pushStyle(SpanStyle().shiftWeight(QingyuWeightDelta.SEMIBOLD))
        append(match.groupValues[1])
        pop()
        lastEnd = match.range.last + 1
    }
    if (lastEnd < content.length) {
        append(content.substring(lastEnd))
    }
}

// ── 必修 / 选修 ──

@Composable
private fun NatureRatioBlock(view: NatureRatioView, dark: Boolean) {
    if (!view.hasData) {
        Text(
            text = StatisticsStrings.statisticsNoData.text,
            style = MiuixTheme.textStyles.footnote1,
            color = Color(QingyuTheme.secondaryText(dark)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            textAlign = TextAlign.Center,
        )
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Box(modifier = Modifier.size(100.dp), contentAlignment = Alignment.Center) {
            // 与周视图共用同一个环图内核（环厚 20 / 孔 28、缺失侧 18/32、2° 段间隙，
            // 单侧为 0 时补 12% 占位弧）。不再从格式化后的百分比反解弧角。
            DonutRingCanvas(
                requiredCount = view.requiredCount,
                electiveCount = view.electiveCount,
                modifier = Modifier.size(100.dp),
            )
            if (view.missingLabel != null) {
                Text(
                    text = view.missingLabel,
                    style = MiuixTheme.textStyles.footnote2,
                    textAlign = TextAlign.Center,
                    color = Color(QingyuTheme.secondaryText(dark)),
                    modifier = Modifier
                        .semantics { contentDescription = view.missingLabel }
                        .padding(horizontal = 6.dp),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            view.legend.forEach { legend ->
                val color = if (legend.isRequired) ChartPalette.Blue else ChartPalette.Purple
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(color),
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 8.dp),
                    ) {
                        Text(
                            text = legend.label,
                            style = MiuixTheme.textStyles.body2,
                            color = Color(QingyuTheme.primaryText(dark)),
                        )
                        Text(
                            text = legend.detail,
                            style = MiuixTheme.textStyles.footnote2,
                            color = Color(QingyuTheme.secondaryText(dark)),
                        )
                    }
                    Text(
                        text = legend.ratioText,
                        style = MiuixTheme.textStyles.body2.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                        color = color,
                    )
                }
            }
        }
    }
}

// ── 深度分析入口组 ──

@Composable
private fun AnalysisEntryList(
    entries: List<StatisticsAnalysisEntry>,
    onOpenAnalysis: (StatisticsAnalysisModule) -> Unit,
    onOpenSessions: () -> Unit,
    dark: Boolean,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        entries.forEachIndexed { index, entry ->
            // Dart 每行是 `HyperosListTile(icon, iconAccent)`：实色图标徽章 +
            // 官方按压反馈。原先手搓 Row + clickable 既丢了七种语义色，也没有
            // 按下反馈；ArrowPreference 自带 16dp 内边距、右箭头与无障碍角色。
            ArrowPreference(
                title = entry.title,
                onClick = {
                    when (val target = entry.target) {
                        is StatisticsEntryTarget.Sessions -> onOpenSessions()
                        is StatisticsEntryTarget.Analysis -> onOpenAnalysis(target.module)
                    }
                },
                startAction = {
                    ChartIconBadge(
                        icon = iconFor(entry.target),
                        accent = accentFor(entry.target),
                        dark = dark,
                    )
                },
            )
        }
    }
}

/** Dart `_buildAnalysisEntries` 的 `iconAccent`：teal / blue / cyan / purple / green / orange / indigo。 */
private fun accentFor(target: StatisticsEntryTarget): Color = when (target) {
    is StatisticsEntryTarget.Sessions -> ChartPalette.Teal
    is StatisticsEntryTarget.Analysis -> when (target.module) {
        StatisticsAnalysisModule.TREND -> ChartPalette.Blue
        StatisticsAnalysisModule.TIME_UTIL -> ChartPalette.Cyan
        StatisticsAnalysisModule.VENUE -> ChartPalette.Purple
        StatisticsAnalysisModule.TEACHER -> ChartPalette.Green
        StatisticsAnalysisModule.RANKING -> ChartPalette.Orange
        StatisticsAnalysisModule.COMPARE -> ChartPalette.Indigo
    }
}

private fun iconFor(target: StatisticsEntryTarget) = when (target) {
    is StatisticsEntryTarget.Sessions -> MiuixIcons.Symbol.Notes.toImageVector()
    is StatisticsEntryTarget.Analysis -> when (target.module) {
        StatisticsAnalysisModule.TREND -> MiuixIcons.Symbol.Report.toImageVector()
        StatisticsAnalysisModule.TIME_UTIL -> MiuixIcons.Symbol.Timer.toImageVector()
        StatisticsAnalysisModule.VENUE -> MiuixIcons.Symbol.Location.toImageVector()
        StatisticsAnalysisModule.TEACHER -> MiuixIcons.Symbol.Community.toImageVector()
        StatisticsAnalysisModule.RANKING -> MiuixIcons.Symbol.TopDownloads.toImageVector()
        StatisticsAnalysisModule.COMPARE -> MiuixIcons.Symbol.Replace.toImageVector()
    }
}

// 周统计明细未提供时显示基础读数。

@Composable
private fun WeekOverviewCard(
    week: WeekContent,
    currentWeek: Int,
    onWeekChanged: (Int) -> Unit,
    dark: Boolean,
) {
    QingyuCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = StatisticsStrings.statisticsWeekSelector.filled("week", week.weekNumber.toString()),
                style = MiuixTheme.textStyles.main.shiftWeight(QingyuWeightDelta.MEDIUM),
                color = Color(QingyuTheme.primaryText(dark)),
                modifier = Modifier.weight(1f),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (week.weekNumber > 1) {
                    IconButton(onClick = { onWeekChanged(week.weekNumber - 1) }) {
                        Icon(MiuixIcons.Symbol.ChevronBackward.toImageVector(), CourseFollowupStrings.reschedulePreviousWeekAction.text)
                    }
                }
                if (week.weekNumber < week.maxWeek) {
                    IconButton(onClick = { onWeekChanged(week.weekNumber + 1) }) {
                        Icon(MiuixIcons.Symbol.ChevronForward.toImageVector(), CourseFollowupStrings.rescheduleNextWeekAction.text)
                    }
                }
            }
        }
        StatisticsMetricsRow(
            metrics = listOf(
                StatisticsMetricView(week.courseCount.toString(), StatisticsStrings.statisticsCourseCount.text),
                StatisticsMetricView(week.sectionCount.toString(), StatisticsStrings.statisticsSectionCount.text, highlight = true),
            ),
            dark = dark,
        )
        Text(
            text = StatisticsStrings.statisticsWeekSelector.filled("week", currentWeek.toString()),
            style = MiuixTheme.textStyles.footnote2,
            color = Color(QingyuTheme.secondaryText(dark)),
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

// 图表语义色统一走 `charts/ChartPrimitives.kt` 的 `ChartPalette` / `ChartMath`：
// 本页原先自己抄过一份 `QingyuIconColors` 常量，和周视图各写一套，
// 于是同一个「必修/选修」在两处会取到不同来源。现在只保留一个出处。

// ── 预览 ──────────────────────────────────────────────────────────────────────
//
// 状态全部由真模型函数算：课程是普通 [com.mutx163.qingyu.core.Course]，装配走
// `CourseStatisticsLogic.buildViewState(...)`（内部又调 `StatisticsService` 算学期/周/成就/
// 数据故事），预览里不手写一份假的读数。
//
// `Course` / `CourseNature` 与 `LocalDate` 用全限定名：本文件的 import 块按预览约定只允许
// 动三行（`Preview` / `QingyuPageTheme` / 总览布局件），不为预览扩大 import 面。

/** 预览基准时刻：2026-11-08（第 8 周）周日 10:00。 */
private val previewStatsNow: java.time.LocalDateTime = java.time.LocalDateTime.of(2026, 11, 8, 10, 0)

/** 预览用课表：五门课、含必修与选修、跨周一到周五。 */
private val previewStatsCourses = listOf(
    previewStatsCourse("高等数学", "张明", "示例大学 A101", 1, 1, 2, "08:00", "09:40"),
    previewStatsCourse("大学物理", "李海", "示例大学 B203", 2, 3, 4, "10:00", "11:40"),
    previewStatsCourse("线性代数", "王蓉", "示例大学 A305", 3, 1, 2, "08:00", "09:40"),
    previewStatsCourse("程序设计", "赵磊", "实验楼 C402", 4, 5, 6, "14:00", "15:40"),
    previewStatsCourse(
        id = "course-art",
        name = "艺术鉴赏",
        teacher = "陈静",
        location = "艺术楼 201",
        dayOfWeek = 5,
        startSection = 7,
        endSection = 8,
        startTime = "16:00",
        endTime = "17:40",
        elective = true,
    ),
)

private fun previewStatsCourse(
    name: String,
    teacher: String,
    location: String,
    dayOfWeek: Int,
    startSection: Int,
    endSection: Int,
    startTime: String,
    endTime: String,
    id: String = "course-$dayOfWeek-$startSection",
    elective: Boolean = false,
) = com.mutx163.qingyu.core.Course(
    id = id,
    name = name,
    teacher = teacher,
    location = location,
    dayOfWeek = dayOfWeek,
    startSection = startSection,
    endSection = endSection,
    startTime = startTime,
    endTime = endTime,
    endWeek = 20,
    courseNature = if (elective) {
        com.mutx163.qingyu.core.CourseNature.ELECTIVE
    } else {
        com.mutx163.qingyu.core.CourseNature.REQUIRED
    },
)

private fun previewStatsState(name: String): CourseStatisticsViewState = when (name) {
    "周视图" -> CourseStatisticsLogic.buildViewState(
        courses = previewStatsCourses,
        currentWeek = 8,
        semesterWeekCount = 20,
        semesterStartDate = java.time.LocalDate.of(2026, 9, 7),
        selectedWeek = 8,
        semesterView = false,
        hasOtherProfiles = true,
        now = previewStatsNow,
        profileName = "默认课表",
    )
    "空课表" -> CourseStatisticsLogic.buildViewState(
        courses = emptyList(),
        currentWeek = 8,
        semesterWeekCount = 20,
        semesterStartDate = java.time.LocalDate.of(2026, 9, 7),
        selectedWeek = 8,
        semesterView = true,
        hasOtherProfiles = false,
        now = previewStatsNow,
    )
    else -> CourseStatisticsLogic.buildViewState(
        courses = previewStatsCourses,
        currentWeek = 8,
        semesterWeekCount = 20,
        semesterStartDate = java.time.LocalDate.of(2026, 9, 7),
        selectedWeek = 8,
        semesterView = true,
        hasOtherProfiles = true,
        now = previewStatsNow,
        profileName = "默认课表",
    )
}

/** 一档预览的公共身体：视图状态 + 外观档位。 */
@Composable
private fun PreviewCourseStatisticsBody(
    state: CourseStatisticsViewState,
    dark: Boolean = false,
    textScale: Float = 1f,
) {
    QingyuPageTheme(isDark = dark, textScale = textScale) {
        CourseStatisticsPage(
            viewState = state,
            onBack = {},
            onTabSelected = {},
            onOpenSettings = {},
            onOpenShare = {},
            onWeekChanged = {},
            onOpenAnalysis = {},
            onOpenSessions = {},
        )
    }
}

// ── 单档：三态 × 亮色 ─────────────────────────────────────────────────────────

@Suppress("unused")
@Preview(name = "1 学期视图", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewCourseStatisticsSemester() {
    PreviewCourseStatisticsBody(previewStatsState("学期视图"))
}

@Suppress("unused")
@Preview(name = "2 周视图", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewCourseStatisticsWeek() {
    PreviewCourseStatisticsBody(previewStatsState("周视图"))
}

@Suppress("unused")
@Preview(name = "3 空课表", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewCourseStatisticsEmpty() {
    PreviewCourseStatisticsBody(previewStatsState("空课表"))
}

// ── 单档：外观两档（以「学期视图」为基准）────────────────────────────────────

@Suppress("unused")
@Preview(name = "4 暗色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewCourseStatisticsDark() {
    PreviewCourseStatisticsBody(previewStatsState("学期视图"), dark = true)
}

@Suppress("unused")
@Preview(name = "5 大字号 1.3", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewCourseStatisticsLargeText() {
    PreviewCourseStatisticsBody(previewStatsState("学期视图"), textScale = 1.3f)
}

// ── 整页：1600 高画布，看全 900 档裁掉的后半段（成就 / 故事 / 每日分布）──────────

/**
 * 整页档（2026-11-10，用户点名「900 一屏，后半段在预览里全被裁掉」）。
 *
 * 900 档只画到「周对比」，成就格、故事列表、每日分布柱图都落在画布外；这一档给
 * 1600dp 高画布：Studio 里等比缩小看**整页结构**，切「实际大小」可滚看细节。
 * 原 1~5 档全部保留（1:1 看单块细节用）。
 *
 * 预览名按全仓口径用中文（Chief 2026-11-10 裁决：全仓既有中文名、基线按此登记）：
 * `@Preview(name = …)` 是 IDE 里的标签、**不是屏上文案**，但它会被 `CjkLiteralGateTest`
 * 按**出现次数**计入 composeP1 棘轮，所以本档带来的 +1 条增量已在
 * `cjk-literal-baseline.txt` 登记并注明理由。状态串仍用 ASCII（那是分支逻辑不是文案）：
 * `previewStatsState` 的 else 分支 = 学期视图（内容最全）。
 */
@Suppress("unused")
@Preview(name = "6 整页 1600", showBackground = true, widthDp = 400, heightDp = 1600)
@Composable
private fun PreviewCourseStatisticsFullPage() {
    PreviewCourseStatisticsBody(previewStatsState("semester"))
}

// ── 总览：三态并排，一屏比结构差异 ───────────────────────────────────────────

/**
 * 一屏总览：三种状态横向并排，用来一眼比结构差异（谁多了 / 少了哪一块）。
 *
 * 3 × 400dp = 1200dp，画布给 1200dp；Studio 等比缩小显示，**缩放后字看不清是正常的**
 * ——要看细节点上面 1~5 的单档标签。
 */
@Suppress("unused")
@Preview(name = "0 总览·三态并排", showBackground = true, widthDp = 1200, heightDp = 900)
@Composable
private fun PreviewCourseStatisticsOverview() {
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        for (name in listOf("学期视图", "周视图", "空课表")) {
            Box(Modifier.width(400.dp).fillMaxHeight()) {
                PreviewCourseStatisticsBody(previewStatsState(name))
            }
        }
    }
}
