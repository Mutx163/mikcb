package com.mutx163.qingyu.pages.sync

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.AiOperationResult
import com.mutx163.qingyu.pages.ai.AiUserActionRequest
import com.mutx163.qingyu.sync.SyncConflictChoice

@Composable
fun AiSyncConflictActionHost(request: AiUserActionRequest, onResult: (AiOperationResult) -> Unit) {
    val conflict = remember(request.id) { AiSyncConflictSession.find(request.id) }
    if (conflict == null) {
        LaunchedEffect(request.id) { onResult(AiOperationResult.Failed("conflict_expired", SyncStrings.saveFailed.text)) }
        return
    }
    SyncConflictChoiceDialog(conflict, false, onChoice = { choice ->
        if (AiSyncConflictSession.find(request.id) !== conflict) return@SyncConflictChoiceDialog
        request.authorize?.invoke()?.let { onResult(it); return@SyncConflictChoiceDialog }
        if (choice == SyncConflictChoice.CANCEL) {
            onResult(AiOperationResult.Cancelled("sync_cancelled"))
            return@SyncConflictChoiceDialog
        }
        onResult(AiOperationResult.Completed(MiniJson.encode(mapOf("choice" to choice.name))))
    }, onDismiss = { onResult(AiOperationResult.Cancelled("sync_cancelled")) })
}
