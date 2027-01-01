package com.mutx163.qingyu.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.mutx163.qingyu.BuildConfig
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuSheet
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.infra.DiagnosticsLogLevel
import com.mutx163.qingyu.infra.ReportActionTrail
import com.mutx163.qingyu.platform.IcsShareResultReceiver
import com.mutx163.qingyu.pages.diagnostics.DiagnosticsStrings
import com.mutx163.qingyu.pages.diagnostics.ProblemReportBundle
import com.mutx163.qingyu.platform.ReportSceneMonitor
import com.mutx163.qingyu.pages.settings.SettingsStringsExt3
import com.mutx163.qingyu.pages.diagnostics.ProblemReportSheet
import com.mutx163.qingyu.pages.diagnostics.ReportSubmitUiState
import com.mutx163.qingyu.pages.diagnostics.ReportEnvironment
import com.mutx163.qingyu.pages.diagnostics.ReportRecording
import com.mutx163.qingyu.pages.diagnostics.githubIssueDraftUrl
import com.mutx163.qingyu.pages.feedback.FeedbackContact
import com.mutx163.qingyu.pages.diagnostics.GitHubIssueSubmitter
import com.mutx163.qingyu.platform.GitHubIssueApi
import com.mutx163.qingyu.platform.GitHubTokenStore
import com.mutx163.qingyu.platform.ReportScreenshotStore
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val LocalProblemReportSave = compositionLocalOf<((ProblemReportBundle) -> Unit)?> { null }

// Register outside the route stack so the result can arrive on the restored home screen.
@Composable
internal fun rememberProblemReportSave(): ((ProblemReportBundle) -> Unit)? {
    val context = LocalContext.current
    val snackbar = LocalAppSnackbar.current
    val scope = rememberCoroutineScope()
    var pendingName by rememberSaveable { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    fun finish(uri: Uri?, cancelled: Boolean = false) {
        val name = pendingName
        pendingName = null
        if (name == null) {
            if (uri != null) snackbar.show(DiagnosticsStrings.problemReportExportFailed.text)
            return
        }
        saving = true
        scope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    ProblemReportBundle.finishSave(context.problemReportDirectory, name) {
                        uri?.let { context.contentResolver.openOutputStream(it) }
                    }
                }
                if (cancelled) snackbar.show(DiagnosticsStrings.problemReportSaveCancelled.text)
                if (uri == null) return@launch
                snackbar.show(if (saved) DiagnosticsStrings.problemReportSaved.text else DiagnosticsStrings.problemReportExportFailed.text)
            } catch (_: IOException) {
                if (uri != null) snackbar.show(DiagnosticsStrings.problemReportExportFailed.text)
            } catch (_: SecurityException) {
                snackbar.show(DiagnosticsStrings.problemReportExportFailed.text)
            } finally {
                saving = false
            }
        }
    }

    val launcher = rememberLauncherForActivityResult(
        remember { ActivityResultContracts.CreateDocument(PROBLEM_REPORT_MIME_TYPE) },
        onResult = { finish(it, cancelled = it == null) },
    )
    if (saving || pendingName != null) return null
    return save@{ bundle ->
        if (saving || pendingName != null) return@save
        saving = true
        scope.launch {
            try {
                pendingName = withContext(Dispatchers.IO) { bundle.cacheZip(context.problemReportDirectory).name }
                launcher.launch("qingyu-report-${bundle.toMillis}.zip")
            } catch (_: IOException) {
                snackbar.show(DiagnosticsStrings.problemReportExportFailed.text)
            } catch (_: ActivityNotFoundException) {
                finish(null)
                snackbar.show(DiagnosticsStrings.problemReportExportFailed.text)
            } catch (_: SecurityException) {
                finish(null)
                snackbar.show(DiagnosticsStrings.problemReportExportFailed.text)
            } finally {
                saving = false
            }
        }
    }
}

