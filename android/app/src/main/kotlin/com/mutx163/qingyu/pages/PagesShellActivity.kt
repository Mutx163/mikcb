package com.mutx163.qingyu.pages

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.LocaleList
import android.view.Choreographer
import android.view.View
import android.view.WindowManager
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.mutx163.qingyu.ExamReminderCoordinator
import com.mutx163.qingyu.ScheduleReminderCoordinator
import com.mutx163.qingyu.NotificationLaunchTarget
import com.mutx163.qingyu.theme.QingyuTheme
import com.mutx163.qingyu.core.ShellLaunchLanding
import com.mutx163.qingyu.UmengApplication
import com.mutx163.qingyu.app.AppFontMode
import com.mutx163.qingyu.app.AppLocaleRuntime
import com.mutx163.qingyu.app.AppLocaleUiBridge
import com.mutx163.qingyu.app.AppThemeMode
import com.mutx163.qingyu.app.LocalProblemReportSave
import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.app.rememberProblemReportSave
import com.mutx163.qingyu.components.AppSnackbarHost
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.components.QingyuLocalWindowAdaptive
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.components.LocalQingyuPageIsRootEntry
import com.mutx163.qingyu.components.rememberAppSnackbarController
import com.mutx163.qingyu.components.qingyuAdaptiveFor
import com.mutx163.qingyu.components.rememberQingyuShellRailAdaptive
import com.mutx163.qingyu.app.TimetableHomeViewMode
import com.mutx163.qingyu.pages.guide.FirstRunPrivacyGate
import com.mutx163.qingyu.pages.guide.PrivacyConsentPreferences
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import com.mutx163.qingyu.platform.PerfProbe
import com.mutx163.qingyu.platform.ScreenCaptureWatcher
import com.mutx163.qingyu.infra.ReportActionTrail
import com.mutx163.qingyu.pages.shell.HomeDockNavModel
import com.mutx163.qingyu.pages.shell.DockPagerMotion
import com.mutx163.qingyu.pages.shell.ShellNavigationRail
import com.mutx163.qingyu.pages.shell.homeDockVisible
import com.mutx163.qingyu.pages.shell.localeTagFromRawSettingsJson
import com.mutx163.qingyu.pages.shell.rememberHomeDockUsesBackdrop
import com.mutx163.qingyu.pages.shell.rememberHomeFloatingInsets
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.nav.core.NavCornerClipMode
import top.yukonga.miuix.kmp.nav.core.NavBackStack
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.runtime.NavProgrammaticEasing
import top.yukonga.miuix.kmp.nav.transition.NavMotion
import top.yukonga.miuix.kmp.nav.transition.NavSettleSpec
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.nav.transition.NavTransition
import top.yukonga.miuix.kmp.nav.transition.NavTransitionScope
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import com.mutx163.qingyu.platform.LocalReportWindow

internal val LocalShellTransition = compositionLocalOf {
    qingyuNavTransition(BackAnimationMode.Miuix, BackExitDirection.FollowGesture, 1.0)
}
internal val LocalShellNavEffects = compositionLocalOf { NavDisplayEffects.Default }
internal val LocalShellSwipeDismiss = compositionLocalOf { NavSwipeDirection.None }
internal val LocalNestedBackStacks = compositionLocalOf<SnapshotStateMap<NavKey, NavBackStack>?> { null }
internal val LocalStartTimetable = compositionLocalOf<(String, ShellTimetableTarget) -> Unit> {
    error("Missing timetable navigation")
}

internal fun PageNavTransition.effectsForDisplay(effects: NavDisplayEffects): NavDisplayEffects = when {
    effects.cornerClipMode == NavCornerClipMode.All && !returning ->
        effects.copy(cornerClipMode = NavCornerClipMode.Leading, backdropColor = Color.Unspecified)
    else -> effects
}

/** 壳持有窗口、隐私门、应用主题与 miuix 返回栈的渲染入口。 */
class PagesShellActivity : ComponentActivity() {

    private var startup: ShellStartup? = null
    private var foregroundVisit by mutableIntStateOf(0)

    override fun onStart() {
        super.onStart()
        foregroundVisit = kotlin.math.abs(foregroundVisit) + 1
        startup?.startWindow()
        com.mutx163.qingyu.platform.ReportMonitor.foreground = true
        ReportActionTrail.lifecycle("foreground")
    }

    override fun onStop() {
        startup?.pendingWindow = null
        ReportActionTrail.lifecycle("background")
        com.mutx163.qingyu.platform.ReportMonitor.foreground = false
        foregroundVisit = -foregroundVisit
        super.onStop()
    }

    override fun onDestroy() {
        ReportActionTrail.lifecycle("destroyed")
        super.onDestroy()
    }

