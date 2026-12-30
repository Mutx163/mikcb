package com.mutx163.qingyu.pages.diagnostics

import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuSheet
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import com.mutx163.qingyu.platform.GitHubTokenStore
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class ReportSubmitUiState { Idle, Submitting, Done, FailedAuth, FailedNetwork }

@Composable
internal fun ProblemReportSheet(
    bundle: ProblemReportBundle,
    exporting: Boolean,
    submitState: ReportSubmitUiState,
    createdIssueUrl: String?,
    onSubmitStateChange: (ReportSubmitUiState) -> Unit,
    onDismiss: () -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit,
    onOpenIssue: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onTokenPage: () -> Unit,
    onAutoSubmit: (String?) -> Unit,
) {
    val s = DiagnosticsStrings
    val context = LocalContext.current
    var confirmIssue by remember(bundle) { mutableStateOf(false) }
    var tokenDialog by remember(bundle) { mutableStateOf(false) }
    var tokenInput by remember(bundle) { mutableStateOf("") }
    var tokenError by remember(bundle) { mutableStateOf(false) }

    val seconds = ((bundle.toMillis - bundle.fromMillis).coerceAtLeast(0L) / 1000L).toInt()
    val summary = s.problemReportSummaryLine.filled(
        "seconds" to seconds.toString(),
        "shots" to bundle.attachments.size.toString(),
        "errors" to bundle.errorCount.toString(),
    )
    val busy = exporting || submitState == ReportSubmitUiState.Submitting

    QingyuSheet(
        show = true,
        onDismissRequest = { if (!busy) onDismiss() },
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
            Button(onClick = onShare, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(text = s.problemReportShareZip.text, style = MiuixTheme.textStyles.button)
            }
            Button(onClick = onSave, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(text = s.problemReportSaveZip.text, style = MiuixTheme.textStyles.button)
            }
            Button(
                onClick = {
                    if (GitHubTokenStore.token(context) != null) {
                        onSubmitStateChange(ReportSubmitUiState.Submitting)
                        onAutoSubmit(null)
                    } else {
                        confirmIssue = true
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    color = MiuixTheme.colorScheme.primary,
                    contentColor = MiuixTheme.colorScheme.onPrimary,
                ),
            ) {
                val label = when (submitState) {
                    ReportSubmitUiState.Submitting -> s.problemReportSubmitting.text
                    ReportSubmitUiState.Done -> s.problemReportSubmitDone.text
                    else -> s.problemReportOpenIssue.text
                }
                Text(text = label, style = MiuixTheme.textStyles.button)
            }
            when (submitState) {
                ReportSubmitUiState.Done -> {
                    if (createdIssueUrl != null) {
                        Text(
                            text = s.problemReportOpenCreated.text,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .clickable { onOpenUrl(createdIssueUrl) },
                        )
                    }
                }
                ReportSubmitUiState.FailedAuth -> Text(
                    text = s.problemReportSubmitFailedAuth.text,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.error,
                )
                ReportSubmitUiState.FailedNetwork -> Text(
                    text = s.problemReportSubmitFailedNet.text,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.error,
                )
                else -> Text(
                    text = s.problemReportIssueHint.text,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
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
            Button(
                onClick = {
                    confirmIssue = false
                    tokenDialog = true
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    color = MiuixTheme.colorScheme.primary,
                    contentColor = MiuixTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(text = s.problemReportGitHubBind.text, style = MiuixTheme.textStyles.button)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        confirmIssue = false
                        onOpenIssue()
                    },
                ) {
                    Text(text = s.problemReportGitHubUnbound.text, style = MiuixTheme.textStyles.button)
                }
                Button(modifier = Modifier.weight(1f), onClick = { confirmIssue = false }) {
                    Text(text = s.problemReportIssueCancel.text, style = MiuixTheme.textStyles.button)
                }
            }
        }
    }

    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        show = tokenDialog,
        title = s.problemReportTokenDialogTitle.text,
        onDismissRequest = { tokenDialog = false },
        insideMargin = DpSize(16.dp, 16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextField(
                value = tokenInput,
                onValueChange = {
                    tokenInput = it
                    tokenError = false
                },
                label = s.problemReportTokenHint.text,
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (tokenError) {
                Text(text = s.problemReportTokenInvalid.text, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.error)
            }
            Text(
                text = s.problemReportTokenPrivacyNote.text,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Button(onClick = onTokenPage, modifier = Modifier.fillMaxWidth()) {
                Text(text = s.problemReportTokenCreate.text, style = MiuixTheme.textStyles.button)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(modifier = Modifier.weight(1f), onClick = { tokenDialog = false }) {
                    Text(text = s.problemReportTokenCancel.text, style = MiuixTheme.textStyles.button)
                }
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val trimmed = tokenInput.trim()
                        if (trimmed.isEmpty()) {
                            tokenError = true
                            return@Button
                        }
                        tokenDialog = false
                        onSubmitStateChange(ReportSubmitUiState.Submitting)
                        onAutoSubmit(trimmed)
                    },
                    colors = ButtonDefaults.buttonColors(
                        color = MiuixTheme.colorScheme.primary,
                        contentColor = MiuixTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Text(text = s.problemReportTokenSave.text, style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}
