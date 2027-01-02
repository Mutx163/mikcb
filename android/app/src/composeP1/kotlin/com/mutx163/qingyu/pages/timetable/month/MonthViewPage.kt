package com.mutx163.qingyu.pages.timetable.month

import com.mutx163.qingyu.infra.ReportActionTrail as Trail

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import com.mutx163.qingyu.components.settingsPaneWidth
import androidx.compose.ui.Alignment
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.app.HomeMenuStyle
import com.mutx163.qingyu.app.HomeTitleStyle
import com.mutx163.qingyu.components.LocalGlassDockScrollRelief
import com.mutx163.qingyu.components.glass.rememberCombinedBackdrop
import com.mutx163.qingyu.components.QingyuBackIconButton
import com.mutx163.qingyu.components.rememberShellShouldShowBackButton
import com.mutx163.qingyu.pages.timetable.TimetableMenuItem
import com.mutx163.qingyu.pages.timetable.TimetableChromeBandGlass
import com.mutx163.qingyu.pages.timetable.TimetableTopBar
import com.mutx163.qingyu.pages.settings.HomeMaterialRenderSpec
import com.mutx163.qingyu.pages.settings.SettingsMaterialModel
import com.mutx163.qingyu.pages.settings.SurfaceMaterialState
import com.mutx163.qingyu.pages.shell.HomeFloatingMetrics
import com.mutx163.qingyu.pages.shell.HomeInkPolarity
import com.mutx163.qingyu.theme.QingyuTheme
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.utils.PagerGestureNestedScrollConnection
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import top.yukonga.miuix.kmp.utils.pagerGestureOverride
import top.yukonga.miuix.kmp.utils.springAnimateToPage
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import java.time.LocalDate
import java.time.LocalDateTime
import androidx.compose.ui.tooling.preview.Preview
import com.mutx163.qingyu.components.QingyuPageTheme
import java.util.LinkedHashMap

/**
 * 月历和议程独立操作。收起后分页单位为自然周，展开后恢复整月。
 *
 * @param gridProvider 给定年月产出 42 格月历。**必须幂等**：本页在年月或
 *   [dataRevision] 变化时重新调用，其余时间复用最近三页的结果。
 * @param agendaProvider 给定日期产出当日议程行（已经排好序）。
 * @param dataRevision 数据版本戳：宿主的数据（课程 / 考试 / 日程）一变就换一个新值，
 *   本页据此丢弃缓存的两份数据。传 null 表示「只在换月时重取」。
 * @param onOpenAgendaRow 点议程行（去课程 / 考试 / 日程的编辑页）。
 * @param onAddCourse 空态卡里的「加课」（带上那天的星期与所在周）。
 */
