package com.mutx163.qingyu.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.mutx163.qingyu.app.CourseRecolorSheetHost
import com.mutx163.qingyu.app.TimetableHomeViewMode
import com.mutx163.qingyu.app.TimetableHost
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.pages.import.CourseRecolorHistoryStore
import com.mutx163.qingyu.pages.import.ImportRandomColorStore
import com.mutx163.qingyu.pages.import.warehouse.WarehouseAdapterEntry
import com.mutx163.qingyu.pages.import.warehouse.WarehouseImportHandoff
import com.mutx163.qingyu.pages.import.warehouse.WarehouseImportPrefs
import com.mutx163.qingyu.pages.import.warehouse.WarehouseMacroStore
import com.mutx163.qingyu.pages.import.warehouse.WarehouseRoutes
import com.mutx163.qingyu.pages.import.warehouse.WarehouseSchoolEntry
import com.mutx163.qingyu.pages.import.warehouse.WarehouseStrings
import com.mutx163.qingyu.pages.import.warehouse.resolveWarehouseWebLoginTarget
import com.mutx163.qingyu.pages.schedule.ScheduleItemBridge
import com.mutx163.qingyu.pages.shell.HomeMenuNavModel
import com.mutx163.qingyu.pages.timetable.HomePullQuickImportHost
import com.mutx163.qingyu.pages.timetable.HomePullQuickImportPrep
import com.mutx163.qingyu.pages.timetable.TimetableMenuDefaults
import com.mutx163.qingyu.pages.timetable.WeekAgendaKind
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import com.mutx163.qingyu.weather.WeatherProvider
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 首页三种视图和课程操作共用仓储订阅。observe 不推初值，先从 snapshot 取首帧。 */
@Composable
fun TimetableWithCourseActions(
    wiring: ShellWiring,
    onNavigate: (String) -> Unit,
    weatherProvider: WeatherProvider? = null,
) {
    val appSnackbar = LocalAppSnackbar.current

    val repository = wiring.timetable
    val timetableState = remember(repository) { mutableStateOf(repository.snapshot) }
    var snapshot by timetableState
    DisposableEffect(repository) {
        val subscription = repository.observe { snapshot = it }
        onDispose { subscription.close() }
    }

    val openDayMove = com.mutx163.qingyu.app.rememberDayMoveLauncher(repository, snapshot) {
        wiring.holiday.customHolidaysOrNull().orEmpty()
    }
    val context = LocalContext.current
    val week = snapshot.currentWeek

    // ── 八宫格「弹层动作」的两个落点（Dart `HomeMenuEntry.open`）────────────────
    // 这两个 id 不是一个页面，点下来当场弹层/分享；判据在
    // [HomeMenuNavModel.isMenuAction]，渲染层只回传 id，不认「弹层 / 推页」的差别。
    // 2026-11-09 之前它们被「有没有页面」的判据丢掉，用户排列里排了就是 8 格画 7 格。
    var showRecolorSheet by remember { mutableStateOf(false) }
    var showAddSheet by remember { mutableStateOf(false) }
    val recolorColorStore = remember(context) {
        ImportRandomColorStore(PrefsKeyValueStore(context))
    }
    val recolorHistoryStore = remember(context) {
        CourseRecolorHistoryStore(PrefsKeyValueStore(context))
    }
    // 设置模型：首页材质 / 壁纸 + 弹层里的天气四开关都读它。
    // ⚠️ `settingsModel.load()` 是**普通函数调用**，不是可观察状态：必须把
    // [ShellWiring.settingsRevision] 读进组合才会在「返回首页」时重读一次盘。
    // 否则从外观编辑页 / 设置页回来，材质、壁纸、显示偏好全部停在旧值上，
    // 直到用户翻一下页（仓储状态变化逼出重组）才刷新 —— 2026-11-02 用户实报。
    val settingsRevision = wiring.settingsRevision
    val settingsModel = remember(settingsRevision) { wiring.settingsModel.load() }

    // 首页周 / 日展开态的初始进度：只在宿主**被重建**时才有意义。底栏/导航栏来源一律不播
    // 展开动画（横滑或 snap，页面按目标档变化），所以宿主重建时直接按目标档落定：
    // 目标 DAY = 1f（已展开）、否则 0f（周）。点星期栏某天不重建宿主，走页面内动画。
    val dayProgressSeed = if (wiring.homeViewMode == TimetableHomeViewMode.DAY) 1f else 0f
    // 月视图顶部角格显示哪个月：由月页在翻月落定后回传（只月份，不带年份）。
    // 用 rememberSaveable 跨子树位置调整保留上一次标签，避免重组时先画空标题再跳回月份。
    var monthLabel by rememberSaveable { mutableStateOf("") }
    // 月视图选中的日期：顶部星期栏要显示“选中那一天所在周”的 7 个日期。
    var monthSelectedDate by remember { mutableStateOf<LocalDateTime?>(null) }

    // ── 首页下拉快捷导入（2026-11-07 接线）────────────────────────────────
    // 只接线，不改导入内核：宏回放仍走「仓库登录页 + `WarehouseImportHandoff`」那条，
    // 与课程导入页的「快捷导入」按钮同一条（`WarehouseImportHosts.startQuickImport`）。
    // Dart 原版把回放挂在 1×1 隐形 WebView 的 Overlay 里（后台跑、首页不动）；
    // Compose 还没有后台执行器（见 `SettingsHost` 的「立即试一次」说明），
    // 所以这里**如实**把用户送进可见的回放页——先让开关真的有效果，后台化另开一条。
    //
    // 前置判据：Dart `home_pull_quick_import.dart:130-200`
    // ① 存档里一条宏都读不出 → 「暂无快捷导入记录」；
    // ② 自定义地址与仓库地址都不合法 → 「没有可用登录地址」；
    // 两条都只提示、不跳页（`HomePullQuickImportPrep.Blocked`）。
    val pullImportPrefs = remember(context) {
        WarehouseImportPrefs(PrefsKeyValueStore(context))
    }
    // ⚠️ 这里**不许**再乘视图态（2026-11-07 审核 P0）：`HomePullQuickImportHost` 在
    // `enabled=false` 时直接 `content()`，`true` 时套 `PullToRefresh`——两者组合位置不同，
    // 一旦 `homeViewMode` 参与，每次周↔日切换都会把整个首页（含日展开动画的 seed、
    // pager 滚动位置）销毁重建。日视图下不下拉由宿主层的滚动体结构决定（本层只包周视图
    // 内容时天然不触达），不靠“把组件摘掉”。
    val startTimetable = LocalStartTimetable.current
    val pullImportEnabled = settingsModel.homePullQuickImportEnabled
    val onPullPrepare: suspend () -> HomePullQuickImportPrep = {
        val profileId = snapshot.activeProfileId
        withContext(Dispatchers.IO) {
            val macroStore = WarehouseMacroStore(PrefsKeyValueStore(context))
            // 与 Dart 同口径：按存档顺序取**第一条还读得出的**宏（多宏不在首页弹选择器）。
            val record = macroStore.getAllMacroEntries().firstNotNullOfOrNull { entry ->
                macroStore.getMacro(entry.schoolId, entry.adapterId)
            } ?: return@withContext HomePullQuickImportPrep.Blocked(WarehouseStrings.noSavedQuickImportRecords.text)
            val school = WarehouseSchoolEntry(
                id = record.schoolId,
                name = record.schoolName,
                resourceFolder = record.schoolResourceFolder,
            )
            val adapter = WarehouseAdapterEntry(
                id = record.adapterId,
                name = record.adapterName,
                script = record.adapterAssetJsPath,
                importUrl = record.importUrl,
            )
            // 地址合法性与登录页同一份判据（不再自己写一套 scheme 判断）。
            val hasLoginUrl = resolveWarehouseWebLoginTarget(
                adapter = adapter,
                customImportUrl = pullImportPrefs.customImportUrl(record.adapterId),
            ) != null
            if (!hasLoginUrl) {
                return@withContext HomePullQuickImportPrep.Blocked(WarehouseStrings.noValidWarehouseLoginUrl.text)
            }
            // 收拢动画播完才执行（组件已等 220ms）：跳页/写交接件都在这一刻。
            HomePullQuickImportPrep.Ready ready@{
                if (repository.snapshot.activeProfileId != profileId) {
                    appSnackbar.show(WarehouseStrings.schoolCheckStale.text)
                    return@ready
                }
                WarehouseImportHandoff.publish(
                    school = school,
                    adapter = adapter,
                    playbackMacro = record,
                )
                onNavigate(WarehouseRoutes.WEB_LOGIN)
            }
        }
    }
    val onPullSettled: (HomePullQuickImportPrep) -> Unit = { prep ->
        when (prep) {
            is HomePullQuickImportPrep.Blocked ->
                appSnackbar.show(prep.tip)

            is HomePullQuickImportPrep.Ready -> prep.commit()
        }
    }

    AddCourseActionSheet(
        wiring = wiring,
        week = week,
        show = showAddSheet,
        onDismiss = { showAddSheet = false },
        onNavigate = onNavigate,
    )

    // 「课表重新配色」：直接弹面板（Dart `home_menu_catalog.dart:92-100`），不推页。
    // 空课表的 toast 由面板自己给（Dart 同口径）。
    CourseRecolorSheetHost(
        show = showRecolorSheet,
        repository = wiring.timetable,
        colorStore = recolorColorStore,
        historyStore = recolorHistoryStore,
        onDismiss = { showRecolorSheet = false },
        onToast = { message -> appSnackbar.show(message) },
    )

    ShellCourseActions(
        wiring = wiring,
        timetableState = timetableState,
        settingsModel = settingsModel,
        weatherProvider = weatherProvider,
        onNavigate = onNavigate,
        openDayMove = openDayMove,
    ) { onOpenCourse ->
        TimetableHost(
            repository = repository,
            onOpenDayMove = openDayMove,
            onEmptyTimetableAction = { entry, profileId, action ->
                shellTimetableMenuPageId(action)?.let { id ->
                    startTimetable(id, ShellTimetableTarget(entry, profileId))
                }
            },
            // 首页周课卡的天气行：壳里唯一一份设备级 provider（与日视图 / 预览同一份）。
            // 早先这条漏了，用户看到的差异就是「首页没有、外观预览有」（2026-11-07）。
            weatherProvider = weatherProvider,
            // 首页更新弹窗「查看详情」：壳内推版本更新页（a.update），不跳浏览器。
            onOpenUpdatePage = { onNavigate("a.update") },
            // 下拉层只包「玻璃带下方的周视图滚动体」（2026-11-07 审核 P0-2）：包整页时
            // 指示器会被正文盖住（偏移后画在内容下面）、不偏移又压在状态栏上。
            // 日 / 月 / 预览分支不经过这个 lambda，天然不装。
            weekScrollWrapper = { weekContent ->
                HomePullQuickImportHost(
                    enabled = pullImportEnabled,
                    onPrepare = onPullPrepare,
                    onSettled = onPullSettled,
                ) { weekContent() }
            },
            // 情侣页改叠加色 / 周偏移只写键值存储、不碰课表仓储 ⇒ 宿主靠这个序号重读叠加数据
            // （周视图与日视图共用同一个序号；日视图在 c3.day 里读它算进 dataVersion）。
            coupleOverlayRevision = wiring.coupleOverlayRevision,
            onOpenAddCourse = { dayOfWeek, section ->
                wiring.pendingAddCourseSeed = dayOfWeek to section
                wiring.pendingAddCourseSpan = null
                wiring.pendingEditCourse = null
                wiring.pendingEditGroup = null
                // 长按空档要落在**当前浏览周**：原先前端漏了它，加课页 `initialWeek = null → 1`，
                // 在第 5 周点空档会被记到第 1 周（Dart `_openAddCourseFromEmptySlot(week: …)`，
                // `timetable_screen.dart:1334-1351`）。`week` 就是仓储当前周（本帧快照）。
                wiring.pendingEditWeek = week
                onNavigate("d1.addCourse")
            },
            // 长按空档拖长的虚线框：带上止节，加课页预填用户拖出的节数（不带就退回两节）。
            onOpenAddCourseSpan = { dayOfWeek, start, end ->
                wiring.pendingAddCourseSeed = dayOfWeek to start
                wiring.pendingAddCourseSpan = Triple(dayOfWeek, start, end)
                wiring.pendingEditCourse = null
                wiring.pendingEditGroup = null
                wiring.pendingEditWeek = week
                onNavigate("d1.addCourse")
            },
            // T1：点课程 → 先弹操作层，不直接进编辑页。
            onOpenCourse = onOpenCourse,
            onWeekChanged = { week ->
                repository.setCurrentWeek(week)
                // 周视图翻到哪一周也要更新「日视图的落点周」：底栏「日」进入时 Dart 取的是
                // 当前浏览周（`visibleWeek`），不取仓储里可能更旧的值。
                wiring.homeSelectedWeek = week
            },
            // 点星期栏某一天 / 底栏「日」→ 首页在同一页里展开日视图（Dart
            // `DayViewTransitionController.toggle` 的入口）。**不推页面**：推一页会被
            // miuix 播成「从左侧滑入」，与原版「选中的那一列长成整屏」完全不同
            // （2026-11-02 用户实报）。周 / 日是同一宿主里的两种展开态。
            homeViewMode = wiring.homeViewMode,
            selectedWeek = wiring.homeSelectedWeek,
            selectedDayOfWeek = wiring.homeSelectedDayOfWeek,
            dayProgressSeed = dayProgressSeed,
            daySwitchAnimate = wiring.homeViewSwitchAnimate,
            daySwitchHorizontal = wiring.homeViewSwitchHorizontal,
            daySwitchDirection = wiring.homeViewSwitchDirection,
            // 接线 E（2026-11-12）：外层 Pager 滑行中 ⇒ 页内当帧落定，避免叠动画。
            homePagerScrolling = wiring.homePagerScrolling,
            // 首页更新弹窗只在主屏停在课表页时出现（其它底栏页不打扰）。
            homeActive = wiring.homeDockActive,
            onSelectDay = { selectedWeek, selectedDayOfWeek ->
                wiring.setHomeSelection(selectedWeek, selectedDayOfWeek)
                wiring.switchHomeViewMode(TimetableHomeViewMode.DAY)
                // 仓储当前周跟着「正在看的那一周」走：日视图跨周翻页后收起，周视图要落在同一周。
                repository.setCurrentWeek(selectedWeek)
            },
            onCloseDay = { wiring.switchHomeViewMode(TimetableHomeViewMode.WEEK) },
            transitionSpeed = wiring.pageTransitionSpeed,
            // 日视图的**内容**仍由 `c3.day` 那一条分支提供（数据装配、点击落点都只有一份）。
            // 这里只是把同一个页面塞进首页的展开窗口里，并告诉它「顶栏/星期栏已由周视图画好，
            // 你的正文从 contentTop 开始」——避免两套壳重叠、也避免再抄一份 200 行接线。
            // 第二个参数是摘要卡飞行的测量/隐藏修饰器（阶段 A）：由周视图页生成，
            // 壳原样挂到日视图的真摘要卡上（见 `DayViewOverlayBinding.summaryModifier`）。
            dayContent = { contentTopInset, summaryModifier ->
                ShellPageContent(
                    pageId = "c3.day",
                    onBack = {},
                    wiring = wiring,
                    onOpenPage = onNavigate,
                    dayOverlay = DayViewOverlayBinding(
                        contentTopInset = contentTopInset,
                        summaryModifier = summaryModifier,
                        initialWeek = wiring.homeSelectedWeek,
                        initialDayOfWeek = wiring.homeSelectedDayOfWeek,
                        requestedWeek = wiring.homeSelectedWeek,
                        requestedDayOfWeek = wiring.homeSelectedDayOfWeek,
                        onPageChanged = { week, dayOfWeek ->
                            wiring.setHomeSelection(week, dayOfWeek)
                        },
                        onRequestClose = { wiring.switchHomeViewMode(TimetableHomeViewMode.WEEK) },
                        // 宿主刚解析过的设置模型直接借给日视图：展开首帧不再重复解析整份
                        // timetable_settings（见 `DayViewOverlayBinding.settingsModel` 的 KDoc）。
                        settingsModel = settingsModel,
                    ),
                )
            },
            // 月视图的**第三种页内态**（2026-11-07）：与日视图同一个宿主、同一张页面级
            // 静态壁纸。`c2.month` 的数据/点击落点仍只有一份，这里只是让它在宿主顶栏
            // 下方以「无壳模式」渲染（`monthEmbedded = true`），不再自己搭 Scaffold /
            // 壁纸 / 顶栏——否则它作为另一页被 Pager 推入时，会带着自己那份壁纸一起滑。
            monthMode = wiring.homeViewMode == TimetableHomeViewMode.MONTH,
            monthLabel = monthLabel,
            monthSelectedDate = monthSelectedDate,
            // 始终给出月视图正文：`TimetableWeekPage` 只在 monthMounted 时组合它，
            // 退出动画期间还要靠它继续画；按 homeViewMode 置 null 会让月内容在滑出前
            // 突然消失（只剩壁纸）——这是“滑到一半没了”的根因。
            monthContent = {
                ShellPageContent(
                    pageId = "c2.month",
                    onBack = {},
                    wiring = wiring,
                    onOpenPage = onNavigate,
                    monthEmbedded = true,
                    onMonthLabelChanged = { label -> monthLabel = label },
                    onMonthSelectedDateChanged = { date -> monthSelectedDate = date },
                )
            },
            // 周网格里的考试 / 日程卡：Dart 侧考试卡 → 考试页、日程卡 → 日程编辑页
            // （`week_grid_agenda_card.dart` 的 closedBuilder/openBuilder 同一条路）。
            // 这里按 id 找回实体再带进目标页；找不到就退到列表页，不让点击变哑。
            onAgendaClicked = { entry ->
                when (entry.kind) {
                    WeekAgendaKind.EXAM -> onNavigate("d3.examList")
                    WeekAgendaKind.SCHEDULE -> {
                        val item = snapshot.scheduleItems.firstOrNull { candidate ->
                            entry.id == candidate.id || entry.id.startsWith("${candidate.id}@")
                        }
                        if (item == null) {
                            onNavigate("d2.scheduleList")
                        } else {
                            wiring.clearScheduleIntent()
                            wiring.pendingScheduleEdit = ScheduleItemBridge.toUiData(item)
                            wiring.pendingScheduleOccurrenceDate =
                                entry.id.substringAfter('@', missingDelimiterValue = "")
                                    .takeIf { it.isNotBlank() }
                            onNavigate("d2.addSchedule")
                        }
                    }
                }
            },
            // 标题区点击 = 切课表（Dart `TimetableProfileSwitcherTrigger` 的口径）：
            // 壳里没有独立快切弹层，推到课表管理页，行为可预期、不空点。
            onSwitchProfile = { onNavigate("c1.profiles") },
            // S1：显示偏好改从**用户存档**读，不再吃宿主默认值。
            // ⚠️ 这里每次重组都会 `load()` 一次——设置存储没有变更通道（见交付方诚实清单第 2 条）。
            // 验收路径（杀进程重开 / 离开再回课表）都拿得到新值；「课表页正开着时后台改设置」
            // 不会自刷，但本 App 里不存在这种同屏场景。
            settingsModel = settingsModel,
            // 顶栏右上角「更多」菜单：**用户存档的排列**（`homeGridMenuActions`），
            // 空表 / 只剩钉住项时回退 Dart 默认八项；条目 id → 壳页面 id 见
            // `shellTimetableMenuPageId`。2026-10-31 之前这里喂的是固定八项，
            // 「自定义八宫格按钮」改了没有任何效果。
            homeMenuItems = homeTopMenuItems(settingsModel),
            // 八宫格的点击分流：页面 → 推页；弹层动作 → 当场执行（Dart `HomeMenuEntry.open`）。
            // 「添加」是发布版的三选弹层（`timetable_screen.dart:6481-6537`），不是一个推页动作。
            onHomeMenuSelect = { id ->
                when {
                    id == HomeMenuNavModel.ACTION_COURSE_RECOLOR -> showRecolorSheet = true
                    id == TimetableMenuDefaults.ADD_COURSE_ID -> showAddSheet = true
                    else -> shellTimetableMenuPageId(id)?.let { target ->
                        // 「添加课程」这一项要带当前浏览周与今天星期几（Dart `openCourseForm`，
                        // 见 [ShellWiring.seedAddCourseFromMenu]）；其余项只按映射表推页。
                        if (target == "d1.addCourse") wiring.seedAddCourseFromMenu(week)
                        onNavigate(target)
                    }
                }
            },
        )
    }
}
