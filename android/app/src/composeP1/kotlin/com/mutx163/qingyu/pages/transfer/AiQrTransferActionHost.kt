package com.mutx163.qingyu.pages.transfer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.mutx163.qingyu.pages.ai.AiOperationResult
import com.mutx163.qingyu.pages.ai.AiUserActionRequest

@Composable
fun AiQrTransferActionHost(request: AiUserActionRequest, onResult: (AiOperationResult) -> Unit) {
    val session = remember(request.id) { AiQrTransferSession.find(request.id) }
    if (session == null) {
        LaunchedEffect(request.id) { onResult(AiOperationResult.Failed("qr_expired", TransferStrings.restoreFromFile.text)) }
        return
    }
    val outbound = session.outbound
    if (outbound != null) {
        val send = remember(request.id) { QrTransferSendSession.prepare(outbound) }
        LaunchedEffect(request.id) {
            request.authorize?.invoke()?.let { onResult(it); return@LaunchedEffect }
            request.recordCommitted?.invoke(AiOperationResult.Completed("{\"status\":\"sending_started\",\"receivedByPeer\":null}"))
        }
        QrTransferSendHost(send,
            onBack = { onResult(AiOperationResult.Completed("{\"status\":\"stopped\",\"receivedByPeer\":null}")) },
            onStop = { onResult(AiOperationResult.Completed("{\"status\":\"stopped\",\"receivedByPeer\":null}")) })
        return
    }
    QrTransferScanHost(onBack = { onResult(AiOperationResult.Cancelled("scan_cancelled")) }, onImportFullBackup = { bytes ->
        if (AiQrTransferSession.find(request.id) !== session) return@QrTransferScanHost
        request.authorize?.invoke()?.let { onResult(it); return@QrTransferScanHost }
        session.received = bytes
        onResult(AiOperationResult.Completed("received"))
    })
}