@Composable
fun MonthViewPage(
    gridProvider: (year: Int, month: Int) -> MonthGrid,
    agendaProvider: (LocalDateTime) -> List<MonthAgendaRow>,
    modifier: Modifier = Modifier,
    initialYear: Int = LocalDate.now().year,
    initialMonth: Int = LocalDate.now().monthValue,
    today: LocalDateTime = LocalDateTime.now(),
    /** 未指定时优先选今天，其他月份选当月首日。 */
    initialSelectedDate: LocalDateTime? = null,
    /**
     * 初始展开进度：1 = 展开（默认，Dart 口径）、0 = 收起。同样**只作初值**，
     * 之后由拖拽 / 吸附接管；预览靠它铺「日历收起」那一档版面。
     */
    initialExpandProgress: Float = 1f,
    initialOverview: Boolean = false,
    requestedDate: LocalDateTime? = null,
    requestRevision: Int = 0,
    dataRevision: Any? = null,
    showWeekNumbers: Boolean = true,
    onOpenAgendaRow: (MonthAgendaRow) -> Unit = {},
    onAddCourse: (LocalDateTime) -> Unit = {},
    dayAction: @Composable (LocalDateTime) -> Unit = {},
    homeTitleStyle: HomeTitleStyle = HomeTitleStyle.CLASSIC,
    profileName: String? = null,
    showTopBar: Boolean = true,
    /** 把当前聚焦月（只月份，不带年份）回传给宿主。 */
    onMonthLabelChanged: (String) -> Unit = {},
    onHolidayYearsChanged: (IntRange) -> Unit = {},
    /** 把月网格里选中的日期回传给宿主。 */
    onSelectedDateChanged: (LocalDateTime?) -> Unit = {},
    /**
     * 非空 = 作为 `c1.week` 的**第三种页内态**渲染（2026-11-07）。
     *
     * 此时本页不再自己搭 `Scaffold`、顶栏玻璃带与壁纸：宿主的顶栏、壁纸、坞都已在
     * 上面一层画好，本页只画「日历卡 + 面板」。这样周 / 日 / 月三种态共用同一张
     * 页面级静态壁纸，翻月/切态不会带动壁纸。
     */
    embedded: Boolean = false,
    /** 顶栏返回键的去处。显隐由根页判据决定（见 `navigationIcon` 传参处）。 */
    onBack: () -> Unit = {},
    homeMenuStyle: HomeMenuStyle = HomeMenuStyle.LIST,
    homeMenuItems: List<TimetableMenuItem> = emptyList(),
    onHomeMenuSelect: (String) -> Unit = {},
    /**
     * 页面**最底层**的背景槽（首页壁纸，`HomeWallpaperBackdrop`）。与周 / 日视图同一条
     * 层次：非空时页面底色改透明、把这层画在内容下面；为空时行为与旧版一致。
     */
    backdrop: (@Composable BoxScope.() -> Unit)? = null,
    /**
     * 壁纸上的顶栏墨色：`Light` = 浅墨（深色壁纸）、`Dark` = 深墨（浅色壁纸）、
     * `null` = 没有壁纸 ⇒ 主题墨色。判据在宿主侧（`HomeBackgroundModel.chromeInkPolarity`）。
     */
    chromeInk: HomeInkPolarity? = null,
    /**
     * 材质快照（`SettingsMaterialModel.renderSpecOf`）。null = 老行为
     * （顶栏不画玻璃带、页面用不透明主题底）。
     */
    material: HomeMaterialRenderSpec? = null,
    /** 当前有没有可用壁纸；没有时液态档一律回落实体（模糊空气只会得到一块脏灰）。 */
    hasBackdrop: Boolean = false,
    /** 无壁纸 / 实体玻璃带用的页底色（ARGB，来自 `HomeBackdropSnapshot.pageColorArgb`）。 */
    pageColorArgb: Int? = null,
) {
    var selectedDate by rememberSaveable {
        val initial = requestedDate ?: initialSelectedDate ?: today.takeIf {
            it.year == initialYear && it.monthValue == initialMonth
        } ?: LocalDateTime.of(initialYear, initialMonth, 1, 0, 0)
        mutableStateOf(initial.toLocalDate().atStartOfDay())
    }
    var preferredDay by rememberSaveable { mutableIntStateOf(selectedDate.dayOfMonth) }
    var overview by rememberSaveable { mutableStateOf(initialOverview) }
    LaunchedEffect(selectedDate) { onSelectedDateChanged(selectedDate) }

    // 展开进度（0 = 一周、1 = 整月、2 = 全屏）。用普通 Float 状态而不是 `Animatable`：
    // 拖拽中每次指针事件**同步**写入（Compose 快照合并到每帧一次重组），
    // 不再为每个事件 `launch { snapTo() }`（那会排队/掉帧，是收起生硬的根因之一）；
    // 松手吸附用官方 `animate(...)` 一次性驱动。
    var expandValue by rememberSaveable {
        mutableFloatStateOf(initialExpandProgress.coerceIn(0f, 2f))
    }
    // 进行中的吸附动画：新一次按下/松手先取消它，避免两条动画抢同一个值。
    var settleJob by remember { mutableStateOf<Job?>(null) }
    var settleTargetValue by remember { mutableStateOf<Float?>(null) }
    // 打断动画时，旧任务迟到的 finally 不得写回原目标。
    var settleGeneration by remember { mutableIntStateOf(0) }
    val listState = key(overview, selectedDate) { rememberLazyListState() }
    val settleScope = rememberCoroutineScope()

    // 作废在跑的吸附（连同它**迟到的 finally**）：cancel 不等待，令牌才是判据。
    fun cancelSettle() {
        settleGeneration++
        settleJob?.cancel()
        settleJob = null
    }

    // 吸附到 [target]（0 = 收起、1 = 整月、2 = 全屏）。拖拽松手与读屏的「展开 / 收起日历」共用这一条。
    fun settleTo(target: Float) {
        if (target > 0f && listState.canScrollBackward) listState.requestScrollToItem(0)
        settleJob?.cancel()
        val generation = ++settleGeneration
        settleTargetValue = target
        settleJob = settleScope.launch {
            try {
                // 吸附曲线：**时长跟着剩余距离走**（70~220ms），而不是固定 260ms。
                // 固定时长在两头都不对：快甩时前几帧近乎不动（掉一拍），只差
                // 2% 时又拖了一整拍（过阻尼）。距离越短动画越短，松手即到。
                val distance = abs(target - expandValue)
                val durationMs = (SNAP_MS_MIN + SNAP_MS_PER_UNIT * distance)
                    .toInt()
                    .coerceIn(SNAP_MS_MIN, SNAP_MS_MAX)
                animate(
                    initialValue = expandValue,
                    targetValue = target,
                    animationSpec = tween(
                        durationMillis = durationMs,
                        easing = FastOutSlowInEasing,
                    ),
                ) { value, _ -> expandValue = value }
            } finally {
                // 端点写死放在 finally：正常落定、被新触摸打断、协程被取消都走这里。
                // ⚠️ **只在本世代才写**：cancel 不等待，旧 job 的 finally 可能迟到一帧，
                // 那时新手势已经跑过 update 了 —— 让它写就会把进度写回旧 target（一帧回跳）
                // 并把可能已是新目标的 settleTargetValue 清掉（2026-11-11 复核结论）。
                if (settleGeneration == generation) {
                    // 浮点残差与中途打断都不会让「收起」停在 1.0001 行或 1.5 行
                    //（几何侧还有一道 `dockedProgress` 兜底）。
                    expandValue = target
                    settleTargetValue = null
                }
            }
        }
    }
    // 日历当前算「展开」还是「收起」（读屏的展开 / 收起动作据此取反）：只在越过中点时变，
    // 拖拽中不会每帧重组。
    val density = LocalDensity.current.density
    val scroll = remember(listState, density) {
        MonthScrollConnection(
            list = listState,
            density = density,
            progress = { expandValue },
            onStart = {
                cancelSettle()
                settleTargetValue = null
            },
            onProgress = { expandValue = it },
            onRelease = { start, velocity ->
                val target = MonthPanelModel.calendarTarget(
                    start.toDouble(), expandValue.toDouble(), velocity.toDouble(),
                ).toFloat()
                if (target != expandValue) settleTo(target)
            },
        )
    }
    val calendarExpanded by remember { derivedStateOf { expandValue >= 0.5f } }
    val weekly = remember { derivedStateOf { expandValue == 0f } }.value
    val pagerState = key(weekly) {
        rememberPagerState(initialPage = MonthPagerModel.pageOf(selectedDate, weekly)) {
            if (weekly) MonthPagerModel.weekPageCount else MonthPagerModel.PAGE_COUNT
        }
    }
    val focusedYear = selectedDate.year
    val focusedMonth = selectedDate.monthValue
    val appliedPage = MonthPagerModel.pageOf(focusedYear, focusedMonth)
    if (com.mutx163.qingyu.platform.ReportMonitor.active) {
        LaunchedEffect(pagerState) {
            snapshotFlow { pagerState.isScrollInProgress }.collect { moving ->
                Trail.pager("c2.month", if (moving) "start" else "idle")
            }
        }
    }
    LaunchedEffect(pagerState) {
        var last = pagerState.settledPage
        snapshotFlow { pagerState.settledPage }.collect { page ->
            Trail.pager("c2.month", "settled", if (page == last) "unchanged" else "changed")
            last = page
            if (page != MonthPagerModel.pageOf(selectedDate, weekly)) {
                selectedDate = MonthPagerModel.dateOnPage(
                    page, weekly, selectedDate.dayOfWeek.value, preferredDay,
                )
                if (weekly) preferredDay = selectedDate.dayOfMonth
            }
        }
    }

    val gridSource by rememberUpdatedState(gridProvider)
    val agendaSource by rememberUpdatedState(agendaProvider)
    // 翻月缓存（「最近最少使用」淘汰，`accessOrder = true`）：滑动途中相邻页会被组合，
    // 不缓存就等于每帧重算 42 格。容量 5 = 前一页 + 当前 + 后一页 + 翻页途中再露出的一页
    // + 余量；以前容量 3 且按插入顺序淘汰，会把仍在屏上的页挤掉、测量阶段现建整月。
    val gridCache = remember(dataRevision) {
        LinkedHashMap<Int, MonthGrid>(GRID_CACHE_PAGES * 2, 0.75f, true)
    }
    val gridForPage: (Int) -> MonthGrid = remember(dataRevision) {
        { page ->
            gridCache[page] ?: run {
                val (year, month) = MonthPagerModel.monthOfPage(page)
                gridSource(year, month).also { built ->
                    if (gridCache.size >= GRID_CACHE_PAGES) {
                        gridCache.remove(gridCache.keys.first())
                    }
                    gridCache[page] = built
                }
            }
        }
    }
    val grid = remember(appliedPage, dataRevision) { gridForPage(appliedPage) }
    val agendaRows = remember(selectedDate, dataRevision) { agendaSource(selectedDate) }

    // ── 壁纸 + 顶栏玻璃带（2026-11-01 补，与周 / 日视图同一套）──
    // 之前月视图没有这三层：壁纸不显示、顶栏是一块不透明主题底。用户从周视图
    // 切到月视图会看到壁纸"消失"。
    //   ① 把壁纸层录进 `pageBackdrop`（记录 ≠ 上屏，壁纸照常画）；
    //   ② 顶栏带（状态栏 + 标题行）在带子上采样 + 高斯 + 折射 + 染色。
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val scaffoldBg = Color(QingyuTheme.scaffoldBackground(dark))
    val pageBackdrop = rememberLayerBackdrop()
    // ── 顶栏玻璃的独立内容采样层（2026-11-16，与周 / 日页同方案）──
    // 只录「带子以下的内容」（日历卡 + 信息面板），带子不在里面；壁纸在另一个兄弟层，
    // 所以带子的采样源是「壁纸 + 这一层」的合成（bandGlassSource），不是单层。
    val bandContentBackdrop = rememberLayerBackdrop()
    val bandGlassSource = rememberCombinedBackdrop(pageBackdrop, bandContentBackdrop)
    // 玻璃带是否「液态档 + 真有壁纸 + 设备支持」：判据与渲染层同一份
    //（`TimetableChromeBandGlass` 里那段 `when`）。这里留一份决定要不要挂录像层。
    val bandBlurActive = material?.band == SurfaceMaterialState.LIQUID_GLASS &&
        hasBackdrop && isRuntimeShaderSupported()
    val bandSolidColor = pageColorArgb?.let { Color(it) } ?: scaffoldBg
    val bandOverdrawBaseDp = SettingsMaterialModel.bandGlassOverdrawDp(
        material?.liquidRefractionBand ?: 0f,
    )
    val monthFrost = !embedded && backdrop != null && monthFrostEnabled(hasBackdrop, material)
    val pageBackdropActive = bandBlurActive || monthFrost

    // ── 拖拽接线：拉杆与面板共用同一份状态 ──
    val scope = key(pagerState) { rememberCoroutineScope() }
    // ── 日历收放诊断 ──
    // 只在 dev / bench 包里挂窗口帧监听：正式包里 `attach` 第一行就返回 false，
    // 不采数、不打日志。证据口径与怎么读见 `MonthScrollProbe` 的类注释。
    val probeContext = LocalContext.current
    LaunchedEffect(probeContext) { MonthScrollProbe.attach(probeContext) }

    LaunchedEffect(focusedYear, focusedMonth) {
        onHolidayYearsChanged(monthHolidayYears(focusedYear, focusedMonth))
        onMonthLabelChanged(MonthText.monthLabel(focusedMonth))
    }
    fun selectDay(date: LocalDateTime) {
        val page = MonthPagerModel.pageOf(date, weekly)
        if (date.year !in MonthPagerModel.BASE_YEAR until MonthPagerModel.BASE_YEAR + MonthPagerModel.YEAR_SPAN) return
        scope.launch {
            if (page != pagerState.currentPage || pagerState.isScrollInProgress) {
                pagerState.animateScrollToPage(page, animationSpec = MONTH_SLIDE_SPEC)
            }
            if (expandValue > 1f || settleTargetValue == 2f) settleTo(1f)
            selectedDate = date
            preferredDay = date.dayOfMonth
            overview = false
        }
    }
    LaunchedEffect(requestRevision) { requestedDate?.let(::selectDay) }

    fun shiftPage(delta: Int) {
        val base = if (pagerState.isScrollInProgress) pagerState.targetPage else pagerState.currentPage
        val target = (base + delta).coerceIn(0, pagerState.pageCount - 1)
        scope.launch { pagerState.springAnimateToPage(target) }
    }

    val hostNavigation = LocalMonthNavigation.current
    val weekStart = selectedDate.minusDays(selectedDate.dayOfWeek.value - 1L).takeIf { weekly }
    val todayDate = today.toLocalDate()
    val flingBehavior = PagerDefaults.flingBehavior(pagerState, snapAnimationSpec = PagerNavigationSpringSpec)
    val sideWidth = settingsPaneWidth()
    val navigation = remember(pagerState, flingBehavior, weekStart, todayDate, scroll, grid, selectedDate, sideWidth) {
        val day = grid.days.firstOrNull { it.date == selectedDate && it.weekInSemester }
        MonthNavigation(
            pager = pagerState,
            weekStart = weekStart,
            showToday = selectedDate.toLocalDate() != todayDate,
            weekIndex = day?.weekIndex?.toInt(),
            busyDayCount = grid.busyDayCount,
            gestures = Modifier.pagerGestureOverride(pagerState, flingBehavior)
                .then(if (sideWidth == null) Modifier.monthScroll(scroll) else Modifier),
            shift = ::shiftPage,
            today = { selectDay(todayDate.atStartOfDay()) },
        )
    }
    if (embedded && hostNavigation != null) {
        DisposableEffect(hostNavigation, navigation) {
            hostNavigation.value = navigation
            onDispose { hostNavigation.value = null }
        }
    }

    fun back() {
        when {
            expandValue > 1f || settleTargetValue == 2f -> settleTo(1f)
            overview -> overview = false
            expandValue < 1f || settleTargetValue == 0f -> settleTo(1f)
            else -> onBack()
        }
    }
    val interceptBack by remember {
        derivedStateOf { overview || expandValue != 1f || settleTargetValue == 0f || settleTargetValue == 2f }
    }
    BackHandler(enabled = interceptBack) { back() }

    // 网格 + 面板的统一出口：正常页面把它放进 Scaffold 的内容区；embedded 模式
    // （c1.week 的第三种页内态）直接把它铺在宿主顶栏下方，不再自己搭壳。
    val renderBody: @Composable (Dp) -> Unit = { bottomInset ->
        MonthViewBody(
            sideWidth = sideWidth,
            grid = grid,
            gridForPage = gridForPage,
            pagerState = pagerState,
            flingBehavior = flingBehavior,
            agendaRows = agendaRows,
            today = today,
            selectedDate = selectedDate,
            weekly = weekly,
            overview = overview,
            onToggleOverview = { overview = !overview },
            expandProgress = { expandValue },
            showWeekNumbers = showWeekNumbers,
            innerBottomPadding = bottomInset,
            // 顶栏玻璃的内容采样源：只录带子以下的正文（日历卡 + 面板），不含带子。
            // 嵌入态不录（宿主周页有自己的 bandContentBackdrop，带子由宿主画）。
            bandRecordModifier = if (bandBlurActive && !embedded) {
                Modifier.layerBackdrop(bandContentBackdrop)
            } else {
                Modifier
            },
            onDayTap = ::selectDay,
            onOpenAgendaRow = onOpenAgendaRow,
            onAddCourse = onAddCourse,
            dayAction = dayAction,
            scroll = scroll,
            calendarExpanded = { calendarExpanded },
            onToggleCalendar = {
                val current = settleTargetValue ?: expandValue
                settleTo(if (current > 1f || current < 0.5f) 1f else 0f)
            },
        )
    }

    val inlineToolbar: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { MonthViewHeading(navigation, chromeInk) }
            MonthViewToolbar(
                navigation, MonthPanelSurface.ink(), Modifier,
                backdrop = bandGlassSource.takeIf { bandBlurActive && !embedded },
                gridMenu = homeMenuStyle == HomeMenuStyle.GRID,
            )
        }
    }
    if (embedded) {
        val gestures = if (hostNavigation == null) navigation.gestures else Modifier
        Column(modifier = modifier.fillMaxSize().then(gestures)) {
            if (hostNavigation == null) {
                inlineToolbar()
            }
            renderBody(0.dp)
        }
        return
    }

    Scaffold(
        // 有壁纸时底色必须透明，否则不透明主题底会把壁纸整张盖掉。
        containerColor = if (backdrop == null) scaffoldBg else Color.Transparent,
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
        // 壁纸层在最底（与周 / 日视图同层次）。没有壁纸时这一行什么也不画。
        if (backdrop != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (pageBackdropActive) Modifier.layerBackdrop(pageBackdrop)
                        else Modifier,
                    ),
            ) {
                backdrop.invoke(this)
            }
        }
        Column(
            modifier = modifier
                .fillMaxSize()
                .then(navigation.gestures)
                // 左右吃安全区；顶部**刻意不吃** —— 玻璃带要从 y = 0（状态栏背后）开始，
                // 由带子内部用等高的 Spacer 把标题行顶到状态栏下面（与周 / 日视图同口径）。
                .padding(
                    start = innerPadding.calculateStartPadding(LocalLayoutDirection.current),
                    end = innerPadding.calculateEndPadding(LocalLayoutDirection.current),
                ),
        ) {
            // ── 顶栏玻璃带：状态栏 + 标题行 = 同一条带 ──
            // 玻璃层是共享件（`TimetableChromeBandGlass`），与周 / 日视图同一条带；
            // 外溢量还要叠上安全区，否则横屏挖孔时形状边界会落进可见区、读成一条竖折射边。
            TimetableChromeBandGlass(
                material = material,
                hasBackdrop = hasBackdrop,
                // 采样源 = 壁纸 + 带子以下的内容（与周 / 日页同方案）。单采壁纸层折射看不出；
                // 内容层不含壁纸，单采它会糊空气。两层都不含带子自己，无自采样崩溃风险。
                backdrop = bandGlassSource,
                solidColor = bandSolidColor,
                overdrawDp = bandOverdrawBaseDp.dp + maxOf(
                    innerPadding.calculateStartPadding(LocalLayoutDirection.current),
                    innerPadding.calculateEndPadding(LocalLayoutDirection.current),
                ),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // 状态栏区域留白：带子画到屏幕最顶，内容仍停在状态栏下面。
                    Spacer(modifier = Modifier.height(innerPadding.calculateTopPadding()))
                    // 顶栏「轻屿课表」+ 右上角「更多」菜单。
                    if (showTopBar) {
                        TimetableTopBar(
                            monthNavigation = navigation,
                            brand = homeTitleStyle == HomeTitleStyle.BRAND,
                            inkPolarity = chromeInk,
                            profileName = profileName,
                            homeMenuStyle = homeMenuStyle,
                            menuItems = homeMenuItems,
                            onMenuSelect = onHomeMenuSelect,
                            // 「更多」玻璃球的采样源 = 顶栏玻璃带自己在用的那一层（同一个对象）。
                            // 带子不画玻璃的档位（实体 / 无壁纸 / 无 shader）里这层没录内容，
                            // 球必须退回实心圆，否则就是「模糊空气」+ 蒙版边缘量化（2026-11-14）。
                            backdrop = bandGlassSource.takeIf { bandBlurActive },
                            // 根页（底栏栈底）不画返回键；从「更多功能」等处推入时画出。
                            navigationIcon = if (rememberShellShouldShowBackButton()) {
                                { QingyuBackIconButton(onBack = ::back) }
                            } else {
                                null
                            },
                        )
                        MonthViewHeading(navigation, chromeInk)
                    }
                }
            }
            if (!showTopBar) {
                inlineToolbar()
            }
            CompositionLocalProvider(LocalMonthWallpaper provides pageBackdrop.takeIf { monthFrost }) {
                renderBody(innerPadding.calculateBottomPadding())
            }
        }
        }
    }
}

