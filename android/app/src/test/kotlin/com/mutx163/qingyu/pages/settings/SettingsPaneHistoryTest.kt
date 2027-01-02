package com.mutx163.qingyu.pages.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsPaneHistoryTest {
    @Test
    fun `宽屏可见栈只有详情根且返回交还外层`() {
        val history = SettingsPaneHistory().expand()
        assertEquals(listOf("b.general"), history.visibleEntries(true).map { it.pageId })
        assertFalse(history.consumesBack(wide = true))
        assertNull(history.back(history.entries.last(), wide = true))
    }

    @Test
    fun `宽窄切换保留当前页标识和子页返回顺序`() {
        val root = checkNotNull(SettingsPaneHistory().selectCategory("b.appearance"))
        val history = checkNotNull(root.openChild(root.entries.last(), "b.theme"))
        assertSame(history, history.expand())
        assertEquals(history.visibleEntries(true), history.visibleEntries(false).drop(1))
        assertTrue(history.consumesBack(wide = true))
        assertTrue(history.consumesBack(wide = false))
        val returned = checkNotNull(history.back(history.entries.last(), wide = true))
        assertEquals(root.entries, returned.entries)
        val categories = checkNotNull(returned.back(returned.entries.last(), wide = false))
        assertEquals(listOf<String?>(null), categories.visibleEntries(false).map { it.pageId })
        assertNull(categories.back(categories.entries.last(), wide = false))
        assertEquals("b.appearance", categories.expand().visibleEntries(true).single().pageId)
    }

    @Test
    fun `分类切换清除旧详情历史并拒绝旧回调`() {
        val appearance = checkNotNull(SettingsPaneHistory().selectCategory("b.appearance"))
        val theme = checkNotNull(appearance.openChild(appearance.entries.last(), "b.theme"))
        val weather = checkNotNull(theme.selectCategory("b.weather"))
        assertEquals(listOf("b.weather"), weather.visibleEntries(true).map { it.pageId })
        assertNull(weather.back(theme.entries.last(), wide = false))
        assertNull(weather.openChild(appearance.entries.last(), "b.theme"))
        val reopened = checkNotNull(appearance.selectCategory("b.appearance"))
        assertNotEquals(appearance.entries.last(), reopened.entries.last())
    }

    @Test
    fun `独立编辑导入和跨域目标交给外层且不改变历史`() {
        val appearance = checkNotNull(SettingsPaneHistory().selectCategory("b.appearance"))
        listOf("b.appearanceEditor", "b.materialGeneral", "b.backdropFlow", "g2.warehouseImport", "ai.assistant").forEach {
            assertNull(appearance.openChild(appearance.entries.last(), it))
        }
        assertNull(appearance.selectCategory("c1.profiles"))
        assertNull(appearance.selectCategory("g3.dataTransfer"))
        assertEquals(listOf("b.appearance"), appearance.visibleEntries(true).map { it.pageId })
    }

    @Test
    fun `已返回子页的迟到回调不会再弹分类根`() {
        val weather = checkNotNull(SettingsPaneHistory().selectCategory("b.weather"))
        val picker = checkNotNull(weather.openChild(weather.entries.last(), "j.weatherCity"))
        val returned = checkNotNull(picker.back(picker.entries.last(), wide = false))
        assertNull(returned.back(picker.entries.last(), wide = false))
        val second = checkNotNull(returned.openChild(returned.entries.last(), "j.weatherCity"))
        assertNotEquals(picker.entries.last(), second.entries.last())
    }
}