    private val reportWindow by lazy { com.mutx163.qingyu.platform.ReportWindow(this) }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        reportWindow.focus(hasFocus)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean =
        reportWindow.dispatch(event) { super.dispatchTouchEvent(event) }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK && event.action == android.view.KeyEvent.ACTION_DOWN) {
            ReportActionTrail.action("back", phase = "input", result = "observed")
        }
        return super.dispatchKeyEvent(event)
    }

    /**
     * 应用语言：在 Context 挂载前按存档里的 `appLocaleTag` 覆写配置语言。
     *
     * 只用 Android 原生路径（`LocaleList` + `createConfigurationContext`）——本工程没有
     * appcompat，`AppCompatDelegate.setApplicationLocales` 不可用。
     *
     * ⚠️ 效果边界：壳的页面文案来自各页 `*Strings.text` 常量（非 Android 资源），所以
     * 这里只影响 `Locale.getDefault()` / 资源语言，**不会把界面文字换成外语**。
     * 要真正多语言，得先把文案资源化（ARB），不在本文件的能力范围。
     *
     * 空串 = 跟随系统（不覆写）。
     */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(withAppLocale(newBase))
    }

    /**
     * 系统语言变了（用户在系统设置里改语言，App 没重启）：刷新「跟随系统」的真源。
     *
     * 不刷的话 `AppLocaleRuntime` 手里还是启动时那个系统语言，用户改完系统再回 App，
     * 「跟随系统」仍显示旧语言。刷新后若当前正是跟随系统，界面与默认 Locale 立刻跟上。
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        ReportActionTrail.action("configuration", phase = "change", result = "orientation_${newConfig.orientation}", detail = "multi_window_$isInMultiWindowMode")
        // 不要用 newConfig.locales[0]：它可能带着本 Activity 的手选语言覆写值。
        // 真源是全局系统资源（与 systemLocaleTagOf 同一处）。
        AppLocaleRuntime.setSystemLocaleTag(systemLocaleTagOf())
    }

    /**
     * 本次进程里 [onCreate] 已投递过的落点页 id（见
     * [ShellLaunchLanding.shouldPostLaunchPage]）。
     *
     * 只做一件事：写进 [onSaveInstanceState]，让进程恢复时能判出「恢复的是同一份启动」
     * 还是「同时点了新通知」。不参与界面，也不跨进程存活。
     */
    private var postedLaunchPageId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // R09 通知点击落页（冷启动）：解析 open_route / open_lan_edit，投进
        // ShellExternalEntryHub；壳里既有的 ShellExternalEntryEffect 负责推页
        //（组合树尚未建立也能落页，hub 是进程级状态）。无页面参数时是空操作。
        //
        // 判据（2026-11-14 收紧）：不再用「savedInstanceState == null」——那会把
        // 「进程被回收后按原任务恢复、同时点了**新**通知」整条路径吞掉（非空
        // savedInstanceState + 带页面 extra 的新 Intent 同时出现）。现在只看
        // 「这次 Intent 解析出的落点」与「上次启动已投递的落点」是否相同：
        // 恢复同一份启动时相等 ⇒ 跳过（保护「用户已关的页面不被推回来」）；
        // 落点不同 ⇒ 投递（新通知照常落页）。判据本体在
        // [ShellLaunchLanding.shouldPostLaunchPage]，JVM 单测可断言。
        val launchPageId = NotificationLaunchTarget.pageIdForIntent(intent)
        if (
            ShellLaunchLanding.shouldPostLaunchPage(
                launchPageId = launchPageId,
                restoredPageId = savedInstanceState?.getString(STATE_POSTED_LAUNCH_PAGE),
            )
        ) {
            postedLaunchPageId = launchPageId
            NotificationLaunchTarget.postLaunchPage(intent)
        }

        // 实时活动的设置只在 Compose 宿主落盘（`timetable_settings`），而原生岛读的是
        // `LiveUpdateScheduler` 的 `snapshot_json`——两者之间原本没有桥，于是「改了显示
        // 设置，岛毫无变化」。这里把同步器挂到进程级注册点，由 [LiveSnapshotSyncRegistry]
        // 在每次显示设置 / 提醒时段落盘后调用（见 pages/live/LiveDisplayStore.kt）。
        installLiveSnapshotSync(applicationContext)

        // 系统栏这件事有两层，缺任一层都会在屏幕上留黑条（2026-10-28 第二轮查清）：
        //
        // 第一层（窗口标志）：系统只对「自己声明要画系统栏背景」的窗口让步。
        // 这一位由主题的 windowDrawsSystemBarBackgrounds / 运行时 addFlags 打开，
        // 见下面 applyShellSystemBars()。Flutter 侧一直显式加它，所以正式版能把
        // 内容画进上下两条栏；壳从来没有，系统就按老规矩自己把两条栏涂成不透明黑。
        //
        // 第二层（窗口内缩）：只 import 而不调用 enableEdgeToEdge 时，窗口不会
        // 铺满整屏，壳的内容区被挤到黑条下面（2026-10-27 19:0x 修的就是这层）。
        //
        // 2026-10-28 09:57 那版改成「把栏色写进主题」，真机复验「没区别」——不是
        // 颜色值不对，是 Android 15+ 起 targetSdk ≥ 35 的窗口被平台强制边到边：
        // PhoneWindow.generateLayout() 里 mEdgeToEdgeEnforced=true 会跳过主题里的
        // statusBarColor/navigationBarColor、把栏色强制成透明，setStatusBarColor() 也
        // 直接 return。所以第一层只能靠窗口标志，与栏色无关。
        //
        // 系统栏图标必须跟壳的明暗走：亮色界面要深色图标（light()），深色界面
        // 要浅色图标（dark()）。此前固定 light()，系统切深色后图标与背景同色，
        // 状态栏内容直接不可见。这里先按当前配置给出首帧的正确值，之后由
        // setContent 内的 SideEffect 跟随 isSystemInDarkTheme() 持续校正
        // （manifest 未声明 uiMode 的 configChanges，切深色通常走 Activity 重建，
        // 但 SideEffect 能兜住不重建的路径，两条路都不会留错色）。
        //
        // scrim 参数只对 API 26–28 的三键导航栏有意义，本工程 minSdk 33，
        // 透明即可。页面侧的内缩不在这里补——课表页已有 statusBarsPadding()、
        // 底部 dock 已有 navigationBarsPadding()，在这里再加会让顶部空白翻倍。
        applyShellSystemBars(isDark = isNightMode())

        // 帧性能探针（性能报告页 h.perfReport 的数据源）：窗口已就绪，挂上逐帧 FrameMetrics 采集。
        // 正式包里 `isEnabled` 判 false ⇒ 空操作，报表页如实显示 Dart 同款「Probe is not installed」
        // 文案，不伪造数据。`markStartup` 记下「壳挂载完成」这一刻，启动分段里才有基线。
        // 换页打点在 `ShellPageContent`（只有那里知道当前页 id），这里是「装 + 挂窗口」。
        val firstAttach = PerfProbe.attach(this)
        PerfProbe.markStartup("shellAttach")
        startup = ShellStartup.begin(restored = savedInstanceState != null, firstAttach = firstAttach)
        val launch = startup

        // 截屏检测（Android 14+ 官方 ScreenCaptureCallback）：注册/注销由组件自管
        // （STARTED 才注册、退后台/销毁自动摘除），壳只在这里挂一次。
        // 事件出口 onScreenshot 暂无消费方（Dart 版的「分享课表图」提示未移植），
        // 接线方式见 platform/ScreenCaptureWatcher.kt 头注。
        ScreenCaptureWatcher.attach(this)

        // 语言切换的 UI 桥：必须在首次组合前装好，后续 `set()` 才能把
        // `AppLocaleRuntime` 的变化变成 Compose 可观察的状态（不重建壳）。
        AppLocaleUiBridge.install()

        setContent {
            // ── 外观设置 → 主题桥 ──────────────────────────────────────────────
            // 设置存储没有变更通道（只有 load / save），所以这里读一次进 state；
            // `PagesShell` 在「回到主屏」时重读并回推（`onReloadSettings`），
            // 外观页改完返回后立刻生效。
            //
            // 2026-11-01 之前这里只写 `QingyuPageTheme { PagesShell() }`：明暗恒取
            // `isSystemInDarkTheme()`、字重恒 400、字体/字号/种子色/语言**没有任何消费方**
            // ——外观页改了设置，界面纹丝不动。现在逐项接上：
            // * `appThemeMode` → 解析出 `isDark`，同时由 QingyuPageTheme 覆写
            //   `LocalConfiguration`，让 91 处页面级 `isSystemInDarkTheme()` 同口径；
            // * `themeSeedColor` → 配色板的 primary / primaryVariant；
            // * `appFontWeight` / `appFontMode` → 字阶字重与字族；
            // * `appTextScale` → `LocalDensity.fontScale` 缩放；
            // * `appLocaleTag` → `attachBaseContext`（仅启动时生效，见该方法注释）。
            val wiring = rememberShellWiring()
            // ── 首启隐私门（B1，2026-11-10）──────────────────────────────────────
            // 冷启动先读两枚 Dart 契约键（`flutter.accepted_privacy_policy` /
            // `flutter.has_seen_user_guide`）：都齐 → 直接进壳（对齐 v2.1.4.1
            // `_handleStartupFlows` 的快速路径）；否则先渲染首启门，勾选同意并退出
            // 后才挂壳。首启门的落盘与守门逻辑在 `FirstRunPrivacyGate`。
            val privacyPrefs = remember {
                launch?.mark("wiringReady")
                PrivacyConsentPreferences(PrefsKeyValueStore(applicationContext))
            }
            var firstRunDone by remember { mutableStateOf(privacyPrefs.isFirstRunComplete()) }
            var firstRunPage by remember { mutableStateOf<String?>(null) }
            launch?.ObserveFrame(timetable = false)
            var remindersInstalled by remember(wiring) { mutableStateOf(false) }
            if (remindersInstalled) {
                ShellReminderEffects(wiring, launch)
            }
            LaunchedEffect(firstRunDone) {
                launch?.mark(if (firstRunDone) "gateOpen" else "guideRequired")
                if (!firstRunDone) return@LaunchedEffect
                launch?.mark("backgroundStart")
                // 友盟 `init` 只能在同意之后：`Application` 里只做了 `preInit`；
                // 这里按同意键兜住「老用户冷启 + 刚同意」两条路径（幂等）。
                withContext(Dispatchers.IO) {
                    UmengApplication.initializeAnalyticsIfConsented(applicationContext)
                }
                launch?.finished("analytics")
            }
            // 日程提醒 / 日期规则自动套用：仓储是纯 Kotlin，Android 侧的回调与端口在这里装上。
            // 日程提醒还会在每次增删改后由 `TimetableRepository.syncExamReminders()` 触发重排。
            LaunchedEffect(wiring) {
                // 首启隐私门未过之前不跑启动副作用（天气初始化可能发网、提醒协调器会排
                // AlarmManager）：在这里**等门打开**再执行一次，而不是把 firstRunDone 加进
                // key——加 key 会让整个副作用块在翻门时重跑，行为不再等价于旧版「启动一次」。
                if (!firstRunDone) {
                    snapshotFlow { firstRunDone }.first { it }
                }
                withContext(Dispatchers.IO) {
                    // 启动对账（settings → native pref）从 ShellWiring 构造函数搬到首帧之后：
                    // 它要读整份设置 JSON，还可能排一次 AlarmManager（binder），
                    // 都不属于首帧渲染所需。见 `ShellWiring.reconcileStartupPrefs`。
                    wiring.reconcileStartupPrefs()
                    ScheduleReminderCoordinator.install(applicationContext, wiring.timetable)
                    // 考试提醒：考试 / 课程 / 日程增删改与冷启动、恢复备份后整表重排
                    //（对位上面日程提醒的安装；开机 / 换时区补排走 ExamReminderReceiver，无需在此装）。
                    ExamReminderCoordinator.install(applicationContext, wiring.timetable)
                    remindersInstalled = true
                    // 天气：Dart 是 `ChangeNotifierProvider(create: (_) => WeatherProvider()..initialize())`
                    //（`lib/main.dart:492`）——**启动即读配置 + 补一次过期就刷**。
                    // 此前 Compose 侧唯一调用点是「设置 → 天气」页，于是冷启动到首页时
                    // `enabled` 还是默认 false，日卡/周卡天气行整块不渲染，用户得偶然进一次
                    // 设置页才看得到天气。initialize() 幂等（内部 `initialized` 门控），
                    // 放 IO 里是因为它会读盘并可能发一次网。
                    wiring.weather.initialize()
                    // 节假日：与天气同理，首启隐私门之后在 IO 线程补一次幂等初始化；
                    // 否则只停在首页周视图（未进月视图或节假日设置页）的用户不会拉取或自愈跨年缓存。
                    wiring.holiday.initialize()
                }
                launch?.finished("weatherAndHoliday")
            }
            // A1（2026-11-03）：初值不再自己解析一遍 JSON —— 取 ShellWiring 构造时
            // 那一次共享解析（`initialSettings`）；之后的更新仍走 onReloadSettings /
            // settingsRevision（回主屏重读），那条纪律不变。
            var settingsModel by remember(wiring) {
                mutableStateOf(wiring.initialSettings)
            }
            // 语言：冷启动已在 `attachBaseContext` 里按存档写过一次；这里兜住「切换后立即生效」——
            // 回调在事件线程执行，不靠重组副作用，下一帧就是新语言。
            SideEffect { AppLocaleRuntime.set(settingsModel.appLocaleTag) }
            val appDark = resolveAppDark(
                mode = settingsModel.appThemeMode,
                systemDark = isSystemInDarkTheme(),
            )
            // 字族实例每次调用都是新对象；按字体档 remember 一下，免得字阶 remember 键抖动。
            val fontFamily = remember(settingsModel.appFontMode) {
                appFontFamily(settingsModel.appFontMode)
            }
            SideEffect { applyShellSystemBars(isDark = appDark) }
            // 壳的主题必须也走主题桥：无参 MiuixTheme{ } 的配色恒取官方默认亮色板，
            // 系统切深色后卡片仍是 #FFFFFF，而正文取的是 QingyuTheme 的深色白字
            // → 白字白底、内容不可读（页面层已由 QingyuPageTheme 兜住，壳这层是
            // 根因，此处一并修掉）。用 QingyuPageTheme 后页面里的同款包装成为
            // 重复但等价的一层，后续可逐页摘除。
            QingyuPageTheme(
                isDark = appDark,
                seedColor = settingsModel.themeSeedColor,
                userFontWeight = settingsModel.appFontWeight,
                fontFamily = fontFamily,
                textScale = settingsModel.appTextScale.toFloat(),
            ) {
                // 全站提示的唯一宿主（2026-12-18 收口 112 处系统 Toast + 9 处自绘胶囊）：
                // state 跟着壳的组合走，页面只通过 `LocalAppSnackbar.current.show(...)` 发消息。
                // 宿主画在本层 Box 的最后一个子节点上 ⇒ 压在所有页面与 miuix 弹层之上
                //（官方 Scaffold 的 snackbarHost 槽反而在弹层下面，见 AppSnackbar 类注释）。
                // 底部让位用 `contentBottom`：玻璃坞形态 = 药丸占用 + 系统手势条，经典形态 = 手势条，
                // 与首页滚动避让、浮钮同一份算术。
                val snackbar = rememberAppSnackbarController()
                val snackbarDockRelief = rememberHomeFloatingInsets(settingsModel).contentBottom
                Box(modifier = Modifier.fillMaxSize()) {
                    reportWindow.ObserveFrames()
                    CompositionLocalProvider(
                        LocalAppSnackbar provides snackbar,
                        LocalReportWindow provides reportWindow,
                    ) {
                        CompositionLocalProvider(
                            LocalProblemReportSave provides rememberProblemReportSave(),
                        ) {
                            com.mutx163.qingyu.app.ProblemReportShotOverlayBox(
                                activity = this@PagesShellActivity,
                                model = settingsModel,
                                coreSettings = { wiring.timetable.snapshot.settings },
                            ) {
                                // 语言切走的是「重组」而不是「重建壳」：`ArbText.text` 每次取值都会读
                                // `AppLocaleUiBridge` 的 revision state，语言一变，正在显示的文案自动重组；
                                // 返回栈、滚动位置、表单草稿都保留（不会弹回首页）。
                                if (firstRunDone) {
                                    if (remindersInstalled) {
                                        com.mutx163.qingyu.pages.import.warehouse.WarehouseCheckHost(
                                            wiring.courseChecks, wiring.warehouseFetch, foregroundVisit,
                                        )
                                    }
                                    PagesShell(
                                        wiring = wiring,
                                        launch = launch,
                                        firstRunPage = firstRunPage,
                                        settingsModel = settingsModel,
                                        onReloadSettings = {
                                            settingsModel = it
                                            AppLocaleRuntime.set(it.appLocaleTag)
                                        },
                                    )
                                } else {
                                    FirstRunPrivacyGate(
                                        wiring = wiring,
                                        onCompleted = { routePageId ->
                                            firstRunPage = routePageId
                                            firstRunDone = true
                                        },
                                    )
                                }
                            }
                        }
                    }
                    AppSnackbarHost(
                        controller = snackbar,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(bottom = snackbarDockRelief),
                    )
                }
            }
        }

        // 保留旧版首个 vsync 口径。真正提交给渲染队列的时刻另记 firstFrameCommitted。
        if (firstAttach) {
            Choreographer.getInstance().postFrameCallback {
                PerfProbe.markStartup("firstFrame")
            }
        }
    }

    /**
     * 进程恢复时把「已投递的落点」带给下一次 `onCreate`。
     *
     * 没有它就只能退回旧的 `savedInstanceState == null` 一刀切：那样「恢复 + 新通知」
     * 会被一起吞掉（R09 真机边缘）。值只在 [postedLaunchPageId] 非空时写。
     */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        postedLaunchPageId?.let { outState.putString(STATE_POSTED_LAUNCH_PAGE, it) }
    }

    /**
     * R09 通知点击落页（后台 singleTop 复用）：manifest 里本 Activity 是
     * `launchMode="singleTop"`，通知 Intent 带 FLAG_ACTIVITY_SINGLE_TOP 时走这里，
     * 不重建 Activity。解析后同样投进 ShellExternalEntryHub，推页由壳的组合钩子完成。
     *
     * `setIntent` 保证后续代码（含 Activity 重建）读到的是最新 Intent；已解析的
     * extra 由 [NotificationLaunchTarget.postLaunchPage] 移除，重建不会重复推页。
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        ReportActionTrail.lifecycle("new_intent")
        NotificationLaunchTarget.postLaunchPage(intent)
    }

    /** 当前资源配置是否为深色。仅作首帧兜底，组合内以「主题模式 + 系统」解析出的明暗为准。 */
    private fun isNightMode(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    /** 系统栏全透明，图标明暗跟随壳的明暗。 */
    @Suppress("DEPRECATION")
    private fun applyShellSystemBars(isDark: Boolean) {
        // 窗口标志：告诉系统「系统栏区域由本窗口负责画」。缺这一位时系统会自己给
        // 上下两条栏涂不透明底（本机 Android 16 上是纯黑），壳的内容再透明也透不出来。
        // 主题 ComposeShellTheme 里已经有 windowDrawsSystemBarBackgrounds=true，
        // 这里再补一次是运行时兜底（Activity 重建、别的入口进来都能覆盖到），
        // 与 FlutterActivity.configureStatusBarForFullscreenFlutterExperience()
        // 加的是同一位。
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        // 旧路径的「铺满整屏」位。Android 15+ 认的是新路径（setDecorFitsSystemWindows），
        // 但部分 ROM 的窗口放大逻辑只看这几位，留着兜底；设错也不会缩小窗口。
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            )

        val transparent = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(
            statusBarStyle = if (isDark) {
                SystemBarStyle.dark(transparent)
            } else {
                SystemBarStyle.light(transparent, transparent)
            },
            navigationBarStyle = if (isDark) {
                SystemBarStyle.dark(transparent)
            } else {
                SystemBarStyle.light(transparent, transparent)
            },
        )
    }
}

