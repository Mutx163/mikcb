package com.mutx163.qingyu.pages.import

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuPageCardMargin
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.pages.course.CourseFollowupStrings
import com.mutx163.qingyu.pages.course.CourseActionSheetStrings
import com.mutx163.qingyu.pages.course.AddCoursePage
import com.mutx163.qingyu.pages.course.AddCourseEntryClock
import com.mutx163.qingyu.pages.course.AddCourseStrings
import com.mutx163.qingyu.pages.export.ExportDatePickerSheet
import com.mutx163.qingyu.pages.import.ImportWeekAlignment.Need
import com.mutx163.qingyu.pages.import.ImportWeekAlignment.SemesterStart
import com.mutx163.qingyu.pages.import.warehouse.WarehouseStrings
import com.mutx163.qingyu.pages.settings.SemesterSettingsLogic
import com.mutx163.qingyu.pages.settings.SettingsStringsExt2
import com.mutx163.qingyu.pages.statistics.StatisticsStrings
import com.mutx163.qingyu.app.CourseTimeSource
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeDraftEditor
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeEditorModel
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeManagementStrings
import com.mutx163.qingyu.app.TimeSchemePreview
import com.mutx163.qingyu.pages.timetable.day.DayViewStrings
import com.mutx163.qingyu.transfer.dedupeImportedCourses
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.ExpandLess
import top.yukonga.miuix.kmp.icon.symbol.ExpandMore
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.LocalDate

