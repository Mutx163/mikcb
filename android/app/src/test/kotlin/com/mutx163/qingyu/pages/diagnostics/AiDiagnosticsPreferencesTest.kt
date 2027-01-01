package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.app.InMemoryKeyValueStore
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.pages.guide.AnalyticsOptOutPreferences
import org.junit.Assert.*
import org.junit.Test

class AiDiagnosticsPreferencesTest {
    @Test fun reportingUsesInverseOptOutAndDoesNotChangeLocalRecording() {
        val storage = InMemoryKeyValueStore()
        val repository = TimetableRepository(TimetableStore(storage))
        val operations = AiDiagnosticsPreferences(repository, storage)
        val profile = repository.snapshot.activeProfileId
        operations.setRecordingEnabled(profile, true)
        operations.setReportingEnabled(false)
        assertTrue(storage.getBool(AnalyticsOptOutPreferences.KEY_ANALYTICS_OPT_OUT, false))
        assertFalse(operations.reportingEnabled())
        assertTrue(operations.recordingEnabled(profile))
        operations.setReportingEnabled(true)
        assertFalse(storage.getBool(AnalyticsOptOutPreferences.KEY_ANALYTICS_OPT_OUT, true))
        assertTrue(operations.recordingEnabled(profile))
    }
    @Test fun changedProfileCannotReceiveRecordingPatch() {
        val storage = InMemoryKeyValueStore()
        val repository = TimetableRepository(TimetableStore(storage))
        val operations = AiDiagnosticsPreferences(repository, storage)
        assertThrows(IllegalArgumentException::class.java) { operations.setRecordingEnabled("another-profile", true) }
        assertFalse(operations.recordingEnabled(repository.snapshot.activeProfileId))
    }
}