/**
 * 应用语言：按存档的 `appLocaleTag` 覆写配置语言。空串 = 跟随系统。
 *
 * 见 [PagesShellActivity.attachBaseContext] 的效果边界说明。
 *
 * A1（2026-11-03）：这里早于一切 UI，此前为了拿一个语言键把整份设置模型反序列化
 * 一遍（首帧前 4 遍解析之一）。现在只读 `timetable_settings` 原始串、单键捞出语言
 * 标记，读口径与全量模型逐字一致（对拍测试 `ShellColdStartSettingsTest` 钉住）；
 * 损坏留档仍由冷启动必经的 `ShellWiring` 解析在同一次启动里完成，最终状态不变。
 */
private fun withAppLocale(base: Context): Context {
    // 先把**真实系统语言**交给运行时（此刻 base 还没被 createConfigurationContext 覆盖）。
    // 「跟随系统」必须读它，不能反读 `Locale.getDefault()`——后者会被用户手选语言改写，
    // 反读就形成自指：切过英语再选「跟随系统」永远回不到中文（2026-11-10 用户报障）。
    AppLocaleRuntime.setSystemLocaleTag(systemLocaleTagOf())
    val tag = runCatching {
        localeTagFromRawSettingsJson(
            PrefsKeyValueStore(base).getString(TimetableStore.KEY_SETTINGS),
        )
    }.getOrNull().orEmpty()
    if (tag.isBlank()) {
        AppLocaleRuntime.set("")
        return base
    }
    val locale = runCatching { LocaleList.forLanguageTags(tag)[0] }.getOrNull() ?: return base
    AppLocaleRuntime.set(tag)
    Locale.setDefault(locale)
    val config = Configuration(base.resources.configuration).apply { setLocale(locale) }
    return base.createConfigurationContext(config)
}

