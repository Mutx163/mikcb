package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.app.TimeSchemePreview
import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.core.WeekCalculator
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Duration

data class AiTimeBlock(val id: String, val sourceId: String, val kind: String, val title: String,
    val start: LocalDateTime, val end: LocalDateTime, val location: String = "") {
    fun toJson() = mapOf("id" to id, "sourceId" to sourceId, "kind" to kind, "title" to title,
        "start" to start.toString(), "end" to end.toString(), "location" to location)
}

object AiCalendar {
    fun profile(snapshot: TimetableSnapshot): TimetableProfile = snapshot.profiles.firstOrNull { it.id == snapshot.activeProfileId }
        ?: TimetableProfile(snapshot.activeProfileId ?: "default", "", snapshot.courses, scheduleItems = snapshot.scheduleItems,
            settings = snapshot.settings, currentWeek = snapshot.currentWeek.toLong(), createdAt = LocalDateTime.MIN, lastUsedAt = LocalDateTime.MIN)

    fun blocks(snapshot: TimetableSnapshot, from: LocalDate, to: LocalDate): List<AiTimeBlock> {
        val profile = profile(snapshot)
        val semester = profile.settings.semesterStartDate ?: throw IllegalArgumentException("ai_calendar_missing")
        val monday = WeekCalculator.startOfWeek(semester).toLocalDate()
        val times = TimeSchemePreview(snapshot)
        val courses = snapshot.scheduledCoursesFor(profile)
        val result = mutableListOf<AiTimeBlock>()
        for (offset in 0..java.time.temporal.ChronoUnit.DAYS.between(from, to)) {
            val day = from.plusDays(offset)
            val week = java.time.temporal.ChronoUnit.WEEKS.between(monday, day).toInt() + 1
            for (course in courses) {
                if (week !in 1..profile.settings.semesterWeekCount || course.dayOfWeek != day.dayOfWeek.value || !course.isActiveInWeek(week)) continue
                val resolved = times.resolve(profile, course, day)
                require(!resolved.estimated) { "ai_time_unknown" }
                val clock = resolved.clock ?: throw IllegalArgumentException("ai_time_unknown")
                val original = course.dayMove?.let { move -> profile.courses.firstOrNull { "day-move:${move.from}:${it.id}" == course.id }?.id } ?: course.id
                result += AiTimeBlock("${course.id}@$day", original, "course", course.name,
                    day.atTime(LocalTime.parse(clock.startTime)), day.atTime(LocalTime.parse(clock.endTime)), course.location)
            }
            for (exam in profile.exams.filter { it.dateTime.toLocalDate() == day }) {
                result += AiTimeBlock(exam.id, exam.id, "exam", exam.name, day.atTime(LocalTime.parse(exam.startTime)),
                    day.atTime(LocalTime.parse(exam.endTime)), exam.location.orEmpty())
            }
            for (item in profile.scheduleItems.filter { it.occursOn(day.atStartOfDay()) }) {
                val startDay = when (item.isRecurring) { true -> day; false -> item.startDate.toLocalDate() }
                val endDay = when (item.isRecurring) { true -> day; false -> item.endDate.toLocalDate() }
                val start = startDay.atTime(LocalTime.parse(item.startTime))
                val end = endDay.atTime(LocalTime.parse(item.endTime))
                val id = when (item.isRecurring || item.isSeriesOverride) { true -> "${item.seriesRootId}@${item.occurrenceDate?.toLocalDate() ?: day}"; false -> item.id }
                result += AiTimeBlock(id, item.seriesRootId, "schedule", item.title, start, end, item.location.orEmpty())
            }
        }
        return result.distinctBy { it.id }.sortedBy { it.start }
    }

    fun conflicts(blocks: List<AiTimeBlock>): List<Pair<AiTimeBlock, AiTimeBlock>> = blocks.flatMapIndexed { index, left ->
        blocks.drop(index + 1).filter { right -> left.start < right.end && right.start < left.end }.map { left to it }
    }

    fun freeSlots(blocks: List<AiTimeBlock>, from: LocalDate, to: LocalDate, minutes: Int,
        dayStart: LocalTime = LocalTime.of(8, 0), dayEnd: LocalTime = LocalTime.of(22, 0)): List<AiTimeBlock> {
        return (0..java.time.temporal.ChronoUnit.DAYS.between(from, to)).flatMap { offset ->
            val day = from.plusDays(offset)
            val start = day.atTime(dayStart)
            val end = day.atTime(dayEnd)
            val busy = blocks.filter { it.start < end && it.end > start }.sortedBy { it.start }
            val boundaries = listOf(start) + busy.map { minOf(it.end, end) }
            boundaries.mapIndexedNotNull { index, cursor ->
                val covered = boundaries.take(index + 1).maxOrNull() ?: start
                val finish = busy.getOrNull(index)?.start?.let { maxOf(start, minOf(it, end)) } ?: end
                when (Duration.between(covered, finish).toMinutes() >= minutes) {
                    true -> AiTimeBlock("free:$day:$index", "", "free", "", covered, finish)
                    false -> null
                }
            }
        }
    }

    fun query(snapshot: TimetableSnapshot, command: AiCommand, today: LocalDate): String {
        val from = command.from ?: today
        val to = command.to ?: from.plusDays(6)
        require(to >= from && java.time.temporal.ChronoUnit.DAYS.between(from, to) <= 30) { "ai_date_range" }
        val profile = profile(snapshot)
        val result = when (command.action) {
            "query_tasks" -> profile.tasks.map { mapOf("id" to it.id, "courseId" to it.courseId, "title" to it.title, "dueDate" to it.dueDate?.toLocalDate()?.toString(), "completed" to it.isCompleted, "note" to it.note) }
            "query_settings" -> profile.settings.toJson() + mapOf("timeSchemes" to snapshot.timeSchemes.map { it.toJson() }, "dateRules" to snapshot.scheduleDateRules.map { it.toJson() })
            "query_statistics" -> mapOf("courses" to profile.courses.size, "tasks" to profile.tasks.count { !it.isCompleted },
                "minutes" to blocks(snapshot, from, to).filter { it.kind == "course" }.sumOf { Duration.between(it.start, it.end).toMinutes() })
            "find_free_slots" -> freeSlots(blocks(snapshot, from, to), from, to, command.minutes ?: 60).map(AiTimeBlock::toJson)
            "check_conflicts" -> conflicts(blocks(snapshot, from, to)).map { mapOf("left" to it.first.toJson(), "right" to it.second.toJson()) }
            "query_exams" -> blocks(snapshot, from, to).filter { it.kind == "exam" }.map(AiTimeBlock::toJson)
            "query_schedule" -> blocks(snapshot, from, to).filter { command.name == null || it.title.contains(command.name, ignoreCase = true) }.map(AiTimeBlock::toJson)
            else -> throw IllegalArgumentException("ai_unknown_action")
        }
        return com.mutx163.qingyu.core.MiniJson.encode(mapOf("profileId" to profile.id, "today" to today.toString(), "from" to from.toString(), "to" to to.toString(), "result" to result))
    }
}
