package com.mutx163.qingyu.app

import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.core.ServiceMessage
import com.mutx163.qingyu.core.TimeScheme
import com.mutx163.qingyu.core.TimeSchemeCourseUsageReference
import com.mutx163.qingyu.core.TimeSchemeLogic
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.core.validateSectionTimes
import java.time.LocalDateTime
import java.util.UUID

internal fun TimetableState.createTimeScheme(
    name: String,
    sections: List<SectionTime>?,
    applyToActiveProfile: Boolean,
): TimeScheme {
    val now = LocalDateTime.now()
    val scheme = TimeScheme(
        id = UUID.randomUUID().toString(),
        name = name.trim(),
        sections = (sections ?: activeTimeScheme()?.sections ?: loadedSettings.sections).toList(),
        createdAt = now,
        updatedAt = now,
    )
    val next = loadedTimeSchemes + scheme
    if (applyToActiveProfile) {
        applyTimeScheme(scheme.id, next)?.let { throw IllegalArgumentException(it) }
        return scheme
    }
    saveSchemes(next)
    return scheme
}

internal fun TimetableState.saveSchemes(schemes: List<TimeScheme>) {
    store.saveTimeSchemes(schemes)
    loadedTimeSchemes = schemes
    pendingNotify = true
}

internal fun TimetableState.renameTimeScheme(schemeId: String, name: String): TimeScheme? {
    val index = loadedTimeSchemes.indexOfFirst { it.id == schemeId }
    if (index < 0) return null
    val updated = loadedTimeSchemes[index].copy(name = name.trim(), updatedAt = LocalDateTime.now())
    val next = loadedTimeSchemes.toMutableList().also { it[index] = updated }
    saveSchemes(next)
    return updated
}

internal fun TimetableState.validateSchemeUsage(
    schemeId: String,
    sections: List<SectionTime>,
    profiles: List<TimetableProfile> = loadedProfiles,
): String? {
    val clockUsage = TimeSchemeLogic.maxSectionUsage(
        profiles = profiles,
        schemeId = schemeId,
        schemes = loadedTimeSchemes,
        locationTimeGroups = loadedLocationTimeGroups,
    )
    // 主模板决定周视图行数，使用其他模板取钟点的课也要占行。
    val rowUsages = profiles.mapNotNull { profile ->
        val settings = loadedSettings.takeIf { profile.id == loadedActiveProfileId } ?: profile.settings
        if (settings.activeTimeSchemeId != schemeId) return@mapNotNull null
        val last = profile.courses.maxByOrNull { it.endSection } ?: return@mapNotNull null
        TimeSchemeCourseUsageReference(profile.name, last, usesOverride = false)
    }
    val usage = (listOfNotNull(clockUsage) + rowUsages).maxByOrNull { it.course.endSection } ?: return null
    if (sections.size >= usage.course.endSection) return null
    return ServiceMessage.encode(
        "section_count_below_usage_detail",
        linkedMapOf(
            "requiredMaxSection" to usage.course.endSection,
            "profileName" to usage.profileName,
            "courseName" to usage.course.name,
            "dayOfWeek" to usage.course.dayOfWeek,
            "startSection" to usage.course.startSection,
            "endSection" to usage.course.endSection,
            "usageType" to if (usage.usesOverride) "usage_type_override" else "usage_type_profile",
        ),
    )
}

internal fun TimetableState.editTimeScheme(
    schemeId: String,
    name: String,
    sections: List<SectionTime>,
    confirmedShared: TimetableSnapshot? = null,
    forImport: Boolean = false,
): TimeSchemeImportUpdate {
    validateSectionTimes(sections)?.let { return TimeSchemeImportUpdate.Rejected(it) }
    val index = loadedTimeSchemes.indexOfFirst { it.id == schemeId }
    if (index < 0) return TimeSchemeImportUpdate.Rejected("time_scheme_not_found")
    if (confirmedShared != null && confirmedShared != snapshot) {
        return TimeSchemeImportUpdate.Rejected("time_scheme_usage_changed")
    }
    val current = loadedSettings.activeTimeSchemeId == schemeId
    if (forImport && !current) return TimeSchemeImportUpdate.Rejected("time_scheme_usage_changed")

    val shared = confirmedShared == null && isTimeSchemeShared(schemeId, activeProfile.id, loadedProfiles)
    val original = loadedTimeSchemes[index]
    if (shared && original.name == name.trim() && original.sections == sections) {
        return TimeSchemeImportUpdate.Applied(createdSchemeId = null)
    }
    if (shared && !current) return TimeSchemeImportUpdate.Rejected("time_scheme_usage_changed")
    val affected = loadedProfiles.takeUnless { shared } ?: listOf(activeProfile)
    validateSchemeUsage(schemeId, sections, affected)?.let { return TimeSchemeImportUpdate.Rejected(it) }

    val now = LocalDateTime.now()
    val nextSchemes = loadedTimeSchemes.toMutableList()
    val updated = when (shared) {
        true -> {
            val suffix = IMPORT_TIME_SCHEME_SUPPLEMENT_SUFFIX.takeIf { forImport }.orEmpty()
            val copy = TimeScheme(UUID.randomUUID().toString(), name.trim() + suffix, sections.toList(), now, now)
            nextSchemes.add(copy)
            copy
        }
        false -> original.copy(name = name.trim(), sections = sections.toList(), updatedAt = now)
            .also { nextSchemes[index] = it }
    }

    val nextProfiles = loadedProfiles.map { profile ->
        if (shared && profile.id != loadedActiveProfileId) return@map profile
        val settings = loadedSettings.takeIf { profile.id == loadedActiveProfileId } ?: profile.settings
        val normalized = settings.takeUnless { it.activeTimeSchemeId == schemeId }
            ?: settings.copy(activeTimeSchemeId = updated.id, sections = updated.sections)
        val courses = profile.courses.map courseLoop@{ course ->
            val effective = TimeSchemeLogic.resolveCourseTimeScheme(
                nextSchemes, normalized, course, locationTimeGroups = loadedLocationTimeGroups,
            )
            if (effective?.id != updated.id) return@courseLoop course
            TimeSchemeLogic.syncCourseWithEffectiveTimeScheme(
                course, nextSchemes, normalized, loadedLocationTimeGroups, loadedScheduleDateRules,
            )
        }
        profile.copy(courses = courses, settings = normalized)
    }
    val nextSettings = loadedSettings.takeUnless { current }
        ?: loadedSettings.copy(activeTimeSchemeId = updated.id, sections = updated.sections)

    store.runRestoreTransaction {
        store.saveTimeSchemes(nextSchemes)
        store.saveProfiles(nextProfiles)
        if (nextSettings != loadedSettings) store.saveSettings(nextSettings)
    }

    loadedTimeSchemes = nextSchemes
    loadedProfiles = nextProfiles
    loadedSettings = nextSettings
    currentLiveCourseId = null
    pendingNotify = true
    return TimeSchemeImportUpdate.Applied(createdSchemeId = updated.id.takeIf { shared })
}

