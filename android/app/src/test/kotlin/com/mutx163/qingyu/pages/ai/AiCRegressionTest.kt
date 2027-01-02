package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.*
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import com.mutx163.qingyu.share.LanEditSession
import com.mutx163.qingyu.transfer.lan.LanEditHttpRequest
import org.junit.Assert.*
import org.junit.Test

class AiCRegressionTest {
    @Test fun legacyAdminApplyKeepsOwnerWhenCancellationArrivesDuringApproval() {
        val repo = repo()
        val changes = AiChanges(repo, { it }, { it })
        val session = LanEditSession.forTest("123456", "admin", 1000L, 1000L, clockMillis = { 1000L })
        val approving = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val adminChecks = ThreadLocal.withInitial { 0 }
        AiAgentController(repo, session, changes, clock = {
            // 管理端先清理过期连接，再在确认写入前检查授权。
            if (adminChecks.get() == 1) {
                approving.countDown()
                check(resume.await(5, TimeUnit.SECONDS))
            }
            if (adminChecks.get() > 0) adminChecks.set(adminChecks.get() - 1)
            1000L
        }).use { controller ->
            fun post(path: String, token: String, data: Map<String, Any?>): Map<*, *> {
                val url = "/api/agent/v1/$path"
                val response = controller.route(LanEditHttpRequest("POST", url, url, emptyMap(),
                    mapOf("host" to "192.168.1.2:8080", "authorization" to "Bearer $token", "content-type" to "application/json"),
                    MiniJson.encode(data), "192.168.1.3"))!!
                return MiniJson.parse(response.body.toString(Charsets.UTF_8)) as Map<*, *>
            }
            val grant = post("manage/connections", "admin", mapOf("mode" to "direct"))
            controller.approve(grant["id"] as String)
            val token = grant["token"] as String
            val proposal = post("proposals", token, mapOf("changes" to listOf(
                mapOf("action" to "update_course", "id" to "c", "location" to "B"))))
            val args = mapOf("id" to proposal["id"])
            fun execute(name: String) = post("execute", token, mapOf("name" to name, "arguments" to args))["status"]
            val apply = FutureTask {
                adminChecks.set(2)
                post("manage/apply", "admin", args)["status"]
            }
            Thread(apply).start()
            assertTrue(approving.await(5, TimeUnit.SECONDS))
            val cancel = FutureTask { execute("cancel_proposal") }
            val client = Thread(cancel).apply { start() }
            try {
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
                while (!cancel.isDone && client.state != Thread.State.BLOCKED && System.nanoTime() < deadline) Thread.yield()
            } finally {
                resume.countDown()
            }
            assertEquals("applied", apply.get(5, TimeUnit.SECONDS))
            assertEquals("applied", cancel.get(5, TimeUnit.SECONDS))
            assertEquals("applied", execute("get_operation_result"))
            assertEquals("undone", execute("propose_undo"))
            assertEquals("A", repo.snapshot.courses.single().location)
        }
    }