/**
 * 当前**真实系统语言**标签（`zh-Hans-CN` / `en-US`…）；取不到返回 null。
 *
 * ⚠️ 只读 `Resources.getSystem()`——**不读 Activity 的 resources / 新 Configuration**：
 * 那个 base 已经被 `withAppLocale` 用 `createConfigurationContext` 按**手选语言**覆写过，
 * 转屏或切深色时 `onConfigurationChanged(newConfig)` 里的 `newConfig.locales[0]` 很可能
 * 带着覆写值，拿它当「系统语言」会把自指链原样装回来（2026-11-11 评审 L-01）。
 *
 * `Resources.getSystem()` 是**全局系统资源**，不受任何 Activity 的 per-context 覆写影响，
 * 也不受进程 `Locale.setDefault` 影响。
 */
private fun systemLocaleTagOf(): String? = runCatching {
    android.content.res.Resources.getSystem().configuration.locales[0].toLanguageTag()
}.getOrNull()

/** 主题模式 + 系统明暗 → 壳的实际明暗。 */
private fun resolveAppDark(mode: AppThemeMode, systemDark: Boolean): Boolean = when (mode) {
    AppThemeMode.SYSTEM -> systemDark
    AppThemeMode.LIGHT -> false
    AppThemeMode.DARK -> true
}

