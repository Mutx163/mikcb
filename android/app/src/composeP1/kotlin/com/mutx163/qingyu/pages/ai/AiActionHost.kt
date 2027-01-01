package com.mutx163.qingyu.pages.ai

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.components.*
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.import.AiImportActionHost
import com.mutx163.qingyu.platform.permission.PermissionSystemActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AiActionHost(session: AiSessionViewModel, repository: TimetableRepository, onOpenPage: (String) -> Unit,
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
        key(token) { com.mutx163.qingyu.pages.import.warehouse.AiCourseAutoRefreshHost(request, repository, com.mutx163.qingyu.platform.OkHttpWarehouseFetch()) { finish(request.id, it) } }
        return
    }
    if (request.pageId?.startsWith("ai_import_") == true) {
        var recognizing by remember(token) { mutableStateOf<String?>(null) }
        QingyuSheet(show = true, onDismissRequest = { finish(request.id, AiOperationResult.Cancelled("ai_cancelled")) }, maxHeightFraction = 0.95f) {
            Column(Modifier.fillMaxWidth().fillMaxHeight(0.95f)) {
                AiSourcePreview(session.pendingSources.previews)
                Box(Modifier.weight(1f)) {
                    val target = recognizing
                    if (target != null) AiAttachmentRecognitionHost(session, request, token,
                        onCancel = { finish(request.id, AiOperationResult.Cancelled("ai_cancelled")) }, onRecognized = { json ->
                            com.mutx163.qingyu.pages.import.AiImportSessions.recognize(target, json)
                            recognizing = null
                        })
                    if (target == null) key(token) {
                        AiImportActionHost(request, repository, { finish(request.id, it) }, { onOpenPage("ai.assistant") },
                            onRecognizeAttachment = { recognizing = it })
                    }
                }
            }
        }
        return
    }
    if (request.kind in setOf(AiUserActionKind.OPEN_PAGE, AiUserActionKind.EDIT_SERVICE)) return
    val isConfirmation = request.kind == AiUserActionKind.CONFIRM
    val payload = remember(request.id) { MiniJson.parse(request.payloadJson) as Map<*, *> }
    var editing by remember(token) { mutableStateOf(false) }
    val originalCommand = payload["command"] as? Map<*, *>
    if (editing && originalCommand != null) {
        val command = AiProtocol.command(MiniJson.encode(originalCommand))
        val originalEntries = if (command.action == "propose_changes") command.changes else listOf(command)
        val originalJson = if (command.action == "propose_changes") originalCommand["changes"] as List<*> else listOf(originalCommand)
        QingyuSheet(show = true, maxHeightFraction = 0.95f, onDismissRequest = { editing = false }) {
            Column(Modifier.fillMaxWidth().fillMaxHeight(0.95f)) {
                AiSourcePreview(session.pendingSources.previews)
                Box(Modifier.weight(1f)) {
                AiImportReviewPage(command, onBack = { editing = false }, onConfirm = { edited ->
                    val commands = edited.changes.map { entry ->
                        val index = originalEntries.indexOfFirst { original ->
                            original.copy(name = entry.name, dayOfWeek = entry.dayOfWeek, startSection = entry.startSection, endSection = entry.endSection,
                                weeks = entry.weeks, teacher = entry.teacher, location = entry.location) == entry
                        }
                        check(index >= 0) { "ai_stale" }
                        (originalJson[index] as Map<*, *>) + mapOf("name" to entry.name, "dayOfWeek" to entry.dayOfWeek,
                            "startSection" to entry.startSection, "endSection" to entry.endSection, "weeks" to entry.weeks,
                            "teacher" to entry.teacher, "location" to entry.location)
                    }
                    finish(request.id, AiOperationResult.Completed(MiniJson.encode(mapOf("editedCommand" to mapOf("action" to "propose_changes", "changes" to commands)))))
                })
                }
            }
        }
        return
    }
    QingyuSheet(show = true, title = request.title, maxHeightFraction = 0.85f, onDismissRequest = {
        finish(request.id, AiOperationResult.Cancelled("ai_cancelled"))
    }) {
        Column(Modifier.fillMaxWidth().heightIn(max = 640.dp).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AiSourcePreview(session.pendingSources.previews)
            val diff = payload["diff"] as? List<*>
            QingyuPageList(innerPadding = PaddingValues(0.dp), modifier = Modifier.weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
            diff?.forEach { raw ->
                val row = raw as Map<*, *>
                item {
                QingyuCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(row["name"] as String, style = MiuixTheme.textStyles.body1)
                        row["before"]?.let { Text(AiStrings.before.text + "\n" + it, style = MiuixTheme.textStyles.body2) }
                        row["after"]?.let { Text(AiStrings.after.text + "\n" + it, style = MiuixTheme.textStyles.body2) }
                    }
                }
                }
            }
            val conflicts = payload["conflicts"] as? List<*>
            if (!conflicts.isNullOrEmpty()) item {
                QingyuCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(AiStrings.conflicts.text, style = MiuixTheme.textStyles.body1)
                        conflicts.forEach { conflict ->
                            if (conflict is String) Text(conflict, style = MiuixTheme.textStyles.body2)
                            if (conflict is Map<*, *>) {
                                listOf("left", "right").forEach { side ->
                                    val block = conflict[side] as Map<*, *>
                                    Text(listOf(block["title"], "${block["start"]}–${block["end"]}", block["location"]).filterNotNull().joinToString(" · "), style = MiuixTheme.textStyles.body2)
                                }
                            }
                        }
                    }
                }
            }
            val affected = payload["affectedProfiles"] as? List<*>
            if (!affected.isNullOrEmpty()) item {
                QingyuCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(AiStrings.affectedProfiles.text, style = MiuixTheme.textStyles.body1)
                        affected.forEach { profile ->
                            Text(if (profile is String) profile else (profile as Map<*, *>)["name"] as String, style = MiuixTheme.textStyles.body2)
                        }
                    }
                }
            }
            if (diff == null && isConfirmation) item { Text(payload.entries.joinToString("\n") { (key, value) -> "$key: $value" }, style = MiuixTheme.textStyles.body2) }
            if (request.kind == AiUserActionKind.LOGIN) item { Text(AiStrings.continuationUnavailable.text, style = MiuixTheme.textStyles.body2) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(text = AiStrings.cancel.text, onClick = { finish(request.id, AiOperationResult.Cancelled("ai_cancelled")) }, modifier = Modifier.weight(1f))
                if (originalCommand != null) TextButton(text = AiStrings.editProposal.text, onClick = { editing = true }, modifier = Modifier.weight(1f))
                if (isConfirmation) Button(onClick = { finish(request.id, AiOperationResult.Completed("confirmed")) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColorsPrimary()) {
                    Text(if ((payload["conflicts"] as? List<*>)?.isNotEmpty() == true) AiStrings.allowConflict.text else AiStrings.confirm.text)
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