    @Test fun legacyPreviewReplacementCancellationAndAppliedRetryKeepTheirFacts() {
        val repo = repo()
        val changes = AiChanges(repo, { it }, { it })
        val session = LanEditSession.forTest("123456", "admin", 1000L, 1000L, clockMillis = { 1000L })
        AiAgentController(repo, session, changes, clock = { 1000L }).use { controller ->
            fun request(path: String, token: String, data: Map<String, Any?>) = controller.route(LanEditHttpRequest(
                "POST", path, path, emptyMap(), mapOf("host" to "192.168.1.2:8080",
                    "authorization" to "Bearer $token", "content-type" to "application/json"),
                MiniJson.encode(data), "192.168.1.3"))!!
            val grant = MiniJson.parse(request("/api/agent/v1/manage/connections", "admin", mapOf("mode" to "direct")).body.toString(Charsets.UTF_8)) as Map<*, *>
            controller.approve(grant["id"] as String)
            val token = grant["token"] as String
            fun execute(name: String, args: Map<String, Any?>, success: Boolean = true, rest: Boolean = false): Map<*, *> {
                if (rest) {
                    val response = request("/api/agent/v1/execute", token, mapOf("name" to name, "arguments" to args))
                    assertEquals(response.body.toString(Charsets.UTF_8), 200, response.status)
                    return MiniJson.parse(response.body.toString(Charsets.UTF_8)) as Map<*, *>
                }
                val response = request("/mcp", token, mapOf("jsonrpc" to "2.0", "id" to 1,
                    "method" to "tools/call", "params" to mapOf("name" to name, "arguments" to args)))
                val result = (MiniJson.parse(response.body.toString(Charsets.UTF_8)) as Map<*, *>)["result"] as Map<*, *>
                assertEquals(result.toString(), !success, result["isError"])
                if (!success) return emptyMap<String, String>()
                return MiniJson.parse(((result["content"] as List<*>).single() as Map<*, *>)["text"] as String) as Map<*, *>
            }
            val original = execute("propose_changes", mapOf("changes" to listOf(
                mapOf("action" to "update_course", "id" to "c", "location" to "B"))), rest = true)
            val oldId = original["id"] as String
            execute("revise_proposal", mapOf("id" to oldId, "changes" to listOf(
                mapOf("action" to "delete_course", "id" to "missing"))), success = false)
            assertEquals("B", changes.proposal(oldId).after.courses.single().location)
            val replacement = execute("revise_proposal", mapOf("id" to oldId, "changes" to listOf(
                mapOf("action" to "update_course", "id" to "c", "location" to "C"))), rest = true)
            val id = replacement["id"] as String
            assertThrows(IllegalStateException::class.java) { changes.proposal(oldId) }
            repo.observe { throw IllegalStateException("refresh failed after commit") }.use {
                execute("apply_changes", mapOf("id" to id), success = false)
            }
            execute("revise_proposal", mapOf("id" to id, "changes" to listOf(
                mapOf("action" to "update_course", "id" to "c", "location" to "D"))), success = false)
            assertEquals("applied", execute("cancel_proposal", mapOf("id" to id))["status"])
            assertThrows(IllegalStateException::class.java) { changes.proposal(id) }
            execute("apply_changes", mapOf("id" to id))
            assertEquals("applied", execute("cancel_proposal", mapOf("id" to id))["status"])
            assertEquals("applied", execute("get_operation_result", mapOf("id" to id))["status"])
            execute("propose_undo", mapOf("id" to id))
            assertEquals("undone", execute("cancel_proposal", mapOf("id" to id))["status"])
            assertEquals("A", repo.snapshot.courses.single().location)
            val pending = execute("propose_changes", mapOf("changes" to listOf(
                mapOf("action" to "update_course", "id" to "c", "location" to "D"))))
            val pendingId = pending["id"] as String
            assertEquals("cancelled", execute("cancel_proposal", mapOf("id" to pendingId))["status"])
            assertThrows(IllegalStateException::class.java) { changes.proposal(pendingId) }
            val revoked = execute("propose_changes", mapOf("changes" to listOf(
                mapOf("action" to "update_course", "id" to "c", "location" to "E"))))
            controller.revoke(grant["id"] as String)
            assertThrows(IllegalStateException::class.java) { changes.proposal(revoked["id"] as String) }
        }
    }

