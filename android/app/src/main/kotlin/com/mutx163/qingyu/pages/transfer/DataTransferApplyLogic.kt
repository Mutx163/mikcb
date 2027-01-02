package com.mutx163.qingyu.pages.transfer

import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.CourseTask
import com.mutx163.qingyu.core.DayMove
import com.mutx163.qingyu.core.Exam
import com.mutx163.qingyu.core.LocationTimeGroup
import com.mutx163.qingyu.core.ScheduleDateRule
import com.mutx163.qingyu.core.ScheduleItem
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.core.TimeScheme
import com.mutx163.qingyu.core.TimeSchemeLogic
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.core.clampCurrentWeekToSettings
import com.mutx163.qingyu.core.sectionsSignature
import com.mutx163.qingyu.share.TransferApplyMode
import com.mutx163.qingyu.share.TransferScope
import com.mutx163.qingyu.share.overwriteUsesMergeSemantics
import java.time.LocalDateTime

/**
 * 导入落盘与撤销的**纯逻辑**（不碰仓储、不碰 Android）。
 *
 * 对应 Dart 的两处：
 * - 落盘：`UnifiedTransferService.applyToProvider`（`unified_transfer_service.dart:485-507`）
 *   与 `TransferUndoService`；
 * - 撤销：成功提示里的「撤销」动作 → `_undoTransfer(token)`（`data_transfer_screen.dart:680-694`）。
 *
 * ## 为什么这里只放「决定」，不放「写入」
 *
 * 写入要过仓储（`TimetableRepository` 的原子入口），那层没有 JVM 假实现可用；
 * 把「该不该写 / 合并成什么 / 撤销要把什么写回去」抽成纯函数，单测才有牙。
 *
 * ## 2026-10-29 二轮修复（P0：导入丢数据）
 *
 * 旧版只写回「档案 / 课表 / 设置 / 当前周」，**导出包里的作业、考试、日程条目、
 * 时间模板、日程规则全部被丢掉**（Dart 是全部写回的）。现在写入范围由
 * [planWrites] 一次性算出来，宿主照着写，单测钉住「导出 → 解析 → 计划 → 数据仍在」。
 *
 * ## 已知与 Dart 的差异（刻意，不是漏）
 *
 * Dart 的 `TransferDiffService` 会按 scope 逐实体算差异并**合并**（含 settings 的逐字段处理）。
 * 差异计算本身已经对等了，见 `DataTransferDiffLogic`；落盘这一侧还剩一条刻意差异：
 *
 * 1. **合并模式不支持全量包**（Dart 支持）：明确拒绝，数据一个字节不动（见
 *    [ERROR_FULL_BACKUP_MERGE_UNSUPPORTED]）——宁可不动，也不猜着写；
 * 2. 单课表包的合并只做「同 id 更新、新 id 追加、缺的不删」，设置与当前周**整份覆盖**
 *    （Dart 的合并同样只写回包里带来的 settings / currentWeek，语义一致）。
 *
 * ## 2026-10-30 三修（F16：「覆盖」的边界按 scope 收窄）
 *
 * 旧版 [planWrites] 不认识 scope，**覆盖 / 合并只认用户点的那个按钮**，于是两处和 Dart 不同：
 *
 * 1. `selected_courses` / `selected_course` / `week_timetable` / `time_template` 这 4 个
 *    scope 的「覆盖」在 Dart 里只更新**包边界内**的实体，本机边界外原样保留
 *    （`lib/services/unified_transfer_service.dart:666-676` 的
 *    `incoming.scope.overwriteUsesMergeSemantics` 分支）。旧版照单把 `plan.courses`
 *    整份写回 ⇒ **导入一份「本周课表」并选覆盖，会把本机包外的课全删掉**。
 * 2. `time_template` 的「覆盖」在 Dart 里走专用分支：**只并时间模板**，课程 / 作业 / 考试 /
 *    日程 / 设置 / 当前周一个都不碰。旧版把它当单课表包处理，而这类包的课程列表本来就是空的
 *    ⇒ `replaceActiveProfileContent(emptyList(), …)` 直接把用户的课表清零。
 *
 * 现在 [planWrites] 必填 `scope`，并按上面两条收窄；`time_schemes` 之外不写任何东西时用
 * [TransferApplyWrites.writesActiveProfileContent] = false 告诉宿主「这一块整个别动」。
 */
object DataTransferApplyLogic {

    /** 全量备份 + 合并模式：Kotlin 侧没有逐实体合并服务，明确拒绝。 */
    const val ERROR_FULL_BACKUP_MERGE_UNSUPPORTED = "full_backup_merge_unsupported"

    /**
     * 全量备份 + 「导入为新课表」：发布版明确拒绝（Dart
     * `lib/providers/timetable/import_export_service.dart:550-638` 返回 `import_use_overwrite_for_full_backup`）。
     *
     * 文案键已存在（`TransferServiceMessages` 的「此文件为完整备份，请使用覆盖方式导入」），
     * 不新增任何 ARB。UI 侧对全量包**根本不显示**这个动作，这里是防御式兜底。
     */
    const val ERROR_IMPORT_AS_NEW_FULL_BACKUP = "import_use_overwrite_for_full_backup"

