package com.mutx163.qingyu.pages.settings

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.app.AppearanceEditorHost
import com.mutx163.qingyu.app.SettingsHost
import com.mutx163.qingyu.app.SettingsTimetableHubHost
import com.mutx163.qingyu.app.TimetableHomeViewMode
import com.mutx163.qingyu.app.TimetableHost
import com.mutx163.qingyu.app.TimetableHostDisplayPrefs
import com.mutx163.qingyu.app.TimetableHostLogic
import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.components.LocalQingyuPageIsRootEntry
import com.mutx163.qingyu.components.QingyuPreviewCutout
import com.mutx163.qingyu.components.settingsPaneWidth
import com.mutx163.qingyu.core.CourseTask
import com.mutx163.qingyu.pages.BackAnimationMode
import com.mutx163.qingyu.pages.BackExitDirection
import com.mutx163.qingyu.pages.PredictiveBackController
import com.mutx163.qingyu.pages.LocalNestedBackStacks
import com.mutx163.qingyu.pages.LocalShellNavigation
import com.mutx163.qingyu.pages.LocalShellSwipeDismiss
import com.mutx163.qingyu.pages.ShellPageContent
import com.mutx163.qingyu.pages.ShellRoute
import com.mutx163.qingyu.pages.ShellWiring
import com.mutx163.qingyu.pages.shellPageIdForRoute
import com.mutx163.qingyu.pages.timetable.ShellRecolorSheet
import com.mutx163.qingyu.pages.timetable.TimetableDateLogic
import com.mutx163.qingyu.pages.timetable.TimetableStyleMapping
import com.mutx163.qingyu.pages.timetable.TimetableTopBarMetrics
import com.mutx163.qingyu.pages.timetable.WeekdayHeaderMetrics
import com.mutx163.qingyu.pages.timetable.day.DayViewDataAssembler
import com.mutx163.qingyu.pages.timetable.day.DayViewPage
import com.mutx163.qingyu.pages.timetable.day.dayViewPageDataOf
import java.time.LocalDate
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.nav.transition.NavTransitions

