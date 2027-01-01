package com.mutx163.qingyu.pages.task

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.app.AddTaskFormReducer
import com.mutx163.qingyu.app.TaskListHost
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.course.TimetableCourseService
import com.mutx163.qingyu.pages.ShellWiring

@Composable
internal fun TaskListShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit,
    listAction: ((() -> Unit) -> Unit)?,
    runListAction: (() -> Unit) -> Unit,
) {
    TaskListHost(
        repository = wiring.timetable,
        runListAction = runListAction,
        onBack = onBack,
        isEditingTask = { listAction != null && wiring.pendingTaskForEdit?.id == it },
        onOpenAddTask = {
            wiring.pendingTaskForEdit = null
            wiring.pendingTaskCourse = null
            wiring.pendingTaskWeek = null
            onOpenPage("d2.addTask")
        },
        // 点任务行 → 带这条任务进「编辑任务」表单。
        onOpenEditTask = { task ->
            wiring.pendingTaskForEdit = task
            wiring.pendingTaskCourse = null
            wiring.pendingTaskWeek = null
            onOpenPage("d2.addTask")
        },
        // 课程直达：带这门课进课程编辑页（与课程总览点课程同一落点 d1.addCourse）。
        // 2026-10-29：补上来源周次——Dart `task_list_screen.dart:346-357` 传的是
        // `AddCourseScreen(course: course, initialWeek: task.sourceWeek)`，
        // 少这一条则打开后周次区间落在默认值上，看不到这条作业的来源周。
        onOpenCourse = { course, sourceWeek ->
            wiring.clearAddCourseIntent()
            wiring.pendingEditCourse = course
            wiring.pendingEditWeek = sourceWeek
            onOpenPage("d1.addCourse")
        },
    )
}

@Composable
internal fun TaskEditorShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
) {
    val appSnackbar = LocalAppSnackbar.current
    val taskSnapshot = wiring.timetable.snapshot
    val editingTask = wiring.pendingTaskForEdit
    val preselectedCourse = wiring.pendingTaskCourse
    // 日视图「作业」胶囊带的来源周（Dart `taskForm(initialWeek: week)`）；
    // 其余入口为 null ⇒ 退回仓储当前周，行为与之前一致。
    val sourceWeek = wiring.pendingTaskWeek ?: taskSnapshot.currentWeek
    val shellContext = LocalContext.current
    var taskForm by remember(editingTask?.id, preselectedCourse?.id, sourceWeek) {
        mutableStateOf(
            if (editingTask != null) {
                // 编辑既有任务：载入原任务的全部字段（对齐 Dart AddTaskScreen(task:)）。
                AddTaskFormReducer.initialFromTask(editingTask, taskSnapshot.courses)
            } else {
                AddTaskFormReducer.initial(
                    preselectedCourse = preselectedCourse,
                    sourceWeek = sourceWeek,
                    courseOccurrenceDate = preselectedCourse?.let {
                        wiring.timetable.dateForCourseOccurrence(it, sourceWeek)
                    },
                )
            },
        )
    }
    AddTaskPage(
        viewState = taskForm,
        // 返回 / 保存都要清一次性意图：否则「从日视图第 5 周记作业」取消后再从
        // 任务清单点新建，来源周还停在第 5 周（2026-10-31 审核 P2-8）。
        onBack = {
            wiring.pendingTaskForEdit = null
            wiring.pendingTaskCourse = null
            wiring.pendingTaskWeek = null
            onBack()
        },
        onTitleChange = { taskForm = AddTaskFormReducer.withTitle(taskForm, it) },
        onNoteChange = { taskForm = AddTaskFormReducer.withNote(taskForm, it) },
        extraFields = {
            QingyuCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    com.mutx163.qingyu.pages.ai.AiTextField(taskForm.dueTimeText,
                        { taskForm = taskForm.copy(dueTimeText = it) }, label = com.mutx163.qingyu.pages.ai.AiStrings.deadlineTime.text, singleLine = true)
                    com.mutx163.qingyu.pages.ai.AiTextField(taskForm.estimatedMinutesText,
                        { taskForm = taskForm.copy(estimatedMinutesText = it) }, label = com.mutx163.qingyu.pages.ai.AiStrings.estimatedMinutes.text, singleLine = true)
                }
            }
        },
        // task-18：两个子弹层的**候选数据 + 处理函数**（弹层由页面自己弹）。
        courseOptions = AddTaskFormReducer.coursePickerOptions(
            wiring.timetable.snapshot.courses,
            taskForm.courseId,
        ),
        onCourseOptionPicked = { id ->
            taskForm = AddTaskFormReducer.applyPickedCourseOption(
                taskForm,
                wiring.timetable.snapshot.courses,
                id,
            )
        },
        onDueDatePicked = { date -> taskForm = AddTaskFormReducer.withDueDate(taskForm, date) },
        onDueDateCleared = { taskForm = AddTaskFormReducer.withHasDueDate(taskForm, false) },
        // 2026-10-29：原先还传过 `onPickCourseClick = {}` / `onPickDueDateClick = {}`。
        // 两个弹层都是页面内部行为（候选与结果走 `courseOptions` / `onDueDatePicked` 等），
        // 那两个参数只剩空实现，已从页面 API 删除，这里不再传。
        onHasDueDateChange = { taskForm = AddTaskFormReducer.withHasDueDate(taskForm, it) },
        onCompletedChange = { taskForm = AddTaskFormReducer.withCompleted(taskForm, it) },
        // 编辑态才显示删除按钮；删除前页面自己弹确认框（对齐 Dart _confirmDelete）。
        onDelete = if (editingTask != null) {
            {
                runCatching {
                    TimetableCourseService.deleteTask(wiring.timetable, editingTask.id)
                }.onSuccess {
                    wiring.pendingTaskForEdit = null
                    onBack()
                }.onFailure {
                    appSnackbar.show(TaskStrings.saveFailed)
                }
            }
        } else {
            null
        },
        onSave = {
            val titleError = AddTaskFormReducer.validate(taskForm)
            if (titleError != null) {
                taskForm = taskForm.copy(titleError = titleError)
            } else {
                runCatching {
                    if (editingTask != null) {
                        TimetableCourseService.updateTask(
                            wiring.timetable,
                            AddTaskFormReducer.buildTask(taskForm, existingTask = editingTask),
                        )
                    } else {
                        TimetableCourseService.addTask(
                            wiring.timetable,
                            AddTaskFormReducer.buildTask(taskForm),
                        )
                    }
                }.onSuccess {
                    wiring.pendingTaskForEdit = null
                    wiring.pendingTaskCourse = null
                    wiring.pendingTaskWeek = null
                    onBack()
                }.onFailure { error ->
                    // 与 Dart 一致：标题必填 / 关联课程不存在 / 落盘失败分三种说法。
                    appSnackbar.show(TaskFilterLogic.mapSaveError(error))
                }
            }
        },
    )
}
