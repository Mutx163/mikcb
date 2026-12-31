package com.mutx163.qingyu.pages.about

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.components.QingyuBrandGlow
import com.mutx163.qingyu.core.QingyuAdaptiveRules
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuCardDefaults
import com.mutx163.qingyu.components.QingyuLoadingProgressBar
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.infra.AppReleaseInfo
import com.mutx163.qingyu.infra.AppUpdateDownloadChannel
import com.mutx163.qingyu.infra.getEffectiveDownloadUrl
import com.mutx163.qingyu.infra.getSystemDownloaderUrl
import com.mutx163.qingyu.infra.recordingEnabledFromPrefs
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import com.mutx163.qingyu.theme.QingyuIconColors
import com.mutx163.qingyu.theme.QingyuTheme
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/**
 * 首页更新弹窗的**宿主**：检查结果、设置、下载执行器都在这里接好，页面只画。
 *
 * 与旧 Flutter `showHomeUpdatePrompt`（`lib/widgets/home_update_prompt.dart`）对齐：
 * - 只在首页可见、有真实 release、且「弹窗提醒」开着时出现；
 * - 一次运行里同一个版本最多弹一次（关掉后只留「更多」红点 / 「更新」角标）；
 * - 弹窗里给本次更新重点，可展开完整条目；
 * - 「立即下载」走与版本更新页完全相同的下载执行器（应用内 / 系统下载器两条路）。
 *
 * 首页红点/角标仍由 [rememberHomeUpdateAvailability] 负责，这里只消费同一份检查结果，
 * 不再发起第二次网络请求。
 */
@Composable
fun HomeUpdatePromptHost(
    state: HomeUpdateState,
    enabled: Boolean = true,
    homeActive: Boolean = true,
    onOpenPage: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val appSnackbar = LocalAppSnackbar.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { TimetableStore(PrefsKeyValueStore(context)) }
    // 检查结果到达 / 首页重新可见时重读设置：「弹窗提醒」可能刚被用户改过。
    val settings = remember(state.result, homeActive) {
        AppUpdateSettings.fromJson(store.loadSettingsJson())
    }
    var dismissedVersion by remember { mutableStateOf<String?>(null) }
    var loggingEnabled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        loggingEnabled = withContext(Dispatchers.IO) {
            val prefs = context.getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
            recordingEnabledFromPrefs(
                settingsJson = prefs.getString("flutter.timetable_settings", null),
                profilesJson = prefs.getString("flutter.timetable_profiles", null),
                activeProfileId = prefs.getString("flutter.active_timetable_profile_id", null),
            )
        }
    }
    val release = state.result?.latestRelease
    val show = shouldShowHomeUpdatePrompt(
        enabled = enabled,
        homeActive = homeActive,
        promptEnabled = settings.promptEnabled,
        hasUpdate = state.hasUpdate,
        releaseVersion = release?.version,
        dismissedVersion = dismissedVersion,
    )
    val downloadHandle = remember(context, scope) {
        UpdateDownloadHandle(
            context = context,
            scope = scope,
            // 每次开始下载现读设置：镜像前缀 / 系统下载器选项可能刚被改过；
            // 用闭包读盘也避免 remembers 住旧快照。
            settingsProvider = { AppUpdateSettings.fromJson(store.loadSettingsJson()) },
            appendLog = { level, category, message ->
                if (loggingEnabled) {
                    AppLogStore.append(level = level, category = category, message = message)
                }
            },
            toast = { message -> appSnackbar.show(message) },
        )
    }
    if (release == null) return
    LaunchedEffect(release.version) { downloadHandle.reset() }

    HomeUpdatePromptDialog(
        show = show,
        release = release,
        currentVersion = state.result.currentVersion,
        settings = settings,
        downloadHandle = downloadHandle,
        onDismiss = { dismissedVersion = release.version },
        onOpenPage = onOpenPage,
        onOpenUrl = { url -> openUpdateUrl(context, url) },
        onSystemDownloaderUnavailable = {
            appSnackbar.show(AboutUpdatePageStrings.systemDownloaderFailed)
        },
    )
}

