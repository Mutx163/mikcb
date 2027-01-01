package com.mutx163.qingyu.pages.shell

import com.mutx163.qingyu.core.WeekCalculator
import java.time.LocalDate

/**
 * 首页底栏（玻璃坞）**槽位排列**的解析 —— 纯 Kotlin，不含 Compose 依赖。
 *
 * ## 它解决的是什么
 *
 * Flutter 版的底栏按钮是用户可编排的（设置 → 首页与导航 → 自定义底栏按钮，
 * `lib/screens/settings/settings_home_navigation.dart`），底栏渲染时走
 * `resolveGlassDockActionIds(settings)`（`lib/widgets/home_menu_catalog.dart:536-556`）：
 * 读 `glassDockActions`、丢掉不可见/未知 id、去重保序、空表回退
 * `HomeDockMenu.defaultActions`（tag `v2.1.4.1`
 * `lib/models/settings/timetable_settings_enums.dart:216` = `['day','week']`）。
 *
 * Compose 壳此前把底栏写死成「课表 / 日程 / 任务 / 设置」四项
 * （`PagesShellActivity.dockItems`），于是设置里改底栏**一点效果都没有**
 * —— 这正是本轮审核要修的 P0。本对象是那段解析逻辑在 Kotlin 侧的**唯一落点**：
 * 渲染层只负责把 id 画成图标和文字，顺序与取舍全在这里。
 *
 * ## 为什么「可跳转」由调用方注入
 *
 * Dart 侧判断一个 id 能不能留在底栏，靠 `homeMenuEntryById(id)` 在目录里查得到
 * 且 `visible()` 为真。Kotlin 侧的目录在设置模型（`SettingsGlassDockEditorPage.catalog`）
 * 与壳页面映射（`shellTimetableMenuPageId`）两处，都在 `main` 源集里。
 * 本对象属于 `pages/shell`，L0 单测只编这个目录 + 共享模型目录，直接 import
 * 那两个目录会让模块单测编不过（要么加 `-ExtraSources`，要么把验证面缩小）。
 * 所以把「这个 id 有没有去处」做成一个谓词参数：单测注入假表就能把取舍规则
 * 全部钉住，生产侧传壳里那一张真表。
 *
 * ## 和 Dart 的一处**有意差异**
 *
 * Dart 的底栏条目一旦在目录里就保留，点击时再决定「内嵌切换」还是「推路由」。
 * 本仓当前只有 4 个可在主屏内切换的宿主（周 / 日 / 任务 / 设置），其余目录页
 * 都靠推路由打开（底栏让位）。所以本对象**不丢弃**这些 id（它们仍然可用），
 * 只保证顺序与上限，内嵌 / 推页的分流交给 [isRootCapable]。
 */
object HomeDockNavModel {

    /** `kGlassDockActionDay`（`home_menu_catalog.dart:534`）：切到日课表视图。 */
    const val ACTION_DAY = "day"

    /** `kGlassDockActionWeek`（`home_menu_catalog.dart:535`）：切到周课表视图。 */
    const val ACTION_WEEK = "week"

    /** 圆钮默认绑定的动作（`glassDockButtonEntryId` 缺省值）。 */
    const val ACTION_ADD_COURSE = "addCourse"

    /**
     * **开发壳专属**的「页面索引」条目 id —— 不是 Dart 的目录项。
     *
     * 索引页（`ShellPageIndexScreen`）是 L4 逐页对照的入口：78 屏里有一批页
     * 不在任何用户菜单路径上，没有它就是「真机上一个都点不到」
     * （`docs/plans/2026-10-27-compose-phase3-l4-checklist.md`）。
     *
     * 它只在**用户还没自定义过底栏**（`glassDockActions` 为空）时追加到排列末尾：
     * 一旦用户动过底栏，就完全按存档来，不把开发件混进用户的排列。
     *
     * 2026-11-10 用户拍板：索引页当**预览导航**用，要保留、要可达 —— 已登记进底栏编辑器
     * 候选（`SettingsGlassDockEditorPage.catalog`），用户可自行加 / 删；拆壳（R2）时
     * 连同 `PagesShellActivity` 一起删。
     */
    const val DEV_INDEX_ID = "index"

    /** `HomeDockMenu.maxSlots`（`timetable_settings_enums.dart:217`）。 */
    const val MAX_SLOTS = 5

    /**
     * `HomeDockMenu.defaultActions`（tag `v2.1.4.1`
     * `lib/models/settings/timetable_settings_enums.dart:216`）= `['day','week']`。
     *
     * 2026-11-10 用户拍板「默认就跟旧版本一致」：底栏出厂只有日/周两格，**不含**
     * `tasks`。空排列（没改过、或用户把 key 清掉）时回退到这一份，与发布版完全一致。
     */
    val DEFAULT_IDS: List<String> = listOf(ACTION_DAY, ACTION_WEEK)

