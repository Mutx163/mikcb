package com.mutx163.qingyu.app

import android.util.Log
import com.mutx163.qingyu.components.LocalAppSnackbar
import top.yukonga.miuix.kmp.glass.GlassDialog
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuSheet
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.pages.import.CourseAutoRefreshModel
import com.mutx163.qingyu.pages.import.CourseAutoRefreshSchedule
import com.mutx163.qingyu.pages.import.CourseAutoRefreshSettingsLogic
import com.mutx163.qingyu.pages.import.CourseAutoRefreshStore
import com.mutx163.qingyu.pages.shellPageIdForRoute
import com.mutx163.qingyu.pages.settings.GlassDockEditorScreen
import com.mutx163.qingyu.pages.settings.GlassDockEditorState
import com.mutx163.qingyu.pages.settings.HomeMenuEditorScreen
import com.mutx163.qingyu.pages.settings.MiuixRowComponent
import com.mutx163.qingyu.pages.settings.NavigationBackState
import com.mutx163.qingyu.pages.settings.SettingsAction
import com.mutx163.qingyu.pages.settings.SettingsGeneralPage
import com.mutx163.qingyu.pages.settings.SettingsGlassDockEditorPage
import com.mutx163.qingyu.pages.settings.SettingsHomeMenuEditorPage
import com.mutx163.qingyu.pages.settings.SettingsHomeMenuEditorState
import com.mutx163.qingyu.pages.settings.HomeTitlePreviewCard
import com.mutx163.qingyu.pages.settings.SettingsHomeNavigationPage
import com.mutx163.qingyu.pages.settings.SettingsPageBridge
import com.mutx163.qingyu.pages.settings.SettingsPageScreen
import com.mutx163.qingyu.pages.settings.SettingsResetScope
import com.mutx163.qingyu.pages.settings.SettingsRowRenderTable
import com.mutx163.qingyu.pages.settings.SettingsStrings
import com.mutx163.qingyu.pages.settings.SettingsThemeManagePage
import com.mutx163.qingyu.pages.settings.SettingsStringsExt2
import com.mutx163.qingyu.pages.settings.SettingsStringsExt3
import com.mutx163.qingyu.pages.settings.SettingsStringsExt4
import com.mutx163.qingyu.pages.settings.SettingsTimetablePageSettingsPage
import com.mutx163.qingyu.pages.settings.debouncedSliderRowIds
import com.mutx163.qingyu.pages.settings.settingsPreviewDraft
import com.mutx163.qingyu.theme.QingyuTheme
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import com.mutx163.qingyu.platform.ScreenCaptureWatcher
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.ColorPicker
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NumberPicker
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.util.Locale

/**
 * 设置族宿主（Phase 3.5 · 设置族竖切第一刀）。
 *
 * 一份渲染层（`SettingsPageScreen(spec, …)`）服务 20 页，所以宿主也只有这一份：
 *
 * ```
 * TimetableSettingsModelStore ──load──▶ TimetableSettingsModel
 *          ▲                                  │ SettingsPageBridge.toSettingsPageState
 *          │ save                             ▼
 *          └──────── Write ◀── SettingsActionDispatcher ◀── onAction(action, target, rowId)
 *                                            │
 *                                            └── 其余意图（导航/弹层/剪贴板/恢复默认）→ 壳
 * ```
 *
 * ## 本刀只认 4 页
 *
 * 通用 / 外观 / 主题管理 / 课程卡片（[SettingsPageBridge.SUPPORTED_PAGE_IDS]）。
 * 传别的页 id ⇒ `specFor` 返回 null ⇒ **本宿主什么都不渲染**（由壳决定要不要回退到
 * 演示数据），不会崩。
 *
 * ## 写回与重组
 *
 * `WRITE_SETTING` 由分派器算出新模型 → `store.save(...)`（**合并写**，只覆盖本模型
 * 拥有的 35 个键）→ 更新本地状态 → 重组。界面立刻跟着变，盘上也同步变了。
 *
 * ## 与仓储（`TimetableRepository`）共用同一个键，为什么不冲突
 *
 * 仓储只写 `timetable_settings` 里的 **core 4 键**（sections / activeTimeSchemeId /
 * semesterWeekCount / semesterStartDate），本模型写另外 35 个显示键；两者都走
 * `TimetableStore.saveSettingsPatch` 的**读-合并-写**，所以谁都不会覆盖谁。
 * ⚠️ 反过来：仓储在内存里那份设置与本宿主不同步，宿主**不做**外部变更订阅——
 * 本刀里设置只从本宿主改（Dart 侧 `_updateDraft` → `_enqueuePersist` 也是这个形态）。
 *
 * ## 预览区
 *
 * 课程卡片页的 `previewFlex = 4` 需要一张课卡预览，本刀**不提供**（`preview = null`）：
 * 渲染层在 preview 为 null 时忽略 flex、内容占满（`SettingsPageRenderers.kt:112-121`），
 * 所以不会出现空白条。真预览要接课程数据与壁纸采样，留给下一刀。
 *
 * @param pageId 四个受支持页 id 之一。
 * @param store 设置模型的读写入口（壳里由 `PrefsKeyValueStore` 构造）。
 * @param onBack 返回；null = 无返回键（与 `SettingsPageScreen` 的语义一致）。
 * @param onNavigate 推页（`NAVIGATE` 意图的路由）。
 * @param onIntent 其余界面意图的**覆盖实现**；不传（默认 `null`）走本宿主内置的消费端
 *   [handleIntent]（剪贴板导出/导入、保存主题对话框、已存主题动作表、重新配色说明）。
 *   壳只有在想自己接管这些弹层时才传——**默认值不再是空实现**（2026-10-29 补口）。
 * @param onRequestColor 选色：壳弹官方 `ColorPicker`，选完调 `commit(hex)`。
 *   不传 = 宿主自带的 RGB 弹窗（见 [SettingsColorPickerDialog]），不会静默。
 */