    /**
     * 包内没带课表名时的新档名。
     *
     * 发布版这里是**硬编码字面量** `'导入课表'`（发布版 v2.1.4.1
     * `lib/providers/timetable/import_export_service.dart:550-638`），本仓不许新增硬编码中文
     * （`CjkLiteralGateTest`），所以文案走 [TransferStrings.transferImportedProfileName]，值与发布版逐字相同。
     */
    val defaultImportedProfileName: String
        get() = TransferStrings.transferImportedProfileName.text

    /** 计划是否代表「全量备份」（档案表非空）。 */
    fun isFullBackupPlan(plan: TransferImportPlan): Boolean = plan.profiles.isNotEmpty()

    /**
     * 这组（计划，模式）能不能落盘；返回 null 表示可以，否则返回要提示的机器码。
     *
     * 判据顺序与 Dart 的「先校验后写」一致：先在纯函数里把不可行的组合挡掉，
     * 宿主再动手写盘。
     */
    fun rejectionCode(plan: TransferImportPlan, mode: TransferApplyMode): String? {
        if (isFullBackupPlan(plan)) {
            // 全量包只有「覆盖」是安全且已实现的语义：整份替换档案表。
            if (mode == TransferApplyMode.MERGE) return ERROR_FULL_BACKUP_MERGE_UNSUPPORTED
            // 覆盖模式要求至少一份档案——解析层已挡过空 profiles，这里再挡一次
            // （防御式：调用方可能直接构造计划）。
            if (plan.profiles.isEmpty()) return "transfer_full_profiles_required"
            return null
        }
        // 单课表包：合并/覆盖都支持（合并 = 只加改不删）。
        return null
    }

    /**
     * 「导入为新课表」的拒绝判据：返回 null = 可以做，否则是要提示的机器码。
     *
     * 只有一条：**全量备份不行**（发布版 `lib/providers/timetable/import_export_service.dart:550-638`）。
     * 其余 scope（currentTimetable / week / selected_courses / time_template …）发布版放行——
     * 它会照包里的内容建一份新档，内容少就是一份内容少的课表，没有破坏性。
     */
    fun importAsNewRejectionCode(plan: TransferImportPlan): String? =
        if (isFullBackupPlan(plan)) ERROR_IMPORT_AS_NEW_FULL_BACKUP else null

    // ── 落盘计划（2026-10-29 二轮修复的核心） ────────────────────────

    /**
     * 一次导入**实际要写哪些东西**。
     *
     * 存在的理由：旧版宿主在 `applyImport` 里手写「写哪几块」，漏了五类数据也没有
     * 任何地方能测出来。把「写什么」变成这份不可变数据后，单测可以直接断言
     * 「包里有的东西，计划里都有」——不需要仓储。
     *
     * @param isFullBackup true = 走 [profiles]（整份档案表），false = 走单档案四块 + 设置 + 周。
     */
    data class TransferApplyWrites(
        val isFullBackup: Boolean,
        val profiles: List<TimetableProfile> = emptyList(),
        val activeProfileId: String? = null,
        val courses: List<Course> = emptyList(),
        val tasks: List<CourseTask> = emptyList(),
        val exams: List<Exam> = emptyList(),
        val scheduleItems: List<ScheduleItem> = emptyList(),
        val settings: TimetableSettings? = null,
        /**
         * 包里 `settings` 的完整原文（含 Dart 侧 250+ 键）。
         *
         * 非 null 时宿主应该用它走 `updateSettingsPatch`（按键合并写），**不要**只写
         * [settings] 的 core 投影——那会把其余偏好抹成默认。
         */
        val settingsJson: Map<String, Any?>? = null,
        /** 全量备份：每份档案 id → 包里内嵌的完整 settings（写入时铺底用）。 */
        val profileSettingsById: Map<String, Map<String, Any?>> = emptyMap(),
        val currentWeek: Int? = null,
        /** 要补进本机时间模板表的模板（幂等：id 已存在则更新）。 */
        val timeSchemes: List<TimeScheme> = emptyList(),
        /** 要整份替换的作息日期规则；空 = **不覆盖本机**（包缺该键时不该清空用户规则）。 */
        val scheduleDateRules: List<ScheduleDateRule> = emptyList(),
        /**
         * 要写回的地点作息分组；空 = **不动本机**（与 [scheduleDateRules] 同一约定：
         * 包缺该键时清空用户分组是净损失）。
         *
         * 2026-10-30 修（审核 P0）：这条通道原先**双向全丢**——导出恒写空列表、
         * 导入完全不解析。现在两侧都通。
         */
        val locationTimeGroups: List<LocationTimeGroup> = emptyList(),
        /**
         * 这次导入要不要动**活动档案的内容块**（课程 / 作业 / 考试 / 日程 / 设置 / 当前周）。
         *
         * false = 只补时间模板（`time_template` 包），宿主必须整块跳过——照常调用
         * `replaceActiveProfileContent` 会把空列表写进去，等于清空用户课表。
         */
        val writesActiveProfileContent: Boolean = true,
        val dayMoves: List<DayMove> = emptyList(),
    )

