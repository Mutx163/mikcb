package com.mutx163.qingyu.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.mutx163.qingyu.calendar.HolidayData
import com.mutx163.qingyu.calendar.HolidayEntry
import com.mutx163.qingyu.calendar.HolidayPreferences
import com.mutx163.qingyu.calendar.HolidayProvider
import com.mutx163.qingyu.pages.timetable.month.MonthHolidaySettings
import com.mutx163.qingyu.pages.timetable.month.initializeMonthHolidayData
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 月视图节假日数据的**可观察状态**。
 *
 * 只读消费：壳把 [holidayData] / [overrideEnabled] / [markingEnabled] 三个值
 * 原样传给 `MonthViewHost`。写入只发生在 [rememberMonthHolidayState] 的后台
 * effect 与 provider 的监听回调里。
 */
@Stable
class MonthHolidayState internal constructor() {

    /**
     * 官方 + 自定义合并后的年度数据（[HolidayProvider.mergedData] 口径）。
     *
     * `null` = 没有数据：月视图按「无假期」渲染，不崩、不伪造空数据。
     */
    var holidayData: HolidayData? by mutableStateOf(null)
        private set

    /** 按年份查询「官方 + 自定义」假期（跨年翻月用）；每次数据源刷新时换引用触发重组。 */
    var holidayDataForYear: ((Int) -> HolidayData?)? by mutableStateOf(null)
        private set

    private val officialYearCache = HashMap<Int, HolidayData?>()

    /** 设置存档里的 `holidayOverrideEnabled`（缺键 / 坏值 = false）。 */
    var overrideEnabled: Boolean by mutableStateOf(false)
        private set

    /** 设置存档里的 `enableHolidayMarking`（缺键 / 坏值 = true）。 */
    var markingEnabled: Boolean by mutableStateOf(true)
        private set

    internal fun applySettings(settings: MonthHolidaySettings) {
        overrideEnabled = settings.overrideEnabled
        markingEnabled = settings.markingEnabled
    }

    internal fun applyData(data: HolidayData?) {
        holidayData = data
    }

    internal fun refreshYearLookup(provider: HolidayProvider) {
        officialYearCache.clear()
        val custom: List<HolidayEntry> = provider.snapshot.customHolidays
        holidayDataForYear = { year ->
            val official = if (officialYearCache.containsKey(year)) {
                officialYearCache[year]
            } else {
                runCatching { provider.readCachedYear(year) }.getOrNull()
                    .also { officialYearCache[year] = it }
            }
            if (official == null && custom.isEmpty()) {
                null
            } else if (custom.isEmpty()) {
                official
            } else {
                HolidayData(
                    year = official?.year ?: year,
                    version = official?.version ?: 0,
                    entries = (official?.entries ?: emptyList()) + custom,
                )
            }
        }
    }
}

/**
 * 月视图假期数据的薄宿主：后台初始化 provider、订阅它的变化、顺带读两个真实设置。
 *
 * ## 用法（壳侧，`ShellPageIndex` 的 `"c2.month"` 分支）
 *
 * ```
 * val holidayState = rememberMonthHolidayState(wiring.holiday)
 * MonthViewHost(
 *     …,
 *     holidayData = holidayState.holidayData,
 *     holidayOverrideEnabled = holidayState.overrideEnabled,
 *     holidayMarkingEnabled = holidayState.markingEnabled,
 * )
 * ```
 *
 * ## 线程与失败语义
 *
 * - [HolidayProvider.initialize] 同步阻塞（读盘 / 取网 / 写盘），所以放在
 *   `Dispatchers.IO`；设置 JSON 的读盘也一并挪过去，主线程不碰存储。
 * - 初始化失败**不外抛**：[initializeMonthHolidayData] 收敛成 null（或保留旧值），
 *   月视图得到空态而不是崩溃。
 * - [HolidayProvider.initialize] 幂等：设置页已经加载过时这里只是命中内存 / 本地缓存，
 *   不会多发一次网络请求。
 * - provider 的监听保证「用户在设置页改了自定义假期 / 检查了更新」后，
 *   月视图拿到的是新数据（自定义假期已并进 [MonthHolidayState.holidayData]）。
 *
 * @param provider 与设置页、桌面小组件共用的那一份 `HolidayProvider`（壳里是 `wiring.holiday`）。
 */