    @Test fun receiptsExcludeUnchangedProfilesAcrossAccumulatedOperations() {
        val backing = InMemoryKeyValueStore()
        val repo = TimetableRepository(TimetableStore(backing))
        val profile = AiCalendar.profile(repo().snapshot)
        repo.replaceAllProfiles((1..8).map { profile.copy(id = "p$it", name = "Profile $it",
            courses = profile.courses.map { course -> course.copy(name = "Course $it") }) }, "p1")
        val changes = AiChanges(repo, { it }, { it })
        val ids = (1..3).map { index ->
            val proposal = changes.prepare(AiCommand("update_course", id = "c", location = "Room $index"), date)
            changes.apply(proposal.id)
            proposal.id
        }
        val receipt = repo.rawStoredJson("ai_operation:" + ids.last())!!
        for (id in ids.reversed()) AiChanges(repo, { it }, { it }).undo(id)
        repo.reload()
        assertFalse(receipt.contains("Profile 2"))
        assertEquals("A", repo.snapshot.courses.single().location)
        assertEquals(8, repo.snapshot.profiles.size)
        assertEquals(6, backing.rawSnapshot().keys.count { it.contains("ai_operation:") })
    }

    private val date = LocalDate.of(2027, 1, 4)
    private fun repo(weeks: List<Int> = listOf(1, 2), backing: InMemoryKeyValueStore = InMemoryKeyValueStore()) = TimetableRepository(TimetableStore(backing)).apply {
        updateSettings(snapshot.settings.copy(semesterStartDate = date.atStartOfDay()))
        addCourse(Course("c", "Math", teacher = "T", location = "A", dayOfWeek = 1,
            startSection = 1, endSection = 1, startTime = "08:00", endTime = "08:45", customWeeks = weeks,
            sessionNotes = mapOf(1 to CourseSessionNote(text = "old"))))
    }
    private fun exam() = Exam("e", "c", "Exam", date.atStartOfDay(), "18:00", "19:00",
        createdAt = date.atStartOfDay(), updatedAt = date.atStartOfDay())

    @Test fun publicReceiptsExcludeOtherProfilesAndKeepPrivateUndo() {
        val backing = InMemoryKeyValueStore()
        val repo = repo(backing = backing)
        val a = AiCalendar.profile(repo.snapshot)
        repo.replaceAllProfiles(listOf(a, a.copy(id = "private-b", name = "Private B",
            courses = a.courses.map { it.copy(name = "Secret course") })), a.id)
        val changes = AiChanges(repo, { "encrypted:$it" }, { it.removePrefix("encrypted:") })
        val proposal = changes.prepare(AiCommand("update_course", id = "c", location = "New room"), date)
        val impact = changes.operationImpact(proposal.id)
        assertEquals(setOf(a.id), impact.profileIds)
        assertTrue(impact.sharedDomains.isEmpty())
        val applied = changes.apply(proposal.id)
        assertEquals(impact, AiChanges(repo, { "encrypted:$it" }, { it.removePrefix("encrypted:") }).operationImpact(proposal.id))
        assertEquals(a.id, (MiniJson.parse(applied) as Map<*, *>)["profileId"])
        for (text in listOf(applied, changes.operation(proposal.id), changes.apply(proposal.id))) {
            assertFalse(text.contains("Secret course"))
            assertFalse(text.contains("private-b"))
            assertFalse(text.contains("beforeProfiles"))
        }
        assertTrue(repo.rawStoredJson("ai_operation:" + proposal.id)!!.startsWith("encrypted:"))
        val stored = MiniJson.parse(repo.rawStoredJson("ai_operation:" + proposal.id)!!.removePrefix("encrypted:")) as Map<*, *>
        backing.putString("ai_operation:" + proposal.id, "encrypted:" + MiniJson.encode(stored + mapOf(
            "beforeProfiles" to proposal.baseline.profiles.map(TimetableProfile::toJson),
            "afterProfiles" to proposal.afterProfiles.map(TimetableProfile::toJson))))
        val restarted = AiChanges(repo, { "encrypted:$it" }, { it.removePrefix("encrypted:") })
        assertEquals(impact, restarted.operationImpact(proposal.id))
        restarted.undo(proposal.id)
        assertEquals(impact, changes.operationImpact("undo:" + proposal.id))
        repo.reload()
        assertEquals("A", repo.snapshot.courses.single().location)
        assertEquals("Secret course", repo.snapshot.profiles.single { it.id == "private-b" }.courses.single().name)
    }

