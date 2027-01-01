package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.share.LanEditSession
import com.mutx163.qingyu.transfer.lan.LanEditHttpRequest
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
import com.mutx163.qingyu.platform.ai.AiCourseTools
import com.mutx163.qingyu.platform.ai.AiProfileTools
import com.mutx163.qingyu.platform.ai.AiTimeSchemeTools
import com.mutx163.qingyu.platform.ai.AiImportTools
import com.mutx163.qingyu.pages.import.ImportRandomColorStore
import com.mutx163.qingyu.pages.timetable.TimetableProfilesController
import kotlin.coroutines.*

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

    @Test fun realMixedDomainActionsRespectSingleFullAndReadGrants() {
        repository.addCourse(com.mutx163.qingyu.core.Course(id = "seed", name = "Original", teacher = "", location = "",
            dayOfWeek = 1, startSection = 1, endSection = 1, startTime = "08:00", endTime = "08:45"))
        val original = requireNotNull(repository.snapshot.activeProfileId)
        val profiles = TimetableProfilesController(repository)
        profiles.createProfile("Private")
        val other = requireNotNull(repository.snapshot.activeProfileId)
        repository.addCourse(com.mutx163.qingyu.core.Course(id = "private-course", name = "B confidential course", teacher = "B confidential teacher", location = "B confidential room",
            dayOfWeek = 2, startSection = 1, endSection = 1, startTime = "08:00", endTime = "08:45"))
        profiles.switchProfile(original)
        val colorStore = InMemoryKeyValueStore()
        val host = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest) = AiOperationResult.Completed("confirmed")
        }
        val changes = AiChanges(repository, { it }, { it })
        val providers = listOf(AiProfileTools(repository, host), AiTimeSchemeTools(repository, host, changes),
            AiCourseTools(repository, changes, host), AiImportTools(repository, colorStore, host))
        val gateway = object : AiExternalOperationGateway {
            val receipts = mutableMapOf<String, AiOperationReceipt>()
            override fun submit(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationReceipt {
                var result: Result<AiOperationResult>? = null
                val provider = providers.first { it.definitions(context).any { tool -> tool.name == name } }
                suspend { provider.execute(name, argumentsJson, context) }.startCoroutine(object : Continuation<AiOperationResult> {
                    override val context = EmptyCoroutineContext
                    override fun resumeWith(value: Result<AiOperationResult>) { result = value }
                })
                return AiOperationReceipt(context.requestId, name, requireNotNull(result).getOrThrow()).also { receipts[context.requestId] = it }
            }
            override fun status(requestId: String) = receipts[requestId]
            override fun cancel(requestId: String) = receipts[requestId]
        }
        AiAgentController(repository, session, changes, gateway, { context -> providers.flatMap { it.definitions(context) } }, { now }).use { external ->
            fun connect(ids: List<String>, domains: List<String>, switch: Boolean = false, mode: String = "direct"): String {
                val response = decode(external.route(request("/api/agent/v1/manage/connections", "admin", MiniJson.encode(mapOf(
                    "expanded" to true, "mode" to mode, "profileIds" to ids, "appDomains" to domains, "allowProfileSwitch" to switch,
                    "allowedOperations" to listOf("timetable_profile", "timetable_time_scheme", "timetable_change", "timetable_operation", "timetable_import_colors", "timetable_import")))))!!)
                external.approve(response["id"] as String)
                return response["token"] as String
            }
            fun invoke(token: String, name: String, args: Map<String, Any?>) = external.route(request("/api/agent/v1/execute", token,
                MiniJson.encode(mapOf("name" to name, "profileId" to original, "arguments" to args))))!!
            val single = connect(listOf(original), listOf("timetable"))
            val before = repository.snapshot
            assertEquals(403, invoke(single, "timetable_profile", mapOf("action" to "rename", "id" to other, "name" to "Leaked")).status)
            assertEquals(403, invoke(single, "timetable_profile", mapOf("action" to "list")).status)
            assertEquals(403, invoke(single, "timetable_time_scheme", mapOf("action" to "create", "name" to "Shared")).status)
            assertEquals(403, invoke(single, "timetable_change", mapOf("action" to "propose_changes", "changes" to listOf(mapOf("action" to "delete_date_rule", "id" to "rule")))).status)
            assertEquals(403, invoke(single, "timetable_import", mapOf("source" to "image", "targetId" to other)).status)
            assertEquals(before, repository.snapshot)
            assertEquals("completed", decode(invoke(single, "timetable_profile", mapOf("action" to "rename", "id" to original, "name" to "Mine")))["status"])
            repository.reload()
            assertEquals("Mine", repository.snapshot.profiles.first { it.id == original }.name)
            assertEquals("Private", repository.snapshot.profiles.first { it.id == other }.name)
            val readonly = connect(listOf(original), listOf("timetable"), mode = "read")
            val palette = ImportRandomColorStore(colorStore).snapshot()
            assertEquals("completed", decode(invoke(readonly, "timetable_import_colors", mapOf("action" to "get")))["status"])
            assertEquals(403, invoke(readonly, "timetable_import_colors", mapOf("action" to "set", "enabled" to !palette.enabled)).status)
            assertEquals(palette, ImportRandomColorStore(colorStore).snapshot())
            val full = connect(listOf(original, other), listOf("timetable", "all_data"), switch = true)
            assertEquals("completed", decode(invoke(full, "timetable_time_scheme", mapOf("action" to "create", "name" to "Shared")))["status"])
            val scheme = repository.snapshot.timeSchemes.first { it.name == "Shared" }
            assertEquals("completed", decode(invoke(full, "timetable_change", mapOf("action" to "upsert_date_rule", "dateRule" to mapOf("id" to "rule", "name" to "Exam week", "timeSchemeId" to scheme.id, "startDate" to LocalDate.now().toString(), "endDate" to LocalDate.now().plusDays(1).toString(), "enabled" to true))))["status"])
            repository.reload()
            assertEquals(scheme.id, repository.snapshot.scheduleDateRules.single { it.id == "rule" }.timeSchemeId)
            assertEquals("completed", decode(invoke(full, "timetable_import_colors", mapOf("action" to "set", "enabled" to !palette.enabled)))["status"])
            assertEquals(!palette.enabled, ImportRandomColorStore(colorStore).snapshot().enabled)
            val noSwitch = connect(listOf(original, other), listOf("timetable", "all_data"))
            assertEquals(403, invoke(noSwitch, "timetable_profile", mapOf("action" to "switch", "id" to other)).status)
            assertEquals(403, invoke(noSwitch, "timetable_import", mapOf("source" to "image", "targetId" to other)).status)
            assertEquals(original, repository.snapshot.activeProfileId)

            fun publicResult(response: com.mutx163.qingyu.transfer.lan.LanEditHttpResponse): Map<*, *> {
                assertEquals(200, response.status)
                val body = response.body.toString(Charsets.UTF_8)
                assertFalse(body, body.contains("B confidential"))
                assertFalse(body, body.contains("beforeProfiles"))
                assertFalse(body, body.contains("afterProfiles"))
                return decode(response)
            }
            fun rpc(token: String, name: String, args: Map<String, Any?>): Map<*, *> {
                val envelope = publicResult(external.route(request("/mcp", token, MiniJson.encode(mapOf("jsonrpc" to "2.0", "id" to 9,
                    "method" to "tools/call", "params" to mapOf("name" to name, "arguments" to args)))))!!)["result"] as Map<*, *>
                assertEquals(false, envelope["isError"])
                return MiniJson.parse(((envelope["content"] as List<*>).single() as Map<*, *>)["text"] as String) as Map<*, *>
            }
            val changed = publicResult(invoke(single, "timetable_change", mapOf("action" to "update_course", "id" to "seed", "location" to "A new room")))
            assertEquals("completed", changed["status"])
            val changeId = (MiniJson.parse((changed["result"] as Map<*, *>)["text"] as String) as Map<*, *>)["id"] as String
            publicResult(external.route(request("/api/agent/v1/operations/" + changed["id"], single, method = "GET"))!!)
            rpc(single, "timetable_operation", mapOf("action" to "status", "id" to changeId, "_profileId" to original))
            rpc(single, "timetable_operation", mapOf("action" to "undo", "id" to changeId, "_profileId" to original))
            repository.reload()
            assertEquals("", repository.snapshot.courses.single { it.id == "seed" }.location)

            val legacy = decode(external.route(request("/api/agent/v1/manage/connections", "admin", "{\"mode\":\"direct\"}"))!!)
            external.approve(legacy["id"] as String)
            val legacyToken = legacy["token"] as String
            val proposal = publicResult(external.route(request("/api/agent/v1/proposals", legacyToken, MiniJson.encode(mapOf("changes" to listOf(
                mapOf("action" to "update_course", "id" to "seed", "location" to "Legacy room"))))))!!)
            val proposalId = proposal["id"] as String
            rpc(legacyToken, "apply_changes", mapOf("id" to proposalId))
            publicResult(external.route(request("/api/agent/v1/operations/$proposalId", legacyToken, method = "GET"))!!)
            rpc(legacyToken, "get_operation_result", mapOf("id" to proposalId))
            rpc(legacyToken, "propose_undo", mapOf("id" to proposalId))
            repository.reload()
            assertEquals("", repository.snapshot.courses.single { it.id == "seed" }.location)
            assertEquals("B confidential room", repository.snapshot.profiles.first { it.id == other }.courses.single().location)
        }
    }

}
