package com.mutx163.qingyu.pages.statistics

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.mutx163.qingyu.WeeklyReportScheduler
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.app.WeeklyReportScheduleLogic
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.pages.ShellWiring
import com.mutx163.qingyu.pages.course.CourseGroup
import com.mutx163.qingyu.pages.statistics.charts.StatisticsExportContent
import com.mutx163.qingyu.pages.statistics.charts.StatisticsExportSheet
import java.time.LocalDateTime

@Composable
internal fun StatisticsShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit,
) {
    val appSnackbar = LocalAppSnackbar.current
    val context = LocalContext.current
    val repository = wiring.timetable
    var snapshot by remember(repository) { mutableStateOf(repository.snapshot) }
    DisposableEffect(repository) {
        val subscription = repository.observe { snapshot = it }
        onDispose { subscription.close() }
    }
    // 壳内局部状态：分段（学期/周）与周视图选中的周。
    var semesterView by remember { mutableStateOf(true) }
    var selectedWeek by remember { mutableStateOf<Int?>(null) }
    // 导出模块选择弹层开关（2026-11-10 审核项 #6）：点分享先选模块、再按勾选渲染长图，
    // 与发布版 `course_statistics_screen.dart:37-70` 的「先弹 export sheet 再导出」同流程。
    var showExportSheet by remember { mutableStateOf(false) }
    // P0-a（切页首帧减负）：统计主页**只用 home**，不再调 `StatisticsFeed.feed(...)`
    // ——feed 会连 `session` 一起装配（`StatisticsFeed.kt:289-315`，对每门课跑
    // `CourseSessionStatsCalculator` 遍历整学期），对主页纯属白算；session 明细是
    // `e.session` 页才用。这里只算 home，首帧不再背那坨同步 CPU。行为不变（同源）。
    // 入参只换装一次：homeState 与导出时的排行读数共用同一份 `Input`，两处不会各算一套。
    val feedInput = remember(snapshot) { StatisticsFeed.Input.fromSnapshot(snapshot) }
    val homeState = remember(feedInput, semesterView, selectedWeek) {
        StatisticsFeed.homeViewState(
            input = feedInput,
            now = LocalDateTime.now(),
            selectedWeek = selectedWeek,
            semesterView = semesterView,
        )
    }
    CourseStatisticsPage(
        viewState = homeState,
        onBack = onBack,
        // tab 0 = 学期视图（`CourseStatisticsPage.kt:170` `selectedTabIndex == 0 && semester != null`）
        onTabSelected = { index -> semesterView = index == 0 },
        onOpenSettings = { onOpenPage("e.statisticsSettings") },
        // 2026-11-10（审核项 #6）：分享先弹「导出模块」弹层，选完再按勾选渲染长图
        // （发布版 `course_statistics_screen.dart:37-70` → `showStatisticsExportSheet`）。
        // 弹层显隐与确认都在本分支内，页面签名不动。
        onOpenShare = { showExportSheet = true },
        onWeekChanged = { week -> selectedWeek = week },
        onOpenAnalysis = { module ->
            wiring.pendingAnalysisModule = module
            onOpenPage("e.analysis")
        },
        onOpenSessions = { onOpenPage("e.session") },
    )

    // 导出模块选择弹层（常驻组合：show 只驱动显隐，关闭时官方退场动画才能播完）。
    // 学期内容为空（无课/空态）时分享按钮本来就不出现，这里再判一次是为了
    // 类型上拿到非空 `SemesterContent`，不靠 `!!`。
    val exportSemester = homeState.semester
    if (exportSemester != null) {
        StatisticsExportSheet(
            show = showExportSheet,
            hasAchievements = exportSemester.achievements.isNotEmpty(),
            hasStories = exportSemester.stories.isNotEmpty(),
            dark = isSystemInDarkTheme(),
            onDismissRequest = { showExportSheet = false },
            onConfirm = { options ->
                showExportSheet = false
                // 排行不在主页的学期内容块里（那是深度分析页的内容），按同一份
                // `feedInput` 现算：行序、课时都出自同一条统计口径
                // （`StatisticsAnalysisModel.analysisViewState(RANKING, …)`）。
                val rankingRows = StatisticsAnalysisModel.analysisViewState(
                    module = StatisticsAnalysisModule.RANKING,
                    courses = feedInput.courses,
                    currentWeek = homeState.currentWeek,
                    semesterWeekCount = homeState.semesterWeekCount,
                    hasOtherProfiles = feedInput.hasOtherProfiles,
                    activeProfileName = feedInput.activeProfileName,
                ).rankingRows
                shareStatisticsExport(
                    context = context,
                    options = options,
                    content = StatisticsExportContent(
                        semester = exportSemester,
                        rankingRows = rankingRows,
                    ),
                    // 正文仍由 `StatisticsShareText` 用同一份 homeState 拼：
                    // 图与文本降级路径的字同源，不会出现「图里一套、文字里一套」。
                    text = StatisticsShareText.build(homeState),
                    subject = StatisticsShareText.subject(),
                    notify = appSnackbar::show,
                )
            },
        )
    }
}

