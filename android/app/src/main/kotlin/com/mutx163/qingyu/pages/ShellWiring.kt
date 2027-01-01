package com.mutx163.qingyu.pages

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.mutx163.qingyu.app.KeyValueStore
import com.mutx163.qingyu.app.NativePrefReconcileLogic
import com.mutx163.qingyu.app.PrefReconcilePort
import com.mutx163.qingyu.app.ScheduleEditDispatcher
import com.mutx163.qingyu.app.TimetableHomeViewMode
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.app.TimetableSaveDispatcher
import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.app.TimetableSettingsModelStore
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.app.TimetableHostDisplayPrefs
import com.mutx163.qingyu.app.TimetableHostLogic
import com.mutx163.qingyu.platform.ai.bind
import com.mutx163.qingyu.pages.timetable.TimetableShareImageModel
import com.mutx163.qingyu.pages.timetable.TimetableShareRequests
import com.mutx163.qingyu.pages.timetable.TimetableStyleMapping
import com.mutx163.qingyu.pages.timetable.shareTimetableImage
import com.mutx163.qingyu.calendar.HolidayPreferences
import com.mutx163.qingyu.calendar.HolidayProvider
import com.mutx163.qingyu.calendar.HolidayService
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.app.WeeklyReportScheduleLogic
import com.mutx163.qingyu.WeeklyReportScheduler
import com.mutx163.qingyu.pages.course.AddCourseSavePayload
import com.mutx163.qingyu.pages.course.CourseDraftState
import com.mutx163.qingyu.pages.course.CourseGroup
import com.mutx163.qingyu.pages.import.CourseAutoRefreshStore
import com.mutx163.qingyu.pages.schedule.ScheduleItemBridge
import com.mutx163.qingyu.pages.schedule.ScheduleItemData
import com.mutx163.qingyu.pages.statistics.StatisticsAnalysisModule
import com.mutx163.qingyu.pages.shell.HomeViewSwitchMotion
import com.mutx163.qingyu.pages.import.warehouse.WarehouseFetch
import com.mutx163.qingyu.pages.about.AboutHttp
import com.mutx163.qingyu.pages.settings.BingGalleryBinaryHttp
import com.mutx163.qingyu.pages.settings.BingGalleryHttp
import com.mutx163.qingyu.platform.OkHttpAboutHttp
import com.mutx163.qingyu.platform.OkHttpBingGalleryBinaryHttp
import com.mutx163.qingyu.platform.OkHttpBingGalleryHttp
import com.mutx163.qingyu.platform.OkHttpWarehouseFetch
import com.mutx163.qingyu.platform.OkHttpWebdavHttpCaller
import com.mutx163.qingyu.sync.WebdavHttpCallers
import com.mutx163.qingyu.platform.AndroidWeatherLocationSource
import com.mutx163.qingyu.platform.OkHttpWeatherHttp
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import com.mutx163.qingyu.weather.WeatherPreferences
import com.mutx163.qingyu.weather.WeatherProvider
import com.mutx163.qingyu.weather.WeatherService
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDateTime

/**
 * 壳的**接线层**（Phase 3.5 · L5，Lead 专属写作用域）。
 *
 * ## 它解决什么
 *
 * Phase 3 把 78 屏页面搬完了，但页面是「纯函数 + 数据入口」形态：状态从哪来、
 * 点了写到哪，都留给宿主。壳以前的做法是**喂演示数据 + 空回调**（137 处 `{}`），
 * 所以「点了没反应」。这一层把真仓储接上去。
 *
 * ## 为什么放在 composeUi 而不是 `composeP1/.../app/`
 *
 * 那里放的是**可复用的宿主层**（`TimetableHost`，将来正式包也用）。
 * 这里放的是**壳专属的装配**：壳有自己的包名、自己的 prefs、自己的导航语义
 * （底部四个槽位 + 页面层），这些东西正式包一样都不要。
 *
 * ## 数据落点
 *
 * 壳的包名带 `.ui`，所以它读写的是**自己的** `FlutterSharedPreferences`——
 * 与正式版（Flutter）的数据互不可见，这是 Android 的包隔离，不是 bug。
 * 好处是：格式是**同一套冻结格式**，将来正式包换成 Compose 时，
 * 把这一层原样搬过去就能直接读用户已有数据。
 *
 * ## 接线现状（2026-12-02 核对；早先的「已知未接线」三条均已过期）
 *
 * 1. **课程操作弹层**：点课程先弹操作层（`actionTarget` → 编辑 / 调课 / 停课 / 删除 / 作业 / 提醒），
 *    不再直接进编辑页。
 * 2. **档案管理**：新建 / 切换 / 改名 / 删除都已落到 `controller`（`ShellPageIndex` 档案页）。
 * 3. **显示偏好**：由 `TimetableHostLogic` 从设置存档推导，不再用宿主默认值。
 */
class ShellWiring(context: Context) {
    lateinit var aiSession: com.mutx163.qingyu.pages.ai.AiSessionViewModel

    /** 应用上下文：宿主需要它读系统侧状态（例如周报开关、通知权限）。 */
    val context: Context = context.applicationContext

    /** 壳自己的存储（`FlutterSharedPreferences`，冻结格式）。两者共用同一个实例。 */
    private val keyValueStore: KeyValueStore = PrefsKeyValueStore(context)

    private val timetableStore: TimetableStore = TimetableStore(keyValueStore)

    /** 课表仓储：壳里所有课表相关状态都从它来。 */
    val timetable: TimetableRepository = TimetableRepository(timetableStore)

    /**
     * 设置模型：**共用 `SettingsPageState` 的 4 页**（通用 / 外观 / 主题管理 / 课程卡片）的读写入口。
     *
     * 与 [timetable] 共用同一个 [TimetableStore]，两者写的键**不重叠**
     * （仓储只写 `timetable_settings` 的 core 4 键，本模型写另外那批显示键），
     * 且都走 `saveSettingsPatch` 的读-合并-写，所以谁都不会覆盖谁。
     */
    val settingsModel: TimetableSettingsModelStore = TimetableSettingsModelStore(timetableStore, timetable)

