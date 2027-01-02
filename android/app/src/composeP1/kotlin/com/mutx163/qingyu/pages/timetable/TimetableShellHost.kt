package com.mutx163.qingyu.pages.timetable

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.app.CourseActionDispatcher
import com.mutx163.qingyu.app.CourseRecolorSheetHost
import com.mutx163.qingyu.app.TimetableHostDisplayPrefs
import com.mutx163.qingyu.app.TimetableHostLogic
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.app.rememberHomeBackdropChrome
import com.mutx163.qingyu.app.rememberMonthHolidayState
import com.mutx163.qingyu.app.rememberNextTaskDeadline
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.CourseTask
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.core.WeekCalculator
import com.mutx163.qingyu.infra.ReportActionTrail
import com.mutx163.qingyu.pages.DayViewOverlayBinding
import com.mutx163.qingyu.pages.LocalStartTimetable
import com.mutx163.qingyu.pages.ShellTimetableTarget
import com.mutx163.qingyu.pages.ShellWiring
import com.mutx163.qingyu.pages.course.CourseGroup
import com.mutx163.qingyu.pages.course.CourseNoteSheet
import com.mutx163.qingyu.pages.guide.TimetableEntry
import com.mutx163.qingyu.pages.homeTopMenuItems
import com.mutx163.qingyu.pages.import.CourseRecolorHistoryStore
import com.mutx163.qingyu.pages.import.ImportRandomColorStore
import com.mutx163.qingyu.pages.schedule.ScheduleItemBridge
import com.mutx163.qingyu.pages.shell.HomeMenuNavModel
import com.mutx163.qingyu.pages.shell.rememberHomeFloatingInsets
import com.mutx163.qingyu.pages.shellTimetableMenuPageId
import com.mutx163.qingyu.pages.task.TaskListController
import com.mutx163.qingyu.pages.timetable.day.DayViewDataAssembler
import com.mutx163.qingyu.pages.timetable.day.DayViewPage
import com.mutx163.qingyu.pages.timetable.day.DayViewPageData
import com.mutx163.qingyu.pages.timetable.day.DayViewStrings
import com.mutx163.qingyu.pages.timetable.day.DayViewWeather
import com.mutx163.qingyu.pages.timetable.day.dayViewPageDataOf
import com.mutx163.qingyu.pages.timetable.month.MonthAgendaKind
import com.mutx163.qingyu.pages.timetable.month.MonthViewHost
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import com.mutx163.qingyu.widgetdata.CoupleOverlaySource
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog

@Composable
internal fun ShellRecolorSheet(repository: TimetableRepository, show: Boolean, onDismiss: () -> Unit) {
    val appSnackbar = LocalAppSnackbar.current
    val recolorContext = LocalContext.current
    val recolorColorStore = remember(recolorContext) {
        ImportRandomColorStore(PrefsKeyValueStore(recolorContext))
    }
    val recolorHistoryStore = remember(recolorContext) {
        CourseRecolorHistoryStore(PrefsKeyValueStore(recolorContext))
    }
    CourseRecolorSheetHost(
        show = show,
        repository = repository,
        colorStore = recolorColorStore,
        historyStore = recolorHistoryStore,
        onDismiss = onDismiss,
        onToast = { message -> appSnackbar.show(message) },
    )
}

@Composable
private fun rememberMovedDetail(): (Course) -> Unit {
    var movedDetail by remember { mutableStateOf<Course?>(null) }
    var shownDetail by remember { mutableStateOf(movedDetail) }
    if (movedDetail != null) shownDetail = movedDetail
    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        insideMargin = DpSize(16.dp, 16.dp),
        show = movedDetail != null,
        title = shownDetail?.name,
        onDismissRequest = { movedDetail = null },
    ) {
        val course = shownDetail ?: return@GlassDialog
        val move = requireNotNull(course.dayMove)
        Text(listOfNotNull(
            "${move.from} → ${move.to}", "${course.startTime}–${course.endTime}",
            course.location, course.teacher, course.note, course.sessionNoteForWeek(course.startWeek)?.text,
            com.mutx163.qingyu.app.CourseActionStrings.dayMoveReadOnly.text,
        ).filter { it.isNotBlank() }.joinToString("\n"))
        Button(onClick = { movedDetail = null }, modifier = Modifier.fillMaxWidth()) {
            Text(com.mutx163.qingyu.app.CourseActionStrings.confirmAction.text)
        }
    }
    return { movedDetail = it }
}

