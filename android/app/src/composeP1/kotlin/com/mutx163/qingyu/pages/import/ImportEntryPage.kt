package com.mutx163.qingyu.pages.import

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuPageCardMargin
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.components.QingyuSectionTitle
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.pages.statistics.charts.ChartsStrings
import com.mutx163.qingyu.pages.timetable.TimetableStrings
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Community
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.icon.symbol.Months
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 课程导入入口页 · Compose 渲染层（P3-G1）。
 *
 * 页面是纯导航：可测逻辑（清单顺序 / 关单规则）在 [ImportEntryModel]，
 * 这里只消费 [ImportEntryViewState] 并把点击 / 开关抛给宿主。
 */
data class ImportEntryViewState(
    /** 随机课程颜色总开关（偏好服务的当前值）。 */
    val randomColorsEnabled: Boolean = false,
    /** 当前随机配色组 id（「全部颜色」/ 预设组）。 */
    val randomColorGroupId: String = ImportSharedModel.COURSE_COLOR_GROUP_ALL_ID,
    /** 偏好是否已读完：false 时开关与选组行都不可交互（Dart `_loaded`）。 */
    val preferencesLoaded: Boolean = false,
)

@Composable
fun ImportEntryPage(
    viewState: ImportEntryViewState,
    onBack: () -> Unit,
    onToggleRandomColors: (Boolean) -> Unit,
    onPickColorGroup: () -> Unit,
    onOpenDestination: (ImportEntryDestination) -> Unit,
    targetName: String? = null,
    onNewProfile: (() -> Unit)? = null,
) {
    ImportPageScaffold(
        title = ImportStrings.courseImportTitle.text,
        onBack = onBack,
    ) { innerPadding, scrollBehavior ->
        val card = Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)
        QingyuPageList(
            innerPadding = innerPadding,
            scrollBehavior = scrollBehavior,
            // 底部 24dp 照发布版（`HyperosTokens.listPadding` 的 bottom = 24）；
            // 组间距 12dp 是本仓统一刻度（发布版 `HyperosSectionGap` 也是 12）。
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (targetName != null || onNewProfile != null) {
                item(key = "target") {
                    QingyuCard(card) {
                        Text(
                            ImportStrings.importFileTarget.filled(
                                "name", targetName ?: ChartsStrings.statisticsCompareActive.text,
                            ),
                            modifier = Modifier.padding(16.dp).semantics { heading() },
                            style = MiuixTheme.textStyles.title4.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                        )
                        onNewProfile?.let { create ->
                            ArrowPreference(title = TimetableStrings.createTimetableTitle.text, onClick = create)
                        }
                    }
                }
            }
            item(key = "methods") {
                QingyuSectionTitle(text = ImportStrings.chooseImportMethodTitle.text)
                QingyuCard(card) {
                    ImportEntryModel.entries.forEach { entry ->
                        ImportNavRow(
                            title = entry.title,
                            subtitle = entry.subtitle,
                            icon = entryIcon(entry.destination),
                            accentHex = entry.accentSlot,
                            onClick = { onOpenDestination(entry.destination) },
                            inGroup = true,
                        )
                    }
                }
            }
            item(key = "random_color") {
                QingyuSectionTitle(text = ImportStrings.importOptionsTitle.text)
                QingyuCard(card) {
                    SwitchPreference(
                        title = ImportStrings.importRandomCourseColorTitle.text,
                        summary = ImportStrings.importRandomCourseColorSubtitle.text,
                        checked = viewState.randomColorsEnabled,
                        enabled = viewState.preferencesLoaded,
                        onCheckedChange = onToggleRandomColors,
                    )
                    if (viewState.randomColorsEnabled) {
                        ImportValueRow(
                            title = ImportStrings.importRandomColorGroupTitle.text,
                            value = ImportSharedModel.colorGroupDisplayName(viewState.randomColorGroupId),
                            enabled = viewState.preferencesLoaded,
                            onClick = onPickColorGroup,
                            inGroup = true,
                        )
                    }
                }
            }
        }
    }
}