    /**
     * 视图动作（不是页面）：点它切首页内容，不推路由。
     *
     * `monthView` 与 `day` / `week` 同一条口径 —— Dart 的月视图是**底栏内嵌页**
     * （`home_menu_route_registry.dart:128-135` 的 `monthView`），点开时底栏常驻。
     */
    val VIEW_ACTION_IDS: Set<String> = setOf(ACTION_DAY, ACTION_WEEK, "monthView")

    /** 视图动作也算「有去处」（它们由首页自己处理，不走页面映射表）。 */
    fun isViewAction(id: String): Boolean = id in VIEW_ACTION_IDS

    /**
     * 主屏内可直接切换内容、**底栏保留**的 id。
     *
     * ## 口径来源：Dart 的 `_inlineDockPageDescriptors`
     *
     * Dart 把底栏条目的去处分成两张表（`lib/screens/home_menu_route_registry.dart`）：
     * **内嵌页**（`inlineDockPages`，点开在首页栈内切内容区、坞常驻）与**推入路由页**
     * （`catalogPages`，点开推一层、坞被盖住）。这里逐条对齐 Dart 的内嵌表 ——
     * 该表里有、且本仓已经具备页面的 id 全部列进来；视图动作（day / week / monthView）
     * 由 [isViewAction] 单独放行，不重复列。
     *
     * ⚠️ 2026-11-01 之前这里只写了 `tasks` / `scheduleList` / `settings` 三个，
     * 于是用户把「统计 / 考试 / 日程 / 更新 …」排进底栏后，点开是推一层页面、
     * 底栏直接消失（用户报「各种情况跳转页面的时候底栏经常消失」）。
     * Dart 这些页本来就是内嵌的，底栏不会走。
     *
     * 仍走推路由的（Dart 也是推）：外观编辑器（它走缩放转场，见
     * `home_menu_catalog.dart:456-490` 的 `zoom`）、加课/加考试/加日程这类表单页、
     * 以及各种设置子页（`generalSettings` / `appearanceSettings` / …）。
     */
    val ROOT_CAPABLE_IDS: Set<String> = setOf(
        "aiAssistant",
        // 功能入口
        "overview",
        "pickupCode",
        "statistics",
        "exams",
        "tasks",
        "scheduleList",
        "courseConflict",
        "locationTimeMatch",
        "scheduleDateRule",
        "icsExport",
        "timeSchemes",
        "profiles",
        "more",
        "update",
        "memoryStats",
        // 数据与同步
        "dataTransfer",
        "cloudSync",
        "lanEdit",
        "coupleTimetable",
        // 偏好与关于
        "settings",
        "statisticsSettings",
        "support",
        "changelog",
        "userGuide",
        "feedback",
        "openSourceLicenses",
    )

    /** 是否作为**主屏内容**渲染（底栏保留），否则走推路由。 */
    fun isRootCapable(id: String): Boolean = id in ROOT_CAPABLE_IDS

    /**
     * 底栏条目点下去，是**替换主屏内容**（底栏保留）还是**推一层页面**（底栏让位）。
     *
     * 三类走前者：视图动作（`day` / `week` / `monthView`）、[ROOT_CAPABLE_IDS]
     * （= Dart 的内嵌页表）、以及开发壳的页面索引（它自己就是栈底内容）。
     * 其余（外观编辑器、加课这类表单页、设置子页）一律推一层 —— 与 Dart 的两张表一致。
     *
     * 为什么要单独抽出来：壳里 `selectRoot` 原先**不分流**，任何底栏条目都直接替换栈底，
     * 于是把「外观编辑器」排进底栏后，底栏会一直压在它上面（`atRoot` 仍为 true），
     * 既不参与页面的入场动画、也不让位（2026-11-01 用户报「底栏没跟着缩小、留在原位」）。
     * 这条判据是纯逻辑，单测可钉；壳只负责按结果调 `pushPage` / 换栈底。
     */
    fun rendersAsRoot(id: String): Boolean =
        isViewAction(id) || isRootCapable(id) || id == DEV_INDEX_ID

    /**
     * 从首页打开的页面里，**哪些走「首页缩放」档**（`ShellRoute.ZoomPage`）。
     *
     * 口径来自 Dart `HomeMenuEntry.zoomTransition`（`home_menu_catalog.dart:456-490`）：
     * 目前**只有外观编辑页**开。它自己会把整个首页从整屏缩进预览卡，所以壳不能再叠
     * 一层侧滑；其余页面照常走官方侧滑。
     *
     * 判据放在这里（纯逻辑、可单测）而不是壳里的私有常量：与 [rendersAsRoot] 同一族
     * 「底栏条目 → 壳行为」的口径，改动时两处一起看得见。
     */
    fun zoomsFromHome(pageId: String): Boolean = pageId == "b.appearanceEditor"

