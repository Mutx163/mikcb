package com.mutx163.qingyu.pages.import

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.*
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.AiOperationResult
import com.mutx163.qingyu.pages.ai.AiUserActionRequest
import com.mutx163.qingyu.pages.import.warehouse.AiImageCourseImportHost
import com.mutx163.qingyu.pages.import.warehouse.AiWarehouseImportHost
import com.mutx163.qingyu.platform.OkHttpWarehouseFetch
import com.mutx163.qingyu.pages.ai.AiStrings

/** 壳的待操作面板直接嵌入本宿主；返回值只来自原确认的真实落盘结果。 */
@Composable
fun AiImportActionHost(
    request: AiUserActionRequest,
    repository: TimetableRepository,
    onResult: (AiOperationResult) -> Unit,
    onOpenAssistant: (() -> Unit)? = null,
    onRecognizeAttachment: ((String) -> Unit)? = null,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    if (request.pageId == "ai_import_template") {
        LaunchedEffect(request.id) {
            request.authorize?.invoke()?.let { onResult(it); return@LaunchedEffect }
            when (val outcome = com.mutx163.qingyu.platform.AndroidImportTemplateSharer(context).shareTemplate()) {
                is com.mutx163.qingyu.platform.AndroidImportTemplateSharer.Outcome.Failed ->
                    onResult(AiOperationResult.Failed("ai_share_failed", outcome.reason.name))
                is com.mutx163.qingyu.platform.AndroidImportTemplateSharer.Outcome.Launched ->
                    AiOperationResult.Completed(MiniJson.encode(mapOf("status" to "external_started", "fileName" to outcome.fileName, "delivered" to null))).let {
                        request.recordCommitted?.invoke(it)
                        onResult(it)
                    }
            }
        }
        return
    }
    if (request.pageId == "ai_import_warehouse_action") {
        LaunchedEffect(request.id) {
            request.authorize?.invoke()?.let { onResult(it); return@LaunchedEffect }
            val payload = MiniJson.parse(request.payloadJson) as Map<*, *>
            val text = payload["text"] as String
            try {
                val completed = when (payload["action"]) {
                    "copy_log", "copy_address" -> {
                        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("warehouse-log", text))
                        AiOperationResult.Completed(MiniJson.encode(mapOf("status" to "copied")))
                    }
                    else -> {
                        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, text)
                        }
                        context.startActivity(android.content.Intent.createChooser(intent, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                        AiOperationResult.Completed(MiniJson.encode(mapOf("status" to "external_started", "delivered" to null)))
                    }
                }
                request.recordCommitted?.invoke(completed)
                onResult(completed)
            } catch (error: android.content.ActivityNotFoundException) {
                onResult(AiOperationResult.Failed("ai_share_failed", error.message ?: AiStrings.error.text))
            }
        }
        return
    }
    val session = AiImportSessions.find(request.id)
    if (session == null) {
        LaunchedEffect(request.id) { onResult(AiOperationResult.Failed("ai_import_expired", AiStrings.interruptedHint.text)) }
        return
    }
    fun cancel() {
        session.confirmation.cancel()
        onResult(AiOperationResult.Cancelled(AiStrings.cancelled.text))
    }
    fun imported(profileId: String) {
        val applied = session.confirmation.appliedResult
        if (applied == null) { onResult(AiOperationResult.Failed("ai_import_not_applied", AiStrings.error.text)); return }
        onResult(AiOperationResult.Completed(MiniJson.encode(mapOf("profileId" to profileId, "importedCount" to applied.importedCount))))
    }
    var file by remember(request.id) { mutableStateOf(session.file) }
    DisposableEffect(session) {
        val subscription = session.observe { file = session.file }
        onDispose { subscription.close() }
    }
    file?.let { review ->
        FileReviewHost(review, session.confirmation, ::cancel, ::imported)
        return
    }
    when (session.source) {
        "ics" -> IcsImportHost(repository, ::cancel, session.confirmation, ::imported)
        "spreadsheet" -> SpreadsheetImportHost(repository, ::cancel, session.confirmation, ::imported)
        "image" -> {
            LaunchedEffect(request.id) {
                if (onRecognizeAttachment == null) {
                    onResult(AiOperationResult.Failed("ai_attachment_host_required", AiStrings.continuationUnavailable.text))
                    return@LaunchedEffect
                }
                onRecognizeAttachment(request.id)
            }
        }
        "paste" -> AiImageCourseImportHost(repository, ::cancel, onOpenAssistant, session.confirmation, ::imported)
        "warehouse" -> AiWarehouseImportHost(request, repository, session.confirmation, androidx.compose.runtime.remember { OkHttpWarehouseFetch() }, onResult)
        else -> LaunchedEffect(request.id) { onResult(AiOperationResult.Failed("ai_import_host_required", AiStrings.continuationUnavailable.text)) }
    }
}
