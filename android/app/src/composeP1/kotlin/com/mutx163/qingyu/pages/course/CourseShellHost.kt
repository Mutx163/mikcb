package com.mutx163.qingyu.pages.course

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.components.settingsPaneWidth
import com.mutx163.qingyu.course.CourseDomain
import com.mutx163.qingyu.pages.ShellTimetableTarget
import com.mutx163.qingyu.pages.ShellWiring
import com.mutx163.qingyu.pages.conflict.CourseConflictPage
import com.mutx163.qingyu.pages.conflict.buildCourseConflictView
import com.mutx163.qingyu.pages.import.rememberConfirmation

@Composable
internal fun CourseEditorShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
    onBackToRoot: () -> Unit,
    onReloadEditor: () -> Unit,
    timetableTarget: ShellTimetableTarget?,
) {
    val appSnackbar = LocalAppSnackbar.current
    val draft = remember { CourseDraftState(onReloadEditor) }
    DisposableEffect(draft) {
        wiring.activeCourseDraft = draft
        onDispose { if (wiring.activeCourseDraft === draft) wiring.activeCourseDraft = null }
    }
    val listWidth = settingsPaneWidth()
    val manualConfirmation = timetableTarget?.let { rememberConfirmation(wiring, timetableTarget) }
    val baseline = manualConfirmation?.baseline ?: wiring.timetable.snapshot
    val snapshot = timetableTarget?.newProfile?.let { draft ->
        remember(manualConfirmation) {
            baseline.copy(settings = draft.settings, activeTimeSchemeId = draft.settings.activeTimeSchemeId)
        }
    } ?: baseline
    // 「沿用已有课程」候选 + 教师/地点候选：发布版 provider.courseGroups /
    // uniqueTeachers / uniqueLocations 的拍平视图；同一个纯函数算一份，三处共用。
    val courseFieldSuggestions = CourseFieldSuggestionLogic.build(
        courses = snapshot.courses,
        scheduleLocations = snapshot.scheduleItems.map { it.location },
    )
    // 时间模板解析（发布版 `_resolveEntryTimeScheme`）：生效模板、节数上界、钟点提示同源一份。
    fun resolveEntryTimeScheme(entry: AddCourseScheduleEntryData, location: String) =
        AddCourseEntryTimeSchemeLogic.resolve(
            schemes = snapshot.timeSchemes,
            settings = snapshot.settings,
            locationTimeGroups = snapshot.locationTimeGroups,
            timeSchemeIdOverride = entry.timeSchemeIdOverride,
            location = location,
            startSection = entry.startSection,
            endSection = entry.endSection,
            originalCourse = entry.originalCourse,
        )
    // 保存会替换同名整组，编辑入口只给一条课次时也要载入完整分组。
    val editGroupName = wiring.pendingEditGroup?.name ?: wiring.pendingEditCourse?.name
    val editGroup = editGroupName?.let { name ->
        CourseGroup(name, CourseDomain.coursesSharingName(snapshot.courses, name))
    }
    AddCoursePage(
        draft = draft,
        manualConfirmation = manualConfirmation,
        onManualSaved = {
            wiring.clearAddCourseIntent()
            onBackToRoot()
        },
        initialCourse = wiring.pendingEditCourse,
        courseGroup = editGroup,
        // 「作业 → 查看课程」带进来的来源周次（Dart `AddCourseScreen(initialWeek: task.sourceWeek)`）。
        // 其余入口为 null，行为与之前一致。
        initialWeek = wiring.pendingEditWeek,
        initialDayOfWeek = wiring.pendingAddCourseSeed?.first,
        initialStartSection = wiring.pendingAddCourseSeed?.second,
        initialEndSection = wiring.pendingAddCourseEndSection,
        availableWeeks = (1..snapshot.settings.semesterWeekCount.coerceAtLeast(1)).toList(),
        globalSectionCount = snapshot.settings.sections.size,
        // 「沿用已有课程」候选（发布版 `provider.courseGroups` 的拍平视图）。
        courseTemplates = snapshot.courses,
        teacherSuggestions = courseFieldSuggestions.teachers,
        locationSuggestions = courseFieldSuggestions.locations,
        // 时间模板：候选 + 当前生效模板名（null = 没有生效模板，显示「跟随当前课表」）。
        timeSchemes = snapshot.timeSchemes,
        activeTimeSchemeName = snapshot.timeSchemes.firstOrNull { it.id == snapshot.activeTimeSchemeId }?.name,
        // 时间模板解析接线（C2）：候选节次上界 + 行内钟点 / 弹层来源都走同一个解析器。
        entrySchemeSectionCount = { entry, location ->
            resolveEntryTimeScheme(entry, location).sectionCount.takeIf { it > 0 }
        },
        entryTimeSchemeInfo = { entry, location -> resolveEntryTimeScheme(entry, location) },
        clockResolver = { entry -> resolveEntryTimeScheme(entry, entry.location).clock },
        onSave = { payload ->
            // 服务校验 / 落盘失败会抛异常。不接的话异常从 Compose 点击回调里逃逸，
            // 用户可能看到闪退；Dart 口径是「失败弹保存失败、**不关页**」，填好的内容还在。
            val result = runCatching { wiring.applyAddCourseSave(payload) }
            result.onFailure { appSnackbar.show(AddCourseStrings.saveFailed.text) }
            result.onSuccess {
                if (listWidth == null) {
                    wiring.clearAddCourseIntent()
                    onBack()
                    return@onSuccess
                }
                val saved = payload.savedGroup(wiring.timetable.snapshot.courses)
                val focusedId = wiring.pendingEditCourse?.id
                val previousGroup = wiring.pendingEditGroup
                wiring.clearAddCourseIntent()
                wiring.pendingEditCourse = saved.courses.firstOrNull { it.id == focusedId }
                if (previousGroup != null || wiring.pendingEditCourse == null) {
                    wiring.pendingEditGroup = CourseGroup(saved.name, saved.courses)
                }
                draft.reloadEditor()
                val message = when (payload.mode) {
                    AddCourseSaveMode.ADD -> AddCourseStrings.courseAddedSuccess
                    AddCourseSaveMode.UPDATE_GROUP -> AddCourseStrings.courseUpdatedSuccess
                }
                appSnackbar.show(message.text)
            }
            result.isSuccess
        },
        onDelete = {
            // 确认弹窗由 AddCoursePage 自己渲染（`AddCoursePage.kt:556-580`），
            // 这里只在用户确认后执行删除；失败则留在页面上（Dart 口径：不报成功、不关页）。
            if (wiring.deleteEditingCourse()) {
                wiring.clearAddCourseIntent()
                onBack()
            }
        },
        onBack = {
            wiring.clearAddCourseIntent()
            onBack()
        },
    )
}