@Composable
private fun HomeUpdatePromptDialog(
    show: Boolean,
    release: AppReleaseInfo,
    currentVersion: String,
    settings: AppUpdateSettings,
    downloadHandle: UpdateDownloadHandle,
    onDismiss: () -> Unit,
    onOpenPage: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onSystemDownloaderUnavailable: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val body = release.body.orEmpty()
    val digest = remember(body) { buildReleaseNotesDigest(body) }
    val highlights = remember(digest) { highlightsWithLabels(digest) }
    var expanded by remember(digest) { mutableStateOf(false) }
    val download = downloadHandle.ui
    val outcome = downloadHandle.outcome
    val channel = settings.downloadChannel
    val mirrorPrefix = resolveMirrorUrlPrefix(settings.mirrorPreset, settings.mirrorUrlPrefix)
    val effectiveUrl = remember(release, channel, settings.downloadSource, mirrorPrefix) {
        getEffectiveDownloadUrl(release, channel, settings.downloadSource, mirrorPrefix)
    }
    val primaryAction = resolveAboutUpdatePrimaryAction(
        isAndroid = true,
        downloadUrl = effectiveUrl,
        channel = channel,
    )
    val primaryLabel = when (primaryAction) {
        AboutUpdatePrimaryAction.OPEN_RELEASE_PAGE -> AboutUpdatePageStrings.openReleasePageAction
        AboutUpdatePrimaryAction.DOWNLOAD_IN_APP -> AboutUpdatePageStrings.downloadNowAction
        AboutUpdatePrimaryAction.OPEN_DOWNLOAD_LINK -> AboutUpdatePageStrings.openDownloadPageAction
    }
    val inAppBusy = downloadHandle.mode == UpdateDownloadMode.IN_APP
    val systemBusy = downloadHandle.mode == UpdateDownloadMode.SYSTEM
    val downloadActive = download != null || inAppBusy
    val progress = download?.let { resolveDownloadProgress(it.downloadedBytes, it.totalBytes) }
    val fraction = progress?.fraction
    val downloadTitle = when {
        download?.cancelling == true -> AboutUpdatePageStrings.downloadCancelling
        fraction != null -> AboutUpdatePageStrings.downloadingPercent(
            String.format(Locale.US, "%.1f", fraction * 100),
        )

        download != null -> AboutUpdatePageStrings.downloadingBytes(formatBytes(download.downloadedBytes))
        else -> AboutUpdatePageStrings.systemDownloaderQueued
    }
    val downloadSizeSummary = download?.let {
        formatDownloadSizeSummary(it.downloadedBytes, it.totalBytes)
    }.orEmpty()
    val onDownload = {
        when (primaryAction) {
            AboutUpdatePrimaryAction.OPEN_RELEASE_PAGE -> {
                onOpenUrl(release.releaseUrl)
                onDismiss()
            }

            AboutUpdatePrimaryAction.OPEN_DOWNLOAD_LINK -> {
                effectiveUrl?.let(onOpenUrl)
                onDismiss()
            }

            AboutUpdatePrimaryAction.DOWNLOAD_IN_APP -> {
                if (settings.useSystemDownloader) {
                    val direct = getSystemDownloaderUrl(release, channel)
                    if (direct.isNullOrEmpty()) onSystemDownloaderUnavailable() else {
                        downloadHandle.startSystemDownload(direct, release.expectedApkSha256)
                    }
                } else if (effectiveUrl != null) {
                    val fallback = if (channel == AppUpdateDownloadChannel.GITCODE) {
                        release.downloadUrl
                    } else {
                        null
                    }
                    downloadHandle.startInAppDownload(effectiveUrl, release.expectedApkSha256, fallback)
                }
            }
        }
    }

    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        show = show,
        // S1D 横 16 口径；竖向 20dp 比官方 24 略紧，给图标块与摘要卡留出上方空间。
        insideMargin = DpSize(16.dp, 20.dp),
        outsideMargin = DpSize(20.dp, 12.dp),
        largeScreen = true,
        title = null,
        // 应用内下载中不能只点外部关掉（写盘不能中断），保持窗内取消入口；
        // 系统下载器已交给系统后台，允许随手关窗（提示文案已说明去系统通知看进度）。
        cornerRadius = 32.dp,
        onDismissRequest = if (inAppBusy) ({}) else onDismiss,
    ) {
        // 流光铺满整个弹窗面板（外扩进弹窗内边距并按面板超椭圆裁切），前景仍走 16/20dp 内边距。
        Box(modifier = Modifier.fillMaxWidth()) {
            DialogAuroraBackground()
            Column(modifier = Modifier.fillMaxWidth()) {
            val height = LocalConfiguration.current.screenHeightDp.dp
            val shortWindow = height.value < QingyuAdaptiveRules.SHORT_WINDOW_MAX_HEIGHT_DP *
                LocalDensity.current.fontScale.coerceAtLeast(1f)
            val hero: @Composable () -> Unit = {
                HomeUpdateHero(
                    currentVersion = currentVersion,
                    release = release,
                    downloading = inAppBusy,
                    onDismiss = onDismiss,
                )
                Spacer(Modifier.height(16.dp))
            }
            if (!shortWindow) hero()

            // 操作行先测量。矮窗把版本信息一起滚走，给下载、取消和查看详情留位置。
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = if (shortWindow) height else height * 0.34f)
                    .scrollEndHaptic(),
                contentPadding = PaddingValues(bottom = 2.dp),
            ) {
                if (shortWindow) item("version") { hero() }
                when {
                    downloadActive && download != null -> item("progress") {
                        DownloadProgressCard(
                            title = downloadTitle,
                            sizeSummary = downloadSizeSummary,
                            fraction = fraction,
                        )
                    }

                    systemBusy -> item("system_queued") {
                        InfoPanel(text = AboutUpdatePageStrings.systemDownloaderQueued)
                    }

                    digest.isEmpty -> item("hint") {
                        InfoPanel(text = AboutUpdatePageStrings.updateAvailableHint)
                    }

                    else -> {
                        item("highlights_title") {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = AboutUpdatePageStrings.highlightsTitle,
                                style = MiuixTheme.textStyles.footnote1.shiftWeight(QingyuWeightDelta.MEDIUM),
                                color = colors.onSurfaceVariantSummary,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        item("highlights_card") {
                            HighlightsCard(highlights = highlights)
                        }
                        if (digest.total > highlights.size) {
                            item("expand_toggle") {
                                PromptExpandToggle(
                                    expanded = expanded,
                                    total = digest.total,
                                    onToggle = { expanded = !expanded },
                                )
                            }
                            if (expanded) {
                                item("all_entries") {
                                    AllEntriesPanel(digest = digest)
                                }
                            }
                        }
                    }
                }
            }

            if (outcome == UpdateDownloadOutcome.FAILED || outcome == UpdateDownloadOutcome.CANCELLED) {
                Spacer(Modifier.height(10.dp))
                val failed = outcome == UpdateDownloadOutcome.FAILED
                Text(
                    text = downloadHandle.failureMessage
                        ?: AboutUpdatePageStrings.downloadCancelled,
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (failed) colors.error else colors.onSurfaceSecondary,
                )
            }
            if (outcome == UpdateDownloadOutcome.COMPLETE) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = AboutUpdatePageStrings.installReady,
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.primary,
                )
            }

            Spacer(Modifier.height(16.dp))
            when {
                inAppBusy -> {
                    UpdateActionButton(
                        text = if (download?.cancelling == true) {
                            AboutUpdatePageStrings.downloadCancelling
                        } else {
                            AboutUpdatePageStrings.cancelDownloadAction
                        },
                        onClick = { downloadHandle.cancel() },
                        primary = false,
                        enabled = download?.cancelling != true,
                    )
                }

                systemBusy -> {
                    UpdateActionButton(
                        text = AboutUpdatePageStrings.laterAction,
                        onClick = onDismiss,
                        primary = false,
                    )
                }

                outcome == UpdateDownloadOutcome.COMPLETE -> {
                    UpdateActionButton(
                        text = AboutUpdatePageStrings.gotItAction,
                        onClick = onDismiss,
                        primary = true,
                    )
                }

                outcome == UpdateDownloadOutcome.FAILED || outcome == UpdateDownloadOutcome.CANCELLED -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            UpdateActionButton(
                                text = AboutUpdatePageStrings.laterAction,
                                onClick = onDismiss,
                                primary = false,
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            UpdateActionButton(
                                text = AboutUpdatePageStrings.continueDownloadAction,
                                onClick = onDownload,
                                primary = true,
                            )
                        }
                    }
                }

                else -> {
                    UpdateActionButton(
                        text = primaryLabel,
                        onClick = onDownload,
                        primary = true,
                        icon = if (primaryAction == AboutUpdatePrimaryAction.DOWNLOAD_IN_APP) {
                            MiuixIcons.Symbol.Download.toImageVector()
                        } else {
                            null
                        },
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            UpdateActionButton(
                                text = AboutUpdatePageStrings.laterAction,
                                onClick = onDismiss,
                                primary = false,
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            UpdateActionButton(
                                text = AboutUpdatePageStrings.viewDetailsAction,
                                onClick = {
                                    onDismiss()
                                    onOpenPage("a.update")
                                },
                                primary = false,
                            )
                        }
                    }
                }
                }
            }
        }
    }
}

