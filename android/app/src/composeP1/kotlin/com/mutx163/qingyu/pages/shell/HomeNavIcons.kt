package com.mutx163.qingyu.pages.shell

import androidx.compose.ui.graphics.vector.ImageVector
import top.yukonga.miuix.kmp.symbol.toImageVector
import com.mutx163.qingyu.pages.SHELL_PAGE_INDEX_TITLE
import com.mutx163.qingyu.pages.settings.SettingsGlassDockEditorPage
import com.mutx163.qingyu.pages.timetable.TimetableMenuDefaults
import com.mutx163.qingyu.pages.timetable.TimetableMenuItem
import com.mutx163.qingyu.pages.timetable.TimetableStrings
import java.time.LocalDate
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.AddCircle
import top.yukonga.miuix.kmp.icon.symbol.SmartAlbum
import top.yukonga.miuix.kmp.icon.symbol.All
import top.yukonga.miuix.kmp.icon.symbol.Create
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.File
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.Help
import top.yukonga.miuix.kmp.icon.symbol.Import
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.icon.symbol.Location
import top.yukonga.miuix.kmp.icon.symbol.MessagesFill
import top.yukonga.miuix.kmp.icon.symbol.Months
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.MoveFile
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Promotions
import top.yukonga.miuix.kmp.icon.symbol.Report
import top.yukonga.miuix.kmp.icon.symbol.Replace
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.icon.symbol.Sidebar
import top.yukonga.miuix.kmp.icon.symbol.TasksFill
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.Calendar1
import top.yukonga.miuix.kmp.icon.symbol.Calendar2
import top.yukonga.miuix.kmp.icon.symbol.Calendar3
import top.yukonga.miuix.kmp.icon.symbol.Calendar4
import top.yukonga.miuix.kmp.icon.symbol.Calendar5
import top.yukonga.miuix.kmp.icon.symbol.Calendar6
import top.yukonga.miuix.kmp.icon.symbol.Calendar7
import top.yukonga.miuix.kmp.icon.symbol.Calendar8
import top.yukonga.miuix.kmp.icon.symbol.Calendar9
import top.yukonga.miuix.kmp.icon.symbol.Calendar10
import top.yukonga.miuix.kmp.icon.symbol.Calendar11
import top.yukonga.miuix.kmp.icon.symbol.Calendar12
import top.yukonga.miuix.kmp.icon.symbol.Calendar13
import top.yukonga.miuix.kmp.icon.symbol.Calendar14
import top.yukonga.miuix.kmp.icon.symbol.Calendar15
import top.yukonga.miuix.kmp.icon.symbol.Calendar16
import top.yukonga.miuix.kmp.icon.symbol.Calendar17
import top.yukonga.miuix.kmp.icon.symbol.Calendar18
import top.yukonga.miuix.kmp.icon.symbol.Calendar19
import top.yukonga.miuix.kmp.icon.symbol.Calendar20
import top.yukonga.miuix.kmp.icon.symbol.Calendar21
import top.yukonga.miuix.kmp.icon.symbol.Calendar22
import top.yukonga.miuix.kmp.icon.symbol.Calendar23
import top.yukonga.miuix.kmp.icon.symbol.Calendar24
import top.yukonga.miuix.kmp.icon.symbol.Calendar25
import top.yukonga.miuix.kmp.icon.symbol.Calendar26
import top.yukonga.miuix.kmp.icon.symbol.Calendar27
import top.yukonga.miuix.kmp.icon.symbol.Calendar28
import top.yukonga.miuix.kmp.icon.symbol.Calendar29
import top.yukonga.miuix.kmp.icon.symbol.Calendar30
import top.yukonga.miuix.kmp.icon.symbol.Calendar31
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.icon.symbol.Update
import top.yukonga.miuix.kmp.icon.symbol.UploadCloud
import top.yukonga.miuix.kmp.icon.symbol.Weeks

/**
 * 首页导航（底栏 + 右上「更多」菜单）的 **id → 文案 / 图标** 解析 —— 渲染层唯一落点。
 *
 * ## 为什么单独一个文件
 *
 * 目录 id 的集合归 `SettingsGlassDockEditorPage.catalog`（设置编辑器那一份，与 Dart
 * `kHomeMenuCatalog` 逐条对齐），排列取舍归 `HomeDockNavModel` / `HomeMenuNavModel`
 * （纯 Kotlin，L0 可测）。剩下「这条 id 长什么样」只有 Compose 能表达（`ImageVector`），
 * 所以落在这层。
 *
 * ## 图标选型口径
 *
 * 优先挑**语义最近**的官方 miuix 图标；同一语义族（如两个统计入口）允许复用，
 * 但不允许把「设置」画成「加号」这类误导。找不到贴切图标的走 [MiuixIcons.Symbol.More.toImageVector()]
 * ——宁可模糊，不给错暗示。日视图用「带日号的日历」（按今天几号选 `Th1`…`Th31`，
 * 见 [dayIconOf]），周视图用「周历」(`Weeks`)，对应 Dart 的
 * `Icons.today_rounded` / `Icons.calendar_view_week_rounded`。
 *
 * ## 文案从哪来
 *
 * 一律走 `SettingsGlassDockEditorPage.labelOf(id)`：那份表是 ARB 逐字的
 * （`glassDockTabDay` / `homeMenuOverviewTitle` …），本文件不写任何中文字面量
 * （守 `CjkLiteralGateTest`）。
 */