    /** 本机当前内容（合并的基线）。 */
    data class TransferCurrentContent(
        val courses: List<Course> = emptyList(),
        val tasks: List<CourseTask> = emptyList(),
        val exams: List<Exam> = emptyList(),
        val scheduleItems: List<ScheduleItem> = emptyList(),
        /** 合并地点作息分组的基线（合并模式不删本机独有分组）。 */
        val locationTimeGroups: List<LocationTimeGroup> = emptyList(),
        val dayMoves: List<DayMove> = emptyList(),
    )

    /**
     * 算落盘计划。
     *
     * @param mode 覆盖 / 合并
     * @param current 本机当前内容（合并基线）
     * @param scope 入包自述的 scope——决定「覆盖」到底是整份替换还是只更新包边界内的实体
     *   （Dart `overwriteUsesMergeSemantics`，见文件头「三修」）；`time_template` 另走专用分支。
     * @param schemeIdMap 包里的时间模板 id → 本机实际 id（宿主补模板时建的映射；
     *   空映射 = 不需要改写引用，测试与「id 恰好一致」的情形都是它）
     */
    fun planWrites(
        plan: TransferImportPlan,
        mode: TransferApplyMode,
        current: TransferCurrentContent,
        scope: TransferScope,
        schemeIdMap: Map<String, String> = emptyMap(),
    ): TransferApplyWrites {
        // 日程规则 / 地点分组：空列表视为「包没带这一块」，不覆盖本机（包缺该键时
        // 清空用户规则是净损失，而少还原一次顶多是没同步到）。
        //
        // 2026-11-01 修（P1）：这两块的 `timeSchemeId` 也必须跟课程与设置一样过
        // `schemeIdMap`。跨设备导入时包里的模板 id 在本机不存在、宿主会新建并给出
        // 「包 id → 本机 id」映射；不改写就会指向一个不存在的模板，规则/分组静默失效
        // （Dart `unified_transfer_service.dart:717-724` 对两块都做了改写）。
        // **映射缺失时保留原值**（与 `LanTransferLogic.remapScheduleDateRules` 同判据）：
        // 映射只包含「本机新建的那几套」，id 恰好一致的模板不会进映射——若按缺失置空，
        // 同设备往返会把所有引用抹掉，那是净损失。
        val rules = remapScheduleDateRules(plan.scheduleDateRules, schemeIdMap)
        val groups = remapLocationTimeGroups(plan.locationTimeGroups, schemeIdMap)
        // 「覆盖」的边界：局部 scope 只更新包边界内的实体，边界外原样保留
        // （`unified_transfer_service.dart:666-676` ⇒ 语义上等同合并，只是不报删除）。
        // 这里提前算好，地点分组也要用同一个判据。
        val merge = mode == TransferApplyMode.MERGE || scope.overwriteUsesMergeSemantics
        // 2026-11-07 修（审核 1-2）：旧实现 groups 恒为整份替换，合并模式也不 merge
        // ⇒ 导入「本周课表/选课」会把本机独有分组删掉，并让 resync 重排所有档案。
        // 空列表仍表示「包没带这块」，保持本机不动（与日程规则同一约定）。
        val groupsForWrite = when {
            groups.isEmpty() -> emptyList()
            merge -> mergeById(current.locationTimeGroups, groups, LocationTimeGroup::id)
            else -> groups
        }

        if (isFullBackupPlan(plan)) {
            val profiles = plan.profiles.map { remapProfileSchemes(it, schemeIdMap) }
            val active = profiles.firstOrNull { it.id == plan.activeProfileId }
                ?: profiles.firstOrNull()
            return TransferApplyWrites(
                isFullBackup = true,
                profiles = profiles,
                activeProfileId = plan.activeProfileId,
                // 全量包：档案里已经带齐 courses/tasks/exams/scheduleItems，随档案一起写。
                settings = active?.settings,
                settingsJson = plan.settingsJson,
                profileSettingsById = plan.profileSettingsById,
                // 当前周：全量包顶层通常不带 `currentWeek`（Dart `buildFullPackage` 不传，
                // 本仓 `DataTransferPackageLogic` 对 ALL_DATA 也传 null），所以只能回落到
                // 恢复出来的活动档案自己那份。不写回的话本机全局 `current_week` 仍是旧值，
                // 用户恢复完全量备份会停在原来的那一周（2026-11-01 修 P1）。
                currentWeek = plan.currentWeek ?: active?.currentWeek?.toInt(),
                timeSchemes = plan.timeSchemes,
                scheduleDateRules = rules,
                locationTimeGroups = groupsForWrite,
            )
        }

        // 时间模板包：Dart 的「覆盖」专用分支只并模板
        // （`unified_transfer_service.dart:668-671`），课程 / 作业 / 考试 / 日程 / 设置 /
        // 当前周一个都不碰。这类包的课程列表本来就是空的，照单写回等于清空用户课表。
        if (scope == TransferScope.TIME_TEMPLATE) {
            return TransferApplyWrites(
                isFullBackup = false,
                timeSchemes = plan.timeSchemes,
                writesActiveProfileContent = false,
            )
        }

        // 「覆盖」的边界：局部 scope 只更新包边界内的实体，边界外原样保留
        // （`unified_transfer_service.dart:666-676` ⇒ 语义上等同合并，只是不报删除）。
        val courses = if (merge) {
            mergeCourses(current.courses, plan.courses)
        } else {
            plan.courses
        }
        return TransferApplyWrites(
            isFullBackup = false,
            courses = remapCourseSchemes(courses, schemeIdMap),
            // 合并时本机调课优先，起止任一天已占用就跳过该条。
            dayMoves = when (merge) {
                false -> plan.dayMoves
                true -> current.dayMoves + plan.dayMoves.filterNot { move ->
                    current.dayMoves.any { it.contains(move.from) || it.contains(move.to) }
                }
            },
            // P0：这两块以前传的是 `repository.tasks` / `repository.exams`（本机旧值），
            // 等于把包里带过来的作业与考试**静默丢掉**。Dart 是全量写回的。
            tasks = if (merge) {
                mergeById(current.tasks, plan.tasks, CourseTask::id)
            } else {
                plan.tasks
            },
            exams = if (merge) {
                mergeById(current.exams, plan.exams, Exam::id)
            } else {
                plan.exams
            },
            // 日程条目在合并下同样是「同 id 更新、新 id 追加、缺的不删」（Dart `_merge`
            // 对 scheduleItems 也是 add/update by id）；覆盖时整份替换。
            scheduleItems = if (merge) {
                mergeById(current.scheduleItems, plan.scheduleItems, ScheduleItem::id)
            } else {
                plan.scheduleItems
            },
            settings = plan.settings?.let { remapSettingsScheme(it, schemeIdMap) },
            settingsJson = remapSettingsJson(plan.settingsJson, schemeIdMap),
            currentWeek = plan.currentWeek,
            timeSchemes = plan.timeSchemes,
            scheduleDateRules = rules,
            locationTimeGroups = groupsForWrite,
        )
    }

