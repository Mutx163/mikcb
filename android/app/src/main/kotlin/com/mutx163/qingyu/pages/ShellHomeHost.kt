package com.mutx163.qingyu.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.app.CourseRecolorSheetHost
import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.app.rememberHomeBackdropChrome
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.components.LocalGlassDockScrollRelief
import com.mutx163.qingyu.components.QingyuShellRailAdaptive
import com.mutx163.qingyu.infra.ReportActionTrail
import com.mutx163.qingyu.pages.import.CourseRecolorHistoryStore
import com.mutx163.qingyu.pages.import.ImportRandomColorStore
import com.mutx163.qingyu.pages.shell.DockPagerMotion
import com.mutx163.qingyu.pages.shell.HomeDockNavModel
import com.mutx163.qingyu.pages.shell.HomeGlassDock
import com.mutx163.qingyu.pages.shell.HomeMenuNavModel
import com.mutx163.qingyu.pages.shell.rememberHomeFloatingInsets
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope

@Composable
internal fun ShellHomeMenuActions(navigation: ShellNavigation) {
    val wiring = navigation.wiring
    val pendingMenuAction = navigation.pendingMenuAction
    val context = LocalContext.current
    val appSnackbar = LocalAppSnackbar.current
    val recolorColorStore = remember(context) {
        ImportRandomColorStore(PrefsKeyValueStore(context))
    }
    val recolorHistoryStore = remember(context) {
        CourseRecolorHistoryStore(PrefsKeyValueStore(context))
    }
    CourseRecolorSheetHost(
        show = pendingMenuAction == HomeMenuNavModel.ACTION_COURSE_RECOLOR,
        repository = wiring.timetable,
        colorStore = recolorColorStore,
        historyStore = recolorHistoryStore,
        onDismiss = { navigation.pendingMenuAction = null },
        onToast = { message -> appSnackbar.show(message) },
    )
    // 分享是「一次性动作」：定位到本周周图、发起系统分享，然后把待办动作清掉。
    LaunchedEffect(pendingMenuAction) {
        if (pendingMenuAction == HomeMenuNavModel.ACTION_SHARE_TIMETABLE) {
            wiring.shareCurrentWeekImage(context)
            navigation.pendingMenuAction = null
        }
    }
}

