package com.mutx163.qingyu.pages.about

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mutx163.qingyu.components.LocalQingyuBackButtonGlass
import com.mutx163.qingyu.components.QingyuBackIconButton
import com.mutx163.qingyu.components.QingyuBrandGlow
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuCardDefaults
import com.mutx163.qingyu.components.QingyuPageCardMargin
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.components.QingyuGlassIconButton
import com.mutx163.qingyu.components.QingyuLoadingProgressBar
import com.mutx163.qingyu.components.QingyuSectionTitle
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.rememberShellShouldShowBackButton
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.infra.AppReleaseInfo
import com.mutx163.qingyu.infra.AppUpdateCheckResult
import com.mutx163.qingyu.infra.AppUpdateDownloadChannel
import com.mutx163.qingyu.infra.getEffectiveDownloadUrl
import com.mutx163.qingyu.infra.getSystemDownloaderUrl
import com.mutx163.qingyu.infra.releaseListUrlFor
import com.mutx163.qingyu.theme.QingyuTheme
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Tune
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
    onRefresh: () -> Unit = {},
    onOpenAdvancedOptions: () -> Unit = {},
    onOpenUrl: (String?) -> Unit = {},
    onInAppDownload: (url: String, expectedApkSha256: String?, fallbackUrl: String?) -> Unit = { _, _, _ -> },
    onSystemDownload: (url: String, expectedApkSha256: String?) -> Unit = { _, _ -> },
    onSystemDownloadUnavailable: () -> Unit = {},
    onCancelDownload: () -> Unit = {},
) {
    val phase = resolveAboutUpdatePagePhase(packageInfoAvailable, checking, result)
    QingyuPageTheme {
        val dark = isSystemInDarkTheme()
        val pageBgColor = Color(QingyuTheme.scaffoldBackground(dark))
        // 与官方骨架同一顶栏渐隐刷（非实心色块，下沿柔和淡出到透明）。
        val bandBrush = remember(pageBgColor) { GlassTopAppBarDefaults.bandBrush(pageBgColor) }

        // 顶部悬浮钮总高度 = 状态栏高度 + 上 4dp + 钮 44dp + 下 4dp（与原流式 Row 高度逐像素一致）。
        // 把它作为列表的「内容顶部内边距」而不是「列表外的一行 Column」：
        // LazyColumn 视口因此从 y=0（状态栏背后）一直铺到底部，初始内容仍停在钮下方原位置，
        // 但向上滑时内容会真实穿过两颗玻璃钮、进入状态栏背后，被顶部 miuix bandBrush 柔和渐隐，
        // 不再在按钮下沿被列表外框硬切（用户 2026-12-29 反馈「顶上像有实心块挡住、穿不到状态栏」）。
        val topContentInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 52.dp
        val contentInsets = PaddingValues(
            top = topContentInset,
            bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(pageBgColor),
        ) {
            QingyuPageList(
                innerPadding = contentInsets,
                horizontalPadding = 0.dp,
                contentPadding = PaddingValues(bottom = AboutPageListBottomPadding),
                verticalArrangement = AboutPageListSpacing,
            ) {
                item(key = "stage") {
                    AboutUpdateStageContent(appName, AboutUpdatePageStrings.statusLine(phase, result))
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
                // 已是最新时重查保留说明，避免短暂清空列表。旧下载入口不随重查保留。
                val retainLatest = checking && result?.hasRelease == true && !result.hasUpdate
                if (phase != AboutUpdatePagePhase.READY && !retainLatest) return@QingyuPageList
                val current = result!!
                item(key = "actions") {
                    AboutUpdateReadyActions(
                        result = current,
                        enabled = !checking,
                        settings = settings,
                        onRefresh = onRefresh,
                        onOpenUrl = onOpenUrl,
                        onInAppDownload = onInAppDownload,
                        onSystemDownload = onSystemDownload,
                        onSystemDownloadUnavailable = onSystemDownloadUnavailable,
                    )
                }
                val body = current.latestRelease?.body
                if (!body.isNullOrBlank()) {
                    item(key = "notes") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            QingyuSectionTitle(text = AboutUpdatePageStrings.releaseNotesTitle)
                            NotesSection(body, Modifier.padding(horizontal = QingyuPageCardMargin))
                        }
                    }
                }
            }

            // 顶部官方 miuix bandBrush 渐隐带：盖在滚动内容之上、两颗玻璃钮之下（smootherstep 柔化过渡）。
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(topContentInset + GlassTopAppBarDefaults.BandOverhang)
                    .background(bandBrush),
            )

            // 悬浮在列表之上的两颗玻璃圆钮：位置、尺寸、配色与原先完全一致（内容可从底下穿过）。
            CompositionLocalProvider(LocalQingyuBackButtonGlass provides true) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(start = 8.dp, top = 4.dp, end = 8.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (rememberShellShouldShowBackButton()) {
                        QingyuBackIconButton(onBack = onBack)
                    } else {
                        Spacer(Modifier.size(44.dp))
                    }
                    QingyuGlassIconButton(
                        onClick = onOpenAdvancedOptions,
                        contentDescription = AboutUpdatePageStrings.advancedOptionsTitle,
                        icon = MiuixIcons.Symbol.Tune.toImageVector(),
                    )
                }
            }

            if (download != null) {
                DownloadProgressDialog(download = download, onCancel = onCancelDownload)
            }
        }
    }
}