    // ── 引用改写 / 合并 ────────────────────────────────────────────

    /**
     * 包里的时间模板 id → 本机 id。
     *
     * 为什么要映射：跨设备导入时包里的模板 id 在本机不存在，宿主只能新建，
     * 而新建的 id 是随机 UUID。课程上的 `timeSchemeIdOverride` 与设置里的
     * `activeTimeSchemeId` 必须跟着改，否则引用悬空。
     */
    fun remapSchemeId(schemeId: String?, schemeIdMap: Map<String, String>): String? =
        schemeId?.let { schemeIdMap[it] ?: it }

    fun remapCourseSchemes(
        courses: List<Course>,
        schemeIdMap: Map<String, String>,
    ): List<Course> {
        if (schemeIdMap.isEmpty()) return courses
        return courses.map { course ->
            val mapped = remapSchemeId(course.timeSchemeIdOverride, schemeIdMap)
            if (mapped == course.timeSchemeIdOverride) course else course.copy(timeSchemeIdOverride = mapped)
        }
    }

    fun remapSettingsScheme(
        settings: TimetableSettings,
        schemeIdMap: Map<String, String>,
    ): TimetableSettings {
        if (schemeIdMap.isEmpty()) return settings
        val mapped = remapSchemeId(settings.activeTimeSchemeId, schemeIdMap)
        return if (mapped == settings.activeTimeSchemeId) {
            settings
        } else {
            settings.copy(activeTimeSchemeId = mapped)
        }
    }

    /**
     * 完整 settings 原文的模板引用改写：只改 `activeTimeSchemeId`，其余键逐字保留。
     *
     * 与 [remapSettingsScheme] 同一判据，区别是不能拿 `TimetableSettings` 重新编码
     * （那会只剩 core 键）。
     */
    fun remapSettingsJson(
        settingsJson: Map<String, Any?>?,
        schemeIdMap: Map<String, String>,
    ): Map<String, Any?>? {
        if (settingsJson == null || schemeIdMap.isEmpty()) return settingsJson
        val current = settingsJson["activeTimeSchemeId"] as? String ?: return settingsJson
        val mapped = schemeIdMap[current] ?: return settingsJson
        val copy = LinkedHashMap(settingsJson)
        copy["activeTimeSchemeId"] = mapped
        return copy
    }

    /**
     * 日程规则的模板引用改写（Dart `_remapScheduleDateRules`）。
     *
     * 映射缺失时**保留原值**，理由见 [planWrites] 里这段的注释：映射只覆盖「本机新建的
     * 模板」，同 id 模板不进映射。
     */
    fun remapScheduleDateRules(
        rules: List<ScheduleDateRule>,
        schemeIdMap: Map<String, String>,
    ): List<ScheduleDateRule> {
        if (schemeIdMap.isEmpty()) return rules
        return rules.map { rule ->
            val mapped = schemeIdMap[rule.timeSchemeId] ?: rule.timeSchemeId
            if (mapped == rule.timeSchemeId) rule else rule.copy(timeSchemeId = mapped)
        }
    }

    /** 地点作息分组的模板引用改写（Dart `_remapLocationTimeGroups`），判据同上。 */
    fun remapLocationTimeGroups(
        groups: List<LocationTimeGroup>,
        schemeIdMap: Map<String, String>,
    ): List<LocationTimeGroup> {
        if (schemeIdMap.isEmpty()) return groups
        return groups.map { group ->
            val mapped = schemeIdMap[group.timeSchemeId] ?: group.timeSchemeId
            if (mapped == group.timeSchemeId) group else group.copy(timeSchemeId = mapped)
        }
    }

