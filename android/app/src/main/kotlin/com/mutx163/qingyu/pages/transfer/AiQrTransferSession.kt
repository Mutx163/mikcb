package com.mutx163.qingyu.pages.transfer

import java.util.concurrent.ConcurrentHashMap

class AiQrTransferSession(val outbound: ByteArray? = null) {
    @Volatile var received: ByteArray? = null
    companion object {
        private val sessions = ConcurrentHashMap<String, AiQrTransferSession>()
        fun register(id: String, session: AiQrTransferSession) { check(sessions.putIfAbsent(id, session) == null) }
        fun find(id: String): AiQrTransferSession? = sessions[id]
        fun remove(id: String) { sessions.remove(id) }
    }
}