@Composable
fun ImportReviewPage(
    draft: ImportReviewDraft,
    onDraftChange: (ImportReviewDraft) -> Unit,
    onBack: () -> Unit,
    onConfirm: (ImportReviewConfirmation) -> Unit,
) {
    val listState = rememberLazyListState()
    var coursesExpanded by rememberSaveable(draft.target.id) { mutableStateOf(false) }
    var editor by remember(draft.target.id) { mutableStateOf<TimeSchemeEditorModel?>(null) }
    var editingCourse by remember(draft.target.id) { mutableStateOf<Course?>(null) }
    editingCourse?.let { original ->
        AddCoursePage(
            initialCourse = original,
            availableWeeks = (1..draft.calendar.semesterWeekCount).toList(),
            globalSectionCount = draft.sections.size,
            timeSchemes = draft.times.snapshot.timeSchemes,
            clockResolver = { entry ->
                val course = original.copy(dayOfWeek = entry.dayOfWeek, startSection = entry.startSection,
                    endSection = entry.endSection, location = entry.location, timeSchemeIdOverride = entry.timeSchemeIdOverride)
                val settings = draft.target.settings.copy(sections = draft.sections,
                    activeTimeSchemeId = draft.target.settings.activeTimeSchemeId.takeIf { draft.editedSections == null })
                val clock = draft.times.resolve(draft.target.copy(settings = settings), course, null).clock
                AddCourseEntryClock(clock?.startTime.orEmpty(), clock?.endTime.orEmpty(), original.hasCustomTime)
            },
            onBack = { editingCourse = null },
            onSave = { payload ->
                onDraftChange(draft.replaceCourse(original.id, payload.courses))
                editingCourse = null
                true
            },
            onDelete = { onDraftChange(draft.replaceCourse(original.id, emptyList())); editingCourse = null },
        )
        return
    }
    editor?.let { model ->
        TimeSchemeDraftEditor(
            model = model,
            requiredMaxSection = draft.requiredMaxSection,
            onDraftChange = { editor = it },
            onBack = { editor = null },
            onConfirm = {
                onDraftChange(draft.copy(editedSections = it))
                editor = null
            },
        )
        return
    }

    val calendar = draft.calendar
    val start = calendar.semesterStart.date?.toLocalDate()
    val needs = draft.alignment.needs
    val event = draft.confirmation()
    val courses = draft.alignment.courses
    val courseCount = DayViewStrings.courseCountSummary(courses.size)
    val days = CourseFollowupStrings.weekdayLabels()
    var pickDate by remember { mutableStateOf(false) }
    BackHandler(enabled = !pickDate, onBack = onBack)
    ImportPageScaffold(
        title = ImportStrings.importReviewTitle.text,
        onBack = onBack,
        bottomBar = {
            val label = when (event?.mode) {
                ImportReviewMode.Manual -> "${WarehouseStrings.saveAction.text} · $courseCount"
                ImportReviewMode.Update -> ImportStrings.courseImportUpdateRecommendedAction.text
                ImportReviewMode.Replace -> {
                    val action = ImportStrings.courseImportOverwriteAction.takeIf { draft.showImportChoice }
                        ?: WarehouseStrings.confirmImportAction
                    val count = remember(courses) { dedupeImportedCourses(courses).size }
                    "${action.text} · ${DayViewStrings.courseCountSummary(count)}"
                }
                null -> CourseFollowupStrings.confirmAction.text
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (draft.showImportChoice) {
                    Text(
                        draft.target.name, modifier = Modifier.padding(bottom = 6.dp),
                        style = MiuixTheme.textStyles.body2, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                ImportActionButton(label, { event?.let(onConfirm) }, enabled = event != null)
            }
        },
    ) { padding, scroll ->
        val card = Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)
        val margin = PaddingValues(16.dp)
        QingyuPageList(
            innerPadding = padding,
            scrollBehavior = scroll,
            state = listState,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item {
                Text(
                    draft.target.name,
                    modifier = Modifier.padding(horizontal = QingyuPageCardMargin + 16.dp, vertical = 8.dp)
                        .semantics { heading() },
                    style = MiuixTheme.textStyles.title4.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                )
                QingyuCard(card, insideMargin = margin) {
                    draft.alignment.firstLesson?.let { lesson ->
                        val course = lesson.course
                        val time = draft.firstTime
                        val secondary = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        Text(
                            course.name,
                            style = MiuixTheme.textStyles.title4.shiftWeight(QingyuWeightDelta.MEDIUM),
                        )
                        if (course.location.isNotBlank()) {
                            Text(
                                course.location,
                                modifier = Modifier.padding(top = 4.dp),
                                style = MiuixTheme.textStyles.body2,
                                color = secondary,
                            )
                        }
                        time?.clock?.let { clock ->
                            Text(
                                "${clock.startTime}–${clock.endTime}",
                                modifier = Modifier.padding(vertical = 6.dp),
                                style = MiuixTheme.textStyles.title1.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                            )
                        }
                        val date = lesson.date?.toString().takeUnless { Need.ConfirmStartDate in needs }
                        val day = days[course.dayOfWeek - 1]
                        val week = CourseFollowupStrings.week(lesson.week)
                        Text(
                            listOfNotNull(ImportStrings.importReviewFirst.text, date, day, week, course.sectionText())
                                .joinToString(" · "),
                            style = MiuixTheme.textStyles.body2, color = secondary,
                        )
                        if (time?.clock == null) {
                            Text(WarehouseStrings.invalidSectionTimeFormat.text, color = MiuixTheme.colorScheme.error)
                        }
                        if (time?.estimated == true) {
                            Text(ImportStrings.importReviewEstimated.text, color = MiuixTheme.colorScheme.error)
                        }
                        if (time?.source == CourseTimeSource.FIXED) Text(ImportStrings.importReviewFixed.text)
                        if (time?.source == CourseTimeSource.BUILT_IN) Text(ImportStrings.importReviewBuiltIn.text)
                        time?.scheme?.let { Text(it.name, style = MiuixTheme.textStyles.footnote1) }
                    }
                    if (Need.ReviewWeeks in needs) Text(ImportStrings.importReviewWeeks.text, color = MiuixTheme.colorScheme.error)
                    if (Need.AddCourses in needs) Text(ImportStrings.importNoCoursesRecognized.text)
                }
            }
            item {
                QingyuCard(card) {
                    val weeks = SettingsStringsExt2.semesterWeekCountAction.filled("count", calendar.semesterWeekCount)
                    if (!draft.showCalendar) {
                        ArrowPreference(
                            title = ImportStrings.importReviewEditCalendar.text,
                            summary = "$start · $weeks",
                            onClick = { onDraftChange(draft.copy(editingCalendar = true)) },
                        )
                        return@QingyuCard
                    }
                    ArrowPreference(
                        title = ImportStrings.importSemesterStartDateTitle.text,
                        summary = start?.toString() ?: ImportStrings.importSemesterStartDateSubtitle.text,
                        onClick = { pickDate = true },
                    )
                    val range = SemesterSettingsLogic.MIN_WEEK_COUNT..SemesterSettingsLogic.MAX_WEEK_COUNT
                    WeekStepper(SettingsStringsExt2.selectSemesterWeekCountTitle.text, calendar.semesterWeekCount, range) {
                        onDraftChange(draft.copy(calendar = calendar.copy(semesterWeekCount = it)))
                    }
                    if (!draft.manual) {
                        WeekStepper(ImportStrings.importFirstCourseWeekMappingLabel.text, calendar.weekOffset + 1, range) {
                            onDraftChange(draft.copy(calendar = calendar.copy(weekOffset = it - 1)))
                        }
                    }
                    if (Need.ConfirmStartDate in needs) {
                        Text(ImportStrings.importReviewPickDate.text, Modifier.padding(16.dp), color = MiuixTheme.colorScheme.error)
                    }
                    if (Need.ConfirmStartDate !in needs) {
                        TextButton(text = CourseFollowupStrings.confirmAction.text, onClick = {
                            onDraftChange(draft.copy(editingCalendar = false))
                        }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            item {
                QingyuCard(card) {
                    ArrowPreference(
                        title = ImportStrings.importReviewEditTime.text,
                        onClick = { editor = TimeSchemeEditorModel.forSections(draft.sections) },
                    )
                    if (draft.firstTime?.estimated != true &&
                        ImportFlowModel.needsSectionExpansion(draft.sections, draft.requiredMaxSection)
                    ) {
                        Text(
                            ImportStrings.courseImportSectionCountInsufficientTitle.text,
                            Modifier.padding(horizontal = 16.dp), color = MiuixTheme.colorScheme.error,
                        )
                    }
                    ReviewExpansionRow(
                        title = when (draft.sectionsExpanded) {
                            true -> TimeSchemeManagementStrings.schemeCollapse.text
                            false -> ImportStrings.importReviewSections.text
                        },
                        expanded = draft.sectionsExpanded,
                        onToggle = { onDraftChange(draft.toggleSections()) },
                    )
                    if (draft.sectionsExpanded) {
                        draft.sections.forEachIndexed { index, section ->
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                                Text(CourseFollowupStrings.section(index + 1), Modifier.weight(1f))
                                Text(section.displayText)
                            }
                        }
                    }
                }
            }
            if (draft.showImportChoice) {
                item {
                    QingyuCard(card) {
                        SwitchPreference(
                            title = ImportStrings.courseImportOverwriteAction.text,
                            checked = draft.replaceExisting,
                            onCheckedChange = { onDraftChange(draft.copy(replaceExisting = it)) },
                        )
                        val guidance = when (draft.replaceExisting) {
                            true -> ImportStrings.importReplaceExistingMessage.filled("name", draft.target.name)
                            false -> ImportStrings.importReplaceExistingGuidance.text
                        }
                        Text(
                            guidance, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                            style = MiuixTheme.textStyles.body2,
                            color = when (draft.replaceExisting) {
                                true -> MiuixTheme.colorScheme.error
                                false -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                            },
                        )
                    }
                }
            }
            if (courses.isEmpty()) return@QingyuPageList
            item {
                QingyuCard(card) {
                    ReviewExpansionRow(
                        title = StatisticsStrings.statisticsCourseList.text,
                        summary = courseCount,
                        expandLabel = WarehouseStrings.viewDetailsAction.text,
                        expanded = coursesExpanded,
                        onToggle = { coursesExpanded = !coursesExpanded },
                    )
                }
            }
            if (!coursesExpanded) return@QingyuPageList
            items(courses) { course ->
                QingyuCard(
                    modifier = card,
                    insideMargin = margin,
                    onClick = {
                        editingCourse = draft.calendar.originalCourses.single { it.id == course.id }
                    },
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            course.name,
                            modifier = Modifier.weight(1f),
                            style = MiuixTheme.textStyles.title4.shiftWeight(QingyuWeightDelta.MEDIUM),
                        )
                        Icon(
                            imageVector = MiuixIcons.Symbol.Edit.toImageVector(),
                            contentDescription = AddCourseStrings.editCourseTitle.text,
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    val weeks = WarehouseStrings.schoolCheckWeeks.filled("weeks",
                        CourseActionSheetStrings.formatWeekList(course.activeWeeks))
                    Text(
                        listOf(days[course.dayOfWeek - 1], course.sectionText(), weeks).joinToString(" · "),
                        modifier = Modifier.padding(top = 6.dp),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    if (course.location.isNotBlank()) {
                        Text(course.location, style = MiuixTheme.textStyles.body2)
                    }
                    if (course.teacher.isNotBlank()) {
                        Text(course.teacher, style = MiuixTheme.textStyles.body2)
                    }
                }
            }
        }
    }
    ExportDatePickerSheet(
        show = pickDate,
        title = ImportStrings.importSemesterStartDateTitle.text,
        initial = SemesterSettingsLogic.pickerInitialDate(start, LocalDate.now()),
        onConfirm = {
            onDraftChange(draft.withStartDate(it))
            pickDate = false
        },
        onDismiss = { pickDate = false },
    )
}

@Composable
private fun ReviewExpansionRow(
    title: String,
    expanded: Boolean,
    summary: String? = null,
    expandLabel: String = title,
    onToggle: () -> Unit,
) {
    val actionLabel = when (expanded) {
        true -> TimeSchemeManagementStrings.schemeCollapse.text
        false -> expandLabel
    }
    BasicComponent(
        modifier = Modifier.semantics {
            val toggle = {
                onToggle()
                true
            }
            when (expanded) {
                true -> collapse(actionLabel, toggle)
                false -> expand(actionLabel, toggle)
            }
        },
        title = title,
        summary = summary,
        role = Role.Button,
        onClick = onToggle,
        onClickLabel = actionLabel,
        endActions = {
            val arrow = when (expanded) {
                true -> MiuixIcons.Symbol.ExpandLess
                false -> MiuixIcons.Symbol.ExpandMore
            }
            Icon(
                imageVector = arrow.toImageVector(),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(20.dp),
            )
        },
    )
}

private fun Course.sectionText(): String {
    if (startSection == endSection) return CourseFollowupStrings.section(startSection)
    return WarehouseStrings.schoolCheckSections.filled("start" to startSection.toString(), "end" to endSection.toString())
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeekStepper(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, Modifier.align(Alignment.CenterVertically))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(text = "−", enabled = value > range.first, onClick = { onChange(value - 1) })
            Text(value.toString())
            TextButton(text = "+", enabled = value < range.last, onClick = { onChange(value + 1) })
        }
    }
}

private val previewStart get() = LocalDate.of(2026, 9, 7).atStartOfDay()

@Composable
private fun PreviewReview(start: SemesterStart, name: String, dark: Boolean = false, scale: Float = 1f) {
    val file = start is SemesterStart.FileProvided
    val course = Course(
        id = "math", name = "Calculus", teacher = "", location = "A302", dayOfWeek = 1,
        startSection = 1, endSection = 2, startTime = "08:30", endTime = "10:10", startWeek = 2,
        hasCustomTime = file,
    )
    val draft = ImportReviewDraft(
        TimetableProfile("preview", name, currentWeek = 1, createdAt = previewStart, lastUsedAt = previewStart),
        ImportWeekAlignment.Draft(listOf(course), start, 20),
        TimeSchemePreview(TimetableSnapshot()),
        manual = start == SemesterStart.Missing,
        editedSections = listOf(SectionTime("08:30", "09:15"), SectionTime("09:25", "10:10"))
            .takeIf { start is SemesterStart.UserConfirmed },
    )
    QingyuPageTheme(isDark = dark, textScale = scale) {
        ImportReviewPage(draft, onDraftChange = {}, onBack = {}, onConfirm = {})
    }
}

@Preview(name = "1 网页已选日期", widthDp = 400, heightDp = 900)
@Composable
private fun PreviewWebReview() {
    PreviewReview(SemesterStart.WebConfirmed(previewStart), "秋季学期")
}

@Preview(name = "2 冲突后保留文件时间·暗色", widthDp = 400, heightDp = 900)
@Composable
private fun PreviewFileReview() {
    PreviewReview(SemesterStart.FileProvided(previewStart), "秋季学期", dark = true)
}

@Preview(name = "3 手填首课·窄屏大字", widthDp = 320, heightDp = 900)
@Composable
private fun PreviewManualReview() {
    PreviewReview(SemesterStart.Missing, "秋季学期", scale = 1.3f)
}

@Preview(name = "4 第二套课表·修改作息", widthDp = 320, heightDp = 900)
@Composable
private fun PreviewSecondReview() {
    PreviewReview(SemesterStart.UserConfirmed(previewStart), "春季学期 · 新校区专业选修课程", dark = true, scale = 1.3f)
}
