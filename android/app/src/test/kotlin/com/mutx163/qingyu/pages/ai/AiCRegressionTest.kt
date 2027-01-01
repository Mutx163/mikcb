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
        changes.apply(changes.prepare(edit, date).id)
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
}