@Composable
fun SettingsHost(
    pageId: String,
    store: TimetableSettingsModelStore,
    onBack: (() -> Unit)? = null,
    onNavigate: (route: String) -> Unit = {},
    onIntent: ((SettingsDispatch) -> Unit)? = null,
    /** 传 null 时宿主自带一个 RGB 选色弹窗；壳想接官方选色器时再传实现。 */
    onRequestColor: ((rowId: String, currentHex: String, commit: (String) -> Unit) -> Unit)? = null,
    /**
     * 课卡「课表重新配色」的弹层落点。
     *
     * 本宿主拿不到课程数据（只持有显示设置），所以真弹层由壳接线后回调这里打开。
     * 不传 = 保持旧口径「给一句不可用」，不假装能跑。
     */
    onRecolorRequested: (() -> Unit)? = null,
    /**
     * 顶部预览槽（课程卡片 / 课表页面两页的 4:6 分栏用）；null = 该页无预览。
     *
     * 入参是**本宿主当前草稿**（不是盘上存档）：开关 / 滑杆一改，宿主换草稿就当场重组预览，
     * 不必退出重进。取用口径唯一在 [settingsPreviewDraft]。
     */
    preview: (@Composable (TimetableSettingsModel) -> Unit)? = null,
    /**
     * 「课表自动更新」的本地存储（通用页用）。
     *
     * `null` = 壳没接这份存储 ⇒ `general.autoRefresh.*` 整块不渲染（页面按
     * `autoRefresh == null` 判掉，与 Phase 3.5 第一刀行为一致，不崩）。
     * 真值来自另一个 prefs 键，不来自 [TimetableSettingsModel]——理由见
     * Dart `lib/services/course_auto_refresh_store.dart:9-18`。
     */
    autoRefreshStore: CourseAutoRefreshStore? = null,
    /**
     * 页面转场速度**当场生效**的回调（滑杆拖到哪，转场就立刻变到哪）。
     *
     * Dart 同口径：`settings_general.dart:74-80` 先 `applyUserTransitionSpeed(value)`
     * 再做 250ms 防抖落盘。这里只广播值，怎么缩放转场由壳决定。
     */
    onTransitionSpeedChanged: (Double) -> Unit = {},
    /** 通用页「返回与动效」分组状态；null 时不渲染。 */
    navigationBackState: NavigationBackState? = null,
    /** 「返回与动效」分组行动作回调（rowId + target）。 */
    onNavigationBackAction: ((rowId: String, target: String?) -> Unit)? = null,
    /** 应用内震动总开关的当场生效回调（壳据此决定还要不要发触感反馈）。 */
    onHapticsChanged: (Boolean) -> Unit = {},
    /**
     * 设置模型每次变更后的回推（外观页「当场生效」用）。
     *
     * 为什么需要它：设置存储没有变更通道（只有 `load`/`save`），而主题桥
     * （`QingyuPageTheme` 的明暗 / 种子色 / 字重 / 字族 / 字号）在壳 Activity 那一层。
     * 本宿主改完设置如果只写盘，壳要等到「回到主屏」才重读——用户在外观页把主题模式
     * 切到深色、拖字号滑杆，屏上一点变化都没有，看起来就是「这些设置没接上」。
     *
     * 回调时机：滑杆拖动中**每次内存草稿**都发（预览要跟手），非滑杆在落盘校验通过后发；
     * 落盘失败时发的是**回滚后的盘上真值**，避免主题停在一个没存下的档位。
     * 不传 = 旧行为（只在离开本页 / 回主屏时生效）。
     */
    onModelChanged: (TimetableSettingsModel) -> Unit = {},
) {
    val appSnackbar = LocalAppSnackbar.current

    var model by remember(store) { mutableStateOf(store.load()) }
    // 防抖写盘器是 `remember` 的长生命周期对象，拿不到后续重组的新回调；
    // 用 `rememberUpdatedState` 让它始终调用**最新**那一个。
    val latestOnModelChanged by rememberUpdatedState(onModelChanged)
    val latestOnTransitionSpeedChanged by rememberUpdatedState(onTransitionSpeedChanged)
    var pendingReset by remember { mutableStateOf<SettingsResetScope?>(null) }
    var pendingColor by remember { mutableStateOf<ColorEdit?>(null) }
    var showDailyTimeSheet by remember { mutableStateOf(false) }
    var showRunNowNotice by remember { mutableStateOf(false) }
    /** 自动更新的配置（独立 prefs 键，不在 [TimetableSettingsModel] 里）。null = 没接。 */
    var schedule by remember(autoRefreshStore) { mutableStateOf(autoRefreshStore?.load()) }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    /**
     * 主题管理页的弹层状态（保存 / 重命名 / 删除确认 / 已存主题动作表）。
     *
     * 四种形态共用一个 sealed 层，弹层本体见文件末尾的 [SettingsThemeDialogHost]。
     * Dart 对应物：`_showSaveThemeDialog` / `_showRenameDialog` /
     * `showThemeDeleteConfirmDialog` / `showSavedThemeActionSheet`（`settings_appearance.dart:612-620`）。
     */
    var themeDialog by remember { mutableStateOf<ThemeDialogState?>(null) }

    /** 「能力还没接」的诚实说明框（重新配色等）；null = 不显示。 */
    var notice by remember { mutableStateOf<SettingsNotice?>(null) }

    /** 一次提示（Dart `showAppToast` / `showThemeFeedbackToast` 的对应物，宿主用系统 Toast）。 */
    fun toast(message: String) {
        if (message.isBlank()) return
        appSnackbar.show(message)
    }

    // 「上次 X / 下次约 Y」两段标签（`course_auto_refresh_settings.dart:226-240`）。
    //
    // ⚠️ 必须包 `remember`：这个 store 是**无状态**的，`lastSuccessAt/nextRunAt`
    // 每次都真读盘（1 个 JSON + 2 个 long），直接写在重组路径里等于每帧读三次 prefs。
    // 键取 `schedule`（写回后它就是新对象）与 store 本身，改设置或换宿主才重算。
    val autoState = remember(schedule, autoRefreshStore) {
        schedule?.let { current ->
            SettingsPageBridge.toAutoRefreshState(
                enabled = current.enabled,
                modeValue = current.mode.serialName,
                intervalHours = current.intervalHours,
                dailyMinuteOfDay = current.dailyMinuteOfDay,
                lastSuccess = autoRefreshStore?.lastSuccessAt(),
                nextRun = autoRefreshStore?.nextRunAt(LocalDateTime.now()),
            )
        }
    }

    val state = SettingsPageBridge.toSettingsPageState(
        model = model,
        autoRefresh = autoState,
        navigationBack = navigationBackState,
    )
    val spec = SettingsPageBridge.specFor(pageId, state) ?: return

    // 预览槽入参收成一条：永远是**当前草稿**（滑杆拖动中也逐帧跟手），
    // 与 [settingsPreviewDraft] 同一口径 —— 不再回读盘上存档。
    val previewSlot: (@Composable () -> Unit)? = preview?.let { slot ->
        { slot(settingsPreviewDraft(model)) }
    }

    /**
     * 拖动类（滑杆）行：拖动中只改内存，**250ms 后才落一次盘**。
     *
     * Dart 同一策略（`settings_general.dart:109-126`：`Timer(250ms)` + 离开前 flush）。
     * 不做这一步时 `PrefsKeyValueStore.putString` 的 `commit()` 会被拖动回调**每 tick**
     * 在主线程上同步调一次（读-合并-序列化-落盘整套），既卡又放大写盘。
     */
    val sliderRowIds = remember(spec) {
        debouncedSliderRowIds(spec.nodes)
    }

    /**
     * 滑杆拖动中：**全局换肤（字号 / 字重 / 种子色）先压着，松手才广播**。
     *
     * 为什么非压不可（2026-11-05 用户报「外观页拖字号，拉到一半就断、得松手重按」）：
     * 本页的 [onModelChanged] 是壳的 `onSettingsChanged`（`ShellPageIndex.kt:454-460`），
     * 它把 `appTextScale` 交给 `QingyuPageTheme`，而那里是**一层新的 `LocalDensity`**
     * （`QingyuPageTheme.kt:147-170`，只缩放 `fontScale`）。滑杆每 tick 都广播一次 =
     * 整棵页面树每帧换一次 density、重新测量布局；滑杆的拖动会话（miuix `Slider` 的
     * `Modifier.draggable`）就挂在被重排的这棵树上，于是手势在拖动途中就断了。
     *
     * 发布版同一条口径（用户口径以 v2.1.4.1 为准）：拖字号只改页面草稿 `_draft`
     * （`lib/screens/settings/settings_appearance.dart:267-304`），全局 `textScaler` 来自
     * provider（`main.dart:561-564`），拖动中只有那句样张按 `16 * _draft.appTextScale` 变。
     */
    var sliderDragActive by remember { mutableStateOf(false) }

    val writer = remember(store) {
        DebouncedSettingsWriter(store, scope) { before ->
            // 滑杆那一档没落盘：内存拉回盘上真值 + 提示（Dart `resetDraft` + `saveFailed`）。
            model = runCatching { store.load() }.getOrNull() ?: before
            // 主题桥可能已经按拖动中的草稿换过肤，这里必须把它拉回真值，
            // 否则用户会看到「提示保存失败，但界面还停在没存下的档位」。
            sliderDragActive = false
            latestOnTransitionSpeedChanged(model.pageTransitionSpeed)
            latestOnModelChanged(model)
            Log.e(LOG_TAG, "debounced settings save did not land")
            toast(SettingsStringsExt2.saveFailed.text)
        }
    }
    // 离开本页：把防抖里欠着的那一档补写掉（Dart `dispose()` 同口径）。
    DisposableEffect(writer) { onDispose { writer.flush() } }

    /** 转场速度 / 震动开关：**当场生效**，不等落盘（Dart 先广播再防抖落盘）。 */
    fun notifyRuntimePrefs(rowId: String, next: TimetableSettingsModel) {
        when (rowId) {
            SettingsActionDispatcher.ROW_TRANSITION_SPEED ->
                onTransitionSpeedChanged(next.pageTransitionSpeed)
            SettingsActionDispatcher.ROW_HAPTICS -> onHapticsChanged(next.enableHaptics)
            else -> Unit
        }
    }

    // 设置模型这条写路径只有一条：算新模型 → 落盘 → **读回校验** → 更新状态。
    //
    // 读回校验（2026-10-29 补口，一轮审核 P1）：`KeyValueStore.putX` 把
    // `SharedPreferences.commit()` 的返回值丢了（`PrefsKeyValueStore.kt:90-92`），
    // 所以「写盘失败」既不抛异常、也不返回 false —— 宿主原来那个
    // `runCatching { store.save(...) }.onFailure { notify }` 永远进不去。改成写完
    // 回读一遍、只比**本次改动过的键**：不一致 = 盘上还是旧值，此时把内存也拉回
    // 盘上的真值并提示（Dart `settings_general.dart:155-163` 的
    // `reportSettingsPersistFailure(resetDraft)` 同一语义：草稿回到存档真值）。
    fun commitModel(next: TimetableSettingsModel): Boolean {
        val before = model
        val persisted = saveVerified(store, before, next)
        model = if (persisted) next else runCatching { store.load() }.getOrNull() ?: before
        // 当场回推给壳（主题桥 / 预览）。失败时回推的是盘上真值，不是这次没存下的草稿。
        onModelChanged(model)
        if (!persisted) {
            Log.e(LOG_TAG, "settings save did not land: page=$pageId")
            toast(SettingsStringsExt2.saveFailed.text)
        }
        return persisted
    }

    // ================================================================ 意图消费端
    //
    // 2026-10-29 补口（一轮审核 P0）：`SHEET` / `DIALOG` / `CLIPBOARD_EXPORT` /
    // `CLIPBOARD_IMPORT` / `RECOLOR_SHEET` 以前全部落到 `onIntent`，而它的默认值是 `{}`、
    // 壳一处都没传 ⇒ 主题管理页四处 + 课卡「重新配色」**点了完全没反应**。
    // 现在默认值改成 `null`，不传就走下面这套内置实现；壳想自己接管时再传 `onIntent`。
    //
    // ⚠️ 顺序有讲究：这些是 `@Composable` 体内的**局部函数**，Kotlin 不允许前向引用，
    // 所以 `deliverIntent`（调用 `handleIntent`）必须排在 `handleIntent` **之后**。
    // 2026-10-29 L1 就因此红过一次（`Unresolved reference 'handleIntent'`）。

    fun clipboardManager(): ClipboardManager? =
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

    /** 「导出主题」：当前设置 → 主题配置 JSON → 剪贴板（Dart `_exportTheme`，`:823-838`）。 */
    fun exportTheme() {
        val json = MiniJson.encode(SettingsActionDispatcher.themeConfigOf(model))
        val manager = clipboardManager()
        if (manager == null) {
            Log.e(LOG_TAG, "clipboard unavailable: export theme")
            toast(SettingsStringsExt2.saveFailed.text)
            return
        }
        manager.setPrimaryClip(ClipData.newPlainText(CLIPBOARD_LABEL_THEME, json))
        toast(SettingsStrings.themeExportSuccess.text)
    }

    /**
     * 「导入主题」：剪贴板 → 结构校验 → 写回 + 换检查点（Dart `_importTheme`，`:845-880`）。
     *
     * 三种失败都归到同一句 `themeImportFailed`（与 Dart 同口径）：剪贴板为空 / 不是 JSON 对象 /
     * v2 缺 `seed` 或 `ccl`。**不**部分应用——宁可一句「格式错误」，也不留半套主题。
     */
    fun importTheme() {
        val raw = clipboardManager()?.primaryClip
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.coerceToText(context)
            ?.toString()
        val parsed = raw?.let { MiniJson.tryParse(it) } as? Map<*, *>
        val config: Map<String, Any?>? = parsed
            ?.entries
            ?.mapNotNull { (key, value) -> (key as? String)?.let { it to value } }
            ?.toMap()
        if (config == null || !SettingsActionDispatcher.themeConfigIsUsable(config)) {
            toast(SettingsStrings.themeImportFailed.text)
            return
        }
        // Dart 导入成功也把检查点换成这份配置
        // （`_applyThemeWithUndo(config, themeName: l10n.themeImport)`）。
        commitModel(
            SettingsActionDispatcher.applyThemeConfig(model, config).copy(
                themeCheckpointName = SettingsStrings.themeImport.text,
                themeCheckpointConfig = config,
            ),
        )
        toast(SettingsStrings.themeImportSuccess.text)
    }

    /** 已存主题的名字（行 id → 列表里的 name）；找不到返回空串。 */
    fun savedThemeName(id: String): String =
        model.savedThemes
            .firstOrNull { it[SettingsActionDispatcher.SAVED_THEME_KEY_ID] == id }
            ?.get(SettingsActionDispatcher.SAVED_THEME_KEY_NAME) as? String ?: ""

    /**
     * 已存主题的预览数据（Dart `ThemeConfig.previewColors` + 档名/主题色）。
     *
     * `themeData` 存的是 `ThemeConfig.toJson` 的**短键**（`lib/models/timetable_settings.dart:142-155`）：
     * `seed` / `mode` / `ccl` / `cdl` / `wbl` / `wal`。色板口径逐字照
     * `ThemeConfig.previewColors`（同文件 `:283-300`）：seed → ccl → cdl → wbl → wal，`take(4)`。
     */
    fun savedThemePreview(id: String): SavedThemePreview {
        val raw = model.savedThemes
            .firstOrNull { it[SettingsActionDispatcher.SAVED_THEME_KEY_ID] == id }
            ?: return SavedThemePreview()
        val themeData = raw[SettingsActionDispatcher.SAVED_THEME_KEY_THEME_DATA] as? Map<*, *>
            ?: return SavedThemePreview()
        fun color(key: String): String? = (themeData[key] as? String)?.takeIf { it.isNotBlank() }
        val colors = listOfNotNull(
            color("seed"),
            color("ccl"),
            color("cdl"),
            color("wbl"),
            color("wal"),
        ).take(4)
        val modeLabel = (themeData["mode"] as? String)?.let { value ->
            // ⚠️ 全限定：`app` 包里另有一个只带 value 的同名枚举（`TimetableSettingsModel.kt:1281`，
            // 磁盘值），带档名文案的是 `pages/settings` 这个（`SettingsPageState.kt:101`）。
            com.mutx163.qingyu.pages.settings.AppThemeMode.entries
                .firstOrNull { it.value == value }
                ?.label
                ?.text
        }
        return SavedThemePreview(
            colors = colors,
            modeLabel = modeLabel,
            // 发布版 `theme_manage_sheets.dart:125-127`：`seedColor ?? previewColors.firstOrNull()`。
            // 只读 `seed` 会漏掉「色板有、seed 没记」的旧主题（那行会整块消失）。
            seedHex = color("seed") ?: colors.firstOrNull(),
        )
    }

    /**
     * 真正落一次「应用已存主题」。干净态与「放弃并应用」确认后都走这里，只有这一条写路径。
     *
     * 抽出本函数的理由：草稿态确认框的「放弃并应用」必须**绕过**门控直接落盘，
     * 若回调再走 `runSavedThemeAction(APPLY)` 会重新命中 `hasThemeModifications` 再弹一次，
     * 形成关不掉的循环。
     *
     * ⚠️ 必须定义在 [runSavedThemeAction] **之前**：本文件这些都是 `@Composable` 体内的
     * 局部函数，Kotlin **不允许前向引用**（与 `deliverIntent` 同一条规矩）。2026-11-10
     * 编译早筛抓到过 `unresolved reference 'applySavedThemeNow'`——L0 不编 composeP1，
     * 只有 L1 能看见，别再把定义挪到调用方下面。
     */
    fun applySavedThemeNow(id: String) {
        val previous = model
        val next = SettingsActionDispatcher.applySavedTheme(model, id)
        if (next == null) {
            Log.w(LOG_TAG, "saved theme not found: $id")
            return
        }
        commitModel(next)
        // Dart `_applyThemeWithUndo` 弹「已切换到 X + 撤销」；撤销在这里用同一个对话框承载。
        notice = SettingsNotice(
            title = SettingsStrings.themeApply.text,
            body = SettingsStrings.themeChanged.filled("themeName", savedThemeName(id)),
            undoLabel = SettingsStrings.themeUndo.text,
            onUndo = { commitModel(previous) },
        )
    }

    /**
     * 已存主题的四种动作（Dart `showSavedThemeActionSheet` + 四个 handler，`:612-700`）。
     *
     * **应用**分两条路（2026-11-10 收口「应用已存主题不走先保存确认」这一笔账）：
     * - 当前主题**没有**未保存改动 ⇒ 直接生效（不弹任何确认，行为与改造前一致）；
     * - 当前主题是**草稿态**（`hasThemeModifications`）⇒ 先弹 [ThemeDialogMode.APPLY_CONFIRM]
     *   让用户选「取消 / 保存当前主题 / 放弃并应用」，避免一次点击静默丢掉草稿。
     *
     * 门控放在这里而不是弹层里：预览弹层与动作表两条入口都汇到本函数，只有一处判据。
     */
    fun runSavedThemeAction(action: ThemeRowAction, id: String) {
        val name = savedThemeName(id)
        when (action) {
            ThemeRowAction.APPLY -> {
                if (SettingsActionDispatcher.hasThemeModifications(model)) {
                    // 草稿态：先确认（此时**不动** model，也不换检查点）。
                    themeDialog = ThemeDialogState(
                        mode = ThemeDialogMode.APPLY_CONFIRM,
                        themeId = id,
                        themeName = name,
                    )
                } else {
                    applySavedThemeNow(id)
                }
            }

            ThemeRowAction.RENAME ->
                themeDialog = ThemeDialogState(ThemeDialogMode.RENAME, id, name)

            ThemeRowAction.DUPLICATE -> {
                val next = SettingsActionDispatcher.duplicateSavedTheme(
                    model = model,
                    sourceId = id,
                    newId = themeEntryId(System.currentTimeMillis()),
                    newName = SettingsStrings.themeDuplicateCopyName.filled("name", name),
                    createdAtIso = LocalDateTime.now().toString(),
                )
                if (next == null) {
                    Log.w(LOG_TAG, "duplicate saved theme failed: $id")
                    return
                }
                commitModel(next)
            }

            ThemeRowAction.DELETE ->
                themeDialog = ThemeDialogState(ThemeDialogMode.DELETE, id, name)
        }
    }

    /** 内置意图消费：五种此前「意图被丢弃」的动作都在这里有落点。 */
    fun handleIntent(dispatch: SettingsDispatch) {
        when (dispatch) {
            is SettingsDispatch.ClipboardExport -> exportTheme()

            is SettingsDispatch.ClipboardImport -> importTheme()

            is SettingsDispatch.ShowDialog ->
                if (dispatch.rowId == SettingsActionDispatcher.ROW_THEME_CURRENT_SAVE ||
                    dispatch.rowId == SettingsThemeManagePage.ROW_SAVE_CURRENT
                ) {
                    themeDialog = ThemeDialogState(ThemeDialogMode.SAVE_CURRENT)
                } else {
                    // 其它弹层不在本宿主范围：留痕 + 一句实话，不假装成功。
                    Log.w(LOG_TAG, "unhandled dialog: rowId=${dispatch.rowId}")
                    toast(SettingsStrings.aboutUnavailable.text)
                }

            is SettingsDispatch.ShowSheet -> {
                val id = SettingsActionDispatcher.savedThemeIdOf(dispatch.rowId)
                when {
                    id == null -> {
                        Log.w(LOG_TAG, "unhandled sheet: rowId=${dispatch.rowId}")
                        toast(SettingsStrings.aboutUnavailable.text)
                    }
                    // 行尾「更多操作」：动作表（发布版 `showSavedThemeActionSheet`）。
                    dispatch.target == SettingsActionDispatcher.SAVED_THEME_ACTIONS_TARGET ->
                        themeDialog = ThemeDialogState(
                            mode = ThemeDialogMode.ACTIONS,
                            themeId = id,
                            themeName = savedThemeName(id),
                        )
                    // 点行：预览弹层（发布版 `showSavedThemePreviewSheet`）。
                    else -> {
                        val preview = savedThemePreview(id)
                        themeDialog = ThemeDialogState(
                            mode = ThemeDialogMode.PREVIEW,
                            themeId = id,
                            themeName = savedThemeName(id),
                            previewColors = preview.colors,
                            previewModeLabel = preview.modeLabel,
                            previewSeedHex = preview.seedHex,
                        )
                    }
                }
            }

            // 课表重新配色：真弹层需要课程数据与仓储，由壳接线后经 [onRecolorRequested] 打开。
            // 没接线时不假装能跑：给一句「不可用」，而不是点了没反应。
            is SettingsDispatch.ShowRecolorSheet -> {
                val open = onRecolorRequested
                if (open != null) {
                    open()
                } else {
                    notice = SettingsNotice(
                        title = SettingsStrings.courseRecolorTileTitle.text,
                        body = SettingsStrings.aboutUnavailable.text,
                    )
                }
            }

            is SettingsDispatch.Ignored -> Log.w(
                LOG_TAG,
                "ignored: rowId=${dispatch.rowId} target=${dispatch.target} reason=${dispatch.reason}",
            )

            // 这些在 onRowAction 里已就地处理（写 / 导航 / 恢复默认确认 / 选色器）。
            is SettingsDispatch.Write,
            is SettingsDispatch.Navigate,
            is SettingsDispatch.ShowColorPicker,
            is SettingsDispatch.ShowMaterialPanel,
            is SettingsDispatch.ConfirmReset,
            -> Unit

            is SettingsDispatch.RunNow -> Log.w(LOG_TAG, "unhandled run-now: rowId=${dispatch.rowId}")
        }
    }

    /**
     * 意图出口：壳传了 [onIntent] 就交给壳，没传就由本宿主消费（[handleIntent]）。
     *
     * 必须定义在 [handleIntent] 之后——本文件里的这些都是 `@Composable` 体内的局部函数，
     * Kotlin 不允许前向引用。
     */
    fun deliverIntent(dispatch: SettingsDispatch) {
        val override = onIntent
        if (override != null) override(dispatch) else handleIntent(dispatch)
    }

    fun commitWrite(target: String?, rowId: String) {
        when (
            val result = SettingsActionDispatcher.dispatch(
                kind = SettingsActionKind.WRITE_SETTING,
                target = target,
                rowId = rowId,
                model = model,
            )
        ) {
            is SettingsDispatch.Write -> {
                notifyRuntimePrefs(rowId, result.model)
                if (rowId in sliderRowIds) {
                    // 拖动中只改内存，250ms 后一次落盘（落盘失败由 writer 回读后纠正）。
                    model = result.model
                    // 全局换肤**不在这里广播**（见 [sliderDragActive]）：拖动中每 tick 换一次
                    // `LocalDensity` 会把滑杆自己的拖动会话打断——用户报的「拉到一半就断」。
                    // 「预览跟手」改由页面自己的草稿给：外观页那句样张按草稿字号就地缩放
                    // （`SettingsInline.textScaleFactor`），一次拖动结束再由 [finishSliderEdit]
                    // 补广播一次全局换肤。
                    sliderDragActive = true
                    writer.schedule(result.model)
                } else {
                    // 先补写防抖里欠着的那一档，避免旧值后落地把新值盖回去。
                    writer.flush()
                    commitModel(result.model)
                }
            }
            else -> {
                // 「没写」也要留痕，再交给消费端（默认 [handleIntent]）。
                if (result is SettingsDispatch.Ignored) {
                    Log.w(
                        LOG_TAG,
                        "ignored setting write: rowId=${result.rowId} target=${result.target} " +
                            "reason=${result.reason}",
                    )
                }
                deliverIntent(result)
            }
        }
    }

    /**
     * 滑杆**一次改动结束**（松手 / 点轨道 / 数值弹窗确认；由 `SettingsPageScreen` 的
     * `onSliderEditFinished` 传进来）：把拖动期间压着的全局换肤补广播一次，并补写
     * 防抖里欠着的那一档。
     *
     * 只在这一轮真的拖动过（[sliderDragActive]）时广播：非滑杆行本来就走
     * `commitModel` 自己的那一次广播，重复广播等于让主题桥白换一次肤。
     */
    fun finishSliderEdit(rowId: String) {
        if (rowId !in sliderRowIds) return
        writer.flush()
        if (!sliderDragActive) return
        sliderDragActive = false
        latestOnModelChanged(model)
    }

    /**
     * 恢复默认：**先确认**，确认后把该作用域写回并落盘（Dart 同口径）。
     *
     * 成功后给一句 `settingsResetDoneMessage`（Dart `settings_reset.dart:294`
     * `showAppLightTip(context, message: l10n.settingsResetDoneMessage)`）——
     * 落盘失败时 [commitModel] 已经给了「保存失败」，这里不再谎报已重置。
     */
    fun applyReset(scope: SettingsResetScope) {
        val next = SettingsActionDispatcher.applyResetScope(model, scope.arg) ?: run {
            Log.w(LOG_TAG, "unknown reset scope: ${scope.arg}")
            return
        }
        writer.flush()
        if (commitModel(next)) {
            toast(SettingsStringsExt4.settingsResetDoneMessage.text)
        }
    }

    /** 「课表自动更新」那五行的写路径：改的是**另一个 prefs 键**，不是设置模型。 */
    fun commitAutoRefresh(target: String?, rowId: String) {
        val autoStore = autoRefreshStore ?: return
        val next = CourseAutoRefreshSettingsLogic.applyEdit(
            rowId = rowId,
            target = target,
            current = schedule ?: CourseAutoRefreshSchedule(),
        )
        if (next == null) {
            Log.w(LOG_TAG, "ignored auto-refresh edit: rowId=$rowId target=$target")
            return
        }
        if (autoStore.saveSchedule(next)) {
            schedule = next
        } else {
            // 落盘失败：屏上继续显示旧值（Dart 也是把草稿拉回存档真值再提示）。
            Log.e(LOG_TAG, "auto-refresh schedule save failed: rowId=$rowId")
        }
    }

    fun onRowAction(action: SettingsAction, target: String?, rowId: String) {
        // 「返回与动效」分组走独立 prefs，优先交给壳层回调处理。
        if (onNavigationBackAction != null && rowId in NAVIGATION_BACK_ROWS) {
            onNavigationBackAction(rowId, target)
            return
        }
        // 自动更新那五行走独立存储，先拦掉，别让它们落到分派器的 Ignored 里。
        if (autoRefreshStore != null && rowId in AUTO_REFRESH_ROWS) {
            when (action) {
                SettingsAction.WRITE_SETTING -> commitAutoRefresh(target, rowId)
                SettingsAction.SHEET -> showDailyTimeSheet = true
                SettingsAction.RUN_NOW -> showRunNowNotice = true
                else -> Log.w(LOG_TAG, "unexpected auto-refresh action: rowId=$rowId action=$action")
            }
            return
        }
        when (val kind = SettingsPageBridge.toKind(action)) {
            SettingsActionKind.WRITE_SETTING -> commitWrite(target, rowId)

            // 原来这些动作全被转给 onIntent（壳没传 ⇒ 默认空实现），于是
            // 「外观编辑器/主题管理」两个入口、课程卡片的材质面板都点了没反应。
            // 导航类意图现在由宿主直接交给壳的路由回调。
            SettingsActionKind.NAVIGATE,
            SettingsActionKind.MATERIAL_PANEL -> target?.let(onNavigate)

            // 恢复默认：弹确认框，确认后写回（Dart `settings_reset.dart` 也是先确认）。
            // 作用域名 → 枚举只走 [SettingsResetScope.fromArg]（单一真源，见其 KDoc）；
            // 反查不到就留痕，不弹一个正文对不上作用域的确认框。
            SettingsActionKind.RESET_SCOPE -> target?.let { arg ->
                val parsed = SettingsResetScope.fromArg(arg)
                if (parsed == null) {
                    Log.w(LOG_TAG, "unknown reset scope: $arg")
                } else {
                    pendingReset = parsed
                }
            }

            // 选色：壳没提供选色器时，宿主自带一个 RGB 弹窗。
            SettingsActionKind.COLOR_PICKER -> {
                val current = SettingsPageBridge.currentColorHex(model, rowId)
                when {
                    current == null -> deliverIntent(
                        SettingsDispatch.Ignored(
                            kind = kind,
                            target = target,
                            rowId = rowId,
                            // 开发者向诊断码，不是屏上文案（CjkLiteralGateTest）。
                            reason = "row_not_a_color_row",
                        ),
                    )
                    onRequestColor != null -> onRequestColor(rowId, current) { hex ->
                        commitWrite(hex, rowId)
                    }
                    else -> pendingColor = ColorEdit(rowId, current)
                }
            }

            // 剪贴板 / 对话框 / 底部弹层 / 立刻更新等：壳接管则给壳，否则走内置消费端。
            else -> deliverIntent(
                SettingsActionDispatcher.dispatch(kind, target, rowId, model),
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SettingsPageScreen(
            spec = spec,
            preview = previewSlot,
            onBack = onBack,
            // 行动作的落点全部在 [onRowAction]（自动更新那五行走独立存储，见其 KDoc）。
            onAction = ::onRowAction,
            // 滑杆松手才补广播全局换肤，见 [finishSliderEdit] / [sliderDragActive]。
            onSliderEditFinished = { rowId -> finishSliderEdit(rowId) },
        )

        // ---- 以下弹窗全部常驻组合：pending 状态只切 `show`，官方退场动画才播得出来
        //（2026-11-02 弹窗审核 P2：条件挂载会让弹层整棵离开组合，关闭时瞬间消失）----

        SettingsConfirmResetDialog(
            pendingScope = pendingReset,
            onDismiss = { pendingReset = null },
            onConfirm = {
                pendingReset?.let { applyReset(it) }
                pendingReset = null
            },
        )

        SettingsColorPickerDialog(
            initialHex = pendingColor?.hex,
            onDismiss = { pendingColor = null },
            onConfirm = { hex ->
                pendingColor?.let { commitWrite(hex, it.rowId) }
                pendingColor = null
            },
        )

        // 「每天更新时刻」：官方 `NumberPicker` 两列滚轮（Dart 是同一个形态，见
        // `lib/widgets/miuix_time_picker_sheet.dart:8-20`：时/分双列滚轮 + 确认）。
        AutoRefreshDailyTimeSheet(
            show = showDailyTimeSheet,
            initialMinute = schedule?.dailyMinuteOfDay
                ?: CourseAutoRefreshModel.DEFAULT_DAILY_MINUTE,
            onDismiss = { showDailyTimeSheet = false },
            onConfirm = { minute ->
                showDailyTimeSheet = false
                val autoStore = autoRefreshStore
                val current = schedule
                if (autoStore != null && current != null) {
                    val next = current.copy(
                        dailyMinuteOfDay = CourseAutoRefreshModel.clampDailyMinute(minute),
                    )
                    if (autoStore.saveSchedule(next)) {
                        schedule = next
                    } else {
                        Log.e(LOG_TAG, "auto-refresh daily time save failed")
                    }
                }
            },
        )

        // 「立即试一次」：见 [AutoRefreshRunNowNotice] 的说明——执行器还没随壳迁移，
        // 这里至少给出**看得懂的反馈**，而不是点了没反应。
        AutoRefreshRunNowNotice(
            show = showRunNowNotice,
            onDismiss = { showRunNowNotice = false },
        )

        // ---- 主题管理页的四类弹层（2026-10-29 补口：此前这四个动作**全无落点**）----
        SettingsThemeDialogHost(
            state = themeDialog,
            onDismiss = { themeDialog = null },
            onSaveCurrent = { name ->
                themeDialog = null
                val next = SettingsActionDispatcher.saveTheme(
                    model = model,
                    name = name,
                    id = themeEntryId(System.currentTimeMillis()),
                    createdAtIso = LocalDateTime.now().toString(),
                )
                if (next == null) {
                    // 名字为空：不写盘、不假装成功（确认按钮本来就是禁用的，这里再兜一层）。
                    Log.w(LOG_TAG, "save theme rejected: blank name")
                } else {
                    commitModel(next)
                }
            },
            onRename = { id, name ->
                themeDialog = null
                val next = SettingsActionDispatcher.renameSavedTheme(model, id, name)
                if (next == null) {
                    Log.w(LOG_TAG, "rename theme failed: id=$id")
                    toast(SettingsStringsExt2.saveFailed.text)
                } else {
                    commitModel(next)
                }
            },
            onDelete = { id ->
                themeDialog = null
                val deletedName = savedThemeName(id)
                val next = SettingsActionDispatcher.deleteSavedTheme(model, id)
                if (next == null) {
                    Log.w(LOG_TAG, "delete theme failed: id=$id")
                    toast(SettingsStringsExt2.saveFailed.text)
                } else {
                    // 删掉的正是「当前主题」那一份 ⇒ 检查点一起清掉，否则「当前主题」卡片
                    // 会指着一份已经不存在的存档（Dart 侧 `deleteTheme` 后也不会再选中它）。
                    val cleared = if (deletedName.isNotEmpty() &&
                        next.themeCheckpointName == deletedName
                    ) {
                        next.copy(themeCheckpointName = null, themeCheckpointConfig = null)
                    } else {
                        next
                    }
                    commitModel(cleared)
                }
            },
            onAction = { action, id -> themeDialog = null; runSavedThemeAction(action, id) },
            // 草稿态确认后的「放弃并应用」：直接落盘，不再走一次草稿门控（否则会循环弹框）。
            onApplyConfirmed = { id -> themeDialog = null; applySavedThemeNow(id) },
            // 「保存当前主题」：换成保存框，保存完**不**应用（发布版 `onSaveRequested` 同义）。
            onSaveBeforeApply = { themeDialog = ThemeDialogState(ThemeDialogMode.SAVE_CURRENT) },
        )

        SettingsNoticeDialog(
            notice = notice,
            onDismiss = { notice = null },
        )
    }
}

private val NAVIGATION_BACK_ROWS = setOf(
    SettingsGeneralPage.ROW_BACK_PREDICTIVE,
    SettingsGeneralPage.ROW_BACK_SWIPE,
    SettingsGeneralPage.ROW_BACK_ANIMATION,
    SettingsGeneralPage.ROW_BACK_EXIT_DIRECTION,
)

/** 通用页「课表自动更新」那五行的 rowId（与 `SettingsGeneralPage.autoRefreshRows` 一致）。 */private val AUTO_REFRESH_ROWS = setOf(
    CourseAutoRefreshSettingsLogic.ROW_SWITCH,
    CourseAutoRefreshSettingsLogic.ROW_MODE,
    CourseAutoRefreshSettingsLogic.ROW_INTERVAL,
    CourseAutoRefreshSettingsLogic.ROW_DAILY_TIME,
    CourseAutoRefreshSettingsLogic.ROW_TRY_NOW,
)

/** 日志标签：只进 logcat，不上屏（不上屏就不归 i18n 管）。 */
private const val LOG_TAG = "SettingsHost"

/**
 * 拖动类设置行的**防抖落盘**（Dart `settings_general.dart:109-126` 的 Kotlin 版）。
 *
 * 拖动中只更新内存，最后一次改动之后 [DEBOUNCE_MILLIS] 毫秒才 `save` 一次；
 * 离开页面时由宿主的 `DisposableEffect` 调 [flush] 补写，所以**不会丢最后一档**。
 *
 * 为什么非要做：`PrefsKeyValueStore.putString` 是 `commit()`（同步落盘），
 * 而滑杆的 `onValueChange` 每个像素都会回调一次 —— 不做防抖就是主线程上每帧
 * 一次「读-合并-序列化-写盘」。
 */
/**
 * 落盘 + **读回校验**：返回「这次改动真的进盘了」。
 *
 * 单一实现，宿主与本文件里另外三个（导航 / 两个编辑器）写路径共用——写盘失败时
 * 一律**不改内存模型**（界面停在旧值），不制造「看起来改了」的假象。
 */
private fun saveVerified(
    store: TimetableSettingsModelStore,
    before: TimetableSettingsModel,
    next: TimetableSettingsModel,
): Boolean {
    store.save(next)
    val disk = runCatching { store.load() }.getOrNull() ?: return false
    return SettingsActionDispatcher.persistLanded(before, next, disk)
}

private class DebouncedSettingsWriter(
    private val store: TimetableSettingsModelStore,
    private val scope: CoroutineScope,
    /**
     * 防抖那一档**写失败**时的回调（2026-10-29 补口）：
     * 宿主据此把内存模型拉回盘上真值并提示，与 Dart 的 `resetDraft` 同语义。
     */
    private val onWriteFailed: (TimetableSettingsModel) -> Unit,
) {

    private var pending: TimetableSettingsModel? = null
    private var job: Job? = null

    /** 上一次成功落盘的模型；读回校验的「改动前」基准（null = 还没写过，flush 时现读盘）。 */
    private var lastLanded: TimetableSettingsModel? = null

    fun schedule(next: TimetableSettingsModel) {
        pending = next
        job?.cancel()
        job = scope.launch {
            delay(DEBOUNCE_MILLIS)
            flush()
        }
    }

    fun flush() {
        job?.cancel()
        job = null
        val next = pending ?: return
        pending = null
        val before = lastLanded ?: store.load()
        if (saveVerified(store, before, next)) {
            lastLanded = next
        } else {
            onWriteFailed(before)
        }
    }

    companion object {
        /** Dart 侧同一个数（`settings_general.dart:116` 的 `Duration(milliseconds: 250)`）。 */
        const val DEBOUNCE_MILLIS: Long = 250L
    }
}

/**
 * 「每天更新时刻」弹层：时 / 分两列官方 `NumberPicker` + 取消 / 确认。
 *
 * 形态逐条照 Dart `showMiuixTimePickerSheet`（`lib/widgets/miuix_time_picker_sheet.dart`）：
 * 底部 sheet、24 小时制、时 0..23 与分 0..59 各一个滚轮、两列都补零。
 */
@Composable
private fun AutoRefreshDailyTimeSheet(
    show: Boolean,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    val initial = CourseAutoRefreshModel.clampDailyMinute(initialMinute)
    // ⚠️ 键里必须带 `show`：发布版每次打开都新建滚轮（`_MiuixTimePickerSheetBody` 的
    // `initState` 取 `initialTime`）。只按 `initial` 记时，用户把 08:00 拨到 09:30 后点取消、
    // 再打开，`initial` 仍是 08:00（同一个键）⇒ 草稿值 09:30 会残留，显示的和存的对不上。
    var hour by remember(show, initial) { mutableIntStateOf(initial / 60) }
    var minute by remember(show, initial) { mutableIntStateOf(initial % 60) }

    QingyuSheet(
        show = show,
        title = SettingsStrings.courseAutoRefreshDailyTimeTitle.text,
        // 内容根是 `Column(padding(horizontal = 16.dp))` ⇒ 框架侧横向归零，单边仍是 16
        //（不然 24 + 16 = 40）。
        contentPadsHorizontally = true,
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NumberPicker(
                    value = hour,
                    onValueChange = { hour = it },
                    range = 0..23,
                    wrapAround = true,
                    label = { "%02d".format(Locale.ROOT, it) },
                    // Dart 同弹层是 title3 + w600（`miuix_time_picker_sheet.dart`）；
                    // 走 shiftWeight 才不会被用户字重/系统粗体设置盖掉。
                    textStyle = MiuixTheme.textStyles.title3.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                    modifier = Modifier.weight(1f),
                )
                NumberPicker(
                    value = minute,
                    onValueChange = { minute = it },
                    range = 0..59,
                    wrapAround = true,
                    label = { "%02d".format(Locale.ROOT, it) },
                    textStyle = MiuixTheme.textStyles.title3.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    modifier = Modifier.weight(1f),
                    text = SettingsStringsExt4.cancelAction.text,
                    onClick = onDismiss,
                )
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = { onConfirm(hour * 60 + minute) },
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(text = SettingsStrings.confirmAction.text)
                }
            }
            // 不加末尾 Spacer：QingyuSheet 在 contentScrolls=false 时已自动补
            // 「手势区 + 16dp」让位，这里再叠 16 会多出一截空白。
        }
    }
}

