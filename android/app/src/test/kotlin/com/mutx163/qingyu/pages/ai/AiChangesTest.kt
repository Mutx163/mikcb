package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.calendar.HolidayData
import com.mutx163.qingyu.calendar.HolidayEntry
import com.mutx163.qingyu.calendar.HolidayPreferences
import com.mutx163.qingyu.calendar.HolidayType
import com.mutx163.qingyu.core.*
import com.mutx163.qingyu.transfer.previewSchoolCourseUpdate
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

    @Test fun schoolUndoKeepsNewCourseReferencedByAnExamAddedThroughAi() {
        val repository = repository()
        val physics = Course("physics", "Physics", teacher = "", location = "A", dayOfWeek = 1,
            startSection = 1, endSection = 2, startTime = "08:00", endTime = "09:40")
        val update = requireNotNull(previewSchoolCourseUpdate(repository.snapshot, listOf(physics)))
        repository.applySchoolCourseUpdate(update, setOf(0))
        val changes = AiChanges(repository, { it }, { it })
        val exam = AiCommand("add_exam", name = "Final", courseId = physics.id, date = today, startTime = "14:00", endTime = "15:00")
        changes.apply(changes.prepare(exam, today).id)
        assertEquals(1, repository.undoSchoolCourseUpdate().skipped)
        repository.reload()
        assertEquals(repository.courses.single().id, repository.exams.single().courseId)
    }

    @Test fun editingAnOldScheduleDropsItsMissingTaskButRejectsNewInvalidLinks() {
        val repository = repository()
        val day = today.atStartOfDay()
        ScheduleItemService.add(repository, ScheduleItem("study", "Study", startDate = day, endDate = day,
            startTime = "14:00", endTime = "15:00", taskId = "deleted", createdAt = day, updatedAt = day))
        val changes = AiChanges(repository, { it }, { it })
        val rename = AiCommand("update_schedule", id = "study", name = "Read")
        assertEquals("ai_target_missing", assertThrows(IllegalArgumentException::class.java) {
            changes.prepare(rename.copy(taskId = "unknown"), today)
        }.message)
        changes.apply(changes.prepare(rename, today).id)
        repository.reload()
        assertEquals("Read", repository.scheduleItems.single().title)
        assertNull(repository.scheduleItems.single().taskId)
    }

    @Test fun examAndScheduleSharingAnIdKeepSeparateConflictsAndBusyTime() {
        val repository = repository(InMemoryKeyValueStore())
        val day = today.atStartOfDay()
        val exam = Exam("same", "source", "Final", day, "14:00", "15:00", createdAt = day, updatedAt = day)
        repository.replaceActiveProfileContent(repository.courses, emptyList(), listOf(exam))
        val meeting = ScheduleItem("same", "Meeting", startDate = day, endDate = day,
            startTime = "14:30", endTime = "16:00", createdAt = day, updatedAt = day)
        ScheduleItemService.add(repository, meeting)
        val blocks = AiCalendar.blocks(repository.snapshot, today, today)
        val conflict = AiCalendar.conflicts(blocks).single()
        assertEquals(setOf("exam", "schedule"), setOf(conflict.first.kind, conflict.second.kind))
        assertEquals(today.atTime(16, 0), AiCalendar.freeSlots(blocks, today, today, 60).last().start)

        ScheduleItemService.add(repository, meeting.copy(id = "other", startTime = "14:00", endTime = "14:20"))
        val edit = AiCommand("update_schedule", id = meeting.id, startTime = "14:10")
        val proposal = AiChanges(repository, { it }, { it }).prepare(edit, today)
        val added = proposal.conflicts.single()
        assertEquals("schedule", added.first.kind)
        assertEquals("schedule", added.second.kind)
    }

    @Test fun undoLocationRuleChecksLaterCoursesInPreviouslyUnchangedProfile() {
        val repository = repository()
        val base = repository.createTimeScheme("Base", listOf(SectionTime("08:00", "08:45")))
        val late = repository.createTimeScheme("Late", listOf(SectionTime("10:00", "10:45")))
        val first = AiCalendar.profile(repository.snapshot)
        val second = first.copy(id = "b", settings = first.settings.copy(activeTimeSchemeId = base.id, sections = base.sections))
        repository.replaceAllProfiles(listOf(first, second), first.id)
        val changes = AiChanges(repository, { it }, { it })
        val group = LocationTimeGroup("g", "Lab", late.id, keywords = listOf(LocationKeyword("Lab")))
        val proposal = changes.prepare(AiCommand("upsert_location_group", locationGroup = group), today)
        changes.apply(proposal.id)
        repository.setActiveProfile(second.id)
        repository.addCourse(Course("c", "Physics", teacher = "", location = "Lab", dayOfWeek = 1,
            startSection = 1, endSection = 1, startTime = "08:00", endTime = "08:45", customWeeks = listOf(1)))
        assertEquals("10:00", repository.snapshot.courses.single().startTime)
        val day = today.atStartOfDay()
        ScheduleItemService.add(repository, ScheduleItem("s", "Meeting", startDate = day, endDate = day,
            startTime = "08:15", endTime = "08:30", createdAt = day, updatedAt = day))
        repository.setActiveProfile(first.id)
        val saved = repository.snapshot
        val restarted = AiChanges(repository, { it }, { it })
        assertEquals("ai_conflict", assertThrows(IllegalArgumentException::class.java) { restarted.undo(proposal.id) }.message)
        assertEquals(saved, repository.snapshot)
        repository.setActiveProfile(second.id)
        ScheduleItemService.delete(repository, "s")
        repository.setActiveProfile(first.id)
        val impact = restarted.operationImpact(proposal.id)
        assertEquals(setOf(first.id, second.id), impact.profileIds)
        assertEquals(setOf(late.id), impact.timeSchemeIds)
        restarted.undo(proposal.id)
        repository.reload()
        assertEquals("08:00", repository.snapshot.profiles.first { it.id == second.id }.courses.single().startTime)
    }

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
        val saved = repository.snapshot
        assertEquals(changes.operation(proposal.id), restarted.apply(proposal.id))
        assertEquals(saved, repository.snapshot)
        assertThrows(IllegalStateException::class.java) { changes.proposal(proposal.id) }
        restarted.undo(proposal.id)
        assertEquals(changes.operation(proposal.id), restarted.operation(proposal.id))
        assertTrue(restarted.apply(proposal.id).contains("applied"))
        assertTrue(repository.snapshot.courses.isEmpty())
    }
    @Test fun customDayOffRejectsSingleAndBatchMoveWithoutChangingRepository() {
        for (type in listOf(HolidayType.Vacation, HolidayType.AdjustedRestday)) {
            for (batch in listOf(false, true)) {
                val backing = InMemoryKeyValueStore()
                val repository = repository(backing)
                val target = today.plusDays(5)
                HolidayPreferences(backing).saveCustomHolidays(listOf(HolidayEntry(target.atStartOfDay(), "School break", type, "custom-break")))
                val before = backing.rawSnapshot()
                val snapshot = repository.snapshot
                val changes = AiChanges(repository, { it }, { it })
                val move = AiCommand("day_move", from = today, to = target)
                val command = if (batch) AiCommand("propose_changes", changes = listOf(addition().copy(dayOfWeek = 2), move)) else move
                assertEquals("ai_conflict", assertThrows(IllegalArgumentException::class.java) { changes.prepare(command, today) }.message)
                assertEquals(snapshot, repository.snapshot)
                assertEquals(before, backing.rawSnapshot())
            }
        }
    }
    @Test fun customDayOffAddedAfterPreviewRejectsApplyWithoutWriting() {
        for (batch in listOf(false, true)) {
            val backing = InMemoryKeyValueStore()
            val repository = repository(backing)
            val target = today.plusDays(5)
            val holiday = HolidayEntry(today.atStartOfDay(), "School break", HolidayType.Vacation, "custom-break")
            val preferences = HolidayPreferences(backing)
            preferences.saveCustomHolidays(listOf(holiday))
            val changes = AiChanges(repository, { it }, { it })
            val move = AiCommand("day_move", from = today, to = target)
            val command = if (batch) AiCommand("propose_changes", changes = listOf(addition().copy(dayOfWeek = 2), move)) else move
            val proposal = changes.prepare(command, today)
            preferences.saveCustomHolidays(listOf(holiday.copy(date = target.atStartOfDay())))
            val before = backing.rawSnapshot()
            val snapshot = repository.snapshot
            assertEquals("ai_conflict", assertThrows(IllegalArgumentException::class.java) { changes.apply(proposal.id, allowConflict = true) }.message)
            assertEquals(snapshot, repository.snapshot)
            assertEquals(before, backing.rawSnapshot())
        }
    }
    @Test fun statutoryHolidayAndSourceDayOffAllowMoveSaveUndoAndCancel() {
        val backing = InMemoryKeyValueStore()
        val repository = repository(backing)
        val target = today.plusDays(5)
        val preferences = HolidayPreferences(backing)
        preferences.saveYear(target.year, HolidayData(target.year, 1, listOf(
            HolidayEntry(target.atStartOfDay(), "Public holiday", HolidayType.Vacation, "national-holiday"))))
        preferences.saveCustomHolidays(listOf(
            HolidayEntry(today.atStartOfDay(), "Source break", HolidayType.Vacation, "custom-source")))
        val before = AiCalendar.profile(TimetableRepository(TimetableStore(backing)).snapshot)
        val changes = AiChanges(repository, { it }, { it })
        val proposal = changes.prepare(AiCommand("day_move", from = today, to = target), today)
        changes.apply(proposal.id)
        val saved = AiCalendar.profile(TimetableRepository(TimetableStore(backing)).snapshot)
        assertEquals(before.copy(dayMoves = listOf(DayMove(today, target))), saved)
        changes.undo(proposal.id)
        assertEquals(before, AiCalendar.profile(TimetableRepository(TimetableStore(backing)).snapshot))
        preferences.saveCustomHolidays(listOf(
            HolidayEntry(target.atStartOfDay(), "School workday", HolidayType.AdjustedWorkday, "custom-workday")))
        val repeated = changes.prepare(AiCommand("day_move", from = today, to = target), today)
        changes.apply(repeated.id)
        preferences.saveCustomHolidays(listOf(HolidayEntry(target.atStartOfDay(), "School break", HolidayType.Vacation, "custom-target")))
        val holidays = backing.getString(HolidayPreferences.CUSTOM_HOLIDAYS_KEY)
        assertNull(repository.snapshot.daySchedule.preview(DayMove(today, target), requireNotNull(preferences.loadCustomHolidays()), existing = true).issue)
        val cancellation = changes.prepare(AiCommand("cancel_day_move", from = today), today)
        changes.apply(cancellation.id)
        assertEquals(before, AiCalendar.profile(TimetableRepository(TimetableStore(backing)).snapshot))
        assertEquals(holidays, backing.getString(HolidayPreferences.CUSTOM_HOLIDAYS_KEY))
    }
    private fun repository(backing: InMemoryKeyValueStore) = TimetableRepository(TimetableStore(backing)).apply {
        updateSettings(snapshot.settings.copy(semesterStartDate = today.atStartOfDay()))
        addCourse(Course("source", "Original", teacher = "", location = "A", dayOfWeek = 1,
            startSection = 1, endSection = 2, startTime = "08:00", endTime = "09:40", customWeeks = listOf(1, 3)))
    }
}
