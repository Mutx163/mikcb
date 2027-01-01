package com.mutx163.qingyu.pages.timetable.month

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import kotlin.math.abs

/**
 * 月视图横向翻月的页号账与卡片高度判据。
 *
 * 期望值全部对齐 Dart 原件：
 * `lib/screens/month_view_screen.dart` 的 `_pageFor` / `_monthForPage` /
 * `_baseYear = 2000` / `_pageCount = 200 * 12`，以及
 * 当前卡片高度的连续插值与末页边界。
 */
class MonthPagerModelTest {

    @Test
    fun 翻过短月仍保留原来的日期() {
        val feb = MonthPagerModel.pageOf(2028, 2)
        assertEquals(29, MonthPagerModel.dateOnPage(feb, false, 1, 31).dayOfMonth)
        assertEquals(31, MonthPagerModel.dateOnPage(feb + 1, false, 1, 31).dayOfMonth)
        assertEquals(28, MonthPagerModel.dateOnPage(feb - 12, false, 1, 31).dayOfMonth)
    }

    @Test
    fun 收起按周一分页且跨年保持星期() {
        val thursday = LocalDateTime.of(2026, 12, 31, 0, 0)
        val page = MonthPagerModel.pageOf(thursday, true)
        assertEquals(page, MonthPagerModel.pageOf(thursday.plusDays(3), true))
        assertEquals(page + 1, MonthPagerModel.pageOf(thursday.plusDays(4), true))
        assertEquals(thursday.plusWeeks(1), MonthPagerModel.dateOnPage(page + 1, true, 4, 31))
        assertEquals(thursday.minusWeeks(1), MonthPagerModel.dateOnPage(page - 1, true, 4, 31))
        assertEquals(2000, MonthPagerModel.dateOnPage(0, true, 1, 1).year)
        assertEquals(2199, MonthPagerModel.dateOnPage(MonthPagerModel.weekPageCount - 1, true, 7, 1).year)
    }

    @Test
    fun 页号以_2000_年_1_月为第零页() {
        assertEquals(0, MonthPagerModel.pageOf(2000, 1))
        assertEquals(11, MonthPagerModel.pageOf(2000, 12))
        assertEquals(12, MonthPagerModel.pageOf(2001, 1))
        assertEquals(MonthPagerModel.PAGE_COUNT - 1, MonthPagerModel.pageOf(2199, 12))
    }

    @Test
    fun 页号反解与越界钳制() {
        assertEquals(2000 to 1, MonthPagerModel.monthOfPage(0))
        assertEquals(2008 to 5, MonthPagerModel.monthOfPage(100))
        assertEquals(2199 to 12, MonthPagerModel.monthOfPage(MonthPagerModel.PAGE_COUNT - 1))
        // 回弹可能把浮点页号推到边界外：钳进合法范围，不抛也不给出 13 月。
        assertEquals(2000 to 1, MonthPagerModel.monthOfPage(-3))
        assertEquals(2199 to 12, MonthPagerModel.monthOfPage(MonthPagerModel.PAGE_COUNT + 5))
    }

    @Test
    fun 翻页进度取小数部分并钳在零到一() {
        assertEquals(0.0, MonthPagerModel.pageFraction(120.0), 1e-9)
        assertEquals(0.5, MonthPagerModel.pageFraction(120.5), 1e-9)
        assertEquals(0.25, MonthPagerModel.pageFraction(120.25), 1e-9)
        assertEquals(0.0, MonthPagerModel.pageFraction(121.0), 1e-9)
        // 临近下一页（0.999999）不能被进位成 1.0 后再被当成整页 0。
        assertEquals(0.999999, MonthPagerModel.pageFraction(120.999999), 1e-6)
    }

    @Test
    fun 取整页号沿用年份进位() {
        assertEquals(12, MonthPagerModel.pagerPage(12.0))
        assertEquals(12, MonthPagerModel.pagerPage(12.4))
        assertEquals(0, MonthPagerModel.pagerPage(-0.2))
        assertEquals(MonthPagerModel.PAGE_COUNT - 1, MonthPagerModel.pagerPage(MonthPagerModel.PAGE_COUNT + 0.6))
    }

    @Test
    fun 卡片高度在末页不越界() {
        val lastPage = MonthPagerModel.PAGE_COUNT - 1
        assertEquals(5.0, MonthPagerModel.cardRows(lastPage.toDouble()) { if (it == lastPage) 5 else 6 }, 1e-9)
        // 末页回弹 0.4 页：上界钳到末页本身，不会去查 PAGE_COUNT。
        assertEquals(5.0, MonthPagerModel.cardRows(lastPage + 0.4) { if (it == lastPage) 5 else 4 }, 1e-9)
    }

    /**
     * 卡高连续插值：拖拽过程中不再在「手指刚动」或「落定」时整行跳变。
     *
     * 旧 `cardRowCount` 是两页取大：4→6 行时手指刚动 ε 就从 4 跳到 6（91dp），
     * 6→4 行时则在落定瞬间缩回去。新 `cardRows` 按页进度线性过渡。
     */
    @Test
    fun 卡片高度连续插值_不存在整行跳变() {
        val rows = mapOf(5 to 5, 6 to 6)
        assertEquals(5.0, MonthPagerModel.cardRows(5.0) { rows[it] ?: 6 }, 1e-9)
        assertEquals(5.5, MonthPagerModel.cardRows(5.5) { rows[it] ?: 6 }, 1e-9)
        assertEquals(6.0, MonthPagerModel.cardRows(6.0) { rows[it] ?: 6 }, 1e-9)

        // 反向 6 → 5：中点同样是 5.5，旧实现会一直停在 6 直到落定。
        assertEquals(5.5, MonthPagerModel.cardRows(5.5) { if (it == 5) 6 else 5 }, 1e-9)

        // 相邻 10% 的增量不超过 0.1 行；任何整行跳变都会在这里被抓住。
        var previous = MonthPagerModel.cardRows(5.0) { rows[it] ?: 6 }
        for (step in 1..10) {
            val current = MonthPagerModel.cardRows(5.0 + step / 10.0) { rows[it] ?: 6 }
            assertTrue(
                "页进度 10% 内卡高跳了 ${abs(current - previous)} 行",
                abs(current - previous) <= 0.1 + 1e-9,
            )
            previous = current
        }
    }
}
