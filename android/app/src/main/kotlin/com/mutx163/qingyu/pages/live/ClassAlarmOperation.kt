package com.mutx163.qingyu.pages.live

import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.core.*
import java.time.LocalDate
import java.time.LocalDateTime

object ClassAlarmOperation {
    fun plan(snapshot: TimetableSnapshot, courseId: String, date: LocalDate, lead: Int, minute: Int?, now: LocalDateTime): ClassAlarmPlan {
        require(lead in 0..120 && (minute == null || minute in 0..1439)) { "invalid_alarm_time" }
        require(snapshot.profiles.none { it.id == snapshot.activeProfileId && it.isPartnerImported }) { "profile_read_only" }
        val week = requireNotNull(snapshot.settings.semesterStartDate?.let { WeekCalculator.getWeekIndex(date.atStartOfDay(), it)?.toInt() }) { "semester_date_required" }
        val course = requireNotNull(snapshot.scheduledCourses.firstOrNull {
            it.id == courseId && it.dayOfWeek == date.dayOfWeek.value && it.isActiveInWeek(week)
        }) { "course_occurrence_not_found" }
        val effective = TimeSchemeLogic.syncCourseWithEffectiveTimeScheme(course, snapshot.timeSchemes, snapshot.settings,
            snapshot.locationTimeGroups, snapshot.scheduleDateRules, onDate = date.atStartOfDay())
        require(ClassAlarmPlanLogic.isAvailable(date, ClassAlarmPlanLogic.parseClockMinutes(effective.startTime), now)) { "class_alarm_unavailable" }
        return requireNotNull(ClassAlarmPlanLogic.planForPickedMinute(minute ?: -1, effective, effective.startTime,
            effective.shortName?.takeIf { it.isNotBlank() } ?: effective.name, lead, false)) { "class_alarm_time_unavailable" }
    }
}
