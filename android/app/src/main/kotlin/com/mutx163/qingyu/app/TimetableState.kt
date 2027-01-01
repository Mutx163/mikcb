package com.mutx163.qingyu.app

import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.DayMoveSchedule
import com.mutx163.qingyu.core.LocationTimeGroup
import com.mutx163.qingyu.core.ScheduleDateRule
import com.mutx163.qingyu.core.ScheduleItem
import com.mutx163.qingyu.core.TimeScheme
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.core.clampCurrentWeekToSettings
import com.mutx163.qingyu.infra.ReportActionTrail as Trail
import com.mutx163.qingyu.transfer.SchoolCourseChange
import java.time.LocalDateTime

/**
 * 课表数据层的**不可变快照**。宿主拿它渲染，拿不到任何可变引用。
 *
 * `semesterStartEpochDay` 是开学日的**天序**（`LocalDate.toEpochDay()`）而不是毫秒：
 * 开学日是日历日期，毫秒会带上写入方时区（`TimetableSettings.parseSemesterStartDate`
 * 头注释记着「换时区恢复会挪天 → 整学期周次 +1、单双周翻转」的历史事故）。
 */
data class TimetableSnapshot(
    val profiles: List<TimetableProfile> = emptyList(),
    val activeProfileId: String? = null,
    val courses: List<Course> = emptyList(),
    /** 活动档案里的日程条目（`timetable_profiles[].scheduleItems`，冻结格式内嵌）。 */
    val scheduleItems: List<ScheduleItem> = emptyList(),
    /** 作息日期规则（顶层 key `schedule_date_rules`，不属于单个档案）。 */
    val scheduleDateRules: List<ScheduleDateRule> = emptyList(),
    val settings: TimetableSettings = TimetableSettings.defaults(),
    val currentWeek: Int = 1,
    val semesterStartEpochDay: Long? = null,
    val timeSchemes: List<TimeScheme> = emptyList(),
    val activeTimeSchemeId: String? = null,
    /** 地点作息分组（顶层 key `location_time_groups`，不属于单个档案）。 */
    val locationTimeGroups: List<LocationTimeGroup> = emptyList(),
    internal val courseImportGeneration: Long = 0,
) {
    val dayMoves = profiles.firstOrNull { it.id == activeProfileId }?.dayMoves.orEmpty()
    val daySchedule by lazy { DayMoveSchedule(courses, settings, dayMoves, timeSchemes, scheduleDateRules, locationTimeGroups) }
    val scheduledCourses by lazy { daySchedule.resolve() }

    fun scheduledCoursesFor(profile: TimetableProfile) = DayMoveSchedule(
        profile.courses, profile.settings, profile.dayMoves, timeSchemes, scheduleDateRules, locationTimeGroups,
    ).resolve()
}

/** 仓储私有的唯一状态。读写由 TimetableRepository 的对象锁串行化。 */
internal class TimetableState(val store: TimetableStore) {
    var loadedProfiles: List<TimetableProfile> = emptyList()
    var loadedActiveProfileId: String? = null
    var loadedSettings: TimetableSettings = TimetableSettings.defaults()
    var loadedCurrentWeek: Int? = null
    var loadedTimeSchemes: List<TimeScheme> = emptyList()
    var loadedScheduleDateRules: List<ScheduleDateRule> = emptyList()
    var loadedLocationTimeGroups: List<LocationTimeGroup> = emptyList()
    var courseImportGeneration = 0L
    val schoolCourseUndo = mutableMapOf<String, List<SchoolCourseChange>>()

    /** Dart 侧是 provider 的一个内存字段（`_currentLiveCourseId`），不落盘。 */
    var currentLiveCourseId: String? = null
    var pendingNotify = false

    val snapshot: TimetableSnapshot
        get() = TimetableSnapshot(
            profiles = loadedProfiles,
            activeProfileId = activeProfile.id,
            courses = activeProfile.courses,
            scheduleItems = activeProfile.scheduleItems,
            scheduleDateRules = loadedScheduleDateRules,
            settings = loadedSettings,
            currentWeek = resolvedCurrentWeek(),
            semesterStartEpochDay = loadedSettings.semesterStartDate?.toLocalDate()?.toEpochDay(),
            timeSchemes = loadedTimeSchemes,
            activeTimeSchemeId = loadedSettings.activeTimeSchemeId,
            locationTimeGroups = loadedLocationTimeGroups,
            courseImportGeneration = courseImportGeneration,
        )

