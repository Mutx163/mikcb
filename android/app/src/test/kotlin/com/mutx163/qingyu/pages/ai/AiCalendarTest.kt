package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.TimetableSettings
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class AiCalendarTest {
    private val monday = LocalDate.of(2027, 1, 4)
    private fun course() = Course("c", "Math", teacher = "", location = "A", dayOfWeek = 1,
        startSection = 1, endSection = 2, startTime = "09:00", endTime = "10:00", customWeeks = listOf(1), hasCustomTime = true)

    @Test fun fixedClockAndWeeksAreRespected() {
        val snapshot = TimetableSnapshot(courses = listOf(course()), settings = TimetableSettings.defaults().copy(semesterStartDate = monday.atStartOfDay()))
        assertEquals("09:00", AiCalendar.blocks(snapshot, monday, monday).single().start.toLocalTime().toString())
        assertTrue(AiCalendar.blocks(snapshot, monday.plusWeeks(1), monday.plusWeeks(1)).isEmpty())
    }
    @Test fun adjacencyIsNotConflict() {
        val a = AiTimeBlock("a", "a", "course", "", monday.atTime(9, 0), monday.atTime(10, 0))
        val b = a.copy(id = "b", start = monday.atTime(10, 0), end = monday.atTime(11, 0))
        assertTrue(AiCalendar.conflicts(listOf(a, b)).isEmpty())
    }
    @Test fun overlappingIntervalsDoNotCreatePhantomFreeTime() {
        val a = AiTimeBlock("a", "a", "course", "", monday.atTime(8, 0), monday.atTime(12, 0))
        val b = a.copy(id = "b", start = monday.atTime(9, 0), end = monday.atTime(10, 0))
        assertEquals(monday.atTime(12, 0), AiCalendar.freeSlots(listOf(a, b), monday, monday, 60).single().start)
    }
    @Test fun unconfirmedCalendarIsNotEmptySchedule() {
        assertThrows(IllegalArgumentException::class.java) { AiCalendar.blocks(TimetableSnapshot(), monday, monday) }
    }
    @Test fun dateBeforeTermIsNotFirstWeek() {
        val sunday = course().copy(dayOfWeek = 7)
        val snapshot = TimetableSnapshot(courses = listOf(sunday), settings = TimetableSettings.defaults().copy(semesterStartDate = monday.atStartOfDay()))
        assertTrue(AiCalendar.blocks(snapshot, monday.minusDays(1), monday.minusDays(1)).isEmpty())
    }
}
