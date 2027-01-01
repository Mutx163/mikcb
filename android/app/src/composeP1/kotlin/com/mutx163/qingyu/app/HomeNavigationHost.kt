package com.mutx163.qingyu.app

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.pages.settings.GlassDockEditorScreen
import com.mutx163.qingyu.pages.settings.GlassDockEditorState
import com.mutx163.qingyu.pages.settings.HomeMenuEditorScreen
import com.mutx163.qingyu.pages.settings.HomeTitlePreviewCard
import com.mutx163.qingyu.pages.settings.SettingsGlassDockEditorPage
import com.mutx163.qingyu.pages.settings.SettingsHomeMenuEditorPage
import com.mutx163.qingyu.pages.settings.SettingsHomeMenuEditorState
import com.mutx163.qingyu.pages.settings.SettingsHomeNavigationPage
import com.mutx163.qingyu.pages.settings.SettingsPageBridge
import com.mutx163.qingyu.pages.settings.SettingsPageScreen
import com.mutx163.qingyu.pages.settings.SettingsResetScope
import com.mutx163.qingyu.pages.settings.SettingsStringsExt2
import com.mutx163.qingyu.pages.settings.SettingsStringsExt4
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    val editingProfileId = rememberSaveable(store) { mutableStateOf(store.activeProfileId) }.value
    /** 等待二次确认的重置作用域；null = 没有弹窗（Dart `settings_reset.dart:249-258`）。 */
    var pendingReset by remember { mutableStateOf<SettingsResetScope?>(null) }
    val context = LocalContext.current

    fun toast(message: String) {
        appSnackbar.show(message)
    }

    fun apply(newModel: TimetableSettingsModel): Boolean {
        // 与 SettingsHost 同一条写路径：写完读回校验，没落盘就不改内存（界面停在旧值）。
        val landed = saveVerified(store, model, newModel, editingProfileId)
        if (landed) {
            model = newModel
        } else {
            Log.e(SETTINGS_LOG_TAG, "home navigation save did not land")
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
                            Log.w(SETTINGS_LOG_TAG, "unknown reset scope: $arg")
                        } else {
                            pendingReset = parsed
                        }
                    }

                    // 「没写 / 没导航」也要留痕：静默分支排查时什么都看不到（与 SettingsHost 同口径）。
                    else -> Log.w(SETTINGS_LOG_TAG, "unhandled home-navigation action: $kind rowId=$rowId")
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

/** 编辑器「已启用」初始值：空表回退出厂默认，否则按当前值清洗脏/不可见 id（同 Dart 种子口径）。 */
private fun dockEditorSeed(raw: List<String>): List<String> =
    if (raw.isEmpty()) {
        SettingsGlassDockEditorPage.DEFAULT_ACTIONS
    } else {
        SettingsGlassDockEditorPage.sanitize(raw, debugBuild = false)
    }

private fun menuEditorSeed(raw: List<String>): List<String> =
    SettingsHomeMenuEditorPage.editorSeed(raw)

/**
 * 「自定义底栏按钮」编辑器真宿主：把 [GlassDockEditorScreen] 的增/删/移/恢复回调翻译成
 * `dock.*` 分派 → 写回 `glassDockActions` → 合并落盘。
 */
@Composable
fun GlassDockEditorHost(
    store: TimetableSettingsModelStore,
    onBack: () -> Unit,
    timetableSettings: TimetableSettings = TimetableSettings(),
) {
    val appSnackbar = LocalAppSnackbar.current

    var model by remember(store) { mutableStateOf(store.load()) }
    val editingProfileId = rememberSaveable(store) { mutableStateOf(store.activeProfileId) }.value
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
            if (saveVerified(store, model, result.model, editingProfileId)) {
                model = result.model
            } else {
                Log.e(SETTINGS_LOG_TAG, "glass dock editor save did not land")
                // 以前只有日志：用户点了「加/删/移」看不出没生效。model 保持不动（没落盘就不改界面）。
                appSnackbar.show(SettingsStringsExt2.saveFailed.text)
            }
        }
    }
    GlassDockEditorScreen(
        state = GlassDockEditorState(enabledIds = dockEditorSeed(model.glassDockActions)),
        settingsModel = model,
        timetableSettings = timetableSettings,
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
    val editingProfileId = rememberSaveable(store) { mutableStateOf(store.activeProfileId) }.value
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
            if (saveVerified(store, model, result.model, editingProfileId)) {
                model = result.model
            } else {
                Log.e(SETTINGS_LOG_TAG, "home menu editor save did not land")
                appSnackbar.show(SettingsStringsExt2.saveFailed.text)
            }
        }
    }
    HomeMenuEditorScreen(
        state = SettingsHomeMenuEditorState(enabledIds = menuEditorSeed(model.homeGridMenuActions)),
        settingsModel = model,
        onBack = onBack,
        onAdd = { id -> write(SettingsActionDispatcher.ROW_MENU_ADD, id) },
        onRemove = { id -> write(SettingsActionDispatcher.ROW_MENU_REMOVE, id) },
        onMove = { from, to -> write(SettingsActionDispatcher.ROW_MENU_MOVE, "$from:$to") },
        onReset = { write(SettingsActionDispatcher.ROW_MENU_RESET, null) },
    )
}
