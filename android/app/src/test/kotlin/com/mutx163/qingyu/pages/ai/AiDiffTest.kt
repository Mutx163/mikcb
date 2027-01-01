package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.TimetableProfile
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class AiDiffTest {
    @Test
    fun coursePreviewKeepsSourceObjectsAndAgentJsonContract() {
        val course = Course(id = "math", name = "Math", teacher = "", location = "A302", dayOfWeek = 1,
            startSection = 1, endSection = 2, startTime = "08:00", endTime = "09:40",
            startWeek = 1, endWeek = 16)
        val moved = course.copy(dayOfWeek = 3, startTime = "14:00", endTime = "15:40")
        val date = LocalDateTime.of(2027, 1, 4, 0, 0)
        val profile = TimetableProfile("profile", "Autumn", courses = listOf(course), currentWeek = 1,
            createdAt = date, lastUsedAt = date)
        val row = buildAiDiff(profile, profile.copy(courses = listOf(moved)), emptyMap()).single()

        assertSame(course, row.beforeCourse)
        assertSame(moved, row.afterCourse)
        assertEquals(setOf("name", "before", "after"), row.toJson().keys)
        assertEquals(row.before, row.toJson()["before"])
        assertEquals(row.after, row.toJson()["after"])
    }
}