    /**
     * 启动时 **settings → native pref 单向对账**（Lead 授权的行为接线）。
     *
     * `weeklyReportEnabled` / `liveHideFromRecents` 历史上只有 native pref 一条链路：
     * 开关值写 pref，settings JSON 里那份同名键**写了没人读**（备份/导出读 settings ⇒
     * 永远过期）。settings 现在是唯一真源，启动时按它修一次 pref。
     *
     * 只在 settings 里**存在该键**时覆盖；缺失（Compose 新建档案还没写过）时不动 pref，
     * 避免把「旧版只写 pref、settings 里没这个键」的用户静默关掉。
     *
     * 2026-11-06 口径收窄（hy1 交叉复核，第五轮按其结论逐条修正）：hy1 收窄的是
     * 「**写失败 ≠ settings 一定缺键**」——半写场景下不能假设「写失败会落进
     * 『缺键 ⇒ 不动 pref』这条安全网」。对账决策本身的三条事实（`NativePrefReconcileLogic`）：
     * - 值损坏经 `as? Boolean` 归 null，与缺键合流，**仍是 NO_CHANGE**（不是 ENABLE/CANCEL）；
     * - 「缺键 ⇒ NO_CHANGE」是 `:74` 的**硬分支**（真实存在，不是"必然唯一结局"之外的路）；
     * - 对账中途失败（store 抛）走的是**启动崩溃**路径，不是决策分支。
     * 别把「写失败」直接等价于「键缺失」，也别把 NO_CHANGE 当唯一结局去依赖。
     *
     * 2026-11-09：从构造函数搬到**首帧之后**的执行入口（[reconcileStartupPrefs]）。
     * 它要读整份 `timetable_settings` JSON，还可能在「周报开着」时排一次
     * AlarmManager（跨进程 binder）——两件都与首帧渲染无关，留在构造函数里就是
     * 白让用户多等一截。
     */
    fun reconcileStartupPrefs() {
        reconcileNativePrefsFromSettings()
    }

    private fun reconcileNativePrefsFromSettings() {
        // 判断全在 `NativePrefReconcileLogic`（纯 Kotlin，L0 直测）；这里只做
        // 「读值 → 调决策 → 执行副作用」三件事。
        NativePrefReconcileLogic.reconcile(
            settings = timetableStore.loadSettingsJson(),
            port = object : PrefReconcilePort {
                override fun weeklyReportEnabled(): Boolean =
                    WeeklyReportScheduler.isEnabled(context)

                override fun scheduleWeeklyReport() {
                    val snapshot = timetable.snapshot
                    WeeklyReportScheduler.scheduleNext(
                        context = context,
                        enabled = true,
                        fireAtMillis = WeeklyReportScheduleLogic.nextFireAtMillis(LocalDateTime.now()),
                        title = WeeklyReportScheduleLogic.buildTitle(),
                        body = WeeklyReportScheduleLogic.buildBody(
                            courses = snapshot.courses,
                            currentWeek = snapshot.currentWeek,
                            semesterWeekCount = snapshot.settings.semesterWeekCount,
                        ),
                    )
                }

                override fun cancelWeeklyReport() {
                    WeeklyReportScheduler.cancel(context)
                }

                // 键名与 `pages/ShellPageIndex.kt` 的 keepAlive 落点、`LiveUpdateService` 同源；
                // 此处的写入是「恢复备份后把设置真正应用到运行时」的那一步。
                override fun liveHideFromRecents(): Boolean =
                    context.getSharedPreferences("native_runtime_prefs", Context.MODE_PRIVATE)
                        .getBoolean("hide_from_recents", false)

                override fun writeLiveHideFromRecents(value: Boolean) {
                    context.getSharedPreferences("native_runtime_prefs", Context.MODE_PRIVATE)
                        .edit().putBoolean("hide_from_recents", value).apply()
                }
            },
        )
    }

    /**
     * 读 `timetable_settings` 的**原始 JSON**（组合函数在 `settingsRevision` 变化时调一次）。
     *
     * 「这节课闹钟」的两个提醒键（`classAlarmLeadMinutes` / `classAlarmSkipUi`）属
     * 「提醒」设置族——设置完整模型（P35-settings-model）还没认领它们，这里按原始
     * 键只读，等设置族接线后迁回模型。
     */
    fun loadRawSettingsJson(): Map<String, Any?> = timetableStore.loadSettingsJson()

    /**
     * 设置变更序号：**页面内容重读设置模型**的重组信号。
     *
     * ## 它解决什么（2026-11-02 用户实报）
     *
     * 「外观编辑页改完材质 / 壁纸，返回首页，材质还是旧的；左右滑一下才变成新样式」。
     *
     * 设置存储没有变更通道（只有 `load` / `save`），而首页各视图（周 / 日 / 月）是在
     * **组合期裸调** `settingsModel.load()` 读盘的普通函数调用——它既不是可观察状态，
     * 也不会让 Compose 建立依赖。以前靠「`onBack` / `onOpenPage` 这些不稳定 lambda
     * 在返回首页时补一次重读」，但 Compose 的强跳过（Kotlin 2.x 默认）会把捕获值相等的
     * lambda 记住，整棵页面内容被跳过 ⇒ 返回那一刻没有重组，`load()` 也就没有再跑。
     * 用户随后滑动翻页会改仓储状态、逼出一次重组，新材质才「突然」出现。
     *
     * ## 用法（唯一正确姿势）
     *
     * 需要读整份设置的页面内容：
     * ```kotlin
     * val revision = wiring.settingsRevision            // 订阅：自增时本组合重组
     * val model = remember(revision) { wiring.settingsModel.load() }  // 只在这一刻读盘
     * ```
     *
     * 写者：壳在**回到主屏**时自增一次（`PagesShellActivity` 的 `LaunchedEffect(atRoot)`，
     * 与主题 / 底栏的 `onReloadSettings` 同一时刻）。只增不碰盘，成本是一次重组；
     * 不要在每帧或每次滚动里自增。
     */
    var settingsRevision: Int by mutableIntStateOf(0)

