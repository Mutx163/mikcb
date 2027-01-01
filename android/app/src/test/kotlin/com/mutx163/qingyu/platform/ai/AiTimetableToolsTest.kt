package com.mutx163.qingyu.platform.ai

import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.*
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.import.*
import com.mutx163.qingyu.pages.import.warehouse.*
import java.time.LocalDate
import kotlin.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class AiTimetableToolsTest {
    private val date = LocalDate.of(2027, 1, 4)
    private fun context(repo: TimetableRepository, request: String = "request") = AiExecutionContext(request, repo.snapshot.activeProfileId, date)
    private fun run(executionContext: CoroutineContext = EmptyCoroutineContext, block: suspend () -> AiOperationResult): AiOperationResult {
        var value: Result<AiOperationResult>? = null
        block.startCoroutine(object : Continuation<AiOperationResult> {
            override val context = executionContext
            override fun resumeWith(result: Result<AiOperationResult>) { value = result }
        })
        return requireNotNull(value).getOrThrow()
    }
    private val approve = object : AiHostActions {
        override suspend fun perform(request: AiUserActionRequest) = AiOperationResult.Completed("confirmed")
    }
    private fun repo() = TimetableRepository(TimetableStore(InMemoryKeyValueStore())).apply {
        updateSettings(snapshot.settings.copy(semesterStartDate = date.atStartOfDay()))
    }

    @Test fun warehouseDetailsAndCopyUseTheLoadedSchoolScriptAddress() {
        val repo = repo()
        val fetch = object : WarehouseFetch {
            override fun get(url: String) = when {
                url.endsWith("index/root_index.yaml") -> WarehouseHttpResponse(200, "schools:\n  - id: school\n    name: School\n    resource_folder: demo")
                url.endsWith("resources/demo/adapters.yaml") -> WarehouseHttpResponse(200, "adapters:\n  - adapter_id: adapter\n    adapter_name: Adapter\n    asset_js_path: a.js\n    import_url: https://school.example/login")
                else -> WarehouseHttpResponse(404, "")
            }
        }
        var copied = ""
        val host = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                copied = (MiniJson.parse(request.payloadJson) as Map<*, *>)["text"] as String
                return AiOperationResult.Completed("copied")
            }
        }
        val tools = AiWarehouseTools(fetch, host) { WarehouseFetchOptions(mirrorUrlPrefix = null) }
        val args = mapOf("action" to "detail", "schoolId" to "school", "adapterId" to "adapter")
        val detail = run { tools.execute("timetable_warehouse_catalog", MiniJson.encode(args), context(repo)) } as AiOperationResult.Completed
        val row = (MiniJson.parse(detail.text) as List<*>).single() as Map<*, *>
        assertEquals("resources/demo/a.js", row["scriptPath"])
        assertTrue((row["scriptUrl"] as String).endsWith("/resources/demo/a.js"))
        run { tools.execute("timetable_warehouse_catalog", MiniJson.encode(args + mapOf("action" to "copy_script_url")), context(repo)) }
        assertEquals(row["scriptUrl"], copied)
    }

    @Test fun readActionsRequireOnlyTheirOwnDataPermission() {
        val repo = repo()
        val providers = listOf(AiCourseTools(repo, AiChanges(repo, { it }, { it }), approve),
            AiProfileTools(repo, approve), AiTimeSchemeTools(repo, approve), AiImportTools(repo, InMemoryKeyValueStore(), approve))
        val definitions = providers.flatMap { it.definitions(context(repo)) }.associateBy { it.name }
        assertEquals(setOf(AiDataPermission.READ_TIMETABLE), definitions.getValue("timetable_query").accessFor(mapOf("action" to "query_courses")).permissions)
        assertEquals(setOf(AiDataPermission.READ_SETTINGS), definitions.getValue("timetable_query").accessFor(mapOf("action" to "query_settings")).permissions)
        assertFalse(definitions.getValue("timetable_auto_refresh").accessFor(mapOf("action" to "get")).mutating)
        assertFalse(definitions.getValue("timetable_time_scheme").accessFor(mapOf("action" to "list")).mutating)
    }

    @Test fun revokeWhileConfirmingPreventsRealCourseSave() {
        val repo = repo()
        var allowed = true
        val host = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                allowed = false
                return AiOperationResult.Completed("confirmed")
            }
        }
        val ctx = context(repo).copy(authorize = { when (allowed) { true -> null; false -> AiOperationResult.Failed("revoked", "revoked") } })
        val result = run { AiCourseTools(repo, AiChanges(repo, { it }, { it }), host).execute("timetable_change",
            """{"action":"add_course","name":"Math","dayOfWeek":1,"startSection":1,"weeks":[1]}""", ctx) }
        assertTrue(result is AiOperationResult.Failed)
        assertTrue(repo.snapshot.courses.isEmpty())
    }

    @Test fun invalidColorGroupDoesNotPartiallySaveEnabled() {
        val repo = repo()
        val store = InMemoryKeyValueStore()
        val before = ImportRandomColorStore(store).snapshot()
        assertThrows(IllegalArgumentException::class.java) { run { AiImportTools(repo, store, approve).execute("timetable_import_colors",
            MiniJson.encode(mapOf("enabled" to !before.enabled, "groupId" to "missing")), context(repo)) } }
        assertEquals(before, ImportRandomColorStore(store).snapshot())
    }

    @Test fun importChecksAuthorizationAtTheActualConfirmation() {
        val repo = repo()
        var allowed = true
        val host = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                val session = requireNotNull(AiImportSessions.find(request.id))
                allowed = false
                val event = requireNotNull(session.file).draft.withStartDate(date).confirmation()!!
                assertTrue(session.confirmation.confirm(event) is ImportConfirmation.Result.Rejected)
                return AiOperationResult.Cancelled("revoked")
            }
        }
        val ctx = context(repo).copy(operationId = "import-1", authorize = {
            when (allowed) { true -> null; false -> AiOperationResult.Failed("revoked", "revoked") }
        })
        val args = MiniJson.encode(mapOf("source" to "spreadsheet", "text" to "课程名称,星期,开始节数,结束节数,周数\nPhysics,1,1,2,1-2"))
        run { AiImportTools(repo, InMemoryKeyValueStore(), host).execute("timetable_import", args, ctx) }
        repo.reload()
        assertTrue(repo.snapshot.courses.isEmpty())
        assertNull(AiImportSessions.find("import-1:import"))
    }

    @Test fun attachmentRecognitionAndCorrectionUseTheSameNewTargetConfirmation() {
        val repo = repo()
        val originalId = repo.snapshot.activeProfileId
        val host = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                val session = requireNotNull(AiImportSessions.find(request.id))
                val original = session.confirmation
                assertTrue(AiImportSessions.recognize(request.id, """{"schema":"mikcb_ai_import_v1","courses":[{"name":"Wrong","dayOfWeek":2,"startSection":1,"endSection":2,"customWeeks":[1,2]}]}"""))
                assertSame(original, session.confirmation)
                val draft = requireNotNull(session.file).draft.withStartDate(date)
                val course = draft.calendar.originalCourses.single()
                val corrected = draft.replaceCourse(course.id, listOf(course.copy(name = "Corrected", teacher = "Teacher")))
                assertTrue(original.confirm(requireNotNull(corrected.confirmation())) is ImportConfirmation.Result.Applied)
                return AiOperationResult.Completed("saved")
            }
        }
        val result = run { AiImportTools(repo, InMemoryKeyValueStore(), host).execute("timetable_import",
            """{"source":"image","newProfileName":"Recognized"}""", context(repo).copy(operationId = "image-1")) }
        assertTrue(result is AiOperationResult.Completed)
        repo.reload()
        assertNotEquals(originalId, repo.snapshot.activeProfileId)
        assertEquals("Corrected", repo.snapshot.courses.single().name)
        assertEquals("Teacher", repo.snapshot.courses.single().teacher)
        assertFalse(AiImportSessions.recognize("image-1:import", "late"))
    }

    @Test fun courseProviderConfirmsThenWritesAndRejectsChangedProfile() {
        val repo = repo()
        val tools = AiCourseTools(repo, AiChanges(repo, { it }, { it }), approve)
        val result = run { tools.execute("timetable_change", """{"action":"add_course","name":"Math","dayOfWeek":1,"startSection":1,"weeks":[1,2]}""", context(repo)) }
        assertTrue(result is AiOperationResult.Completed)
        assertEquals("Math", repo.snapshot.courses.single().name)
        val wrong = AiExecutionContext("wrong", "another", date)
        assertTrue(run { tools.execute("timetable_query", """{"action":"query_courses"}""", wrong) } is AiOperationResult.Failed)
    }

    @Test fun clearCoursesUsesRealControllerAndKeepsManualTaskAndExam() {
        val repo = repo()
        val course = Course("c", "Math", teacher = "", location = "", dayOfWeek = 1, startSection = 1, endSection = 1, startTime = "08:00", endTime = "08:45")
        repo.addCourse(course)
        repo.replaceActiveProfileContent(courses = repo.snapshot.courses, tasks = listOf(CourseTask("manual", "Manual", createdAt = date.atStartOfDay(), updatedAt = date.atStartOfDay())),
            exams = listOf(Exam("e", "c", "Exam", date.atStartOfDay(), "18:00", "19:00", createdAt = date.atStartOfDay(), updatedAt = date.atStartOfDay())))
        val tools = AiProfileTools(repo, approve)
        assertTrue(run { tools.execute("timetable_profile", """{"action":"clear_courses"}""", context(repo)) } is AiOperationResult.Completed)
        repo.reload()
        val stored = AiCalendar.profile(repo.snapshot)
        assertTrue(stored.courses.isEmpty())
        assertEquals("manual", stored.tasks.single().id)
        assertEquals("e", stored.exams.single().id)
    }

    @Test fun profileWaitingConfirmationCannotWriteAfterManualChange() {
        val repo = repo()
        repo.addCourse(Course("c", "Math", teacher = "", location = "", dayOfWeek = 1, startSection = 1, endSection = 1, startTime = "08:00", endTime = "08:45"))
        val host = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                repo.updateSettings(repo.snapshot.settings.copy(semesterWeekCount = 16))
                return AiOperationResult.Completed("confirmed")
            }
        }
        assertTrue(run { AiProfileTools(repo, host).execute("timetable_profile", """{"action":"clear_courses"}""", context(repo)) } is AiOperationResult.Failed)
        assertEquals(1, repo.snapshot.courses.size)
    }

    @Test fun quickGeneratePersistsAndReferencedSchemeCannotBeDeleted() {
        val repo = repo()
        val tools = AiTimeSchemeTools(repo, approve)
        assertTrue(run { tools.execute("timetable_time_scheme", """{"action":"create","name":"Quick","quick":{"morningCount":2,"afternoonCount":0,"eveningCount":0,"morningStartTime":"09:00","classDurationMinutes":45,"breakDurationMinutes":10}}""", context(repo)) } is AiOperationResult.Completed)
        val scheme = repo.snapshot.timeSchemes.last()
        assertEquals(2, scheme.sections.size)
        assertEquals("09:55", scheme.sections.last().startTime)
        val apply = MiniJson.encode(mapOf("action" to "apply", "id" to scheme.id))
        assertTrue(run { tools.execute("timetable_time_scheme", apply, context(repo)) } is AiOperationResult.Completed)
        assertTrue(run { tools.execute("timetable_time_scheme", MiniJson.encode(mapOf("action" to "delete", "id" to scheme.id)), context(repo)) } is AiOperationResult.Failed)
    }

    @Test fun importCannotTreatNavigationAsSuccessAndClosesOriginalSession() {
        val repo = repo()
        val tools = AiImportTools(repo, InMemoryKeyValueStore(), approve)
        val result = run { tools.execute("timetable_import", """{"source":"ics"}""", context(repo)) }
        assertTrue(result is AiOperationResult.Failed)
        assertNull(AiImportSessions.find("request"))
        assertTrue(repo.snapshot.courses.isEmpty())
    }

    @Test fun importCsvUsesOriginalReviewAndReportsActualSavedCount() {
        val repo = repo()
        for (week in listOf(1, 2)) repo.addCourse(Course("local-$week", "Physics", teacher = "Old", location = "Old",
            dayOfWeek = 1, startSection = 1, endSection = 2, startTime = "08:00", endTime = "09:40", customWeeks = listOf(week)))
        val host = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                val session = requireNotNull(AiImportSessions.find(request.id))
                val draft = requireNotNull(session.file).draft
                val event = requireNotNull(draft.withStartDate(date).confirmation())
                assertTrue(session.confirmation.confirm(event) is ImportConfirmation.Result.Applied)
                return AiOperationResult.Completed("""{"autoRefreshBound":false}""")
            }
        }
        val args = MiniJson.encode(mapOf("source" to "spreadsheet", "text" to "课程名称,星期,开始节数,结束节数,老师,地点,周数\nPhysics,1,1,2,T,A,1-2"))
        val result = run { AiImportTools(repo, InMemoryKeyValueStore(), host).execute("timetable_import", args, context(repo)) }
        assertTrue(result is AiOperationResult.Completed)
        repo.reload()
        assertEquals(setOf("local-1", "local-2"), repo.snapshot.courses.map { it.id }.toSet())
        assertTrue(repo.snapshot.courses.all { it.teacher == "T" && it.location == "A" })
        val receipt = MiniJson.parse((result as AiOperationResult.Completed).text) as Map<*, *>
        assertEquals(2L, receipt["importedCount"])
        assertEquals(false, receipt["autoRefreshBound"])
    }

    @Test fun importFinalAndCancelledResultsKeepRealMacroAndBindingFacts() {
        for (cancel in listOf(false, true)) {
            val repo = repo()
            val store = InMemoryKeyValueStore()
            val commits = AiOperationCommitState()
            val host = object : AiHostActions {
                override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                    val imported = requireNotNull(AiImportSessions.find(request.id))
                    val event = requireNotNull(requireNotNull(imported.file).draft.withStartDate(date).confirmation())
                    assertTrue(imported.confirmation.confirm(event) is ImportConfirmation.Result.Applied)
                    val steps = WarehouseMacroRecordingConverter.convert(listOf(mapOf(
                        "eventType" to "input", "selector" to "#account", "timestamp" to 0, "value" to "student", "fieldType" to "username")))
                    WarehouseMacroStore(store).saveMacro(WarehouseMacroRecord("school", "adapter", "School", "Adapter",
                        "https://school.example/login", "demo", "a.js", steps, createdAt = date.atStartOfDay(), updatedAt = date.atStartOfDay()))
                    request.recordCommitted!!.invoke(AiOperationResult.Completed("""{"macroStatus":"saved","macroSaved":true}"""))
                    val binding = WarehouseCheckBinding(repo.snapshot.activeProfileId!!, repo.snapshot.semesterStartEpochDay!!,
                        "school", "adapter", "https://school.example/courses")
                    WarehouseBoundCourseCheckStore(store).bind(binding)
                    request.recordCommitted.invoke(AiOperationResult.Completed("""{"bindingStatus":"saved","autoRefreshBound":true}"""))
                    if (cancel) return AiOperationResult.Cancelled("stop after saves")
                    return AiOperationResult.Completed("""{"autoRefreshBound":true}""")
                }
            }
            val args = MiniJson.encode(mapOf("source" to "spreadsheet", "text" to "课程名称,星期,开始节数,结束节数,老师,地点,周数\nPhysics,1,1,2,T,A,1-2"))
            val result = run(commits) { AiImportTools(repo, store, host).execute("timetable_import", args, context(repo)) } as AiOperationResult.Completed
            assertEquals(result, commits.committed)
            val facts = MiniJson.parse(result.text) as Map<*, *>
            assertEquals("saved", facts["courseStatus"])
            assertEquals("saved", facts["macroStatus"])
            assertEquals("saved", facts["bindingStatus"])
            assertEquals(true, facts["macroSaved"])
            assertEquals(true, facts["autoRefreshBound"])
            assertEquals(1L, facts["importedCount"])
            repo.reload()
            assertEquals("Physics", repo.snapshot.courses.single().name)
            assertEquals("student", WarehouseMacroStore(store).getMacro("school", "adapter")!!.steps.single().value)
            assertEquals(repo.snapshot.activeProfileId, WarehouseBoundCourseCheckStore(store).binding(repo.snapshot)?.profileId)
        }
    }

    @Test fun operationAuthorizationGuardsPrivatePreviewAndRechecksUndoAfterConfirmation() {
        val repo = repo()
        val changes = AiChanges(repo, { it }, { it })
        val proposal = changes.prepare(AiCommand("add_task", name = "Private task"), date)
        var allowed = false
        var revokeOnConfirm = true
        var confirmations = 0
        var checks = 0
        val host = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                confirmations += 1
                if (revokeOnConfirm) allowed = false
                return AiOperationResult.Completed("confirmed")
            }
        }
        val tools = AiCourseTools(repo, changes, host)
        val ctx = context(repo).copy(authorizeOperation = { impact ->
            checks += 1
            assertEquals(setOf(repo.snapshot.activeProfileId), impact.profileIds)
            if (allowed) null else AiOperationResult.Failed("ai_forbidden", "ai_forbidden")
        })
        val status = MiniJson.encode(mapOf("action" to "status", "id" to proposal.id))
        assertEquals("ai_forbidden", (run { tools.execute("timetable_operation", status, ctx) } as AiOperationResult.Failed).code)
        assertEquals(0, confirmations)
        changes.apply(proposal.id)
        allowed = true
        val undo = MiniJson.encode(mapOf("action" to "undo", "id" to proposal.id))
        assertEquals("ai_forbidden", (run { tools.execute("timetable_operation", undo, ctx) } as AiOperationResult.Failed).code)
        repo.reload()
        assertEquals("Private task", AiCalendar.profile(repo.snapshot).tasks.single().title)
        assertEquals(3, checks)
        allowed = true
        revokeOnConfirm = false
        assertTrue(run { tools.execute("timetable_operation", undo, ctx) } is AiOperationResult.Completed)
        repo.reload()
        assertTrue(AiCalendar.profile(repo.snapshot).tasks.isEmpty())
        assertEquals(2, confirmations)
    }

    @Test fun refreshSettingsUseExistingStoreAndExplicitValuesAreStable() {
        val repo = repo()
        val store = InMemoryKeyValueStore()
        val tools = AiImportTools(repo, store, approve)
        repeat(2) { run { tools.execute("timetable_auto_refresh", """{"action":"set","enabled":false,"mode":"dailyAt","dailyMinuteOfDay":480}""", context(repo)) } }
        val saved = CourseAutoRefreshStore(store).load()
        assertFalse(saved.enabled)
        assertEquals(CourseAutoRefreshMode.DAILY_AT, saved.mode)
        assertEquals(480, saved.dailyMinuteOfDay)
        val binding = com.mutx163.qingyu.pages.import.warehouse.WarehouseCheckBinding(
            requireNotNull(repo.snapshot.activeProfileId), requireNotNull(repo.snapshot.semesterStartEpochDay),
            "school", "adapter", "https://school.example/schedule")
        val checks = com.mutx163.qingyu.pages.import.warehouse.WarehouseBoundCourseCheckStore(store)
        checks.bind(binding)
        CourseAutoRefreshStore(store).recordSuccess(date.minusDays(10).atStartOfDay())
        checks.recordSuccess(binding, date.atTime(9, 0))
        checks.recordAttempt(binding, date.atTime(10, 0))
        val incoming = Course("incoming", "Review", teacher = "", location = "", dayOfWeek = 1,
            startSection = 1, endSection = 1, startTime = "08:00", endTime = "08:45", customWeeks = listOf(1))
        val review = com.mutx163.qingyu.transfer.SchoolCourseUpdate(repo.snapshot, emptyList(), listOf(incoming))
        assertTrue(checks.saveDraft(binding, review))
        val response = run { tools.execute("timetable_auto_refresh", """{"action":"get"}""", context(repo)) } as AiOperationResult.Completed
        val state = MiniJson.parse(response.text) as Map<*, *>
        assertEquals("2027-01-04T09:00", state["lastSuccess"])
        assertEquals("2027-01-04T10:00", state["lastAttempt"])
        assertEquals(0L, state["pendingChanges"])
        assertEquals(1L, state["pendingReview"])
        checks.ignore(review)
        assertFalse(checks.saveDraft(binding, review))
        assertNull(checks.draft(repo.snapshot))
    }

    @Test fun formGenerationUsesTheActualCourseFormRules() {
        val repo = repo()
        val tools = AiCourseTools(repo, AiChanges(repo, { it }, { it }), approve)
        val short = run { tools.execute("timetable_course_form", """{"action":"short_name","name":"😀Physics"}""", context(repo)) } as AiOperationResult.Completed
        assertEquals("😀P", (MiniJson.parse(short.text) as Map<*, *>)["shortName"])
        val weeks = run { tools.execute("timetable_course_form", """{"action":"weeks","startWeek":1,"endWeek":6,"parity":"even"}""", context(repo)) } as AiOperationResult.Completed
        assertEquals(listOf(2L,4L,6L), (MiniJson.parse(weeks.text) as Map<*, *>)["weeks"])
        assertTrue(repo.snapshot.courses.isEmpty())
    }

    @Test fun editedConfirmationRepreparesAndRequiresSecondApproval() {
        val repo = repo()
        var confirmations = 0
        val host = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                confirmations++
                val payload = MiniJson.parse(request.payloadJson) as Map<*, *>
                assertNotNull(payload["command"])
                assertTrue(repo.snapshot.courses.isEmpty())
                if (confirmations == 1) return AiOperationResult.Completed("""{"editedCommand":{"action":"add_course","name":"Edited","dayOfWeek":2,"startSection":1,"weeks":[1]}}""")
                return AiOperationResult.Completed("confirmed")
            }
        }
        val tools = AiCourseTools(repo, AiChanges(repo, { it }, { it }), host)
        assertTrue(run { tools.execute("timetable_change", """{"action":"add_course","name":"Original","dayOfWeek":1,"startSection":1,"weeks":[1]}""", context(repo)) } is AiOperationResult.Completed)
        assertEquals(2, confirmations)
        assertEquals("Edited", repo.snapshot.courses.single().name)
        assertEquals(2, repo.snapshot.courses.single().dayOfWeek)
    }

    @Test fun editedConfirmationCannotUpgradeOriginalCommandToGlobalRules() {
        for (batch in listOf(false, true)) {
            val repo = repo()
            var confirmations = 0
            val host = object : AiHostActions {
                override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                    confirmations++
                    return AiOperationResult.Completed("""{"editedCommand":{"action":"propose_changes","changes":[{"action":"delete_date_rule","id":"rule"}]}}""")
                }
            }
            val add = mapOf("action" to "add_course", "name" to "Math", "dayOfWeek" to 1, "startSection" to 1, "weeks" to listOf(1))
            val original = when (batch) { true -> mapOf("action" to "propose_changes", "changes" to listOf(add)); false -> add }
            val ctx = context(repo).copy(arguments = original, authorize = { null })
            val result = run { AiCourseTools(repo, AiChanges(repo, { it }, { it }), host).execute("timetable_change", MiniJson.encode(original), ctx) }
            assertEquals("ai_forbidden", (result as AiOperationResult.Failed).code)
            assertEquals(1, confirmations)
            assertTrue(repo.snapshot.courses.isEmpty())
        }
    }

    @Test fun locationRematchReleasesManualOverrideAndCanBeUndone() {
        val repo = repo()
        val original = repo.createTimeScheme("Original", listOf(SectionTime("08:00", "08:45")))
        val matched = repo.createTimeScheme("Matched", listOf(SectionTime("10:00", "10:45")))
        repo.addCourse(Course("c", "Math", teacher = "", location = "A101", dayOfWeek = 1, startSection = 1, endSection = 1,
            startTime = "08:00", endTime = "08:45", customWeeks = listOf(1), timeSchemeIdOverride = original.id))
        repo.updateLocationTimeGroups(listOf(LocationTimeGroup("g", "A", matched.id, keywords = listOf(LocationKeyword("A")))))
        val changes = AiChanges(repo, { it }, { it })
        val result = run { AiTimeSchemeTools(repo, approve, changes).execute("timetable_time_scheme", """{"action":"apply_location_rules"}""", context(repo)) } as AiOperationResult.Completed
        assertNull(repo.snapshot.courses.single().timeSchemeIdOverride)
        assertEquals("10:00", repo.snapshot.courses.single().startTime)
        changes.undo((MiniJson.parse(result.text) as Map<*, *>)["id"] as String)
        assertEquals(original.id, repo.snapshot.courses.single().timeSchemeIdOverride)
    }
    @Test fun warehouseDebugSaveEditsOriginalRecordAndRechecksAuthorization() {
        val repo = repo()
        val store = InMemoryKeyValueStore()
        val tools = AiImportTools(repo, store, approve)
        val created = run { tools.execute("timetable_warehouse_records", """{"action":"save_debug","name":"A","script":"return [];","url":"https://school.example/schedule"}""", context(repo)) } as AiOperationResult.Completed
        val id = (MiniJson.parse(created.text) as Map<*, *>)["id"] as String
        run { tools.execute("timetable_warehouse_records", MiniJson.encode(mapOf("action" to "save_debug", "id" to id, "name" to "B")), context(repo)) }
        val saved = com.mutx163.qingyu.pages.import.warehouse.WarehouseCustomDebugStore(store).load().single()
        assertEquals("B", saved.name)
        assertEquals("return [];", saved.script)
        var allowed = true
        val host = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest): AiOperationResult { allowed = false; return AiOperationResult.Completed("confirmed") }
        }
        val result = run { AiImportTools(repo, store, host).execute("timetable_warehouse_records",
            MiniJson.encode(mapOf("action" to "save_debug", "id" to id, "name" to "Denied")),
            context(repo).copy(authorize = { when (allowed) { true -> null; false -> AiOperationResult.Failed("revoked", "revoked") } })) }
        assertTrue(result is AiOperationResult.Failed)
        assertEquals("B", com.mutx163.qingyu.pages.import.warehouse.WarehouseCustomDebugStore(store).load().single().name)
    }

    @Test fun colorsReportPartialPersistenceWhenTheActualStoreFails() {
        val repo = repo()
        val actual = InMemoryKeyValueStore()
        val store = object : KeyValueStore by actual {
            override fun putString(key: String, value: String) {
                if (key == ImportRandomColorStore.KEY_GROUP) throw java.io.IOException("disk")
                actual.putString(key, value)
            }
        }
        val result = run { AiImportTools(repo, store, approve).execute("timetable_import_colors",
            """{"action":"set","enabled":false,"groupId":"all"}""", context(repo)) } as AiOperationResult.Completed
        val fields = MiniJson.parse(result.text) as Map<*, *>
        assertEquals("save_failed", fields["status"])
        assertEquals(listOf("enabled"), fields["savedFields"])
        assertEquals("groupId", fields["failedField"])
        assertFalse(ImportRandomColorStore(actual).isEnabled())
    }

}
