package com.mutx163.qingyu.app

import org.junit.Assert.*
import org.junit.Test

class ProfileSettingsUpdateTest {
    @Test fun transformReadsLatestValuesAndNotificationRunsOutsideRepositoryLock() {
        val raw = InMemoryKeyValueStore()
        val repository = TimetableRepository(TimetableStore(raw))
        val profileId = repository.snapshot.activeProfileId
        repository.updateSettingsPatch(mapOf("sectionHeight" to 70L, "timeColumnWidth" to 40L))
        var notifications = 0
        repository.observe {
            assertFalse(Thread.holdsLock(repository))
            assertEquals(71L, (repository.settingsJson()["sectionHeight"] as Number).toLong())
            notifications++
        }
        repository.updateSettingsForProfile(profileId) { before ->
            assertTrue(Thread.holdsLock(repository))
            before + ("sectionHeight" to (before["sectionHeight"] as Number).toLong() + 1)
        }
        assertEquals(1, notifications)
        assertEquals(40L, (repository.settingsJson()["timeColumnWidth"] as Number).toLong())
        assertEquals(71L, (TimetableStore(raw).loadSettingsJson()["sectionHeight"] as Number).toLong())
    }

    @Test fun staleProfileCannotChangeLocalFieldsButCanChangeOnlyGlobalFields() {
        val repository = TimetableRepository(TimetableStore(InMemoryKeyValueStore()))
        val before = repository.settingsJson()
        assertThrows(IllegalStateException::class.java) {
            repository.updateSettingsForProfile("stale") { it + ("semesterWeekCount" to 16L) }
        }
        assertEquals(before, repository.settingsJson())
        val key = AppGlobalSettingsStore.KEYS.first()
        repository.updateSettingsForProfile("stale") { it + (key to "test-value") }
        assertEquals("test-value", repository.settingsJson()[key])
    }

    @Test fun unchangedTransformDoesNotNotifyOrRejectStaleNoOp() {
        val repository = TimetableRepository(TimetableStore(InMemoryKeyValueStore()))
        var notifications = 0
        repository.observe { notifications++ }
        repository.updateSettingsForProfile("stale") { it }
        assertEquals(0, notifications)
    }
}
