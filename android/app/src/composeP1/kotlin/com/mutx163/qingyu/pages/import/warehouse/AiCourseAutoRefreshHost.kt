package com.mutx163.qingyu.pages.import.warehouse

import androidx.compose.runtime.*
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.AiOperationResult
import com.mutx163.qingyu.pages.ai.AiUserActionRequest
import com.mutx163.qingyu.pages.ai.AiStrings
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import com.mutx163.qingyu.transfer.SchoolCourseApply
import com.mutx163.qingyu.transfer.SchoolCourseUpdate
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

/** 由AI待交互面板嵌入；读取与核对沿用原教务执行和选择组件。 */
@Composable
fun AiCourseAutoRefreshHost(request: AiUserActionRequest, repository: TimetableRepository, fetch: WarehouseFetch, onResult: (AiOperationResult) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { PrefsKeyValueStore(context) }
    val store = remember(prefs) { WarehouseBoundCourseCheckStore(prefs) }
    val before = remember(request.id) { repository.snapshot }
    val action = remember(request.id) { (MiniJson.parse(request.payloadJson) as Map<*, *>)["action"] as String }
    var run by remember(request.id) { mutableStateOf<CheckRun?>(null) }
    var update by remember(request.id) { mutableStateOf<SchoolCourseUpdate?>(null) }
    var saving by remember(request.id) { mutableStateOf(false) }
    DisposableEffect(request.id) { onDispose { WarehouseCourseCheckGate.release(repository, request.id) } }
    LaunchedEffect(request.id) {
        request.authorize?.invoke()?.let { onResult(it); return@LaunchedEffect }
        if (request.profileId != before.activeProfileId) { onResult(AiOperationResult.Failed("ai_stale", AiStrings.stale.text)); return@LaunchedEffect }
        if (!WarehouseCourseCheckGate.acquire(repository, request.id)) {
            onResult(AiOperationResult.Failed("ai_school_check_busy", WarehouseStrings.schoolChecking.text))
            return@LaunchedEffect
        }
        if (action == "review") {
            update = withContext(Dispatchers.IO) { store.draft(before) }
            if (update == null) onResult(AiOperationResult.Failed("ai_update_missing", WarehouseStrings.schoolCheckUnchanged.text))
            return@LaunchedEffect
        }
        val binding = withContext(Dispatchers.IO) { store.binding(before) }
        if (binding == null) { onResult(AiOperationResult.Failed("ai_source_missing", AiStrings.missingInfo.text)); return@LaunchedEffect }
        val authorization = withContext(Dispatchers.IO) {
            request.authorize?.invoke()?.let { return@withContext it }
            store.recordAttempt(binding, LocalDateTime.now())
            null
        }
        if (authorization != null) { onResult(authorization); return@LaunchedEffect }
        run = CheckRun(binding, WarehouseCourseCheck(before), automatic = false)
    }
    run?.let { current ->
        ReadSchoolCourses(current, prefs, fetch) { result ->
            if (run !== current) return@ReadSchoolCourses
            run = null
            if (result == null) { onResult(AiOperationResult.Failed("ai_school_login_required", WarehouseStrings.schoolManual.text)); return@ReadSchoolCourses }
            if (!result.appliesTo(repository.snapshot)) { onResult(AiOperationResult.Failed("ai_stale", AiStrings.stale.text)); return@ReadSchoolCourses }
            scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    request.authorize?.invoke()?.let { return@withContext it }
                    val changed = store.saveDraft(current.binding, result)
                    store.recordSuccess(current.binding, LocalDateTime.now())
                    val completed = AiOperationResult.Completed(MiniJson.encode(mapOf("status" to when (changed) { true -> "pending_review"; false -> "unchanged_or_ignored" },
                        "added" to 0, "updated" to 0, "pendingChanges" to when (changed) { true -> result.changes.size; false -> 0 },
                        "pendingReview" to when (changed) { true -> result.review.size; false -> 0 })))
                    request.recordCommitted?.invoke(completed)
                    completed
                }
                if (saved is AiOperationResult.Failed) { onResult(saved); return@launch }
                if (store.draft(repository.snapshot) == null) { onResult(saved); return@launch }
                update = result
            }
        }
    }
    WarehouseSchoolCourseUpdateSheet(
        update = update,
        onDismiss = { if (!saving) { update = null; onResult(AiOperationResult.Cancelled(AiStrings.cancelled.text)) } },
        onIgnore = {
            if (!saving) scope.launch {
                val current = requireNotNull(update)
                val result = withContext(Dispatchers.IO) {
                    request.authorize?.invoke()?.let { return@withContext it }
                    store.ignore(current)
                    AiOperationResult.Completed(MiniJson.encode(mapOf(
                        "status" to "ignored", "ignoredChanges" to current.changes.size, "ignoredReview" to current.review.size))).also {
                        request.recordCommitted?.invoke(it)
                    }
                }
                update = null
                onResult(result)
            }
        },
        onApply = { selected ->
            if (!saving) {
                saving = true
                val current = requireNotNull(update)
                scope.launch {
                    try {
                        val result = withContext(Dispatchers.IO) {
                            request.authorize?.invoke()?.let { return@withContext it }
                            val status = repository.applySchoolCourseUpdate(current, selected)
                            if (status == SchoolCourseApply.STALE) return@withContext AiOperationResult.Failed("ai_stale", AiStrings.stale.text)
                            val applied = current.changes.filterIndexed { index, _ -> index in selected && status == SchoolCourseApply.APPLIED }
                            val remaining = current.changes.filterIndexed { index, _ -> index !in selected }
                            val completed = AiOperationResult.Completed(MiniJson.encode(mapOf("status" to status.name,
                                "added" to applied.count { it.before == null }, "updated" to applied.count { it.before != null },
                                "skipped" to current.changes.size - applied.size, "pendingReview" to current.review.size)))
                            request.recordCommitted?.invoke(completed)
                            val binding = store.binding(repository.snapshot)
                            if (binding != null) store.saveDraft(binding, SchoolCourseUpdate(repository.snapshot, remaining, current.review))
                            completed
                        }
                        if (result is AiOperationResult.Failed) { onResult(result); return@launch }
                        update = null
                        onResult(result)
                    } catch (error: java.io.IOException) {
                        onResult(AiOperationResult.Failed("ai_save_failed", error.message ?: WarehouseStrings.saveFailed.text))
                    } finally { saving = false }
                }
            }
        },
    )
}