/**
 * 应用字体 → Compose 字族。`SYSTEM` 返回 null（不覆写，跟随系统默认）。
 *
 * 名称与 Dart `lib/ui/app_fonts.dart:137-163` 的 `fontFamily` 逐字一致（同一批系统字体）。
 * Android 侧必须走 `Font(DeviceFontFamilyName(...))`：本工程用的是 KMP 版 Compose，
 * `Font(deviceFontFamilyName: String)` 那个 Android 专属重载不存在，直接传 String 会
 * 落到 `Font(resId: Int)` 而编译失败（2026-11-01 实测）。系统上没有该字体时 Compose
 * 自动回落到默认，不会崩。
 */
private fun deviceFontFamily(name: String): FontFamily =
    FontFamily(Font(DeviceFontFamilyName(name)))

private fun appFontFamily(mode: AppFontMode): FontFamily? = when (mode) {
    AppFontMode.SYSTEM -> null
    AppFontMode.SANS_SERIF -> FontFamily.SansSerif
    AppFontMode.SERIF -> FontFamily.Serif
    AppFontMode.MONOSPACE -> FontFamily.Monospace
    AppFontMode.MI_SANS -> deviceFontFamily("MiSans")
    AppFontMode.HARMONY_OS -> deviceFontFamily("HarmonyOS Sans SC")
    AppFontMode.OPPO_SANS -> deviceFontFamily("OPlus Sans SC 3.5")
    AppFontMode.PING_FANG -> deviceFontFamily("PingFang SC")
    AppFontMode.NOTO_SANS -> deviceFontFamily("Noto Sans CJK SC")
    AppFontMode.SONG_TI -> deviceFontFamily("Songti SC")
}

