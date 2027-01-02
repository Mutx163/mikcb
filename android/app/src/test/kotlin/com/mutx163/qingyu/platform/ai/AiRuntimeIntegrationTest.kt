package com.mutx163.qingyu.platform.ai

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.ViewModelStore
import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.live.LiveDisplayCodec
import com.mutx163.qingyu.pages.transfer.*
import com.mutx163.qingyu.share.TransferChannel
import com.mutx163.qingyu.share.TransferScope
import com.mutx163.qingyu.pages.import.AiImportSessions
import com.mutx163.qingyu.pages.import.ImportConfirmation
import com.mutx163.qingyu.pages.import.ImportRandomColorStore
import com.mutx163.qingyu.pages.import.ImportReviewConfirmation
import com.mutx163.qingyu.pages.import.ImportReviewMode
import com.mutx163.qingyu.pages.import.warehouse.WarehouseCheckBinding
import com.mutx163.qingyu.pages.import.warehouse.WarehousePresetTimeSlotsWriteBack
import com.mutx163.qingyu.pages.import.warehouse.WarehouseMacroRecord
import com.mutx163.qingyu.pages.import.warehouse.WarehouseMacroStore
import com.mutx163.qingyu.pages.import.warehouse.WarehouseBoundCourseCheckStore
import com.mutx163.qingyu.platform.AiLocalStore
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import java.lang.reflect.Proxy
import java.time.LocalDate
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import okio.Buffer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AiRuntimeIntegrationTest {
    private lateinit var application: TestApplication
    private lateinit var repository: TimetableRepository
    private lateinit var scope: CoroutineScope
    // Exclude Android scheduling only; persistence, providers, bindings and runners stay real.
    private val runtimeRefresh: (Context, TimetableRepository) -> Unit = { _, _ -> }
    private val execution get() = AiExecutionContext("run", repository.snapshot.activeProfileId, LocalDate.of(2027, 1, 1))
    private val session = object : AiSessionManagement {
        override fun currentConversation() = error("unused")
        override fun isTemporary() = false
        override fun newConversation(temporary: Boolean) = error("unused")
        override fun selectConversation(conversation: AiConversation) = error("unused")
        override fun clearConversation() = error("unused")
    }
    private val host = object : AiHostActions {
        override suspend fun perform(request: AiUserActionRequest): AiOperationResult = error("unexpected interaction")
    }

    @Before fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        application = TestApplication()
        repository = TimetableRepository(TimetableStore(InMemoryKeyValueStore()))
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }
    @After fun cleanup() { scope.cancel(); Dispatchers.resetMain(); application.directory.deleteRecursively() }

    @Test fun completeRealDirectoryIsSentToOfficialKoogWithoutTruncation() = runBlocking {
        val bindings = AiOperationBindings(application, repository, host, session, scope, runtimeRefresh = runtimeRefresh)
        for (diagnostics in listOf(false, true)) {
            application.diagnostics = diagnostics
            val definitions = bindings.definitions(execution)
            assertTrue("tools count=${definitions.size}", definitions.size <= 128)
            assertEquals(definitions.size, definitions.map { it.name }.distinct().size)
            val endpoint = AiEndpoint("s", "s", "https://example.com/v1", "m")
            var sent = emptySet<String>()
            var sentCount = 0
            val http = QingyuKoogHttpClient(endpoint, "secret") { spec ->
                val buffer = Buffer(); spec.body!!.writeTo(buffer)
                val request = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
                val tools = request.getValue("tools").jsonArray
                sentCount = tools.size
                sent = tools.map { it.jsonObject.getValue("function").jsonObject.getValue("name").jsonPrimitive.content }.toSet()
                """{"id":"r","object":"chat.completion","created":1,"model":"m","choices":[{"index":0,"message":{"role":"assistant","content":"done"},"finish_reason":"stop"}]}"""
            }
            AiKoogRunner().run(endpoint, http, listOf(AiMessage("user", "hello")), execution, bindings, host)
            assertEquals(definitions.map { it.name }.toSet(), sent)
            assertEquals(definitions.size, sentCount)
            assertTrue("actual tools count=$sentCount", sentCount <= 128)
            println("AI_FULL_DIRECTORY diagnostics=$diagnostics definitions=${definitions.size} modelTools=$sentCount")
        }
    }

    @Test fun permissionsFilterDataActionsAndRevocationIsCheckedAfterConfirmation() = runBlocking {
        val store = AiLocalStore(application)
        val bindings = AiOperationBindings(application, repository, host, session, scope, runtimeRefresh = runtimeRefresh)
        store.savePermission("settings", false)
        var definitions = bindings.definitions(execution)
        assertFalse(definitions.any { it.name == "settings_read_profile" })
        val queries = MiniJson.parse(definitions.first { it.name == "timetable_query" }.inputSchema) as Map<*, *>
        val action = (queries["properties"] as Map<*, *>)["action"] as Map<*, *>
        assertFalse((action["enum"] as List<*>).contains("query_settings"))
        assertTrue(bindings.execute("timetable_query", "{\"action\":\"query_settings\"}", execution) is AiOperationResult.Failed)
        store.savePermission("read", false)
        definitions = bindings.definitions(execution)
        assertFalse(definitions.any { it.name == "timetable_query" })
        store.savePermission("settings", true)
        store.savePermission("write", false)
        assertTrue(bindings.definitions(execution).any { it.name == "settings_read_profile" })
        store.savePermission("write", true)
        application.getSharedPreferences("qingyu_ai_private", 0).edit().putString("endpoints", MiniJson.encode(listOf(AiEndpoint("s", "s", "https://old.example/v1", "m").toJson()))).commit()
        val revokeHost = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                store.savePermission("write", false)
                return AiOperationResult.Completed("confirmed")
            }
        }
        val protected = AiOperationBindings(application, repository, revokeHost, session, scope, runtimeRefresh = runtimeRefresh)
        assertTrue(protected.execute("ai_manage", "{\"action\":\"delete_service\",\"id\":\"s\"}", execution) is AiOperationResult.Failed)
        assertEquals("s", store.endpoints().single().id)
    }

    @Test fun stableLiveDirectoryExecutesPrerequisiteAndChildInTheSameRun() = runBlocking {
        val bindings = AiOperationBindings(application, repository, host, session, scope, runtimeRefresh = runtimeRefresh)
        val steps = listOf("during.follow_before" to false, "during.label_image" to true, "during.label_size" to 24)
        val schemas = mutableListOf<JsonElement>()
        var round = 0
        val endpoint = AiEndpoint("s", "s", "https://example.com/v1", "m")
        val http = QingyuKoogHttpClient(endpoint, "secret") { spec ->
            val buffer = Buffer(); spec.body!!.writeTo(buffer)
            val request = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
            schemas += request.getValue("tools").jsonArray.first { it.jsonObject.getValue("function").jsonObject.getValue("name").jsonPrimitive.content == "live_update" }.jsonObject.getValue("function").jsonObject.getValue("parameters")
            val step = steps.getOrNull(round++)
            val message = if (step == null) mapOf("role" to "assistant", "content" to "done")
                else mapOf("role" to "assistant", "content" to null, "tool_calls" to listOf(mapOf(
                    "id" to "live_$round", "type" to "function", "function" to mapOf("name" to "live_update",
                        "arguments" to MiniJson.encode(mapOf("operationId" to step.first, "value" to step.second, "_operationId" to step.first))))))
            MiniJson.encode(mapOf("id" to "reply_$round", "object" to "chat.completion", "created" to 1, "model" to "m",
                "choices" to listOf(mapOf("index" to 0, "message" to message, "finish_reason" to if (step == null) "stop" else "tool_calls"))))
        }
        AiKoogRunner().run(endpoint, http, listOf(AiMessage("user", "Use separate during-class settings, enable label image and set size to 24")), execution, bindings, host)
        assertEquals(24.0, LiveDisplayCodec.readDuringEnd(repository.settingsJson()).miuiIslandLabelFontSize, 0.0)
        assertEquals(steps.size + 1, schemas.size)
        assertEquals(1, schemas.distinct().size)
    }

    @Test fun modelRetriesDoNotCreateAnotherTaskButANewOperationDoes() = runBlocking {
        val approve = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest) = AiOperationResult.Completed("confirmed")
        }
        val provider = AiCourseTools(repository, AiChanges(repository, { it }, { it }), approve)
        val executor = AiCapabilityCatalog(listOf(provider))
        var round = 0
        val endpoint = AiEndpoint("s", "s", "https://example.com/v1", "m")
        val http = QingyuKoogHttpClient(endpoint, "secret") {
            round++
            val operation = listOf("first", "first", "second").getOrNull(round - 1)
            val message = if (operation == null) mapOf("role" to "assistant", "content" to "done")
                else mapOf("role" to "assistant", "content" to null, "tool_calls" to listOf(mapOf(
                    "id" to "call_$round", "type" to "function", "function" to mapOf("name" to "timetable_change",
                        "arguments" to MiniJson.encode(mapOf("action" to "add_task", "name" to "Read chapter", "_operationId" to operation))))))
            MiniJson.encode(mapOf("id" to "reply_$round", "object" to "chat.completion", "created" to 1, "model" to "m",
                "choices" to listOf(mapOf("index" to 0, "message" to message, "finish_reason" to if (operation == null) "stop" else "tool_calls"))))
        }
        AiKoogRunner().run(endpoint, http, listOf(AiMessage("user", "Create two identical tasks")), execution, executor, approve)
        repository.reload()
        val tasks = AiCalendar.profile(repository.snapshot).tasks
        assertEquals(listOf("Read chapter", "Read chapter"), tasks.map { it.title })
        assertEquals(2, tasks.map { it.id }.distinct().size)
    }

    @Test fun explicitProfileChangesContinueTheSameRunWhileManualSwitchesStayStale() = runBlocking {
        for (explicitIdentity in listOf(false, true)) {
        for (action in listOf("switch", "create", "duplicate", "delete", "import_existing", "import_new", "manual", "manual_after_switch")) {
            val owner = AiCalendar.profile(repository.snapshot).copy(id = "owner", name = "Owner", courses = emptyList(), tasks = emptyList())
            repository.replaceAllProfiles(listOf(owner, owner.copy(id = "target", name = "Target"), owner.copy(id = "third", name = "Third")), owner.id)
            var importConfirmations = 0
            var transitionExecutions = 0
            val activations = mutableListOf<String?>()
            val recorded = mutableListOf<AiOperationFact>()
            val approve = object : AiHostActions {
                override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                    if (request.pageId?.startsWith("ai_import_") == true) {
                        importConfirmations += 1
                        val payload = MiniJson.parse(request.payloadJson) as Map<*, *>
                        val imported = requireNotNull(AiImportSessions.find(payload["sessionId"] as String))
                        val review = requireNotNull(imported.file).draft.withStartDate(LocalDate.of(2027, 1, 4))
                        assertTrue(imported.confirmation.confirm(requireNotNull(review.confirmation())) is ImportConfirmation.Result.Applied)
                    }
                    return AiOperationResult.Completed("confirmed")
                }
            }
            val bindings = AiOperationBindings(application, repository, approve, session, scope, runtimeRefresh = runtimeRefresh)
            val courses = AiCourseTools(repository, AiChanges(repository, { it }, { it }), approve)
            val executor = object : AiOperationExecutor by bindings {
                override suspend fun execute(name: String, arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult {
                    if (name == "timetable_change") return courses.execute(name, arguments, context)
                    if (name in setOf("timetable_profile", "timetable_import")) transitionExecutions += 1
                    return bindings.execute(name, arguments, context)
                }
            }
            val profileAction = if (action == "manual_after_switch") "switch" else action
            val transition = when (action) {
                "import_existing", "import_new" -> "timetable_import" to (mapOf("source" to "paste", "text" to
                    """{"schema":"mikcb_ai_import_v1","courses":[{"name":"Physics","dayOfWeek":1,"startSection":1,"endSection":2,"customWeeks":[1]}]}""") +
                    if (action == "import_new") mapOf("newProfileName" to "Imported") else mapOf("targetId" to "target"))
                else -> "timetable_profile" to (mapOf("action" to profileAction, "id" to if (profileAction == "switch") "target" else owner.id, "name" to "Next") -
                    if (!explicitIdentity && action in setOf("duplicate", "delete")) setOf("id") else emptySet())
            }
            val write = "timetable_change" to mapOf("action" to "add_task", "name" to "Followup", "_operationId" to "task")
            val transitionStep = transition.first to (transition.second + if (explicitIdentity) mapOf("_operationId" to "transition") else emptyMap())
            val steps = if (action == "manual") listOf(write) else listOf(transitionStep, transitionStep,
                "timetable_query" to mapOf("action" to "query_tasks"), write)
            val results = mutableListOf<String>()
            var round = 0
            val http = QingyuKoogHttpClient(AiEndpoint("s", "s", "https://example.com/v1", "m"), "secret") { spec ->
                val buffer = Buffer(); spec.body!!.writeTo(buffer)
                val sent = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
                results += sent.getValue("messages").jsonArray.filter { it.jsonObject["role"]?.jsonPrimitive?.content == "tool" }
                    .map { it.jsonObject.getValue("content").jsonPrimitive.content }
                if (round == 0 && action == "manual") repository.setActiveProfile("third")
                if (round == 1 && action == "manual_after_switch") repository.setActiveProfile("third")
                val step = steps.getOrNull(round++)
                val message = if (step == null) mapOf("role" to "assistant", "content" to "done")
                    else mapOf("role" to "assistant", "content" to null, "tool_calls" to listOf(mapOf(
                        "id" to "call_$round", "type" to "function", "function" to mapOf("name" to step.first,
                            "arguments" to MiniJson.encode(step.second)))))
                MiniJson.encode(mapOf("id" to "reply_$round", "object" to "chat.completion", "created" to 1, "model" to "m",
                    "choices" to listOf(mapOf("index" to 0, "message" to message, "finish_reason" to if (step == null) "stop" else "tool_calls"))))
            }
            AiKoogRunner().run(AiEndpoint("s", "s", "https://example.com/v1", "m"), http,
                listOf(AiMessage("user", "Change profile then query and add a task")), execution.copy(profileId = owner.id,
                    onProfileActivated = { activations += it }, recordResult = { recorded += it }), executor, approve)
            repository.reload()
            if (action in setOf("manual", "manual_after_switch")) {
                assertTrue(results.toString(), results.any { it.startsWith("failed ai_stale") })
                assertTrue(repository.snapshot.profiles.all { it.tasks.isEmpty() })
                continue
            }
            assertFalse("$action: $results", results.any { it.startsWith("failed") })
            val created = action in setOf("create", "duplicate", "import_new")
            val expected = if (created) {
                if (explicitIdentity) execution.requestId + ":transition" else repository.snapshot.profiles.single { it.id !in setOf("owner", "target", "third") }.id
            } else "target"
            assertEquals(action, expected, repository.snapshot.activeProfileId)
            assertEquals(action, if (created) 4 else if (action == "delete") 2 else 3, repository.snapshot.profiles.size)
            assertEquals(action, 1, transitionExecutions)
            assertEquals(action, listOf(expected), activations)
            assertEquals(action, if (action == "delete") owner.id else expected, recorded.single().profileId)
            assertEquals(execution.requestId, recorded.single().requestId)
            if (explicitIdentity) assertEquals(execution.requestId + ":transition", recorded.single().operationId)
            assertEquals(action, if (action.startsWith("import_")) 1 else 0, importConfirmations)
            assertEquals(action, listOf("Followup"), repository.snapshot.profiles.single { it.id == expected }.tasks.map { it.title })
            assertTrue(repository.snapshot.profiles.filter { it.id != expected }.all { it.tasks.isEmpty() })
        }
        }
    }

    @Test fun inactiveProfileRenameKeepsItsTargetInPersistedOperationFacts() = runBlocking {
        val active = AiCalendar.profile(repository.snapshot).copy(id = "active", name = "Active")
        repository.replaceAllProfiles(listOf(active, active.copy(id = "renamed", name = "Before")), active.id)
        val viewModel = AiSessionViewModel(application, runtimeRefresh = runtimeRefresh)
        val lifetime = ViewModelStore(); lifetime.put("rename-facts", viewModel)
        viewModel.bind(repository)
        val owner = viewModel.currentConversation()
        val store = AiLocalStore(application)
        val version = store.historyVersion(owner.profileId)
        val activations = mutableListOf<String?>()
        try {
            val context = execution.copy(operationId = "rename-inactive", onProfileActivated = { activations += it },
                recordResult = { viewModel.recordOperation(owner, true, version, it) })
            val result = viewModel.executor.execute("timetable_profile",
                """{"action":"rename","id":"renamed","name":"After"}""", context) as AiOperationResult.Completed
            repository.reload()
            assertEquals("After", repository.snapshot.profiles.single { it.id == "renamed" }.name)
            assertEquals("Active", repository.snapshot.profiles.single { it.id == active.id }.name)
            assertEquals(active.id, repository.snapshot.activeProfileId)
            assertEquals(listOf(active.id), activations)
            val saved = store.conversations(owner.profileId).single { it.id == owner.id }
            val fact = saved.operations.single()
            assertEquals(viewModel.chat.operations.single(), fact)
            assertEquals(result, fact.result)
            assertEquals(context.requestId, fact.requestId)
            assertEquals(context.operationId, fact.operationId)
            assertEquals("The persisted fact must belong to the renamed profile, not the active profile", "renamed", fact.profileId)
            assertEquals(listOf(AiOperationTarget("rename", "After")), fact.targets)
        } finally { lifetime.clear() }
    }

    @Test fun importColorSaveFailureKeepsPartialPersistenceAndReportsFailure() = runBlocking {
        val colors = ImportRandomColorStore(PrefsKeyValueStore(application))
        val store = AiLocalStore(application)
        for (failedField in listOf("groupId", "enabled")) {
            assertTrue(colors.setEnabled(true))
            val before = colors.snapshot()
            val viewModel = AiSessionViewModel(application, runtimeRefresh = runtimeRefresh)
            val lifetime = ViewModelStore(); lifetime.put("color-facts", viewModel)
            viewModel.bind(repository)
            val owner = viewModel.currentConversation()
            val version = store.historyVersion(owner.profileId)
            val commits = AiOperationCommitState()
            val failedKey = if (failedField == "enabled") ImportRandomColorStore.KEY_ENABLED else ImportRandomColorStore.KEY_GROUP
            application.rejectPreferenceCommit = { name, keys ->
                name == PrefsKeyValueStore.PREFS_NAME && FrozenValueCodec.physicalKey(failedKey) in keys
            }
            try {
                val result = withContext(commits) { viewModel.executor.execute("timetable_import_colors", MiniJson.encode(mapOf(
                    "action" to "set", "enabled" to false, "groupId" to ImportRandomColorStore.GROUP_OPTIONS.first { it != before.groupId })),
                    execution.copy(operationId = "colors-$failedField", recordResult = { viewModel.recordOperation(owner, true, version, it) }))
                } as AiOperationResult.Completed
                val receipt = MiniJson.parse(result.text) as Map<*, *>
                assertEquals("save_failed", receipt["status"])
                assertEquals(failedField, receipt["failedField"])
                assertEquals(if (failedField == "groupId") listOf("enabled") else emptyList<String>(), receipt["savedFields"])
                assertEquals(failedField == "enabled", ImportRandomColorStore(PrefsKeyValueStore(application)).isEnabled())
                assertEquals(before.groupId, colors.groupId())
                assertEquals(if (failedField == "groupId") result else null, commits.committed)
                val fact = store.conversations(owner.profileId).single { it.id == owner.id }.operations.single()
                assertEquals(result, fact.result)
                assertEquals("save_failed", fact.outcomes["status"])
                assertEquals("A real import-color save failure must not be summarized as success", AiStrings.error.text, fact.summary)
            } finally { application.rejectPreferenceCommit = { _, _ -> false }; lifetime.clear() }
        }
    }

    @Test fun implicitRetriesWriteOncePerTrustedTarget() = crossTargetTaskRetries(false)

    @Test fun explicitOperationIdCannotBeReusedForAnotherTarget() = crossTargetTaskRetries(true)

    private fun crossTargetTaskRetries(explicit: Boolean) = runBlocking {
        val original = AiCalendar.profile(repository.snapshot).copy(id = "owner", tasks = emptyList())
        repository.replaceAllProfiles(listOf(original, original.copy(id = "target")), original.id)
        val approve = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest) = AiOperationResult.Completed("confirmed")
        }
        val bindings = AiOperationBindings(application, repository, approve, session, scope, runtimeRefresh = runtimeRefresh)
        val courses = AiCourseTools(repository, AiChanges(repository, { it }, { it }), approve)
        val executor = object : AiOperationExecutor by bindings {
            override suspend fun execute(name: String, arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult {
                if (name == "timetable_change") return courses.execute(name, arguments, context)
                return bindings.execute(name, arguments, context)
            }
        }
        val write = "timetable_change" to (mapOf("action" to "add_task", "name" to "Review") +
            if (explicit) mapOf("_operationId" to "task") else emptyMap())
        val switch = "timetable_profile" to mapOf("action" to "switch", "id" to "target")
        val results = runToolSequence(listOf(write, write, switch, switch, write, write), executor, approve)
        repository.reload()
        assertEquals(listOf("Review"), repository.snapshot.profiles.single { it.id == "owner" }.tasks.map { it.title })
        assertEquals(if (explicit) emptyList<String>() else listOf("Review"),
            repository.snapshot.profiles.single { it.id == "target" }.tasks.map { it.title })
        if (explicit) assertTrue(results[4], results[4].startsWith("failed ai_operation_reused"))
        if (!explicit) assertFalse(results.toString(), results.any { it.startsWith("failed") })
    }

    @Test fun cachedMutationRejectsManualSwitch() = cachedMutationAuthorization("manual")
    @Test fun cachedMutationRejectsManualSwitchAfterTrustedSwitch() = cachedMutationAuthorization("after_switch")
    @Test fun cachedMutationRejectsRevokedWritePermission() = cachedMutationAuthorization("write")
    @Test fun cachedMutationRejectsRevokedSettingsPermission() = cachedMutationAuthorization("settings")

    private fun cachedMutationAuthorization(change: String) = runBlocking {
        val original = AiCalendar.profile(repository.snapshot).copy(id = "owner")
        repository.replaceAllProfiles(listOf(original, original.copy(id = "target"), original.copy(id = "third")), original.id)
        val store = AiLocalStore(application)
        val bindings = AiOperationBindings(application, repository, host, session, scope, runtimeRefresh = runtimeRefresh)
        val write = "diagnostics_set_recording" to mapOf("enabled" to true, "_operationId" to "recording")
        val steps = if (change == "after_switch") listOf("timetable_profile" to mapOf("action" to "switch", "id" to "target"), write, write)
            else listOf(write, write)
        val results = runToolSequence(steps, bindings, host) { round, _ ->
            if (round == steps.lastIndex) {
                if (change in setOf("manual", "after_switch")) repository.setActiveProfile("third")
                if (change in setOf("write", "settings")) store.savePermission(change, false)
            }
        }
        val expected = if (change in setOf("manual", "after_switch")) "ai_stale" else "ai_permission_denied"
        assertFalse(results[results.lastIndex - 1], results[results.lastIndex - 1].startsWith("failed"))
        assertTrue(results.last(), results.last().startsWith("failed $expected"))
        repository.reload()
        val preferences = com.mutx163.qingyu.pages.diagnostics.AiDiagnosticsPreferences(repository, PrefsKeyValueStore(application))
        val committedProfile = if (change == "after_switch") "target" else "owner"
        repository.setActiveProfile(committedProfile)
        assertTrue(preferences.recordingEnabled(committedProfile))
        repository.setActiveProfile("third")
        assertFalse(preferences.recordingEnabled("third"))
    }

    @Test fun mixedAppToolsSeparateCurrentTargetsFromGlobalRetries() = runBlocking {
        val course = com.mutx163.qingyu.core.Course("c", "Subject", teacher = "", location = "", dayOfWeek = 1,
            startSection = 1, endSection = 1, startTime = "08:00", endTime = "08:45", startWeek = 1, endWeek = 1)
        val original = AiCalendar.profile(repository.snapshot).copy(id = "owner", courses = listOf(course))
        repository.replaceAllProfiles(listOf(original, original.copy(id = "target")), original.id)
        val clock = repository.createTimeScheme("Clock", listOf(SectionTime("10:00", "10:45")))
        val approve = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest) = AiOperationResult.Completed("confirmed")
        }
        val bindings = AiOperationBindings(application, repository, approve, session, scope, runtimeRefresh = runtimeRefresh)
        val clear = "timetable_profile" to mapOf("action" to "clear_courses")
        val apply = "timetable_time_scheme" to mapOf("action" to "apply", "id" to clock.id)
        val create = "timetable_time_scheme" to mapOf("action" to "create", "name" to "One global template")
        val profileSetting = "settings_update" to mapOf("operationId" to "timetablePage.weekGridSchedules", "value" to false)
        val globalSetting = "settings_update" to mapOf("operationId" to "general.haptics", "value" to false)
        val recorded = mutableListOf<String>()
        val results = runToolSequence(listOf(clear, apply, create, profileSetting, globalSetting,
            "timetable_profile" to mapOf("action" to "switch", "id" to "target"), clear, apply, create, profileSetting, globalSetting),
            bindings, approve, execution.copy(recordResult = { recorded += it.toolName }))
        assertFalse(results.toString(), results.any { it.startsWith("failed") })
        for (index in listOf(3, 4, 9, 10)) {
            assertEquals(results[index], true, (MiniJson.parse(results[index]) as Map<*, *>)["runtimeRefreshed"])
        }
        repository.reload()
        assertEquals(1, repository.snapshot.timeSchemes.count { it.name == "One global template" })
        assertEquals(3, recorded.count { it == "settings_update" })
        for (profileId in listOf("owner", "target")) {
            repository.setActiveProfile(profileId)
            assertTrue(AiCalendar.profile(repository.snapshot).courses.isEmpty())
            assertEquals(clock.id, repository.snapshot.activeTimeSchemeId)
            assertEquals(false, repository.readRawSettings()["weekGridShowSchedules"])
            assertEquals(false, repository.readRawSettings()["enableHaptics"])
        }
    }

    @Test fun refreshFailureRetainsSavedFactsAndCachesTheOriginalOperation() = runBlocking {
        for (action in listOf("settings", "color", "begin", "save", "cancel")) {
            val commits = AiOperationCommitState()
            val recorded = mutableListOf<AiOperationFact>()
            var failRefresh = false
            var refreshAttempts = 0
            val bindings = AiOperationBindings(application, repository, host, session, scope, runtimeRefresh = { _, _ ->
                if (failRefresh) {
                    assertNotNull("$action must commit before refresh", commits.committed)
                    refreshAttempts += 1
                    throw IllegalStateException("refresh unavailable")
                }
            })
            val baseline = TimetableSettingsModel.fromJson(repository.settingsJson())
            val color = if (baseline.timetablePageBackgroundColor == "#123456") "#654321" else "#123456"
            if (action in setOf("save", "cancel")) {
                val begun = bindings.execute("appearance_preview_edit", "{\"action\":\"begin\"}", execution)
                assertTrue(begun.toString(), begun is AiOperationResult.Completed)
                val colored = bindings.execute("appearance_background_color", MiniJson.encode(mapOf("color" to color)), execution)
                assertTrue(colored.toString(), colored is AiOperationResult.Completed)
                SettingsOperations(repository).update(execution.profileId) { it.copy(homePageWallpaperAlignX = 0.3) }
            }
            val step = when (action) {
                "settings" -> "settings_update" to mapOf("operationId" to "timetablePage.weekGridSchedules", "value" to false)
                "color" -> "appearance_background_color" to mapOf("color" to color)
                else -> "appearance_preview_edit" to mapOf("action" to action)
            }
            var executions = 0
            val executor = object : AiOperationExecutor by bindings {
                override suspend fun execute(name: String, arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult {
                    executions += 1
                    return bindings.execute(name, arguments, context)
                }
            }
            failRefresh = true
            val operation = step.first to (step.second + mapOf("_operationId" to "refresh-$action"))
            val results = withContext(commits) { runToolSequence(listOf(operation, operation), executor, host,
                execution.copy(recordResult = { recorded += it })) }
            assertEquals(action, 1, executions)
            assertEquals(action, 1, refreshAttempts)
            assertEquals(action, listOf(recorded.single().result.text, recorded.single().result.text), results)
            assertEquals(recorded.single().result, commits.committed)
            assertEquals(execution.requestId + ":refresh-$action", recorded.single().operationId)
            assertEquals(execution.profileId, recorded.single().profileId)
            assertEquals("partially_completed", recorded.single().outcomes["status"])
            val history = AiConversation(profileId = requireNotNull(execution.profileId), title = action, date = execution.date, operations = recorded)
            AiLocalStore(application).saveConversation(history)
            assertEquals(recorded, AiLocalStore(application).conversations(history.profileId).single { it.id == history.id }.operations)
            val facts = MiniJson.parse(recorded.single().result.text) as Map<*, *>
            assertEquals("partially_completed", facts["status"])
            assertEquals(false, facts["runtimeRefreshed"])
            assertEquals("refresh unavailable", facts["runtimeRefreshError"])
            if (action in setOf("settings", "color")) assertEquals(true, facts["settingsSaved"])
            if (action in setOf("begin", "save", "cancel")) assertEquals(action, facts["previewAction"])
            repository.reload()
            val saved = TimetableSettingsModel.fromJson(repository.settingsJson())
            if (action == "settings") assertFalse(saved.weekGridShowSchedules)
            if (action in setOf("color", "save")) assertEquals(color, saved.timetablePageBackgroundColor)
            if (action == "cancel") assertEquals(baseline.timetablePageBackgroundColor, saved.timetablePageBackgroundColor)
            if (action in setOf("save", "cancel")) assertEquals(0.3, saved.homePageWallpaperAlignX, 0.0)
            assertEquals(action == "begin", aiSettingsPreviewBaseline(repository) != null)
            if (action == "begin") cancelAiSettingsPreview(repository).getOrThrow()
        }
    }

    @Test fun koogQueriesOriginalCourse() = runBlocking {
        val course = Course("math", "高数", teacher = "", location = "A101", dayOfWeek = 1,
            startSection = 1, endSection = 1, startTime = "08:00", endTime = "08:45")
        val owner = AiCalendar.profile(repository.snapshot).copy(id = "owner", courses = listOf(course))
        repository.replaceAllProfiles(listOf(owner), owner.id)
        val bindings = AiOperationBindings(application, repository, host, session, scope, runtimeRefresh = runtimeRefresh)
        val receipt = runToolSequence(listOf("timetable_query" to mapOf("action" to "query_courses", "name" to "高数")),
            bindings, host, prompt = "高数在哪上课？").single()
        val row = Json.parseToJsonElement(receipt).jsonObject.getValue("result").jsonArray.single().jsonObject
        repository.reload()
        val stored = repository.snapshot.courses.single()
        assertEquals(stored.id, row.getValue("id").jsonPrimitive.content)
        assertEquals(stored.location, row.getValue("location").jsonPrimitive.content)
        println("AI_KOOG_READ query course=${stored.name} location=${stored.location}")
    }

    @Test fun koogEditsImportedCourseByReturnedIdAfterSwitchingProfiles() = runBlocking {
        val owner = AiCalendar.profile(repository.snapshot).copy(id = "owner", name = "原课表", courses = emptyList())
        repository.replaceAllProfiles(listOf(owner, owner.copy(id = "target", name = "春季")), owner.id)
        val approve = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                assertEquals("target", request.profileId)
                if (request.pageId == "ai_import_paste") {
                    val imported = requireNotNull(AiImportSessions.find(request.id))
                    val review = requireNotNull(imported.file).draft.withStartDate(LocalDate.of(2027, 1, 4))
                    assertTrue(imported.confirmation.confirm(requireNotNull(review.confirmation())) is ImportConfirmation.Result.Applied)
                }
                return AiOperationResult.Completed("confirmed")
            }
        }
        val bindings = AiOperationBindings(application, repository, approve, session, scope, runtimeRefresh = runtimeRefresh)
        val courses = AiCourseTools(repository, AiChanges(repository, { it }, { it }), approve)
        val executor = object : AiOperationExecutor by bindings {
            override suspend fun execute(name: String, arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult {
                if (name == "timetable_change") return courses.execute(name, arguments, context)
                return bindings.execute(name, arguments, context)
            }
        }
        val source = """{"schema":"mikcb_ai_import_v1","courses":[{"name":"物理","dayOfWeek":1,"startSection":1,"endSection":2,"customWeeks":[1]}]}"""
        val switch = mutableMapOf("action" to "switch", "_operationId" to "switch")
        val edit = mutableMapOf("action" to "update_course", "location" to "B203", "_operationId" to "edit")
        val query = "timetable_query" to mapOf("action" to "query_courses", "name" to "物理")
        val steps = listOf(
            "timetable_profile" to mapOf("action" to "list"),
            "timetable_profile" to switch,
            "timetable_import" to mapOf("source" to "paste", "text" to source, "_operationId" to "import"),
            query,
            "timetable_change" to edit,
            query,
        )
        val results = runToolSequence(steps, executor, approve, prompt = "切到春季，导入并把物理教室改到 B203。$source") { round, receipts ->
            when (round) {
                1 -> {
                    val profiles = Json.parseToJsonElement(receipts.last()).jsonObject.getValue("profiles").jsonArray
                    val target = profiles.single { it.jsonObject["name"] == JsonPrimitive("春季") }
                    switch["id"] = target.jsonObject.getValue("id").jsonPrimitive.content
                }
                4 -> {
                    val rows = Json.parseToJsonElement(receipts.last()).jsonObject.getValue("result").jsonArray
                    edit["id"] = rows.single().jsonObject.getValue("id").jsonPrimitive.content
                }
            }
        }
        val row = Json.parseToJsonElement(results.last()).jsonObject.getValue("result").jsonArray.single().jsonObject
        assertEquals(JsonPrimitive("B203"), row["location"])
        repository.reload()
        assertEquals("target", repository.snapshot.activeProfileId)
        assertTrue(repository.snapshot.profiles.single { it.id == owner.id }.courses.isEmpty())
        val stored = repository.snapshot.courses.single()
        assertEquals(edit.getValue("id"), stored.id)
        assertEquals("B203", stored.location)
        println("AI_KOOG_READ import profile=${repository.snapshot.activeProfileId} course=${stored.name} location=${stored.location}")
    }

    @Test fun koogSavesProfileBackgroundAndGlobalMenuOrder() = runBlocking {
        val settings = SettingsOperations(repository)
        val menu = listOf("overview", "exams", "settings")
        settings.update(execution.profileId) { it.copy(homeGridMenuActions = menu) }
        val bindings = AiOperationBindings(application, repository, host, session, scope, runtimeRefresh = runtimeRefresh)
        val read = "settings_read_app" to emptyMap<String, String>()
        val results = runToolSequence(listOf(
            read,
            "appearance_background_color" to mapOf("color" to "#123456", "_operationId" to "color"),
            "settings_arrange_navigation" to mapOf("area" to "menu", "action" to "before", "id" to "exams",
                "relativeTo" to "overview", "_operationId" to "order"),
            read,
        ), bindings, host, prompt = "把课表背景设为 #123456，菜单里把考试移到概览前面。")
        fun readMenu(receipt: String) = Json.parseToJsonElement(receipt).jsonObject.getValue("menu").jsonArray.map { it.jsonPrimitive.content }
        assertEquals(menu, readMenu(results.first()))
        repository.reload()
        val saved = settings.read()
        assertEquals("#123456", saved.timetablePageBackgroundColor)
        assertEquals(listOf("exams", "overview", "settings"), saved.homeGridMenuActions)
        assertEquals(saved.homeGridMenuActions, readMenu(results.last()))
        println("AI_KOOG_READ settings color=${saved.timetablePageBackgroundColor} menu=${saved.homeGridMenuActions}")
    }

    private suspend fun runToolSequence(steps: List<Pair<String, Map<String, *>>>, executor: AiOperationExecutor,
        actions: AiHostActions, context: AiExecutionContext = execution, prompt: String? = null,
        beforeReply: (Int, List<String>) -> Unit = { _, _ -> }): List<String> {
        var round = 0
        var results = emptyList<String>()
        val directory = prompt?.let { executor.definitions(context).map { it.name }.toSet() }
        val endpoint = AiEndpoint("s", "s", "https://example.com/v1", "m")
        val http = QingyuKoogHttpClient(endpoint, "secret") { spec ->
            val buffer = Buffer(); spec.body!!.writeTo(buffer)
            val bytes = buffer.size
            val request = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
            results = request.getValue("messages").jsonArray
                .filter { it.jsonObject["role"]?.jsonPrimitive?.content == "tool" }
                .map { it.jsonObject.getValue("content").jsonPrimitive.content }
            beforeReply(round, results)
            val step = steps.getOrNull(round++)
            if (directory != null) {
                val tools = request.getValue("tools").jsonArray.map { it.jsonObject.getValue("function").jsonObject }
                    .associateBy { it.getValue("name").jsonPrimitive.content }
                assertEquals(directory, tools.keys)
                assertEquals(round - 1, results.size)
                results.lastOrNull()?.let { assertFalse(it, it.startsWith("failed")) }
                if (step != null) {
                    val properties = tools.getValue(step.first).getValue("parameters").jsonObject.getValue("properties").jsonObject
                    for ((key, value) in step.second) {
                        val choices = properties.getValue(key).jsonObject["enum"]?.jsonArray ?: continue
                        assertTrue("$key=$value", JsonPrimitive(value as String) in choices)
                    }
                }
                val action = step?.second?.get("action") ?: step?.second?.get("source")
                val scenario = steps.first().first
                println("AI_KOOG_HTTP scenario=$scenario round=$round bytes=$bytes tools=${tools.size} " +
                    "selected=${step?.first ?: "stop"} action=$action receipts=${results.size}")
            }
            val message = if (step == null) mapOf("role" to "assistant", "content" to "done")
                else mapOf("role" to "assistant", "content" to null, "tool_calls" to listOf(mapOf("id" to "call_$round",
                    "type" to "function", "function" to mapOf("name" to step.first, "arguments" to MiniJson.encode(step.second)))))
            MiniJson.encode(mapOf("id" to "reply_$round", "object" to "chat.completion", "created" to 1, "model" to "m",
                "choices" to listOf(mapOf("index" to 0, "message" to message, "finish_reason" to if (step == null) "stop" else "tool_calls"))))
        }
        AiKoogRunner().run(endpoint, http, listOf(AiMessage("user", prompt ?: "Perform the requested operations")), context, executor, actions)
        return results
    }

    @Test fun serviceDestinationChangeRequiresOriginalUserRequestAndKeepsStoredAddress() = runBlocking {
        val store = AiLocalStore(application)
        val endpoint = AiEndpoint("s", "service", "https://old.example/v1", "m")
        application.getSharedPreferences("qingyu_ai_private", 0).edit().putString("endpoints", MiniJson.encode(listOf(endpoint.toJson()))).commit()
        var requested: AiUserActionRequest? = null
        val editor = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest): AiOperationResult { requested = request; return AiOperationResult.Cancelled("cancelled") }
        }
        val bindings = AiOperationBindings(application, repository, editor, session, scope, runtimeRefresh = runtimeRefresh)
        val result = bindings.execute("ai_manage", "{\"action\":\"configure_service\",\"id\":\"s\",\"baseUrl\":\"https://new.example/v1\"}", execution)
        assertTrue(result is AiOperationResult.Cancelled)
        assertEquals(AiUserActionKind.EDIT_SERVICE, requested?.kind)
        assertEquals("s", (MiniJson.parse(requested!!.payloadJson) as Map<*, *>)["id"])
        assertEquals(endpoint.baseUrl, store.endpoints().single().baseUrl)
        val transcription = AiTranscriptionEndpoint("https://voice.example/transcribe", "voice", "s")
        store.saveTranscription(transcription, "")
        store.delete("s")
        assertEquals("s", store.transcription()?.credentialServiceId)
        assertEquals("", store.transcriptionKey(transcription))
    }

    @Test fun realViewModelSeparatesTemporaryConversationAndInvalidatesOldWaiter() = runBlocking {
        val viewModel = AiSessionViewModel(application, runtimeRefresh = runtimeRefresh)
        val owner = ViewModelStore(); owner.put("assistant", viewModel)
        viewModel.bind(repository)
        viewModel.messages = listOf(AiMessage("user", "normal"))
        viewModel.lastOperation = "old"
        viewModel.newChat(temporary = true)
        assertTrue(viewModel.messages.isEmpty()); assertNull(viewModel.lastOperation)
        viewModel.messages = listOf(AiMessage("user", "private"))
        viewModel.input = "private draft"
        viewModel.newChat(temporary = false)
        assertTrue(viewModel.messages.isEmpty()); assertEquals("", viewModel.input)
        val wait = async { viewModel.perform(AiUserActionRequest("old", AiUserActionKind.CONFIRM, null, "confirm", "{}", execution.profileId)) }
        withTimeout(2000) { while (viewModel.pending == null) yield() }
        val token = viewModel.actionToken
        viewModel.stop()
        assertFalse(viewModel.complete("old", AiOperationResult.Completed("late"), token))
        assertTrue(runCatching { wait.await() }.exceptionOrNull() is CancellationException)
        val stale = viewModel.executor as AiExternalOperationGateway
        owner.clear()
        assertNull(AiGlobalOperations.gateway)
        assertEquals(AiOperationStatus.FAILED, stale.submit("app_list_pages", "{}", execution).status)
        val store = AiLocalStore(application)
        assertFalse(store.conversations(execution.profileId!!).any { it.messages.any { message -> message.text == "private" } })
        val staleVersion = store.historyVersion(execution.profileId!!)
        val staleDraft = AiConversation(profileId = execution.profileId!!, title = "old", date = execution.date, messages = listOf(AiMessage("user", "cleared")))
        store.clearHistory(execution.profileId!!)
        store.saveConversation(staleDraft, staleVersion)
        assertTrue(store.conversations(execution.profileId!!).isEmpty())
    }

    @Test fun realViewModelPersistsResumeTextOnlyForNormalConversation() = runBlocking {
        val store = AiLocalStore(application)
        val viewModel = AiSessionViewModel(application, runtimeRefresh = runtimeRefresh)
        val owner = ViewModelStore(); owner.put("assistant", viewModel)
        viewModel.bind(repository)
        try {
            for (temporary in listOf(false, true)) {
                viewModel.newChat(temporary = temporary)
                val text = if (temporary) "private medical request" else "normal request"
                viewModel.messages = listOf(AiMessage("user", text))
                val wait = async { viewModel.perform(AiUserActionRequest("resume", AiUserActionKind.PICK_FILE, "import",
                    AiStrings.chooseImage.text, "{\"type\":\"pdf\"}", execution.profileId)) }
                withTimeout(2000) { while (store.pendingAction() == null) yield() }
                val description = requireNotNull(store.pendingAction())
                val restored = AiSessionViewModel(application, runtimeRefresh = runtimeRefresh)
                val restoredOwner = ViewModelStore(); restoredOwner.put("restored", restored)
                restored.bind(repository)
                try {
                    if (temporary) {
                        assertFalse(description.contains(text))
                        restored.resumeInterrupted()
                        assertFalse(restored.input.contains(text))
                    }
                    if (!temporary) {
                        assertTrue(description.contains(text))
                        restored.resumeInterrupted()
                        assertEquals(text, restored.input)
                    }
                } finally { restoredOwner.clear(); viewModel.stop(); wait.cancelAndJoin() }
            }
        } finally { owner.clear() }
    }

    @Test fun realViewModelInvalidatesAttachmentReadBeforeSubmittingOrChangingNewDraft() = runBlocking {
        val endpoint = AiEndpoint("s", "s", "https://example.com/v1", "m")
        for (invalidate in listOf("stop", "new_chat", "select_chat", "profile")) {
            val requests = java.util.concurrent.atomic.AtomicInteger()
            val viewModel = AiSessionViewModel(application, runtimeRefresh = runtimeRefresh) { service, key ->
                QingyuKoogHttpClient(service, key) { spec ->
                    requests.incrementAndGet()
                    val body = Buffer(); spec.body!!.writeTo(body)
                    assertFalse(body.readUtf8().contains("old private request"))
                    """{"id":"r","object":"chat.completion","created":1,"model":"m","choices":[{"index":0,"message":{"role":"assistant","content":"done"},"finish_reason":"stop"}]}"""
                }
            }
            val owner = ViewModelStore(); owner.put("assistant", viewModel)
            viewModel.bind(repository)
            val reading = CompletableDeferred<Unit>()
            val releaseOld = CompletableDeferred<Unit>()
            val releaseNew = CompletableDeferred<Unit>()
            try {
                viewModel.input = "old private request"
                val old = requireNotNull(viewModel.submit(endpoint, AiMessage("user", viewModel.input), null) {
                    withContext(NonCancellable) { reading.complete(Unit); releaseOld.await(); listOf("old preview") }
                })
                withTimeout(2000) { reading.await() }
                assertTrue(viewModel.busy)
                when (invalidate) {
                    "stop" -> viewModel.stop()
                    "new_chat" -> viewModel.newChat()
                    "select_chat" -> viewModel.switchChat(AiConversation(profileId = viewModel.chat.profileId, title = "selected", date = execution.date))
                    "profile" -> {
                        val target = AiCalendar.profile(repository.snapshot).copy(id = "next", name = "next")
                        repository.replaceAllProfiles(repository.snapshot.profiles + target, target.id)
                        withTimeout(2000) { while (viewModel.chat.profileId != target.id) yield() }
                    }
                }
                assertFalse(viewModel.busy)
                if (invalidate == "stop") assertEquals("old private request", viewModel.input)
                viewModel.input = "new request"
                viewModel.sourcePreviews = listOf("new draft preview")
                val next = requireNotNull(viewModel.submit(endpoint, AiMessage("user", viewModel.input), null) { releaseNew.await(); emptyList() })
                releaseOld.complete(Unit)
                withTimeout(2000) { old.join() }
                assertEquals(0, requests.get())
                assertTrue(viewModel.busy)
                assertEquals("new request", viewModel.input)
                assertEquals(listOf("new draft preview"), viewModel.sourcePreviews)
                releaseNew.complete(Unit)
                withTimeout(5000) { next.join() }
                assertEquals(1, requests.get())
                assertEquals(listOf("new request", "done"), viewModel.messages.map { it.text })
                assertNull(viewModel.error)
            } finally { releaseOld.complete(Unit); releaseNew.complete(Unit); owner.clear() }
        }
    }

    @Test fun sameGenerationAttachmentCompletionPreservesEditedDraft() = draftDuringSubmission("success", "next draft")
    @Test fun sameGenerationAttachmentFailurePreservesEditedDraft() = draftDuringSubmission("read", "next draft")
    @Test fun sameGenerationNetworkFailurePreservesEditedDraft() = draftDuringSubmission("network", "next draft")
    @Test fun sameGenerationFailurePreservesIntentionallyClearedDraft() = draftDuringSubmission("read", "")
    @Test fun failedSubmissionRestoresUneditedDraft() = draftDuringSubmission("read", null)
    @Test fun stoppedAttachmentReadRestoresUneditedDraft() = draftDuringSubmission("stop", null)
    @Test fun stoppedAttachmentReadPreservesEditedDraft() = draftDuringSubmission("stop", "next draft")
    @Test fun stoppedAttachmentReadPreservesIntentionallyClearedDraft() = draftDuringSubmission("stop", "")

    private fun draftDuringSubmission(outcome: String, edited: String?) = runBlocking {
        val reading = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val viewModel = AiSessionViewModel(application, runtimeRefresh = runtimeRefresh) { endpoint, key ->
            if (outcome == "network") error("network failed")
            QingyuKoogHttpClient(endpoint, key) {
                """{"id":"r","object":"chat.completion","created":1,"model":"m","choices":[{"index":0,"message":{"role":"assistant","content":"done"},"finish_reason":"stop"}]}"""
            }
        }
        val lifetime = ViewModelStore(); lifetime.put("draft", viewModel)
        viewModel.bind(repository)
        try {
            viewModel.input = "submitted draft"
            val job = requireNotNull(viewModel.submit(AiEndpoint("s", "s", "https://example.com/v1", "m"),
                AiMessage("user", viewModel.input), null) {
                reading.complete(Unit); release.await()
                if (outcome == "read") error("attachment failed")
                emptyList()
            })
            withTimeout(2000) { reading.await() }
            if (edited != null) viewModel.input = edited
            if (outcome == "stop") viewModel.stop()
            release.complete(Unit)
            withTimeout(5000) { job.join() }
            assertEquals(edited ?: "submitted draft", viewModel.input)
            if (outcome == "success") assertEquals("submitted draft", viewModel.messages.first().text)
            if (outcome in setOf("read", "network")) assertNotNull(viewModel.error)
            if (outcome == "stop") { assertNull(viewModel.error); assertTrue(viewModel.messages.isEmpty()) }
        } finally { release.complete(Unit); lifetime.clear() }
    }

    @Test fun phonePendingSourcesKeepSubmittedSnapshotAndDoNotWriteComposer() = runBlocking {
        val viewModel = AiSessionViewModel(application, runtimeRefresh = runtimeRefresh) { endpoint, key ->
            QingyuKoogHttpClient(endpoint, key) {
                """{"id":"r","object":"chat.completion","created":1,"model":"m","choices":[{"index":0,"message":{"role":"assistant","content":null,"tool_calls":[{"id":"image","type":"function","function":{"name":"timetable_import","arguments":"{\"source\":\"image\"}"}}]},"finish_reason":"tool_calls"}]}"""
            }
        }
        val lifetime = ViewModelStore(); lifetime.put("source-snapshot", viewModel)
        viewModel.bind(repository)
        val release = CompletableDeferred<Unit>()
        val reading = CompletableDeferred<Unit>()
        viewModel.pdfPage = "5"
        val job = requireNotNull(viewModel.submit(AiEndpoint("s", "s", "https://example.com/v1", "m"), AiMessage("user", "recognize"), null) {
            reading.complete(Unit); release.await(); listOf("https://example.com/submitted.png")
        })
        try {
            withTimeout(2000) { reading.await() }
            viewModel.pdfPage = "9"
            release.complete(Unit)
            withTimeout(5000) { while (viewModel.pending == null) yield() }
            val request = requireNotNull(viewModel.pending)
            val token = viewModel.actionToken
            assertEquals(AiActionSources(pdfPage = "5", previews = listOf("https://example.com/submitted.png")), viewModel.pendingSources)
            viewModel.updatePendingSources(request.id, token, AiActionSources(pdfPage = "2", previews = listOf("recognized preview")))
            assertEquals("9", viewModel.pdfPage)
            assertEquals(listOf("https://example.com/submitted.png"), viewModel.sourcePreviews)
            viewModel.stop()
            viewModel.updatePendingSources(request.id, token, AiActionSources(previews = listOf("late")))
            assertEquals(AiActionSources(), viewModel.pendingSources)
        } finally { release.complete(Unit); viewModel.stop(); withTimeout(2000) { job.join() }; lifetime.clear() }
    }

    @Test fun externalWaitingDescriptionDoesNotReusePhoneConversation() = runBlocking {
        val store = AiLocalStore(application)
        val viewModel = AiSessionViewModel(application, runtimeRefresh = runtimeRefresh)
        val lifetime = ViewModelStore(); lifetime.put("external", viewModel)
        viewModel.bind(repository)
        viewModel.messages = listOf(AiMessage("user", "phone-only private request"))
        viewModel.sourcePreviews = listOf("phone-only preview")
        viewModel.pdfPage = "7"
        val gateway = viewModel.executor as AiExternalOperationGateway
        val context = execution.copy(requestId = "external-image", operationId = "external-image")
        gateway.submit("timetable_import", "{\"source\":\"image\"}", context)
        try {
            withTimeout(2000) { while (store.pendingAction() == null) yield() }
            val description = requireNotNull(store.pendingAction())
            assertFalse(description, description.contains("phone-only private request"))
            assertEquals(AiActionSources(), viewModel.pendingSources)
            val request = requireNotNull(viewModel.pending)
            val token = viewModel.actionToken
            val externalSources = AiActionSources(pdfPage = "2", previews = listOf("external preview"))
            viewModel.updatePendingSources(request.id, token, externalSources)
            assertEquals(externalSources, viewModel.pendingSources)
            assertEquals("7", viewModel.pdfPage)
            assertEquals(listOf("phone-only preview"), viewModel.sourcePreviews)
            viewModel.newChat()
            assertEquals(externalSources, viewModel.pendingSources)
            val restored = AiSessionViewModel(application, runtimeRefresh = runtimeRefresh)
            val restoredLifetime = ViewModelStore(); restoredLifetime.put("restored", restored)
            restored.bind(repository)
            try {
                restored.resumeInterrupted()
                assertFalse(restored.input.contains("phone-only private request"))
            } finally { restoredLifetime.clear() }
        } finally {
            gateway.cancel(context.requestId)
            withTimeout(2000) { while (gateway.status(context.requestId)?.status in setOf(AiOperationStatus.RUNNING, AiOperationStatus.WAITING)) yield() }
            assertNull(AiImportSessions.find(context.operationId + ":import"))
            lifetime.clear()
        }
    }

    @Test fun phoneChatActionsKeepExternalWaitAndRejectLateExternalToken() = runBlocking {
        for (action in listOf("new_chat", "select_chat", "stop_running", "clear")) {
            val reading = CompletableDeferred<Unit>()
            val viewModel = AiSessionViewModel(application, runtimeRefresh = runtimeRefresh)
            val lifetime = ViewModelStore(); lifetime.put("external-wait", viewModel)
            viewModel.bind(repository)
            val gateway = viewModel.executor as AiExternalOperationGateway
            val context = execution.copy(requestId = "external-$action", operationId = "external-$action")
            try {
                if (action == "stop_running") {
                    viewModel.submit(AiEndpoint("s", "s", "https://example.com/v1", "m"), AiMessage("user", "phone"), null) {
                        reading.complete(Unit); awaitCancellation()
                    }
                    withTimeout(2000) { reading.await() }
                }
                gateway.submit("timetable_import", "{\"source\":\"image\"}", context)
                withTimeout(2000) { while (viewModel.pending == null) yield() }
                val request = requireNotNull(viewModel.pending)
                val token = viewModel.actionToken
                val second = viewModel.perform(AiUserActionRequest("second", AiUserActionKind.CONFIRM, null, "confirm", "{}", context.profileId))
                assertEquals("ai_interaction_busy", (second as AiOperationResult.Failed).code)
                when (action) {
                    "new_chat" -> viewModel.newChat()
                    "select_chat" -> viewModel.switchChat(AiConversation(profileId = viewModel.chat.profileId, title = "selected", date = execution.date))
                    "stop_running" -> viewModel.stop()
                    "clear" -> viewModel.clearConversation()
                }
                assertEquals(action, request.id, viewModel.pending?.id)
                assertEquals(action, token, viewModel.actionToken)
                assertTrue(viewModel.isCurrent(request.id, token))
                assertTrue(viewModel.complete(request.id, AiOperationResult.Cancelled("user closed"), token))
                withTimeout(2000) { while (gateway.status(context.requestId)?.status in setOf(AiOperationStatus.RUNNING, AiOperationStatus.WAITING)) yield() }
                assertEquals(AiOperationStatus.CANCELLED, gateway.status(context.requestId)?.status)
                assertNull(AiImportSessions.find(context.operationId + ":import"))
                gateway.submit("timetable_import", "{\"source\":\"image\"}", context.copy(requestId = context.requestId + "-cancel", operationId = context.operationId + "-cancel"))
                withTimeout(2000) { while (viewModel.pending == null) yield() }
                val cancelled = requireNotNull(viewModel.pending)
                val cancelledToken = viewModel.actionToken
                gateway.cancel(context.requestId + "-cancel")
                withTimeout(2000) { while (gateway.status(context.requestId + "-cancel")?.status in setOf(AiOperationStatus.RUNNING, AiOperationStatus.WAITING)) yield() }
                assertEquals(AiOperationStatus.CANCELLED, gateway.status(context.requestId + "-cancel")?.status)
                assertNull(AiImportSessions.find(context.operationId + "-cancel:import"))
                assertNull(viewModel.pending)
                assertFalse(viewModel.complete(cancelled.id, AiOperationResult.Completed("late"), cancelledToken))
            } finally {
                gateway.cancel(context.requestId)
                gateway.cancel(context.requestId + "-cancel")
                withTimeout(2000) { while (gateway.status(context.requestId)?.status in setOf(AiOperationStatus.RUNNING, AiOperationStatus.WAITING) ||
                    gateway.status(context.requestId + "-cancel")?.status in setOf(AiOperationStatus.RUNNING, AiOperationStatus.WAITING)) yield() }
                lifetime.clear()
            }
        }
    }

    @Test fun phoneStopPreservesExternalPreviewButRollsBackPhoneOwnedFields() = runBlocking {
        for (finish in listOf("lan_cancel", "lan_save", "phone")) {
            val external = finish != "phone"
            val viewModel = AiSessionViewModel(application, runtimeRefresh = runtimeRefresh)
            val lifetime = ViewModelStore(); lifetime.put("preview", viewModel)
            viewModel.bind(repository)
            val gateway = viewModel.executor as AiExternalOperationGateway
            val baseline = TimetableSettingsModel.fromJson(repository.settingsJson())
            suspend fun call(name: String, arguments: String): AiOperationResult {
                if (!external) return viewModel.executor.execute(name, arguments, execution)
                val request = execution.copy(requestId = java.util.UUID.randomUUID().toString(), grantId = "preview-test-grant")
                gateway.submit(name, arguments, request)
                return withTimeout(2000) {
                    while (gateway.status(request.requestId)?.result == null) yield()
                    requireNotNull(gateway.status(request.requestId)?.result)
                }
            }
            try {
                val begun = call("appearance_preview_edit", "{\"action\":\"begin\"}")
                assertTrue(begun.toString(), begun is AiOperationResult.Completed)
                assertEquals(begun.toString(), true, (MiniJson.parse((begun as AiOperationResult.Completed).text) as Map<*, *>)["runtimeRefreshed"])
                assertNotNull(aiSettingsPreviewBaseline(repository))
                val color = if (baseline.timetablePageBackgroundColor == "#123456") "#654321" else "#123456"
                val colored = call("appearance_background_color", MiniJson.encode(mapOf("color" to color)))
                assertTrue(colored.toString(), colored is AiOperationResult.Completed)
                assertEquals(colored.toString(), true, (MiniJson.parse((colored as AiOperationResult.Completed).text) as Map<*, *>)["runtimeRefreshed"])
                SettingsOperations(repository).update(execution.profileId) { it.copy(homePageWallpaperAlignX = 0.3) }
                viewModel.newChat()
                assertEquals(external, aiSettingsPreviewBaseline(repository) != null)
                if (external) {
                    assertEquals(color, TimetableSettingsModel.fromJson(repository.settingsJson()).timetablePageBackgroundColor)
                    val finished = call("appearance_preview_edit", MiniJson.encode(mapOf("action" to if (finish == "lan_save") "save" else "cancel")))
                    assertTrue(finished.toString(), finished is AiOperationResult.Completed)
                    assertEquals(finished.toString(), true, (MiniJson.parse((finished as AiOperationResult.Completed).text) as Map<*, *>)["runtimeRefreshed"])
                }
                val restored = TimetableSettingsModel.fromJson(repository.settingsJson())
                assertEquals(if (finish == "lan_save") color else baseline.timetablePageBackgroundColor, restored.timetablePageBackgroundColor)
                assertEquals(0.3, restored.homePageWallpaperAlignX, 0.0)
            } finally { lifetime.clear() }
        }
    }

    @Test fun nextModelRequestKeepsDialogueWithoutReplayingRawOperationReceipt() = runBlocking {
        val endpoint = AiEndpoint("s", "s", "https://example.com/v1", "m")
        val store = AiLocalStore(application)
        application.getSharedPreferences("qingyu_ai_private", 0).edit()
            .putString("endpoints", MiniJson.encode(listOf(endpoint.toJson()))).commit()
        val requests = mutableListOf<JsonObject>()
        val viewModel = AiSessionViewModel(application, runtimeRefresh = runtimeRefresh) { selected, key ->
            QingyuKoogHttpClient(selected, key) { spec ->
                val buffer = Buffer()
                spec.body!!.writeTo(buffer)
                requests += Json.parseToJsonElement(buffer.readUtf8()).jsonObject
                if (requests.size == 1) {
                    return@QingyuKoogHttpClient """{"id":"save","object":"chat.completion","created":1,"model":"m","choices":[{"index":0,"message":{"role":"assistant","content":null,"tool_calls":[{"id":"edit","type":"function","function":{"name":"ai_manage","arguments":"{\"action\":\"configure_service\",\"id\":\"s\",\"model\":\"new-model\",\"_operationId\":\"service-edit\"}"}}]},"finish_reason":"tool_calls"}]}"""
                }
                """{"id":"done","object":"chat.completion","created":1,"model":"m","choices":[{"index":0,"message":{"role":"assistant","content":"Saved the service model."},"finish_reason":"stop"}]}"""
            }
        }
        val lifetime = ViewModelStore()
        lifetime.put("operation-facts", viewModel)
        viewModel.bind(repository)
        try {
            val firstUser = "Set the service model to new-model"
            withTimeout(3000) { requireNotNull(viewModel.submit(endpoint, AiMessage("user", firstUser), null)).join() }
            assertNull(viewModel.error)
            assertEquals("new-model", store.endpoints().single().model)
            val receipt = requests.last().getValue("messages").jsonArray.single {
                it.jsonObject["role"]?.jsonPrimitive?.content == "tool"
            }.jsonObject.getValue("content").jsonPrimitive.content
            assertEquals("new-model", (MiniJson.parse(receipt) as Map<*, *>)["model"])
            val saved = store.conversations(viewModel.chat.profileId).single { it.id == viewModel.chat.id }
            val fact = saved.operations.single()
            assertEquals(receipt, fact.result.text)
            assertEquals("ai_manage", fact.toolName)
            assertEquals(saved.profileId, fact.profileId)
            assertEquals(fact.requestId + ":service-edit", fact.operationId)
            assertFalse(saved.messages.any { it.text == receipt })
            viewModel.switchChat(saved)
            val requestCount = requests.size
            val userJson = """{"status":"completed","id":"user-json","text":"Keep my JSON as dialogue"}"""
            withTimeout(3000) { requireNotNull(viewModel.submit(endpoint, AiMessage("user", userJson), null)).join() }
            assertNull(viewModel.error)
            assertEquals(requestCount + 1, requests.size)
            val followUp = requests.last().getValue("messages").jsonArray.map { it.jsonObject }
            val contents = followUp.mapNotNull { (it["content"] as? JsonPrimitive)?.content }
            assertTrue(contents.contains(firstUser))
            assertTrue(contents.contains("Saved the service model."))
            assertTrue(followUp.any { it["role"]?.jsonPrimitive?.content == "user" && it["content"] == JsonPrimitive(userJson) })
            assertFalse("The next real HTTP request must not replay the complete operation receipt", contents.any { receipt in it })
            val context = contents.single { it.startsWith("Recorded operation facts") }
            assertTrue(context.contains(fact.requestId))
            assertTrue(context.contains(fact.operationId))
            assertTrue(context.contains(requireNotNull(fact.profileId)))
            assertTrue(context.contains(fact.toolName))
        } finally { lifetime.clear() }
    }

    @Test fun realViewModelCarriesOnlyCommittedRestoreUndoToTheNewProfileNextModelRequest() = runBlocking {
        val timetableStore = TimetableStore(InMemoryKeyValueStore())
        repository = TimetableRepository(timetableStore)
        val original = AiCalendar.profile(repository.snapshot).copy(id = "original", name = "Original",
            lastUsedAt = LocalDate.of(2026, 12, 1).atStartOfDay())
        repository.replaceAllProfiles(listOf(original), original.id)
        repository.reload()
        val profilesBefore = timetableStore.loadProfiles().profiles
        val source = TimetableRepository(TimetableStore(InMemoryKeyValueStore()))
        source.addCourse(Course("incoming", "Imported", teacher = "private teacher", location = "private room",
            dayOfWeek = 1, startSection = 1, endSection = 1, startTime = "08:00", endTime = "08:45"))
        val packet = DataTransferPackageLogic.build(source.snapshot, TransferPackageRequest(
            TransferScope.CURRENT_TIMETABLE, TransferChannel.QR, "incoming", execution.date.atStartOfDay())) as TransferPackageResult.Success
        val requests = mutableListOf<JsonObject>()
        val endpoint = AiEndpoint("s", "s", "https://example.com/v1", "m")
        val viewModel = AiSessionViewModel(application, runtimeRefresh = runtimeRefresh) { selected, key ->
            QingyuKoogHttpClient(selected, key) { spec ->
                val buffer = Buffer(); spec.body!!.writeTo(buffer)
                val request = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
                requests += request
                val tool = when (requests.size) {
                    1 -> "transfer_restore" to mapOf("source" to "qr", "mode" to "new")
                    3 -> {
                        val context = request.getValue("messages").jsonArray.map { it.jsonObject }
                            .mapNotNull { (it["content"] as? JsonPrimitive)?.content }
                            .singleOrNull { it.startsWith("Recorded operation facts") }
                        val fact = context?.let { Json.parseToJsonElement(it.substringAfter(": ")).jsonArray.single().jsonObject }
                        val outcomes = fact?.get("outcomes")?.jsonObject
                        val id = outcomes?.get("undoId")?.jsonPrimitive?.content
                        val scope = outcomes?.get("undoScope")?.jsonPrimitive?.content
                        if (id == null || scope == null) return@QingyuKoogHttpClient """{"id":"missing","object":"chat.completion","created":1,"model":"m","choices":[{"index":0,"message":{"role":"assistant","content":"No undo available"},"finish_reason":"stop"}]}"""
                        "transfer_undo" to mapOf("id" to id, "scope" to scope)
                    }
                    else -> null
                }
                val message = if (tool == null) mapOf("role" to "assistant", "content" to "done")
                    else mapOf("role" to "assistant", "content" to null, "tool_calls" to listOf(mapOf(
                        "id" to "call_${requests.size}", "type" to "function", "function" to mapOf(
                            "name" to tool.first, "arguments" to MiniJson.encode(tool.second)))))
                MiniJson.encode(mapOf("id" to "reply_${requests.size}", "object" to "chat.completion", "created" to 1, "model" to "m",
                    "choices" to listOf(mapOf("index" to 0, "message" to message, "finish_reason" to if (tool == null) "stop" else "tool_calls"))))
            }
        }
        val lifetime = ViewModelStore(); lifetime.put("restore-next-turn", viewModel)
        viewModel.bind(repository)
        viewModel.messages = listOf(AiMessage("user", "old profile private dialogue"))
        try {
            val first = requireNotNull(viewModel.submit(endpoint, AiMessage("user", "Restore this as a new timetable"), null))
            withTimeout(3000) { while (viewModel.pending?.kind != AiUserActionKind.PICK_FILE) yield() }
            val picked = requireNotNull(viewModel.pending)
            requireNotNull(AiQrTransferSession.find(picked.id)).received = packet.json.toByteArray()
            assertTrue(viewModel.complete(picked.id, appCompleted(emptyMap<String, String>())))
            withTimeout(3000) { while (viewModel.pending?.kind != AiUserActionKind.CONFIRM) yield() }
            assertTrue(viewModel.complete(requireNotNull(viewModel.pending).id, appCompleted(emptyMap<String, String>())))
            withTimeout(3000) { first.join() }
            assertNull(viewModel.error)
            val imported = requireNotNull(repository.snapshot.activeProfileId)
            assertNotEquals(original.id, imported)
            assertEquals(imported, viewModel.chat.profileId)
            withTimeout(3000) { requireNotNull(viewModel.submit(endpoint, AiMessage("user", "撤销"), null)).join() }
            assertNull(viewModel.error)
            val nextMessages = requests[2].getValue("messages").jsonArray.toString()
            assertTrue("The next real model request must carry the committed transfer undo arguments",
                nextMessages.contains("undoId") && nextMessages.contains("undoScope"))
            assertFalse(nextMessages.contains("old profile private dialogue"))
            assertFalse(nextMessages.contains("private teacher"))
            assertFalse(nextMessages.contains("private room"))
            val restoreReceipt = requests[1].getValue("messages").jsonArray.single {
                it.jsonObject["role"]?.jsonPrimitive?.content == "tool"
            }.jsonObject.getValue("content").jsonPrimitive.content
            assertFalse(requests[2].getValue("messages").jsonArray.any {
                (it.jsonObject["content"] as? JsonPrimitive)?.content?.contains(restoreReceipt) == true
            })
            assertEquals(4, requests.size)
            val undoReceipt = requests.last().getValue("messages").jsonArray.single {
                it.jsonObject["role"]?.jsonPrimitive?.content == "tool"
            }.jsonObject.getValue("content").jsonPrimitive.content
            assertEquals(true, (MiniJson.parse(undoReceipt) as Map<*, *>)["undone"])
            repository.reload()
            assertEquals(original.id, repository.snapshot.activeProfileId)
            assertEquals(profilesBefore, timetableStore.loadProfiles().profiles)
        } finally { lifetime.clear() }
    }

    @Test fun legacyHistoryKeepsBodiesAndOnlyExcludesLinkedAssistantReceiptsFromModelInput() {
        val profileId = requireNotNull(execution.profileId)
        val receipt = MiniJson.encode(mapOf("id" to "old-operation", "status" to "applied", "profileId" to profileId))
        val unrelated = MiniJson.encode(mapOf("id" to "another-operation", "status" to "applied", "profileId" to profileId))
        val bodies = listOf("old question", receipt, receipt, unrelated, "hidden dialogue")
        val messages = bodies.mapIndexed { index, text -> mapOf("role" to if (index == 1) "user" else "assistant",
            "text" to text, "visible" to (index != 4)) }
        application.getSharedPreferences("qingyu_ai_private", 0).edit().putString("history:$profileId", MiniJson.encode(listOf(mapOf(
            "id" to "old-chat", "profileId" to profileId, "title" to "Old chat", "date" to "2027-01-01",
            "messages" to messages, "draft" to "unfinished", "lastOperation" to "old-operation")))).commit()
        val store = AiLocalStore(application)
        val history = store.conversations(profileId).single()
        assertEquals(bodies, history.messages.map { it.text })
        assertEquals("unfinished", history.draft)
        assertEquals("old-operation", history.lastOperation)
        assertTrue(history.operations.isEmpty())
        assertEquals(AiMessageKind.DIALOGUE, history.messages[1].kind)
        assertEquals(AiMessageKind.OPERATION_RECEIPT, history.messages[2].kind)
        assertEquals(listOf(bodies[0], receipt, unrelated, bodies[4]), history.modelMessages().map { it.text })
        store.saveConversation(history)
        assertEquals(history, store.conversations(profileId).single())
    }

    @Test fun realViewModelKeepsCommittedFactWhenStoppedBeforeDelivery() = runBlocking {
        val store = AiLocalStore(application)
        application.getSharedPreferences("qingyu_ai_private", 0).edit().putString("endpoints",
            MiniJson.encode(listOf(AiEndpoint("s", "s", "https://example.com/v1", "m").toJson()))).commit()
        val changed = CompletableDeferred<Unit>()
        val release = java.util.concurrent.CountDownLatch(1)
        val first = java.util.concurrent.atomic.AtomicBoolean(true)
        application.onPreferenceCommit = { name ->
            if (name == "qingyu_ai_private" && store.endpoints().single().model == "new-model" && first.compareAndSet(true, false)) {
                changed.complete(Unit)
                check(release.await(5, java.util.concurrent.TimeUnit.SECONDS))
            }
        }
        val viewModel = AiSessionViewModel(application, runtimeRefresh = runtimeRefresh) { endpoint, key ->
            QingyuKoogHttpClient(endpoint, key) {
                """{"id":"r","object":"chat.completion","created":1,"model":"m","choices":[{"index":0,"message":{"role":"assistant","content":null,"tool_calls":[{"id":"save","type":"function","function":{"name":"ai_manage","arguments":"{\"action\":\"configure_service\",\"id\":\"s\",\"model\":\"new-model\"}"}}]},"finish_reason":"tool_calls"}]}"""
            }
        }
        val owner = ViewModelStore(); owner.put("assistant", viewModel)
        viewModel.bind(repository)
        val chatId = viewModel.chat.id
        try {
            val job = requireNotNull(viewModel.submit(AiEndpoint("s", "s", "https://example.com/v1", "m"), AiMessage("user", "save settings"), null))
            withTimeout(3000) { changed.await() }
            viewModel.stop()
            release.countDown()
            withTimeout(3000) { job.join() }
            assertEquals("new-model", store.endpoints().single().model)
            val fact = viewModel.chat.operations.single()
            assertEquals("new-model", (MiniJson.parse(fact.result.text) as Map<*, *>)["model"])
            assertEquals(viewModel.chat.profileId, fact.profileId)
            assertEquals("ai_manage", fact.toolName)
            val saved = store.conversations(viewModel.chat.profileId).first { it.id == chatId }
            assertEquals(viewModel.messages, saved.messages)
            assertEquals(listOf(fact), saved.operations)
            assertEquals(listOf("save settings"), saved.messages.map { it.text })
        } finally { release.countDown(); application.onPreferenceCommit = {}; owner.clear() }
    }

    @Test fun committedTaskReceiptKeepsOriginalOwnerAndUndoWithoutRestoringClearedOrTemporaryHistory() = runBlocking {
        val store = AiLocalStore(application)
        for (finish in listOf("stop", "new_chat", "profile", "clear_history", "temporary_stop", "leave_temporary")) {
            val viewModel = AiSessionViewModel(application, runtimeRefresh = runtimeRefresh)
            val lifetime = ViewModelStore(); lifetime.put("assistant", viewModel)
            viewModel.bind(repository)
            val temporary = finish in setOf("temporary_stop", "leave_temporary")
            viewModel.newChat(temporary = temporary)
            viewModel.messages = listOf(AiMessage("user", "private task $finish"))
            val original = viewModel.currentConversation()
            val version = store.historyVersion(original.profileId)
            val changes = AiChanges(repository, { it }, { it })
            val proposal = changes.prepare(AiCommand("add_task", name = "Task $finish"), execution.date)
            val receipt = changes.apply(proposal.id, true)
            val created = AiCalendar.profile(repository.snapshot).tasks.first { it.title == "Task $finish" }.id
            try {
                viewModel.stop()
                when (finish) {
                    "new_chat" -> viewModel.newChat()
                    "profile" -> {
                        val target = AiCalendar.profile(repository.snapshot).copy(id = "profile-after-commit", name = "new profile")
                        repository.replaceAllProfiles(repository.snapshot.profiles + target, target.id)
                        withTimeout(2000) { while (viewModel.chat.profileId != target.id) yield() }
                    }
                    "clear_history" -> { store.clearHistory(original.profileId); viewModel.clearConversation() }
                    "leave_temporary" -> viewModel.newChat(temporary = false)
                }
                viewModel.input = "new draft"
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    viewModel.recordOperation(original, !temporary, version, AiOperationFact("committed-$finish", "executed-$finish",
                        original.profileId, "timetable_change", AiOperationResult.Completed(receipt), proposal.id))
                }
                val sameOwner = finish in setOf("stop", "temporary_stop")
                assertEquals("new draft", viewModel.input)
                if (sameOwner) {
                    assertEquals(proposal.id, viewModel.lastOperation)
                    assertEquals(receipt, viewModel.chat.operations.single().result.text)
                    assertEquals("private task $finish", viewModel.chat.operations.single().requestText)
                    assertEquals(1, viewModel.chat.operations.single().messageCount)
                }
                if (!sameOwner) { assertNull(viewModel.lastOperation); assertTrue(viewModel.messages.isEmpty()) }
                val saved = store.conversations(original.profileId).firstOrNull { it.id == original.id }
                if (temporary || finish == "clear_history") assertNull(saved)
                if (!temporary && finish != "clear_history") {
                    assertEquals(original.profileId, saved!!.profileId)
                    assertEquals(original.messages, saved.messages)
                    assertEquals(receipt, saved.operations.single().result.text)
                    assertEquals(original.profileId, saved.operations.single().profileId)
                    assertEquals("executed-$finish", saved.operations.single().operationId)
                    assertEquals("private task $finish", saved.operations.single().requestText)
                    assertEquals(1, saved.operations.single().messageCount)
                    assertEquals(proposal.id, saved.lastOperation)
                }
                repository.setActiveProfile(original.profileId)
                assertNotNull(repository.rawStoredJson("ai_operation:${proposal.id}"))
                val operationId = saved?.lastOperation ?: viewModel.lastOperation ?: proposal.id
                assertEquals(proposal.id, operationId)
                changes.undo(operationId)
                repository.reload()
                assertFalse(AiCalendar.profile(repository.snapshot).tasks.any { it.id == created })
            } finally { lifetime.clear() }
        }
    }

    @Test fun lateTranscriptionCleanupKeepsNewComposeClientAndBusyState() = runBlocking {
        val state = AiVoiceTranscriptionState()
        val old = AiTranscriptionClient()
        val next = AiTranscriptionClient()
        val started = CompletableDeferred<Unit>()
        val finishOld = CompletableDeferred<Unit>()
        state.start(old)
        val oldJob = launch {
            try { withContext(NonCancellable) { started.complete(Unit); finishOld.await() } }
            finally { state.finish(old) }
        }
        try {
            started.await()
            state.cancel()
            oldJob.cancel()
            assertFalse(state.transcribing)
            state.start(next)
            finishOld.complete(Unit)
            oldJob.join()
            assertSame(next, state.client)
            assertTrue(state.transcribing)
            state.finish(next)
            assertNull(state.client)
            assertFalse(state.transcribing)
        } finally { finishOld.complete(Unit); oldJob.cancelAndJoin(); state.cancel() }
    }

    @Test fun bindingsKeepImportedTargetAndMergedFactsAfterCancellation() = runBlocking {
        val store = AiLocalStore(application)
        for (newProfile in listOf(false, true)) {
            val initial = AiCalendar.profile(repository.snapshot).copy(id = "owner", name = "owner", courses = emptyList())
            repository.replaceAllProfiles(listOf(initial, initial.copy(id = "target"), initial.copy(id = "third")), initial.id)
            val targetId = if (newProfile) "new-import" else "target"
            var originalAllowed = true
            var sharedAllowed = false
            val recorded = mutableListOf<AiOperationFact>()
            val macros = WarehouseMacroStore(PrefsKeyValueStore(application))
            val importer = object : AiHostActions {
                override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                    assertNull(request.authorize!!.invoke())
                    val payload = MiniJson.parse(request.payloadJson) as Map<*, *>
                    val imported = requireNotNull(AiImportSessions.find(payload["sessionId"] as String))
                    val review = requireNotNull(imported.file).draft.withStartDate(LocalDate.of(2027, 1, 4))
                    val applied = imported.confirmation.confirm(requireNotNull(review.confirmation()))
                    assertTrue(applied is ImportConfirmation.Result.Applied)
                    assertEquals(targetId, repository.snapshot.activeProfileId)
                    assertNull("committed import target must stay authorized", request.authorize.invoke())
                    assertEquals("ai_forbidden", request.authorizeSharedWrite!!.invoke()?.code)
                    sharedAllowed = true
                    assertNull(request.authorizeSharedWrite.invoke())
                    store.savePermission("write", false)
                    assertEquals("ai_permission_denied", request.authorizeSharedWrite.invoke()?.code)
                    store.savePermission("write", true)
                    originalAllowed = false
                    assertEquals("ai_forbidden", request.authorize.invoke()?.code)
                    originalAllowed = true
                    repository.setActiveProfile("third")
                    assertEquals("ai_stale", request.authorize.invoke()?.code)
                    repository.setActiveProfile(targetId)
                    assertNull(request.authorize.invoke())
                    val now = java.time.LocalDateTime.of(2027, 1, 1, 10, 0)
                    macros.saveMacro(WarehouseMacroRecord("school", targetId, "School", "Adapter", "https://example.com",
                        "school", "a.js", emptyList(), createdAt = now, updatedAt = now))
                    request.recordCommitted!!.invoke(AiOperationResult.Completed(MiniJson.encode(
                        mapOf("status" to "macro_saved", "macroStatus" to "saved", "bindingStatus" to "offered",
                            "macroSaved" to macros.hasMacro("school", targetId), "adapterId" to targetId))))
                    throw CancellationException("stop after macro save")
                }
            }
            val bindings = AiOperationBindings(application, repository, importer, session, scope, runtimeRefresh = runtimeRefresh)
            val arguments = mapOf("source" to "paste", "text" to
                """{"schema":"mikcb_ai_import_v1","courses":[{"name":"Physics","dayOfWeek":1,"startSection":1,"endSection":2,"customWeeks":[1]}]}""") +
                if (newProfile) mapOf("newProfileName" to "New") else mapOf("targetId" to targetId)
            val context = execution.copy(requestId = targetId, operationId = targetId, recordResult = { recorded += it }, authorize = {
                if (originalAllowed) null else AiOperationResult.Failed("ai_forbidden", "revoked")
            }, authorizeSharedWrite = { if (sharedAllowed) null else AiOperationResult.Failed("ai_forbidden", "shared denied") })
            val result = bindings.execute("timetable_import", MiniJson.encode(arguments), context) as AiOperationResult.Completed
            assertEquals(targetId, recorded.single().profileId)
            assertEquals(targetId, recorded.single().operationId)
            assertEquals(result, recorded.single().result)
            val facts = MiniJson.parse(result.text) as Map<*, *>
            assertEquals(targetId, facts["profileId"])
            assertEquals(1, (facts["importedCount"] as Number).toInt())
            assertEquals(true, facts["macroSaved"])
            assertEquals("saved", facts["macroStatus"])
            assertEquals("cancelled", facts["bindingStatus"])
            repository.reload()
            assertEquals("Physics", repository.snapshot.profiles.first { it.id == targetId }.courses.single().name)
            assertTrue(macros.hasMacro("school", targetId))
        }
    }

    @Test fun warehouseImportKeepsPartialWritesAndReportsClockOrBindingFailure() = runBlocking {
        val failures = mapOf("preset_time" to "failed", "school_time_schemes" to "failed",
            "combo_schedule" to "skipped", "bindingStatus" to "stale")
        for ((step, expected) in failures) {
            repository = TimetableRepository(TimetableStore(InMemoryKeyValueStore()))
            val recorded = mutableListOf<AiOperationFact>()
            val importer = object : AiHostActions {
                override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                    val confirmation = requireNotNull(AiImportSessions.find(request.id)).confirmation
                    val record = requireNotNull(request.recordCommitted)
                    fun shared(key: String, details: Map<String, Any?>) {
                        record(AiOperationResult.Completed(MiniJson.encode(mapOf("sharedSteps" to mapOf(key to details)))))
                    }
                    if (step == "preset_time") {
                        var allowed = true
                        val write = WarehousePresetTimeSlotsWriteBack.applyPayload(repository,
                            """[{"startTime":"08:00","endTime":"08:45"}]""", "Imported",
                            beforeWrite = { if (allowed) null else "ai_forbidden" }, onSaved = { part, details ->
                                shared("preset_time:$part", details + ("status" to "saved"))
                                allowed = false
                            }) as WarehousePresetTimeSlotsWriteBack.PayloadResult.Failed
                        shared(step, mapOf("status" to "failed", "code" to write.errorCode))
                        confirmation.cancel()
                        return AiOperationResult.Cancelled("closed")
                    }
                    val start = LocalDate.of(2027, 1, 4)
                    val course = Course("physics", "Physics", teacher = "", location = "", dayOfWeek = 1,
                        startSection = 1, endSection = 1, startTime = "08:00", endTime = "08:45")
                    val target = requireNotNull(request.profileId)
                    val event = ImportReviewConfirmation(target, start.atStartOfDay(), 16, listOf(course), null, ImportReviewMode.Replace)
                    assertTrue(confirmation.confirm(event) is ImportConfirmation.Result.Applied)
                    when (step) {
                        "school_time_schemes" -> shared(step, mapOf("status" to "failed", "code" to "fetch_failed"))
                        "combo_schedule" -> shared(step, mapOf("status" to "skipped", "code" to "ai_forbidden"))
                        "bindingStatus" -> {
                            val binding = WarehouseCheckBinding(target, start.toEpochDay(), "school", "adapter", "https://school.example/result")
                            assertTrue(binding.matches(repository.snapshot))
                            record(AiOperationResult.Completed("""{"bindingStatus":"offered"}"""))
                            repository.updateSettings(repository.snapshot.settings.copy(semesterStartDate = start.plusWeeks(1).atStartOfDay()))
                            assertFalse(binding.matches(repository.snapshot))
                            record(AiOperationResult.Completed("""{"bindingStatus":"stale","autoRefreshBound":false}"""))
                        }
                    }
                    return AiOperationResult.Completed("""{"autoRefreshBound":false}""")
                }
            }
            val bindings = AiOperationBindings(application, repository, importer, session, scope, runtimeRefresh = runtimeRefresh)
            val result = bindings.execute("timetable_import", """{"source":"warehouse"}""", execution.copy(recordResult = { recorded += it }))
            val fact = recorded.single()
            assertEquals(result, fact.result)
            val receipt = MiniJson.parse(fact.result.text) as Map<*, *>
            assertNull(receipt["interactionStatus"])
            val outcomes = fact.contextJson()["outcomes"] as Map<*, *>
            assertEquals(expected, outcomes[step])
            assertEquals(step, AiStrings.error.text, fact.summary)
            val context = MiniJson.encode(fact.contextJson())
            assertFalse(listOf("sharedSteps", "schemeId", "ai_forbidden", "fetch_failed").any { it in context })
            repository.reload()
            if (step == "preset_time") {
                assertEquals("not_applied", outcomes["courseStatus"])
                assertTrue(repository.snapshot.courses.isEmpty())
                val template = (receipt["sharedSteps"] as Map<*, *>)["preset_time:template"] as Map<*, *>
                assertEquals(repository.snapshot.timeSchemes.single().id, template["schemeId"])
                continue
            }
            assertEquals("Physics", repository.snapshot.courses.single().name)
            assertEquals("saved", outcomes["courseStatus"])
            assertEquals("1", outcomes["importedCount"])
        }
    }

    @Test fun ordinaryViewModelCloseFinishesRecordingAndSavedImportPendingStepsWithoutSavingAgain() = runBlocking {
        for (saveCourses in listOf(false, true)) {
            val actual = InMemoryKeyValueStore()
            var profileSaves = 0
            val countingStore = object : KeyValueStore by actual, BatchKeyValueStore {
                override fun putBatch(values: Map<String, StoredValue>) {
                    if (TimetableStore.KEY_PROFILES in values) profileSaves += 1
                    actual.putBatch(values)
                }
            }
            repository = TimetableRepository(TimetableStore(countingStore))
            val viewModel = AiSessionViewModel(application, runtimeRefresh = runtimeRefresh)
            val owner = ViewModelStore(); owner.put("ordinary-import-close", viewModel)
            val bindings = AiOperationBindings(application, repository, viewModel, session, scope, runtimeRefresh = runtimeRefresh)
            val commits = AiOperationCommitState()
            val arguments = when (saveCourses) {
                false -> """{"source":"warehouse","mode":"record"}"""
                true -> MiniJson.encode(mapOf("source" to "paste", "text" to
                    """{"schema":"mikcb_ai_import_v1","courses":[{"name":"Physics","dayOfWeek":1,"startSection":1,"endSection":2,"customWeeks":[1]}]}"""))
            }
            val operation = async(commits) { bindings.execute("timetable_import", arguments, execution) }
            try {
                withTimeout(2000) { while (AiLocalStore(application).pendingAction() == null) yield() }
                val request = requireNotNull(viewModel.pending)
                val imported = requireNotNull(AiImportSessions.find(request.id))
                request.recordCommitted!!.invoke(AiOperationResult.Completed("""{"macroStatus":"recording"}"""))
                val scheme = if (saveCourses) {
                    val event = requireNotNull(requireNotNull(imported.file).draft.withStartDate(LocalDate.of(2027, 1, 4)).confirmation())
                    assertTrue(imported.confirmation.confirm(event) is ImportConfirmation.Result.Applied)
                    val saved = repository.createTimeScheme("Saved shared clock", listOf(SectionTime("10:00", "10:45")))
                    request.recordCommitted.invoke(AiOperationResult.Completed(MiniJson.encode(mapOf(
                        "macroStatus" to "awaiting_save", "bindingStatus" to "offered",
                        "sharedSteps" to mapOf("clock" to mapOf("status" to "saved", "schemeId" to saved.id))))))
                    saved
                } else null
                val savesBeforeClose = profileSaves
                val diskBeforeClose = actual.rawSnapshot()
                assertTrue(viewModel.complete(request.id, AiOperationResult.Cancelled("outer sheet closed"), viewModel.actionToken))
                val result = withTimeout(2000) { operation.await() } as AiOperationResult.Completed
                assertEquals(result, commits.committed)
                val facts = MiniJson.parse(result.text) as Map<*, *>
                assertEquals("cancelled", facts["macroStatus"])
                assertEquals("cancelled", facts["interactionStatus"])
                assertEquals(if (saveCourses) "saved" else "not_applied", facts["courseStatus"])
                assertEquals(if (saveCourses) "cancelled" else "not_offered", facts["bindingStatus"])
                assertNotEquals(true, facts["macroSaved"])
                assertNotEquals(true, facts["autoRefreshBound"])
                assertEquals(savesBeforeClose, profileSaves)
                assertEquals(diskBeforeClose, actual.rawSnapshot())
                assertNull(viewModel.pending)
                assertNull(AiImportSessions.find(request.id))
                repository.reload()
                assertEquals(if (saveCourses) listOf("Physics") else emptyList<String>(), repository.snapshot.courses.map { it.name })
                assertTrue(WarehouseMacroStore(PrefsKeyValueStore(application)).getAllMacroEntries().isEmpty())
                assertNull(WarehouseBoundCourseCheckStore(PrefsKeyValueStore(application)).binding(repository.snapshot))
                if (saveCourses) {
                    assertEquals(1, (facts["importedCount"] as Number).toInt())
                    assertEquals(scheme!!.id, ((facts["sharedSteps"] as Map<*, *>)["clock"] as Map<*, *>)["schemeId"])
                    assertEquals(scheme.id, repository.snapshot.timeSchemes.single { it.name == "Saved shared clock" }.id)
                }
            } finally { operation.cancelAndJoin(); owner.clear() }
        }
    }

    @Test fun realBindingsSchoolDirectoryKeepsReadonlyActionsWithoutWritePermission() {
        val store = AiLocalStore(application)
        store.savePermission("read", false)
        store.savePermission("write", false)
        val bindings = AiOperationBindings(application, repository, host, session, scope, runtimeRefresh = runtimeRefresh)
        val definition = bindings.definitions(execution).first { it.name == "timetable_warehouse_catalog" }
        val schema = MiniJson.parse(definition.inputSchema) as Map<*, *>
        val action = (schema["properties"] as Map<*, *>)["action"] as Map<*, *>
        assertTrue((action["enum"] as List<*>).containsAll(listOf("schools", "adapters", "detail")))
        assertEquals(setOf("schools", "adapters", "detail"), definition.actionAccess.filterValues { !it.mutating }.keys)
        assertTrue(definition.actionAccess.getValue("copy_login_url").mutating)
        assertTrue(definition.actionAccess.getValue("copy_script_url").mutating)
    }

    // Only the Android storage boundary is in memory; all factories, providers, Koog and ViewModel above are production code.
    class TestApplication : Application() {
        val directory = kotlin.io.path.createTempDirectory("ai-runtime").toFile()
        private val preferences = java.util.concurrent.ConcurrentHashMap<String, SharedPreferences>()
        var onPreferenceCommit: (String) -> Unit = {}
        var rejectPreferenceCommit: (String, Set<String>) -> Boolean = { _, _ -> false }
        var diagnostics = false
        override fun getApplicationContext(): Context = this
        override fun getPackageName() = if (diagnostics) "com.mutx163.qingyu.debug" else "com.mutx163.qingyu"
        override fun getFilesDir() = directory
        override fun getSharedPreferences(name: String, mode: Int) = preferences.getOrPut(name) {
            memoryPreferences({ onPreferenceCommit(name) }, { rejectPreferenceCommit(name, it) })
        }
        companion object {
            private fun memoryPreferences(onCommit: () -> Unit, rejectCommit: (Set<String>) -> Boolean): SharedPreferences {
                val values = java.util.concurrent.ConcurrentHashMap<String, Any>()
                return Proxy.newProxyInstance(SharedPreferences::class.java.classLoader, arrayOf(SharedPreferences::class.java)) { proxy, method, args ->
                    when (method.name) {
                        "getAll" -> values.toMap()
                        "contains" -> values.containsKey(args!![0])
                        "getString", "getBoolean", "getInt", "getLong", "getFloat", "getStringSet" -> values[args!![0]] ?: args[1]
                        "hashCode" -> System.identityHashCode(proxy)
                        "equals" -> proxy === args!![0]
                        "edit" -> {
                            val changes = mutableMapOf<String, Any?>()
                            var clear = false
                            Proxy.newProxyInstance(SharedPreferences.Editor::class.java.classLoader, arrayOf(SharedPreferences.Editor::class.java)) editorCall@{ editor, operation, parameters ->
                                when (operation.name) {
                                    "clear" -> { clear = true; editor }
                                    "remove" -> { changes[parameters!![0] as String] = null; editor }
                                    "commit", "apply" -> {
                                        if (rejectCommit(changes.keys)) return@editorCall false
                                        if (clear) values.clear()
                                        changes.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value }
                                        onCommit()
                                        true
                                    }
                                    else -> { changes[parameters!![0] as String] = parameters[1]; editor }
                                }
                            }
                        }
                        else -> null
                    }
                } as SharedPreferences
            }
        }
    }
}
