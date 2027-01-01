package com.mutx163.qingyu.pages.exam

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.course.CoursePortExamAdapter
import com.mutx163.qingyu.course.TimetableExamService
import com.mutx163.qingyu.pages.ShellWiring
import java.time.LocalDateTime

@Composable
internal fun ExamEditorShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
) {
    val snapshot = wiring.timetable.snapshot
    val editingExam = wiring.pendingEditExam
    var examForm by remember(editingExam?.id) {
        mutableStateOf(AddExamFormReducer.initial(editingExam))
    }
    // 四个弹层的开合：页面只暴露回调、不假装自己有选择器（见 AddExamPage KDoc）。
    var datePickerOpen by remember { mutableStateOf(false) }
    var startPickerOpen by remember { mutableStateOf(false) }
    var endPickerOpen by remember { mutableStateOf(false) }
    var coursePickerOpen by remember { mutableStateOf(false) }
    var reminderPickerOpen by remember { mutableStateOf(false) }
    // 正在改的那一条自定义提醒（分钟）；null = 新增
    var reminderEditing by remember { mutableStateOf<Int?>(null) }

    val selectedCourse = AddExamFormReducer.selectedCourse(examForm, snapshot.courses)
    AddExamPage(
        viewState = examForm,
        selectedCourse = selectedCourse,
        courseGroupsEmpty = AddExamFormReducer.courseGroupsEmpty(snapshot.courses),
        dateDisplayText = AddExamFormReducer.dateDisplay(
            state = examForm,
            semesterStart = snapshot.settings.semesterStartDate,
            semesterWeekCount = snapshot.settings.semesterWeekCount,
        ),
        locationHintText = AddExamLogic.locationHint(selectedCourse),
        onBack = onBack,
        onSave = {
            val checked = AddExamFormReducer.validate(examForm)
            examForm = checked.state
            if (checked.blocker == null) {
                runCatching {
                    val exam = AddExamFormReducer.buildExam(
                        state = checked.state,
                        existing = editingExam,
                        now = LocalDateTime.now(),
                    )
                    val service = TimetableExamService(CoursePortExamAdapter(wiring.timetable))
                    if (editingExam != null) service.updateExam(exam) else service.addExam(exam)
                }.onSuccess {
                    wiring.pendingEditExam = null
                    onBack()
                }.onFailure {
                    // Dart `add_exam_screen.dart:1089-1103`：落盘失败弹「保存失败」
                    // 并且**不关页面**（填好的内容还在，用户能立刻重试）。
                    // 这里用页内错误条而不是系统 toast —— 与这一页其余校验失败同一个出口。
                    examForm = examForm.copy(toastMessage = ExamStrings.saveFailed.text)
                }
            }
        },
        onDelete = {
            // 只有编辑态才显示删除按钮（页面按 viewState.isEditing 决定），
            // 删除前的确认框也由页面自己弹。
            editingExam?.let { target ->
                runCatching {
                    TimetableExamService(CoursePortExamAdapter(wiring.timetable))
                        .deleteExam(target.id)
                }.onSuccess {
                    wiring.pendingEditExam = null
                    onBack()
                }.onFailure {
                    examForm = examForm.copy(toastMessage = ExamStrings.saveFailed.text)
                }
            }
        },
        onNameChange = { examForm = AddExamFormReducer.withName(examForm, it) },
        onPickCourse = { if (snapshot.courses.isNotEmpty()) coursePickerOpen = true },
        onPickDate = { datePickerOpen = true },
        onPickStartTime = { startPickerOpen = true },
        onPickEndTime = { endPickerOpen = true },
        onLocationChange = { examForm = AddExamFormReducer.withLocation(examForm, it) },
        onSeatChange = { examForm = AddExamFormReducer.withSeat(examForm, it) },
        onNoteChange = { examForm = AddExamFormReducer.withNote(examForm, it) },
        onReminderPresetChange = {
            examForm = AddExamFormReducer.withReminderPreset(examForm, it)
        },
        onAddCustomReminder = {
            reminderEditing = null
            reminderPickerOpen = true
        },
        onEditCustomReminder = { minutes ->
            reminderEditing = minutes
            reminderPickerOpen = true
        },
        onRemoveCustomReminder = {
            examForm = AddExamFormReducer.withCustomReminderRemoved(examForm, it)
        },
    )

    ExamCoursePickerSheet(
        show = coursePickerOpen,
        options = AddExamFormReducer.coursePickerOptions(
            snapshot.courses,
            examForm.selectedCourseId,
        ),
        onPick = { courseId ->
            coursePickerOpen = false
            examForm = AddExamFormReducer.withCourse(
                examForm,
                snapshot.courses.firstOrNull { it.id == courseId },
            )
        },
        onDismiss = { coursePickerOpen = false },
    )
    ExamDatePickerSheet(
        show = datePickerOpen,
        semesterStart = snapshot.settings.semesterStartDate,
        totalWeeks = snapshot.settings.semesterWeekCount,
        // 没点过日期就不预选（Dart `:700-703`）
        selectedDate = examForm.selectedDate.takeIf { examForm.hasSelectedDate },
        onPick = { date ->
            datePickerOpen = false
            examForm = AddExamFormReducer.withDate(examForm, date)
        },
        onDismiss = { datePickerOpen = false },
    )
    ExamTimePickerSheet(
        show = startPickerOpen,
        title = ExamStrings.examStartTimeLabel.text,
        initial = examForm.startTime,
        onPick = { value ->
            startPickerOpen = false
            examForm = AddExamFormReducer.withStartTime(examForm, value)
        },
        onDismiss = { startPickerOpen = false },
    )
    ExamTimePickerSheet(
        show = endPickerOpen,
        title = ExamStrings.examEndTimeLabel.text,
        initial = examForm.endTime,
        onPick = { value ->
            endPickerOpen = false
            examForm = AddExamFormReducer.withEndTime(examForm, value)
        },
        onDismiss = { endPickerOpen = false },
    )
    ExamReminderPickerSheet(
        show = reminderPickerOpen,
        initialMinutes = reminderEditing,
        onPick = { totalMinutes ->
            reminderPickerOpen = false
            examForm = AddExamFormReducer.withCustomReminderAdded(
                state = examForm,
                totalMinutes = totalMinutes,
                replacingMinutes = reminderEditing,
            )
        },
        onDismiss = { reminderPickerOpen = false },
    )
}

