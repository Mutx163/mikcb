package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.core.ScheduleDateRule
import com.mutx163.qingyu.core.LocationTimeGroup
import com.mutx163.qingyu.app.ArbText

data class AiDiffRow(val name: String, val before: String?, val after: String?,
    val beforeCourse: Course? = null, val afterCourse: Course? = null) {
    fun toJson() = mapOf("name" to name, "before" to before, "after" to after)
}

fun buildAiDiff(before: TimetableProfile, after: TimetableProfile, patch: Map<String, String>): List<AiDiffRow> {
    fun <T> compare(left: List<T>, right: List<T>, id: (T) -> String, title: (T) -> String,
        course: ((T) -> Course)? = null, summary: (T) -> String): List<AiDiffRow> {
        val old = left.associateBy(id)
        val next = right.associateBy(id)
        return (old.keys + next.keys).mapNotNull { key ->
            val from = old[key]
            val to = next[key]
            if (from == to) return@mapNotNull null
            AiDiffRow(to?.let(title) ?: title(requireNotNull(from)), from?.let(summary), to?.let(summary),
                beforeCourse = from?.let { course?.invoke(it) }, afterCourse = to?.let { course?.invoke(it) })
        }
    }
    val courses = compare(before.courses, after.courses, { it.id }, { it.name }, course = { it }) {
        listOf(it.name, "${it.dayOfWeek} · ${it.startSection}–${it.endSection}", it.activeWeeks.joinToString(","),
            "${it.startTime}–${it.endTime}", it.teacher, it.location, it.description.orEmpty(), it.note.orEmpty(),
            "${ArbText("courseShortNameOptional", "Short name").text}: ${it.shortName.orEmpty()}",
            "${ArbText("courseColorTitle", "Color").text}: ${it.color} / ${it.textColor.orEmpty()}",
            "${ArbText("courseNatureLabel", "Nature").text}: ${it.courseNature.value}",
            "${ArbText("courseCreditLabel", "Credit").text}: ${it.credit}",
            "${ArbText("timeSchemeLabel", "Time scheme").text}: ${it.timeSchemeIdOverride.orEmpty()} (${it.hasCustomTime})",
            "${ArbText("courseSuspended", "Suspended weeks").text}: ${it.suspendedWeeks.orEmpty()}",
            "${ArbText("courseSessionNoteLabel", "Session notes").text}: ${MiniJson.encode(it.toJson()["sessionNotes"])}").filter(String::isNotBlank).joinToString(" · ")
    }
    val tasks = compare(before.tasks, after.tasks, { it.id }, { it.title }) {
        listOf(it.title, it.dueDate?.toLocalDate()?.toString().orEmpty(), it.dueTime.orEmpty(),
            it.estimatedMinutes?.let { value -> "${AiStrings.estimatedMinutes.text}: $value" }.orEmpty(), it.note.orEmpty(),
            "${ArbText("linkCourseLabel", "Course").text}: ${it.courseId.orEmpty()} / ${it.sourceWeek ?: ""}",
            "${ArbText("taskCompleted", "Completed").text}: ${it.isCompleted}").filter(String::isNotBlank).joinToString(" · ")
    }
    val exams = compare(before.exams, after.exams, { it.id }, { it.name }) {
        listOf(it.name, it.dateTime.toLocalDate().toString(), "${it.startTime}–${it.endTime}", it.location.orEmpty(), it.note.orEmpty(),
            "${ArbText("linkCourseLabel", "Course").text}: ${it.courseId}",
            "${ArbText("examSeatLabel", "Seat").text}: ${it.seatNumber.orEmpty()}",
            "${ArbText("examReminderLabel", "Reminder").text}: ${it.reminderPreset.value} / ${it.customReminderMinutes}").filter(String::isNotBlank).joinToString(" · ")
    }
    val schedules = compare(before.scheduleItems, after.scheduleItems, { it.id }, { it.title }) {
        listOf(it.title, it.startDate.toLocalDate().toString(), it.endDate.toLocalDate().toString(), "${it.startTime}–${it.endTime}", it.location.orEmpty(), it.note.orEmpty(),
            "${ArbText("courseColorTitle", "Color").text}: ${it.color}",
            "${ArbText("enabled", "Enabled").text}: ${it.enabled}",
            "${ArbText("scheduleRepeatLabel", "Repeat").text}: ${it.recurrence.value}",
            it.exceptionDates.takeIf { dates -> dates.isNotEmpty() }?.let { dates ->
                "${ArbText("scheduleDeleteScopeThis", "Delete this occurrence only").text}: ${dates.joinToString { date -> date.toLocalDate().toString() }}"
            }.orEmpty(),
            "${ArbText("taskTitle", "Task").text}: ${it.taskId.orEmpty()}",
            "${ArbText("examReminderLabel", "Reminder").text}: ${it.reminderMinutesBefore ?: ""}",
            it.occurrenceDate?.let { date -> "${ArbText("scheduleEditScopeThis", "This occurrence only").text}: ${date.toLocalDate()} (${it.seriesId})" }.orEmpty()).filter(String::isNotBlank).joinToString(" · ")
    }
    val settings = when (before.settings == after.settings) {
        true -> emptyList()
        false -> listOf(AiDiffRow(AiStrings.services.text,
            "${before.settings.semesterStartDate?.toLocalDate()} · ${before.settings.semesterWeekCount} · ${before.settings.activeTimeSchemeId.orEmpty()} · ${before.settings.sections.joinToString { it.displayText }}",
            "${after.settings.semesterStartDate?.toLocalDate()} · ${after.settings.semesterWeekCount} · ${after.settings.activeTimeSchemeId.orEmpty()} · ${after.settings.sections.joinToString { it.displayText }}"))
    }
    val moves = compare(before.dayMoves, after.dayMoves, { it.from.toString() }, { it.from.toString() }) { "${it.from} → ${it.to}" }
    val week = when (before.currentWeek == after.currentWeek) {
        true -> emptyList()
        false -> listOf(AiDiffRow(ArbText("currentWeekLabel", "Current week").text, before.currentWeek.toString(), after.currentWeek.toString()))
    }
    return courses + tasks + exams + schedules + settings + moves + week + patch.map { AiDiffRow(it.key, null, it.value) }
}

