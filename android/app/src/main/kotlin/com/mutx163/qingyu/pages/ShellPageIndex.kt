package com.mutx163.qingyu.pages

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.app.DiagnosticsLogHost
import com.mutx163.qingyu.app.DiagnosticsSettingsHost
import com.mutx163.qingyu.app.FirstRunAppearanceHost
import com.mutx163.qingyu.app.GlassDockEditorHost
import com.mutx163.qingyu.app.HomeMenuEditorHost
import com.mutx163.qingyu.app.HomeNavigationHost
import com.mutx163.qingyu.app.HomeWidgetHost
import com.mutx163.qingyu.app.IcsExportHost
import com.mutx163.qingyu.app.LiveDisplayHost
import com.mutx163.qingyu.app.LiveReminderTimingHost
import com.mutx163.qingyu.app.LiveSelfCheckHost
import com.mutx163.qingyu.app.LiveSettingsPageHost
import com.mutx163.qingyu.app.LiveTestingFixtureHost
import com.mutx163.qingyu.app.MemoryStatsHost
import com.mutx163.qingyu.app.PerfReportHost
import com.mutx163.qingyu.app.ScheduleDateRuleHost
import com.mutx163.qingyu.app.SettingsHolidayAdvancedHost
import com.mutx163.qingyu.app.SettingsHolidayHost
import com.mutx163.qingyu.app.SettingsHost
import com.mutx163.qingyu.app.SettingsSemesterHost
import com.mutx163.qingyu.app.TimeSchemeManagementHost
import com.mutx163.qingyu.app.TimetablePageSettingsHost
import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.app.WeatherSettingsHost
import com.mutx163.qingyu.components.LocalQingyuPageIsRootEntry
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import com.mutx163.qingyu.components.settingsPaneWidth
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.about.AboutStaticPage
import com.mutx163.qingyu.pages.about.AboutUpdateHostPage
import com.mutx163.qingyu.pages.about.ChangelogPage
import com.mutx163.qingyu.pages.about.ContributorsHostPage
import com.mutx163.qingyu.pages.about.OpenSourceLicensesHost
import com.mutx163.qingyu.pages.about.SupportCreatorHostPage
import com.mutx163.qingyu.pages.course.AddCourseStrings
import com.mutx163.qingyu.pages.course.CourseConflictShellHost
import com.mutx163.qingyu.pages.course.CourseEditorShellHost
import com.mutx163.qingyu.pages.exam.ExamEditorShellHost
import com.mutx163.qingyu.pages.exam.ExamListShellHost
import com.mutx163.qingyu.pages.feedback.FeedbackShellHost
import com.mutx163.qingyu.pages.guide.FirstRunPrivacyGate
import com.mutx163.qingyu.pages.guide.HyperosShowcasePage
import com.mutx163.qingyu.pages.guide.MoreFeaturesSearchOverlay
import com.mutx163.qingyu.pages.guide.MoreFeaturesWithSearch
import com.mutx163.qingyu.pages.guide.StartupFlowHost
import com.mutx163.qingyu.pages.guide.TimetableEntry
import com.mutx163.qingyu.pages.guide.UserGuideHost
import com.mutx163.qingyu.pages.import.IcsImportHost
import com.mutx163.qingyu.pages.import.ImportEntryHost
import com.mutx163.qingyu.pages.import.ImportShellBridge
import com.mutx163.qingyu.pages.import.SpreadsheetImportHost
import com.mutx163.qingyu.pages.import.rememberConfirmation
import com.mutx163.qingyu.pages.import.warehouse.AiImageCourseImportHost
import com.mutx163.qingyu.pages.import.warehouse.WarehouseAdapterDetailHost
import com.mutx163.qingyu.pages.import.warehouse.WarehouseCustomDebugHost
import com.mutx163.qingyu.pages.import.warehouse.WarehouseImportBranch
import com.mutx163.qingyu.pages.import.warehouse.WarehouseImportPrefs
import com.mutx163.qingyu.pages.import.warehouse.WarehouseShellState
import com.mutx163.qingyu.pages.import.warehouse.WarehouseWebLoginHost
import com.mutx163.qingyu.pages.live.KeepAliveShellHost
import com.mutx163.qingyu.pages.schedule.ScheduleEditorShellHost
import com.mutx163.qingyu.pages.schedule.ScheduleListShellHost
import com.mutx163.qingyu.pages.settings.AppearanceShellHost
import com.mutx163.qingyu.pages.settings.BingGalleryHost
import com.mutx163.qingyu.pages.settings.CourseCardSettingsShellHost
import com.mutx163.qingyu.pages.settings.GeneralSettingsShellHost
import com.mutx163.qingyu.pages.settings.GlassDockIconEditorHost
import com.mutx163.qingyu.pages.settings.MaterialSheetPages
import com.mutx163.qingyu.pages.settings.SettingsAppearancePage
import com.mutx163.qingyu.pages.settings.SettingsHomeShellHost
import com.mutx163.qingyu.pages.settings.SettingsResetPage
import com.mutx163.qingyu.pages.settings.SettingsThemeManagePage
import com.mutx163.qingyu.pages.settings.SettingsTimetablePreviewSlot
import com.mutx163.qingyu.pages.settings.WallpaperPositionPickerHost
import com.mutx163.qingyu.pages.settings.WallpaperSheetPages
import com.mutx163.qingyu.pages.shell.ShellPageCatalog
import com.mutx163.qingyu.pages.showcase.MiuixShowcasePage
import com.mutx163.qingyu.pages.statistics.AnalysisShellHost
import com.mutx163.qingyu.pages.statistics.SessionShellHost
import com.mutx163.qingyu.pages.statistics.StatisticsSettingsShellHost
import com.mutx163.qingyu.pages.statistics.StatisticsShellHost
import com.mutx163.qingyu.pages.sync.BackupListShellHost
import com.mutx163.qingyu.pages.sync.CloudSyncShellHost
import com.mutx163.qingyu.pages.sync.CoupleTimetableSettingsHost
import com.mutx163.qingyu.pages.task.TaskEditorShellHost
import com.mutx163.qingyu.pages.task.TaskListShellHost
import com.mutx163.qingyu.pages.time_scheme.LocationMatchShellHost
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeEditorShellHost
import com.mutx163.qingyu.pages.timetable.DayShellHost
import com.mutx163.qingyu.pages.timetable.MonthShellHost
import com.mutx163.qingyu.pages.timetable.ProfilesShellHost
import com.mutx163.qingyu.pages.timetable.TimetableWeekPage
import com.mutx163.qingyu.pages.transfer.BackupRestoreResult
import com.mutx163.qingyu.pages.transfer.DataTransferHost
import com.mutx163.qingyu.pages.transfer.LanEditHost
import com.mutx163.qingyu.pages.transfer.PickupCodesHost
import com.mutx163.qingyu.pages.transfer.QrScanShellHost
import com.mutx163.qingyu.pages.transfer.QrSendShellHost
import com.mutx163.qingyu.pages.weather.WeatherCityPickerHost
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import com.mutx163.qingyu.theme.QingyuTheme
import java.time.LocalDate
import java.time.LocalDateTime
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 把日视图塞进首页展开窗口时，壳需要额外知道的那几件事（2026-11-02）。
 *
 * 日视图的数据装配 / 点击落点仍然只有 `c3.day` 这一条分支（一份接线原则）；
 * 首页宿主（`TimetableWeekPage` 的展开层）只负责画窗口、算裁切，并把下面这些
 * 「窗口里的日视图该怎么表现」传进来：
 *
 * - [contentTopInset]：首页顶栏玻璃带的高度。日视图在窗口里**不画自己的顶栏/星期栏**
 *   （那两样由首页画，和周视图共用一条带），正文从这里往下开始。
 * - [initialWeek] / [initialDayOfWeek]：窗口第一次组合时落在哪一天。
 * - [requestedWeek] / [requestedDayOfWeek]：首页星期栏当前选中的那天。日视图翻页后
 *   会经 [onPageChanged] 回写，二者保持同源；外部点另一天时靠这两个值驱动 pager。
 * - [onRequestClose]：日视图摘要卡上那个「关闭」叉（回到周视图）。
 */
