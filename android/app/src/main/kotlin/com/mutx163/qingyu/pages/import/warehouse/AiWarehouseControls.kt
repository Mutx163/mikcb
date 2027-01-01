package com.mutx163.qingyu.pages.import.warehouse

import com.mutx163.qingyu.pages.ai.AiOperationResult
import java.util.concurrent.ConcurrentHashMap

data class AiWarehouseControl(
    val action: String,
    val enabled: Boolean?,
    val authorize: (() -> AiOperationResult.Failed?)?,
    val recordCommitted: ((AiOperationResult.Completed) -> Unit)?,
)

object AiWarehouseControls {
    val actions = setOf("status", "refresh", "desktop", "execute_import", "copy_login_url", "copy_script_path", "copy_current_url", "copy_web_debug_report",
        "record_start", "record_pause", "record_resume", "record_stop", "record_save", "record_discard",
        "replay_cancel", "replay_retry", "replay_continue", "manual")
    private class Session(val profileId: String?, val execute: suspend (AiWarehouseControl) -> AiOperationResult)
    private val sessions = ConcurrentHashMap<String, Session>()
    fun register(id: String, profileId: String?, execute: suspend (AiWarehouseControl) -> AiOperationResult): AutoCloseable {
        val session = Session(profileId, execute)
        check(sessions.putIfAbsent(id, session) == null)
        return AutoCloseable { sessions.remove(id, session) }
    }
    fun active(profileId: String?) = sessions.filterValues { it.profileId == profileId }.keys.toList()
    suspend fun execute(id: String, profileId: String?, command: AiWarehouseControl): AiOperationResult {
        val session = sessions[id] ?: return AiOperationResult.Failed("ai_warehouse_session_expired", "ai_warehouse_session_expired")
        require(session.profileId == profileId) { "ai_stale" }
        return session.execute(command)
    }
}