/** 四种导入方式的图标（Dart Material 图标 → 最接近的官方 Miuix 图标）。 */
private fun entryIcon(destination: ImportEntryDestination): ImageVector = when (destination) {
    // Dart Icons.event_note_rounded（带笔记的日历）
    ImportEntryDestination.ICS -> MiuixIcons.Symbol.Months.toImageVector()
    // Dart Icons.auto_awesome_rounded（✨）；Miuix 无 sparkle，识图语义取 Image
    ImportEntryDestination.AI -> MiuixIcons.Symbol.Image.toImageVector()
    // Dart Icons.school_outlined（学校）
    ImportEntryDestination.WAREHOUSE -> MiuixIcons.Symbol.Community.toImageVector()
    // Dart Icons.table_chart_outlined（表格）
    ImportEntryDestination.SPREADSHEET -> MiuixIcons.Symbol.GridView.toImageVector()
}

// ─────────────────────────────────────────────────────────────────────────────
// IDE 预览（2026-11-08）——只给实现阶段看效果，不进业务路径。
//
// 固定写法（照 `about/ContributorsPage.kt` 的样板抄，别自己想）：
//   · 主题一律包 `QingyuPageTheme(isDark = …)`，不要直接 `MiuixTheme { }`：页面取色走
//     `isSystemInDarkTheme()`，只有它会把 `LocalConfiguration` 的 uiMode 一起改写，
//     预览才和真机同口径；
//   · 字号用 `QingyuPageTheme(textScale = …)`，不要用 `@Preview(fontScale = …)`，后者绕过了
//     应用的 appTextScale 口径；
//   · 宽度按 400dp（本仓折行实测口径），高度给一屏多，避免列表被截断看不清。
//
// 档位：偏好已读完（默认）、偏好未读完（两行都灰）、随机配色关（选组行灰）各一档，
// 再加暗色与大字号——这三条分支各改一次文案/交互，最容易只改其中一条。
// ─────────────────────────────────────────────────────────────────────────────

/** 预览用：偏好已读完、随机配色开、配色组为「全部颜色」，即宿主最常见的首帧。 */
private val previewImportEntryLoaded = ImportEntryViewState(
    randomColorsEnabled = true,
    randomColorGroupId = ImportSharedModel.COURSE_COLOR_GROUP_ALL_ID,
    preferencesLoaded = true,
)

/** 一档预览的公共身体：数据状态 + 外观档位。 */
@Composable
private fun PreviewImportEntryPage(
    state: ImportEntryViewState,
    dark: Boolean = false,
    textScale: Float = 1f,
    targetName: String? = null,
) {
    QingyuPageTheme(isDark = dark, textScale = textScale) {
        ImportEntryPage(
            viewState = state,
            targetName = targetName,
            onBack = {},
            onToggleRandomColors = { _ -> },
            onPickColorGroup = {},
            onOpenDestination = { _ -> },
        )
    }
}

@Suppress("unused")
@Preview(name = "1 默认·偏好已读完", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun ImportEntryPagePreviewDefault() {
    PreviewImportEntryPage(previewImportEntryLoaded)
}

@Suppress("unused")
@Preview(name = "2 偏好未读完", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun ImportEntryPagePreviewPreferencesLoading() {
    PreviewImportEntryPage(ImportEntryViewState(preferencesLoaded = false))
}

@Suppress("unused")
@Preview(name = "3 随机配色关闭", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun ImportEntryPagePreviewRandomColorsOff() {
    PreviewImportEntryPage(
        ImportEntryViewState(randomColorsEnabled = false, preferencesLoaded = true),
    )
}

@Suppress("unused")
@Preview(name = "4 暗色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun ImportEntryPagePreviewDark() {
    PreviewImportEntryPage(previewImportEntryLoaded, dark = true)
}

@Suppress("unused")
@Preview(name = "5 大字号 1.3", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun ImportEntryPagePreviewLargeText() {
    PreviewImportEntryPage(previewImportEntryLoaded, textScale = 1.3f)
}

@Preview(name = "6 第二套课表·窄屏大字", widthDp = 320, heightDp = 900)
@Composable
private fun ImportEntryPagePreviewNewProfile() {
    PreviewImportEntryPage(previewImportEntryLoaded, textScale = 1.3f, targetName = "春季学期 · 新校区专业选修课程")
}
