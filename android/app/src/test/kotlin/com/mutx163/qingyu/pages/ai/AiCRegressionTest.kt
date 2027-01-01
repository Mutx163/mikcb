package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class AiCRegressionTest {
    private val date = LocalDate.of(2027, 1, 4)
    private fun repo(weeks: List<Int> = listOf(1, 2)) = TimetableRepository(TimetableStore(InMemoryKeyValueStore())).apply {
        updateSettings(snapshot.settings.copy(semesterStartDate = date.atStartOfDay()))
        addCourse(Course("c", "Math", teacher = "T", location = "A", dayOfWeek = 1,
            startSection = 1, endSection = 1, startTime = "08:00", endTime = "08:45", customWeeks = weeks,
            sessionNotes = mapOf(1 to CourseSessionNote(text = "old"))))
    }
    private fun exam() = Exam("e", "c", "Exam", date.atStartOfDay(), "18:00", "19:00",
        createdAt = date.atStartOfDay(), updatedAt = date.atStartOfDay())

    @Test fun publicReceiptsExcludeOtherProfilesAndKeepPrivateUndo() {
        val repo = repo()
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
        changes.undo(proposal.id)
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
        val old = CourseTask("task", "Work", courseId = "c2", sourceWeek = 2, dueDate = date.minusDays(1).atStartOfDay(),
            createdAt = date.atStartOfDay(), updatedAt = date.atStartOfDay())
        repo.replaceActiveProfileContent(repo.snapshot.courses, listOf(old, old.copy(id = "unlinked", courseId = null)), emptyList())
        val command = AiProtocol.command("""{"action":"query_tasks","courseId":"c","courseFilter":"group","overdue":true}""")
        val result = (MiniJson.parse(AiCalendar.query(repo.snapshot, command, date)) as Map<*, *>)["result"] as List<*>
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
