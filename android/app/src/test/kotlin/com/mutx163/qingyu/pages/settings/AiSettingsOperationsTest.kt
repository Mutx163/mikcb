package com.mutx163.qingyu.pages.settings

import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.TimetableProfile
import org.junit.Assert.*
import org.junit.Test

class AiSettingsOperationsTest {
    @Test fun closingTwiceStaysClosedAndEachVisibleOperationHasARealWrite() {
        val model = TimetableSettingsModel()
        val row = SettingsOperationCatalog.rows(model).first { it.id == "general.haptics" }
        val off = SettingsOperationCatalog.assign(model, row, false)
        assertFalse(off.enableHaptics)
        assertEquals(off, SettingsOperationCatalog.assign(off, row.copy(switchValue = false), false))
        for (visible in SettingsOperationCatalog.rows(model)) {
            assertTrue("No write for ${visible.id}", SettingsOperationCatalog.changedKeys(model, visible).isNotEmpty())
        }
    }
    @Test fun hiddenAndUnsupportedControlsStayUnavailable() {
        val rows = SettingsOperationCatalog.rows(TimetableSettingsModel())
        assertFalse(rows.any { it.id == "general.homePullImport" || it.id == "timetablePage.screenshotShare" })
        assertTrue(SettingsOperationCatalog.rows(TimetableSettingsModel(), true).any { it.id == "timetablePage.screenshotShare" })
    }
    @Test fun disabledRowsRejectChangesAndSlidersRespectPageRange() {
        val model = TimetableSettingsModel().copy(timetableAutoFitSectionHeight = true)
        val row = SettingsOperationCatalog.rows(model).first { it.id == "timetablePage.sectionHeight" }
        assertFalse(row.enabled)
        assertTrue(runCatching { SettingsOperationCatalog.assign(model, row, 68) }.isFailure)
        val speed = SettingsOperationCatalog.rows(model).first { it.id == "general.transitionSpeed" }
        assertTrue(runCatching { SettingsOperationCatalog.assign(model, speed, 8) }.isFailure)
    }
    @Test fun arrangementsAreIdempotentAndRejectOverCapacityOrHiddenItems() {
        val model = TimetableSettingsModel()
        val moved = SettingsOperationCatalog.arrange(model, "menu", "before", "support", "update", null)
        assertEquals(moved, SettingsOperationCatalog.arrange(moved, "menu", "before", "support", "update", null))
        assertEquals("support", moved.homeGridMenuActions.first())
        assertTrue(runCatching { SettingsOperationCatalog.arrange(model, "menu", "add", "tasks", null, null) }.isFailure)
        assertTrue(runCatching { SettingsOperationCatalog.arrange(model, "dock", "add", "invalid", null, null) }.isFailure)
        assertTrue(runCatching { SettingsOperationCatalog.arrange(model, "menu", "order", null, null, listOf("settings")) }.isFailure)
    }
    @Test fun delayedSliderPatchPreservesNewAiFieldAndFlushUsesProfileIdentity() {
        val memory = InMemoryKeyValueStore()
        val store = TimetableStore(memory)
        val repository = TimetableRepository(store)
        val operations = SettingsOperations(repository)
        val modelStore = TimetableSettingsModelStore(store, repository)
        val before = modelStore.load()
        val sliderDraft = before.copy(pageTransitionSpeed = 1.5)
        operations.update(repository.snapshot.activeProfileId) { it.copy(enableHaptics = false) }
        val queue = PendingSettingsEdits(modelStore, repository.snapshot.activeProfileId)
        queue.schedule(before, sliderDraft)
        queue.flush()
        val actual = modelStore.load()
        assertFalse(actual.enableHaptics)
        assertEquals(1.5, actual.pageTransitionSpeed, 0.0)
        assertFalse(TimetableSettingsModelStore(TimetableStore(memory)).load().enableHaptics)
    }
    @Test fun profileBoundFieldsRefuseStaleProfileWhileGlobalFieldsWork() {
        val repository = TimetableRepository(TimetableStore(InMemoryKeyValueStore()))
        val operations = SettingsOperations(repository)
        assertTrue(runCatching { operations.update("old-profile") { it.copy(courseCardShowTeacher = false) } }.isFailure)
        operations.update("old-profile") { it.copy(enableHaptics = false) }
        assertFalse(operations.read().enableHaptics)
    }
    @Test fun failedPersistenceDoesNotReturnSuccess() {
        val memory = InMemoryKeyValueStore()
        val repository = TimetableRepository(TimetableStore(memory))
        val failing = object : KeyValueStore by memory {
            override fun putString(key: String, value: String) { throw java.io.IOException("disk full") }
        }
        val broken = TimetableRepository(TimetableStore(failing))
        assertTrue(runCatching { SettingsOperations(broken).update(broken.snapshot.activeProfileId) { it.copy(enableHaptics = false) } }.isFailure)
    }
    @Test fun settingsEntryCannotBeRemoved() {
        assertThrows(IllegalArgumentException::class.java) {
            SettingsOperationCatalog.arrange(TimetableSettingsModel(), "menu", "remove", "settings", null, null)
        }
    }
    @Test fun cancelFromSaveNotificationAlreadyOwnsTheCommittedPreviewFields() {
        val repository = TimetableRepository(TimetableStore(InMemoryKeyValueStore()))
        val operations = SettingsOperations(repository)
        val profileId = repository.snapshot.activeProfileId
        val before = operations.read().enableHaptics
        operations.beginPreview(profileId)
        var cancelled = false
        repository.observe {
            if (!cancelled) {
                cancelled = true
                operations.cancelPreview()
            }
        }
        operations.update(profileId) { it.copy(enableHaptics = !before) }
        assertEquals(before, operations.read().enableHaptics)
    }

}
