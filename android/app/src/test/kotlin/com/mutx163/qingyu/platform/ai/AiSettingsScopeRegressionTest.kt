package com.mutx163.qingyu.platform.ai

import androidx.lifecycle.ViewModelStore
import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.platform.AiLocalStore
import com.mutx163.qingyu.share.LanEditSession
import com.mutx163.qingyu.transfer.lan.LanEditHttpRequest
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AiSettingsScopeRegressionTest {
    @Test fun reminderReadUsesAuthorizedProfileAndRejectsStaleOrUnGrantedTargets() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val application = AiRuntimeIntegrationTest.TestApplication()
        val owner = ViewModelStore()
        try {
            val repository = TimetableRepository(TimetableStore(InMemoryKeyValueStore()))
            val now = LocalDateTime.of(2027, 1, 1, 0, 0)
            repository.replaceAllProfiles(listOf("a", "b").map {
                TimetableProfile(it, it, currentWeek = 1, createdAt = now, lastUsedAt = now)
            }, "a")
            repository.updateSettingsPatch(mapOf("liveShowBeforeClassMinutes" to 10))
            val viewModel = AiSessionViewModel(application)
            owner.put("assistant", viewModel)
            viewModel.bind(repository)
            val executor = viewModel.executor
            val schema = MiniJson.parse(executor.definitions(
                AiExecutionContext("catalog", "a", LocalDate.of(2027, 1, 1)))
                .first { it.name == "settings_update" }.inputSchema) as Map<*, *>
            val operation = (schema["properties"] as Map<*, *>)["operationId"] as Map<*, *>
            assertTrue((operation["enum"] as List<*>).containsAll(listOf(
                "homeWidget.showCountdown", "homeWidget.countdownLead", "homeWidget.countdownStyle")))
            AiLocalStore(application).savePermission("write", false)
            val original = AiExecutionContext("run", "a", LocalDate.of(2027, 1, 1))
            val first = executor.execute("live_settings_read", "{}", original) as AiOperationResult.Completed
            assertEquals(10L, ((MiniJson.parse(first.text) as Map<*, *>)["timing"] as Map<*, *>)["liveShowBeforeClassMinutes"])
            repository.setActiveProfile("b")
            repository.updateSettingsPatch(mapOf("liveShowBeforeClassMinutes" to 30))
            val stale = executor.execute("live_settings_read", "{}", original)
            assertTrue("$stale", stale is AiOperationResult.Failed)
            val second = executor.execute("live_settings_read", "{}", original.copy(profileId = "b")) as AiOperationResult.Completed
            assertEquals(30L, ((MiniJson.parse(second.text) as Map<*, *>)["timing"] as Map<*, *>)["liveShowBeforeClassMinutes"])

            val session = LanEditSession.forTest("123456", "admin", 1000, 1000, clockMillis = { 1000 })
            AiAgentController(repository, session, AiChanges(repository, { it }, { it }),
                executor as AiExternalOperationGateway, executor::definitions, { 1000 }).use { controller ->
                fun request(path: String, token: String, body: String) = LanEditHttpRequest(
                    "POST", path, path, emptyMap(), mapOf("host" to "192.168.1.2:8080",
                        "authorization" to "Bearer $token", "content-type" to "application/json"), body, "192.168.1.3")
                val granted = controller.route(request("/api/agent/v1/manage/connections", "admin",
                    """{"expanded":true,"mode":"read","profileIds":["a"],"appDomains":["live"],"allowedOperations":["live_settings_read"]}"""))!!
                assertEquals(201, granted.status)
                val grant = MiniJson.parse(granted.body.toString(Charsets.UTF_8)) as Map<*, *>
                controller.approve(grant["id"] as String)
                val denied = controller.route(request("/api/agent/v1/execute", grant["token"] as String,
                    """{"name":"live_settings_read","profileId":"b","arguments":{}}"""))!!
                assertEquals(403, denied.status)
                val receipt = controller.route(request("/api/agent/v1/execute", grant["token"] as String,
                    """{"name":"live_settings_read","profileId":"a","arguments":{}}"""))!!
                val id = (MiniJson.parse(receipt.body.toString(Charsets.UTF_8)) as Map<*, *>)["id"] as String
                withTimeout(2000) {
                    while ((executor as AiExternalOperationGateway).status(id)?.status !in
                        setOf(AiOperationStatus.FAILED, AiOperationStatus.COMPLETED)) delay(10)
                }
                val current = controller.route(request("/api/agent/v1/execute", grant["token"] as String,
                    MiniJson.encode(mapOf("name" to "get_operation_result", "arguments" to mapOf("id" to id)))))!!
                val result = MiniJson.parse(current.body.toString(Charsets.UTF_8)) as Map<*, *>
                assertEquals("ai_stale", (result["result"] as Map<*, *>)["code"])
            }
        } finally {
            owner.clear()
            Dispatchers.resetMain()
            application.directory.deleteRecursively()
        }
    }
}
