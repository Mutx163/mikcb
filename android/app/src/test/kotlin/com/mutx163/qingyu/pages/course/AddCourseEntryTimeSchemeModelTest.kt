package com.mutx163.qingyu.pages.course

import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.LocationKeyword
import com.mutx163.qingyu.core.LocationTimeGroup
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.core.TimeScheme
import com.mutx163.qingyu.core.TimetableSettings
import java.time.LocalDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「时间模板行的生效解析」契约（发布版 `add_course_screen.dart:1300-1360`）。
 *
 * 钉三件事：优先级（覆盖 > 地点组 > 课表默认）、节数上界（C2：候选节次按解析模板算）、
 * 钟点提示（C1：显示保存后真正会用的钟点；适配脚本钉住的权威时间优先）。
 */
class AddCourseEntryTimeSchemeModelTest {

    private fun scheme(id: String, name: String, count: Int): TimeScheme {
        val now = LocalDateTime.of(2026, 11, 1, 8, 0)
        return TimeScheme(
            id = id,
            name = name,
            sections = (1..count).map { i ->
                val startMin = 8 * 60 + (i - 1) * 55
                SectionTime(
                    // 显式 Locale.ROOT：默认 Locale 会把数字本地化成非 ASCII 字形，
                    // 与断言里的 "08:00" 这类期望值不一致（LocaleFormatGuardTest 抓的）。
                    startTime = "%02d:%02d".format(Locale.ROOT, startMin / 60, startMin % 60),
                    endTime = "%02d:%02d".format(Locale.ROOT, (startMin + 45) / 60, (startMin + 45) % 60),
                )
            },
            createdAt = now,
            updatedAt = now,
        )
    }

    private fun settings(activeId: String?) = TimetableSettings(activeTimeSchemeId = activeId)

    private fun group(id: String, name: String, schemeId: String, keyword: String) = LocationTimeGroup(
        id = id,
        name = name,
        timeSchemeId = schemeId,
        keywords = listOf(LocationKeyword(pattern = keyword)),
    )

    private val twoSections = Course(
        id = "a", name = "Math", teacher = "Lee", location = "North 101", dayOfWeek = 1,
        startSection = 1, endSection = 2, startTime = "07:00", endTime = "07:50",
    )

    private fun saved(
        course: Course = twoSections,
        settings: TimetableSettings = TimetableSettings(),
        schemes: List<TimeScheme> = emptyList(),
        groups: List<LocationTimeGroup> = emptyList(),
        endSection: Int = course.endSection,
    ): Course {
        val state = AddCourseFormLogic.buildInitialState(initialCourse = course)
        return AddCourseFormLogic.buildSavePayload(
            initialCourse = course, courseGroup = null, name = state.sharedName, shortName = state.sharedShortName,
            description = state.sharedDescription, color = state.color, courseNature = state.courseNature,
            entries = listOf(state.entries.single().copy(endSection = endSection)),
            clockResolver = { entry ->
                AddCourseEntryTimeSchemeLogic.resolve(
                    schemes, settings, groups, entry.timeSchemeIdOverride, entry.location,
                    entry.startSection, entry.endSection, entry.originalCourse,
                ).clock
            },
        ).courses.single()
    }

    @Test
    fun `late section fallback ends at midnight without wrapping the start`() {
        val info = AddCourseEntryTimeSchemeLogic.resolve(
            schemes = emptyList(),
            settings = TimetableSettings(sections = List(20) { SectionTime("", "") }),
            timeSchemeIdOverride = null,
            location = "",
            startSection = 19,
            endSection = 20,
        )
        assertEquals("22:20" to "24:00", info.clock.startTime to info.clock.endTime)
    }

    @Test
    fun `without a scheme saving two sections takes the end from the second bell`() {
        val course = saved()
        assertEquals("08:00" to "09:40", course.startTime to course.endTime)
    }

    @Test
    fun `when the matched location scheme is too short both bells fall back to timetable sections`() {
        val timetable = TimetableSettings(sections = listOf(SectionTime("10:10", "10:55"), SectionTime("11:05", "11:50")))
        val course = saved(
            settings = timetable, schemes = listOf(scheme("short", "North", 1)),
            groups = listOf(group("north", "North", "short", "North")),
        )
        assertEquals("10:10" to "11:50", course.startTime to course.endTime)
    }

