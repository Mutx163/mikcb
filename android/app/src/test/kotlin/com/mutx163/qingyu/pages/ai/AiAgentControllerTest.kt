package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.share.LanEditSession
import com.mutx163.qingyu.transfer.lan.LanEditHttpRequest
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class AiAgentControllerTest {
    private var now = 1000L
    private val repository = TimetableRepository(TimetableStore(InMemoryKeyValueStore())).apply {
        updateSettings(snapshot.settings.copy(semesterStartDate = LocalDate.now().atStartOfDay()))
    }
    private val session = LanEditSession.forTest("123456", "admin", now, now, clockMillis = { now })
    private val controller = AiAgentController(repository, session, AiChanges(repository, { it }, { it })) { now }
    private fun request(path: String, token: String, body: String = "{}", method: String = "POST") =
        LanEditHttpRequest(method, path, path, emptyMap(), mapOf("host" to "192.168.1.2:8080", "authorization" to "Bearer $token", "content-type" to "application/json"), body, "192.168.1.3")
    private fun create(mode: String): Pair<String, String> {
        val response = controller.route(request("/api/agent/v1/manage/connections", "admin", "{\"mode\":\"$mode\"}"))!!
        assertEquals(201, response.status)
        val data = MiniJson.parse(response.body.toString(Charsets.UTF_8)) as Map<*, *>
        return data["id"] as String to data["token"] as String
    }
    @Test fun readTokenCannotWriteOrUseLegacyApi() {
        val (_, token) = create("read")
        assertEquals(403, controller.route(request("/api/v1/courses", token))!!.status)
        assertEquals(403, controller.route(request("/api/agent/v1/proposals", token, "{\"changes\":[]}"))!!.status)
    }
    @Test fun directModeRequiresPhoneApprovalAndCanBeRevoked() {
        val (id, token) = create("direct")
        val path = "/api/agent/v1/capabilities"
        assertEquals(401, controller.route(request(path, token, method = "GET"))!!.status)
        controller.approve(id)
        assertEquals(200, controller.route(request(path, token, method = "GET"))!!.status)
        controller.revoke(id)
        assertEquals(401, controller.route(request(path, token, method = "GET"))!!.status)
    }
    @Test fun mcpInitializationAndToolListUseJsonRpcEnvelope() {
        val (_, token) = create("read")
        val response = controller.route(request("/mcp", token, """{"jsonrpc":"2.0","id":4,"method":"initialize","params":{"protocolVersion":"2025-06-18"}}"""))!!
        val data = MiniJson.parse(response.body.toString(Charsets.UTF_8)) as Map<*, *>
        assertEquals(4L, data["id"])
        assertEquals("2025-06-18", (data["result"] as Map<*, *>)["protocolVersion"])
        assertEquals(202, controller.route(request("/mcp", token, """{"jsonrpc":"2.0","method":"notifications/initialized"}"""))!!.status)
    }
    @Test fun agentTokenCannotManageConnections() {
        val (_, token) = create("read")
        assertEquals(403, controller.route(request("/api/agent/v1/manage/connections", token))!!.status)
    }
    @Test fun grantExpiresWithoutAutomaticRenewal() {
        val (_, token) = create("read")
        now += 60 * 60 * 1000 + 1
        assertEquals(401, controller.route(request("/api/agent/v1/capabilities", token, method = "GET"))!!.status)
    }

    private class Gateway : AiExternalOperationGateway {
        val receipts = linkedMapOf<String, AiOperationReceipt>()
        val calls = mutableListOf<Pair<String, AiExecutionContext>>()
        override fun submit(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationReceipt {
            calls += name to context
            return AiOperationReceipt(context.requestId, name, AiOperationResult.NeedsUserAction(
                AiUserActionRequest(context.requestId, AiUserActionKind.PICK_FILE, null, "Choose", "{}", context.profileId))).also { receipts[context.requestId] = it }
        }
        override fun status(requestId: String) = receipts[requestId]
        override fun cancel(requestId: String): AiOperationReceipt? = receipts[requestId]?.copy(result = AiOperationResult.Cancelled("cancelled"), status = AiOperationStatus.CANCELLED)?.also { receipts[requestId] = it }
    }
    private fun shared(gateway: Gateway) = AiAgentController(repository, session, AiChanges(repository, { it }, { it }), gateway, {
        listOf(AiToolDefinition("settings_global", "Global", "{\"type\":\"object\"}", AiCapabilityScope.APP, true),
            AiToolDefinition("settings_profile", "Profile", "{\"type\":\"object\"}", AiCapabilityScope.PROFILE, true),
            AiToolDefinition("transfer_file", "File", "{\"type\":\"object\"}", AiCapabilityScope.APP, true))
    }, { now })
    private fun decode(response: com.mutx163.qingyu.transfer.lan.LanEditHttpResponse) = MiniJson.parse(response.body.toString(Charsets.UTF_8)) as Map<*, *>
    private fun grant(controller: AiAgentController, domains: List<String>, profiles: List<String>, mode: String = "direct"): Pair<String, String> {
        val response = controller.route(request("/api/agent/v1/manage/connections", "admin", MiniJson.encode(mapOf(
            "expanded" to true, "mode" to mode, "profileIds" to profiles, "appDomains" to domains,
            "allowedOperations" to listOf("settings_global", "settings_profile", "transfer_file")))))!!
        assertEquals(201, response.status)
        val data = decode(response)
        assertEquals(false, data["approved"])
        controller.approve(data["id"] as String)
        return data["id"] as String to data["token"] as String
    }
    @Test fun appDomainGrantCannotMutateProfilePreference() {
        val gateway = Gateway()
        val shared = shared(gateway)
        val (_, token) = grant(shared, listOf("settings"), emptyList())
        assertEquals(403, shared.route(request("/api/agent/v1/execute", token, """{"name":"settings_profile","arguments":{}}"""))!!.status)
        assertTrue(gateway.calls.isEmpty())
    }
    @Test fun profileGrantCannotMutateGlobalPreference() {
        val gateway = Gateway()
        val shared = shared(gateway)
        val (_, token) = grant(shared, emptyList(), listOf(repository.snapshot.activeProfileId!!))
        assertEquals(403, shared.route(request("/api/agent/v1/execute", token, """{"name":"settings_global","arguments":{}}"""))!!.status)
        assertTrue(gateway.calls.isEmpty())
    }
    @Test fun legacyGrantNeverInheritsSharedDirectory() {
        val shared = shared(Gateway())
        val data = decode(shared.route(request("/api/agent/v1/manage/connections", "admin", """{"mode":"read"}"""))!!)
        val token = data["token"] as String
        val capabilities = decode(shared.route(request("/api/agent/v1/capabilities", token, method = "GET"))!!)
        assertFalse((capabilities["tools"] as List<*>).contains("settings_global"))
        assertEquals(403, shared.route(request("/api/agent/v1/execute", token, """{"name":"settings_global","arguments":{}}"""))!!.status)
    }
    @Test fun longOperationReturnsStableReceiptAndPollsSharedResult() {
        val gateway = Gateway()
        val shared = shared(gateway)
        val (_, token) = grant(shared, listOf("transfer"), emptyList())
        val response = shared.route(request("/api/agent/v1/execute", token, """{"name":"transfer_file","arguments":{}}"""))!!
        assertEquals(200, response.status)
        val data = decode(response)
        assertEquals("waiting_user_action", data["status"])
        val id = data["operationId"] as String
        assertEquals(id, gateway.calls.single().second.requestId)
        gateway.receipts[id] = AiOperationReceipt(id, "transfer_file", AiOperationResult.Completed("actual-written-result"))
        val polled = decode(shared.route(request("/api/agent/v1/operations/$id", token, method = "GET"))!!)
        assertEquals("completed", polled["status"])
        assertEquals("actual-written-result", (polled["result"] as Map<*, *>)["text"])
    }
    @Test fun confirmModeDoesNotSubmitUntilExplicitUserApproval() {
        val gateway = Gateway()
        val shared = shared(gateway)
        val (_, token) = grant(shared, listOf("settings"), emptyList(), "confirm")
        val data = decode(shared.route(request("/api/agent/v1/execute", token, """{"name":"settings_global","arguments":{}}"""))!!)
        assertEquals("awaiting_confirmation", data["status"])
        assertTrue(gateway.calls.isEmpty())
        val id = data["operationId"] as String
        assertEquals(202, shared.route(request("/api/agent/v1/manage/confirm_operation", "admin", MiniJson.encode(mapOf("id" to id, "approved" to true))))!!.status)
        assertEquals(1, gateway.calls.size)
    }
    @Test fun revocationCancelsSharedPendingInteractionAndRejectsPoll() {
        val gateway = Gateway()
        val shared = shared(gateway)
        val (grantId, token) = grant(shared, listOf("transfer"), emptyList())
        val data = decode(shared.route(request("/api/agent/v1/execute", token, """{"name":"transfer_file","arguments":{}}"""))!!)
        val id = data["operationId"] as String
        shared.revoke(grantId)
        assertEquals(AiOperationStatus.CANCELLED, gateway.status(id)?.status)
        assertEquals(401, shared.route(request("/api/agent/v1/operations/$id", token, method = "GET"))!!.status)
    }
    @Test fun legacyHttpAndMcpExamsRetainTitleAndDateAlongsideNewFields() {
        val today = LocalDate.now()
        repository.exams = listOf(com.mutx163.qingyu.core.Exam("exam-1", "course-1", "Math exam", today.atTime(9, 0), "09:00", "11:00", location = "Room 1", seatNumber = "8", createdAt = today.atStartOfDay(), updatedAt = today.atStartOfDay()))
        val (_, token) = create("read")
        val http = decode(controller.route(request("/api/agent/v1/query", token, MiniJson.encode(mapOf("action" to "query_exams", "from" to today.toString(), "to" to today.toString()))))!!)
        val mcp = decode(controller.route(request("/mcp", token, MiniJson.encode(mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "tools/call", "params" to mapOf("name" to "query_exams", "arguments" to mapOf("from" to today.toString(), "to" to today.toString()))))))!!)
        val envelope = mcp["result"] as Map<*, *>
        assertEquals(false, envelope["isError"])
        val text = ((envelope["content"] as List<*>).single() as Map<*, *>)["text"] as String
        val rpc = MiniJson.parse(text) as Map<*, *>
        assertEquals(http, rpc)
        val exam = (http["result"] as List<*>).single() as Map<*, *>
        assertEquals("Math exam", exam["title"])
        assertEquals(today.toString(), exam["date"])
        assertEquals("Math exam", exam["name"])
        assertEquals("8", exam["seatNumber"])
        assertEquals("09:00", exam["startTime"])
    }

    @Test fun identicalStableRetrySubmitsOnceAndPayloadReuseIsRejected() {
        val gateway = Gateway()
        shared(gateway).use { shared ->
            val (_, token) = grant(shared, listOf("transfer"), emptyList())
            val body = """{"name":"transfer_file","requestId":"stable-1","arguments":{"source":"file"}}"""
            val first = decode(shared.route(request("/api/agent/v1/execute", token, body))!!)
            assertEquals(first["operationId"], decode(shared.route(request("/api/agent/v1/execute", token, body))!!)["operationId"])
            assertEquals(1, gateway.calls.size)
            assertEquals(409, shared.route(request("/api/agent/v1/execute", token, body.replace("file\"}", "qr\"}")))!!.status)
            assertEquals(1, gateway.calls.size)
        }
    }

    @Test fun manualChangeDuringExternalApprovalRejectsStaleWrite() {
        val gateway = Gateway()
        shared(gateway).use { shared ->
            val (_, token) = grant(shared, listOf("settings"), emptyList(), "confirm")
            val receipt = decode(shared.route(request("/api/agent/v1/execute", token, """{"name":"settings_global","arguments":{}}"""))!!)
            repository.updateSettingsPatch(mapOf("hideBottomBarOnScroll" to true))
            shared.route(request("/api/agent/v1/manage/confirm_operation", "admin", MiniJson.encode(mapOf("id" to receipt["id"], "approved" to true))))
            assertTrue(gateway.calls.isEmpty())
            assertEquals("failed", decode(shared.route(request("/api/agent/v1/operations/" + receipt["id"], token, method = "GET"))!!)["status"])
        }
    }

    @Test fun externalAuthorizationClosureRejectsRevokedGrantAtActualSave() {
        val gateway = Gateway()
        shared(gateway).use { shared ->
            val (id, token) = grant(shared, listOf("settings"), emptyList())
            shared.route(request("/api/agent/v1/execute", token, """{"name":"settings_global","arguments":{}}"""))
            val execution = gateway.calls.single().second
            assertNull(execution.authorize?.invoke())
            shared.revoke(id)
            assertEquals("ai_forbidden", execution.authorize?.invoke()?.code)
        }
    }


}