/**
 * 整窗流光背景：与关于页 / 欢迎页同一份 [QingyuBrandGlow] 全页参数铺满整块面板，
 * 叠一层从上到下渐浓的面板底色薄纱，保证底部按钮与文字在玻璃模糊层上依然清晰。
 */
@Composable
private fun BoxScope.DialogAuroraBackground() {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .matchParentSize()
            .layout { measurable, constraints ->
                // 外扩进弹窗的 16×20dp 内边距里，让子盒尺寸正好等于整块面板。
                val dx = 16.dp.roundToPx()
                val dy = 20.dp.roundToPx()
                val placeable = measurable.measure(
                    constraints.copy(
                        minWidth = constraints.minWidth + dx * 2,
                        maxWidth = constraints.minWidth + dx * 2,
                        minHeight = constraints.minHeight + dy * 2,
                        maxHeight = constraints.minHeight + dy * 2,
                    ),
                )
                layout(constraints.minWidth, constraints.minHeight) {
                    placeable.placeRelative(-dx, -dy)
                }
            },
    ) {
        Box(modifier = Modifier.fillMaxSize().squircleClip(cornerRadius = 32.dp)) {
            QingyuBrandGlow(
                modifier = Modifier.fillMaxSize(),
                visible = true,
                fullPage = true,
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to colors.background.copy(alpha = 0.08f),
                                0.42f to colors.background.copy(alpha = 0.32f),
                                1f to colors.background.copy(alpha = 0.68f),
                            ),
                        ),
                    ),
            )
        }
    }
}

