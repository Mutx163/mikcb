package com.mutx163.qingyu.pages.shell

import org.junit.Assert.assertTrue
import org.junit.Test
import com.mutx163.qingyu.testutil.SourceSlice
import com.mutx163.qingyu.testutil.readKotlinSourceNoStrings
import com.mutx163.qingyu.testutil.readKotlinSourceNormalized

/**
 * 「设置只解析一次 + 启动分段打点」的接线守卫（A1/A2 · 2026-11-03）。
 *
 * ## 它防的是哪一类事故
 *
 * A1：首帧前同一份 `timetable_settings` JSON 曾被主线程解析 **4 遍**
 * （attachBaseContext / ShellWiring 构造 / setContent 的 remember / initialRootId 的
 * remember）——静态审计的确证问题。修法：ShellWiring 构造时全量解析**一次**
 * （`initialSettings`），两处 remember 改用共享值；attachBaseContext 只读语言单键
 * （`localeTagFromRawSettingsJson`，不建模型）。本守卫钉住「解析一次 + 共享传递」，
 * 谁把任何一处改回自己重新解析，这里必须红。
 *
 * A2：启动分段补 `mainEnter`（Application 首行、显式时间戳）与 `firstFrame`
 * （setContent 后第一个 vsync）。加上既有的 `shellAttach`，「进程 → Application →
 * 壳挂载 → 首帧」三段在报表里都可归因；谁删了任何一段，这里必须红。
 *
 * ## 为什么读源码文本
 *
 * 「谁在组合期 / onCreate 里调了什么」在编译产物里看不出来；与同目录
 * `HomeSettingsRefreshGuardTest` / `DayViewWiringGuardTest` 同一套做法：
 * 首帧共享初值与后台回调分别切片检查，不以全文件 load 次数推断执行时机。
 */
class ShellColdStartWiringGuardTest {

    // ------------------------------------------------------------------ A1

    @Test
    fun `壳的全量设置解析只有一处且必须共享`() {
        val wiring = readKotlinSourceNormalized("${MAIN}/pages/ShellWiring.kt")
        assertTrue(
            "`ShellWiring.initialSettings` 必须是公开 val、由 settingsModel 解析：\n" +
                "setContent 的主题桥初值与 initialRootId 都靠它共享冷启动那一次解析。",
            "val initialSettings: TimetableSettingsModel = settingsModel.load()" in wiring,
        )
    }

    @Test
    fun `attachBaseContext 只读语言单键不建模型`() {
        val shell = readKotlinSourceNormalized("${MAIN}/pages/PagesShellActivity.kt")
        assertTrue(
            "withAppLocale 必须走单键读取（localeTagFromRawSettingsJson）：重新出现" +
                "整模型反序列化会把首帧前的解析次数弹回去。",
            "localeTagFromRawSettingsJson(" in shell,
        )
        assertTrue(
            "PagesShellActivity 不允许再构造 TimetableSettingsModelStore（那是整模型" +
                "解析）：语言覆写只需 timetable_settings 里的一个键。",
            "TimetableSettingsModelStore(" !in shell,
        )
    }

    @Test
    fun `首帧前的两处 remember 必须用共享初值`() {
        val shell = listOf(
            "PagesShellActivity.kt", "ShellNavigation.kt", "ShellSettingsEffects.kt",
            "ShellHomeHost.kt", "ShellStartup.kt", "ShellAiActions.kt",
        ).joinToString("\n") { readKotlinSourceNoStrings("$MAIN/pages/$it") }
        assertTrue("壳不允许再构造全量设置存储", "TimetableSettingsModelStore(" !in shell)
        assertSettingsLoadScopes(shell)
    }

    private fun assertSettingsLoadScopes(shell: String) {
        assertTrue(
            "setContent 的主题桥初值必须用 wiring.initialSettings（共享解析），" +
                "不能自己重新解析 JSON。",
            "mutableStateOf(wiring.initialSettings)" in
                SourceSlice.functionBody(shell, "var settingsModel by remember(wiring)"),
        )
        assertTrue(
            "initialRootId 必须用 wiring.initialSettings.timetableHomeViewMode" +
                "（共享解析）。",
            "rootItemIdForView(wiring.initialSettings.timetableHomeViewMode)" in
                SourceSlice.functionBody(shell, "val initialRootId = remember(wiring)"),
        )
        val listeners = SourceSlice.functionBody(shell, "DisposableEffect(wiring)")
        val preferenceCallback = SourceSlice.functionBody(listeners, "val listener = SharedPreferences.OnSharedPreferenceChangeListener")
        val preferenceReload = SourceSlice.functionBody(preferenceCallback, "if (logical == TimetableStore.KEY_SETTINGS) scope.launch")
        val repositoryCallback = SourceSlice.functionBody(listeners, "val repositoryListener = wiring.timetable.observe")
        val repositoryReload = SourceSlice.functionBody(repositoryCallback, "scope.launch")
        val load = "wiring.settingsModel.load()"
        for (callback in listOf(preferenceReload, repositoryReload)) {
            val io = SourceSlice.functionBody(callback, "withContext(Dispatchers.IO)")
            assertTrue("监听回调必须在 IO 中重读设置", load in io)
            assertTrue("监听回调不得在 IO 外同步重读设置", load !in callback.replaceFirst(io, ""))
        }
        for ((callback, reload) in listOf(
            preferenceCallback to preferenceReload,
            repositoryCallback to repositoryReload,
        )) {
            assertTrue("监听回调不得在 launch 外同步重读设置", load !in callback.replaceFirst(reload, ""))
        }
        val rootReload = SourceSlice.functionBody(shell, "LaunchedEffect(atRoot)")
        val background = SourceSlice.functionBody(rootReload, "withContext(Dispatchers.Default)")
        assertTrue("返回主屏必须在后台重读设置", load in background)
        assertTrue("返回主屏不得在后台块外同步重读设置", load !in rootReload.replaceFirst(background, ""))
        assertTrue("非主屏不得触发返回刷新", rootReload.indexOf("if (!atRoot) return@LaunchedEffect") in 0 until rootReload.indexOf(load))
        assertTrue("返回时只有设置变化才回推刷新",
            "val changed = fresh != current" in rootReload &&
                rootReload.indexOf("if (!changed) return@LaunchedEffect") in 0 until rootReload.indexOf("onReloadSettings(fresh)"))
        assertTrue(
            "设置重读只能位于已核实的监听回调或返回主屏后台块，组合期必须复用冷启动初值",
            load !in shell.replaceFirst(preferenceCallback, "").replaceFirst(repositoryCallback, "").replaceFirst(rootReload, ""),
        )
    }

