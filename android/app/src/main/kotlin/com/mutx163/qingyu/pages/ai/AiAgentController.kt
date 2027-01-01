package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.share.LanEditSession
import com.mutx163.qingyu.transfer.lan.LanEditHttpRequest
import com.mutx163.qingyu.transfer.lan.LanEditHttpResponse
import java.time.LocalDate
import java.util.UUID

data class AiAgentGrant(val id: String, val name: String, val token: String, val profileId: String, val mode: String,
    val expiresAt: Long, val approved: Boolean = false) {
    fun summary() = mapOf("id" to id, "name" to name, "profileId" to profileId, "mode" to mode, "expiresAt" to expiresAt, "approved" to approved)
}

object AiAgentRuntime { @Volatile var controller: AiAgentController? = null }

class AiAgentController(private val repository: TimetableRepository, private val session: LanEditSession,
    private val changes: AiChanges, private val clock: () -> Long = System::currentTimeMillis) {
    private val grants = linkedMapOf<String, AiAgentGrant>()
    private val ownership = linkedMapOf<String, String>()
    private val operations = linkedMapOf<String, String>()
    @Synchronized fun grants(): List<AiAgentGrant> = grants.values.filter { it.expiresAt > clock() }
    @Synchronized fun approve(id: String) { val grant = grants[id] ?: return; grants[id] = grant.copy(approved = true) }
    @Synchronized fun revoke(id: String) { grants.remove(id) }

    @Synchronized fun route(request: LanEditHttpRequest): LanEditHttpResponse? {
        val agentPath = request.path.startsWith("/api/agent/v1/") || request.path == "/mcp"
        if (!agentPath && request.bearerToken?.startsWith("qya_") != true) return null
        if (!agentPath) return LanEditHttpResponse.error(403, "agent_scope", "agent_scope")
        if (!request.isSameOrigin) return LanEditHttpResponse.error(403, "cross_origin_forbidden", "cross_origin_forbidden")
        if (session.isExpired) return LanEditHttpResponse.error(401, "session_expired", "session_expired")
        return try {
            val admin = session.verifyTokenForRequest(request.bearerToken, request.remoteAddress)
            if (request.path.startsWith("/api/agent/v1/manage/")) {
                require(admin) { "ai_forbidden" }
                return manage(request)
            }
            val grant = grants.values.firstOrNull { it.token == request.bearerToken && it.expiresAt > clock() && it.approved }
                ?: return LanEditHttpResponse.error(401, "agent_unauthorized", "agent_unauthorized")
            require(repository.snapshot.activeProfileId == grant.profileId) { "ai_stale" }
            if (request.path == "/mcp") return mcp(request, grant)
            rest(request, grant)
        } catch (error: Exception) {
            val code = error.message?.takeIf { it.startsWith("ai_") } ?: "ai_invalid_request"
            LanEditHttpResponse.error(when (code) { "ai_forbidden" -> 403; "ai_stale" -> 409; else -> 400 }, code, code)
        }
    }

    private fun body(request: LanEditHttpRequest): Map<*, *> {
        require(request.header("content-type")?.substringBefore(';') == "application/json") { "ai_invalid_request" }
        return MiniJson.parse(request.body) as? Map<*, *> ?: error("ai_invalid_request")
    }

    private fun manage(request: LanEditHttpRequest): LanEditHttpResponse {
        if (request.method == "GET") return LanEditHttpResponse.json(200, mapOf("connections" to grants().map(AiAgentGrant::summary),
            "operations" to operations.map { mapOf("id" to it.key, "owner" to it.value) }))
        require(request.method == "POST") { "ai_invalid_request" }
        val data = body(request)
        when (request.path.substringAfterLast('/')) {
            "connections" -> {
                val mode = data["mode"] as? String ?: "read"
                require(mode in setOf("read", "confirm", "direct") && grants.size < 20) { "ai_invalid_request" }
                val profile = requireNotNull(repository.snapshot.activeProfileId)
                val grant = AiAgentGrant(UUID.randomUUID().toString(), (data["name"] as? String)?.take(80) ?: "Agent",
                    "qya_" + UUID.randomUUID().toString() + UUID.randomUUID().toString(), profile, mode, clock() + 60 * 60 * 1000, mode == "read")
                grants[grant.id] = grant
                return LanEditHttpResponse.json(201, grant.summary() + mapOf("token" to grant.token))
            }
            "revoke" -> { revoke(data["id"] as String); return LanEditHttpResponse.json(200, mapOf("status" to "revoked")) }
            "operation" -> { val id = data["id"] as String; require(id in ownership) { "ai_forbidden" }; return LanEditHttpResponse.json(200, MiniJson.parse(changes.operation(id))) }
            "apply" -> {
                val id = data["id"] as String
                require(id in ownership && ownership[id] in grants) { "ai_forbidden" }
                val grant = grants.getValue(ownership.getValue(id))
                require(grant.approved && grant.expiresAt > clock() && grant.mode != "read") { "ai_forbidden" }
                val result = changes.apply(id, data["allowConflict"] == true)
                operations[id] = grant.id
                return LanEditHttpResponse.json(200, MiniJson.parse(result))
            }
            "undo" -> { val id = data["id"] as String; require(id in ownership) { "ai_forbidden" }; return LanEditHttpResponse.json(200, MiniJson.parse(changes.undo(id))) }
            else -> throw IllegalArgumentException("ai_invalid_request")
        }
    }

    private fun capabilities(grant: AiAgentGrant) = grant.summary() + mapOf("protocol" to "2025-06-18",
        "tools" to toolNames(grant), "maxBatch" to 100)
    private fun toolNames(grant: AiAgentGrant): List<String> {
        val read = listOf("query_schedule", "query_exams", "query_tasks", "query_settings", "query_statistics", "find_free_slots", "check_conflicts")
        if (grant.mode == "read") return read
        return read + listOf("propose_changes", "apply_changes", "get_operation_result", "propose_undo")
    }

    private fun execute(grant: AiAgentGrant, name: String, arguments: Map<*, *>): String {
        require(name in toolNames(grant)) { "ai_forbidden" }
        require(repository.snapshot.activeProfileId == grant.profileId && grant.expiresAt > clock() && grants[grant.id] == grant) { "ai_stale" }
        if (name == "get_operation_result" || name == "apply_changes" || name == "propose_undo") {
            val id = arguments["id"] as? String ?: error("ai_invalid_request")
            require(ownership[id] == grant.id) { "ai_forbidden" }
            if (name == "get_operation_result") return changes.operation(id)
            if (grant.mode != "direct") return MiniJson.encode(mapOf("id" to id, "status" to "awaiting_confirmation"))
            val result = when (name) { "propose_undo" -> changes.undo(id); else -> changes.apply(id) }
            operations[id] = grant.id
            return result
        }
        val command = AiProtocol.command(MiniJson.encode(arguments + mapOf("action" to name)))
        if (name != "propose_changes") return AiCalendar.query(repository.snapshot, command, LocalDate.now())
        val proposal = changes.prepare(command, LocalDate.now())
        ownership[proposal.id] = grant.id
        operations[proposal.id] = grant.id
        return MiniJson.encode(proposal.toJson())
    }

    private fun rest(request: LanEditHttpRequest, grant: AiAgentGrant): LanEditHttpResponse {
        val path = request.path.removePrefix("/api/agent/v1/")
        if (request.method == "GET" && path == "capabilities") return LanEditHttpResponse.json(200, capabilities(grant))
        if (request.method == "GET" && path == "openapi.json") return LanEditHttpResponse.json(200,
            mapOf("openapi" to "3.1.0", "info" to mapOf("title" to "Qingyu Agent", "version" to "1"),
                "paths" to mapOf("/api/agent/v1/query" to mapOf("post" to mapOf("description" to "Body: action, from, to, minutes; returns local facts", "responses" to mapOf("200" to mapOf("description" to "Query result")))))))
        if (request.method == "GET" && path.startsWith("operations/")) return LanEditHttpResponse.json(200,
            MiniJson.parse(execute(grant, "get_operation_result", mapOf("id" to path.substringAfter('/')))))
        require(request.method == "POST") { "ai_invalid_request" }
        val args = body(request)
        val tool = when {
            path == "query" -> args["action"] as? String ?: error("ai_invalid_request")
            path == "proposals" -> "propose_changes"
            path.startsWith("proposals/") && path.endsWith("/apply") -> "apply_changes"
            path.startsWith("operations/") && path.endsWith("/undo") -> "propose_undo"
            else -> throw IllegalArgumentException("ai_invalid_request")
        }
        val arguments = when (tool) { "apply_changes", "propose_undo" -> args + mapOf("id" to path.split('/')[1]); else -> args }
        return LanEditHttpResponse.json(200, MiniJson.parse(execute(grant, tool, arguments)))
    }

    private fun mcp(request: LanEditHttpRequest, grant: AiAgentGrant): LanEditHttpResponse {
        if (request.method != "POST") return LanEditHttpResponse.empty(405)
        val data = body(request)
        val id = data["id"]
        val method = data["method"] as? String ?: error("ai_invalid_request")
        if (id == null && method.startsWith("notifications/")) return LanEditHttpResponse.empty(202)
        val params = data["params"] as? Map<*, *> ?: emptyMap<String, String>()
        val result = when (method) {
            "initialize" -> mapOf("protocolVersion" to when (params["protocolVersion"]) { "2025-03-26" -> "2025-03-26"; else -> "2025-06-18" },
                "capabilities" to mapOf("tools" to emptyMap<String, String>()), "serverInfo" to mapOf("name" to "qingyu", "version" to "1.0"),
                "instructions" to "Query local facts before proposing changes. Never invent IDs. Changes must be previewed. Direct mode uses the user's limited grant.")
            "ping" -> emptyMap<String, String>()
            "tools/list" -> mapOf("tools" to toolNames(grant).map { name -> mapOf(
                "name" to name, "description" to "$name for authorized timetable ${grant.profileId}. Use ISO dates. propose_changes accepts changes array. apply_changes/get_operation_result/propose_undo accept id.",
                "inputSchema" to mapOf("type" to "object", "properties" to mapOf(
                    "id" to mapOf("type" to "string"), "from" to mapOf("type" to "string"), "to" to mapOf("type" to "string"),
                    "minutes" to mapOf("type" to "integer"), "name" to mapOf("type" to "string"),
                    "changes" to mapOf("type" to "array", "items" to mapOf("type" to "object", "description" to AiProtocol.SYSTEM_PROMPT))), "additionalProperties" to false),
                "annotations" to mapOf("readOnlyHint" to (name.startsWith("query_") || name in setOf("find_free_slots", "check_conflicts", "get_operation_result")))
            ) })
            "tools/call" -> {
                try {
                    val text = execute(grant, params["name"] as String, params["arguments"] as? Map<*, *> ?: emptyMap<String, String>())
                    mapOf("content" to listOf(mapOf("type" to "text", "text" to text)), "isError" to false)
                } catch (error: Exception) {
                    mapOf("content" to listOf(mapOf("type" to "text", "text" to (error.message?.takeIf { it.startsWith("ai_") } ?: "ai_invalid_request"))), "isError" to true)
                }
            }
            else -> return LanEditHttpResponse.json(200, mapOf("jsonrpc" to "2.0", "id" to id, "error" to mapOf("code" to -32601, "message" to "Method not found")))
        }
        return LanEditHttpResponse.json(200, mapOf("jsonrpc" to "2.0", "id" to id, "result" to result))
    }
}