@Composable
internal fun StatisticsSettingsShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
) {
    StatisticsSettingsPage(
        viewState = StatisticsSettingsLogic.buildViewState(
            // 走 `WeeklyReportScheduler.isEnabled`（本次新加的公开读访问器）——
            // **不复制 prefs 键名**：键名是 private，复制会形成一份无守卫的隐式契约，
            // 哪天那边改了键名或默认值，这里会静默读成 false（用户开着、界面显示关着）。
            weeklyReportEnabled = WeeklyReportScheduler.isEnabled(wiring.context),
            now = LocalDateTime.now(),
        ),
        onBack = onBack,
        // `scheduleNext` 要的四个参数由 `WeeklyReportScheduleLogic` 算（纯逻辑，JVM 可测）：
        // 触发时刻逐字对齐 Dart `weekly_report_service.dart:23-34`（**每周日 21:00**，
        // 「已到点」也算已到点、顺延一周）；标题/正文对齐 `:36` / `:38-71`。
        // 统计数字**不重算**——复用已交付的 `statistics/StatisticsService`。
        //
        // 顺序与补偿都在 `WeeklyReportToggleLogic.applyToggle`（纯逻辑、L0 直测）：
        // 先查通知可达性 → 不可达拒绝打开（不写任何状态）→ 先调度成功再写 settings →
        // settings 写失败用开头算好的同一组值补偿回写。这里只注入真实副作用，**不重排顺序**。
        onWeeklyReportToggle = { enabled ->
            WeeklyReportToggleLogic.applyToggle(
                enabled = enabled,
                plan = {
                    val now = LocalDateTime.now()
                    val snap = wiring.timetable.snapshot
                    WeeklyReportToggleLogic.Plan(
                        fireAtMillis = WeeklyReportScheduleLogic.nextFireAtMillis(now),
                        title = WeeklyReportScheduleLogic.buildTitle(),
                        body = WeeklyReportScheduleLogic.buildBody(
                            courses = snap.courses,
                            currentWeek = snap.currentWeek,
                            semesterWeekCount = snap.settings.semesterWeekCount,
                        ),
                    )
                },
                canDeliver = { WeeklyReportScheduler.canDeliver(wiring.context) },
                scheduleNext = { planned ->
                    WeeklyReportScheduler.scheduleNext(
                        context = wiring.context,
                        enabled = true,
                        fireAtMillis = planned.fireAtMillis,
                        title = planned.title,
                        body = planned.body,
                    )
                },
                cancel = { WeeklyReportScheduler.cancel(wiring.context) },
                // 开关值同时写 settings，否则备份/导出永远读到旧的 false。
                // settings 已是唯一真源（见 TimetableStore）。
                //
                // 2026-11-06 返工①（hy 首查+交叉复核坐实）：writeRawSettingsPatch
                // 返回 Boolean、false = 底层抛错（TimetableRepository:464-484 内部
                // catch），原先直接把 Boolean 当 Unit 丢掉 ⇒ 写失败无声吞掉，
                // WeeklyReportToggleLogic 的两条补偿（挂 catch(Throwable)）永不执行
                // ⇒ pref=开、settings 真源=关的假开关。现在**写失败必须抛**
                // （同仓先例 LanTransferSettingsStore.kt:48-52）：逻辑层 catch 后
                // 撤闹钟（开）/补偿回写（关）再 rethrow，页面 catch 回滚 UI。
                // 接线由 WeeklyReportShellWiringGuardTest 钉住。
                writeSettings = { value ->
                    if (!wiring.timetable.writeRawSettingsPatch(mapOf("weeklyReportEnabled" to value))) {
                        throw IllegalStateException("weekly_report_settings_write_failed")
                    }
                },
            )
        },
    )
}