    @Test
    fun `when timetable bells are missing unchanged valid original stays and changed sections use linear fallback`() {
        val unchanged = saved(
            course = twoSections.copy(startSection = 3, endSection = 4),
            settings = TimetableSettings(sections = emptyList()),
        )
        assertEquals("07:00" to "07:50", unchanged.startTime to unchanged.endTime)

        val changed = saved(
            course = twoSections.copy(startSection = 3, endSection = 3),
            settings = TimetableSettings(sections = emptyList()),
            endSection = 4,
        )
        assertEquals("09:50" to "11:30", changed.startTime to changed.endTime)
    }

    @Test
    fun `pinned times survive fallback until a section changes`() {
        val pinned = twoSections.copy(hasCustomTime = true)
        val info = AddCourseEntryTimeSchemeLogic.resolve(
            schemes = emptyList(), settings = settings(null), timeSchemeIdOverride = null,
            location = pinned.location, startSection = 1, endSection = 2, originalCourse = pinned,
        )
        assertEquals("07:00-07:50", info.clockHint)
        val unchanged = saved(pinned)
        assertEquals("07:00" to "07:50", unchanged.startTime to unchanged.endTime)
        assertTrue(unchanged.hasCustomTime)
        val moved = saved(pinned, endSection = 3)
        assertEquals("08:00" to "10:45", moved.startTime to moved.endTime)
        assertEquals(false, moved.hasCustomTime)
    }

    @Test
    fun `editing sections beyond the default timetable keeps valid original clock`() {
        val late = twoSections.copy(
            startSection = 10,
            endSection = 11,
            startTime = "19:55",
            endTime = "21:35",
            hasCustomTime = false,
        )
        val result = saved(course = late, settings = TimetableSettings())
        assertEquals("19:55" to "21:35", result.startTime to result.endTime)
    }

    @Test
    fun `extending past the default last bell anchors from the last known bell`() {
        val moved = saved(
            course = twoSections.copy(startSection = 10, endSection = 10, startTime = "19:55", endTime = "20:40"),
            settings = TimetableSettings(),
            endSection = 11,
        )
        assertEquals("19:55" to "21:35", moved.startTime to moved.endTime)
    }

    @Test
    fun `parsed scheme with empty placeholder section preserves later index and avoids blank clock`() {
        val parsed = TimeScheme.fromJsonString(
            """{"id":"hole","name":"残缺模板","sections":[{"startTime":"08:00","endTime":"08:45"},{},{"startTime":"10:00","endTime":"10:45"}]}""",
        )
        assertEquals("", parsed.sections[1].startTime)
        assertEquals("", parsed.sections[1].endTime)

        val sectionThree = AddCourseEntryTimeSchemeLogic.resolve(
            schemes = listOf(parsed),
            settings = TimetableSettings(activeTimeSchemeId = parsed.id, sections = parsed.sections),
            locationTimeGroups = emptyList(),
            timeSchemeIdOverride = null,
            location = "",
            startSection = 3,
            endSection = 3,
        )
        assertEquals("10:00" to "10:45", sectionThree.clock.startTime to sectionThree.clock.endTime)
        assertEquals("10:00-10:45", sectionThree.clockHint)

        val holeInfo = AddCourseEntryTimeSchemeLogic.resolve(
            schemes = listOf(parsed),
            settings = TimetableSettings(activeTimeSchemeId = parsed.id, sections = parsed.sections),
            locationTimeGroups = emptyList(),
            timeSchemeIdOverride = null,
            location = "",
            startSection = 1,
            endSection = 2,
            originalCourse = twoSections.copy(startTime = "08:00", endTime = "09:40"),
        )
        assertNull(holeInfo.clockHint)
        assertEquals("08:00" to "09:40", holeInfo.clock.startTime to holeInfo.clock.endTime)

        val holeWithTimetable = saved(
            course = twoSections.copy(startTime = "08:00", endTime = "09:40"),
            settings = TimetableSettings(
                activeTimeSchemeId = parsed.id,
                sections = listOf(SectionTime("09:00", "09:45"), SectionTime("09:55", "10:40")),
            ),
            schemes = listOf(parsed),
        )
        assertEquals("09:00" to "10:40", holeWithTimetable.startTime to holeWithTimetable.endTime)

        val newOnHole = AddCourseEntryTimeSchemeLogic.resolve(
            schemes = listOf(parsed),
            settings = TimetableSettings(activeTimeSchemeId = parsed.id, sections = parsed.sections),
            locationTimeGroups = emptyList(),
            timeSchemeIdOverride = null,
            location = "",
            startSection = 1,
            endSection = 2,
            originalCourse = null,
        )
        assertEquals("08:00" to "09:40", newOnHole.clock.startTime to newOnHole.clock.endTime)
    }

