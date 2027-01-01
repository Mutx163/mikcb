package com.mutx163.qingyu.pages.task

import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.input.TextFieldLineLimits

import androidx.compose.foundation.isSystemInDarkTheme
import top.yukonga.miuix.kmp.glass.GlassDialog
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuGlassIconButton
import com.mutx163.qingyu.components.QingyuPageCardMargin
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageScaffold
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.theme.QingyuTheme
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 添加 / 编辑任务表单页 · Compose 渲染层（Phase 3）。
 *
 * 逐元素对照 Flutter `lib/screens/add_task_screen.dart`（行号均指该文件）：
 * - 顶栏：返回 + 标题（添加任务 / 编辑任务）+ 删除（仅编辑态，线框图标）+ 保存（对勾）
 * - 卡片 1 `HyperosControlCard(title: 任务清单)`（`:186-228`）：卡头 + 标题框 + 备注框
 * - 卡片 2 `HyperosListGroup`（`:230-270`）：来源课程 → 截止日期开关 → 截止日期取值（仅开启时）
 *   → 已完成开关
 * - 页内留白 12、卡间 10（`:184`、`:229`）
 *
 * **对齐口径（2026-10-29 W2 收口，缺口矩阵 B1–B12/B15）**
 * - 行控件一律用官方 `ArrowPreference` / `SwitchPreference`（MIUIX-FIRST），不再手搓 `Row` + `Switch`；
 * - 文案一律走 `TaskStrings`（渲染层不许新增中文字面量，`CjkLiteralGateTest` 棘轮）；
 * - Dart 侧 `HyperosTextField` 的 `hint` 在渲染时被丢弃（`hyperos_text_field.dart:55-56` 的
 *   `label ?? hint` + `label == null && hint != null` 才用占位，且 flutter_miuix 的
 *   `MiuixTextField` 根本没有 hint 形参，见 `miuix_textfield.dart:66-124`），
 *   所以这里与 Dart **实际渲染**一致：只用 `label` 走 Miuix 的浮动标签，不额外造占位文字。
 */