    /**
     * 情侣课表叠加的变更序号（B1 第一阶段 · 2026-11-06）。
     *
     * 背景：情侣页改「叠加颜色 / 周次偏移」走的是 `CouplePartnerPort.saveBinding`——
     * 只写键值存储、**不碰课表仓储**，所以日视图的 `dataVersion`（= 仓储快照）感知不到，
     * 用户改完颜色回日视图看到的是旧色（新接叠加就会犯的「改了没反应」）。
     *
     * 用法与 [settingsRevision] 同一套：情侣页宿主（`f.couple`）退出时自增一次；
     * `c3.day` 把 `wiring.coupleOverlayRevision` 读进组合并算进 `dataVersion`。
     * 只增不碰盘，成本是一次重组。
     */
    var coupleOverlayRevision: Int by mutableIntStateOf(0)

    /**
     * 「课表自动更新」的配置与台账（通用设置页那一整块）。
     *
     * 为什么**不**塞进 [settingsModel]：Dart 侧明确把它另存一个 prefs 键
     * （`lib/services/course_auto_refresh_store.dart:9-18`：台账必须留本机，
     * 不能跟着课表备份/同步跑到别的设备上去）。键名与值类型逐字对齐 Dart。
     */
    val autoRefresh: CourseAutoRefreshStore = CourseAutoRefreshStore(keyValueStore)
    val courseChecks by lazy {
        com.mutx163.qingyu.pages.import.warehouse.WarehouseChecks(keyValueStore, timetable, autoRefresh)
    }

    /**
     * 冷启动的**唯一一次**全量设置解析（A1 · 2026-11-03）。
     *
     * 构造时读一次盘，供首帧前的三个消费方共用（此前各读各的，同一份
     * `timetable_settings` JSON 在首帧前被主线程解析了 4 遍）：
     * 1. 下面 `pageTransitionSpeed` / `enableHaptics` / `homeViewMode` /
     *    `homeSelectedDayOfWeek` 的初值；
     * 2. `PagesShellActivity.setContent` 主题桥的设置初值（`remember(wiring)`）；
     * 3. `PagesShell` 冷启动恢复视图档 `initialRootId`（`remember(wiring)`）。
     *
     * 只当**初值**用：设置页改完返回主屏仍走 `settingsRevision` 自增触发的重读，
     * 那条纪律不变（守卫 `HomeSettingsRefreshGuardTest` 钉着）。
     */
    val initialSettings: TimetableSettingsModel = settingsModel.load()

    /**
     * 页面转场速度（Dart `pageTransitionSpeed`，0.5~2.5，1.0 = 原速）。
     *
     * 设为**可观察状态**：设置页拖滑杆时经 `SettingsHost.onTransitionSpeedChanged`
     * 当场写这里，`NavDisplay` 读到新值后按倍率缩放转场时长 —— 与 Dart
     * `HyperosMotionPlatform.applyUserTransitionSpeed` 的「不重启也立刻变快变慢」一致。
     */
    var pageTransitionSpeed: Double by mutableStateOf(initialSettings.pageTransitionSpeed)

    /**
     * 应用内震动总开关（Dart `enableHaptics`）。
     *
     * 壳在 `PagesShell` 根部按它决定要不要把 [androidx.compose.ui.hapticfeedback.HapticFeedback]
     * 换成空实现 —— 这样 miuix 组件自带的触感（滚轮、滚到尽头）也跟着这个开关走。
     */
    var enableHaptics: Boolean by mutableStateOf(initialSettings.enableHaptics)

    /** 导航返回动画与手势偏好（独立 prefs，对齐 XMillet）。 */
    private val navBackPrefs = NavigationBackPrefs(context)

    var enablePredictiveBack: Boolean by mutableStateOf(navBackPrefs.enablePredictiveBack)
        private set

    var enableSwipeBack: Boolean by mutableStateOf(navBackPrefs.enableSwipeBack)
        private set

    var backAnimationMode: BackAnimationMode by mutableStateOf(navBackPrefs.backAnimationMode)
        private set

    var backExitDirection: BackExitDirection by mutableStateOf(navBackPrefs.backExitDirection)
        private set

    fun reloadNavigationBackPrefs(): Boolean {
        val predictiveChanged = enablePredictiveBack != navBackPrefs.enablePredictiveBack
        enablePredictiveBack = navBackPrefs.enablePredictiveBack
        enableSwipeBack = navBackPrefs.enableSwipeBack
        backAnimationMode = navBackPrefs.backAnimationMode
        backExitDirection = navBackPrefs.backExitDirection
        return predictiveChanged
    }

    /** 导航跳转防连点锁（对齐 XMillet `CardClickLock`）。 */
    val cardClickLock = CardClickLock()

    fun updateEnablePredictiveBack(enabled: Boolean) {
        if (enablePredictiveBack == enabled) return
        enablePredictiveBack = enabled
        navBackPrefs.enablePredictiveBack = enabled
        com.mutx163.qingyu.infra.ReportActionTrail.navigationPreference("predictive_$enabled")
    }

    fun updateEnableSwipeBack(enabled: Boolean) {
        if (enableSwipeBack == enabled) return
        enableSwipeBack = enabled
        navBackPrefs.enableSwipeBack = enabled
        com.mutx163.qingyu.infra.ReportActionTrail.navigationPreference("swipe_$enabled")
    }

    fun updateBackAnimationMode(mode: BackAnimationMode) {
        if (backAnimationMode == mode) return
        backAnimationMode = mode
        navBackPrefs.backAnimationMode = mode
        com.mutx163.qingyu.infra.ReportActionTrail.navigationPreference("mode_${mode.name.lowercase()}")
    }

    fun updateBackExitDirection(direction: BackExitDirection) {
        if (backExitDirection == direction) return
        backExitDirection = direction
        navBackPrefs.backExitDirection = direction
        com.mutx163.qingyu.infra.ReportActionTrail.navigationPreference("dir_${direction.name.lowercase()}")
    }

