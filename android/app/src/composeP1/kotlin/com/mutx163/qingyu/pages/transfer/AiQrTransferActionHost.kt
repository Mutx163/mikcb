package com.mutx163.qingyu.pages.transfer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import com.mutx163.qingyu.core.MiniJson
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
        var authorized by remember(request.id) { mutableStateOf(false) }
        LaunchedEffect(request.id) {
            request.authorize?.invoke()?.let { onResult(it); return@LaunchedEffect }
            authorized = true
        }
        if (!authorized) return
        fun stop() {
            authorized = false
            val result = AiOperationResult.Completed(MiniJson.encode(session.stopSending()))
            request.recordCommitted?.invoke(result)
            onResult(result)
        }
        DisposableEffect(request.id) {
            request.recordCommitted?.invoke(AiOperationResult.Completed(MiniJson.encode(session.startSending())))
            onDispose {
                session.stopSending()?.let { request.recordCommitted?.invoke(AiOperationResult.Completed(MiniJson.encode(it))) }
            }
        }
        QrTransferSendHost(send,
            onBack = ::stop, onStop = ::stop)
        return
    }
    QrTransferScanHost(onBack = { onResult(AiOperationResult.Cancelled("scan_cancelled")) }, onImportFullBackup = { bytes ->
        if (AiQrTransferSession.find(request.id) !== session) return@QrTransferScanHost
        request.authorize?.invoke()?.let { onResult(it); return@QrTransferScanHost }
        session.received = bytes
        onResult(AiOperationResult.Completed("received"))
    })
}
