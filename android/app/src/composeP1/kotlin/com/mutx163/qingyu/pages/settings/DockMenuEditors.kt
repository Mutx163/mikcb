package com.mutx163.qingyu.pages.settings

import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.pages.shell.HomeNavIcons
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuPageCardMargin
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageScaffold
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.components.QingyuSectionGap
import com.mutx163.qingyu.components.QingyuSectionTitle
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 菜单和底栏编辑器：已启用区同时承担真实外观、删除和长按排序。 */

/** 一条候选入口：id + 已解析标题 + 首页图标。 */
private data class EditorCandidate(
    val id: String,
    val label: String,
    val glyph: ImageVector,
)

/** 一个候选分组：分组标题 + 该组下尚未启用的候选。 */
private data class EditorSection(
    val label: String,
    val candidates: List<EditorCandidate>,
)

// ============================================================ 公共入口

/**
 * 玻璃坞底栏按钮编辑器。
 *
 * @param state 当前草稿（`enabledIds` 由宿主清洗后传入，渲染层按原序绘制）
 * @param onAdd 添加一个入口（参数是入口 id）
 * @param onRemove 移除一个入口（参数是入口 id）
 * @param onMove 拖动排序完成时回调（`from`/`to` 为最终下标）
 * @param onReset 恢复默认排列
 */
@Composable
fun GlassDockEditorScreen(
    state: GlassDockEditorState,
    onBack: () -> Unit,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
    onMove: (from: Int, to: Int) -> Unit,
    onReset: () -> Unit,
    settingsModel: TimetableSettingsModel = TimetableSettingsModel(),
    timetableSettings: TimetableSettings = TimetableSettings(),
) {
    val enabled = state.enabledIds

    val sections = buildList {
        // 视图切换伪分组：日/周是动作而非页面，排在目录分类之前；两个都启用时整组消失。
        val viewSwitch = SettingsGlassDockEditorPage.VIEW_SWITCH_ACTIONS
            .filter { it.id !in enabled }
        if (viewSwitch.isNotEmpty()) {
            add(
                EditorSection(
                    label = SettingsStringsExt4.homeDockEditorViewCategory.text,
                    candidates = viewSwitch.map {
                        EditorCandidate(it.id, it.title.text, HomeNavIcons.iconOf(it.id))
                    },
                ),
            )
        }
        // 四个目录分类，声明顺序即屏上分组顺序。
        DockCategory.entries.forEach { category ->
            val candidates = SettingsGlassDockEditorPage.candidates(category, enabled, state.debugBuild)
            add(
                EditorSection(
                    label = category.label.text,
                    candidates = candidates.map {
                        EditorCandidate(it.id, it.title.text, HomeNavIcons.iconOf(it.id))
                    },
                ),
            )
        }
    }

    EditorPage(
        title = SettingsStringsExt4.glassDockCustomizeTitle.text,
        floatingEnabled = true,
        enabledContent = {
            GlassDockEditorPreview(
                settingsModel = settingsModel.copy(glassDockActions = enabled),
                timetableSettings = timetableSettings,
                onRemove = onRemove,
                onMove = onMove,
            )
        },
        canAdd = enabled.size < SettingsGlassDockEditorPage.MAX_SLOTS,
        enabledTitle = SettingsStringsExt4.homeGridEditorEnabledTitle.text,
        hintText = SettingsStringsExt4.glassDockEditorHintBody
            .filled("max", SettingsGlassDockEditorPage.MAX_SLOTS.toString()),
        allAddedText = SettingsStringsExt4.homeGridEditorAllAdded.text,
        maxReachedText = SettingsStringsExt4.homeGridEditorMaxReached.text,
        resetLabel = SettingsStringsExt4.homeGridEditorResetAction.text,
        sections = sections,
        onBack = onBack,
        onAdd = onAdd,
        onReset = onReset,
    )
}

/**
 * 八宫格菜单按钮编辑器。
 *
 * 与底栏唯一的行为差异：`settings`（[SettingsHomeMenuEditorPage.PINNED_ACTION_ID]）是
 * 回到本页的稳定入口，**始终显示但在只剩一个 / 钉住时不可移除**。
 *
 * @param state 当前草稿（`enabledIds` 由宿主清洗后传入）
 * @param onAdd 添加一个入口（参数是入口 id）
 * @param onRemove 移除一个入口（参数是入口 id）
 * @param onMove 拖动排序完成时回调（`from`/`to` 为最终下标）
 * @param onReset 恢复默认排列
 */
