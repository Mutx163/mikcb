package com.mutx163.qingyu.pages.timetable

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 周视图渲染风格（`WeekViewStyle` / [weekSectionHeight]）单测。
 *
 * 期望值全部由 Dart 真源人推，**不抄 Kotlin 实现**：
 * - 节高公式：`lib/domain/timetable_layout.dart:38-50`（`gridSectionHeight`）——
 *   未开「自动充满」或节数 ≤ 0 时返回设置里的节高；否则
 *   `(可用高 - 星期栏高 - 玻璃缝隙) / 节数`，先 clamp 到 ≥ 0（`chromeSeam` 传 0 时即本函数口径）；
 * - 构造默认值：`lib/models/timetable_settings.dart:754-784`、`:760-780`、`:813-815`、
 *   `:914-915`、`:927`、`:283`，以及 `timetable_layout.dart:12-17`（时间列窄档 34）。
 */
class WeekViewStyleTest {

    // ------------------------------------------------------------------
    // 节高：未开自动充满
    // ------------------------------------------------------------------

    @Test
    fun `未开自动充满时节高直接用设置值`() {
        val style = WeekViewStyle(sectionHeightDp = 72f, autoFitSectionHeight = false)
        assertEquals(
            "设置节高是唯一来源，不随可用高变化",
            72f,
            weekSectionHeight(style, availableHeightDp = 900f, weekdayHeaderHeightDp = 40f, sectionCount = 12),
            0.001f,
        )
        assertEquals(
            72f,
            weekSectionHeight(style, availableHeightDp = 120f, weekdayHeaderHeightDp = 40f, sectionCount = 3),
            0.001f,
        )
    }

    // ------------------------------------------------------------------
    // 节高：开了自动充满
    // ------------------------------------------------------------------

    @Test
    fun `开自动充满时按可用高减去星期栏再按节数均分`() {
        val style = WeekViewStyle(autoFitSectionHeight = true)
        // (800 - 40) / 10 = 76
        assertEquals(
            76f,
            weekSectionHeight(style, availableHeightDp = 800f, weekdayHeaderHeightDp = 40f, sectionCount = 10),
            0.001f,
        )
        // (740 - 40) / 10 = 70，验证是「逐项算」而不是拍了固定值
        assertEquals(
            70f,
            weekSectionHeight(style, availableHeightDp = 740f, weekdayHeaderHeightDp = 40f, sectionCount = 10),
            0.001f,
        )
        // (800 - 40) / 12 ≈ 63.333（Dart 侧同样不做上限 clamp）
        assertEquals(
            760f / 12f,
            weekSectionHeight(style, availableHeightDp = 800f, weekdayHeaderHeightDp = 40f, sectionCount = 12),
            0.001f,
        )
    }

    @Test
    fun `节数为零或负数时回落设置节高`() {
        val style = WeekViewStyle(autoFitSectionHeight = true, sectionHeightDp = 68f)
        assertEquals(
            "节数 0 无从均分，Dart :44 回落 settings.sectionHeight",
            68f,
            weekSectionHeight(style, availableHeightDp = 800f, weekdayHeaderHeightDp = 40f, sectionCount = 0),
            0.001f,
        )
        assertEquals(
            68f,
            weekSectionHeight(style, availableHeightDp = 800f, weekdayHeaderHeightDp = 40f, sectionCount = -3),
            0.001f,
        )
    }

    @Test
    fun `可用高不足时给 0 而不是负数`() {
        val style = WeekViewStyle(autoFitSectionHeight = true)
        // 可用高 100 减星期栏 200 ⇒ body clamp 到 0 ⇒ 0 / 10 = 0（Dart :47-49 的 clamp）
        assertEquals(
            0f,
            weekSectionHeight(style, availableHeightDp = 100f, weekdayHeaderHeightDp = 200f, sectionCount = 10),
            0.001f,
        )
        assertEquals(
            "正好相等 ⇒ 0",
            0f,
            weekSectionHeight(style, availableHeightDp = 200f, weekdayHeaderHeightDp = 200f, sectionCount = 10),
            0.001f,
        )
        assertTrue(
            "任何输入都不返回负数",
            weekSectionHeight(style, availableHeightDp = -50f, weekdayHeaderHeightDp = 40f, sectionCount = 8) >= 0f,
        )
    }

    // ------------------------------------------------------------------
    // 构造默认值逐项对齐 Dart
    // ------------------------------------------------------------------

    @Test
    fun `默认风格的节高走设置值，开了自动充满才均分`() {
        // 把「默认值」与「节高公式」串起来：默认 autoFit=false ⇒ 68dp 原样返回。
        assertEquals(
            68f,
            weekSectionHeight(WeekViewStyle(), availableHeightDp = 900f, weekdayHeaderHeightDp = 40f, sectionCount = 12),
            0.001f,
        )
        assertEquals(
            (900f - 40f) / 12f,
            weekSectionHeight(
                WeekViewStyle(autoFitSectionHeight = true),
                availableHeightDp = 900f,
                weekdayHeaderHeightDp = 40f,
                sectionCount = 12,
            ),
            0.001f,
        )
    }
}
