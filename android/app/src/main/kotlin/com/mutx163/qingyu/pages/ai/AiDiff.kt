package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.core.Course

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
            "${it.startTime}–${it.endTime}", it.teacher, it.location, it.description.orEmpty(), it.note.orEmpty()).filter(String::isNotBlank).joinToString(" · ")
    }
    val tasks = compare(before.tasks, after.tasks, { it.id }, { it.title }) {
        listOf(it.title, it.dueDate?.toLocalDate()?.toString().orEmpty(), it.dueTime.orEmpty(),
            it.estimatedMinutes?.let { value -> "${AiStrings.estimatedMinutes.text}: $value" }.orEmpty(), it.note.orEmpty(),
            when (it.isCompleted) { true -> AiStrings.success.text; false -> "" }).filter(String::isNotBlank).joinToString(" · ")
    }
    val exams = compare(before.exams, after.exams, { it.id }, { it.name }) {
        listOf(it.name, it.dateTime.toLocalDate().toString(), "${it.startTime}–${it.endTime}", it.location.orEmpty(), it.note.orEmpty()).filter(String::isNotBlank).joinToString(" · ")
    }
    val schedules = compare(before.scheduleItems, after.scheduleItems, { it.id }, { it.title }) {
        listOf(it.title, it.startDate.toLocalDate().toString(), it.endDate.toLocalDate().toString(), "${it.startTime}–${it.endTime}", it.location.orEmpty(), it.note.orEmpty()).filter(String::isNotBlank).joinToString(" · ")
    }
    val settings = when (before.settings == after.settings) {
        true -> emptyList()
        false -> listOf(AiDiffRow(AiStrings.services.text,
            "${before.settings.semesterStartDate?.toLocalDate()} · ${before.settings.semesterWeekCount} · ${before.settings.sections.joinToString { it.displayText }}",
            "${after.settings.semesterStartDate?.toLocalDate()} · ${after.settings.semesterWeekCount} · ${after.settings.sections.joinToString { it.displayText }}"))
    }
    val moves = compare(before.dayMoves, after.dayMoves, { it.from.toString() }, { it.from.toString() }) { "${it.from} → ${it.to}" }
    return courses + tasks + exams + schedules + settings + moves + patch.map { AiDiffRow(it.key, null, it.value) }
}