    /** 档案级改写：课表的 override 与档案设置里的活动模板一起跟着映射。 */
    fun remapProfileSchemes(
        profile: TimetableProfile,
        schemeIdMap: Map<String, String>,
    ): TimetableProfile {
        if (schemeIdMap.isEmpty()) return profile
        return profile.copy(
            courses = remapCourseSchemes(profile.courses, schemeIdMap),
            settings = remapSettingsScheme(profile.settings, schemeIdMap),
        )
    }

    /**
     * 合并模式的最终课表（Dart `applyToProvider(mode: merge)` 对课程的效果）。
     *
     * 三条规则：
     * 1. **当前已有、包里也有**的同 id 课程 → 用包里的（更新）；
     * 2. **包里新出现**的 id → 追加到末尾（顺序沿用包里的顺序）；
     * 3. **当前有、包里没有** → 原样保留（合并模式不删）。
     */
    fun mergeCourses(current: List<Course>, incoming: List<Course>): List<Course> =
        mergeById(current, incoming, Course::id)

    /**
     * 按 id 合并：同 id 用包里的值，新 id 追加，缺的保留。
     *
     * 作业 / 考试 / 日程条目与课程同一套语义（Dart 的 merge 分支对四类实体一致）。
     * 课程 id 在合并里**保留原值**（不做软匹配重编），所以作业指向的 `courseId`
     * 不会失效——这也是 Dart 那边要算 `idMap` 而我们这边不用的原因。
     */
    fun <T> mergeById(
        current: List<T>,
        incoming: List<T>,
        idOf: (T) -> String,
    ): List<T> {
        if (incoming.isEmpty()) return current
        val incomingById = incoming.associateBy(idOf)
        val merged = current.map { existing -> incomingById[idOf(existing)] ?: existing }
        val existingIds = current.mapTo(mutableSetOf(), idOf)
        val appended = incoming.filter { idOf(it) !in existingIds }
        return merged + appended
    }

    /**
     * 覆盖模式写完之后「超出当前作息」的课有多少节（Dart `_previewAndApply` 的
     * `TimeSchemeLogic.countCoursesWithoutVisibleRow`，`data_transfer_screen.dart:640-643`）。
     *
     * 这里直接转发 `core/TimeSchemeLogic`——不复制判据，避免两处漂移。
     */
    fun coursesBeyondScheme(courses: List<Course>, sectionCount: Int): Int =
        com.mutx163.qingyu.core.TimeSchemeLogic.countCoursesWithoutVisibleRow(courses, sectionCount)

    /**
     * 撤销快照要抓什么：全量包抓**整份档案表**，单课表包抓**当前档案五块 + 设置 + 当前周**。
     *
     * 与写入范围一一对应——撤销必须能把这次写进去的每一处都还原（多抓是浪费，
     * 少抓就是「撤销了一半」，那比没有撤销更糟）。
     *
     * ## 时间模板表**必须**一起抓（2026-11-06 返工修）
     *
     * 旧注释说「模板表不在撤销范围内、新建的留着无所谓」——**那条取舍作废**：
     * 导入会先 `reconcileTimeSchemes`（新建一套模板 / 改写同 id 模板的节次），
     * 而仓储明写「本层不实现跨 key 事务」。若回滚只还原档案不还原模板表，本机就留下
     * 一份**多出来的模板**（更糟：旧实现还会把本机原有模板的节次改写掉，且救不回）。
     * 发布版快照本来就含 `timeSchemes`（`import_export_service.dart:566-568` 注释自己
     * 点名了这个风险），失败时整份写回并带 `import_rollback_incomplete` 用户可见码。
     * 现在 [TransferUndoSnapshot.timeSchemes] 同样整份抓、[TransferUndoScope] 两种还原分支
     * 都整份写回。
     */
    fun undoKindFor(
        plan: TransferImportPlan,
        importAsNew: Boolean = false,
        /**
         * 这次导入会不会**重排所有档案**的课程钟点（`updateLocationTimeGroups(resync = true)`
         * 或 `scope == all_data` 整设备覆盖时会发生）。
         *
         * 必须与快照范围对称：改了多少档、就能还原多少档。只还原活动档会让其它档停在
         * 新钟点上（半还原），所以这种情况一律按 [TransferUndoScope.FULL_PROFILES] 抓。
         */
        rewritesAllProfiles: Boolean = false,
    ): TransferUndoScope =
        if (importAsNew || rewritesAllProfiles || isFullBackupPlan(plan)) {
            // 「导入为新课表」写的是**档案表**（多一份档 + 换激活 id + 换全局设置/周次），
            // 撤销必须整份还原；按单档内容还原会「把新档内容写成旧档」而新档还留着。
            TransferUndoScope.FULL_PROFILES
        } else {
            TransferUndoScope.ACTIVE_PROFILE_CONTENT
        }

    /**
     * 模板对齐时宿主**只该做哪些写**：只有 [TimeSchemeStep.Create] 会落盘。
     *
     * [TimeSchemeStep.Reuse]（节次签名相同 → 复用本机 id）与 [TimeSchemeStep.Update]
     * （包内同 id）**一律不动本机模板表**——这是「本机有→复用 / 签名相同→复用 / 否则新建」
     * 三段设计的硬约束：导入不得改写用户已有的模板（改写不可逆，回滚也救不回被覆盖的节次）。
     *
     * 单列成纯函数是为了让「不改写本机模板」这条能被单测直接钉住，而不是靠读宿主的循环。
     */
    fun timeSchemeStepsToCreate(steps: List<TimeSchemeStep>): List<TimeSchemeStep.Create> =
        steps.filterIsInstance<TimeSchemeStep.Create>()

