package com.mutx163.qingyu.platform.ai

import androidx.lifecycle.ViewModelStore
import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.timetable.TimetableProfilesController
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
    @Test fun appearancePreviewBelongsToTheGrantAcrossRequestsAndRollsBackOnRevocation() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val app = AiRuntimeIntegrationTest.TestApplication()
        val owner = ViewModelStore()
        try {
            val memory = InMemoryKeyValueStore()
            var failWrites = false
            val boundary = object : KeyValueStore by memory {
                override fun putString(key: String, value: String) {
                    if (failWrites && key == AppGlobalSettingsStore.KEY) throw java.io.IOException("disk full")
                    memory.putString(key, value)
                }
            }
            val repository = TimetableRepository(TimetableStore(boundary))
            val now = LocalDateTime.of(2027, 1, 1, 0, 0)
            repository.replaceAllProfiles(listOf("a", "b").map {
                TimetableProfile(it, it, currentWeek = 1, createdAt = now, lastUsedAt = now)
            }, "a")
            val model = AiSessionViewModel(app, runtimeRefresh = { _, _ -> })
            owner.put("preview", model)
            model.bind(repository)
            val executor = model.executor
            val gateway = AiLanOperationGateway { executor as AiExternalOperationGateway }
            val session = LanEditSession.forTest("123456", "admin", 1000, 1000, clockMillis = { 1000 })
            AiAgentController(repository, session, AiChanges(repository, { it }, { it }), gateway, executor::definitions, { 1000 }).use { controller ->
                fun post(path: String, token: String, body: String): Map<*, *> {
                    val response = controller.route(LanEditHttpRequest("POST", path, path, emptyMap(), mapOf(
                        "host" to "192.168.1.2:8080", "authorization" to "Bearer $token", "content-type" to "application/json"), body, "192.168.1.3"))!!
                    assertTrue(response.status in 200..299)
                    return MiniJson.parse(response.body.toString(Charsets.UTF_8)) as Map<*, *>
                }
                fun connect(): Pair<String, String> {
                    val data = post("/api/agent/v1/manage/connections", "admin",
                        """{"expanded":true,"mode":"direct","profileIds":["a","b"],"appDomains":["appearance","settings"],"allowedOperations":["appearance_preview_edit","appearance_background_color","settings_set_dock_icon"]}""")
                    val id = data["id"] as String
                    controller.approve(id)
                    return id to data["token"] as String
                }
                suspend fun submit(token: String, body: String): AiOperationStatus {
                    val result = post("/api/agent/v1/execute", token, body)
                    val id = result["id"] as String
                    return withTimeout(3000) {
                        while (gateway.status(id)?.result == null) delay(10)
                        requireNotNull(gateway.status(id)).status
                    }
                }
                suspend fun execute(token: String, action: String): AiOperationStatus {
                    val color = action.startsWith("#")
                    return submit(token, MiniJson.encode(mapOf(
                        "name" to if (color) "appearance_background_color" else "appearance_preview_edit",
                        "profileId" to "a", "arguments" to mapOf((if (color) "color" else "action") to action))))
                }
                val (ownerId, first) = connect()
                val (otherId, second) = connect()
                val settings = SettingsOperations(repository)
                val before = settings.read().timetablePageBackgroundColor
                val originalIcon = settings.read().glassDockButtonIconName
                val dockEdit = """{"name":"settings_set_dock_icon","arguments":{"name":"alarm"}}"""
                val color = if (before == "#123456") "#654321" else "#123456"
                assertEquals(AiOperationStatus.COMPLETED, execute(first, "begin"))
                assertEquals(AiOperationStatus.COMPLETED, execute(first, color))
                assertEquals(AiOperationStatus.COMPLETED, submit(first, dockEdit))
                assertEquals("alarm", settings.read().glassDockButtonIconName)
                for (action in listOf("cancel", "save", "#987654")) assertEquals(AiOperationStatus.FAILED, execute(second, action))
                controller.revoke(otherId)
                model.stop()
                assertEquals(color, settings.read().timetablePageBackgroundColor)
                controller.revoke(ownerId)
                assertEquals(before, settings.read().timetablePageBackgroundColor)
                assertEquals(originalIcon, settings.read().glassDockButtonIconName)
                assertNull(aiSettingsPreviewBaseline(repository))

                val (deletedOwner, third) = connect()
                assertEquals(AiOperationStatus.COMPLETED, execute(third, "begin"))
                assertEquals(AiOperationStatus.COMPLETED, execute(third, color))
                assertEquals(AiOperationStatus.COMPLETED, submit(third, dockEdit))
                TimetableProfilesController(repository).deleteProfile("a")
                assertEquals("b", repository.snapshot.activeProfileId)
                settings.update("b") { it.copy(timetablePageBackgroundColor = color) }
                assertEquals("alarm", settings.read().glassDockButtonIconName)
                failWrites = true
                controller.revoke(deletedOwner)
                assertNotNull(aiSettingsPreviewBaseline(repository))
                assertEquals("alarm", settings.read().glassDockButtonIconName)
                assertEquals(color, settings.read().timetablePageBackgroundColor)
                failWrites = false
                controller.revoke(deletedOwner)
                assertEquals(originalIcon, settings.read().glassDockButtonIconName)
                assertEquals(color, settings.read().timetablePageBackgroundColor)
                val phone = AiExecutionContext("phone", "b", now.toLocalDate())
                val begun = executor.execute("appearance_preview_edit", mapOf("action" to "begin"), phone)
                assertTrue(begun.toString(), begun is AiOperationResult.Completed)
            }
        } finally {
            owner.clear()
            Dispatchers.resetMain()
            app.directory.deleteRecursively()
        }
    }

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
