package com.mutx163.qingyu.pages

import android.provider.Settings
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.mutx163.qingyu.app.TimetableHomeViewMode
import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.infra.ReportActionTrail
import com.mutx163.qingyu.pages.guide.GuideTarget
import com.mutx163.qingyu.pages.guide.TimetableEntry
import com.mutx163.qingyu.pages.guide.TimetableSuccess
import com.mutx163.qingyu.pages.shell.DockPagerMotion
import com.mutx163.qingyu.pages.shell.HomeDockNavModel
import com.mutx163.qingyu.pages.shell.HomeMenuNavModel
import com.mutx163.qingyu.platform.LocalReportWindow
import com.mutx163.qingyu.platform.ReportWindow
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.nav.core.NavBackStack
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.utils.springAnimateToPage

internal val LocalShellNavigation = staticCompositionLocalOf<ShellNavigation?> { null }

@Composable
internal fun rememberShellNavigation(
    wiring: ShellWiring,
    firstRunPage: String?,
    settingsModel: TimetableSettingsModel,
): ShellNavigation {
    val initialRootId = remember(wiring) {
        rootItemIdForView(wiring.initialSettings.timetableHomeViewMode)
    }
    val dockIds = remember(settingsModel) {
        HomeDockNavModel.resolveDockIds(settingsModel.glassDockActions) { id ->
            rootPageIdFor(id) != null
        }
    }
    val dockPageIds = remember(dockIds, initialRootId) {
        DockPagerMotion.pageItemIds(dockIds, initialRootId)
    }
    // 页数更新早于旧索引回调卸载，三处必须通过同一个快照状态读取最新列表。
    val currentDockPageIds = rememberUpdatedState(dockPageIds)
    val pagerState = rememberPagerState(
        initialPage = DockPagerMotion.indexOfPage(dockPageIds, initialRootId) ?: 0,
    ) {
        currentDockPageIds.value.size
    }
    SideEffect { wiring.homePagerScrolling = pagerState.isScrollInProgress }
    SideEffect { wiring.homeDockIds = dockIds }
    SideEffect {
        wiring.homeDockActive =
            dockPageIds.getOrNull(pagerState.currentPage) == ROOT_WEEK
    }
    val backStack = remember {
        navBackStackOf(ShellRoute.Dock).apply {
            if (firstRunPage != null) {
                val target = ShellTimetableTarget(TimetableEntry.FirstRun, wiring.timetable.snapshot.activeProfileId)
                add(ShellRoute.Page(firstRunPage, timetable = target))
            }
        }
    }
    val context = LocalContext.current
    val pagerReducedMotion = remember(context) {
        DockPagerMotion.reducedMotion(
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ),
        )
    }
    val pagerAnimScope = rememberCoroutineScope()
    val reducedMotion = rememberUpdatedState(pagerReducedMotion)
    val home = remember {
        ShellHomePager(initialRootId, currentDockPageIds, pagerState, pagerAnimScope, reducedMotion)
    }
    val reportWindow = LocalReportWindow.current
    return remember(wiring, home, reportWindow) {
        ShellNavigation(wiring, backStack, home, reportWindow)
    }
}

