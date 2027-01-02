package com.mutx163.qingyu.pages.diagnostics

import top.yukonga.miuix.kmp.glass.GlassTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.input.TextFieldLineLimits

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuSheet
import com.mutx163.qingyu.platform.GitHubTokenStore
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class ReportSubmitUiState { Idle, Submitting, Done, FailedAuth, FailedNetwork }

@Composable
internal fun ProblemReportSheet(
    show: Boolean,
    bundle: ProblemReportBundle,
    includeTimetable: Boolean,
    onIncludeTimetable: (Boolean) -> Unit,
    exporting: Boolean,
    submitState: ReportSubmitUiState,
    createdIssueUrl: String?,
    reportUploaded: Boolean,
    onDismiss: () -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit,
    onOpenIssue: (title: String, actual: String, steps: String, expected: String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onTokenPage: () -> Unit,
    onBindToken: (String, (ArbText?) -> Unit) -> Unit,
    onSubmit: (GitHubIssueDescription) -> Unit,
) {
    val s = DiagnosticsStrings
    val context = LocalContext.current
    var editing by rememberSaveable(bundle.fromMillis, bundle.toMillis) { mutableStateOf(false) }
    var title by rememberSaveable(bundle.fromMillis, bundle.toMillis) { mutableStateOf("") }
    var actual by rememberSaveable(bundle.fromMillis, bundle.toMillis) { mutableStateOf("") }
    var steps by rememberSaveable(bundle.fromMillis, bundle.toMillis) { mutableStateOf("") }
    var expected by rememberSaveable(bundle.fromMillis, bundle.toMillis) { mutableStateOf("") }
    var bound by remember(bundle) { mutableStateOf(GitHubTokenStore.token(context) != null) }
    var tokenDialog by remember(bundle) { mutableStateOf(false) }
    var tokenInput by remember(bundle) { mutableStateOf("") }
    var tokenError by remember(bundle) { mutableStateOf<ArbText?>(null) }

    val summary = bundle.summaryText()
    var binding by remember(bundle) { mutableStateOf(false) }
    val submitting = submitState == ReportSubmitUiState.Submitting
    val done = submitState == ReportSubmitUiState.Done
    val busy = exporting || binding || submitting
    LaunchedEffect(show) {
        if (show) {
            editing = false
            title = ""
            actual = ""
            steps = ""
            expected = ""
            tokenDialog = false
            tokenInput = ""
            tokenError = null
            bound = GitHubTokenStore.token(context) != null
        }
    }
    val error = when {
        submitting || done -> null
        reportUploaded && submitState == ReportSubmitUiState.FailedAuth ->
            s.problemReportIssuePending.text + "\n" + s.problemReportSubmitFailedAuth.text
        reportUploaded -> s.problemReportIssuePending.text
        submitState == ReportSubmitUiState.FailedAuth -> s.problemReportSubmitFailedAuth.text
        submitState == ReportSubmitUiState.FailedNetwork -> s.problemReportSubmitFailedNet.text
        else -> null
    }
    val primaryButton = ButtonDefaults.buttonColors(
        color = MiuixTheme.colorScheme.primary,
        contentColor = MiuixTheme.colorScheme.onPrimary,
    )

    fun closeBinding() {
        tokenInput = ""
        tokenError = null
        tokenDialog = false
    }

    QingyuSheet(
        show = show,
        onDismissRequest = {
            if (!busy) when {
                tokenDialog -> closeBinding()
                editing && !done -> editing = false
                else -> onDismiss()
            }
        },
        title = when {
            tokenDialog -> s.problemReportTokenDialogTitle.text
            editing && !done -> s.problemReportOpenIssue.text
            else -> s.problemReportPreview.text
        },
        maxHeightFraction = 0.82f,
        contentScrolls = false,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (tokenDialog) {
                GlassTextField(
                    value = tokenInput,
                    onValueChange = {
                        tokenInput = it
                        tokenError = null
                    },
                    label = s.problemReportTokenHint.text,
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                    enabled = !binding,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                tokenError?.let {
                    Text(it.text, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.error)
                }
                Text(s.problemReportTokenPrivacyNote.text, style = MiuixTheme.textStyles.body2)
                Button(onClick = onTokenPage, enabled = !binding, modifier = Modifier.fillMaxWidth()) {
                    Text(s.problemReportTokenCreate.text, style = MiuixTheme.textStyles.button)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = ::closeBinding, enabled = !binding, modifier = Modifier.weight(1f)) {
                        Text(s.problemReportTokenCancel.text, style = MiuixTheme.textStyles.button)
                    }
                    Button(
                        onClick = {
                            binding = true
                            onBindToken(tokenInput.trim()) { failure ->
                                binding = false
                                tokenError = failure
                                if (failure == null) {
                                    bound = true
                                    closeBinding()
                                }
                            }
                        },
                        enabled = !binding && tokenInput.isNotBlank(),
                        modifier = Modifier.weight(1f),
                        colors = primaryButton,
                    ) {
                        Text(
                            if (binding) s.problemReportTokenChecking.text else s.problemReportTokenSave.text,
                            style = MiuixTheme.textStyles.button,
                        )
                    }
                }
                return@Column
            }
            if (editing && !done) {
                val environment = bundle.environment
                Text(
                    listOf(environment.version, environment.model, "Android SDK " + environment.sdk).joinToString(" · "),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                ProblemReportField(title, { title = it }, s.problemReportFormTitle.text, !busy, singleLine = true)
                ProblemReportField(actual, { actual = it }, s.problemReportFormActual.text, !busy)
                ProblemReportField(steps, { steps = it }, s.problemReportFormSteps.text, !busy)
                ProblemReportField(expected, { expected = it }, s.problemReportFormExpected.text, !busy)
                Text(
                    s.problemReportFormNotice.text,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                if (includeTimetable) {
                    Text(s.problemReportTimetablePublic.text, style = MiuixTheme.textStyles.body2)
                }
                if (error != null) Text(error, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.error)
                val description = GitHubIssueDescription.fromInput(title, actual, steps, expected)
                val needsBinding = !bound || submitState == ReportSubmitUiState.FailedAuth
                Button(
                    onClick = {
                        if (needsBinding) tokenDialog = true
                        if (!needsBinding && description != null) onSubmit(description)
                    },
                    enabled = !busy && (needsBinding || description != null),
                    modifier = Modifier.fillMaxWidth(),
                    colors = primaryButton,
                ) {
                    Text(
                        when {
                            submitting -> s.problemReportSubmitting.text
                            needsBinding -> s.problemReportGitHubBind.text
                            else -> s.problemReportFormSubmit.text
                        },
                        style = MiuixTheme.textStyles.button,
                    )
                }
                Button(
                    onClick = { onOpenIssue(title, actual, steps, expected) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(s.problemReportGitHubUnbound.text, style = MiuixTheme.textStyles.button)
                }
                return@Column
            }
            val source = if (bundle.stopReason == "exit_history") s.problemReportExitSource else s.problemReportRecorded
            Text(text = source.text, style = MiuixTheme.textStyles.body2)
            Text(
                text = summary,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(bottom = if (bundle.attachments.isEmpty() && bundle.stopReason != "exit_history") 0.dp else 6.dp),
            )
            val scenes = bundle.scenes
            if (scenes?.incomplete == true) {
                Text(s.problemReportScenePartial.text, style = MiuixTheme.textStyles.footnote1)
            }
            if (scenes != null && scenes.timetable.isNotEmpty()) {
                SwitchPreference(
                    title = s.problemReportIncludeTimetable.text,
                    summary = s.problemReportTimetableCount.filled(
                        "profiles" to scenes.profileCount.toString(),
                        "courses" to scenes.courseCount.toString(),
                    ),
                    checked = includeTimetable,
                    enabled = !busy,
                    onCheckedChange = onIncludeTimetable,
                )
                Text(
                    s.problemReportTimetableDetails.text,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            if (bundle.attachments.isEmpty() && bundle.stopReason != "exit_history") {
                Text(
                    text = s.problemReportNoShotHint.text,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val button = Modifier.weight(1f).fillMaxHeight()
                Button(onClick = onShare, enabled = !busy, modifier = button) {
                    Text(s.problemReportShareZip.text, style = MiuixTheme.textStyles.button, textAlign = TextAlign.Center)
                }
                Button(onClick = onSave, enabled = !busy, modifier = button) {
                    Text(s.problemReportSaveZip.text, style = MiuixTheme.textStyles.button, textAlign = TextAlign.Center)
                }
            }
            Button(
                onClick = { editing = true },
                enabled = !busy && !done,
                modifier = Modifier.fillMaxWidth(),
                colors = primaryButton,
            ) {
                val label = when (submitState) {
                    ReportSubmitUiState.Submitting -> s.problemReportSubmitting.text
                    ReportSubmitUiState.Done -> s.problemReportSubmitDone.text
                    else -> s.problemReportOpenIssue.text
                }
                Text(text = label, style = MiuixTheme.textStyles.button)
            }
            when {
                done -> {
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
                error != null -> Text(
                    text = error,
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
}

@Composable
private fun ProblemReportField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    enabled: Boolean,
    singleLine: Boolean = false,
) {
    val valueInputState = rememberTextFieldState(value)
    val valueInputStateValue by rememberUpdatedState(value)
    val valueInputStateChange by rememberUpdatedState<(String) -> Unit>(onValueChange)
    LaunchedEffect(value) {
        if (value != valueInputState.text.toString()) valueInputState.setTextAndPlaceCursorAtEnd(value)
    }
    LaunchedEffect(valueInputState) {
        snapshotFlow { valueInputState.text.toString() }.collect {
            if (it != valueInputStateValue) valueInputStateChange(it)
        }
    }
    GlassTextField(
        inputTransformation = if (singleLine) {
            InputTransformation.maxLengthReject(120)
        } else null,
        lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 4),
        state = valueInputState,
        label = label,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    )
}