/** 头部：轻屿图标 + 版本号主标题 + 「旧 → 新」版本胶囊 + 右上角关闭（流光背景由整窗提供）。 */
@Composable
private fun HomeUpdateHero(
    currentVersion: String,
    release: AppReleaseInfo,
    downloading: Boolean,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Box(modifier = Modifier.fillMaxWidth()) {

        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AboutAppIconBadge(size = 56.dp)
            Spacer(Modifier.height(10.dp))
            Text(
                text = "v${release.version}",
                style = MiuixTheme.textStyles.title2.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!releaseTitleRepeatsVersion(release.title, release.version)) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = release.title,
                    style = MiuixTheme.textStyles.body2,
                    color = colors.onSurfaceSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .squircleSurface(color = colors.secondaryVariant, cornerRadius = 12.dp)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "v$currentVersion",
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceSecondary,
                )
                Text(
                    text = "  →  ",
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceVariantSummary,
                )
                Text(
                    text = "v${release.version}",
                    style = MiuixTheme.textStyles.footnote1.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                    color = colors.primary,
                )
            }
        }
        if (!downloading) {
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.TopEnd),
                minWidth = 36.dp,
                minHeight = 36.dp,
                backgroundColor = colors.onBackground.copy(alpha = 0.06f),
            ) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Close1.toImageVector(),
                    contentDescription = AboutUpdatePageStrings.closeAction,
                    tint = colors.onSurfaceSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun DownloadProgressCard(title: String, sizeSummary: String, fraction: Double?) {
    val colors = MiuixTheme.colorScheme
    QingyuCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = QingyuCardDefaults.SettingsGroupCorner,
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
    ) {
        Text(
            text = title,
            style = MiuixTheme.textStyles.body2.shiftWeight(QingyuWeightDelta.MEDIUM),
            color = colors.onSurface,
        )
        if (fraction != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = sizeSummary,
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceSecondary,
            )
        }
        Spacer(Modifier.height(12.dp))
        QingyuLoadingProgressBar(
            progress = fraction?.toFloat(),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun InfoPanel(text: String) {
    QingyuCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = QingyuCardDefaults.SettingsGroupCorner,
        insideMargin = PaddingValues(16.dp),
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceSecondary,
        )
    }
}

@Composable
private fun HighlightsCard(highlights: List<ReleaseChangeEntry>) {
    QingyuCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = QingyuCardDefaults.SettingsGroupCorner,
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
    ) {
        highlights.forEachIndexed { index, highlight ->
            PromptHighlightRow(highlight)
            if (index < highlights.lastIndex) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 48.dp)
                        .height(0.5.dp)
                        .background(MiuixTheme.colorScheme.dividerLine),
                )
            }
        }
    }
}

