package com.mutx163.qingyu.pages.schedule

import com.mutx163.qingyu.app.KeyValueStore
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.calendar.ScheduleDateRuleAutoApply
import com.mutx163.qingyu.calendar.ScheduleDateRuleAutoApplyPort
import com.mutx163.qingyu.calendar.ScheduleDateRuleApplyResult
import com.mutx163.qingyu.calendar.ScheduleDateRuleApplyOutcome
import com.mutx163.qingyu.calendar.ScheduleDateRuleLogic
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.LocationTimeGroup
import com.mutx163.qingyu.core.ScheduleDateRule
import com.mutx163.qingyu.core.TimeScheme
import com.mutx163.qingyu.core.TimeSchemeLogic
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.core.TimetableSettings
import java.io.IOException
import java.time.LocalDateTime

/**
 * 把 [ScheduleDateRuleAutoApplyPort] 接到 `TimetableRepository` + 存档 prefs 上。
 *
 * 纯逻辑在 `calendar/ScheduleDateRuleAutoApply.kt`（已 L0 单测钉住）；这里只做两件事：
 * 读仓储快照、把「已套用签名」按 Dart 的原键写到盘上，方便壳在冷启动 / 规则保存后调用。
 *
 * 为什么签名单独存 prefs 而不是塞进设置模型：Dart 侧也是独立的
 * `schedule_date_rule_last_applied_signature` 键（`timetable_provider.dart`），
 * 同一档期只套一次靠的就是它；放进设置模型会被「设置重置」顺手清掉，导致重启后再套一遍。
 */
class RepositoryScheduleDateRulePort(
    private val repository: TimetableRepository,
    private val prefs: KeyValueStore,
) : ScheduleDateRuleAutoApplyPort {

    private val snapshot get() = repository.snapshot

    override val scheduleDateRules: List<ScheduleDateRule> get() = snapshot.scheduleDateRules
    override val timeSchemes: List<TimeScheme> get() = snapshot.timeSchemes
    override val profiles: List<TimetableProfile> get() = snapshot.profiles
    override val activeProfileId: String? get() = snapshot.activeProfileId
    override val courses: List<Course> get() = snapshot.courses
    override val settings: TimetableSettings get() = snapshot.settings
    override val locationTimeGroups: List<LocationTimeGroup> get() = snapshot.locationTimeGroups

    override var scheduleDateRuleLastAppliedSignature: String?
        get() = prefs.getString(ScheduleDateRuleAutoApplyHost.KEY_LAST_APPLIED_SIGNATURE)
            ?.takeIf { it.isNotBlank() }
        set(value) {
            if (value.isNullOrBlank()) {
                prefs.remove(ScheduleDateRuleAutoApplyHost.KEY_LAST_APPLIED_SIGNATURE)
            } else {
                prefs.putString(ScheduleDateRuleAutoApplyHost.KEY_LAST_APPLIED_SIGNATURE, value)
            }
        }

    override fun persistTimetableState(
        profiles: List<TimetableProfile>,
        settings: TimetableSettings,
    ) {
        repository.replaceAllProfilesAndSettings(
            profiles = profiles,
            activeProfileId = repository.snapshot.activeProfileId,
            settings = settings,
        )
    }

    override fun saveScheduleDateRuleLastAppliedSignature(signature: String) {
        prefs.putString(ScheduleDateRuleAutoApplyHost.KEY_LAST_APPLIED_SIGNATURE, signature)
    }

    /**
     * 云同步不需要单独通知：仓储变更本身会通过 `observe` 推给已经订阅它的
     * `CloudSyncController`（[persistTimetableState] 里已经 `notifyStateChanged`）。
     * 在这里再调一次只会让 UI 重渲染两遍。
     */
    override fun notifySyncDataChanged() = Unit

    override fun notifyStateChanged() {
        repository.notifyStateChanged()
    }

    override fun clearCurrentLiveCourseId() {
        repository.clearCurrentLiveCourseId()
    }
}

/**
 * 壳侧入口：到了日期规则的生效日就套用作息。
 *
 * 调用点（与 Dart `timetable_provider.dart` 对齐）：
 * - 启动安装提醒后、跨日或隔夜回到前台时；
 * - 日期规则新增 / 修改 / 删除保存成功之后各一次。
 */
object ScheduleDateRuleAutoApplyHost {

