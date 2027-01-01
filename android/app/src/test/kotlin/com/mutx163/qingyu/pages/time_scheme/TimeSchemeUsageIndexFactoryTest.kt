package com.mutx163.qingyu.pages.time_scheme

import com.mutx163.qingyu.app.TimeSchemePreview
import com.mutx163.qingyu.app.CourseTimeSource
import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.calendar.ScheduleDateRuleLogic
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.DayMove
import com.mutx163.qingyu.core.LocationKeyword
import com.mutx163.qingyu.core.LocationTimeGroup
import com.mutx163.qingyu.core.ScheduleDateRule
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.core.TimeScheme
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.core.TimetableSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 引用关系索引工厂（[TimeSchemeUsageIndexFactory]）的单测。
 *
 * 这一层最怕的是「漏一类占用」：漏掉的后果不是显示不准，而是**删除拦截失效**
 * （模板被删 → 课表取不到节次时间 → 周视图直接画不出来）。所以三类课程占用、
 * 停用地点分组、日期规则逐条钉住，并且钉住「键只填非空」的约定。
 */
class TimeSchemeUsageIndexFactoryTest {

    @Test
    fun `课表级绑定按 activeTimeSchemeId 归组`() {
        val index = TimeSchemeUsageIndexFactory.build(
            schemes = listOf(scheme("s1"), scheme("s2")),
            profiles = listOf(
                profile("p1", "一年级", activeSchemeId = "s1"),
                profile("p2", "二年级", activeSchemeId = "s1"),
                profile("p3", "三年级", activeSchemeId = "s2"),
                profile("p4", "四年级", activeSchemeId = null),
            ),
            locationGroups = emptyList(),
            dateRules = emptyList(),
        )
        assertEquals(listOf("一年级", "二年级"), index.directProfiles["s1"]!!.map { it.name })
        assertEquals(listOf("三年级"), index.directProfiles["s2"]!!.map { it.name })
        assertNull(index.directProfiles["p4"])
        // 缺键与空表等价：第 4 份档案没绑模板，不该出现任何键。
        assertFalse(index.directProfiles.containsKey("p4"))
    }

    @Test
    fun `三类课程占用各归一段`() {
        val groups = listOf(
            locationGroup("g1", "教学楼", timeSchemeId = "s1", keywords = listOf("教学楼")),
        )
        val index = TimeSchemeUsageIndexFactory.build(
            schemes = listOf(scheme("s1")),
            profiles = listOf(
                profile(
                    "p1",
                    "一年级",
                    activeSchemeId = "s1",
                    courses = listOf(
                        course("c1", "高数", location = ""),
                        course("c2", "英语", location = "教学楼 A101"),
                        course("c3", "物理", location = "", override = "s1"),
                    ),
                ),
            ),
            locationGroups = groups,
            dateRules = emptyList(),
        )
        assertEquals(listOf("物理"), index.overrideCourses["s1"]!!.map { it.courseName })
        assertEquals(listOf("英语"), index.locationCourses["s1"]!!.map { it.courseName })
        assertEquals(listOf("高数"), index.followMainCourses["s1"]!!.map { it.courseName })
        // 三条引用都要出现在有序全表里（编辑器预览取第一条用）。
        assertEquals(3, index.courseReferences("s1").size)
        assertTrue(index.courseReferences("s1").all { it.profileId == "p1" })
    }

    @Test
    fun `同名副本保留相同课程 ID 时引用仍归各自课表`() {
        val original = profile("p1", "秋季", "s1", listOf(course("c1", "高数")))
        val index = TimeSchemeUsageIndexFactory.build(
            schemes = listOf(scheme("s1")),
            profiles = listOf(original, original.copy(id = "p2")),
            locationGroups = emptyList(),
            dateRules = emptyList(),
        )
        assertEquals(listOf("p1", "p2"), index.courseReferences("s1").map { it.profileId })
    }

    @Test
    fun `未建模板也能预览目标课表从内置改为自定节次且固定课不变`() {
        val regular = course("c1", "高数")
        val fixed = course("c2", "英语").copy(hasCustomTime = true, startTime = "08:12", endTime = "09:32")
        val target = profile("p2", "秋季", null, listOf(regular, fixed))
        val preview = TimeSchemePreview(TimetableSnapshot(activeProfileId = "p1"))
        val next = target.settings.copy(sections = listOf(SectionTime("08:30", "09:15"), SectionTime("09:25", "10:10")))
        val changes = preview.impact(target, proposedSettings = next)
        val changed = changes.single { it.clockChanged }
        assertEquals("p2", changed.profileId)
        assertNull(changed.date)
        assertEquals(CourseTimeSource.BUILT_IN, changed.before.source)
        assertEquals(SectionTime("08:00", "09:40"), changed.before.clock)
        assertEquals(CourseTimeSource.PROFILE_SECTIONS, changed.after.source)
        assertEquals(SectionTime("08:30", "10:10"), changed.after.clock)
        val exception = changes.single { it.after.source == CourseTimeSource.FIXED }
        assertFalse(exception.clockChanged)
        assertEquals(SectionTime("08:12", "09:32"), exception.after.clock)
        assertEquals("08:00", target.settings.sections.first().startTime)
    }

