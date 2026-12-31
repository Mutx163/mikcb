package com.mutx163.qingyu.pages.time_scheme

import com.mutx163.qingyu.core.LocationTimeGroup
import com.mutx163.qingyu.core.ScheduleDateRule
import com.mutx163.qingyu.core.TimeScheme
import com.mutx163.qingyu.core.TimeSchemeLogic
import com.mutx163.qingyu.core.TimetableProfile

/**
 * 把仓储里的原始数据装配成 [TimeSchemeUsageIndex]（纯函数、无状态）。
 *
 * ## 为什么单独一个工厂，而不是让页面自己去查
 *
 * 引用关系有三处不同来源（课表级绑定、课程级覆盖、地点关键词匹配、日期规则、地点分组），
 * 每一处的口径都不同，而且**差一条就会让删除拦截失效**。集中在这里做一次，页面与
 * 模型层就只需要一个纯数据入参；也让这些口径能在 JVM 单测里逐条钉住。
 *
 * ## 口径（逐条对 `time_scheme_management_screen.dart:981-1007` + `domain/time_scheme_logic.dart`）
 *
 * | 段 | 来源 | 说明 |
 * |---|---|---|
 * | [TimeSchemeUsageIndex.directProfiles] | `profiles.filter { settings.activeTimeSchemeId == id }` | 课表级直接绑定 |
 * | [TimeSchemeUsageIndex.overrideCourses] | `getCourseUsages` 里 `usesOverride` | 课程手动指定的副模板 |
 * | [TimeSchemeUsageIndex.locationCourses] | `getCourseUsages` 里 `usesLocationMatch` | 按上课地点自动匹配 |
 * | [TimeSchemeUsageIndex.followMainCourses] | `getCourseUsages` 里其余 | 跟着课表主模板走 |
 * | [TimeSchemeUsageIndex.locationGroups] | `locationGroups.filter { timeSchemeId == id }` | **停用的也算**（重新启用会复活该模板），与 [TimeSchemeLogic] 同口径 |
 * | [TimeSchemeUsageIndex.dateRules] | `dateRules.filter { timeSchemeId == id }` | 日期规则绑定 |
 *
 * 「键只填非空」「缺键与空表等价」：不塞大量空列表，模型层 [TimeSchemeUsageIndex]
 * 的取用一律走 `orEmpty()`。
 */
object TimeSchemeUsageIndexFactory {

    fun build(
        schemes: List<TimeScheme>,
        profiles: List<TimetableProfile>,
        locationGroups: List<LocationTimeGroup>,
        dateRules: List<ScheduleDateRule>,
    ): TimeSchemeUsageIndex {
        val directProfiles = LinkedHashMap<String, List<TimeSchemeProfileRef>>()
        for (profile in profiles) {
            val schemeId = profile.settings.activeTimeSchemeId ?: continue
            if (schemeId.isBlank()) continue
            directProfiles[schemeId] = directProfiles[schemeId].orEmpty() +
                TimeSchemeProfileRef(id = profile.id, name = profile.name)
        }

        val overrideCourses = linkedMapOf<String, MutableList<TimeSchemeCourseRef>>()
        val locationCourses = linkedMapOf<String, MutableList<TimeSchemeCourseRef>>()
        val followMainCourses = linkedMapOf<String, MutableList<TimeSchemeCourseRef>>()
        val ordered = linkedMapOf<String, MutableList<TimeSchemeCourseRef>>()

        for (scheme in schemes) {
            // 副本可以沿用课程 ID 和课表名，取引用时就保留所属档案。
            for (profile in profiles) {
                val usages = TimeSchemeLogic.getCourseUsages(
                    profiles = listOf(profile),
                    schemeId = scheme.id,
                    schemes = schemes,
                    locationTimeGroups = locationGroups,
                )
                for (usage in usages) {
                    val ref = TimeSchemeCourseRef(
                        profileId = profile.id,
                        profileName = usage.profileName,
                        courseId = usage.course.id,
                        courseName = usage.course.name,
                        dayOfWeek = usage.course.dayOfWeek,
                        startSection = usage.course.startSection,
                        endSection = usage.course.endSection,
                    )
                    ordered.getOrPut(scheme.id) { mutableListOf() }.add(ref)
                    if (usage.usesOverride) {
                        overrideCourses.getOrPut(scheme.id) { mutableListOf() }.add(ref)
                        continue
                    }
                    if (usage.usesLocationMatch) {
                        locationCourses.getOrPut(scheme.id) { mutableListOf() }.add(ref)
                        continue
                    }
                    followMainCourses.getOrPut(scheme.id) { mutableListOf() }.add(ref)
                }
            }
        }

        val locationGroupRefs = LinkedHashMap<String, List<TimeSchemeNameRef>>()
        for (group in locationGroups) {
            if (group.timeSchemeId.isBlank()) continue
            locationGroupRefs[group.timeSchemeId] = locationGroupRefs[group.timeSchemeId].orEmpty() +
                TimeSchemeNameRef(id = group.id, name = group.name)
        }

        val dateRuleRefs = LinkedHashMap<String, List<TimeSchemeNameRef>>()
        for (rule in dateRules) {
            if (rule.timeSchemeId.isBlank()) continue
            dateRuleRefs[rule.timeSchemeId] = dateRuleRefs[rule.timeSchemeId].orEmpty() +
                TimeSchemeNameRef(id = rule.id, name = rule.name)
        }

        return TimeSchemeUsageIndex(
            directProfiles = directProfiles,
            followMainCourses = followMainCourses,
            overrideCourses = overrideCourses,
            locationCourses = locationCourses,
            locationGroups = locationGroupRefs,
            dateRules = dateRuleRefs,
            orderedCourseRefs = ordered,
        )
    }
}
