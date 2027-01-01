package com.mutx163.qingyu.pages.sync

import androidx.compose.runtime.*
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.pages.ai.AiOperationResult
import com.mutx163.qingyu.pages.ai.AiUserActionRequest
import kotlinx.coroutines.launch

@Composable
fun AiSyncLoginActionHost(request: AiUserActionRequest, onResult: (AiOperationResult) -> Unit) {
    val session = remember(request.id) { AiSyncLoginSession.find(request.id) }
    if (session == null) {
        LaunchedEffect(request.id) { onResult(AiOperationResult.Failed("login_expired", SyncStrings.saveFailed.text)) }
        return
    }
    val scope = rememberCoroutineScope()
    val snackbar = LocalAppSnackbar.current
    var testing by remember(request.id) { mutableStateOf(false) }
    var connecting by remember(request.id) { mutableStateOf(false) }
    fun run(username: String, password: String, slot: Int, testOnly: Boolean) {
        if (testing || connecting || AiSyncLoginSession.find(request.id) !== session) return
        scope.launch {
            testing = testOnly
            connecting = !testOnly
            try {
                val result = session.perform(username, password, slot, testOnly)
                if (result is AiOperationResult.Failed) { snackbar.show(SyncStrings.localizeSyncError(result.code)); return@launch }
                onResult(result)
            } finally { testing = false; connecting = false }
        }
    }
    if (session.couple) {
        CoupleWebdavConnectSheet(true, CoupleTimetableSettingsLogic.sheetTexts(), session.username, session.slot, testing, connecting,
            onDismissRequest = { if (!connecting && !testing) onResult(AiOperationResult.Cancelled("login_cancelled")) },
            onTest = { username, password -> run(username, password, session.slot, true) },
            onConfirm = { username, password, slot -> run(username, password, slot, false) })
        return
    }
    WebdavConnectSheet(session.username, testing, connecting,
        onTestConnection = { username, password -> run(username, password, session.slot, true) },
        onConfirm = { username, password -> run(username, password, session.slot, false) },
        onCancel = { if (!connecting && !testing) onResult(AiOperationResult.Cancelled("login_cancelled")) })
}
