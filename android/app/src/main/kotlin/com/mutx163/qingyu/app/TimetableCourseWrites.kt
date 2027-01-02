package com.mutx163.qingyu.app

import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.DayMove
import com.mutx163.qingyu.core.DayMoveIssue
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.core.ServiceMessage
import com.mutx163.qingyu.core.TimeScheme
import com.mutx163.qingyu.core.TimeSchemeLogic
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.core.WeekCalculator
import com.mutx163.qingyu.core.validSectionClockSpan
import com.mutx163.qingyu.transfer.SchoolCourseApply
import com.mutx163.qingyu.transfer.SchoolCourseUndo
import com.mutx163.qingyu.transfer.SchoolCourseUpdate
import com.mutx163.qingyu.transfer.buildExpandedSections
import java.time.LocalDateTime
import java.util.UUID

internal fun TimetableState.applySchoolChanges(
    update: SchoolCourseUpdate,
    selected: Set<Int>,
    draftWrite: ((SchoolCourseUpdate) -> Pair<String, StoredValue>?)?,
): SchoolCourseApply {
    if (!update.appliesTo(snapshot)) return SchoolCourseApply.STALE
    val changes = update.changes.filterIndexed { index, _ -> index in selected }
    if (changes.isEmpty()) return SchoolCourseApply.UNCHANGED
    val profile = activeProfile
    val replacements = changes.filter { it.before != null }.associateBy { it.after.id }
    val courses = profile.courses.map { replacements[it.id]?.after ?: it } +
        changes.filter { it.before == null }.map { it.after }
    val pending = draftWrite?.let { prepare ->
        val remaining = update.changes.filterIndexed { index, _ -> index !in selected }
        prepare(SchoolCourseUpdate(snapshot.copy(courses = courses), remaining, update.review))
            ?: return SchoolCourseApply.STALE
    }
    persistProfileOnly(profile.copy(courses = courses), pending)
    schoolCourseUndo[profile.id] = changes
    return SchoolCourseApply.APPLIED
}

internal fun TimetableState.undoSchoolChanges(): SchoolCourseUndo {
    val profile = activeProfile
    val changes = schoolCourseUndo[profile.id] ?: return SchoolCourseUndo(0, 0)
    val byId = changes.associateBy { it.after.id }
    val referencedIds = profile.tasks.mapNotNullTo(HashSet()) { it.courseId }
    profile.exams.mapTo(referencedIds) { it.courseId }
    loadedSettings.classReminders.mapTo(referencedIds) { it.courseId }
    var restored = 0
    val courses = profile.courses.mapNotNull { course ->
        val change = byId[course.id]
        if (change == null || course != change.after ||
            (change.before == null && course.id in referencedIds)
        ) return@mapNotNull course
        restored++
        change.before
    }
    if (restored > 0) persistProfileOnly(profile.copy(courses = courses))
    schoolCourseUndo.remove(profile.id)
    return SchoolCourseUndo(restored, changes.size - restored)
}

internal fun TimetableState.editDayMove(baseline: TimetableSnapshot, move: DayMove, cancel: Boolean, dayOff: Boolean): DayMoveIssue? {
    val current = snapshot
    if (current.activeProfileId != baseline.activeProfileId || current.courses != baseline.courses ||
        current.settings != baseline.settings || current.dayMoves != baseline.dayMoves ||
        current.scheduleDateRules != baseline.scheduleDateRules || current.timeSchemes != baseline.timeSchemes ||
        current.locationTimeGroups != baseline.locationTimeGroups
    ) return DayMoveIssue.STALE
    if (!cancel) current.daySchedule.preview(move, dayOff).issue?.let { return it }
    if (cancel && move !in current.dayMoves) return DayMoveIssue.STALE
    val moves = if (cancel) current.dayMoves - move else current.dayMoves + move
    persistProfileOnly(activeProfile.copy(dayMoves = moves))
    return null
}

private fun TimetableState.persistProfileOnly(profile: TimetableProfile, draft: Pair<String, StoredValue>? = null) {
    val profiles = upsertProfile(profile)
    store.saveProfiles(profiles, stampSchema = false, schoolDraft = draft)
    loadedProfiles = profiles
    currentLiveCourseId = null
    pendingNotify = true
}

