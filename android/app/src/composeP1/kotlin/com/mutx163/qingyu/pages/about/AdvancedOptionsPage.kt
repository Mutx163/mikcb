package com.mutx163.qingyu.pages.about

import top.yukonga.miuix.kmp.glass.GlassTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState

import androidx.compose.foundation.background
import top.yukonga.miuix.kmp.glass.GlassDialog
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuCardDefaults
import com.mutx163.qingyu.components.QingyuPageCardMargin
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.components.QingyuSectionTitle
import com.mutx163.qingyu.infra.AppUpdateCheckResult
import com.mutx163.qingyu.infra.AppUpdateDownloadChannel
import com.mutx163.qingyu.infra.AppUpdateDownloadSource
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 高级选项页 · Compose 渲染层（1:1 复刻 `lib/screens/about_screen.dart` 的 `_AdvancedOptionsScreen`，
 * `:1722-2289`）。
 *
 * 分组与 Dart 一致：
 * 1. 弹窗提醒开关；
 * 2. 下载渠道（蒲公英 / GitHub / GitCode）；
 * 3. 下载安装包方式（应用内 / 系统下载管理器）；
 * 4. 检测测试版本开关；
 * 5. 镜像（**仅 GitHub 渠道 + 国内镜像来源时出现**）：预设单选 + 测速推荐 + 自定义地址；
 * 6. 测试与诊断：打开日志页。
 *
 * 本文件只画；设置读写与探测由宿主经回调注入，全部屏上文案取自 [AboutUpdatePageStrings]。
 */
