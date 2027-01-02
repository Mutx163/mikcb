package com.mutx163.qingyu.pages.timetable.month

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 月视图网格行高、六行月历与收起列表容量的边界。 */
class MonthMetricsTest {

    @Test
    fun `日期格行高按宽度决定 目标是正方形`() {
        // 393dp 屏、周次列 40：可用 393 − 2×25 − 40 = 303
        val width = 393.0
        val usable = width - 2 * MonthMetrics.GRID_HORIZONTAL_PADDING - 40.0
        assertEquals(usable / 7.0, MonthMetrics.gridRowHeight(width, 40.0), 1e-9)
        assertEquals(303.0 / 7.0, MonthMetrics.gridRowHeight(width, 40.0), 1e-9)
    }

    @Test
    fun `周次列不占位时格子更宽 但绝不返回负数`() {
        val withRail = MonthMetrics.gridRowHeight(360.0, 40.0)
        val withoutRail = MonthMetrics.gridRowHeight(360.0, 0.0)
        assertTrue(withoutRail > withRail)
        assertEquals(0.0, MonthMetrics.gridRowHeight(0.0, 40.0), 1e-9)
        assertEquals(0.0, MonthMetrics.gridRowHeight(10.0, 40.0), 1e-9)
    }

    // ------------------------------------------------------------------
    // 版面契约
    // ------------------------------------------------------------------

    @Test
    fun 六行月历不再为顶栏导航重复留高() {
        val layout = MonthPanelModel.layout(
            progress = 1.0,
            availableHeightDp = 544.0,
            availableWidthDp = 393.0,
            headerHeightDp = MonthGridMetrics.HEADER_HEIGHT,
            weekLabelWidthDp = MonthGridMetrics.WEEK_LABEL_WIDTH,
            minRowHeightDp = MonthGridMetrics.MIN_ROW_HEIGHT,
            maxRowHeightDp = MonthGridMetrics.MAX_ROW_HEIGHT,
            keptRow = 0,
            handleHeightDp = MonthMetrics.CALENDAR_HANDLE_HEIGHT,
        )
        assertEquals(48.0, layout.rowHeight, 0.0)
        assertEquals(356.0, layout.gridHeight + MonthMetrics.CALENDAR_HANDLE_HEIGHT, 0.0)
        assertEquals(176.0, layout.panelHeight - MonthMetrics.ITEM_GAP, 0.0)

        // 六行窄屏在 1.3 倍字号下压缩行高，仍须为议程保留 96dp。
        val largeText = MonthPanelModel.layout(
            progress = 1.0,
            availableHeightDp = 480.0,
            availableWidthDp = 360.0,
            headerHeightDp = MonthGridMetrics.HEADER_HEIGHT * 1.3,
            weekLabelWidthDp = MonthGridMetrics.WEEK_LABEL_WIDTH * 1.3,
            minRowHeightDp = MonthGridMetrics.MIN_ROW_HEIGHT * 1.3,
            maxRowHeightDp = MonthGridMetrics.MAX_ROW_HEIGHT * 1.3,
            keptRow = 5,
            handleHeightDp = MonthMetrics.CALENDAR_HANDLE_HEIGHT,
        )
        assertEquals(6.0, largeText.visibleRows, 0.0)
        assertEquals(384.0, largeText.gridHeight + MonthMetrics.CALENDAR_HANDLE_HEIGHT, 1e-6)
        assertEquals(96.0, largeText.panelHeight, 1e-6)
        assertEquals(305.2 / 6.0, largeText.rowHeight, 1e-6)
    }

    @Test
    fun `收起态按可用高度反推行数 至少留 1 行`() {
        assertEquals(1, MonthMetrics.upcomingRowCapacity(0.0))
        assertEquals(1, MonthMetrics.upcomingRowCapacity(10.0))
        // 3 行 = 3×44 + 2×10 = 152：正好放下；少 1dp 就只能放 2 行（行间距也占高度）。
        assertEquals(3, MonthMetrics.upcomingRowCapacity(152.0))
        assertEquals(2, MonthMetrics.upcomingRowCapacity(151.0))
        // 评审实例：430dp 旧口径算 9 行（实需 476dp，裁掉一截）；现在 8 行（8×44 + 7×10 = 422）。
        assertEquals(8, MonthMetrics.upcomingRowCapacity(430.0))
        assertEquals(7, MonthMetrics.upcomingRowCapacity(421.0))
        // 逆运算一致：给出 N 行所需高度，容量恰为 N。
        for (n in 1..12) {
            assertEquals(n, MonthMetrics.upcomingRowCapacity(MonthMetrics.upcomingListHeight(n)))
        }
    }
}
