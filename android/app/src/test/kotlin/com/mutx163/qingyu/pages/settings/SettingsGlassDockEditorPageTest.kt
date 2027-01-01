package com.mutx163.qingyu.pages.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 底栏排列变换与候选过滤；页面渲染接线由 DockMenu 系列守卫检查。 */
class SettingsGlassDockEditorPageTest {
    @Test
    fun aiAssistantCanBeAddedAndPassesSanitization() {
        val added = SettingsGlassDockEditorPage.add(GlassDockEditorState(enabledIds = listOf("day", "week")), "aiAssistant")
        assertEquals(listOf("day", "week", "aiAssistant"), added.enabledIds)
        assertEquals(added.enabledIds, SettingsGlassDockEditorPage.sanitize(added.enabledIds, false))
        assertEquals("aiAssistantTitle", SettingsGlassDockEditorPage.labelOf("aiAssistant").key)
    }

    @Test
    fun `槽位上限与默认排列照抄 HomeDockMenu`() {
        assertEquals(5, SettingsGlassDockEditorPage.MAX_SLOTS)
        assertEquals(listOf("day", "week"), SettingsGlassDockEditorPage.DEFAULT_ACTIONS)
    }

    @Test
    fun `添加时守住上限与去重`() {
        val five = GlassDockEditorState(enabledIds = listOf("day", "week", "tasks", "exams", "overview"))
        assertEquals(five, SettingsGlassDockEditorPage.add(five, "monthView"))
        val single = GlassDockEditorState(listOf("day"))
        assertEquals(single, SettingsGlassDockEditorPage.add(single, "day"))
        val added = SettingsGlassDockEditorPage.add(GlassDockEditorState(listOf("day")), "tasks")
        assertEquals(listOf("day", "tasks"), added.enabledIds)
        assertEquals(
            true,
            SettingsGlassDockEditorPage.add(
                GlassDockEditorState(listOf("day"), debugBuild = true),
                "tasks",
            ).debugBuild,
        )
    }

    @Test
    fun `移除时至少留一个`() {
        val single = GlassDockEditorState(listOf("day"))
        assertEquals(single, SettingsGlassDockEditorPage.removeAt(single, 0))
        val two = GlassDockEditorState(listOf("day", "week"))
        assertEquals(listOf("week"), SettingsGlassDockEditorPage.removeAt(two, 0).enabledIds)
        assertEquals(listOf("day"), SettingsGlassDockEditorPage.removeAt(two, 1).enabledIds)
    }

    @Test
    fun `拖动排序把元素搬到目标位`() {
        val state = GlassDockEditorState(listOf("day", "week", "tasks"))
        assertEquals(listOf("week", "day", "tasks"), SettingsGlassDockEditorPage.move(state, 0, 1).enabledIds)
        assertEquals(listOf("tasks", "day", "week"), SettingsGlassDockEditorPage.move(state, 2, 0).enabledIds)
        assertEquals(listOf("day", "week", "tasks"), SettingsGlassDockEditorPage.move(state, 1, 1).enabledIds)
    }

    @Test
    fun `恢复默认排列回到 day week`() {
        assertEquals(
            listOf("day", "week"),
            SettingsGlassDockEditorPage.reset(GlassDockEditorState(listOf("exams"))).enabledIds,
        )
    }

    @Test
    fun `种子阶段丢弃当前环境不可用的 id`() {
        assertEquals(
            listOf("day", "tasks"),
            SettingsGlassDockEditorPage.sanitize(listOf("day", "notARealEntry", "tasks", "memoryStats"), debugBuild = false),
        )
        assertEquals(
            listOf("day", "memoryStats"),
            SettingsGlassDockEditorPage.sanitize(listOf("day", "memoryStats"), debugBuild = true),
        )
        assertTrue(SettingsGlassDockEditorPage.sanitize(emptyList(), debugBuild = false).isEmpty())
    }

    @Test
    fun `候选保持目录顺序且排除已启用项`() {
        val candidates = SettingsGlassDockEditorPage.candidates(
            DockCategory.FEATURES, listOf("day", "week", "tasks"), debugBuild = false,
        )
        assertEquals(
            listOf("update", "pickupCode", "overview", "statistics", "addCourse", "exams", "importCourses"),
            candidates.take(7).map { it.id },
        )
        assertFalse(candidates.any { it.id == "tasks" })
    }

    @Test
    fun `分类全部启用后候选为空`() {
        val enabled = listOf("dataTransfer", "cloudSync", "lanEdit", "coupleTimetable")
        assertTrue(SettingsGlassDockEditorPage.candidates(DockCategory.DATA, enabled, false).isEmpty())
        assertTrue(SettingsGlassDockEditorPage.candidates(DockCategory.FEATURES, enabled, false).isNotEmpty())
    }

    @Test
    fun `调试专属条目只在调试构建里进候选`() {
        val releaseCandidates = SettingsGlassDockEditorPage.candidates(DockCategory.ABOUT, emptyList(), false)
        val debugCandidates = SettingsGlassDockEditorPage.candidates(DockCategory.ABOUT, emptyList(), true)
        assertFalse(releaseCandidates.any { it.id == "memoryStats" })
        assertTrue(debugCandidates.any { it.id == "memoryStats" })
    }
}
