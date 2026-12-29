package com.mutx163.qingyu.pages.import.warehouse

import com.mutx163.qingyu.app.InMemoryKeyValueStore
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.core.TimeSchemeLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WarehouseQingyuOnlyWiringTest {

    private val school = WarehouseSchoolEntry(
        id = "CQCST",
        name = "重庆城市科技学院",
        initial = "C",
        resourceFolder = "CQCST",
    )

    @Test
    fun `专属登记解析带标记 合并进同脚本标准条目且不撞 ID 额外条目追加`() {
        val extraYaml = """
# qingyu_only/CQCST/adapters.yaml
adapters:
  - adapter_id: "CQCST_02"
    adapter_name: "重庆城市科技学院强智适配（按教学楼自动分流作息）"
    category: "BACHELOR_AND_ASSOCIATE"
    asset_js_path: "cqcst_01.js"
    import_url: "http://jw.cqcst.edu.cn/cqdxcskjxy_jsxsd/"
    maintainer: "Mutx163"
    description: "专属分流"
    time_schemes_file: "time_schemes.json"
""".trimIndent()
        val extras = parseQingyuOnlyAdapters(extraYaml, school)
        assertEquals(1, extras.size)
        assertEquals("CQCST_02", extras[0].id)
        assertEquals("time_schemes.json", extras[0].timeSchemesFile)
        assertTrue(extras[0].isQingyuOnly)

        val standard = listOf(
            WarehouseAdapterEntry(id = "CQCST_01", name = "基础版", script = "cqcst_01.js"),
        )
        // 同一份脚本（asset_js_path 相同）：Dart 语义是合并进标准条目、列表只保留一条，不让用户二选一
        val merged = mergeQingyuOnlyUpgrades(standard, extras)
        assertEquals(1, merged.size)
        val first = merged.single()
        assertEquals("CQCST_01", first.id)
        assertEquals("time_schemes.json", first.timeSchemesFile)
        assertTrue(first.isQingyuOnly)
        // 契约透传：标准条目原有字段不被覆盖丢失
        assertEquals("基础版", first.name)
        assertEquals("cqcst_01.js", first.script)

        // 不同脚本且 ID 不撞标准：真的另一条适配，追加保留
        val otherScriptExtra = extras.first().copy(id = "CQCST_09", script = "cqcst_other.js")
        val mergedOther = mergeQingyuOnlyUpgrades(standard, listOf(otherScriptExtra))
        assertEquals(2, mergedOther.size)
        val appended = mergedOther.first { it.id == "CQCST_09" }
        assertEquals("time_schemes.json", appended.timeSchemesFile)
        assertTrue(appended.isQingyuOnly)

        // 撞 adapter_id 的专属条目：不合并进标准也不重复追加
        val colliding = extras.first().copy(id = "CQCST_01")
        val mergedCollide = mergeQingyuOnlyUpgrades(standard, listOf(colliding))
        assertEquals(1, mergedCollide.size)
        assertEquals("", mergedCollide[0].timeSchemesFile)

        // 空 time_schemes_file 的专属条目不污染标准条目的标记
        val noSchemes = extras.first().copy(timeSchemesFile = "")
        val mergedNoSchemes = mergeQingyuOnlyUpgrades(standard, listOf(noSchemes))
        assertEquals(2, mergedNoSchemes.size)
        assertFalse(mergedNoSchemes.first { it.id == "CQCST_01" }.isQingyuOnly)
    }

    @Test
    fun `标准解析器读入 time_schemes_file 且专属相对文件名拦截目录穿越`() {
        val yaml = """
adapters:
  - adapter_id: "X_01"
    adapter_name: "X"
    asset_js_path: "x.js"
    time_schemes_file: "time_schemes.json"
""".trimIndent()
        val parsed = parseWarehouseAdaptersIndex(yaml, school)
        assertEquals("time_schemes.json", parsed.adapters.single().timeSchemesFile)
        assertFalse(parsed.adapters.single().isQingyuOnly)

        assertTrue(isSafeQingyuOnlyRelativeName("time_schemes.json"))
        assertFalse(isSafeQingyuOnlyRelativeName("../adapters.yaml"))
        assertFalse(isSafeQingyuOnlyRelativeName("a/b.json"))
        assertFalse(isSafeQingyuOnlyRelativeName(""))
    }

    @Test
    fun `课程落库后套用专属作息 JSON 教学楼课程分到自己作息其余用兜底`() {
        val raw = InMemoryKeyValueStore()
        val repo = TimetableRepository(TimetableStore(raw))
        val courseA = Course(
            id = "ca", name = "课A", teacher = "T", location = "A栋101",
            dayOfWeek = 1, startSection = 1, endSection = 2,
            startTime = "08:00", endTime = "09:40", startWeek = 1, endWeek = 16,
        )
        val courseB = Course(
            id = "cb", name = "课B", teacher = "T", location = "B栋201",
            dayOfWeek = 1, startSection = 1, endSection = 2,
            startTime = "08:00", endTime = "09:40", startWeek = 1, endWeek = 16,
        )
        val imported = WarehouseCoursesImportApply.apply(
            repo,
            WarehouseCoursesImportApply.Request(
                courses = listOf(courseA, courseB),
                semesterStartDate = java.time.LocalDate.of(2026, 9, 1),
                replaceExisting = true,
                preserveLocalColors = false,
                expandSections = false,
            ),
        )
        assertTrue(imported is WarehouseCoursesImportApply.Result.Done)

        // 模拟脚本先 savePresetTimeSlots 下发了「主教学楼」那套作息（第 1 节 08:20 开始）
        val scriptSlots = """[{"number":1,"startTime":"08:20","endTime":"09:05"},{"number":2,"startTime":"09:15","endTime":"10:00"}]"""
        val preset = WarehousePresetTimeSlotsWriteBack.applyPayload(repo, scriptSlots, "CQCST 脚本作息")
            as WarehousePresetTimeSlotsWriteBack.PayloadResult.Applied

        val json = MiniJson.encode(
            mapOf(
                "version" to 1,
                "sections" to mapOf(
                    "1" to mapOf("startTime" to "08:00", "endTime" to "08:45"),
                    "2" to mapOf("startTime" to "09:20", "endTime" to "10:05"),
                ),
                "campuses" to listOf(
                    mapOf(
                        "id" to "yc",
                        "name" to "永川校区",
                        "schemes" to listOf(
                            mapOf("name" to "其他教学楼兜底"),
                            mapOf(
                                "name" to "A栋主教学楼",
                                "keywords" to listOf(mapOf("pattern" to "A栋", "mode" to "contains")),
                                "overrides" to mapOf(
                                    "2" to mapOf("startTime" to "09:30", "endTime" to "10:15"),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )

        val result = applyQingyuOnlyTimeSchemesJson(
            repository = repo,
            jsonText = json,
            scriptSections = preset.sections,
            schoolId = school.id,
        )
        assertTrue("应为 Applied，实际 $result", result is QingyuOnlyApplyResult.Applied)
        result as QingyuOnlyApplyResult.Applied
        assertEquals(2, result.schemeCount)
        assertEquals(1, result.groupCount)

        val snap = repo.snapshot
        val fallbackScheme = snap.timeSchemes.first { it.name == "其他教学楼兜底" }
        val buildingScheme = snap.timeSchemes.first { it.name == "A栋主教学楼" }
        assertEquals(fallbackScheme.id, snap.settings.activeTimeSchemeId)
        assertEquals(1, snap.locationTimeGroups.size)
        assertEquals(school.id, snap.locationTimeGroups.single().sourceSchoolId)
        assertEquals(buildingScheme.id, snap.locationTimeGroups.single().timeSchemeId)

        // 课程时间模板解析（与列表/重排同一入口 resolveCourseTimeScheme）落到对应方案
        val cA = snap.courses.first { it.id == "ca" }
        val cB = snap.courses.first { it.id == "cb" }
        assertEquals(
            buildingScheme.id,
            TimeSchemeLogic.resolveCourseTimeScheme(
                schemes = snap.timeSchemes,
                settings = snap.settings,
                course = cA,
                locationTimeGroups = snap.locationTimeGroups,
            )?.id,
        )
        assertEquals(
            fallbackScheme.id,
            TimeSchemeLogic.resolveCourseTimeScheme(
                schemes = snap.timeSchemes,
                settings = snap.settings,
                course = cB,
                locationTimeGroups = snap.locationTimeGroups,
            )?.id,
        )
    }

    @Test
    fun `专属作息 JSON 坏掉时安静跳过不抛异常`() {
        val repo = TimetableRepository(TimetableStore(InMemoryKeyValueStore()))
        assertNull(applyQingyuOnlyTimeSchemesJson(repo, null, emptyList(), "CQCST"))
        assertEquals(
            QingyuOnlyApplyResult.Skipped("qingyu_only_time_schemes_format"),
            applyQingyuOnlyTimeSchemesJson(repo, "not-json", emptyList(), "CQCST"),
        )
        assertEquals(
            QingyuOnlyApplyResult.Skipped("qingyu_only_time_schemes_version"),
            applyQingyuOnlyTimeSchemesJson(repo, """{"version":2}""", emptyList(), "CQCST"),
        )
        assertTrue(repo.snapshot.timeSchemes.isEmpty())
    }
}