object HomeNavIcons {

    /** 底栏一个条目：图标 + 文案 + 无障碍名（有文案时不另给，免得读屏念两遍）。 */
    fun dockItem(id: String): GlassDockItem = GlassDockItem(
        icon = iconOf(id),
        label = labelOf(id),
    )

    /**
     * 一串条目 id → **屏上真正要画的**条目表（图标 + 文案），底栏与侧边导航栏共用这一份。
     *
     * ## 为什么要收成一处（2026-11-05 修）
     *
     * 「日」格按今天几号选 `Th{d}`、「周」格把「开学第几周」写进日历主体的口径原本只落在
     * `HomeGlassDock` 的调用点里（`HomeGlassDock.kt` 那段 `dockIds.map { when { … } }`）；
     * 侧边导航栏（宽屏档）走的是 `iconOf(id)`，而 [iconOf] 对 `ACTION_DAY` 恒返回
     * [MiuixIcons.Symbol.Calendar1.toImageVector()]、对 `ACTION_WEEK` 恒返回 `Weeks` —— 于是**同一个 bug 在平板上复现**：
     * 日课表图标中间永远是「1」，周格也没有周数。现在两条渲染路径都调本函数，
     * 「id → 图标」只在这里算一次。
     *
     * ## 输入
     *
     * [today] 由调用方按「会跨天刷新」的口径提供（`rememberDockToday()`），本函数是纯函数，
     * 不自己读时钟 —— 这样它可被单测钉住，也不会出现「同一次重组里坞和栏算出两个日期」。
     *
     * @param dockIds 底栏排列（`HomeDockNavModel.resolveDockIds` 的产物）
     * @param today 本机本地日期（决定「日」格图标）
     * @param semesterStartDate 学期开学日；null = 无学期数据（周格保持 `Weeks`）
     * @param semesterWeekCount 学期总周数；越界 / 未开学时周格保持 `Weeks`
     */
    fun dockItems(
        dockIds: List<String>,
        today: LocalDate,
        semesterStartDate: LocalDate?,
        semesterWeekCount: Int,
    ): List<GlassDockItem> {
        val dayIcon = dayIconOf(today.dayOfMonth)
        val weekNumber = HomeDockNavModel.dockWeekNumber(today, semesterStartDate, semesterWeekCount)
        return dockIds.map { id ->
            when {
                // 日视图：换成「今天几号」的日历图标（Th{d}）。
                id == HomeDockNavModel.ACTION_DAY -> dockItem(id).copy(icon = dayIcon)
                // 周视图：学期内换成与日图标同族的「周数」日历图标（数字进主体，不用角标）；
                // weekNumber 为 null（越界 / 未开学 / 无数据）时保持原 Weeks 图标。
                id == HomeDockNavModel.ACTION_WEEK && weekNumber != null ->
                    dockItem(id).copy(icon = weekIconOf(weekNumber))
                else -> dockItem(id)
            }
        }
    }

