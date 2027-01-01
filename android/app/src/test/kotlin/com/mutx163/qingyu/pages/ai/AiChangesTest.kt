package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class AiChangesTest {
    @Test fun globalDateRuleIsPreviewedSavedAndUndoable() {
        val repository = repository()
        val scheme = repository.createTimeScheme("School", listOf(SectionTime("08:00", "08:45"), SectionTime("08:55", "09:40")))
        val changes = AiChanges(repository, { it }, { it })
        val rule = ScheduleDateRule("r", "Summer", scheme.id, "2027-01-04", "2027-01-11")
        val result = changes.prepare(AiCommand("upsert_date_rule", dateRule = rule), today)
        assertTrue(repository.snapshot.scheduleDateRules.isEmpty())
        assertEquals(listOf(rule), result.dateRules)
        changes.apply(result.id)
        assertEquals(listOf(rule), repository.snapshot.scheduleDateRules)
        changes.undo(result.id)
        assertTrue(repository.snapshot.scheduleDateRules.isEmpty())
    }
    private val today = LocalDate.of(2027, 1, 4)
    private fun repository() = TimetableRepository(TimetableStore(InMemoryKeyValueStore())).apply {
        updateSettings(snapshot.settings.copy(semesterStartDate = today.atStartOfDay()))
    }
    private fun addition() = AiCommand("add_course", name = "Physics", dayOfWeek = 1, startSection = 1, endSection = 2, weeks = listOf(1, 3))

    @Test fun previewDoesNotWriteAndRepeatedApplyDoesNotDuplicate() {
        val repository = repository()
        val changes = AiChanges(repository, { it }, { it })
        val proposal = changes.prepare(addition(), today)
        assertTrue(repository.snapshot.courses.isEmpty())
        changes.apply(proposal.id)
        changes.apply(proposal.id)
        assertEquals(1, repository.snapshot.courses.size)
        assertEquals(listOf(1, 3), repository.snapshot.courses.single().customWeeks)
        changes.undo(proposal.id)
        assertTrue(repository.snapshot.courses.isEmpty())
    }
    @Test fun failedBatchIsNotPartiallyApplied() {
        val repository = repository()
        val changes = AiChanges(repository, { it }, { it })
        assertThrows(IllegalArgumentException::class.java) {
            changes.prepare(AiCommand("propose_changes", changes = listOf(addition(), AiCommand("delete_course", id = "missing"))), today)
        }
        assertTrue(repository.snapshot.courses.isEmpty())
    }
    @Test fun changedTargetInvalidatesPendingProposal() {
        val repository = repository()
        val changes = AiChanges(repository, { it }, { it })
        val proposal = changes.prepare(addition(), today)
        repository.updateSettings(repository.snapshot.settings.copy(semesterWeekCount = 16))
        assertThrows(IllegalArgumentException::class.java) { changes.apply(proposal.id) }
        assertTrue(repository.snapshot.courses.isEmpty())
    }
    @Test fun undoPreservesUnrelatedLaterCourse() {
        val repository = repository()
        val changes = AiChanges(repository, { it }, { it })
        val proposal = changes.prepare(addition(), today)
        changes.apply(proposal.id)
        repository.addCourse(repository.snapshot.courses.single().copy(id = "other", name = "Other", dayOfWeek = 2))
        changes.undo(proposal.id)
        assertEquals(listOf("other"), repository.snapshot.courses.map { it.id })
    }
    @Test fun studyPlanSplitsAcrossAvailableWindowsAndKeepsDeadline() {
        val repository = repository()
        repository.addCourse(com.mutx163.qingyu.core.Course("busy", "Busy", teacher = "", location = "", dayOfWeek = 1,
            startSection = 1, endSection = 2, startTime = "09:00", endTime = "21:00", customWeeks = listOf(1), hasCustomTime = true))
        val changes = AiChanges(repository, { it }, { it })
        val result = changes.prepare(AiCommand("propose_study_plan", from = today, to = today, changes = listOf(
            AiCommand("add_schedule", name = "Review", minutes = 120, minimumMinutes = 30, date = today, startTime = "22:00"))), today)
        assertEquals(2, result.after.scheduleItems.size)
        assertEquals(listOf("08:00", "21:00"), result.after.scheduleItems.map { it.startTime })
        assertTrue(result.conflicts.isEmpty())
    }
    @Test fun insufficientTimeDoesNotPartiallyCreatePlan() {
        val repository = repository()
        val changes = AiChanges(repository, { it }, { it })
        assertThrows(IllegalArgumentException::class.java) { changes.prepare(AiCommand("propose_study_plan", from = today, to = today,
            changes = listOf(AiCommand("add_schedule", name = "Too long", minutes = 900))), today) }
        assertTrue(AiCalendar.profile(repository.snapshot).scheduleItems.isEmpty())
    }
    @Test fun setSectionsDetachesSharedTemplateAndResynchronizesCourseClock() {
        val repository = repository()
        repository.addCourse(com.mutx163.qingyu.core.Course("course", "Original", teacher = "", location = "", dayOfWeek = 1,
            startSection = 1, endSection = 2, startTime = "08:00", endTime = "09:40", customWeeks = listOf(1)))
        val changes = AiChanges(repository, { it }, { it })
        val result = changes.prepare(AiCommand("set_sections", sections = listOf(SectionTime("10:00", "10:45"), SectionTime("10:55", "11:40"))), today)
        assertEquals("10:00", result.after.courses.single().startTime)
        assertEquals("11:40", result.after.courses.single().endTime)
        assertNull(result.after.settings.activeTimeSchemeId)
    }
    @Test fun partialCourseEditKeepsOtherWeeksAndOriginalRemarks() {
        val repository = repository()
        repository.addCourse(com.mutx163.qingyu.core.Course("course", "Original", teacher = "", location = "A", dayOfWeek = 1,
            startSection = 1, endSection = 2, startTime = "08:00", endTime = "09:40", customWeeks = listOf(1, 2)))
        val changes = AiChanges(repository, { it }, { it })
        val result = changes.prepare(AiCommand("update_course", id = "course", location = "B", sourceDate = today), today)
        assertEquals(2, result.after.courses.size)
        assertEquals("A", result.after.courses.first { it.customWeeks == listOf(2) }.location)
        assertEquals("B", result.after.courses.first { it.customWeeks == listOf(1) }.location)
    }
    @Test fun taskPrecisionSurvivesSerialization() {
        val task = CourseTask("task", "Homework", dueDate = today.atStartOfDay(), createdAt = today.atStartOfDay(), updatedAt = today.atStartOfDay(),
            dueTime = "20:00", estimatedMinutes = 120)
        val read = CourseTask.fromJson(task.toJson())
        assertEquals("20:00", read.dueTime)
        assertEquals(120, read.estimatedMinutes)
    }
    @Test fun operationReceiptWorksAfterExecutorRestart() {
        val repository = repository()
        val changes = AiChanges(repository, { it }, { it })
        val proposal = changes.prepare(addition(), today)
        changes.apply(proposal.id)
        val restarted = AiChanges(repository, { it }, { it })
        assertTrue(restarted.operation(proposal.id).contains("applied"))
        restarted.undo(proposal.id)
        assertTrue(repository.snapshot.courses.isEmpty())
    }
}