@Composable
internal fun ProfilesShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
    onBackToRoot: () -> Unit,
) {
    val repository = wiring.timetable
    // 订阅照仓储 KDoc：先读 snapshot 拿初值，再 observe（与 TimetableWithCourseActions 同一套）。
    var snapshot by remember(repository) { mutableStateOf(repository.snapshot) }
    DisposableEffect(repository) {
        val subscription = repository.observe { snapshot = it }
        onDispose { subscription.close() }
    }
    val controller = remember(repository) { TimetableProfilesController(repository) }
    var toast by remember { mutableStateOf<String?>(null) }
    val startTimetable = LocalStartTimetable.current

    TimetableProfilesPage(
        navigation = TimetableProfileNavigation(
            controller = controller,
            onImport = { draft ->
                startTimetable("g1.importEntry", ShellTimetableTarget(TimetableEntry.NewProfile, draft.id, draft))
            },
            onManual = { draft ->
                startTimetable("d1.addCourse", ShellTimetableTarget(TimetableEntry.NewProfile, draft.id, draft))
            },
            onView = onBackToRoot,
        ),
        // ⚠️ 用 `snapshot` 当 key：`items()` 内部读的是仓储当前值，
        // 不读这个被观察的 state 就不会随变更重组——页面会**停在首次的旧列表上**，
        // 表现为「新建/切换点了没反应」，其实数据已经写进去了。
        profiles = remember(snapshot) { controller.items() },
        onBack = onBack,
        onCreateProfile = { name -> toast = controller.createProfile(name).toastOrNull() },
        onSwitchProfile = { id -> toast = controller.switchProfile(id).toastOrNull() },
        onRenameProfile = { id, newName ->
            toast = controller.renameProfile(id, newName).toastOrNull()
        },
        onDuplicateProfile = { id -> toast = controller.duplicateProfile(id).toastOrNull() },
        onClearCourses = { id -> toast = controller.clearCourses(id).toastOrNull() },
        onDeleteProfile = { id -> toast = controller.deleteProfile(id).toastOrNull() },
        // 「成没成 / 为什么没成」由控制器算好，壳只负责把字符串放上去——
        // 不在壳里另写一套判据（那会是第二份判据）。
        toastMessage = toast,
        onDismissToast = { toast = null },
    )
}