    // ── 首页课表的「周 / 日」展开态（2026-11-02）────────────────────────────
    //
    // 原版 Flutter 里，日视图**不是一页路由**，而是首页内部的一种展开态：
    // 点星期栏某一天 / 底栏「日」，选中那天从网格列位长到整屏，底栏始终保留
    // （`day_view_transition_controller.dart` 的 `toggle`）。迁移到 Compose 后曾把它做成
    // 独立页面 `c3.day`：周→日是「推一页」、底栏切换是「替换栈底」，miuix 按 pop 播
    // 「从左侧滑入」——与原版差得很远（2026-11-02 用户实报）。
    //
    // 现在周 / 日共用同一个首页宿主（`c1.week`），切换只改下面这三个状态，
    // 不碰返回栈 ⇒ 不存在路由转场，展开动画由页面自己按 2141 简单面板（宽高因子+裁剪）播。

    /** 首页课表当前停在周视图还是日视图（Dart `timetableHomeViewMode`）。 */
    var homeViewMode: TimetableHomeViewMode by mutableStateOf(initialSettings.timetableHomeViewMode)

    /**
     * 本次周↔日切换**是否要 `animateTo`**（来源判据）。`false` = 直接 `snapTo`。
     *
     * 用户口径（2026-11-04）：底栏「周/日」两格互点 = 横滑（`animate=true` + [homeViewSwitchHorizontal]=true）；
     * 从别页切回课表 = 只让 Pager 横滑（`animate=false`，页面 snapTo）；
     * 点星期栏 / 页内关闭 = 默认 `animate=true`（上下翻）。系统「减少动画」仍优先 snapTo。
     *
     * **例外（2026-11-11 用户真机反馈）**：`日 ↔ 月` 这一对**跨过了周档**（三档在几何上是
     * `日 | 周 | 月` 并排），播横滑会把中间的周网格露出来 —— 用户报「切月↔日时画面在周视图
     * 停了一下」。判据在 [HomeViewSwitchMotion.directAcrossWeek]，命中时这里被强制收成
     * `false`（两档当帧落定、直达）。相邻档（周↔日、周↔月）不受影响。
     */
    var homeViewSwitchAnimate by mutableStateOf(true)

    /**
     * 本次周↔日切换**几何是否走横滑**（translateX）：`true` = 周内容左出、日内容右入；
     * `false` = 原 heightFactor 上下翻。与 [homeViewSwitchAnimate] 正交：
     * 底栏两格互点 `(animate=true, horizontal=true)`；点星期栏/页内关闭默认 horizontal=false。
     */
    var homeViewSwitchHorizontal by mutableStateOf(false)

    /**
     * 本次页内横向切换方向（`+1` = 目标在右，从右滑入；`-1` = 目标在左，从左滑入）。
     * 由 [switchHomeViewMode] 按 [homeDockIds] 与 [HomeViewSwitchMotion.slideDirection] 计算。
     */
    var homeViewSwitchDirection by mutableIntStateOf(1)

    /**
     * 当前底栏排列（由 [PagesShellActivity] 的 `SideEffect` 写入），供页内三档横滑判方向。
     * 空表时 [HomeViewSwitchMotion.slideDirection] 回退默认顺序 `日 | 周 | 月`。
     */
    var homeDockIds: List<String> = emptyList()

    /**
     * **外层主屏 Pager 是否正在滑行**（`PagerState.isScrollInProgress`，由壳侧
     * [PagesShellActivity] 的 `SideEffect` 写入，接线 E，2026-11-12）。
     *
     * 用途：外层底栏左右滑期间，页内周/日/月切换若再起一段动画，会叠出「滑行中又抖一下」。
     * 为 `true` 时页内当帧落定（`shouldSnap`），不额外播动画。
     *
     * 默认 `false` 是刻意的**惰性默认**：不接线时恒 `false` ⇒ 全部路径与接线前完全一致。
     */
    var homePagerScrolling by mutableStateOf(false)

    /**
     * 主屏 Pager 当前是否停在课表首页（`c1.week`）。
     *
     * 首页更新弹窗只在这个值为 true 时出现：用户在其它底栏页时检查完成，不该被弹窗打断
     *（旧 Flutter 版用 `ModalRoute.of(context)?.isCurrent` 表达同一件事）。
     */
    var homeDockActive by mutableStateOf(true)

    /** 日视图「正看着」的那一周（底栏「日」进入时取当前浏览周）。 */
    var homeSelectedWeek: Int by mutableIntStateOf(
        timetable.snapshot.currentWeek.coerceAtLeast(1),
    )

    /** 日视图「正看着」的那一天（1..7；Dart `timetableLastViewedDayOfWeek`）。 */
    var homeSelectedDayOfWeek: Int by mutableIntStateOf(
        initialSettings.timetableLastViewedDayOfWeek.coerceIn(1, 7),
    )
    var homeMonthDate by mutableStateOf(LocalDate.now())
    var homeNavigationRevision by mutableIntStateOf(0)
    var pendingCourseDetailId by mutableStateOf<String?>(null)
    var courseDetailPanel by mutableStateOf<String?>(null)
    var overviewSortMode by mutableStateOf(com.mutx163.qingyu.pages.course.CourseOverviewSortMode.ADDED)
    var widgetPreviewType by mutableStateOf<String?>(null)
    var appearanceEditorSessionId by mutableStateOf<String?>(null)

    /** 设置落盘串行、离屏（整份档案 JSON 的重编码很贵，不能堵主线程）。 */
    private val homeViewPersistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val homeViewPersistMutex = Mutex()