/**
 * 「立即试一次」的反馈弹窗。
 *
 * ## 为什么这里没有「真的跑一次」
 *
 * Dart 那一侧是 `runCourseAutoRefreshNow` → `runHomePullWarehouseQuickImport`：用一个
 * 隐形 WebView 回放**用户录好的教务快捷导入宏**，再比课表内容指纹判断有没有更新
 * （`lib/screens/import/course_auto_refresh_runner.dart:104-125`）。
 *
 * Compose 壳里这条链路的三个前提件都还没有：
 * 1. 没有后台导入执行器（`WarehouseWebViewHost` 只存在于登录页内部）；
 * 2. 登录页本身是演练壳（`ShellPageIndex` 里喂的是 `example.com` 演示地址）；
 * 3. 没有宏记录的存储格式（Dart 的 `warehouse_macro_record_*` 在 `android/` 下 0 命中）。
 *
 * 所以这里**不假装能跑**：点下去给一句实话（正文取 ARB 已有的 `aboutUnavailable`，
 * 标题就是「立即试一次」）。开关/档位/时刻这些是真的写盘的，执行器一到位就能跑。
 */
@Composable
private fun AutoRefreshRunNowNotice(show: Boolean, onDismiss: () -> Unit) {
    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        insideMargin = DpSize(16.dp, 16.dp),
        show = show,
        title = SettingsStrings.courseAutoRefreshTryNowTitle.text,
        onDismissRequest = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = SettingsStrings.aboutUnavailable.text,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(text = SettingsStrings.confirmAction.text)
                }
            }
        }
    }
}

