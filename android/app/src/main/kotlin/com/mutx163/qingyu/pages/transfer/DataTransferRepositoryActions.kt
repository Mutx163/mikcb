package com.mutx163.qingyu.pages.transfer

import com.mutx163.qingyu.app.AppGlobalSettingsStore
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.core.TimeScheme
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.share.TransferApplyMode
import com.mutx163.qingyu.share.TransferEnvelope
import com.mutx163.qingyu.share.TransferScope
import java.time.LocalDateTime
import java.util.UUID

internal enum class ImportEntry { FILE_PICK, QR, EXTERNAL_OPEN }

/** 一次待落盘的导入（预览弹窗确认后消费）。 */
internal data class PendingImport(
    val info: TransferImportPackageInfo,
    val plan: TransferImportPlan,
    val entry: ImportEntry,
)

/** 落盘结果。 */
internal sealed interface ApplyOutcome {
    data class Applied(val token: TransferUndoToken?, val createdProfileId: String? = null) : ApplyOutcome
    data class Failed(val code: String) : ApplyOutcome
}

/**
 * 真正写盘（Dart `applyToProvider`）。
 *
 * 写入范围**逐条对应**撤销快照抓的范围，撤销才可能完整：
 * - 全量包（覆盖）→ `replaceAllProfiles`；
 * - 单课表包（覆盖 / 合并）→ `replaceActiveProfileContent` + 设置 + 当前周；
 * - `time_template` 包 → 只补时间模板，内容块整块跳过
 *   （[DataTransferApplyLogic.TransferApplyWrites.writesActiveProfileContent]）。
 *
 * 「覆盖」不等于「整份替换」：4 个局部 scope（`selected_courses` / `selected_course` /
 * `week_timetable` / `time_template`）在 Dart 里只更新包边界内的实体，边界外保留
 * （`unified_transfer_service.dart:666-676`），判据集中在
 * [DataTransferApplyLogic.planWrites]，宿主不再自己判断。
 */
