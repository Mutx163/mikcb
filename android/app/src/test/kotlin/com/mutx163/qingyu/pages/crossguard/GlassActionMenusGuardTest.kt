package com.mutx163.qingyu.pages.crossguard

import com.mutx163.qingyu.testutil.SourceSlice
import com.mutx163.qingyu.testutil.assertSourceContains
import com.mutx163.qingyu.testutil.assertSourceLacks
import com.mutx163.qingyu.testutil.readKotlinSourceNoStrings
import org.junit.Test

class GlassActionMenusGuardTest {
    @Test
    fun `七处菜单使用官方变形与二级菜单`() {
        val menus = listOf(
            Triple("GlassTransformPopup(", "anchor =", body("pages/course/CourseOverviewPage.kt", "private fun BoxScope.CourseOverviewSortPopup(")),
            Triple("GlassTransformPopup(", "anchor =", body("pages/time_scheme/TimeSchemeManagementDialogs.kt", "fun TimeSchemeMenuPopup(")),
            Triple("GlassSecondaryPopup(", "materialAnchor =", body("pages/time_scheme/TimeSchemeManagementDialogs.kt", "fun TimeSchemeShareSheetDialog(")),
            Triple("GlassTransformPopup(", "anchor =", SourceSlice.between(body("app/SettingsHost.kt", "internal fun SettingsThemeDialogHost("), "Box(Modifier.fillMaxSize())", "when (current?.mode)")),
            Triple("GlassTransformPopup(", "anchor =", SourceSlice.between(source("pages/course/AddCoursePage.kt"), "Box(Modifier.fillMaxSize())", "GlassDialog(")),
            Triple("GlassTransformPopup(", "anchor =", SourceSlice.between(source("pages/export/IcsExportPage.kt"), "Box(Modifier.fillMaxSize())", "GlassDialog(")),
            Triple("GlassTransformPopup(", "anchor =", SourceSlice.between(source("pages/import/warehouse/WarehouseWebLoginHost.kt"), "GlassTransformPopup(", "private fun WarehouseWebLoginMissingUrlPage(")),
        )
        menus.forEachIndexed { index, (container, anchor, menu) ->
            assertSourceContains(menu, container, "菜单 ${index + 1}")
            assertSourceContains(menu, "GlassPopupItem(", "菜单 ${index + 1}")
            assertSourceContains(menu, anchor, "菜单 ${index + 1}")
            assertSourceContains(menu, "onDismissRequest =", "菜单 ${index + 1}")
            assertSourceLacks(menu, "GlassPopup(", "菜单 ${index + 1}")
            assertSourceLacks(menu, "QingyuSheet(", "菜单 ${index + 1}")
            assertSourceLacks(menu, "HorizontalDivider(", "菜单 ${index + 1}")
        }
    }

