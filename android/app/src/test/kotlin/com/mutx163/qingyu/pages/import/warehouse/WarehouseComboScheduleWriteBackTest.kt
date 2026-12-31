package com.mutx163.qingyu.pages.import.warehouse

import com.mutx163.qingyu.app.InMemoryKeyValueStore
import com.mutx163.qingyu.app.KeyValueStore
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.calendar.ScheduleDateRuleLogic
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.ScheduleDateRule
import com.mutx163.qingyu.core.SectionTime
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WarehouseComboScheduleWriteBackTest {

    private val baseSchemeName = "测试大学 导入作息"
    private val basePayload = """[
        {"number":1,"startTime":"08:00","endTime":"08:45"},
        {"number":2,"startTime":"08:55","endTime":"09:40"},
        {"number":3,"startTime":"14:00","endTime":"14:45"},
        {"number":4,"startTime":"14:55","endTime":"15:40"}
    ]""".trimIndent()

    private class Env {
        val raw = InMemoryKeyValueStore()
        val repo = TimetableRepository(TimetableStore(raw))
        val prefs = InMemoryKeyValueStore()
    }

    private fun Env.seedBase(): Pair<List<com.mutx163.qingyu.core.SectionTime>, String> {
        val base = WarehousePresetTimeSlotsWriteBack.applyPayload(repo, basePayload, baseSchemeName)
            as WarehousePresetTimeSlotsWriteBack.PayloadResult.Applied
        return base.sections to base.schemeId
    }

    private val comboPayload = """{
        "name": "冬夏令时",
        "publicSchedules": [
            {
                "name": "夏令时",
                "startDate": "2026-05-01",
                "endDate": "2026-09-30",
                "defaultClassDuration": 45,
                "defaultBreakDuration": 10,
                "timeSlots": [
                    {"number":3,"startTime":"14:30","endTime":"15:15"},
                    {"number":4,"startTime":"15:25","endTime":"16:10"}
                ]
            },
            {
                "name": "冬令时",
                "startDate": "2026-10-01",
                "endDate": "2027-04-30",
                "timeSlots": [
                    {"number":3,"startTime":"14:00","endTime":"14:45"},
                    {"number":4,"startTime":"14:50","endTime":"15:35"}
                ]
            }
        ]
    }""".trimIndent()

    @Test
    fun rejectedRepeatImportDoesNotChangeTemplatesOrOtherProfiles() {
        val raw = InMemoryKeyValueStore()
        val repo = TimetableRepository(TimetableStore(raw))
        val now = LocalDateTime.of(2026, 6, 1, 9, 0)
        val base = WarehousePresetTimeSlotsWriteBack.applyPayload(repo, basePayload, baseSchemeName)
            as WarehousePresetTimeSlotsWriteBack.PayloadResult.Applied
        repo.addCourse(Course(
            id = "physics", name = "物理", teacher = "李", location = "A101", dayOfWeek = 3,
            startSection = 3, endSection = 3, startTime = "14:00", endTime = "14:45",
        ))
        val first = repo.snapshot.profiles.single()
        repo.replaceAllProfilesAndSettings(listOf(first, first.copy(id = "second")), first.id, first.settings)
        fun import(payload: String) = WarehouseComboScheduleWriteBack.applyPayload(
            repo, payload, base.sections, base.schemeId, baseSchemeName, raw, now,
        )
        assertTrue(import(comboPayload) is WarehouseComboScheduleWriteBack.PayloadResult.Applied)
        val extended = repo.createTimeScheme("五节课", base.sections + SectionTime("16:00", "16:45"))
        val third = first.copy(
            id = "third", settings = first.settings.copy(activeTimeSchemeId = extended.id, sections = extended.sections),
            courses = listOf(first.courses.single().copy(startSection = 5, endSection = 5, startTime = "16:00", endTime = "16:45")),
        )
        repo.replaceAllProfilesAndSettings(repo.snapshot.profiles + third, first.id, repo.snapshot.settings)
        WarehousePresetTimeSlotsWriteBack.applyPayload(repo, basePayload, baseSchemeName)
        val before = repo.snapshot
        val disk = raw.rawSnapshot()
        var notifications = 0
        repo.observe { notifications++ }
        val result = import(comboPayload.replace("14:30", "14:40"))
        assertTrue(result is WarehouseComboScheduleWriteBack.PayloadResult.Failed)
        val reopened = TimetableRepository(TimetableStore(raw))
        assertEquals(listOf("14:00", "14:30", "16:00"), reopened.snapshot.profiles.map { it.courses.single().startTime })
        assertEquals(before, repo.snapshot)
        assertEquals(disk, raw.rawSnapshot())
        assertEquals(0, notifications)
    }

    @Test
    fun failedSignatureWriteRollsBackEntireCombo() {
        val raw = InMemoryKeyValueStore()
        val failing = object : KeyValueStore by raw {
            override fun putString(key: String, value: String) {
                if (key == TimetableStore.KEY_DATE_RULE_SIGNATURE) throw java.io.IOException("signature")
                raw.putString(key, value)
            }
        }
        val repo = TimetableRepository(TimetableStore(failing))
        val base = WarehousePresetTimeSlotsWriteBack.applyPayload(repo, basePayload, baseSchemeName)
            as WarehousePresetTimeSlotsWriteBack.PayloadResult.Applied
        val before = repo.snapshot
        val disk = raw.rawSnapshot()
        var notifications = 0
        repo.observe { notifications++ }
        val result = WarehouseComboScheduleWriteBack.applyPayload(
            repo, comboPayload, base.sections, base.schemeId, baseSchemeName, failing, LocalDateTime.of(2026, 6, 1, 9, 0),
        )
        assertTrue(result is WarehouseComboScheduleWriteBack.PayloadResult.Failed)
        assertEquals(before, repo.snapshot)
        assertEquals(disk, raw.rawSnapshot())
        assertEquals(0, notifications)
    }

    @Test
    fun `请求解包透传字段且拦截不可信 requestId`() {
        val req = warehouseComboScheduleRequest(
            """{"type":"saveComboSchedule","requestId":"combo_1","payload":"{\"publicSchedules\":[]}"}""",
        )
        assertNotNull(req)
        assertEquals("combo_1", req!!.requestId)
        assertEquals("""{"publicSchedules":[]}""", req.payload)

        assertEquals(null, warehouseComboScheduleRequest("""{"type":"other","requestId":"a","payload":"{}"}"""))
        assertEquals(null, warehouseComboScheduleRequest("""{"type":"saveComboSchedule","requestId":"a'b","payload":"{}"}"""))
        assertEquals(null, warehouseComboScheduleRequest("""{"type":"saveComboSchedule","requestId":"a","payload":123}"""))
    }

    @Test
    fun `夏令时差量合并覆盖下午节次 保留未覆盖基础节次 并按今天日期套用`() {
        val env = Env()
        val (baseSections, baseId) = env.seedBase()
        var seq = 0

        val result = WarehouseComboScheduleWriteBack.applyPayload(
            repository = env.repo,
            payload = comboPayload,
            baseSections = baseSections,
            baseSchemeId = baseId,
            baseSchemeName = baseSchemeName,
            prefs = env.prefs,
            now = LocalDateTime.of(2026, 6, 1, 9, 0),
            idFactory = { "rule-${seq++}" },
        )
        assertTrue("应为 Applied，实际 $result", result is WarehouseComboScheduleWriteBack.PayloadResult.Applied)
        result as WarehouseComboScheduleWriteBack.PayloadResult.Applied
        assertEquals(2, result.schemeIds.size)
        assertEquals(2, result.ruleCount)

        val snap = env.repo.snapshot
        val summer = snap.timeSchemes.first { it.name == "$baseSchemeName - 夏令时" }
        val winter = snap.timeSchemes.first { it.name == "$baseSchemeName - 冬令时" }
        assertEquals(4, summer.sections.size)
        // 差量合并：第 1、2 节沿用基础骨架，第 3、4 节用夏令时覆盖值
        assertEquals("08:00", summer.sections[0].startTime)
        assertEquals("08:55", summer.sections[1].startTime)
        assertEquals("14:30", summer.sections[2].startTime)
        assertEquals("15:15", summer.sections[2].endTime)
        assertEquals("15:25", summer.sections[3].startTime)
        assertEquals("14:50", winter.sections[3].startTime)

        // 当前档案默认作息切到今天的夏令时
        assertEquals(summer.id, snap.settings.activeTimeSchemeId)
        assertEquals(result.activeSchemeId, summer.id)
        assertEquals(4, snap.settings.sections.size)
        assertEquals("14:30", snap.settings.sections[2].startTime)

        // 规则持久化，且下次冷启动自动换档签名已对齐（不会下次启动再重排一遍）
        val rules = snap.scheduleDateRules
        assertEquals(2, rules.size)
        val summerRule = rules.first { it.name == "夏令时" }
        assertEquals("rule-0", summerRule.id)
        assertEquals(
            ScheduleDateRuleLogic.appliedSignature(summerRule),
            env.prefs.getString(WAREHOUSE_DATE_RULE_SIGNATURE_PREF_KEY),
        )
        // 到冬季日期 match 命中冬令时
        val winterHit = ScheduleDateRuleLogic.match(LocalDateTime.of(2026, 11, 1, 9, 0), rules)
        assertEquals(winter.id, winterHit?.timeSchemeId)
    }

    @Test
    fun `同名区间使用各自的铃点且重复导入不增加模板`() {
        val env = Env()
        val (sections, baseId) = env.seedBase()
        val payload = comboPayload.replace("冬令时", "夏令时")
        for ((month, startTime) in listOf(6 to "14:30", 11 to "14:00")) {
            val result = WarehouseComboScheduleWriteBack.applyPayload(
                env.repo, payload, sections, baseId, baseSchemeName, env.prefs,
                now = LocalDateTime.of(2026, month, 1, 9, 0),
            )
            assertTrue(result is WarehouseComboScheduleWriteBack.PayloadResult.Applied)
            val snapshot = env.repo.snapshot
            assertEquals(startTime, snapshot.settings.sections[2].startTime)
            assertEquals(3, snapshot.timeSchemes.size)
            assertEquals(2, snapshot.scheduleDateRules.map { it.timeSchemeId }.distinct().size)
            assertEquals(baseId, env.prefs.getString("warehouse_combo_base_scheme_id"))
        }
    }

    @Test
    fun `超出骨架节次编号被忽略 下午稀疏覆盖自动补齐上午`() {
        val env = Env()
        val (baseSections, baseId) = env.seedBase()
        val payload = """{
            "publicSchedules": [{
                "name": "考试周下午缩短",
                "startDate": "2026-06-01",
                "endDate": "2026-06-07",
                "timeSlots": [
                    {"number":4,"startTime":"16:00","endTime":"16:45"},
                    {"number":99,"startTime":"20:00","endTime":"20:45"}
                ]
            }]
        }"""
        val result = WarehouseComboScheduleWriteBack.applyPayload(
            env.repo, payload, baseSections, baseId, baseSchemeName, env.prefs,
            now = LocalDateTime.of(2026, 6, 3, 12, 0),
        )
        assertTrue(result is WarehouseComboScheduleWriteBack.PayloadResult.Applied)
        val s = env.repo.snapshot.timeSchemes.single { it.name == "$baseSchemeName - 考试周下午缩短" }
        assertEquals(4, s.sections.size)
        assertEquals("14:00", s.sections[2].startTime)
        assertEquals("16:00", s.sections[3].startTime)
    }

    @Test
    fun `未先导入基础节次拒绝且不写任何模板与规则`() {
        val env = Env()
        val result = WarehouseComboScheduleWriteBack.applyPayload(
            env.repo, comboPayload, emptyList(), null, baseSchemeName, env.prefs,
        )
        assertEquals(WarehouseComboScheduleWriteBack.PayloadResult.MissingBaseSections, result)
        assertTrue(env.repo.snapshot.timeSchemes.isEmpty())
        assertTrue(env.repo.snapshot.scheduleDateRules.isEmpty())
        assertFalse(result is WarehouseComboScheduleWriteBack.PayloadResult.Applied)
    }

    @Test
    fun `坏日期区间或重叠节次合并结果判 InvalidFormat 不覆盖现有设置`() {
        val env = Env()
        val (baseSections, baseId) = env.seedBase()
        val schemesBefore = env.repo.snapshot.timeSchemes.size

        val badDate = """{"publicSchedules":[{"name":"反序","startDate":"2026-09-30","endDate":"2026-05-01","timeSlots":[]}]}"""
        assertEquals(
            WarehouseComboScheduleWriteBack.PayloadResult.InvalidFormat,
            WarehouseComboScheduleWriteBack.applyPayload(env.repo, badDate, baseSections, baseId, baseSchemeName, env.prefs),
        )

        // 第 3 节结束晚于第 4 节开始 -> 合并后 validateSectionTimes 拒绝
        val overlap = """{"publicSchedules":[{"name":"重叠","startDate":"2026-06-01","endDate":"2026-06-07","timeSlots":[{"number":3,"startTime":"14:00","endTime":"15:30"}]}]}"""
        assertEquals(
            WarehouseComboScheduleWriteBack.PayloadResult.InvalidFormat,
            WarehouseComboScheduleWriteBack.applyPayload(env.repo, overlap, baseSections, baseId, baseSchemeName, env.prefs),
        )
        assertEquals(schemesBefore, env.repo.snapshot.timeSchemes.size)
        assertTrue(env.repo.snapshot.scheduleDateRules.isEmpty())
    }

    @Test
    fun `重复导入替换旧组规则且保留用户手建规则 空数组解绑回基础作息`() {
        val env = Env()
        val (baseSections, baseId) = env.seedBase()
        val userRule = ScheduleDateRule(
            id = "user-rule-1",
            name = "用户手建",
            timeSchemeId = baseId,
            startDate = "2026-01-01",
            endDate = "2026-12-31",
            enabled = false,
        )
        env.repo.updateScheduleDateRules(listOf(userRule))

        val r1 = WarehouseComboScheduleWriteBack.applyPayload(
            env.repo, comboPayload, baseSections, baseId, baseSchemeName, env.prefs,
            now = LocalDateTime.of(2026, 6, 1, 9, 0),
        )
        assertTrue(r1 is WarehouseComboScheduleWriteBack.PayloadResult.Applied)
        assertEquals(3, env.repo.snapshot.scheduleDateRules.size)

        val r2 = WarehouseComboScheduleWriteBack.applyPayload(
            env.repo, comboPayload, baseSections, baseId, baseSchemeName, env.prefs,
            now = LocalDateTime.of(2026, 6, 2, 9, 0),
        )
        assertTrue(r2 is WarehouseComboScheduleWriteBack.PayloadResult.Applied)
        // 用户手建规则原样保留，本方法旧规则不重复攒副本
        assertEquals(3, env.repo.snapshot.scheduleDateRules.size)
        assertTrue(env.repo.snapshot.scheduleDateRules.any { it.id == "user-rule-1" })

        val unbind = WarehouseComboScheduleWriteBack.applyPayload(
            env.repo, """{"name":"解绑","publicSchedules":[]}""", baseSections, baseId, baseSchemeName, env.prefs,
            now = LocalDateTime.of(2026, 6, 3, 9, 0),
        )
        assertTrue(unbind is WarehouseComboScheduleWriteBack.PayloadResult.Applied)
        assertEquals(listOf("user-rule-1"), env.repo.snapshot.scheduleDateRules.map { it.id })
        assertEquals(baseId, env.repo.snapshot.settings.activeTimeSchemeId)
        assertEquals(null, env.prefs.getString(WAREHOUSE_COMBO_RULE_IDS_PREF_KEY))
        assertEquals(null, env.prefs.getString("warehouse_combo_base_scheme_id"))
    }

    @Test
    fun `基础节次落盘应用后课程钟点同步改到夏令时`() {
        val env = Env()
        val course = Course(
            id = "c1", name = "大学物理", teacher = "李", location = "A101",
            dayOfWeek = 1, startSection = 3, endSection = 4,
            startTime = "14:00", endTime = "15:40", startWeek = 1, endWeek = 16,
        )
        val applied = WarehouseCoursesImportApply.apply(
            env.repo,
            WarehouseCoursesImportApply.Request(
                courses = listOf(course),
                semesterStartDate = java.time.LocalDate.of(2026, 9, 1),
                replaceExisting = true,
                preserveLocalColors = false,
                expandSections = false,
            ),
        )
        assertTrue(applied is WarehouseCoursesImportApply.Result.Done)
        val (baseSections, baseId) = env.seedBase()

        WarehouseComboScheduleWriteBack.applyPayload(
            env.repo, comboPayload, baseSections, baseId, baseSchemeName, env.prefs,
            now = LocalDateTime.of(2026, 6, 1, 9, 0),
        )
        val importedCourse = env.repo.snapshot.courses.first { it.id == "c1" }
        assertEquals("14:30", importedCourse.startTime)
        assertEquals("16:10", importedCourse.endTime)
    }
}