internal fun applyImport(
    repository: TimetableRepository,
    pending: PendingImport,
    mode: TransferApplyMode,
): ApplyOutcome {
    val plan = pending.plan
    val scope = pending.info.scope
    val before = repository.snapshot
    // 2026-11-03：落盘前补齐 Dart `validate` 的引用门（课/作息表指向必须存在）。
    // 旧实现只做结构校验就写；包内一条考试指向不存在的课会被静默写进档案，
    // Dart 则整份拒收（`exam_course_missing:<id>`）——这里返回同一族错误码。
    val referenceErrors = DataTransferApplyLogic.referenceErrors(
        plan = plan,
        baseline = DataTransferApplyLogic.TransferReferenceBaseline(
            courseIds = buildSet {
                before.courses.mapTo(this) { it.id }
                before.profiles.forEach { profile -> profile.courses.mapTo(this) { it.id } }
            },
            timeSchemeIds = before.timeSchemes.mapTo(HashSet()) { it.id },
        ),
    )
    if (referenceErrors.isNotEmpty()) {
        return ApplyOutcome.Failed(code = referenceErrors.first())
    }
    // 「改多少、还原多少」必须对称（2026-11-06 三轮返工）：本函数末尾会
    // `updateLocationTimeGroups(..., resync = true)`（或 all_data 整设备覆盖），
    // 那会把**所有档案**的课程钟点按新分组重排；回滚若只还原活动档，其它档就停在新钟点上。
    // 所以凡是会触发 resync 的路径，快照必须按整份档案表抓。
    // 这里用「不含 schemeIdMap」的 planWrites 只为判 `locationTimeGroups` 是否为空/是否 all_data
    // ——引用改写不影响这两个判据，故不必等 reconcile 完再算。
    val willResyncAllProfiles = DataTransferApplyLogic.planWrites(
        plan = plan,
        mode = mode,
        current = DataTransferApplyLogic.TransferCurrentContent(
            courses = before.courses,
            tasks = repository.tasks,
            exams = repository.exams,
            scheduleItems = before.scheduleItems,
            locationTimeGroups = before.locationTimeGroups,
        ),
        scope = scope,
    ).let { it.locationTimeGroups.isNotEmpty() || scope == TransferScope.ALL_DATA }
    val undoSnapshot = when (
        DataTransferApplyLogic.undoKindFor(plan, rewritesAllProfiles = willResyncAllProfiles)
    ) {
        TransferUndoScope.FULL_PROFILES -> TransferUndoSnapshot(
            kind = TransferUndoScope.FULL_PROFILES,
            profiles = before.profiles,
            activeProfileId = before.activeProfileId,
            settings = before.settings,
            currentWeek = before.currentWeek,
            scheduleDateRules = before.scheduleDateRules,
            locationTimeGroups = before.locationTimeGroups,
            // 全量恢复会整份重写档案，撤销要把每份档案的完整内嵌设置一起还原。
            profileSettingsById = repository.embeddedSettingsById(),
            // 全量恢复还会把备份里的整机偏好写回全局真源，撤销也必须还原它。
            globalSettingsJson = AppGlobalSettingsStore.globalKeysOnly(repository.readRawSettings()),
            // 模板表在第一次改动（`reconcileTimeSchemes`）之前抓：导入会新建模板，
            // 不整份还原就会在本机留下多出来的一套、且救不回来（仓储无跨 key 事务）。
            timeSchemes = before.timeSchemes,
        )

        TransferUndoScope.ACTIVE_PROFILE_CONTENT -> TransferUndoSnapshot(
            kind = TransferUndoScope.ACTIVE_PROFILE_CONTENT,
            courses = before.courses,
            tasks = repository.tasks,
            exams = repository.exams,
            scheduleItems = before.scheduleItems,
            settings = before.settings,
            currentWeek = before.currentWeek,
            scheduleDateRules = before.scheduleDateRules,
            locationTimeGroups = before.locationTimeGroups,
            // 单课表导入也写完整设置，撤销要能把它回到原文。
            settingsJson = repository.activeProfileSettingsJson(),
            timeSchemes = before.timeSchemes,
        )
    }
    // 2026-11-01 修（P1）：失败必须回滚。旧版整段 runCatching 却不还原，任何一步抛错
    // 都会留下「课表已经换了、作业/日程还停在旧值」的半替换现场。回滚复用撤销那份快照
    // 与 [restoreFromSnapshot]（同一判据，不另写一套）；撤销 token 只在成功后生成。
    val applied = runCatching {
        // ① 先补时间模板表：包里带了模板而本机没有（跨设备导入的常态）时，
        //    这里新建并拿到「包 id → 本机 id」映射，下面的写入按映射改写引用。
        val schemeIdMap = reconcileTimeSchemes(repository, plan.timeSchemes)
        // ② 「要写哪几块」全部由模型层一次算好（2026-10-29 二轮修复：旧版在这里
        //    手写写入范围，漏了作业 / 考试 / 日程条目 / 时间模板 / 日程规则）。
        val writes = DataTransferApplyLogic.planWrites(
            plan = plan,
            mode = mode,
            current = DataTransferApplyLogic.TransferCurrentContent(
                courses = before.courses,
                tasks = repository.tasks,
                exams = repository.exams,
                scheduleItems = before.scheduleItems,
                locationTimeGroups = before.locationTimeGroups,
            ),
            // scope 决定「覆盖」的边界：局部 scope 只更新包内实体（Dart 同判据），
            // time_template 连内容块都不碰——写作用域与 [writes] 一一对应。
            scope = scope,
            schemeIdMap = schemeIdMap,
        )
        if (writes.isFullBackup) {
            // 全量包的每份档案都要带自己的完整 settings（模型只带 core 键，
            // 不铺这份原文，恢复后外观/语言等偏好全部回默认）。
            repository.replaceAllProfiles(
                profiles = writes.profiles,
                activeProfileId = writes.activeProfileId,
                preferredEmbeddedSettings = writes.profileSettingsById,
            )
            // 全量包里的全局设置：优先写完整原文（按键合并），否则从刚恢复的活动档案
            // 内嵌设置里取 44 个整机级键，显式写回设备级真源。
            // 不写这一步，本机原有的全局值会在读侧把内嵌值整组盖掉——同机恢复 / 换机
            // 恢复后外观、语言、材质仍是本机的，备份里的那份永远读不到。
            if (writes.settingsJson != null) {
                repository.updateSettingsPatch(writes.settingsJson)
            } else {
                val restoredGlobals = AppGlobalSettingsStore.globalKeysOnly(
                    repository.activeProfileSettingsJson().orEmpty(),
                )
                if (restoredGlobals.isNotEmpty() &&
                    !repository.writeRawSettingsPatch(restoredGlobals)
                ) {
                    error("restore_global_settings_failed")
                }
                writes.settings?.let(repository::updateSettings)
            }
            // 全量包也要还原当前周（见 planWrites 全量分支：顶层没有时取档案自己那份）。
            writes.currentWeek?.let(repository::setCurrentWeek)
        } else if (writes.writesActiveProfileContent) {
            repository.replaceActiveProfileContent(
                courses = writes.courses,
                tasks = writes.tasks,
                exams = writes.exams,
            )
            // 日程条目：计划里算好的就是「本机最终应该是什么」。覆盖模式下包内为空
            // 就该清空——校验层要求八张列表键必须在场，所以「空数组」= 包里真的是空，
            // 不是「没带该键」；合并模式下 planWrites 已保留本机独有的条目。
            // 2026-11-01 修（P2）：旧版 isNotEmpty() 守卫让覆盖时空包清不掉本机日程。
            repository.scheduleItems = writes.scheduleItems
            // 设置：有完整原文就按键合并写（不丢包里的 250+ 键，也不删本机独有键）；
            // 只有旧包（无完整原文）时才回落到 core 投影。
            // 整机级键一律剔除：本修复之前导出的旧包里仍带着对方的主题/语言/材质，
            // 直接写进全局真源会改掉本机偏好且撤销回不来。
            val settingsPatch = writes.settingsJson?.let(AppGlobalSettingsStore::stripGlobalKeys)
            if (settingsPatch != null) {
                repository.updateSettingsPatch(settingsPatch)
            } else {
                writes.settings?.let(repository::updateSettings)
            }
            writes.currentWeek?.let(repository::setCurrentWeek)
            // 日程条目 / 设置 / 当前周一次落盘（上面的 setter 只改内存）。
            repository.persistActiveProfileState()
        }
        // ③ 日程规则 / 地点分组：Dart `_replaceRulesAndLocations` 的口径是
        //    「非空 ⇒ 替换」，外加 `scope == all_data` 时**空也替换**（整设备覆盖）。
        //    其他 scope 下包内为空表示「这一块没带」，保持本机不动。
        val overwriteAllData = scope == TransferScope.ALL_DATA
        if (writes.scheduleDateRules.isNotEmpty() || overwriteAllData) {
            repository.updateScheduleDateRules(writes.scheduleDateRules)
        }
        if (writes.locationTimeGroups.isNotEmpty() || overwriteAllData) {
            // `resync = true`：本函数的顺序是「② 先写课 → ③ 后换分组」，不重算就会留下
            // 「分组是包里的、课程钟点还是按本机旧分组算的」。Dart 侧
            // `_replaceRulesAndLocations` 之后走 `replaceLocationTimeGroups(resync: true)`
            // （默认即 true，`timetable_location_rule_service.dart:265-279`），
            // 仓储 `updateLocationTimeGroupsLocked` 的 KDoc 也点名「传输层必须用它」。
            repository.updateLocationTimeGroups(writes.locationTimeGroups, resync = true)
        }
    }
    return applied.fold(
        onSuccess = {
            ApplyOutcome.Applied(
                token = TransferUndoToken(
                    id = TransferEnvelope.newPackageId(),
                    snapshot = undoSnapshot,
                    createdAt = LocalDateTime.now(),
                ),
            )
        },
        onFailure = { error ->
            // Dart：应用失败且无具体原因 → 「导入失败，请确认文件有效」。
            // 回滚**不许吞掉结果**：快照还原也可能是半份（仓储无跨 key 事务），
            // 还原失败必须报发布版那条用户可见码 `import_rollback_incomplete`，
            // 别让用户以为「什么都没发生」。
            val restored = restoreFromSnapshot(repository, undoSnapshot)
            ApplyOutcome.Failed(
                code = when {
                    !restored -> "import_rollback_incomplete"
                    else -> error.message ?: "import_failed_invalid_file"
                },
            )
        },
    )
}