    @Test
    fun `显式覆盖优先于地点组与课表默认`() {
        val a = scheme("a", "A 模板", 12)
        val b = scheme("b", "B 模板", 18)
        val c = scheme("c", "C 模板", 10)
        val info = AddCourseEntryTimeSchemeLogic.resolve(
            schemes = listOf(a, b, c),
            settings = settings("c"),
            locationTimeGroups = listOf(group("g1", "主楼组", "a", "主楼")),
            timeSchemeIdOverride = "b",
            location = "主楼302",
            startSection = 1,
            endSection = 2,
        )
        assertEquals("B 模板", info.effectiveSchemeName)
        assertEquals("覆盖模板的节数决定候选上界（C2）", 18, info.sectionCount)
        assertEquals(AddCourseEntryTimeSchemeSource.OVERRIDE, info.autoSource)
        assertEquals("第1~2节 08:00-09:40", "08:00-09:40", info.clockHint)
    }

    @Test
    fun `跟随自动且地点命中时按地点组解析`() {
        val a = scheme("a", "主楼模板", 16)
        val c = scheme("c", "课表模板", 12)
        val info = AddCourseEntryTimeSchemeLogic.resolve(
            schemes = listOf(a, c),
            settings = settings("c"),
            locationTimeGroups = listOf(group("g1", "主楼组", "a", "主楼")),
            timeSchemeIdOverride = null,
            location = "主楼302",
            startSection = 1,
            endSection = 2,
        )
        assertEquals("主楼模板", info.effectiveSchemeName)
        assertEquals(AddCourseEntryTimeSchemeSource.LOCATION_GROUP, info.autoSource)
        assertEquals("主楼组", info.autoGroupName)
        assertEquals("主楼模板", info.autoSchemeName)
        assertEquals(16, info.sectionCount)
    }

    @Test
    fun `跟随自动且无地点命中时回落课表默认`() {
        val c = scheme("c", "课表模板", 12)
        val info = AddCourseEntryTimeSchemeLogic.resolve(
            schemes = listOf(c),
            settings = settings("c"),
            timeSchemeIdOverride = null,
            location = "不知道在哪",
            startSection = 1,
            endSection = 2,
        )
        assertEquals("课表模板", info.effectiveSchemeName)
        assertEquals(AddCourseEntryTimeSchemeSource.TIMETABLE, info.autoSource)
        assertEquals(12, info.sectionCount)
    }

    @Test
    fun `解析不到模板时不显示钟点也不给节数上界`() {
        val info = AddCourseEntryTimeSchemeLogic.resolve(
            schemes = emptyList(),
            settings = settings(null),
            timeSchemeIdOverride = null,
            location = "",
            startSection = 1,
            endSection = 2,
        )
        assertEquals(AddCourseEntryTimeSchemeSource.NONE, info.autoSource)
        assertEquals(0, info.sectionCount)
        assertNull(info.clockHint)
        assertNull(info.effectiveSchemeName)
    }

    @Test
    fun `适配脚本钉住的权威时间优先于模板铃点`() {
        val c = scheme("c", "课表模板", 12)
        val pinned = Course(
            id = "c-1",
            name = "高数",
            teacher = "",
            location = "主楼302",
            dayOfWeek = 1,
            startSection = 1,
            endSection = 2,
            startTime = "07:00",
            endTime = "07:40",
            hasCustomTime = true,
        )
        val info = AddCourseEntryTimeSchemeLogic.resolve(
            schemes = listOf(c),
            settings = settings("c"),
            timeSchemeIdOverride = null,
            location = "主楼302",
            startSection = 1,
            endSection = 2,
            originalCourse = pinned,
        )
        assertEquals("钉住的权威钟点必须优先（C1）", "07:00-07:40", info.clockHint)
        val moved = AddCourseEntryTimeSchemeLogic.resolve(
            schemes = listOf(c),
            settings = settings("c"),
            timeSchemeIdOverride = null,
            location = "主楼302",
            startSection = 2,
            endSection = 3,
            originalCourse = pinned,
        )
        assertTrue("节次一变就回模板铃点", moved.clockHint != "07:00-07:40")
    }

    @Test
    fun `节次越界时不给钟点提示`() {
        val c = scheme("c", "小模板", 2)
        val info = AddCourseEntryTimeSchemeLogic.resolve(
            schemes = listOf(c),
            settings = settings("c"),
            timeSchemeIdOverride = null,
            location = "",
            startSection = 1,
            endSection = 6,
        )
        assertNull("结束节次越过模板节数时不拼钟点", info.clockHint)
        assertEquals(2, info.sectionCount)
    }
}
