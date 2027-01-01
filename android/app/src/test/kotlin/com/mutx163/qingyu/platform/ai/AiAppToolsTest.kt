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
import com.mutx163.qingyu.pages.transfer.*
import com.mutx163.qingyu.pages.diagnostics.*
import com.mutx163.qingyu.platform.GitHubIssueApi
import com.mutx163.qingyu.platform.GitHubTokenStore
import com.mutx163.qingyu.platform.QingyuHttp
import com.mutx163.qingyu.platform.AiLocalStore
import com.mutx163.qingyu.platform.OkHttpAiClient
import com.mutx163.qingyu.platform.SecretCipher
import androidx.lifecycle.ViewModelStore
import okio.Buffer
import com.mutx163.qingyu.share.TransferApplyMode
import com.mutx163.qingyu.share.TransferChannel
import com.mutx163.qingyu.share.TransferScope

class AiAppToolsTest {
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun assistantResponseFormatSurvivesThePublishedSchemaAndRealStoreReload() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val application = AiRuntimeIntegrationTest.TestApplication()
        val store = com.mutx163.qingyu.platform.AiLocalStore(application)
        val endpoint = AiEndpoint("chat", "Chat", "https://example.com/v1", "model")
        application.getSharedPreferences("qingyu_ai_private", 0).edit()
            .putString("endpoints", MiniJson.encode(listOf(endpoint.toJson()))).commit()
        val provider = AiAssistantTools(store, assistantSession, object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest): AiOperationResult = error("Format changes must save directly")
        })
        val execution = AiExecutionContext("format", null, LocalDate.of(2027, 1, 1))
        try {
            val arguments = mapOf("action" to "configure_service", "id" to "chat", "responseFormat" to "json_object")
            appArguments(arguments, provider.definitions(execution).single())
            assertTrue(provider.execute("ai_manage", arguments, execution) is AiOperationResult.Completed)
            assertEquals("json_object", com.mutx163.qingyu.platform.AiLocalStore(application).endpoints().single().responseFormat)
        } finally { Dispatchers.resetMain(); application.directory.deleteRecursively() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun assistantTranscriptionUpdatesExistingConfigurationButWaitsForRecipientApproval() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val application = AiRuntimeIntegrationTest.TestApplication()
        val store = AiLocalStore(application, assistantCipher)
        val endpoint = AiTranscriptionEndpoint("https://approved.example/audio", "old-model", "chat")
        assertThrows(IllegalArgumentException::class.java) { store.updateTranscription(endpoint) }
        assertNull(store.transcription())
        store.saveTranscription(endpoint, "")
        val requests = mutableListOf<AiUserActionRequest>()
        val provider = AiAssistantTools(store, assistantSession, object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                requests += request
                return AiOperationResult.NeedsUserAction(request)
            }
        })
        val execution = AiExecutionContext("transcription", null, LocalDate.of(2027, 1, 1))
        try {
            val arguments = mapOf("action" to "configure_transcription", "model" to "new-model")
            appArguments(arguments, provider.definitions(execution).single())
            assertTrue(provider.execute("ai_manage", arguments, execution) is AiOperationResult.Completed)
            val reloaded = com.mutx163.qingyu.platform.AiLocalStore(application)
            assertEquals(endpoint.copy(model = "new-model"), reloaded.transcription())
            val read = provider.execute("ai_manage", mapOf("action" to "read_transcription"), execution) as AiOperationResult.Completed
            assertEquals(false, (MiniJson.parse(read.text) as Map<*, *>)["hasKey"])
            val redirect = mapOf("action" to "configure_transcription", "url" to "https://new-recipient.example/audio")
            assertTrue(provider.execute("ai_manage", redirect, execution) is AiOperationResult.NeedsUserAction)
            assertEquals(AiUserActionKind.EDIT_SERVICE, requests.single().kind)
            assertEquals(redirect, MiniJson.parse(requests.single().payloadJson))
            assertEquals(endpoint.copy(model = "new-model"), reloaded.transcription())
            for (cleared in listOf(false, true)) {
                val independent = endpoint.copy(credentialServiceId = null)
                store.saveTranscription(independent, "independent-key")
                if (cleared) store.clearTranscriptionKey()
                for ((update, expected) in listOf(
                    arguments to independent.copy(model = "new-model"),
                    mapOf("action" to "configure_transcription", "timeoutSeconds" to 180) to independent.copy(model = "new-model", timeoutSeconds = 180),
                )) {
                    appArguments(update, provider.definitions(execution).single())
                    val result = provider.execute("ai_manage", update, execution) as AiOperationResult.Completed
                    val saved = AiLocalStore(application, assistantCipher)
                    assertEquals(expected, saved.transcription())
                    assertEquals(!cleared, (MiniJson.parse(result.text) as Map<*, *>)["hasKey"])
                    assertEquals(if (cleared) "" else "independent-key", saved.transcriptionKey(expected))
                    assertEquals(!cleared, application.getSharedPreferences("qingyu_ai_private", 0).contains("transcriptionKey"))
                }
                for (redirected in listOf(redirect, mapOf("action" to "configure_transcription", "credentialServiceId" to "chat"))) {
                    val before = store.transcriptionState()
                    assertTrue(provider.execute("ai_manage", redirected, execution) is AiOperationResult.NeedsUserAction)
                    assertEquals(AiUserActionKind.EDIT_SERVICE, requests.last().kind)
                    assertEquals(redirected, MiniJson.parse(requests.last().payloadJson))
                    assertEquals(before, store.transcriptionState())
                }
                val before = store.transcriptionState()
                for (changed in listOf(
                    requireNotNull(store.transcription()).copy(url = "https://new-recipient.example/audio"),
                    requireNotNull(store.transcription()).copy(credentialServiceId = "chat"),
                )) {
                    assertThrows(IllegalArgumentException::class.java) { store.updateTranscription(changed) }
                    assertEquals(before, store.transcriptionState())
                }
            }
        } finally { Dispatchers.resetMain(); application.directory.deleteRecursively() }
    }

    private val assistantSession = object : AiSessionManagement {
        override fun currentConversation() = error("unused")
        override fun isTemporary() = false
        override fun newConversation(temporary: Boolean) = error("unused")
        override fun selectConversation(conversation: AiConversation) = error("unused")
        override fun clearConversation() = error("unused")
    }

    private val assistantCipher = object : SecretCipher {
        override fun encrypt(plaintext: String) = "test:" + plaintext.reversed()
        override fun decrypt(ciphertext: String) = ciphertext.removePrefix("test:").reversed()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun assistantVisionTestSendsARealPngThroughOkHttpAndRejectsUnreadableImages() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val application = AiRuntimeIntegrationTest.TestApplication()
        val store = AiLocalStore(application, assistantCipher)
        val endpoint = AiEndpoint("vision", "Vision", "https://127.0.0.1:1/proxy/v1", "image-model", responseFormat = "json_object")
        store.save(endpoint, "local-vision-key", true)
        val host = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest): AiOperationResult = error("Image test must use HTTP")
        }
        val execution = AiExecutionContext("vision", null, LocalDate.of(2027, 1, 1))
        try {
            for (text in listOf("QY 123", "unreadable")) {
                var calls = 0
                val provider = AiAssistantTools(store, assistantSession, host) { spec ->
                    calls++
                    assertEquals(endpoint.completionUrl, spec.url)
                    assertEquals("POST", spec.method)
                    assertEquals("Bearer local-vision-key", spec.headers["Authorization"])
                    assertFalse(spec.followRedirects)
                    val buffer = Buffer(); requireNotNull(spec.body).writeTo(buffer)
                    val body = MiniJson.parse(buffer.readUtf8()) as Map<*, *>
                    assertFalse(body.containsKey("tools"))
                    assertEquals("json_object", (body["response_format"] as Map<*, *>)["type"])
                    val message = (body["messages"] as List<*>).single() as Map<*, *>
                    val part = (message["content"] as List<*>).map { it as Map<*, *> }.single { it["type"] == "image_url" }
                    val imageUrl = (part["image_url"] as Map<*, *>)["url"] as String
                    assertTrue(imageUrl.startsWith("data:image/png;base64,"))
                    val bitmap = javax.imageio.ImageIO.read(java.io.ByteArrayInputStream(java.util.Base64.getDecoder().decode(imageUrl.substringAfter(','))))
                    assertEquals(200, bitmap.width)
                    assertEquals(100, bitmap.height)
                    assertTrue((0 until bitmap.width).any { x -> (0 until bitmap.height).any { y -> bitmap.getRGB(x, y) != -1 } })
                    MiniJson.encode(mapOf("choices" to listOf(mapOf("finish_reason" to "stop", "message" to mapOf("content" to
                        MiniJson.encode(mapOf("action" to "reply", "reply" to text)))))))
                }
                val result = runCatching { provider.execute("ai_manage", mapOf("action" to "test_service", "id" to "vision", "vision" to true), execution) }
                assertEquals(1, calls)
                if (text == "QY 123") assertEquals(AiOperationResult.Completed("vision_supported"), result.getOrThrow())
                if (text == "unreadable") assertEquals("ai_invalid_response", result.exceptionOrNull()?.message)
            }
            lateinit var cancelled: OkHttpAiClient
            cancelled = OkHttpAiClient { cancelled.cancel(); "{}" }
            assertEquals("ai_cancelled", runCatching { verifyAiVision(cancelled, endpoint, "local-vision-key") }.exceptionOrNull()?.message)
        } finally { Dispatchers.resetMain(); application.directory.deleteRecursively() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun assistantControlledEditsPersistBeforeReceiptAndRejectWrongOrRevokedRequests() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val application = AiRuntimeIntegrationTest.TestApplication()
        val store = AiLocalStore(application, assistantCipher)
        val endpoint = AiTranscriptionEndpoint("https://approved.example/audio", "whisper-1")
        store.saveTranscription(endpoint, "old-independent-key")
        store.save(AiEndpoint("chat", "Chat", "https://chat.example/v1", "chat"), "chat-only-key", false)
        val viewModel = AiSessionViewModel(application)
        val owner = ViewModelStore(); owner.put("assistant-settings", viewModel)
        var recorded: AiOperationResult.Completed? = null
        val host = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest) = viewModel.perform(request.copy(
                authorize = { if (!store.permission("settings")) AiOperationResult.Failed("ai_permission_denied", "denied") else null },
                recordCommitted = { result ->
                    assertFalse(application.getSharedPreferences("qingyu_ai_private", 0).all.toString().contains("new-independent-key"))
                    val facts = MiniJson.parse(result.text) as Map<*, *>
                    if (facts.containsKey("hasKey")) assertEquals(store.transcriptionState()["hasKey"], facts["hasKey"])
                    if (facts.containsKey("write")) assertEquals(store.permission("write"), facts["write"])
                    recorded = result
                }))
        }
        val provider = AiAssistantTools(store, assistantSession, host)
        val execution = AiExecutionContext("controlled", null, LocalDate.of(2027, 1, 1))
        try {
            assertThrows(IllegalArgumentException::class.java) {
                appArguments(mapOf("action" to "edit_transcription", "key" to "never-send-to-model"), provider.definitions(execution).single())
            }
            val arguments = mapOf("action" to "configure_transcription", "url" to "https://new-recipient.example/audio")
            val operation = async { provider.execute("ai_manage", arguments, execution) }
            withTimeout(3000) { while (store.pendingAction() == null) yield() }
            val request = requireNotNull(viewModel.pending)
            val token = viewModel.actionToken
            val changed = endpoint.copy(url = "https://new-recipient.example/audio")
            for ((candidate, candidateToken) in listOf(request to token + 1, request.copy(id = "other-request") to token)) {
                assertTrue(runCatching { commitAiSettingsEdit(candidate, candidateToken, viewModel) {
                    store.saveTranscription(changed, "new-independent-key"); appCompleted(store.transcriptionState())
                } }.exceptionOrNull() is CancellationException)
                assertEquals(endpoint, store.transcription())
                assertNull(recorded)
            }
            val saved = commitAiSettingsEdit(request, token, viewModel) {
                store.saveTranscription(changed, "new-independent-key"); appCompleted(store.transcriptionState())
            }
            assertEquals(changed, AiLocalStore(application, assistantCipher).transcription())
            assertEquals("new-independent-key", AiLocalStore(application, assistantCipher).transcriptionKey(changed))
            assertEquals(saved, recorded)
            assertFalse(saved.text.contains("new-independent-key"))
            assertFalse(viewModel.complete(request.id, saved, token + 1))
            assertTrue(viewModel.complete(request.id, saved, token))
            assertEquals(saved, operation.await())
            val clearing = async { provider.execute("ai_manage", mapOf("action" to "clear_transcription_key"), execution) }
            withTimeout(3000) { while (store.pendingAction() == null) yield() }
            val clearRequest = requireNotNull(viewModel.pending)
            val clearToken = viewModel.actionToken
            assertFalse(viewModel.complete(request.id, saved, token))
            val cleared = commitAiSettingsEdit(clearRequest, clearToken, viewModel) {
                store.clearTranscriptionKey(); appCompleted(store.transcriptionState())
            }
            assertEquals("", AiLocalStore(application, assistantCipher).transcriptionKey(changed))
            assertEquals("chat-only-key", store.key("chat"))
            assertTrue(viewModel.complete(clearRequest.id, cleared, clearToken))
            assertEquals(cleared, clearing.await())
            val permissions = async { provider.execute("ai_manage", mapOf("action" to "permissions"), execution) }
            withTimeout(3000) { while (store.pendingAction() == null) yield() }
            val permissionRequest = requireNotNull(viewModel.pending)
            val permissionToken = viewModel.actionToken
            val permissionResult = commitAiSettingsEdit(permissionRequest, permissionToken, viewModel) {
                store.savePermission("write", false); appCompleted(mapOf("write" to store.permission("write")))
            }
            assertFalse(AiLocalStore(application).permission("write"))
            assertEquals(permissionResult, recorded)
            assertTrue(viewModel.complete(permissionRequest.id, permissionResult, permissionToken))
            assertEquals(permissionResult, permissions.await())
            val revoked = async { provider.execute("ai_manage", arguments, execution) }
            withTimeout(3000) { while (store.pendingAction() == null) yield() }
            store.savePermission("settings", false)
            val revokedRequest = requireNotNull(viewModel.pending)
            assertTrue(runCatching { commitAiSettingsEdit(revokedRequest, viewModel.actionToken, viewModel) {
                store.saveTranscription(endpoint, "must-not-save"); appCompleted(store.transcriptionState())
            } }.exceptionOrNull() is CancellationException)
            assertEquals("ai_permission_denied", (revoked.await() as AiOperationResult.Failed).code)
            assertEquals(changed, store.transcription())
            assertEquals("", store.transcriptionKey(changed))
        } finally { owner.clear(); Dispatchers.resetMain(); application.directory.deleteRecursively() }
    }

    @Test fun realQrExportThenReceiverOverwritePreservesOutOfScopeDataAndOriginalWeekDates() = runBlocking {
        val application = AiRuntimeIntegrationTest.TestApplication()
        val source = TimetableRepository(TimetableStore(InMemoryKeyValueStore()))
        val start = LocalDateTime.of(2027, 1, 4, 0, 0)
        fun course(id: String, week: Int) = Course(id, id, teacher = "", location = "", dayOfWeek = 1,
            startSection = 1, endSection = 1, startTime = "08:00", endTime = "08:45", startWeek = week, endWeek = week)
        fun task(id: String) = CourseTask("task-$id", id, courseId = id, createdAt = start, updatedAt = start)
        fun exam(id: String) = Exam("exam-$id", id, id, start, "08:00", "08:45", createdAt = start, updatedAt = start)
        fun item(id: String, date: LocalDateTime) = ScheduleItem(id, id, startDate = date, endDate = date,
            startTime = "10:00", endTime = "11:00", createdAt = start, updatedAt = start)
        source.replaceAllProfiles(listOf(TimetableProfile("source", "Source",
            courses = listOf(course("a", 2), course("b", 4)), tasks = listOf(task("a"), task("b")),
            exams = listOf(exam("a"), exam("b")),
            scheduleItems = listOf(item("week-two", start.plusWeeks(1)), item("week-four", start.plusWeeks(3))),
            settings = TimetableSettings(semesterStartDate = start, semesterWeekCount = 8),
            currentWeek = 2, createdAt = start, lastUsedAt = start)), "source")
        source.reload()
        var packet = byteArrayOf()
        var closeWithCancel = false
        val host = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                assertEquals("ai.transfer.qr", request.pageId)
                val session = requireNotNull(AiQrTransferSession.find(request.id))
                packet = requireNotNull(session.outbound)
                currentCoroutineContext()[AiOperationCommitState]?.record(appCompleted(session.startSending()))
                if (closeWithCancel) return AiOperationResult.Cancelled("qr_closed")
                return appCompleted(session.stopSending())
            }
        }
        val provider = AiTransferTools(application, source, host)
        val execution = AiExecutionContext("qr-partial", "source", LocalDate.of(2027, 1, 11))
        try {
            for (arguments in listOf(
                mapOf("selectedCourseIds" to listOf("a")),
                mapOf("scope" to "current_timetable", "selectedCourseIds" to listOf("a")),
                mapOf("scope" to "selected_courses", "selectedCourseIds" to listOf("a")),
                mapOf("scope" to "week_timetable"),
            )) {
                val commits = AiOperationCommitState()
                withContext(commits) { provider.execute("transfer_export", arguments + ("destination" to "qr"), execution) }
                val stopped = MiniJson.parse(requireNotNull(commits.committed).text) as Map<*, *>
                assertEquals("stopped", stopped["status"])
                assertEquals(true, stopped["sendingStarted"])
                assertEquals(true, stopped["stopped"])
                assertTrue(stopped.containsKey("receivedByPeer"))
                assertNull(stopped["receivedByPeer"])
                val parsed = DataTransferLegacyBackupLogic.parseCompatible(packet.toString(Charsets.UTF_8), TransferChannel.QR) as TransferImportParseResult.Valid
                val store = InMemoryKeyValueStore()
                val receiver = TimetableRepository(TimetableStore(store))
                receiver.replaceAllProfiles(listOf(TimetableProfile("receiver", "Receiver", courses = listOf(course("local", 5)),
                    tasks = listOf(task("local")), exams = listOf(exam("local")), scheduleItems = listOf(item("local-item", start.plusWeeks(5))),
                    currentWeek = 1, createdAt = start, lastUsedAt = start)), "receiver")
                assertTrue(applyImport(receiver, PendingImport(parsed.info, parsed.plan, ImportEntry.QR), TransferApplyMode.OVERWRITE) is ApplyOutcome.Applied)
                val restored = TimetableRepository(TimetableStore(store))
                assertEquals(setOf("local", "a"), restored.snapshot.courses.map { it.id }.toSet())
                assertEquals(setOf("task-local", "task-a"), restored.tasks.map { it.id }.toSet())
                assertEquals(setOf("exam-local", "exam-a"), restored.exams.map { it.id }.toSet())
                assertEquals(setOf("local-item", "week-two"), restored.snapshot.scheduleItems.map { it.id }.toSet())
                assertEquals(start.plusWeeks(1), restored.snapshot.scheduleItems.single { it.id == "week-two" }.startDate)
                closeWithCancel = true
            }
            for (arguments in listOf(mapOf("scope" to "selected_courses"),
                mapOf("scope" to "all_data", "selectedCourseIds" to listOf("a")),
                mapOf("scope" to "week_timetable", "selectedCourseIds" to listOf("a")),
                mapOf("scope" to "selected_course", "selectedCourseIds" to listOf("a", "b")))) {
                try {
                    provider.execute("transfer_export", arguments + ("destination" to "qr"), execution)
                    fail("Ambiguous scope/ID combination was accepted: $arguments")
                } catch (_: IllegalArgumentException) { }
            }
        } finally { application.directory.deleteRecursively() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun restoreAsNewQueriesTheImportedProfileAndUndoesFromTheNextPhoneRequest() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val application = AiRuntimeIntegrationTest.TestApplication()
        try {
            val date = LocalDate.of(2027, 1, 1)
            val source = TimetableRepository(TimetableStore(InMemoryKeyValueStore()))
            val course = Course("incoming", "Imported", teacher = "", location = "", dayOfWeek = 1,
                startSection = 1, endSection = 1, startTime = "08:00", endTime = "08:45")
            source.addCourse(course)
            val scheme = source.createTimeScheme("Lab", listOf(SectionTime("10:00", "10:45")))
            source.updateScheduleDateRules(listOf(ScheduleDateRule("date", "Lab", scheme.id, "2027-01-01", "2027-01-02")))
            source.updateLocationTimeGroups(listOf(LocationTimeGroup("group", "Lab", scheme.id)))
            val packet = DataTransferPackageLogic.build(source.snapshot,
                TransferPackageRequest(TransferScope.CURRENT_TIMETABLE, TransferChannel.QR, "incoming", date.atStartOfDay())) as TransferPackageResult.Success
            val confirmations = mutableListOf<AiUserActionRequest>()
            val host = object : AiHostActions {
                override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                    when (request.kind) {
                        AiUserActionKind.PICK_FILE -> requireNotNull(AiQrTransferSession.find(request.id)).received = packet.json.toByteArray()
                        AiUserActionKind.CONFIRM -> confirmations += request
                        else -> error(request.kind.name)
                    }
                    return appCompleted(emptyMap<String, String>())
                }
            }
            val timetableStore = TimetableStore(InMemoryKeyValueStore())
            val repository = TimetableRepository(timetableStore)
            repository.addCourse(course.copy(id = "local", name = "Original"))
            repository.reload()
            val profilesBefore = timetableStore.loadProfiles().profiles
            val original = requireNotNull(repository.snapshot.activeProfileId)
            val bindings = AiOperationBindings(application, repository, host, assistantSession, this)
            val facts = mutableListOf<AiOperationFact>()
            val activations = mutableListOf<String?>()
            val execution = AiExecutionContext("restore", original, date, recordResult = { facts += it },
                onProfileActivated = { activations += it })
            val restored = bindings.execute("transfer_restore", mapOf("source" to "qr", "mode" to "new",
                "includeSharedRules" to true), execution) as AiOperationResult.Completed
            val imported = requireNotNull(repository.snapshot.activeProfileId)
            assertNotEquals(original, imported)
            assertEquals(imported, facts.single().profileId)
            assertEquals(false, (MiniJson.parse(confirmations.single().payloadJson) as Map<*, *>)["sharedRulesIncluded"])
            assertTrue(repository.snapshot.scheduleDateRules.isEmpty())
            assertTrue(repository.snapshot.locationTimeGroups.isEmpty())
            val query = bindings.execute("timetable_query", mapOf("action" to "query_courses"),
                execution.copy(profileId = activations.single(), operationId = "query")) as AiOperationResult.Completed
            val courses = (MiniJson.parse(query.text) as Map<*, *>)["result"] as List<*>
            assertEquals("incoming", (courses.single() as Map<*, *>)["id"])

            val receipt = MiniJson.parse(restored.text) as Map<*, *>
            assertEquals(imported, receipt["profileId"])
            val undo = receipt["undo"] as Map<*, *>
            assertEquals(imported, undo["profileId"])
            val next = execution.copy(requestId = "undo", operationId = "undo", profileId = repository.snapshot.activeProfileId)
            val undone = bindings.execute("transfer_undo", MiniJson.encode(undo["arguments"]), next) as AiOperationResult.Completed
            assertEquals(original, (MiniJson.parse(undone.text) as Map<*, *>)["profileId"])
            assertEquals(original, facts.last().profileId)
            assertEquals(listOf(imported, original), activations)
            repository.reload()
            assertEquals(original, repository.snapshot.activeProfileId)
            assertEquals(listOf(original), repository.snapshot.profiles.map { it.id })
            assertEquals("local", repository.snapshot.courses.single().id)
            assertEquals(profilesBefore, timetableStore.loadProfiles().profiles)
        } finally { Dispatchers.resetMain(); application.directory.deleteRecursively() }
    }

    @Test fun realReportApiKeepsUploadedUrlCredentialsAndKnownVersusUnknownIssueResult() {
        val application = AiRuntimeIntegrationTest.TestApplication()
        val bundle = ProblemReportBundle.build(ReportRecording.recent("message=report", 10, 20),
            ReportEnvironment("test", "Phone", 36), TimetableSettingsModel(), TimetableSettings())
        val description = requireNotNull(GitHubIssueDescription.fromInput("Report", "Actual", "Steps", "Expected"))
        val gist = "https://gist.github.com/alice/report"
        try {
            for (response in listOf(
                QingyuHttp.HttpResult(status = 403, failure = "http_status"),
                QingyuHttp.HttpResult(failure = "network"),
                QingyuHttp.HttpResult(status = 201, body = """{"html_url":"https://github.com/Mutx163/mikcb/issues/42"}"""),
            )) {
                val commits = AiOperationCommitState()
                val session = AiProblemReportSession(bundle, false, false, AiExecutionContext("report", null, LocalDate.of(2027, 1, 1)), commits)
                assertTrue(GitHubTokenStore.save(application, "local-test-token", "alice", session.progress))
                assertEquals("local-test-token", GitHubTokenStore.token(application))
                val calls = mutableListOf<String>()
                val result = GitHubIssueApi.submitReport(application, bundle, description, null, progress = session.progress, send = { request ->
                    calls += request.url
                    assertEquals("POST", request.method)
                    if (request.url.endsWith("/gists")) return@submitReport QingyuHttp.HttpResult(status = 201, body = """{"html_url":"$gist"}""")
                    val beforeResponse = MiniJson.parse(requireNotNull(commits.committed).text) as Map<*, *>
                    assertEquals(gist, beforeResponse["attachmentUrl"])
                    assertEquals(true, beforeResponse["issueSubmitStarted"])
                    assertNull(beforeResponse["issueSubmitted"])
                    if (response.status == null) {
                        session.finished(AiOperationResult.Cancelled("report_closed"))
                        val closed = MiniJson.parse(requireNotNull(commits.committed).text) as Map<*, *>
                        assertEquals("cancelled", closed["flowStatus"])
                        assertEquals(gist, closed["attachmentUrl"])
                        assertNull(closed["issueSubmitted"])
                        assertEquals(true, closed["credentialBound"])
                    }
                    response
                })
                assertEquals(2, calls.size)
                session.finished(if (result is GitHubIssueApi.SubmitResult.Success) AiOperationResult.Completed("done") else AiOperationResult.Failed("submit_failed", "failed"))
                val facts = MiniJson.parse(requireNotNull(commits.committed).text) as Map<*, *>
                assertEquals(gist, facts["attachmentUrl"])
                assertEquals(listOf(gist), facts["attachmentUrls"])
                assertEquals(true, facts["credentialBound"])
                assertEquals("alice", facts["login"])
                assertEquals(when { response.status == 403 -> false; response.failure != null -> null; else -> true }, facts["issueSubmitted"])
                if (response.status == 403) {
                    assertEquals(403L, facts["submitStatusCode"])
                    assertEquals("unauthorized", facts["submitReason"])
                }
            }
        } finally { application.directory.deleteRecursively() }
    }

    private val definition = appTool("diagnostics_set_reporting", "Reporting", true, mapOf("enabled" to "boolean"), listOf("enabled"))
    @Test fun falseRemainsFalseAtTheToolBoundary() {
        assertEquals(false, appArguments(mapOf("enabled" to false), definition)["enabled"])
    }
    @Test fun mistypedBooleanCannotBeIgnoredAsAnOptionalDefault() {
        assertThrows(IllegalArgumentException::class.java) { appArguments(mapOf("enabled" to "false"), definition) }
    }
    @Test fun hiddenTargetCannotOverrideTheAuthorizedContext() {
        assertThrows(IllegalArgumentException::class.java) { appArguments(mapOf("enabled" to true, "profileId" to "other"), definition) }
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