data class DayViewOverlayBinding(
    val contentTopInset: Dp,
    val initialWeek: Int,
    val initialDayOfWeek: Int,
    val requestedWeek: Int,
    val requestedDayOfWeek: Int,
    val onPageChanged: (week: Int, dayOfWeek: Int) -> Unit,
    val onRequestClose: () -> Unit,
    /**
     * 首页宿主**已经解析好**的设置模型（2026-11-03 修）。
     *
     * 展开层里的日视图是 `c3.day` 那条分支，它自己也会 `wiring.settingsModel.load()`——
     * 而同一帧里首页宿主（`TimetableWithCourseActions`）刚解析过一份。同一份
     * `timetable_settings` JSON 在展开第一帧被完整解析两遍（MiniJson + 80+ 键 fromJson），
     * 正好压在动画起步帧上。首页宿主把自己那份传进来，日视图就不再重复解析。
     *
     * null = 独立页面 / 页面索引进入（没有宿主可借），仍按旧路径自己 `load()`。
     */
    val settingsModel: TimetableSettingsModel? = null,
    /**
     * 摘要卡飞行的**测量 + 飞行期间隐藏**修饰器（2026-11-03，阶段 A）。
     *
     * 由首页周视图页生成（它持有展开层坐标系与两处实测值），原样挂到日视图的
     * 真摘要卡上。null / 默认 = 独立页面（没有首页展开态）⇒ 行为不变。
     */
    val summaryModifier: Modifier = Modifier,
)

