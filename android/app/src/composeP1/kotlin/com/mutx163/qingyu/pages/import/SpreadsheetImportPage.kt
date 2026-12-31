package com.mutx163.qingyu.pages.import

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuPageCardMargin
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.components.QingyuSectionTitle

/**
 * 表格导入页 · Compose 渲染层（P3-G1）。
 *
 * 对应 Flutter `lib/screens/import/spreadsheet_course_import_screen.dart` 的**静态结构**：
 * 引导面板（适用场景三步 + 支持的文件）+ 底部「下载模板（次按钮）→ 选择表格文件（主按钮）」。
 *
 * 解析与导入流程（CSV/xlsx 读取、提醒对话框链、provider 写入）是应用层职责；
 * 解析本体在 [SpreadsheetImportModel]，提醒对话框组件在 [ImportSpreadsheetWarningsDialog]。
 */
data class SpreadsheetImportViewState(
    /** 正在读文件 / 走导入链：选择文件按钮换 loading 形态并禁点（Dart `_isImporting`）。 */
    val isImporting: Boolean = false,
    /** 模板分享进行中：下载模板按钮换 loading 形态并禁点（Dart `_isSharingTemplate`）。 */
    val isSharingTemplate: Boolean = false,
    val targetName: String? = null,
)

@Composable
fun SpreadsheetImportPage(
    viewState: SpreadsheetImportViewState,
    onBack: () -> Unit,
    onDownloadTemplate: () -> Unit,
    onChooseFile: () -> Unit,
) {
    ImportPageScaffold(
        title = ImportStrings.spreadsheetImportTitle.text,
        onBack = onBack,
        bottomBar = {
            ImportActionButton(
                label = ImportStrings.downloadSpreadsheetTemplateAction.text,
                onClick = onDownloadTemplate,
                secondary = true,
                loading = viewState.isSharingTemplate,
                enabled = !viewState.isSharingTemplate && !viewState.isImporting,
            )
            Spacer(modifier = Modifier.height(10.dp))
            ImportActionButton(
                // Dart: _isImporting ? '${l10n.spreadsheetImportTitle}...' : l10n.chooseSpreadsheetFileAction
                label = if (viewState.isImporting) {
                    "${ImportStrings.spreadsheetImportTitle.text}..."
                } else {
                    ImportStrings.chooseSpreadsheetFileAction.text
                },
                onClick = onChooseFile,
                loading = viewState.isImporting,
                enabled = !viewState.isImporting,
            )
        },
    ) { innerPadding, scrollBehavior ->
        // 与 ICS 页同款：页面级滚动走共享套件（三件套 + 滚动条），
        // 横向 12dp 由块自己带（见 docs/reference/compose-page-style-rules.md §三）。
        QingyuPageList(
            innerPadding = innerPadding,
            scrollBehavior = scrollBehavior,
            // 底部 24dp 与 ICS 页同口径（发布版 `HyperosTokens.listPadding` 的 bottom）。
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            viewState.targetName?.let { name ->
                item(key = "target") {
                    QingyuSectionTitle(ImportStrings.importFileTarget.filled("name", name))
                }
            }
            item(key = "guide") {
                ImportGuidePanel(
                    scenarioIntro = ImportStrings.spreadsheetScenarioIntro.text,
                    step1Subtitle = ImportStrings.spreadsheetStep1Subtitle.text,
                    step2Subtitle = ImportStrings.spreadsheetStep2Subtitle.text,
                    step3Subtitle = ImportStrings.spreadsheetStep3Subtitle.text,
                    supportedFilesSuffix = ImportStrings.spreadsheetSupportedFilesSuffix.text,
                    modifier = Modifier.padding(horizontal = QingyuPageCardMargin),
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// IDE 预览（2026-11-08）——只给实现阶段看效果，不进业务路径。
//
// 固定写法（照 `about/ContributorsPage.kt` 的样板抄）：主题包 `QingyuPageTheme(isDark = …)`，
// 字号用 `textScale = …`（不用 `@Preview(fontScale = …)`，后者绕过 appTextScale 口径），
// 宽度 400dp 是本仓折行实测口径。
//
// 本页两个独立的 loading 位：[isImporting] 换「选择文件」那颗，[isSharingTemplate] 换「下载模板」那颗，
// 两颗各自会禁点，分开预览才看得出哪颗在转。
// ─────────────────────────────────────────────────────────────────────────────

/** 一档预览的公共身体：数据状态 + 外观档位。 */
@Composable
private fun PreviewSpreadsheetImportPage(
    state: SpreadsheetImportViewState,
    dark: Boolean = false,
    textScale: Float = 1f,
) {
    QingyuPageTheme(isDark = dark, textScale = textScale) {
        SpreadsheetImportPage(
            viewState = state,
            onBack = {},
            onDownloadTemplate = {},
            onChooseFile = {},
        )
    }
}

@Suppress("unused")
@Preview(name = "1 亮色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun SpreadsheetImportPagePreviewLight() {
    PreviewSpreadsheetImportPage(SpreadsheetImportViewState())
}

@Suppress("unused")
@Preview(name = "2 暗色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun SpreadsheetImportPagePreviewDark() {
    PreviewSpreadsheetImportPage(SpreadsheetImportViewState(), dark = true)
}

@Suppress("unused")
@Preview(name = "3 大字号 1.3", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun SpreadsheetImportPagePreviewLargeText() {
    PreviewSpreadsheetImportPage(SpreadsheetImportViewState(), textScale = 1.3f)
}

@Suppress("unused")
@Preview(name = "4 导入中", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun SpreadsheetImportPagePreviewImporting() {
    PreviewSpreadsheetImportPage(SpreadsheetImportViewState(isImporting = true))
}

@Suppress("unused")
@Preview(name = "5 下载模板中", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun SpreadsheetImportPagePreviewSharingTemplate() {
    PreviewSpreadsheetImportPage(SpreadsheetImportViewState(isSharingTemplate = true))
}
