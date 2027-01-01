package com.mutx163.qingyu.pages

import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.pages.shell.HomeMenuNavModel
import com.mutx163.qingyu.pages.shell.HomeNavIcons
import com.mutx163.qingyu.pages.timetable.TimetableMenuItem

/**
 * 设置页的 `actionTarget` 路由 → **壳页面 id**。
 *
 * ## 为什么需要这张表
 *
 * 设置页的 `actionTarget` 用的是 Dart 时代的**路由字符串**（`/settings/appearance` 这种），
 * 而壳的页面层用的是**目录 id**（`b.appearance`）。两套命名空间之间原本没有任何映射，
 * 所以设置页里点一行「推页」的箭头，壳这边不知道推哪一页。
 *
 * ## 规则
 *
 * 只映射**目录里真实存在**的 id；映射不到的返回 null，调用方**什么都不做**（不崩、不猜）。
 * 这张表会随设置族逐刀接线而变长——**每接一页就补上它的出站路由**。
 *
 * ⚠️ 已知缺口：本表覆盖的是设置族 4 页当前会发出的路由 + 一批常用路由；
 * 没列到的路由会静默 no-op。下一刀接更多设置页时，**先来这里补表**，别在页面里硬编码。
 */
fun shellPageIdForRoute(route: String?): String? = when (route?.substringBefore('?')) {
    "/ai/assistant" -> "ai.assistant"
    "/ai/settings" -> "ai.settings"
    // —— 设置族（4 页当前出站 + 兄弟页）——
    "/settings/general" -> "b.general"
    "/settings/appearance" -> "b.appearance"
    "/settings/theme" -> "b.theme"
    "/settings/course-card" -> "b.courseCard"
    "/settings/appearance-editor" -> "b.appearanceEditor"
    // 外观编辑页「每日壁纸」行的去向。串取自 `SettingsBackdropFlowPage.BING_GALLERY_TARGET`，
    // **没有前导 `/`**——它是页内目标 id 不是路由串，别顺手改成 `/settings/...`（那要同时改 Dart 侧）。
    "bingWallpaperGallery" -> "b.bingGallery"
    // 课程卡片页「卡片外观」直达到材质面板的课程卡片页签（Dart `initialMaterialPage`）。
    // 同样是没有前导 `/` 的页内目标 id。
    "materialCourseCard" -> "b.materialCourseCard"
    // 壁纸取景页（外观编辑 → 壁纸面板 → 调整位置）。串带点号，是**页内动作 id** 不是路由串；
    // 分派器原样转成 NAVIGATE，这里必须给落点，否则「调整位置」还是静默没反应。
    // ⚠️ `SettingsRouteWiringGuardTest` 按设计**不扫**带点号的值（那是页内动作的形状），
    // 所以这条只能靠人守——删了不会有测试报红。
    "backdrop.image.adjust" -> "b.wallpaperPosition"
    // 课表页面设置里「背景图片 / 最近使用」两行的去向（2026-11-01）。分派器产出的 SHEET
    // 不带 target，`TimetablePageSettingsHost` 按 rowId 翻成页 id；这里是页 id → 页 id
    // 的自映射，只为让 `shellPageIdForRoute` 有出口，别误当成 Dart 路由串。
    // R13：两行合并到同一个壁纸面板入口，「最近使用」不再单列一条路由。
    "b.backdropFlow" -> "b.backdropFlow"
    "/settings/semester" -> "b.semester"
    "/settings/time-schemes" -> "d3.timeSchemes"
    // 时间模板「编辑节次」子页（P35-TS）：列表页点卡片按钮 / 新建成功后推这一页，
    // 具体编辑哪一套走 `ShellWiring.pendingTimeSchemeEditId`（路由串不带参数，与其余页面同构）。
    "/settings/time-schemes/editor" -> "d3.timeSchemeEditor"
    "/settings/timetable-page" -> "b.timetablePage"
    "/settings/holiday" -> "b.holiday"
    "/settings/holiday/advanced" -> "b.holidayAdvanced"
    "/settings/weather" -> "b.weather"
    "/settings/weather/city" -> "j.weatherCity"
    "/settings/live" -> "b.live"
    "/settings/live/self-check" -> "b.liveSelfCheck"
    "/settings/live/keep-alive" -> "j.keepAlive"
    "/settings/live/reminder-timing" -> "j.reminderTiming"
    "/settings/live/display/before-class" -> "j.displayBefore"
    "/settings/live/display/during-end" -> "j.displayDuring"
    "/settings/home-widget" -> "b.homeWidget"
    "/settings/home-navigation" -> "b.homeNavigation"
    "/settings/home-menu" -> "b.homeMenuEditor"
    "/settings/glass-dock" -> "b.glassDock"
    "/settings/glass-dock-icon" -> "b.glassDockIcon"
    "/settings/diagnostics" -> "b.diagnostics"
    "app-logs" -> "h.log"
    "/settings/reset" -> "b.reset"
    "/settings/cloud-sync" -> "f.cloudSync"
    "/settings/couple-timetable" -> "f.couple"
    "/settings/data-transfer" -> "g3.dataTransfer"
    "/settings/lan-edit" -> "g3.lanEdit"
    "/settings/memory-stats" -> "h.memory"
    "/settings/live-testing-fixture" -> "h.fixture"
    "/settings/miuix-showcase" -> "i2.showcase"
    "/settings/hyperos-showcase" -> "i.hyperosShowcase"
    // —— 跨域常用 ——
    "/about" -> "a.about"
    "/user-guide" -> "i.userGuide"
    "/profiles" -> "c1.profiles"
    else -> null
}

