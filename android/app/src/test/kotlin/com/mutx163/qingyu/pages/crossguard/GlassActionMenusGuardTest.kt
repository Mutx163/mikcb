package com.mutx163.qingyu.pages.crossguard

import com.mutx163.qingyu.testutil.SourceSlice
import com.mutx163.qingyu.testutil.assertSourceContains
import com.mutx163.qingyu.testutil.assertSourceLacks
import com.mutx163.qingyu.testutil.readKotlinSourceNoStrings
import org.junit.Test

class GlassActionMenusGuardTest {
    @Test
    fun `其余六处菜单使用官方玻璃容器与菜单行`() {
        val menus = listOf(
            body("pages/course/CourseOverviewPage.kt", "private fun BoxScope.CourseOverviewSortPopup("),
            body("pages/time_scheme/TimeSchemeManagementDialogs.kt", "fun TimeSchemeMenuPopup("),
            body("pages/time_scheme/TimeSchemeManagementDialogs.kt", "fun TimeSchemeShareSheetDialog("),
            body("app/SettingsHost.kt", "ThemeDialogMode.ACTIONS -> Box("),
            SourceSlice.between(source("pages/export/IcsExportPage.kt"), "Box(Modifier.fillMaxSize())", "GlassDialog("),
            SourceSlice.between(source("pages/import/warehouse/WarehouseWebLoginHost.kt"), "GlassPopup(", "private fun WarehouseWebLoginMissingUrlPage("),
        )
        menus.forEachIndexed { index, menu ->
            assertSourceContains(menu, "GlassPopup(", "菜单 ${index + 1}")
            assertSourceContains(menu, "GlassPopupItem(", "菜单 ${index + 1}")
            assertSourceContains(menu, "anchorBounds =", "菜单 ${index + 1}")
            assertSourceContains(menu, "onDismissRequest =", "菜单 ${index + 1}")
            assertSourceLacks(menu, "QingyuSheet(", "菜单 ${index + 1}")
            assertSourceLacks(menu, "HorizontalDivider(", "菜单 ${index + 1}")
        }
    }

    @Test
    fun `课程排序保留选中值 编辑课程仍进入删除确认`() {
        val sort = body("pages/course/CourseOverviewPage.kt", "private fun BoxScope.CourseOverviewSortPopup(")
        assertSourceContains(sort, "selected = option.isSelected")
        assertSourceContains(sort, "enabled = show")
        val edit = source("pages/course/AddCoursePage.kt")
        assertSourceContains(edit, "GlassTransformPopup(")
        assertSourceContains(edit, "anchor = courseMenuAnchor")
        assertSourceContains(edit, "val courseMenuAnchor = rememberGlassPopupAnchor()")
        assertSourceContains(edit, "modifier = Modifier.glassPopupAnchor(")
        assertSourceContains(edit, "glassPopupAnchorContent(courseMenuAnchor)")
        assertSourceContains(edit, "anchorContent = courseMenuIcon")
        assertSourceContains(edit, "courseMenuBackdrop = menuBackdrop")
        assertSourceContains(edit, "backdrop = courseMenuBackdrop")
        assertSourceContains(edit, "courseMenuOpen = false\n                    confirmDelete = true")
        assertSourceContains(edit, "MiuixTheme.colorScheme.error")
    }

    @Test
    fun `主题位置与页面采样源传给宿主 原四项操作仍在`() {
        val renderer = source("pages/settings/SettingsPageRenderers.kt")
        val host = source("app/SettingsHost.kt")
        val actions = body("app/SettingsHost.kt", "ThemeDialogMode.ACTIONS -> Box(")
        assertSourceContains(renderer, "menuBounds = it.boundsInWindow()")
        assertSourceContains(renderer, "onMenuAnchor(menuBounds, menuBackdrop)")
        assertSourceContains(host, "themeMenuAnchor = bounds")
        assertSourceContains(host, "anchorBounds = themeMenuAnchor")
        listOf("APPLY", "RENAME", "DUPLICATE", "DELETE").forEach { action ->
            assertSourceContains(actions, "onAction(ThemeRowAction.$action, id)")
        }
        assertSourceContains(actions, "enabled = state != null")
    }

    @Test
    fun `作息分享沿用按钮位置且两条分享链保留`() {
        val host = source("app/TimeSchemeHost.kt")
        val share = body("pages/time_scheme/TimeSchemeManagementDialogs.kt", "fun TimeSchemeShareSheetDialog(")
        assertSourceContains(host, "shareMenuAnchor = anchor ?: Rect.Zero")
        assertSourceContains(host, "anchor = shareMenuAnchor")
        assertSourceContains(share, "if (qrEnabled)")
        assertSourceContains(share, "onClick = onShareQr")
        assertSourceContains(share, "onClick = onShareSystem")
        assertSourceContains(host, "shareAsFile(schemeId)")
        assertSourceContains(host, "shareAsQr(schemeId)")
    }

    @Test
    fun `日历导出菜单锚定导出按钮并保留分享保存`() {
        val export = source("pages/export/IcsExportPage.kt")
        assertSourceContains(export, "exportMenuAnchor = it.boundsInWindow()")
        assertSourceContains(export, "show = viewState.exportActionMenuVisible")
        assertSourceContains(export, "onClick = onShareExported")
        assertSourceContains(export, "onClick = onSaveExported")
        assertSourceContains(export, "onDismissRequest = onDismissExportMenu")
    }

    @Test
    fun `教务更多保留原操作和禁用条件且不采样实时网页`() {
        val page = source("pages/import/warehouse/WarehouseWebLoginPage.kt")
        val host = source("pages/import/warehouse/WarehouseWebLoginHost.kt")
        val menu = SourceSlice.between(host, "GlassPopup(", "private fun WarehouseWebLoginMissingUrlPage(")
        assertSourceContains(page, "onMoreAnchorChanged(it.boundsInWindow())")
        assertSourceContains(host, "onMoreAnchorChanged = { moreMenuAnchor = it }")
        assertSourceContains(menu, "backdrop = null")
        assertSourceContains(menu, "enabled = showMoreMenu && storedLogin != null")
        listOf(
            "executeImportScript(checkOnly = true)", "undoSchoolCourseUpdate()",
            "saveRememberedLogin()", "fillRememberedLogin()", "clearRememberedLogin()",
            "copyCurrentWarehouseUrl()", "showImportLog = true", "copyWebDebugReport()",
        ).forEach { callback -> assertSourceContains(menu, callback) }
    }

    private fun source(path: String): String = readKotlinSourceNoStrings(
        "android/app/src/composeP1/kotlin/com/mutx163/qingyu/$path",
    )

    private fun body(path: String, marker: String): String = SourceSlice.functionBody(source(path), marker)
}
