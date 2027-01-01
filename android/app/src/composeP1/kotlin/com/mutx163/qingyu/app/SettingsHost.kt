package com.mutx163.qingyu.app

import androidx.compose.runtime.saveable.rememberSaveable
import top.yukonga.miuix.kmp.glass.GlassTextField
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState

import android.util.Log
import com.mutx163.qingyu.components.LocalAppSnackbar
import top.yukonga.miuix.kmp.glass.GlassDialog
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.CompositionLocalProvider
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import com.mutx163.qingyu.pages.settings.LocalSettingsMenuAnchor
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
import com.mutx163.qingyu.pages.settings.NavigationBackState
import com.mutx163.qingyu.pages.settings.SettingsAction
import com.mutx163.qingyu.pages.settings.SettingsGeneralPage
import com.mutx163.qingyu.pages.settings.SettingsPageBridge
import com.mutx163.qingyu.pages.settings.SettingsPageScreen
import com.mutx163.qingyu.pages.settings.SettingsResetScope
import com.mutx163.qingyu.pages.settings.SettingsRowRenderTable
import com.mutx163.qingyu.pages.settings.SettingsStrings
import com.mutx163.qingyu.pages.settings.SettingsThemeManagePage
import com.mutx163.qingyu.pages.settings.SettingsStringsExt2
import com.mutx163.qingyu.pages.settings.SettingsStringsExt3
import com.mutx163.qingyu.pages.settings.SettingsStringsExt4
import com.mutx163.qingyu.pages.settings.debouncedSliderRowIds
import com.mutx163.qingyu.pages.settings.settingsPreviewDraft
import androidx.compose.ui.platform.LocalContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.ColorPicker
import top.yukonga.miuix.kmp.basic.NumberPicker
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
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
    courseChecks: com.mutx163.qingyu.pages.import.warehouse.WarehouseChecks? = null,
    onManualCheck: () -> Unit = {},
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
    val editingProfileId = rememberSaveable(store) { mutableStateOf(store.activeProfileId) }.value
    // 防抖写盘器是 `remember` 的长生命周期对象，拿不到后续重组的新回调；
    // 用 `rememberUpdatedState` 让它始终调用**最新**那一个。
    val latestOnModelChanged by rememberUpdatedState(onModelChanged)
    val latestOnTransitionSpeedChanged by rememberUpdatedState(onTransitionSpeedChanged)
    var pendingReset by remember { mutableStateOf<SettingsResetScope?>(null) }
    var pendingColor by remember { mutableStateOf<ColorEdit?>(null) }
    var showDailyTimeSheet by remember { mutableStateOf(false) }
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
    val initialThemeAnchor = rememberGlassPopupAnchor()
    var themeMenuAnchor by remember { mutableStateOf(initialThemeAnchor) }
    var themeMenuContent by remember { mutableStateOf<@Composable () -> Unit>({}) }
    var themeMenuBackdrop by remember { mutableStateOf<Backdrop?>(null) }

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
    val autoState = remember(schedule, autoRefreshStore, courseChecks?.revision) {
        schedule?.let { current ->
            SettingsPageBridge.toAutoRefreshState(
                enabled = current.enabled,
                modeValue = current.mode.serialName,
                intervalHours = current.intervalHours,
                dailyMinuteOfDay = current.dailyMinuteOfDay,
                lastSuccess = courseChecks?.lastSuccess,
                nextRun = courseChecks?.source?.let {
                    CourseAutoRefreshModel.nextRunAt(current, courseChecks.lastSuccess, LocalDateTime.now())
                },
            ).copy(
                boundSource = courseChecks?.source?.schoolId,
                hasDraft = courseChecks?.draft != null,
                canUndo = courseChecks?.repository?.canUndoSchoolCourseUpdate() == true,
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
        DebouncedSettingsWriter(store, editingProfileId, scope) { before ->
            // 滑杆那一档没落盘：内存拉回盘上真值 + 提示（Dart `resetDraft` + `saveFailed`）。
            model = runCatching { store.load() }.getOrNull() ?: before
            // 主题桥可能已经按拖动中的草稿换过肤，这里必须把它拉回真值，
            // 否则用户会看到「提示保存失败，但界面还停在没存下的档位」。
            sliderDragActive = false
            latestOnTransitionSpeedChanged(model.pageTransitionSpeed)
            latestOnModelChanged(model)
            Log.e(SETTINGS_LOG_TAG, "debounced settings save did not land")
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
        val persisted = saveVerified(store, before, next, editingProfileId)
        model = if (persisted) next else runCatching { store.load() }.getOrNull() ?: before
        // 当场回推给壳（主题桥 / 预览）。失败时回推的是盘上真值，不是这次没存下的草稿。
        onModelChanged(model)
        if (!persisted) {
            Log.e(SETTINGS_LOG_TAG, "settings save did not land: page=$pageId")
            toast(SettingsStringsExt2.saveFailed.text)
        }
        return persisted
    }

    val themes = SettingsThemeActions(
        currentModel = { model },
        commitModel = ::commitModel,
        showDialog = { themeDialog = it },
        showNotice = { notice = it },
        toast = ::toast,
    )

    /** 内置意图消费：五种此前「意图被丢弃」的动作都在这里有落点。 */
    fun handleIntent(dispatch: SettingsDispatch) {
        when (dispatch) {
            is SettingsDispatch.ClipboardExport -> themes.exportTheme(context)

            is SettingsDispatch.ClipboardImport -> themes.importTheme(context)

            is SettingsDispatch.ShowDialog ->
                if (dispatch.rowId == SettingsActionDispatcher.ROW_THEME_CURRENT_SAVE ||
                    dispatch.rowId == SettingsThemeManagePage.ROW_SAVE_CURRENT
                ) {
                    themeDialog = ThemeDialogState(ThemeDialogMode.SAVE_CURRENT)
                } else {
                    // 其它弹层不在本宿主范围：留痕 + 一句实话，不假装成功。
                    Log.w(SETTINGS_LOG_TAG, "unhandled dialog: rowId=${dispatch.rowId}")
                    toast(SettingsStrings.aboutUnavailable.text)
                }

            is SettingsDispatch.ShowSheet -> {
                val id = SettingsActionDispatcher.savedThemeIdOf(dispatch.rowId)
                when {
                    id == null -> {
                        Log.w(SETTINGS_LOG_TAG, "unhandled sheet: rowId=${dispatch.rowId}")
                        toast(SettingsStrings.aboutUnavailable.text)
                    }
                    // 行尾「更多操作」：动作表（发布版 `showSavedThemeActionSheet`）。
                    dispatch.target == SettingsActionDispatcher.SAVED_THEME_ACTIONS_TARGET ->
                        themeDialog = ThemeDialogState(
                            mode = ThemeDialogMode.ACTIONS,
                            themeId = id,
                            themeName = themes.savedThemeName(id),
                        )
                    // 点行：预览弹层（发布版 `showSavedThemePreviewSheet`）。
                    else -> {
                        val preview = themes.savedThemePreview(id)
                        themeDialog = ThemeDialogState(
                            mode = ThemeDialogMode.PREVIEW,
                            themeId = id,
                            themeName = themes.savedThemeName(id),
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
                SETTINGS_LOG_TAG,
                "ignored: rowId=${dispatch.rowId} target=${dispatch.target} reason=${dispatch.reason}",
            )

            // 这些在 onRowAction 里已就地处理（写 / 导航 / 恢复默认确认 / 选色器）。
            is SettingsDispatch.Write,
            is SettingsDispatch.Navigate,
            is SettingsDispatch.ShowColorPicker,
            is SettingsDispatch.ShowMaterialPanel,
            is SettingsDispatch.ConfirmReset,
            -> Unit

            is SettingsDispatch.RunNow -> Log.w(SETTINGS_LOG_TAG, "unhandled run-now: rowId=${dispatch.rowId}")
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
                    writer.schedule(model, result.model)
                    model = result.model
                    // 全局换肤**不在这里广播**（见 [sliderDragActive]）：拖动中每 tick 换一次
                    // `LocalDensity` 会把滑杆自己的拖动会话打断——用户报的「拉到一半就断」。
                    // 「预览跟手」改由页面自己的草稿给：外观页那句样张按草稿字号就地缩放
                    // （`SettingsInline.textScaleFactor`），一次拖动结束再由 [finishSliderEdit]
                    // 补广播一次全局换肤。
                    sliderDragActive = true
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
                        SETTINGS_LOG_TAG,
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
            Log.w(SETTINGS_LOG_TAG, "unknown reset scope: ${scope.arg}")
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
            Log.w(SETTINGS_LOG_TAG, "ignored auto-refresh edit: rowId=$rowId target=$target")
            return
        }
        if (autoStore.saveSchedule(next)) {
            schedule = next
            if (!next.enabled) courseChecks?.cancelAutomatic()
        } else {
            // 落盘失败：屏上继续显示旧值（Dart 也是把草稿拉回存档真值再提示）。
            Log.e(SETTINGS_LOG_TAG, "auto-refresh schedule save failed: rowId=$rowId")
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
                SettingsAction.RUN_NOW -> {
                    if (courseChecks?.source == null && rowId == CourseAutoRefreshSettingsLogic.ROW_TRY_NOW) {
                        appSnackbar.show(com.mutx163.qingyu.pages.import.warehouse.WarehouseStrings.schoolManual.text)
                        onManualCheck()
                        return
                    }
                    courseChecks?.action = rowId
                }
                else -> Log.w(SETTINGS_LOG_TAG, "unexpected auto-refresh action: rowId=$rowId action=$action")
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
                    Log.w(SETTINGS_LOG_TAG, "unknown reset scope: $arg")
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
        CompositionLocalProvider(LocalSettingsMenuAnchor provides { anchor, backdrop, content ->
            themeMenuAnchor = anchor
            themeMenuBackdrop = backdrop
            themeMenuContent = content
        }) {
            SettingsPageScreen(
                spec = spec,
                preview = previewSlot,
                onBack = onBack,
                // 行动作的落点全部在 [onRowAction]（自动更新那五行走独立存储，见其 KDoc）。
                onAction = ::onRowAction,
                // 滑杆松手才补广播全局换肤，见 [finishSliderEdit] / [sliderDragActive]。
                onSliderEditFinished = { rowId -> finishSliderEdit(rowId) },
            )
        }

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
                        Log.e(SETTINGS_LOG_TAG, "auto-refresh daily time save failed")
                    }
                }
            },
        )

        // ---- 主题管理页的四类弹层（2026-10-29 补口：此前这四个动作**全无落点**）----
        SettingsThemeDialogHost(
            state = themeDialog,
            anchor = themeMenuAnchor,
            anchorContent = themeMenuContent,
            backdrop = themeMenuBackdrop,
            onDismiss = { themeDialog = null },
            onSaveCurrent = { name ->
                themeDialog = null
                themes.saveCurrent(name)
            },
            onRename = { id, name ->
                themeDialog = null
                themes.rename(id, name)
            },
            onDelete = { id ->
                themeDialog = null
                themes.delete(id)
            },
            onAction = { action, id -> themeDialog = null; themes.runSavedThemeAction(action, id) },
            // 草稿态确认后的「放弃并应用」：直接落盘，不再走一次草稿门控（否则会循环弹框）。
            onApplyConfirmed = { id -> themeDialog = null; themes.applySavedThemeNow(id) },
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
    "general.autoRefresh.review",
    "general.autoRefresh.undo",
    "general.autoRefresh.unbind",
)

/** 日志标签：只进 logcat，不上屏（不上屏就不归 i18n 管）。 */
internal const val SETTINGS_LOG_TAG = "SettingsHost"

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
    // 每次打开读取已保存时间，关闭时保留当前滚轮值。
    var hour by remember { mutableIntStateOf(initial / 60) }
    var minute by remember { mutableIntStateOf(initial % 60) }
    LaunchedEffect(show) {
        if (show) {
            hour = initial / 60
            minute = initial % 60
        }
    }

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

/** 选色弹窗的一次编辑目标：行 id + 当前色。 */
internal data class ColorEdit(val rowId: String, val hex: String)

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
internal fun SettingsColorPickerDialog(
    initialHex: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var shownHex by remember { mutableStateOf(initialHex ?: "") }
    if (initialHex != null) shownHex = initialHex
    // 拖动中的本地色：按当前行的真值起手。
    var pickerColor by remember {
        mutableStateOf(Color(SettingsRowRenderTable.tryParseArgb(shownHex) ?: 0xFF000000.toInt()))
    }
    // 只在打开时回填，取消的颜色保留到退出动画结束。
    LaunchedEffect(initialHex) {
        if (initialHex != null) {
            pickerColor = Color(SettingsRowRenderTable.tryParseArgb(initialHex) ?: 0xFF000000.toInt())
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
    anchor: GlassPopupAnchor,
    anchorContent: @Composable () -> Unit,
    backdrop: Backdrop? = null,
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
    Box(Modifier.fillMaxSize()) {
        GlassTransformPopup(
            show = state?.mode == ThemeDialogMode.ACTIONS,
            anchor = anchor,
            anchorContent = anchorContent,
            backdrop = backdrop,
            onDismissRequest = onDismiss,
        ) {
            val id = shown?.themeId ?: return@GlassTransformPopup
            GlassPopupItem(
                text = SettingsStrings.themeApply.text,
                enabled = state?.mode == ThemeDialogMode.ACTIONS,
                onClick = { onAction(ThemeRowAction.APPLY, id) },
            )
            GlassPopupItem(
                text = SettingsStrings.themeRename.text,
                enabled = state?.mode == ThemeDialogMode.ACTIONS,
                onClick = { onAction(ThemeRowAction.RENAME, id) },
            )
            GlassPopupItem(
                text = SettingsStrings.themeDuplicate.text,
                enabled = state?.mode == ThemeDialogMode.ACTIONS,
                onClick = { onAction(ThemeRowAction.DUPLICATE, id) },
            )
            GlassPopupItem(
                text = SettingsStrings.themeDelete.text,
                contentColor = MiuixTheme.colorScheme.error,
                enabled = state?.mode == ThemeDialogMode.ACTIONS,
                onClick = { onAction(ThemeRowAction.DELETE, id) },
            )
        }
    }
    when (current?.mode) {
        ThemeDialogMode.SAVE_CURRENT, ThemeDialogMode.RENAME -> {
            val initial = if (current.mode == ThemeDialogMode.RENAME) current.themeName else ""
            // 每次**打开**都按该形态的初值重铺。不能只写 `remember(current)`：同名重命名时
            // 新旧 state 相等（data class），键不变 ⇒ 上一次取消掉的输入会原样留在框里。
            val textState = remember { TextFieldState(initial) }
            val opened = state != null
            LaunchedEffect(opened) { if (opened) textState.setTextAndPlaceCursorAtEnd(initial) }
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
                GlassTextField(
                    lineLimits = TextFieldLineLimits.SingleLine,
                    state = textState,
                    label = SettingsStrings.themeNameHint.text,
                    useLabelAsPlaceholder = true,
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
                        enabled = textState.text.toString().isNotBlank(),
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        onClick = {
                            val id = current.themeId
                            if (current.mode == ThemeDialogMode.RENAME && id != null) {
                                onRename(id, textState.text.toString())
                            } else {
                                onSaveCurrent(textState.text.toString())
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

        ThemeDialogMode.ACTIONS -> Unit

        // 首次组合（还没开过任何主题弹层）：什么都不画。
        null -> Unit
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
 * 沿用设置页弹层（`OverlayDialog` + 正文取 ARB），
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
