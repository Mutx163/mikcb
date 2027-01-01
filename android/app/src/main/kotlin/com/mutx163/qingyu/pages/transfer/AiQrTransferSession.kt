package com.mutx163.qingyu.pages.transfer

import java.util.concurrent.ConcurrentHashMap

class AiQrTransferSession(val outbound: ByteArray? = null) {
    @Volatile var received: ByteArray? = null
    private var sendingStarted = false
    private var stopped = false

    @Synchronized fun startSending(): Map<String, Any?> {
        sendingStarted = true
        stopped = false
        return sendingFacts()
    }

    @Synchronized fun stopSending(): Map<String, Any?>? {
        if (!sendingStarted) return null
        stopped = true
        return sendingFacts()
    }

    private fun sendingFacts() = mapOf(
        "status" to if (stopped) "stopped" else "sending_started",
        "sendingStarted" to sendingStarted, "stopped" to stopped, "receivedByPeer" to null,
    )

    companion object {
        private val sessions = ConcurrentHashMap<String, AiQrTransferSession>()
        fun register(id: String, session: AiQrTransferSession) { check(sessions.putIfAbsent(id, session) == null) }
        fun find(id: String): AiQrTransferSession? = sessions[id]
        fun remove(id: String) { sessions.remove(id) }
    }
}