    /**
     * 切周 / 日 / 月档（Dart `timetableHomeViewMode` 的写入口）。
     *
     * 只在真的换档时改状态：重复点当前档不写盘、也不触发动画（Dart
     * `timetable_dock_actions.dart` 的「重复点日/周 Tab 无动作」同口径）。
     *
     * 方向由 [HomeViewSwitchMotion.slideDirection] 按 [homeDockIds] 计算；
     * 包括 `日 ↔ 月` 在内的任意两档都由 `TimetableWeekPage` 单状态机直接互切，不再强制直达。
     */
    fun switchHomeViewMode(
        mode: TimetableHomeViewMode,
        animate: Boolean = true,
        horizontal: Boolean = false,
    ) {
        // 每次调用都显式落一次来源标志，先记再判「是否换档」，避免上一次的值残留：
        // 底栏三格互点：animate=true, horizontal=true（横向 translateX + 官方弹簧）；
        // 跨页切回课表：animate=false（snap，只让外层 Pager 滑）；
        // 点星期栏 / 页内关闭：默认 animate=true, horizontal=false（日↔周保留上下翻）。
        homeViewSwitchAnimate = animate
        homeViewSwitchHorizontal = horizontal
        if (mode == homeViewMode) return
        homeViewSwitchDirection = HomeViewSwitchMotion.slideDirection(homeViewMode, mode, homeDockIds)
        homeViewMode = mode
        homeViewPersistScope.launch {
            homeViewPersistMutex.withLock {
                runCatching { settingsModel.saveHomeViewMode(mode) }
            }
        }
    }

    /** 记下日视图正在看的那一天/周（翻页停稳、点某天、底栏进入都走这里）。 */
    fun setHomeSelection(week: Int, dayOfWeek: Int) {
        val normalizedWeek = week.coerceAtLeast(1)
        val normalizedDay = dayOfWeek.coerceIn(1, 7)
        homeSelectedWeek = normalizedWeek
        if (normalizedDay == homeSelectedDayOfWeek) return
        homeSelectedDayOfWeek = normalizedDay
        homeViewPersistScope.launch {
            homeViewPersistMutex.withLock {
                runCatching { settingsModel.saveLastViewedDayOfWeek(normalizedDay) }
            }
        }
    }

    /**
     * 节假日数据（设备级状态：年度缓存 / 自定义假期 / 更新日志），2026-10-29 新增。
     *
     * 三处共用同一份实例，这就是「一处改、多处跟着变」的前提：
     * 1. 设置页的「节假日标记」两页（`b.holiday` / `b.holidayAdvanced`）；
     * 2. 月视图的节假日底色与补班标记（`MonthViewHost(holidayData = …)`，下一步接）；
     * 3. 桌面小组件 / 超级岛（`HolidayData.holidayDateKeysForSnapshot()`）。
     *
     * 读的是**壳自己**的 `FlutterSharedPreferences`（与正式版同一套冻结格式），
     * 键 `holiday_data_<year>`（年度数据）与 `custom_holidays`（用户自建），与
     * `lib/services/holiday_service.dart:36-37` 逐字一致。
     *
     * `builtinJson` 注入的是 APK 内兜底资产 `assets/holidays/<year>.json`；
     * 远端两个端点都失败且本地无缓存时用它（Dart `_loadBuiltin`，`:245-253`）。
     */
    val holiday: HolidayProvider by lazy {
        HolidayProvider(
            service = HolidayService(http = com.mutx163.qingyu.platform.OkHttpHolidayHttp()),
            preferences = HolidayPreferences(keyValueStore),
            builtinJson = ::builtinHolidayJson,
        )
    }

    /**
     * 读内置节假日资产；该年没有文件（或读失败）返回 null。
     *
     * 放在这里而不是 `calendar/`：`calendar` 是**纯 Kotlin 模型目录**，一旦 import
     * `android.content.res.AssetManager`，`scripts/test-kotlin-module.ps1` 会把整个目录
     * 跳过，全队 L0 都会少掉节假日那一层（见脚本里 `sharedModelDirs` 的说明）。
     */
    private fun builtinHolidayJson(year: Int): String? = runCatching {
        context.assets.open("holidays/$year.json").bufferedReader().use { it.readText() }
    }.getOrNull()

    /**
     * 天气（设备级状态：开关 / 城市 / 预报缓存），2026-10-29 从 `ShellPageIndex` 的
     * `remember` 挪到这里。
     *
     * ## 为什么必须挪
     *
     * 课表的**两个入口**（底部坞 `DockSlot.TIMETABLE` 与页面层 `c1.week`）都要弹课程操作层，
     * 弹层里有「天气」行。provider 原先只在 `ShellPageIndex` 的 `remember` 里造一份，
     * 底部坞那条路根本拿不到 ⇒ 同一次点击从两个入口进去，一个有天气行、一个没有。
     *
     * 挪进 `ShellWiring` 后全 App 只有**一份**（`rememberShellWiring` 保证），
     * 与 Dart 把 `WeatherProvider` 挂在 Navigator 之上同一语义：
     * 设置页改城市 → 弹层那一行跟着变。
     *
     * 它同时被三处消费：设置页 `b.weather`、选城页 `j.weatherCity`、课表操作弹层。
     */
    val weather: WeatherProvider by lazy {
        // 用户 2026-11-14 决定：全软件网络请求改走 OkHttp。天气先用 platform/ 的
        // OkHttpWeatherHttp（宽超时 + 失败分类）；等 infra/QingyuHttp 地基落地后切过去复用。
        val service = WeatherService(OkHttpWeatherHttp())
        WeatherProvider(
            service = service,
            preferences = WeatherPreferences(PrefsKeyValueStore(context)),
            locationSource = AndroidWeatherLocationSource(
                context = context,
                reverseGeocode = { lat, lon -> service.reverseGeocode(lat, lon) },
                networkGeocode = { service.networkGeocode() },
            ),
        )
    }

