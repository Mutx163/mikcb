package com.mutx163.qingyu.pages.live

import com.mutx163.qingyu.app.*
import org.junit.Assert.*
import org.junit.Test

class AiLiveSettingsOperationsTest {
    @Test fun followModeExposesOnlyTheFollowSwitch() {
        assertEquals(listOf("follow_before"), LiveOperationCatalog.display(LiveDisplayState(), true).map { it.id })
        val independent = LiveDisplayState(duringEndFollowBeforeClass = false)
        assertTrue(LiveOperationCatalog.display(independent, true).any { it.id == "course_name" })
        assertFalse(LiveOperationCatalog.display(independent, true).any { it.id == "quick_action" })
    }
    @Test fun everyDisplayOperationWritesAndRemainsIdempotent() {
        val state = LiveDisplayState(enableMiuiIslandLabelImage = true,
            miuiIslandLabelStyle = MiuiIslandLabelStyle.ICON_AND_TEXT, beforeClassQuickAction = LiveBeforeClassQuickAction.SILENT)
        for (field in LiveOperationCatalog.display(state, false)) {
            val value: Any = when (field.schema["type"]) {
                "boolean" -> false
                "number" -> field.schema["maximum"]!!
                "array" -> listOf("location", "teacher")
                else -> (field.schema["enum"] as List<*>).last()!!
            }
            val next = field.apply(state, value)
            assertEquals(field.id, next, field.apply(next, value))
        }
    }
    @Test fun timingKeepsDuringAndBeforeEndSwitchesTogether() {
        val action = ReminderOperationCatalog.timing(ReminderTimingState()).first { it.id == "during_class" }
        val off = action.apply(ReminderTimingState(), false)
        assertFalse(off.liveEnableDuringClass)
        assertFalse(off.liveEnableBeforeEnd)
        assertEquals(off, action.apply(off, false))
    }
    @Test fun timingAndImageRangesMatchManualLimits() {
        val correction = ReminderOperationCatalog.timing(ReminderTimingState()).first { it.id == "correction_seconds" }
        assertTrue(runCatching { correction.apply(ReminderTimingState(), 31) }.isFailure)
        val size = LiveOperationCatalog.display(LiveDisplayState(enableMiuiIslandLabelImage = true), false).first { it.id == "label_size" }
        assertTrue(runCatching { size.apply(LiveDisplayState(), 33) }.isFailure)
    }
    @Test fun delayedDisplayAndTimingWritesKeepOtherNewFields() {
        val memory = InMemoryKeyValueStore()
        val store = TimetableStore(memory)
        val live = LiveDisplayStore(store)
        val before = live.loadDisplay(false)
        store.saveSettingsPatch(mapOf(LiveDisplayCodec.KEY_SHOW_LOCATION to false))
        live.saveDisplayChanges(before, before.withShowCourseName(false), false, live.activeProfileId)
        assertFalse(live.loadDisplay(false).showLocation)
        assertFalse(live.loadDisplay(false).showCourseName)
        val timing = live.loadReminderTiming()
        store.saveSettingsPatch(mapOf(LiveDisplayCodec.KEY_TIME_CORRECTION_SECONDS to 10))
        live.saveTimingChanges(timing, timing.copy(liveShowBeforeClassMinutes = 5), live.activeProfileId)
        assertEquals(10, live.loadReminderTiming().liveTimeCorrectionSeconds)
        assertEquals(5, live.loadReminderTiming().liveShowBeforeClassMinutes)
    }
    @Test fun beforeMinutesRejectValuesAbsentFromManualChoicesAndStatusRemainsAvailable() {
        val state = ReminderTimingState(liveEnableBeforeClass = true, liveEnableDuringClass = false, liveEnableBeforeEnd = false)
        val operation = ReminderOperationCatalog.timing(state).first { it.id == "before_minutes" }
        assertEquals(ReminderTimingLogic.BEFORE_CLASS_MINUTES_OPTIONS, operation.schema["enum"])
        for (invalid in listOf(2, 59, 5.5)) assertThrows(IllegalArgumentException::class.java) { operation.apply(state, invalid) }
        val off = state.copy(liveEnableBeforeClass = false)
        val status = ReminderOperationCatalog.timing(off).first { it.id == "status_notification" }.apply(off, true)
        assertTrue(status.liveShowDuringClassNotification)
    }

    @Test fun stableDisplayCatalogAllowsPrerequisiteThenChildInOneRequest() {
        val complete = LiveOperationCatalog.display(LiveDisplayState(), true, true).map { it.id }.toSet()
        var state = LiveDisplayState()
        state = LiveOperationCatalog.display(state, true).first { it.id == "follow_before" }.apply(state, false)
        state = LiveOperationCatalog.display(state, true).first { it.id == "label_image" }.apply(state, true)
        val size = LiveOperationCatalog.display(state, true).first { it.id == "label_size" }
        state = size.apply(state, 24.0)
        assertEquals(24.0, state.miuiIslandLabelFontSize, 0.0)
        assertTrue(complete.containsAll(LiveOperationCatalog.display(state, true).map { it.id }))
        assertFalse(LiveOperationCatalog.display(state, true).any { it.id == "logo_radius" })
        val withLogo = state.withMiuiIslandLabelStyle(MiuiIslandLabelStyle.ICON_AND_TEXT).withMiuiIslandLabelLogoPath("owned.png")
        assertTrue(LiveOperationCatalog.display(withLogo, true).any { it.id == "logo_radius" })
        val expanded = withLogo.withMiuiIslandExpandedIconMode(MiuiIslandExpandedIconMode.CUSTOM_IMAGE).withMiuiIslandExpandedIconPath("expanded.png")
        val mode = LiveOperationCatalog.display(expanded, true).first { it.id == "expanded_icon_mode" }
        val next = mode.apply(expanded, MiuiIslandExpandedIconMode.entries.first { it != MiuiIslandExpandedIconMode.CUSTOM_IMAGE }.wireValue())
        assertNull(next.miuiIslandExpandedIconPath)
    }
}