    fun reload() {
        Trail.action("timetable_reload", phase = "start", result = "observed")
        val profilesResult = store.loadProfiles()
        // 旧 `courses` 通道 bootstrap：只在「盘上还没有可用档案」时组装默认档案
        // （Dart `storage_service.dart:1637-1651`）。幂等标记与「不覆盖已有档案」
        // 由 TimetableStore 保证；这里只把迁移结果并入本次装载视图。
        var profiles = profilesResult.profiles
        if (profiles.isEmpty()) {
            val bootstrap = store.bootstrapLegacyProfileIfNeeded(currentProfilesEmpty = true)
            if (bootstrap.bootstrapped) {
                bootstrap.profile?.let { profiles = listOf(it) }
            }
        }
        loadedProfiles = profiles
        courseImportGeneration++
        schoolCourseUndo.clear()
        val storedActiveId = store.loadActiveProfileId()
        // 悬空 id（指向不存在的档案）回落第一份，避免 activeProfileId 指向空气。
        loadedActiveProfileId = storedActiveId
            ?.takeIf { id -> loadedProfiles.any { it.id == id } }
            ?: loadedProfiles.firstOrNull()?.id
        loadedSettings = store.loadSettings()
        loadedCurrentWeek = store.loadCurrentWeek()
        loadedTimeSchemes = store.loadTimeSchemes().schemes
        loadedScheduleDateRules = store.loadScheduleDateRules()
        loadedLocationTimeGroups = store.loadLocationTimeGroups()
        Trail.action("timetable_reload", phase = "result", result = "loaded")
        // D1：整条档案坏掉时把清洗结果写回（坏记录已由 store.loadProfiles 先留档）。
        // 写回只切除坏记录、其余条目逐字节保留；写入在仓储对象的锁内完成，与 UI 写入串行。
        profilesResult.prunedRawProfiles?.let { pruned ->
            runCatching { store.saveRawProfiles(pruned) }.onFailure {
                Trail.action("timetable_prune", phase = "result", result = "failed")
            }
        }
    }

    /**
     * 当前激活档案。盘上一份都没有时给一份内存默认档案（id 固定），
     * 这样「首启 → 直接加课」这条路径不必先造档案。
     *
     * 注意这里**不能**回头调 [resolvedCurrentWeek]（它会读 [activeProfile] 兜底），
     * 否则两者互递归到栈溢出。
     */
    val activeProfile: TimetableProfile
        get() = loadedProfiles.firstOrNull { it.id == loadedActiveProfileId }
            ?: loadedProfiles.firstOrNull()
            ?: defaultProfile()

    private fun defaultProfile(): TimetableProfile = TimetableProfile(
        id = TimetableRepository.DEFAULT_PROFILE_ID,
        name = TimetableRepository.DEFAULT_PROFILE_NAME,
        currentWeek = clampCurrentWeekToSettings(
            (loadedCurrentWeek ?: 1).toLong(),
            loadedSettings,
        ),
        createdAt = LocalDateTime.now(),
        lastUsedAt = LocalDateTime.now(),
    )

    fun updateActiveProfile(transform: (TimetableProfile) -> TimetableProfile) {
        val next = transform(activeProfile)
        loadedProfiles = upsertProfile(next)
        loadedActiveProfileId = next.id
    }

    fun upsertProfile(profile: TimetableProfile): List<TimetableProfile> {
        val index = loadedProfiles.indexOfFirst { it.id == profile.id }
        if (index < 0) return loadedProfiles + profile
        val mutable = loadedProfiles.toMutableList()
        mutable[index] = profile
        return mutable
    }

    /** 当前周次：顶层 `current_week` 优先，缺失回落活动档案自带的那份，再按学期钳制。 */
    fun resolvedCurrentWeek(): Int {
        val raw = loadedCurrentWeek ?: activeProfile.currentWeek.toInt()
        return clampCurrentWeekToSettings(raw.toLong(), loadedSettings).toInt()
    }
}