    // ── 「导入为新课表」（2026-11-06，对齐 Dart importAppDataBackupAsNewProfile） ──

    /**
     * 新档名：包内名 trim，空则 [defaultImportedProfileName]
     * （发布版 `lib/providers/timetable/import_export_service.dart:550-638`）。
     *
     * **不去重**：发布版允许两份同名档案并存（全文没有改名/加后缀的逻辑），照做。
     */
    fun resolvedProfileName(packageProfileName: String?): String =
        (packageProfileName ?: "").trim().ifEmpty { defaultImportedProfileName }

    /**
     * 「导入为新课表」的生效作息解析结果（Dart `_resolveSettingsAgainstTimeSchemes`，
     * `lib/providers/timetable_provider.dart:1800-1844`）。
     *
     * @param settings `sections`/`activeTimeSchemeId` 已替换为本机这套；其余键原样保留。
     * @param schemeToCreate 需要宿主 `createTimeScheme` 落盘的新模板（第三段才非 null）。
     */
    data class SettingsResolution(
        val settings: TimetableSettings,
        val schemeToCreate: TimeScheme? = null,
    )

    /**
     * 把包里的设置对齐到本机时间模板表——三段判据与发布版逐句同款：
     *
     * 1. `activeTimeSchemeId` 在本机表里**存在** → 用它，并把 `sections` 换成本机这套；
     * 2. 否则找**节次签名相同**的本机模板 → 复用它的 id 与 sections；
     * 3. 都没有 → 造一套名为 [fallbackSchemeName] 的新模板交给宿主落盘，设置指向它。
     *
     * 为什么要换 `sections`：包与包的节次表可能不同，设置里的 `sections` 若照抄包的，
     * 与 `activeTimeSchemeId` 指向的本机模板就打架（渲染按模板、校验按 settings）。
     *
     * @param newSchemeId 第三段要新建时用的 id（宿主传入，便于单测固定）
     */
    fun resolveSettingsAgainstSchemes(
        settings: TimetableSettings,
        schemes: List<TimeScheme>,
        fallbackSchemeName: String,
        newSchemeId: String,
        now: LocalDateTime,
    ): SettingsResolution {
        val byId = TimeSchemeLogic.getSchemeById(schemes, settings.activeTimeSchemeId)
        if (byId != null) {
            return SettingsResolution(
                settings = settings.copy(
                    activeTimeSchemeId = byId.id,
                    sections = byId.sections.toList(),
                ),
            )
        }
        val signature = sectionsSignature(settings.sections)
        val twin = schemes.firstOrNull {
            sectionsSignature(it.sections) == signature
        }
        if (twin != null) {
            return SettingsResolution(
                settings = settings.copy(
                    activeTimeSchemeId = twin.id,
                    sections = twin.sections.toList(),
                ),
            )
        }
        val created = TimeScheme(
            id = newSchemeId,
            name = fallbackSchemeName,
            sections = settings.sections.toList(),
            createdAt = now,
            updatedAt = now,
        )
        return SettingsResolution(
            settings = settings.copy(
                activeTimeSchemeId = created.id,
                sections = created.sections.toList(),
            ),
            schemeToCreate = created,
        )
    }

    /**
     * 「导入为新课表」要建的那份档案（发布版 v2.1.4.1
     * `lib/providers/timetable/import_export_service.dart:550-638` 的纯逻辑段）。
     *
     * 引用口径：本文件里的行号区间指**发布版 v2.1.4.1** 那个整函数；工作区对应实现是
     * `lib/services/timetable_import_export_service.dart:754-849`（已漂移，别拿工作区行号当发布版）。
     *
     * 与「覆盖当前课表」不同，它**不碰本机现有档案的任何内容**，只多出一份新档：
     * - 课程：包内课程先按 [schemeIdMap] 改写模板引用，再按 [settings] 同步钟点
     *   （Dart `host.syncCoursesWithEffectiveTimeSchemes(backup.courses, settings: resolvedSettings)`）；
     * - 作业：只留 `courseId` 为空或指向本次新档课程的（Dart 同款**孤儿过滤**）；
     * - 考试 / 日程条目：整份带过来；
     * - `currentWeek`：包内的周次按**新解析出的 [settings]**（不是本机的）钳制
     *   （Dart `clampCurrentWeekToSettings(backup.currentWeek, resolvedSettings)`）。
     *
     * @param schemes 落盘后的本机模板表（含刚 reconcile/新建的那几套），课程同步要用
     */
    fun planImportAsNew(
        plan: TransferImportPlan,
        profileName: String,
        settings: TimetableSettings,
        schemes: List<TimeScheme>,
        newProfileId: String,
        now: LocalDateTime,
        schemeIdMap: Map<String, String> = emptyMap(),
    ): TimetableProfile {
        val remapped = remapCourseSchemes(plan.courses, schemeIdMap)
        val courses = TimeSchemeLogic.syncCoursesWithEffectiveTimeSchemes(
            source = remapped,
            schemes = schemes,
            settings = settings,
        )
        val courseIds = courses.mapTo(HashSet(courses.size)) { it.id }
        val tasks = plan.tasks.filter { task ->
            val courseId = task.courseId
            courseId == null || courseId in courseIds
        }
        return TimetableProfile(
            id = newProfileId,
            name = profileName,
            courses = courses,
            tasks = tasks,
            scheduleItems = plan.scheduleItems,
            dayMoves = plan.dayMoves,
            exams = plan.exams,
            settings = settings,
            currentWeek = clampCurrentWeekToSettings((plan.currentWeek ?: 1).toLong(), settings),
            createdAt = now,
            lastUsedAt = now,
        )
    }