    /**
     * **日视图**底栏图标：按「今天几号」选 miuix 带日号的日历图标（[MiuixIcons.Symbol.Calendar1.toImageVector()]…[MiuixIcons.Symbol.Calendar31.toImageVector()]）。
     *
     * 底栏「日课表」那一格原先写死 [MiuixIcons.Symbol.Calendar1.toImageVector()] —— 日历中间永远是「1」，用户报
     * 「图标永远显示 1」。改成跟着**本机本地日期**走：`LocalDate.now().dayOfMonth` →
     * `Th{d}`。同族 1…31 逐日一套，外观与原 Th1 完全一致，纯 miuix 图标、零自绘。
     * `dayOfMonth` 恒为 1…31；越界（理论上不会发生）兜底 Th1，绝不返回空白。
     */
    fun dayIconOf(dayOfMonth: Int): ImageVector = when (dayOfMonth) {
        1 -> MiuixIcons.Symbol.Calendar1.toImageVector()
        2 -> MiuixIcons.Symbol.Calendar2.toImageVector()
        3 -> MiuixIcons.Symbol.Calendar3.toImageVector()
        4 -> MiuixIcons.Symbol.Calendar4.toImageVector()
        5 -> MiuixIcons.Symbol.Calendar5.toImageVector()
        6 -> MiuixIcons.Symbol.Calendar6.toImageVector()
        7 -> MiuixIcons.Symbol.Calendar7.toImageVector()
        8 -> MiuixIcons.Symbol.Calendar8.toImageVector()
        9 -> MiuixIcons.Symbol.Calendar9.toImageVector()
        10 -> MiuixIcons.Symbol.Calendar10.toImageVector()
        11 -> MiuixIcons.Symbol.Calendar11.toImageVector()
        12 -> MiuixIcons.Symbol.Calendar12.toImageVector()
        13 -> MiuixIcons.Symbol.Calendar13.toImageVector()
        14 -> MiuixIcons.Symbol.Calendar14.toImageVector()
        15 -> MiuixIcons.Symbol.Calendar15.toImageVector()
        16 -> MiuixIcons.Symbol.Calendar16.toImageVector()
        17 -> MiuixIcons.Symbol.Calendar17.toImageVector()
        18 -> MiuixIcons.Symbol.Calendar18.toImageVector()
        19 -> MiuixIcons.Symbol.Calendar19.toImageVector()
        20 -> MiuixIcons.Symbol.Calendar20.toImageVector()
        21 -> MiuixIcons.Symbol.Calendar21.toImageVector()
        22 -> MiuixIcons.Symbol.Calendar22.toImageVector()
        23 -> MiuixIcons.Symbol.Calendar23.toImageVector()
        24 -> MiuixIcons.Symbol.Calendar24.toImageVector()
        25 -> MiuixIcons.Symbol.Calendar25.toImageVector()
        26 -> MiuixIcons.Symbol.Calendar26.toImageVector()
        27 -> MiuixIcons.Symbol.Calendar27.toImageVector()
        28 -> MiuixIcons.Symbol.Calendar28.toImageVector()
        29 -> MiuixIcons.Symbol.Calendar29.toImageVector()
        30 -> MiuixIcons.Symbol.Calendar30.toImageVector()
        31 -> MiuixIcons.Symbol.Calendar31.toImageVector()
        else -> MiuixIcons.Symbol.Calendar1.toImageVector()
    }

    /**
     * **周视图**底栏图标：与日图标同族——`MiuixIcons.Symbol.Calendar1.toImageVector()`…`Th31`，把「开学第几周」这个数字
     * 直接作为日历主体内容显示（和 [dayIconOf] 同一套日历数字图标，纯 miuix、零自绘）。
     *
     * 不用通知角标（Badge）那种「角落红点」观感——用户反馈那看起来像「9 条未读消息」。
     * 越界 / 未开学 / 无学期数据时调用方不调用本函数，保持原 `MiuixIcons.Symbol.Weeks.toImageVector()` 图标。
     * 周数在 1..31 内（学期最多三十来周），直接复用 [dayIconOf] 的 1…31 映射。
     */
    fun weekIconOf(weekNumber: Int): ImageVector = dayIconOf(weekNumber)

    /**
     * 「更多」菜单一个条目（`TimetableMenuItem` 只描述界面，不认路由）。
     *
     * 二级子项（列表档里「添加」展开的课程 / 日程 / 考试三选）由
     * [TimetableMenuDefaults.childrenOf] 一处给出 —— 这里只按 id 取，不另写一份表。
     */
    fun menuItem(id: String): TimetableMenuItem = TimetableMenuItem(
        id = id,
        label = labelOf(id),
        icon = iconOf(id),
        children = TimetableMenuDefaults.childrenOf(id),
    )

    /**
     * 该 id 的展示名。
     *
     * 未登记的 id 由 `labelOf` 回退成 id 原文（`ArbText(NON_ARB_TEXT, id)`）——
     * 排在屏上至少还能看出是哪个键，不会变成空白按钮。
     *
     * 开发壳的「索引」条目（[HomeDockNavModel.DEV_INDEX_ID]）不是目录项，
     * 标题取自索引页自己的常量（`SHELL_PAGE_INDEX_TITLE`），两边不会各叫各的。
     */
    fun labelOf(id: String): String = when (id) {
        HomeMenuNavModel.ACTION_DAY_MOVE -> TimetableStrings.dayMoveTitle.text
        HomeDockNavModel.DEV_INDEX_ID -> SHELL_PAGE_INDEX_TITLE
        else -> SettingsGlassDockEditorPage.labelOf(id).text
    }

