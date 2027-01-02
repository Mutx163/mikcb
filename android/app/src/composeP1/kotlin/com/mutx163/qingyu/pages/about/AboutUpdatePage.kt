package com.mutx163.qingyu.pages.about

import android.animation.ValueAnimator
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuCardDefaults
import com.mutx163.qingyu.components.QingyuPageCardMargin
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.components.QingyuGlassIconButton
import com.mutx163.qingyu.components.QingyuLoadingInline
import com.mutx163.qingyu.components.QingyuLoadingProgressBar
import com.mutx163.qingyu.components.QingyuSectionTitle
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.infra.AppReleaseInfo
import com.mutx163.qingyu.infra.AppUpdateCheckResult
import com.mutx163.qingyu.infra.AppUpdateDownloadChannel
import com.mutx163.qingyu.infra.getEffectiveDownloadUrl
import com.mutx163.qingyu.infra.getSystemDownloaderUrl
import com.mutx163.qingyu.infra.releaseListUrlFor
import com.mutx163.qingyu.theme.QingyuTheme
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale

/** 下载进行时的 UI 快照（宿主每帧喂入）。 */
data class AboutUpdateDownloadUi(
    val downloadedBytes: Long,
    val totalBytes: Long?,
    val cancelling: Boolean = false,
)

/** 四态共用页头。列表从悬浮按钮下穿过，下载执行由 [AboutUpdateHostPage] 负责。 */
@Composable
fun AboutUpdatePage(
    onBack: () -> Unit,
    packageInfoAvailable: Boolean = false,
    checking: Boolean = true,
    result: AppUpdateCheckResult? = null,
    settings: AppUpdateSettings = AppUpdateSettings(),
    appName: String = "",
    download: AboutUpdateDownloadUi? = null,
    listState: LazyListState = rememberLazyListState(),
    onRefresh: () -> Unit = {},
    onOpenAdvancedOptions: () -> Unit = {},
    onOpenUrl: (String?) -> Unit = {},
    onInAppDownload: (url: String, expectedApkSha256: String?, fallbackUrl: String?) -> Unit = { _, _, _ -> },
    onSystemDownload: (url: String, expectedApkSha256: String?) -> Unit = { _, _ -> },
    onSystemDownloadUnavailable: () -> Unit = {},
    onCancelDownload: () -> Unit = {},
) {
    val phase = resolveAboutUpdatePagePhase(packageInfoAvailable, checking, result)
    val readyResult = result?.takeIf { it.hasRelease && phase != AboutUpdatePagePhase.CHECK_FAILED }
    val body = readyResult?.latestRelease?.body.orEmpty()
    val notes = remember(body) { buildReleaseNotesMarkdownBlocks(body, stripDeclaredHighlights = true) }
    val showPageTitle by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    val dark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val pageBackground = Color(QingyuTheme.scaffoldBackground(dark))
    val glowBackdrop = if (!LocalInspectionMode.current &&
        isRuntimeShaderSupported() && ValueAnimator.areAnimatorsEnabled()
    ) rememberLayerBackdrop(backgroundColor = pageBackground) else null
    QingyuPageScaffold(
        title = if (showPageTitle) AboutUpdatePageStrings.screenTitle else "",
        onBack = onBack,
        smallTopBar = true,
        background = {
            Box(
                Modifier.matchParentSize()
                    .then(if (glowBackdrop != null) Modifier.layerBackdrop(glowBackdrop) else Modifier)
                    .background(pageBackground),
            ) {
                AboutPageGlow(listState)
            }
        },
        actions = {
            if (phase != AboutUpdatePagePhase.CHECK_FAILED) {
                QingyuGlassIconButton(
                    onClick = onOpenAdvancedOptions,
                    contentDescription = AboutUpdatePageStrings.advancedOptionsTitle,
                    icon = MiuixIcons.Symbol.Tune.toImageVector(),
                )
            }
        },
    ) {
        Box(Modifier.fillMaxSize()) {
            QingyuPageList(
                innerPadding = innerPadding,
                state = listState,
                scrollBehavior = scrollBehavior,
                contentPadding = PaddingValues(bottom = AboutPageListBottomPadding),
                verticalArrangement = AboutPageListSpacing,
            ) {
                item(key = "stage") {
                    AboutUpdateStageContent(
                        appName = appName,
                        status = AboutUpdatePageStrings.statusLine(phase, result),
                        checking = phase == AboutUpdatePagePhase.CHECKING,
                        listState = listState,
                        backdrop = glowBackdrop,
                    )
                }
                if (phase == AboutUpdatePagePhase.CHECK_FAILED) {
                    item(key = "retry") {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            UpdatePillButton(
                                text = AboutUpdatePageStrings.retryAction,
                                onClick = onRefresh,
                                primary = true,
                            )
                            UpdatePillButton(
                                text = AboutUpdatePageStrings.advancedOptionsTitle,
                                onClick = onOpenAdvancedOptions,
                                primary = false,
                            )
                        }
                    }
                }
                if (readyResult == null) return@QingyuPageList
                item(key = "actions") {
                    AboutUpdateReadyActions(
                        result = readyResult,
                        enabled = !checking,
                        settings = settings,
                        onRefresh = onRefresh,
                        onOpenUrl = onOpenUrl,
                        onInAppDownload = onInAppDownload,
                        onSystemDownload = onSystemDownload,
                        onSystemDownloadUnavailable = onSystemDownloadUnavailable,
                    )
                }
                if (notes.isNotEmpty()) {
                    item(key = "notes") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            QingyuSectionTitle(text = AboutUpdatePageStrings.releaseNotesTitle)
                            NotesSection(notes, Modifier.padding(horizontal = QingyuPageCardMargin))
                        }
                    }
                }
            }

            DownloadProgressDialog(download = download, onCancel = onCancelDownload)
        }
    }
}