/** 选色弹窗的一次编辑目标：行 id + 当前色。 */
private data class ColorEdit(val rowId: String, val hex: String)

/**
 * 恢复默认确认弹窗（**全仓唯一一份**，[SettingsHost] / [HomeNavigationHost] /
 * `HomeWidgetHost` 共用）。
 *
 * 正文与按钮文案逐条照 Dart `settings_reset.dart:249-258` 的
 * `showHyperosConfirmDialog(...)`：
 * - 标题 `settingsResetDefaultsConfirmTitle`；
 * - 正文取 [SettingsResetScope.confirmBody]（五个作用域各一句，**不落回外观口径**）；
 * - 取消 `cancelAction`、确认 `settingsResetDefaultsTitle`（「恢复默认设置」，
 *   不是主题那条「重置」）；
 * - `destructive: true` ⇒ 确认按钮用危险色。
 *
 * 容器是官方 `OverlayDialog`（2026-11-02 从自绘 `Box + 黑遮罩 + QingyuCard` 换过来）：
 * 遮罩层级、进出动画、返回键关闭、大屏/IME 行为都由它提供，本函数只管正文与按钮。
 *
 * 作用域名 → 枚举的反查在调用方完成（[SettingsResetScope.fromArg]），本函数只收
 * 已识别的枚举，因此不可能对未知作用域画出「外观」正文。
 */