internal fun TimetableState.recolorCourses(recolored: List<Course>, expectedSnapshot: TimetableSnapshot?): Int {
    if (expectedSnapshot != null) {
        check(snapshot == expectedSnapshot) { "recolor_profile_or_courses_changed" }
        check(!activeProfile.isPartnerImported) { "profile_read_only" }
    }
    val byId = recolored.associateBy { it.id }
    var changed = 0
    val nextCourses = activeProfile.courses.map { current ->
        val updated = byId[current.id] ?: return@map current
        if (updated.color == current.color && updated.textColor == current.textColor) return@map current
        changed++
        current.copy(color = updated.color, textColor = updated.textColor)
    }
    if (changed == 0) return 0

    val week = resolvedCurrentWeek()
    val profile = activeProfile.copy(
        courses = nextCourses,
        settings = loadedSettings,
        currentWeek = week.toLong(),
        lastUsedAt = LocalDateTime.now(),
    )
    val nextProfiles = upsertProfile(profile)
    // 先落盘：失败直接抛，内存与监听者都不动。
    store.saveProfiles(nextProfiles)
    store.saveActiveProfileId(profile.id)
    loadedProfiles = nextProfiles
    loadedActiveProfileId = profile.id
    pendingNotify = true
    return changed
}

/** 按确认时的目标提交，模板扩节与课程、设置和周次在同一事务内落盘。 */
internal fun TimetableState.importCourses(
    baseline: TimetableSnapshot,
    targetId: String,
    draft: TimetableProfile?,
    editedSections: List<SectionTime>?,
    prepare: (TimetableProfile) -> TimetableProfile,
): String? {
    if (baseline.courseImportGeneration != courseImportGeneration) return "import_target_changed"
    val active = activeProfile
    val existing = loadedProfiles.firstOrNull { it.id == targetId }
    val virtual = active.takeIf { it.id == targetId }?.copy(settings = loadedSettings)
    if (draft != null && existing != null) return "import_target_changed"
    val target = draft ?: virtual ?: existing ?: return "import_target_changed"
    if (target.isPartnerImported) return "import_target_changed"
    val profile = prepare(target)
    val original = TimeSchemeLogic.getSchemeById(loadedTimeSchemes, profile.settings.activeTimeSchemeId)
    val baseSections = original?.sections ?: profile.settings.sections
    val requestedSections = editedSections ?: baseSections
    val scheduled = profile.courses.filterNot { it.hasCustomTime }
    val required = scheduled.maxOfOrNull { it.endSection } ?: 0
    val sections = requestedSections.takeIf { it.size >= required }
        ?: buildExpandedSections(requestedSections, required)
    if (sections.size < required) {
        return ServiceMessage.encode("section_count_below_usage", mapOf("requiredMaxSection" to required))
    }
    val now = profile.lastUsedAt
    val profiles = upsertProfile(profile)
    val updatedScheme = original?.takeIf { sections != baseSections }?.let { scheme ->
        if (!isTimeSchemeShared(scheme.id, targetId, profiles)) {
            return@let scheme.copy(sections = sections, updatedAt = now)
        }
        TimeScheme(UUID.randomUUID().toString(), scheme.name + IMPORT_TIME_SCHEME_SUPPLEMENT_SUFFIX, sections, now, now)
    }
    val schemes = updatedScheme?.let { updated ->
        if (updated.id != original.id) return@let loadedTimeSchemes + updated
        loadedTimeSchemes.map { it.takeUnless { it.id == updated.id } ?: updated }
    } ?: loadedTimeSchemes
    val settings = profile.settings.copy(sections = sections, activeTimeSchemeId = updatedScheme?.id ?: original?.id)
    for (course in scheduled) {
        val effective = TimeSchemeLogic.resolveCourseTimeScheme(
            schemes, settings, course, locationTimeGroups = loadedLocationTimeGroups,
        )
        val clock = validSectionClockSpan(effective?.sections, course.startSection, course.endSection)
            ?: validSectionClockSpan(sections, course.startSection, course.endSection)
        if (clock == null) return ServiceMessage.encode(
            "section_count_below_usage", mapOf("requiredMaxSection" to course.endSection),
        )
    }
    val courses = TimeSchemeLogic.syncCoursesWithEffectiveTimeSchemes(
        profile.courses, schemes, settings, loadedLocationTimeGroups, loadedScheduleDateRules,
    )
    val week = WeekCalculator.calendarWeekForDate(now, settings.semesterStartDate, profile.currentWeek.toInt())
    val nextProfiles = profiles.map {
        if (it.id != targetId) return@map it
        profile.copy(settings = settings, courses = courses)
    }
    commitProfilesAndSettings(
        nextProfiles, targetId, settings, week, emptyMap(), schemes.takeIf { updatedScheme != null },
    )
    courseImportGeneration++
    schoolCourseUndo.remove(targetId)
    currentLiveCourseId = null
    return null
}
