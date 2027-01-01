package com.mutx163.qingyu.core

import com.mutx163.qingyu.calendar.ScheduleDateRuleLogic
import com.mutx163.qingyu.calendar.HolidayEntry
import java.time.LocalDate
import java.time.format.DateTimeParseException

data class DayMove(val from: LocalDate, val to: LocalDate) {
    fun contains(date: LocalDate) = date == from || date == to

    fun isTargetDayOff(customHolidays: List<HolidayEntry>) =
        customHolidays.any { it.date.toLocalDate() == to && it.shouldHideCourses }

    fun toJson() = mapOf("from" to from.toString(), "to" to to.toString())

    companion object {
        fun parseList(raw: Any?): List<DayMove> {
            if (raw !is List<*>) return emptyList()
            val moves = mutableListOf<DayMove>()
            for (entry in raw) {
                if (entry !is Map<*, *>) continue
                val move = try {
                    DayMove(LocalDate.parse(entry["from"] as? String ?: continue), LocalDate.parse(entry["to"] as? String ?: continue))
                } catch (_: DateTimeParseException) {
                    continue
                }
                if (move.from == move.to || moves.any { it.contains(move.from) || it.contains(move.to) }) continue
                moves.add(move)
            }
            return moves
        }
    }
}

enum class DayMoveIssue { OUTSIDE_TERM, OVERLAP, EMPTY, OCCUPIED, DAY_OFF, SECTIONS, STALE }

data class DayMovePreview(val courses: List<Course>, val issue: DayMoveIssue?)

/** 从档案原课次展开一次性补课。写入和教务匹配始终使用原课程。 */
class DayMoveSchedule(
    private val courses: List<Course>,
    private val settings: TimetableSettings,
    private val moves: List<DayMove>,
    private val schemes: List<TimeScheme>,
    private val rules: List<ScheduleDateRule>,
    private val groups: List<LocationTimeGroup>,
) {
    private fun week(date: LocalDate): Int? {
        val start = settings.semesterStartDate ?: return null
        return WeekCalculator.getWeekIndex(date.atStartOfDay(), start)?.toInt()?.takeIf { it <= settings.semesterWeekCount }
    }

    fun preview(move: DayMove, customHolidays: List<HolidayEntry>, existing: Boolean = false): DayMovePreview =
        preview(move, move.isTargetDayOff(customHolidays), existing)

    fun preview(move: DayMove, dayOff: Boolean, existing: Boolean = false): DayMovePreview {
        val fromWeek = week(move.from)
        val toWeek = week(move.to)
        if (fromWeek == null || toWeek == null) return DayMovePreview(emptyList(), DayMoveIssue.OUTSIDE_TERM)
        if (move.from == move.to || !existing && moves.any { it.contains(move.from) || it.contains(move.to) }) {
            return DayMovePreview(emptyList(), DayMoveIssue.OVERLAP)
        }
        val source = courses.filter { it.dayOfWeek == move.from.dayOfWeek.value && it.isActiveInWeek(fromWeek) }
        if (source.isEmpty()) return DayMovePreview(emptyList(), DayMoveIssue.EMPTY)
        val rule = ScheduleDateRuleLogic.match(move.to.atStartOfDay(), rules)
        val targetSettings = rule?.let { settings.copy(activeTimeSchemeId = it.timeSchemeId) } ?: settings
        var missingSections = false
        val shifted = source.map { course ->
            val scheme = TimeSchemeLogic.resolveCourseTimeScheme(schemes, targetSettings, course, locationTimeGroups = groups)
            val sections = scheme?.sections ?: settings.sections
            val span = validSectionClockSpan(sections, course.startSection, course.endSection)
            if (!course.hasCustomTime && (span == null || (rule != null && scheme == null))) missingSections = true
            course.copy(
                id = "day-move:${move.from}:${course.id}", dayMove = move,
                dayOfWeek = move.to.dayOfWeek.value,
                startWeek = toWeek, endWeek = toWeek, customWeeks = listOf(toWeek),
                suspendedWeeks = null, isOddWeek = false, isEvenWeek = false,
                sessionNotes = course.sessionNotesForSingleWeek(fromWeek, toWeek),
                startTime = if (course.hasCustomTime) course.startTime else span?.first ?: course.startTime,
                endTime = if (course.hasCustomTime) course.endTime else span?.second ?: course.endTime,
            )
        }
        val issue = when {
            !existing && dayOff -> DayMoveIssue.DAY_OFF
            courses.any { it.dayOfWeek == move.to.dayOfWeek.value && it.isActiveInWeek(toWeek) } -> DayMoveIssue.OCCUPIED
            missingSections -> DayMoveIssue.SECTIONS
            else -> null
        }
        return DayMovePreview(shifted, issue)
    }

    fun resolve(): List<Course> {
        if (moves.isEmpty()) return courses
        val shifted = moves.flatMap { preview(it, dayOff = false, existing = true).courses }
        val removed = moves.groupBy { it.from.dayOfWeek.value }.mapValues { (_, days) ->
            days.mapNotNull { if (week(it.to) == null) null else week(it.from) }.toSet()
        }
        val remaining = courses.mapNotNull { course ->
            val excluded = removed[course.dayOfWeek] ?: return@mapNotNull course
            val weeks = course.copy(suspendedWeeks = null).activeWeeks - excluded
            if (weeks.isEmpty()) return@mapNotNull null
            course.copy(customWeeks = weeks, omittedWeeks = excluded)
        }
        return remaining + shifted
    }
}
