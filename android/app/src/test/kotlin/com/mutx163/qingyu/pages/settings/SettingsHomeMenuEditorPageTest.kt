package com.mutx163.qingyu.pages.settings

import com.mutx163.qingyu.app.SettingsActionDispatcher
import com.mutx163.qingyu.app.SettingsActionKind
import com.mutx163.qingyu.app.SettingsDispatch
import com.mutx163.qingyu.app.TimetableSettingsModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 菜单种子兼容、候选过滤与实际设置写回；页面渲染接线由 DockMenu 系列守卫检查。 */
class SettingsHomeMenuEditorPageTest {
    private val defaultIds = listOf("overview", "statistics", "addCourse", "settings")

    @Test
    fun `整天调课可选且移除后不再出现在菜单`() {
        val initial = TimetableSettingsModel(homeGridMenuActions = defaultIds)
        assertFalse("dayMove" in SettingsHomeMenuEditorPage.DEFAULT_ACTIONS)
        val candidate = SettingsHomeMenuEditorPage.candidatesFor("features", defaultIds, false)
            .single { it.id == "dayMove" }
        assertEquals("dayMoveTitle", candidate.label.key)

        val added = SettingsActionDispatcher.dispatch(
            SettingsActionKind.WRITE_SETTING, "dayMove", SettingsActionDispatcher.ROW_MENU_ADD, initial,
        ) as SettingsDispatch.Write
        assertEquals(defaultIds + "dayMove", added.model.homeGridMenuActions)
        assertEquals(defaultIds + "dayMove", SettingsHomeMenuEditorPage.editorSeed(added.model.homeGridMenuActions))

        val removed = SettingsActionDispatcher.dispatch(
            SettingsActionKind.WRITE_SETTING, "dayMove", SettingsActionDispatcher.ROW_MENU_REMOVE, added.model,
        ) as SettingsDispatch.Write
        assertEquals(defaultIds, removed.model.homeGridMenuActions)
    }

    @Test
    fun `未配置或只剩课表设置时编辑器与外层显示相同的八项`() {
        val expected = listOf(
            "update", "overview", "statistics", "addCourse",
            "exams", "importCourses", "settings", "support",
        )
        val storedLists = listOf(
            emptyList(), listOf("settings"), listOf("no-such"),
            listOf("settings", "memoryStats", "no-such"),
        )
        storedLists.forEach { raw ->
            val seed = SettingsHomeMenuEditorPage.editorSeed(raw)
            assertEquals(expected, seed)
            assertEquals(SettingsHomeNavigationPage.resolveGridEntryIds(raw), seed)
        }
    }

    @Test
    fun `旧存档恢复八项后移除一项按可见排列保存并可重新打开`() {
        val seed = SettingsHomeMenuEditorPage.editorSeed(listOf("settings"))
        val result = SettingsActionDispatcher.dispatch(
            SettingsActionKind.WRITE_SETTING, "overview",
            SettingsActionDispatcher.ROW_MENU_REMOVE,
            TimetableSettingsModel(homeGridMenuActions = seed),
        ) as SettingsDispatch.Write
        val expected = listOf(
            "update", "statistics", "addCourse", "exams",
            "importCourses", "settings", "support",
        )
        assertEquals(expected, result.model.homeGridMenuActions)
        assertEquals(expected, SettingsHomeMenuEditorPage.editorSeed(result.model.homeGridMenuActions))
    }

    @Test
    fun `种子清洗丢弃未知与不可见 id 并去重保序`() {
        // :33-38
        assertEquals(
            listOf("overview", "settings"),
            SettingsHomeMenuEditorPage.sanitizeSeed(
                listOf("overview", "no-such", "settings", "overview"),
                diagnosticsBuild = false,
            ),
        )
        // 调试专属条目在正式版被丢弃
        assertEquals(
            listOf("overview"),
            SettingsHomeMenuEditorPage.sanitizeSeed(
                listOf("overview", "memoryStats"),
                diagnosticsBuild = false,
            ),
        )
        assertEquals(
            listOf("overview", "memoryStats"),
            SettingsHomeMenuEditorPage.sanitizeSeed(
                listOf("overview", "memoryStats"),
                diagnosticsBuild = true,
            ),
        )
    }

    @Test
    fun `写入基准先清掉未知 id 再加一项得到八项`() {
        val raw = listOf(
            "overview", "statistics", "addCourse", "exams",
            "tasks", "importCourses", "settings",
            // 旧版本目录里存在、现已下线的入口：不能继续占槽位。
            "advancedMaterialSettings",
        )
        val seed = SettingsHomeMenuEditorPage.editorSeed(raw)
        assertEquals("界面只应看到清洗后的 7 项", 7, seed.size)

        val result = SettingsActionDispatcher.dispatch(
            SettingsActionKind.WRITE_SETTING,
            "support",
            SettingsActionDispatcher.ROW_MENU_ADD,
            TimetableSettingsModel(homeGridMenuActions = seed),
        ) as SettingsDispatch.Write

        assertEquals(8, result.model.homeGridMenuActions.size)
        assertTrue("support" in result.model.homeGridMenuActions)
        assertFalse("advancedMaterialSettings" in result.model.homeGridMenuActions)
    }

    @Test
    fun `候选列表按分类过滤已启用项`() {
        val candidates = SettingsHomeMenuEditorPage.candidatesFor(
            category = "preferences",
            enabledIds = listOf("settings"),
            diagnosticsBuild = false,
        )
        assertEquals(
            listOf(
                "homeNavigation", "generalSettings", "appearanceSettings", "appearanceEditor",
                "timetablePageSettings", "courseCardSettings", "weatherSettings", "liveSettings",
                "holidaySettings", "homeWidgetSettings", "diagnosticsSettings", "statisticsSettings",
            ),
            candidates.map { it.id },
        )
    }

    @Test
    fun `分类顺序与 Dart 枚举一致`() {
        assertEquals(
            listOf("features", "data", "preferences", "about"),
            SettingsHomeMenuEditorPage.CATEGORIES,
        )
    }

    @Test
    fun `槽位上限为八且钉住项为课表设置`() {
        // timetable_settings_enums.dart:162 / :170
        assertEquals(8, SettingsHomeMenuEditorPage.MAX_SLOTS)
        assertEquals("settings", SettingsHomeMenuEditorPage.PINNED_ACTION_ID)
    }
}
