package com.mutx163.qingyu.pages.timetable

import com.mutx163.qingyu.app.InMemoryKeyValueStore
import com.mutx163.qingyu.app.KeyValueStore
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.core.*
import com.mutx163.qingyu.pages.timetable.day.DayViewDataAssembler
import com.mutx163.qingyu.pages.timetable.month.MonthViewDataSource
import java.io.IOException
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class DayMoveTest {
    private val start = LocalDate.parse("2026-09-07").atStartOfDay()
    private val move = DayMove(LocalDate.parse("2026-09-21"), LocalDate.parse("2026-10-03"))
    private val note = CourseSessionNote("带实验报告", true)
    private val math = Course("math", "数学", teacher = "李", location = "A101", dayOfWeek = 1, startSection = 1, endSection = 2,
        startTime = "08:00", endTime = "09:40", isOddWeek = true, sessionNotes = mapOf(3 to note))
    private val settings = TimetableSettings.defaults().copy(semesterStartDate = start)
    private val profile = TimetableProfile(id = "main", name = "主课表", courses = listOf(math), currentWeek = 1,
        settings = settings, createdAt = start, lastUsedAt = start)
    private val scheme = TimeScheme("autumn", "秋季", listOf(SectionTime("09:00", "09:45"),
        SectionTime("10:00", "10:45")), start, start)
    private val rule = ScheduleDateRule("r", "换季", scheme.id, "2026-10-01", "2026-12-31")
    private fun schedule(courses: List<Course>, moves: List<DayMove> = emptyList()) =
        DayMoveSchedule(courses, settings, moves, listOf(scheme), listOf(rule), emptyList())

    @Test fun moveUsesSourceAttendanceAndNotesButDestinationClock() {
        val courses = listOf(math, math.copy(id = "even", isOddWeek = false, isEvenWeek = true),
            math.copy(id = "off", suspendedWeeks = listOf(3)), math.copy(id = "custom", hasCustomTime = true))
        val resolved = schedule(courses, listOf(move)).resolve()
        assertTrue(resolved.none { it.dayOfWeek == 1 && it.isActiveInWeek(3) })
        assertTrue(resolved.single { it.id == math.id }.isActiveInWeek(5))
        val shifted = resolved.filter { it.dayMove == move }
        assertEquals(2, shifted.size)
        assertTrue(shifted.all { it.dayOfWeek == 6 && it.activeWeeks == listOf(4) })
        val regular = shifted.single { !it.hasCustomTime }
        assertEquals("09:00", regular.startTime)
        assertEquals("10:45", regular.endTime)
        assertEquals(mapOf(4 to note), regular.sessionNotes)
        assertEquals("08:00", shifted.single { it.hasCustomTime }.startTime)
        assertSame(courses, schedule(courses).resolve())
    }

    @Test fun conflictsBlockCreationButLaterUpdatesKeepBothCourses() {
        val busy = listOf(math, math.copy(id = "new", dayOfWeek = 6, isOddWeek = false))
        assertEquals(DayMoveIssue.OCCUPIED, schedule(busy).preview(move, false).issue)
        val changed = schedule(busy, listOf(move))
        assertEquals(2, changed.resolve().count { it.dayOfWeek == 6 && it.isActiveInWeek(4) })
        assertEquals(DayMoveIssue.OVERLAP, changed.preview(DayMove(move.to, move.to.plusDays(1)), false).issue)
        val original = schedule(listOf(math))
        assertEquals(DayMoveIssue.DAY_OFF, original.preview(move, true).issue)
        assertEquals(DayMoveIssue.EMPTY, original.preview(move.copy(from = move.from.plusWeeks(1)), false).issue)
        assertEquals(DayMoveIssue.OUTSIDE_TERM, original.preview(move.copy(to = move.to.plusYears(1)), false).issue)
        assertEquals(DayMoveIssue.SECTIONS, schedule(listOf(math.copy(endSection = 3))).preview(move, false).issue)
    }

    @Test fun profileRoundTripAndCancelPreserveOriginalCourse() {
        val store = TimetableStore(InMemoryKeyValueStore())
        store.saveProfiles(listOf(profile))
        val repo = TimetableRepository(store)
        val before = repo.snapshot
        assertFalse(profile.toJson().containsKey("dayMoves"))
        assertNull(repo.changeDayMove(before, move, false, false))
        assertEquals(DayMoveIssue.STALE, repo.changeDayMove(before, move, false, false))
        val restored = TimetableRepository(store)
        val saved = restored.snapshot.profiles.single()
        assertEquals(before.courses, saved.courses)
        assertEquals(listOf(move), TimetableProfile.fromJsonString(saved.toJsonString()).dayMoves)
        assertEquals(listOf(move), TimetableProfile.fromJsonLenient(saved.toJson()).dayMoves)
        assertTrue(restored.snapshot.scheduledCourses.any { it.dayMove == move })
        assertNull(restored.changeDayMove(restored.snapshot, move, true, false))
        assertEquals(before.courses, TimetableRepository(store).snapshot.scheduledCourses)
    }

    @Test fun viewsAgreeEvenWithOtherWeeksVisibleAndHolidayOverrideEnabled() {
        val store = TimetableStore(InMemoryKeyValueStore())
        store.saveProfiles(listOf(profile.copy(dayMoves = listOf(move))))
        val snapshot = TimetableRepository(store).snapshot
        val courses = snapshot.scheduledCourses
        val month = MonthViewDataSource(snapshot, start, holidayOverrideEnabled = true)
        assertTrue(WeekGridCourseMapping.coursesForDay(courses, 3, 1, true).isEmpty())
        assertTrue(WeekGridCourseMapping.coursesForDay(courses, 3, 6, true).isEmpty())
        assertTrue(DayViewDataAssembler.build(3, 1, courses, settings, showNonCurrentWeekCourses = true).agendaEntries.isEmpty())
        assertTrue(month.agenda(move.from.atStartOfDay()).isEmpty())
        assertEquals(move, WeekGridCourseMapping.coursesForDay(courses, 4, 6, true).single().dayMove)
        assertEquals(1, DayViewDataAssembler.build(4, 6, courses, settings).agendaEntries.size)
        val row = month.agenda(move.to.atStartOfDay()).single()
        assertEquals(move, row.course?.dayMove)
        assertFalse(row.isHoliday)
    }

    @Test fun failedSaveDoesNotPublishMove() {
        val backing = InMemoryKeyValueStore()
        TimetableStore(backing).saveProfiles(listOf(profile))
        val store = object : KeyValueStore by backing {
            override fun putString(key: String, value: String) {
                if (key == "timetable_profiles") throw IOException("disk full")
                backing.putString(key, value)
            }
        }
        val repo = TimetableRepository(TimetableStore(store))
        assertThrows(IOException::class.java) { repo.changeDayMove(repo.snapshot, move, false, false) }
        assertTrue(repo.snapshot.dayMoves.isEmpty())
    }
}
