package com.mutx163.qingyu.pages.import.warehouse

import com.mutx163.qingyu.app.InMemoryKeyValueStore
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.core.TimeScheme
import com.mutx163.qingyu.pages.import.ImportConfirmation
import com.mutx163.qingyu.core.TimetableProfileDraft
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** AI 截图导入的核对、确认与目标课表隔离。 */
class AiImageImportApplyTest {

    private val start = LocalDate.of(2026, 9, 7)
    private val screenshot = parseAiImageImportJson(
        """{"schema":"mikcb_ai_import_v1","courses":[{"name":"英语","dayOfWeek":2,"customWeeks":[2]}]}""",
    )

    @Test
    fun `截图核对时切换课表不应改写另一张表`() {
        val repository = sharedSchemeRepository()
        val session = ImportConfirmation(repository, "p1")
        val baseline = session.baseline
        val draft = requireNotNull(AiImageImportApply.review(session, screenshot))
        repository.replaceAllProfilesAndSettings(baseline.profiles, "p2", baseline.settings)
        val switched = repository.snapshot
        val event = requireNotNull(draft.withStartDate(start).confirmation())
        assertEquals(ImportConfirmation.Result.Rejected("import_target_changed"), session.confirm(event))
        assertEquals(switched, repository.snapshot)
        assertEquals(listOf("数学"), repository.snapshot.courses.map { it.name })
    }

    @Test
    fun `首启识别失败可重新粘贴 缺开学日不允许确认 取消不写盘`() {
        val raw = InMemoryKeyValueStore()
        val repository = TimetableRepository(TimetableStore(raw))
        val session = ImportConfirmation(repository, TimetableRepository.DEFAULT_PROFILE_ID)
        val before = raw.rawSnapshot()
        assertNull(AiImageImportApply.review(session, parseAiImageImportJson("{")))
        val draft = requireNotNull(AiImageImportApply.review(session, screenshot))
        assertTrue(draft.showCalendar)
        assertNull(draft.confirmation())
        assertTrue(session.cancel())
        val event = requireNotNull(draft.withStartDate(start).confirmation())
        assertSame(ImportConfirmation.Result.Unavailable, session.confirm(event))
        assertEquals(before, raw.rawSnapshot())
    }

    @Test
    fun `新表返回纠错后沿用校历和作息 只导入核对过的课程且旧表不变`() {
        val raw = InMemoryKeyValueStore()
        val repository = TimetableRepository(TimetableStore(raw))
        repository.addCourse(course("old"))
        val old = TimetableRepository(TimetableStore(raw)).snapshot.profiles.single()
        val profile = TimetableProfileDraft("new", old.name, old.id, TimetableSettings(sections = twoSections()))
        val session = ImportConfirmation(repository, profile.id, profile)
        val before = raw.rawSnapshot()
        val first = requireNotNull(AiImageImportApply.review(session, screenshot)).withStartDate(start)
        val edited = first.copy(
            editedSections = listOf(SectionTime("08:30", "09:15"), SectionTime("09:25", "10:10")),
            calendar = first.calendar.copy(weekOffset = 1),
        )
        val corrected = parseAiImageImportJson(
            """{"schema":"mikcb_ai_import_v1","courses":[{"name":"物理","endSection":3,"customWeeks":[2,4]}]}""",
        )
        val review = requireNotNull(AiImageImportApply.review(session, corrected, edited))
        assertTrue(review.sectionsExpanded)
        assertEquals(true, review.firstTime?.estimated)
        assertEquals(start.plusWeeks(2), review.alignment.firstLesson?.date)
        val event = requireNotNull(review.confirmation())
        assertEquals(before, raw.rawSnapshot())
        assertEquals(ImportConfirmation.Result.Applied(profile.id, 1), session.confirm(event))
        val saved = TimetableRepository(TimetableStore(raw)).snapshot
        assertEquals(profile.id, saved.activeProfileId)
        assertEquals(old, saved.profiles.first { it.id == old.id })
        assertEquals(start.atStartOfDay(), saved.settings.semesterStartDate)
        assertEquals(3, saved.settings.sections.size)
        assertEquals("物理", saved.courses.single().name)
        assertEquals(listOf(3, 5), saved.courses.single().customWeeks)
        assertEquals("08:30", saved.courses.single().startTime)
        assertEquals(review.firstTime?.clock?.endTime, saved.courses.single().endTime)
        assertEquals(event.courses.single().id, saved.courses.single().id)
    }

    private fun course(
        id: String,
        name: String = "数学",
        dayOfWeek: Int = 1,
        startSection: Int = 1,
        endSection: Int = 2,
    ) = Course(
        id = id,
        name = name,
        teacher = "张老师",
        location = "A101",
        dayOfWeek = dayOfWeek,
        startSection = startSection,
        endSection = endSection,
        startTime = "08:00",
        endTime = "09:40",
    )

    private fun twoSections() = listOf(
        SectionTime("08:00", "08:45"),
        SectionTime("08:55", "09:40"),
    )

    /** 两张课表共用同一套模板 ts1，用于检查确认目标是否隔离。 */
    private fun sharedSchemeRepository(): TimetableRepository {
        val sections = twoSections()
        val scheme = TimeScheme(
            id = "ts1",
            name = "作息A",
            sections = sections,
            createdAt = LocalDateTime.of(2026, 9, 1, 0, 0),
            updatedAt = LocalDateTime.of(2026, 9, 1, 0, 0),
        )
        val settings = TimetableSettings.defaults().copy(
            activeTimeSchemeId = "ts1",
            sections = sections,
        )
        val p1 = TimetableProfile(
            id = "p1",
            name = "我的课表",
            courses = emptyList(),
            settings = settings,
            currentWeek = 1,
            createdAt = LocalDateTime.of(2026, 9, 1, 0, 0),
            lastUsedAt = LocalDateTime.of(2026, 9, 1, 0, 0),
        )
        val p2 = TimetableProfile(
            id = "p2",
            name = "另一张课表",
            courses = listOf(course("p2-course")),
            settings = settings,
            currentWeek = 1,
            createdAt = LocalDateTime.of(2026, 9, 1, 0, 0),
            lastUsedAt = LocalDateTime.of(2026, 9, 1, 0, 0),
        )
        val raw = InMemoryKeyValueStore(
            mapOf(
                TimetableStore.KEY_PROFILES to MiniJson.encode(listOf(p1.toJson(), p2.toJson())),
                TimetableStore.KEY_TIME_SCHEMES to MiniJson.encode(listOf(scheme.toJson())),
                TimetableStore.KEY_ACTIVE_PROFILE_ID to "p1",
            ),
        )
        return TimetableRepository(TimetableStore(raw))
    }
}
