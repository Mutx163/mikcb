package com.mutx163.qingyu.pages.transfer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

@Composable
internal fun QrSendShellHost(
    onBack: () -> Unit,
) {
    val transferBridge = TransferShellBridge
    // 2026-10-29 修：此前这里发的是字符串 `"QingyuTimetable:<课表名>"`——
    // 对方扫码收到的根本不是传输包，解析必然失败。现在载荷由数据备份页打包并暂存到
    // `transferBridge`，本页只负责建会话与展示。
    val payload = transferBridge.outboundPayload ?: ByteArray(0)
    val session = remember(payload) {
        if (payload.isEmpty()) null else QrTransferSendSession.prepare(payload)
    }
    QrTransferSendHost(
        session = session,
        onBack = onBack,
        onStop = onBack,
        // 发送范围标题（「发送当前课表」/「发送全部数据」）跟着传输包一起从数据备份页
        // 带过来；不接就只剩分组标题兜底，两种发送范围看起来一模一样。
        title = transferBridge.outboundTitle,
    )
}

@Composable
internal fun QrScanShellHost(
    onBack: () -> Unit,
) {
    val transferBridge = TransferShellBridge
    // 2026-10-29 修：此前把收到的字节直接丢掉（`onImportFullBackup = { onBack() }`），
    // 扫完等于什么都没发生。现在把字节交回数据备份页，走与选文件同一条导入链路。
    QrTransferScanHost(
        onBack = onBack,
        onImportFullBackup = { raw ->
            transferBridge.inboundBytes = raw
            onBack()
        },
    )
}
