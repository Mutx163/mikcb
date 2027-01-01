package com.mutx163.qingyu.pages.statistics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import com.mutx163.qingyu.app.AiDomainPageSessions
import com.mutx163.qingyu.pages.ai.AiOperationResult
import com.mutx163.qingyu.core.MiniJson
import androidx.compose.runtime.CompositionLocalProvider
import com.mutx163.qingyu.components.QingyuLocalWindowAdaptive
import com.mutx163.qingyu.components.rememberQingyuWindowAdaptive
import com.mutx163.qingyu.components.settingsPaneWidth
import com.mutx163.qingyu.core.QingyuAdaptiveRules
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuCard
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
import com.mutx163.qingyu.pages.statistics.charts.BarChartSpec
import com.mutx163.qingyu.pages.statistics.charts.BarEmphasis
import com.mutx163.qingyu.pages.statistics.charts.ChartIconBadge
import com.mutx163.qingyu.pages.statistics.charts.ChartMath
import com.mutx163.qingyu.pages.statistics.charts.ChartPalette
import com.mutx163.qingyu.pages.statistics.charts.DonutRingCanvas
import com.mutx163.qingyu.pages.statistics.charts.WeekStatsView
import com.mutx163.qingyu.pages.statistics.charts.achievementAccentColor
import com.mutx163.qingyu.pages.timetable.WeekSelectorSheet
import com.mutx163.qingyu.theme.QingyuTheme
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Book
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
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 课程统计主页 · Compose 渲染层（Phase 3）。
 *
 * 对应 Flutter `lib/screens/course_statistics_screen.dart`（账单式：学期 / 周 双视图）：
 * - 顶栏：返回 + "课程统计"；**有数据时**才出现设置与分享两个动作；
 * - 学期视图：学期进度和总览 → 本周小结 → 每日平均课时 → 勋章 → 数据故事 → 必修 / 选修 → 深度分析；
 * - 周视图：分段 → 完整周视图（周选择器 + 本周小结 + 每日课时分布 + 必/选修比例 + 时间利用 + 课程明细）；
 * - 成就徽章：从勋章墙原位展开到屏幕中央；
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
    val statisticsAction by rememberUpdatedState<suspend (Map<*, *>) -> AiOperationResult>({ args ->
        when (args["action"]) {
            "week" -> {
                val week = (args["week"] as Number).toInt()
                require(week in 1..viewState.semesterWeekCount) { "ai_invalid_request" }
                onWeekChanged(week)
            }
            "range" -> {
                require(args["range"] in setOf("semester", "week")) { "ai_invalid_request" }
                onTabSelected(if (args["range"] == "semester") 0 else 1)
            }
            "detail" -> onOpenAnalysis(StatisticsAnalysisModule.valueOf(args["module"] as String))
            "sessions" -> onOpenSessions()
            "state" -> Unit
            else -> error("ai_invalid_request")
        }
        AiOperationResult.Completed(MiniJson.encode(mapOf("action" to args["action"], "selectedWeek" to
            if (args["action"] == "week") args["week"] else viewState.selectedWeek,
            "range" to if (args["action"] == "range") args["range"] else if (viewState.selectedTabIndex == 0) "semester" else "week",
            "detailModule" to args["module"], "hasData" to viewState.hasData)))
    })
    val statisticsSession: suspend (Map<*, *>) -> AiOperationResult = remember { { args -> statisticsAction(args) } }
    DisposableEffect(statisticsSession) {
        AiDomainPageSessions.statistics = statisticsSession
        onDispose { if (AiDomainPageSessions.statistics === statisticsSession) AiDomainPageSessions.statistics = null }
    }
    val dark = isSystemInDarkTheme()
    val currentSelectableWeek = viewState.currentWeek.takeIf { it in 1..viewState.semesterWeekCount }
    var activeAchievementDetail by remember { mutableStateOf<AchievementView?>(null) }
    val medalOrigins = remember { mutableStateMapOf<String, MedalPose>() }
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
    StatisticsWidth(viewState.hasData) {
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
                    modifier = Modifier.drawBehind {
                        val radius = 405.dp.toPx()
                        val alpha = if (dark) 0.13f else 0.24f
                        drawRect(Brush.radialGradient(
                            listOf(ChartPalette.Blue.copy(alpha), Color.Transparent),
                            center = Offset(size.width * 0.12f, 47.dp.toPx()), radius = radius,
                        ))
                        drawRect(Brush.radialGradient(
                            listOf(ChartPalette.Teal.copy(alpha), Color.Transparent),
                            center = Offset(size.width * 0.95f, 0f), radius = radius * 0.92f,
                        ))
                    },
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
                                .padding(top = 6.dp),
                        )
                    }

                    val semester = viewState.semester
                    if (viewState.selectedTabIndex == 0 && semester != null) {
                        item(key = "semesterProgress") {
                            SemesterProgressCard(view = semester.progress, metrics = semester.overview, dark = dark)
                        }
                        item(key = "weeklyComparison") {
                            StatisticsPair(
                                first = {
                                    QingyuCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        cornerRadius = 23.dp,
                                        insideMargin = PaddingValues(horizontal = 20.dp, vertical = 19.dp),
                                    ) {
                                        StatisticsWeekSummary(view = semester.comparison, dark = dark)
                                    }
                                },
                                second = {
                                    val chart = semester.dailyChart
                                    val peak = chart?.bars?.indexOfFirst { it.emphasis == BarEmphasis.MAX } ?: -1
                                    QingyuCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 23.dp, insideMargin = PaddingValues(19.dp)) {
                                        StatisticsHeader(
                                            title = StatisticsStrings.statisticsDailyAverageTitle.text,
                                            icon = MiuixIcons.Symbol.Report.toImageVector(),
                                            trailing = if (peak < 0) null else StatisticsStrings.statisticsPeakDay.filled(
                                                "day", StatisticsStrings.weekdayFull(peak + 1),
                                            ),
                                            trailingColor = Color(QingyuTheme.primary(dark = dark)),
                                        )
                                        if (chart != null) StatisticsBars(chart, dark, weekly = false)
                                        if (chart == null) Text(StatisticsStrings.statisticsNoData.text)
                                    }
                                },
                            )
                        }
                        if (semester.achievements.isNotEmpty()) {
                            item(key = "achievements") {
                                QingyuCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 23.dp) {
                                    Column(
                                        Modifier.background(Brush.linearGradient(
                                            listOf(ChartPalette.Blue.copy(alpha = 0.09f), Color.Transparent),
                                        )).padding(horizontal = 12.dp, vertical = 19.dp),
                                    ) {
                                        StatisticsHeader(
                                            title = StatisticsStrings.statisticsMedals.text,
                                            icon = MiuixIcons.Symbol.TopDownloads.toImageVector(),
                                            modifier = Modifier.padding(horizontal = 8.dp),
                                            trailing = StatisticsStrings.statisticsMedalUnlockedCount.filled(
                                                "done" to semester.achievements.count { it.isUnlocked }.toString(),
                                                "total" to semester.achievements.size.toString(),
                                            ),
                                        )
                                        Spacer(Modifier.height(23.dp))
                                        AchievementGrid(
                                            achievements = semester.achievements,
                                            dark = dark,
                                            selectedId = activeAchievementDetail?.id,
                                            onPosition = { id, position -> medalOrigins[id] = position },
                                            onAchievementClick = { activeAchievementDetail = it },
                                        )
                                    }
                                }
                            }
                        }
                        if (semester.showStoriesSection) {
                            item(key = "stories") {
                                QingyuCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 23.dp, insideMargin = PaddingValues(19.dp)) {
                                    StatisticsHeader(StatisticsStrings.statisticsStoriesTitle.text, MiuixIcons.Symbol.Notes.toImageVector())
                                    StoryList(stories = semester.stories, dark = dark)
                                }
                            }
                        }
                        item(key = "natureRatio") {
                            StatisticsPair(
                                first = {
                                    StatisticsNatureCard(view = semester.nature, dark = dark)
                                },
                                second = {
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
                                },
                            )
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

            activeAchievementDetail?.let { selected ->
                AchievementMedalViewer(
                    achievement = selected,
                    origin = medalOrigins.getValue(selected.id),
                    achievements = viewState.semester?.achievements.orEmpty(),
                    onSelect = { activeAchievementDetail = it },
                    onDismiss = { activeAchievementDetail = null },
                )
            }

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
}