@Composable
internal fun ShellHomeHost(
    navigation: ShellNavigation,
    settingsModel: TimetableSettingsModel,
    shellRail: QingyuShellRailAdaptive,
    backdrop: LayerBackdrop?,
    pageModifier: Modifier,
    onReloadSettings: (TimetableSettingsModel) -> Unit,
) {
    val wiring = navigation.wiring
    val pagerState = navigation.home.pagerState
    val currentDockPageIds by navigation.home.pageIds
    val currentRootId = navigation.home.currentRootId
    // 深层返回时 Dock 即使完全被遮住也会重挂。等实际露出再挂 Pager，直到条目卸载。
    val navScope = LocalNavTransitionScope.current
    val dockRevealing by remember(navScope) {
        derivedStateOf { navScope.relativeDepth < 0.995f }
    }
    var dockContentMounted by remember {
        mutableStateOf(navScope.relativeDepth < 0.995f)
    }
    if (!dockContentMounted && dockRevealing) {
        SideEffect { dockContentMounted = true }
    }
    // 跟随键盘目标状态恢复底栏，避免等收起动画结束后才重建。
    val hideDockForChatInput = currentRootId == "aiAssistant" &&
        WindowInsets.imeAnimationTarget.getBottom(LocalDensity.current) > 0
    val dockRelief = rememberHomeFloatingInsets(settingsModel).scrollRelief
    CompositionLocalProvider(
        // 键盘进出时保留坞高度下限；聊天页以 Insets union 去重，避免输入区先降再升。
        LocalGlassDockScrollRelief provides if (shellRail.railVisible) 0.dp else dockRelief,
    ) {
        if (!dockContentMounted && !dockRevealing) {
            Box(modifier = Modifier.fillMaxSize())
            return@CompositionLocalProvider
        }
        Box(modifier = Modifier.fillMaxSize()) {
            // 只录制页面本身，避免把玻璃坞也采样进背景。
            Box(modifier = pageModifier) {
                // 底栏被卸载后重新计时，避免返回转场中同时重建课表和邻页。
                var dockPreloadPages by remember { mutableIntStateOf(0) }
                val dockAtFront by remember(navScope) {
                    derivedStateOf { navScope.relativeDepth <= 0f }
                }
                if (dockPreloadPages == 0 && dockAtFront) {
                    val view = LocalView.current
                    DisposableEffect(view) {
                        val observer = view.viewTreeObserver
                        val preload = Runnable { dockPreloadPages = 1 }
                        observer.registerFrameCommitCallback(preload)
                        onDispose {
                            if (observer.isAlive) observer.unregisterFrameCommitCallback(preload)
                        }
                    }
                }
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    userScrollEnabled = false,
                    reverseLayout = navigation.home.reverseLayout,
                    beyondViewportPageCount = dockPreloadPages,
                    // 按条目 id 做稳定 key：默认用下标做 key，底栏排列或当前页变化时相邻页会因下标错位被卸载重挂，
                    // 返回主屏时整棵课表视图（含月份标题、展开态、周翻页协程）就会重建闪一下。
                    key = { pageIndex -> currentDockPageIds[pageIndex] },
                ) { page ->
                    // 滑动时 Pager 会在可见页两端继续扩展。跨页点击的目标始终保留。
                    val pageItemId = currentDockPageIds[page]
                    val inRange by remember(pagerState, page) {
                        derivedStateOf { kotlin.math.abs(page - pagerState.currentPage) <= 1 }
                    }
                    if (!inRange && pageItemId != currentRootId) {
                        Box(Modifier.fillMaxSize())
                        return@HorizontalPager
                    }
                    val dockPageRouteId = rootPageIdFor(pageItemId) ?: "index"
                    DisposableEffect(pageItemId) {
                        ReportActionTrail.action("dock_page", pageId = dockPageRouteId, phase = "lifecycle", result = "mounted")
                        onDispose {
                            ReportActionTrail.action("dock_page", pageId = dockPageRouteId, phase = "lifecycle", result = "disposed")
                        }
                    }
                    if (pageItemId == HomeDockNavModel.DEV_INDEX_ID) {
                        ShellPageIndexScreen(
                            onOpenPage = navigation::openPage,
                            onBack = { navigation.selectRoot(ROOT_WEEK) },
                        )
                        return@HorizontalPager
                    }
                    ShellPageContent(
                        pageId = rootPageIdFor(pageItemId) ?: ROOT_WEEK_PAGE_ID,
                        onBack = { navigation.selectRoot(ROOT_WEEK) },
                        wiring = wiring,
                        onOpenPage = navigation::openPage,
                        onSettingsChanged = onReloadSettings,
                    )
                }
            }
            val semester = wiring.timetable.snapshot.settings
            HomeGlassDock(
                wallpaperLuminance = rememberHomeBackdropChrome(settingsModel).bands?.dock,
                settingsModel = settingsModel,
                selectedId = dockSelectedIdOf(currentRootId, wiring.homeViewMode),
                replacedByRail = shellRail.railVisible || hideDockForChatInput,
                isNavigable = { id -> shellTimetableMenuSupported(id) },
                onSelect = navigation::selectRoot,
                onRoundButton = { navigation.handleRoundButton(settingsModel.glassDockButtonEntryId) },
                backdrop = backdrop,
                overWallpaper = DockPagerMotion.showsWallpaper(currentRootId),
                semesterStartDate = semester.semesterStartDate?.toLocalDate(),
                semesterWeekCount = semester.semesterWeekCount,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}