internal fun TimetableState.applyTimeScheme(schemeId: String, schemes: List<TimeScheme> = loadedTimeSchemes): String? {
    val scheme = schemes.firstOrNull { it.id == schemeId } ?: return "time_scheme_not_found"
    val requiredMaxSection = activeProfile.courses.maxOfOrNull { it.endSection } ?: 0
    if (requiredMaxSection > scheme.sections.size) {
        return ServiceMessage.encode(
            "section_count_below_usage",
            linkedMapOf("requiredMaxSection" to requiredMaxSection),
        )
    }
    val nextSettings = loadedSettings.copy(
        activeTimeSchemeId = scheme.id,
        sections = scheme.sections,
    )
    val nextCourses = TimeSchemeLogic.syncCoursesWithEffectiveTimeSchemes(
        source = activeProfile.courses,
        schemes = schemes,
        settings = nextSettings,
        locationTimeGroups = loadedLocationTimeGroups,
        scheduleDateRules = loadedScheduleDateRules,
    )
    persistActiveProfileContent(nextCourses, nextSettings, schemes)
    return null
}

/** 只排除目标档的主模板绑定，保留课程指定、地点和日期规则的引用。 */
internal fun TimetableState.isTimeSchemeShared(schemeId: String, targetId: String, profiles: List<TimetableProfile>): Boolean =
    TimeSchemeLogic.isSchemeInUse(
        profiles = profiles.map { profile ->
            if (profile.id != targetId) return@map profile
            profile.copy(settings = profile.settings.copy(activeTimeSchemeId = null))
        },
        schemeId = schemeId,
        schemes = loadedTimeSchemes,
        locationTimeGroups = loadedLocationTimeGroups,
        scheduleDateRules = timeSchemeRuleReferences(loadedScheduleDateRules),
    )

internal fun TimetableState.deleteTimeScheme(schemeId: String): Boolean {
    if (TimeSchemeLogic.isSchemeInUse(
            profiles = loadedProfiles,
            schemeId = schemeId,
            locationTimeGroups = loadedLocationTimeGroups,
            schemes = loadedTimeSchemes,
            scheduleDateRules = timeSchemeRuleReferences(loadedScheduleDateRules),
        )
    ) {
        return false
    }
    val index = loadedTimeSchemes.indexOfFirst { it.id == schemeId }
    if (index < 0) return false
    val next = loadedTimeSchemes.toMutableList().also { it.removeAt(index) }
    saveSchemes(next)
    return true
}

private fun TimetableState.activeTimeScheme(): TimeScheme? =
    loadedTimeSchemes.firstOrNull { it.id == loadedSettings.activeTimeSchemeId }

private fun TimetableState.persistActiveProfileContent(
    courses: List<Course>,
    settings: TimetableSettings,
    schemes: List<TimeScheme>,
) {
    val week = resolvedCurrentWeek()
    val profile = activeProfile.copy(
        courses = courses,
        settings = settings,
        currentWeek = week.toLong(),
        lastUsedAt = LocalDateTime.now(),
    )
    val nextProfiles = upsertProfile(profile)
    store.runRestoreTransaction {
        if (schemes !== loadedTimeSchemes) store.saveTimeSchemes(schemes)
        store.saveProfiles(nextProfiles)
        store.saveActiveProfileId(profile.id)
        store.saveSettings(settings)
        store.saveCurrentWeek(week)
    }
    loadedTimeSchemes = schemes
    loadedProfiles = nextProfiles
    loadedActiveProfileId = profile.id
    loadedSettings = settings
    loadedCurrentWeek = week
    currentLiveCourseId = null
    pendingNotify = true
}
