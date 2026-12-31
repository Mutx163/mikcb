package com.mutx163.qingyu.pages.schedule

import com.mutx163.qingyu.app.InMemoryKeyValueStore
import com.mutx163.qingyu.app.KeyValueStore
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.calendar.ScheduleDateRuleApplyOutcome
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.ScheduleDateRule
import com.mutx163.qingyu.core.SectionTime
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException
import java.time.LocalDateTime

/**
 * [ScheduleDateRuleAutoApplyHost] 宿主层单测（纯 JVM，存储走 [InMemoryKeyValueStore] 替身）。
 *
 * 覆盖宿主的签名键读写、组合区间结束后的恢复，以及落盘失败回调。
 * 到点判定 / 批量套用的纯逻辑
 * 在 `calendar/ScheduleDateRuleAutoApply` 已有单测，这里不重复。
 */
class ScheduleDateRuleAutoApplyHostTest {

    /** 可开关的写盘失败替身：种子数据先正常写入，再把闸打开模拟磁盘满。 */
    private class FlakyWriteStore(private val delegate: KeyValueStore) : KeyValueStore by delegate {
        var failWrites = false

        private fun guard() {
            if (failWrites) throw IOException("disk full (fake)")
        }

        override fun putString(key: String, value: String) {
            guard(); delegate.putString(key, value)
        }

        override fun putInt(key: String, value: Int) {
            guard(); delegate.putInt(key, value)
        }

        override fun putLong(key: String, value: Long) {
            guard(); delegate.putLong(key, value)
        }

        override fun putBool(key: String, value: Boolean) {
            guard(); delegate.putBool(key, value)
        }

        override fun putStringList(key: String, value: List<String>) {
            guard(); delegate.putStringList(key, value)
        }

        override fun remove(key: String) {
            guard(); delegate.remove(key)
        }
    }

    @Test
    fun `签名键名与 Dart 侧冻结一致`() {
        assertEquals(
            "schedule_date_rule_last_applied_signature",
            ScheduleDateRuleAutoApplyHost.KEY_LAST_APPLIED_SIGNATURE,
        )
    }

    @Test
    fun `签名读写走 KeyValueStore 抽象：空白读成 null、写回空白即删键`() {
        val prefs = InMemoryKeyValueStore()
        val repository = TimetableRepository(TimetableStore(prefs))
        val port = RepositoryScheduleDateRulePort(repository, prefs)

        // 盘上是空白串时读成 null（与 Dart isNotBlank 口径一致）
        prefs.putString(ScheduleDateRuleAutoApplyHost.KEY_LAST_APPLIED_SIGNATURE, "   ")
        assertEquals(null, port.scheduleDateRuleLastAppliedSignature)

        // 非空白正常读回
        port.scheduleDateRuleLastAppliedSignature = "r1|s1|2026-11-02|2027-04-30"
        assertEquals("r1|s1|2026-11-02|2027-04-30", port.scheduleDateRuleLastAppliedSignature)

        // 写回空白 = 清除该键，盘上不留空白串
        port.scheduleDateRuleLastAppliedSignature = " "
        assertEquals(
            false,
            prefs.contains(ScheduleDateRuleAutoApplyHost.KEY_LAST_APPLIED_SIGNATURE),
        )
    }

    @Test
    fun `手建规则跨年后保留默认作息并优先提示紧接的下一条规则`() {
        val prefs = InMemoryKeyValueStore()
        val repository = TimetableRepository(TimetableStore(prefs))
        val winter = repository.createTimeScheme("冬季")
        val spring = repository.createTimeScheme("春季")
        val rule = ScheduleDateRule("w", "冬季", winter.id, "2026-12-01", "2026-12-31")
        val next = ScheduleDateRule("s", "春季", spring.id, "2027-01-01", "2027-03-31")
        repository.updateScheduleDateRules(listOf(rule))
        val last = LocalDateTime.of(2026, 12, 31, 23, 59, 59)
        ScheduleDateRuleAutoApplyHost.applyDue(repository, prefs, last)
        val midnight = last.plusSeconds(1)
        assertEquals(ScheduleDateRuleApplyOutcome.NotDue,
            ScheduleDateRuleAutoApplyHost.applyDue(repository, prefs, midnight).outcome)
        assertEquals(winter.id, repository.snapshot.settings.activeTimeSchemeId)
        assertEquals("结束后不会自动切回。可另设从 2027-01-01 开始的规则。",
            repository.snapshot.ruleEndHint(rule, prefs))
        repository.updateScheduleDateRules(listOf(rule, next))
        assertEquals("2027-01-01 起使用春季", repository.snapshot.ruleEndHint(rule, prefs))
        ScheduleDateRuleAutoApplyHost.applyDue(repository, prefs, midnight)
        assertEquals(spring.id, repository.snapshot.settings.activeTimeSchemeId)
    }

