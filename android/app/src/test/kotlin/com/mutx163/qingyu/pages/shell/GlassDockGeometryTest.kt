package com.mutx163.qingyu.pages.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 当前底栏的槽宽计算与玻璃采样余量。 */
class GlassDockGeometryTest {

    @Test
    fun `采样留白必须同时盖住折射带与按压放大`() {
        // 采样层要够大，否则边缘一圈采不到东西（露黑边）。
        // 两个来源：折射带 24dp、按压放大把药丸撑出去的部分。
        val reach = GlassDockGeometry.SamplingPaddingReachDp
        assertTrue(
            "留白($reach) 必须 ≥ 折射带(${GlassDockGeometry.RefractionHeightDp})",
            reach >= GlassDockGeometry.RefractionHeightDp,
        )
        assertTrue(
            "留白($reach) 必须 ≥ 折射位移(${GlassDockGeometry.RefractionAmountDp})",
            reach >= GlassDockGeometry.RefractionAmountDp,
        )
        assertEquals(40f, reach, 1e-4f)
    }

    @Test
    fun `槽宽按实际像素扣除两侧留白且空栏不除零`() {
        assertEquals(98f, GlassDockGeometry.glassSlotWidthPx(400f, 4, 4f), 1e-4f)
        assertEquals(96f, GlassDockGeometry.glassSlotWidthPx(400f, 4, 8f), 1e-4f)
        assertEquals(0f, GlassDockGeometry.glassSlotWidthPx(400f, 0, 4f), 1e-4f)
    }
}