@Composable
internal fun SettingsConfirmResetDialog(
    pendingScope: SettingsResetScope?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    // 弹窗常驻组合（2026-11-02 弹窗审核 P2）：调用方关闭只把 pendingScope 置空，
    // `show` 驱动官方退场动画；退场期间 pendingScope 已是 null，
    // 用 remember 保留的最后一份非空作用域继续渲染正文。
    var shown by remember { mutableStateOf(pendingScope) }
    if (pendingScope != null) shown = pendingScope
    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        show = pendingScope != null,
        title = SettingsStringsExt4.settingsResetDefaultsConfirmTitle.text,
        onDismissRequest = onDismiss,
        insideMargin = DpSize(16.dp, 16.dp),
    ) {
        val scope = shown
        if (scope != null) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = scope.confirmBody.text,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                // 发布版确认框的两颗动作是**等宽并排 + 12dp**（`hyperos_dialog.dart:127-177`
                // 的 `_HyperosDialogActions`：2 个动作走 Row + Expanded），不是行尾两颗小按钮。
                // 恢复默认属破坏性确认，弱化的小按钮与「劝退」语义正好相反（2026-11-10 逐项核对 D25）。
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = onDismiss,
                    ) {
                        Text(
                            text = SettingsStringsExt4.cancelAction.text,
                            style = MiuixTheme.textStyles.button,
                        )
                    }
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = onConfirm,
                        // 恢复默认会覆盖用户设置，属破坏性操作：红底 + onError 字，
                        // 不再用「灰底 + 红字」这第三种形态。
                        colors = ButtonDefaults.buttonColors(
                            color = MiuixTheme.colorScheme.error,
                            contentColor = MiuixTheme.colorScheme.onError,
                        ),
                    ) {
                        Text(
                            text = SettingsStringsExt4.settingsResetDefaultsTitle.text,
                            style = MiuixTheme.textStyles.button,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 选色弹窗：官方 [ColorPicker] + 取消 / 确认（Dart `timetable_text_color_settings.dart:343-395`
 * 的 `_showColorPicker` 同构：`showHyperosDialog(title, body: MiuixColorPicker, actions: …)`）。
 *
 * **落盘节奏**：拖动中只改弹窗本地的色值，**确认才回调一次 [onConfirm]**（Dart 的
 * `pickerColor` 局部变量 + 确认按钮取值同口径）；取消不产生任何写入。此前这里是一套
 * 手拼的「RGB 三滑杆 + 色块预览 + 十六进制读数」，2026-11-03 换官方 `basic.ColorPicker`
 * ——模型层（`MiuixRowComponent.COLOR_SWATCH`）本来就登记着「选色弹窗用官方 ColorPicker」，
 * 官方件在（miuix-ui 0.9.4 的 `basic/ColorPicker.kt`），没理由自己画。
 *
 * 标题取 ARB 既有键 `textColorSelectColor`（Dart 弹窗标题同一条）。
 *
 * 常驻组合同 [SettingsConfirmResetDialog]：调用方关闭只清掉 pending 的编辑目标，
 * `show` 驱动官方退场动画；退场期间用保留的最后一份初值继续渲染。
 */
@Composable
private fun SettingsColorPickerDialog(
    initialHex: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var shownHex by remember { mutableStateOf(initialHex ?: "") }
    if (initialHex != null) shownHex = initialHex
    // 拖动中的本地色：按当前行的真值起手。
    var pickerColor by remember(shownHex) {
        mutableStateOf(Color(SettingsRowRenderTable.tryParseArgb(shownHex) ?: 0xFF000000.toInt()))
    }
    // 关闭这一拍把草稿清回真值：`remember(shownHex)` 只在**色值**变化时重建，
    // 同一行「拨个颜色 → 取消 → 再打开」拿到的是同一把键 ⇒ 上次被取消的颜色会残留
    //（发布版每次调用都是新局部变量）。重开时已经干净，不会闪一帧旧色。
    LaunchedEffect(initialHex) {
        if (initialHex == null) {
            pickerColor = Color(SettingsRowRenderTable.tryParseArgb(shownHex) ?: 0xFF000000.toInt())
        }
    }

    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        show = initialHex != null,
        title = SettingsStrings.textColorSelectColor.text,
        onDismissRequest = onDismiss,
        insideMargin = DpSize(16.dp, 16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ColorPicker(
                color = pickerColor,
                onColorChanged = { pickerColor = it },
            )
            // 与发布版同口径（`lib/widgets/timetable_text_color_settings.dart` 的 `_showColorPicker`）：
            // 取消 + 确认两颗等宽并排（`hyperos_dialog.dart` 对 2 个动作走 Row + Expanded + 12dp），
            // 确认是 `confirmAction`（不是外观编辑器的「完成」）。
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = onDismiss,
                ) {
                    Text(
                        text = SettingsStringsExt4.cancelAction.text,
                        style = MiuixTheme.textStyles.button,
                    )
                }
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = { onConfirm(pickerColor.toHexRgb()) },
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(
                        text = SettingsStrings.confirmAction.text,
                        style = MiuixTheme.textStyles.button,
                    )
                }
            }
        }
    }
}

/** Compose 色 → 模型存的 `#RRGGBB`（不透明；选色行只承载六位十六进制）。 */
private fun Color.toHexRgb(): String {
    val argb = toArgb()
    return "#%02X%02X%02X".format(
        Locale.ROOT,
        (argb shr 16) and 0xFF,
        (argb shr 8) and 0xFF,
        argb and 0xFF,
    )
}

// =====================================================================================
// S2 接线：首页与导航 + 两个编辑器（真数据 / 真落盘）
// =====================================================================================

/**
 * 「首页与导航」设置页的**真宿主**（S2 接线，替代壳里 no-op 的 `SettingsScreen`）。
 *
 * 与 [SettingsHost] 同一套「读模型 → 建 spec → 动作回分派 → 合并落盘」循环，差异三点：
 * 1. spec 由 [SettingsHomeNavigationPage.spec] 出（不是 [SettingsPageBridge.specFor] 的那 4 页）；
 * 2. `NAVIGATE` 交给壳的 [onNavigate]（路由串 → 页面 id 由壳映射后推页）；
 * 3. `RESET_SCOPE` 只登记作用域、弹 [SettingsConfirmResetDialog]，**确认后**才调
 *    [SettingsActionDispatcher.applyResetScope]（Dart `settings_reset.dart:249-258`；
 *    2026-11-01 修：此前这里收到重置意图直接落盘，破坏性动作没有确认框）。
 *
 * Dart 原文 `settings_home_navigation.dart:168-172` 的「三子页返回后重读草稿」，由「每次进入
 * 本页都重新 `store.load()` 建宿主」自然满足：壳按 pageId 重组，从子页返回即重建、重新读盘。
 */
