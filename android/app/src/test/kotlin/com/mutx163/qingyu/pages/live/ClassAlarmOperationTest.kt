package com.mutx163.qingyu.pages.live

import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.core.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class ClassAlarmOperationTest {
    private val date = LocalDate.of(2027, 1, 4)
    private val now = date.minusDays(1).atStartOfDay()
    private val course = Course("c", "Course", "Short", "Teacher", "Room", 1, 1, 1, "00:20", "01:00", hasCustomTime = true)
    private val snapshot = TimetableSnapshot(activeProfileId = "a", courses = listOf(course),
        settings = TimetableSettings(semesterStartDate = date.atStartOfDay()))

    @Test fun crossesMidnightAndUsesTheExistingWeeklyClockContract() {
        val plan = ClassAlarmOperation.plan(snapshot, "c", date, 30, null, now)
        assertEquals(23, plan.hour)
        assertEquals(50, plan.minute)
        assertEquals(listOf(1), plan.repeatDays)
        assertEquals("Short", plan.label)
        assertFalse(plan.skipUi)
        assertEquals(15, ClassAlarmOperation.plan(snapshot, "c", date, 30, 75, now).minute)
    }

    @Test fun resolvedSectionTimesReplaceStaleCourseTimes() {
        val resolved = snapshot.copy(courses = listOf(course.copy(hasCustomTime = false)),
            settings = snapshot.settings.copy(sections = listOf(SectionTime("10:00", "10:45"))))
        assertEquals(9, ClassAlarmOperation.plan(resolved, "c", date, 30, null, now).hour)
        assertEquals(30, ClassAlarmOperation.plan(resolved, "c", date, 30, null, now).minute)
    }

    @Test fun missingPastAndReadOnlyOccurrencesCannotOpenAClockSave() {
        assertThrows(IllegalArgumentException::class.java) { ClassAlarmOperation.plan(snapshot, "missing", date, 30, null, now) }
        assertThrows(IllegalArgumentException::class.java) { ClassAlarmOperation.plan(snapshot, "c", date, 30, null, date.atTime(1, 0)) }
        val profile = TimetableProfile("a", "a", courses = listOf(course), currentWeek = 1,
            createdAt = LocalDateTime.of(2027, 1, 1, 0, 0), lastUsedAt = now, profileKind = TimetableProfileKind.PARTNER_IMPORTED)
        assertThrows(IllegalArgumentException::class.java) { ClassAlarmOperation.plan(snapshot.copy(profiles = listOf(profile)), "c", date, 30, null, now) }
    }
}
