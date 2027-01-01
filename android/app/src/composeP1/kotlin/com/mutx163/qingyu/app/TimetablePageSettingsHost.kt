package com.mutx163.qingyu.app

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.pages.settings.SettingsPageBridge
import com.mutx163.qingyu.pages.settings.SettingsPageScreen
import com.mutx163.qingyu.pages.settings.SettingsResetScope
import com.mutx163.qingyu.pages.settings.SettingsStrings
import com.mutx163.qingyu.pages.settings.SettingsStringsExt2
import com.mutx163.qingyu.pages.settings.SettingsStringsExt4
import com.mutx163.qingyu.pages.settings.SettingsTimetablePageSettingsPage
import com.mutx163.qingyu.pages.settings.debouncedSliderRowIds
import com.mutx163.qingyu.pages.settings.settingsPreviewDraft
import com.mutx163.qingyu.pages.shellPageIdForRoute
import com.mutx163.qingyu.platform.ScreenCaptureWatcher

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
    val editingProfileId = rememberSaveable(store) { mutableStateOf(store.activeProfileId) }.value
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
        DebouncedSettingsWriter(store, editingProfileId, scope) {
            // 滑杆那一档没落盘：内存拉回盘上真值并提示（与主宿主 `resetDraft` 同语义）。
            model = runCatching { store.load() }.getOrNull() ?: model
            Log.e(SETTINGS_LOG_TAG, "timetable-page debounced settings save did not land")
            toast(SettingsStringsExt2.saveFailed.text)
        }
    }
    // 离开本页：把防抖里欠着的那一档补写掉（主宿主 `DisposableEffect` 同口径）。
    DisposableEffect(writer) { onDispose { writer.flush() } }

    /** 算好的新模型 → 落盘 → **读回校验** → 更新状态；失败时回到盘上真值并提示。 */
    fun commitModel(next: TimetableSettingsModel): Boolean {
        val before = model
        val persisted = saveVerified(store, before, next, editingProfileId)
        model = if (persisted) next else runCatching { store.load() }.getOrNull() ?: before
        if (!persisted) {
            Log.e(SETTINGS_LOG_TAG, "timetable page settings save did not land")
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
                    writer.schedule(model, result.model)
                    model = result.model
                } else {
                    // 先补写防抖里欠着的那一档，避免旧值后落地把新值盖回去（主宿主同口径）。
                    writer.flush()
                    commitModel(result.model)
                }
            }
            // 没写也要留痕：宿主不静默吞掉未知 rowId，排查时能按日志定位。
            is SettingsDispatch.Ignored -> Log.w(
                SETTINGS_LOG_TAG,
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
            Log.w(SETTINGS_LOG_TAG, "reset scope not implemented: ${scope.arg}")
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
                            Log.w(SETTINGS_LOG_TAG, "timetable-page color row unknown: rowId=$rowId")
                            toast(SettingsStrings.aboutUnavailable.text)
                        } else {
                            pendingColor = ColorEdit(rowId, current)
                        }
                    }

                    // 恢复默认：先确认，确认后由分派器按作用域写回并落盘。
                    SettingsActionKind.RESET_SCOPE -> target?.let { arg ->
                        val parsed = SettingsResetScope.fromArg(arg)
                        if (parsed == null) {
                            Log.w(SETTINGS_LOG_TAG, "unknown reset scope: $arg")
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
                            Log.w(SETTINGS_LOG_TAG, "timetable-page sheet has no route: rowId=$rowId")
                            toast(SettingsStrings.aboutUnavailable.text)
                        }
                    }

                    else -> Log.w(SETTINGS_LOG_TAG, "unhandled timetable-page action: $kind rowId=$rowId")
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