    /**
     * 冷启动首帧前把「上次的天气」同步读进内存（只读盘、不发网，见
     * [WeatherProvider.loadCached]）。
     *
     * 必须在这里（而不是页面里的 `LaunchedEffect`）：首帧组合时天气行是按
     * `forecast` 现算的，等 IO 协程跑完 `initialize()` 才填充，用户看到的就是
     * 「卡片先画好，过一会儿突然多出一行天气」。缓存命中时首帧就带着天气；
     * 没缓存时 `isAwaitingData` 立刻为真，日卡先占住那一行的高度。
     *
     * 放在 `weather` 声明**之后**：Kotlin 的 `init` 块与属性初始化按书写顺序执行，
     * 写在前面的 init 里碰 `by lazy` 的委托会 NPE。
     */
    init {
        weather.loadCached()
        // WebDAV 生产发送实现：组合根安装一次，传输层只拿接口（页面层不 import platform）。
        WebdavHttpCallers.installed = OkHttpWebdavHttpCaller()
        // 二维码编码实现（ZXing）：同款安装一次。QrEncodeModel 在 pages/statistics 只留接口，
        // 实现放 platform/，这样 L0 共享面不必把 zxing jar 塞进 classpath。
        com.mutx163.qingyu.pages.statistics.charts.QrEncodeModel.install(
            com.mutx163.qingyu.platform.ZxingQrEncoder,
        )
        // 局域网页二维码（share/qr）同款：接口留域内，ZXing 实现在 platform/。
        com.mutx163.qingyu.share.qr.QrEncoder.install(
            com.mutx163.qingyu.platform.ZxingTransferQrEncoder,
        )
        // 图片加载（Coil）：Coil 需要 Context，组合根在壳构造时装一次；网络层复用唯一 OkHttp 客户端。
        com.mutx163.qingyu.platform.AndroidImageLoader.shared.install(context)
    }

    /**
     * 适配仓抓取的**唯一构造点**（组合根）：`OkHttpWarehouseFetch` 实现页面依赖的
     * [WarehouseFetch] 接口。页面宿主只收接口，不在页面层 new OkHttp 实现——这是
     * 2026-11-14「页面只依赖接口、实现集中在 platform/」那条架构规矩的落地。
     */
    val warehouseFetch: WarehouseFetch by lazy { OkHttpWarehouseFetch() }
    val createAiClient: () -> com.mutx163.qingyu.pages.ai.AiClient = { com.mutx163.qingyu.platform.OkHttpAiClient() }

    /**
     * 关于页 HTTP 的**唯一构造点**（组合根）：OkHttpAboutHttp 实现页面依赖的 [AboutHttp]。
     * 页面宿主只收 aboutHttp: AboutHttp，不在页面层 new 实现类——同 [warehouseFetch] 的架构口径。
     */
    val aboutHttp: AboutHttp by lazy { OkHttpAboutHttp() }
    /**
     * Bing 壁纸两处 HTTP 的**唯一构造点**（组合根）：清单 JSON 走 [BingGalleryHttp]，
     * 原图流式走 [BingGalleryBinaryHttp]。页面宿主只收接口，不在页面层 new 实现类。
     */
    val bingGalleryHttp: BingGalleryHttp by lazy { OkHttpBingGalleryHttp() }
    val bingGalleryBinaryHttp: BingGalleryBinaryHttp by lazy { OkHttpBingGalleryBinaryHttp() }

    /**
     * 从课表空档进加课页时要预填的 `(星期, 节次)`。
     *
     * 放这里而不是 `remember` 在 Composable 里，是因为「点空档」发生在课表槽位，
     * 而加课页在页面层渲染——两者不是同一棵子树，共享不到局部状态。
     * 用完即清（见 [clearAddCourseSeed]），否则下次从按钮进加课页会被上次的坑位污染。
     */
    var pendingAddCourseSeed: Pair<Int, Int>? = null

    /**
     * 长按空档拖出的**多节跨度** `(星期, 起节, 止节)`；null = 没拖（加课页默认两节）。
     *
     * 只在与 [pendingAddCourseSeed] 的星期 / 起节一致时才生效（见 [pendingAddCourseEndSection]）：
     * 散落各处的「清 seed」不用逐个跟着清它，seed 一清它就自动作废。
     */
    var pendingAddCourseSpan: Triple<Int, Int, Int>? = null

    /** 加课页要预填的止节：跨度与当前 seed 对得上才给，否则 null（页面按起节 +1）。 */
    val pendingAddCourseEndSection: Int?
        get() {
            val seed = pendingAddCourseSeed ?: return null
            val span = pendingAddCourseSpan ?: return null
            return if (span.first == seed.first && span.second == seed.second) span.third else null
        }

    /** 从课表点某门课进加课页时要带进去的编辑对象；null = 新建。 */
    var pendingEditCourse: Course? = null

    internal var activeCourseDraft: CourseDraftState? = null

    /**
     * 从课程总览点某个课程组进编辑页时要带进去的**整组**；null = 不是组编辑。
     *
     * 与 [pendingEditCourse] 同属「跨子树传一次、用完即清」的意图载体：
     * 课程总览页的行是「同名课聚合组」，Dart 侧 `AddCourseScreen(courseGroup: group)`
     * 编辑的是整组（改名走 `updateCourseGroup`），不是单门课。
     * 两者互斥：组编辑只填本字段，单课编辑只填 [pendingEditCourse]。
     */
    var pendingEditGroup: CourseGroup? = null

    /**
     * 「作业行 → 查看课程」时要带进加课页的**来源周次**（2026-10-29 任务族复刻收口）。
     *
     * Dart 侧 `task_list_screen.dart:346-357` 是
     * `AddCourseScreen(course: course, initialWeek: task.sourceWeek)`：点作业行的「查看课程」
     * 不只看那门课，还要把课程周次区间的**起点定位到这条作业的来源周**。
     * 与 [pendingEditCourse] 同属「跨子树传一次、用完即清」的意图载体（见 [clearAddCourseIntent]）。
     */
    var pendingEditWeek: Int? = null

    /**
     * 从课程操作弹层点「加作业」时要带进作业页的预选课程（T1）。
     *
     * 与 [pendingEditCourse] 同生命周期：都是「跨子树传一次、用完即清」的意图载体。
     */
    var pendingTaskCourse: Course? = null

    /**
     * 从日视图课卡的「作业」胶囊进来时要带的**来源周**
     *（Dart `taskForm(initialCourse:, initialWeek: week)`，`day_view_course_agenda_card.dart:174-183`）。
     *
     * 不传时 `d2.addTask` 退回仓储当前周；跨周查看日视图（翻到第 5 周）时来源周会记成
     * 「今天这一周」，作业与那节课就对不上了。与 [pendingTaskCourse] 同生命周期。
     */
    var pendingTaskWeek: Int? = null

