package com.mutx163.qingyu.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.mutx163.qingyu.BuildConfig
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.pages.diagnostics.DiagnosticsStrings
import com.mutx163.qingyu.pages.diagnostics.ProblemReportBundle
import com.mutx163.qingyu.pages.diagnostics.ProblemReportSheet
import com.mutx163.qingyu.pages.diagnostics.ReportEnvironment
import com.mutx163.qingyu.pages.diagnostics.ReportRecording
import com.mutx163.qingyu.pages.diagnostics.githubIssueDraftUrl
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ProblemReportHost(
    model: TimetableSettingsModel,
    coreStore: TimetableStore,
    content: @Composable (recordingActive: Boolean, actionsReady: Boolean, onAction: (Boolean) -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val snackbar = LocalAppSnackbar.current
    val scope = rememberCoroutineScope()
    var active by remember { mutableStateOf<Boolean?>(null) }
    var busy by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<ProblemReportBundle?>(null) }
    var exporting by remember { mutableStateOf(false) }
    var pendingSave by remember { mutableStateOf<ProblemReportBundle?>(null) }
    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(PROBLEM_REPORT_MIME_TYPE),
    ) { uri ->
        val bundle = pendingSave
        pendingSave = null
        if (uri == null || bundle == null) return@rememberLauncherForActivityResult
        exporting = true
        scope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use(bundle::writeZip) != null
                }
                snackbar.show(if (saved) DiagnosticsStrings.problemReportSaved.text else DiagnosticsStrings.problemReportExportFailed.text)
            } catch (_: IOException) {
                snackbar.show(DiagnosticsStrings.problemReportExportFailed.text)
            } catch (_: SecurityException) {
                snackbar.show(DiagnosticsStrings.problemReportExportFailed.text)
            } finally {
                exporting = false
            }
        }
    }

    LaunchedEffect(busy) {
        if (busy) return@LaunchedEffect
        while (isActive) {
            active = withContext(Dispatchers.IO) { AppLogStore.isReportRecordingActive() }
            delay(1_000)
        }
    }

    content(active == true, active != null && !busy) { toggleRecording ->
        if (busy) return@content
        busy = true
        scope.launch {
            try {
                if (toggleRecording && active == false) {
                    val started = withContext(Dispatchers.IO) { AppLogStore.startReportRecording() != null }
                    active = started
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
                    val now = System.currentTimeMillis()
                    val recording = if (file != null) {
                        ReportRecording.completed(file.readText()) ?: throw IOException("Incomplete report recording")
                    } else {
                        ReportRecording.recent(AppLogStore.readMergedText(), now - 3_600_000, now)
                    }
                    ProblemReportBundle.build(
                        recording,
                        ReportEnvironment(BuildConfig.VERSION_NAME, Build.MODEL, Build.VERSION.SDK_INT),
                        model,
                        coreStore.loadSettings(),
                    )
                }
                if (toggleRecording) active = false
                preview = report
            } catch (_: IOException) {
                snackbar.show(DiagnosticsStrings.problemReportReadFailed.text)
            } finally {
                busy = false
            }
        }
    }

    val bundle = preview ?: return
    ProblemReportSheet(
        bundle = bundle,
        exporting = exporting || pendingSave != null,
        onDismiss = { preview = null },
        onShare = {
            exporting = true
            scope.launch {
                try {
                    val chooser = withContext(Dispatchers.IO) { problemReportShareIntent(context, bundle) }
                    context.startActivity(chooser)
                } catch (_: IOException) {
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
        onSave = {
            pendingSave = bundle
            try {
                saveLauncher.launch("qingyu-report-${bundle.toMillis}.zip")
            } catch (_: ActivityNotFoundException) {
                pendingSave = null
                snackbar.show(DiagnosticsStrings.problemReportExportFailed.text)
            }
        },
        onOpenIssue = {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(githubIssueDraftUrl(bundle))))
            } catch (_: ActivityNotFoundException) {
                snackbar.show(DiagnosticsStrings.problemReportIssueOpenFailed.text)
            }
        },
    )
}
