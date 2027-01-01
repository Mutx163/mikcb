package com.mutx163.qingyu.pages.ai

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.components.*
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.course.CourseFollowupStrings
import com.mutx163.qingyu.pages.diagnostics.DiagnosticsStrings
import com.mutx163.qingyu.pages.import.AiImportActionHost
import com.mutx163.qingyu.pages.import.warehouse.WarehouseFetch
import com.mutx163.qingyu.platform.permission.PermissionSystemActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AiActionHost(session: AiSessionViewModel, repository: TimetableRepository,
    warehouseFetch: WarehouseFetch, createAiClient: () -> AiClient, onOpenPage: (String) -> Unit,
    onNavigate: (AiUserActionRequest) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pending = session.pending
    val token = session.actionToken
    fun finish(id: String, result: AiOperationResult) = session.complete(id, result, token)
    var inFlight by rememberSaveable { mutableStateOf<String?>(null) }
    var inFlightPayload by rememberSaveable { mutableStateOf("") }
    var inFlightToken by rememberSaveable { mutableIntStateOf(0) }
    var launchedToken by rememberSaveable { mutableIntStateOf(-1) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val id = inFlight
        val responseToken = inFlightToken
        inFlight = null
        if (id != null && session.isCurrent(id, responseToken)) {
            val result = if (uri == null) AiOperationResult.Cancelled("ai_cancelled")
                else AiOperationResult.Completed(MiniJson.encode(mapOf("uri" to uri.toString())))
            session.complete(id, result, responseToken)
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val id = inFlight
        val responseToken = inFlightToken
        val payload = inFlightPayload
        val original = session.pending
        inFlight = null
        if (id != null && session.isCurrent(id, responseToken)) scope.launch {
            val result = when (uri) {
                null -> AiOperationResult.Cancelled("ai_cancelled")
                else -> try {
                    val data = MiniJson.parse(payload) as Map<*, *>
                    withContext(Dispatchers.IO) {
                        if (!session.isCurrent(id, responseToken)) return@withContext AiOperationResult.Cancelled("ai_cancelled")
                        context.contentResolver.openOutputStream(uri)!!.use { it.write((data["content"] as String).toByteArray()) }
                        AiOperationResult.Completed(MiniJson.encode(mapOf("status" to "saved", "uri" to uri.toString()))).also { original?.recordCommitted?.invoke(it) }
                    }
                } catch (error: Exception) { AiOperationResult.Failed("ai_file_failed", error.message.orEmpty()) }
            }
            session.complete(id, result, responseToken)
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val id = inFlight
        val responseToken = inFlightToken
        inFlight = null
        if (id != null) session.complete(id, if (result.isNotEmpty() && result.values.all { it }) AiOperationResult.Completed("granted")
            else AiOperationResult.Failed("ai_permission_denied", "ai_permission_denied"), responseToken)
    }
    val settingsAction = pending?.let { com.mutx163.qingyu.app.isAiSettingsAction(it) } == true
    LaunchedEffect(token) {
        val request = pending ?: return@LaunchedEffect
        if (settingsAction || request.pageId in setOf("ai.sync.login", "ai.sync.conflict", "ai.transfer.qr", "ai.problem.report", "ai.pickup")) return@LaunchedEffect
        if (!session.isCurrent(request.id, token)) return@LaunchedEffect
        val payload = MiniJson.parse(request.payloadJson) as Map<*, *>
        if (request.kind == AiUserActionKind.OPEN_PAGE) {
            val target = request.pageId
            if (target == null) { finish(request.id, AiOperationResult.Failed("ai_page_missing", "ai_page_missing")); return@LaunchedEffect }
            onNavigate(request)
            finish(request.id, AiOperationResult.Completed(MiniJson.encode(mapOf("status" to "opened", "pageId" to target))))
            return@LaunchedEffect
        }
        if (request.kind == AiUserActionKind.EDIT_SERVICE) { onOpenPage("ai.settings"); return@LaunchedEffect }
        if (launchedToken == token) return@LaunchedEffect
        if (inFlight != null) { finish(request.id, AiOperationResult.Failed("ai_interaction_busy", "ai_interaction_busy")); return@LaunchedEffect }
        if (request.kind in setOf(AiUserActionKind.PICK_FILE, AiUserActionKind.PICK_IMAGE)) {
            inFlight = request.id
            inFlightToken = token
            launchedToken = token
            val types = (payload["mimeTypes"] as? List<*>)?.map { it as String }?.toTypedArray()
                ?: arrayOf(if (request.kind == AiUserActionKind.PICK_IMAGE) "image/*" else "*/*")
            picker.launch(types)
            return@LaunchedEffect
        }
        if (request.kind == AiUserActionKind.REQUEST_PERMISSION) {
            val permissions = (payload["permissions"] as? List<*>)?.map { it as String } ?: emptyList()
            if (permissions.isEmpty()) { finish(request.id, AiOperationResult.Failed("ai_permission_missing", "ai_permission_missing")); return@LaunchedEffect }
            if (permissions.all { PermissionSystemActions.isGranted(context, it) }) { finish(request.id, AiOperationResult.Completed("granted")); return@LaunchedEffect }
            inFlight = request.id
            inFlightToken = token
            launchedToken = token
            permission.launch(permissions.toTypedArray())
            return@LaunchedEffect
        }
        if (request.kind == AiUserActionKind.SHARE && payload["action"] == "save_file") {
            inFlight = request.id
            inFlightToken = token
            launchedToken = token
            inFlightPayload = request.payloadJson
            save.launch(payload["fileName"] as String)
        }
    }
    val interrupted = session.interrupted
    QingyuSheet(show = interrupted != null, title = AiStrings.interrupted.text, onDismissRequest = session::dismissInterrupted) {
        Text(AiStrings.interruptedHint.text, Modifier.padding(20.dp), style = MiuixTheme.textStyles.body2)
        TextButton(text = AiStrings.resumeRequest.text, onClick = { session.resumeInterrupted(); onOpenPage("ai.assistant") }, modifier = Modifier.fillMaxWidth())
        TextButton(text = AiStrings.cancel.text, onClick = session::dismissInterrupted, modifier = Modifier.fillMaxWidth())
    }
    val request = pending ?: return
    if (request.pageId == "ai.problem.report") {
        key(token) { com.mutx163.qingyu.app.AiProblemReportActionHost(request) { finish(request.id, it) } }
        return
    }
    if (request.pageId == "ai.pickup") {
        key(token) { com.mutx163.qingyu.pages.transfer.AiPickupActionHost(request) { finish(request.id, it) } }
        return
    }
    if (settingsAction) {
        key(token) { com.mutx163.qingyu.app.AiSettingsActionHost(request, repository, actionToken = token) { finish(request.id, it) } }
        return
    }
    if (request.pageId == "ai.sync.login") {
        key(token) { com.mutx163.qingyu.pages.sync.AiSyncLoginActionHost(request) { finish(request.id, it) } }
        return
    }
    if (request.pageId == "ai.sync.conflict") {
        key(token) { com.mutx163.qingyu.pages.sync.AiSyncConflictActionHost(request) { finish(request.id, it) } }
        return
    }
    if (request.pageId == "ai.transfer.qr") {
        key(token) { com.mutx163.qingyu.pages.transfer.AiQrTransferActionHost(request) { finish(request.id, it) } }
        return
    }
    if (request.pageId == "ai_course_auto_refresh") {
        key(token) { com.mutx163.qingyu.pages.import.warehouse.AiCourseAutoRefreshHost(request, repository, warehouseFetch) { finish(request.id, it) } }
        return
    }
    if (request.pageId?.startsWith("ai_import_") == true) {
        var recognizing by remember(token) { mutableStateOf<String?>(null) }
        QingyuSheet(show = true, onDismissRequest = { finish(request.id, AiOperationResult.Cancelled("ai_cancelled")) }, maxHeightFraction = 0.88f) {
            Column(Modifier.fillMaxWidth().fillMaxHeight()) {
                AiSourcePreview(session.pendingSources.previews)
                Box(Modifier.weight(1f)) {
                    val target = recognizing
                    if (target != null) AiAttachmentRecognitionHost(session, request, token, createAiClient,
                        onCancel = { finish(request.id, AiOperationResult.Cancelled("ai_cancelled")) }, onRecognized = { json ->
                            com.mutx163.qingyu.pages.import.AiImportSessions.recognize(target, json)
                            recognizing = null
                        })
                    if (target == null) key(token) {
                        AiImportActionHost(request, repository, warehouseFetch, { finish(request.id, it) }, { onOpenPage("ai.assistant") },
                            onRecognizeAttachment = { recognizing = it })
                    }
                }
            }
        }
        return
    }
    if (request.kind in setOf(AiUserActionKind.OPEN_PAGE, AiUserActionKind.EDIT_SERVICE)) return
    val isConfirmation = request.kind == AiUserActionKind.CONFIRM
    val payload = remember(token) { MiniJson.parse(request.payloadJson) as Map<*, *> }
    var editing by remember(token) { mutableStateOf(false) }
    val originalCommand = payload["command"] as? Map<*, *>
    if (editing && originalCommand != null) {
        QingyuSheet(show = true, maxHeightFraction = 0.88f, onDismissRequest = { editing = false }) {
            Column(Modifier.fillMaxWidth().fillMaxHeight()) {
                AiSourcePreview(session.pendingSources.previews)
                Box(Modifier.weight(1f)) {
                    AiImportReviewPage(originalCommand, snapshot = repository.snapshot, onBack = { editing = false }) { edited ->
                        finish(request.id, AiOperationResult.Completed(MiniJson.encode(mapOf("editedCommand" to edited))))
                    }
                }
            }
        }
        return
    }
    val diff = payload["diff"] as? List<*>
    val missingTarget = when (payload["action"]) {
        "delete_debug", "delete_service" -> payload["id"] == null
        "delete_macro" -> payload["schoolId"] == null || payload["adapterId"] == null
        else -> false
    }
    if (isConfirmation && missingTarget) {
        LaunchedEffect(token) { finish(request.id, AiOperationResult.Failed("ai_target_missing", AiStrings.missingInfo.text)) }
        return
    }
    val conflicts = (payload["conflicts"] as? List<*>).orEmpty()
    val clearLogs = isConfirmation && (request.title == "diagnostics_clear_logs" ||
        payload["page"] == "logs" && payload["action"] == "clear")
    val confirmation = when {
        clearLogs -> DiagnosticsStrings.appLogsClearAction.text to AiStrings.clearLogsBody.text
        isConfirmation && diff == null -> aiConfirmationText(request, payload, repository.snapshot)
        else -> null
    }
    QingyuSheet(show = true, title = confirmation?.first ?: request.title, maxHeightFraction = 0.85f, onDismissRequest = {
        finish(request.id, AiOperationResult.Cancelled("ai_cancelled"))
    }) {
        Column(Modifier.fillMaxWidth().heightIn(max = 640.dp).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AiSourcePreview(session.pendingSources.previews)
            QingyuPageList(innerPadding = PaddingValues(0.dp), modifier = Modifier.weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                diff?.forEachIndexed { index, raw ->
                    val row = raw as Map<*, *>
                    item {
                        QingyuCard(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(row["name"] as String, modifier = Modifier.weight(1f),
                                    style = MiuixTheme.textStyles.title4.shiftWeight(QingyuWeightDelta.MEDIUM))
                                if (index == 0 && originalCommand != null) {
                                    Button(onClick = { editing = true }, insideMargin = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                        colors = ButtonDefaults.buttonColors(color = androidx.compose.ui.graphics.Color.Transparent,
                                            contentColor = MiuixTheme.colorScheme.primary)) {
                                        Icon(MiuixIcons.Symbol.Edit.toImageVector(), contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text(AiStrings.editProposal.text, style = MiuixTheme.textStyles.body2)
                                    }
                                }
                            }
                            row["before"]?.let { AiChangeValue(AiStrings.before.text, it as String, false) }
                            row["after"]?.let { AiChangeValue(AiStrings.after.text, it as String, true) }
                        }
                    }
                }
                if (diff.isNullOrEmpty() && originalCommand != null) item {
                    TextButton(text = AiStrings.editProposal.text, onClick = { editing = true })
                }
                if (conflicts.isNotEmpty()) item {
                    QingyuCard(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                        Text(AiStrings.conflicts.text, style = MiuixTheme.textStyles.body1.shiftWeight(QingyuWeightDelta.MEDIUM),
                            color = MiuixTheme.colorScheme.error)
                        conflicts.forEach { conflict ->
                            if (conflict is String) Text(conflict, style = MiuixTheme.textStyles.body2)
                            if (conflict is Map<*, *>) {
                                Spacer(Modifier.height(8.dp))
                                listOf("left", "right").forEach { side ->
                                    val block = conflict[side] as Map<*, *>
                                    val start = java.time.LocalDateTime.parse(block["start"] as String)
                                    val end = java.time.LocalDateTime.parse(block["end"] as String)
                                    val until = if (end.toLocalDate() == start.toLocalDate()) end.toLocalTime().toString() else end.toString().replace('T', ' ')
                                    Text(listOfNotNull(block["title"], "${start.toLocalDate()} ${start.toLocalTime()}–$until",
                                        (block["location"] as? String)?.takeIf(String::isNotBlank)).joinToString(" · "), style = MiuixTheme.textStyles.body2)
                                }
                            }
                        }
                    }
                }
                val affected = payload["affectedProfiles"] as? List<*>
                if (!affected.isNullOrEmpty()) item {
                    QingyuCard(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                        Text(AiStrings.affectedProfiles.text, style = MiuixTheme.textStyles.body1.shiftWeight(QingyuWeightDelta.MEDIUM))
                        affected.forEach { profile ->
                            Text(if (profile is String) profile else (profile as Map<*, *>)["name"] as String,
                                modifier = Modifier.padding(top = 6.dp), style = MiuixTheme.textStyles.body2)
                        }
                    }
                }
                if (confirmation != null && confirmation.second.isNotBlank()) item {
                    Text(confirmation.second, style = MiuixTheme.textStyles.body2)
                }
                if (request.kind == AiUserActionKind.LOGIN) item { Text(AiStrings.continuationUnavailable.text, style = MiuixTheme.textStyles.body2) }
            }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { finish(request.id, AiOperationResult.Cancelled("ai_cancelled")) },
                    modifier = Modifier.weight(1f).fillMaxHeight()) {
                    Text(AiStrings.cancel.text, textAlign = TextAlign.Center)
                }
                if (isConfirmation) Button(
                    onClick = { finish(request.id, AiOperationResult.Completed("confirmed")) },
                    modifier = Modifier.weight(if (conflicts.isEmpty()) 1f else 1.65f).fillMaxHeight(),
                    colors = if (clearLogs) ButtonDefaults.buttonColors(
                        color = MiuixTheme.colorScheme.error, contentColor = MiuixTheme.colorScheme.onError,
                    ) else ButtonDefaults.buttonColorsPrimary(),
                ) {
                    val label = when {
                        clearLogs -> CourseFollowupStrings.clearAction
                        conflicts.isNotEmpty() -> AiStrings.allowConflict
                        else -> AiStrings.confirm
                    }
                    Text(label.text, textAlign = TextAlign.Center)
                }
                if (request.kind == AiUserActionKind.SHARE && payload["action"] != "save_file") Button(onClick = {
                    if (!session.isCurrent(request.id, token)) return@Button
                    val content = payload["content"] as? String ?: payload["text"] as? String ?: request.title
                    val outcome = com.mutx163.qingyu.platform.AndroidTransferShareAdapter(context).share(
                        payload["fileName"] as? String ?: "qingyu.txt", content, payload["text"] as? String ?: request.title,
                        request.title, payload["mimeType"] as? String ?: "text/plain")
                    val result = when (outcome) {
                        is com.mutx163.qingyu.platform.AndroidTransferShareAdapter.Outcome.Launched -> AiOperationResult.Completed("{\"status\":\"external_started\",\"delivered\":null}")
                        is com.mutx163.qingyu.platform.AndroidTransferShareAdapter.Outcome.Failed -> AiOperationResult.Failed("ai_share_failed", outcome.failure.toString())
                    }
                    if (result is AiOperationResult.Completed) request.recordCommitted?.invoke(result)
                    finish(request.id, result)
                }) { Text(AiStrings.share.text) }
            }
        }
    }
}

@Composable
private fun AiChangeValue(label: String, value: String, changed: Boolean) {
    Text(label, Modifier.padding(top = 8.dp, bottom = 2.dp), style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    Text(value, style = MiuixTheme.textStyles.body2,
        color = if (changed) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface)
}

@Composable
private fun AiSourcePreview(images: List<String>) {
    if (images.isEmpty()) return
    var expanded by remember(images) { mutableStateOf(false) }
    TextButton(text = AiStrings.viewSource.text, onClick = { expanded = !expanded })
    if (expanded) Row(Modifier.fillMaxWidth().heightIn(max = 180.dp)) {
        images.forEach { data ->
            val bytes = remember(data) { android.util.Base64.decode(data.substringAfter(','), android.util.Base64.DEFAULT) }
            coil3.compose.AsyncImage(model = bytes, contentDescription = AiStrings.viewSource.text, modifier = Modifier.weight(1f).heightIn(max = 180.dp))
        }
    }
}