    @Test fun splittingHomeworkOccurrenceKeepsClaimedTaskWithoutDuplicates() {
        for (source in listOf(CourseTaskSource.MANUAL, CourseTaskSource.HOMEWORK_MARK)) {
            val repo = repo()
            val course = repo.snapshot.courses.single().copy(sessionNotes = mapOf(1 to CourseSessionNote("Assigned", true)))
            val task = CourseTask("claimed", "My own work", courseId = "c", sourceWeek = 1, source = source,
                isUserEdited = true, isCompleted = true, createdAt = date.atStartOfDay(), updatedAt = date.atStartOfDay())
            repo.replaceActiveProfileContent(listOf(course), listOf(task), emptyList())
            val changes = AiChanges(repo, { it }, { it })
            changes.apply(changes.prepare(AiCommand("update_course", id = "c", sourceDate = date, location = "New"), date).id)
            repo.reload()
            val occurrence = repo.snapshot.courses.single { 1 in it.activeWeeks }
            assertEquals(task.copy(courseId = occurrence.id), AiCalendar.profile(repo.snapshot).tasks.single())
        }
    }

    @Test fun mergedFixedCourseTimesRejectInvalidSingleFieldAndAllowValidPatch() {
        val repo = repo()
        repo.updateCourse(repo.snapshot.courses.single().copy(hasCustomTime = true, startTime = "18:00", endTime = "19:00"))
        val changes = AiChanges(repo, { it }, { it })
        for (field in listOf("startTime" to "20:00", "endTime" to "17:00")) {
            val command = AiProtocol.command(MiniJson.encode(mapOf("action" to "update_course", "id" to "c", field)))
            assertThrows(IllegalArgumentException::class.java) { changes.prepare(command, date) }
        }
        changes.apply(changes.prepare(AiProtocol.command("""{"action":"update_course","id":"c","endTime":"19:30"}"""), date).id)
        assertEquals("19:30", repo.snapshot.courses.single().endTime)
    }

    @Test fun occurrenceDeletionAndRuleRenamesHaveVisibleChanges() {
        val repo = repo()
        val changes = AiChanges(repo, { it }, { it })
        changes.apply(changes.prepare(AiCommand("add_schedule", name = "Weekly", date = date, to = date.plusWeeks(3),
            startTime = "18:00", endTime = "19:00", recurrence = "weekly"), date).id)
        val schedule = AiCalendar.profile(repo.snapshot).scheduleItems.single()
        val proposal = changes.prepare(AiCommand("delete_schedule", id = schedule.id, sourceDate = date.plusWeeks(1)), date)
        val row = buildAiDiff(proposal.before, proposal.after, emptyMap()).single()
        assertNotEquals(row.before, row.after)
        assertTrue(row.after!!.contains("2027-01-11"))
        val rule = ScheduleDateRule("rule", "Old rule", "clock", date.toString(), date.plusDays(1).toString())
        val group = LocationTimeGroup("group", "Old group", "clock", keywords = emptyList())
        val renamed = buildAiRuleDiff(listOf(rule), listOf(rule.copy(name = "New rule")), listOf(group), listOf(group.copy(name = "New group")))
        assertTrue(renamed.all { it.before != it.after })
        assertTrue(renamed.first().before!!.contains("Old rule"))
        assertTrue(renamed.last().before!!.contains("Old group"))
    }

    @Test fun lastOccurrenceKeepsCourseAndReferences() {
        val repo = repo(listOf(1))
        repo.replaceActiveProfileContent(repo.snapshot.courses, listOf(CourseTask("t", "Task", courseId = "c",
            createdAt = date.atStartOfDay(), updatedAt = date.atStartOfDay())), listOf(exam()))
        val changes = AiChanges(repo, { it }, { it })
        changes.apply(changes.prepare(AiCommand("update_course", id = "c", sourceDate = date, location = "B"), date).id)
        repo.reload()
        assertEquals("c", repo.snapshot.courses.single().id)
        assertEquals("c", AiCalendar.profile(repo.snapshot).tasks.single().courseId)
        assertEquals("c", AiCalendar.profile(repo.snapshot).exams.single().courseId)
    }