/** 吸附时长：基础 + 每单位剩余距离，钳在 [SNAP_MS_MIN]..[SNAP_MS_MAX]。 */
private const val SNAP_MS_MIN = 70
private const val SNAP_MS_PER_UNIT = 160
private const val SNAP_MS_MAX = 220

/** 翻月动画时长（Dart `260.scaledMs`；本仓不做系统速度倍率，取同一基数）。 */
private const val MONTH_SLIDE_MS = 260

/** 翻月缓动：Dart `Curves.easeOutCubic` = cubic-bezier(0.215, 0.61, 0.355, 1)。 */
private val MONTH_SLIDE_SPEC = tween<Float>(
    durationMillis = MONTH_SLIDE_MS,
    easing = CubicBezierEasing(0.215f, 0.61f, 0.355f, 1f),
)

/** 翻月网格缓存页数（LRU；见 `gridCache` 处的说明）。 */
private const val GRID_CACHE_PAGES = 5

// 月份切换不需要额外节流：连续快速点箭头时 `PagerState.springAnimateToPage`
// 会从当前位置接续（新的目标覆盖旧的动画），不会叠成一串排队动画。
// 但目标页必须从 `targetPage` 累加，不能读 `currentPage`（见 `shiftPage`）。

/** 页面主体：把「版面账」与「两半内容」放在同一个有界宽高里算。 */
@Composable
private fun MonthViewBody(
    sideWidth: Dp?,
    grid: MonthGrid,
    gridForPage: (Int) -> MonthGrid,
    pagerState: PagerState,
    flingBehavior: TargetedFlingBehavior,
    agendaRows: List<MonthAgendaRow>,
    today: LocalDateTime,
    selectedDate: LocalDateTime,
    weekly: Boolean,
    overview: Boolean,
    onToggleOverview: () -> Unit,
    expandProgress: () -> Float,
    showWeekNumbers: Boolean,
    innerBottomPadding: Dp,
    bandRecordModifier: Modifier,
    onDayTap: (LocalDateTime) -> Unit,
    onOpenAgendaRow: (MonthAgendaRow) -> Unit,
    onAddCourse: (LocalDateTime) -> Unit,
    dayAction: @Composable (LocalDateTime) -> Unit,
    scroll: MonthScrollConnection,
    /** 日历是否算展开（读屏动作的文案据此取「收起 / 展开」）。lambda：只在拉杆语义里读。 */
    calendarExpanded: () -> Boolean,
    /** 读屏 / 键盘的非手势收放入口。 */
    onToggleCalendar: () -> Unit,
) {
    // 诊断探针：这一层重组意味着拖拽把整页带进了组合（设计上不该发生）。
    // 非诊断包里 `bump` 第一行就返回，保留这个 SideEffect 只为让口径唯一。
    SideEffect { MonthScrollProbe.bump(MonthScrollProbe.C_BODY) }
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)

    val bottomInset = MonthPanelModel.panelBottomInsetDp(
        dockReliefDp = LocalGlassDockScrollRelief.current.value.toDouble(),
        systemBottomDp = maxOf(innerBottomPadding, WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()).value.toDouble(),
        dockGapDp = HomeFloatingMetrics.DOCK_GAP_DP.toDouble(),
    ).dp
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = Modifier.fillMaxSize().then(bandRecordModifier)
            .padding(top = 6.dp, bottom = bottomInset),
    ) {
        val availableWidthDp = (maxWidth - (sideWidth ?: 0.dp)).value.toDouble()
        val availableHeightDp = maxHeight.value.toDouble()
        val weekNumberColumnVisible = showWeekNumbers && grid.hasSemester
        val headerHeight = MonthGridMetrics.HEADER_HEIGHT * fontScale
        val cardChrome = MonthMetrics.CALENDAR_HANDLE_HEIGHT
        val keptRow = remember(grid, selectedDate, today) {
            MonthPanelModel.rowToKeep(grid.days.map { it.date }, grid.year, grid.month, selectedDate, today)
        }
        val pageValue: () -> Double = {
            if (weekly) MonthPagerModel.pageOf(grid.year, grid.month).toDouble()
            else pagerState.currentPage.toDouble() + pagerState.currentPageOffsetFraction.toDouble()
        }

        fun layoutAt(
            progress: Double,
            rowCount: Int,
            weekNumberVisible: Boolean,
            rowToKeep: Int,
        ): MonthPanelLayout =
            MonthPanelModel.layout(
                progress = progress,
                availableHeightDp = availableHeightDp,
                availableWidthDp = availableWidthDp,
                panelBelow = sideWidth == null,
                headerHeightDp = headerHeight,
                weekLabelWidthDp = MonthGridMetrics.WEEK_LABEL_WIDTH * fontScale,
                minRowHeightDp = MonthGridMetrics.MIN_ROW_HEIGHT * fontScale,
                maxRowHeightDp = MonthGridMetrics.MAX_ROW_HEIGHT * fontScale,
                keptRow = rowToKeep,
                weekNumberColumnVisible = weekNumberVisible,
                handleHeightDp = cardChrome,
                topPaddingDp = 0.0,
                rowCount = rowCount,
            )

        fun layoutCardAt(
            progress: Double,
            rows: Double,
            weekNumberVisible: Boolean,
        ): MonthPanelLayout = MonthPanelModel.layoutExact(
            progress = progress,
            availableHeightDp = availableHeightDp,
            availableWidthDp = availableWidthDp,
            panelBelow = sideWidth == null,
            headerHeightDp = headerHeight,
            weekLabelWidthDp = MonthGridMetrics.WEEK_LABEL_WIDTH * fontScale,
            minRowHeightDp = MonthGridMetrics.MIN_ROW_HEIGHT * fontScale,
            maxRowHeightDp = MonthGridMetrics.MAX_ROW_HEIGHT * fontScale,
            keptRow = keptRow,
            weekNumberColumnVisible = weekNumberVisible,
            handleHeightDp = cardChrome,
            topPaddingDp = 0.0,
            rowCount = rows,
        )

        // 卡的那份版面账：**读它才取页号 / 进度**（测量阶段读 → 只失效布局，不重组）。
        //
        // 卡高用**连续**行数：在 4/5/6 行之间按页进度插值，避免“手指刚动 ε 就长高
        // 一整行”与“落定瞬间缩回一整行”。以前把 `cardRowsExact` 当 remember 的 key，
        // 而它在滑动中每帧都变 → derivedStateOf 每帧被丢弃重建，同时把整页也带进重组。
        // 现在页号在 derivedStateOf 内部读，组合期一个页号都不看。
        // 键里带 `gridForPage`（随 dataRevision 换新）：数据变了以后旧闭包还攥着旧的网格缓存表，
        // 同一页会在新旧两张表里各建一次网格。
        val cardLayout by remember(
            availableHeightDp, availableWidthDp, sideWidth, keptRow, weekNumberColumnVisible,
            gridForPage, headerHeight, cardChrome, pagerState, grid, fontScale,
        ) {
            derivedStateOf {
                layoutCardAt(
                    progress = expandProgress().toDouble(),
                    rows = MonthPagerModel.cardRows(pageValue()) { page ->
                        gridForPage(page).rowsInMonth
                    },
                    weekNumberVisible = weekNumberColumnVisible,
                )
            }
        }

        SideEffect {
            val rows = grid.rowsInMonth
            val month = layoutAt(1.0, rows, weekNumberColumnVisible, keptRow)
            scroll.collapseDistance = MonthPanelModel.dragExtent(month.rowHeight, rows)
            scroll.fullscreenDistance = month.panelHeight
        }
        val calendar: @Composable (Modifier) -> Unit = { calendarModifier ->
            Box(
                modifier = calendarModifier.padding(horizontal = MonthMetrics.CARD_INSET.dp),
            ) {
                MonthCalendarCard(
                    // 卡高 = 表格窗口高 + 卡内非表格开销。两个量都在**测量阶段**才读进度
                    //（`heightDeferred`，等价 `Modifier.height` 的约束语义），拖拽时只重测这一层。
                    modifier = Modifier.heightDeferred {
                        MonthScrollProbe.bump(MonthScrollProbe.C_CARD_MEASURE)
                        (cardLayout.gridHeight + cardChrome).dp
                    },
                    calendarExpanded = calendarExpanded,
                    onToggleCalendar = onToggleCalendar,
                ) {
                    // 窗口裁剪在我们这层：MonthGrid 画全部 4~6 行，窗口只露 visible 行，
                    // 超出的部分被裁掉 —— 正是「下面几行被面板盖住」那一半。
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightDeferred {
                                MonthScrollProbe.bump(MonthScrollProbe.C_GRID_WINDOW_MEASURE)
                                cardLayout.gridHeight.dp
                            }
                            .clipToBounds(),
                    ) {
                        HorizontalPager(
                            state = pagerState,
                            // 整页由 miuix 接管横滑，日历内部不再重复识别同一次拖动。
                            userScrollEnabled = false,
                            flingBehavior = flingBehavior,
                            pageNestedScrollConnection = PagerGestureNestedScrollConnection,
                            beyondViewportPageCount = 1,
                            modifier = Modifier.fillMaxSize(),
                        ) { page ->
                            val anchor = if (weekly) {
                                MonthPagerModel.dateOnPage(
                                    page, true, selectedDate.dayOfWeek.value, selectedDate.dayOfMonth,
                                )
                            } else selectedDate
                            val monthPage = if (weekly) MonthPagerModel.pageOf(anchor, false) else page
                            val pageGrid = gridForPage(monthPage)
                            val pageKeptRow = remember(pageGrid, anchor, today) {
                                MonthPanelModel.rowToKeep(
                                    pageGrid.days.map { it.date }, pageGrid.year, pageGrid.month, anchor, today,
                                )
                            }
                            val pageRows = pageGrid.rowsInMonth
                            val pageLayout by remember(
                                availableHeightDp,
                                availableWidthDp,
                                sideWidth,
                                pageKeptRow,
                                pageRows,
                                weekNumberColumnVisible,
                                fontScale,
                            ) {
                                derivedStateOf {
                                    layoutAt(
                                        progress = expandProgress().toDouble(),
                                        rowCount = pageRows,
                                        weekNumberVisible = weekNumberColumnVisible,
                                        rowToKeep = pageKeptRow,
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightDeferred {
                                        MonthScrollProbe.bump(MonthScrollProbe.C_GRID_WINDOW_MEASURE)
                                        pageLayout.gridHeight.dp
                                    }
                                    .clipToBounds(),
                            ) {
                                MonthGrid(
                                    grid = pageGrid,
                                    today = today,
                                    selectedDate = selectedDate,
                                    onDayTap = onDayTap,
                                    rowHeight = { pageLayout.rowHeight.dp },
                                    weekRow = pageKeptRow.takeIf { weekly },
                                    // 窗口行数（含小数）跟着展开进度走：收起只露 1 行，
                                    // 拖拽时连续变化；MonthGrid 内部据此裁剪、内容整体上移。
                                    // 两个都是 lambda：值在测量 / 绘制阶段才读（组合期不读进度）。
                                    visibleRows = { pageLayout.visibleRows.toFloat() },
                                    rowOffset = { pageLayout.scrollOffset.dp },
                                    showWeekNumbers = showWeekNumbers,
                                )
                            }
                        }
                    }
                }
            }
        }
        val panel: @Composable (Modifier) -> Unit = { panelModifier ->
            MonthPanelContent(
                scroll = scroll,
                grid = grid,
                agendaRows = agendaRows,
                selectedDate = selectedDate,
                overview = overview,
                onToggleOverview = onToggleOverview,
                onDaySelect = onDayTap,
                onOpenAgendaRow = onOpenAgendaRow,
                onAddCourse = onAddCourse,
                dayAction = dayAction,
                modifier = panelModifier.padding(horizontal = MonthMetrics.CARD_INSET.dp),
            )
        }
        if (sideWidth != null) {
            Row(Modifier.fillMaxSize()) {
                calendar(Modifier.weight(1f))
                panel(Modifier.width(sideWidth))
            }
            return@BoxWithConstraints
        }
        Column(Modifier.fillMaxSize()) {
            calendar(Modifier.fillMaxWidth())
            panel(Modifier.weight(1f, fill = false).padding(top = MonthMetrics.ITEM_GAP.dp))
        }
    }
}