/**
 * 顶栏右上角「更多」菜单的条目：**用户存档的排列**（`homeGridMenuActions`）。
 *
 * Dart `resolveHomeGridMenuEntries`（`lib/widgets/home_menu_catalog.dart:499-533`）：
 * 丢掉目录里没有的 id、去重保序、空表或只剩钉住项时回退 `HomeGridMenu.defaultActions`
 * 那 8 项。取舍规则在 [HomeMenuNavModel]（纯 Kotlin，L0 单测钉住），这里只负责
 * 「id 有没有去处」与「id → 文案 / 图标」两件事。
 *
 * 2026-10-31 之前这个菜单写死 8 项：设置里「自定义八宫格按钮」改完，首页一点都不变。
 */
fun homeTopMenuItems(settings: TimetableSettingsModel): List<TimetableMenuItem> =
    HomeMenuNavModel.resolveIds(settings.homeGridMenuActions) { id ->
        shellTimetableMenuSupported(id)
    }.map { HomeNavIcons.menuItem(it) }

/**
 * 「这个目录条目有没有去处」的**唯一判据**：页面映射 ∪ 弹层动作白名单。
 *
 * 2026-11-09 之前这里只有前半句（`shellTimetableMenuPageId(id) != null`），于是
 * `courseRecolor`（Dart `home_menu_catalog.dart:92-100`，点了弹配色面板）这种
 * 「目录里有、但不是一个页面」的条目在渲染层被静默丢掉：编辑器里排得下 8 格，
 * 首页只画 7 格 —— 与用户报的「只显示 7 格」同一个源码位置。
 *
 * 八宫格（[homeTopMenuItems]）与底栏（`PagesShellActivity` 的 `rootPageIdFor` 入口谓词）
 * 必须共用本函数，否则同一个 id 会出现「一边能显示、另一边被丢」。
 */
fun shellTimetableMenuSupported(id: String): Boolean =
    shellTimetableMenuPageId(id) != null || HomeMenuNavModel.isMenuAction(id)

/**
 * 菜单/索引条目 id → 壳页面 id。
 *
 * ## 为什么单独一张表
 *
 * 菜单条目 id 沿用 Dart `HomeGridMenu.defaultActions` 与 `kHomeMenuCatalog`
 * （`lib/widgets/home_menu_catalog.dart`）的稳定主键（`overview` / `statistics` /
 * `addCourse` / `exams` / `tasks` / `importCourses` / `settings` / `support` …），
 * 与 `shellPageIdForRoute` 的 Dart 路由字符串是**两套命名空间**。
 * 页面层只回传 id（不认路由），点哪一项推到哪一页由这张表决定。
 *
 * ## 两个消费者，一张表（2026-10-29 F02 收口）
 *
 * 1. 课表页顶栏右上角「更多」菜单（`MoreMenu`）——原本只有 9 条；
 * 2. 「全部功能」索引页（`i.more` / `i.moreSearch`，39 条）——2026-10-29 之前
 *    它的 `onOpenFeature` 是空 lambda，**整页点了没反应**。现在两条入口共用本表：
 *    在 `MoreFeaturesModel`（纯 Kotlin）里新增条目后，**必须**在这里补一行，
 *    否则 `MoreFeaturesNavigationGuardTest` 会红。
 *
 * 映射不到时返回 null，调用方什么都不做（不崩、不猜）。
 * 表里的目标 id 必须在 `ShellPageCatalog` 里存在且可进入（同一条守卫会查）。
 */