@Composable
fun HomeNavigationHost(
    store: TimetableSettingsModelStore,
    onBack: () -> Unit,
    onNavigate: (route: String) -> Unit = {},
) {
    val appSnackbar = LocalAppSnackbar.current

    var model by remember(store) { mutableStateOf(store.load()) }
    /** 等待二次确认的重置作用域；null = 没有弹窗（Dart `settings_reset.dart:249-258`）。 */
    var pendingReset by remember { mutableStateOf<SettingsResetScope?>(null) }
    val context = LocalContext.current

    fun toast(message: String) {
        appSnackbar.show(message)
    }

    fun apply(newModel: TimetableSettingsModel): Boolean {
        // 与 SettingsHost 同一条写路径：写完读回校验，没落盘就不改内存（界面停在旧值）。
        val landed = saveVerified(store, model, newModel)
        if (landed) {
            model = newModel
        } else {
            Log.e(LOG_TAG, "home navigation save did not land")
            // 首页导航保存失败以前也只写日志：用户点完看不出没生效，重进页面又回到旧值。
            // model 保持不动（没落盘就不改内存），这里补一句和设置页其它行同键的提示。
            toast(SettingsStringsExt2.saveFailed.text)
        }
        return landed
    }
    val state = SettingsPageBridge.toHomeNavigationState(model)

    // ── 首页标题预览：真组件需要的两样输入 ──
    // ① 壁纸 / 材质 / 墨色：与首页、外观编辑页预览**同一份**推导（唯一入口），
    //    所以「壁纸样例与其他预览一致」不是靠约定的，是同一个函数算出来的。
    val homeChrome = rememberHomeBackdropChrome(model)
    // ② brand 档副行是**当前课表名**（真首页 `TimetableTopBar` 的同一个入参）。
    //    档案 JSON 含全部课程，解析放 IO、只在进页读一次；读不到留 null ⇒ 真页同一状态
    //    显示「点击切换课表」，这里不编一个假课表名。
    var previewProfileName by remember(context) { mutableStateOf<String?>(null) }
    LaunchedEffect(context) {
        previewProfileName = withContext(Dispatchers.IO) {
            runCatching {
                val timetableStore = TimetableStore(PrefsKeyValueStore(context))
                TimetableHostLogic.resolveProfileName(
                    profiles = timetableStore.loadProfiles().profiles,
                    activeProfileId = timetableStore.loadActiveProfileId(),
                )
            }.getOrNull()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SettingsPageScreen(
            spec = SettingsHomeNavigationPage.spec(state),
            onBack = onBack,
            // 「首页标题」那张预览卡改由宿主喂真组件（2026-11-10 用户报预览失真）：
            // 真壁纸样例 + 真玻璃带 + 真 `TimetableTopBar`，模型只占位不带样张文字。
            inlineSlots = mapOf(
                SettingsHomeNavigationPage.HOME_TITLE_PREVIEW_ID to {
                    HomeTitlePreviewCard(
                        chrome = homeChrome,
                        brand = model.homeTitleStyle == HomeTitleStyle.BRAND,
                        profileName = previewProfileName,
                    )
                },
            ),
            onAction = { action, target, rowId ->
                when (val kind = SettingsPageBridge.toKind(action)) {
                    SettingsActionKind.WRITE_SETTING -> {
                        val result = SettingsActionDispatcher.dispatch(
                            SettingsActionKind.WRITE_SETTING,
                            target,
                            rowId,
                            model,
                        )
                        if (result is SettingsDispatch.Write) apply(result.model)
                    }

                    SettingsActionKind.NAVIGATE -> target?.let(onNavigate)

                    // 破坏性动作先确认：这里只登记作用域，落盘在弹窗的 onConfirm 里。
                    SettingsActionKind.RESET_SCOPE -> target?.let { arg ->
                        val parsed = SettingsResetScope.fromArg(arg)
                        if (parsed == null) {
                            Log.w(LOG_TAG, "unknown reset scope: $arg")
                        } else {
                            pendingReset = parsed
                        }
                    }

                    // 「没写 / 没导航」也要留痕：静默分支排查时什么都看不到（与 SettingsHost 同口径）。
                    else -> Log.w(LOG_TAG, "unhandled home-navigation action: $kind rowId=$rowId")
                }
            },
        )

        // 常驻组合：pendingReset 只切 show，退场动画才播得出来（同 SettingsHost 主宿主）。
        SettingsConfirmResetDialog(
            pendingScope = pendingReset,
            onDismiss = { pendingReset = null },
            onConfirm = {
                val scope = pendingReset
                pendingReset = null
                scope?.let {
                    SettingsActionDispatcher.applyResetScope(model, it.arg)?.let { next ->
                        if (apply(next)) {
                            toast(SettingsStringsExt4.settingsResetDoneMessage.text)
                        }
                    }
                }
            },
        )
    }
}

/**
 * 「课表页面设置」真宿主（S2 接线第二批；2026-11-01 背景 / 字色 / 恢复默认接通）。
 *
 * 与 [SettingsHost] 同一套「读模型 → 建 spec → 动作回分派 → 合并落盘」循环；差异是
 * spec 由 [SettingsTimetablePageSettingsPage.spec] 出，状态是页面私有的
 * `TimetablePageSettingsState`（不是共享的 `SettingsPageState`）。
 *
 * ## 四类动作各自的落点
 *
 * - `WRITE_SETTING`：分派器写模型 → 读回校验 → 重组。开关取反、滑杆收口、
 *   背景色合法化都在分派器里，本宿主不再写第二份。
 * - `COLOR_PICKER`：三行页面字色。初值取 [SettingsPageBridge.currentColorHex]，
 *   确认后仍走同一条 `WRITE_SETTING`（`ROW_TP_TEXT_*`），不另建写路径。
 * - `RESET_SCOPE`：先弹确认框，确认后 [SettingsActionDispatcher.applyResetScope]。
 *   作用域字段清单在分派器里（`SCOPE_TIMETABLE_PAGE`），本宿主不复制。
 * - `SHEET`：壁纸选图 / 最近使用。两行合并到同一个壁纸面板入口 `b.backdropFlow`
 *   （R13：PICKER 页本身就含选图与「最近使用」，不再单列 `b.recentWallpaper`），
 *   本宿主按 rowId 认领这两行并 `onNavigate(route)` 推页；路由已在壳里接好。
 *
 * ## 背景色板的 rowId 翻译（重要）
 *
 * 渲染层的 `ColorChipGroup` 历史原因固定回传 `ROW_CARD_COLOR_CHIPS`（课卡统一色）。
 * 本页唯一色板是「课表背景色」，所以这里把该 rowId 翻成
 * [SettingsActionDispatcher.ROW_TP_BG_CHIPS]——**不是**写成课卡统一色。翻错一个字段
 * 就是「点了色块，课卡全变色、背景没动」，这类写错比不写更糟。
 */
@Composable
fun TimetablePageSettingsHost(
    store: TimetableSettingsModelStore,
    onBack: () -> Unit,
    onNavigate: (route: String) -> Unit = {},
    /** 顶部预览槽（4:6 分栏）；null = 不画预览。入参是**本宿主当前草稿**（与 `SettingsHost` 同一口径）。 */
    preview: (@Composable (TimetableSettingsModel) -> Unit)? = null,
) {
    val appSnackbar = LocalAppSnackbar.current

    var model by remember(store) { mutableStateOf(store.load()) }
    var pendingReset by remember { mutableStateOf<SettingsResetScope?>(null) }
    var pendingColor by remember { mutableStateOf<ColorEdit?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun toast(message: String) {
        if (message.isNotBlank()) {
            appSnackbar.show(message)
        }
    }

    // spec 提出来一份：滑杆行集合要从它推（`remember(spec)`），Box 里渲染也复用这一份。
    // 截屏检测开关的行可见性跟着设备能力走：Android 14+（官方 ScreenCaptureCallback）
    // 才出现这一行，不支持的平台整行不出现（Dart `_screenshotShareSupported` 同口径）。
    // 此前走桥的默认 false 恒隐藏；能力判据唯一真源在 ScreenCaptureWatcher.isSupported。
    val spec = SettingsTimetablePageSettingsPage.spec(
        SettingsPageBridge.toTimetablePageState(
            model,
            screenshotShareSupported = ScreenCaptureWatcher.isSupported,
        ),
    )

    // 预览槽入参收成一条：永远是**当前草稿**（与 `SettingsHost` 同一份接线），
    // 不读第二次盘 —— 旧实现是壳在预览槽里自己 `store.load()`，所以改开关要重进才变。
    val previewSlot: (@Composable () -> Unit)? = preview?.let { slot ->
        { slot(settingsPreviewDraft(model)) }
    }

    /**
     * 拖动类（滑杆）行：拖动中只改内存，**250ms 静默后落一次盘**。
     *
     * 与 [SettingsHost] 主宿主、Dart `settings_timetable_page.dart` 同一策略。本页有四根
     * 滑杆（行高 / 课卡间距 / 回到本周按钮不透明度 / 壁纸模糊），此前这里没有防抖：
     * 每个拖动 tick 都会同步 `store.save()`（`commit()` 落盘）＋读回校验一次。
     */
    val sliderRowIds = remember(spec) {
        debouncedSliderRowIds(spec.nodes)
    }
    val writer = remember(store) {
        DebouncedSettingsWriter(store, scope) {
            // 滑杆那一档没落盘：内存拉回盘上真值并提示（与主宿主 `resetDraft` 同语义）。
            model = runCatching { store.load() }.getOrNull() ?: model
            Log.e(LOG_TAG, "timetable-page debounced settings save did not land")
            toast(SettingsStringsExt2.saveFailed.text)
        }
    }
    // 离开本页：把防抖里欠着的那一档补写掉（主宿主 `DisposableEffect` 同口径）。
    DisposableEffect(writer) { onDispose { writer.flush() } }

    /** 算好的新模型 → 落盘 → **读回校验** → 更新状态；失败时回到盘上真值并提示。 */
    fun commitModel(next: TimetableSettingsModel): Boolean {
        val before = model
        val persisted = saveVerified(store, before, next)
        model = if (persisted) next else runCatching { store.load() }.getOrNull() ?: before
        if (!persisted) {
            Log.e(LOG_TAG, "timetable page settings save did not land")
            toast(SettingsStringsExt2.saveFailed.text)
        }
        return persisted
    }

    fun commitWrite(target: String?, rowId: String) {
        val actual = if (rowId == SettingsActionDispatcher.ROW_CARD_COLOR_CHIPS) {
            SettingsActionDispatcher.ROW_TP_BG_CHIPS
        } else {
            rowId
        }
        when (
            val result = SettingsActionDispatcher.dispatch(
                kind = SettingsActionKind.WRITE_SETTING,
                target = target,
                rowId = actual,
                model = model,
            )
        ) {
            is SettingsDispatch.Write -> {
                if (actual in sliderRowIds) {
                    // 拖动中只改内存，250ms 静默后落一次盘；预览跟着 `model` 当场变。
                    model = result.model
                    writer.schedule(result.model)
                } else {
                    // 先补写防抖里欠着的那一档，避免旧值后落地把新值盖回去（主宿主同口径）。
                    writer.flush()
                    commitModel(result.model)
                }
            }
            // 没写也要留痕：宿主不静默吞掉未知 rowId，排查时能按日志定位。
            is SettingsDispatch.Ignored -> Log.w(
                LOG_TAG,
                "ignored timetable-page write: rowId=${result.rowId} " +
                    "target=${result.target} reason=${result.reason}",
            )
            else -> Unit
        }
    }

    fun applyReset(scope: SettingsResetScope) {
        val next = SettingsActionDispatcher.applyResetScope(model, scope.arg)
        if (next == null) {
            // 作用域没实现就明说，不弹一个「确认后什么都没变」的假成功。
            Log.w(LOG_TAG, "reset scope not implemented: ${scope.arg}")
            toast(SettingsStrings.aboutUnavailable.text)
            return
        }
        writer.flush()
        if (commitModel(next)) {
            toast(SettingsStringsExt4.settingsResetDoneMessage.text)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SettingsPageScreen(
            spec = spec,
            preview = previewSlot,
            onBack = onBack,
            onAction = { action, target, rowId ->
                when (val kind = SettingsPageBridge.toKind(action)) {
                    SettingsActionKind.WRITE_SETTING -> commitWrite(target, rowId)

                    SettingsActionKind.NAVIGATE -> target?.let(onNavigate)

                    // 三行页面字色：初值取桥（与页面状态同源），写回仍是分派器那条路。
                    SettingsActionKind.COLOR_PICKER -> {
                        val current = SettingsPageBridge.currentColorHex(model, rowId)
                        if (current == null) {
                            Log.w(LOG_TAG, "timetable-page color row unknown: rowId=$rowId")
                            toast(SettingsStrings.aboutUnavailable.text)
                        } else {
                            pendingColor = ColorEdit(rowId, current)
                        }
                    }

                    // 恢复默认：先确认，确认后由分派器按作用域写回并落盘。
                    SettingsActionKind.RESET_SCOPE -> target?.let { arg ->
                        val parsed = SettingsResetScope.fromArg(arg)
                        if (parsed == null) {
                            Log.w(LOG_TAG, "unknown reset scope: $arg")
                        } else {
                            pendingReset = parsed
                        }
                    }

                    // 壁纸选图 / 最近使用：两行合并到同一个壁纸面板入口 `b.backdropFlow`
                    // （R13：PICKER 页本身就含选图与「最近使用」，不再单列 `b.recentWallpaper`）。
                    // 落点靠 rowId 区分（SHEET 动作的 target 是空的，见
                    // SettingsActionDispatcher.writeSetting）。路由已在壳里接好；这里仍先判一次
                    // 映射：能解析就推页，解析不到**如实提示**（不做「点了没反应」）。
                    SettingsActionKind.SHEET -> {
                        val route = timetablePageSheetRoute(rowId)
                        if (route != null && shellPageIdForRoute(route) != null) {
                            onNavigate(route)
                        } else {
                            Log.w(LOG_TAG, "timetable-page sheet has no route: rowId=$rowId")
                            toast(SettingsStrings.aboutUnavailable.text)
                        }
                    }

                    else -> Log.w(LOG_TAG, "unhandled timetable-page action: $kind rowId=$rowId")
                }
            },
        )

        // 常驻组合：pending 状态只切 show，退场动画才播得出来（同 SettingsHost 主宿主）。
        SettingsConfirmResetDialog(
            pendingScope = pendingReset,
            onDismiss = { pendingReset = null },
            onConfirm = {
                val scope = pendingReset
                pendingReset = null
                scope?.let { applyReset(it) }
            },
        )

        SettingsColorPickerDialog(
            initialHex = pendingColor?.hex,
            onDismiss = { pendingColor = null },
            onConfirm = { hex ->
                val edit = pendingColor
                pendingColor = null
                edit?.let { commitWrite(hex, it.rowId) }
            },
        )
    }
}

/** 编辑器「已启用」初始值：空表回退出厂默认，否则按当前值清洗脏/不可见 id（同 Dart 种子口径）。 */
private fun dockEditorSeed(raw: List<String>): List<String> =
    if (raw.isEmpty()) {
        SettingsGlassDockEditorPage.DEFAULT_ACTIONS
    } else {
        SettingsGlassDockEditorPage.sanitize(raw, debugBuild = false)
    }

private fun menuEditorSeed(raw: List<String>): List<String> =
    SettingsHomeMenuEditorPage.editorSeed(raw)

/** 课表页「背景图片」行与「最近使用」行共同的目标页：壁纸面板第一页（R13 合并）。 */
private const val ROUTE_BACKDROP_FLOW = "b.backdropFlow"

/**
 * 课表页两个 `SHEET` 行 → 已存在的面板宿主页 id。
 *
 * 分派产生的 `SHEET` 不带 target（`SettingsActionDispatcher.writeSetting`），
 * 所以只能按 rowId 认领；未知 rowId 返回 null，调用方照旧提示不可用。
 *
 * ⚠️ 返回的是**页 id**，要经由壳的 `shellPageIdForRoute` 出站。那张表目前缺这两条
 * 自映射（见本批报告的待办），补齐前点这两行不会跳转。
 */
private fun timetablePageSheetRoute(rowId: String): String? = when (rowId) {
    // 两行都进同一个壁纸面板：PICKER 页本身就含「选图行 + 最近使用缩略图条」，没有
    // 独立的「最近使用」页（Dart `settings_home_backdrop_flow.dart:439-472`）。R13 前
    // 这里映射到多余的 `b.recentWallpaper`，两条路由都落 PICKER、语义重复，现合并。
    SettingsActionDispatcher.ROW_TP_BG_IMAGE,
    SettingsActionDispatcher.ROW_TP_BG_RECENT -> ROUTE_BACKDROP_FLOW
    else -> null
}

/**
 * 「自定义底栏按钮」编辑器真宿主：把 [GlassDockEditorScreen] 的增/删/移/恢复回调翻译成
 * `dock.*` 分派 → 写回 `glassDockActions` → 合并落盘。
 */
@Composable
fun GlassDockEditorHost(
    store: TimetableSettingsModelStore,
    onBack: () -> Unit,
) {
    val appSnackbar = LocalAppSnackbar.current

    var model by remember(store) { mutableStateOf(store.load()) }
    // 写盘失败要说话：底栏编辑器的状态类没有错误通道（也不该为了这件事膨胀结构），
    // 宿主持有 Context 就在这里补一句 toast —— 与设置页其它行同一条口径、同一个键。
    val context = LocalContext.current
    fun write(rowId: String, target: String?) {
        // 以界面上那份**清洗后的列表**为基准（与 HomeMenuEditorHost 同一口径）：
        // 旧版本残留的未知 / 当前构建不可见 id 不能继续占槽位。否则界面只画得出 N-1 项，
        // 而分派器按原始表 size 判满格（`SettingsActionDispatcher.ROW_DOCK_ADD`），
        // 点候选被直接拒、没有任何反应——与用户报的「八宫格 8 变 7」同一种病。
        // 空表仍在 dockEditorSeed 里回退出厂排列。
        val base = model.copy(glassDockActions = dockEditorSeed(model.glassDockActions))
        val result = SettingsActionDispatcher.dispatch(
            SettingsActionKind.WRITE_SETTING,
            target,
            rowId,
            base,
        )
        if (result is SettingsDispatch.Write) {
            if (saveVerified(store, model, result.model)) {
                model = result.model
            } else {
                Log.e(LOG_TAG, "glass dock editor save did not land")
                // 以前只有日志：用户点了「加/删/移」看不出没生效。model 保持不动（没落盘就不改界面）。
                appSnackbar.show(SettingsStringsExt2.saveFailed.text)
            }
        }
    }
    GlassDockEditorScreen(
        state = GlassDockEditorState(enabledIds = dockEditorSeed(model.glassDockActions)),
        onBack = onBack,
        onAdd = { id -> write(SettingsActionDispatcher.ROW_DOCK_ADD, id) },
        onRemove = { id -> write(SettingsActionDispatcher.ROW_DOCK_REMOVE, id) },
        onMove = { from, to -> write(SettingsActionDispatcher.ROW_DOCK_MOVE, "$from:$to") },
        onReset = { write(SettingsActionDispatcher.ROW_DOCK_RESET, null) },
    )
}

/**
 * 「自定义菜单按钮」编辑器真宿主：把 [HomeMenuEditorScreen] 的增/删/移/恢复回调翻译成
 * `menu.*` 分派 → 写回 `homeGridMenuActions` → 合并落盘。
 */
@Composable
fun HomeMenuEditorHost(
    store: TimetableSettingsModelStore,
    onBack: () -> Unit,
) {
    val appSnackbar = LocalAppSnackbar.current

    var model by remember(store) { mutableStateOf(store.load()) }
    // 同底栏编辑器：菜单编辑器也没有错误通道，写盘失败在宿主这里给一句 toast。
    val context = LocalContext.current
    fun write(rowId: String, target: String?) {
        // 以界面上那份清洗后的列表为基准：旧版本残留的未知 id 不能继续占槽位，
        // 否则界面 7 项、原始 8 项，添加会被满格判断直接拒绝。
        val base = model.copy(homeGridMenuActions = menuEditorSeed(model.homeGridMenuActions))
        val result = SettingsActionDispatcher.dispatch(
            SettingsActionKind.WRITE_SETTING,
            target,
            rowId,
            base,
        )
        if (result is SettingsDispatch.Write) {
            if (saveVerified(store, model, result.model)) {
                model = result.model
            } else {
                Log.e(LOG_TAG, "home menu editor save did not land")
                appSnackbar.show(SettingsStringsExt2.saveFailed.text)
            }
        }
    }
    HomeMenuEditorScreen(
        state = SettingsHomeMenuEditorState(enabledIds = menuEditorSeed(model.homeGridMenuActions)),
        onBack = onBack,
        onAdd = { id -> write(SettingsActionDispatcher.ROW_MENU_ADD, id) },
        onRemove = { id -> write(SettingsActionDispatcher.ROW_MENU_REMOVE, id) },
        onMove = { from, to -> write(SettingsActionDispatcher.ROW_MENU_MOVE, "$from:$to") },
        onReset = { write(SettingsActionDispatcher.ROW_MENU_RESET, null) },
    )
}

// ============================================================================
// 主题管理页的四类弹层 + 「能力未接」说明框 + 落盘读回校验
// （2026-10-29 补口，一轮审核 P0/P1；此前这四类动作的意图对象全仓 0 消费者）
// ============================================================================

/** 剪贴板里主题 JSON 的标签（Android 10+ 会在系统提示里显示它，属于系统 UI 我们的部分）。 */
private const val CLIPBOARD_LABEL_THEME = "qingyu-theme"

/** 主题条目的 id：Dart `DateTime.now().millisecondsSinceEpoch.toString()`（`timetable_theme_service.dart:73`）。 */
internal fun themeEntryId(epochMillis: Long): String = epochMillis.toString()

/** 主题弹层的四种形态（Dart 那边是四个独立函数）。 */
internal enum class ThemeDialogMode {
    /** 「保存当前主题」：输入名字 → 追加一条已存主题（Dart `_showSaveThemeDialog`）。 */
    SAVE_CURRENT,

    /** 重命名（Dart `_showRenameDialog`）。 */
    RENAME,

    /** 删除确认（Dart `showThemeDeleteConfirmDialog`）。 */
    DELETE,

    /** 已存主题的动作表：应用 / 重命名 / 复制 / 删除（Dart `showSavedThemeActionSheet`）。 */
    ACTIONS,

    /**
     * 已存主题的预览（Dart `showSavedThemePreviewSheet`，`theme_manage_sheets.dart:118-179`）。
     *
     * 发布版点「我的主题」那一行先看预览（色板 + 主题模式 + 主题色），弹层底部才是
     * 「应用」。Compose 之前把行点击直接接到动作表、预览整块没有——用户点行看不到
     * 这套主题长什么样。行尾「更多操作」仍走 [ACTIONS]（见 `SAVED_THEME_ACTIONS_TARGET`）。
     */
    PREVIEW,

    /**
     * 草稿态下「应用已存主题」的确认（2026-11-10 补回）。
     *
     * 发布版本就有这一步：`theme_manage_sheets.dart:60-69` 的 `showThemeUnsavedChangesDialog`
     * 用 `themeUnsavedChangesTitle` / `themeUnsavedChangesMessage` / `themeSaveCurrent` /
     * `themeDiscardAndApply` 拼一个**三动作弹框**（取消 / 保存当前主题 / 放弃并应用），
     * 由 `settings_appearance.dart:636-645` 处调 `confirmApplyThemeWithUnsavedCheck`
     * （`theme_manage_sheets.dart:327-347`）在草稿态拦一下。
     * **不是发布版设计漏接，是 Kotlin 迁移时丢了这一步**；本弹层按发布版语义恢复：
     * 干净态直通，草稿态三动作——「保存当前主题」打开保存框且不应用，「放弃并应用」才落盘。
     */
    APPLY_CONFIRM,
}

/** 已存主题预览弹层要用的数据（[SettingsHost.savedThemePreview] 的返回值）。 */
internal data class SavedThemePreview(
    val colors: List<String> = emptyList(),
    val modeLabel: String? = null,
    val seedHex: String? = null,
)

/** 已存主题动作表里的四项。 */
internal enum class ThemeRowAction { APPLY, RENAME, DUPLICATE, DELETE }

internal data class ThemeDialogState(
    val mode: ThemeDialogMode,
    /** 目标已存主题 id；`SAVE_CURRENT` 时为 null。 */
    val themeId: String? = null,
    /** 已存主题的名字（弹层标题/删除正文要用）。 */
    val themeName: String = "",
    /**
     * 预览弹层要展示的三样（只在 [ThemeDialogMode.PREVIEW] 用）：
     * 色板最多 4 块（Dart `ThemeConfig.previewColors` 的 `take(4)`）、
     * 主题模式档名、主题色 hex（`ThemeConfig` 的 `seed`/`mode` 短键）。
     */
    val previewColors: List<String> = emptyList(),
    val previewModeLabel: String? = null,
    val previewSeedHex: String? = null,
)

/**
 * 一个「说明框」：标题 + 正文 +（可选）撤销按钮。
 *
 * 三种用法：能力未接的诚实说明（重新配色）、应用主题后的「已切换到 X + 撤销」。
 */
internal data class SettingsNotice(
    val title: String,
    val body: String,
    val undoLabel: String? = null,
    val onUndo: (() -> Unit)? = null,
)

/**
 * 主题管理页的弹层宿主：把 [ThemeDialogState] 四种形态渲染成官方弹层。
 *
 * 形态逐条照 Dart（`settings_appearance.dart` + `lib/widgets/theme_manage_sheets.dart`）：
 * 保存/重命名 = 单行输入框 + 取消/确认（名字为空时确认禁用，不给「存了个空名」的机会）；
 * 删除 = 确认框（`themeDeleteConfirmMessage` 带主题名）；
 * 动作表 = 底部四行（应用 / 重命名 / 复制 / 删除）。
 */
@Composable
internal fun SettingsThemeDialogHost(
    state: ThemeDialogState?,
    onDismiss: () -> Unit,
    onSaveCurrent: (name: String) -> Unit,
    onRename: (id: String, name: String) -> Unit,
    onDelete: (id: String) -> Unit,
    onAction: (ThemeRowAction, id: String) -> Unit,
    onApplyConfirmed: (id: String) -> Unit,
    /** 草稿态确认框的第二动作「保存当前主题」：打开保存框、**不**应用（发布版语义）。 */
    onSaveBeforeApply: () -> Unit,
) {
    // 弹窗常驻组合（2026-11-02 弹窗审核 P2）：`show` 由 state 是否为空驱动，
    // 调用方关闭只把 state 置 null，官方退场动画才播得出来；退场期间 state 已是
    // null，用 remember 保留的最后一份非空 state 继续渲染标题与正文。
    var shown by remember { mutableStateOf(state) }
    if (state != null) shown = state
    val current = shown
    when (current?.mode) {
        ThemeDialogMode.SAVE_CURRENT, ThemeDialogMode.RENAME -> {
            val initial = if (current.mode == ThemeDialogMode.RENAME) current.themeName else ""
            // 每次**打开**都按该形态的初值重铺。不能只写 `remember(current)`：同名重命名时
            // 新旧 state 相等（data class），键不变 ⇒ 上一次取消掉的输入会原样留在框里。
            var text by remember { mutableStateOf(initial) }
            val opened = state != null
            LaunchedEffect(opened) { if (opened) text = initial }
            GlassDialog(
                backdrop = LocalQingyuPageBackdrop.current,
                insideMargin = DpSize(16.dp, 16.dp),
                show = state != null,
                title = if (current.mode == ThemeDialogMode.RENAME) {
                    SettingsStrings.themeRename.text
                } else {
                    SettingsStrings.themeSaveCurrent.text
                },
                onDismissRequest = onDismiss,
            ) {
                TextField(
                    value = text,
                    onValueChange = { text = it },
                    label = SettingsStrings.themeNameHint.text,
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextButton(
                        modifier = Modifier.weight(1f),
                        text = SettingsStringsExt4.cancelAction.text,
                        onClick = onDismiss,
                    )
                    Button(
                        modifier = Modifier.weight(1f),
                        // 空名字点不动：Dart 的保存对话框同样不给提交空名。
                        enabled = text.isNotBlank(),
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        onClick = {
                            val id = current.themeId
                            if (current.mode == ThemeDialogMode.RENAME && id != null) {
                                onRename(id, text)
                            } else {
                                onSaveCurrent(text)
                            }
                        },
                    ) {
                        // 发布版这颗是「保存」（`app_dialogs.dart:107` 的 `showAppTextInputDialog`
                        // 默认 `confirmLabel = saveAction`），不是通用「确定」。
                        Text(text = SettingsStringsExt3.saveAction.text)
                    }
                }
            }
        }

        ThemeDialogMode.DELETE -> GlassDialog(
            backdrop = LocalQingyuPageBackdrop.current,
            insideMargin = DpSize(16.dp, 16.dp),
            show = state != null,
            // Dart 同弹层标题是「确认删除」（confirmDeleteTitle），按钮才是「删除」；
            // 原来标题与按钮同用 themeDelete，一个「删除」说了两遍。
            title = SettingsStrings.confirmDeleteTitle.text,
            summary = SettingsStrings.themeDeleteConfirmMessage.filled("name", current.themeName),
            onDismissRequest = onDismiss,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    modifier = Modifier.weight(1f),
                    text = SettingsStringsExt4.cancelAction.text,
                    onClick = onDismiss,
                )
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = { current.themeId?.let(onDelete) },
                    // 删除主题不可撤销：红底 + onError 字（不是默认灰实心）。
                    colors = ButtonDefaults.buttonColors(
                        color = MiuixTheme.colorScheme.error,
                        contentColor = MiuixTheme.colorScheme.onError,
                    ),
                ) {
                    // 发布版这颗是 `deleteAction`（「删除」）；标题已经是「确认删除」，
                    // 按钮再写「删除主题」等于一句话说两遍（D28）。
                    Text(text = SettingsStringsExt3.deleteAction.text)
                }
            }
        }

        // 草稿态下应用另一份主题：先确认「会不会丢掉当前未保存的修改」（2026-11-10）。
        // 干净态根本不会走到这里（宿主在 runSavedThemeAction 里直接落盘）。
        ThemeDialogMode.APPLY_CONFIRM -> GlassDialog(
            backdrop = LocalQingyuPageBackdrop.current,
            insideMargin = DpSize(16.dp, 16.dp),
            show = state != null,
            title = SettingsStrings.themeUnsavedChangesTitle.text,
            summary = SettingsStrings.themeUnsavedChangesMessage.text,
            onDismissRequest = onDismiss,
        ) {
            // 发布版是三动作**竖排**（`app_dialogs.dart` 的 `showAppTripleActionDialog` →
            // `hyperos_dialog.dart` 的 actions 分支：>2 个走 Column，12dp 间距，按钮整宽）：
            // 取消（secondary）→ 保存当前主题（secondary）→ 放弃并应用（primary）。
            // 语义照 `confirmApplyThemeWithUnsavedCheck`（`theme_manage_sheets.dart:327-347`）：
            // 保存那条**不应用**（打开保存框后结束），只有「放弃并应用」才落盘。
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    modifier = Modifier.fillMaxWidth(),
                    text = SettingsStringsExt4.cancelAction.text,
                    onClick = onDismiss,
                )
                TextButton(
                    modifier = Modifier.fillMaxWidth(),
                    text = SettingsStrings.themeSaveCurrent.text,
                    onClick = onSaveBeforeApply,
                )
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { current.themeId?.let(onApplyConfirmed) },
                    // 发布版这个动作是 primary（`app_dialogs.dart:76` `isPrimary: true`），不是危险色。
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(text = SettingsStrings.themeDiscardAndApply.text)
                }
            }
        }

        // 点「我的主题」那一行 → 预览（Dart `showSavedThemePreviewSheet`，
        // `theme_manage_sheets.dart:118-179`）：色板（44dp 方块）+ 主题模式 / 主题色两行 + 「应用」。
        // 行尾「更多操作」走下面的动作表（宿主按 `SAVED_THEME_ACTIONS_TARGET` 分流）。
        ThemeDialogMode.PREVIEW -> QingyuSheet(
            show = state != null,
            // 标题是用户数据（主题名），不来自 ARB。
            title = current.themeName,
            contentPadsHorizontally = true,
            onDismissRequest = onDismiss,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (current.previewColors.isNotEmpty()) {
                    // Dart `ThemePreviewSwatches`：Wrap(spacing: 10) 的 44dp 圆角色块。
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        current.previewColors.forEach { hex -> ThemePreviewSwatch(hex) }
                    }
                }
                val modeLabel = current.previewModeLabel
                if (modeLabel != null) {
                    ThemePreviewInfoRow(
                        label = SettingsStrings.themeModeLabel.text,
                        value = modeLabel,
                    )
                }
                val seedHex = current.previewSeedHex
                if (seedHex != null) {
                    ThemePreviewInfoRow(
                        label = SettingsStrings.themeSeedSectionTitle.text,
                        value = seedHex,
                        dotHex = seedHex,
                    )
                }
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    onClick = { current.themeId?.let { onAction(ThemeRowAction.APPLY, it) } },
                ) {
                    Text(text = SettingsStrings.themeApply.text)
                }
            }
        }

        // 内容根是 `Column(padding(horizontal = 16.dp, …))` ⇒ 框架侧横向归零（单边仍是 16）。
        // 行形态对齐 Dart `showSavedThemeActionSheet`（theme_manage_sheets.dart:86-112）：
        // HyperosChoiceTile 是「图标 + 文案」列表行，不是实心按钮（2026-11-03 弹层审计：
        // 原先四颗整宽灰实心钮，主次读不出来、也没有 Dart 的图标身份）。
        // 与 Dart 的一处刻意不同：动作表里保留「应用」一行（发布版入口在预览弹层里；
        // 这里并进动作表当快捷方式，动作集合是超集，不改变行为）。
        ThemeDialogMode.ACTIONS -> QingyuSheet(
            show = state != null,
            // 标题是用户数据（主题名），不来自 ARB。
            title = current.themeName,
            contentPadsHorizontally = true,
            onDismissRequest = onDismiss,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                ThemeActionRow(SettingsStrings.themeApply.text, icon = MiuixIcons.Symbol.Ok.toImageVector()) {
                    current.themeId?.let { onAction(ThemeRowAction.APPLY, it) }
                }
                ThemeActionRow(SettingsStrings.themeRename.text, icon = MiuixIcons.Symbol.Edit.toImageVector()) {
                    current.themeId?.let { onAction(ThemeRowAction.RENAME, it) }
                }
                ThemeActionRow(SettingsStrings.themeDuplicate.text, icon = MiuixIcons.Symbol.Copy.toImageVector()) {
                    current.themeId?.let { onAction(ThemeRowAction.DUPLICATE, it) }
                }
                ThemeActionRow(SettingsStrings.themeDelete.text, icon = MiuixIcons.Symbol.Delete.toImageVector(), destructive = true) {
                    current.themeId?.let { onAction(ThemeRowAction.DELETE, it) }
                }
                // 不加末尾 Spacer(8)：套件已补「手势区 + 16dp」让位，
                // 这里再叠一层就多出约 16dp 空白（审核报告 settings 域 P3）。
            }
        }

        // 首次组合（还没开过任何主题弹层）：什么都不画。
        null -> Unit
    }
}