@Composable
private fun AboutUpdateStageContent(appName: String, status: String) {
    val colors = MiuixTheme.colorScheme
    Box(modifier = Modifier.fillMaxWidth()) {
        QingyuBrandGlow(modifier = Modifier.matchParentSize(), visible = true)
        Column(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, top = 14.dp, end = 12.dp, bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AboutAppIconBadge(size = 84.dp)
            if (appName.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = appName,
                    style = MiuixTheme.textStyles.title2.shiftWeight(QingyuWeightDelta.MEDIUM),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(5.dp))
            Text(
                text = status,
                style = MiuixTheme.textStyles.body2,
                color = colors.onSurface.copy(alpha = 0.74f),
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
            val colors = MiuixTheme.colorScheme
            Text(
                text = buildAnnotatedString {
                    append(AboutUpdatePageStrings.updateAvailableHeadline)
                    append(" ")
                    withStyle(SpanStyle(color = colors.primary).shiftWeight(QingyuWeightDelta.SEMIBOLD)) {
                        append(release?.version ?: AboutUpdatePageStrings.unreleasedLabel)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                style = MiuixTheme.textStyles.title3.shiftWeight(QingyuWeightDelta.MEDIUM),
                color = colors.onSurface,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(26.dp))
            UpdatePillButton(text = primaryLabel, onClick = onPrimary, primary = true)
            Spacer(Modifier.height(10.dp))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            UpdatePillButton(
                text = AboutUpdatePageStrings.retryAction,
                onClick = onRefresh,
                primary = false,
                enabled = enabled,
                modifier = Modifier.weight(1f),
            )
            if (!hasUpdate || primaryAction != AboutUpdatePrimaryAction.OPEN_RELEASE_PAGE) {
                UpdatePillButton(
                    text = AboutUpdatePageStrings.versionHistory,
                    onClick = { onOpenUrl(releaseListUrlFor(channel)) },
                    primary = false,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun NotesSection(body: String, modifier: Modifier) {
    val digest = remember(body) { buildReleaseNotesDigest(body) }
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
            NotesBodyContent(body = body, digest = digest)
        }
    }
}

@Composable
private fun NotesBodyContent(body: String, digest: ReleaseNotesDigest) {
    if (digest.isEmpty) {
        val blocks = remember(body) { buildReleaseNotesMarkdownBlocks(body, stripVersionHeading = true) }
        if (blocks.isNotEmpty()) {
            ReleaseNotesMarkdownView(blocks)
            return
        }
        Text(
            text = AboutUpdatePageStrings.noUpdateHint,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            lineHeight = 20.sp,
        )
        return
    }
    ReleaseNotesGroupedEntries(digest, showBullets = true)
}

/** 下载进度弹窗：官方 `OverlayDialog` + D1 档 D 进度条（`QingyuLoadingProgressBar`）。
 *
 * 2026-11-08：原先是一条钉在页底的进度条，切页/滑一半都还挂在那里，不像系统行为；
 * 改成标准弹窗后：下载中弹、下完自动消失，不能点外面关（写盘还在继续），只能按“取消下载”。
 */
@Composable
private fun DownloadProgressDialog(download: AboutUpdateDownloadUi, onCancel: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val progress = resolveDownloadProgress(download.downloadedBytes, download.totalBytes)
    val fraction = progress.fraction?.toFloat()
    val title = when {
        download.cancelling -> AboutUpdatePageStrings.downloadCancelling
        progress.fraction != null ->
            AboutUpdatePageStrings.downloadingPercent(String.format(Locale.US, "%.1f", progress.fraction * 100))
        else -> AboutUpdatePageStrings.downloadingBytes(formatBytes(download.downloadedBytes))
    }

    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        show = true,
        // 16dp 口径见 ComposeSheetGuardTest S1D（官方默认 24dp 与本仓不一致）：
        insideMargin = DpSize(16.dp, 16.dp),
        title = title,
        onDismissRequest = {},
        // 本页不走页面骨架，没有根 Scaffold 可挂；直接投到自己的窗口里。
        renderInRootScaffold = false,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 档 D（D1 统一）：文案在上（本弹窗的标题就是百分比/字节数），条不传高度走官方默认 6dp；
            // 进行中/完成 primary、底槽 secondaryContainer（发布版 `home_update_prompt.dart:642-646`）。
            QingyuLoadingProgressBar(
                progress = fraction,
                modifier = Modifier.fillMaxWidth(),
            )
            if (fraction == null && download.downloadedBytes > 0) {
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
                    text = if (download.cancelling) {
                        AboutUpdatePageStrings.downloadCancelling
                    } else {
                        AboutUpdatePageStrings.cancelDownloadAction
                    },
                    onClick = onCancel,
                    enabled = !download.cancelling,
                )
            }
        }
    }
}

/** 预览用假数据：一版已发布的说明，格式与本仓 `docs/releases/v*.md` 一致（导语 + 分类分组）。 */
private fun previewUpdateRelease(): AppReleaseInfo = AppReleaseInfo(
    version = "2.1.5",
    title = "周视图可拖动调课",
    body = """
        # v2.1.5

        > 本次重点：周视图可拖动调课、导入自动识别表头、小组件刷新提速

        ## 新增 · 2

        - 周视图长按课表格子即可拖动换课，松手后按周次补到对应星期
        - 课程详情支持直接改上课地点，不必再回编辑页

        ## 优化 · 1

        - 桌面小组件刷新从约 800ms 降到约 480ms
    """.trimIndent(),
    releaseUrl = "https://github.com/Mutx163/mikcb/releases/tag/v2.1.5",
    downloadUrl = "https://github.com/Mutx163/mikcb/releases/download/v2.1.5/app-release.apk",
    updatedAtMillis = 1794096000000L,
)

private fun previewUpdateResult(hasUpdate: Boolean): AppUpdateCheckResult = AppUpdateCheckResult(
    hasRelease = true,
    hasUpdate = hasUpdate,
    currentVersion = if (hasUpdate) "2.1.4.1" else "2.1.5",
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
@Preview(name = "7 大字号 1.3", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun AboutUpdatePagePreviewLargeText() {
    PreviewAboutUpdatePage(previewAboutUpdateState("有更新"), textScale = 1.3f)
}
