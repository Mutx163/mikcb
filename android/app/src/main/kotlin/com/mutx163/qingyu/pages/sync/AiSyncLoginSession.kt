package com.mutx163.qingyu.pages.sync

import com.mutx163.qingyu.pages.ai.AiOperationResult
import java.util.concurrent.ConcurrentHashMap

class AiSyncLoginSession(
    val couple: Boolean,
    val username: String,
    val slot: Int,
    val perform: suspend (username: String, password: String, slot: Int, testOnly: Boolean) -> AiOperationResult,
) {
    companion object {
        private val sessions = ConcurrentHashMap<String, AiSyncLoginSession>()
        fun register(id: String, session: AiSyncLoginSession) { sessions[id] = session }
        fun find(id: String): AiSyncLoginSession? = sessions[id]
        fun remove(id: String) { sessions.remove(id) }
    }
}
