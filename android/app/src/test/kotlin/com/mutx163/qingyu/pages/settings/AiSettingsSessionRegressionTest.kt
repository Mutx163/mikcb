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
        val now = LocalDateTime.of(2027, 1, 1, 0, 0)
        repository.replaceAllProfiles(listOf("original", "other").map {
            TimetableProfile(it, it, currentWeek = 1, createdAt = now, lastUsedAt = now)
        }, "original")
        val store = TimetableSettingsModelStore(TimetableStore(prefs), repository)
        val before = store.load()
        val ledger = SettingsEditSessionLedger(prefs)
        val originalProfileId = store.activeProfileId
        ledger.begin("editor", store.activeProfileId, before.toJsonPatch())
        val parent = before.copy(appTextScale = 1.3)
        store.saveChanges(before, parent)
        ledger.record("editor", SettingsOperations.changedFields(before.toJsonPatch(), parent.toJsonPatch()))
        val child = store.load().copy(homePageWallpaperAlignX = 0.7)
        val childBefore = store.load()
        store.saveChanges(childBefore, child)
        SettingsEditSessionLedger(prefs).record("editor", SettingsOperations.changedFields(childBefore.toJsonPatch(), child.toJsonPatch()))
        SettingsOperations(repository).update(store.activeProfileId) { it.copy(appTextScale = 1.5, enableHaptics = false) }
        repository.setActiveProfile("other")
        SettingsOperations(repository).update("other") { it.copy(homePageWallpaperAlignX = -0.4) }
        val restored = SettingsEditSessionLedger(prefs).rollback("editor", store)
        assertEquals(1.5, restored.appTextScale, 0.0)
        assertEquals(before.homePageWallpaperAlignX, restored.homePageWallpaperAlignX, 0.0)
        assertFalse(restored.enableHaptics)
        assertNull(prefs.getString("appearance_edit_session_editor"))
        assertEquals(-0.4, store.load().homePageWallpaperAlignX, 0.0)
        repository.setActiveProfile(requireNotNull(originalProfileId))
        assertEquals(before.homePageWallpaperAlignX, store.load().homePageWallpaperAlignX, 0.0)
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
        val countdown = SettingsOperationCatalog.assign(model, all.first { it.id == "homeWidget.showCountdown" }, true)
        assertTrue(SettingsOperationCatalog.rows(countdown).all { row -> all.any { it.id == row.id } })
        val lead = SettingsOperationCatalog.assign(countdown, all.first { it.id == "homeWidget.countdownLead" }, "30")
        val styled = SettingsOperationCatalog.assign(lead, all.first { it.id == "homeWidget.countdownStyle" }, "minute_only_cn")
        assertEquals(30, styled.widgetCountdownLeadMinutes)
        assertEquals("minute_only_cn", styled.widgetCountdownTextStyle)
    }

    @Test fun aiCancelAfterSwitchRestoresOnlyOwnedOriginalFields() {
        for (otherColor in listOf("#0000FF", "#FF0000")) {
            val prefs = InMemoryKeyValueStore()
            val repository = TimetableRepository(TimetableStore(prefs))
            val now = LocalDateTime.of(2027, 1, 1, 0, 0)
            repository.replaceAllProfiles(listOf("a", "b").map {
                TimetableProfile(it, it, currentWeek = 1, createdAt = now, lastUsedAt = now)
            }, "a")
            val operations = SettingsOperations(repository)
            operations.savePatch("a", mapOf("timetablePageBackgroundColor" to "#FFFFFF"))
            operations.beginPreview("a")
            operations.update("a") { it.copy(timetablePageBackgroundColor = "#FF0000", homePageWallpaperAlignX = 0.7, appTextScale = 1.3) }
            SettingsOperations(repository).update("a") { it.copy(homePageWallpaperAlignX = 0.2, sectionHeight = 90.0) }
            repository.setActiveProfile("b")
            SettingsOperations(repository).update("b") { it.copy(timetablePageBackgroundColor = otherColor, enableHaptics = false) }
            operations.cancelPreview()
            assertNull(operations.previewBaseline())
            assertEquals("b", repository.snapshot.activeProfileId)
            assertEquals(otherColor, operations.read().timetablePageBackgroundColor)
            assertFalse(operations.read().enableHaptics)
            repository.setActiveProfile("a")
            val restored = TimetableSettingsModelStore(TimetableStore(prefs)).load()
            assertEquals("#FFFFFF", restored.timetablePageBackgroundColor)
            assertEquals(0.2, restored.homePageWallpaperAlignX, 0.0)
            assertEquals(90.0, restored.sectionHeight, 0.0)
            assertEquals(1.0, restored.appTextScale, 0.0)
        }
    }

    @Test fun failedCrossProfileCancelRetainsAiAndManualCredentialsForRetry() {
        for (manual in listOf(false, true)) {
            val prefs = InMemoryKeyValueStore()
            var failWrites = false
            val boundary = object : KeyValueStore by prefs {
                override fun putString(key: String, value: String) {
                    if (failWrites && key == TimetableStore.KEY_PROFILES) throw java.io.IOException("disk full")
                    prefs.putString(key, value)
                }
            }
            val timetableStore = TimetableStore(boundary)
            val repository = TimetableRepository(timetableStore)
            val now = LocalDateTime.of(2027, 1, 1, 0, 0)
            repository.replaceAllProfiles(listOf("a", "b").map {
                TimetableProfile(it, it, currentWeek = 1, createdAt = now, lastUsedAt = now)
            }, "a")
            val operations = SettingsOperations(repository)
            val modelStore = TimetableSettingsModelStore(timetableStore, repository)
            val baseline = operations.read().toJsonPatch()
            val ledger = SettingsEditSessionLedger(prefs)
            if (manual) ledger.begin("retry", "a", baseline)
            if (!manual) operations.beginPreview("a")
            val patch = mapOf("homePageWallpaperAlignX" to 0.7)
            operations.savePatch("a", patch)
            if (manual) ledger.record("retry", patch)
            repository.setActiveProfile("b")
            failWrites = true
            assertThrows(java.io.IOException::class.java) {
                if (manual) ledger.rollback("retry", modelStore)
                if (!manual) operations.cancelPreview()
            }
            if (manual) assertNotNull(prefs.getString("appearance_edit_session_retry"))
            if (!manual) assertNotNull(operations.previewBaseline())
            failWrites = false
            if (manual) SettingsEditSessionLedger(prefs).rollback("retry", modelStore)
            if (!manual) operations.cancelPreview()
            repository.setActiveProfile("a")
            assertEquals(0.0, modelStore.load().homePageWallpaperAlignX, 0.0)
            assertNull(prefs.getString("appearance_edit_session_retry"))
            assertNull(operations.previewBaseline())
        }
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