@Composable
private fun AboutUpdateStageContent(
    appName: String,
    status: String,
    checking: Boolean,
    listState: LazyListState,
    backdrop: LayerBackdrop?,
) {
    val colors = MiuixTheme.colorScheme
    val scrollProgress = {
        val header = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 }
        when {
            listState.firstVisibleItemIndex > 0 -> 1f
            header == null || header.size == 0 -> 0f
            else -> (listState.firstVisibleItemScrollOffset.toFloat() / header.size).coerceIn(0f, 1f)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 280.dp)
            .graphicsLayer { translationY = listState.firstVisibleItemScrollOffset.toFloat() }
            .padding(start = 16.dp, top = 34.dp, end = 16.dp, bottom = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(92.dp).graphicsLayer {
                val progress = ((scrollProgress() - 0.35f) / 0.15f).coerceIn(0f, 1f)
                alpha = 1f - progress
                scaleX = 1f - progress * 0.05f
                scaleY = scaleX
            },
        ) {
            AboutAppIconBadge(size = 92.dp)
            if (backdrop != null) {
                Spacer(
                    Modifier.matchParentSize()
                        .graphicsLayer { alpha = 0.14f }
                        .textureBlur(
                            backdrop = backdrop,
                            shape = RoundedCornerShape(26.dp),
                            colors = BlurDefaults.blurColors(),
                        ),
                )
            }
        }
        if (appName.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = appName,
                style = MiuixTheme.textStyles.title1
                    .shiftWeight(QingyuWeightDelta.MEDIUM)
                    .copy(letterSpacing = 0.08.em),
                color = colors.onBackground,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer {
                    val progress = ((scrollProgress() - 0.20f) / 0.15f).coerceIn(0f, 1f)
                    alpha = 1f - progress
                    scaleX = 1f - progress * 0.05f
                    scaleY = scaleX
                },
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .graphicsLayer {
                    val progress = ((scrollProgress() - 0.05f) / 0.15f).coerceIn(0f, 1f)
                    alpha = 1f - progress
                    scaleX = 1f - progress * 0.05f
                    scaleY = scaleX
                }
                .semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (checking) QingyuLoadingInline()
            Text(
                text = status,
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun UpdatePillButton(
    text: String,
    onClick: () -> Unit,
    primary: Boolean,
    modifier: Modifier = Modifier.fillMaxWidth(),
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        minHeight = if (primary) 50.dp else 42.dp,
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
        colors = if (primary) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors(),
        cornerRadius = if (primary) 25.dp else 21.dp,
    ) {
        val style = if (primary) MiuixTheme.textStyles.body1 else MiuixTheme.textStyles.body2
        Text(
            text = text,
            style = style.shiftWeight(QingyuWeightDelta.MEDIUM),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun AboutUpdateReadyActions(
    result: AppUpdateCheckResult,
    enabled: Boolean,
    settings: AppUpdateSettings,
    onRefresh: () -> Unit,
    onOpenUrl: (String?) -> Unit,
    onInAppDownload: (url: String, expectedApkSha256: String?, fallbackUrl: String?) -> Unit,
    onSystemDownload: (url: String, expectedApkSha256: String?) -> Unit,
    onSystemDownloadUnavailable: () -> Unit,
) {
    val release = result.latestRelease
    val channel = settings.downloadChannel
    val mirrorPrefix = resolveMirrorUrlPrefix(settings.mirrorPreset, settings.mirrorUrlPrefix)
    val effectiveUrl = getEffectiveDownloadUrl(release, channel, settings.downloadSource, mirrorPrefix)
    val primaryAction = resolveAboutUpdatePrimaryAction(
        isAndroid = true,
        downloadUrl = effectiveUrl,
        channel = channel,
    )
    val hasUpdate = result.hasUpdate
    val primaryLabel = when (primaryAction) {
        AboutUpdatePrimaryAction.OPEN_RELEASE_PAGE -> AboutUpdatePageStrings.openReleasePageAction
        AboutUpdatePrimaryAction.DOWNLOAD_IN_APP -> AboutUpdatePageStrings.downloadNowAction
        AboutUpdatePrimaryAction.OPEN_DOWNLOAD_LINK -> AboutUpdatePageStrings.openDownloadPageAction
    }
    val onPrimary: () -> Unit = {
        when (primaryAction) {
            AboutUpdatePrimaryAction.OPEN_RELEASE_PAGE -> onOpenUrl(release?.releaseUrl)
            AboutUpdatePrimaryAction.OPEN_DOWNLOAD_LINK -> onOpenUrl(effectiveUrl)
            AboutUpdatePrimaryAction.DOWNLOAD_IN_APP -> {
                if (settings.useSystemDownloader) {
                    val direct = getSystemDownloaderUrl(release, channel)
                    if (direct.isNullOrEmpty()) onSystemDownloadUnavailable() else onSystemDownload(direct, release?.expectedApkSha256)
                } else if (effectiveUrl != null) {
                    val fallback = if (channel == AppUpdateDownloadChannel.GITCODE) release?.downloadUrl else null
                    onInAppDownload(effectiveUrl, release?.expectedApkSha256, fallback)
                }
            }
        }
    }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
        if (hasUpdate) {
            Text(
                text = "${AboutUpdatePageStrings.updateAvailableHeadline} ${release?.version ?: AboutUpdatePageStrings.unreleasedLabel}",
                modifier = Modifier.fillMaxWidth(),
                style = MiuixTheme.textStyles.title3.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                color = MiuixTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(18.dp))
            UpdatePillButton(text = primaryLabel, onClick = onPrimary, primary = true, enabled = enabled)
            Spacer(Modifier.height(10.dp))
        }
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp).height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            UpdatePillButton(
                text = AboutUpdatePageStrings.retryAction,
                onClick = onRefresh,
                primary = false,
                enabled = enabled,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            if (!hasUpdate || primaryAction != AboutUpdatePrimaryAction.OPEN_RELEASE_PAGE) {
                UpdatePillButton(
                    text = AboutUpdatePageStrings.versionHistory,
                    onClick = { onOpenUrl(releaseListUrlFor(channel)) },
                    primary = false,
                    enabled = enabled,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun NotesSection(blocks: List<MdBlock>, modifier: Modifier) {
    QingyuCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = QingyuCardDefaults.SettingsGroupCorner,
        insideMargin = PaddingValues(0.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 14.dp),
        ) {
            ReleaseNotesMarkdownView(blocks, moduleColumn = true)
        }
    }
}

/** 下载进度弹窗：官方 `OverlayDialog` + D1 档 D 进度条（`QingyuLoadingProgressBar`）。
 *
 * 2026-11-08：原先是一条钉在页底的进度条，切页/滑一半都还挂在那里，不像系统行为；
 * 改成标准弹窗后：下载中弹、下完自动消失，不能点外面关（写盘还在继续），只能按“取消下载”。
 */
@Composable
private fun DownloadProgressDialog(download: AboutUpdateDownloadUi?, onCancel: () -> Unit) {
    var shown by remember { mutableStateOf(download) }
    if (download != null) shown = download
    val current = shown ?: return
    val colors = MiuixTheme.colorScheme
    val progress = resolveDownloadProgress(current.downloadedBytes, current.totalBytes)
    val fraction = progress.fraction?.toFloat()
    val title = when {
        current.cancelling -> AboutUpdatePageStrings.downloadCancelling
        progress.fraction != null ->
            AboutUpdatePageStrings.downloadingPercent(String.format(Locale.US, "%.1f", progress.fraction * 100))
        else -> AboutUpdatePageStrings.downloadingBytes(formatBytes(current.downloadedBytes))
    }

    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        show = download != null,
        // 16dp 口径见 ComposeSheetGuardTest S1D（官方默认 24dp 与本仓不一致）：
        insideMargin = DpSize(16.dp, 16.dp),
        title = title,
        onDismissRequest = {},
        // 下载弹窗继续使用独立窗口，避免依赖外层页面宿主。
        renderInRootScaffold = false,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 档 D（D1 统一）：文案在上（本弹窗的标题就是百分比/字节数），条不传高度走官方默认 6dp；
            // 进行中/完成 primary、底槽 secondaryContainer（发布版 `home_update_prompt.dart:642-646`）。
            QingyuLoadingProgressBar(
                progress = fraction,
                modifier = Modifier.fillMaxWidth(),
            )
            if (fraction == null && current.downloadedBytes > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = AboutUpdatePageStrings.mirrorUnknownSizeHint,
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceVariantSummary,
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    text = if (current.cancelling) {
                        AboutUpdatePageStrings.downloadCancelling
                    } else {
                        AboutUpdatePageStrings.cancelDownloadAction
                    },
                    onClick = onCancel,
                    enabled = download != null && !current.cancelling,
                )
            }
        }
    }
}

/** 预览用假数据：一版已发布的说明，格式与本仓 `docs/releases/v*.md` 一致（导语 + 分类分组）。 */
private fun previewUpdateRelease(): AppReleaseInfo = AppReleaseInfo(
    version = "3.2.0",
    title = "v3.2.0",
    body = """
        # v3.2.0

        > 本次重点：课程统计换上 12 枚立体勋章、返回手势和动画可自定义、问题报告支持复现录制

        ## 新增 · 2

        - 通用：返回手势与动画可自定义。在「设置 → 通用 → 返回与动效」分别开关预测性返回和横移返回，选择默认、缩放或无动画。
        - 问题报告：支持复现录制。从「诊断」或「问题反馈」开始录制，记录操作、页面变化和运行环境。点一下小旗，标记问题发生的时刻。

        ## 优化 · 2

        - 课程统计：换上 12 枚立体勋章。点开勋章可旋转、翻面，也能查看获得条件和当前进度。
        - 月视图：翻月与展开更方便。翻月箭头移到顶栏，整页左右滑动也能翻月。

        ## 修复 · 1

        - 问题报告：系统回收后可找回待保存报告。再次打开应用仍可继续保存。连续录制时，每份报告只附带本次截图。

        ## 未验

        返回手势和动画、截图小窗、异常退出报告、GitHub 提交和勋章翻面待真机验证。
    """.trimIndent(),
    releaseUrl = "https://github.com/Mutx163/mikcb/releases/tag/v3.2.0",
    downloadUrl = "https://github.com/Mutx163/mikcb/releases/download/v3.2.0/mikcb-3.2.0-arm64-v8a.apk",
    updatedAtMillis = 1794096000000L,
)

private fun previewUpdateResult(hasUpdate: Boolean): AppUpdateCheckResult = AppUpdateCheckResult(
    hasRelease = true,
    hasUpdate = hasUpdate,
    currentVersion = if (hasUpdate) "3.1.2" else "3.2.0",
    latestRelease = previewUpdateRelease(),
    message = if (hasUpdate) "update_available" else "already_latest",
)

/**
 * 渲染层会收到的全部输入组合（`packageInfoAvailable` 固定 true：预览里拿不到包信息时才走检查中）。
 *
 * 这五档就是 `AboutUpdateHostPage` 能传给 [AboutUpdatePage] 的全部形态：
 * 有更新 / 已是最新 / 检查中 / 检查失败 / 下载中。
 */
private data class PreviewAboutUpdateState(
    /** 只用来给预览命名，不参与渲染。 */
    val name: String,
    val checking: Boolean,
    val result: AppUpdateCheckResult?,
    val download: AboutUpdateDownloadUi? = null,
)

private val previewAboutUpdateStates: List<PreviewAboutUpdateState> = listOf(
    PreviewAboutUpdateState(
        name = "有更新",
        checking = false,
        result = previewUpdateResult(hasUpdate = true),
    ),
    PreviewAboutUpdateState(
        name = "已是最新",
        checking = false,
        result = previewUpdateResult(hasUpdate = false),
    ),
    PreviewAboutUpdateState(
        name = "检查中",
        checking = true,
        result = null,
    ),
    PreviewAboutUpdateState(
        name = "检查失败",
        checking = false,
        result = null,
    ),
    PreviewAboutUpdateState(
        name = "下载中",
        checking = false,
        result = previewUpdateResult(hasUpdate = true),
        download = AboutUpdateDownloadUi(
            downloadedBytes = 18_000_000L,
            totalBytes = 42_000_000L,
        ),
    ),
)

private fun previewAboutUpdateState(name: String): PreviewAboutUpdateState =
    previewAboutUpdateStates.first { it.name == name }

/** 一档预览的公共身体：数据状态 + 外观档位。 */
@Composable
private fun PreviewAboutUpdatePage(
    state: PreviewAboutUpdateState,
    dark: Boolean = false,
    textScale: Float = 1f,
) {
    QingyuPageTheme(isDark = dark, textScale = textScale) {
        AboutUpdatePage(
            onBack = {},
            packageInfoAvailable = true,
            checking = state.checking,
            result = state.result,
            settings = AppUpdateSettings(),
            appName = "轻屿课表",
            download = state.download,
        )
    }
}

// ── 单档：五态 × 亮色 ──────────────────────────────────────────────────────

@Suppress("unused")
@Preview(name = "1 有更新", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun AboutUpdatePagePreviewUpdate() {
    PreviewAboutUpdatePage(previewAboutUpdateState("有更新"))
}

@Suppress("unused")
@Preview(name = "2 已是最新", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun AboutUpdatePagePreviewLatest() {
    PreviewAboutUpdatePage(previewAboutUpdateState("已是最新"))
}

@Suppress("unused")
@Preview(name = "3 检查中", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun AboutUpdatePagePreviewChecking() {
    PreviewAboutUpdatePage(previewAboutUpdateState("检查中"))
}

@Suppress("unused")
@Preview(name = "4 检查失败", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun AboutUpdatePagePreviewFailed() {
    PreviewAboutUpdatePage(previewAboutUpdateState("检查失败"))
}

@Suppress("unused")
@Preview(name = "5 下载中", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun AboutUpdatePagePreviewDownloading() {
    PreviewAboutUpdatePage(previewAboutUpdateState("下载中"))
}

// ── 单档：外观两档（以「有更新」为基准）───────────────────────────────────

@Suppress("unused")
@Preview(name = "6 暗色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun AboutUpdatePagePreviewDark() {
    PreviewAboutUpdatePage(previewAboutUpdateState("有更新"), dark = true)
}

@Suppress("unused")
@Preview(name = "7 窄屏大字号 1.3", showBackground = true, widthDp = 320, heightDp = 900)
@Composable
private fun AboutUpdatePagePreviewLargeText() {
    PreviewAboutUpdatePage(previewAboutUpdateState("有更新"), textScale = 1.3f)
}