fun buildAiRuleDiff(beforeRules: List<ScheduleDateRule>, afterRules: List<ScheduleDateRule>,
    beforeGroups: List<LocationTimeGroup>, afterGroups: List<LocationTimeGroup>): List<AiDiffRow> {
    val ruleIds = beforeRules.map { it.id } + afterRules.map { it.id }
    val rules = ruleIds.distinct().mapNotNull { id ->
        val before = beforeRules.firstOrNull { it.id == id }
        val after = afterRules.firstOrNull { it.id == id }
        if (before == after) return@mapNotNull null
        fun summary(it: ScheduleDateRule) = "${it.name} · ${it.startDate}–${it.endDate} · ${it.timeSchemeId} · ${it.enabled}"
        AiDiffRow(after?.name ?: requireNotNull(before).name, before?.let(::summary), after?.let(::summary))
    }
    val groupIds = beforeGroups.map { it.id } + afterGroups.map { it.id }
    return rules + groupIds.distinct().mapNotNull { id ->
        val before = beforeGroups.firstOrNull { it.id == id }
        val after = afterGroups.firstOrNull { it.id == id }
        if (before == after) return@mapNotNull null
        fun summary(it: LocationTimeGroup) = "${it.name} · ${it.timeSchemeId} · ${it.enabled} · ${it.priority} · ${it.sourceSchoolId.orEmpty()} · ${it.keywords.joinToString { keyword -> keyword.pattern + " (" + keyword.mode + ")" }}"
        AiDiffRow(after?.name ?: requireNotNull(before).name, before?.let(::summary), after?.let(::summary))
    }
}
