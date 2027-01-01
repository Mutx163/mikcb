package com.mutx163.qingyu.pages.crossguard

import com.mutx163.qingyu.testutil.SourceSlice
import com.mutx163.qingyu.testutil.assertSourceContains
import com.mutx163.qingyu.testutil.assertSourceLacks
import com.mutx163.qingyu.testutil.readKotlinSourceNoStrings
import org.junit.Test

class PriorityComponentsGuardTest {
    @Test
    fun `问题报告宿主包住首页而不是透明覆盖首页`() {
        val overlay = body("app/ProblemReportShotOverlay.kt", "internal fun ProblemReportShotOverlayBox(")
        val scaffold = SourceSlice.functionBody(overlay, "Scaffold(")
        assertSourceContains(scaffold, "content()", "报告宿主必须包含首页，透明平级容器会挡住首页点击")
        assertSourceContains(scaffold, "ProblemReportBundleSheet(")
        assertSourceContains(scaffold, "bundleOrNull = preview")
        assertSourceContains(scaffold, "onDismiss = { preview = null }")
    }

    @Test
    fun `主要按钮使用同一套主色与文字颜色`() {
        val overview = body("pages/course/CourseOverviewPage.kt", "private fun CourseOverviewActionButton(")
        assertSourceContains(overview, "colors = ButtonDefaults.buttonColorsPrimary()")
        assertSourceLacks(overview, "color = MiuixTheme.colorScheme.onPrimary")
        listOf(
            "pages/sync/CloudSyncPage.kt" to "onClick = onSaveAdvanced",
            "pages/sync/CloudSyncPage.kt" to "onClick = onClick",
            "pages/sync/CloudBackupListPage.kt" to "onClick = onCreateBackup",
            "pages/import/warehouse/WarehouseAdapterDetailPage.kt" to "onClick = onOpenWebLogin",
            "pages/import/warehouse/WarehouseAdapterDetailPage.kt" to "onClick = { onSaveCustomUrl(editUrl) }",
            "pages/import/warehouse/WarehouseCustomDebugPage.kt" to "onClick = ::submitForm",
            "pages/import/warehouse/WarehouseCustomDebugPage.kt" to "onClick = { openEditor(null) }",
            "pages/import/warehouse/WarehouseCustomDebugPage.kt" to "onClick = { onRunDebug(record) }",
            "pages/import/warehouse/AiImageCourseImportPage.kt" to "parseResult?.let { onConfirmImport(it) }",
            "pages/export/IcsExportPage.kt" to "onClick = onSyncCalendar",
            "pages/export/IcsExportPage.kt" to "exportBackdrop = menuBackdrop",
        ).forEach { (path, callback) ->
            val file = source(path)
            assertSourceContains(file, callback, path)
            val button = file.substringBeforeLast(callback).substringAfterLast("Button(")
            assertSourceContains(button, "colors = ButtonDefaults.buttonColorsPrimary(),", path)
        }
        val lan = source("pages/transfer/LanEditPage.kt")
        assertSourceContains(lan, "ButtonDefaults.buttonColorsPrimary()")
    }

    @Test
    fun `地点规则使用官方删除按钮 分段选择与添加按钮`() {
        val page = source("pages/time_scheme/LocationTimeGroupEditorPage.kt")
        assertSourceContains(page, "IconButton(")
        assertSourceContains(page, "contentDescription = LocationTimeMatchStrings.deleteAction.text")
        assertSourceContains(page, "TabRow(")
        assertSourceContains(page, "selectedTabIndex = LocationKeywordMatchMode.entries.indexOf(newMode)")
        assertSourceContains(page, "onTabSelected = { newMode = LocationKeywordMatchMode.entries[it] }")
        assertSourceContains(page, "text = LocationTimeMatchStrings.addBuilding.text")
        assertSourceContains(page, "colors = ButtonDefaults.textButtonColorsPrimary()")
        assertSourceLacks(page, ".clickable")
    }

    @Test
    fun `选校更多菜单消费状态并接通反馈与调试`() {
        val page = source("pages/import/warehouse/WarehouseCourseImportPage.kt")
        val menu = SourceSlice.between(page, "GlassTransformPopup(", "private fun QuickImportIconBadge(")
        assertSourceContains(page, "Modifier.glassPopupAnchor(menuAnchor")
        assertSourceContains(page, "glassPopupAnchorContent(menuAnchor)")
        assertSourceContains(page, "show = showMoreMenu")
        assertSourceContains(menu, "GlassPopupItem(")
        assertSourceContains(menu, "showMoreMenu = false")
        assertSourceContains(menu, "onFeedbackClick()")
        assertSourceContains(menu, "onCustomDebugClick()")
        assertSourceLacks(menu, "onExecutionLogClick()")
    }

