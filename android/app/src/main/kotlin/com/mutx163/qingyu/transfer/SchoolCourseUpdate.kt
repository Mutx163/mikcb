package com.mutx163.qingyu.transfer

import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.TimeSchemeLogic
import com.mutx163.qingyu.core.validSectionClockSpan

internal data class SchoolCourseChange(val before: Course?, val after: Course)

internal class SchoolCourseUpdate(
    val baseline: TimetableSnapshot,
    val changes: List<SchoolCourseChange>,
    val review: List<Course>,
) {
    fun appliesTo(current: TimetableSnapshot): Boolean =
        baseline.activeProfileId == current.activeProfileId &&
            baseline.courseImportGeneration == current.courseImportGeneration &&
            baseline.courses == current.courses &&
            baseline.settings.copy(classReminders = emptyList()) == current.settings.copy(classReminders = emptyList()) &&
            baseline.timeSchemes == current.timeSchemes &&
            baseline.locationTimeGroups == current.locationTimeGroups &&
            baseline.scheduleDateRules == current.scheduleDateRules
}

internal enum class SchoolCourseApply { APPLIED, STALE, UNCHANGED }

internal data class SchoolCourseUndo(val restored: Int, val skipped: Int)

internal fun previewSchoolCourseUpdate(baseline: TimetableSnapshot, imported: List<Course>): SchoolCourseUpdate? {
    if (baseline.semesterStartEpochDay == null || imported.isEmpty()) return null
    if (imported.any { course ->
            course.activeWeeks.any { it > baseline.settings.semesterWeekCount } ||
                (!course.hasCustomTime && course.endSection > baseline.settings.sections.size)
        }
    ) return null
    val candidates = dedupeImportedCourses(imported).associateWith { matchCheckedCourse(baseline.courses, it) }
    val claims = candidates.values.flatten().groupingBy { it }.eachCount()
    val changes = mutableListOf<SchoolCourseChange>()
    val review = mutableListOf<Course>()
    for ((incoming, matches) in candidates) {
        if (matches.size > 1 || matches.any { claims[it] != 1 }) {
            review.add(incoming)
            continue
        }
        val before = matches.singleOrNull()?.let(baseline.courses::get)
        if (before == null && baseline.courses.any {
                it.name.trim().lowercase() == incoming.name.trim().lowercase() || it.id == incoming.id
            }
        ) {
            review.add(incoming)
            continue
        }
        val sameWeeks = before?.copy(suspendedWeeks = null)?.activeWeeks == incoming.activeWeeks
        val proposed = if (before == null) incoming else mergeImportedCourseWithExisting(before, incoming).copy(
            name = before.name,
            credit = before.credit,
            suspendedWeeks = before.suspendedWeeks,
            hasCustomTime = before.hasCustomTime,
            startTime = before.startTime,
            endTime = before.endTime,
            teacher = incoming.teacher.ifBlank { before.teacher },
            location = incoming.location.ifBlank { before.location },
            startWeek = if (sameWeeks) before.startWeek else incoming.startWeek,
            endWeek = if (sameWeeks) before.endWeek else incoming.endWeek,
            isOddWeek = if (sameWeeks) before.isOddWeek else incoming.isOddWeek,
            isEvenWeek = if (sameWeeks) before.isEvenWeek else incoming.isEvenWeek,
            customWeeks = if (sameWeeks) before.customWeeks else incoming.customWeeks,
        )
        val scheme = TimeSchemeLogic.resolveCourseTimeScheme(
            baseline.timeSchemes, baseline.settings, proposed, locationTimeGroups = baseline.locationTimeGroups,
        )
        if (!proposed.hasCustomTime && validSectionClockSpan(
                scheme?.sections ?: baseline.settings.sections, proposed.startSection, proposed.endSection,
            ) == null
        ) return null
        val after = if (before != null && before.location == proposed.location &&
            before.startSection == proposed.startSection && before.endSection == proposed.endSection
        ) proposed else TimeSchemeLogic.syncCourseWithEffectiveTimeScheme(
            proposed, baseline.timeSchemes, baseline.settings, baseline.locationTimeGroups,
        )
        if (before != after) changes.add(SchoolCourseChange(before, after))
    }
    return SchoolCourseUpdate(baseline, changes, review)
}