/**
 * 落盘「导入为新课表」（Dart `importAppDataBackupAsNewProfile`，发布版 v2.1.4.1
 * `lib/providers/timetable/import_export_service.dart:550-638`；工作区对应实现
 * `lib/services/timetable_import_export_service.dart:754-849`）。
 *
 * 与 [applyImport] 的区别：**不写当前档案一个字节**，只多出一份新档并切过去。
 * 顺序照发布版：补模板 → 设置对齐模板表 → 建新档 → 整份档案表落盘 → 铺本机全局偏好。
 * 撤销快照抓 `FULL_PROFILES`（多一份档 + 换激活 id + 换全局设置/周次），撤销即整份还原。
 *
 * ## 设备信任锚（刻意与发布版不同，别「对齐」掉）
 *
 * 发布版这条路径**没有**剥掉设备信任锚（`keepingDeviceTrustAnchorsFrom` 只在覆盖路径用），
 * 也就是说包里的更新通道会跟着进来；**本版主动保留本机信任锚**——`appUpdateMirrorPreset` /
 * `appUpdateMirrorUrlPrefix` 住在整机级 `AppGlobalSettingsStore`（44 键真源），
 * 不从包内取值，也不写回。这是安全加固，不是漏迁。
 */
internal fun applyImportAsNew(
    repository: TimetableRepository,
    pending: PendingImport,
): ApplyOutcome {
    val plan = pending.plan
    val before = repository.snapshot
    // 落盘前把「本机全局偏好」（外观 / 语言 / 更新通道…）抓下来：切档后活动档变成新档，
    // 而本仓传输包只携带 core 设置子集（`DataTransferPackageLogic.kt:63-67`），
    // 不铺这一步新档的镜像里就缺这些键、备份出去/旧读侧会当它们没设过。
    // 键表用整机级真源的公开清单 `AppGlobalSettingsStore.KEYS`（44 键，Dart `app_global_settings_service.dart:59-114`），
    // 值取自 `readRawSettings()` 的叠加视图（内嵌 + 全局真源，见 `TimetableStore:593`）。
    // 新建 / 复制档走的是同一条口子（`TimetableProfilesController.seedActiveSettings`）。
    val globalPreferences = repository.readRawSettings()
        .filterKeys { key -> key in AppGlobalSettingsStore.KEYS }
    val undoSnapshot = TransferUndoSnapshot(
        kind = TransferUndoScope.FULL_PROFILES,
        profiles = before.profiles,
        activeProfileId = before.activeProfileId,
        settings = before.settings,
        currentWeek = before.currentWeek,
        // 「导入为新课表」不碰日程规则 / 地点分组：null = 撤销时也不碰。
        scheduleDateRules = null,
        locationTimeGroups = null,
        // 全量导入的撤销会把档案表整份写回，每份档案的完整内嵌设置也要一起还原。
        profileSettingsById = repository.embeddedSettingsById(),
        // 模板表在 `reconcileTimeSchemes` 之前抓：as-new 会新建「<名> 时间」等模板，
        // 撤销/回滚必须整份写回，否则本机永久多出模板且无法回收。
        timeSchemes = before.timeSchemes,
    )
    val applied = runCatching {
        val nextName = DataTransferApplyLogic.resolvedProfileName(pending.info.profileName)
        // ① 包里的时间模板补进本机表，拿到「包 id → 本机 id」映射。
        val schemeIdMap = reconcileTimeSchemes(repository, plan.timeSchemes)
        // ② 设置对齐本机模板表（本机有 → 复用；节次签名相同 → 复用；都没有 → 新建「<名> 时间」）。
        val baseSettings = plan.settings
            ?.let { DataTransferApplyLogic.remapSettingsScheme(it, schemeIdMap) }
            ?: TimetableSettings.defaults()
        val now = LocalDateTime.now()
        val resolution = DataTransferApplyLogic.resolveSettingsAgainstSchemes(
            settings = baseSettings,
            schemes = repository.snapshot.timeSchemes,
            // 模板名 `<课表名> 时间`（发布版硬编码 `'$nextName 时间'`）走文案系统，
            // 不许新增硬编码中文（`CjkLiteralGateTest`）。
            fallbackSchemeName = TransferStrings.transferImportedTimeSchemeName.filled("name", nextName),
            newSchemeId = UUID.randomUUID().toString(),
            now = now,
        )
        val settings = resolution.schemeToCreate?.let { toCreate ->
            val created = repository.createTimeScheme(toCreate.name, toCreate.sections)
            // 仓储建出来的 id 才是真 id：以它为准重建设置（与 Dart 同一处意图）。
            resolution.settings.copy(
                activeTimeSchemeId = created.id,
                sections = created.sections.toList(),
            )
        } ?: resolution.settings
        // ③ 建新档 → 整份档案表 + 激活 id + 全局设置 / 周次，一次写、一次通知。
        val newProfile = DataTransferApplyLogic.planImportAsNew(
            plan = plan,
            profileName = nextName,
            settings = settings,
            schemes = repository.snapshot.timeSchemes,
            newProfileId = UUID.randomUUID().toString(),
            now = now,
            schemeIdMap = schemeIdMap,
        )
        repository.replaceAllProfilesAndSettings(
            profiles = before.profiles + newProfile,
            activeProfileId = newProfile.id,
            settings = settings,
            currentWeek = newProfile.currentWeek.toInt(),
        )
        // ⑤ 包里带了完整 settings 时，把非 core 键也铺进新档（core 键以解析后的
        //    模板/节次为准）。不这一步，「导入为新课表」只落 6 键、其余偏好回默认。
        plan.settingsJson?.let { raw ->
            // 同上：旧包可能带对方的整机偏好，别铺进本机档案镜像。
            val merged = LinkedHashMap(AppGlobalSettingsStore.stripGlobalKeys(raw))
            merged.putAll(settings.toJson())
            repository.replaceActiveProfileSettingsJson(merged)
        }
        // ④ 把本机全局偏好铺到新档（失败按快照整份回滚，不留「多一份档、外观是默认值」）。
        if (globalPreferences.isNotEmpty() && !repository.writeRawSettingsPatch(globalPreferences)) {
            error("seed_profile_settings_failed")
        }
        newProfile.id
    }
    return applied.fold(
        onSuccess = { createdProfileId ->
            ApplyOutcome.Applied(
                createdProfileId = createdProfileId,
                token = TransferUndoToken(
                    id = TransferEnvelope.newPackageId(),
                    snapshot = undoSnapshot,
                    createdAt = LocalDateTime.now(),
                ),
            )
        },
        onFailure = { error ->
            // 回滚结果不许吞：as-new 一路已落过模板 / 档案表 / 全局偏好多次盘，
            // 还原失败必须报 `import_rollback_incomplete`（发布版有同一用户可见码）。
            val restored = restoreFromSnapshot(repository, undoSnapshot)
            ApplyOutcome.Failed(
                code = when {
                    !restored -> "import_rollback_incomplete"
                    else -> error.message ?: "import_failed_invalid_file"
                },
            )
        },
    )
}