@Composable
internal fun MonthShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit,
    monthEmbedded: Boolean,
    onMonthLabelChanged: ((String) -> Unit)?,
    onMonthSelectedDateChanged: ((LocalDateTime?) -> Unit)?,
) {
    val showMovedDetail = rememberMovedDetail()
    val recolorContext = LocalContext.current
    val repository = wiring.timetable
    var snapshot by remember(repository) { mutableStateOf(repository.snapshot) }
    DisposableEffect(repository) {
        val subscription = repository.observe { snapshot = it }
        onDispose { subscription.close() }
    }
    val openDayMove = com.mutx163.qingyu.app.rememberDayMoveLauncher(repository, snapshot) {
        wiring.holiday.customHolidaysOrNull().orEmpty()
    }
    var moveDate by remember(snapshot.activeProfileId) { mutableStateOf(LocalDate.now()) }
    // 设置存储没有变更通道：把壳的变更序号读进组合，回到主屏时才会重读一次盘
    // （详见 `ShellWiring.settingsRevision`）。
    val appSettings = remember(wiring.settingsRevision) { wiring.settingsModel.load() }
    // 壁纸 / 材质 / 顶栏墨色：与周 / 日视图同一条推导（`rememberHomeBackdropChrome`
    // 是唯一出口）。不接这一层时月视图没有壁纸、顶栏是一块不透明主题底 ——
    // 用户从周视图切到月视图会看到壁纸"消失"。
    val homeChrome = rememberHomeBackdropChrome(appSettings)
    // 2026-11-01 F26：节假日三路数据（provider 在 IO 线程初始化，失败退空态）。
    var visibleHolidayYears by remember { mutableStateOf(IntRange.EMPTY) }
    val holidayState = rememberMonthHolidayState(wiring.holiday, visibleHolidayYears)
    // 八宫格里的「弹层动作」：与周视图同一判别（`HomeMenuNavModel.isMenuAction`）。
    // 只查页面映射的话，用户把「课程重新配色 / 分享课表」排进菜单后，切到月视图
    // 点它们会没反应（2026-11-10 评审尾巴）。配色用与课程卡片页同一份颜色仓储；
    // 分享按本周周图，与发布版从非首页入口进入时的兜底口径一致。
    var showRecolorSheet by remember { mutableStateOf(false) }
    ShellRecolorSheet(repository, showRecolorSheet) { showRecolorSheet = false }
    MonthViewHost(
        snapshot = snapshot,
        requestedDate = wiring.homeMonthDate.atStartOfDay(),
        requestRevision = wiring.homeNavigationRevision,
        onMoveDay = { date -> openDayMove(date.toLocalDate()) },
        // 2026-11-01 F24：月网格的考试 / 日程落格与当日议程都靠这两份。
        // 不喂时页面画成「这个月没有考试、没有日程」——那是**假空态**，不是空数据。
        exams = repository.exams,
        scheduleItems = snapshot.scheduleItems,
        holidayData = holidayState.holidayData,
        holidaysByYear = holidayState.holidaysByYear,
        onHolidayYearsChanged = { visibleHolidayYears = it },
        holidayOverrideEnabled = holidayState.overrideEnabled,
        holidayMarkingEnabled = holidayState.markingEnabled,
        // 壁纸层 + 材质快照 + 顶栏墨色（与周 / 日视图同一个推导出口）。
        backdrop = homeChrome.backdrop,
        chromeInk = homeChrome.chromeInk,
        material = homeChrome.material,
        hasBackdrop = homeChrome.hasBackdrop,
        pageColorArgb = homeChrome.pageColorArgb,
        // 根页不画返回键、推入时画出：判据在页面里消费（`rememberShellShouldShowBackButton`）。
        onBack = onBack,
        onAddCourse = { date ->
            // 新建：先整体清掉残留编辑意图（含 pendingEditGroup，见壳圆钮同款注释）。
            wiring.clearAddCourseIntent()
            wiring.pendingAddCourseSeed = Pair(date.dayOfWeek.value, 1)
            // 从月视图加课要落在「所点那一天所在的周」，不能退回当前周。
            wiring.pendingEditWeek = WeekCalculator.weekForDate(
                date = date,
                semesterStart = snapshot.settings.semesterStartDate,
                semesterWeekCount = snapshot.settings.semesterWeekCount,
                fallback = snapshot.currentWeek,
            )
            onOpenPage("d1.addCourse")
        },
        // 点当日议程行 → 与日视图同一套落点（课程 / 考试 / 日程各进对应表单）。
        onOpenAgendaRow = { row ->
            when (row.kind) {
                MonthAgendaKind.COURSE -> row.course?.let { occurrence ->
                    if (occurrence.dayMove != null) {
                        showMovedDetail(occurrence)
                        return@let
                    }
                    val course = snapshot.courses.firstOrNull { it.id == occurrence.id } ?: return@let
                    wiring.pendingEditCourse = course
                    wiring.pendingAddCourseSeed = null
                    wiring.pendingEditWeek = null
                    val siblings = snapshot.courses.filter { it.name == course.name }
                    wiring.pendingEditGroup = if (siblings.isEmpty()) {
                        null
                    } else {
                        com.mutx163.qingyu.pages.course.CourseGroup(
                            name = course.name,
                            courses = siblings,
                        )
                    }
                    onOpenPage("d1.addCourse")
                }

                MonthAgendaKind.EXAM -> row.exam?.let { exam ->
                    wiring.pendingEditExam = exam
                    onOpenPage("d3.addExam")
                }

                MonthAgendaKind.SCHEDULE -> row.schedule?.let { instance ->
                    wiring.clearScheduleIntent()
                    wiring.pendingScheduleEdit = ScheduleItemBridge.toUiData(instance.item)
                    wiring.pendingScheduleOccurrenceDate =
                        instance.date.toLocalDate().toString()
                    onOpenPage("d2.addSchedule")
                }
            }
        },
        homeTitleStyle = appSettings.homeTitleStyle,
        homeMenuStyle = appSettings.homeMenuStyle,
        profileName = TimetableHostLogic.resolveProfileName(
            profiles = snapshot.profiles,
            activeProfileId = snapshot.activeProfileId,
        ),
        // 月视图「更多」菜单与周/日视图同源：读用户存档的 homeGridMenuActions
        // （`homeTopMenuItems` 会做清洗 + 动作白名单 + 空表回退默认八项）。
        // 2026-11-10 前这里传的是死表 `TimetableMenuDefaults.entries()`，
        // 于是用户自定义的八宫格在月视图不生效、三个首页视图出现两套菜单。
        homeMenuItems = homeTopMenuItems(appSettings),
        embedded = monthEmbedded,
        onMonthLabelChanged = onMonthLabelChanged ?: {},
        onSelectedDateChanged = { date ->
            if (date != null) wiring.homeMonthDate = date.toLocalDate()
            moveDate = date?.toLocalDate() ?: LocalDate.now()
            onMonthSelectedDateChanged?.invoke(date)
        },
        // 「添加课程」要带当前浏览周与今天星期几（Dart `openCourseForm`，
        // `timetable_screen.dart:1745-1752`）；其余项按「页面映射 ∪ 弹层动作」分流。
        // 2026-11-10：月/日视图补上动作通道，与周视图同一判别 —— 只查页面映射会让
        // 用户排进八宫格的「课程重新配色 / 分享课表」在这里点了没反应。
        onHomeMenuSelect = { id ->
            when {
                id == HomeMenuNavModel.ACTION_DAY_MOVE -> openDayMove(moveDate)
                id == HomeMenuNavModel.ACTION_COURSE_RECOLOR -> showRecolorSheet = true
                id == HomeMenuNavModel.ACTION_SHARE_TIMETABLE ->
                    wiring.shareCurrentWeekImage(recolorContext)
                else -> shellTimetableMenuPageId(id)?.let { target ->
                    if (target == "d1.addCourse") wiring.seedAddCourseFromMenu(snapshot.currentWeek)
                    onOpenPage(target)
                }
            }
        },
    )
}