    // ── 落盘前校验（Dart `TransferDiffService.validate(..., current: current)`） ──

    /** 课程限于单课表写入后可用的课程，作息表由所有档案共用。 */
    data class TransferReferenceBaseline(
        val courseIds: Set<String> = emptySet(),
        val timeSchemeIds: Set<String> = emptySet(),
    )

    internal fun examReferenceErrors(exams: List<Exam>, courseIds: Set<String>): List<String> =
        exams.filter { it.courseId.isNotEmpty() && it.courseId !in courseIds }
            .map { "exam_course_missing:${it.id}" }

    /**
     * 与 Dart `validate` 同序的**阻塞性**错误（有 current 时全部是 error，不是 warning）。
     *
     * 旧实现只做结构校验就落盘：包里一条 `exam` 指向不存在的课，Kotlin 会把它写进档案
     * （渲染层按 `courseId` 找不到课就静默不画），Dart 则在 `applyToProvider` 前置返回
     * `applied: false` + `exam_course_missing:<id>`，一个字节不写。这里补齐同一道门。
     *
     * 顺序与 Dart 一致：`transfer_all_data_empty` → exams → tasks → time_rules →
     * locations → courses。
     */
    fun referenceErrors(
        plan: TransferImportPlan,
        baseline: TransferReferenceBaseline,
    ): List<String> {
        val errors = ArrayList<String>()
        if (plan.profiles.isEmpty() &&
            plan.courses.isEmpty() &&
            plan.exams.isEmpty() &&
            plan.tasks.isEmpty() &&
            plan.scheduleItems.isEmpty() &&
            plan.timeSchemes.isEmpty() &&
            plan.scheduleDateRules.isEmpty() &&
            plan.locationTimeGroups.isEmpty() &&
            plan.settings == null
        ) {
            // Dart 只在 scope == allData 时报；单课表空包另有 transfer_package_empty。
            errors += "transfer_all_data_empty"
        }
        val taskErrors = ArrayList<String>()
        fun checkLinks(courseIds: Set<String>, exams: List<Exam>, tasks: List<CourseTask>) {
            errors += examReferenceErrors(exams, courseIds)
            for (task in tasks) {
                if (task.courseId != null && task.courseId !in courseIds) {
                    taskErrors += "task_course_missing:${task.id}"
                }
            }
        }
        if (plan.profiles.isEmpty()) {
            val courseIds = plan.courses.mapTo(HashSet(baseline.courseIds), Course::id)
            checkLinks(courseIds, plan.exams, plan.tasks)
        }
        for (profile in plan.profiles) {
            checkLinks(profile.courses.mapTo(HashSet(), Course::id), profile.exams, profile.tasks)
        }
        errors += taskErrors

        val availableSchemeIds = HashSet<String>(plan.timeSchemes.size + baseline.timeSchemeIds.size)
        plan.timeSchemes.mapTo(availableSchemeIds) { it.id }
        availableSchemeIds += baseline.timeSchemeIds

        for (rule in plan.scheduleDateRules) {
            if (rule.timeSchemeId.isEmpty() || rule.timeSchemeId !in availableSchemeIds) {
                errors += "time_rule_scheme_missing:${rule.id}"
            }
        }
        for (group in plan.locationTimeGroups) {
            if (group.timeSchemeId.isEmpty() || group.timeSchemeId !in availableSchemeIds) {
                errors += "location_scheme_missing:${group.id}"
            }
        }
        for (course in plan.courses + plan.profiles.flatMap { it.courses }) {
            val schemeId = course.timeSchemeIdOverride
            if (schemeId != null && schemeId.isNotEmpty() && schemeId !in availableSchemeIds) {
                errors += "course_scheme_missing:${course.id}"
            }
        }
        return errors
    }

    /**
     * 时间模板落盘步骤（Dart `_mergeTimeSchemes`，`unified_transfer_service.dart:842-894`）。
     *
     * 三条判据，顺序也一致：
     * 1. **同 id** → [TimeSchemeStep.Update]。**宿主不得应用**（2026-11-06 返工）：
     *    把本机模板的 name/sections 用包里的覆盖，等于改坏用户已有模板且回滚救不回；
     *    方案的三段设计只允许「复用 / 新建」。这里保留这一步只是为了判「引用不用重映射」。
     * 2. **id 不同但节次表完全相同** → [TimeSchemeStep.Reuse]，复用本机 id、不改名；
     * 3. 其余 → [TimeSchemeStep.Create]。
     *
     * 宿主实际落盘哪些写，统一走 [timeSchemeStepsToCreate]（只返回 Create），
     * 由单测钉住「Update / Reuse 一律不写本机模板表」。
     */
    sealed interface TimeSchemeStep {
        /** 同 id。宿主**不得应用**（见上）；[localId] 仅用于判「引用无需重映射」。 */
        data class Update(
            val localId: String,
            val name: String,
            val sections: List<SectionTime>,
        ) : TimeSchemeStep