@Composable
internal fun SettingsHomeShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
    onBackToRoot: () -> Unit,
    onOpenPage: (String) -> Unit,
    onSettingsChanged: (TimetableSettingsModel) -> Unit,
) {
    val categoryWidth = settingsPaneWidth()
    val wide = categoryWidth != null
    val navigation = rememberSettingsPaneNavigation(wide)
    val history = navigation.history
    val backStack = if (wide) navigation.wideStack else navigation.compactStack
    val outerScope = LocalNavTransitionScope.current
    val shellNavigation = LocalShellNavigation.current
    val dockActive = outerScope.entryKey != ShellRoute.Dock || shellNavigation?.home?.currentRootId == "settings"
    val swipeDismiss = LocalShellSwipeDismiss.current
    val consumesBack = history.consumesBack(wide)
    LocalNestedBackStacks.current?.let { stacks ->
        val host = checkNotNull(outerScope.entryKey)
        DisposableEffect(stacks, host, backStack, consumesBack, dockActive) {
            if (consumesBack && dockActive) stacks[host] = backStack
            onDispose { if (stacks[host] === backStack) stacks.remove(host) }
        }
    }
    LaunchedEffect(wide) { if (wide) navigation.update(navigation.history.expand()) }
    val selectedRoute = when (history.categoryId.takeIf { wide }) {
        "b.general" -> SettingsTimetablePage.ROUTE_GENERAL
        "b.appearance" -> SettingsTimetablePage.ROUTE_APPEARANCE
        "b.homeNavigation" -> SettingsTimetablePage.ROUTE_HOME_NAVIGATION
        "b.weather" -> SettingsTimetablePage.ROUTE_WEATHER
        "b.live" -> SettingsTimetablePage.ROUTE_LIVE
        "b.homeWidget" -> SettingsTimetablePage.ROUTE_HOME_WIDGET
        "b.holiday" -> SettingsTimetablePage.ROUTE_HOLIDAY
        else -> null
    }
    fun interactive(): Boolean = dockActive && outerScope.relativeDepth == 0f && !outerScope.isRunning
    fun back(entry: SettingsPaneEntry) {
        if (!interactive() || navigation.history.entries.last() != entry) return
        val next = navigation.history.back(entry, wide)
        if (next != null) {
            navigation.update(next)
            return
        }
        onBack()
    }
    val hubContent: @Composable () -> Unit = {
        CompositionLocalProvider(LocalSelectedSettingsRoute provides selectedRoute) {
            SettingsTimetableHubHost(
                repository = wiring.timetable,
                onBack = onBack,
                onNavigate = navigate@{ route ->
                    val id = shellPageIdForRoute(route) ?: return@navigate
                    if (!interactive()) return@navigate
                    if (!wide && navigation.history.entries.size == 1) return@navigate onOpenPage(id)
                    val next = navigation.history.selectCategory(id)
                    if (next != null) {
                        navigation.update(next)
                        return@navigate
                    }
                    onOpenPage(id)
                },
                settingsStore = wiring.settingsModel,
                weather = wiring.weather,
            )
        }
    }
    // 窄屏分类也是实际导航条目；返回时保持 NavDisplay 全宽，让官方退场完整露出分类页。
    SettingsPaneBackScope(active = dockActive) {
        val hubContext = currentCompositionLocalContext
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.width(categoryWidth ?: 0.dp).clipToBounds()) {
                if (wide) hubContent()
            }
            Box(Modifier.weight(1f).clipToBounds()) {
                CompositionLocalProvider(LocalShellNavigation provides null) {
                    NavDisplay(
                        backStack = backStack,
                        onBack = { back(history.entries.last()) },
                        modifier = Modifier.fillMaxSize(),
                        transition = NavTransitions.MiuixDefault,
                        effects = NavDisplayEffects.Default,
                    ) {
                        entry<SettingsPaneKey>(swipeDismiss = if (consumesBack) swipeDismiss else NavSwipeDirection.None) { route ->
                            val pageId = route.entry.pageId
                            if (pageId == null) {
                                // 同时恢复外层 origin 与 Expansion 录制宿主，不能绑定到内栈的分类 key。
                                CompositionLocalProvider(hubContext) { hubContent() }
                            }
                            if (pageId != null) {
                                CompositionLocalProvider(
                                    LocalQingyuPageIsRootEntry provides (wide && route.entry == history.entries.getOrNull(1)),
                                ) {
                                    ShellPageContent(
                                        pageId = pageId,
                                        onBack = { back(route.entry) },
                                        onBackToRoot = onBackToRoot,
                                        wiring = wiring,
                                        onOpenPage = open@{ id ->
                                            if (!interactive() || navigation.history.entries.last() != route.entry) return@open
                                            val next = navigation.history.openChild(route.entry, id)
                                            if (next != null) {
                                                navigation.update(next)
                                                return@open
                                            }
                                            onOpenPage(id)
                                        },
                                        onSettingsChanged = onSettingsChanged,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun GeneralSettingsShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit,
    onSettingsChanged: (TimetableSettingsModel) -> Unit,
) {
    val hostContext = androidx.compose.ui.platform.LocalContext.current
    SettingsHost(
        pageId = SettingsGeneralPage.ID,
        store = wiring.settingsModel,
        onBack = onBack,
        onNavigate = { route -> shellPageIdForRoute(route)?.let(onOpenPage) },
        autoRefreshStore = wiring.autoRefresh,
        courseChecks = wiring.courseChecks,
        onManualCheck = { onOpenPage("g2.warehouseImport") },
        navigationBackState = NavigationBackState(
            supportsPredictiveBack = PredictiveBackController.supportsPredictiveBack,
            enablePredictiveBack = wiring.enablePredictiveBack,
            enableSwipeBack = wiring.enableSwipeBack,
            animationMode = when (wiring.backAnimationMode) {
                BackAnimationMode.Miuix -> NavigationBackState.MODE_MIUIX
                BackAnimationMode.None -> NavigationBackState.MODE_NONE
                BackAnimationMode.Scale -> NavigationBackState.MODE_SCALE
                BackAnimationMode.Expansion -> NavigationBackState.MODE_EXPANSION
            },
            exitDirection = when (wiring.backExitDirection) {
                BackExitDirection.FollowGesture -> NavigationBackState.DIR_FOLLOW
                BackExitDirection.AlwaysRight -> NavigationBackState.DIR_RIGHT
                BackExitDirection.AlwaysLeft -> NavigationBackState.DIR_LEFT
            },
        ),
        onNavigationBackAction = { rowId, target ->
            when (rowId) {
                SettingsGeneralPage.ROW_BACK_PREDICTIVE -> {
                    val enabled = !wiring.enablePredictiveBack
                    wiring.updateEnablePredictiveBack(enabled)
                    // 返回通道位值只在 ViewRootImpl 构造窗口时读取一次，切换后重建 Activity 生效（对齐 XMillet）。
                    (hostContext.applicationContext as? android.app.Application)?.let { app ->
                        PredictiveBackController.applyPredictiveBackEnabled(app, enabled)
                        (hostContext as? android.app.Activity)?.recreate()
                    }
                }
                SettingsGeneralPage.ROW_BACK_SWIPE ->
                    wiring.updateEnableSwipeBack(!wiring.enableSwipeBack)
                SettingsGeneralPage.ROW_BACK_ANIMATION -> when (target) {
                    NavigationBackState.MODE_NONE -> wiring.updateBackAnimationMode(BackAnimationMode.None)
                    NavigationBackState.MODE_SCALE -> wiring.updateBackAnimationMode(BackAnimationMode.Scale)
                    NavigationBackState.MODE_EXPANSION -> wiring.updateBackAnimationMode(BackAnimationMode.Expansion)
                    else -> wiring.updateBackAnimationMode(BackAnimationMode.Miuix)
                }
                SettingsGeneralPage.ROW_BACK_EXIT_DIRECTION -> when (target) {
                    NavigationBackState.DIR_RIGHT -> wiring.updateBackExitDirection(BackExitDirection.AlwaysRight)
                    NavigationBackState.DIR_LEFT -> wiring.updateBackExitDirection(BackExitDirection.AlwaysLeft)
                    else -> wiring.updateBackExitDirection(BackExitDirection.FollowGesture)
                }
            }
        },
        onTransitionSpeedChanged = { wiring.pageTransitionSpeed = it },
        onHapticsChanged = { wiring.enableHaptics = it },
        // 语言行在通用页：模型变更必须回推给壳，否则 `appLocaleTag` 只落盘，
        // 壳的 `AppLocaleRuntime` 不知道，界面仍停在旧语言（2026-11-07 用户实报）。
        onModelChanged = onSettingsChanged,
    )
}

@Composable
internal fun AppearanceShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit,
    initialMaterialPage: Int? = null,
    initialWallpaperPage: Int? = null,
) {
    val weatherProvider = wiring.weather
    AppearanceEditorHost(
        store = wiring.settingsModel,
        repository = wiring.timetable,
        onBack = onBack,
        onNavigate = { route ->
            wiring.appearanceEditorSessionId = android.net.Uri.parse(route).getQueryParameter("editorSessionId")
            shellPageIdForRoute(route)?.let(onOpenPage)
        },
        onBeforeExit = { wiring.settingsRevision++ },
        initialMaterialPage = initialMaterialPage,
        initialWallpaperPage = initialWallpaperPage,
        homeViewMode = wiring.homeViewMode,
        homeSelectedWeek = wiring.homeSelectedWeek,
        homeSelectedDayOfWeek = wiring.homeSelectedDayOfWeek,
        // 预览与真首页同一份天气数据源（设备级 provider）。
        weatherProvider = weatherProvider,
        // Bing 壁纸两处 HTTP 由组合根注入（页面层只依赖接口）。
        bingHttp = wiring.bingGalleryHttp,
        bingBinaryHttp = wiring.bingGalleryBinaryHttp,
    )
}

@Composable
internal fun CourseCardSettingsShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit,
) {
    // 「课表重新配色」：设置宿主拿不到课程数据，真弹层由壳在这里接线。
    // 空课表的提示由弹层自己给（Dart 只 toast、不弹层）。
    var showRecolorSheet by remember { mutableStateOf(false) }
    SettingsHost(
        pageId = SettingsCourseCardPage.ID,
        store = wiring.settingsModel,
        onBack = onBack,
        onNavigate = { route -> shellPageIdForRoute(route)?.let(onOpenPage) },
        // 两页同一份回推接线：宿主草稿 → 预览槽（改开关 / 拖滑杆当场跟着变）。
        preview = { SettingsTimetablePreviewSlot(wiring, it) },
        onRecolorRequested = { showRecolorSheet = true },
    )
    ShellRecolorSheet(wiring.timetable, showRecolorSheet) { showRecolorSheet = false }
}

@Composable
internal fun SettingsTimetablePreviewSlot(wiring: ShellWiring, settingsModel: TimetableSettingsModel) {
    val configuration = LocalConfiguration.current
    // 星期栏高：previewMode 下顶栏只剩星期栏，取其固定高度 40dp（`WeekdayHeaderMetrics.HEIGHT_DP`）。
    val weekbarHeightDp = WeekdayHeaderMetrics.HEIGHT_DP
    // 预览里的周↔日：**本地**选中态（2026-11-10 用户指令「点星期栏要能切日视图，跟正常一样」）。
    // null = 周视图；有值 = 日视图，值为 (周次, 星期几)。
    // 真首页这份状态由 `wiring.homeViewMode/homeSelectedWeek/...` 持有并把变更转出去；
    // 预览不该改全局首页状态（用户只是来看外观的），所以就地 remember 一份。
    var previewDay by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    // 首页网格的可用高 = 整屏 − 状态栏 − 首页顶栏 − 星期栏。
    // 自动充满档的节高在首页由「网格盒子的实际高 / 节数」算（`WeekPageContent` 拿的是
    // 星期栏以下的盒子），所以这里必须把首页那两条栏也扣掉。只减星期栏会让预览每行
    // 比首页高一档：800dp 屏 / 12 节时约高 8%（含状态栏约 12%），正好落在用户拿来
    // 对照密度的地方（2026-11-07 审读）。固定节高档不看这个值，只影响自动充满档。
    val statusBarTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val homeGridHeightDp = (
        configuration.screenHeightDp.dp - statusBarTopDp -
            TimetableTopBarMetrics.HEIGHT.dp - weekbarHeightDp.dp
        ).coerceAtLeast(0.dp)
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        QingyuPreviewCutout(
            // 按框排版：窗口多大内容就多大（scale 恒 1，不缩放）。
            contentWidth = maxWidth,
            contentHeight = maxHeight,
            // 方角（对齐 Flutter 已发布版预览无圆角）。
            cornerRadius = 0.dp,
            // 内容按窗口尺寸排版、不提供本组件自带的长条滚动。
            fitToBox = true,
            // 手势放给内容（框内上下滑 = 滚网格）；「不可点」由预览模式下的空回调保证。
            isolateGestures = false,
        ) {
            TimetableHost(
                repository = wiring.timetable,
                // 预览不可操作：所有入口给空实现（星期栏那两处点击在页面里按 previewMode 作废）。
                onOpenAddCourse = { _, _ -> },
                onOpenCourse = {},
                settingsModel = settingsModel,
                // 天气行与首页同一份数据源（壳里的设备级 provider）：漏传就等于
                // 「首页课卡有天气行、预览没有」，卡片高度与折行会跟着不同。
                weatherProvider = wiring.weather,
                // 预览不接截屏监听：真首页那一份已经接上了，再来一份等于截一次屏
                // 弹两次提示（Dart `_isPreview` 守卫，timetable_screen.dart:913-917）。
                screenshotSharePromptEnabled = false,
                // 预览模式：不画状态栏留白与顶栏，星期栏当首行、钉在窗口顶上。
                previewMode = true,
                // 只放开「点星期栏 → 日视图」这一条（用户指令）；其余预览交互仍封着。
                previewAllowsDaySwitch = true,
                // 周↔日的窗口动画照真首页走（向上翻），预览里同样播。
                homeViewMode = if (previewDay == null) {
                    TimetableHomeViewMode.WEEK
                } else {
                    TimetableHomeViewMode.DAY
                },
                selectedWeek = previewDay?.first ?: wiring.homeSelectedWeek,
                selectedDayOfWeek = previewDay?.second ?: wiring.homeSelectedDayOfWeek,
                daySwitchAnimate = true,
                // 点星期栏某天：就地记下，切日视图；关掉日视图：回周视图。
                onSelectDay = { week, day -> previewDay = week to day },
                onCloseDay = { previewDay = null },
                // 日视图正文：与外观编辑页预览同一套真实装配（`DayViewDataAssembler` +
                // `dayViewPageDataOf`），标题/今天/课程/日程/考试/冲突/空态与真首页同源。
                dayContent = { _, summaryModifier ->
                    val snapshot = wiring.timetable.snapshot
                    val coreSettings = snapshot.settings
                    val visibleDays = TimetableHostLogic.visibleDayNumbers(
                        TimetableHostDisplayPrefs.fromSettings(settingsModel).hideWeekends,
                    )
                    DayViewPage(
                        summaryModifier = summaryModifier,
                        initialWeek = previewDay?.first ?: snapshot.currentWeek.coerceAtLeast(1),
                        initialDayOfWeek = previewDay?.second,
                        visibleDays = visibleDays,
                        totalWeeks = coreSettings.semesterWeekCount,
                        semesterStartDate = coreSettings.semesterStartDate?.toLocalDate(),
                        // 「今天在哪一周」按开学日现算（不能拿浏览周顶替）。
                        realCurrentWeek = TimetableDateLogic.currentSemesterWeek(
                            semesterStart = coreSettings.semesterStartDate?.toLocalDate(),
                            totalWeeks = coreSettings.semesterWeekCount,
                            today = LocalDate.now(),
                        ),
                        weekdayStyle = TimetableStyleMapping.weekViewStyle(settingsModel),
                        showConflictBadge = settingsModel.showConflictBadgeOnTimetable,
                        conflictCourseOpacity = settingsModel.timetableConflictCourseOpacity.toFloat(),
                        useCourseColors = settingsModel.dayViewUseCourseColor,
                        // 设置页预览里没有壁纸层（页面底色即背景）⇒ 不按壁纸判墨。
                        hasWallpaper = false,
                        hasExamOnDate = { date ->
                            wiring.timetable.exams.any { exam ->
                                CourseTask.dateOnly(exam.dateTime).toLocalDate() == date
                            }
                        },
                        hasScheduleOnDate = { date ->
                            snapshot.scheduleItems.any { item -> item.occursOn(date.atStartOfDay()) }
                        },
                        dataProvider = { week, dayOfWeek ->
                            dayViewPageDataOf(
                                DayViewDataAssembler.build(
                                    week = week,
                                    dayOfWeek = dayOfWeek,
                                    courses = snapshot.scheduledCourses,
                                    settings = coreSettings,
                                    currentWeek = snapshot.currentWeek,
                                    scheduleItems = snapshot.scheduleItems,
                                    exams = wiring.timetable.exams,
                                    tasks = wiring.timetable.tasks,
                                    showNonCurrentWeekCourses =
                                        settingsModel.timetableShowNonCurrentWeekCourses,
                                ),
                            )
                        },
                        dataVersion = snapshot,
                        onCloseToWeekView = { previewDay = null },
                    )
                },
                // 节高基准 = 首页网格可用高：窗口只有 4 行高，但一行的高度与首页一致。
                previewSectionBasisDp = homeGridHeightDp,
            )
        }
    }
}