    /**
     * 从任务清单点某条任务进入编辑页时要带进去的对象；null = 新建（T1 收尾 · 2026-10-28）。
     *
     * 与 [pendingTaskCourse] 互斥使用：进「编辑任务」时用本字段，进「添加任务」时清空它。
     * `d2.addTask` 分支据此选择「载入已有任务」还是「预选课程新建」。
     */
    var pendingTaskForEdit: com.mutx163.qingyu.core.CourseTask? = null

    /**
     * 从考试列表点某场考试进入编辑页时要带进去的对象；null = 新建（F10 · 2026-10-29）。
     *
     * 与 [pendingTaskForEdit] 同一范式：`d3.examList` 写、`d3.addExam` 读，用完即清。
     * 没有它，`d3.addExam` 只可能是「新建」——清单 §二 F10 记的
     * 「`isEditing` 永远是 false ⇒ 编辑既有考试这条路根本不存在」正是缺这一条。
     */
    var pendingEditExam: com.mutx163.qingyu.core.Exam? = null

    /**
     * 从日程列表点某条日程进入编辑页时要带进去的对象；null = 新建。
     *
     * 与 [pendingEditCourse] 同属「跨子树传一次、用完即清」的意图载体：日程槽位（或索引里的
     * 日程列表）与添加/编辑页是两棵子树，共享不到局部状态。
     */
    var pendingScheduleEdit: ScheduleItemData? = null

    /** 从某一次重复日程进入编辑/删除时带的 occurrenceDate（`yyyy-MM-dd`）；null = 非单次编辑。 */
    var pendingScheduleOccurrenceDate: String? = null

    /** 新建日程时的默认日期（`yyyy-MM-dd`）；null 时页面自己取今天。 */
    var pendingScheduleInitialDate: String? = null

    /**
     * 从星期栏点进日视图时要打开的那一天（1..7）；`null` = 没有具体意图。
     *
     * 2026-10-30 修 P0-2：此前 `c3.day` 的 `initialDayOfWeek` 恒取 `LocalDate.now()`，
     * 点「周五」进去看到的永远是**今天**。现在由星期栏写入、日视图读完立即清空
     * （一次性意图，不该约束之后的翻页）。
     */
    var pendingDayViewDayOfWeek: Int? = null

    /**
     * 取出并**清空**「点哪天进日视图」的意图。
     *
     * 必须原子地读一次就清：`c3.day` 分支每次进入都会重组多次，用裸读会让同一次
     * 打开多轮读取都拿到同一个值（看着没问题），但下一次**从底栏或菜单**进日视图时
     * 就会沿用上次点的那天 —— Dart 侧是 `Navigator` 带参数的一次性传参，没有这个残留。
     *
     * @return 1..7；没有意图时 null（页面自己落今天）。
     */
    fun consumeDayViewDayOfWeek(): Int? {
        val value = pendingDayViewDayOfWeek
        pendingDayViewDayOfWeek = null
        return value
    }

    fun clearScheduleIntent() {
        pendingScheduleEdit = null
        pendingScheduleOccurrenceDate = null
        pendingScheduleInitialDate = null
    }

    /**
     * 时间模板「编辑节次」页要打开哪一套（P35-TS，2026-10-29）。
     *
     * `d3.timeSchemes`（列表页宿主）写、`d3.timeSchemeEditor`（编辑页宿主）读：
     * 两者是**两条独立的壳路由分支**，共享不到局部状态，与 [pendingEditCourse] 同属
     * 「跨子树传一次、用完即清」的意图载体。用完由编辑页宿主清空（返回时清）。
     */
    var pendingTimeSchemeEditId: String? = null

    /**
     * 统计深度分析页当前要打开的模块（ST1）：`e.statistics` 的 `onOpenAnalysis` 写入、
     * `e.analysis` 读取。
     *
     * 为什么放这里：`e.statistics` 与 `e.analysis` 是**两个独立的路由分支**，不是同一棵子树，
     * 共享不到局部状态；与 [pendingEditCourse] 同属「跨子树传一次」的意图载体。
     * 默认 `TREND` 与页面原有的写死值一致，避免未设置时行为变化。
     */
    var pendingAnalysisModule: StatisticsAnalysisModule = StatisticsAnalysisModule.TREND

    fun clearAddCourseIntent() {
        pendingAddCourseSeed = null
        pendingAddCourseSpan = null
        pendingEditCourse = null
        pendingEditGroup = null
        pendingEditWeek = null
    }

    /**
     * 顶栏「更多」菜单 → 添加课程时的统一预填（Dart `timetable_screen.dart:1745-1752`
     * 的 `openCourseForm`：`AddCourseScreen(initialWeek: _visibleWeek, initialDayOfWeek: …)`）。
     *
     * 三个视图的顶栏菜单都走这里：带**当前浏览周**与**今天星期几**。
     * 只带星期不带节次 —— Dart 不传 `initialStartSection`，页面默认从第 1 节起，
     * 所以 [pendingAddCourseSeed] 的第二节固定 1 与页面默认值等价，不会预填错节次。
     *
     * @param browseWeek 当前浏览的周（= 仓储 `currentWeek`，三个视图同源）。
     */
    fun seedAddCourseFromMenu(browseWeek: Int) {
        pendingAddCourseSeed = LocalDate.now().dayOfWeek.value to 1
        pendingAddCourseSpan = null
        pendingEditCourse = null
        pendingEditGroup = null
        pendingEditWeek = browseWeek
    }