@Composable
internal fun AnalysisShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit,
) {
    val repository = wiring.timetable
    var snapshot by remember(repository) { mutableStateOf(repository.snapshot) }
    DisposableEffect(repository) {
        val subscription = repository.observe { snapshot = it }
        onDispose { subscription.close() }
    }
    val feedState = remember(snapshot) {
        StatisticsFeed.feed(
            input = StatisticsFeed.Input.fromSnapshot(snapshot),
            now = LocalDateTime.now(),
        )
    }
    StatisticsAnalysisPage(
        // 六张卡的真实读数由模型层算（`StatisticsAnalysisModel.analysisViewState`），
        // 这里只把快照/课表换装进去。原先前端只喂 module 与 courseCount，其余参数
        // 全是默认空表 ⇒ 六张卡恒空（P0）。对比卡要的其余课表逐份带进去。
        viewState = StatisticsAnalysisModel.analysisViewState(
            module = wiring.pendingAnalysisModule,
            courses = snapshot.courses,
            currentWeek = snapshot.currentWeek,
            semesterWeekCount = snapshot.settings.semesterWeekCount,
            hasOtherProfiles = feedState.hasOtherProfiles,
            activeProfileName = snapshot.profiles
                .firstOrNull { it.id == snapshot.activeProfileId }
                ?.name
                ?: snapshot.profiles.firstOrNull()?.name.orEmpty(),
            otherProfiles = snapshot.profiles
                .filter { it.id != snapshot.activeProfileId }
                .map { profile ->
                    StatisticsAnalysisModel.ProfileAnalysisInput(
                        name = profile.name,
                        courses = profile.courses,
                        currentWeek = profile.currentWeek.toInt(),
                        semesterWeekCount = profile.settings.semesterWeekCount,
                    )
                },
        ),
        onBack = onBack,
        // 点排行里的课名 → 课程编辑页（Dart `statistics_analysis_screen.dart:190`
        // `_openCourseEdit`：按课名取第一门 + 同名整组，找不到就静默不动作）。
        // 可点性由渲染层按 `rankingOpenableNames` 逐行判定，这里只负责落点。
        onOpenCourse = { courseName ->
            StatisticsRankingLinkModel.resolve(snapshot.courses, courseName)?.let { link ->
                wiring.pendingEditCourse = link.course
                wiring.pendingAddCourseSeed = null
                // 排行这一路不带来源周次：不清会把上一次加课的周次串进来。
                wiring.pendingEditWeek = null
                // 必须带同名整组，否则保存时「改名 / 删整组」会退化成只改这一节。
                wiring.pendingEditGroup = com.mutx163.qingyu.pages.course.CourseGroup(
                    name = link.courseName,
                    courses = link.groupCourses,
                )
                onOpenPage("d1.addCourse")
            }
        },
    )
}

@Composable
internal fun SessionShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
) {
    val repository = wiring.timetable
    var snapshot by remember(repository) { mutableStateOf(repository.snapshot) }
    DisposableEffect(repository) {
        val subscription = repository.observe { snapshot = it }
        onDispose { subscription.close() }
    }
    var selectedCourse by remember { mutableStateOf<String?>(null) }
    val feedState = remember(snapshot, selectedCourse) {
        StatisticsFeed.feed(
            input = StatisticsFeed.Input.fromSnapshot(snapshot),
            now = LocalDateTime.now(),
            previousSelection = selectedCourse,
        )
    }
    StatisticsSessionPage(
        viewState = feedState.session,
        onBack = onBack,
        onSelectCourse = { name -> selectedCourse = name },
    )
}