    @Test
    fun `冬夏按实际日期含首尾日切换且保留地点与单条指定`() {
        val winter = scheme("winter").copy(sections = listOf(SectionTime("09:00", "09:45")))
        val rule = dateRule("r", "冬季", winter.id)
        val snapshot = TimetableSnapshot(
            timeSchemes = listOf(scheme("summer"), winter, scheme("east")),
            scheduleDateRules = listOf(rule),
            locationTimeGroups = listOf(locationGroup("g", "东区", "east", keywords = listOf("东楼"))),
        )
        val preview = TimeSchemePreview(snapshot)
        val target = profile("p", "秋季", "summer")
        val entry = course("c", "高数").copy(endSection = 1)
        val start = LocalDate.parse(rule.startDate)
        val end = LocalDate.parse(rule.endDate)
        assertEquals("08:00", preview.resolve(target, entry, start.minusDays(1)).clock?.startTime)
        assertEquals("09:00", preview.resolve(target, entry, start).clock?.startTime)
        assertEquals(rule, preview.resolve(target, entry, end).rule)
        assertEquals(CourseTimeSource.TIMETABLE, preview.resolve(target, entry, end.plusDays(1)).source)
        val east = entry.copy(location = "东楼101")
        assertEquals("g", preview.resolve(target, east, start).location?.groupId)
        val manual = preview.resolve(target, east.copy(timeSchemeIdOverride = winter.id), start)
        assertEquals(CourseTimeSource.OVERRIDE, manual.source)
        assertEquals("09:00", manual.clock?.startTime)
        val applied = preview.copy(
            lastAppliedSignature = ScheduleDateRuleLogic.appliedSignature(rule),
            importedRuleIds = listOf(rule.id), comboBaseSchemeId = "summer",
        )
        assertEquals("summer", applied.resolve(target, entry, start).scheme?.id)
        assertEquals("summer", applied.resolve(profile("p", "秋季", winter.id), entry, end.plusDays(1)).scheme?.id)
    }

    @Test
    fun `整天调课按移入日期比较模板改动并排除停课周`() {
        val entry = course("c", "高数").copy(endSection = 1, endWeek = 3, suspendedWeeks = listOf(3))
        val move = DayMove(LocalDate.of(2026, 9, 28), LocalDate.of(2026, 10, 1))
        val target = profile("p", "秋季", "summer", listOf(entry)).copy(
            dayMoves = listOf(move),
            settings = TimetableSettings(activeTimeSchemeId = "summer", semesterStartDate = move.from.atStartOfDay()),
        )
        val rule = dateRule("r", "冬季", "winter").copy(endDate = move.to.toString())
        val snapshot = TimetableSnapshot(timeSchemes = listOf(scheme("summer"), scheme("winter")), scheduleDateRules = listOf(rule))
        val edited = scheme("winter").copy(sections = listOf(SectionTime("09:00", "09:45")))
        val changes = TimeSchemePreview(snapshot).impact(
            target, TimeSchemePreview(snapshot.copy(timeSchemes = listOf(scheme("summer"), edited))),
        )
        assertEquals(2, changes.size)
        assertEquals(move.to, changes.single { it.clockChanged }.date)
        assertEquals(CourseTimeSource.DATE_RULE, changes.single { it.clockChanged }.after.source)
    }

    @Test
    fun `短模板只推算缺少的节次且跨午夜不截断`() {
        val target = profile("p", "秋季", "s1")
        val entry = course("c", "高数").copy(startSection = 2, endSection = 4)
        val original = scheme("s1")
        val preview = TimeSchemePreview(TimetableSnapshot(timeSchemes = listOf(original)))
        val result = preview.resolve(target, entry, null)
        assertEquals(3..4, result.missingSections)
        assertTrue(result.estimated)
        assertEquals(SectionTime("08:55", "11:30"), result.clock)
        assertEquals(2, original.sections.size)
        val late = original.copy(sections = listOf(SectionTime("23:15", "24:00")))
        val unavailable = TimeSchemePreview(TimetableSnapshot(timeSchemes = listOf(late))).resolve(target, entry, null)
        assertEquals(2..4, unavailable.missingSections)
        assertNull(unavailable.clock)
        assertFalse(unavailable.estimated)
    }

