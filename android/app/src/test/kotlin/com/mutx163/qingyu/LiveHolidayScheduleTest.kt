package com.mutx163.qingyu

import com.mutx163.qingyu.app.InMemoryKeyValueStore
import com.mutx163.qingyu.calendar.HolidayEntry
import com.mutx163.qingyu.calendar.HolidayPreferences
import com.mutx163.qingyu.calendar.HolidayType
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.live.LiveNativeSnapshotBuilder
import com.mutx163.qingyu.pages.live.LiveSnapshotBuilder
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveHolidayScheduleTest {
    private val newYear = LocalDateTime.of(2027, 1, 1, 8, 15)
    private val preferences = HolidayPreferences(InMemoryKeyValueStore())
    private val assets = generateSequence(File("").absoluteFile) { it.parentFile }
        .map { File(it, "android/app/src/main/assets/holidays") }.first { it.isDirectory }

    private fun snapshot(previous: String? = null): String {
        val holidays = LiveNativeSnapshotBuilder.readHolidays(preferences, newYear.minusDays(1)) { year ->
            File(assets, "$year.json").readText()
        }
        return LiveNativeSnapshotBuilder.buildJson(
            courses = emptyList(), settingsJson = emptyMap(), currentWeek = 1,
            semesterStartMillis = newYear.minusDays(4).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
            existingSnapshotJson = previous, holidays = holidays,
        )
    }

    private fun selected(json: String, date: LocalDateTime): String? {
        val root = MiniJson.parse(json) as Map<*, *>
        val schedule = LiveSchedulerTestSnapshot(
            currentWeek = 1,
            semesterStartMillis = root["semesterStartMillis"] as Long,
            holidayDates = (root["holidayDates"] as List<*>).filterIsInstance<String>().toSet(),
            adjustedWorkdayDates = (root["adjustedWorkdayDates"] as List<*>).filterIsInstance<String>().toSet(),
            holidayOverrideEnabled = root["holidayOverrideEnabled"] as Boolean,
            enableHolidayMarking = root["enableHolidayMarking"] as Boolean,
            courses = listOf(LiveSchedulerTestCourse("math", date.dayOfWeek.value, 1, 1, "08:00", "08:45", 1, 16)),
        )
        return liveSchedulerFindActiveSelection(schedule, date.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())?.courseId
    }

    @Test
    fun newYearIsSkippedAcrossYearBoundaryAndSettingsTakeEffectImmediately() {
        val initial = snapshot()
        val monday = newYear.plusDays(3)
        assertNull(selected(initial, newYear))
        assertEquals("math", selected(initial, monday))
        val off = LiveSnapshotBuilder.withSettings(initial, mapOf("enableHolidayMarking" to false))!!
        assertEquals("math", selected(off, newYear))
        val override = LiveSnapshotBuilder.withSettings(off, mapOf("holidayOverrideEnabled" to true))!!
        assertNull(selected(override, monday))
    }

    @Test
    fun customMakeupWinsOverHolidayAndOverrideUntilRemoved() {
        preferences.saveCustomHolidays(listOf(HolidayEntry(newYear, "补课", HolidayType.AdjustedWorkday, "custom-1")))
        val makeup = LiveSnapshotBuilder.withSettings(snapshot(), mapOf("holidayOverrideEnabled" to true))!!
        assertEquals("math", selected(makeup, newYear))
        preferences.saveCustomHolidays(emptyList())
        assertNull(selected(snapshot(makeup), newYear))
    }
}