fun shellTimetableMenuPageId(id: String): String? = when (id) {
    "aiAssistant" -> "ai.assistant"
    // —— 顶栏「更多」菜单原有的 9 条 ——
    "overview" -> "d1.overview"
    "statistics" -> "e.statistics"
    "addCourse" -> "d1.addCourse"
    "exams" -> "d3.examList"
    "tasks" -> "d2.taskList"
    "importCourses" -> "g1.importEntry"
    "settings" -> "b.settingsHome"
    "support" -> "a.support"
    // —— 2026-10-31 补齐：这四项在目录/底栏编辑器里都能选，但此前映射表里没有，
    //    选了之后底栏或菜单点了没反应（被解析层当成「没有去处」丢掉）。
    "addExam" -> "d3.addExam"
    "addTask" -> "d2.addTask"
    "addScheduleItem" -> "d2.addSchedule"
    // —— 2026-11-01：「添加」行的二级列表（Dart `kAddCourseSubmenu*` 的三个 id）——
    // 列表档菜单里「添加」展开成课程 / 日程 / 考试三选，子项 id 沿用 Dart 的
    // `addCourse:course|schedule|exam`。父行 `addCourse` 只作展开开关，不再直接
    // 回传（它下面那条 `"addCourse" -> "d1.addCourse"` 仍是八宫格瓷贴的去处）。
    "addCourse:course" -> "d1.addCourse"
    "addCourse:schedule" -> "d2.addSchedule"
    "addCourse:exam" -> "d3.addExam"
    // 「全部功能」索引：classic 形态没有底栏，它同时也是回到设置的一条退路。
    "more" -> "i.more"
    // 快速切课表：壳里没有独立快切弹层，与顶栏点标题同口径推课表管理页。
    "quickSwitchTimetable" -> "c1.profiles"
    // 首页/更多菜单里的「版本更新」→ 版本更新页（1:1 复刻批次交付）。
    "update" -> "a.update"

    // —— 课表内容（MoreFeaturesModel `timetable_content` 分组）——
    "profiles" -> "c1.profiles"
    "timeSchemes" -> "d3.timeSchemes"
    "locationTimeMatch" -> "d3.locationMatch"
    "scheduleDateRule" -> "d2.dateRule"
    "scheduleList" -> "d2.scheduleList"
    "courseConflict" -> "k.conflict"
    "monthView" -> "c2.month"
    "pickupCode" -> "g3.pickupCodes"

    // —— 外观显示（`timetable_appearance`）——
    "appearanceEditor" -> "b.appearanceEditor"
    "appearanceSettings" -> "b.appearance"
    "timetablePageSettings" -> "b.timetablePage"
    "courseCardSettings" -> "b.courseCard"
    "weatherSettings" -> "b.weather"
    "holidaySettings" -> "b.holiday"

    // —— 通知与桌面（`notification_desktop`）——
    "liveSettings" -> "b.live"
    "homeWidgetSettings" -> "b.homeWidget"

    // —— 应用偏好（`app_preferences`）——
    "homeNavigation" -> "b.homeNavigation"
    "generalSettings" -> "b.general"
    "statisticsSettings" -> "e.statisticsSettings"

    // —— 数据同步（`data_sync`）——
    "icsExport" -> "g3.icsExport"
    "dataTransfer" -> "g3.dataTransfer"
    "cloudSync" -> "f.cloudSync"
    "lanEdit" -> "g3.lanEdit"
    "coupleTimetable" -> "f.couple"

    // —— 关于支持（`about_support`）——
    "aboutApp" -> "a.about"
    "userGuide" -> "i.userGuide"
    "diagnosticsSettings" -> "b.diagnostics"
    "changelog" -> "a.changelog"
    "feedback" -> "k.feedback"
    "openSourceLicenses" -> "a.licenses"
    "memoryStats" -> "h.memory"
    else -> null
}
