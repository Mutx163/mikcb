package com.mutx163.qingyu.pages.course

import com.mutx163.qingyu.app.CourseActionStrings
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.core.Course
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CourseCreditFieldTest {

    @Test
    fun `课程 JSON 学分往返且空学分不污染旧 JSON 键集`() {
        val base = Course(
            id = "c1", name = "高等数学", teacher = "王", location = "1-101",
            dayOfWeek = 1, startSection = 1, endSection = 2,
            startTime = "08:00", endTime = "09:40",
        )
        val withoutCredit = base.toJson()
        assertFalse(withoutCredit.containsKey("credit"))
        assertEquals("", Course.fromJson(withoutCredit).credit)

        val withCredit = base.copy(credit = "2.5")
        val roundTrip = Course.fromJson(withCredit.toJson())
        assertEquals("2.5", roundTrip.credit)
        // JSON 里 credit 是数字也能读回（跨端/旧工具兼容）
        val fromNumber = MiniJson.parse("""{"id":"x","name":"n","teacher":"t","location":"l","dayOfWeek":1,"startSection":1,"endSection":1,"startTime":"08:00","endTime":"08:45","credit":3}""") as Map<String, Any?>
        assertEquals("3", Course.fromJson(fromNumber).credit)
    }

    @Test
    fun `课程详情在有学分时显示学分详情行 无学分时保持原行结构`() {
        val base = Course(
            id = "c1", name = "高等数学", teacher = "王", location = "1-101",
            dayOfWeek = 1, startSection = 1, endSection = 2,
            startTime = "08:00", endTime = "09:40", credit = "3.5",
        )
        val item = CourseActionPreviewItem(course = base)
        val section = CourseActionSheetModel.buildSection(item = item, week = 1)
        val creditRow = section.rows.firstOrNull { it.kind == CourseActionRowKind.CREDIT }
        assertTrue("学分非空时应渲染 CREDIT 行", creditRow != null)
        assertEquals(CourseActionStrings.courseCreditLabel.text, creditRow!!.title)
        assertEquals("3.5", creditRow.trailingText)

        val noCreditSection = CourseActionSheetModel.buildSection(item = item.copy(course = base.copy(credit = "")), week = 1)
        assertTrue(noCreditSection.rows.none { it.kind == CourseActionRowKind.CREDIT })
    }

    @Test
    fun `courseCreditLabel 六份 ARB 与 ArbCatalog 与回退文案一致且宽度合规`() {
        val expected = mapOf(
            "zh" to "学分",
            "zh_HK" to "學分",
            "zh_TW" to "學分",
            "en" to "Credit",
            "ja" to "単位",
            "ko" to "학점",
        )
        for ((lang, text) in expected) {
            val f = findRepoFile("i18n/app_${lang}.arb")
            val json = MiniJson.parse(f.readText(Charsets.UTF_8)) as Map<*, *>
            assertEquals("ARB $lang 的 courseCreditLabel 不一致", text, json["courseCreditLabel"])
            assertTrue("宽度应小于 11，实际 $text", text.length <= 6)
        }
        assertEquals("学分", CourseActionStrings.courseCreditLabel.zh)
        assertTrue(CourseActionStrings.allTexts.contains(CourseActionStrings.courseCreditLabel))
    }

    private fun findRepoFile(relative: String): File {
        var dir: File? = File("").absoluteFile
        repeat(8) {
            val f = File(dir, relative)
            if (f.isFile) return f
            dir = dir?.parentFile
        }
        error("找不到 $relative")
    }
}
