package com.mutx163.qingyu.app

import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.CourseTask
import com.mutx163.qingyu.core.DayMove
import com.mutx163.qingyu.core.DayMoveIssue
import com.mutx163.qingyu.core.EventPrivacy
import com.mutx163.qingyu.core.EventSink
import com.mutx163.qingyu.core.EventSinks
import com.mutx163.qingyu.core.Exam
import com.mutx163.qingyu.core.LocationTimeGroup
import com.mutx163.qingyu.core.ScheduleDateRule
import com.mutx163.qingyu.core.ScheduleItem
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.core.TimeScheme
import com.mutx163.qingyu.core.TimeSchemeLogic
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.course.TimetableCoursePort
import com.mutx163.qingyu.course.TimetableCourseService
import com.mutx163.qingyu.infra.ReportActionTrail as Trail
import com.mutx163.qingyu.sync.isLiveTestingFixtureCourseId
import com.mutx163.qingyu.transfer.SchoolCourseApply
import com.mutx163.qingyu.transfer.SchoolCourseUndo
import com.mutx163.qingyu.transfer.SchoolCourseUpdate
import java.time.LocalDateTime
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 导入扩节时给「共享模板副本」加的名字后缀。
 *
 * 逐字对齐发布版 `importSupplementNameSuffix = '（导入补齐）'`
 *（`lib/providers/timetable/import_export_service.dart:10`）。它同时是恢复点识别
 *「本次导入自己造的模板」的判据（`import_time_scheme_restore_point.dart:66-67`），
 * 改字面量要连同清理判据一起改。
 *
 * ## 为什么保持硬编码中文、不走 ArbText
 *
 * 这个串会**持久化成模板名**并显示在时间模板列表里（用户可见）；发布版同样硬编码，
 * 且用户盘上可能已有同名模板。改成 `ArbText` 会随语言变化，与发布版、与已存名字都不一致，
 * 所以按发布版保持常量，并在 CJK 门禁基线登记（`cjk-literal-baseline-main.txt`，
 * 理由写在那条注释里）。将来要收进 i18n 时，需新增 ARB 键并同步六语言 + ArbCatalog。
 */
const val IMPORT_TIME_SCHEME_SUPPLEMENT_SUFFIX: String = "（导入补齐）"

/**
 * [TimetableRepository.updateTimeSchemeForImport] 的结果。
 *
 * 与 [TimetableRepository.updateTimeScheme]「成功 null / 失败 service message 码」的
 * 返回形状不同，是因为导入侧还要知道**本次有没有新建副本**：失败回滚时要把它删掉，
 * 否则用户反复取消导入会攒出一堆没有引用的「（导入补齐）」模板（发布版恢复点为此
 * 专门记了 schemeIds，见 `import_time_scheme_restore_point.dart:38-68`）。
 */
sealed interface TimeSchemeImportUpdate {
    /**
     * 已应用。[createdSchemeId] 非空 = 本次为共享模板新建了副本、当前课表已改绑到副本；
     * 为空 = 原地改了模板（只有当前课表在用）。
     */
    data class Applied(val createdSchemeId: String?) : TimeSchemeImportUpdate

    /** 被拒绝：service message 码，口径同 [TimetableRepository.updateTimeScheme]。 */
    data class Rejected(val serviceMessage: String) : TimeSchemeImportUpdate
}

/**
 * 仓储对象锁串行化快照和写入口。只有仓储持有 [TimetableState]，业务写入共用这份状态。
 * 课程和日程服务经 port 修改内存，再显式调用 [persistActiveProfileState] 落盘。
 * [observe] 只接收后续变更。锁内的通知合并，退出写入口后才回调监听者。
 */
