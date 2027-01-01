package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.share.LanEditSession
import com.mutx163.qingyu.transfer.lan.LanEditHttpRequest
import com.mutx163.qingyu.transfer.lan.LanEditHttpResponse
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class AiAgentGrant(val id: String, val name: String, val token: String, val profileId: String, val mode: String,
    val expiresAt: Long, val approved: Boolean = false,
    val profileIds: Set<String> = setOf(profileId), val appDomains: Set<String> = emptySet(),
    val allowedOperations: Set<String> = emptySet(), val allowProfileSwitch: Boolean = false,
    val expanded: Boolean = false) {
    fun summary() = mapOf("id" to id, "name" to name, "profileId" to profileId, "mode" to mode, "expiresAt" to expiresAt, "approved" to approved,
        "profileIds" to profileIds.toList(), "appDomains" to appDomains.toList(), "allowedOperations" to allowedOperations.toList(),
        "allowProfileSwitch" to allowProfileSwitch, "expanded" to expanded)
}

object AiAgentRuntime { @Volatile var controller: AiAgentController? = null }

class AiAgentController(private val repository: TimetableRepository, private val session: LanEditSession,
    private val changes: AiChanges,
    private val gateway: AiExternalOperationGateway? = null,
    private val definitions: (AiExecutionContext) -> List<AiToolDefinition> = { emptyList() },
    private val clock: () -> Long = System::currentTimeMillis,
) : AutoCloseable {
    private val grants = ConcurrentHashMap<String, AiAgentGrant>()
    private val ownership = ConcurrentHashMap<String, String>()
    private val operations = ConcurrentHashMap<String, String>()
    private data class Pending(val grantId: String, val name: String, val arguments: String, val context: AiExecutionContext,
        val state: String, val result: AiOperationResult? = null,
        val createdAt: Long = System.currentTimeMillis(), val baseline: String = "")
    private val pending = ConcurrentHashMap<String, Pending>()
    private val retiredRequests = ConcurrentHashMap.newKeySet<String>()
    private val expiry = Executors.newSingleThreadScheduledExecutor { task -> Thread(task, "qingyu-agent-expiry").apply { isDaemon = true } }
    @Volatile private var closed = false
    init { expiry.scheduleWithFixedDelay({ if (session.isExpired) close() else pruneReceipts() }, 1, 1, TimeUnit.SECONDS) }
    override fun close() {
        closed = true
        grants.keys.toList().forEach(::revoke)
        pending.clear()
        retiredRequests.clear()
        expiry.shutdownNow()
    }
    @Synchronized fun grants(): List<AiAgentGrant> = grants.values.filter { it.expiresAt > clock() }
    fun approve(id: String) { grants.computeIfPresent(id) { _, grant -> grant.copy(approved = true) } }
    @Synchronized fun revoke(id: String) {
        grants.remove(id)
        ownership.filterValues { it == id }.keys.forEach { proposalId ->
            changes.discard(proposalId)
            ownership.remove(proposalId)
            operations.remove(proposalId)
        }
        pending.filterValues { it.grantId == id }.forEach { (operationId, operation) ->
            gateway?.cancel(operationId)
            if (operation.state != "running") pending.replace(operationId, operation, operation.copy(state = "cancelled", result = AiOperationResult.Cancelled("grant_revoked")))
        }
        gateway?.revokePreview(id)
        pruneReceipts()
        retiredRequests.removeIf { it.startsWith(id + ":") }
    }

    fun route(request: LanEditHttpRequest): LanEditHttpResponse? {
        val agentPath = request.path.startsWith("/api/agent/v1/") || request.path == "/mcp"
        if (!agentPath && request.bearerToken?.startsWith("qya_") != true) return null
        if (!agentPath) return LanEditHttpResponse.error(403, "agent_scope", "agent_scope")
        if (!request.isSameOrigin) return LanEditHttpResponse.error(403, "cross_origin_forbidden", "cross_origin_forbidden")
        grants.values.filter { it.expiresAt <= clock() }.forEach { revoke(it.id) }
        if (closed || session.isExpired) return LanEditHttpResponse.error(401, "session_expired", "session_expired")
        return try {
            val admin = session.verifyTokenForRequest(request.bearerToken, request.remoteAddress)
            if (request.path.startsWith("/api/agent/v1/manage/")) {
                require(admin) { "ai_forbidden" }
                return manage(request)
            }
            val grant = grants.values.firstOrNull { it.token == request.bearerToken && it.expiresAt > clock() && it.approved }
                ?: return LanEditHttpResponse.error(401, "agent_unauthorized", "agent_unauthorized")
            require(grant.expanded || repository.snapshot.activeProfileId == grant.profileId) { "ai_stale" }
            session.markClientConnected(request.remoteAddress)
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

    @Synchronized private fun manage(request: LanEditHttpRequest): LanEditHttpResponse {
        if (request.method == "GET" && request.path.endsWith("/catalog")) return LanEditHttpResponse.json(200, mapOf(
            "profiles" to repository.snapshot.profiles.map { mapOf("id" to it.id, "name" to it.name) },
            "tools" to definitions(AiExecutionContext("catalog", repository.snapshot.activeProfileId, LocalDate.now())).map {
                mapOf("name" to it.name, "description" to it.description, "scope" to it.scope.name,
                    "mutating" to (it.access.mutating && it.actionAccess.values.none { access -> !access.mutating }), "domain" to it.name.substringBefore('_'))
            }))
        if (request.method == "GET") return LanEditHttpResponse.json(200, mapOf("connections" to grants().map(AiAgentGrant::summary),
            "operations" to operations.map { mapOf("id" to it.key, "owner" to it.value) } + pending.map { receipt(it.key, it.value) }))
        require(request.method == "POST") { "ai_invalid_request" }
        val data = body(request)
        when (request.path.substringAfterLast('/')) {
            "connections" -> {
                val mode = data["mode"] as? String ?: "read"
                require(mode in setOf("read", "confirm", "direct") && grants.size < 20) { "ai_invalid_request" }
                val profile = requireNotNull(repository.snapshot.activeProfileId)
                val expanded = data["expanded"] == true
                fun strings(key: String): Set<String> = (data[key] as? List<*>)?.map { it as String }?.toSet().orEmpty()
                val profiles = if (expanded) strings("profileIds") else setOf(profile)
                val domains = if (expanded) strings("appDomains") else emptySet()
                val allowed = if (expanded) strings("allowedOperations") else emptySet()
                require(!expanded || profiles.all { id -> id == repository.snapshot.activeProfileId || repository.snapshot.profiles.any { it.id == id } }) { "ai_invalid_request" }
                require(!expanded || (allowed.isNotEmpty() && (profiles.isNotEmpty() || domains.isNotEmpty()))) { "ai_invalid_request" }
                val grant = AiAgentGrant(UUID.randomUUID().toString(), (data["name"] as? String)?.take(80) ?: "Agent",
                    "qya_" + UUID.randomUUID().toString() + UUID.randomUUID().toString(), profile, mode, clock() + 60 * 60 * 1000, mode == "read" && !expanded,
                    profiles, domains, allowed, expanded && data["allowProfileSwitch"] == true, expanded)
                grants[grant.id] = grant
                expiry.schedule({ revoke(grant.id) }, grant.expiresAt - clock(), TimeUnit.MILLISECONDS)
                return LanEditHttpResponse.json(201, grant.summary() + mapOf("token" to grant.token))
            }
            "revoke" -> { revoke(data["id"] as String); return LanEditHttpResponse.json(200, mapOf("status" to "revoked")) }
            "operation" -> { val id = data["id"] as String; pending[id]?.let { return LanEditHttpResponse.json(200, receipt(id, it)) }; require(ownership.containsKey(id)) { "ai_forbidden" }; return LanEditHttpResponse.json(200, MiniJson.parse(changes.operation(id))) }
            "confirm_operation" -> {
                val id = data["id"] as String
                val operation = pending[id] ?: error("ai_operation_missing")
                require(operation.state == "awaiting_confirmation") { "ai_stale" }
                if (data["approved"] != true) {
                    pending.replace(id, operation, operation.copy(state = "cancelled", result = AiOperationResult.Cancelled("user_cancelled")))
                    return LanEditHttpResponse.json(200, receipt(id, pending.getValue(id)))
                }
                dispatch(id, operation)
                return LanEditHttpResponse.json(202, receipt(id, pending.getValue(id)))
            }
            "apply" -> {
                val id = data["id"] as String
                require(ownership.containsKey(id) && grants.containsKey(ownership.getValue(id))) { "ai_forbidden" }
                val grant = grants.getValue(ownership.getValue(id))
                require(grant.approved && grant.expiresAt > clock() && grant.mode != "read") { "ai_forbidden" }
                val result = changes.apply(id, data["allowConflict"] == true)
                operations[id] = grant.id
                return LanEditHttpResponse.json(200, MiniJson.parse(result))
            }
            "undo" -> {
                val id = data["id"] as String
                val operation = pending[id]
                if (operation != null) {
                    val grant = grants[operation.grantId] ?: error("ai_forbidden")
                    val action = receipt(id, operation)["undo"] as? Map<*, *> ?: error("ai_undo_unavailable")
                    val arguments = action["arguments"] as Map<*, *>
                    return LanEditHttpResponse.json(202, MiniJson.parse(execute(grant, action["tool"] as String, arguments +
                        mapOf("_profileId" to (action["profileId"] ?: operation.context.profileId), "_requestId" to id.substringAfter(':') + ":undo"))))
                }
                require(ownership.containsKey(id)) { "ai_forbidden" }
                return LanEditHttpResponse.json(200, MiniJson.parse(changes.undo(id)))
            }
            else -> throw IllegalArgumentException("ai_invalid_request")
        }
    }

    private fun capabilities(grant: AiAgentGrant) = grant.summary() + mapOf("protocol" to "2025-06-18",
        "tools" to toolNames(grant), "maxBatch" to 100)
    private fun toolNames(grant: AiAgentGrant, shared: List<AiToolDefinition> = sharedDefinitions(grant)): List<String> {
        if (grant.expanded) return shared.map { it.name } + listOf("get_operation_result", "cancel_operation")
        val read = listOf("query_schedule", "query_exams", "query_tasks", "query_settings", "query_statistics", "find_free_slots", "check_conflicts")
        if (grant.mode == "read") return read
        return read + listOf("propose_changes", "propose_study_plan", "revise_proposal", "cancel_proposal", "apply_changes", "get_operation_result", "propose_undo")
    }

    @Synchronized private fun execute(grant: AiAgentGrant, name: String, arguments: Map<*, *>): String {
        require(name in toolNames(grant)) { "ai_forbidden" }
        if (grant.expanded) {
            if (name == "get_operation_result" || name == "cancel_operation") {
                val id = arguments["id"] as String
                val operation = pending[id] ?: error("ai_operation_missing")
                require(operation.grantId == grant.id) { "ai_forbidden" }
                if (name == "cancel_operation") {
                    gateway?.cancel(id)
                    if (operation.state == "awaiting_confirmation") pending.replace(id, operation, operation.copy(state = "cancelled", result = AiOperationResult.Cancelled("user_cancelled")))
                }
                return MiniJson.encode(receipt(id, pending.getValue(id)))
            }
            val profileId = arguments["_profileId"] as? String ?: grant.profileIds.singleOrNull()
            require(profileId == null || profileId in grant.profileIds) { "ai_forbidden" }
            val definition = sharedDefinitions(grant, profileId).firstOrNull { it.name == name } ?: error("ai_forbidden")
            require(grant.mode != "read" || !definition.accessFor(arguments).mutating) { "ai_forbidden" }
            authorizeArguments(grant, name, arguments, profileId)
            val clientId = arguments["_requestId"] as? String
            require(clientId == null || clientId.length in 1..128) { "ai_invalid_request" }
            val id = grant.id + ":" + (clientId ?: UUID.randomUUID().toString())
            require(id !in retiredRequests) { "ai_receipt_expired" }
            val payload = MiniJson.encode(arguments.filterKeys { it !in setOf("_profileId", "_requestId") })
            pending[id]?.let { previous ->
                require(previous.grantId == grant.id && previous.name == name && previous.arguments == payload && previous.context.profileId == profileId) { "ai_stale" }
                return MiniJson.encode(receipt(id, previous))
            }
            pruneReceipts()
            val operation = Pending(grant.id, name, payload,
                AiExecutionContext(id, profileId, LocalDate.now(), grantId = grant.id),
                if (definition.accessFor(arguments).mutating && grant.mode == "confirm") "awaiting_confirmation" else "queued",
                baseline = baseline())
            require(pending.size < 500) { "ai_operation_limit" }
            require(retiredRequests.count { it.startsWith(grant.id + ":") } < 2_000) { "ai_operation_limit" }
            pending[id] = operation
            if (operation.state == "queued") dispatch(id, operation)
            return MiniJson.encode(receipt(id, pending.getValue(id)))
        }
        require(repository.snapshot.activeProfileId == grant.profileId && grant.expiresAt > clock() && grants[grant.id] == grant) { "ai_stale" }
        if (name == "cancel_proposal" || name == "revise_proposal") {
            val id = arguments["id"] as? String ?: error("ai_invalid_request")
            require(ownership[id] == grant.id) { "ai_forbidden" }
            if (name == "cancel_proposal") {
                val result = changes.operation(id)
                changes.discard(id)
                if ((MiniJson.parse(result) as Map<*, *>)["status"] != "pending") return result
                ownership.remove(id); operations.remove(id)
                return MiniJson.encode(mapOf("id" to id, "status" to "cancelled"))
            }
            val command = AiProtocol.command(MiniJson.encode(arguments.filterKeys { it != "id" } + mapOf("action" to "propose_changes")))
            authorizeArguments(grant, "timetable_change", arguments, grant.profileId)
            val proposal = changes.replace(id, command, LocalDate.now())
            ownership.remove(id); operations.remove(id)
            ownership[proposal.id] = grant.id; operations[proposal.id] = grant.id
            return MiniJson.encode(proposal.toJson())
        }
        if (name == "get_operation_result" || name == "apply_changes" || name == "propose_undo") {
            val id = arguments["id"] as? String ?: error("ai_invalid_request")
            require(ownership[id] == grant.id) { "ai_forbidden" }
            if (name == "get_operation_result") return changes.operation(id)
            if (grant.mode != "direct") return MiniJson.encode(mapOf("id" to id, "status" to "awaiting_confirmation"))
            val result = when (name) {
                "propose_undo" -> changes.undo(id)
                else -> {
                    require(changes.operationImpact(id).sharedDomains.isEmpty()) { "ai_forbidden" }
                    changes.apply(id)
                }
            }
            operations[id] = grant.id
            return result
        }
        val command = AiProtocol.command(MiniJson.encode(arguments + mapOf("action" to name)))
        if (name !in setOf("propose_changes", "propose_study_plan")) return AiCalendar.query(
            if (name == "query_settings") repository.snapshot.copy(timeSchemes = emptyList(), scheduleDateRules = emptyList(), locationTimeGroups = emptyList()) else repository.snapshot, command, LocalDate.now())
        authorizeArguments(grant, "timetable_change", arguments, grant.profileId)
        val proposal = changes.prepare(command, LocalDate.now())
        ownership[proposal.id] = grant.id
        operations[proposal.id] = grant.id
        return MiniJson.encode(proposal.toJson())
    }

    private fun rest(request: LanEditHttpRequest, grant: AiAgentGrant): LanEditHttpResponse {
        val path = request.path.removePrefix("/api/agent/v1/")
        if (request.method == "GET" && path == "capabilities") return LanEditHttpResponse.json(200, capabilities(grant))
        if (request.method == "GET" && path == "tools") return LanEditHttpResponse.json(200, mapOf("tools" to toolDescriptors(grant)))
        if (request.method == "GET" && path == "openapi.json") return LanEditHttpResponse.json(200,
            mapOf("openapi" to "3.1.0", "info" to mapOf("title" to "Qingyu Agent", "version" to "1"),
                "components" to mapOf("securitySchemes" to mapOf("agentToken" to mapOf("type" to "http", "scheme" to "bearer"))),
                "security" to listOf(mapOf("agentToken" to emptyList<String>())),
                "paths" to mapOf(
                    "/api/agent/v1/tools" to mapOf("get" to apiOperation("List the shared authorized tool directory", null)),
                    "/api/agent/v1/execute" to mapOf("post" to apiOperation("Submit a shared operation; poll operationId for its receipt", mapOf(
                        "type" to "object", "properties" to mapOf("name" to mapOf("type" to "string", "enum" to toolNames(grant)),
                            "profileId" to mapOf("type" to "string", "enum" to grant.profileIds.toList()),
                            "requestId" to mapOf("type" to "string", "description" to "Stable identity for retries of identical arguments", "minLength" to 1, "maxLength" to 128),
                            "arguments" to mapOf("type" to "object")), "required" to listOf("name")))),
                    "/api/agent/v1/query" to mapOf("post" to apiOperation("Query authorized local facts", schema("query_schedule") + mapOf("properties" to (schema("query_schedule")["properties"] as Map<*, *>) + mapOf("action" to mapOf("type" to "string"))))),
                    "/api/agent/v1/proposals" to mapOf("post" to apiOperation("Preview a batch; does not save changes", schema("propose_changes"))),
                    "/api/agent/v1/proposals/{id}" to mapOf("patch" to apiOperation("Replace a proposal; old approval becomes invalid", schema("revise_proposal"))),
                    "/api/agent/v1/proposals/{id}/apply" to mapOf("post" to apiOperation("Apply a proposal under the connection grant", schema("apply_changes"))),
                    "/api/agent/v1/operations/{id}" to mapOf("get" to apiOperation("Read operation receipt", null)),
                    "/api/agent/v1/operations/{id}/undo" to mapOf("post" to apiOperation("Request undo or undo under a direct grant", schema("propose_undo"))),
                )))
        if (request.method == "GET" && path.startsWith("operations/")) return LanEditHttpResponse.json(200,
            MiniJson.parse(execute(grant, "get_operation_result", mapOf("id" to path.substringAfter('/')))))
        require(request.method in setOf("POST", "PATCH")) { "ai_invalid_request" }
        val args = body(request)
        val tool = when {
            path == "execute" -> args["name"] as String
            path == "query" -> args["action"] as? String ?: error("ai_invalid_request")
            path == "proposals" -> "propose_changes"
            path.startsWith("proposals/") && request.method == "PATCH" -> "revise_proposal"
            path.startsWith("proposals/") && path.endsWith("/apply") -> "apply_changes"
            path.startsWith("operations/") && path.endsWith("/undo") -> "propose_undo"
            path.startsWith("operations/") && path.endsWith("/cancel") -> "cancel_operation"
            else -> throw IllegalArgumentException("ai_invalid_request")
        }
        val arguments = when {
            path == "execute" -> (args["arguments"] as? Map<*, *> ?: emptyMap<String, String>()).let { payload ->
                if (!grant.expanded) return@let payload
                payload + mapOf("_profileId" to args["profileId"], "_requestId" to args["requestId"])
            }
            tool in setOf("apply_changes", "propose_undo", "revise_proposal", "cancel_operation") -> args + mapOf("id" to path.split('/')[1])
            else -> args
        }
        return LanEditHttpResponse.json(200, MiniJson.parse(execute(grant, tool, arguments)))
    }

    private fun mcp(request: LanEditHttpRequest, grant: AiAgentGrant): LanEditHttpResponse {
        if (request.method != "POST") return LanEditHttpResponse.empty(405)
        val data = body(request)
        require(data["jsonrpc"] == "2.0") { "ai_invalid_request" }
        val id = data["id"]
        val method = data["method"] as? String ?: error("ai_invalid_request")
        if (id == null && method.startsWith("notifications/")) return LanEditHttpResponse.empty(202)
        val params = data["params"] as? Map<*, *> ?: emptyMap<String, String>()
        val result = when (method) {
            "initialize" -> mapOf("protocolVersion" to when (params["protocolVersion"]) { "2025-03-26" -> "2025-03-26"; else -> "2025-06-18" },
                "capabilities" to mapOf("tools" to emptyMap<String, String>()), "serverInfo" to mapOf("name" to "qingyu", "version" to "1.0"),
                "instructions" to "Query local facts before proposing changes. Never invent IDs. Changes must be previewed. Direct mode uses the user's limited grant.")
            "ping" -> emptyMap<String, String>()
            "tools/list" -> mapOf("tools" to toolDescriptors(grant))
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

    private fun toolDescriptors(grant: AiAgentGrant): List<Map<String, *>> {
        val shared = sharedDefinitions(grant)
        val byName = shared.associateBy { it.name }
        return toolNames(grant, shared).map { name ->
            val tool = byName[name]
            mapOf(
                "name" to name, "description" to (tool?.description
                    ?: "$name for authorized timetable ${grant.profileId}. Use ISO dates. propose_changes accepts changes array. apply_changes/get_operation_result/propose_undo accept id."),
                "inputSchema" to (tool?.let { sharedSchema(grant, it) } ?: schema(name)),
                "annotations" to mapOf("readOnlyHint" to (tool?.let { !it.mutating }
                    ?: (name.startsWith("query_") || name in setOf("find_free_slots", "check_conflicts", "get_operation_result"))))
            )
        }
    }

    private fun apiOperation(description: String, input: Map<String, *>?) = mapOf("description" to description,
        "requestBody" to input?.let { mapOf("content" to mapOf("application/json" to mapOf("schema" to it))) },
        "responses" to mapOf("200" to mapOf("description" to "Result or awaiting_confirmation"), "401" to mapOf("description" to "Invalid token"),
            "403" to mapOf("description" to "Operation outside grant"), "409" to mapOf("description" to "Timetable or proposal changed")))

    private fun sharedDefinitions(grant: AiAgentGrant, profileId: String? = grant.profileIds.firstOrNull()): List<AiToolDefinition> {
        if (!grant.expanded || gateway == null) return emptyList()
        return definitions(AiExecutionContext("capabilities", profileId, LocalDate.now())).filter { definition ->
            definition.name in grant.allowedOperations &&
                (grant.mode != "read" || !definition.access.mutating || definition.actionAccess.values.any { !it.mutating }) &&
                (grant.allowProfileSwitch || definition.name !in setOf("switch_profile", "activate_profile", "profile_switch", "timetable_switch_profile")) &&
                when (definition.scope) {
                    AiCapabilityScope.PROFILE -> profileId in grant.profileIds
                    AiCapabilityScope.APP, AiCapabilityScope.INTERACTION -> definition.name.substringBefore('_') in grant.appDomains
                }
        }.map { tool ->
            if (grant.mode != "read" || tool.actionAccess.isEmpty()) return@map tool
            val actions = tool.actionAccess.filterValues { !it.mutating }
            val schema = MiniJson.parse(tool.inputSchema) as Map<*, *>
            val properties = schema["properties"] as Map<*, *>
            val action = properties["action"] as Map<*, *>
            tool.copy(inputSchema = MiniJson.encode(schema + mapOf("properties" to properties + mapOf("action" to action + mapOf("enum" to actions.keys.toList())))), actionAccess = actions)
        }
    }

    private fun sharedSchema(grant: AiAgentGrant, tool: AiToolDefinition): Map<*, *> {
        val original = MiniJson.parse(tool.inputSchema) as Map<*, *>
        return original + mapOf("properties" to ((original["properties"] as? Map<*, *> ?: emptyMap<String, String>()) +
            mapOf("_profileId" to mapOf("type" to "string", "enum" to grant.profileIds.toList()),
                "_requestId" to mapOf("type" to "string", "description" to "Stable retry identity; reuse only for identical arguments"))))
    }

    private fun authorizeArguments(grant: AiAgentGrant, name: String, arguments: Map<*, *>, profileId: String?, importedTarget: String? = null) {
        val allProfiles = repository.snapshot.profiles.all { it.id in grant.profileIds || it.id == importedTarget }
        if (name in setOf("transfer_export", "transfer_restore") &&
            (arguments["scope"] == "time_template" || arguments["includeSharedRules"] == true))
            require(allProfiles && "all_data" in grant.appDomains) { "ai_forbidden" }
        val fullTransfer = name == "transfer_export" && arguments["scope"] == "all_data" ||
            name == "transfer_restore" && (arguments["scope"] == "all_data" || arguments["mode"] == "new" || arguments["includeSharedRules"] == true) ||
            name == "transfer_undo" && arguments["scope"] != "current_timetable" || name in setOf("sync_now", "sync_restore_backup", "sync_undo_restore", "sync_create_backup")
        if (fullTransfer) {
            val originalUndo = name in setOf("transfer_undo", "sync_undo_restore") && pending.any { (id, operation) ->
                if (operation.grantId != grant.id || operation.context.profileId != profileId) return@any false
                val completed = (gateway?.status(id)?.result as? AiOperationResult.Completed) ?: return@any false
                val result = MiniJson.tryParse(completed.text) as? Map<*, *> ?: return@any false
                val undo = result["undo"] as? Map<*, *> ?: return@any false
                undo["tool"] == name && undo["arguments"] == arguments.filterKeys { it !in setOf("_profileId", "_requestId") }
            }
            require((allProfiles || originalUndo) && "all_data" in grant.appDomains) { "ai_forbidden" }
            val canChangeActiveProfile = name in setOf("sync_now", "sync_restore_backup", "sync_undo_restore", "transfer_undo") ||
                name == "transfer_restore" && (arguments["scope"] == "all_data" || arguments["mode"] == "new")
            if (canChangeActiveProfile) require(grant.allowProfileSwitch) { "ai_forbidden" }
        }
        if (name in setOf("transfer_export", "transfer_restore", "transfer_undo", "couple_export", "couple_upload"))
            require(profileId in grant.profileIds) { "ai_forbidden" }
        if (name == "statistics_facts" && arguments["compareProfileId"] != null)
            require(arguments["compareProfileId"] in grant.profileIds) { "ai_forbidden" }
        if (name == "timetable_import") {
            require(arguments["targetId"] == null || arguments["targetId"] in grant.profileIds) { "ai_forbidden" }
            if (arguments["targetId"] != null && arguments["targetId"] != profileId)
                require(grant.allowProfileSwitch) { "ai_forbidden" }
            if (arguments["newProfileName"] != null) require(allProfiles && "all_data" in grant.appDomains && grant.allowProfileSwitch) { "ai_forbidden" }
        }
        if (name == "timetable_query" && arguments["action"] == "query_settings")
            require(allProfiles && "all_data" in grant.appDomains) { "ai_forbidden" }
        if (name.startsWith("couple_") && name !in setOf("couple_export", "couple_upload")) {
            require(allProfiles && "all_data" in grant.appDomains) { "ai_forbidden" }
            if (name == "couple_unlink" && repository.snapshot.profiles.any { it.id == repository.snapshot.activeProfileId && it.isPartnerImported })
                require(grant.allowProfileSwitch) { "ai_forbidden" }
        }
        if (name == "sync_status") require(allProfiles && "all_data" in grant.appDomains) { "ai_forbidden" }
        if (name == "diagnostics_problem_report") require(allProfiles && "all_data" in grant.appDomains) { "ai_forbidden" }
        if (name == "timetable_time_scheme" && arguments["action"] !in setOf("apply", "apply_location_rules"))
            require(allProfiles && "all_data" in grant.appDomains) { "ai_forbidden" }
        if (name == "calendar_export" && arguments["destination"] == "sync") require("calendar" in grant.appDomains) { "ai_forbidden" }
        // Composite legacy profile tools select their target inside arguments, outside the execution context.
        if (name == "timetable_profile") {
            val action = arguments["action"]
            val target = arguments["id"] as? String ?: profileId
            if (action == "list") require(repository.snapshot.profiles.all { it.id in grant.profileIds }) { "ai_forbidden" }
            if (action != "create" && action != "list") require(target in grant.profileIds) { "ai_forbidden" }
            if (action in setOf("create", "switch", "duplicate")) require(grant.allowProfileSwitch) { "ai_forbidden" }
            if (action == "delete" && target == repository.snapshot.activeProfileId)
                require(grant.allowProfileSwitch && repository.snapshot.profiles.all { it.id in grant.profileIds }) { "ai_forbidden" }
        }
        if (name == "timetable_change") {
            fun check(command: Map<*, *>) {
                if (command["action"] in setOf("upsert_date_rule", "delete_date_rule", "upsert_location_group", "delete_location_group"))
                    require(allProfiles && "all_data" in grant.appDomains && "timetable" in grant.appDomains) { "ai_forbidden" }
            }
            check(arguments)
            (arguments["changes"] as? List<*>)?.forEach { check(it as Map<*, *>) }
        }
    }

    @Synchronized private fun dispatch(id: String, operation: Pending) {
        val running = operation.copy(state = "running")
        if (!pending.replace(id, operation, running)) return
        try {
                val grant = grants[operation.grantId] ?: error("ai_forbidden")
                require(grant.approved && grant.expiresAt > clock() && !session.isExpired) { "ai_stale" }
                val definition = sharedDefinitions(grant, operation.context.profileId).firstOrNull { it.name == operation.name } ?: error("ai_forbidden")
                val arguments = decodeAiArguments(operation.arguments)
                authorizeArguments(grant, operation.name, arguments, operation.context.profileId)
                require(operation.baseline == baseline()) { "ai_stale" }
                require(grant.mode != "read" || !definition.accessFor(arguments).mutating) { "ai_forbidden" }
                val importedTarget = java.util.concurrent.atomic.AtomicReference<String?>(null)
                val submitted = requireNotNull(gateway).submit(operation.name, operation.arguments, operation.context.copy(
                    operationId = id, authorize = {
                        try {
                            require(grants[grant.id] == grant && grant.expiresAt > clock() && !closed && !session.isExpired) { "ai_forbidden" }
                            val current = requireNotNull(sharedDefinitions(grant, operation.context.profileId).firstOrNull { it.name == operation.name }) { "ai_forbidden" }
                            require(grant.mode != "read" || !current.accessFor(arguments).mutating) { "ai_forbidden" }
                            authorizeArguments(grant, operation.name, arguments, operation.context.profileId, importedTarget.get())
                            null
                        } catch (_: IllegalArgumentException) { AiOperationResult.Failed("ai_forbidden", "ai_forbidden") }
                    }, activateImportTarget = if (operation.name == "timetable_import") { target ->
                        val plannedTarget = if (arguments["newProfileName"] != null) id else arguments["targetId"] ?: operation.context.profileId
                        require(target == plannedTarget && target == repository.snapshot.activeProfileId &&
                            repository.snapshot.profiles.any { it.id == target }) { "ai_stale" }
                        importedTarget.set(target)
                    } else null, authorizeOperation = { impact ->
                        when {
                            grants[grant.id] != grant || grant.expiresAt <= clock() || closed || session.isExpired -> AiOperationResult.Failed("ai_forbidden", "ai_forbidden")
                            impact.profileId != operation.context.profileId || impact.profileId !in grant.profileIds ||
                                !grant.profileIds.containsAll(impact.profileIds) -> AiOperationResult.Failed("ai_forbidden", "ai_forbidden")
                            impact.sharedDomains.isNotEmpty() && ("all_data" !in grant.appDomains || "timetable" !in grant.appDomains ||
                                repository.snapshot.profiles.any { it.id !in grant.profileIds }) -> AiOperationResult.Failed("ai_forbidden", "ai_forbidden")
                            grant.mode == "read" && operation.name == "timetable_operation" && arguments["action"] != "status" -> AiOperationResult.Failed("ai_forbidden", "ai_forbidden")
                            else -> null
                        }
                    }, authorizeSharedWrite = {
                        when {
                            grants[grant.id] != grant || grant.expiresAt <= clock() || closed || session.isExpired -> AiOperationResult.Failed("ai_forbidden", "ai_forbidden")
                            grant.mode == "read" || "all_data" !in grant.appDomains || "timetable" !in grant.appDomains ||
                                repository.snapshot.profiles.any { it.id !in grant.profileIds && it.id != importedTarget.get() } -> AiOperationResult.Failed("ai_forbidden", "ai_forbidden")
                            else -> null
                        }
                    }))
                if (submitted.status !in setOf(AiOperationStatus.RUNNING, AiOperationStatus.WAITING))
                    pending.replace(id, running, running.copy(state = submitted.status.name.lowercase(), result = submitted.result))
        } catch (error: Exception) {
            pending.replace(id, running, running.copy(state = "failed", result = AiOperationResult.Failed("ai_operation_failed", error.message ?: "ai_operation_failed")))
        }
    }

    private fun baseline(): String = MiniJson.encode(mapOf(
        "snapshot" to repository.snapshot.toString(), "settings" to repository.readRawSettings(),
        "profileSettings" to repository.embeddedSettingsById()))

    @Synchronized private fun pruneReceipts() {
        val terminal = pending.entries.filter { (_, operation) ->
            operation.state in setOf("completed", "failed", "cancelled") ||
                gateway?.status(operation.context.requestId)?.status in setOf(AiOperationStatus.COMPLETED, AiOperationStatus.CANCELLED, AiOperationStatus.FAILED)
        }.sortedBy { it.value.createdAt }
        val revoked = terminal.filter { !grants.containsKey(it.value.grantId) }
        (revoked + terminal.filter { grants.containsKey(it.value.grantId) }.take((pending.size - revoked.size - 400).coerceAtLeast(0))).forEach {
            if (grants.containsKey(it.value.grantId)) retiredRequests.add(it.key)
            gateway?.forget(it.key)
            pending.remove(it.key, it.value)
        }
    }

    private fun receipt(id: String, operation: Pending): Map<String, *> {
        val remote = if (operation.state == "running") gateway?.status(id) else null
        val outcome = remote?.result ?: operation.result
        val state = remote?.status?.let { if (it == AiOperationStatus.WAITING) "waiting_user_action" else it.name.lowercase() } ?: operation.state
        val completed = (outcome as? AiOperationResult.Completed)?.let { runCatching { MiniJson.parse(it.text) as? Map<*, *> }.getOrNull() }
        return mapOf(
        "operationId" to id, "id" to id, "owner" to operation.grantId, "tool" to operation.name,
        "profileId" to operation.context.profileId, "status" to state,
        "undo" to completed?.get("undo"),
        "preview" to mapOf("arguments" to MiniJson.parse(operation.arguments),
            "target" to repository.snapshot.profiles.firstOrNull { it.id == operation.context.profileId }?.name,
            "authorizedProfiles" to grants[operation.grantId]?.profileIds?.toList(),
            "fullDataAuthorized" to ("all_data" in grants[operation.grantId]?.appDomains.orEmpty()),
            "confirmationBaselineCaptured" to true),
        "result" to when (val result = outcome) {
            is AiOperationResult.Completed -> mapOf("text" to result.text)
            is AiOperationResult.Cancelled -> mapOf("reason" to result.reason)
            is AiOperationResult.Failed -> mapOf("code" to result.code, "message" to result.message)
            is AiOperationResult.NeedsUserAction -> mapOf("requestId" to result.request.id, "kind" to result.request.kind.name, "pageId" to result.request.pageId, "title" to result.request.title)
            null -> null
        },
        )
    }

    private fun schema(name: String): Map<String, *> {
        val strings = listOf("id", "name", "teacher", "location", "note", "from", "to", "sourceDate", "date", "startTime", "endTime", "setting", "value", "taskId", "schemeId")
            .associateWith { mapOf("type" to "string") }
        val integers = listOf("dayOfWeek", "startSection", "endSection", "minutes", "minimumMinutes").associateWith { mapOf("type" to "integer", "minimum" to 1) }
        val change = mapOf("type" to "object", "properties" to strings + integers + mapOf(
            "action" to mapOf("type" to "string", "enum" to AiProtocol.actions.filterNot { it == "reply" || it.startsWith("query_") || it in setOf("find_free_slots", "check_conflicts", "propose_changes", "propose_study_plan") }),
            "weeks" to mapOf("type" to "array", "items" to mapOf("type" to "integer", "minimum" to 1, "maximum" to 30)),
            "completed" to mapOf("type" to "boolean"), "recurrence" to mapOf("type" to "string", "enum" to listOf("none", "daily", "weekly")),
            "sections" to mapOf("type" to "array", "items" to mapOf("type" to "object", "properties" to mapOf("startTime" to mapOf("type" to "string"), "endTime" to mapOf("type" to "string")), "required" to listOf("startTime", "endTime"))),
            "dateRule" to mapOf("type" to "object", "description" to "id, name, timeSchemeId, startDate, endDate, enabled"),
            "locationGroup" to mapOf("type" to "object", "description" to "id, name, timeSchemeId, enabled, priority, keywords:[{pattern,mode}]"),
        ), "required" to listOf("action"), "additionalProperties" to false)
        val common = mapOf("from" to mapOf("type" to "string", "format" to "date"), "to" to mapOf("type" to "string", "format" to "date"),
            "minutes" to mapOf("type" to "integer", "minimum" to 1), "name" to mapOf("type" to "string"))
        val properties = when (name) {
            "propose_changes", "propose_study_plan" -> common + mapOf("changes" to mapOf("type" to "array", "items" to change, "maxItems" to 100))
            "revise_proposal" -> mapOf("id" to mapOf("type" to "string"), "changes" to mapOf("type" to "array", "items" to change, "maxItems" to 100))
            "apply_changes", "get_operation_result", "propose_undo", "cancel_proposal", "cancel_operation" -> mapOf("id" to mapOf("type" to "string"))
            else -> common
        }
        val required = when (name) {
            "propose_changes", "propose_study_plan" -> listOf("changes")
            "revise_proposal" -> listOf("id", "changes")
            "apply_changes", "get_operation_result", "propose_undo", "cancel_proposal", "cancel_operation" -> listOf("id")
            else -> emptyList()
        }
        return mapOf("type" to "object", "properties" to properties, "required" to required, "additionalProperties" to false)
    }
}
