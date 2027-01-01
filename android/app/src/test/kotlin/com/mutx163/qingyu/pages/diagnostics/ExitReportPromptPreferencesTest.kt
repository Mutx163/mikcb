package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.app.InMemoryKeyValueStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExitReportPromptPreferencesTest {
    private val store = InMemoryKeyValueStore()

    private fun crash(at: Long) = ExitEventRecord(at, 4, "JAVA_CRASH", null, null)

    @Test fun disabledLoggingDoesNotOfferAnExitReport() {
        val preferences = ExitReportPromptPreferences(store)
        preferences.updateEnabled(false, 100)
        assertNull(preferences.claimLatest(listOf(crash(200))))
    }

    @Test fun firstEnableSkipsOlderExitsButOffersTheNextCrashAfterRestart() {
        val preferences = ExitReportPromptPreferences(store)
        preferences.updateEnabled(true, 100)
        assertNull(preferences.claimLatest(listOf(crash(99))))
        val restarted = ExitReportPromptPreferences(store)
        restarted.updateEnabled(true, 300)
        assertEquals(crash(200), restarted.claimLatest(listOf(crash(200))))
    }

    @Test fun anExitIsOfferedOnlyOnceAcrossRestartsWhileNewerExitsStillAppear() {
        val preferences = ExitReportPromptPreferences(store)
        preferences.updateEnabled(true, 100)
        assertEquals(crash(200), preferences.claimLatest(listOf(crash(200), crash(150))))
        val restarted = ExitReportPromptPreferences(store)
        assertNull(restarted.claimLatest(listOf(crash(200))))
        assertEquals(crash(200), restarted.claimLatest(listOf(crash(200)), restoringTimestamp = 200))
        assertNull(restarted.claimLatest(listOf(crash(200)), restoringTimestamp = 150))
        assertEquals(crash(400), restarted.claimLatest(listOf(crash(200), crash(400))))
    }

    @Test fun disablingAndReenablingDoesNotOfferExitsFromBeforeTheNewConsent() {
        val preferences = ExitReportPromptPreferences(store)
        preferences.updateEnabled(true, 100)
        preferences.updateEnabled(false, 300)
        assertNull(preferences.claimLatest(listOf(crash(200))))
        assertNull(preferences.claimLatest(listOf(crash(200)), restoringTimestamp = 200))
        preferences.updateEnabled(true, 500)
        assertNull(preferences.claimLatest(listOf(crash(400))))
        assertNull(preferences.claimLatest(emptyList()))
        assertEquals(crash(600), preferences.claimLatest(listOf(crash(600))))
    }
}