    @Test fun occurrenceSharedFieldsBroadcastAndNotesClear() {
        val repo = repo()
        val changes = AiChanges(repo, { it }, { it })
        changes.apply(changes.prepare(AiCommand("update_course", id = "c", sourceDate = date, shortName = "M",
            color = "#123456", clearFields = setOf("sessionNotes")), date).id)
        assertTrue(repo.snapshot.courses.all { it.shortName == "M" && it.color == "#123456" })
        assertNull(repo.snapshot.courses.single { 1 in it.activeWeeks }.sessionNoteForWeek(1))
    }

    @Test fun mergedExamAndScheduleCannotSaveInvertedTimes() {
        val repo = repo()
        repo.replaceActiveProfileContent(repo.snapshot.courses, tasks = emptyList(), exams = listOf(exam()))
        val changes = AiChanges(repo, { it }, { it })
        for (command in listOf(AiCommand("update_exam", id = "e", endTime = "17:00"),
            AiCommand("update_exam", id = "e", courseId = "missing"),
            AiCommand("update_exam", id = "e", name = " "))) {
            assertThrows(IllegalArgumentException::class.java) { changes.prepare(command, date) }
        }
        val add = changes.prepare(AiCommand("add_schedule", name = "Study", date = date, startTime = "18:00", endTime = "19:00"), date)
        changes.apply(add.id, allowConflict = true)
        val id = AiCalendar.profile(repo.snapshot).scheduleItems.single().id
        assertThrows(IllegalArgumentException::class.java) { changes.prepare(AiCommand("update_schedule", id = id, endTime = "17:00"), date) }
    }

    @Test fun undoRestoresOnlyChangedCourseFields() {
        val repo = repo()
        val changes = AiChanges(repo, { it }, { it })
        val proposal = changes.prepare(AiCommand("update_course", id = "c", location = "B"), date)
        changes.apply(proposal.id)
        repo.updateCourse(repo.snapshot.courses.single().copy(description = "later"))
        changes.undo(proposal.id)
        repo.reload()
        assertEquals("A", repo.snapshot.courses.single().location)
        assertEquals("later", repo.snapshot.courses.single().description)
    }

    @Test fun undoUnrelatedTaskAllowsHistoricalOrphanExam() {
        val repo = repo()
        repo.replaceActiveProfileContent(emptyList(), tasks = emptyList(), exams = listOf(exam()))
        val changes = AiChanges(repo, { it }, { it })
        val proposal = changes.prepare(AiCommand("add_task", name = "Unrelated"), date)
        changes.apply(proposal.id)
        changes.undo(proposal.id)
        assertEquals("e", AiCalendar.profile(repo.snapshot).exams.single().id)
        assertTrue(AiCalendar.profile(repo.snapshot).tasks.isEmpty())
    }

    @Test fun oldExamQueryContractKeepsTitleAndDate() {
        val repo = repo()
        repo.replaceActiveProfileContent(repo.snapshot.courses, tasks = emptyList(), exams = listOf(exam()))
        val response = MiniJson.parse(AiCalendar.query(repo.snapshot, AiCommand("query_exams"), date)) as Map<*, *>
        val item = (response["result"] as List<*>).single() as Map<*, *>
        assertEquals("Exam", item["title"])
        assertEquals("2027-01-04", item["date"])
        assertEquals("Exam", item["name"])
        assertNotNull(item["reminderPreset"])
    }