@Composable
internal fun ExamListShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit,
    listAction: ((() -> Unit) -> Unit)?,
    runListAction: (() -> Unit) -> Unit,
) {
    val appSnackbar = LocalAppSnackbar.current
    val repository = wiring.timetable
    val shellContext = LocalContext.current
    // 快照 TimetableSnapshot 不含 exams，故用 tick 无条件触发重组：
    // deleteExam 会 notifyStateChanged，回调里 tick++ 让列表立刻刷新。
    var tick by remember(repository) { mutableStateOf(0) }
    DisposableEffect(repository) {
        val subscription = repository.observe { tick++ }
        onDispose { subscription.close() }
    }
    val examService = remember(repository) {
        TimetableExamService(CoursePortExamAdapter(repository))
    }
    ExamListPage(
        viewState = remember(tick) {
            ExamListLogic.buildListViewState(
                exams = repository.exams,
                courses = repository.courses,
                // 2026-11-01 F24：以前写死 null，屏上永远没有「第 N 周」。
                // 与「添加/编辑考试」同源；没设开学日时模型自己退回只显示日期。
                semesterStart = repository.snapshot.settings.semesterStartDate,
                now = LocalDateTime.now(),
            )
        },
        onBack = onBack,
        onAddExam = {
            runListAction {
                // 「+」是纯新建：必须清掉上一次「点考试进编辑」留下的意图，
                // 否则会带着旧考试的表单打开（与课程页 `clearAddCourseIntent` 同一条纪律）。
                wiring.pendingEditExam = null
                onOpenPage("d3.addExam")
            }
        },
        onOpenExam = { exam ->
            runListAction {
                // F10：以前这里不传 id ⇒ 点进去永远是空白新建表单。现在带对象进编辑态。
                wiring.pendingEditExam = exam
                onOpenPage("d3.addExam")
            }
        },
        onDeleteExam = { exam ->
            // 落盘失败会抛异常；不接就从点击回调逃逸（可能崩）。如实弹「保存失败」，
            // 列表由仓储通知刷新，失败时列表保持不变。
            runCatching { examService.deleteExam(exam.id) }
                .onSuccess {
                    if (listAction != null && wiring.pendingEditExam?.id == exam.id) {
                        wiring.pendingEditExam = null
                        onBack()
                    }
                }
                .onFailure {
                    appSnackbar.show(ExamStrings.saveFailed.text)
                }
        },
    )
}