/** 与壳同寿命，深层推页卸载 Dock 时仍保留高亮、滑动任务和 Pager 位置。 */
internal class ShellHomePager(
    initialRootId: String,
    val pageIds: State<List<String>>,
    val pagerState: PagerState,
    private val pagerAnimScope: CoroutineScope,
    private val pagerReducedMotion: State<Boolean>,
) {
    var currentRootId by mutableStateOf(initialRootId)
        private set
    var reverseLayout by mutableStateOf(false)
        private set

    private var pagerAnimJob: Job? = null
    private var pagerAnimSeq = 0L

    private fun reconcileRootWithPager() {
        val actual = pageIds.value.getOrNull(pagerState.currentPage) ?: return
        if (actual != currentRootId) currentRootId = actual
    }

    // 先让旧任务的 finally 失效，再取消它，避免覆盖新点击的高亮。
    private fun cancelPagerAnim(): Long {
        pagerAnimSeq++
        pagerAnimJob?.cancel()
        return pagerAnimSeq
    }

    private suspend fun scrollTo(target: Int, reverseLayout: Boolean = false) {
        if (this.reverseLayout != reverseLayout) {
            // 快速连点时先结束旧位移，避免反向布局把尚未落定的偏移翻到另一侧。
            pagerState.scrollToPage(pagerState.currentPage)
            this.reverseLayout = reverseLayout
        }
        if (pagerReducedMotion.value) return pagerState.scrollToPage(target)
        pagerState.springAnimateToPage(target)
    }

    fun animateDockPagerTo(itemId: String, reverseLayout: Boolean = false) {
        currentRootId = itemId
        val target = DockPagerMotion.indexOfPage(pageIds.value, itemId) ?: return reconcileRootWithPager()
        val seq = cancelPagerAnim()
        pagerAnimJob = pagerAnimScope.launch {
            try {
                scrollTo(target, reverseLayout)
            } finally {
                if (pagerAnimSeq == seq) reconcileRootWithPager()
            }
        }
    }

    // 外观编辑页的预览底图来自周视图，需在滑动落定后再推页。
    fun openZoomFromWeek(push: () -> Unit) {
        val target = DockPagerMotion.indexOfPage(pageIds.value, ROOT_WEEK) ?: return push()
        cancelPagerAnim()
        pagerAnimJob = pagerAnimScope.launch {
            currentRootId = ROOT_WEEK
            scrollTo(target)
            push()
        }
    }

    @Composable
    fun AlignDockOrder() {
        val dockPageIds by pageIds
        LaunchedEffect(dockPageIds) {
            val target = DockPagerMotion.indexOfPage(dockPageIds, currentRootId)
            if (target == null) return@LaunchedEffect reconcileRootWithPager()
            if (target != pagerState.targetPage) pagerState.scrollToPage(target)
        }
    }
}

/** 来源行被更深页面卸载后，仍用同一个目的路由重连官方展开锚点。 */
internal class ShellNavigationSource(val sourceKey: String, destination: ShellRoute.Page) {
    var destination by mutableStateOf(destination)
    var opened by mutableStateOf(false)
}

