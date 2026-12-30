package com.mutx163.qingyu.pages.diagnostics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuSheet
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ProblemReportSheet(
    bundle: ProblemReportBundle,
    exporting: Boolean,
    onDismiss: () -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit,
    onOpenIssue: () -> Unit,
) {
    val s = DiagnosticsStrings
    var confirmIssue by remember(bundle) { mutableStateOf(false) }
    val seconds = ((bundle.toMillis - bundle.fromMillis).coerceAtLeast(0L) / 1000L).toInt()
    val summary = if (bundle.stopReason == "exit_history") {
        s.problemReportSummaryLine.filled(
            "seconds" to seconds.toString(),
            "shots" to bundle.attachments.size.toString(),
            "errors" to bundle.errorCount.toString(),
        )
    } else {
        s.problemReportSummaryLine.filled(
            "seconds" to seconds.toString(),
            "shots" to bundle.attachments.size.toString(),
            "errors" to bundle.errorCount.toString(),
        )
    }

    QingyuSheet(
        show = true,
        onDismissRequest = onDismiss,
        title = s.problemReportPreview.text,
        maxHeightFraction = 0.82f,
        contentScrolls = false,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val source = if (bundle.stopReason == "exit_history") s.problemReportExitSource else s.problemReportRecorded
            Text(text = source.text, style = MiuixTheme.textStyles.body2)
            Text(
                text = summary,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            Button(
                onClick = onShare,
                enabled = !exporting,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = s.problemReportShareZip.text, style = MiuixTheme.textStyles.button)
            }
            Button(
                onClick = onSave,
                enabled = !exporting,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = s.problemReportSaveZip.text, style = MiuixTheme.textStyles.button)
            }
            Button(
                onClick = { confirmIssue = true },
                enabled = !exporting,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    color = MiuixTheme.colorScheme.primary,
                    contentColor = MiuixTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(text = s.problemReportOpenIssue.text, style = MiuixTheme.textStyles.button)
            }
            Text(
                text = s.problemReportIssueHint.text,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }

    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        show = confirmIssue,
        title = s.problemReportIssueDialogTitle.text,
        onDismissRequest = { confirmIssue = false },
        insideMargin = DpSize(16.dp, 16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = s.problemReportIssueDialogBody.text,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(modifier = Modifier.weight(1f), onClick = { confirmIssue = false }) {
                    Text(text = s.problemReportIssueCancel.text, style = MiuixTheme.textStyles.button)
                }
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        confirmIssue = false
                        onOpenIssue()
                    },
                    colors = ButtonDefaults.buttonColors(
                        color = MiuixTheme.colorScheme.primary,
                        contentColor = MiuixTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Text(text = s.problemReportIssueGo.text, style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}