@Composable
private fun MonthPanelContent(
    scroll: MonthScrollConnection,
    grid: MonthGrid,
    agendaRows: List<MonthAgendaRow>,
    selectedDate: LocalDateTime,
    overview: Boolean,
    onToggleOverview: () -> Unit,
    onDaySelect: (LocalDateTime) -> Unit,
    onOpenAgendaRow: (MonthAgendaRow) -> Unit,
    onAddCourse: (LocalDateTime) -> Unit,
    dayAction: @Composable (LocalDateTime) -> Unit,
    modifier: Modifier,
) {
    SideEffect { MonthScrollProbe.bump(MonthScrollProbe.C_PANEL_COMPOSE) }
    // 上层已为坞和系统栏留出空间，卡内列表无需再次追加滚动余量。
    CompositionLocalProvider(
        LocalGlassDockScrollRelief provides 0.dp,
        LocalMonthList provides scroll.list,
    ) {
        Box(modifier = modifier) {
            key(overview, selectedDate) {
                when (overview) {
                    true -> MonthPanelOverview(
                        grid = grid,
                        selectedDate = selectedDate,
                        onDayTap = onDaySelect,
                        onReturn = onToggleOverview,
                    )
                    false -> MonthDayAgenda(
                        date = selectedDate,
                        rows = agendaRows,
                        onRowTap = onOpenAgendaRow,
                        onAddCourse = { onAddCourse(selectedDate) },
                        onOverview = onToggleOverview,
                        dayAction = { dayAction(selectedDate) },
                    )
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// IDE 预览（@Preview）
//
// 一个 @Preview 一个状态，按「最常看 → 最少看」排：
//
//   1 有安排          网格圆点 + 本月概览统计 + 有安排的日子预览行
//   2 空课表          整月没有任何安排（概览空态卡）
//   3 选中日·有议程    课程 / 考试 / 日程三种行同屏（色条、钟点、箭头都在这）
//   4 选中日·无安排    当天空态（说明 + 加课入口），与「整月空」不是同一段
//   5 日历收起        网格只留一行、面板变高走的是另一套版面账
//   6 暗色            卡面与墨色走主题的另一支
//   7 大字号 1.3      最窄的「第 N 周」列与议程行先被挤掉，用议程态验折行
//
// 数据走**真链路**：`MonthViewDataSource` → `MonthGridModel` / `MonthDayAgendaModel`，
// 42 格与议程行都由真模型算，不手写、也不在这里另写一份 provider 参数。
// 学期固定 2026-09-07 开学、今天固定 2026-11-08（周日 · 第 9 周）。
//
// **看不到的**：翻月滑动与拖拽收放的**过程**（静态预览只给落点），要验靠 Studio
// 交互模式或真机。主题一律 `QingyuPageTheme(isDark = …)`、字号一律 `textScale = …`，
// 宽度 400dp，与本仓其它页面预览同口径。
// ─────────────────────────────────────────────────────────────────────────────

/** 预览用学期：2026-09-07（周一）开学 ⇒ 2026-11-08 落在第 9 周。 */
private val previewSemesterStart: LocalDateTime = LocalDateTime.of(2026, 9, 7, 0, 0)

/** 预览用「此刻」：2026-11-08（周日）10:00——今天高亮、「本月」药丸、考试过期都按它判。 */
private val previewToday: LocalDateTime = LocalDateTime.of(2026, 11, 8, 10, 0)

/** 预览用作息表：直接用内置模板，课程的起止钟点也从这份表里取，不另写一套时间。 */
private val previewSections: List<com.mutx163.qingyu.core.SectionTime> =
    com.mutx163.qingyu.core.TimetableSettings.DEFAULT_SECTIONS

/** 预览用一门课：起止钟点由节次从 [previewSections] 取，保证「第几节 = 几点」与真机同源。 */
private fun previewCourse(
    name: String,
    teacher: String,
    location: String,
    dayOfWeek: Int,
    startSection: Int,
    endSection: Int,
    color: String,
): com.mutx163.qingyu.core.Course = com.mutx163.qingyu.core.Course(
    id = "preview-course-$dayOfWeek-$startSection",
    name = name,
    teacher = teacher,
    location = location,
    dayOfWeek = dayOfWeek,
    startSection = startSection,
    endSection = endSection,
    startTime = previewSections[startSection - 1].startTime,
    endTime = previewSections[endSection - 1].endTime,
    color = color,
    startWeek = 1,
    endWeek = 18,
)

/** 预览用课程：周一到周五都有课，周四两段（含晚上），11 月每周都能看到圆点。 */
private val previewCourses: List<com.mutx163.qingyu.core.Course> = listOf(
    previewCourse("高等数学", "张明", "示例大学 A101", 1, 1, 2, "#3B82F6"),
    previewCourse("大学英语", "李颖", "示例大学 B204", 1, 3, 4, "#F59E0B"),
    previewCourse("大学物理", "李海", "示例大学 B203", 2, 3, 4, "#8B5CF6"),
    previewCourse("线性代数", "王静", "示例大学 A108", 3, 1, 2, "#10B981"),
    previewCourse("程序设计基础", "陈晨", "实验楼 C301", 4, 5, 6, "#F97316"),
    previewCourse("数据结构", "陈晨", "实验楼 C302", 4, 9, 10, "#06B6D4"),
)

/** 预览用考试：两场都还没过期（今天 11-08），网格角标与议程的考试红都靠它。 */
private val previewExams: List<com.mutx163.qingyu.core.Exam> = listOf(
    com.mutx163.qingyu.core.Exam(
        id = "preview-exam-math",
        courseId = "preview-course-1-1",
        name = "高等数学 · 期中考试",
        dateTime = LocalDateTime.of(2026, 11, 12, 0, 0),
        startTime = "10:00",
        endTime = "11:40",
        location = "教三 305",
        createdAt = previewToday,
        updatedAt = previewToday,
    ),
    com.mutx163.qingyu.core.Exam(
        id = "preview-exam-physics",
        courseId = "preview-course-2-3",
        name = "大学物理 · 期中考试",
        dateTime = LocalDateTime.of(2026, 11, 19, 0, 0),
        startTime = "14:00",
        endTime = "15:40",
        location = "教二 201",
        createdAt = previewToday,
        updatedAt = previewToday,
    ),
)

/** 预览用日程：一条每周重复（周四 19:00，和「数据结构」同钟点）+ 一条单次。 */
private val previewScheduleItems: List<com.mutx163.qingyu.core.ScheduleItem> = listOf(
    com.mutx163.qingyu.core.ScheduleItem(
        id = "preview-schedule-meeting",
        title = "实验室组会",
        location = "实验楼 C305",
        startDate = LocalDateTime.of(2026, 9, 17, 0, 0),
        endDate = LocalDateTime.of(2026, 12, 31, 0, 0),
        startTime = "19:00",
        endTime = "20:00",
        color = "#8E44AD",
        createdAt = previewToday,
        updatedAt = previewToday,
        recurrence = com.mutx163.qingyu.core.ScheduleRecurrence.WEEKLY,
    ),
    com.mutx163.qingyu.core.ScheduleItem(
        id = "preview-schedule-library",
        title = "图书馆自习",
        location = "图书馆 4 层",
        startDate = LocalDateTime.of(2026, 11, 14, 0, 0),
        endDate = LocalDateTime.of(2026, 11, 14, 0, 0),
        startTime = "09:00",
        endTime = "12:00",
        color = "#0EA5E9",
        createdAt = previewToday,
        updatedAt = previewToday,
    ),
)

/**
 * 一档预览的公共身体：数据状态 + 选中日 + 展开进度 + 外观档位。
 *
 * 两个 provider 由 [MonthViewDataSource] 现造（开学日 / 节次表 / 考试过期的取法
 * 与生产完全同一条路径），预览里不另写一份 `MonthGridModel.build(...)` 参数。
 */
@Composable
private fun PreviewMonthViewPage(
    courses: List<com.mutx163.qingyu.core.Course> = previewCourses,
    exams: List<com.mutx163.qingyu.core.Exam> = previewExams,
    scheduleItems: List<com.mutx163.qingyu.core.ScheduleItem> = previewScheduleItems,
    selectedDate: LocalDateTime? = null,
    expandProgress: Float = 1f,
    dark: Boolean = false,
    textScale: Float = 1f,
) {
    val source = remember(courses, exams, scheduleItems) {
        MonthViewDataSource(
            snapshot = com.mutx163.qingyu.app.TimetableSnapshot(
                courses = courses,
                scheduleItems = scheduleItems,
                settings = com.mutx163.qingyu.core.TimetableSettings(
                    sections = previewSections,
                    semesterStartDate = previewSemesterStart,
                ),
                currentWeek = 9,
                semesterStartEpochDay = previewSemesterStart.toLocalDate().toEpochDay(),
            ),
            now = previewToday,
            exams = exams,
        )
    }
    QingyuPageTheme(isDark = dark, textScale = textScale) {
        MonthViewPage(
            gridProvider = source::grid,
            agendaProvider = source::agenda,
            initialYear = 2026,
            initialMonth = 11,
            today = previewToday,
            initialSelectedDate = selectedDate,
            initialExpandProgress = expandProgress,
            initialOverview = selectedDate == null && expandProgress == 1f,
            dataRevision = source.revision,
            // 预览里点不了，但参数留着：不传就是默认空实现，这里显式写明不做去处。
            onOpenAgendaRow = {},
            onAddCourse = {},
            onMonthLabelChanged = {},
            onSelectedDateChanged = {},
        )
    }
}

// ── 单档：内容状态（亮色）──────────────────────────────────────────────────

@Suppress("unused")
@Preview(name = "1 有安排", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun MonthViewPagePreviewBusy() {
    PreviewMonthViewPage()
}

@Suppress("unused")
@Preview(name = "2 空课表", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun MonthViewPagePreviewEmpty() {
    PreviewMonthViewPage(
        courses = emptyList(),
        exams = emptyList(),
        scheduleItems = emptyList(),
    )
}

@Suppress("unused")
@Preview(name = "3 选中日·有议程", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun MonthViewPagePreviewAgenda() {
    // 11-12（周四）：考试 + 下午课 + 晚上的课与组会（同钟点两行）。
    PreviewMonthViewPage(selectedDate = LocalDateTime.of(2026, 11, 12, 0, 0))
}

@Suppress("unused")
@Preview(name = "4 选中日·无安排", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun MonthViewPagePreviewAgendaEmpty() {
    // 11-15（周日）：当天没有课 / 考试 / 日程 ⇒ 议程卡空态（说明 + 加课）。
    PreviewMonthViewPage(selectedDate = LocalDateTime.of(2026, 11, 15, 0, 0))
}

@Suppress("unused")
@Preview(name = "5 日历收起", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun MonthViewPagePreviewCollapsed() {
    PreviewMonthViewPage(expandProgress = 0f)
}

// ── 单档：外观（以内容最全的两档为基准）──────────────────────────────────

@Suppress("unused")
@Preview(name = "6 暗色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun MonthViewPagePreviewDark() {
    PreviewMonthViewPage(dark = true)
}

@Suppress("unused")
@Preview(name = "7 六行窄屏·大字号 1.3", showBackground = true, widthDp = 360, heightDp = 740)
@Composable
private fun MonthViewPagePreviewLargeText() {
    // 2026 年 11 月有六行，窄屏同时检查日期状态行与下方议程。
    PreviewMonthViewPage(
        selectedDate = LocalDateTime.of(2026, 11, 12, 0, 0),
        textScale = 1.3f,
    )
}