@Composable
fun HomeMenuEditorScreen(
    state: SettingsHomeMenuEditorState,
    onBack: () -> Unit,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
    onMove: (from: Int, to: Int) -> Unit,
    onReset: () -> Unit,
    settingsModel: TimetableSettingsModel = TimetableSettingsModel(),
) {
    val enabled = state.enabledIds
    val build = state.diagnosticsBuild

    val sections = SettingsHomeMenuEditorPage.CATEGORIES.map { category ->
        val candidates = SettingsHomeMenuEditorPage.candidatesFor(category, enabled, build)
        EditorSection(
            label = homeMenuCategoryLabelZh(category),
            candidates = candidates.map {
                EditorCandidate(it.id, it.label.text, HomeNavIcons.iconOf(it.id))
            },
        )
    }

    EditorPage(
        title = SettingsStringsExt2.homeMenuCustomizeTitle.text,
        enabledContent = {
            HomeMenuEditorPreview(
                settingsModel = settingsModel.copy(homeGridMenuActions = enabled),
                onRemove = onRemove,
                onMove = onMove,
            )
        },
        canAdd = enabled.size < SettingsHomeMenuEditorPage.MAX_SLOTS,
        enabledTitle = SettingsStringsExt2.homeGridEditorEnabledTitle.text,
        hintText = SettingsStringsExt2.homeGridEditorHintBody
            .filled("max", SettingsHomeMenuEditorPage.MAX_SLOTS.toString()),
        allAddedText = SettingsStringsExt2.homeGridEditorAllAdded.text,
        maxReachedText = SettingsStringsExt2.homeGridEditorMaxReached.text,
        resetLabel = SettingsStringsExt2.homeGridEditorResetAction.text,
        sections = sections,
        onBack = onBack,
        onAdd = onAdd,
        onReset = onReset,
    )
}

// ============================================================ 共用骨架

@Composable
private fun EditorPage(
    title: String,
    enabledContent: @Composable () -> Unit,
    canAdd: Boolean,
    enabledTitle: String,
    hintText: String,
    allAddedText: String,
    maxReachedText: String,
    resetLabel: String,
    sections: List<EditorSection>,
    onBack: () -> Unit,
    onAdd: (String) -> Unit,
    onReset: () -> Unit,
    floatingEnabled: Boolean = false,
) {
    val backdrop = when (floatingEnabled && isRuntimeShaderSupported()) {
        true -> rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.background)
        false -> null
    }
    QingyuPageScaffold(
        title = title,
        onBack = onBack,
        bottomBar = {
            if (floatingEnabled) {
                CompositionLocalProvider(LocalQingyuPageBackdrop provides backdrop) {
                    enabledContent()
                }
            }
        },
    ) {
        QingyuPageList(
            innerPadding = innerPadding,
            modifier = backdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier,
            scrollBehavior = scrollBehavior,
            // 横向 12dp + 卡片内 Preference 风格 16dp = 文字左缘 28dp，与 SmallTitle 对齐。
            horizontalPadding = QingyuPageCardMargin,
            contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
        ) {
            // 提示句排在「已启用」上方：先看到「按住条目可排序」，再看那一列图标。
            // 原先压在该列表下面，用户得先把列表扫完才知道能拖。
            item(key = "editor.hint") {
                if (floatingEnabled) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Info.toImageVector(),
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = hintText,
                            modifier = Modifier.weight(1f),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    return@item
                }
                EditorDescription(hintText)
            }
            if (!floatingEnabled) {
                item(key = "editor.enabled.title") {
                    QingyuSectionTitle(text = enabledTitle, insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp))
                }
                item(key = "editor.enabled.list") {
                    enabledContent()
                }
            }
            sections.forEachIndexed { index, section ->
                item(key = "editor.section.$index.title") {
                    QingyuSectionTitle(text = section.label, insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp))
                }
                if (section.candidates.isEmpty()) {
                    // 该分类全部启用时给一句说明，而不是留一张空卡（Dart :163-165 / :131-133）。
                    item(key = "editor.section.$index.empty") {
                        EditorDescription(allAddedText)
                    }
                } else {
                    item(key = "editor.section.$index.card") {
                        CandidateCard(
                            candidates = section.candidates,
                            canAdd = canAdd,
                            maxReachedText = maxReachedText,
                            onAdd = onAdd,
                        )
                    }
                }
            }
            item(key = "editor.reset") {
                ResetCard(label = resetLabel, onReset = onReset)
            }
        }
    }
}

// ============================================================ 候选行 / 恢复默认 / 说明

@Composable
private fun CandidateCard(
    candidates: List<EditorCandidate>,
    canAdd: Boolean,
    maxReachedText: String,
    onAdd: (String) -> Unit,
) {
    QingyuCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = QingyuSectionGap),
        insideMargin = PaddingValues(0.dp),
    ) {
        candidates.forEach { candidate ->
            CandidateRow(
                candidate = candidate,
                canAdd = canAdd,
                maxReachedText = maxReachedText,
                onAdd = onAdd,
            )
        }
    }
}