/**
 * 把包里带的时间模板并进本机模板表，返回「包 id → 本机 id」映射。
 *
 * 判据全部下沉到 [DataTransferApplyLogic.planTimeSchemeSteps]，但**只落 Create**：
 * - 同 id（Update）→ **一个字都不改本机模板**（2026-11-06 返工：旧实现会把本机模板的
 *   name/sections 用包里的覆盖掉，用户原有模板被改坏且回滚救不回；违背方案三段设计）；
 * - 节次签名相同（Reuse）→ 复用本机 id，不新建、不改写；
 * - 其余（Create）→ 新建一套。
 *
 * 该落哪些写的判据由 [DataTransferApplyLogic.timeSchemeStepsToCreate] 统一给出（可单测），
 * 这里不自己再判一遍，避免两处漂移。
 */
private fun reconcileTimeSchemes(
    repository: TimetableRepository,
    incoming: List<TimeScheme>,
): Map<String, String> {
    if (incoming.isEmpty()) return emptyMap()
    val mapping = LinkedHashMap<String, String>(incoming.size)
    val steps = DataTransferApplyLogic.planTimeSchemeSteps(
        current = repository.snapshot.timeSchemes,
        incoming = incoming,
    )
    // 复用：只记映射（id 相同/同签名都不需要新建，也不可能改本机那份）。
    for (step in steps) {
        if (step is DataTransferApplyLogic.TimeSchemeStep.Reuse) {
            mapping[step.incomingId] = step.localId
        }
    }
    // 新建：只落 Create；Update 一律跳过（见 KDoc）。
    for (step in DataTransferApplyLogic.timeSchemeStepsToCreate(steps)) {
        mapping[step.incomingId] = repository.createTimeScheme(step.name, step.sections).id
    }
    return mapping
}

