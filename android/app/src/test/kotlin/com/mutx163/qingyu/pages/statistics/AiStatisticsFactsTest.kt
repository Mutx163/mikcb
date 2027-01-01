package com.mutx163.qingyu.pages.statistics

import com.mutx163.qingyu.core.Course
import org.junit.Assert.assertEquals
import org.junit.Test

class AiStatisticsFactsTest {
    @Test fun statisticsUseScheduledWeeksAndSuspensions() {
        val course = Course(id = "math", name = "Math", teacher = "Teacher", location = "A101", dayOfWeek = 1,
            startSection = 1, endSection = 2, startTime = "08:00", endTime = "09:40", color = "#123456", startWeek = 1, endWeek = 3, suspendedWeeks = listOf(2))
        val facts = AiStatisticsFacts.calculate(listOf(course), 2, 3)
        assertEquals(mapOf("courses" to 0, "sections" to 0), facts["weekly"])
        val trend = facts["trend"] as List<*>
        assertEquals(listOf(2, 0, 2), trend.map { (it as Map<*, *>)["sections"] })
        assertEquals(2, (facts["semester"] as Map<*, *>)["sections"])
    }
}