    @Test fun newSemesterEarlierConflictsArePreviewed() {
        val repo = repo()
        repo.replaceActiveProfileContent(repo.snapshot.courses, tasks = emptyList(), exams = listOf(exam().copy(dateTime = date.minusWeeks(1).atStartOfDay(),
            startTime = "08:00", endTime = "09:00")))
        val changes = AiChanges(repo, { it }, { it })
        val proposal = changes.prepare(AiCommand("update_setting", setting = "semesterStartDate", value = date.minusWeeks(1).toString()), date)
        assertTrue(proposal.conflicts.isNotEmpty())
    }

    @Test fun colorOnlyDiffIsVisible() {
        val repo = repo()
        val before = AiCalendar.profile(repo.snapshot)
        val after = before.copy(courses = before.courses.map { it.copy(color = "#123456") })
        val diff = buildAiDiff(before, after, emptyMap()).single()
        assertNotEquals(diff.before, diff.after)
        assertTrue(diff.after!!.contains("#123456"))
    }

    @Test fun locationRulesPreserveOriginAndRejectDuplicateKeywords() {
        val repo = repo()
        val scheme = repo.createTimeScheme("Clock", repo.snapshot.settings.sections)
        repo.updateLocationTimeGroups(listOf(LocationTimeGroup("g", "A", scheme.id, priority = 8,
            sourceSchoolId = "school", keywords = listOf(LocationKeyword("A")))))
        val changes = AiChanges(repo, { it }, { it })
        val edit = AiProtocol.command("""{"action":"upsert_location_group","locationGroup":{"id":"g","name":"Updated","timeSchemeId":"${scheme.id}","keywords":[{"pattern":"B"}]}}""")
        val proposal = changes.prepare(edit, date)
        val impact = changes.operationImpact(proposal.id)
        assertEquals(setOf(AiSharedOperationDomain.LOCATION_GROUPS), impact.sharedDomains)
        assertEquals(setOf(scheme.id), impact.timeSchemeIds)
        changes.apply(proposal.id)
        assertEquals(impact, AiChanges(repo, { it }, { it }).operationImpact(proposal.id))
        assertEquals(8, repo.snapshot.locationTimeGroups.single().priority)
        assertEquals("school", repo.snapshot.locationTimeGroups.single().sourceSchoolId)
        assertThrows(IllegalArgumentException::class.java) { changes.prepare(AiCommand("upsert_location_group",
            locationGroup = LocationTimeGroup("other", "Other", scheme.id, keywords = listOf(LocationKeyword("B")))), date) }
        assertThrows(IllegalArgumentException::class.java) { AiProtocol.command("""{"action":"upsert_location_group","locationGroup":{"name":"A","timeSchemeId":"${scheme.id}","keywords":[{"pattern":"X","mode":"unknown"}]}}""") }
    }

    @Test fun undoRuleKeepsLaterIndependentRule() {
        val repo = repo()
        val scheme = repo.createTimeScheme("Clock", repo.snapshot.settings.sections)
        val a = ScheduleDateRule("a", "A", scheme.id, date.plusDays(1).toString(), date.plusDays(2).toString())
        val b = a.copy(id = "b", name = "B", startDate = date.plusDays(3).toString(), endDate = date.plusDays(4).toString())
        repo.updateScheduleDateRules(listOf(a))
        val changes = AiChanges(repo, { it }, { it })
        val proposal = changes.prepare(AiCommand("upsert_date_rule", dateRule = a.copy(name = "New")), date)
        changes.apply(proposal.id)
        repo.updateScheduleDateRules(repo.snapshot.scheduleDateRules + b)
        changes.undo(proposal.id)
        assertEquals(listOf("A", "B"), repo.snapshot.scheduleDateRules.map { it.name })
    }
    @Test fun undoOneSessionNoteKeepsAnotherWeekNote() {
        val repo = repo()
        val changes = AiChanges(repo, { it }, { it })
        val proposal = changes.prepare(AiCommand("set_course_notes", id = "c", sourceDate = date, note = "AI"), date)
        changes.apply(proposal.id)
        repo.updateCourse(repo.snapshot.courses.single().copy(sessionNotes = mapOf(
            1 to CourseSessionNote(text = "AI"), 2 to CourseSessionNote(text = "later"))))
        changes.undo(proposal.id)
        repo.reload()
        assertEquals("old", repo.snapshot.courses.single().sessionNoteForWeek(1)?.text)
        assertEquals("later", repo.snapshot.courses.single().sessionNoteForWeek(2)?.text)
    }

