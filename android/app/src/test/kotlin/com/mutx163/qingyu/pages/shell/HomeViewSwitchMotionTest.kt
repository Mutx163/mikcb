package com.mutx163.qingyu.pages.shell

import com.mutx163.qingyu.app.TimetableHomeViewMode
import com.mutx163.qingyu.testutil.readKotlinSourceNormalized
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 首页三档（周 / 日 / 月）页内切换方向与几何判据测试（2026-12-30 收敛）。
 *
 * 单状态机落地后，`月 ↔ 日` 直接在两层之间互滑、不再路过周视图，也不再强制 0ms 直切；
 * 方向跟随用户底栏实际排列，与外层 `HorizontalPager` 一致。
 */
class HomeViewSwitchMotionTest {

    @Test
    fun `同档切换方向为 0`() {
        val dock = listOf("day", "week", "monthView")
        for (mode in TimetableHomeViewMode.entries) {
            assertEquals(0, HomeViewSwitchMotion.slideDirection(mode, mode, dock))
        }
    }

    @Test
    fun `方向优先跟随底栏实际排列`() {
        val defaultDock = listOf("day", "week", "monthView", "statistics")
        assertEquals(1, HomeViewSwitchMotion.slideDirection(TimetableHomeViewMode.DAY, TimetableHomeViewMode.WEEK, defaultDock))
        assertEquals(1, HomeViewSwitchMotion.slideDirection(TimetableHomeViewMode.WEEK, TimetableHomeViewMode.MONTH, defaultDock))
        assertEquals(1, HomeViewSwitchMotion.slideDirection(TimetableHomeViewMode.DAY, TimetableHomeViewMode.MONTH, defaultDock))
        assertEquals(-1, HomeViewSwitchMotion.slideDirection(TimetableHomeViewMode.MONTH, TimetableHomeViewMode.DAY, defaultDock))

        // 用户把月视图排在日视图左侧时，方向跟着反转。
        val reordered = listOf("monthView", "day", "statistics")
        assertEquals(1, HomeViewSwitchMotion.slideDirection(TimetableHomeViewMode.MONTH, TimetableHomeViewMode.DAY, reordered))
        assertEquals(-1, HomeViewSwitchMotion.slideDirection(TimetableHomeViewMode.DAY, TimetableHomeViewMode.MONTH, reordered))
    }

    @Test
    fun `任一档不在底栏时回退默认逻辑顺序`() {
        val partialDock = listOf("day", "statistics")
        assertEquals(1, HomeViewSwitchMotion.slideDirection(TimetableHomeViewMode.DAY, TimetableHomeViewMode.MONTH, partialDock))
        assertEquals(-1, HomeViewSwitchMotion.slideDirection(TimetableHomeViewMode.MONTH, TimetableHomeViewMode.DAY, partialDock))
        assertEquals(1, HomeViewSwitchMotion.slideDirection(TimetableHomeViewMode.WEEK, TimetableHomeViewMode.MONTH, emptyList()))
        assertEquals(-1, HomeViewSwitchMotion.slideDirection(TimetableHomeViewMode.WEEK, TimetableHomeViewMode.DAY, emptyList()))
    }

    @Test
    fun `涉及月视图一律横滑_周与日尊重调用方参数`() {
        assertTrue(HomeViewSwitchMotion.useHorizontalSlide(TimetableHomeViewMode.MONTH, TimetableHomeViewMode.DAY, false))
        assertTrue(HomeViewSwitchMotion.useHorizontalSlide(TimetableHomeViewMode.DAY, TimetableHomeViewMode.MONTH, false))
        assertTrue(HomeViewSwitchMotion.useHorizontalSlide(TimetableHomeViewMode.MONTH, TimetableHomeViewMode.WEEK, false))
        assertTrue(HomeViewSwitchMotion.useHorizontalSlide(TimetableHomeViewMode.WEEK, TimetableHomeViewMode.MONTH, false))
        assertTrue(HomeViewSwitchMotion.useHorizontalSlide(TimetableHomeViewMode.WEEK, TimetableHomeViewMode.DAY, true))
        assertFalse(HomeViewSwitchMotion.useHorizontalSlide(TimetableHomeViewMode.WEEK, TimetableHomeViewMode.DAY, false))
        assertFalse(HomeViewSwitchMotion.useHorizontalSlide(TimetableHomeViewMode.DAY, TimetableHomeViewMode.WEEK, false))
    }

    @Test
    fun `switchHomeViewMode 按底栏算方向且不再强制直切`() {
        val wiring = readKotlinSourceNormalized(WIRING_PATH)
        assertTrue(
            "ShellWiring.switchHomeViewMode 必须调 HomeViewSwitchMotion.slideDirection 计算方向。",
            wiring.contains(DIRECTION_CALL),
        )
        assertTrue(
            "ShellWiring.switchHomeViewMode 不得再保留 directAcrossWeek 强制关动画补丁。",
            !wiring.contains("directAcrossWeek"),
        )
        assertTrue(
            "ShellWiring.switchHomeViewMode 必须保留 homeViewSwitchHorizontal = horizontal。",
            wiring.contains("homeViewSwitchHorizontal = horizontal"),
        )
    }

    // 咬合探针：去掉方向计算或重新引入 directAcrossWeek，判据必须变红。
    @Test
    fun `负例自测_丢方向计算或复活直切补丁会被判红`() {
        val wiring = readKotlinSourceNormalized(WIRING_PATH)
        assertTrue("原文件应通过", wiring.contains(DIRECTION_CALL))
        val dropped = wiring.replace(DIRECTION_CALL, "homeViewSwitchDirection = 1")
        assertFalse("探针失效：去掉 slideDirection 后判据仍为真", dropped.contains(DIRECTION_CALL))
        val revived = wiring + "\nval x = directAcrossWeek(a, b)\n"
        assertFalse("探针失效：复活 directAcrossWeek 后判据仍为真", !revived.contains("directAcrossWeek"))
    }

    private companion object {
        const val WIRING_PATH = "android/app/src/main/kotlin/com/mutx163/qingyu/pages/ShellWiring.kt"
        const val DIRECTION_CALL =
            "homeViewSwitchDirection = HomeViewSwitchMotion.slideDirection(homeViewMode, mode, homeDockIds)"
    }
}