@Composable
internal fun DayShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit,
    dayOverlay: DayViewOverlayBinding?,
) {
    val showMovedDetail = rememberMovedDetail()
    val recolorContext = LocalContext.current
    val appSnackbar = LocalAppSnackbar.current
    val weatherProvider = wiring.weather
    val repository = wiring.timetable
    var snapshot by remember(repository) { mutableStateOf(repository.snapshot) }
    DisposableEffect(repository) {
        val subscription = repository.observe { snapshot = it }
        onDispose { subscription.close() }
    }
    val openDayMove = com.mutx163.qingyu.app.rememberDayMoveLauncher(repository, snapshot) {
        wiring.holiday.customHolidaysOrNull().orEmpty()
    }
    // 设置存储没有变更通道：读壳的变更序号，回到主屏时才重读一次盘
    // （详见 `ShellWiring.settingsRevision`；也供下面的「上次看的是哪天」用）。
    //
    // 2026-11-03：作为首页展开层时，宿主（`TimetableWithCourseActions`）已经
    // 解析过同一份设置，经 `DayViewOverlayBinding.settingsModel` 传下来；
    // 这里直接用，不再重复 MiniJson 解析 + 80+ 键 fromJson（那是展开首帧的固定成本）。
    // 独立页面 / 页面索引进入时没有宿主可借，仍按旧路径自己 load()。
    val appSettings = dayOverlay?.settingsModel
        ?: remember(wiring.settingsRevision) { wiring.settingsModel.load() }
    // 八宫格里的「弹层动作」：与月/周视图同一判别（见上面月视图同一段注释）。
    var showRecolorSheet by remember { mutableStateOf(false) }
    ShellRecolorSheet(repository, showRecolorSheet) { showRecolorSheet = false }
    // ── 首页壁纸 / 材质 / 顶栏墨色（2026-11-01）──
    // 与周视图同一条推导（`rememberHomeBackdropChrome` 是唯一出口）：
    // 不接这一层时，日视图是一块不透明主题底 —— 用户在周视图看到的壁纸与玻璃
    // 一带到日视图就没了。判据、快照、降级全在那一份里，这里只往下透传。
    val homeChrome = rememberHomeBackdropChrome(appSettings)
    // 情侣课表叠加（B1 · 2026-11-06）：绑定不在仓储里，读一次键值存储拼 overlay。
    // `wiring.coupleOverlayRevision` 进 remember 键——情侣页改颜色/周偏移退出时自增，
    // 这里才重读；`snapshot` 也进键（云同步恢复会换整份档案，对方课跟着变）。
    // null = 没绑定/没对方档，装配层按「不叠加」走旧路径，行为不变。
    val coupleOverlayRevision = wiring.coupleOverlayRevision
    val partnerOverlay = remember(coupleOverlayRevision, snapshot) {
        CoupleOverlaySource.load(repository)
    }
    // 「回今日」浮钮与列表底部的避让：按玻璃坞药丸的真实占用算（见 `HomeFloatingMetrics`）。
    val floatingInsets = rememberHomeFloatingInsets(appSettings)
    // 「点星期栏某一天」是**单次意图**：`ShellWiring.onOpenDay` 写进
    // `pendingDayViewDayOfWeek`，这里读一次就清。读完不清会让下一次从底栏或
    // 菜单进日视图时沿用上一次点的那天。
    //
    // 作为首页展开层（`dayOverlay != null`）时**不消费**这个意图：窗口里的
    // 初始日由首页宿主当下的选中日直接给（同一个值，但不必借道单次意图，
    // 否则关掉日视图再开时会拿到已清空的值）。
    val dayIntent = remember(dayOverlay) {
        if (dayOverlay == null) wiring.consumeDayViewDayOfWeek() else null
    }
    var moveDate by remember(snapshot.activeProfileId) {
        mutableStateOf(
            TimetableDateLogic.dateForWeekDay(
                snapshot.settings.semesterStartDate?.toLocalDate(),
                dayOverlay?.initialWeek ?: snapshot.currentWeek.coerceAtLeast(1),
                dayOverlay?.initialDayOfWeek ?: dayIntent ?: appSettings.timetableLastViewedDayOfWeek,
            ) ?: LocalDate.now(),
        )
    }
    // 翻页停稳后把「看的是哪一天」写回存档（Dart `persistHomeViewState` 的日那半边）。
    // 不写它会有两个可感知的后果：① 从底栏再进日视图回到今天而不是上次看的那天；
    // ② 外观编辑页的日预览按这个键取日期，会停在旧值上（用户 2026-11-02 实报
    // 「我滑到其他天，点外观编辑却显示另一天」）。
    // 写盘离开主线程并串行：`saveSettingsPatchToActiveProfile` 会重编码整份档案 JSON。
    val dayPersistScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.IO) }
    val dayPersistMutex = remember { Mutex() }
    val displayPrefs = remember(appSettings) {
        TimetableHostDisplayPrefs.fromSettings(appSettings)
    }
    val visibleDays = remember(displayPrefs.hideWeekends) {
        TimetableHostLogic.visibleDayNumbers(displayPrefs.hideWeekends)
    }
    // 天气 provider 不是 Compose 可观察的（`addListener` 那套）：用计数把
    // 「预报到了 / 城市变了」转成重组；日卡天气行是否真的出现还由
    // `weatherShowOnDayCard` 决定（`DayViewWeather.lineProvider` 内判定）。
    var weatherTick by remember(weatherProvider) { mutableIntStateOf(0) }
    DisposableEffect(weatherProvider) {
        // 退订必须用**同一个** lambda 引用，否则监听器会漏在 provider 里。
        val listener: () -> Unit = { weatherTick += 1 }
        weatherProvider.addListener(listener)
        onDispose { weatherProvider.removeListener(listener) }
    }
    val weatherOf = remember(weatherTick, appSettings.weatherShowOnDayCard) {
        DayViewWeather.lineProvider(appSettings, weatherProvider)
    }
    // 课卡「备注」胶囊：Dart 打开的是**单节备注弹层**（`showCourseNoteSheet`），
    // 不是课程编辑表单；这里用弹层状态承载，弹层由页面外的 `CourseNoteSheet` 渲染。
    var noteTarget by remember { mutableStateOf<Pair<Course, Int>?>(null) }
    val shellContext = LocalContext.current
    val taskController = remember(repository) { TaskListController(repository) }
    val nextDeadline = rememberNextTaskDeadline(repository.tasks)
    Box(modifier = Modifier.fillMaxSize()) {
    // 日视图分支**只取一次钟**：上面「今天在哪一周」按 `today` 现算，下面装配器按 `now`
    // 判「今天/进行中/考试过期」。两处各自 `now()` 时跨零点一瞬会出现周次与「今天」错位
    //（例如 00:00:00 前取到周次、00:00:01 后取到日期）。
    val dayViewNow = LocalDateTime.now()
    DayViewPage(
        summaryModifier = dayOverlay?.summaryModifier ?: Modifier,
        // 日卡天气行挂载后补一次「过期就刷」（页面内部 LaunchedEffect → IO → ensureFresh）。
        // Dart 是每张天气行 addPostFrameCallback 里调（`day_course_weather_row.dart:72-80`），
        // 一屏多卡各调也只有第一次可能真发请求（provider 内部单飞 + 3h TTL + 15min 退避）。
        weatherProvider = weatherProvider,
        initialWeek = dayOverlay?.initialWeek ?: snapshot.currentWeek.coerceAtLeast(1),
        // 有显式意图（点星期栏某天）就用它；否则回到**上次看的那一天**，与 Dart
        // `_restoreViewStateFromProvider`（`timetable_screen.dart:862-890`）同口径。
        // 不能回落「今天」：从底栏再进日视图会跳回今天，与外观编辑页的预览
        //（按同一个键取日期）对不上（2026-11-02 用户实报）。
        initialDayOfWeek = dayOverlay?.initialDayOfWeek
            ?: (dayIntent ?: appSettings.timetableLastViewedDayOfWeek),
        visibleDays = visibleDays,
        // 学期周数必须下传：页面默认 30 周，不传就能翻到学期之外。
        totalWeeks = snapshot.settings.semesterWeekCount,
        // ── 顶部星期条（2026-10-31 审核 P1-1）：日期、今天标记、考试/日程圆点、
        // 点某天换日、点周次开选择器都要这三样数据。不传时页面只能整条不画。
        semesterStartDate = snapshot.settings.semesterStartDate?.toLocalDate(),
        // 「今天在哪一周」必须按开学日**现算**，不能传 `snapshot.currentWeek`——
        // 那个值每次翻页都会被写成「正在浏览的周」，于是「回今日」会跳回浏览周
        // （P1：回不到今天）。学期没配 / 今天不在学期内时传 null，页面按同一判据
        // 算不出就不该乱跳（Dart `_resolveCurrentSemesterWeek` / `_canNavigateDayViewToToday`）。
        realCurrentWeek = TimetableDateLogic.currentSemesterWeek(
            semesterStart = snapshot.settings.semesterStartDate?.toLocalDate(),
            totalWeeks = snapshot.settings.semesterWeekCount,
            today = dayViewNow.toLocalDate(),
        ),
        weekdayStyle = TimetableStyleMapping.weekViewStyle(appSettings),
        // 「课卡显示冲突角标」开关（Dart `showConflictBadgeOnTimetable`）。
        showConflictBadge = appSettings.showConflictBadgeOnTimetable,
        // 冲突课卡压淡：与周视图共用一个设置键（`WeekViewStyle.conflictCourseOpacity`
        // 从同一份存档映射），日视图此前没接这条。
        conflictCourseOpacity = appSettings.timetableConflictCourseOpacity.toFloat(),
        // 日视图课程卡是否按课程颜色上色（设置「日视图课程卡片颜色」）。
        useCourseColors = appSettings.dayViewUseCourseColor,
        // ── 作为首页展开层时：顶栏 / 星期栏由首页画（周视图那条共享玻璃带），
        // 日视图只画正文；正文从 homePager 的顶栏高度开始，避免两套壳重叠。
        showTopBar = dayOverlay == null,
        showWeekdayHeader = dayOverlay == null,
        contentTopInset = dayOverlay?.contentTopInset,
        // 首页星期栏点另一天：日视图 pager 跟着走（窗口常驻，不能靠 initial* 重开一页）。
        requestedWeek = dayOverlay?.requestedWeek,
        requestedDayOfWeek = dayOverlay?.requestedDayOfWeek,
        hasExamOnDate = { date ->
            repository.exams.any { exam ->
                CourseTask.dateOnly(exam.dateTime).toLocalDate() == date
            }
        },
        hasScheduleOnDate = { date ->
            snapshot.scheduleItems.any { item -> item.occursOn(date.atStartOfDay()) }
        },
        homeTitleStyle = appSettings.homeTitleStyle,
        homeMenuStyle = appSettings.homeMenuStyle,
        profileName = TimetableHostLogic.resolveProfileName(
            profiles = snapshot.profiles,
            activeProfileId = snapshot.activeProfileId,
        ),
        homeMenuItems = homeTopMenuItems(appSettings),
        // 「添加课程」要带当前浏览周与今天星期几（Dart `openCourseForm`，
        // `timetable_screen.dart:1745-1752`）；其余项按「页面映射 ∪ 弹层动作」分流。
        // 2026-11-10：月/日视图补上动作通道，与周视图同一判别 —— 只查页面映射会让
        // 用户排进八宫格的「课程重新配色 / 分享课表」在这里点了没反应。
        onHomeMenuSelect = { id ->
            when {
                id == HomeMenuNavModel.ACTION_DAY_MOVE -> openDayMove(moveDate)
                id == HomeMenuNavModel.ACTION_COURSE_RECOLOR -> showRecolorSheet = true
                id == HomeMenuNavModel.ACTION_SHARE_TIMETABLE ->
                    wiring.shareCurrentWeekImage(recolorContext)
                else -> shellTimetableMenuPageId(id)?.let { target ->
                    if (target == "d1.addCourse") wiring.seedAddCourseFromMenu(snapshot.currentWeek)
                    onOpenPage(target)
                }
            }
        },
        // 壁纸层 + 材质快照 + 顶栏墨色（与周视图同一个推导出口）。
        backdrop = homeChrome.backdrop,
        chromeInk = homeChrome.chromeInk,
        // 星期栏 / 空态压在壁纸上的字色（2026-11-01）。
        wallpaperBands = homeChrome.bands,
        material = homeChrome.material,
        // 纯壁纸存在信号（不与材质开关相与）：卡片墨色的页底回退只认它。
        hasWallpaper = homeChrome.hasBackdrop,
        hasBackdrop = homeChrome.hasBackdrop,
        pageColorArgb = homeChrome.pageColorArgb,
        // 浮钮与列表的底部避让（玻璃坞形态按药丸占用算，见 HomeFloatingMetrics）。
        floatingButtonBottomInset = floatingInsets.buttonBottom,
        contentBottomInset = floatingInsets.contentBottom,
        // 数据装配**只在模型层一份**（`DayViewDataAssembler` + `dayViewPageDataOf`）。
        // 旧写法在壳里手拼 `DayViewPageData`：日程条目不构造、日程计数写死成 0、
        // 日期标题自造中文（「第 N 周 · 周X」）、考试与待办全丢。
        dataProvider = { week, dayOfWeek ->
            dayViewPageDataOf(
                DayViewDataAssembler.build(
                    week = week,
                    dayOfWeek = dayOfWeek,
                    courses = snapshot.scheduledCourses,
                    settings = snapshot.settings,
                    currentWeek = snapshot.currentWeek,
                    // 与上面 `realCurrentWeek` 同一次取钟，杜绝跨零点错位。
                    now = dayViewNow,
                    scheduleItems = snapshot.scheduleItems,
                    exams = repository.exams,
                    tasks = repository.tasks,
                    showNonCurrentWeekCourses =
                        appSettings.timetableShowNonCurrentWeekCourses,
                    // 日卡天气行：取数器带当前页的 week，停课周整行不挂
                    //（Dart `day_view_course_agenda_card_variants.dart:166-169`）。
                    weatherOf = weatherOf?.let { resolve ->
                        { date, course -> resolve(week, date, course) }
                    },
                    // 预报还没到（开关开着 + 已选城市 + 未失败 + state == LOADING）：
                    // 日卡天气行画 10dp 小圈并占住那一行的高度，到货后换文字。
                    // 用 provider 的公开判据 `isLoadingWeather`，不读它内部；
                    // 失败时该判据为 false，所以失败不会留下一直转的圈。
                    weatherAwaiting = appSettings.weatherShowOnDayCard &&
                        weatherProvider.isLoadingWeather,
                    // 情侣课表叠加（B1 · 2026-11-06）：TA 课追加进当天议程并带
                    // 「TA的课」徽标（`DayViewCourseCard` 的渲染已就位）。null =
                    // 未绑定，装配层走旧路径。外观编辑页预览（独立调用点）不传它，
                    // 预览不受绑定影响——与发布版一致。
                    partnerOverlay = partnerOverlay,
                ),
            )
        },
        // 仓储、叠加课表、天气和作业截止状态变化时重新装配。
        // ⚠ 2026-11-07：天气也必须算进来。`weatherTick` 不参与的话，页面首次组合时
        // 预报还没到，`weatherLines` 就会一直空着（"今天那页刷过"、别的天永远没有，
        // 用户看到的就是"只有今天有天气"）。
        dataVersion = Triple(snapshot, coupleOverlayRevision, weatherTick to nextDeadline),
        onCloseToWeekView = dayOverlay?.onRequestClose ?: onBack,
        // 待办带里「关联课程」的名字与颜色（Dart `provider.getCourseForTask`）。
        courseResolver = { task ->
            snapshot.courses.firstOrNull { it.id == task.courseId }
        },
        onOpenCourse = open@{ courseId ->
            val occurrence = snapshot.scheduledCourses.firstOrNull { it.id == courseId }
                ?: partnerOverlay?.partnerCourses?.firstOrNull { it.id == courseId }
            if (occurrence?.dayMove != null) {
                showMovedDetail(occurrence)
                return@open
            }
            val target = snapshot.courses.firstOrNull { it.id == courseId }
            wiring.pendingEditCourse = target
            wiring.pendingAddCourseSeed = null
            // 这一路是「从周视图看这门课」，不带来源周次（Dart 同款调用不传 initialWeek）。
            // 清空是防止上一条「作业 → 查看课程」留下的周次串到这一次打开里。
            wiring.pendingEditWeek = null
            // 整组上下文：Dart `courseForm(courseGroup: provider.courseGroupForCourse(course), ...)`
            //（同名课次编为一组），丢了它「改名 / 删整组」会退化成只改这一节。
            val siblings = target?.let { picked ->
                snapshot.courses.filter { it.name == picked.name }
            }
            wiring.pendingEditGroup = if (target == null || siblings.isNullOrEmpty()) {
                null
            } else {
                com.mutx163.qingyu.pages.course.CourseGroup(
                    name = target.name,
                    courses = siblings,
                )
            }
            onOpenPage("d1.addCourse")
        },
        // 日程卡 / 考试卡：Dart 分别去日程编辑页与考试列表页。壳里两条路都通，
        // 接上就不再有「卡片点了没反应」（不传回调时页面会直接把入口藏起来）。
        onOpenSchedule = { scheduleId, occurrenceDate ->
            val item = snapshot.scheduleItems.firstOrNull { it.id == scheduleId }
            if (item == null) {
                onOpenPage("d2.scheduleList")
            } else {
                wiring.clearScheduleIntent()
                wiring.pendingScheduleEdit = ScheduleItemBridge.toUiData(item)
                // 跨天重复日程要带上是哪一天的那一次（Dart `occurrenceDate`，
                // 与周网格点日程卡同一条口径）。
                wiring.pendingScheduleOccurrenceDate =
                    occurrenceDate?.toLocalDate()?.toString()
                onOpenPage("d2.addSchedule")
            }
        },
        // 考试卡：Dart `examForm(exam: exam)`——直接开**这一场考试**的编辑页，
        // 不是考试列表（2026-10-31 审核 P1-4）。
        onOpenExam = { examId ->
            val exam = repository.exams.firstOrNull { it.id == examId }
            if (exam == null) {
                onOpenPage("d3.examList")
            } else {
                wiring.pendingEditExam = exam
                onOpenPage("d3.addExam")
            }
        },
        // 课卡「备注」：单节备注弹层（Dart `showCourseNoteSheet(course:, week:)`）。
        onOpenCourseNotes = { courseId, week ->
            val course = snapshot.courses.firstOrNull { it.id == courseId }
            if (course != null) noteTarget = course to week
        },
        // 课卡「作业」：带课程 + **当前查看周**进作业表单（Dart `initialWeek: week`）。
        onOpenCourseTask = { courseId, week ->
            val course = snapshot.courses.firstOrNull { it.id == courseId }
            wiring.pendingTaskForEdit = null
            wiring.pendingTaskCourse = course
            wiring.pendingTaskWeek = if (course == null) null else week
            onOpenPage("d2.addTask")
        },
        // 待办行 → 编辑表单。
        onOpenTask = { task ->
            wiring.pendingTaskForEdit = task
            wiring.pendingTaskCourse = null
            wiring.pendingTaskWeek = null
            onOpenPage("d2.addTask")
        },
        // 勾选待办：落盘失败会抛错，必须报出来（Dart `toggleTaskFromBand` 同口径），
        // 否则勾选框弹回去、用户零提示（2026-10-31 审核 P1-9）。
        onToggleTask = { task ->
            runCatching { taskController.toggleTask(task) }
                .onFailure {
                    appSnackbar.show(DayViewStrings.saveFailed.text)
                }
        },
        // 「还有 N 项逾期 ›」→ 任务清单（Dart `pushHomeMenuPage(context, homePage('taskListPage'))`）。
        onViewAllOverdue = { onOpenPage("d2.taskList") },
        // 翻页落定后做两件事：
        // ① 把仓储当前周同步过去 —— 否则退出日视图回到周视图还停在老周
        //   （Dart `settlePage` → `jumpToWeek(animatePage:false)` 同义）；
        // ② 把「看的是哪一天」写回存档 —— Dart `persistHomeViewState(mode:, dayOfWeek:)`
        //   同口径。外观编辑页的日预览与下次进入日视图的初始日都读这个键。
        //   只在真的变了才写（首帧停稳也会上报一次），写盘在 IO 上串行。
        onPageChanged = { week, dayOfWeek ->
            moveDate = TimetableDateLogic.dateForWeekDay(
                snapshot.settings.semesterStartDate?.toLocalDate(), week, dayOfWeek,
            ) ?: LocalDate.now()
            if (snapshot.currentWeek != week) repository.setCurrentWeek(week)
            // 作为首页展开层时，翻到哪一天要立刻回写首页（星期栏高亮、收起后的
            // 落点都读它）。独立路由时 dayOverlay 为 null，不额外绕路。
            dayOverlay?.onPageChanged?.invoke(week, dayOfWeek)
            val operation = ReportActionTrail.currentOperation()
            ReportActionTrail.action("day_state", "c3.day", "callback", "invoked")
            dayPersistScope.launch {
                dayPersistMutex.withLock {
                    runCatching {
                        if (
                            wiring.settingsModel.load().timetableLastViewedDayOfWeek !=
                            dayOfWeek
                        ) {
                            wiring.settingsModel.saveLastViewedDayOfWeek(dayOfWeek)
                            ReportActionTrail.action("persist_day", "c3.day", "result", "saved", operation = operation)
                            if (com.mutx163.qingyu.infra.AppLogStore.isReportRecordingActive()) {
                                val matched = wiring.settingsModel.load().timetableLastViewedDayOfWeek == dayOfWeek
                                ReportActionTrail.action("persist_day", "c3.day", "readback", if (matched) "matched" else "failed", operation = operation)
                            }
                        } else {
                            ReportActionTrail.action("persist_day", "c3.day", "result", "already_current", operation = operation)
                        }
                    }.onFailure {
                        ReportActionTrail.action("persist_day", pageId = "c3.day", phase = "result", result = "failed", detail = it::class.java.simpleName, operation = operation)
                        Log.w("home-day-view", "persist last viewed day failed", it)
                    }
                }
            }
        },
    )
    // 单节备注弹层（Dart 日课卡「备注」胶囊的落点）。
    val editingNotes = noteTarget
    CourseNoteSheet(
        show = editingNotes != null,
        course = editingNotes?.first,
        week = editingNotes?.second ?: snapshot.currentWeek,
        readOnly = false,
        onDismiss = { noteTarget = null },
        onSave = { wholeNote, sessionNote ->
            val target = noteTarget
            noteTarget = null
            if (target != null) {
                runCatching {
                    CourseActionDispatcher.saveCourseNotes(
                        port = repository,
                        courseId = target.first.id,
                        week = target.second,
                        wholeNote = wholeNote,
                        sessionNoteText = sessionNote,
                    )
                }.onFailure {
                    appSnackbar.show(DayViewStrings.saveFailed.text)
                }
            }
        },
    )
    }
}
