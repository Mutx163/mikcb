package com.mutx163.qingyu.pages.import

import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.core.TimeScheme
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.pages.import.ImportWeekAlignment.Draft
import com.mutx163.qingyu.pages.import.ImportWeekAlignment.SemesterStart
import com.mutx163.qingyu.pages.time_scheme.TimeSchemePreview
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportReviewModelTest {
    private val start = LocalDate.of(2026, 9, 7).atStartOfDay()
    private val course = Course(
        id = "math", name = "Math", teacher = "", location = "A302", dayOfWeek = 1,
        startSection = 1, endSection = 1, startTime = "08:00", endTime = "08:45", startWeek = 2,
    )
    private val original = listOf(SectionTime("08:00", "08:45"))
    private val edited = listOf(SectionTime("08:30", "09:15"))
    private val scheme = TimeScheme(
        id = "shared", name = "A", sections = original, createdAt = start, updatedAt = start,
    )
    private val target = TimetableProfile(
        id = "spring", name = "A", currentWeek = 1, createdAt = start, lastUsedAt = start,
        settings = TimetableSettings.defaults().copy(activeTimeSchemeId = scheme.id),
    )
    private val times = TimeSchemePreview(TimetableSnapshot(timeSchemes = listOf(scheme)))
    private val calendar = Draft(listOf(course), SemesterStart.WebConfirmed(start), 20)

    private val draft = ImportReviewDraft(target, calendar, times)

    @Test
    fun editedSectionsReplaceDefaultForPreviewOnly() {
        assertEquals(original.single(), draft.firstTime?.clock)
        assertEquals(LocalDate.of(2026, 9, 14), draft.alignment.firstLesson?.date)
        val changed = draft.withStartDate(LocalDate.of(2026, 9, 14)).copy(editedSections = edited)
        assertEquals(edited.single(), changed.firstTime?.clock)
        assertEquals(LocalDate.of(2026, 9, 21), changed.alignment.firstLesson?.date)
        assertEquals(edited, changed.confirmation()?.editedSections)
        assertEquals(original, times.snapshot.timeSchemes.single().sections)
        assertEquals(original.single(), draft.firstTime?.clock)
        assertNull(draft.confirmation()?.editedSections)
    }

    @Test
    fun calendarAndWeekShiftSurviveClosingAndReopeningSections() {
        val shifted = draft.copy(calendar = calendar.copy(weekOffset = 1, semesterWeekCount = 18))
        val expanded = shifted.toggleSections()
        assertTrue(expanded.sectionsExpanded)
        val back = expanded.copy(editingCalendar = true).copy(editingCalendar = false).toggleSections()
        assertEquals(shifted, back)
        val event = back.confirmation()!!
        assertEquals(3, event.courses.single().startWeek)
        assertEquals(18, event.semesterWeekCount)
        assertEquals(2, calendar.originalCourses.single().startWeek)
        assertEquals(target.id, event.targetId)
    }

    @Test
    fun onlyMissingAndInferredDatesRequireConfirmationIncludingManualEntry() {
        for (manual in listOf(true, false)) {
            assertFalse(draft.copy(manual = manual).showCalendar)
            assertFalse(draft.copy(calendar = calendar.copy(semesterStart = SemesterStart.FileProvided(start))).showCalendar)
            for (source in listOf(SemesterStart.Missing, SemesterStart.Inferred(start))) {
                val pending = draft.copy(manual = manual, calendar = calendar.copy(semesterStart = source))
                assertTrue(pending.showCalendar)
                assertNull(pending.confirmation())
                val confirmed = pending.withStartDate(start.toLocalDate()).copy(editingCalendar = false)
                assertFalse(confirmed.showCalendar)
                assertEquals(start, confirmed.confirmation()?.semesterStartDate)
                assertEquals(manual, confirmed.confirmation()?.mode == ImportReviewMode.Manual)
            }
        }
    }

    @Test
    fun existingTimetableRetainsUpdateAndReplaceChoicesWithoutChangingTarget() {
        val local = listOf(course.copy(id = "old", name = "Local", dayOfWeek = 3))
        val existing = draft.copy(target = target.copy(courses = local))
        assertTrue(existing.showImportChoice)
        assertFalse(existing.copy(manual = true).showImportChoice)
        val update = existing.confirmation()!!
        assertEquals(ImportReviewMode.Update, update.mode)
        assertEquals(2, update.planApply(local, false).courses.size)
        val replace = existing.copy(replaceExisting = true).confirmation()!!
        assertEquals(ImportReviewMode.Replace, replace.mode)
        assertEquals("math", replace.planApply(local, false).courses.single().id)
        assertEquals("old", existing.target.courses.single().id)
    }

    @Test
    fun fixedTimeSurvivesEditsAndIncompletePreviewsCannotSubmit() {
        val fixed = calendar.copy(originalCourses = listOf(course.copy(hasCustomTime = true)))
        assertEquals(original.single(), draft.copy(calendar = fixed, editedSections = edited).firstTime?.clock)
        assertNull(draft.copy(calendar = calendar.copy(semesterWeekCount = 1)).confirmation())
        assertNull(draft.copy(calendar = calendar.copy(originalCourses = emptyList())).confirmation())
        val late = calendar.copy(originalCourses = listOf(course.copy(endSection = 2)))
        val short = draft.copy(calendar = late, editedSections = listOf(SectionTime("23:00", "23:55")))
        assertNull(short.confirmation())
        assertTrue(draft.copy(calendar = late).firstTime!!.estimated)
    }
}
