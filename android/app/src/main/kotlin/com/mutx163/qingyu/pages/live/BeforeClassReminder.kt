package com.mutx163.qingyu.pages.live

import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.calendar.ScheduleDateRuleLogic
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.TimeSchemeLogic
import com.mutx163.qingyu.core.WeekCalculator
import com.mutx163.qingyu.statistics.ClockTime
import java.time.LocalTime

internal data class ReminderLesson(val course: Course, val start: LocalTime)

internal fun TimetableSnapshot.firstReminderLesson(): ReminderLesson? {
    val monday = settings.semesterStartDate?.let(WeekCalculator::startOfWeek)
    return scheduledCourses.mapNotNull { course ->
        val week = course.activeWeeks.firstOrNull { it <= settings.semesterWeekCount }
            ?: return@mapNotNull null
        val day = (week - 1L) * 7 + course.dayOfWeek - 1
        val rule = monday?.let { ScheduleDateRuleLogic.match(it.plusDays(day), scheduleDateRules) }
        val lesson = TimeSchemeLogic.syncCourseWithEffectiveTimeScheme(
            course, timeSchemes, settings, locationTimeGroups,
            settingsOverride = rule?.let { settings.copy(activeTimeSchemeId = it.timeSchemeId) },
        )
        val start = ClockTime.tryParse(lesson.startTime) ?: return@mapNotNull null
        (day * 1440 + start.totalMinutes) to ReminderLesson(lesson, LocalTime.of(start.hour, start.minute))
    }.minByOrNull { it.first }?.second
}

internal fun ReminderTimingState.previewClock(lesson: ReminderLesson): String =
    lesson.start
        .minusMinutes(liveShowBeforeClassMinutes.toLong())
        .plusSeconds(liveTimeCorrectionSeconds.toLong()).toString()