/**
 * 候选行：点击把该入口加入已启用列表。
 *
 * Dart 侧候选行与设置导航行是**同一个** `HyperosListTile`（行首彩色徽章 + 标题 +
 * 行尾读数 + chevron，`tiles.dart:268-271`；`settings_glass_dock_editor.dart:139-144`），
 * Compose 侧因此与设置族渲染层用同一件官方 `ArrowPreference`，不再自拼 `Row`。
 *
 * 与 Dart 的两处差异（有意，且都在这里留痕）：
 * * 行首徽章：Dart 的 `HyperosListTile` 行内徽章是 26dp 实底款（`HyperosIconBadge`），
 *   46dp 那种是**预览卡**里的（`:198-213`）。原先这里误用了预览款（46dp、浅 tint），
 *   现在换成设置族同一块 [SettingsIconBadge]（26dp、实底、白图标）；
 * * 满格时：`onClick = null` + `enabled = false`——官方行整行灰化、点不动，与 Dart 一致。
 *   「已达上限」读数留在行尾：Dart 渲染层对不可点行其实不画 details（`tiles.dart:358`），
 *   但它是「为什么不可用」的有效说明，删掉等于砍提示，超出行控件替换的范畴，故保留。
 *   另外 [ArrowPreference] 的箭头恒画（`ArrowPreference.kt:80-83`，不随 `onClick` 消失），
 *   满格时比 Dart 多一枚灰箭头——组件能力缺口，如实记录。
 */
@Composable
private fun CandidateRow(
    candidate: EditorCandidate,
    canAdd: Boolean,
    maxReachedText: String,
    onAdd: (String) -> Unit,
) {
    ArrowPreference(
        title = candidate.label,
        startAction = { SettingsIconBadge(glyph = candidate.glyph, tintHex = null) },
        onClick = if (canAdd) {
            { onAdd(candidate.id) }
        } else {
            null
        },
        enabled = canAdd,
        endActions = {
            if (!canAdd) {
                Text(
                    text = maxReachedText,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        },
    )
}

/**
 * 「恢复默认排列」：Dart 侧就是分组白卡内的一条普通导航行
 * （`HyperosListGroup` + `HyperosListTile(title, onTap)`，`settings_glass_dock_editor.dart:109-116`），
 * 与设置族「卡片 + 官方行」同构。原先自拼 `Row + ChevronForward`（定高 56dp 行），
 * 现在换官方 [ArrowPreference]：行高、行内边距、箭头尺寸（10×16dp）、按压反馈
 * 全部交给官方组件，与设置族所有箭头行同一套手感（2026-11-02 对齐官方 preference 组件）。
 */
@Composable
private fun ResetCard(
    label: String,
    onReset: () -> Unit,
) {
    QingyuCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = QingyuSectionGap),
        insideMargin = PaddingValues(0.dp),
    ) {
        ArrowPreference(title = label, onClick = onReset)
    }
}

/** 整宽说明句（Dart `HyperosSectionDescription`）：不受行内单行宽度口径约束，允许折行。 */
@Composable
private fun EditorDescription(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp),
        style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}

// ============================================================ 图标徽章

/** 分类小标题（`homeMenuEntryCategoryLabel`，`home_top_menu.dart:12-20`）的 ARB 值。 */
private fun homeMenuCategoryLabelZh(category: String): String = when (category) {
    "features" -> SettingsStringsExt2.homeMenuCategoryFeatures.text
    "data" -> SettingsStringsExt2.homeMenuCategoryData.text
    "preferences" -> SettingsStringsExt2.homeMenuCategoryPreferences.text
    else -> SettingsStringsExt2.homeMenuCategoryAbout.text
}

// ── Android Studio 预览（@Preview）────────────────────────────────────────────
//
// 与 `ContributorsPage` 同一套口径：一个 `Preview<页面>` 承担「已启用排列 + 外观档位」，
// 下面每个 `@Preview` 只选一档。预览不接宿主：回调一律空实现（添加 / 移除 / 拖动 / 重置）。
//
// 排列档位按页面的真实分支选，不凑数：
// * 满格（底栏 5 / 八宫格 8）→ 候选行整行灰化、行尾「已达上限」，分类全启用时换一句说明；
// * 只剩一格 → 「已启用」行的减号变灰不可点；
// * 八宫格里 `settings` 钉住，即使未满格也不可移除。

/** 底栏出厂的两个入口（`SettingsGlassDockEditorPage.DEFAULT_ACTIONS`，跟发布 tag）。 */
private val previewDockDefaultIds = listOf("day", "week")