@Composable
fun ShellPageContent(
    pageId: String,
    onBack: () -> Unit,
    /** 「回到首页（栈底）」：导入成功后自动返回用；默认退一层，保持旧调用点行为。 */
    onBackToRoot: () -> Unit = onBack,
    wiring: ShellWiring,
    /** 页面内部要「推一个新页」时用它（路由字符串 → 壳页面 id 由 [shellPageIdForRoute] 负责）。 */
    onOpenPage: (String) -> Unit = {},
    /**
     * 设置页改动后的**即时回推**（外观页当场换肤用）。
     *
     * 只有外观 / 主题 / 恢复默认三页会用到：它们改的是主题桥读取的那批字段
     * （明暗 / 种子色 / 字重 / 字族 / 字号）。壳把回调接到 `setContent` 顶层的
     * `settingsModel` 状态上，`QingyuPageTheme` 立刻按新值重组。
     * 不传 = 旧行为（设置仍会落盘，只是要等回到主屏才换肤）。
     */
    onSettingsChanged: (TimetableSettingsModel) -> Unit = {},
    /** 非空 = 本页正作为**首页的日视图展开层**渲染（见 [DayViewOverlayBinding]）。 */
    dayOverlay: DayViewOverlayBinding? = null,
    /** 非空 = 本页正作为**首页的月视图第三种页内态**渲染（见 `MonthViewPage.embedded`）。 */
    monthEmbedded: Boolean = false,
    /** 月视图聚焦月（只月份）回传，供首页顶部角格显示。 */
    onMonthLabelChanged: ((String) -> Unit)? = null,
    /** 月视图选中日期回传，供首页顶部星期栏显示选中周。 */
    onMonthSelectedDateChanged: ((java.time.LocalDateTime?) -> Unit)? = null,
    listAction: ((() -> Unit) -> Unit)? = null,
    onReloadEditor: () -> Unit = {},
    timetableTarget: ShellTimetableTarget? = null,
) {
    if (timetableTarget?.entry == TimetableEntry.FirstRun) {
        if (pageId == "i.userGuide") {
            FirstRunPrivacyGate(
                wiring = wiring,
                returnToWelcome = true,
                onCompleted = { id -> id?.let(onOpenPage) ?: onBack() },
            )
            return
        }
    }
    if (pageId == "b.appearanceEditor" &&
        (timetableTarget?.entry == TimetableEntry.FirstRun || timetableTarget?.entry == TimetableEntry.GuideReview)
    ) {
        FirstRunAppearanceHost(
            wiring.settingsModel, wiring.timetable,
            wiring.bingGalleryHttp, wiring.bingGalleryBinaryHttp,
        ) {
            wiring.settingsRevision++
            onBack()
        }
        return
    }
    val listId = editorLists[pageId]
    if (listId != null && listAction == null && timetableTarget == null) {
        ShellEditorWithList(pageId, listId, wiring, onBack, onOpenPage)
        return
    }
    val runListAction: (() -> Unit) -> Unit = listAction ?: { it() }
    val weatherProvider = wiring.weather
    val onImported: (String) -> Unit = imported@{
        if (timetableTarget != null) return@imported onBackToRoot()
        ImportShellBridge.markImported()
        onBack()
    }
    val onRestoreResult: ((BackupRestoreResult) -> Unit)? = timetableTarget?.let {
        { result ->
            when (result) {
                BackupRestoreResult.Success -> onBackToRoot()
                BackupRestoreResult.Cancelled -> onBack()
                BackupRestoreResult.Failed -> Unit
            }
        }
    }
    val warehouseState = remember { WarehouseShellState() }
    val warehouseContext = LocalContext.current
    val warehousePrefs = remember(warehouseContext) {
        WarehouseImportPrefs(PrefsKeyValueStore(warehouseContext))
    }
    when (pageId) {
        "a.about" -> AboutStaticPage(onBack = onBack, onOpenPage = onOpenPage)
        "a.changelog" -> ChangelogPage(onBack = onBack)
        "a.licenses" -> OpenSourceLicensesHost(onBack = onBack)
        "a.support" -> SupportCreatorHostPage(onBack = onBack, aboutHttp = wiring.aboutHttp)
        "a.contributors" -> ContributorsHostPage(onBack = onBack, aboutHttp = wiring.aboutHttp)
        "a.update" -> AboutUpdateHostPage(onBack = onBack)
        "ai.assistant" -> com.mutx163.qingyu.pages.ai.AiAssistantPage(
            repository = wiring.timetable, onBack = onBack, onSettings = { onOpenPage("ai.settings") },
            session = wiring.aiSession,
        )
        "ai.settings" -> com.mutx163.qingyu.pages.ai.AiSettingsPage(
            onBack = onBack, createAiClient = wiring.createAiClient, session = wiring.aiSession,
        )
        "b.settingsHome" -> SettingsHomeShellHost(wiring, onBack, onBackToRoot, onOpenPage, onSettingsChanged)
        "b.semester" -> SettingsSemesterHost(
            repository = wiring.timetable,
            onBack = onBack,
            onNavigate = { route -> shellPageIdForRoute(route)?.let(onOpenPage) },
        )
        "b.general" -> GeneralSettingsShellHost(wiring, onBack, onOpenPage, onSettingsChanged)
        "b.appearance" -> SettingsHost(
            pageId = SettingsAppearancePage.ID,
            store = wiring.settingsModel,
            onBack = onBack,
            onNavigate = { route -> shellPageIdForRoute(route)?.let(onOpenPage) },
            onModelChanged = onSettingsChanged,
        )
        "b.theme" -> SettingsHost(
            pageId = SettingsThemeManagePage.ID,
            store = wiring.settingsModel,
            onBack = onBack,
            onNavigate = { route -> shellPageIdForRoute(route)?.let(onOpenPage) },
            onModelChanged = onSettingsChanged,
        )
        "b.appearanceEditor" -> AppearanceShellHost(wiring, onBack, onOpenPage)
        "b.materialGeneral" -> AppearanceShellHost(
            wiring, onBack, onOpenPage,
            initialMaterialPage = MaterialSheetPages.GENERAL,
        )
        "b.materialCourseCard" -> AppearanceShellHost(
            wiring, onBack, onOpenPage,
            initialMaterialPage = MaterialSheetPages.COURSE_CARD,
        )
        "b.backdropFlow" -> AppearanceShellHost(
            wiring, onBack, onOpenPage,
            initialWallpaperPage = WallpaperSheetPages.PICKER,
        )
        "b.bingGallery" -> BingGalleryHost(
            store = wiring.settingsModel,
            editorSessionId = wiring.appearanceEditorSessionId,
            onBack = onBack,
            bingHttp = wiring.bingGalleryHttp,
            bingBinaryHttp = wiring.bingGalleryBinaryHttp,
        )
        "b.wallpaperPosition" -> WallpaperPositionPickerHost(
            store = wiring.settingsModel,
            editorSessionId = wiring.appearanceEditorSessionId,
            onBack = onBack,
        )
        "b.homeWidget" -> HomeWidgetHost(
            store = wiring.settingsModel,
            repository = wiring.timetable,
            onBack = onBack,
            initialPreviewType = wiring.widgetPreviewType,
        )
        "b.homeNavigation" -> HomeNavigationHost(
            store = wiring.settingsModel,
            onBack = onBack,
            onNavigate = { route -> shellPageIdForRoute(route)?.let(onOpenPage) },
        )
        "b.homeMenuEditor" -> HomeMenuEditorHost(store = wiring.settingsModel, onBack = onBack)
        "b.courseCard" -> CourseCardSettingsShellHost(wiring, onBack, onOpenPage)
        "b.timetablePage" -> TimetablePageSettingsHost(
            store = wiring.settingsModel,
            onBack = onBack,
            onNavigate = { route -> shellPageIdForRoute(route)?.let(onOpenPage) },
            preview = { SettingsTimetablePreviewSlot(wiring, it) },
        )
        "b.live" -> LiveSettingsPageHost(
            onBack = onBack,
            onOpenPage = { route -> shellPageIdForRoute(route)?.let(onOpenPage) },
        )
        "b.liveSelfCheck" -> LiveSelfCheckHost(
            timetableRepository = wiring.timetable,
            onOpenPage = onOpenPage,
            onBack = onBack,
        )
        "b.holiday" -> SettingsHolidayHost(
            provider = wiring.holiday,
            store = wiring.settingsModel,
            onBack = onBack,
            onNavigate = { route -> shellPageIdForRoute(route)?.let(onOpenPage) },
        )
        "b.holidayAdvanced" -> SettingsHolidayAdvancedHost(
            provider = wiring.holiday,
            onBack = onBack,
        )
        "b.weather" -> WeatherSettingsHost(
            provider = weatherProvider,
            store = wiring.settingsModel,
            onBack = onBack,
            onNavigate = { route -> shellPageIdForRoute(route)?.let(onOpenPage) },
        )
        "b.diagnostics" -> DiagnosticsSettingsHost(
            store = wiring.settingsModel,
            onBack = onBack,
            onNavigate = { route -> shellPageIdForRoute(route)?.let(onOpenPage) },
        )
        "b.glassDock" -> GlassDockEditorHost(
            store = wiring.settingsModel,
            onBack = onBack,
            timetableSettings = wiring.timetable.snapshot.settings,
        )
        "b.glassDockIcon" -> GlassDockIconEditorHost(
            store = wiring.settingsModel,
            onBack = onBack,
        )
        "b.reset" -> SettingsHost(
            pageId = SettingsResetPage.ID,
            store = wiring.settingsModel,
            onBack = onBack,
            onNavigate = { route -> shellPageIdForRoute(route)?.let(onOpenPage) },
            onModelChanged = onSettingsChanged,
        )
        "c1.week" -> TimetableWithCourseActions(
            wiring = wiring,
            onNavigate = onOpenPage,
            weatherProvider = weatherProvider,
        )
        "c1.profiles" -> ProfilesShellHost(wiring, onBack, onBackToRoot)
        "c2.month" -> MonthShellHost(wiring, onBack, onOpenPage, monthEmbedded, onMonthLabelChanged, onMonthSelectedDateChanged)
        "c3.day" -> DayShellHost(wiring, onBack, onOpenPage, dayOverlay)
        "d1.addCourse" -> CourseEditorShellHost(wiring, onBack, onBackToRoot, onReloadEditor, timetableTarget)
        "d1.overview" -> CourseOverviewHost(
            wiring = wiring,
            runListAction = runListAction,
            onBack = onBack,
            onOpenPage = onOpenPage,
        )
        "d2.scheduleList" -> ScheduleListShellHost(wiring, onBack, onOpenPage, listAction, runListAction)
        "d2.addSchedule" -> ScheduleEditorShellHost(wiring, onBack)
        "d2.dateRule" -> ScheduleDateRuleHost(
            repository = wiring.timetable,
            todayIso = LocalDate.now().toString(),
            onBack = onBack,
        )
        "d2.taskList" -> TaskListShellHost(wiring, onBack, onOpenPage, listAction, runListAction)
        "d2.addTask" -> TaskEditorShellHost(wiring, onBack)
        "d3.timeSchemes" -> TimeSchemeManagementHost(
            repository = wiring.timetable,
            onBack = onBack,
            onOpenEditor = { schemeId ->
                runListAction {
                    wiring.pendingTimeSchemeEditId = schemeId
                    onOpenPage("d3.timeSchemeEditor")
                }
            },
            onOpenLocationEntry = { onOpenPage("d3.locationMatch") },
            onOpenDateRules = { onOpenPage("d2.dateRule") },
            onRequestQrSend = { onOpenPage("g3.qrSend") },
        )
        "d3.timeSchemeEditor" -> TimeSchemeEditorShellHost(wiring, onBack)
        "d3.locationMatch" -> LocationMatchShellHost(wiring, onBack)
        "d3.addExam" -> ExamEditorShellHost(wiring, onBack)
        "d3.examList" -> ExamListShellHost(wiring, onBack, onOpenPage, listAction, runListAction)
        "e.statistics" -> StatisticsShellHost(wiring, onBack, onOpenPage)
        "e.statisticsSettings" -> StatisticsSettingsShellHost(wiring, onBack)
        "e.analysis" -> AnalysisShellHost(wiring, onBack, onOpenPage)
        "e.session" -> SessionShellHost(wiring, onBack)
        "f.cloudSync" -> CloudSyncShellHost(
            repository = wiring.timetable,
            onBack = onBack,
            onViewAllBackups = { onOpenPage("f.backupList") },
        )
        "f.backupList" -> BackupListShellHost(
            repository = wiring.timetable,
            onBack = onBack,
            onRestoreResult = onRestoreResult,
        )
        "f.couple" -> CoupleTimetableSettingsHost(
            wiring = wiring,
            onBack = {
                wiring.coupleOverlayRevision++
                onBack()
            },
        )
        "g1.importEntry" -> ImportEntryHost(
            onBack = onBack,
            onOpenPage = onOpenPage,
            newProfile = timetableTarget?.newProfile,
            onNewProfile = timetableTarget?.takeIf { it.entry == TimetableEntry.ExistingImport }?.let {
                { onOpenPage("c1.profiles") }
            },
        )
        "g1.icsImport" -> IcsImportHost(
            repository = wiring.timetable,
            onBack = onBack,
            confirmation = rememberConfirmation(wiring, timetableTarget),
            onImported = onImported,
        )
        "g1.spreadsheetImport" -> SpreadsheetImportHost(
            repository = wiring.timetable,
            onBack = onBack,
            confirmation = rememberConfirmation(wiring, timetableTarget),
            onImported = onImported,
        )
        "g2.warehouseImport" -> WarehouseImportBranch(
            state = warehouseState,
            prefs = warehousePrefs,
            onBack = onBack,
            onOpenPage = onOpenPage,
            fetch = wiring.warehouseFetch,
        )
        "g2.schoolAdapters" -> WarehouseImportBranch(
            state = warehouseState,
            prefs = warehousePrefs,
            onBack = onBack,
            onOpenPage = onOpenPage,
            fetch = wiring.warehouseFetch,
        )
        "g2.adapterDetail" -> WarehouseAdapterDetailHost(
            state = warehouseState,
            prefs = warehousePrefs,
            onBack = onBack,
            onOpenPage = onOpenPage,
            fetch = wiring.warehouseFetch,
        )
        "g2.webLogin" -> WarehouseWebLoginHost(
            state = warehouseState,
            courseChecks = wiring.courseChecks,
            prefs = warehousePrefs,
            repository = wiring.timetable,
            targetId = timetableTarget?.targetId,
            newProfile = timetableTarget?.newProfile,
            onBack = onBack,
            onImported = onBackToRoot,
            onOpenPage = onOpenPage,
            fetch = wiring.warehouseFetch,
        )
        "g2.customDebug" -> WarehouseCustomDebugHost(onBack = onBack, repository = wiring.timetable, fetch = wiring.warehouseFetch)
        "g2.aiImageImport" -> AiImageCourseImportHost(
            repository = wiring.timetable,
            onBack = onBack,
            onOpenAssistant = { onOpenPage("ai.assistant") },
            confirmation = rememberConfirmation(wiring, timetableTarget),
            onImported = onImported,
        )
        "g3.restoreFile",
        "g3.dataTransfer" -> DataTransferHost(
            pickFileOnEntry = pageId == "g3.restoreFile",
            repository = wiring.timetable,
            onRestoreResult = onRestoreResult,
            onBack = onBack,
            onOpenPage = onOpenPage,
            onRequestQrSend = { onOpenPage("g3.qrSend") },
            onRequestQrScan = { onOpenPage("g3.qrScan") },
        )
        "g3.qrSend" -> QrSendShellHost(onBack)
        "g3.qrScan" -> QrScanShellHost(onBack)
        "g3.icsExport" -> IcsExportHost(wiring = wiring, onBack = onBack)
        "g3.lanEdit" -> LanEditHost(wiring = wiring, onBack = onBack)
        "g3.pickupCodes" -> PickupCodesHost(
            onBack = onBack,
            hapticsEnabled = wiring.enableHaptics,
        )
        "h.log" -> DiagnosticsLogHost(
            onBack = onBack,
            onOpenSettings = { onOpenPage("b.diagnostics") },
        )
        "h.memory" -> MemoryStatsHost(
            onBack = onBack,
            onOpenPerfReport = { onOpenPage("h.perfReport") },
        )
        "h.perfReport" -> PerfReportHost(onBack = onBack)
        "h.fixture" -> LiveTestingFixtureHost(repository = wiring.timetable, onBack = onBack)
        "i.startup" -> StartupFlowHost(
            repository = wiring.timetable,
            onBack = onBack,
            onOpenPage = onOpenPage,
        )
        "i.userGuide" -> {
            UserGuideHost(
                wiring = wiring,
                onBack = onBack,
                onOpenPage = onOpenPage,
            )
        }
        "i.more" -> MoreFeaturesWithSearch(
            onBack = onBack,
            onOpenPage = onOpenPage,
            repository = wiring.timetable,
        )
        "i.moreSearch" -> MoreFeaturesSearchOverlay(
            onDismiss = onBack,
            onSelectFeature = { featureId ->
                val target = shellTimetableMenuPageId(featureId)
                if (target != null) {
                    onBack()
                    onOpenPage(target)
                }
            },
        )
        "i.hyperosShowcase" -> {
            val context = LocalContext.current
            if (ShellPageCatalog.isVisible(pageId, !com.mutx163.qingyu.BuildConfig.DEBUG, com.mutx163.qingyu.MemoryStatsCollector.isDiagnosticsPackage(context))) {
                HyperosShowcasePage(onBack = onBack)
            }
        }
        "i2.showcase" -> {
            val context = LocalContext.current
            if (ShellPageCatalog.isVisible(pageId, !com.mutx163.qingyu.BuildConfig.DEBUG, com.mutx163.qingyu.MemoryStatsCollector.isDiagnosticsPackage(context))) {
                MiuixShowcasePage(onBack = onBack)
            }
        }
        "j.live" -> LiveDisplayHost(wiring.timetable, forDuringEnd = false, onBack = onBack)
        "j.displayBefore" -> LiveDisplayHost(wiring.timetable, forDuringEnd = false, onBack = onBack)
        "j.displayDuring" -> LiveDisplayHost(wiring.timetable, forDuringEnd = true, onBack = onBack)
        "j.reminderTiming" -> LiveReminderTimingHost(onBack = onBack, timetableRepository = wiring.timetable)
        "j.keepAlive" -> KeepAliveShellHost(wiring, onBack)
        "j.weatherCity" -> WeatherCityPickerHost(
            provider = weatherProvider,
            onBack = onBack,
        )
        "k.conflict" -> CourseConflictShellHost(wiring, onBack, onOpenPage)
        "k.feedback" -> FeedbackShellHost(wiring, onBack)
        else -> ShellMissingPage(pageId = pageId, onBack = onBack)
    }
}