@Composable
internal fun ProblemReportHost(
    model: TimetableSettingsModel,
    coreStore: TimetableStore,
    content: @Composable (
        recordingActive: Boolean,
        actionsReady: Boolean,
        hasExitHistory: Boolean,
        onAction: (Boolean) -> Unit,
        onExitHistory: () -> Unit,
    ) -> Unit,
) {
    val context = LocalContext.current
    val snackbar = LocalAppSnackbar.current
    val scope = rememberCoroutineScope()
    var active by remember { mutableStateOf<Boolean?>(null) }
    var busy by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<ProblemReportBundle?>(null) }
    var recentList by remember { mutableStateOf<List<SavedReportSummary>?>(null) }
    var hasExitHistory by remember { mutableStateOf(false) }
    val exitReportsEnabled = com.mutx163.qingyu.platform.ExitReportMonitor.enabled

    LaunchedEffect(exitReportsEnabled) {
        if (!exitReportsEnabled && preview?.stopReason == "exit_history") preview = null
        hasExitHistory = exitReportsEnabled && withContext(Dispatchers.IO) {
            com.mutx163.qingyu.platform.ExitHistoryReader.read(context).isNotEmpty()
        }
    }

    LaunchedEffect(busy) {
        if (busy) return@LaunchedEffect
        while (isActive) {
            active = withContext(Dispatchers.IO) { AppLogStore.isReportRecordingActive() }
            delay(1_000)
        }
    }

    content(active == true, active != null && !busy, hasExitHistory, { toggleRecording ->
        if (busy) return@content
        busy = true
        scope.launch {
            try {
                if (toggleRecording && active == false) {
                    val started = withContext(Dispatchers.IO) { AppLogStore.startReportRecording() != null }
                    active = started
                    if (started) {
                        val config = context.resources.configuration
                        val granted = context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
                        ReportActionTrail.pageVisible(ReportActionTrail.visiblePage())
                        ReportActionTrail.action("environment", phase = "snapshot", result = "sdk_${Build.VERSION.SDK_INT}",
                            detail = "orientation_${config.orientation}.font_${config.fontScale}.notifications_$granted")
                        ReportActionTrail.action("settings", phase = "snapshot", result = model.timetableHomeViewMode.name,
                            detail = "diagnostics_${model.liveEnableLocalDiagnostics}.hide_weekends_${model.timetableHideWeekends}")
                        val navPrefs = com.mutx163.qingyu.pages.NavigationBackPrefs(context)
                        ReportActionTrail.action(
                            "nav_back_prefs",
                            phase = "snapshot",
                            result = navPrefs.backAnimationMode.name.lowercase(),
                            detail = "dir_${navPrefs.backExitDirection.name.lowercase()}.predictive_${navPrefs.enablePredictiveBack}.swipe_${navPrefs.enableSwipeBack}",
                        )
                        ReportActionTrail.action(
                            "render_env",
                            phase = "snapshot",
                            result = BuildConfig.BUILD_TYPE,
                            detail = "form_${model.homeNavigationForm.value}.liquid_${model.liquidGlassDockEnabled}.band_${model.homeBandGlassMaterial}.shader_${top.yukonga.miuix.kmp.material.isRuntimeShaderSupported()}",
                        )
                    }
                    snackbar.show(
                        if (started) DiagnosticsStrings.problemReportStarted.text
                        else DiagnosticsStrings.problemReportStartFailed.text,
                    )
                    return@launch
                }

                if (!toggleRecording) {
                    val items = withContext(Dispatchers.IO) {
                        AppLogStore.recentReportRecordings().mapNotNull { file ->
                            val recording = runCatching { ReportRecording.completed(file.readText()) }.getOrNull()
                                ?: return@mapNotNull null
                            val shots = ReportScreenshotStore.listForRecording(file).size
                            SavedReportSummary(
                                file = file,
                                fromMillis = recording.fromMillis,
                                toMillis = recording.toMillis,
                                errorCount = recording.entries.count { it.level == DiagnosticsLogLevel.ERROR },
                                shotCount = shots,
                            )
                        }
                    }
                    if (items.isEmpty()) {
                        snackbar.show(DiagnosticsStrings.problemReportNone.text)
                    } else {
                        recentList = items
                    }
                    return@launch
                }

                val report = withContext(Dispatchers.IO) {
                    val stopped = AppLogStore.stopReportRecording()
                    val file = stopped ?: AppLogStore.latestReportRecording() ?: return@withContext null
                    val recording = ReportSceneMonitor.read(file)
                    val shotBytes = ReportScreenshotStore.listForRecording(file)
                        .map { (zipName, f) -> zipName to f.readBytes() }
                    if (stopped == null) return@withContext ProblemReportBundle.fromRecording(recording, shotBytes)
                    buildProblemReportBundle(
                        context = context,
                        recording = recording,
                        model = model,
                        coreSettings = coreStore.loadSettings(),
                        screenshots = shotBytes,
                    )
                }
                active = false
                if (report == null) snackbar.show(DiagnosticsStrings.problemReportNone.text)
                preview = report
            } catch (_: SecurityException) {
                snackbar.show(DiagnosticsStrings.problemReportReadFailed.text)
            } catch (_: IOException) {
                snackbar.show(DiagnosticsStrings.problemReportReadFailed.text)
            } finally {
                busy = false
            }
        }
    }, {
        if (busy || active == true || !exitReportsEnabled) return@content
        busy = true
        scope.launch {
            try {
                val report = withContext(Dispatchers.IO) {
                    val records = com.mutx163.qingyu.platform.ExitHistoryReader.read(context)
                    com.mutx163.qingyu.pages.diagnostics.ExitHistoryModel.buildRecording(
                        records = records,
                        appLogsText = AppLogStore.readMergedText(),
                        nowMs = System.currentTimeMillis(),
                    )?.let { recording ->
                        buildProblemReportBundle(
                            context = context,
                            recording = recording,
                            model = model,
                            coreSettings = coreStore.loadSettings(),
                        )
                    }
                }
                if (!com.mutx163.qingyu.platform.ExitReportMonitor.enabled) return@launch
                hasExitHistory = report != null
                if (report == null) snackbar.show(DiagnosticsStrings.problemReportExitNone.text) else preview = report
            } catch (_: IOException) {
                snackbar.show(DiagnosticsStrings.problemReportReadFailed.text)
            } finally {
                busy = false
            }
        }
    })

    RecentReportsSheet(
        items = recentList,
        onDismiss = { recentList = null },
        onSelect = { item ->
            if (busy) return@RecentReportsSheet
            busy = true
            scope.launch {
                try {
                    val report = withContext(Dispatchers.IO) {
                        val recording = ReportSceneMonitor.read(item.file)
                        val shotBytes = ReportScreenshotStore.listForRecording(item.file)
                            .map { (zipName, f) -> zipName to f.readBytes() }
                        ProblemReportBundle.fromRecording(recording, shotBytes)
                    }
                    recentList = null
                    preview = report
                } catch (_: IOException) {
                    snackbar.show(DiagnosticsStrings.problemReportReadFailed.text)
                } finally {
                    busy = false
                }
            }
        },
    )

    ProblemReportBundleSheet(bundleOrNull = preview, onDismiss = { preview = null })
}