@Composable
internal fun StatisticsWidth(hasPair: Boolean, content: @Composable () -> Unit) {
    val window = rememberQingyuWindowAdaptive()
    val pane = settingsPaneWidth()?.takeIf { hasPair }
    val layout = when (pane) {
        null -> window
        else -> window.copy(maxContentWidth = QingyuAdaptiveRules.DEFAULT_MAX_CONTENT_WIDTH_DP.dp + pane)
    }
    CompositionLocalProvider(QingyuLocalWindowAdaptive provides layout, content = content)
}

@Composable
internal fun StatisticsPair(first: @Composable () -> Unit, second: @Composable () -> Unit) {
    if (settingsPaneWidth() == null) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            first()
            second()
        }
        return
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f)) { first() }
        Box(Modifier.weight(1f)) { second() }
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
    val secondary = Color(QingyuTheme.secondaryText(dark))
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 10.dp, bottom = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(0.42f), contentAlignment = Alignment.Center) {
                BoxWithConstraints(Modifier.widthIn(max = 166.dp).aspectRatio(1f), contentAlignment = Alignment.Center) {
                    val title = MiuixTheme.textStyles.title1
                    val digits = when {
                        maxWidth < 130.dp -> MiuixTheme.textStyles.title2
                        view.percentText.length > 3 -> title
                        else -> title.copy(fontSize = title.fontSize * 1.19f)
                    }
                    Canvas(Modifier.fillMaxSize()) {
                        val stroke = Stroke(size.width * 14f / 160f, cap = StrokeCap.Round)
                        val radius = size.width * 70f / 160f
                        drawCircle(Color.White.copy(alpha = if (dark) 0.09f else 0.55f), radius, style = stroke)
                        drawArc(
                            brush = Brush.linearGradient(0f to ChartPalette.Blue, 0.65f to ChartPalette.Cyan, 1f to ChartPalette.Teal),
                            startAngle = -90f, sweepAngle = view.percent.toFloat() * 360f, useCenter = false,
                            topLeft = Offset(center.x - radius, center.y - radius),
                            size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2), style = stroke,
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(view.percentText.removeSuffix("%"), style = digits.shiftWeight(QingyuWeightDelta.SEMIBOLD), modifier = Modifier.alignByBaseline())
                            Text("%", style = MiuixTheme.textStyles.title3, modifier = Modifier.alignByBaseline())
                        }
                        Text(StatisticsStrings.statisticsProgressHours.text, style = MiuixTheme.textStyles.footnote1, color = secondary)
                    }
                }
            }
            Spacer(Modifier.weight(0.07f))
            Column(Modifier.weight(0.51f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                if (view.isBeforeStart) Text(view.detailLabel, style = MiuixTheme.textStyles.body2)
                if (!view.isBeforeStart) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            StatisticsStrings.statisticsWeekSelector.filled("week", view.weeksElapsed),
                            style = MiuixTheme.textStyles.title3.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                        )
                        Text(" / ${view.totalWeeks} ${StatisticsStrings.statisticsSemesterLabelWeeks.text}", style = MiuixTheme.textStyles.body2, color = secondary)
                    }
                    view.asOf?.let { Text(it, style = MiuixTheme.textStyles.footnote1, color = secondary) }
                    for ((label, count) in listOf(StatisticsStrings.statisticsTaken to view.sectionsDone, StatisticsStrings.statisticsLeft to view.remainingSections)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(label.text, modifier = Modifier.weight(1f), style = MiuixTheme.textStyles.footnote1, color = secondary)
                            Text(count.toString(), style = MiuixTheme.textStyles.body1.shiftWeight(QingyuWeightDelta.MEDIUM))
                            Text(" ${StatisticsStrings.statisticsSectionsUnit.text}", style = MiuixTheme.textStyles.footnote1)
                        }
                    }
                }
            }
        }
        if (metrics.isNotEmpty()) {
            val (courses, sections, _, streak) = metrics
            StatisticsMetricsRow(
                listOf(
                    StatisticsMetricView(StatisticsStrings.statisticsCourseTotal.filled("count", courses.value), StatisticsStrings.statisticsCourses.text),
                    StatisticsMetricView("${sections.value} ${StatisticsStrings.statisticsSectionsUnit.text}", StatisticsStrings.statisticsWeekScheduledToDate.text),
                    StatisticsMetricView(StatisticsStrings.statisticsDays.filled("count", streak.value), StatisticsStrings.statisticsStreak.text),
                ),
                dark,
            )
        }
        view.rangeLabel?.let { range ->
            Text(range, style = MiuixTheme.textStyles.footnote1, color = secondary, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 17.dp, bottom = 3.dp))
        }
    }
}