    @Test
    fun `组合区间结束后重启只恢复仍使用该作息的课表且不重复恢复`() {
        val prefs = InMemoryKeyValueStore()
        val repository = TimetableRepository(TimetableStore(prefs))
        val base = repository.createTimeScheme("基础", listOf(SectionTime("14:00", "14:45")), true)
        val summer = repository.createTimeScheme("夏季", listOf(SectionTime("14:30", "15:15")))
        repository.addCourse(Course(
            id = "physics", name = "大学物理", teacher = "李", location = "A101",
            dayOfWeek = 1, startSection = 1, endSection = 1, startTime = "14:00", endTime = "14:45",
        ))
        val rule = ScheduleDateRule("summer", "夏季", summer.id, "2026-05-01", "2026-09-30")
        repository.updateScheduleDateRules(listOf(rule))
        prefs.putString("warehouse_combo_schedule_rule_ids", rule.id)
        prefs.putString("warehouse_combo_base_scheme_id", base.id)
        val lastDay = LocalDateTime.of(2026, 9, 30, 10, 0)
        val expired = lastDay.plusDays(1)
        ScheduleDateRuleAutoApplyHost.applyDue(repository, prefs, lastDay)
        assertEquals("14:30", repository.snapshot.courses.single().startTime)
        assertEquals("规则生效后，仍使用此作息的课表从 2026-10-01 起切回基础", repository.snapshot.ruleEndHint(rule, prefs))
        assertEquals(false, repository.deleteTimeScheme(base.id))
        val summerProfile = repository.snapshot.profiles.single()
        val manual = repository.createTimeScheme("手动")
        val other = summerProfile.copy(
            id = "other",
            settings = summerProfile.settings.copy(activeTimeSchemeId = manual.id),
        )
        repository.replaceAllProfilesAndSettings(listOf(summerProfile, other), summerProfile.id, summerProfile.settings)
        val reopened = TimetableRepository(TimetableStore(prefs))
        val restored = ScheduleDateRuleAutoApplyHost.applyDue(reopened, prefs, expired)
        assertEquals(ScheduleDateRuleApplyOutcome.Applied, restored.outcome)
        assertEquals(base.id, reopened.snapshot.settings.activeTimeSchemeId)
        assertEquals(manual.id, reopened.snapshot.profiles.single { it.id == "other" }.settings.activeTimeSchemeId)
        assertEquals("14:00", reopened.snapshot.courses.single().startTime)
        reopened.applyTimeScheme(summer.id)
        val repeated = ScheduleDateRuleAutoApplyHost.applyDue(reopened, prefs, expired)
        assertEquals(ScheduleDateRuleApplyOutcome.NotDue, repeated.outcome)
        assertEquals(summer.id, reopened.snapshot.settings.activeTimeSchemeId)
    }

    @Test
    fun `导入作息到期不覆盖手动切换的模板`() {
        val prefs = InMemoryKeyValueStore()
        val repository = TimetableRepository(TimetableStore(prefs))
        val base = repository.createTimeScheme("基础")
        val summer = repository.createTimeScheme("夏季")
        val manual = repository.createTimeScheme("手动")
        val rule = ScheduleDateRule("summer", "夏季", summer.id, "2026-05-01", "2026-09-30")
        repository.updateScheduleDateRules(listOf(rule))
        prefs.putString("warehouse_combo_schedule_rule_ids", rule.id)
        prefs.putString("warehouse_combo_base_scheme_id", base.id)
        val lastDay = LocalDateTime.of(2026, 9, 30, 10, 0)
        ScheduleDateRuleAutoApplyHost.applyDue(repository, prefs, lastDay)
        repository.applyTimeScheme(manual.id)
        ScheduleDateRuleAutoApplyHost.applyDue(repository, prefs, lastDay.plusDays(1))
        assertEquals(manual.id, repository.snapshot.settings.activeTimeSchemeId)
        repository.updateScheduleDateRules(listOf(rule.copy(enabled = false)))
        assertEquals(false, repository.deleteTimeScheme(base.id))
        repository.updateScheduleDateRules(emptyList())
        assertEquals(true, repository.deleteTimeScheme(base.id))
    }

    @Test
    fun `落盘失败吞成 NotDue 并回调 onPersistError，内存保持套用前原样`() {
        val store = FlakyWriteStore(InMemoryKeyValueStore())
        val repository = TimetableRepository(TimetableStore(store))
        val scheme = repository.createTimeScheme("夏令作息")
        repository.updateScheduleDateRules(
            listOf(
                ScheduleDateRule(
                    id = "r1",
                    name = "夏令时",
                    timeSchemeId = scheme.id,
                    startDate = "2026-11-02",
                    endDate = "2026-11-02",
                ),
            ),
        )
        val settingsBefore = repository.snapshot.settings
        store.failWrites = true

        val errors = mutableListOf<IOException>()
        val result = ScheduleDateRuleAutoApplyHost.applyDue(
            repository = repository,
            prefs = store,
            now = LocalDateTime.of(2026, 11, 2, 10, 0),
            onPersistError = { errors.add(it) },
        )

        // 当天命中规则、本应套用，但落盘失败 ⇒ 吞成 NotDue，不炸调用方
        assertEquals(ScheduleDateRuleApplyOutcome.NotDue, result.outcome)
        assertEquals(1, errors.size)
        // 「先落盘、成功才改内存」：失败时内存不得被套用结果污染
        assertEquals(settingsBefore, repository.snapshot.settings)
    }
}
