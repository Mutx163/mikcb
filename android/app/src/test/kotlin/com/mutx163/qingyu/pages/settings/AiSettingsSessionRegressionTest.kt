package com.mutx163.qingyu.pages.settings

import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.TimetableProfile
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class AiSettingsSessionRegressionTest {
    @Test fun explicitChildCredentialsSurviveRecreationAndCancelPreservesLaterWrites() {
        val prefs = InMemoryKeyValueStore()
        val repository = TimetableRepository(TimetableStore(prefs))
        val store = TimetableSettingsModelStore(TimetableStore(prefs), repository)
        val before = store.load()
        val ledger = SettingsEditSessionLedger(prefs)
        ledger.begin("editor", store.activeProfileId, before.toJsonPatch())
        val parent = before.copy(appTextScale = 1.3)
        store.saveChanges(before, parent)
        ledger.record("editor", SettingsOperations.changedFields(before.toJsonPatch(), parent.toJsonPatch()))
        val child = store.load().copy(homePageWallpaperAlignX = 0.7)
        val childBefore = store.load()
        store.saveChanges(childBefore, child)
        SettingsEditSessionLedger(prefs).record("editor", SettingsOperations.changedFields(childBefore.toJsonPatch(), child.toJsonPatch()))
        SettingsOperations(repository).update(store.activeProfileId) { it.copy(appTextScale = 1.5, enableHaptics = false) }
        val restored = SettingsEditSessionLedger(prefs).rollback("editor", store)
        assertEquals(1.5, restored.appTextScale, 0.0)
        assertEquals(before.homePageWallpaperAlignX, restored.homePageWallpaperAlignX, 0.0)
        assertFalse(restored.enableHaptics)
        assertNull(prefs.getString("appearance_edit_session_editor"))
    }

    @Test fun delayedFlushDoesNotWriteAnotherProfileAfterSwitch() {
        val prefs = InMemoryKeyValueStore()
        val repository = TimetableRepository(TimetableStore(prefs))
        val now = LocalDateTime.of(2027, 1, 1, 0, 0)
        repository.replaceAllProfiles(listOf("a", "b").map { TimetableProfile(it, it, currentWeek = 1, createdAt = now, lastUsedAt = now) }, "a")
        val store = TimetableSettingsModelStore(TimetableStore(prefs), repository)
        val before = store.load()
        val queue = PendingSettingsEdits(store, store.activeProfileId)
        queue.schedule(before, before.copy(sectionHeight = 90.0))
        repository.setActiveProfile("b")
        assertThrows(IllegalStateException::class.java) { queue.flush() }
        assertEquals(before.sectionHeight, store.load().sectionHeight, 0.0)
    }

    @Test fun stableCatalogIncludesControlsBehindPrerequisites() {
        val all = SettingsOperationCatalog.allRows(true)
        assertEquals(all.size, all.map { it.id }.toSet().size)
        val model = TimetableSettingsModel(frostedBlurEnabled = false)
        val after = SettingsOperationCatalog.assign(model, SettingsOperationCatalog.rows(model).first { it.id == "material.general.glassMode.row" }, GlassModeChoice.LIQUID_GLASS.value)
        assertTrue(SettingsOperationCatalog.rows(after).all { row -> all.any { it.id == row.id } })
    }

    @Test fun wallpaperUndoIsBoundedConsumedAndRejectsInterveningHistory() {
        var now = 0L
        val undo = WallpaperHistoryUndoLedger { now }
        val old = WallpaperHistoryRowModel("old", 0.0, 0.0, 1.0, 1L)
        val newer = old.copy(key = "new")
        undo.record("old", "a", listOf(old), emptyList())
        assertThrows(IllegalStateException::class.java) { undo.consume("old", "a", listOf(newer)) }
        undo.record("old", "a", listOf(old), emptyList())
        assertEquals(listOf(old), undo.consume("old", "a", emptyList()))
        assertThrows(IllegalArgumentException::class.java) { undo.consume("old", "a", emptyList()) }
        undo.record("old", "a", listOf(old), emptyList())
        now = 2501
        assertThrows(IllegalStateException::class.java) { undo.consume("old", "a", emptyList()) }
    }
}