@Composable
fun AddTaskPage(
    viewState: AddTaskViewState,
    onBack: () -> Unit,
    onTitleChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    extraFields: @Composable () -> Unit = {},
    onHasDueDateChange: (Boolean) -> Unit,
    onCompletedChange: (Boolean) -> Unit,
    onSave: () -> Unit,
    onDelete: (() -> Unit)? = null,
    // ---- task-18 追加：两个子弹层的入参 ----
    // ⚠️ 回调故意用**可空**默认值：宿主没接之前，这两行保持「点了不动」的旧行为，
    // 而不是弹出一个空弹层（那等于把「死入口」伪装成「活入口」，比不弹更糟）。
    // 宿主接上 `onCourseOptionPicked` / `onDueDatePicked` 之后才会弹。
    //
    // 2026-10-29（B15）：原先还有 `onPickCourseClick` / `onPickDueDateClick` 两个参数，
    // 它们只做「通知宿主我点了」，而两个弹层本来就在本页内部（Dart 同款行为），
    // 壳里永远是空实现 ⇒ 已删除，弹层开关只看下面的候选/回调是否就绪。
    /** 选课程弹层的候选项（`AddTaskFormReducer.coursePickerOptions` 生成）。 */
    courseOptions: List<TaskCourseOption> = emptyList(),
    /** 选中项 id（`AddTaskFormReducer.NO_COURSE_OPTION_ID` 或某条课程 id）；`null` = 取消。 */
    onCourseOptionPicked: ((String?) -> Unit)? = null,
    /** 选日期弹层确认。 */
    onDueDatePicked: ((java.time.LocalDateTime) -> Unit)? = null,
    /** 选日期弹层「无到期日」。 */
    onDueDateCleared: (() -> Unit)? = null,
) {
    val dark = isSystemInDarkTheme()
    val colors = MiuixTheme.colorScheme

    val pageTitle = if (viewState.isEditing) TaskStrings.editTask else TaskStrings.addTask

    // task-18：两个子弹层由页面自己持有开关（判据仍在宿主的 reducer 里）。
    var showCoursePicker by remember { mutableStateOf(false) }
    var showDueDatePicker by remember { mutableStateOf(false) }
    // 删除确认（仅编辑态）：对齐 Dart `_confirmDelete` 的 showHyperosConfirmDialog。
    var showDeleteConfirm by remember { mutableStateOf(false) }

    // 两行的「可点性」先算好：宿主没接选中回调（或课程候选还没来）时不假装可点
    // ——弹一个空列表等于把死入口伪装成活入口，让行看起来可点更糟。
    val courseRowClick: (() -> Unit)? =
        if (onCourseOptionPicked != null && courseOptions.isNotEmpty()) {
            { showCoursePicker = true }
        } else {
            null
        }
    val dueDateRowClick: (() -> Unit)? =
        if (onDueDatePicked != null) {
            { showDueDatePicker = true }
        } else {
            null
        }

    // ── B4：纯新建时把光标放进标题框（Dart `autofocus: _shouldAutofocusTitle`，`:201`）──
    // 判据在模型层（`TaskModel.kt:99-103` `TaskFormDefaults.shouldAutofocusTitle`）：
    // 只有「纯新建」为 true；从课程进入或编辑态为 false，弹键盘会挡住下面三行。
    val titleFocus = remember { FocusRequester() }
    val noteFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (viewState.shouldAutofocusTitle) {
            // 焦点请求要等首帧布局完成：节点还没挂上树时 requestFocus 会抛
            // IllegalStateException（Modifier 尚未附着）。只请求一次，之后不再抢。
            withFrameNanos { }
            runCatching { titleFocus.requestFocus() }
        }
    }

    TaskCoursePickerSheet(
        show = showCoursePicker,
        options = courseOptions,
        onPick = { optionId ->
            showCoursePicker = false
            onCourseOptionPicked?.invoke(optionId)
        },
    )
    TaskDueDatePickerSheet(
        show = showDueDatePicker,
        initial = viewState.dueDate,
        onPick = { date ->
            showDueDatePicker = false
            onDueDatePicked?.invoke(date)
        },
        onClear = {
            showDueDatePicker = false
            onDueDateCleared?.invoke()
        },
        onDismiss = { showDueDatePicker = false },
    )

    // 共享骨架（2026-11-05 B 组迁移）：官方顶栏 + 标准返回键 + 顶栏毛玻璃 + actions 槽。
    // 返回键的显隐（根页不画）与玻璃圆底的出没门控都由骨架注入，页面不再自己读根页判据、
    // 也不再手拼 `TopAppBar` + 裸 `IconButton`。大标题仍可折叠（Dart `HyperosSubpage` 默认参数）。
    QingyuPageScaffold(
        title = pageTitle,
        onBack = onBack,
        // 右上动作键与左上返回键同一套外观：共享玻璃圆底 + 细边 + 小外浮影。
        actions = {
            if (viewState.isEditing && onDelete != null) {
                // B11：Dart 是线框 `Icons.delete_outline_rounded`（`:171`）。
                // 解包核对：0.9.4 的 `MiuixIcons.Symbol.Delete.toImageVector()` 本身就是线框——
                // 路径是 5 条闭合轮廓（.kt 里 5×MoveTo/Close）+ EvenOdd 填充，
                // 不是什么实心色块；没有比它更接近的线框变体，故保留。
                QingyuGlassIconButton(
                    onClick = { showDeleteConfirm = true },
                    contentDescription = TaskStrings.taskDelete,
                    icon = MiuixIcons.Symbol.Delete.toImageVector(),
                    tint = Color(QingyuTheme.actionIcon(dark)),
                )
            }
            // 2026-10-29 复核更正（V1）：这里原先 `enabled = viewState.canSave`，
            // 把 Dart 的**报错路径整条封死**了。Dart `add_task_screen.dart:175-179`
            // 的保存键**没有禁用态**：标题空着点下去，`_save()` 走
            // `_formKey.currentState!.validate()` → 标题框下出现
            // `helper: field.errorText`＝「请输入任务标题」（`:195-206`）。
            // 禁用键只能让用户看到「点不动」，永远等不到那句话，也看不出缺了什么。
            // 现在恒可点：空标题点它 ⇒ 壳里的 `AddTaskFormReducer.validate` 落
            // `titleError`，框下红字出现。
            // B10：Dart 是 `Icons.check_rounded`（`:176`）。
            // `MiuixIcons.SelectAll`（勾 + 两条横线）语义是「全选」，不对。
            // 改 `MiuixIcons.Symbol.Ok.toImageVector()`（`icon/extended/Ok.kt:15`，= Regular 权重）：
            // 与课程表单保存键 `AddCoursePage.kt:233` 同形，同族「保存」只有一种长相。
            // 附：`miuix-icons` 里对勾类确实只有 `Ok`；更粗的圆头勾在 `miuix-ui` 的
            // `icon/basic/Check.kt`（仓库先例 `SettingsPageRenderers.kt:531` 用过
            // `MiuixIcons.Basic.*`），形状更贴 check_rounded，但为了族内一致不采用。
            QingyuGlassIconButton(
                onClick = onSave,
                contentDescription = TaskStrings.saveTask,
                icon = MiuixIcons.Symbol.Ok.toImageVector(),
                tint = Color(QingyuTheme.actionIcon(dark)),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // 表单页必须避让键盘：底部输入框被 IME 盖住的话没法填。
                // Dart 侧靠 resizeToAvoidBottomInset: true 达到同一效果。
                .imePadding(),
        ) {
            QingyuPageList(
                innerPadding = innerPadding,
                scrollBehavior = scrollBehavior,
                // 官方配方：横向留白由卡片自己带（12dp），滚动条才贴得到屏幕边缘。
                horizontalPadding = QingyuPageCardMargin,
                // 顶部/底部 12：Dart `HyperosListView(padding: EdgeInsets.all(12))`
                // （`add_task_screen.dart:184`）。底部手势条那段由 QingyuPageList
                // 内部按 innerPadding 算（等价于原先手写的
                // innerPadding.calculateBottomPadding()），不要重复相加。
                contentPadding = PaddingValues(top = 12.dp, bottom = 12.dp),
                // 卡间 10：Dart 两卡之间 `SizedBox(height: 10)`（`:229`）。
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // ── 1. 标题与备注卡片（Dart `HyperosControlCard(title: 任务清单)` :186-228）──
                item {
                    QingyuCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            // B1：卡头标题。Dart 卡头 = 内边距 LTRB(16,16,16,0)
                            // （`hyperos_controls.dart:122-124`）+ 字号 **17 / w400** / primaryText
                            // （`hyperos_theme.dart:512-520` 的 `HyperosTypography.title`
                            //   → `HyperosTokens.titleSize` → `HyperosMiuixSpec.preferenceTitleSize`
                            //   = 17.0，`hyperos_miuix_spec.dart:80`）。miuix 的 `main` 就是 17sp 常规档。
                            //
                            // 2026-10-29 复核更正（V2）：这里原先写 `title3`（20sp）并声称 Dart 卡头
                            // 是 20sp —— 那是把 `HyperosMiuixNestedHeader.titleSize`（毛玻璃子页的
                            // 居中大标题）当成了 `HyperosTokens.titleSize`。差 3sp，偏大一眼可见。
                            Text(
                                text = TaskStrings.taskListTitle,
                                style = MiuixTheme.textStyles.main,
                                color = Color(QingyuTheme.primaryText(dark)),
                                modifier = Modifier.padding(
                                    start = 16.dp,
                                    top = 16.dp,
                                    end = 16.dp,
                                ),
                            )
                            // 卡头 → 正文间距 12（`hyperos_controls.dart:149`），正文横向 16、
                            // 底部 12（`HyperosControlCardInset`：16/0/16/12，
                            // 见 `hyperos_controls.dart:34-43` + `layout.dart:60-65`）。
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = 16.dp,
                                        top = 12.dp,
                                        end = 16.dp,
                                        bottom = 12.dp,
                                    ),
                                // 两框之间 8：Dart `SizedBox(height: 8)`（`:210`）。
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    val titleInputState = rememberTextFieldState(viewState.title)
                                    val titleInputStateValue by rememberUpdatedState(viewState.title)
                                    val titleInputStateChange by rememberUpdatedState<(String) -> Unit>(onTitleChange)
                                    LaunchedEffect(viewState.title) {
                                        if (viewState.title != titleInputState.text.toString()) titleInputState.setTextAndPlaceCursorAtEnd(viewState.title)
                                    }
                                    LaunchedEffect(titleInputState) {
                                        snapshotFlow { titleInputState.text.toString() }.collect {
                                            if (it != titleInputStateValue) titleInputStateChange(it)
                                        }
                                    }
                                    TextField(
                                        lineLimits = TextFieldLineLimits.SingleLine,
                                        state = titleInputState,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(titleFocus),
                                        label = TaskStrings.taskTitleLabel,
                                        // B5：Dart `textInputAction: next`，提交后把焦点
                                        // 交给备注框（`:205-206`）。
                                        keyboardOptions = KeyboardOptions(
                                            imeAction = ImeAction.Next,
                                        ),
                                        onKeyboardAction = { noteFocus.requestFocus() },
                                    )
                                    if (!viewState.titleError.isNullOrBlank()) {
                                        // Dart `helper: field.errorText` 排在框下
                                        // `SizedBox(height: 6)` 处、与框左缘对齐
                                        // （`hyperos_text_field.dart:107-116`）。
                                        Text(
                                            text = viewState.titleError,
                                            style = MiuixTheme.textStyles.footnote1,
                                            color = colors.error,
                                            modifier = Modifier.padding(top = 6.dp),
                                        )
                                    }
                                }

                                val noteInputState = rememberTextFieldState(viewState.note)
                                val noteInputStateValue by rememberUpdatedState(viewState.note)
                                val noteInputStateChange by rememberUpdatedState<(String) -> Unit>(onNoteChange)
                                LaunchedEffect(viewState.note) {
                                    if (viewState.note != noteInputState.text.toString()) noteInputState.setTextAndPlaceCursorAtEnd(viewState.note)
                                }
                                LaunchedEffect(noteInputState) {
                                    snapshotFlow { noteInputState.text.toString() }.collect {
                                        if (it != noteInputStateValue) noteInputStateChange(it)
                                    }
                                }
                                TextField(
                                    lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 4),
                                    state = noteInputState,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(noteFocus),
                                    label = TaskStrings.taskNoteLabel,
                                    // B5：备注是表单里最后一个输入框，Dart 用 `done` +
                                    // `onSubmitted: (_) => _save()` 直接保存（`:222-223`），
                                    // 不再把焦点推到开关上（开关不可输入，停在那里什么也不会发生）。
                                    keyboardOptions = KeyboardOptions(
                                        imeAction = ImeAction.Done,
                                    ),
                                    onKeyboardAction = { onSave() },
                                )
                            }
                        }
                    }
                }

                item { extraFields() }
                // ── 2. 来源课程 / 截止日期 / 已完成（Dart `HyperosListGroup` :230-270）──
                item {
                    QingyuCard(modifier = Modifier.fillMaxWidth()) {
                        // 官方配方（`QingyuCard.kt:48-58`）：包 Preference 行时**不传**
                        // `insideMargin`——行组件自带 16dp，再给会变成 32dp。
                        // Dart 这三行的横向内边距同样是 16（`hyperos_miuix_spec.dart:81`）。
                        //
                        // 行间不画分隔线：Dart 的 `HyperosListGroup` 只做首/末行标记、
                        // 不插分隔线（`layout.dart:191-216`），`HyperosChoiceTile.showDivider`
                        // 默认 false，`add_task_screen.dart:230-269` 一处都没传。
                        // B6：来源课程行（`:232-237`）→ title=课程名/无关联课程，
                        // summary=来源课程，chevron 由 ArrowPreference 自带。
                        ArrowPreference(
                            title = viewState.selectedCourseName,
                            summary = TaskStrings.taskCourseLabel,
                            onClick = courseRowClick,
                        )
                        // B7：截止日期开关（`:238-255`）。subtitle 只在关闭时显示
                        // ——不设日期的作业不会出现在日视图待办带、也不进「今日」档，
                        // 而新建时这个开关默认是关的，用户很容易存完就再也找不到。
                        SwitchPreference(
                            checked = viewState.hasDueDate,
                            onCheckedChange = onHasDueDateChange,
                            title = TaskStrings.taskDueDateLabel,
                            summary = if (viewState.hasDueDate) {
                                null
                            } else {
                                TaskStrings.taskDueDateHint
                            },
                        )
                        // B8：截止日期取值行（Dart `if (_hasDueDate)`，`:256-261`）。
                        // Dart 这行只有标题（日期文本）+ chevron，没有 subtitle。
                        if (viewState.hasDueDate) {
                            ArrowPreference(
                                title = viewState.dueDateFormatted.ifEmpty {
                                    TaskStrings.taskDueDateLabel
                                },
                                onClick = dueDateRowClick,
                            )
                        }
                        // B9：已完成开关（`:262-268`）。
                        SwitchPreference(
                            checked = viewState.isCompleted,
                            onCheckedChange = onCompletedChange,
                            title = TaskStrings.taskCompletedSection,
                        )
                    }
                }
            }
        }
    }

    // 删除确认弹层常驻组合（2026-11-02 弹层债）：关闭只翻 showDeleteConfirm，`show`
    // 驱动官方 260ms 退场动画。原先「if (show) { 弹层(show = true) }」的条件挂载会在
    // 置 false 的一瞬把整棵 OverlayDialog 摘出组合，退场动画一次都播不出去
    // （修法先例：pages/settings 2026-11-02 弹窗审核 P2，SettingsHost.SettingsConfirmResetDialog）。
    // 标题/正文均为常量字符串，退场期间不存在会被清空的状态，无需 remember 保底。
    // 正文走官方 summary 槽：该槽自带居中渲染（miuix DialogContentLayout 里
    // `textAlign = Center`），对齐 Dart `HyperosDialog` 的 message（同居中、同次级墨）。
    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        insideMargin = DpSize(16.dp, 16.dp),
        show = showDeleteConfirm && onDelete != null,
        title = TaskStrings.taskDelete,
        summary = TaskStrings.taskDeleteConfirm,
        onDismissRequest = { showDeleteConfirm = false },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            // 按钮间距 12：Dart `_HyperosDialogActions` 两按钮 `SizedBox(width: 12)`
            // （`hyperos_dialog.dart:162`）。
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 取消键：官方 secondary 实心按钮——发布版对话框两个动作都是 `HyperosButton`
            // （`_HyperosDialogActions`），不是文字钮。
            Button(
                modifier = Modifier.weight(1f),
                onClick = { showDeleteConfirm = false },
                colors = ButtonDefaults.buttonColors(),
            ) {
                Text(text = TaskStrings.cancelAction)
            }
            // 删除是危险动作：**对话框**里发布版 `destructive: true`
            // （`add_task_screen.dart:341-349`）映射成 `HyperosButtonVariant.destructive`
            // ⇒ **实心 error 底 + onError 字**（`hyperos_controls.dart:724-729`）。
            // 淡红「水洗底」只属磨砂 sheet 按钮（同文件 `:817-846`），对话框别套那套。
            Button(
                modifier = Modifier.weight(1f),
                onClick = {
                    showDeleteConfirm = false
                    onDelete?.invoke()
                },
                colors = ButtonDefaults.buttonColors(
                    color = MiuixTheme.colorScheme.error,
                    contentColor = MiuixTheme.colorScheme.onError,
                ),
            ) {
                Text(text = TaskStrings.deleteAction)
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// IDE 预览（2026-11-08，照抄 about/ContributorsPage.kt 的样板）
//
// 只给实现阶段看效果，不进业务路径。表单页的数据形态由宿主 reducer 决定，这里铺三档：
// 纯新建（空表 + 光标在标题）/ 编辑已有任务（带课程与截止日期）/ 标题校验失败；
// 再叠亮色 / 暗色 / 大字号 1.3 三档外观。
//
// 固定写法（与样板一致，别自己改）：
//   • 主题一律包 QingyuPageTheme(isDark = …)，不要直接 MiuixTheme { }：页面取色走
//     isSystemInDarkTheme()，只有它会改写 LocalConfiguration 的 uiMode，预览才和真机同口径；
//   • 字号用 QingyuPageTheme(textScale = …)，不要用 @Preview(fontScale = …)；
//   • 宽度按 400dp（本仓折行实测口径），高度给一屏多。
//
// 注意：`shouldAutofocusTitle` 一律 false —— 预览不需要抢焦点弹键盘，
// 那是给真机的行为，与画面对不对无关。
// ─────────────────────────────────────────────────────────────────────────────

/** 纯新建：空标题、无课程、无截止日期，与「点加号新建」进入时的形态一致。 */
private fun previewAddTaskNewState(): AddTaskViewState = AddTaskViewState(
    isEditing = false,
    title = "",
    note = "",
    selectedCourseName = TaskStrings.taskNoCourse,
    shouldAutofocusTitle = false,
)

/** 编辑态：有标题、备注、来源课程、截止日期，顶栏多一个删除按钮。 */
private fun previewAddTaskEditState(): AddTaskViewState = AddTaskViewState(
    isEditing = true,
    title = "完成高数第三章习题",
    note = "第 3 章 3.4 节后面的偶数题，周三上课前交",
    courseId = "course-gaoshu",
    selectedCourseName = "高等数学",
    hasDueDate = true,
    dueDate = java.time.LocalDateTime.of(2026, 11, 10, 21, 0),
    dueDateFormatted = "11月10日 21:00",
    isCompleted = false,
)

/** 校验失败：标题为空且带错误提示，保存按钮此刻不可用。 */
private fun previewAddTaskErrorState(): AddTaskViewState = AddTaskViewState(
    isEditing = false,
    title = "",
    titleError = "请先填写任务标题",
    note = "",
    selectedCourseName = TaskStrings.taskNoCourse,
)

/** 一档预览的公共身体：数据形态 + 外观档位。 */
@Composable
private fun PreviewAddTaskPage(
    viewState: AddTaskViewState,
    dark: Boolean = false,
    textScale: Float = 1f,
) {
    QingyuPageTheme(isDark = dark, textScale = textScale) {
        AddTaskPage(
            viewState = viewState,
            onBack = {},
            onTitleChange = {},
            onNoteChange = {},
            onHasDueDateChange = {},
            onCompletedChange = {},
            onSave = {},
            onDelete = {},
        )
    }
}

@Suppress("unused")
@Preview(name = "1 新建空表", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewAddTaskNew() {
    PreviewAddTaskPage(previewAddTaskNewState())
}

@Suppress("unused")
@Preview(name = "2 编辑已有任务", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewAddTaskEditing() {
    PreviewAddTaskPage(previewAddTaskEditState())
}

@Suppress("unused")
@Preview(name = "3 标题校验失败", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewAddTaskTitleError() {
    PreviewAddTaskPage(previewAddTaskErrorState())
}

@Suppress("unused")
@Preview(name = "4 暗色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewAddTaskDark() {
    PreviewAddTaskPage(previewAddTaskEditState(), dark = true)
}

@Suppress("unused")
@Preview(name = "5 大字号 1.3", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewAddTaskLargeText() {
    PreviewAddTaskPage(previewAddTaskEditState(), textScale = 1.3f)
}
