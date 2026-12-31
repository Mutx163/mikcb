package com.mutx163.qingyu.pages.time_scheme

import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.calendar.ScheduleDateRuleLogic
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.LocationTimeMatchLogic
import com.mutx163.qingyu.core.LocationTimeMatchResult
import com.mutx163.qingyu.core.ScheduleDateRule
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.core.TimeScheme
import com.mutx163.qingyu.core.TimeSchemeLogic
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.core.WeekCalculator
import com.mutx163.qingyu.core.validSectionClockSpan
import com.mutx163.qingyu.transfer.buildExpandedSections
import java.time.LocalDate

enum class CourseTimeSource { BUILT_IN, PROFILE_SECTIONS, TIMETABLE, DATE_RULE, LOCATION, OVERRIDE, FIXED }

data class CourseTimePreview(
    val clock: SectionTime?,
    val source: CourseTimeSource,
    val scheme: TimeScheme? = null,
    val location: LocationTimeMatchResult? = null,
    val rule: ScheduleDateRule? = null,
    val missingSections: IntRange = IntRange.EMPTY,
) {
    val estimated get() = !missingSections.isEmpty() && clock != null
}

data class CourseTimeImpact(
    val profileId: String,
    val course: Course,
    val date: LocalDate?,
    val before: CourseTimePreview,
    val after: CourseTimePreview,
) {
    val clockChanged get() = before.clock != after.clock
}

data class TimeSchemePreview(
    val snapshot: TimetableSnapshot,
    val lastAppliedSignature: String? = null,
    val importedRuleIds: List<String> = emptyList(),
    val comboBaseSchemeId: String? = null,
) {
    fun resolve(profile: TimetableProfile, course: Course, date: LocalDate?): CourseTimePreview {
        if (course.hasCustomTime) {
            return CourseTimePreview(SectionTime(course.startTime, course.endTime), CourseTimeSource.FIXED)
        }
        val day = date?.atStartOfDay()
        val rules = snapshot.scheduleDateRules
        val matched = day?.let { ScheduleDateRuleLogic.match(it, rules) }
        val settings = profile.settings
        val rule = matched?.takeIf {
            course.dayMove != null || it.timeSchemeId == settings.activeTimeSchemeId ||
                ScheduleDateRuleLogic.shouldBulkApply(it, lastAppliedSignature)
        }
        val expired = day?.let { ScheduleDateRuleLogic.expiredComboRule(it, rules, importedRuleIds, lastAppliedSignature) }
        val baseId = comboBaseSchemeId?.takeIf { expired != null && settings.activeTimeSchemeId == expired.timeSchemeId }
        val defaultId = rule?.timeSchemeId ?: baseId ?: settings.activeTimeSchemeId
        val scheme = TimeSchemeLogic.resolveCourseTimeScheme(
            snapshot.timeSchemes, settings.copy(activeTimeSchemeId = defaultId), course,
            locationTimeGroups = snapshot.locationTimeGroups,
        )
        val sections = scheme?.sections ?: settings.sections
        val missing = maxOf(course.startSection, sections.size + 1)..course.endSection
        val expanded = sections.takeIf { missing.isEmpty() } ?: buildExpandedSections(sections, course.endSection)
        val clock = validSectionClockSpan(expanded, course.startSection, course.endSection)
            ?.let { SectionTime(it.first, it.second) }

        // 只解释核心解析器选中的模板。同一模板可能同时被排课、地点和日期引用。
        if (scheme == null) {
            val source = CourseTimeSource.BUILT_IN.takeIf { sections == TimetableSettings.DEFAULT_SECTIONS }
                ?: CourseTimeSource.PROFILE_SECTIONS
            return CourseTimePreview(clock, source, missingSections = missing)
        }
        if (scheme.id == course.timeSchemeIdOverride) {
            return CourseTimePreview(clock, CourseTimeSource.OVERRIDE, scheme, missingSections = missing)
        }
        val location = LocationTimeMatchLogic.match(course.location, snapshot.locationTimeGroups)
        if (scheme.id == location?.timeSchemeId) {
            return CourseTimePreview(clock, CourseTimeSource.LOCATION, scheme, location, missingSections = missing)
        }
        val source = CourseTimeSource.DATE_RULE.takeIf { rule != null } ?: CourseTimeSource.TIMETABLE
        return CourseTimePreview(clock, source, scheme, rule = rule, missingSections = missing)
    }

    /** 每条排课按实际课次比较。未设校历时只比较一次，不猜日期。 */
    fun impact(
        profile: TimetableProfile,
        proposed: TimeSchemePreview = this,
        proposedSettings: TimetableSettings = profile.settings,
    ): List<CourseTimeImpact> {
        val target = profile.copy(settings = proposedSettings)
        val monday = profile.settings.semesterStartDate?.let { WeekCalculator.startOfWeek(it).toLocalDate() }
        return snapshot.scheduledCoursesFor(profile).flatMap { course ->
            val dates = course.activeWeeks.map { week ->
                monday?.plusWeeks(week - 1L)?.plusDays(course.dayOfWeek - 1L)
            }.distinct()
            dates.map { date ->
                CourseTimeImpact(
                    profile.id, course, date,
                    resolve(profile, course, date), proposed.resolve(target, course, date),
                )
            }
        }
    }
}
