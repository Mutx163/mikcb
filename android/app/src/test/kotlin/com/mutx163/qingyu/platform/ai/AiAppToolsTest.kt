package com.mutx163.qingyu.platform.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.Assert.*
import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.*
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.share.LanEditSession
import com.mutx163.qingyu.transfer.lan.LanEditHttpRequest
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import com.mutx163.qingyu.pages.import.*
import com.mutx163.qingyu.pages.timetable.TimetableProfilesController

class AiAppToolsTest {
    private val definition = appTool("diagnostics_set_reporting", "Reporting", true, mapOf("enabled" to "boolean"), listOf("enabled"))
    @Test fun falseRemainsFalseAtTheToolBoundary() {
        assertEquals(false, appArguments("""{"enabled":false}""", definition)["enabled"])
    }
    @Test fun mistypedBooleanCannotBeIgnoredAsAnOptionalDefault() {
        assertThrows(IllegalArgumentException::class.java) { appArguments("""{"enabled":"false"}""", definition) }
    }
    @Test fun hiddenTargetCannotOverrideTheAuthorizedContext() {
        assertThrows(IllegalArgumentException::class.java) { appArguments("""{"enabled":true,"profileId":"other"}""", definition) }
    }

    @Test fun realTransferProviderExportsOnlyGrantedDataAndFullExportDoesNotNeedProfileSwitch() = runBlocking {
        val application = AiRuntimeIntegrationTest.TestApplication()
        val repository = TimetableRepository(TimetableStore(InMemoryKeyValueStore()))
        val now = LocalDateTime.of(2027, 1, 1, 0, 0)
        repository.replaceAllProfiles(listOf("p1", "p2").map { id -> TimetableProfile(id, id,
            courses = listOf(Course(id = id, name = "Course $id", teacher = "", location = "", dayOfWeek = 1,
                startSection = 1, endSection = 1, startTime = "08:00", endTime = "08:45")),
            currentWeek = 1, createdAt = now, lastUsedAt = now) }, "p1")
        repository.createTimeScheme("Unrelated private template", listOf(SectionTime("10:00", "10:45")))
        val host = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest): AiOperationResult = error("No picker or system operation should start")
        }
        val provider = AiTransferTools(application, repository, host)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val gateway = AiAsyncOperationGateway(AiCapabilityCatalog(listOf(provider)), host, scope)
        val session = LanEditSession.forTest("123456", "admin", 1000, 1000, clockMillis = { 1000 })
        try {
            AiAgentController(repository, session, AiChanges(repository, { it }, { it }), gateway, provider::definitions, { 1000 }).use { controller ->
                fun request(path: String, token: String, value: Map<String, Any?>, method: String = "POST") = controller.route(LanEditHttpRequest(method, path, path,
                    emptyMap(), mapOf("host" to "192.168.1.2:8080", "authorization" to "Bearer $token", "content-type" to "application/json"),
                    MiniJson.encode(value), "192.168.1.3"))!!
                fun connect(ids: List<String>, domains: List<String>): String {
                    val response = request("/api/agent/v1/manage/connections", "admin", mapOf("expanded" to true, "mode" to "direct",
                        "profileIds" to ids, "appDomains" to domains, "allowProfileSwitch" to false,
                        "allowedOperations" to listOf("transfer_export", "transfer_restore")))
                    assertEquals(201, response.status)
                    val grant = MiniJson.parse(response.body.toString(Charsets.UTF_8)) as Map<*, *>
                    controller.approve(grant["id"] as String)
                    return grant["token"] as String
                }
                suspend fun export(token: String, selectedScope: String): String {
                    val response = request("/api/agent/v1/execute", token, mapOf("name" to "transfer_export", "profileId" to "p1",
                        "arguments" to mapOf("scope" to selectedScope, "destination" to "content")))
                    assertEquals(200, response.status)
                    val id = (MiniJson.parse(response.body.toString(Charsets.UTF_8)) as Map<*, *>)["id"] as String
                    val receipt = withTimeout(3000) {
                        while (gateway.status(id)?.status in setOf(AiOperationStatus.RUNNING, AiOperationStatus.WAITING)) delay(5)
                        MiniJson.parse(request("/api/agent/v1/operations/$id", token, emptyMap(), "GET").body.toString(Charsets.UTF_8)) as Map<*, *>
                    }
                    assertEquals(receipt.toString(), "completed", receipt["status"])
                    return (MiniJson.parse((receipt["result"] as Map<*, *>)["text"] as String) as Map<*, *>)["content"] as String
                }
                val single = connect(listOf("p1"), listOf("transfer"))
                val limited = export(single, "current_timetable")
                assertTrue(limited.contains("Course p1"))
                assertFalse(limited.contains("Course p2"))
                assertFalse(limited.contains("Unrelated private template"))
                for (name in listOf("transfer_export", "transfer_restore")) assertEquals(403,
                    request("/api/agent/v1/execute", single, mapOf("name" to name, "profileId" to "p1", "arguments" to mapOf("scope" to "all_data"))).status)
                val full = connect(listOf("p1", "p2"), listOf("transfer", "all_data"))
                assertTrue(export(full, "all_data").contains("Course p2"))
                assertEquals(403, request("/api/agent/v1/execute", full, mapOf("name" to "transfer_restore", "profileId" to "p1", "arguments" to mapOf("scope" to "all_data"))).status)
                assertEquals("p1", repository.snapshot.activeProfileId)
            }
        } finally { scope.cancel(); application.directory.deleteRecursively() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun realBindingsKeepWarehouseReadsAndAuthorizeImportSharedStepsAfterTheActualTargetCommit() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val application = AiRuntimeIntegrationTest.TestApplication()
        val repository = TimetableRepository(TimetableStore(InMemoryKeyValueStore()))
        val profiles = TimetableProfilesController(repository)
        profiles.createProfile("A"); val original = requireNotNull(repository.snapshot.activeProfileId)
        profiles.createProfile("B"); val target = requireNotNull(repository.snapshot.activeProfileId)
        profiles.createProfile("C"); val third = requireNotNull(repository.snapshot.activeProfileId)
        profiles.switchProfile(original)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        var switchManuallyAfterSave = false
        var hostCalls = 0
        val followupChecks = java.util.concurrent.CopyOnWriteArrayList<Pair<String?, String?>>()
        val manualSwitchChecks = java.util.concurrent.CopyOnWriteArrayList<Pair<String?, String?>>()
        val host = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                hostCalls++
                val confirmation = requireNotNull(AiImportSessions.find(request.id)).confirmation
                val profile = requireNotNull(confirmation.target)
                assertTrue(confirmation.confirm(ImportReviewConfirmation(profile.id, profile.settings.semesterStartDate ?: LocalDate.of(2027, 1, 1).atStartOfDay(),
                    profile.settings.semesterWeekCount, listOf(Course(id = request.id, name = "Imported", teacher = "", location = "",
                        dayOfWeek = 1, startSection = 1, endSection = 1, startTime = "08:00", endTime = "08:45")),
                    null, ImportReviewMode.Manual)) is ImportConfirmation.Result.Applied)
                val sharedCheck = requireNotNull(request.authorizeSharedWrite)
                followupChecks += request.authorize?.invoke()?.code to sharedCheck()?.code
                if (followupChecks.last().second == null) {
                    repository.createTimeScheme("Shared after " + request.id, listOf(SectionTime("10:00", "10:45")))
                    request.recordCommitted?.invoke(AiOperationResult.Completed("{\"sharedSteps\":{\"timeScheme\":{\"status\":\"saved\"}}}"))
                }
                if (switchManuallyAfterSave) {
                    profiles.switchProfile(third)
                    manualSwitchChecks += request.authorize?.invoke()?.code to sharedCheck()?.code
                }
                return AiOperationResult.Cancelled("followup_closed")
            }
        }
        val sessionManagement = object : AiSessionManagement {
            override fun currentConversation() = error("unused")
            override fun isTemporary() = false
            override fun newConversation(temporary: Boolean) = error("unused")
            override fun selectConversation(conversation: AiConversation) = error("unused")
            override fun clearConversation() = error("unused")
        }
        val bindings = AiOperationBindings(application, repository, host, sessionManagement, scope)
        val session = LanEditSession.forTest("123456", "admin", 1000, 1000, clockMillis = { 1000 })
        try {
            AiAgentController(repository, session, AiChanges(repository, { it }, { it }), bindings, bindings::definitions, { 1000 }).use { controller ->
                fun request(path: String, token: String, value: Map<String, Any?> = emptyMap(), method: String = "POST") = controller.route(
                    LanEditHttpRequest(method, path, path, emptyMap(), mapOf("host" to "192.168.1.2:8080",
                        "authorization" to "Bearer $token", "content-type" to "application/json"), MiniJson.encode(value), "192.168.1.3"))!!
                fun connect(full: Boolean, switch: Boolean = false, mode: String = "direct"): String {
                    val response = request("/api/agent/v1/manage/connections", "admin", mapOf("expanded" to true, "mode" to mode,
                        "profileIds" to if (full) repository.snapshot.profiles.map { it.id } else listOf(original),
                        "appDomains" to if (full) listOf("timetable", "all_data") else listOf("timetable"),
                        "allowProfileSwitch" to switch, "allowedOperations" to listOf("timetable_warehouse_catalog", "timetable_import")))
                    assertEquals(201, response.status)
                    val grant = MiniJson.parse(response.body.toString(Charsets.UTF_8)) as Map<*, *>
                    controller.approve(grant["id"] as String)
                    return grant["token"] as String
                }
                val read = connect(false, mode = "read")
                val httpTools = MiniJson.parse(request("/api/agent/v1/tools", read, method = "GET").body.toString(Charsets.UTF_8)) as Map<*, *>
                val rpc = MiniJson.parse(request("/mcp", read, mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "tools/list")).body.toString(Charsets.UTF_8)) as Map<*, *>
                for (tools in listOf(httpTools["tools"], (rpc["result"] as Map<*, *>)["tools"])) {
                    val catalog = (tools as List<*>).map { it as Map<*, *> }.single { it["name"] == "timetable_warehouse_catalog" }
                    val schema = catalog["inputSchema"] as Map<*, *>
                    val action = (schema["properties"] as Map<*, *>)["action"] as Map<*, *>
                    assertEquals(setOf("schools", "adapters", "detail"), (action["enum"] as List<*>).toSet())
                }
                suspend fun import(token: String, arguments: Map<String, Any?>): Map<*, *> {
                    val response = request("/api/agent/v1/execute", token, mapOf("name" to "timetable_import", "profileId" to original, "arguments" to arguments))
                    assertEquals(200, response.status)
                    val id = (MiniJson.parse(response.body.toString(Charsets.UTF_8)) as Map<*, *>)["id"] as String
                    val receipt = withTimeout(5000) {
                        while (bindings.status(id)?.status in setOf(AiOperationStatus.RUNNING, AiOperationStatus.WAITING)) delay(5)
                        MiniJson.parse(request("/api/agent/v1/operations/$id", token, method = "GET").body.toString(Charsets.UTF_8)) as Map<*, *>
                    }
                    assertEquals(receipt.toString(), "completed", receipt["status"])
                    val facts = MiniJson.parse((receipt["result"] as Map<*, *>)["text"] as String) as Map<*, *>
                    assertEquals("saved", facts["courseStatus"])
                    assertEquals(1L, facts["importedCount"])
                    return facts
                }
                val single = connect(false)
                import(single, mapOf("source" to "image"))
                assertEquals(null to "ai_forbidden", followupChecks.last())
                val noSwitch = connect(true)
                assertEquals(403, request("/api/agent/v1/execute", noSwitch, mapOf("name" to "timetable_import", "profileId" to original,
                    "arguments" to mapOf("source" to "image", "targetId" to target))).status)
                assertEquals(1, hostCalls)
                val full = connect(true, switch = true)
                assertEquals(target, import(full, mapOf("source" to "image", "targetId" to target))["profileId"])
                assertEquals(null to null, followupChecks.last())
                profiles.switchProfile(original)
                switchManuallyAfterSave = true
                import(full, mapOf("source" to "image", "targetId" to target))
                assertEquals(third, repository.snapshot.activeProfileId)
                assertEquals("ai_stale" to "ai_stale", manualSwitchChecks.single())
                switchManuallyAfterSave = false
                profiles.switchProfile(original)
                val created = import(full, mapOf("source" to "image", "newProfileName" to "New target"))
                assertEquals(null to null, followupChecks.last())
                assertTrue((created["sharedSteps"] as Map<*, *>).containsKey("timeScheme"))
                assertEquals(created["profileId"], repository.snapshot.activeProfileId)
            }
        } finally { scope.cancel(); Dispatchers.resetMain(); application.directory.deleteRecursively() }
    }
}