/** 弹窗内的重点行：分类标签固定在 38dp 栏，标题最多两行；分类色与全站摘要件同口径。 */
@Composable
private fun PromptHighlightRow(entry: ReleaseChangeEntry) {
    val colors = MiuixTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    val accent = when (entry.kind) {
        ReleaseChangeKind.ADDED -> colors.primary
        ReleaseChangeKind.IMPROVED -> Color(QingyuTheme.success(dark = isDark))
        ReleaseChangeKind.FIXED -> Color(QingyuIconColors.ORANGE)
        ReleaseChangeKind.REMOVED -> colors.error
        ReleaseChangeKind.OTHER -> colors.onSurfaceSecondary
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(modifier = Modifier.width(38.dp)) {
            if (entry.label.isNotEmpty()) {
                Text(
                    text = entry.label,
                    style = MiuixTheme.textStyles.footnote2.shiftWeight(QingyuWeightDelta.MEDIUM),
                    color = accent,
                    maxLines = 1,
                    modifier = Modifier
                        .squircleSurface(
                            color = accent.copy(alpha = if (isDark) 0.2f else 0.12f),
                            cornerRadius = 6.dp,
                        )
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = entry.headline,
            style = MiuixTheme.textStyles.body2,
            color = colors.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/** 「查看全部 N 项 / 收起」：36dp 官方 TextButton 行，左对齐到卡内边距，文案走既有 ARB 键。 */
@Composable
private fun PromptExpandToggle(expanded: Boolean, total: Int, onToggle: () -> Unit) {
    val primary = MiuixTheme.colorScheme.primary
    Button(
        onClick = onToggle,
        modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
        minHeight = 36.dp,
        cornerRadius = 12.dp,
        insideMargin = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
        colors = ButtonDefaults.buttonColors(
            color = primary.copy(alpha = 0.08f),
            contentColor = primary,
        ),
    ) {
        Text(
            text = if (expanded) {
                AboutUpdatePageStrings.collapseAction
            } else {
                AboutUpdatePageStrings.viewAllAction(total)
            },
            style = MiuixTheme.textStyles.footnote1.shiftWeight(QingyuWeightDelta.MEDIUM),
        )
        Spacer(Modifier.width(3.dp))
        Icon(
            imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
            contentDescription = null,
            tint = primary,
            modifier = Modifier
                .size(13.dp)
                .rotate(if (expanded) -90f else 90f),
        )
    }
}

/** 展开态：按分类分组的完整条目卡（复用 ReleaseDigestViews 的共享分组行，不另写一套）。 */
@Composable
private fun AllEntriesPanel(digest: ReleaseNotesDigest) {
    val colors = MiuixTheme.colorScheme
    QingyuCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = QingyuCardDefaults.SettingsGroupCorner,
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    ) {
        var isFirstGroup = true
        for (kind in releaseNotesGroupOrder) {
            val group = digest.entries.filter { it.kind == kind }
            if (group.isEmpty()) continue
            if (!isFirstGroup) Spacer(Modifier.height(12.dp))
            isFirstGroup = false
            val label = group.firstOrNull { it.label.isNotEmpty() }?.label
            if (label != null) {
                Text(
                    text = "$label · ${group.size}",
                    style = MiuixTheme.textStyles.footnote1.shiftWeight(QingyuWeightDelta.MEDIUM),
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
                )
            }
            for (entry in group) {
                Text(
                    text = entry.text,
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceSecondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, bottom = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun UpdateActionButton(
    text: String,
    onClick: () -> Unit,
    primary: Boolean,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val modifier = Modifier.fillMaxWidth()
    if (primary) {
        Button(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            minHeight = 46.dp,
            cornerRadius = 16.dp,
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            colors = ButtonDefaults.buttonColorsPrimary(),
        ) {
            if (icon != null) {
                Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = MiuixTheme.textStyles.body1.shiftWeight(QingyuWeightDelta.MEDIUM),
            )
        }
    } else {
        Button(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            minHeight = 44.dp,
            cornerRadius = 16.dp,
            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            colors = ButtonDefaults.buttonColors(),
        ) {
            Text(
                text = text,
                style = MiuixTheme.textStyles.body2.shiftWeight(QingyuWeightDelta.MEDIUM),
            )
        }
    }
}

private fun openUpdateUrl(context: Context, url: String) {
    val trimmed = url.trim()
    if (trimmed.isEmpty()) return
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(trimmed))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

@Preview(name = "Home update prompt", showBackground = true, widthDp = 400, heightDp = 860)
@Composable
private fun PreviewHomeUpdatePrompt() {
    QingyuPageTheme(isDark = false) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 820.dp)
                .background(MiuixTheme.colorScheme.background)
                .padding(top = 24.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            HomeUpdateHero(
                currentVersion = "3.1.1",
                release = AppReleaseInfo(
                    version = "3.1.2",
                    title = "v3.1.2",
                    body = "",
                    releaseUrl = "",
                    downloadUrl = null,
                ),
                downloading = false,
                onDismiss = {},
            )
        }
    }
}
