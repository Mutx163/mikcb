package com.mutx163.qingyu.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.diagnostics.ProblemReportBundle
import com.mutx163.qingyu.pages.diagnostics.ProblemReportProgress
import com.mutx163.qingyu.core.MiniJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

internal class AiProblemReportSession(val bundle: ProblemReportBundle, val includeTimetable: Boolean, val save: Boolean,
    val execution: AiExecutionContext, val commitState: AiOperationCommitState?) {
    val progress = ProblemReportProgress { commitState?.record(AiOperationResult.Completed(MiniJson.encode(it))) }

    fun finished(result: AiOperationResult) {
        when (result) {
            is AiOperationResult.Cancelled -> progress.finished("cancelled", result.reason)
            is AiOperationResult.Failed -> progress.finished("failed", result.code)
            is AiOperationResult.Completed -> progress.finished("completed")
            is AiOperationResult.NeedsUserAction -> Unit
        }
    }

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
        session.finished(result)
        onResult(result)
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) {
            complete(AiOperationResult.Cancelled("save_cancelled"))
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            session.execution.checkpoint()?.let { complete(it); return@launch }
            val result = withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
                if (AiProblemReportSession.find(request.id) !== session) return@withContext AiOperationResult.Failed("report_expired", "report_expired")
                session.execution.checkpoint()?.let { return@withContext it }
                val saved = session.progress.saveZip(selectedExport) { context.contentResolver.openOutputStream(uri) }
                val facts = MiniJson.encode(session.progress.facts())
                if (saved) AiOperationResult.Completed(facts) else AiOperationResult.Failed("save_failed", facts)
            }
            complete(result)
        }
    }
    LaunchedEffect(request.id) {
        request.authorize?.invoke()?.let { complete(it); return@LaunchedEffect }
        if (session.save) save.launch("qingyu-report-${session.bundle.toMillis}.zip")
    }
    if (session.save) return
    ProblemReportBundleSheet(session.bundle,
        onDismiss = { complete(AiOperationResult.Cancelled("report_cancelled")) },
        initialIncludeTimetable = session.includeTimetable,
        authorize = { AiProblemReportSession.find(request.id) === session && session.execution.authorize?.invoke() == null }, onOutcome = ::complete,
        progress = session.progress,
        saveOverride = { bundle -> selectedExport = bundle; save.launch("qingyu-report-${session.bundle.toMillis}.zip") })
}
