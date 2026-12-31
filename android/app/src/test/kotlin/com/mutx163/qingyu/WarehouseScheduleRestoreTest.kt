package com.mutx163.qingyu

import com.mutx163.qingyu.app.InMemoryKeyValueStore
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.calendar.ScheduleDateRuleApplyOutcome
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.pages.import.warehouse.WarehouseComboScheduleWriteBack
import com.mutx163.qingyu.pages.import.warehouse.WarehousePresetTimeSlotsWriteBack
import com.mutx163.qingyu.pages.schedule.ScheduleDateRuleAutoApplyHost
import com.mutx163.qingyu.pages.sync.SnapshotApplyResult
import com.mutx163.qingyu.pages.sync.SnapshotBuildResult
import com.mutx163.qingyu.pages.sync.TimetableSnapshotBridge
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WarehouseScheduleRestoreTest {
    private val lastDay = LocalDateTime.of(2026, 9, 30, 12, 0)
    private val prefs = InMemoryKeyValueStore()
    private val source = TimetableRepository(TimetableStore(prefs))
    private val base = WarehousePresetTimeSlotsWriteBack.applyPayload(
        source, """[{"number":1,"startTime":"14:00","endTime":"14:45"}]""", "基础",
    ) as WarehousePresetTimeSlotsWriteBack.PayloadResult.Applied

    private fun importSummer() {
        source.addCourse(Course(
            id = "physics", name = "物理", teacher = "李", location = "A101", dayOfWeek = 3,
            startSection = 1, endSection = 1, startTime = "14:00", endTime = "14:45",
        ))
        val first = source.snapshot.profiles.single()
        source.replaceAllProfilesAndSettings(listOf(first, first.copy(id = "second")), first.id, first.settings)
        val result = WarehouseComboScheduleWriteBack.applyPayload(
            source, """{"publicSchedules":[{
                "name":"夏令时","startDate":"2026-05-01","endDate":"2026-09-30",
                "timeSlots":[{"number":1,"startTime":"14:30","endTime":"15:15"}]
            }]}""", base.sections, base.schemeId, "基础", prefs, lastDay,
        )
        assertTrue(result is WarehouseComboScheduleWriteBack.PayloadResult.Applied)
    }

    @Test
    fun bothProfilesFollowTheImportedRuleImmediately() {
        importSummer()
        val reopened = TimetableRepository(TimetableStore(prefs))
        assertEquals(listOf("14:30", "14:30"), reopened.snapshot.profiles.map { it.courses.single().startTime })
        assertEquals(ScheduleDateRuleApplyOutcome.NotDue,
            ScheduleDateRuleAutoApplyHost.applyDue(reopened, prefs, lastDay).outcome)
    }

    @Test
    fun restoredSummerExpiresOnNewDeviceAfterRestart() {
        importSummer()
        val backup = TimetableSnapshotBridge.buildSnapshotBytes(source, "source", lastDay.toString())
            as SnapshotBuildResult.Success
        val target = InMemoryKeyValueStore()
        val restored = TimetableRepository(TimetableStore(target))
        assertEquals(SnapshotApplyResult.Applied, TimetableSnapshotBridge.applySnapshot(restored, backup.bytes))
        assertEquals(ScheduleDateRuleApplyOutcome.NotDue,
            ScheduleDateRuleAutoApplyHost.applyDue(restored, target, lastDay).outcome)
        assertFalse(restored.deleteTimeScheme(base.schemeId))
        assertEquals(listOf("14:30", "14:30"), restored.snapshot.profiles.map { it.courses.single().startTime })
        val reopened = TimetableRepository(TimetableStore(target))
        ScheduleDateRuleAutoApplyHost.applyDue(reopened, target, lastDay.plusDays(1))
        assertEquals(listOf("14:00", "14:00"), reopened.snapshot.profiles.map { it.courses.single().startTime })
        assertEquals(base.schemeId, reopened.snapshot.settings.activeTimeSchemeId)
    }
}
