package com.mutx163.qingyu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** 保留 HyperOS 主题通道与状态字色的决策保护。 */
class WidgetInkTest {

    @Test
    fun themeInkChannelIsDisabledOnHyperOs() {
        // 2026-10-10 真机证伪：HyperOS 桌面解析主题属性拿到白天档（深底压深字），
        // 属性通道整体停用、字色一律由渲染时算的固定值下发。这条钉子防止有人
        // 只改开关忘了同步注释与笔记。
        assertFalse(shouldResolveInkFromTheme("solid", 31))
        assertFalse(shouldResolveInkFromTheme("glass", 34))
        assertFalse(shouldResolveInkFromTheme("solid", 36))
        assertFalse(shouldResolveInkFromTheme("gradient", 34))
    }

    @Test
    fun strongStatesUseStrongChipInk() {
        // strong 集合的唯一事实来源是 TodayWidgetSupport.isStrongChipState。
        assertEquals(WidgetInk.CHIP_STRONG, chipInkRole("ongoing"))
        assertEquals(WidgetInk.CHIP_STRONG, chipInkRole("upcoming"))
        assertEquals(WidgetInk.CHIP_STRONG, chipInkRole("holiday"))
        assertEquals(WidgetInk.CHIP_DIM, chipInkRole("completed"))
        assertEquals(WidgetInk.CHIP_DIM, chipInkRole("no_course"))
    }

    @Test
    fun inkAttributesAreDistinct() {
        val attrs = WidgetInk.values().map { it.attrId }
        assertEquals(attrs.size, attrs.toSet().size)
    }

}
