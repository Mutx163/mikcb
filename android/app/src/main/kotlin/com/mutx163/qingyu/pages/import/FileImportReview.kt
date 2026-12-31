package com.mutx163.qingyu.pages.import

import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.core.courseOccurrenceDate
import com.mutx163.qingyu.pages.import.ImportWeekAlignment.SemesterStart
import com.mutx163.qingyu.pages.time_scheme.TimeSchemePreview
import java.time.LocalDateTime

class FileImportReview(
    target: TimetableProfile,
    times: TimeSchemePreview,
    courses: List<Course>,
    firstWeek: LocalDateTime? = null,
    val warnings: List<String> = emptyList(),
) {
    private val start = target.settings.semesterStartDate
    private val calendar = ImportWeekAlignment.Draft(
        originalCourses = courses.map { it.copy(hasCustomTime = false) },
        semesterStart = start?.let(SemesterStart::UserConfirmed)
            ?: firstWeek?.let(SemesterStart::Inferred) ?: SemesterStart.Missing,
        semesterWeekCount = target.settings.semesterWeekCount,
        weekOffset = firstWeek?.let { ImportWeekAlignment.inferFirstCourseWeek(start ?: it, it) - 1 } ?: 0,
    )
    val draft = ImportReviewDraft(target, calendar, times)

    data class Difference(val course: Course, val scheduled: SectionTime?)

    val differences = courses.mapIndexedNotNull { index, course ->
        if (!course.hasCustomTime) return@mapIndexedNotNull null
        val scheduled = draft.alignment.courses[index]
        val date = scheduled.activeWeeks.firstOrNull()?.let {
            courseOccurrenceDate(calendar.semesterStart.date, scheduled, it)?.toLocalDate()
        }
        val clock = times.resolve(target, scheduled, date).clock
        if (clock == SectionTime(course.startTime, course.endTime)) return@mapIndexedNotNull null
        Difference(course, clock)
    }

    fun chooseTime(current: ImportReviewDraft, keepFileTime: Boolean): ImportReviewDraft {
        val fixed = differences.mapTo(mutableSetOf()) { it.course.id }
        val selected = calendar.originalCourses.map { course ->
            course.copy(hasCustomTime = keepFileTime && course.id in fixed)
        }
        return current.copy(calendar = current.calendar.copy(originalCourses = selected))
    }
}
