package com.mutx163.qingyu.app

import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.CourseTask
import com.mutx163.qingyu.core.DayMove
import com.mutx163.qingyu.core.Exam
import com.mutx163.qingyu.core.LocationTimeGroup
import com.mutx163.qingyu.core.ScheduleDateRule
import com.mutx163.qingyu.core.TimeScheme
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.core.clampCurrentWeekToSettings
import java.time.LocalDateTime

internal fun TimetableState.activateProfile(profileId: String): Boolean {
    if (loadedProfiles.none { it.id == profileId }) return false
    if (profileId == activeProfile.id) return false
    store.saveActiveProfileId(profileId)
    loadedActiveProfileId = profileId
    courseImportGeneration++
    pendingNotify = true
    return true
}

internal fun TimetableState.saveActiveContent(
    courses: List<Course>,
    tasks: List<CourseTask>,
    exams: List<Exam>,
    dayMoves: List<DayMove>?,
) {
    val current = activeProfile
    val next = current.copy(courses = courses, tasks = tasks, exams = exams, dayMoves = dayMoves ?: current.dayMoves)
    val nextProfiles = upsertProfile(next)
    // 先落盘：失败则内存与监听者都不动。
    store.saveProfiles(nextProfiles)
    store.saveActiveProfileId(next.id)
    loadedProfiles = nextProfiles
    loadedActiveProfileId = next.id
    courseImportGeneration++
    schoolCourseUndo.remove(next.id)
    pendingNotify = true
}

internal fun TimetableState.saveRestoredProfiles(
    profiles: List<TimetableProfile>,
    activeProfileId: String?,
    preferredEmbeddedSettings: Map<String, Map<String, Any?>>,
) {
    // 先落盘：失败则内存与监听者都不动。
    store.saveProfiles(profiles, preferredEmbeddedSettings)
    store.saveActiveProfileId(activeProfileId)
    loadedProfiles = profiles
    courseImportGeneration++
    schoolCourseUndo.clear()
    loadedActiveProfileId = activeProfileId
    pendingNotify = true
}

internal fun TimetableState.commitProfilesAndSettings(
    profiles: List<TimetableProfile>,
    activeProfileId: String?,
    settings: TimetableSettings,
    currentWeek: Int?,
    preferredEmbeddedSettings: Map<String, Map<String, *>>,
    timeSchemes: List<TimeScheme>? = null,
) {
    // 周次非空：先把新设置下的钳制结果同步进活动档案（Dart `_persistActiveProfileState`
    // 的一致性口径），再与其余 key 一起落盘。悬空 id 回落第一份，与 [reload] 读侧一致。
    val clampedWeek = currentWeek
        ?.let { clampCurrentWeekToSettings(it.toLong(), settings).toInt() }
    val nextProfiles = clampedWeek?.let { week ->
        val targetId = activeProfileId
            ?.takeIf { id -> profiles.any { it.id == id } }
            ?: profiles.firstOrNull()?.id
        profiles.map { profile ->
            if (profile.id != targetId) return@map profile
            profile.copy(currentWeek = week.toLong())
        }
    } ?: profiles
    store.runRestoreTransaction {
        // 先从切换前的活动档初始化本机偏好，避免旧档的镜像成为全局设置。
        if (activeProfileId != loadedActiveProfileId) store.loadSettingsJson()
        if (timeSchemes != null) store.saveTimeSchemes(timeSchemes)
        store.saveProfiles(nextProfiles, preferredEmbeddedSettings)
        store.saveActiveProfileId(activeProfileId)
        store.saveSettings(settings)
        if (clampedWeek != null) store.saveCurrentWeek(clampedWeek)
    }
    if (activeProfileId != activeProfile.id) courseImportGeneration++
    if (timeSchemes != null) loadedTimeSchemes = timeSchemes
    loadedSettings = settings
    loadedProfiles = nextProfiles
    loadedActiveProfileId = activeProfileId
    if (clampedWeek != null) loadedCurrentWeek = clampedWeek
    pendingNotify = true
}

internal fun TimetableState.restoreSnapshot(
    profiles: List<TimetableProfile>,
    activeProfileId: String?,
    timeSchemes: List<TimeScheme>,
    scheduleDateRules: List<ScheduleDateRule>,
    locationTimeGroups: List<LocationTimeGroup>,
    settings: TimetableSettings?,
    preferredEmbeddedSettings: Map<String, Map<String, Any?>>,
    scheduleRuleState: Map<String, String?>,
) {
    require(profiles.isNotEmpty()) { "restore snapshot must contain at least one profile" }
    val resolvedActiveId = activeProfileId
        ?.takeIf { id -> profiles.any { it.id == id } }
        ?: profiles.first().id
    val active = profiles.first { it.id == resolvedActiveId }
    val restoredSettings = settings ?: active.settings
    val restoredWeek = clampCurrentWeekToSettings(active.currentWeek, restoredSettings).toInt()

    // 先落盘：全部成功后才改内存，失败时界面保持旧状态。
    // 多 key 一次提交（2026-11-05 数据安全修复）：这七笔此前是逐 key 直写，中途
    // 一笔抛错会把磁盘留在半新半旧（如 profiles 新、settings 旧），内存却保持旧值
    // ——盘上状态从此对不上任何一致性口径。现在按快照回滚已写键再上抛。
    store.runRestoreTransaction {
        // 覆盖档案前先从旧档案初始化本机全局偏好，避免改用备份里的主题和语言。
        store.loadSettingsJson()
        store.saveProfiles(profiles, preferredEmbeddedSettings)
        store.saveActiveProfileId(resolvedActiveId)
        store.saveSettings(restoredSettings)
        store.saveCurrentWeek(restoredWeek)
        store.saveTimeSchemes(timeSchemes)
        store.saveScheduleDateRules(scheduleDateRules)
        store.saveScheduleRuleState(scheduleRuleState)
        store.saveLocationTimeGroups(locationTimeGroups)
    }

    loadedProfiles = profiles
    loadedActiveProfileId = resolvedActiveId
    courseImportGeneration++
    schoolCourseUndo.clear()
    loadedSettings = restoredSettings
    loadedCurrentWeek = restoredWeek
    loadedTimeSchemes = timeSchemes
    loadedScheduleDateRules = scheduleDateRules
    loadedLocationTimeGroups = locationTimeGroups
    currentLiveCourseId = null
    pendingNotify = true
}

internal fun TimetableState.changeWeek(week: Int, lastUsedAt: LocalDateTime) {
    val clamped = clampCurrentWeekToSettings(week.toLong(), loadedSettings).toInt()
    persistProfileWeek(clamped, lastUsedAt, persistSettings = false)
    currentLiveCourseId = null
    pendingNotify = true
}

/** 切周和课程服务写回会刷新使用时间，撤销保留原值。 */
internal fun TimetableState.persistProfileWeek(
    week: Int,
    lastUsedAt: LocalDateTime,
    persistSettings: Boolean = true,
) {
    val profile = activeProfile.copy(
        settings = loadedSettings,
        currentWeek = week.toLong(),
        lastUsedAt = lastUsedAt,
    )
    val nextProfiles = upsertProfile(profile)
    store.saveProfiles(nextProfiles)
    store.saveActiveProfileId(profile.id)
    if (persistSettings) store.saveSettings(loadedSettings)
    store.saveCurrentWeek(week)
    loadedProfiles = nextProfiles
    loadedActiveProfileId = profile.id
    loadedCurrentWeek = week
}
