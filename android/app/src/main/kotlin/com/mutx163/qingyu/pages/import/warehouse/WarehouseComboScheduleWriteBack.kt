package com.mutx163.qingyu.pages.import.warehouse

import com.mutx163.qingyu.app.KeyValueStore
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.calendar.ScheduleDateRuleAutoApply
import com.mutx163.qingyu.calendar.ScheduleDateRuleLogic
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.core.ScheduleDateRule
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.core.ServiceMessage
import com.mutx163.qingyu.core.clockMinutes
import com.mutx163.qingyu.core.validateSectionTimes
import java.time.LocalDateTime
import java.util.Locale
import java.util.UUID

/**
 * 上游 `shiguangBridgePromise.saveComboSchedule`（组合作息方案）的桥消息解包与落盘。
 *
 * ## 语义对齐（参考上游官方 shiguangschedule 与 `shiguang-bridge.d.ts`）
 *
 * - **前置条件**：本轮必须先成功 `savePresetTimeSlots`（宿主记录基础节次 [baseSections] 并传入），
 *   否则拒绝，不写任何数据；
 * - **差量合并**：`publicSchedules[i].timeSlots` 可以只写差异节次（如只写下午 9~16 节），
 *   未提供的节次由基础节次补齐；`number` 超出基础骨架节数时忽略（同上游 `mergeAndAlignTimeSlots`）；
 *   合并后的完整节次表必须过 `validateSectionTimes`（`end > start` 且节次间不重叠）；
 * - **日期区间**：每项 `startDate` / `endDate` 必须是合法的 `YYYY-MM-DD` 且 `start <= end`；
 * - **空 `publicSchedules`**：上游视为解绑组合、回到基础作息——本实现清除此前由本方法导入的规则，
 *   重新应用基础方案并返回成功；
 * - **与日期规则自动套用打通**：每个公共作息存为一条 `TimeScheme`（同名更新，避免重复导入攒副本），
 *   每条区间写入档案的 `ScheduleDateRule`（`ScheduleDateRuleAutoApply` 在后续每天首开时按今天日期
 *   自动换档）。只替换「本方法上次导入的规则」（ID 记录在 prefs [WAREHOUSE_COMBO_RULE_IDS_PREF_KEY]），
 *   **绝不清除用户手建的 `ScheduleDateRule`**。
 *
 * 重叠区间的优先级直接沿用 `ScheduleDateRuleLogic.match`（起始更晚 → 跨度更窄 → id 更小），
 * 保证「导入时立即套用」与「明天自动换档」选中的是同一条规则，不会在两者之间来回跳。
 */
data class WarehouseComboScheduleRequest(
    val requestId: String,
    val payload: String,
)

/** 桥接消息 → `saveComboSchedule` 请求；类型不符 / requestId 不可信 / payload 非字符串回 null。 */
fun warehouseComboScheduleRequest(raw: String?): WarehouseComboScheduleRequest? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    val parsed = MiniJson.tryParse(text) as? Map<*, *> ?: return null
    if (parsed["type"] != "saveComboSchedule") return null
    val requestId = (parsed["requestId"] as? String)?.trim().orEmpty()
    if (!isSafeWarehouseBridgeRequestId(requestId)) return null
    val payload = parsed["payload"] as? String ?: return null
    return WarehouseComboScheduleRequest(requestId = requestId, payload = payload)
}

/** 本方法上次导入的 `ScheduleDateRule.id` 列表（逗号分隔）在 prefs 里的键。 */
const val WAREHOUSE_COMBO_RULE_IDS_PREF_KEY: String = TimetableStore.KEY_WAREHOUSE_COMBO_RULE_IDS

/** 与 `ScheduleDateRuleAutoApplyHost.KEY_LAST_APPLIED_SIGNATURE` 同一个落盘键（L0 源码守卫对拍）。 */
const val WAREHOUSE_DATE_RULE_SIGNATURE_PREF_KEY: String = TimetableStore.KEY_DATE_RULE_SIGNATURE