/**
 * 动作表的一行：「图标 + 文案」列表行（Dart `HyperosChoiceTile` 形态），
 * 与课表管理页「更多操作」菜单同款（TimetableProfilesPage 的 ActionMenuItem）。
 * 删除行用危险色（Dart `colors.destructive` 同口径）。
 */
@Composable
private fun ThemeActionRow(
    label: String,
    icon: ImageVector,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val textColor = if (destructive) Color(QingyuTheme.error(dark)) else Color(QingyuTheme.primaryText(dark))
    val iconColor = if (destructive) Color(QingyuTheme.error(dark)) else Color(QingyuTheme.actionIcon(dark))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconColor,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = MiuixTheme.textStyles.body1.shiftWeight(QingyuWeightDelta.MEDIUM),
            color = textColor,
        )
    }
}

/**
 * 预览弹层的色块（Dart `ThemePreviewSwatches`，`theme_manage_sheets.dart:205-236`）：
 * 44dp、圆角 10、1px 描边，颜色解析口径同设置行的色块（`SettingsRowRenderTable`）。
 */
@Composable
private fun ThemePreviewSwatch(hex: String) {
    val fallback = MiuixTheme.colorScheme.primary
    val swatch = Color(SettingsRowRenderTable.parseArgbOrFallback(hex, fallback.toArgb()))
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(swatch)
            .border(1.dp, MiuixTheme.colorScheme.outline, RoundedCornerShape(10.dp)),
    )
}