class TimetableRepository(
    private val store: TimetableStore,
    /**
     * 埋点出口（2026-11-03 接通；此前是空实现）。默认汇入进程级内存环形缓冲
     * [EventSinks.shared]（不联网、不落盘）。替换实现时注入即可；参数在
     * [logEvent] 入口先过 [EventPrivacy.sanitize] 隐私闸门，任何实现拿到的都是干净参数。
     */
    private val eventSink: EventSink = EventSinks.shared,
) : TimetableCoursePort, TimetableScheduleItemPort {
    private val state = TimetableState(store)
    private val listeners = CopyOnWriteArrayList<(TimetableSnapshot) -> Unit>()

    init {
        reload()
    }

    private inline fun <T> write(block: () -> T): T {
        val result = synchronized(this, block)
        drainPendingNotify()
        return result
    }

    /** 从盘上重新装载（[initialize] 与构造共用）。 */
    @Synchronized
    fun reload() = state.reload()

    val snapshot: TimetableSnapshot
        @Synchronized get() = state.snapshot

    /** 订阅变更；返回的 [AutoCloseable] 用于退订。**订阅时不立刻回调**（见类注释）。 */
    fun observe(listener: (TimetableSnapshot) -> Unit): AutoCloseable {
        listeners.add(listener)
        return AutoCloseable { listeners.remove(listener) }
    }

    /** 盘上档案的解析结果（含「只是条目级损坏」信号，供宿主决定是否提示用户）。 */
    fun loadProfilesResult(): TimetableStore.ProfilesLoadResult = store.loadProfiles()

    /**
     * 读盘上原始串（只读；语义见 [TimetableStore.rawJson]）。
     *
     * 只给「删档案后回收独占用图」的引用扫描用——本层不认识壁纸键，也不做可用性判断。
     */
    fun rawStoredJson(key: String): String? = store.rawJson(key)

    /**
     * 盘上每份档案**内嵌**的完整 `settings`（id → 键值表，只读）。
     *
     * 云备份写快照要用：`TimetableProfile.settings` 只带 core 4 键，整份 250+ 键
     * 设置只存在于磁盘档案里（见 [TimetableStore.embeddedSettingsById]）。
     */
    fun embeddedSettingsById(): Map<String, Map<String, Any?>> = store.embeddedSettingsById()

    fun commitAgentProfile(baseline: TimetableSnapshot, profile: TimetableProfile, operationId: String,
        encryptedReceipt: String, settingsPatch: Map<String, String> = emptyMap(),
        dateRules: List<ScheduleDateRule>? = null, locationGroups: List<LocationTimeGroup>? = null,
        affectedProfiles: List<TimetableProfile>? = null, dateRuleSignature: String? = null): Boolean {
        write {
            if (store.rawJson("ai_operation:$operationId") != null) return true
            if (baseline != snapshot || profile.id != state.activeProfile.id || profile.isPartnerImported) return false
            if (affectedProfiles != null && (affectedProfiles.size != state.loadedProfiles.size ||
                affectedProfiles.map { it.id }.toSet() != state.loadedProfiles.map { it.id }.toSet() ||
                affectedProfiles.firstOrNull { it.id == profile.id } != profile)) return false
            val profiles = (affectedProfiles ?: state.upsertProfile(profile)).map { target ->
                if (dateRules == null && locationGroups == null) return@map target
                target.copy(courses = TimeSchemeLogic.syncCoursesWithEffectiveTimeSchemes(target.courses,
                    state.loadedTimeSchemes, target.settings, locationGroups ?: state.loadedLocationTimeGroups, dateRules ?: state.loadedScheduleDateRules))
            }
            if (state.loadedProfiles.any { original -> original.isPartnerImported && profiles.first { it.id == original.id } != original }) return false
            store.saveAgentProfile(profiles, profile, operationId, encryptedReceipt, settingsPatch, dateRules, locationGroups, dateRuleSignature)
            state.loadedProfiles = profiles
            state.loadedSettings = profile.settings
            state.loadedCurrentWeek = profile.currentWeek.toInt()
            dateRules?.let { state.loadedScheduleDateRules = it }
            locationGroups?.let { state.loadedLocationTimeGroups = it }
            state.courseImportGeneration++
            state.currentLiveCourseId = null
            state.pendingNotify = true
        }
        syncExamReminders()
        return true
    }

    // ---------- 课程与调课 ----------

    @Synchronized
    internal fun canUndoSchoolCourseUpdate(): Boolean = state.activeProfile.id in state.schoolCourseUndo

    internal fun applySchoolCourseUpdate(
        update: SchoolCourseUpdate,
        selected: Set<Int>,
        draftWrite: ((SchoolCourseUpdate) -> Pair<String, StoredValue>?)? = null,
    ): SchoolCourseApply = write {
        state.applySchoolChanges(update, selected, draftWrite)
    }

    internal fun undoSchoolCourseUpdate(): SchoolCourseUndo = write {
        state.undoSchoolChanges()
    }

    fun changeDayMove(baseline: TimetableSnapshot, move: DayMove, cancel: Boolean, dayOff: Boolean): DayMoveIssue? = write {
        state.editDayMove(baseline, move, cancel, dayOff)
    }

    fun addCourse(course: Course) = write {
        TimetableCourseService.add(this, course)
    }

    fun updateCourse(course: Course, previousSharedName: String? = null) = write {
        TimetableCourseService.update(this, course, previousSharedName)
    }

    fun deleteCourse(courseId: String) = write {
        TimetableCourseService.delete(this, courseId)
    }

    /** 按 id 仅更新颜色，整批一次写回。有变化时返回实际改色数量。 */
    fun applyCourseRecolors(recolored: List<Course>, expectedSnapshot: TimetableSnapshot? = null): Int = write {
        state.recolorCourses(recolored, expectedSnapshot)
    }

    /** 确认写入前固定目标，档案、作息、校历和激活状态一次提交。 */
    internal fun commitCourseImport(
        baseline: TimetableSnapshot,
        targetId: String,
        draft: TimetableProfile?,
        editedSections: List<SectionTime>?,
        prepare: (TimetableProfile) -> TimetableProfile,
        onCommitted: () -> Unit,
    ): String? {
        synchronized(this) {
            state.importCourses(baseline, targetId, draft, editedSections, prepare)?.let { return it }
        }
        onCommitted()
        drainPendingNotify()
        syncExamReminders()
        return null
    }

    // ---------- 设置 ----------

    /** 更新设置：落盘（合并写）后通知。 */
    fun updateSettings(settings: TimetableSettings) = write {
        state.saveSettings(settings)
    }

    /**
     * 盘上 `timetable_settings` 的**原始 JSON 文档**（只读）。
     *
     * [TimetableSettings] 只是时间/周次五键的投影，Dart 侧那份是 250+ 键。局域网
     * 导入要整份写回、差异要比原文、撤销要能判断「导入后用户改过没有」，都需要它。
     */
    @Synchronized
    fun settingsJson(): Map<String, Any?> = store.loadSettingsJson()

    /**
     * 盘上**激活档案内嵌** `settings` 的原始 JSON；盘上还没有档案 → null。
     *
     * 桌面小组件读的是档案里那份（`TimetableStore.saveSettingsPatchToActiveProfile`
     * 的类注释），撤销与失败补偿要靠它把镜像也还原。
     */
    @Synchronized
    fun activeProfileSettingsJson(): Map<String, Any?>? = state.activeProfileSettingsJson()

    /** 合并写整机设置、活动档案内嵌设置和顶层镜像，失败时差量补偿。 */
    fun updateSettingsPatch(patch: Map<String, Any?>) = write {
        state.applySettingsPatch(patch)
    }

    /** 在同一次锁定内读取、区分整机与档案设置、写回并核对。 */
    fun updateSettingsForProfile(
        profileId: String?,
        transform: (Map<String, Any?>) -> Map<String, Any?>,
    ) = write {
        state.editProfileSettings(profileId, transform)
    }

    /** 仅撤销仍由本次编辑持有的值，切档后写回原档案。 */
    fun restoreSettingsOwnedBySession(
        profileId: String?,
        baseline: Map<String, Any?>,
        written: Map<String, Any?>,
    ): Map<String, Any?> = write {
        state.restoreSessionSettings(profileId, baseline, written)
    }

    /**
     * 把顶层设置文档**整份写回**为 [values]（撤销 / 失败补偿用）。
     *
     * 底层只有合并写，所以先和盘上现有文档求差：目标里没有的键显式写 null（= 删除）。
     */
    fun replaceSettingsJson(values: Map<String, Any?>) = write {
        state.restoreSettingsDocument(values)
    }

    /** 把**活动档案内嵌**的设置文档整份写回（撤销 / 失败补偿用）。 */
    fun replaceActiveProfileSettingsJson(values: Map<String, Any?>) = write {
        state.restoreEmbeddedSettings(values)
    }

    /** 供局域网导入读取原始键集，保留显式 null。 */
    @Synchronized
    fun readRawSettings(): Map<String, Any?> = LinkedHashMap(store.loadSettingsJson())

    /**
     * **带锁按 patch 合并写整份 settings**：只覆盖 [patch] 里出现的键，值 `null` 表示删键。
     *
     * 口径与 [TimetableStore.saveSettingsPatch] / [TimetableStore.saveSettingsPatchToActiveProfile]
     * 完全相同（后者同步活动档案内嵌的 `settings`，桌面小组件读的是那一份）；
     * 区别只在于**整段读-合并-写发生在同一把锁内**，与 UI 设置编辑并发时不会丢更新。
     *
     * 成功后从盘上重载一次内存快照并通知监听者（patch 可能改到核心键，
     * 如 `semesterWeekCount` / `sections`，不能只写盘不改内存）。
     *
     * @return true = 已落盘且快照已刷新；false = 底层抛错（内存不动）。
     */
    fun writeRawSettingsPatch(patch: Map<String, Any?>): Boolean {
        if (patch.isEmpty()) return true
        val ok = synchronized(this) { state.saveRawPatchAndReload(patch) }
        if (ok) drainPendingNotify()
        return ok
    }

    // ---------- 档案事务与恢复 ----------

    /**
     * 切换激活档案。
     * @return true 表示真的切了（目标存在且与当前不同）；否则 false 且**不通知**。
     */
    fun setActiveProfile(profileId: String): Boolean = write {
        state.activateProfile(profileId)
    }

    /** 整块恢复活动档案的课、作业、考试，省略整天调课时沿用本机记录。 */
    fun replaceActiveProfileContent(
        courses: List<Course>,
        tasks: List<CourseTask>,
        exams: List<Exam>,
        dayMoves: List<DayMove>? = null,
    ) {
        write { state.saveActiveContent(courses, tasks, exams, dayMoves) }
        syncExamReminders()
    }

    /** 全量覆盖档案。悬空激活 id 原样落盘，读取时回落到首份档案。 */
    fun replaceAllProfiles(
        profiles: List<TimetableProfile>,
        activeProfileId: String?,
        /**
         * 外部来源（全量备份）的完整档案内嵌 settings（id → 键值表）。
         *
         * 铺底顺序见 [TimetableStore.saveProfiles]：本机旧内嵌 → 这里给的外部内嵌
         * → 本次 core 投影。不传 = 与旧行为完全一致。
         */
        preferredEmbeddedSettings: Map<String, Map<String, Any?>> = emptyMap(),
    ) = write {
        state.saveRestoredProfiles(profiles, activeProfileId, preferredEmbeddedSettings)
    }

    /** 档案、激活 id、设置和可选周次一起提交，事务失败时不发布新快照。 */
    fun replaceAllProfilesAndSettings(
        profiles: List<TimetableProfile>,
        activeProfileId: String?,
        settings: TimetableSettings,
        /**
         * 可选的日历周（调用方已按新 [settings] 算好并 clamp）。
         *
         * 非空时与 [profiles] / [settings] 在**同一次锁定写入**里落盘（`current_week` 键 +
         * 活动档案内嵌的 `currentWeek`），并且仍然只通知一次；为空时行为与旧签名完全一致。
         */
        currentWeek: Int? = null,
        preferredEmbeddedSettings: Map<String, Map<String, *>> = emptyMap(),
    ) {
        write {
            state.commitProfilesAndSettings(profiles, activeProfileId, settings, currentWeek, preferredEmbeddedSettings)
        }
        syncExamReminders()
    }

    /** 全量恢复快照。周次和缺省设置取自目标档案，失败时由存储事务回滚。 */
    fun restoreFromCloudSnapshot(
        profiles: List<TimetableProfile>,
        activeProfileId: String?,
        timeSchemes: List<TimeScheme>,
        scheduleDateRules: List<ScheduleDateRule>,
        locationTimeGroups: List<LocationTimeGroup>,
        /** 快照里携带的全局设置（core 四键）；null = 取激活档案内嵌的那份。 */
        settings: TimetableSettings? = null,
        /**
         * 快照里每份档案**完整内嵌**的 settings（id → 键值表）。
         *
         * 备份恢复时这里的键优先落盘，不被本机当前内嵌覆盖；老备份只带 core 4 键时，
         * 本机其余键仍按 [TimetableStore.saveProfiles] 的铺底口径保留。
         */
        preferredEmbeddedSettings: Map<String, Map<String, Any?>> = emptyMap(),
        scheduleRuleState: Map<String, String?> = emptyMap(),
    ) {
        write {
            state.restoreSnapshot(
                profiles, activeProfileId, timeSchemes, scheduleDateRules, locationTimeGroups,
                settings, preferredEmbeddedSettings, scheduleRuleState,
            )
        }
        syncExamReminders()
    }

    fun setCurrentWeek(week: Int) = write {
        state.changeWeek(week, LocalDateTime.now())
    }

    /** 导入撤销保留原 lastUsedAt，避免改变恢复后的档案排序。 */
    fun restoreCurrentWeek(week: Int) = write {
        state.changeWeek(week, state.activeProfile.lastUsedAt)
    }

    /** 只夹取展示周次。缺开学日或有效周数时保留传入值。 */
    @Synchronized
    fun clampWeekToSettings(week: Int): Int {
        val settings = state.loadedSettings
        if (settings.semesterStartDate == null) return week
        val count = settings.semesterWeekCount
        if (count <= 0) return week
        return week.coerceIn(1, count)
    }

    // ---------- 作息模板、日期规则与地点分组 ----------

    fun updateScheduleDateRules(rules: List<ScheduleDateRule>) = write {
        store.saveScheduleDateRules(rules)
        state.loadedScheduleDateRules = rules
        state.pendingNotify = true
    }

    fun updateLocationTimeGroups(groups: List<LocationTimeGroup>, resync: Boolean = false) = write {
        state.saveLocationGroups(groups, resync)
    }

    /**
     * 新建一套时间模板。
     *
     * 节次缺省取「当前生效模板的节次」，再退到全局设置的节次（Dart `create` 同口径：
     * `sections ?? activeTimeScheme?.sections ?? settings.sections`）。
     * [applyToActiveProfile] 为真时顺手把它套到当前课表（等于随后调 [applyTimeScheme]）。
     */
    fun createTimeScheme(
        name: String,
        sections: List<SectionTime>? = null,
        applyToActiveProfile: Boolean = false,
    ): TimeScheme = write {
        state.createTimeScheme(name, sections, applyToActiveProfile)
    }

    /** 导入撤销直接还原模板，课程钟点由同一快照中的档案还原。 */
    fun replaceTimeSchemes(schemes: List<TimeScheme>) = write {
        state.saveSchemes(schemes)
    }

    /** 顶层集合 key 是否真的存在于盘上（恢复「导入前不存在」的精确原态时需要）。 */
    fun isStoredCollectionPresent(key: String): Boolean = store.containsKey(key)

    /** 删除整张时间模板表（恢复「导入前根本没有这个 key」，见 [isStoredCollectionPresent]）。 */
    fun removeTimeSchemes() = write {
        store.removeKey(TimetableStore.KEY_TIME_SCHEMES)
        state.loadedTimeSchemes = emptyList()
        state.pendingNotify = true
    }

    /** 删除日程规则 key（同上，恢复「导入前不存在」）。 */
    fun removeScheduleDateRules() = write {
        store.removeKey(TimetableStore.KEY_SCHEDULE_DATE_RULES)
        state.loadedScheduleDateRules = emptyList()
        state.pendingNotify = true
    }

    /** 删除地点作息分组 key（同上）。 */
    fun removeLocationTimeGroups() = write {
        store.removeKey(TimetableStore.KEY_LOCATION_TIME_GROUPS)
        state.loadedLocationTimeGroups = emptyList()
        state.pendingNotify = true
    }

    fun renameTimeScheme(schemeId: String, name: String): TimeScheme? = write {
        state.renameTimeScheme(schemeId, name)
    }

    /**
     * 复制一套模板；源不存在返回 null。
     *
     * 默认名是 Dart 的硬编码字面量 `'${source.name} 副本'`（
     * `timetable_time_scheme_service.dart:224`）。**这不是新造的文案**：它与 Dart
     * 逐字一致，宿主通常直接传入列表页算好的 `copyName`（那条走 ARB 同形键）。
     */
    fun duplicateTimeScheme(schemeId: String, name: String? = null): TimeScheme? = write {
        val source = state.loadedTimeSchemes.firstOrNull { it.id == schemeId } ?: return@write null
        val now = LocalDateTime.now()
        val duplicated = source.copy(
            id = UUID.randomUUID().toString(),
            name = (name ?: "${source.name} 副本").trim(),
            sections = source.sections.toList(),
            createdAt = now,
            updatedAt = now,
        )
        state.saveSchemes(state.loadedTimeSchemes + duplicated)
        duplicated
    }

    /**
     * 改一套模板的名称与节次表；成功返回 null，失败返回 service message 码。
     *
     * 默认只改当前课表，未被引用的库模板可原地编辑。共同修改须传入列出引用时的快照。
     */
    fun updateTimeScheme(
        schemeId: String,
        name: String,
        sections: List<SectionTime>,
        confirmedShared: TimetableSnapshot? = null,
    ): String? = write {
        val result = state.editTimeScheme(schemeId, name, sections, confirmedShared)
        (result as? TimeSchemeImportUpdate.Rejected)?.serviceMessage
    }

    /**
     * 导入扩节只改当前课表，返回副本 ID 供导入失败时清理。
     * ## 回滚
     *
     * 只有共享模板会新建副本；导入失败时调用方先恢复设置（`updateSettings(before)`），
     * 再用 [deleteTimeScheme] 删掉 [TimeSchemeImportUpdate.Applied.createdSchemeId]：
     * 那时副本已无引用，删除会被放行（[deleteTimeScheme] 的 in-use 守卫）。
     *
     * @return [TimeSchemeImportUpdate.Rejected] = 校验失败 / 找不到模板；
     *   [TimeSchemeImportUpdate.Applied.createdSchemeId] 非空 = 本次确实新建了副本。
     */
    fun updateTimeSchemeForImport(
        schemeId: String,
        name: String,
        sections: List<SectionTime>,
    ): TimeSchemeImportUpdate = write {
        state.editTimeScheme(schemeId, name, sections, forImport = true)
    }

    /**
     * 把某套模板套到当前课表；成功返回 null，失败返回 service message 码。
     *
     * 先查「现有课程最靠后的那一节」：课程保留自己的节次下标，目标模板必须覆盖它们，
     * 否则那些课会取不到钟点（`section_count_below_usage`）。
     */
    fun applyTimeScheme(schemeId: String): String? = write {
        state.applyTimeScheme(schemeId)
    }

    /** 教务组合的模板、档案、规则和生效记录全部成功后才对外可见。 */
    fun applyImportedSchedule(
        templates: List<TimeScheme>,
        rules: List<ScheduleDateRule>,
        targetId: String?,
        previousSchemeIds: Set<String>,
        allProfiles: Boolean,
        writeRuleState: () -> Unit,
    ): String? {
        write {
            state.importSchedule(templates, rules, targetId, previousSchemeIds, allProfiles, writeRuleState)?.let { return it }
        }
        syncExamReminders()
        return null
    }

    @Synchronized
    fun timeSchemeRuleReferences(rules: List<ScheduleDateRule>): List<ScheduleDateRule> =
        state.timeSchemeRuleReferences(rules)

    /**
     * 删一套模板：**被任何档案 / 课程 / 地点分组 / 日期规则引用时直接拒绝**
     * （返回 false、不落盘、不通知）；成功返回 true。
     *
     * 判据走 [TimeSchemeLogic.isSchemeInUse] 这唯一一份口径，不在本层另写一套。
     */
    fun deleteTimeScheme(schemeId: String): Boolean = write {
        state.deleteTimeScheme(schemeId)
    }

    // ---------- TimetableCoursePort ----------

    override var courses: List<Course>
        @Synchronized get() = state.activeProfile.courses
        @Synchronized set(value) {
            state.updateActiveProfile { it.copy(courses = value) }
        }

    override var tasks: List<CourseTask>
        @Synchronized get() = state.activeProfile.tasks
        @Synchronized set(value) {
            state.updateActiveProfile { it.copy(tasks = value) }
        }

    override var exams: List<Exam>
        @Synchronized get() = state.activeProfile.exams
        @Synchronized set(value) {
            state.updateActiveProfile { it.copy(exams = value) }
        }

    override var profiles: List<TimetableProfile>
        @Synchronized get() = state.loadedProfiles
        @Synchronized set(value) {
            state.loadedProfiles = value
        }

    // ---------- TimetableScheduleItemPort ----------

    /**
     * 活动档案的日程列表。setter 只改内存（与 courses/tasks/exams 同口径），
     * 落盘由 [ScheduleItemService] 显式调用 [persistActiveProfileState] 触发。
     */
    override var scheduleItems: List<ScheduleItem>
        @Synchronized get() = state.activeProfile.scheduleItems
        @Synchronized set(value) {
            state.updateActiveProfile { it.copy(scheduleItems = value) }
        }

    override val semesterWeekCount: Int
        @Synchronized get() = state.loadedSettings.semesterWeekCount

    @Synchronized
    override fun getCourseById(id: String): Course? =
        state.activeProfile.courses.firstOrNull { it.id == id }

    @Synchronized
    override fun dateForCourseOccurrence(course: Course, week: Int): LocalDateTime? =
        TimetableCourseService.courseOccurrenceDate(state.loadedSettings.semesterStartDate, course, week)

    @Synchronized
    override fun validateCourseTimeSchemeOverride(
        timeSchemeId: String?,
        startSection: Int,
        endSection: Int,
    ): String? = TimeSchemeLogic.validateCourseTimeSchemeOverride(
        schemes = state.loadedTimeSchemes,
        settings = state.loadedSettings,
        timeSchemeId = timeSchemeId,
        startSection = startSection,
        endSection = endSection,
    )

    @Synchronized
    override fun syncCourseWithEffectiveTimeScheme(course: Course): Course =
        TimeSchemeLogic.syncCourseWithEffectiveTimeScheme(
            course = course,
            schemes = state.loadedTimeSchemes,
            settings = state.loadedSettings,
            locationTimeGroups = state.loadedLocationTimeGroups,
        )

    @Synchronized
    override fun isLiveTestingFixture(course: Course): Boolean =
        isLiveTestingFixtureCourseId(course.id)

    /**
     * 记教师历史（幂等）：Dart `_recordTeacherImpl` 原样——空串跳过、已存在跳过、
     * 新增后**排序**再落盘（排序是为了下拉列表稳定，不是审美）。
     */
    override fun recordTeacher(teacher: String) {
        recordHistoryValue(teacher, store.loadTeacherRecords()) { store.saveTeacherRecords(it) }
    }

    override fun recordLocation(location: String) {
        recordHistoryValue(location, store.loadLocationRecords()) { store.saveLocationRecords(it) }
    }

    private fun recordHistoryValue(
        raw: String,
        existing: List<String>,
        save: (List<String>) -> Unit,
    ) {
        val value = raw.trim()
        if (value.isEmpty()) return
        if (existing.contains(value)) return
        val next = (existing + value).sorted()
        save(next)
    }

    /** 把当前设置与活动课表落盘；失败时抛错，由 [TimetableCourseService] 回滚。 */
    @Synchronized
    override fun persistActiveProfileState() {
        state.persistProfileWeek(state.resolvedCurrentWeek(), LocalDateTime.now())
    }

    @Synchronized
    override fun persistTaskChanges() {
        val profiles = state.upsertProfile(state.activeProfile.copy(lastUsedAt = LocalDateTime.now()))
        store.saveProfiles(profiles, stampSchema = false)
        state.loadedProfiles = profiles
    }

    @Synchronized
    override fun clearCurrentLiveCourseId() {
        state.currentLiveCourseId = null
    }

    /**
     * 埋点出口：先过 [EventPrivacy.sanitize] 隐私闸门（默认拒绝——只放行
     * 数值/布尔参数，课程名、教师名、地点名、档案名、URL、账号及一切自由文本、
     * 随机 id、日期一律剥掉），再交给注入的 [eventSink]（默认本地内存环形缓冲，
     * 不联网、不落盘、无用户标识）。Phase 4 接真分析后端时只需替换 sink 实现。
     */
    override fun logEvent(name: String, parameters: Map<String, Any>) {
        eventSink.log(name, EventPrivacy.sanitize(parameters))
    }

    /**
     * 日程条目变化后的「提醒重排」钩子（纯 Kotlin 回调，不引用 Android 类型）。
     *
     * 谁调：`ScheduleItemService` 在日程增 / 改 / 删后统一调 [syncExamReminders]；
     * 谁接：壳在启动时把它设成 `ScheduleReminderScheduler.reconcile(context, snapshot.scheduleItems)`。
     *
     * 放回调而不是直接在这里调调度器：本包必须保持纯 Kotlin（所有泳道的 L0 单测共用），
     * 一旦 import Android 的 AlarmManager / Notification，轻量单测就编不过。
     */
    var onScheduleRemindersChanged: (() -> Unit)? = null

    /**
     * 考试 / 课程 / 日程变化后的「考试提醒重排」钩子（对位 [onScheduleRemindersChanged]）。
     *
     * 谁调：与 [syncExamReminders] 同一口径——考试增删改（`TimetableExamService`）、
     * 课程增删改（会连带摘考试）、日程增删改都会触发。
     * 谁接：壳在启动时把它设成 `ExamReminderCoordinator` 的整表重排。
     */
    var onExamRemindersChanged: (() -> Unit)? = null

    /** 提醒重排：没有宿主订阅时什么也不做（不是「假装排好了」）。 */
    override fun syncExamReminders() {
        onScheduleRemindersChanged?.invoke()
        onExamRemindersChanged?.invoke()
    }

    /** 实时活动（超级岛）：Phase 4 原生能力，本阶段空实现。 */
    override fun updateLiveActivity() {
        // no-op：实时活动属 Phase 4。
    }

    /**
     * 通知监听者「状态已变」。**双语义**（见类注释「监听者回调绝不持锁执行」）：
     *
     * - **持锁调用**（本类 `@Synchronized` 锁实现内部、或服务层经 port 回到持锁中的仓储）：
     *   只置「待通知」标志，由最外层公共入口释放锁后统一回调——锁内多次置位合并成一次回调。
     * - **锁外调用**（`ScheduleItemService` / 考试服务 / 日期规则自动套用 / 情侣同步等
     *   自管持久化与通知时序的调用方）：立即回调，与历史行为一致。
     */
    override fun notifyStateChanged() {
        if (Thread.holdsLock(this)) {
            state.pendingNotify = true
            return
        }
        fireNotification()
    }

    /**
     * 抓一份当前快照后逐个回调监听者。
     *
     * 调用方必须保证此刻**不持有**本类对象锁：回调里可能做任何事（再读仓储、等别的锁、
     * 同步等主线程），持锁回调正是本类要杜绝的死锁隐患。
     */
    private fun fireNotification() {
        Trail.action("timetable_state", phase = "publish", result = if (listeners.isEmpty()) "no_observers" else "dispatching")
        if (listeners.isEmpty()) return
        val current = snapshot
        listeners.forEach { it(current) }
        Trail.action("timetable_state", phase = "publish", result = "listeners_returned")
    }

    /**
     * 排空「待通知」标志：在锁内原子取走标志（并发下多次置位在此合并成一次），
     * 有变更才在**锁外**回调一次。公共写入口释放仓储锁后调用。
     */
    private fun drainPendingNotify() {
        val pending = synchronized(this) {
            val wasPending = state.pendingNotify
            state.pendingNotify = false
            wasPending
        }
        if (pending) fireNotification()
    }

    @Synchronized
    override fun initialize() {
        reload()
    }

    companion object {
        /** 首启无档案时的内存默认档案 id（落盘后即是真档案）。 */
        const val DEFAULT_PROFILE_ID = "default"
        const val DEFAULT_PROFILE_NAME = "默认课表"
    }
}
