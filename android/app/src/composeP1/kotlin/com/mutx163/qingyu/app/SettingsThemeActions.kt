package com.mutx163.qingyu.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.settings.SettingsStrings
import com.mutx163.qingyu.pages.settings.SettingsStringsExt2
import java.time.LocalDateTime

/** 剪贴板里主题 JSON 的标签（Android 10+ 会在系统提示里显示它，属于系统 UI 我们的部分）。 */
private const val CLIPBOARD_LABEL_THEME = "qingyu-theme"

/** 主题条目的 id：Dart `DateTime.now().millisecondsSinceEpoch.toString()`（`timetable_theme_service.dart:73`）。 */
internal fun themeEntryId(epochMillis: Long): String = epochMillis.toString()

/** 主题管理页的弹层类型。 */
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

/** 已存主题预览弹层要用的数据（[SettingsThemeActions.savedThemePreview] 的返回值）。 */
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

internal class SettingsThemeActions(
    private val currentModel: () -> TimetableSettingsModel,
    private val commitModel: (TimetableSettingsModel) -> Boolean,
    private val showDialog: (ThemeDialogState) -> Unit,
    private val showNotice: (SettingsNotice) -> Unit,
    private val toast: (String) -> Unit,
) {
    private val model get() = currentModel()

    private fun Context.clipboardManager(): ClipboardManager? =
        getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

    /** 「导出主题」：当前设置 → 主题配置 JSON → 剪贴板（Dart `_exportTheme`，`:823-838`）。 */
    fun exportTheme(context: Context) {
        val json = MiniJson.encode(SettingsActionDispatcher.themeConfigOf(model))
        val manager = context.clipboardManager()
        if (manager == null) {
            Log.e(SETTINGS_LOG_TAG, "clipboard unavailable: export theme")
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
    fun importTheme(context: Context) {
        val raw = context.clipboardManager()?.primaryClip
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

    /** 确认放弃草稿后直接应用，避免再次打开确认框。 */
    fun applySavedThemeNow(id: String) {
        val previous = model
        val next = SettingsActionDispatcher.applySavedTheme(model, id)
        if (next == null) {
            Log.w(SETTINGS_LOG_TAG, "saved theme not found: $id")
            return
        }
        commitModel(next)
        // Dart `_applyThemeWithUndo` 弹「已切换到 X + 撤销」；撤销在这里用同一个对话框承载。
        showNotice(
            SettingsNotice(
                title = SettingsStrings.themeApply.text,
                body = SettingsStrings.themeChanged.filled("themeName", savedThemeName(id)),
                undoLabel = SettingsStrings.themeUndo.text,
                onUndo = { commitModel(previous) },
            ),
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
                    showDialog(ThemeDialogState(ThemeDialogMode.APPLY_CONFIRM, id, name))
                } else {
                    applySavedThemeNow(id)
                }
            }

            ThemeRowAction.RENAME ->
                showDialog(ThemeDialogState(ThemeDialogMode.RENAME, id, name))

            ThemeRowAction.DUPLICATE -> {
                val next = SettingsActionDispatcher.duplicateSavedTheme(
                    model = model,
                    sourceId = id,
                    newId = themeEntryId(System.currentTimeMillis()),
                    newName = SettingsStrings.themeDuplicateCopyName.filled("name", name),
                    createdAtIso = LocalDateTime.now().toString(),
                )
                if (next == null) {
                    Log.w(SETTINGS_LOG_TAG, "duplicate saved theme failed: $id")
                    return
                }
                commitModel(next)
            }

            ThemeRowAction.DELETE ->
                showDialog(ThemeDialogState(ThemeDialogMode.DELETE, id, name))
        }
    }

    fun saveCurrent(name: String) {
        val next = SettingsActionDispatcher.saveTheme(
            model = model,
            name = name,
            id = themeEntryId(System.currentTimeMillis()),
            createdAtIso = LocalDateTime.now().toString(),
        )
        if (next == null) {
            Log.w(SETTINGS_LOG_TAG, "save theme rejected: blank name")
            return
        }
        commitModel(next)
    }

    fun rename(id: String, name: String) {
        val next = SettingsActionDispatcher.renameSavedTheme(model, id, name)
        if (next == null) {
            Log.w(SETTINGS_LOG_TAG, "rename theme failed: id=$id")
            toast(SettingsStringsExt2.saveFailed.text)
            return
        }
        commitModel(next)
    }

    fun delete(id: String) {
        val deletedName = savedThemeName(id)
        val next = SettingsActionDispatcher.deleteSavedTheme(model, id)
        if (next == null) {
            Log.w(SETTINGS_LOG_TAG, "delete theme failed: id=$id")
            toast(SettingsStringsExt2.saveFailed.text)
            return
        }
        if (deletedName.isNotEmpty() && next.themeCheckpointName == deletedName) {
            commitModel(next.copy(themeCheckpointName = null, themeCheckpointConfig = null))
            return
        }
        commitModel(next)
    }
}