internal class ShellNavigation(
    val wiring: ShellWiring,
    val backStack: NavBackStack,
    val home: ShellHomePager,
    private val reportWindow: ReportWindow?,
) {
    // 每次推页分配新 token，防止复用仍在退场的页面实例。
    private val pushSeq = AtomicLong(0L)
    private var sourceDestination: ShellRoute.Page? = null
    private val pageSources = mutableMapOf<Pair<NavKey, String>, ShellNavigationSource>()
    var pendingMenuAction by mutableStateOf<String?>(null)

    private fun reserveSourcePage(id: String) = ShellRoute.Page(id, pushSeq.incrementAndGet())

    fun sourcePage(origin: NavKey, rowId: String, target: String): ShellNavigationSource {
        val sourceKey = "$target:$rowId"
        return pageSources.getOrPut(origin to sourceKey) {
            ShellNavigationSource(sourceKey, reserveSourcePage(target))
        }
    }

    fun renewSourcePage(source: ShellNavigationSource) {
        source.destination = reserveSourcePage(source.destination.id)
        source.opened = false
    }

    fun releaseRemovedSources() {
        pageSources.keys.removeAll { (origin, _) -> origin !in backStack }
    }

    // 保留设置宿主的分栏与意图分派，只在它确实推页时复用已绑定来源的完整路由。
    fun withSourcePage(destination: ShellRoute.Page, navigate: () -> Unit): Boolean {
        sourceDestination = destination
        try {
            navigate()
            return destination in backStack
        } finally {
            sourceDestination = null
        }
    }

    /** 推一层页面：幂等 + 环状导航（同一页已在栈里时弹回那一层，而不是静默无反应）。 */
    private fun pushRoute(route: ShellRoute) {
        // 判重看的是「同一类 + 同一个 id」，**忽略 pushToken**（每次推页都不相同）；
        // 否则连点两次同一入口会压出两层一模一样的页面。
        val targetId = when (route) {
            is ShellRoute.Page -> route.id
            is ShellRoute.ZoomPage -> route.id
            else -> "0.dock"
        }
        val existing = backStack.indexOfFirst { it.sameTargetAs(route) }
        if (existing >= 0) {
            val dropped = backStack.size - (existing + 1)
            while (backStack.size > existing + 1) backStack.removeLastOrNull()
            if (dropped == 0) {
                ReportActionTrail.action("navigation_push", pageId = targetId, phase = "result", result = "already_top")
                return
            }
            reportWindow?.markNavigationWindow()
            ReportActionTrail.navigationPop(targetId, result = "pop_to_existing", detail = "dropped_$dropped")
            return
        }
        if (!wiring.cardClickLock.tryAcquire(backStack.last(), route)) {
            ReportActionTrail.action("navigation_push", pageId = targetId, phase = "result", result = "blocked_lock")
            return
        }
        backStack.add(route)
        reportWindow?.markNavigationWindow()
        ReportActionTrail.navigationPush(
            targetId,
            detail = if (route is ShellRoute.ZoomPage) "zoom" else "page",
        )
    }

    fun pushPage(id: String, timetable: ShellTimetableTarget? = null) {
        val target = timetable ?: id.takeIf {
            it == "g1.importEntry" || it == "g2.warehouseImport" || it == "g2.schoolAdapters" ||
                it == "g2.webLogin" || it == "g3.restoreFile"
        }?.let { ShellTimetableTarget(TimetableEntry.ExistingImport, wiring.timetable.snapshot.activeProfileId) }
        if (id == "d1.addCourse" && target != null) wiring.clearAddCourseIntent()
        val reserved = sourceDestination?.takeIf { it.id == id && target == null }
        pushRoute(reserved ?: ShellRoute.Page(id, pushSeq.incrementAndGet(), target))
    }

    fun openExternalEntry(target: String) {
        // 文件页即使已打开也要单独消费本次导入内容。
        if (ShellExternalEntryHub.pendingImport == null) return pushPage(target)
        backStack.add(ShellRoute.Page(target, pushSeq.incrementAndGet()))
    }

    fun openPage(target: String) {
        if (!HomeDockNavModel.zoomsFromHome(target)) return pushPage(target)
        while (backStack.size > 1) backStack.removeLastOrNull()
        home.openZoomFromWeek {
            pushRoute(ShellRoute.ZoomPage(target, pushToken = pushSeq.incrementAndGet()))
        }
    }

    fun openFrom(route: ShellRoute.Page, target: String) {
        if (backStack.last() != route) return
        if (route.id == "i.userGuide" && route.timetable == null) {
            if (target == "b.appearanceEditor") backStack.removeLastOrNull()
            return pushPage(target, ShellTimetableTarget(
                TimetableEntry.GuideReview, wiring.timetable.snapshot.activeProfileId,
            ))
        }
        val flow = route.timetable ?: return openPage(target)
        if (flow.entry == TimetableEntry.GuideReview) return pushPage(target, flow)
        if (route.id == "i.userGuide") {
            backStack.removeLastOrNull()
            return pushPage(target, flow)
        }
        if (target.startsWith("g1.") || target.startsWith("g2.")) return pushPage(target, flow)
        openPage(target)
    }

    fun selectRoot(itemId: String) {
        // 推入转场期间栈底条目仍在屏幕上（被滑入的页盖住一部分），坞会露出一条可点的边。
        // 这时改主屏内容既看不到效果，还会把「没到过的视图」写进存档（2026-11-01 审计）。
        if (backStack.size > 1) {
            ReportActionTrail.action("select_root", phase = "result", result = "blocked_by_route")
            return
        }
        // 弹层动作（课表重新配色 / 分享课表图片）：不是页面，当场执行；
        // 不参与 Pager 页列表与高亮（判据见 [HomeMenuNavModel.MENU_ACTION_IDS]）。
        if (HomeMenuNavModel.isMenuAction(itemId)) {
            ReportActionTrail.action(itemId, phase = "result", result = "popup_or_action")
            pendingMenuAction = itemId
            return
        }
        ReportActionTrail.action("select_root", pageId = rootPageIdFor(itemId) ?: "index", phase = "result", result = "observed")
        if (!HomeDockNavModel.rendersAsRoot(itemId)) {
            val target = rootPageIdFor(itemId) ?: return
            return openPage(target)
        }

        val dockPageIds = home.pageIds.value
        val currentRootId = home.currentRootId
        val reverseLayout = DockPagerMotion.reverseLayoutForSwitch(
            fromItemId = dockSelectedIdOf(currentRootId, wiring.homeViewMode),
            toItemId = itemId,
            dockIds = wiring.homeDockIds,
            items = dockPageIds,
        )
        val mode = homeViewModeOf(itemId)
        if (mode == null) {
            if (DockPagerMotion.slideStep(currentRootId, itemId, dockPageIds) == 0) return
            return home.animateDockPagerTo(itemId, reverseLayout)
        }

        // 跨页切回课表只让 Pager 横滑，避免叠加日视图展开动画。
        if (DockPagerMotion.slideStep(currentRootId, ROOT_WEEK, dockPageIds) != 0) {
            if (DockPagerMotion.indexOfPage(dockPageIds, ROOT_WEEK) == null) return
            wiring.switchHomeViewMode(mode, animate = false)
            return home.animateDockPagerTo(ROOT_WEEK, reverseLayout)
        }
        if (wiring.homeViewMode == mode) return
        when (mode) {
            TimetableHomeViewMode.DAY -> {
                wiring.setHomeSelection(wiring.homeSelectedWeek, wiring.homeSelectedDayOfWeek)
                wiring.switchHomeViewMode(TimetableHomeViewMode.DAY, animate = true, horizontal = true)
            }
            TimetableHomeViewMode.WEEK ->
                wiring.switchHomeViewMode(TimetableHomeViewMode.WEEK, animate = true, horizontal = true)
            TimetableHomeViewMode.MONTH ->
                wiring.switchHomeViewMode(TimetableHomeViewMode.MONTH, animate = true, horizontal = true)
        }
    }

    private fun showTimetable() {
        while (backStack.size > 1) backStack.removeLastOrNull()
        selectRoot(ROOT_WEEK)
    }

    fun popPage(source: String, expectedTop: NavKey?) {
        if (backStack.size <= 1 || backStack.last() != expectedTop) {
            ReportActionTrail.navigationPop(result = "unhandled", detail = source)
            return
        }
        val route = expectedTop as? ShellRoute.Page
        val page = route?.id ?: (expectedTop as? ShellRoute.ZoomPage)?.id
        backStack.removeLastOrNull()
        reportWindow?.markNavigationWindow()
        ReportActionTrail.navigationPop(page, detail = source)
        val target = route?.timetable ?: return
        // 核对、选校和来源子页只退一层。取消新建时保留下层管理页的名称与方式。
        if (page !in setOf("g1.importEntry", "d1.addCourse", "g3.restoreFile", "f.backupList")) return
        val cancel = target.entry.onCancel
        if (cancel == GuideTarget.Welcome && target.entry != TimetableEntry.GuideReview) {
            pushPage("i.userGuide", target)
        }
        if (cancel == GuideTarget.Home) showTimetable()
    }

    fun completeTimetable(route: ShellRoute.Page) {
        if (backStack.last() != route) return
        val entry = route.timetable?.entry ?: return showTimetable()
        val result = TimetableSuccess.BackupRestored.takeIf {
            route.id == "g3.restoreFile" || route.id == "f.backupList"
        } ?: TimetableSuccess.CoursesSaved
        if (entry == TimetableEntry.GuideReview) {
            // 复看保留了下层指南和设置：结束本次存课后只移除复看流程，不切换主屏。
            while ((backStack.last() as? ShellRoute.Page)?.timetable === route.timetable) {
                backStack.removeLastOrNull()
            }
            backStack.removeLastOrNull()
            if (entry.afterSuccess(result) == GuideTarget.Appearance) {
                pushPage("b.appearanceEditor", route.timetable)
            }
            return
        }
        showTimetable()
        if (entry.afterSuccess(result) == GuideTarget.Appearance) {
            pushPage("b.appearanceEditor", route.timetable)
        }
    }

    // Rail 在推入页上仍可点击，先确认离开编辑器，再退回主屏切换。
    fun railSelectRoot(itemId: String) {
        val draft = wiring.activeCourseDraft
        fun switchRoot() {
            if (draft != null) wiring.clearAddCourseIntent()
            while (backStack.size > 1) backStack.removeLastOrNull()
            selectRoot(itemId)
        }
        if (draft == null) return switchRoot()
        draft.requestLeave(::switchRoot)
    }

    fun handleRoundButton(entryId: String) {
        val action = HomeDockNavModel.roundButtonAction(entryId)
        if (HomeMenuNavModel.isMenuAction(action)) {
            pendingMenuAction = action
            return
        }
        val target = if (action == HomeDockNavModel.ACTION_ADD_COURSE) null else rootPageIdFor(action)
        if (target != null) return pushPage(target)
        // 同一路由不会再次入栈，确认之后就地打开空表单。
        val draft = wiring.activeCourseDraft
        if (draft != null && (backStack.last() as? ShellRoute.Page)?.id == "d1.addCourse") {
            return draft.requestLeave {
                wiring.clearAddCourseIntent()
                draft.reloadEditor()
            }
        }
        // 加课：清掉可能残留的全部编辑意图（单课 / 整组 / 周次 / 空档预填）。
        // 只清单课不够：系统返回手势离开编辑页不走页面 onBack、不清意图，残留的
        // pendingEditGroup 会让新建表单以「编辑课程」载入上一组课，保存即整组覆盖。
        wiring.clearAddCourseIntent()
        pushPage("d1.addCourse")
    }
}