    @Test
    fun `停用的地点分组也算占用`() {
        val index = TimeSchemeUsageIndexFactory.build(
            schemes = listOf(scheme("s1")),
            profiles = emptyList(),
            locationGroups = listOf(
                locationGroup("g1", "曾用组", timeSchemeId = "s1", enabled = false),
            ),
            dateRules = emptyList(),
        )
        // 与 TimeSchemeLogic 同口径：停用的组重新启用就会复活这条模板，删了就回来不了。
        assertEquals(listOf("曾用组"), index.locationGroups["s1"]!!.map { it.name })
    }

    @Test
    fun `日期规则按 timeSchemeId 归组`() {
        val index = TimeSchemeUsageIndexFactory.build(
            schemes = listOf(scheme("s1")),
            profiles = emptyList(),
            locationGroups = emptyList(),
            dateRules = listOf(
                dateRule("d1", "期中周", "s1"),
                dateRule("d2", "期末周", "s2"),
            ),
        )
        assertEquals(listOf("期中周"), index.dateRules["s1"]!!.map { it.name })
        assertEquals(listOf("期末周"), index.dateRules["s2"]!!.map { it.name })
    }

    @Test
    fun `空输入得到空索引且每个键都缺省`() {
        val index = TimeSchemeUsageIndexFactory.build(emptyList(), emptyList(), emptyList(), emptyList())
        assertTrue(index.directProfiles.isEmpty())
        assertTrue(index.followMainCourses.isEmpty())
        assertTrue(index.overrideCourses.isEmpty())
        assertTrue(index.locationCourses.isEmpty())
        assertTrue(index.locationGroups.isEmpty())
        assertTrue(index.dateRules.isEmpty())
        assertTrue(index.courseReferences("s1").isEmpty())
    }

    @Test
    fun `没有引用的模板不出现键`() {
        val index = TimeSchemeUsageIndexFactory.build(
            schemes = listOf(scheme("s1"), scheme("s2")),
            profiles = listOf(profile("p1", "一年级", activeSchemeId = "s1")),
            locationGroups = emptyList(),
            dateRules = emptyList(),
        )
        assertTrue(index.directProfiles.containsKey("s1"))
        assertFalse(index.directProfiles.containsKey("s2"))
        assertFalse(index.courseReferences("s2").isNotEmpty())
    }

    @Test
    fun `有序全表按 Dart 的档案到课程顺序`() {
        val index = TimeSchemeUsageIndexFactory.build(
            schemes = listOf(scheme("s1")),
            profiles = listOf(
                profile(
                    "p1",
                    "一年级",
                    activeSchemeId = "s1",
                    courses = listOf(course("c1", "高数"), course("c2", "英语")),
                ),
                profile(
                    "p2",
                    "二年级",
                    activeSchemeId = "s1",
                    courses = listOf(course("c3", "物理")),
                ),
            ),
            locationGroups = emptyList(),
            dateRules = emptyList(),
        )
        assertEquals(
            listOf("高数", "英语", "物理"),
            index.courseReferences("s1").map { it.courseName },
        )
    }

    // ───────────────────── 测试夹具 ─────────────────────

    private fun scheme(id: String): TimeScheme {
        val now = LocalDateTime.of(2026, 10, 26, 8, 0)
        return TimeScheme(
            id = id,
            name = "模板-$id",
            sections = listOf(SectionTime("08:00", "08:45"), SectionTime("08:55", "09:40")),
            createdAt = now,
            updatedAt = now,
        )
    }

    private fun profile(
        id: String,
        name: String,
        activeSchemeId: String?,
        courses: List<Course> = emptyList(),
    ): TimetableProfile {
        val now = LocalDateTime.of(2026, 10, 26, 8, 0)
        return TimetableProfile(
            id = id,
            name = name,
            courses = courses,
            settings = TimetableSettings.defaults().copy(activeTimeSchemeId = activeSchemeId),
            currentWeek = 1,
            createdAt = now,
            lastUsedAt = now,
        )
    }

    private fun course(
        id: String,
        name: String,
        location: String = "",
        override: String? = null,
    ) = Course(
        id = id,
        name = name,
        teacher = "",
        location = location,
        dayOfWeek = 1,
        startSection = 1,
        endSection = 2,
        startTime = "08:00",
        endTime = "09:40",
        timeSchemeIdOverride = override,
    )

    private fun locationGroup(
        id: String,
        name: String,
        timeSchemeId: String,
        enabled: Boolean = true,
        keywords: List<String> = emptyList(),
    ) = LocationTimeGroup(
        id = id,
        name = name,
        timeSchemeId = timeSchemeId,
        enabled = enabled,
        keywords = keywords.map { LocationKeyword(it) },
    )

    private fun dateRule(id: String, name: String, timeSchemeId: String) = ScheduleDateRule(
        id = id,
        name = name,
        timeSchemeId = timeSchemeId,
        startDate = "2026-10-01",
        endDate = "2026-10-31",
    )
}