    /** 与 Dart `schedule_date_rule_last_applied_signature` 同一个键。 */
    const val KEY_LAST_APPLIED_SIGNATURE = "schedule_date_rule_last_applied_signature"

    fun applyDue(
        repository: TimetableRepository,
        prefs: KeyValueStore,
        now: LocalDateTime = LocalDateTime.now(),
        onPersistError: (IOException) -> Unit = {},
    ): ScheduleDateRuleApplyResult {
        return try {
            val port = RepositoryScheduleDateRulePort(repository, prefs)
            val result = ScheduleDateRuleAutoApply.applyDue(port, now)
            if (result.outcome != ScheduleDateRuleApplyOutcome.NotDue) return result

            // 手建规则只在开始时套用。仅还原上次实际命中且已经结束的教务组合区间。
            val signature = port.scheduleDateRuleLastAppliedSignature ?: return result
            val baseId = prefs.getString(TimetableStore.KEY_WAREHOUSE_COMBO_BASE_SCHEME_ID) ?: return result
            val importedIds = prefs.getString(TimetableStore.KEY_WAREHOUSE_COMBO_RULE_IDS)?.split(',') ?: return result
            val snapshot = repository.snapshot
            val expired = snapshot.scheduleDateRules.firstOrNull {
                it.enabled && it.id in importedIds && ScheduleDateRuleLogic.appliedSignature(it) == signature &&
                    it.endDate < now.toLocalDate().toString()
            } ?: return result
            val affected = snapshot.profiles.filter { it.settings.activeTimeSchemeId == expired.timeSchemeId }
            if (affected.isEmpty()) {
                port.scheduleDateRuleLastAppliedSignature = null
                return result
            }
            val base = snapshot.timeSchemes.firstOrNull { it.id == baseId }
                ?: return ScheduleDateRuleApplyResult(ScheduleDateRuleApplyOutcome.SchemeMissing)
            val required = affected.maxOf { profile -> profile.courses.maxOfOrNull { it.endSection } ?: 0 }
            if (required > base.sections.size) {
                return ScheduleDateRuleApplyResult(ScheduleDateRuleApplyOutcome.SectionOverflow, required, base.sections.size)
            }
            val profiles = snapshot.profiles.map { profile ->
                if (profile.settings.activeTimeSchemeId != expired.timeSchemeId) return@map profile
                val settings = profile.settings.copy(activeTimeSchemeId = baseId, sections = base.sections)
                profile.copy(
                    settings = settings,
                    courses = TimeSchemeLogic.syncCoursesWithEffectiveTimeSchemes(
                        source = profile.courses,
                        schemes = snapshot.timeSchemes,
                        settings = settings,
                        locationTimeGroups = snapshot.locationTimeGroups,
                        scheduleDateRules = snapshot.scheduleDateRules,
                    ),
                )
            }
            val active = profiles.first { it.id == snapshot.activeProfileId }
            repository.replaceAllProfilesAndSettings(profiles, active.id, active.settings)
            port.clearCurrentLiveCourseId()
            port.scheduleDateRuleLastAppliedSignature = null
            ScheduleDateRuleApplyResult(ScheduleDateRuleApplyOutcome.Applied)
        } catch (error: IOException) {
            // 落盘失败（磁盘满）：不能让冷启动 LaunchedEffect / 规则保存后的后台协程炸掉
            // （两处调用点都不在本文件的写作用域内，只能在共同入口兜）。
            // 签名没写成功 ⇒ 下次冷启动仍判「该套」自动重试；内存已被仓储契约保持原样。
            // NotDue 在这里表示「本次未生效」，调用方目前不消费返回值。
            //
            // 错误上报走注入回调而不是直接 `android.util.Log`：本文件被 L0 纯 JVM 单测
            // 收编（scripts/test-kotlin-module.ps1 拿不到 Android 类型），仓库又没有
            // 现成的 JVM 错误日志口（`logEvent` 族是空埋点）。默认不动作；生产壳要
            // 记日志时传 `{ Log.e("ScheduleDateRuleAutoApply", "...", it) }` 即可，
            // 两个壳调用点不传也能编过（诊断缺口见提交说明与 .agents/notes/）。
            onPersistError(error)
            ScheduleDateRuleApplyResult(ScheduleDateRuleApplyOutcome.NotDue)
        }
    }
}
