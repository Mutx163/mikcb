package com.mutx163.qingyu.pages

import com.mutx163.qingyu.testutil.assertSourceContains
import com.mutx163.qingyu.testutil.readKotlinSourceNoStrings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetExitContentGuardTest {
    private val renderRoot = "android/app/src/composeP1/kotlin/com/mutx163/qingyu/"
    private val closingReset = Regex("""remember\([^)]*\b(show|visible)\b[^)]*\)""")

    @Test
    fun `关闭不得重建输入和滚轮草稿`() {
        val files = listOf(
            "pages/course/CourseFollowupSheets.kt",
            "pages/course/CourseNoteSheet.kt",
            "pages/course/ClassAlarmSheet.kt",
            "pages/course/AddCoursePage.kt",
            "pages/exam/ExamPickerSheets.kt",
            "pages/task/TaskPickerSheets.kt",
            "pages/schedule/AddScheduleItemPage.kt",
            "pages/export/IcsExportPage.kt",
            "pages/time_scheme/TimeSchemeQuickGenerateSheet.kt",
            "pages/import/warehouse/WarehouseCoursesImportDialogs.kt",
            "app/SettingsSemesterHost.kt",
            "app/SettingsHolidayHost.kt",
            "app/TimeSchemeHost.kt",
            "app/SettingsHost.kt",
        )
        val offenders = files.flatMap { path ->
            val source = readKotlinSourceNoStrings(renderRoot + path)
            assertTrue("未读到 $path", source.isNotBlank())
            closingReset.findAll(source).map { "$path: ${it.value}" }.toList()
        }
        assertTrue("关闭会重建草稿：\n${offenders.joinToString("\n")}", offenders.isEmpty())
    }

    @Test
    fun `重建判据能拦截旧写法且不会误伤打开时回填`() {
        assertTrue(closingReset.containsMatchIn("remember(show, initial) { mutableStateOf(initial) }"))
        assertTrue(closingReset.containsMatchIn("remember(course?.id, week, show) { mutableStateOf(initial) }"))
        assertTrue(closingReset.containsMatchIn("remember(visible) { mutableStateOf(initial) }"))
        assertFalse(closingReset.containsMatchIn("remember { mutableStateOf(initial) }; LaunchedEffect(show) { if (show) text = initial }"))
        assertFalse(closingReset.containsMatchIn("remember(shownHex) { mutableStateOf(initial) }"))
    }

    @Test
    fun `退出内容使用保留目标而显隐仍读取实时状态`() {
        val checks = listOf(
            "pages/course/AddCoursePage.kt" to "val wheelEndpoint = rememberLastNonNull(pickingWeekEndpoint)",
            "pages/course/AddCoursePage.kt" to "show = pickingWeekEndpoint != null",
            "pages/schedule/AddScheduleItemPage.kt" to "val dateEndpoint = shownDateEndpoint",
            "pages/export/IcsExportPage.kt" to "val fieldBeingPicked = shownDateField",
            "pages/course/CourseActionSheet.kt" to "val confirmScope = shownDeleteScope",
            "pages/course/CourseActionSheet.kt" to "val section = shownDetails.sections.getOrNull(selectedIndex)",
            "pages/course/CourseActionSheet.kt" to "if (section == null) return@detail",
            "pages/course/CourseActionSheet.kt" to "show = course != null && stage == CourseSheetStage.NOTE",
            "pages/course/CourseFollowupSheets.kt" to "show = show && editingLocation",
            "pages/course/ClassAlarmSheet.kt" to "show = show && pendingConfirm != null",
            "pages/time_scheme/TimeSchemeEditorPage.kt" to "val chosenStart = shownStart",
            "pages/time_scheme/TimeSchemeEditorPage.kt" to "key(pickerSession, chosenStart)",
            "pages/schedule/ScheduleDateRulePage.kt" to "show = draft != null",
            "pages/time_scheme/LocationTimeMatchHost.kt" to "show = pendingApplyCount != null",
        )
        checks.forEach { (path, needle) ->
            assertSourceContains(readKotlinSourceNoStrings(renderRoot + path), needle, path)
        }
    }

    @Test
    fun `设置取色只在打开时回填 不在关闭时恢复旧色`() {
        val source = readKotlinSourceNoStrings(renderRoot + "app/SettingsHost.kt")
        assertSourceContains(source, "LaunchedEffect(initialHex)")
        assertTrue(
            "取色关闭不得恢复旧色",
            Regex("""LaunchedEffect\(initialHex\)\s*\{\s*if \(initialHex != null\)""").containsMatchIn(source),
        )
    }
}
