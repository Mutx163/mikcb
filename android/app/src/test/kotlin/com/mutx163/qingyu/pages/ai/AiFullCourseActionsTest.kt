package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class AiFullCourseActionsTest {
    private val today = LocalDate.of(2027, 1, 4)
    private fun repository() = TimetableRepository(TimetableStore(InMemoryKeyValueStore())).apply {
        updateSettings(snapshot.settings.copy(semesterStartDate = today.atStartOfDay()))
        addCourse(Course("c", "Math", teacher = "T", location = "A", dayOfWeek = 1,
            startSection = 1, endSection = 2, startTime = "08:00", endTime = "09:40", customWeeks = listOf(1, 2)))
    }

    @Test fun fullCourseFieldsRoundTripAndUndo() {
        val repo = repository()
        val changes = AiChanges(repo, { it }, { it })
        val command = AiProtocol.command("""{"action":"update_course","id":"c","shortName":"M","description":"Intro","courseNature":"elective","color":"#123456","textColor":"#FFFFFF","credit":"3"}""")
        val proposal = changes.prepare(command, today)
        changes.apply(proposal.id)
        val stored = repo.snapshot.courses.single()
        assertEquals("M", stored.shortName)
        assertEquals("Intro", stored.description)
        assertEquals(CourseNature.ELECTIVE, stored.courseNature)
        assertEquals("#123456", stored.color)
        assertEquals("#FFFFFF", stored.textColor)
        assertEquals("3", stored.credit)
        repo.reload()
        assertEquals(Course.fromJson(stored.toJson()), repo.snapshot.courses.single())
        changes.undo(proposal.id)
        assertNull(repo.snapshot.courses.single().shortName)
    }

    @Test fun deletingOccurrenceLeavesOtherWeek() {
        val repo = repository()
        val changes = AiChanges(repo, { it }, { it })
        val proposal = changes.prepare(AiCommand("delete_course", id = "c", sourceDate = today), today)
        changes.apply(proposal.id)
        assertEquals(listOf(2), repo.snapshot.courses.single().activeWeeks)
    }

    @Test fun sessionNoteCreatesHomeworkWithoutReplacingOtherWeeks() {
        val repo = repository()
        val changes = AiChanges(repo, { it }, { it })
        val proposal = changes.prepare(AiProtocol.command("""{"action":"set_course_notes","id":"c","sourceDate":"2027-01-04","description":"Exam topics","note":"Read chapter 1","hasHomework":true}"""), today)
        changes.apply(proposal.id)
        assertEquals("Exam topics", repo.snapshot.courses.single().description)
        assertEquals("Read chapter 1", repo.snapshot.courses.single().sessionNoteForWeek(1)?.text)
        assertTrue(AiCalendar.profile(repo.snapshot).tasks.any { it.source == CourseTaskSource.HOMEWORK_MARK })
        assertNull(repo.snapshot.courses.single().sessionNoteForWeek(2))
    }

    @Test fun agendaFieldsAndExplicitClearPersist() {
        val repo = repository()
        val changes = AiChanges(repo, { it }, { it })
        val add = changes.prepare(AiProtocol.command("""{"action":"add_schedule","name":"Study","date":"2027-01-05","startTime":"18:00","endTime":"19:00","color":"#112233","reminderMinutesBefore":30,"enabled":false,"note":"draft"}"""), today)
        changes.apply(add.id)
        val item = AiCalendar.profile(repo.snapshot).scheduleItems.single()
        assertEquals(30L, item.reminderMinutesBefore)
        assertFalse(item.enabled)
        val clear = changes.prepare(AiProtocol.command("""{"action":"update_schedule","id":"${item.id}","clearFields":["note","reminderMinutesBefore"]}"""), today)
        changes.apply(clear.id)
        assertNull(AiCalendar.profile(repo.snapshot).scheduleItems.single().note)
        assertNull(AiCalendar.profile(repo.snapshot).scheduleItems.single().reminderMinutesBefore)
    }

    @Test fun invalidExtendedFieldsFailAtProtocolBoundary() {
        for (json in listOf("""{"action":"update_course","color":"red"}""",
            """{"action":"update_course","courseNature":"unknown"}""",
            """{"action":"add_schedule","enabled":"false"}""")) {
            assertThrows(IllegalArgumentException::class.java) { AiProtocol.command(json) }
        }
    }

    @Test fun groupEditKeepsMeetingIdentityAndWritesAllRows() {
        val repo = repository()
        val changes = AiChanges(repo, { it }, { it })
        val command = AiProtocol.command("""{"action":"update_course_group","id":"c","name":"Advanced Math","shortName":"AM","changes":[{"action":"update_course","id":"c","location":"B"},{"action":"add_course","dayOfWeek":3,"startSection":1,"weeks":[1,2]}]}""")
        val proposal = changes.prepare(command, today)
        changes.apply(proposal.id)
        assertEquals(2, repo.snapshot.courses.size)
        assertTrue(repo.snapshot.courses.all { it.name == "Advanced Math" && it.shortName == "AM" })
        assertEquals("B", repo.snapshot.courses.single { it.id == "c" }.location)
        changes.undo(proposal.id)
        assertEquals("c", repo.snapshot.courses.single().id)
    }

    @Test fun descriptionCanBeUndoneBeforeReloadAndOtherSemesterFieldSurvivesUndo() {
        val repo = repository()
        val changes = AiChanges(repo, { it }, { it })
        val note = changes.prepare(AiCommand("update_course", id = "c", description = "New"), today)
        changes.apply(note.id)
        changes.undo(note.id)
        assertNull(repo.snapshot.courses.single().description)
        val semester = changes.prepare(AiCommand("update_setting", setting = "semesterWeekCount", value = "16"), today)
        changes.apply(semester.id)
        repo.updateSettings(repo.snapshot.settings.copy(semesterStartDate = today.plusDays(7).atStartOfDay()))
        changes.undo(semester.id)
        assertEquals(20, repo.snapshot.settings.semesterWeekCount)
        assertEquals(today.plusDays(7).atStartOfDay(), repo.snapshot.settings.semesterStartDate)
    }

    @Test fun weekExpressionUsesExistingOddEvenParser() {
        val command = AiProtocol.command("""{"action":"update_course","id":"c","weekExpression":"1-7单,10"}""")
        assertEquals(listOf(1,3,5,7,10), command.weeks)
    }
}
