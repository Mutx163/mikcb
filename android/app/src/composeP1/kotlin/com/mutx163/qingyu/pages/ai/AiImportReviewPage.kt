package com.mutx163.qingyu.pages.ai

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.components.*
import com.mutx163.qingyu.core.WeekCalculator
import com.mutx163.qingyu.pages.course.*
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private fun AiCommand.reviewEntry(snapshot: TimetableSnapshot, group: AiCommand?): AddCourseScheduleEntryData? {
    if (action != "add_course" && action != "update_course") return null
    val original = snapshot.courses.firstOrNull { it.id == id }
    val occurrence = sourceDate?.let { date ->
        snapshot.settings.semesterStartDate?.let { WeekCalculator.getWeekIndex(date.atStartOfDay(), it)?.toInt() }
    }
    val selected = occurrence?.let(::listOf) ?: weeks ?: group?.weeks ?: original?.activeWeeks.orEmpty()
    val start = startSection ?: original?.startSection ?: return null
    return AddCourseScheduleEntryData(
        originalCourse = original,
        dayOfWeek = dayOfWeek ?: original?.dayOfWeek ?: return null,
        startSection = start,
        endSection = endSection ?: original?.endSection ?: start,
        teacher = teacher ?: group?.teacher ?: original?.teacher.orEmpty(),
        location = location ?: group?.location ?: original?.location.orEmpty(),
        timeSchemeIdOverride = (schemeId ?: group?.schemeId ?: original?.timeSchemeIdOverride).takeUnless {
            "schemeId" in clearFields || "schemeId" in group?.clearFields.orEmpty()
        },
        startWeek = selected.firstOrNull() ?: 1,
        endWeek = selected.lastOrNull() ?: snapshot.settings.semesterWeekCount,
        weekSelectionMode = AddCourseWeekSelectionMode.CUSTOM,
        selectedCustomWeeks = selected.toSet(),
    )
}

private class ReviewRow(val key: Int, val command: AiCommand, snapshot: TimetableSnapshot, group: AiCommand?) {
    private val initial = command.reviewEntry(snapshot, group)
    private val initialName = command.name ?: initial?.originalCourse?.name.orEmpty()
    var expanded by mutableStateOf(key == 0)
    var name by mutableStateOf(initialName)
    var entry by mutableStateOf(initial)

    fun merge(original: Map<*, *>): Map<*, *> {
        val edited = entry ?: return original
        val previous = initial ?: return original
        val result = original.entries.associateTo(linkedMapOf()) { it.key as String to it.value }
        if (name != initialName) result["name"] = name
        if (edited.dayOfWeek != previous.dayOfWeek) result["dayOfWeek"] = edited.dayOfWeek
        if (edited.startSection != previous.startSection || edited.endSection != previous.endSection) {
            result["startSection"] = edited.startSection
            result["endSection"] = edited.endSection
        }
        val weeks = AddCourseFormLogic.selectedWeeksFor(edited)
        if (weeks != AddCourseFormLogic.selectedWeeksFor(previous)) {
            result.remove("weekExpression")
            result["weeks"] = weeks
        }
        if (edited.teacher != previous.teacher) result["teacher"] = edited.teacher
        if (edited.location != previous.location) {
            result["location"] = edited.location
            if ("location" in command.clearFields) result["clearFields"] = (command.clearFields - "location").toList()
        }
        return result
    }
}

private class ReviewDraft(private val original: Map<*, *>, snapshot: TimetableSnapshot) {
    private val command = AiProtocol.command(original)
    private val group = command.takeIf { it.action == "add_course_group" || it.action == "update_course_group" }
    private val changes = command.changes.takeIf { group != null || command.action == "propose_changes" }
    private val initialGroupName = group?.let { parent ->
        parent.name ?: snapshot.courses.firstOrNull { it.id == parent.id }?.name ?: parent.changes.first().name
    }
    var groupName by mutableStateOf(initialGroupName)
    val rows = (changes ?: listOf(command)).mapIndexed { index, change ->
        ReviewRow(index, change, snapshot, group)
    }.toMutableStateList()

    fun merge(): Map<*, *> {
        if (changes == null) return rows.single().merge(original)
        val source = original["changes"] as List<*>
        val edited = original + ("changes" to rows.map { it.merge(source[it.key] as Map<*, *>) })
        if (groupName != initialGroupName) return edited + ("name" to groupName)
        return edited
    }
}

