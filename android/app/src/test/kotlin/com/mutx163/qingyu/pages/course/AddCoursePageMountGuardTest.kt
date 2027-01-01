package com.mutx163.qingyu.pages.course

import com.mutx163.qingyu.testutil.readKotlinSourceNoStrings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「哪些周上」弹层的**常驻组合**守卫（2026-11-03 建立）。
 *
 * 原来宿主写成 `if (openDraft != null && weekDraftEntryId != null) { AddCourseWeekPickerDialog(...) }`
 * ——数据存在性当挂载开关，官方退场动画一次都播不出来（与 2026-11-02 弹层债同一条口径）。
 * 正确配方：弹层常驻组合、`show` 显式驱动、内部 `rememberLastNonNull` 钉住退场期草稿。
 *
 * composeP1 源集不进 `src/test` 的编译单元，所以读源码文本（与 `TimetableProfilesDialogGuardTest`
 * 同一套做法）；读法走 `testutil` 共享剥离 [readKotlinSourceNoStrings]（2026-11-11 迁移：
 * 匿名字符串里的同名片段不再能满足判据）；找不到文件由共享件直接判失败，不静默跳过。
 */
class AddCoursePageMountGuardTest {

    @Test
    fun `教师地点弹层关闭时保留编辑目标 显隐读取实时目标`() {
        val source = pageSource()
        assertTrue(
            "关闭后仍须保留教师或地点类型，避免退场时切成全部教师候选",
            source.contains("val pickerTarget = rememberLastNonNull(fieldPickerTarget)"),
        )
        assertTrue(
            "保留的目标只供内容使用，弹层显隐必须读取实时目标",
            source.contains("show = fieldPickerTarget != null"),
        )
    }

    @Test
    fun `教师地点弹层只在打开时重置输入 避免关闭时展开全部候选`() {
        val source = readKotlinSourceNoStrings(
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/course/CourseFieldPickerSheet.kt",
        )
        assertTrue(
            "输入草稿不应随关闭或确认回写重建",
            source.contains("val textState = remember { TextFieldState(value) }"),
        )
        assertTrue(
            "每次打开才读取当前值，退场期间保留筛选内容",
            Regex("""LaunchedEffect\(show\)\s*\{\s*if \(show\) textState\.setTextAndPlaceCursorAtEnd\(value\)\s*}""").containsMatchIn(source),
        )
    }

    @Test
    fun `周选择弹层必须常驻组合 显隐只由 show 驱动`() {
        val source = pageSource()
        assertFalse(
            "禁止用数据存在性当挂载开关：`if (openDraft != null …)` 会让退场动画一次都播不出来",
            source.contains("if (openDraft != null"),
        )
        assertFalse(
            "`weekDraftEntryId != null` 也不许再作为挂载条件",
            source.contains("if (openDraft != null && weekDraftEntryId != null)"),
        )
        assertTrue(
            "弹层必须常驻组合，显隐由 `show = weekDraft != null && weekDraftEntryId != null` 驱动",
            source.contains("show = weekDraft != null && weekDraftEntryId != null"),
        )
        assertTrue(
            "退场动画期间要用 `rememberLastNonNull` 钉住最后一份草稿",
            source.contains("rememberLastNonNull(draftOrNull)"),
        )
    }

    @Test
    fun `放弃修改弹层必须常驻组合 显隐只由 show 驱动`() {
        val source = pageSource()
        // 行首锚定：注释里提到 `if (confirmDiscard)` 不会假红/假绿。
        assertFalse(
            "禁止条件挂载：`if (confirmDiscard) { OverlayDialog(show = true) }` 会在关闭瞬间" +
                "把整棵弹层摘出组合，官方退场动画一次都播不出来",
            conditionalMount("confirmDiscard").containsMatchIn(source),
        )
        assertTrue(
            "放弃修改弹层必须常驻组合，显隐由 `show = confirmDiscard` 驱动",
            source.contains("show = confirmDiscard"),
        )
        assertFalse(
            "组件常驻后不许再写死 `show = true`",
            Regex("""^\s*show = true""", RegexOption.MULTILINE).containsMatchIn(source),
        )
    }

    @Test
    fun `删除课程确认弹层必须常驻组合 显隐只由 show 驱动`() {
        val source = pageSource()
        assertFalse(
            "禁止条件挂载：`if (confirmDelete && isEditing) { OverlayDialog(show = true) }` " +
                "会让退场动画一次都播不出来",
            conditionalMount("confirmDelete && isEditing").containsMatchIn(source),
        )
        assertTrue(
            "删除确认弹层必须常驻组合，显隐由 `show = confirmDelete && isEditing` 驱动",
            source.contains("show = confirmDelete && isEditing"),
        )
    }

    /** 行首锚定的条件挂载判据：注释 / KDoc 里的同名字样不算命中。 */
    private fun conditionalMount(condition: String): Regex =
        Regex("""^\s*if \(${Regex.escape(condition)}\) \{""", RegexOption.MULTILINE)

    @Test
    fun `壳必须把沿用课程与教师地点候选传进加课页`() {
        val source = shellIndexSource()
        assertTrue(
            "壳必须传 courseTemplates（不传的话「沿用已有课程」按钮会退化成死按钮）",
            source.contains("courseTemplates = snapshot.courses"),
        )
        assertTrue("教师候选必须接线", source.contains("teacherSuggestions = courseFieldSuggestions.teachers"))
        assertTrue("地点候选必须接线", source.contains("locationSuggestions = courseFieldSuggestions.locations"))
        assertTrue(
            "候选必须由 CourseFieldSuggestionLogic 从课程 + 日程算出，不许写死",
            source.contains("CourseFieldSuggestionLogic.build("),
        )
        assertFalse("不许把候选写成空表冒充接线", source.contains("teacherSuggestions = emptyList()"))
    }

    /**
     * 起止节联动（Dart add_course_screen.dart:1072-1088）：改起始节必须走
     * [AddCourseFormLogic.withStartSection]（抬止节），止节滚轮必须只给
     * [AddCourseFormLogic.endSectionChoices]。2026-12-02 前两处都是裸 `copy` / 全量候选，
     * 能存出「起 5 止 3」的倒置区间。
     */
    @Test
    fun `起止节联动必须接上 不许存出倒置区间`() {
        val source = pageSource()
        assertTrue(
            "改起始节要走 AddCourseFormLogic.withStartSection",
            source.contains("draft = AddCourseFormLogic.withStartSection(draft, section)"),
        )
        assertTrue(
            "止节候选要走 AddCourseFormLogic.endSectionChoices",
            source.contains("AddCourseFormLogic.endSectionChoices(sectionNumbers, draft.startSection)"),
        )
        assertFalse(
            "起始节不许再裸 copy（止节不会跟着抬）",
            source.contains("draft.copy(startSection = section)"),
        )
    }

    /** 壳页索引：`ShellPageIndex.kt`（课程域宿主接线，读源码判，不上编译单元）。 */
    private fun shellIndexSource(): String {
        val index = readKotlinSourceNoStrings("android/app/src/main/kotlin/com/mutx163/qingyu/pages/ShellPageIndex.kt")
        assertTrue("编辑入口必须接课程宿主", index.contains("CourseEditorShellHost(wiring, onBack, onBackToRoot, onReloadEditor, timetableTarget)"))
        return readKotlinSourceNoStrings("android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/course/CourseShellHost.kt")
            .substringAfter("fun CourseEditorShellHost(", "").substringBefore("fun CourseConflictShellHost(")
    }

    private fun pageSource(): String =
        readKotlinSourceNoStrings("android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/course/AddCoursePage.kt")
}
