package com.mutx163.qingyu.app

import com.mutx163.qingyu.calendar.ScheduleDateRuleAutoApply
import com.mutx163.qingyu.core.LocationTimeGroup
import com.mutx163.qingyu.core.ScheduleDateRule
import com.mutx163.qingyu.core.ServiceMessage
import com.mutx163.qingyu.core.TimeScheme
import com.mutx163.qingyu.core.TimeSchemeLogic
import com.mutx163.qingyu.core.TimetableProfile

/** 覆盖导入时按新分组重算所有档案的课程钟点。撤销直接还原原分组和原课程。 */
internal fun TimetableState.saveLocationGroups(groups: List<LocationTimeGroup>, resync: Boolean) {
    if (!resync) {
        store.saveLocationTimeGroups(groups)
        loadedLocationTimeGroups = groups
        pendingNotify = true
        return
    }
    val previousGroups = loadedLocationTimeGroups
    val nextProfiles = loadedProfiles.map { profile ->
        profile.copy(
            courses = TimeSchemeLogic.syncCoursesWithEffectiveTimeSchemes(
                source = profile.courses,
                schemes = loadedTimeSchemes,
                settings = profile.settings,
                locationTimeGroups = groups,
                scheduleDateRules = loadedScheduleDateRules,
            ),
        )
    }
    store.saveLocationTimeGroups(groups)
    try {
        if (nextProfiles != loadedProfiles) store.saveProfiles(nextProfiles)
    } catch (error: Throwable) {
        runCatching { store.saveLocationTimeGroups(previousGroups) }.onFailure(error::addSuppressed)
        throw error
    }
    loadedLocationTimeGroups = groups
    loadedProfiles = nextProfiles
    currentLiveCourseId = null
    pendingNotify = true
}

internal fun TimetableState.importSchedule(
    templates: List<TimeScheme>,
    rules: List<ScheduleDateRule>,
    targetId: String?,
    previousSchemeIds: Set<String>,
    allProfiles: Boolean,
    writeRuleState: () -> Unit,
): String? {
    val schemes = loadedTimeSchemes.associateByTo(linkedMapOf()) { it.id }
    for (template in templates) {
        if (template.id in schemes) validateSchemeUsage(template.id, template.sections)?.let { return it }
        schemes[template.id] = template
    }
    val nextSchemes = schemes.values.toList()
    val activeId = activeProfile.id
    val target = targetId?.let { schemes[it] ?: return "time_scheme_not_found" }
    // 空档和解绑只收回上次的组合，保留其他课表手选的方案。
    fun affected(profile: TimetableProfile) = allProfiles || profile.id == activeId ||
        profile.settings.activeTimeSchemeId in previousSchemeIds
    val profiles = loadedProfiles.ifEmpty { listOf(activeProfile) }
    val required = profiles.filter(::affected).maxOf { it.courses.maxOfOrNull { course -> course.endSection } ?: 0 }
    if (target != null && required > target.sectionCount) {
        return ServiceMessage.encode("section_count_below_usage", linkedMapOf("requiredMaxSection" to required))
    }
    val nextProfiles = profiles.map { profile ->
        if (target != null && affected(profile)) {
            return@map ScheduleDateRuleAutoApply.applyToProfile(profile, target, nextSchemes, loadedLocationTimeGroups, rules)
        }
        if (templates.isEmpty()) return@map profile
        // 手选方案保持不变，课程自己的模板和地点分组仍可能引用本次更新的时段。
        val settings = templates.firstOrNull { it.id == profile.settings.activeTimeSchemeId }
            ?.let { profile.settings.copy(sections = it.sections) } ?: profile.settings
        profile.copy(settings = settings, courses = TimeSchemeLogic.syncCoursesWithEffectiveTimeSchemes(
            profile.courses, nextSchemes, settings, loadedLocationTimeGroups, rules,
        ))
    }
    val active = nextProfiles.first { it.id == activeId }
    store.runRestoreTransaction {
        store.saveTimeSchemes(nextSchemes)
        store.saveProfiles(nextProfiles)
        store.saveActiveProfileId(activeId)
        store.saveSettings(active.settings)
        store.saveScheduleDateRules(rules)
        writeRuleState()
    }
    loadedTimeSchemes = nextSchemes
    loadedProfiles = nextProfiles
    loadedActiveProfileId = activeId
    loadedSettings = active.settings
    loadedScheduleDateRules = rules
    currentLiveCourseId = null
    pendingNotify = true
    return null
}

/** 仅用于统计引用和拦截删除。教务区间还引用到期时要恢复的基础作息。 */
internal fun TimetableState.timeSchemeRuleReferences(rules: List<ScheduleDateRule>): List<ScheduleDateRule> {
    val baseId = store.rawJson(TimetableStore.KEY_WAREHOUSE_COMBO_BASE_SCHEME_ID) ?: return rules
    val importedIds = store.rawJson(TimetableStore.KEY_WAREHOUSE_COMBO_RULE_IDS)?.split(',') ?: return rules
    val baseReferences = rules.filter { it.id in importedIds && it.timeSchemeId != baseId }
    return rules + baseReferences.map { it.copy(timeSchemeId = baseId) }
}