    @Test
    fun `十个优先弹层按实时显隐退场`() {
        listOf(
            Triple("pages/about/AboutUpdatePage.kt", "private fun DownloadProgressDialog(", "show = download != null"),
            Triple("pages/diagnostics/ProblemReportSheet.kt", "internal fun ProblemReportSheet(", "show = show"),
            Triple("app/ProblemReportHost.kt", "private fun RecentReportsSheet(", "show = items != null"),
            Triple("app/CourseRecolorSheet.kt", "fun CourseRecolorSheetHost(", "show = show && snapshot.courses.isNotEmpty()"),
            Triple("app/DayMoveSheet.kt", "internal fun DayMoveSheet(", "show = show && picking == null"),
            Triple("app/LiveSelfCheckHost.kt", "private fun CourseTestPickerDialog(", "QingyuSheet(show = show"),
            Triple("app/LiveSelfCheckHost.kt", "private fun CourseTestStageDialog(", "QingyuSheet(show = show"),
            Triple("pages/import/warehouse/WarehouseCoursesImportDialogs.kt", "internal fun WarehouseSchoolCourseUpdateSheet(", "show = update != null"),
        ).forEach { (path, marker, driver) ->
            val popup = body(path, marker)
            assertSourceContains(popup, driver, marker)
            assertSourceLacks(popup, "show = true", marker)
        }
        assertSourceContains(source("pages/import/warehouse/WarehouseCheckHost.kt"), "show = offer != null && !checks.manual && offer.first.matches(snapshot)")
        val shell = readKotlinSourceNoStrings(mainRoot + "pages/ShellPageIndex.kt")
        assertSourceContains(shell, "show = movedDetail != null")
        assertSourceLacks(shell, "movedDetail?.let { course ->")
    }

    @Test
    fun `关闭保留数据并且重开更新核对清空勾选`() {
        val report = source("app/ProblemReportHost.kt")
        assertSourceContains(report, "shownItems.forEach")
        assertSourceContains(report, "if (bundleOrNull != null) shownBundle = bundleOrNull")
        assertSourceContains(report, "show = bundleOrNull != null")
        assertSourceContains(report, "LaunchedEffect(bundleOrNull)")
        assertSourceContains(source("pages/diagnostics/ProblemReportSheet.kt"), "LaunchedEffect(show)")
        assertSourceLacks(report, "val bundle = preview ?: return")
        val about = source("pages/about/AboutUpdatePage.kt")
        assertSourceContains(about, "if (download != null) shown = download")
        assertSourceLacks(about, "if (download != null) {")
        val update = body("pages/import/warehouse/WarehouseCoursesImportDialogs.kt", "internal fun WarehouseSchoolCourseUpdateSheet(")
        assertSourceContains(update, "if (update != null) shown = update")
        assertSourceContains(update, "LaunchedEffect(update)")
        assertSourceContains(update, "if (update != null) selected = emptySet()")
        val web = source("pages/import/warehouse/WarehouseWebLoginHost.kt")
        assertSourceContains(web, "update = courseUpdate")
        assertSourceLacks(web, "courseUpdate?.let { update ->")
        assertSourceLacks(source("app/LiveSelfCheckHost.kt"), "if (pickingCourse) {")
        val launcher = body("app/DayMoveSheet.kt", "internal fun rememberDayMoveLauncher(")
        assertSourceContains(launcher, "onDismiss = { show = false }")
        assertSourceLacks(launcher, "source = null")
    }

    @Test
    fun `重新配色全部调用点由显隐驱动且空课表不自动触发关闭`() {
        listOf("pages/PagesShellActivity.kt", "pages/ShellPageIndex.kt", "pages/ShellWiring.kt").forEach { path ->
            val file = readKotlinSourceNoStrings(mainRoot + path)
            assertSourceContains(file, "CourseRecolorSheetHost(", path)
            assertSourceContains(file, "show =", path)
            assertSourceLacks(file, "if (showRecolorSheet) {", path)
        }
        val recolor = body("app/CourseRecolorSheet.kt", "fun CourseRecolorSheetHost(")
        assertSourceContains(recolor, "if (show && snapshot.courses.isEmpty())")
        assertSourceContains(recolor, "LaunchedEffect(show)")
    }

    private fun source(path: String): String = readKotlinSourceNoStrings(renderRoot + path)
    private fun body(path: String, marker: String): String = SourceSlice.functionBody(source(path), marker)

    private val renderRoot = "android/app/src/composeP1/kotlin/com/mutx163/qingyu/"
    private val mainRoot = "android/app/src/main/kotlin/com/mutx163/qingyu/"
}