object WarehouseComboScheduleWriteBack {

    sealed interface PayloadResult {
        data class Applied(
            val schemeIds: List<String>,
            val ruleCount: Int,
            val activeSchemeId: String,
        ) : PayloadResult

        /** payload 非对象、`publicSchedules` 非数组、日期/节次字段不合法。 */
        object InvalidFormat : PayloadResult

        /** 本轮尚未成功导入基础节次（或传入的基础节次为空）。 */
        object MissingBaseSections : PayloadResult

        /** 仓储写入或校验拒绝；[errorCode] 为仓储 service message 码（可空）。 */
        data class Failed(val errorCode: String?) : PayloadResult
    }

    /** 失败对应的稳定错误码（作为字符串回给 JS，由 JS 桥抛成 `Error`；非上屏文案，纯 ASCII 码）。 */
    fun failureCode(result: PayloadResult): String = when (result) {
        is PayloadResult.Failed -> result.errorCode ?: "warehouse_combo_schedule_failed"
        PayloadResult.InvalidFormat -> "warehouse_combo_schedule_invalid_format"
        PayloadResult.MissingBaseSections -> "warehouse_combo_schedule_base_missing"
        is PayloadResult.Applied -> "warehouse_combo_schedule_failed"
    }

    private data class ParsedSchedule(
        val label: String,
        val startDate: String,
        val endDate: String,
        val sections: List<SectionTime>,
    )

