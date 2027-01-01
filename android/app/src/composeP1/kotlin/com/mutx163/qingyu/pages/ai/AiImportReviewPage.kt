package com.mutx163.qingyu.pages.ai

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.*
import com.mutx163.qingyu.calendar.WeekExpressionParser
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.course.AddCourseStrings
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class CourseInput(val command: AiCommand, val name: String = command.name.orEmpty(),
    val day: String = command.dayOfWeek?.toString().orEmpty(), val start: String = command.startSection?.toString().orEmpty(),
    val end: String = command.endSection?.toString().orEmpty(), val weeks: String = command.weeks?.joinToString(",").orEmpty(),
    val teacher: String = command.teacher.orEmpty(), val location: String = command.location.orEmpty()) {
    fun checked(): AiCommand {
        if (command.action !in setOf("add_course", "update_course")) return command
        val result = AiProtocol.command(MiniJson.encode(mapOf("action" to command.action, "id" to command.id, "name" to name,
            "dayOfWeek" to day.toInt(), "startSection" to start.toInt(), "endSection" to end.toInt(),
            "weeks" to WeekExpressionParser.parse(weeks, name), "teacher" to teacher, "location" to location)))
        return command.copy(name = result.name, dayOfWeek = result.dayOfWeek, startSection = result.startSection,
            endSection = result.endSection, weeks = result.weeks, teacher = result.teacher, location = result.location)
    }
}

@Composable
fun AiImportReviewPage(command: AiCommand, onBack: () -> Unit, onConfirm: (AiCommand) -> Unit) {
    val snackbar = LocalAppSnackbar.current
    var entries by remember(command) { mutableStateOf(when (command.action) { "propose_changes" -> command.changes; else -> listOf(command) }.map(::CourseInput)) }
    fun update(index: Int, input: CourseInput) { entries = entries.mapIndexed { position, row -> when (position == index) { true -> input; false -> row } } }
    QingyuPageScaffold(title = AiStrings.editProposal.text, onBack = onBack) {
        QingyuPageList(innerPadding = innerPadding, scrollBehavior = scrollBehavior, verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            entries.forEachIndexed { index, row -> item(key = index) {
                QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (row.command.action in setOf("add_course", "update_course")) {
                            AiTextField(row.name, { update(index, row.copy(name = it)) }, label = AddCourseStrings.courseNameLabel.text, modifier = Modifier.fillMaxWidth())
                            AiTextField(row.day, { update(index, row.copy(day = it)) }, label = AddCourseStrings.weekdayLabel.text, singleLine = true)
                            AiTextField(row.start, { update(index, row.copy(start = it)) }, label = AddCourseStrings.startSectionLabel.text, singleLine = true)
                            AiTextField(row.end, { update(index, row.copy(end = it)) }, label = AddCourseStrings.endSectionLabel.text, singleLine = true)
                            AiTextField(row.weeks, { update(index, row.copy(weeks = it)) }, label = AddCourseStrings.scheduleEntryWeeksSectionTitle.text, singleLine = true)
                            AiTextField(row.teacher, { update(index, row.copy(teacher = it)) }, label = AddCourseStrings.teacherLabel.text, singleLine = true)
                            AiTextField(row.location, { update(index, row.copy(location = it)) }, label = AddCourseStrings.locationLabel.text, singleLine = true)
                        }
                        if (row.command.action !in setOf("add_course", "update_course")) Text(listOfNotNull(row.command.name, row.command.date?.toString(), row.command.startTime, row.command.endTime, row.command.location).joinToString(" · "))
                        TextButton(text = AiStrings.delete.text, onClick = { entries = entries.filterIndexed { position, _ -> position != index } })
                    }
                }
            } }
            item {
                Column(Modifier.padding(horizontal = QingyuPageCardMargin), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(AiStrings.reviewNotice.text, style = MiuixTheme.textStyles.body2)
                    Button(onClick = {
                        try { onConfirm(AiCommand("propose_changes", changes = entries.map(CourseInput::checked))) }
                        catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) }
                    }, enabled = entries.isNotEmpty(), colors = ButtonDefaults.buttonColorsPrimary(), modifier = Modifier.fillMaxWidth()) { Text(AiStrings.confirm.text) }
                }
            }
        }
    }
}