    /**
     * 底栏「分享课表图片」的宿主侧实现（Dart `home_menu_catalog.dart:101-118`）。
     *
     * 底栏在任何主屏页都能被点（不在课表页也一样），而「正看着哪一周」只有课表页自己知道；
     * Dart 的兜底口径正是 `provider.currentWeek` + 周视图。这里同一口径：周次取仓储
     * `currentWeek`，图取周图。课表页顶栏的分享仍走页面自己的
     * `TimetableHost.shareCurrentView`（能带日视图那一天的上下文），两条入口共用
     * [TimetableShareRequests] 同一份组装，不各写一套导图逻辑。
     */
    fun shareCurrentWeekImage(context: Context) {
        val snapshot = timetable.snapshot
        val model = settingsModel.load()
        val style = TimetableStyleMapping.weekViewStyle(model)
        val visibleDays = TimetableHostLogic.visibleDayNumbers(
            TimetableHostDisplayPrefs.fromSettings(model).hideWeekends,
        )
        shareTimetableImage(
            context = context.applicationContext,
            doc = TimetableShareRequests.weekDocument(
                courses = snapshot.courses,
                week = snapshot.currentWeek,
                settings = snapshot.settings,
                style = style,
                visibleDays = visibleDays,
                today = LocalDate.now(),
            ),
            // 与 `TimetableHost.shareCurrentView` 同一份导出宽度算式（屏宽 dp）。
            exportWidthDp = TimetableShareImageModel.exportWidthDp(
                context.resources.displayMetrics.widthPixels /
                    context.resources.displayMetrics.density,
            ),
        )
    }

    /**
     * 加课页的保存载荷 → 仓储。
     *
     * `AddCoursePage` 的 KDoc 明确写着「保存载荷交给壳层落盘，由壳层按 mode 分派」，
     * 所以这个分派属于宿主职责，不是页面职责。
     */
    fun applyAddCourseSave(payload: AddCourseSavePayload) {
        // **整组替换**，不是逐课 update：编辑态删掉的课次必须真的从仓储消失。
        // 判据等价关系由 `TimetableHostLogicTest` 的跨层契约测试钉住：
        // 编辑 ⟺ `payload.targetGroupName != null`（所以这里只传组名，不传 mode）。
        TimetableSaveDispatcher.applySave(
            port = timetable,
            originalGroupName = payload.targetGroupName,
            courses = payload.courses,
        )
    }

    /**
     * 编辑态删除。
     *
     * 壳目前只以**单课形态**进编辑页（没有 courseGroup 上下文），所以走 SingleCourse
     * （Dart `add_course_screen.dart:448-473`）；将来接组编辑入口时，
     * 这里把 `originalGroupName` 传成组名就会自动走整组删除（`:1406-1425`），分派器不用改。
     *
     * @return true 表示删除成功（调用方据此决定是否关页）
     */
    fun deleteEditingCourse(): Boolean {
        // 编辑上下文二选一：组编辑（课程总览入口）传组名 → WholeGroup；
        // 单课编辑传 initialCourse → SingleCourse。resolveDeleteTarget 自带这条优先级。
        val target = TimetableSaveDispatcher.resolveDeleteTarget(
            originalGroupName = pendingEditGroup?.name,
            initialCourse = pendingEditCourse,
        ) ?: return false
        return try {
            TimetableSaveDispatcher.applyDelete(timetable, target)
            true
        } catch (_: Exception) {
            // Dart 口径：落盘失败**不报成功、不关页**，由页面弹 deleteFailed。
            false
        }
    }

    /**
     * 日程页的保存载荷 → 仓储（新增 / 改全部 / 改这一次）。
     *
     * 分派判据在 [ScheduleEditDispatcher]（纯 Kotlin，已单测）：新建 → add；正在编辑某一次发生
     * 且用户选「只这一次」→ updateOccurrence；否则 → update（改整条/整系列）。
     *
     * @return true 表示保存成功（调用方据此决定是否关页）；失败留在页面上，不假装成功。
     */
    fun saveScheduleItem(draft: ScheduleItemData, applyToAll: Boolean?): Boolean {
        return try {
            val existing = timetable.snapshot.scheduleItems.firstOrNull { it.id == draft.id }
            val core = ScheduleItemBridge.toCore(draft, preserveCreatedAt = existing?.createdAt)
            ScheduleEditDispatcher.save(
                port = timetable,
                item = core,
                isNew = existing == null,
                // 「单次编辑」= 草稿带了发生日 **并且** 目标确实是重复系列（根或覆盖行）。
                // 只凭 `occurrenceDate != null` 判会把**跨天 / 单日的单次日程**误分派成
                // `updateOccurrence`：它会造一条只继承不到列表里的覆盖行、并给原条目打 exception，
                // 用户看到的是「整段日期只改了一天」。发布版的范围框也只对重复日程出现。
                isOccurrenceEditing = draft.occurrenceDate != null &&
                    (existing?.isRecurring == true || existing?.seriesId != null),
                applyToAll = applyToAll,
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * 日程页的删除 → 仓储（删整条/整系列 或 只删这一次）。
     *
     * @return true 表示删除成功（调用方据此决定是否关页）。
     */
    fun deleteScheduleItem(item: ScheduleItemData, applyToAll: Boolean?): Boolean {
        return try {
            val core = ScheduleItemBridge.toCore(item)
            ScheduleEditDispatcher.delete(
                port = timetable,
                item = core,
                isOccurrenceEditing = item.occurrenceDate != null,
                applyToAll = applyToAll,
            )
            true
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * 取（并在首次组合时构造）壳的接线层。
 *
 * 用 `applicationContext`：仓储要活过 Activity 重建，持有 Activity 的 Context 会泄漏。
 */
@Composable
fun rememberShellWiring(): ShellWiring {
    val activity = LocalContext.current as androidx.activity.ComponentActivity
    val provider = androidx.lifecycle.ViewModelProvider(activity)
    val wiring = provider[ShellWiringViewModel::class.java].wiring
    wiring.aiSession = provider[com.mutx163.qingyu.pages.ai.AiSessionViewModel::class.java]
    wiring.aiSession.bind(wiring.timetable) { wiring.holiday.snapshot.logs }
    com.mutx163.qingyu.platform.ReportSceneMonitor.Bind(wiring)
    return wiring
}

class ShellWiringViewModel(application: android.app.Application) : androidx.lifecycle.AndroidViewModel(application) {
    val wiring = ShellWiring(application)
}