    // ------------------------------------------------------------------ A2

    @Test
    fun `启动分段必须有三段且 mainEnter 在 super 之前`() {
        val shell = readKotlinSourceNormalized("${MAIN}/pages/PagesShellActivity.kt")
        val app = readKotlinSourceNormalized("${MAIN}/UmengApplication.kt")
        val mainEnter = """PerfProbeCore.markStartup("mainEnter", """
        assertTrue(
            "UmengApplication.onCreate 必须打 mainEnter，且用 PerfProbeCore 的" +
                "**显式时间戳**重载（此刻探针未安装、内部时钟未配置，" +
                "platform 层无时间戳版本会把打点丢掉）。",
            mainEnter in app,
        )
        assertTrue(
            "mainEnter 必须在 onCreate 首行（super.onCreate() 之前）：晚了就把" +
                "Application 自己的耗时漏进上一段，分段失真。",
            app.indexOf(mainEnter) in 0 until app.indexOf("super.onCreate()"),
        )
        assertTrue(
            "壳挂载打点 shellAttach 不许删：mainEnter 与 firstFrame 之间的分段靠它。",
            """PerfProbe.markStartup("shellAttach")""" in shell,
        )
        assertTrue(
            "首帧必须补 firstFrame 打点（setContent 后第一个 vsync）：没有它，" +
                "「壳挂载 → 首帧」这段最贵的开销在报表里不可归因。",
            """PerfProbe.markStartup("firstFrame")""" in shell,
        )
    }

    // ------------------------------------------------ 冷启动首帧：天气缓存 / 启动对账

    @Test
    fun `天气缓存必须在首帧前同步进内存`() {
        val wiring = readKotlinSourceNormalized("${MAIN}/pages/ShellWiring.kt")
        assertTrue(
            "ShellWiring 构造时必须调 weather.loadCached()：只在页面里 LaunchedEffect 调 " +
                "initialize() 的话，首帧没有天气行，数据到了才突然多出一行（用户实报）。",
            "weather.loadCached()" in wiring,
        )
        assertTrue(
            "weather.loadCached() 必须写在 `val weather: WeatherProvider by lazy` 之后：" +
                "Kotlin 的 init 块按书写顺序执行，写在前面时 by lazy 的委托还没初始化，会 NPE。",
            wiring.indexOf("val weather: WeatherProvider by lazy") in
                0 until wiring.indexOf("weather.loadCached()"),
        )
    }

    @Test
    fun `启动对账必须搬到首帧之后`() {
        val wiring = readKotlinSourceNormalized("${MAIN}/pages/ShellWiring.kt")
        val shell = readKotlinSourceNormalized("${MAIN}/pages/PagesShellActivity.kt")
        assertTrue(
            "ShellWiring 构造函数里不允许再调 reconcileNativePrefsFromSettings()：" +
                "它要读整份设置 JSON、还可能排一次 AlarmManager（binder）。" +
                "改成首帧后由 reconcileStartupPrefs() 在 IO 块里调。",
            "fun reconcileStartupPrefs()" in wiring,
        )
        assertTrue(
            "首帧之后的 IO 副作用块必须调 wiring.reconcileStartupPrefs()，否则对账永远不跑。",
            "wiring.reconcileStartupPrefs()" in shell,
        )
    }

    @Test
    fun `守卫本身没有空转`() {
        // 防空转：解析器坏了会让上面几条全部变绿 —— 那比没有守卫更糟。
        val shell = readKotlinSourceNormalized("${MAIN}/pages/PagesShellActivity.kt")
        assertTrue(
            "PagesShellActivity.kt 读出来太短（${shell.length} 字符），解析可能坏了",
            shell.length > 1000,
        )
        val wiring = readKotlinSourceNormalized("${MAIN}/pages/ShellWiring.kt")
        assertTrue(
            "ShellWiring.kt 读出来太短（${wiring.length} 字符），解析可能坏了",
            wiring.length > 1000,
        )
    }

    private companion object {
        const val MAIN = "android/app/src/main/kotlin/com/mutx163/qingyu"
    }
}