    /** 该 id 的图标。未登记的一律 [MiuixIcons.Symbol.More.toImageVector()]。 */
    fun iconOf(id: String): ImageVector = when (id) {
        "aiAssistant" -> MiuixIcons.Symbol.MessagesFill.toImageVector()
        // 开发壳的页面索引（「全部」语义最接近）。
        HomeDockNavModel.DEV_INDEX_ID -> MiuixIcons.Symbol.All.toImageVector()
        // ── 视图动作（Dart `glassDockActionIcon`）──
        HomeDockNavModel.ACTION_DAY -> MiuixIcons.Symbol.Calendar1.toImageVector()
        HomeDockNavModel.ACTION_WEEK -> MiuixIcons.Symbol.Weeks.toImageVector()

        // ── 功能入口（`kHomeMenuCatalog` 功能组）──
        "update" -> MiuixIcons.Symbol.Update.toImageVector()
        "pickupCode" -> MiuixIcons.Symbol.File.toImageVector()
        "overview" -> MiuixIcons.Symbol.GridView.toImageVector()
        "statistics" -> MiuixIcons.Symbol.Promotions.toImageVector()
        "addCourse" -> MiuixIcons.Symbol.Add.toImageVector()
        "exams" -> MiuixIcons.Symbol.Notes.toImageVector()
        "importCourses" -> MiuixIcons.Symbol.Import.toImageVector()
        "courseRecolor" -> MiuixIcons.Symbol.Theme.toImageVector()
        "shareTimetable" -> MiuixIcons.Symbol.Share.toImageVector()
        "tasks" -> MiuixIcons.Symbol.TasksFill.toImageVector()
        "addExam" -> MiuixIcons.Symbol.AddCircle.toImageVector()
        "addTask" -> MiuixIcons.Symbol.AddCircle.toImageVector()
        "addScheduleItem" -> MiuixIcons.Symbol.AddCircle.toImageVector()
        "scheduleList" -> MiuixIcons.Symbol.ListView.toImageVector()
        "courseConflict" -> MiuixIcons.Symbol.Report.toImageVector()
        "locationTimeMatch" -> MiuixIcons.Symbol.Location.toImageVector()
        "scheduleDateRule" -> MiuixIcons.Symbol.Months.toImageVector()
        "icsExport" -> MiuixIcons.Symbol.Download.toImageVector()
        "monthView" -> MiuixIcons.Symbol.Months.toImageVector()
        "timeSchemes" -> MiuixIcons.Symbol.Timer.toImageVector()
        "profiles" -> MiuixIcons.Symbol.Layers.toImageVector()
        "quickSwitchTimetable", HomeMenuNavModel.ACTION_DAY_MOVE -> MiuixIcons.Symbol.Replace.toImageVector()
        "more" -> MiuixIcons.Symbol.More.toImageVector()

        // ── 数据与同步 ──
        "dataTransfer" -> MiuixIcons.Symbol.MoveFile.toImageVector()
        "cloudSync" -> MiuixIcons.Symbol.UploadCloud.toImageVector()
        "lanEdit" -> MiuixIcons.Symbol.Link.toImageVector()
        "coupleTimetable" -> MiuixIcons.Symbol.Favorites.toImageVector()

        // ── 偏好设置 ──
        "settings" -> MiuixIcons.Symbol.Settings.toImageVector()
        "homeNavigation" -> MiuixIcons.Symbol.Sidebar.toImageVector()
        "generalSettings" -> MiuixIcons.Symbol.Settings.toImageVector()
        "appearanceSettings" -> MiuixIcons.Symbol.Theme.toImageVector()
        "appearanceEditor" -> MiuixIcons.Symbol.Create.toImageVector()
        "timetablePageSettings" -> MiuixIcons.Symbol.Tune.toImageVector()
        "courseCardSettings" -> MiuixIcons.Symbol.Layers.toImageVector()
        "weatherSettings" -> MiuixIcons.Symbol.Calendar1.toImageVector()
        "liveSettings" -> MiuixIcons.Symbol.Play.toImageVector()
        "holidaySettings" -> MiuixIcons.Symbol.SmartAlbum.toImageVector()
        "homeWidgetSettings" -> MiuixIcons.Symbol.GridView.toImageVector()
        "diagnosticsSettings" -> MiuixIcons.Symbol.Report.toImageVector()
        "statisticsSettings" -> MiuixIcons.Symbol.Promotions.toImageVector()

        // ── 关于与支持 ──
        "support" -> MiuixIcons.Symbol.Favorites.toImageVector()
        "aboutApp" -> MiuixIcons.Symbol.Info.toImageVector()
        "changelog" -> MiuixIcons.Symbol.Notes.toImageVector()
        "userGuide" -> MiuixIcons.Symbol.Help.toImageVector()
        "feedback" -> MiuixIcons.Symbol.MessagesFill.toImageVector()
        "openSourceLicenses" -> MiuixIcons.Symbol.File.toImageVector()
        "memoryStats" -> MiuixIcons.Symbol.Layers.toImageVector()

        else -> MiuixIcons.Symbol.More.toImageVector()
    }
}