/** 撤销一份导入：按快照种类整份写回（Dart `undoToken`）。 */
internal fun undoImport(repository: TimetableRepository, token: TransferUndoToken): Boolean =
    restoreFromSnapshot(repository, token.snapshot)

/**
 * 按快照整份写回。**撤销**与「导入失败回滚」共用这一份判据——两处需要还原的
 * 东西完全一样（时间模板表 / profiles / 活动档案内容 / 设置 / 当前周 / 日程 / 规则 / 分组），
 * 分成两份实现早晚会漂。
 *
 * 快照里的每一块都是**导入前本机的真实值**（不是「包里没带」），所以空列表也必须
 * 照写：否则撤销清不掉本次导入进来的日程，回滚也会留下半替换现场。
 *
 * **时间模板表先写回**（2026-11-06 返工）：导入第一步就会新建模板，不还原就永久留一套；
 * 先写模板表再写档案内容，任何内部按模板同步的路径看到的都是原始模板。
 *
 * ## 逐步尽力还原（2026-11-06 二轮返工）
 *
 * 发布版失败回滚是「每步各自 catch、继续还原剩余步骤」，最后按是否有失败决定报
 * `import_rollback_incomplete`；本函数照此改掉「一个 `runCatching` 包全部」的写法——
 * 旧写法第一笔写挂就整段中止，后面的步骤一个都不还原，等于半还原。
 * 与本仓 `LanTransferApplier.restoreState` 的「尽力补偿」同一口径。
 *
 * 返回值 = **所有步骤是否都成功**；任何一步失败都返回 false，调用方翻成
 * `import_rollback_incomplete`（用户可见）。单步失败不中断后续步骤。
 *
 * ## 已知差异（如实记，不装等价）
 *
 * 发布版**有** `runSettingsMirrorTransaction` 之类的事务包裹（整份恢复在事务里），
 * 本仓仓储是「多 key 独立落盘、没有跨 key 事务」（`TimetableRepository` 的 KDoc 自认）——
 * 所以这里只能**逐步尽力还原**，失败聚合报 `import_rollback_incomplete`，做不到发布版那种原子性。
 *
 * 发布版回滚还会还原 partnerBinding / signature / live 状态；但「导入为新课表」与
 * 「单课表/全量覆盖」这两条路径**根本不碰**那些（快照里也就没有它们），
 * 所以本函数不纳入——这是范围差异，不是漏迁。
 *
 * 另一处曾是的差异已经**消除**：`updateLocationTimeGroups(resync = true)` / `all_data` 会重排
 * **所有档案**的课程钟点，旧快照只抓活动档 ⇒ 其它档停在新钟点上（半还原）。现在这类路径
 * 由 `undoKindFor(..., rewritesAllProfiles = true)` 改抓 `FULL_PROFILES`，改多少档就还原多少档。
 */