/** 栈底默认条目：周视图（Dart `TimetableHomeViewMode.week`）。 */
internal const val ROOT_WEEK = "week"

/** 周视图对应的壳页面 id（`ShellPageIndex` 的 `c1.week` = 真宿主 `TimetableWithCourseActions`）。 */
internal const val ROOT_WEEK_PAGE_ID = "c1.week"

/**
 * 主屏条目的**高亮 id**（玻璃坞与侧边导航栏同源的口径，2026-11-03 第 2 批）。
 *
 * 课表宿主固定对应 [ROOT_WEEK] 条目（周 / 日是页内展开态，不换条目），
 * 所以「日」档时高亮要落在日动作条目上；其余条目就是条目 id 本身。
 */
internal fun dockSelectedIdOf(itemId: String, homeViewMode: TimetableHomeViewMode): String =
    when {
        itemId != ROOT_WEEK -> itemId
        homeViewMode == TimetableHomeViewMode.DAY -> HomeDockNavModel.ACTION_DAY
        homeViewMode == TimetableHomeViewMode.MONTH -> "monthView"
        else -> ROOT_WEEK
    }

internal fun rootPageIdFor(itemId: String): String? = when (itemId) {
    ROOT_WEEK -> ROOT_WEEK_PAGE_ID
    // 日视图（2026-11-02 起）是 `c1.week` 宿主里的展开态，不再有自己的页面。
    // 保留这个映射是为了「存档里残留 day / 从别处进来的 day 路由」也落在同一个宿主。
    HomeDockNavModel.ACTION_DAY -> ROOT_WEEK_PAGE_ID
    // 月视图（2026-11-07 起）是 `c1.week` 的第三种页内态：与周/日共用一张页面级
    // 静态壁纸。它的整页 `c2.month` 仍留给「更多功能」等直接推入的入口。
    "monthView" -> ROOT_WEEK_PAGE_ID
    else -> shellTimetableMenuPageId(itemId)
}

