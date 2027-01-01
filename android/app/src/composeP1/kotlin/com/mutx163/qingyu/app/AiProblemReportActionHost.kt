package com.mutx163.qingyu.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.diagnostics.ProblemReportBundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

internal class AiProblemReportSession(val bundle: ProblemReportBundle, val includeTimetable: Boolean, val save: Boolean,
    val execution: AiExecutionContext, val commitState: AiOperationCommitState?) {
    companion object {
        private val sessions = ConcurrentHashMap<String, AiProblemReportSession>()
        fun register(id: String, session: AiProblemReportSession) { check(sessions.putIfAbsent(id, session) == null) }
        fun find(id: String) = sessions[id]
        fun remove(id: String) { sessions.remove(id) }
    }
}

@Composable
fun AiProblemReportActionHost(request: AiUserActionRequest, onResult: (AiOperationResult) -> Unit) {
    val session = remember(request.id) { AiProblemReportSession.find(request.id) }
    if (session == null) {
        LaunchedEffect(request.id) { onResult(AiOperationResult.Failed("report_expired", "report_expired")) }
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedExport by remember(request.id) { mutableStateOf(session.bundle.forExport(session.includeTimetable)) }
    fun complete(result: AiOperationResult) {
        if (result is AiOperationResult.Completed) { session.commitState?.record(result); request.recordCommitted?.invoke(result) }
        onResult(result)
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) {
            onResult(AiOperationResult.Cancelled("save_cancelled"))
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            session.execution.checkpoint()?.let { onResult(it); return@launch }
            val result = withContext(Dispatchers.IO) {
                if (AiProblemReportSession.find(request.id) !== session) return@withContext AiOperationResult.Failed("report_expired", "report_expired")
                session.execution.checkpoint()?.let { return@withContext it }
                try {
                    val started = AiOperationResult.Completed("{\"status\":\"save_started\",\"saved\":null}")
                    session.commitState?.record(started)
                    request.recordCommitted?.invoke(started)
                    val output = context.contentResolver.openOutputStream(uri) ?: return@withContext AiOperationResult.Failed("save_failed", "save_failed")
                    selectedExport.writeZip(output)
                    AiOperationResult.Completed("{\"saved\":true,\"mimeType\":\"application/zip\"}").also { session.commitState?.record(it); request.recordCommitted?.invoke(it) }
                } catch (failure: java.io.IOException) { AiOperationResult.Failed("save_failed", failure.message ?: "save_failed") }
                catch (failure: SecurityException) { AiOperationResult.Failed("save_failed", failure.message ?: "save_failed") }
            }
            complete(result)
        }
    }
    LaunchedEffect(request.id) {
        if (session.save) save.launch("qingyu-report-${session.bundle.toMillis}.zip")
    }
    if (session.save) return
    ProblemReportBundleSheet(session.bundle,
        onDismiss = { onResult(AiOperationResult.Cancelled("report_cancelled")) },
        initialIncludeTimetable = session.includeTimetable,
        authorize = { AiProblemReportSession.find(request.id) === session && session.execution.authorize?.invoke() == null }, onOutcome = ::complete,
        onCommitted = { session.commitState?.record(it); request.recordCommitted?.invoke(it) },
        saveOverride = { bundle -> selectedExport = bundle; save.launch("qingyu-report-${session.bundle.toMillis}.zip") })
}