private data class SavedReportSummary(
    val file: File,
    val fromMillis: Long,
    val toMillis: Long,
    val errorCount: Int,
    val shotCount: Int,
)

@Composable
private fun RecentReportsSheet(
    items: List<SavedReportSummary>?,
    onDismiss: () -> Unit,
    onSelect: (SavedReportSummary) -> Unit,
) {
    val formatter = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US) }
    var shownItems by remember { mutableStateOf(items.orEmpty()) }
    if (items != null) shownItems = items
    QingyuSheet(
        show = items != null,
        onDismissRequest = onDismiss,
        title = SettingsStringsExt3.problemReportListTitle.text,
        maxHeightFraction = 0.72f,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            shownItems.forEach { item ->
                val seconds = ((item.toMillis - item.fromMillis).coerceAtLeast(0L) / 1000L).toInt()
                val summary = DiagnosticsStrings.problemReportSummaryLine.filled(
                    "seconds" to seconds.toString(),
                    "shots" to item.shotCount.toString(),
                    "errors" to item.errorCount.toString(),
                )
                QingyuCard(
                    onClick = { onSelect(item) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = formatter.format(Date(item.fromMillis)),
                            style = MiuixTheme.textStyles.body1,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = summary,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}

internal fun buildProblemReportBundle(
    context: Context,
    recording: ReportRecording,
    model: TimetableSettingsModel,
    coreSettings: TimetableSettings,
    screenshots: List<Pair<String, ByteArray>> = emptyList(),
): ProblemReportBundle {
    val navPrefs = com.mutx163.qingyu.pages.NavigationBackPrefs(context)
    // 这里写入 settings.json 的字段不经过文本脱敏，只能放构建类型、开关、枚举等非隐私值。
    val extraSettings = linkedMapOf<String, Any?>(
        "buildType" to BuildConfig.BUILD_TYPE,
        "homeNavigationForm" to model.homeNavigationForm.value,
        "liquidGlassDockEnabled" to model.liquidGlassDockEnabled,
        "homeBandGlassMaterial" to model.homeBandGlassMaterial,
        "runtimeShaderSupported" to top.yukonga.miuix.kmp.material.isRuntimeShaderSupported(),
        "backAnimationMode" to navPrefs.backAnimationMode.name.lowercase(),
        "backExitDirection" to navPrefs.backExitDirection.name.lowercase(),
        "enablePredictiveBack" to navPrefs.enablePredictiveBack,
        "enableSwipeBack" to navPrefs.enableSwipeBack,
    )
    val perfReportText = if (recording.scenes == null && com.mutx163.qingyu.platform.PerfProbe.isInstalled) {
        com.mutx163.qingyu.platform.PerfProbe.reportText()
    } else {
        null
    }
    return ProblemReportBundle.build(
        recording,
        ReportEnvironment(BuildConfig.VERSION_NAME, Build.MODEL, Build.VERSION.SDK_INT, BuildConfig.BUILD_TYPE),
        model,
        coreSettings,
        screenshots = screenshots,
        extraSettings = extraSettings,
        perfReportText = perfReportText,
    )
}

@Composable
internal fun ProblemReportBundleSheet(
    bundleOrNull: ProblemReportBundle?,
    onDismiss: () -> Unit,
    initialIncludeTimetable: Boolean = false,
    authorize: () -> Boolean = { true },
    onOutcome: ((com.mutx163.qingyu.pages.ai.AiOperationResult) -> Unit)? = null,
    onCommitted: (com.mutx163.qingyu.pages.ai.AiOperationResult.Completed) -> Unit = {},
    saveOverride: ((ProblemReportBundle) -> Unit)? = null,
) {
    var shownBundle by remember { mutableStateOf(bundleOrNull) }
    if (bundleOrNull != null) shownBundle = bundleOrNull
    val bundle = shownBundle ?: return
    val context = LocalContext.current
    val snackbar = LocalAppSnackbar.current
    val scope = rememberCoroutineScope()
    val save = saveOverride ?: LocalProblemReportSave.current
    val share = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (IcsShareResultReceiver.take() == null) snackbar.show(DiagnosticsStrings.problemReportShareUnknown.text)
    }
    var exporting by remember(bundle) { mutableStateOf(false) }
    var submitState by remember(bundle) { mutableStateOf(ReportSubmitUiState.Idle) }
    var createdIssueUrl by remember(bundle) { mutableStateOf<String?>(null) }

    var pendingGist by remember(bundle) { mutableStateOf<GitHubIssueSubmitter.UploadedGist?>(null) }
    var includeTimetable by remember(bundle) { mutableStateOf(initialIncludeTimetable) }
    LaunchedEffect(bundleOrNull) {
        if (bundleOrNull != null) {
            exporting = false
            submitState = ReportSubmitUiState.Idle
            createdIssueUrl = null
            pendingGist = null
            includeTimetable = initialIncludeTimetable
        }
    }
    val export = remember(bundle, includeTimetable) { bundle.forExport(includeTimetable) }
    ProblemReportSheet(
        show = bundleOrNull != null,
        bundle = bundle,
        includeTimetable = includeTimetable,
        onIncludeTimetable = {
            pendingGist = null
            includeTimetable = it
        },
        exporting = exporting || save == null,
        submitState = submitState,
        createdIssueUrl = createdIssueUrl,
        reportUploaded = pendingGist != null,
        onDismiss = { if (!exporting && submitState != ReportSubmitUiState.Submitting) onDismiss() },
        onShare = {
            if (!authorize()) return@ProblemReportSheet
            exporting = true
            scope.launch {
                try {
                    val chooser = withContext(Dispatchers.IO) { problemReportShareIntent(context, export) }
                    if (!authorize()) return@launch
                    share.launch(chooser)
                    onOutcome?.invoke(com.mutx163.qingyu.pages.ai.AiOperationResult.Completed("{\"status\":\"external_started\",\"delivered\":null}"))
                } catch (_: IOException) {
                    onOutcome?.invoke(com.mutx163.qingyu.pages.ai.AiOperationResult.Failed("share_failed", "share_failed"))
                    snackbar.show(DiagnosticsStrings.problemReportExportFailed.text)
                } catch (_: SecurityException) {
                    onOutcome?.invoke(com.mutx163.qingyu.pages.ai.AiOperationResult.Failed("share_failed", "share_failed"))
                    snackbar.show(DiagnosticsStrings.problemReportExportFailed.text)
                } catch (_: IllegalArgumentException) {
                    onOutcome?.invoke(com.mutx163.qingyu.pages.ai.AiOperationResult.Failed("share_failed", "share_failed"))
                    snackbar.show(DiagnosticsStrings.problemReportExportFailed.text)
                } catch (_: ActivityNotFoundException) {
                    onOutcome?.invoke(com.mutx163.qingyu.pages.ai.AiOperationResult.Failed("share_failed", "share_failed"))
                    snackbar.show(DiagnosticsStrings.problemReportExportFailed.text)
                } finally {
                    exporting = false
                }
            }
        },
        onSave = { if (authorize()) save?.invoke(export) },
        onOpenUrl = { url ->
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        },
        onTokenPage = {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GitHubIssueSubmitter.tokenSettingsUrl())))
            }
        },
        onBindToken = { token, onResult ->
            scope.launch {
                if (!authorize()) return@launch
                val error = withContext(Dispatchers.IO) {
                    val login = GitHubIssueApi.verifyToken(token) ?: return@withContext DiagnosticsStrings.problemReportTokenInvalid
                    if (!authorize()) return@withContext DiagnosticsStrings.problemReportTokenSaveFailed
                    if (!GitHubTokenStore.save(context, token, login)) return@withContext DiagnosticsStrings.problemReportTokenSaveFailed
                    null
                }
                if (error == null) {
                    pendingGist = pendingGist?.takeIf { it.login == GitHubTokenStore.login(context) }
                    submitState = ReportSubmitUiState.Idle
                }
                onResult(error)
            }
        },
        onSubmit = { description ->
            if (!authorize()) return@ProblemReportSheet
            if (submitState == ReportSubmitUiState.Submitting || submitState == ReportSubmitUiState.Done) {
                return@ProblemReportSheet
            }
            submitState = ReportSubmitUiState.Submitting
            scope.launch {
                val previousGist = pendingGist
                val result = withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
                    GitHubIssueApi.submitReport(context, export, description, previousGist, authorize = authorize, onStarted = { phase ->
                        onCommitted(com.mutx163.qingyu.pages.ai.AiOperationResult.Completed(com.mutx163.qingyu.core.MiniJson.encode(mapOf("status" to "request_started", "phase" to phase, "completed" to null))))
                    }, onUploaded = { url ->
                        onCommitted(com.mutx163.qingyu.pages.ai.AiOperationResult.Completed(com.mutx163.qingyu.core.MiniJson.encode(mapOf("status" to "attachments_uploaded", "attachmentUrl" to url, "issueSubmitted" to false))))
                    }).also {
                        if (it is GitHubIssueApi.SubmitResult.Success) onCommitted(com.mutx163.qingyu.pages.ai.AiOperationResult.Completed(com.mutx163.qingyu.core.MiniJson.encode(mapOf("submitted" to true, "issueUrl" to it.issueUrl))))
                    }
                }
                when (result) {
                    is GitHubIssueApi.SubmitResult.Success -> {
                        pendingGist = null
                        createdIssueUrl = result.issueUrl
                        submitState = ReportSubmitUiState.Done
                        snackbar.show(DiagnosticsStrings.problemReportSubmitDone.text)
                        onOutcome?.invoke(com.mutx163.qingyu.pages.ai.AiOperationResult.Completed(com.mutx163.qingyu.core.MiniJson.encode(mapOf("submitted" to true, "issueUrl" to result.issueUrl))))
                    }
                    is GitHubIssueApi.SubmitResult.Failure -> {
                        pendingGist = result.uploadedGist
                        submitState = if (result.reason == "unauthorized") {
                            ReportSubmitUiState.FailedAuth
                        } else {
                            ReportSubmitUiState.FailedNetwork
                        }
                        onOutcome?.invoke(com.mutx163.qingyu.pages.ai.AiOperationResult.Failed(result.reason, com.mutx163.qingyu.core.MiniJson.encode(mapOf("reason" to result.reason, "issueSubmitted" to false, "attachmentUrl" to result.uploadedGist?.url))))
                    }
                }
            }
        },
        onOpenIssue = { title, actual, steps, expected ->
            try {
                val url = githubIssueDraftUrl(bundle, FeedbackContact.issuesUrl, title, actual, steps, expected)
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            } catch (_: ActivityNotFoundException) {
                snackbar.show(DiagnosticsStrings.problemReportIssueOpenFailed.text)
            }
        },
    )
}
