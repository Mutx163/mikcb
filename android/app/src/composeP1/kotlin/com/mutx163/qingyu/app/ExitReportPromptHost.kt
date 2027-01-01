package com.mutx163.qingyu.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.pages.diagnostics.DiagnosticsStrings
import com.mutx163.qingyu.pages.diagnostics.ExitEventRecord
import com.mutx163.qingyu.pages.diagnostics.ExitHistoryModel
import com.mutx163.qingyu.pages.diagnostics.ProblemReportBundle
import com.mutx163.qingyu.platform.ExitReportMonitor
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ExitReportPromptHost(
    model: TimetableSettingsModel,
    coreSettings: () -> TimetableSettings,
    backdrop: LayerBackdrop?,
) {
    val context = LocalContext.current
    val snackbar = LocalAppSnackbar.current
    val enabled = ExitReportMonitor.enabled
    val s = DiagnosticsStrings
    var pendingTimestamp by rememberSaveable { mutableStateOf<Long?>(null) }
    var pending by remember { mutableStateOf<ExitEventRecord?>(null) }
    var preparing by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<ProblemReportBundle?>(null) }

    LaunchedEffect(enabled) {
        if (!enabled) {
            pending = null
            pendingTimestamp = null
            preparing = false
            preview = null
            return@LaunchedEffect
        }
        try {
            pending = withContext(Dispatchers.IO) { ExitReportMonitor.claimLatest(context, pendingTimestamp) }
            pendingTimestamp = pending?.timestampMs
        } catch (_: IOException) {
            snackbar.show(s.problemReportReadFailed.text)
        }
    }

    LaunchedEffect(preparing, enabled) {
        if (!preparing || !enabled) return@LaunchedEffect
        val event = pending ?: return@LaunchedEffect
        try {
            preview = withContext(Dispatchers.IO) {
                val recording = requireNotNull(ExitHistoryModel.buildRecording(
                    listOf(event), AppLogStore.readMergedText(), System.currentTimeMillis(),
                ))
                buildProblemReportBundle(context, recording, model, coreSettings())
            }
            pendingTimestamp = null
        } catch (_: IOException) {
            snackbar.show(s.problemReportReadFailed.text)
        } finally {
            preparing = false
        }
    }

    GlassDialog(
        backdrop = backdrop,
        show = enabled && pendingTimestamp != null && pending != null,
        title = s.problemReportExitPromptTitle.text,
        insideMargin = DpSize(16.dp, 16.dp),
        onDismissRequest = {
            if (!preparing) {
                pendingTimestamp = null
            }
        },
        onDismissFinished = { if (pendingTimestamp == null) pending = null },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Text(
                s.problemReportExitPromptBody.text,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            pending?.let { event ->
                Text(
                    s.problemReportExitPromptTime.filled(
                        "time" to SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(event.timestampMs)),
                    ),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { pendingTimestamp = null },
                    enabled = !preparing,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(s.problemReportExitPromptDismiss.text, style = MiuixTheme.textStyles.button)
                }
                Button(
                    onClick = { preparing = true },
                    enabled = !preparing,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(
                        if (preparing) s.problemReportExitPromptPreparing.text else s.problemReportExitPromptReview.text,
                        style = MiuixTheme.textStyles.button,
                    )
                }
            }
        }
    }
    ProblemReportBundleSheet(bundleOrNull = if (enabled && pending == null) preview else null, onDismiss = { preview = null })
}
