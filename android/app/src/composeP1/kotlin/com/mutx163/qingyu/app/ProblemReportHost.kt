package com.mutx163.qingyu.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.infra.ReportActionTrail
import com.mutx163.qingyu.platform.IcsShareResultReceiver
import com.mutx163.qingyu.pages.diagnostics.DiagnosticsStrings
import com.mutx163.qingyu.pages.diagnostics.ProblemReportBundle
import com.mutx163.qingyu.pages.diagnostics.ProblemReportSheet
import com.mutx163.qingyu.pages.diagnostics.ReportSubmitUiState
import com.mutx163.qingyu.pages.diagnostics.ReportEnvironment
import com.mutx163.qingyu.pages.diagnostics.ReportRecording
import com.mutx163.qingyu.pages.diagnostics.githubIssueDraftUrl
import com.mutx163.qingyu.pages.feedback.FeedbackContact
import com.mutx163.qingyu.pages.diagnostics.GitHubIssueSubmitter
import com.mutx163.qingyu.platform.GitHubIssueApi
import com.mutx163.qingyu.platform.GitHubTokenStore
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    val save = LocalProblemReportSave.current
    val share = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (IcsShareResultReceiver.take() == null) snackbar.show(DiagnosticsStrings.problemReportShareUnknown.text)
    }
    var active by remember { mutableStateOf<Boolean?>(null) }
    var busy by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<ProblemReportBundle?>(null) }
    var exporting by remember { mutableStateOf(false) }
    var hasExitHistory by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        hasExitHistory = withContext(Dispatchers.IO) {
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
                    }
                    snackbar.show(
                        if (started) DiagnosticsStrings.problemReportStarted.text
                        else DiagnosticsStrings.problemReportStartFailed.text,
                    )
                    return@launch
                }

                val report = withContext(Dispatchers.IO) {
                    val file = if (toggleRecording) {
                        AppLogStore.stopReportRecording() ?: AppLogStore.latestReportRecording()
                    } else {
                        AppLogStore.latestReportRecording()
                    }
                    if (file == null) return@withContext null
                    val recording = ReportRecording.completed(file.readText()) ?: throw IOException("Invalid recording")
                    val shotDir = com.mutx163.qingyu.platform.ReportScreenshotStore.directory(context)
                    val shotBytes = com.mutx163.qingyu.platform.ReportScreenshotStore
                        .listInWindow(shotDir, recording.fromMillis, recording.toMillis)
                        .map { (zipName, f) -> zipName to f.readBytes() }
                    com.mutx163.qingyu.platform.ReportScreenshotStore.pruneOld(shotDir, recording.fromMillis)
                    ProblemReportBundle.build(
                        recording,
                        ReportEnvironment(BuildConfig.VERSION_NAME, Build.MODEL, Build.VERSION.SDK_INT),
                        model,
                        coreStore.loadSettings(),
                        screenshots = shotBytes,
                    )
                }
                if (toggleRecording) active = false
                if (report == null) snackbar.show(DiagnosticsStrings.problemReportNone.text)
                preview = report
            } catch (_: IOException) {
                snackbar.show(DiagnosticsStrings.problemReportReadFailed.text)
            } finally {
                busy = false
            }
        }
    }, {
        if (busy || active == true) return@content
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
                        ProblemReportBundle.build(
                            recording,
                            ReportEnvironment(BuildConfig.VERSION_NAME, Build.MODEL, Build.VERSION.SDK_INT),
                            model,
                            coreStore.loadSettings(),
                        )
                    }
                }
                hasExitHistory = report != null
                if (report == null) snackbar.show(DiagnosticsStrings.problemReportExitNone.text) else preview = report
            } catch (_: IOException) {
                snackbar.show(DiagnosticsStrings.problemReportReadFailed.text)
            } finally {
                busy = false
            }
        }
    })

    var submitState by remember(preview) { mutableStateOf(ReportSubmitUiState.Idle) }
    var createdIssueUrl by remember(preview) { mutableStateOf<String?>(null) }

    val bundle = preview ?: return
    var pendingGist by remember(bundle) { mutableStateOf<GitHubIssueSubmitter.UploadedGist?>(null) }
    ProblemReportSheet(
        bundle = bundle,
        exporting = exporting || save == null,
        submitState = submitState,
        createdIssueUrl = createdIssueUrl,
        reportUploaded = pendingGist != null,
        onDismiss = { preview = null },
        onShare = {
            exporting = true
            scope.launch {
                try {
                    val chooser = withContext(Dispatchers.IO) { problemReportShareIntent(context, bundle) }
                    share.launch(chooser)
                } catch (_: IOException) {
                    snackbar.show(DiagnosticsStrings.problemReportExportFailed.text)
                } catch (_: SecurityException) {
                    snackbar.show(DiagnosticsStrings.problemReportExportFailed.text)
                } catch (_: IllegalArgumentException) {
                    snackbar.show(DiagnosticsStrings.problemReportExportFailed.text)
                } catch (_: ActivityNotFoundException) {
                    snackbar.show(DiagnosticsStrings.problemReportExportFailed.text)
                } finally {
                    exporting = false
                }
            }
        },
        onSave = { save?.invoke(bundle) },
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
                val error = withContext(Dispatchers.IO) {
                    val login = GitHubIssueApi.verifyToken(token) ?: return@withContext DiagnosticsStrings.problemReportTokenInvalid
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
            if (submitState == ReportSubmitUiState.Submitting || submitState == ReportSubmitUiState.Done) {
                return@ProblemReportSheet
            }
            submitState = ReportSubmitUiState.Submitting
            scope.launch {
                val previousGist = pendingGist
                val result = withContext(Dispatchers.IO) {
                    GitHubIssueApi.submitReport(context, bundle, description, previousGist)
                }
                when (result) {
                    is GitHubIssueApi.SubmitResult.Success -> {
                        pendingGist = null
                        createdIssueUrl = result.issueUrl
                        submitState = ReportSubmitUiState.Done
                        snackbar.show(DiagnosticsStrings.problemReportSubmitDone.text)
                    }
                    is GitHubIssueApi.SubmitResult.Failure -> {
                        pendingGist = result.uploadedGist
                        submitState = if (result.reason == "unauthorized") {
                            ReportSubmitUiState.FailedAuth
                        } else {
                            ReportSubmitUiState.FailedNetwork
                        }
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