@Composable
fun rememberMonthHolidayState(provider: HolidayProvider): MonthHolidayState {
    val context = LocalContext.current
    // 与 `LiveSelfCheckHost` 同形：宿主自己用应用上下文开一份只读的设置存储。
    // `ShellWiring.timetableStore` 是 private，壳侧没有可传的实例。
    val store = remember(context) { TimetableStore(PrefsKeyValueStore(context)) }

    // 两个假期开关**跟着设置页变**（2026-12-03 补，与 `TimetableHost` 的 holidayRevision 同一写法）：
    // 以前只在挂载时读一次，月视图常驻在底栏翻页器里时，改了「假期标记 / 今天放假」回来还是旧值。
    var settingsRevision by remember { mutableIntStateOf(0) }
    var holidayPrefsRevision by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    DisposableEffect(context) {
        val preferences = context.applicationContext
            .getSharedPreferences(PrefsKeyValueStore.PREFS_NAME, Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, physicalKey ->
            val logical = physicalKey?.let { FrozenValueCodec.logicalKey(it) }
                ?: return@OnSharedPreferenceChangeListener
            // 回调线程 = 写入线程（设置页在 IO 上写），Compose 状态回主线程改。
            if (logical == TimetableStore.KEY_SETTINGS) scope.launch { settingsRevision++ }
            if (logical == HolidayPreferences.CUSTOM_HOLIDAYS_KEY ||
                logical.startsWith(HolidayPreferences.DATA_KEY_PREFIX)
            ) {
                scope.launch { holidayPrefsRevision++ }
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return rememberMonthHolidayState(provider, store, settingsRevision, holidayPrefsRevision)
}

/**
 * 可注入 [store] 的重载（测试 / 将来的正式包宿主用；壳只调上面那个）。
 *
 * @param settingsRevision 设置存档变了就换一个值：两个假期开关随之重读。
 * @param holidayPrefsRevision 假期缓存或自定义假期在外部改动时清空按年缓存。
 */
@Composable
internal fun rememberMonthHolidayState(
    provider: HolidayProvider,
    store: TimetableStore,
    settingsRevision: Int = 0,
    holidayPrefsRevision: Int = 0,
): MonthHolidayState {
    // 初值同步取 provider 内存里那份（纯内存合并，不读盘）：以前从 null 起步，等 IO 初始化完
    // 才填入，于是每次进月视图假期底色 / 「班」都晚一拍冒出来，同时三页网格在进场动画里
    // 因版本戳变化整体重建一遍（2026-12-03 修）。
    val state = remember(provider, store) {
        MonthHolidayState().apply {
            applyData(runCatching { provider.mergedData() }.getOrNull())
            refreshYearLookup(provider)
        }
    }

    LaunchedEffect(provider, holidayPrefsRevision) {
        if (holidayPrefsRevision > 0) state.refreshYearLookup(provider)
    }

    LaunchedEffect(provider, store, settingsRevision) {
        val settings = withContext(Dispatchers.IO) {
            runCatching { MonthHolidaySettings.fromSettingsJson(store.loadSettingsJson()) }
                .getOrDefault(MonthHolidaySettings())
        }
        state.applySettings(settings)
    }

    LaunchedEffect(provider, store) {
        val fallback = state.holidayData
        val data = withContext(Dispatchers.IO) {
            initializeMonthHolidayData(provider, fallback = fallback)
        }
        state.applyData(data)
        state.refreshYearLookup(provider)
    }

    // 订阅 provider：设置页改了自定义假期 / 点了「检查更新」后，月视图跟着换数据。
    // provider 在 IO 线程初始化时也会回调这里：Compose 状态一律切回主线程再写。
    val scope = rememberCoroutineScope()
    DisposableEffect(provider) {
        val listener: () -> Unit = {
            scope.launch(Dispatchers.Main.immediate) {
                state.applyData(provider.mergedData())
                state.refreshYearLookup(provider)
            }
        }
        provider.addListener(listener)
        onDispose { provider.removeListener(listener) }
    }

    return state
}