/** 底栏满格：出厂两个 + 三个功能入口（`MAX_SLOTS = 5`）。 */
private val previewDockFullIds = listOf("day", "week", "exams", "importCourses", "statistics")

/** 底栏只剩一格：此时 `canRemove = false`。 */
private val previewDockSingleIds = listOf("week")

/** 八宫格出厂排列（`SettingsHomeMenuEditorPage.DEFAULT_ACTIONS`，已满 8 格，含 update）。 */
private val previewHomeMenuDefaultIds = listOf(
    "update", "overview", "statistics", "addCourse",
    "exams", "importCourses", "settings", "support",
)

/** 八宫格未满格：四个入口，其中 `settings` 被钉住。 */
private val previewHomeMenuPartialIds = listOf("overview", "addCourse", "settings", "support")

/** 一档预览的公共身体：玻璃坞底栏的已启用排列 + 外观档位。 */
@Composable
private fun PreviewGlassDockEditorScreen(
    enabledIds: List<String> = previewDockDefaultIds,
    dark: Boolean = false,
    textScale: Float = 1f,
) {
    QingyuPageTheme(isDark = dark, textScale = textScale) {
        GlassDockEditorScreen(
            state = GlassDockEditorState(enabledIds = enabledIds),
            onBack = {},
            onAdd = {},
            onRemove = {},
            onMove = { _, _ -> },
            onReset = {},
        )
    }
}

/** 一档预览的公共身体：八宫格菜单的已启用排列 + 外观档位。 */
@Composable
private fun PreviewHomeMenuEditorScreen(
    enabledIds: List<String> = previewHomeMenuDefaultIds,
    dark: Boolean = false,
    textScale: Float = 1f,
) {
    QingyuPageTheme(isDark = dark, textScale = textScale) {
        HomeMenuEditorScreen(
            state = SettingsHomeMenuEditorState(enabledIds = enabledIds),
            onBack = {},
            onAdd = {},
            onRemove = {},
            onMove = { _, _ -> },
            onReset = {},
        )
    }
}

@Suppress("unused")
@Preview(name = "1 玻璃坞·出厂三格", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun GlassDockEditorScreenPreviewDefault() {
    PreviewGlassDockEditorScreen()
}

@Suppress("unused")
@Preview(name = "2 玻璃坞·满格五格", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun GlassDockEditorScreenPreviewFull() {
    PreviewGlassDockEditorScreen(enabledIds = previewDockFullIds)
}

@Suppress("unused")
@Preview(name = "3 玻璃坞·只剩一格", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun GlassDockEditorScreenPreviewSingle() {
    PreviewGlassDockEditorScreen(enabledIds = previewDockSingleIds)
}

@Suppress("unused")
@Preview(name = "4 玻璃坞·暗色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun GlassDockEditorScreenPreviewDark() {
    PreviewGlassDockEditorScreen(dark = true)
}

@Suppress("unused")
@Preview(name = "5 玻璃坞·大字号 1.3", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun GlassDockEditorScreenPreviewLargeText() {
    PreviewGlassDockEditorScreen(textScale = 1.3f)
}

@Suppress("unused")
@Preview(name = "6 八宫格·出厂八格", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun HomeMenuEditorScreenPreviewDefault() {
    PreviewHomeMenuEditorScreen()
}

@Suppress("unused")
@Preview(name = "7 八宫格·未满格", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun HomeMenuEditorScreenPreviewPartial() {
    PreviewHomeMenuEditorScreen(enabledIds = previewHomeMenuPartialIds)
}

@Suppress("unused")
@Preview(name = "8 八宫格·暗色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun HomeMenuEditorScreenPreviewDark() {
    PreviewHomeMenuEditorScreen(dark = true)
}

@Suppress("unused")
@Preview(name = "9 八宫格·大字号 1.3", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun HomeMenuEditorScreenPreviewLargeText() {
    PreviewHomeMenuEditorScreen(textScale = 1.3f)
}

// 「整页」档（2026-11-10 评审：900 高会把编辑页下半截截掉）。纯注释，高度按整页给 1200，
// 原 1~9 档保留。
@Suppress("unused")
@Preview(name = "10 玻璃坞·整页", showBackground = true, widthDp = 400, heightDp = 1200)
@Composable
private fun GlassDockEditorScreenPreviewFullPage() {
    PreviewGlassDockEditorScreen()
}

@Suppress("unused")
@Preview(name = "11 八宫格·整页", showBackground = true, widthDp = 400, heightDp = 1200)
@Composable
private fun HomeMenuEditorScreenPreviewFullPage() {
    PreviewHomeMenuEditorScreen()
}