        /** 节次签名相同：复用本机 [localId]，不写盘。 */
        data class Reuse(val incomingId: String, val localId: String) : TimeSchemeStep

        /** 本机没有同 id / 同签名：新建。 */
        data class Create(
            val incomingId: String,
            val name: String,
            val sections: List<SectionTime>,
        ) : TimeSchemeStep
    }

    fun planTimeSchemeSteps(
        current: List<TimeScheme>,
        incoming: List<TimeScheme>,
    ): List<TimeSchemeStep> {
        val localById = current.associateBy { it.id }
        val localIdBySignature = LinkedHashMap<List<SectionTime>, String>(current.size)
        for (scheme in current) localIdBySignature.putIfAbsent(scheme.sections, scheme.id)
        val steps = ArrayList<TimeSchemeStep>(incoming.size)
        for (scheme in incoming) {
            val sameId = localById[scheme.id]
            if (sameId != null) {
                // 同 id：只标记「引用无需重映射」。
                // **不改本机模板，也不改签名索引**（2026-11-06 三轮返工）：
                // 本机那套的节次没被改写，索引若跟着改成「外来签名 → 本机 id」，
                // ① 同批后续同签名的外来表会复用**节次不符**的本机模板（课程钟点算错）；
                // ② 本机真实签名被挤出索引，后续外来表与它同签名时会被判成「没有双胞胎」
                //    而**重复新建一套**。
                steps += TimeSchemeStep.Update(sameId.id, scheme.name, scheme.sections)
                continue
            }
            val twinId = localIdBySignature[scheme.sections]
            if (twinId != null) {
                steps += TimeSchemeStep.Reuse(scheme.id, twinId)
                continue
            }
            steps += TimeSchemeStep.Create(scheme.id, scheme.name, scheme.sections)
            localIdBySignature[scheme.sections] = scheme.id
        }
        return steps
    }
}

/** 撤销快照抓的范围：决定撤销时把哪一份数据整份写回。 */
enum class TransferUndoScope {
    /** 全量包：整份档案表 + 激活档案 id。 */
    FULL_PROFILES,

    /** 单课表包：当前档案的课表/作业/考试/日程 + 设置 + 当前周。 */
    ACTIVE_PROFILE_CONTENT,
}

/**
 * 导入前的仓储现场（撤销的唯一依据）。
 *
 * 只存内存：Dart 的 undo token 同样是内存态（服务层维护、按 id 消费一次），
 * 区别是 Dart 存的是「备份 JSON」、这里存的是「已解析的模型」。杀进程即失效——
 * 属已知缺口，见审核文档 §六。
 */
data class TransferUndoSnapshot(
    val kind: TransferUndoScope,
    val profiles: List<TimetableProfile> = emptyList(),
    val activeProfileId: String? = null,
    val courses: List<Course> = emptyList(),
    val tasks: List<CourseTask> = emptyList(),
    val exams: List<Exam> = emptyList(),
    val scheduleItems: List<ScheduleItem> = emptyList(),
    val settings: TimetableSettings? = null,
    /** 导入前的完整 settings 原文；null = 快照不负责它。 */
    val settingsJson: Map<String, Any?>? = null,
    /**
     * 全量导入前的整机级设置（44 键）；撤销要把它们写回全局真源。
     *
     * 单课表导入不碰全局，所以这里只在 [TransferUndoScope.FULL_PROFILES] 下赋值。
     */
    val globalSettingsJson: Map<String, Any?>? = null,
    /** 全量导入前每份档案内嵌的完整 settings；撤销整份写回时铺底。 */
    val profileSettingsById: Map<String, Map<String, Any?>>? = null,
    val currentWeek: Int = 1,
    /** null = 本次导入没动日程规则，撤销时也不碰它。 */
    val scheduleDateRules: List<ScheduleDateRule>? = null,
    /**
     * 撤销时要还原的地点作息分组；null = 本次导入没动它，撤销时也不碰。
     *
     * 2026-10-30 起导入会写这块，撤销必须能一起回到原样，否则「撤销」只回滚一半。
     */
    val locationTimeGroups: List<LocationTimeGroup>? = null,
    /**
     * 撤销时要**整份写回**的时间模板表；null = 这份快照不负责还原模板表。
     *
     * 2026-11-06 返工补：导入第一步 `reconcileTimeSchemes` 就会新建模板（老实现还会改写
     * 同 id 模板），而仓储没有跨 key 事务。不还原模板表 = 撤销/回滚后本机多一套（或被改坏的）
     * 模板，且没有任何接口能救回来。发布版快照含 `timeSchemes`
     * （`import_export_service.dart:566-568`），本字段与之对齐。
     */
    val timeSchemes: List<TimeScheme>? = null,
    val dayMoves: List<DayMove>? = null,
)

/** 一次可撤销的导入（Dart `TransferUndoToken` 的展示侧最小投影）。 */
data class TransferUndoToken(
    val id: String,
    val snapshot: TransferUndoSnapshot,
    val createdAt: LocalDateTime,
)