@Composable
internal fun CourseConflictShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit,
) {
    val repository = wiring.timetable
    var snapshot by remember(repository) { mutableStateOf(repository.snapshot) }
    DisposableEffect(repository) {
        val subscription = repository.observe { snapshot = it }
        onDispose { subscription.close() }
    }
    CourseConflictPage(
        view = buildCourseConflictView(snapshot.courses),
        onBack = onBack,
        onOpenCourse = { courseId ->
            val target = snapshot.courses.firstOrNull { it.id == courseId }
            wiring.pendingEditCourse = target
            wiring.pendingAddCourseSeed = null
            // 冲突页这一路同样不带来源周次，清掉上一条路径可能留下的意图。
            wiring.pendingEditWeek = null
            // 带**同名整组**进编辑页（Dart `course_conflict_screen.dart:104-125`：
            // `AddCourseScreen(courseGroup: group, initialCourse: course)`）。
            // 只带单课会让保存走整组替换时把同名其它课次一起清掉（P0）。
            val siblings = target?.let { picked ->
                snapshot.courses.filter { it.name == picked.name }
            }
            wiring.pendingEditGroup = if (target == null || siblings.isNullOrEmpty()) {
                null
            } else {
                com.mutx163.qingyu.pages.course.CourseGroup(
                    name = target.name,
                    courses = siblings,
                )
            }
            onOpenPage("d1.addCourse")
        },
    )
}