    /**
     * 解析底栏排列：去重保序 → 丢掉**没有去处**的 id → 截断到 [MAX_SLOTS]
     * → 空表回退 [DEFAULT_IDS]（回退值同样要过一遍谓词，避免把坏 id 塞回来）。
     *
     * @param raw 用户存档里的 `glassDockActions`（可能为空、可能含旧版本残留 id）。
     * @param isNavigable 「这个 id 点得开吗」。视图动作不必过这条（由内部先放行）。
     */
    fun resolveIds(
        raw: List<String>,
        isNavigable: (String) -> Boolean,
    ): List<String> {
        val kept = ArrayList<String>(raw.size)
        for (item in raw) {
            if (item.isBlank() || kept.contains(item)) continue
            // 视图动作由首页自己处理；「页面索引」是开发壳独有的条目（`PagesShellActivity`
            // 有专门渲染分支，不在页面映射表里），用户从底栏编辑器加进来时必须留下。
            if (!isViewAction(item) && item != DEV_INDEX_ID && !isNavigable(item)) continue
            kept.add(item)
            if (kept.size >= MAX_SLOTS) break
        }
        if (kept.isNotEmpty()) return kept

        val fallback = ArrayList<String>(DEFAULT_IDS.size)
        for (id in DEFAULT_IDS) {
            if (!isViewAction(id) && !isNavigable(id)) continue
            fallback.add(id)
        }
        return fallback
    }

    /**
     * 底栏排列的**完整解析**（= [resolveIds] + 开发壳索引追加），坞、Rail、壳三处共用的
     * 唯一入口（2026-11-03 起，Pager 主屏页列表也由它驱动，三处必须逐字同源）。
     *
     * 用户没自定义过底栏（`raw` 为空）且解析结果不满 [MAX_SLOTS] 时，把开发壳的
     * 「页面索引」追加到末尾 —— 一旦用户动过底栏就完全按存档来，不把开发件混进去。
     *
     * 2026-11-10 用户拍板：索引页当**预览导航**用，要保留、要可达。所以「恢复默认」
     * 清空排列后这一格仍在；同时 `index` 已登记进底栏编辑器候选
     * （`SettingsGlassDockEditorPage.catalog`），用户可以自己加 / 删，不再「删不掉」。
     */
    fun resolveDockIds(
        raw: List<String>,
        isNavigable: (String) -> Boolean,
    ): List<String> {
        val resolved = resolveIds(raw, isNavigable)
        return if (raw.isEmpty() && resolved.size < MAX_SLOTS) {
            resolved + DEV_INDEX_ID
        } else {
            resolved
        }
    }

    /**
     * 当前该高亮第几格。
     *
     * @param ids 解析后的排列。
     * @param activeId 当前主屏内容对应的 id（`week` / `day` / `tasks` …）。
     * @return 下标；排列里没有这一项时返回 **-1**（整栏不亮），而不是硬亮第 0 格
     *   —— 亮一格「根本没打开」的视图会让用户以为点错了（Dart `_dockSelectedIndex`
     *   在同一条判据上返回 -1，`timetable_home_page_assembly.dart:394-406`）。
     */
    fun selectedIndex(ids: List<String>, activeId: String?): Int {
        if (activeId == null) return -1
        val index = ids.indexOf(activeId)
        return index
    }

    /**
     * 圆钮（右侧独立按钮）点下去要做什么。
     *
     * Dart `handleRoundButtonTap`（`lib/controllers/home_menu_controller.dart:306-333`）：
     * 绑的是 `addCourse` 或空 ⇒ 直接开加课；绑了别的入口 ⇒ 打开那个入口；
     * 旧版本残留的、已撤掉的 id ⇒ 回退成加课（**不能显示一个没反应的按钮**）。
     *
     * @return `addCourse` 表示开加课流程；其他返回原 id（调用方按目录页打开）。
     */
    fun roundButtonAction(entryId: String?): String {
        val id = entryId?.trim().orEmpty()
        if (id.isEmpty() || id == ACTION_ADD_COURSE) return ACTION_ADD_COURSE
        return id
    }

    /**
     * **周视图**底栏图标要不要显示「开学第几周」：返回要显示的数字，或 `null`（保持原图标）。
     *
     * 口径（用户 2026-11-04 追加）：以**今天（本机本地日期）**算
     * [WeekCalculator.getWeekIndex]，从学期开学日数到今天是第几周（周一为每周第一天，
     * 与课表内部周次同一套算法，不另写一份日期差）。
     *
     * 只有「有开学日 + 周次落在 `1..semesterWeekCount`」才返回数字，其余一律 `null`：
     * * 没设开学日 / 无学期数据（`semesterStart == null` 或周数 <= 0）→ null；
     * * 今天早于开学日（还没开学）→ [WeekCalculator.getWeekIndex] 返回 null；
     * * 今天已超出学期周数（学期已过）→ 周次 > `semesterWeekCount`。
     *
     * 返回 null 时调用方**保留原来的周视图图标**（`MiuixIcons.Weeks`），不显示数字。
     */
    fun dockWeekNumber(
        today: LocalDate,
        semesterStart: LocalDate?,
        semesterWeekCount: Int,
    ): Int? {
        if (semesterStart == null || semesterWeekCount <= 0) return null
        val week = WeekCalculator.getWeekIndex(
            today.atStartOfDay(),
            semesterStart.atStartOfDay(),
        ) ?: return null
        if (week < 1 || week > semesterWeekCount) return null
        return week.toInt()
    }
}