    @Test
    fun `课程排序保留选中值 编辑课程仍进入删除确认`() {
        val sort = body("pages/course/CourseOverviewPage.kt", "private fun BoxScope.CourseOverviewSortPopup(")
        assertSourceContains(sort, "selected = option.isSelected")
        assertSourceContains(sort, "enabled = show")
        val overview = source("pages/course/CourseOverviewPage.kt")
        assertSourceContains(overview, "sortBackdrop = menuBackdrop")
        assertSourceContains(overview, "glassPopupAnchorContent(sortAnchor)")
        assertSourceContains(overview, "anchorContent = sortIcon")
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
    fun `主题共享按钮与采样源 菜单在首次展开前已挂载`() {
        val renderer = source("pages/settings/SettingsPageRenderers.kt")
        val host = source("app/SettingsHost.kt")
        val actions = body("app/SettingsHost.kt", "internal fun SettingsThemeDialogHost(")
        val menu = SourceSlice.between(actions, "Box(Modifier.fillMaxSize())", "when (current?.mode)")
        assertSourceContains(renderer, "modifier = Modifier.glassPopupAnchor(")
        assertSourceContains(renderer, "glassPopupAnchorContent(menuAnchor)")
        assertSourceContains(renderer, "onMenuAnchor(menuAnchor, menuBackdrop, menuIcon)")
        assertSourceContains(host, "themeMenuAnchor = anchor")
        assertSourceContains(host, "themeMenuContent = content")
        assertSourceContains(host, "anchor = themeMenuAnchor")
        assertSourceContains(menu, "show = state?.mode == ThemeDialogMode.ACTIONS")
        listOf("APPLY", "RENAME", "DUPLICATE", "DELETE").forEach { action ->
            assertSourceContains(menu, "onAction(ThemeRowAction.$action, id)")
        }
    }

    @Test
    fun `作息分享作为二级菜单保留父菜单与两条分享链`() {
        val host = source("app/TimeSchemeHost.kt")
        val page = source("pages/time_scheme/TimeSchemeManagementPage.kt")
        val share = body("pages/time_scheme/TimeSchemeManagementDialogs.kt", "fun TimeSchemeShareSheetDialog(")
        assertSourceContains(page, "onOpenMenu(menuAnchor, menuBackdrop, menuIcon)")
        assertSourceContains(page, "glassPopupAnchorContent(menuAnchor)")
        assertSourceContains(host, "menuAnchor = anchor")
        assertSourceContains(host, "menuContent = icon")
        assertSourceContains(host, "stacked = recordShareBackdrop")
        assertSourceContains(host, "onMenuWidthChanged = { primaryMenuWidth = it }")
        assertSourceContains(share, "GlassPopupSizing(minWidth = minWidth)")
        assertSourceContains(host, "layerBackdrop(shareBackdrop)")
        assertSourceContains(host, "onDismissFinished = { recordShareBackdrop = false }")
        assertSourceContains(host, "onShareAnchorChanged = { if (!recordShareBackdrop) shareMenuAnchor = it }")
        assertSourceContains(share, "GlassSecondaryPopup(")
        assertSourceContains(share, "materialAnchor = materialAnchor")
        assertSourceContains(share, "if (qrEnabled)")
        assertSourceContains(share, "onClick = onShareQr")
        assertSourceContains(share, "onClick = onShareSystem")
        assertSourceContains(host, "shareAsFile(schemeId)")
        assertSourceContains(host, "shareAsQr(schemeId)")
    }

    @Test
    fun `日历导出共享按钮内容和背景并保留分享保存`() {
        val export = source("pages/export/IcsExportPage.kt")
        assertSourceContains(export, "val exportMenuAnchor = rememberGlassPopupAnchor()")
        assertSourceContains(export, "glassPopupAnchorContent(exportMenuAnchor)")
        assertSourceContains(export, "exportBackdrop = menuBackdrop")
        assertSourceContains(export, "anchorContent = exportContent")
        assertSourceContains(export, "show = viewState.exportActionMenuVisible")
        assertSourceContains(export, "onClick = onShareExported")
        assertSourceContains(export, "onClick = onSaveExported")
        assertSourceContains(export, "onDismissRequest = onDismissExportMenu")
    }

    @Test
    fun `教务更多共享按钮 保留原操作且不采样实时网页`() {
        val page = source("pages/import/warehouse/WarehouseWebLoginPage.kt")
        val host = source("pages/import/warehouse/WarehouseWebLoginHost.kt")
        val menu = SourceSlice.between(host, "GlassTransformPopup(", "private fun WarehouseWebLoginMissingUrlPage(")
        assertSourceContains(page, "onMoreAnchorChanged(moreAnchor, moreIcon)")
        assertSourceContains(page, "glassPopupAnchorContent(moreAnchor)")
        assertSourceContains(host, "moreMenuAnchor = anchor")
        assertSourceContains(host, "moreMenuIcon = icon")
        assertSourceContains(menu, "anchorContent = moreMenuIcon")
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
