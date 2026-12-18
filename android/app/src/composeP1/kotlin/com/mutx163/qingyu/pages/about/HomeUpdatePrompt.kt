package com.mutx163.qingyu.pages.about

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.components.QingyuLoadingProgressBar
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.infra.AppReleaseInfo
import com.mutx163.qingyu.infra.AppUpdateDownloadChannel
import com.mutx163.qingyu.infra.getEffectiveDownloadUrl
import com.mutx163.qingyu.infra.getSystemDownloaderUrl
import com.mutx163.qingyu.infra.recordingEnabledFromPrefs
import com.mutx163.qingyu.infra.releaseListUrlFor
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog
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
    val progress = download?.let { resolveDownloadProgress(it.downloadedBytes, it.totalBytes) }
    val fraction = progress?.fraction
    val progressLabel = when {
        download?.cancelling == true -> AboutUpdatePageStrings.downloadCancelling
        systemBusy && downloadHandle.queued -> AboutUpdatePageStrings.systemDownloaderQueued
        fraction != null ->
            AboutUpdatePageStrings.downloadingPercent(
                String.format(Locale.US, "%.1f", fraction * 100),
            )

        download != null -> AboutUpdatePageStrings.downloadingBytes(formatBytes(download.downloadedBytes))
        systemBusy -> AboutUpdatePageStrings.systemDownloaderQueued
        else -> null
    }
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
        insideMargin = DpSize(16.dp, 16.dp),
        title = AboutUpdatePageStrings.updateAvailableHeadline,
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (!releaseTitleRepeatsVersion(release.title, release.version)) {
                Text(
                    text = release.title,
                    style = MiuixTheme.textStyles.title4,
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
                Spacer(Modifier.height(6.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = currentVersion,
                    style = MiuixTheme.textStyles.body2,
                    color = colors.onSurfaceSecondary,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "→",
                    style = MiuixTheme.textStyles.body2,
                    color = colors.onSurfaceVariantSummary,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = release.version,
                    style = MiuixTheme.textStyles.body2.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                    color = colors.primary,
                )
            }
            Spacer(Modifier.height(14.dp))
            val notesMaxHeight = (LocalConfiguration.current.screenHeightDp.dp * 0.45f)
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = notesMaxHeight)
                    .scrollEndHaptic(),
                contentPadding = PaddingValues(bottom = 4.dp),
            ) {
                if (digest.isEmpty) {
                    item {
                        Text(
                            text = AboutUpdatePageStrings.updateAvailableHint,
                            style = MiuixTheme.textStyles.body2,
                            color = colors.onSurfaceSecondary,
                        )
                    }
                } else {
                    items(highlights) { highlight ->
                        ReleaseNotesHighlightRow(highlight, useLabelChip = true)
                    }
                    if (digest.entries.isNotEmpty()) {
                        item {
                            ReleaseNotesExpandToggle(
                                expanded = expanded,
                                revealsHiddenEntries = digest.total > highlights.size,
                                total = digest.total,
                                onToggle = { expanded = !expanded },
                            )
                        }
                        if (expanded) {
                            item { ReleaseNotesGroupedEntries(digest) }
                        }
                    }
                }
            }
            if (download != null) {
                Spacer(Modifier.height(14.dp))
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = progressLabel.orEmpty(),
                        style = MiuixTheme.textStyles.body2,
                        color = colors.onSurfaceSecondary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    QingyuLoadingProgressBar(
                        progress = fraction?.toFloat(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            when {
                inAppBusy -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        TextButton(
                            text = if (download?.cancelling == true) {
                                AboutUpdatePageStrings.downloadCancelling
                            } else {
                                AboutUpdatePageStrings.cancelDownloadAction
                            },
                            onClick = { downloadHandle.cancel() },
                            enabled = download?.cancelling != true,
                        )
                    }
                }

                systemBusy -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        TextButton(
                            text = AboutUpdatePageStrings.dismissDialogAction,
                            onClick = onDismiss,
                        )
                    }
                }

                outcome == UpdateDownloadOutcome.COMPLETE -> {
                    Text(
                        text = AboutUpdatePageStrings.installReady,
                        style = MiuixTheme.textStyles.body2,
                        color = colors.primary,
                        textAlign = TextAlign.Center,
                    )
                }

                outcome == UpdateDownloadOutcome.FAILED || outcome == UpdateDownloadOutcome.CANCELLED -> {
                    Text(
                        text = downloadHandle.failureMessage
                            ?: AboutUpdatePageStrings.downloadCancelled,
                        style = MiuixTheme.textStyles.body2,
                        color = if (outcome == UpdateDownloadOutcome.FAILED) colors.error else colors.onSurfaceSecondary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(
                            text = AboutUpdatePageStrings.dismissDialogAction,
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = onDownload,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) {
                            Text(AboutUpdatePageStrings.continueDownloadAction)
                        }
                    }
                }

                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(
                            text = AboutUpdatePageStrings.viewReleaseAction,
                            onClick = {
                                onOpenUrl(releaseListUrlFor(channel))
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = onDownload,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) {
                            Text(primaryLabel)
                        }
                    }
                }
            }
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