private val editorLists = mapOf(
    "d1.addCourse" to "d1.overview",
    "d2.addSchedule" to "d2.scheduleList",
    "d2.addTask" to "d2.taskList",
    "d3.addExam" to "d3.examList",
    "d3.timeSchemeEditor" to "d3.timeSchemes",
)

/** 编辑器始终占用同一组合位置，分屏收窄时只移除列表，保留输入和返回处理。 */
@Composable
private fun ShellEditorWithList(
    editorId: String,
    listId: String,
    wiring: ShellWiring,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit,
) {
    val listWidth = settingsPaneWidth()
    var selection by remember { mutableIntStateOf(0) }
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center) {
        if (listWidth != null) {
            Box(Modifier.width(listWidth)) {
                CompositionLocalProvider(LocalQingyuPageIsRootEntry provides true) {
                    ShellPageContent(
                        pageId = listId,
                        wiring = wiring,
                        onBack = onBack,
                        onOpenPage = open@{ target ->
                            if (target != editorId) return@open onOpenPage(target)
                            selection++
                        },
                        // 在列表写入编辑对象之前确认，取消后仍可保存原对象。
                        listAction = switch@{ action ->
                            val draft = wiring.activeCourseDraft.takeIf { editorId == "d1.addCourse" }
                            if (draft != null) return@switch draft.requestLeave(action)
                            pending = action
                        },
                    )
                }
            }
        }
        Box(Modifier.weight(1f)) {
            key(selection) {
                ShellPageContent(
                    pageId = editorId,
                    wiring = wiring,
                    onBack = onBack,
                    onOpenPage = onOpenPage,
                    listAction = { it() },
                    onReloadEditor = { selection++ },
                )
            }
        }
    }
    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        insideMargin = DpSize(16.dp, 16.dp),
        show = pending != null,
        title = AddCourseStrings.courseFormDiscardTitle.text,
        onDismissRequest = { pending = null },
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { pending = null }, modifier = Modifier.weight(1f)) {
                Text(AddCourseStrings.cancelAction.text)
            }
            Button(
                onClick = {
                    val action = pending
                    pending = null
                    action?.invoke()
                },
                modifier = Modifier.weight(1f),
            ) { Text(AddCourseStrings.courseFormDiscardAction.text) }
        }
    }
}

/** 分派漏了 id 时的兜底页：把 id 显示出来，方便定位是目录还是分派没对齐。 */
@Composable
private fun ShellMissingPage(pageId: String, onBack: () -> Unit) {
    val dark = isSystemInDarkTheme()
    Scaffold(containerColor = Color(QingyuTheme.scaffoldBackground(dark))) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TopAppBar(
                title = "页面未接线",
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                            contentDescription = "返回",
                            tint = Color(QingyuTheme.primaryText(dark)),
                        )
                    }
                },
            )
            QingyuCard(
                modifier = Modifier.fillMaxSize(),
                insideMargin = PaddingValues(14.dp),
            ) {
                Text(
                    text = "索引里有 `$pageId`，但分派层没有对应分支。",
                    style = MiuixTheme.textStyles.body2,
                    color = Color(QingyuTheme.primaryText(dark)),
                )
                Text(
                    text = "这是接线漏了，不是页面坏了。请把这一条报给 Lead。",
                    style = MiuixTheme.textStyles.footnote1,
                    color = Color(QingyuTheme.secondaryText(dark)),
                )
            }
        }
    }
}