/**
 * 预览弹层的信息行（Dart `_ThemePreviewInfoRow`，`theme_manage_sheets.dart:260-280`）：
 * 左标签用次要色，**取值紧跟其后**（8dp），不是被推到行尾（那是设置行的读法）；
 * [dotHex] 非空时在取值前加一颗 16dp 圆点 + 6dp（主题色行）。取值单行省略。
 */
@Composable
private fun ThemePreviewInfoRow(label: String, value: String, dotHex: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Spacer(modifier = Modifier.width(8.dp))
        if (dotHex != null) {
            val fallback = MiuixTheme.colorScheme.primary
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(Color(SettingsRowRenderTable.parseArgbOrFallback(dotHex, fallback.toArgb())))
                    .border(0.5.dp, MiuixTheme.colorScheme.outline, CircleShape),
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = value,
            style = MiuixTheme.textStyles.body2.shiftWeight(QingyuWeightDelta.SEMIBOLD),
            color = MiuixTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * 「说明框」：标题 + 正文，可选一个撤销按钮。
 *
 * 与 [AutoRefreshRunNowNotice] 同一套（`OverlayDialog` + 正文取 ARB），
 * 区别只在多了 [SettingsNotice.onUndo] 这条撤销通路。
 */
@Composable
private fun SettingsNoticeDialog(notice: SettingsNotice?, onDismiss: () -> Unit) {
    // 弹窗常驻组合（同 [SettingsConfirmResetDialog]）：`show` 由 notice 是否为空驱动，
    // 退场期间用保留的最后一份非空 notice 继续渲染。
    var shown by remember { mutableStateOf(notice) }
    if (notice != null) shown = notice
    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        insideMargin = DpSize(16.dp, 16.dp),
        show = notice != null,
        title = shown?.title,
        onDismissRequest = onDismiss,
    ) {
        val current = shown
        if (current != null) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = current.body,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                val undo = current.onUndo
                val undoLabel = current.undoLabel
                if (undo != null && undoLabel != null) {
                    // 有撤销时：两颗等宽动作 + 12dp（本仓 Dialog 口径），不再「行尾 8dp」小按钮
                    //（2026-11-03 弹层审计；与同文件各确认框的「取消 TextButton + 确认主色实心」同配方）。
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TextButton(
                            text = undoLabel,
                            onClick = {
                                undo()
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = onDismiss,
                            colors = ButtonDefaults.buttonColorsPrimary(),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(text = SettingsStrings.confirmAction.text)
                        }
                    }
                } else {
                    // 无撤销时：单颗主色确认（保持既有右对齐单动作口径，见本文件 :933 先例）。
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Button(
                            onClick = onDismiss,
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) {
                            Text(text = SettingsStrings.confirmAction.text)
                        }
                    }
                }
            }
        }
    }
}