    /**
     * 解析、差量合并并落盘。
     *
     * @param baseSections 本轮 `savePresetTimeSlots` 成功写入的基础节次表
     * @param baseSchemeId 本轮 `savePresetTimeSlots` 写入/套用的方案 id（用于回退基础作息）
     * @param baseSchemeName 基础方案名（公共作息模板命名为 `"$baseSchemeName - <模板名>"`）
     */
    fun applyPayload(
        repository: TimetableRepository,
        payload: String,
        baseSections: List<SectionTime>,
        baseSchemeId: String?,
        baseSchemeName: String,
        prefs: KeyValueStore,
        now: LocalDateTime = LocalDateTime.now(),
        idFactory: () -> String = { UUID.randomUUID().toString() },
    ): PayloadResult {
        if (baseSections.isEmpty()) return PayloadResult.MissingBaseSections
        val decoded = MiniJson.tryParse(payload) as? Map<*, *> ?: return PayloadResult.InvalidFormat
        val rawSchedules = decoded["publicSchedules"] as? List<*> ?: return PayloadResult.InvalidFormat
        val baseId = baseSchemeId ?: repository.snapshot.timeSchemes.firstOrNull { it.name == baseSchemeName }?.id

        val previousIds = (prefs.getString(WAREHOUSE_COMBO_RULE_IDS_PREF_KEY) ?: "")
            .split(",")
            .filter { it.isNotBlank() }
            .toSet()

        val previousSchemeIds = repository.snapshot.scheduleDateRules
            .filter { it.id in previousIds }.map { it.timeSchemeId }.toSet()

        // 命中全局规则时与每日自动套用一致。解绑或处于空档时只收回原组合，保留其他手选方案。
        fun applyScheme(schemeId: String, rules: List<ScheduleDateRule>, allProfiles: Boolean): String? {
            val snapshot = repository.snapshot
            if (snapshot.profiles.isEmpty()) return repository.applyTimeScheme(schemeId)
            val scheme = snapshot.timeSchemes.firstOrNull { it.id == schemeId } ?: return "time_scheme_not_found"
            val affected = snapshot.profiles.filter { profile ->
                allProfiles || profile.id == snapshot.activeProfileId || profile.settings.activeTimeSchemeId in previousSchemeIds
            }.associateBy { it.id }
            val required = affected.values.maxOf { profile -> profile.courses.maxOfOrNull { it.endSection } ?: 0 }
            if (required > scheme.sections.size) {
                return ServiceMessage.encode("section_count_below_usage", linkedMapOf("requiredMaxSection" to required))
            }
            val profiles = snapshot.profiles.map { profile ->
                if (profile.id !in affected) return@map profile
                ScheduleDateRuleAutoApply.applyToProfile(
                    profile, scheme, snapshot.timeSchemes, snapshot.locationTimeGroups, rules,
                )
            }
            val active = profiles.first { it.id == snapshot.activeProfileId }
            repository.replaceAllProfilesAndSettings(profiles, active.id, active.settings)
            repository.clearCurrentLiveCourseId()
            return null
        }

        return try {
            if (rawSchedules.isEmpty()) {
                // 上游空 publicSchedules = 解绑组合回基础作息
                val kept = repository.snapshot.scheduleDateRules.filter { it.id !in previousIds }
                if (baseId != null) {
                    val applyErr = applyScheme(baseId, kept, allProfiles = false)
                    if (applyErr != null) return PayloadResult.Failed(applyErr)
                }
                if (previousIds.isNotEmpty()) repository.updateScheduleDateRules(kept)
                prefs.remove(WAREHOUSE_COMBO_RULE_IDS_PREF_KEY)
                prefs.remove(TimetableStore.KEY_WAREHOUSE_COMBO_BASE_SCHEME_ID)
                prefs.remove(WAREHOUSE_DATE_RULE_SIGNATURE_PREF_KEY)
                return PayloadResult.Applied(
                    emptyList(),
                    ruleCount = 0,
                    activeSchemeId = repository.snapshot.settings.activeTimeSchemeId.orEmpty(),
                )
            }

            val parsedList = mutableListOf<ParsedSchedule>()
            for ((index, rawItem) in rawSchedules.withIndex()) {
                val item = rawItem as? Map<*, *> ?: return PayloadResult.InvalidFormat
                val label = (item["name"] as? String)?.trim().orEmpty().ifEmpty { (index + 1).toString() }
                val startDate = (item["startDate"] as? String)?.trim().orEmpty()
                val endDate = (item["endDate"] as? String)?.trim().orEmpty()
                val start = ScheduleDateRuleLogic.parseIsoDate(startDate) ?: return PayloadResult.InvalidFormat
                val end = ScheduleDateRuleLogic.parseIsoDate(endDate) ?: return PayloadResult.InvalidFormat
                if (start.isAfter(end)) return PayloadResult.InvalidFormat

                val overrides = mutableMapOf<Int, SectionTime>()
                val rawSlots = when (val rawSlotsValue = item["timeSlots"]) {
                    null -> emptyList<Any?>()
                    is List<*> -> rawSlotsValue
                    else -> return PayloadResult.InvalidFormat
                }
                for (rawSlot in rawSlots) {
                    val slot = rawSlot as? Map<*, *> ?: return PayloadResult.InvalidFormat
                    val num = strictPositiveInt(slot["number"]) ?: return PayloadResult.InvalidFormat
                    val stText = (slot["startTime"] as? String)?.trim() ?: return PayloadResult.InvalidFormat
                    val etText = (slot["endTime"] as? String)?.trim() ?: return PayloadResult.InvalidFormat
                    val stMin = runCatching { clockMinutes(stText) }.getOrNull() ?: return PayloadResult.InvalidFormat
                    val etMin = runCatching { clockMinutes(etText) }.getOrNull() ?: return PayloadResult.InvalidFormat
                    if (etMin <= stMin) return PayloadResult.InvalidFormat
                    overrides[num] = SectionTime(formatClock(stMin), formatClock(etMin))
                }

                val merged = baseSections.mapIndexed { idx, base -> overrides[idx + 1] ?: base }
                if (validateSectionTimes(merged) != null) return PayloadResult.InvalidFormat
                parsedList.add(ParsedSchedule(label, startDate, endDate, merged))
            }

            if (baseId == null) return PayloadResult.Failed("warehouse_combo_schedule_no_active_scheme")
            val labelCounts = parsedList.groupingBy { it.label }.eachCount()
            val schedulesByName = parsedList.associateBy { item ->
                val name = "$baseSchemeName - ${item.label}"
                if (labelCounts[item.label] == 1) return@associateBy name
                "$name (${item.startDate} ~ ${item.endDate})"
            }
            if (schedulesByName.size != parsedList.size) return PayloadResult.InvalidFormat

            val newSchemeIds = mutableListOf<String>()
            val newRules = mutableListOf<ScheduleDateRule>()
            for ((fullName, item) in schedulesByName) {
                val existing = repository.snapshot.timeSchemes.firstOrNull { it.name == fullName }
                val schemeId = if (existing == null) {
                    repository.createTimeScheme(
                        name = fullName,
                        sections = item.sections,
                        applyToActiveProfile = false,
                    ).id
                } else {
                    val err = repository.updateTimeScheme(existing.id, existing.name, item.sections)
                    if (err != null) return PayloadResult.Failed(err)
                    existing.id
                }
                newSchemeIds.add(schemeId)
                newRules.add(
                    ScheduleDateRule(
                        id = idFactory(),
                        name = item.label,
                        timeSchemeId = schemeId,
                        startDate = item.startDate,
                        endDate = item.endDate,
                        enabled = true,
                    ),
                )
            }

            val newRuleIds = newRules.map { it.id }.toSet()
            val keptRules = repository.snapshot.scheduleDateRules.filter {
                it.id !in previousIds && it.id !in newRuleIds
            }
            val rules = keptRules + newRules

            // 套用与全局日期规则口径一致的当前方案：今天命中本组合规则用对应模板，
            // 不在任何区间则用基础作息（上游 comboBaseSlots 回落语义）。
            val snapshotNow = repository.snapshot
            val globalMatched = ScheduleDateRuleLogic.match(now, rules)
            val targetSchemeId = globalMatched?.timeSchemeId?.takeIf { id ->
                snapshotNow.timeSchemes.any { it.id == id }
            } ?: baseId

            val matched = globalMatched?.takeIf { it.timeSchemeId == targetSchemeId }
            val applyError = applyScheme(targetSchemeId, rules, allProfiles = matched != null)
            if (applyError != null) return PayloadResult.Failed(applyError)
            repository.updateScheduleDateRules(rules)
            prefs.putString(WAREHOUSE_COMBO_RULE_IDS_PREF_KEY, newRules.joinToString(",") { it.id })
            prefs.putString(TimetableStore.KEY_WAREHOUSE_COMBO_BASE_SCHEME_ID, baseId)

            // 与 ScheduleDateRuleAutoApply 的「本档期已套过」签名对齐：今天已生效的规则不在下次冷启动重复重排。
            matched?.let { prefs.putString(WAREHOUSE_DATE_RULE_SIGNATURE_PREF_KEY, ScheduleDateRuleLogic.appliedSignature(it)) }
                ?: prefs.remove(WAREHOUSE_DATE_RULE_SIGNATURE_PREF_KEY)

            PayloadResult.Applied(
                schemeIds = newSchemeIds,
                ruleCount = newRules.size,
                activeSchemeId = targetSchemeId,
            )
        } catch (error: java.util.concurrent.CancellationException) {
            throw error
        } catch (error: Exception) {
            PayloadResult.Failed(error.message)
        }
    }

    private fun strictPositiveInt(raw: Any?): Int? {
        val n = raw as? Number ?: return null
        val d = n.toDouble()
        if (!d.isFinite() || d != kotlin.math.floor(d)) return null
        val value = n.toInt()
        return if (value >= 1) value else null
    }

    private fun formatClock(minutes: Int): String {
        val h = minutes / 60
        val m = minutes % 60
        return String.format(Locale.US, "%02d:%02d", h, m)
    }
}