    @Test fun suspendAndResumeAcceptExactOccurrenceDate() {
        val repo = repo()
        val changes = AiChanges(repo, { it }, { it })
        changes.apply(changes.prepare(AiProtocol.command("""{"action":"suspend_course","id":"c","sourceDate":"2027-01-04"}"""), date).id)
        assertFalse(repo.snapshot.courses.single().isActiveInWeek(1))
        assertTrue(repo.snapshot.courses.single().isActiveInWeek(2))
        changes.apply(changes.prepare(AiCommand("resume_course", id = "c", sourceDate = date), date).id)
        assertTrue(repo.snapshot.courses.single().isActiveInWeek(1))
        assertThrows(IllegalArgumentException::class.java) { changes.prepare(AiCommand("suspend_course", id = "c", sourceDate = date.plusDays(1)), date) }
    }

    @Test fun taskQueryExposesOriginAndUsesRealOverdueAndGroupFilters() {
        val repo = repo()
        repo.addCourse(repo.snapshot.courses.single().copy(id = "c2", dayOfWeek = 2))
        val old = CourseTask("task", "Work", courseId = "c2", sourceWeek = 2, dueDate = date.atStartOfDay(), dueTime = "10:00",
            createdAt = date.atStartOfDay(), updatedAt = date.atStartOfDay())
        repo.replaceActiveProfileContent(repo.snapshot.courses, listOf(old, old.copy(id = "unlinked", courseId = null)), emptyList())
        val command = AiProtocol.command("""{"action":"query_tasks","courseId":"c","courseFilter":"group","overdue":true}""")
        fun overdueAt(hour: Int) = (MiniJson.parse(AiCalendar.query(
            repo.snapshot, command, date, now = date.atTime(hour, 0),
        )) as Map<*, *>)["result"] as List<*>
        assertTrue(overdueAt(9).isEmpty())
        val result = overdueAt(11)
        val row = result.single() as Map<*, *>
        assertEquals("task", row["id"])
        assertEquals(2L, row["sourceWeek"])
        assertEquals(true, row["overdue"])
        val unlinked = (MiniJson.parse(AiCalendar.query(repo.snapshot,
            AiProtocol.command("""{"action":"query_tasks","courseFilter":"unlinked"}"""), date)) as Map<*, *>)["result"] as List<*>
        assertEquals("unlinked", (unlinked.single() as Map<*, *>)["id"])
    }