@Composable
internal fun StatisticsMetricsRow(metrics: List<StatisticsMetricView>, dark: Boolean) {
    val text = Color(QingyuTheme.primaryText(dark))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        metrics.forEachIndexed { index, metric ->
            if (index > 0) Spacer(Modifier.size(1.dp, 26.dp).background(text.copy(alpha = 0.11f)))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(metric.value, style = MiuixTheme.textStyles.title3.shiftWeight(QingyuWeightDelta.SEMIBOLD), textAlign = TextAlign.Center)
                Text(metric.label, style = MiuixTheme.textStyles.footnote1, color = Color(QingyuTheme.secondaryText(dark)), textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun StatisticsHeader(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    trailingColor: Color = MiuixTheme.colorScheme.onSurfaceContainer,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Icon(icon, null, tint = MiuixTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Text(title, style = MiuixTheme.textStyles.main.shiftWeight(QingyuWeightDelta.SEMIBOLD), modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = MiuixTheme.textStyles.footnote1, color = trailingColor)
    }
}

@Composable
internal fun StatisticsWeekSummary(view: WeeklyComparisonView, dark: Boolean, weekly: Boolean = false, dateRange: String? = null) {
    val secondary = Color(QingyuTheme.secondaryText(dark))
    val delta = view.newSemesterHint ?: view.deltaLabel
    if (!weekly) StatisticsHeader(view.weekSectionsLabel, MiuixIcons.Symbol.Book.toImageVector(), trailing = delta, trailingColor = secondary)
    if (weekly && dateRange != null) Text(dateRange, style = MiuixTheme.textStyles.footnote1, color = secondary)
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        val digits = MiuixTheme.textStyles.title1.shiftWeight(QingyuWeightDelta.SEMIBOLD)
        Text(view.weekSectionsValue, style = if (weekly) digits.copy(fontSize = digits.fontSize * 1.375f) else digits, modifier = Modifier.alignByBaseline())
        val unit = if (weekly) StatisticsStrings.statisticsSemesterLabelSections else StatisticsStrings.statisticsSectionsUnit
        Text(" ${unit.text}", style = MiuixTheme.textStyles.body2, modifier = Modifier.alignByBaseline())
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (weekly) Text(delta, style = MiuixTheme.textStyles.body1.shiftWeight(QingyuWeightDelta.MEDIUM), textAlign = TextAlign.End)
            Text(
                text = "${view.averageLabel} ${view.averageValue.removeSuffix(".0")} ${StatisticsStrings.statisticsSectionsUnit.text}",
                style = MiuixTheme.textStyles.footnote1, color = secondary, textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
internal fun StatisticsBars(chart: BarChartSpec, dark: Boolean, weekly: Boolean) {
    val secondary = Color(QingyuTheme.secondaryText(dark))
    val accent = Color(QingyuTheme.primary(dark = dark))
    val height = if (weekly) 154.dp else 135.dp
    val normal = ChartPalette.Blue.copy(alpha = if (weekly) 0.56f else 0.32f)
    Row(
        Modifier.fillMaxWidth().padding(top = 16.dp).drawBehind {
            repeat(4) { index ->
                val y = height.toPx() * (1f - index * 0.25f)
                drawLine(secondary.copy(alpha = 0.16f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
        },
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        chart.bars.forEachIndexed { index, bar ->
            val peak = bar.emphasis == BarEmphasis.MAX
            val fraction = if (chart.maxValue > 0) (bar.value / chart.maxValue).toFloat() else 0f
            val colors = if (peak) listOf(ChartPalette.Teal, ChartPalette.Blue) else listOf(normal, normal)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.fillMaxWidth().height(height), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        ChartMath.oneDecimal(bar.value).removeSuffix(".0"),
                        style = if (peak) MiuixTheme.textStyles.body2.shiftWeight(QingyuWeightDelta.SEMIBOLD) else MiuixTheme.textStyles.body2,
                        color = if (peak) accent else Color(QingyuTheme.primaryText(dark)),
                        modifier = Modifier.padding(bottom = 5.dp), maxLines = 1,
                    )
                    Box(Modifier.fillMaxWidth(if (weekly) 0.66f else 0.57f), contentAlignment = Alignment.Center) {
                        Spacer(Modifier.widthIn(max = 29.dp).fillMaxWidth().height(height * (fraction * 0.78f))
                            .background(Brush.verticalGradient(colors), RoundedCornerShape(8.dp, 8.dp, 3.dp, 3.dp)))
                    }
                }
                Text(StatisticsStrings.weekdayFull(index + 1), style = MiuixTheme.textStyles.footnote1,
                    color = if (peak) accent else secondary, modifier = Modifier.padding(top = 7.dp), maxLines = 1)
            }
        }
    }
}

// ── 成就勋章 ──

@Composable
private fun AchievementGrid(
    achievements: List<AchievementView>,
    dark: Boolean,
    selectedId: String?,
    onPosition: (String, MedalPose) -> Unit,
    onAchievementClick: (AchievementView) -> Unit,
) {
    if (achievements.isEmpty()) return
    val columns = 3
    Column(verticalArrangement = Arrangement.spacedBy(19.dp)) {
        achievements.chunked(columns).forEach { rowItems ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                rowItems.forEach { item ->
                    AchievementBadge(
                        item = item,
                        dark = dark,
                        selected = selectedId == item.id,
                        onPosition = { onPosition(item.id, it) },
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
    selected: Boolean,
    onPosition: (MedalPose) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = achievementAccentColor(AchievementModel.accentOf(item.id))
    QingyuCard(
        modifier = modifier.semantics {
            stateDescription = listOfNotNull(item.statusLabel, item.progressLabel).joinToString(" ")
        },
        onClick = onClick,
        colors = CardDefaults.defaultColors(color = Color.Transparent),
    ) {
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.background(Brush.radialGradient(listOf(accent.copy(alpha = 0.13f), Color.Transparent)))) {
                StatisticsMedalThumbnail(item.id, item.isUnlocked, selected, onPosition)
            }
            Text(
                text = item.name,
                style = MiuixTheme.textStyles.footnote1.shiftWeight(QingyuWeightDelta.MEDIUM),
                color = if (item.isUnlocked) Color(QingyuTheme.primaryText(dark)) else Color(QingyuTheme.secondaryText(dark)),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

@Composable
private fun StoryList(stories: List<StoryView>, dark: Boolean) {
    val secondary = Color(QingyuTheme.secondaryText(dark))
    stories.forEach { story ->
        Spacer(Modifier.padding(vertical = 15.dp).height(1.dp).fillMaxWidth().background(secondary.copy(alpha = 0.12f)))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(story.title, style = MiuixTheme.textStyles.body1.shiftWeight(QingyuWeightDelta.MEDIUM))
                if (story.caption.isNotEmpty()) Text(story.caption, style = MiuixTheme.textStyles.footnote1, color = secondary)
            }
            Text(story.value, style = MiuixTheme.textStyles.body1.shiftWeight(QingyuWeightDelta.SEMIBOLD))
        }
    }
}

@Composable
internal fun StatisticsNatureCard(view: NatureRatioView, dark: Boolean) {
    QingyuCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 23.dp, insideMargin = PaddingValues(19.dp)) {
        StatisticsHeader(StatisticsStrings.statisticsNatureRatio.text, MiuixIcons.Symbol.Timer.toImageVector())
        Spacer(Modifier.height(16.dp))
        NatureRatioBlock(view, dark)
        view.missingLabel?.let { Text(it, style = MiuixTheme.textStyles.footnote1, color = Color(QingyuTheme.secondaryText(dark))) }
    }
}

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
            Text(
                text = StatisticsStrings.statisticsCourseTotal.filled("count", view.requiredCount + view.electiveCount),
                style = MiuixTheme.textStyles.body2.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 55.dp),
            )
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
                        Icon(
                            imageVector = MiuixIcons.Symbol.ChevronBackward.toImageVector(),
                            contentDescription = CourseFollowupStrings.reschedulePreviousWeekAction.text,
                        )
                    }
                }
                if (week.weekNumber < week.maxWeek) {
                    IconButton(onClick = { onWeekChanged(week.weekNumber + 1) }) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
                            contentDescription = CourseFollowupStrings.rescheduleNextWeekAction.text,
                        )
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