private fun restoreFromSnapshot(
    repository: TimetableRepository,
    snapshot: TransferUndoSnapshot,
): Boolean {
    var allSucceeded = true

    // 单步失败只记账、继续走完剩余步骤（见 KDoc「逐步尽力还原」）。
    fun step(block: () -> Unit) {
        if (!runCatching(block).isSuccess) allSucceeded = false
    }

    // 模板表：null = 这份快照不负责它（老调用点），有值就整份写回。
    snapshot.timeSchemes?.let { schemes -> step { repository.replaceTimeSchemes(schemes) } }
    when (snapshot.kind) {
        TransferUndoScope.FULL_PROFILES -> {
            step {
                repository.replaceAllProfiles(
                    profiles = snapshot.profiles,
                    activeProfileId = snapshot.activeProfileId,
                    preferredEmbeddedSettings = snapshot.profileSettingsById.orEmpty(),
                )
            }
            snapshot.settings?.let { settings -> step { repository.updateSettings(settings) } }
            // 全量恢复写回过整机偏好（见 applyImport），撤销必须一起还原。
            snapshot.globalSettingsJson?.let { globals ->
                step { repository.writeRawSettingsPatch(globals) }
            }
            // 全量导入现在会写当前周（见 applyImport），撤销必须一起还原。
            step { repository.restoreCurrentWeek(snapshot.currentWeek) }
        }

        TransferUndoScope.ACTIVE_PROFILE_CONTENT -> {
            // 日程条目无条件写回（含空列表），理由见函数注释。
            step { repository.scheduleItems = snapshot.scheduleItems }
            step {
                repository.replaceActiveProfileContent(
                    courses = snapshot.courses,
                    tasks = snapshot.tasks,
                    exams = snapshot.exams,
                )
            }
            snapshot.settings?.let { settings -> step { repository.updateSettings(settings) } }
            // 完整设置原文（非 core 键）也要回到导入前，否则撤销只回滚一半。
            snapshot.settingsJson?.let { json -> step { repository.replaceActiveProfileSettingsJson(json) } }
            step { repository.setCurrentWeek(snapshot.currentWeek) }
            step { repository.persistActiveProfileState() }
        }
    }
    // 本次导入动过日程规则才还原（null = 没动过，别把本机规则抹了）。
    snapshot.scheduleDateRules?.let { rules -> step { repository.updateScheduleDateRules(rules) } }
    // 地点作息分组同理：导入会写它，撤销就得能一起回到原样。
    snapshot.locationTimeGroups?.let { groups -> step { repository.updateLocationTimeGroups(groups) } }
    return allSucceeded
}