    @Test fun dateRuleCommitsAllEditableProfilesSignatureAndReceiptTogetherAndUndoKeepsLaterFields() {
        val actual = InMemoryKeyValueStore()
        var failCommit = false
        var committedKeys = emptySet<String>()
        val store = object : KeyValueStore by actual, BatchKeyValueStore {
            override fun putBatch(values: Map<String, StoredValue>) {
                if (values.keys.any { it.startsWith("ai_operation:") }) {
                    if (failCommit) throw java.io.IOException("disk")
                    committedKeys = values.keys.toSet()
                }
                actual.putBatch(values)
            }
        }
        val repo = TimetableRepository(TimetableStore(store))
        val base = repo.createTimeScheme("Base", listOf(SectionTime("08:00", "08:45")))
        val special = repo.createTimeScheme("Special", listOf(SectionTime("10:00", "10:45")))
        val settings = repo.snapshot.settings.copy(activeTimeSchemeId = base.id, sections = base.sections, semesterStartDate = date.atStartOfDay())
        val course = Course("c", "Math", teacher = "", location = "", dayOfWeek = 1, startSection = 1, endSection = 1,
            startTime = "08:00", endTime = "08:45", customWeeks = listOf(1))
        repo.replaceAllProfiles(listOf("a", "b", "partner").map { id ->
            TimetableProfile(id, id, courses = listOf(course), settings = settings, currentWeek = 1,
                createdAt = date.atStartOfDay(), lastUsedAt = date.atStartOfDay(),
                profileKind = if (id == "partner") TimetableProfileKind.PARTNER_IMPORTED else TimetableProfileKind.NORMAL)
        }, "a")
        repo.reload()
        repo.settingsJson()
        val before = repo.snapshot
        val beforeDisk = actual.rawSnapshot()
        val rule = ScheduleDateRule("rule", "Special", special.id, date.toString(), date.plusDays(2).toString())
        val changes = AiChanges(repo, { it }, { it })
        val proposal = changes.prepare(AiCommand("upsert_date_rule", dateRule = rule), date)
        val impact = changes.operationImpact(proposal.id)
        assertEquals("a", impact.profileId)
        assertEquals(setOf("a", "b"), impact.profileIds)
        assertEquals(setOf(AiSharedOperationDomain.DATE_RULES), impact.sharedDomains)
        assertEquals(setOf(base.id, special.id), impact.timeSchemeIds)
        assertEquals(setOf("a", "b"), proposal.afterProfiles.filter { it.settings.activeTimeSchemeId == special.id }.map { it.id }.toSet())
        failCommit = true
        assertThrows(java.io.IOException::class.java) { changes.apply(proposal.id) }
        assertEquals(proposal, changes.proposal(proposal.id))
        assertEquals(beforeDisk, actual.rawSnapshot())
        assertEquals(before, repo.snapshot)
        failCommit = false
        changes.apply(proposal.id)
        assertTrue(committedKeys.containsAll(setOf(TimetableStore.KEY_PROFILES, TimetableStore.KEY_SCHEDULE_DATE_RULES,
            TimetableStore.KEY_DATE_RULE_SIGNATURE, "ai_operation:" + proposal.id)))
        assertEquals(impact, AiChanges(repo, { it }, { it }).operationImpact(proposal.id))
        repo.reload()
        assertEquals(com.mutx163.qingyu.calendar.ScheduleDateRuleLogic.appliedSignature(rule), actual.getString(TimetableStore.KEY_DATE_RULE_SIGNATURE))
        assertEquals("10:00", repo.snapshot.profiles.first { it.id == "b" }.courses.single().startTime)
        assertEquals(before.profiles.first { it.id == "partner" }, repo.snapshot.profiles.first { it.id == "partner" })
        val savedProfiles = repo.snapshot.profiles
        for (profiles in listOf(savedProfiles.filterNot { it.id == "b" }, savedProfiles.map { profile ->
            if (profile.id != "b") return@map profile
            profile.copy(courses = profile.courses.map { it.copy(startTime = "11:00") })
        })) {
            repo.replaceAllProfiles(profiles, "a")
            val unchanged = actual.rawSnapshot()
            assertEquals("ai_stale", assertThrows(IllegalArgumentException::class.java) { changes.undo(proposal.id) }.message)
            assertEquals(unchanged, actual.rawSnapshot())
        }
        repo.replaceAllProfiles(savedProfiles, "a")
        repo.setActiveProfile("b")
        repo.updateCourse(repo.snapshot.courses.single().copy(description = "later"))
        repo.setActiveProfile("a")
        changes.undo(proposal.id)
        repo.reload()
        val b = repo.snapshot.profiles.first { it.id == "b" }
        assertEquals(base.id, b.settings.activeTimeSchemeId)
        assertEquals("08:00", b.courses.single().startTime)
        assertEquals("later", b.courses.single().description)
        assertNull(actual.getString(TimetableStore.KEY_DATE_RULE_SIGNATURE))
        assertTrue(repo.snapshot.scheduleDateRules.isEmpty())
    }

}