/** 条目 id → 存档里的视图档；不是视图动作时返回 null（不写 `timetableHomeViewMode`）。 */
private fun homeViewModeOf(itemId: String): TimetableHomeViewMode? = when (itemId) {
    ROOT_WEEK -> TimetableHomeViewMode.WEEK
    HomeDockNavModel.ACTION_DAY -> TimetableHomeViewMode.DAY
    "monthView" -> TimetableHomeViewMode.MONTH
    else -> null
}

/** 冷启动时按存档的视图档选栈底条目（Dart `timetableHomeViewMode` 的恢复）。 */
internal fun rootItemIdForView(mode: TimetableHomeViewMode): String = when (mode) {
    // 周 / 日共用同一个栈底路由：日视图是页内展开态，冷启动恢复也走 `homeViewMode`，
    // 不靠路由 id（否则首帧会先落到 c3.day 再切回来）。
    TimetableHomeViewMode.WEEK -> ROOT_WEEK
    TimetableHomeViewMode.DAY -> ROOT_WEEK
    // 月视图也是 `c1.week` 的页内态：冷启动落在周宿主，由 `homeViewMode` 决定
    // `TimetableWithCourseActions` 渲染月内容。
    TimetableHomeViewMode.MONTH -> ROOT_WEEK
}

/**
 * 两条页面路由是否指向**同一个目标**（推页幂等的判据）。
 *
 * 同类 + 同 id 即视为同一目标，**忽略每次推送分配的 `pushToken`** —— 那个 token
 * 只用来保证路由值互不相等、让 miuix 每次推页都建新条目（见 `pushSeq` 的注释）。
 */
private fun NavKey.sameTargetAs(other: NavKey): Boolean = when {
    this is ShellRoute.Page && other is ShellRoute.Page ->
        id == other.id && timetable?.targetId == other.timetable?.targetId && timetable?.entry == other.timetable?.entry
    this is ShellRoute.ZoomPage && other is ShellRoute.ZoomPage -> id == other.id
    else -> this == other
}