@Composable
fun AdvancedOptionsPage(
    onBack: () -> Unit,
    settings: AppUpdateSettings = AppUpdateSettings(),
    result: AppUpdateCheckResult? = null,
    probeStates: Map<MirrorPreset, DownloadProbeResult> = emptyMap(),
    probing: Boolean = false,
    onPromptEnabledChange: (Boolean) -> Unit = {},
    onIncludePrereleaseChange: (Boolean) -> Unit = {},
    onDownloadChannelChange: (AppUpdateDownloadChannel) -> Unit = {},
    onUseSystemDownloaderChange: (Boolean) -> Unit = {},
    onMirrorPresetChange: (MirrorPreset) -> Unit = {},
    onProbeMirrors: () -> Unit = {},
    /**
     * 自定义镜像地址提交（Dart `_editMirrorUrlPrefix`，`about_screen.dart:2259-2288`）。
     *
     * 弹窗在本页（渲染层），落盘在宿主：宿主收原始文本，自己归一化 + 写设置 + 决定提示。
     * 空串 = 清空自定义地址（回落默认镜像）。
     */
    onMirrorPrefixSubmit: (String) -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
) {
    val recommended = resolveRecommendedMirrorPreset(probeStates)
    val channel = settings.downloadChannel
    val customPrefix = settings.mirrorUrlPrefix

    // 镜像地址编辑弹窗（Dart 用 `showAppTextInputDialog`，这里用官方 OverlayDialog + TextField）。
    var editingMirror by remember { mutableStateOf(false) }
    val mirrorDraftState = remember { TextFieldState("") }
    var mirrorError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(mirrorDraftState) {
        snapshotFlow { mirrorDraftState.text.toString() }.drop(1).collect { mirrorError = null }
    }

    fun openMirrorEditor() {
        mirrorDraftState.setTextAndPlaceCursorAtEnd(settings.mirrorUrlPrefix)
        mirrorError = null
        editingMirror = true
    }

    fun submitMirror() {
        val raw = mirrorDraftState.text.toString().trim()
        // Dart 侧只在「用到」时才归一化，非法值会被静默当成自定义前缀；
        // 这里在入口就拦住（ARB 已有 `aboutMirrorPrefixInvalid` 这条文案），
        // 空串仍然允许——它表示「清掉自定义地址，回默认镜像」。
        if (raw.isNotEmpty() && normalizeMirrorUrlPrefix(raw) == null) {
            mirrorError = AboutUpdatePageStrings.mirrorPrefixInvalid
            return
        }
        editingMirror = false
        onMirrorPrefixSubmit(raw)
    }

    QingyuPageScaffold(title = AboutUpdatePageStrings.advancedOptionsTitle, onBack = onBack) {
        QingyuPageList(
            innerPadding = innerPadding,
            scrollBehavior = scrollBehavior,
            horizontalPadding = QingyuPageCardMargin,
            contentPadding = PaddingValues(bottom = AboutPageListBottomPadding),
            verticalArrangement = AboutPageListSpacing,
        ) {
            // 1. 弹窗提醒
            item(key = "prompt") {
                GroupCard {
                    SwitchPreference(
                        title = AboutUpdatePageStrings.updatePromptTitle,
                        summary = AboutUpdatePageStrings.updatePromptSubtitle,
                        checked = settings.promptEnabled,
                        onCheckedChange = onPromptEnabledChange,
                    )
                }
            }

            // 2. 下载渠道
            item(key = "channel-title") { QingyuSectionTitle(AboutUpdatePageStrings.downloadChannelSectionTitle) }
            item(key = "channel-group") {
                GroupCard {
                    val channels = AppUpdateDownloadChannel.entries
                    channels.forEachIndexed { index, item ->
                        RadioButtonPreference(
                            title = AboutUpdatePageStrings.channelLabel(item),
                            summary = AboutUpdatePageStrings.channelDescription(item),
                            selected = channel == item,
                            onClick = { onDownloadChannelChange(item) },
                        )
                    }
                }
            }

            // 3. 下载安装包方式
            item(key = "method-title") { QingyuSectionTitle(AboutUpdatePageStrings.downloadPackageMethodTitle) }
            item(key = "method-group") {
                GroupCard {
                    RadioButtonPreference(
                        title = AboutUpdatePageStrings.inAppDownloadTitle,
                        summary = AboutUpdatePageStrings.inAppDownloadSubtitle,
                        selected = !settings.useSystemDownloader,
                        onClick = { onUseSystemDownloaderChange(false) },
                    )
                    RadioButtonPreference(
                        title = AboutUpdatePageStrings.systemDownloaderTitle,
                        summary = AboutUpdatePageStrings.systemDownloaderChoiceSubtitle,
                        selected = settings.useSystemDownloader,
                        onClick = { onUseSystemDownloaderChange(true) },
                    )
                }
            }

            // 4. 检测测试版本
            item(key = "prerelease") {
                GroupCard {
                    SwitchPreference(
                        title = AboutUpdatePageStrings.checkPrereleaseTitle,
                        summary = AboutUpdatePageStrings.checkPrereleaseSubtitle,
                        checked = settings.includePrerelease,
                        onCheckedChange = onIncludePrereleaseChange,
                    )
                }
            }

            // 5. 镜像（GitHub + 国内镜像时才出现，Dart `:1829-1839`）
            if (channel == AppUpdateDownloadChannel.GITHUB && settings.downloadSource == AppUpdateDownloadSource.MIRROR) {
                item(key = "mirror-title") { QingyuSectionTitle(AboutUpdatePageStrings.mirrorSectionTitle) }
                item(key = "mirror-presets") {
                    GroupCard {
                        val presets = MirrorPreset.entries
                        presets.forEachIndexed { index, preset ->
                            val probe = probeStates[preset]
                            val isRecommended = recommended == preset && probe?.isSuccess == true
                            val subtitle = when {
                                preset == MirrorPreset.CUSTOM && customPrefix.trim().isEmpty() ->
                                    AboutUpdatePageStrings.fillCustomMirrorFirst
                                else -> resolveMirrorUrlPrefix(preset, customPrefix)
                            }
                            RadioButtonPreference(
                                title = if (isRecommended) {
                                    "${AboutUpdatePageStrings.presetLabel(preset)} · ${AboutUpdatePageStrings.recommended}"
                                } else {
                                    AboutUpdatePageStrings.presetLabel(preset)
                                },
                                summary = subtitle,
                                selected = settings.mirrorPreset == preset,
                                onClick = { onMirrorPresetChange(preset) },
                                endActions = probe?.let { result -> { ProbeChip(result) } },
                            )
                        }
                    }
                }
                item(key = "mirror-actions") {
                    GroupCard {
                        ArrowPreference(
                            title = if (probing) {
                                AboutUpdatePageStrings.probingMirrors
                            } else {
                                AboutUpdatePageStrings.probeMirrorsAction
                            },
                            enabled = !probing,
                            onClick = onProbeMirrors,
                        )
                        ArrowPreference(
                            title = if (settings.mirrorPreset == MirrorPreset.CUSTOM) {
                                AboutUpdatePageStrings.editCustomMirrorAction
                            } else {
                                AboutUpdatePageStrings.setCustomMirrorAction
                            },
                            onClick = { openMirrorEditor() },
                        )
                    }
                }
            }

            // 6. 测试与诊断
            item(key = "diag-title") { QingyuSectionTitle(AboutUpdatePageStrings.diagnosticsTitle) }
            item(key = "diag-group") {
                GroupCard {
                    ArrowPreference(
                        title = AboutUpdatePageStrings.viewPhoneLogsAction,
                        onClick = onOpenDiagnostics,
                    )
                }
            }
        }
    }

    // 镜像地址输入弹窗（Dart `showAppTextInputDialog`，`:2259-2272`）。
    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        show = editingMirror,
        title = AboutUpdatePageStrings.setMirrorSourceTitle,
        onDismissRequest = { editingMirror = false },
        // 内容自己带 8dp（TextField 的视觉轴线）；框架侧给 8 ⇒ 单边合计仍是 16，
        // 不是官方默认 24 + 8 = 32。
        insideMargin = DpSize(8.dp, 16.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlassTextField(
                lineLimits = TextFieldLineLimits.SingleLine,
                state = mirrorDraftState,
                label = AboutUpdatePageStrings.mirrorPrefixLabel,
                useLabelAsPlaceholder = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = mirrorError ?: AboutUpdatePageStrings.mirrorPresetCustomDescription,
                style = MiuixTheme.textStyles.footnote1,
                color = if (mirrorError != null) {
                    MiuixTheme.colorScheme.error
                } else {
                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 官方搭配：取消键文字按钮、确认键主色实心（与 IcsExportPage.ConfirmRow 同一套）。
                TextButton(
                    onClick = { editingMirror = false },
                    modifier = Modifier.weight(1f),
                    text = AboutUpdatePageStrings.cancelAction,
                )
                Button(
                    onClick = { submitMirror() },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(text = AboutUpdatePageStrings.confirmAction)
                }
            }
        }
    }
}