@Composable
private fun PagesShell(
    /** Phase 3.5 接线层：壳自己的存储 + 课表仓储（由 [PagesShellActivity] 组合级持有）。 */
    wiring: ShellWiring,
    launch: ShellStartup?,
    firstRunPage: String?,
    /**
     * 用户设置（底栏排列 / 形态 / 圆钮 / 首页视图档，以及外观项）。
     *
     * 状态提到 `setContent` 顶层持有——[QingyuPageTheme] 包在 `PagesShell` 外面，
     * 只有在外层拿到它，主题 / 字重 / 字号才可能在设置变化时重组。
     */
    settingsModel: TimetableSettingsModel,
    /** 回到主屏时重读设置后的回推（外层据此更新主题）。 */
    onReloadSettings: (TimetableSettingsModel) -> Unit,
) {
    val showDock = homeDockVisible(settingsModel)
    val shellRail = rememberQingyuShellRailAdaptive(railEnabled = showDock)

    // ── 两个「运行期偏好」：改了当场生效，不用重启（Dart 是同一个形态）───────────────
    val systemHaptics = LocalHapticFeedback.current
    val shellHaptics: HapticFeedback =
        if (wiring.enableHaptics) systemHaptics else NoopHapticFeedback
    val navigation = rememberShellNavigation(wiring, firstRunPage, settingsModel)
    val backStack = navigation.backStack
    val pagerState = navigation.home.pagerState
    val currentRootId = navigation.home.currentRootId
    val dockPageIds by navigation.home.pageIds
    val reportWindow = LocalReportWindow.current

    ShellAiActions(navigation)
    ShellSettingsEffects(wiring, onReloadSettings)
    ShellExternalEntryEffect(onOpenPage = navigation::openExternalEntry)
    ShellHomeMenuActions(navigation)

    // 栈顶路由：是 Dock 则停在主屏；是 Page 则压着页面层。
    val topRoute = backStack.lastOrNull()
    val atRoot = topRoute is ShellRoute.Dock
    val visiblePage = when (topRoute) {
        is ShellRoute.Page -> topRoute.id
        is ShellRoute.ZoomPage -> topRoute.id
        else -> when (val root = dockPageIds.getOrNull(pagerState.currentPage)) {
            ROOT_WEEK -> when (wiring.homeViewMode) {
                TimetableHomeViewMode.DAY -> "c3.day"
                TimetableHomeViewMode.MONTH -> "c2.month"
                else -> ROOT_WEEK_PAGE_ID
            }
            HomeDockNavModel.DEV_INDEX_ID -> "index"
            else -> rootPageIdFor(root.orEmpty()) ?: "unknown_page"
        }
    }
    // miuix 横滑直接弹栈，不经过编辑页的放弃确认和外观回滚。
    val editorHandlesBack = when (visiblePage) {
        "d1.addCourse", "b.appearanceEditor", "b.materialGeneral", "b.materialCourseCard", "b.backdropFlow" -> true
        else -> false
    }
    val swipeDismiss = when {
        !wiring.enableSwipeBack || editorHandlesBack -> NavSwipeDirection.None
        LocalLayoutDirection.current == LayoutDirection.Rtl -> NavSwipeDirection.RightToLeft
        else -> NavSwipeDirection.LeftToRight
    }
    // 预加载的邻页和嵌套的课表内容也会进入组合，只有栈顶与底栏当前页能决定帧归属。
    LaunchedEffect(visiblePage) {
        PerfProbe.beginPage(visiblePage)
        reportWindow?.visible(visiblePage)
    }
    if (launch?.pendingWindow != null) {
        // 预组合的邻页、通知落页以及从导览跳到导入/恢复页都不能算课表就绪。
        when {
            !atRoot || ShellExternalEntryHub.pendingPageId != null ||
                dockPageIds.getOrNull(pagerState.currentPage) != ROOT_WEEK -> SideEffect { launch.skipLanding() }
            !pagerState.isScrollInProgress -> launch.ObserveFrame(timetable = true)
        }
    }
    if (com.mutx163.qingyu.platform.ReportMonitor.active) {
        LaunchedEffect(pagerState) {
            snapshotFlow { pagerState.isScrollInProgress }.collect { moving ->
                ReportActionTrail.pager(ReportActionTrail.visiblePage(), if (moving) "dock_start" else "dock_idle")
            }
        }
    }

    navigation.home.AlignDockOrder()
    val railSelectedId = dockSelectedIdOf(currentRootId, wiring.homeViewMode)
    ReloadHomeSettingsOnReturn(wiring, settingsModel, atRoot, onReloadSettings)

    // 返回首页保持周、日、月档。课表不在 Pager 中时交给系统处理。
    val homeRootId = rootItemIdForView(wiring.homeViewMode)
    // 首页根**必须真的在 Pager 里**才拦返回：底栏既没排课表 / 月视图格、冷启动也没落在那里时
    // 根本没有可回的目标，交系统退 App —— 否则这会变成「按了没反应」的死键。
    val homeRootPageIndex = DockPagerMotion.indexOfPage(dockPageIds, homeRootId)
    // 防止压栈那一帧 NavDisplay 处理器尚未在 SideEffect 启用时出现「无处理器」空窗而退出 Activity（对齐 XMillet）。
    val pushGapBackState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = pushGapBackState,
        isBackEnabled = backStack.size > 1,
        onBackCancelled = {
            ReportActionTrail.action("predictive_back", phase = "gesture", result = "cancelled")
        },
        onBackCompleted = { navigation.popPage("predictive_back", topRoute) },
    )
    BackHandler(enabled = atRoot && currentRootId != homeRootId && homeRootPageIndex != null) {
        ReportActionTrail.action("back_to_home", phase = "input", result = "observed")
        navigation.home.animateDockPagerTo(homeRootId)
    }

    // 玻璃的背景采样源：**栈底条目的页面内容**先被录进这个 layer，坞再拿它当 backdrop。
    // 必须挂在页面内容上、而不是包住底栏自己 —— 包住就会把坞自己也录进去，
    // 坞于是拿「含自己」的图去算模糊，动画里明暗会来回颤（与搬层前的纪律同一条）。
    //
    // ⚠️ 录制有成本：miuix 的 `LayerBackdropNode.draw()` 实际是
    // `drawContent(); recordLayer { onDraw() }` —— 内容每重绘一帧（滚动、转场、任何动画），
    // 都会先在屏幕上画一遍、再把整屏录进一张离屏 GraphicsLayer。所以只在
    // **有坞 + 设备支持 runtime shader** 时才挂；坞搬进栈底条目之后，压着页面时坞不再
    // 绘制（栈底条目不再重绘），这段录制也随之停下。
    val backdrop = rememberLayerBackdrop()
    val glassAvailable = isRuntimeShaderSupported()
    // 只有坞**真的会采样**（液态 / 磨砂档 + 设备支持 + 宽屏档坞没被 Rail 取代）才挂录像层：
    // 实体档 / 关掉时坞不跑 drawBackdrop，录像纯属每次重绘多画一遍整页（2026-11-01 审计）；
    // 宽屏档坞整块不组合（`replacedByRail`），采样源也随之停掉。
    val recordBackdrop = glassAvailable && !shellRail.railVisible &&
        rememberHomeDockUsesBackdrop(settingsModel)
    val pageModifier = Modifier.fillMaxSize().then(
        if (recordBackdrop) Modifier.layerBackdrop(backdrop) else Modifier,
    )
    val semester = wiring.timetable.snapshot.settings

    // 根 Scaffold：只为一件事——把弹层（`OverlayBottomSheet` / `OverlayListPopup`）的宿主
    // 抬到玻璃底栏之上。miuix 的弹层走「root scaffold」这条通道；没有这层根 Scaffold 时，
    // 它落在课表页自己的 Scaffold 里，而玻璃底栏画在页内容的上一层 → 弹层底部会被底栏盖住。
    // 容器透明 + 窗口内缩置零：不改变页面自身的边到边布局。
    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { _ ->
        com.mutx163.qingyu.app.ExitReportPromptHost(
            model = settingsModel,
            coreSettings = { wiring.timetable.snapshot.settings },
            backdrop = backdrop.takeIf { recordBackdrop },
        )
        // 震动总开关的落点：整棵页面树都挂在它下面（含玻璃坞与两个入口页）。
        // 宽屏自适应注入（第 2 批）：Rail 出现后，页面骨架的限宽/顶栏按「内容区宽」取值
        // （`QingyuPageScaffold` 经第 1 批预留的 [QingyuLocalWindowAdaptive] 消费）；
        // 无 Rail 时注入值与按窗口宽自算等价，手机竖屏行为不变。
        CompositionLocalProvider(
            LocalHapticFeedback provides shellHaptics,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // 宽屏档：Rail 在 NavDisplay 左侧（demo `AppContent.kt:251-276` 同一结构）。
                // Row 无条件存在、Rail 条件组合——NavDisplay 保持**同一个组合位置**，
                // 宽窄切换（旋转/分屏）只增删外壳，不重建当前路由、不丢返回栈与转场状态。
                Row(modifier = Modifier.fillMaxSize()) {
                    if (shellRail.railVisible) {
                        ShellNavigationRail(
                            settingsModel = settingsModel,
                            selectedId = railSelectedId,
                            // 条目 → 壳页面：与坞同一张表（视图动作另有分支）。
                            isNavigable = { id -> shellTimetableMenuSupported(id) },
                            // Rail 常驻可点：先弹回主屏再切换（`selectRoot` 的栈守卫会把
                            // 压着页面时的点击吞掉，见 ShellNavigation.railSelectRoot）。
                            onSelect = navigation::railSelectRoot,
                            onRoundButton = { navigation.handleRoundButton(settingsModel.glassDockButtonEntryId) },
                            expanded = shellRail.railExpanded,
                            // 与坞同一份学期数据：宽屏档坞不组合，周格「第几周」只能靠这里画。
                            semesterStartDate = semester.semesterStartDate?.toLocalDate(),
                            semesterWeekCount = semester.semesterWeekCount,
                        )
                    }
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            // 宽屏档：Rail 已经占掉左边那条边，页面再按窗口的起始侧内边距
                            // （挖孔 / 侧边导航）缩一次，就会在容器里整体偏右、右边变窄。
                            // 官方 miuix-nav 文档「多栏」一节的第三条就是这条口径：
                            // pane 旁边有 chrome 时，chrome 已吃掉的边内边距不要再加一次。
                            .then(
                                if (shellRail.railVisible) {
                                    Modifier.consumeWindowInsets(
                                        WindowInsets.systemBars
                                            .union(WindowInsets.displayCutout)
                                            .only(WindowInsetsSides.Start),
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            // 宽屏档转场层不许画到 Rail 上面（demo `AppContent.kt:263` 同一条）。
                            .then(if (shellRail.railVisible) Modifier.clipToBounds() else Modifier),
                    ) {
                        // 在导航内容内读取偏好，切换档位时不重算外层侧栏、底栏和课表入口。
                        val mode = wiring.backAnimationMode
                        val direction = wiring.backExitDirection
                        val speed = wiring.pageTransitionSpeed
                        val pageTransition = remember(mode, direction, speed) {
                            qingyuNavTransition(mode, direction, speed)
                        }
                        // 外层先收到横滑。内层还有页面可退时，只关闭宿主这层的横滑。
                        val nestedStacks = remember { mutableStateMapOf<NavKey, NavBackStack>() }
                        val pageSwipe = when {
                            (nestedStacks[topRoute]?.size ?: 0) > 1 -> NavSwipeDirection.None
                            else -> swipeDismiss
                        }
                        val radius = if (shellRail.railVisible) 0.dp else rememberNavSystemCornerRadius()
                        val scale = mode == BackAnimationMode.Scale
                        val navBackdropColor = when {
                            scale -> Color(QingyuTheme.scaffoldBackground(dark = isSystemInDarkTheme()))
                            else -> Color.Unspecified
                        }
                        val navEffects = remember(radius, scale, navBackdropColor) {
                            NavDisplayEffects(
                                cornerClipRadius = radius,
                                cornerClipMode = if (scale) NavCornerClipMode.All else NavCornerClipMode.Leading,
                                backdropColor = navBackdropColor,
                            )
                        }
                        CompositionLocalProvider(
                            // 侧栏内置开合按钮会改变实际占宽，不能从窗口断点反推。
                            QingyuLocalWindowAdaptive provides qingyuAdaptiveFor(maxWidth.value, maxHeight.value),
                            LocalShellTransition provides pageTransition,
                            LocalShellNavEffects provides navEffects,
                            LocalShellSwipeDismiss provides swipeDismiss,
                            LocalNestedBackStacks provides nestedStacks,
                            LocalStartTimetable provides { id, target -> navigation.pushPage(id, target) },
                        ) {
                            NavDisplay(
                                backStack = backStack,
                                onBack = { navigation.popPage("nav_back", topRoute) },
                                // 对齐 XMillet：push 沿用官方默认（叠加用户倍率），pop/predictivePop 按档位切换。
                                transition = pageTransition,
                                effects = pageTransition.effectsForDisplay(navEffects),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                entry<ShellRoute.Dock>(swipeDismiss = NavSwipeDirection.None) { _ ->
                                    pageTransition.BindTop(backStack)
                                    CompositionLocalProvider(LocalQingyuPageIsRootEntry provides true) {
                                        ShellHomeHost(
                                            navigation = navigation,
                                            settingsModel = settingsModel,
                                            shellRail = shellRail,
                                            backdrop = backdrop.takeIf { glassAvailable },
                                            pageModifier = pageModifier,
                                            onReloadSettings = onReloadSettings,
                                        )
                                    }
                                }
                                entry<ShellRoute.Page>(swipeDismiss = pageSwipe) { route ->
                                    pageTransition.BindTop(backStack, wiring.cardClickLock)
                                    DisposableEffect(route.id, route.pushToken) {
                                        onDispose {
                                            ReportActionTrail.action(
                                                "nav_entry_dispose",
                                                pageId = route.id,
                                                phase = "lifecycle",
                                                result = "disposed",
                                                detail = "token_${route.pushToken}",
                                            )
                                        }
                                    }
                                    CompositionLocalProvider(LocalQingyuPageIsRootEntry provides false) {
                                        ShellPageContent(
                                            pageId = route.id,
                                            onBack = { navigation.popPage("page_back", route) },
                                            timetableTarget = route.timetable,
                                            onBackToRoot = { navigation.completeTimetable(route) },
                                            wiring = wiring,
                                            onOpenPage = { target -> navigation.openFrom(route, target) },
                                            onSettingsChanged = onReloadSettings,
                                        )
                                    }
                                }
                                // 「首页缩放」档（目前只有外观编辑页）：官方 `NavTransitions.None` = 瞬时切换，
                                // 页面自己从整屏缩进预览卡（`AppearanceEditorScreen` 的入场）。
                                // 不写自研转场：这里只是**不插一脚**，几何全在页面内部。
                                entry<ShellRoute.ZoomPage>(transition = InstantSwap, swipeDismiss = swipeDismiss) { route ->
                                    pageTransition.BindTop(backStack, wiring.cardClickLock)
                                    DisposableEffect(route.id, route.pushToken) {
                                        onDispose {
                                            ReportActionTrail.action(
                                                "nav_entry_dispose",
                                                pageId = route.id,
                                                phase = "lifecycle",
                                                result = "disposed",
                                                detail = "token_${route.pushToken}",
                                            )
                                        }
                                    }
                                    // 推入型条目（外观编辑页从底栏点进也是推一层）：与 Page 同判，保留返回箭头。
                                    CompositionLocalProvider(LocalQingyuPageIsRootEntry provides false) {
                                        ShellPageContent(
                                            pageId = route.id,
                                            onBack = { navigation.popPage("zoom_back", route) },
                                            wiring = wiring,
                                            onOpenPage = navigation::openPage,
                                            onSettingsChanged = onReloadSettings,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 进程恢复时携带「上次已投递的通知落点页 id」的实例状态键（判据见
 * `core/ShellLaunchLanding`，本键只负责把值带过重建）。
 */
private const val STATE_POSTED_LAUNCH_PAGE = "qingyu.postedLaunchPage"

/**
 * `NavTransitions.None` + **短驱动时长**（[INSTANT_SWAP_DURATION_MS]）。
 *
 * 「首页缩放」档几何上零位移（位置全在页面自己的入场里），但驱动 float 仍要走完，
 * 压到 100ms 后视觉上仍是瞬时切换，旧条目也不会长期挡点击。
 */
private val InstantSwap: NavTransition = object : NavTransition {
    private val delegate = NavTransitions.None
    private val fastMotion = NavMotion(
        programmatic = NavSettleSpec.Tween(INSTANT_SWAP_DURATION_MS, NavProgrammaticEasing),
    )

    override fun Modifier.transformEntry(scope: NavTransitionScope): Modifier =
        with(delegate) { this@transformEntry.transformEntry(scope) }

    override val opaqueDepth: Float get() = delegate.opaqueDepth

    override val dismissDirection: NavSwipeDirection get() = delegate.dismissDirection

    override val motion: NavMotion get() = fastMotion

    override fun scrimFraction(scope: NavTransitionScope): Float = delegate.scrimFraction(scope)
}

/** 「首页缩放」档的驱动时长：只够把旧条目卸掉，不构成可见动画。 */
private const val INSTANT_SWAP_DURATION_MS = 100

/** 震动关掉时的空实现：所有 `performHapticFeedback` 都静默丢弃。 */
private object NoopHapticFeedback : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
}