@Composable
fun AiImportReviewPage(
    command: Map<*, *>,
    snapshot: TimetableSnapshot,
    onBack: () -> Unit,
    onConfirm: (Map<*, *>) -> Unit,
) {
    val snackbar = LocalAppSnackbar.current
    val draft = remember(command) { ReviewDraft(command, snapshot) }
    val rows = draft.rows
    QingyuPageScaffold(title = AiStrings.reviewCourses.text, onBack = onBack,
        bottomBar = {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Button(onClick = {
                    try { onConfirm(draft.merge()) }
                    catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) }
                }, enabled = rows.isNotEmpty(), colors = ButtonDefaults.buttonColorsPrimary(), modifier = Modifier.fillMaxWidth()) {
                    Text(AiStrings.confirm.text)
                }
            }
        }) {
        QingyuPageList(innerPadding = innerPadding, scrollBehavior = scrollBehavior, verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Text(AiStrings.reviewNotice.text, Modifier.padding(horizontal = 28.dp),
                    style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
            items(rows, key = { it.key }) { row ->
                val entry = row.entry
                val change = row.command
                val name = draft.groupName ?: row.name
                val weekLabel = entry?.let {
                    val weeks = AddCourseFormLogic.selectedWeeksFor(it)
                    AddCourseStrings.weekLabel.filled("week", CourseActionSheetStrings.formatWeekList(weeks))
                }.orEmpty()
                val summary = entry?.let {
                    listOf(
                        AddCourseStrings.weekdayName(it.dayOfWeek),
                        AddCourseStrings.sectionRangeText(it.startSection, it.endSection),
                        weekLabel,
                    ).joinToString(" · ")
                } ?: listOfNotNull(change.date?.toString(), change.startTime, change.endTime, change.location).joinToString(" · ")
                QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                    BasicComponent(
                        title = name.ifBlank { entry?.let { AddCourseStrings.courseNameLabel.text } ?: AiStrings.changesTitle.text },
                        summary = summary,
                        endActions = { CourseFormExpandIcon(row.expanded) },
                        role = Role.Button,
                        onClick = { row.expanded = !row.expanded },
                    )
                    if (row.expanded) Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                        if (entry != null) {
                            val input = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                            AiTextField(name, {
                                if (draft.groupName != null) {
                                    draft.groupName = it
                                    return@AiTextField
                                }
                                row.name = it
                            },
                                label = AddCourseStrings.courseNameLabel.text, singleLine = true, modifier = input)
                            ReviewScheduleFields(entry, snapshot, weekLabel, change.sourceDate == null) { row.entry = it }
                            AiTextField(entry.teacher, { row.entry = entry.copy(teacher = it) },
                                label = AddCourseStrings.teacherLabel.text, singleLine = true, modifier = input)
                            Spacer(Modifier.height(12.dp))
                            AiTextField(entry.location, { row.entry = entry.copy(location = it) },
                                label = AddCourseStrings.locationLabel.text, singleLine = true, modifier = input)
                        }
                        Button(
                            onClick = { rows.remove(row) },
                            modifier = Modifier.align(Alignment.End).padding(end = 8.dp),
                            colors = ButtonDefaults.buttonColors(color = Color.Transparent),
                        ) {
                            val tint = MiuixTheme.colorScheme.onSurfaceVariantActions
                            Icon(MiuixIcons.Symbol.Delete.toImageVector(), contentDescription = null,
                                modifier = Modifier.size(18.dp), tint = tint)
                            Spacer(Modifier.width(4.dp))
                            Text(AiStrings.delete.text, style = MiuixTheme.textStyles.body2, color = tint)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewScheduleFields(
    entry: AddCourseScheduleEntryData,
    snapshot: TimetableSnapshot,
    weekLabel: String,
    editableWeeks: Boolean,
    onChange: (AddCourseScheduleEntryData) -> Unit,
) {
    fun schemeFor(draft: AddCourseScheduleEntryData) = AddCourseEntryTimeSchemeLogic.resolve(
        schemes = snapshot.timeSchemes,
        settings = snapshot.settings,
        locationTimeGroups = snapshot.locationTimeGroups,
        timeSchemeIdOverride = draft.timeSchemeIdOverride,
        location = draft.location,
        startSection = draft.startSection,
        endSection = draft.endSection,
        originalCourse = draft.originalCourse,
    )
    AddCourseWeekdayField(entry.dayOfWeek) { onChange(entry.copy(dayOfWeek = it)) }
    AddCourseSectionField(
        entry = entry,
        sectionNumbers = AddCourseFormLogic.editableSectionNumbers(
            globalSectionCount = snapshot.settings.sections.size,
            courseSchemeSectionCount = schemeFor(entry).sectionCount,
            currentStartSection = entry.startSection,
            currentEndSection = entry.endSection,
        ),
        clockResolver = { schemeFor(it).clock },
        onConfirm = onChange,
        inlineRange = true,
    )
    if (!editableWeeks) return
    var weekDraft by remember { mutableStateOf<AddCourseWeekDraft?>(null) }
    ArrowPreference(
        title = AddCourseStrings.scheduleEntryWeeksSectionTitle.text,
        endActions = { CourseScheduleValue(weekLabel) },
        onClick = { weekDraft = AddCourseWeekDraftLogic.fromEntry(entry) },
    )
    AddCourseWeekPickerDialog(
        draftOrNull = weekDraft,
        show = weekDraft != null,
        availableWeeks = (1..snapshot.settings.semesterWeekCount).toList(),
        dark = isSystemInDarkTheme(),
        onDraftChange = { weekDraft = it },
        onDismiss = { weekDraft = null },
        onConfirm = {
            onChange(AddCourseWeekDraftLogic.applyToEntry(entry, it))
            weekDraft = null
        },
    )
}