/** 一组设置行共用一张卡（官方「一整张 Card 里多个 Preference」的写法；行自带 16dp 内边距）。
 *  圆角走设置组语义 24dp（[QingyuCardDefaults.SettingsGroupCorner]，Dart `settingsGroupRadius`）。 */
@Composable
private fun GroupCard(content: @Composable ColumnScope.() -> Unit) {
    QingyuCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = QingyuCardDefaults.SettingsGroupCorner,
    ) { content() }
}

/** 镜像测速结果小胶囊：成功显示耗时（ms），失败显示「失败」（Dart `_buildMirrorProbeStatusChip`）。 */
@Composable
private fun ProbeChip(result: DownloadProbeResult) {
    val colors = MiuixTheme.colorScheme
    val label = if (result.isSuccess) "${result.elapsedMillis}ms" else AboutUpdatePageStrings.mirrorProbeFailedLabel
    val fg = if (result.isSuccess) colors.primary else colors.error
    Text(
        text = label,
        style = MiuixTheme.textStyles.footnote2,
        color = fg,
        modifier = Modifier
            .background(colors.secondaryContainer, RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

// ─────────────────────────────────────────────────────────────────────────────
// IDE 预览（2026-11-08，照 ContributorsPage 样板铺）
//
// 只给实现阶段看效果，不进业务路径。本页的分支几乎全在设置值上：
//
//   · 渠道不是 GitHub、或下载来源不是镜像时，**整个镜像分组不出现**——少一块版面最容易漏看；
//   · 测速结果胶囊（ms / 失败）与「· 推荐」后缀只在有探针结果时出现；
//   · 测速进行中会把动作行换成「正在测速」。
//
// 所以铺三档数据 × 亮色 + 外观两档：默认渠道 / 镜像测速结果 / 测速中 / 暗色 / 大字号。
//
// 固定写法同 ContributorsPage：主题一律包 QingyuPageTheme(isDark = …)、字号走 textScale、
// 宽度按 400dp。镜像地址输入弹窗（OverlayDialog）需要手动点击才会打开，不在预览覆盖内。
// ─────────────────────────────────────────────────────────────────────────────

/** 预览用假数据：GitHub 渠道 + 镜像来源，才会出现镜像分组。 */
private val previewAdvancedOptionsMirrorSettings = AppUpdateSettings(
    downloadSource = AppUpdateDownloadSource.MIRROR,
    downloadChannel = AppUpdateDownloadChannel.GITHUB,
    useSystemDownloader = false,
    mirrorPreset = MirrorPreset.GHFAST,
    includePrerelease = false,
    mirrorUrlPrefix = "https://ghfast.top/",
    promptEnabled = true,
)

/** 预览用假数据：两条成功、一条失败，足以同时看到「· 推荐」后缀与失败胶囊。 */
private val previewAdvancedOptionsProbes = mapOf(
    MirrorPreset.GHFAST to DownloadProbeResult(isSuccess = true, elapsedMillis = 128, statusCode = 200),
    MirrorPreset.GH_LLKK to DownloadProbeResult(isSuccess = true, elapsedMillis = 356, statusCode = 200),
    MirrorPreset.GH_PROXY_COM to DownloadProbeResult(isSuccess = false, elapsedMillis = 8000, statusCode = 504),
)

/** 一档预览的输入：设置快照 + 探针结果 + 是否正在测速。 */
private data class PreviewAdvancedOptionsState(
    /** 只用来给预览命名，不参与渲染。 */
    val name: String,
    val settings: AppUpdateSettings,
    val probeStates: Map<MirrorPreset, DownloadProbeResult> = emptyMap(),
    val probing: Boolean = false,
)

private val previewAdvancedOptionsStates: List<PreviewAdvancedOptionsState> = listOf(
    PreviewAdvancedOptionsState(
        name = "默认渠道",
        settings = AppUpdateSettings(),
    ),
    PreviewAdvancedOptionsState(
        name = "镜像测速结果",
        settings = previewAdvancedOptionsMirrorSettings,
        probeStates = previewAdvancedOptionsProbes,
    ),
    PreviewAdvancedOptionsState(
        name = "测速中",
        settings = previewAdvancedOptionsMirrorSettings,
        probing = true,
    ),
)

private fun previewAdvancedOptionsState(name: String): PreviewAdvancedOptionsState =
    previewAdvancedOptionsStates.first { it.name == name }

/** 一档预览的公共身体：设置状态 + 外观档位。 */
@Composable
private fun PreviewAdvancedOptionsPage(
    state: PreviewAdvancedOptionsState,
    dark: Boolean = false,
    textScale: Float = 1f,
) {
    QingyuPageTheme(isDark = dark, textScale = textScale) {
        AdvancedOptionsPage(
            onBack = {},
            settings = state.settings,
            probeStates = state.probeStates,
            probing = state.probing,
        )
    }
}

@Suppress("unused")
@Preview(name = "1 默认渠道", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun AdvancedOptionsPagePreviewDefault() {
    PreviewAdvancedOptionsPage(previewAdvancedOptionsState("默认渠道"))
}

@Suppress("unused")
@Preview(name = "2 镜像测速结果", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun AdvancedOptionsPagePreviewMirrors() {
    PreviewAdvancedOptionsPage(previewAdvancedOptionsState("镜像测速结果"))
}

@Suppress("unused")
@Preview(name = "3 测速中", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun AdvancedOptionsPagePreviewProbing() {
    PreviewAdvancedOptionsPage(previewAdvancedOptionsState("测速中"))
}

@Suppress("unused")
@Preview(name = "4 暗色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun AdvancedOptionsPagePreviewDark() {
    PreviewAdvancedOptionsPage(previewAdvancedOptionsState("镜像测速结果"), dark = true)
}

@Suppress("unused")
@Preview(name = "5 大字号 1.3", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun AdvancedOptionsPagePreviewLargeText() {
    PreviewAdvancedOptionsPage(previewAdvancedOptionsState("镜像测速结果"), textScale = 1.3f)
}
