package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.app.KeyValueStore
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.pages.guide.AnalyticsOptOutPreferences

class AiDiagnosticsPreferences(private val repository: TimetableRepository, store: KeyValueStore) {
    private val reporting = AnalyticsOptOutPreferences(store)
    fun reportingEnabled(): Boolean = !reporting.isOptedOut()
    fun setReportingEnabled(enabled: Boolean) { reporting.setOptedOut(!enabled) }
    fun recordingEnabled(profileId: String?): Boolean {
        require(repository.snapshot.activeProfileId == profileId) { "ai_stale" }
        return repository.readRawSettings()["liveEnableLocalDiagnostics"] == true
    }
    fun setRecordingEnabled(profileId: String?, enabled: Boolean) {
        require(repository.snapshot.activeProfileId == profileId) { "ai_stale" }
        require(repository.snapshot.profiles.none { it.id == profileId && it.isPartnerImported }) { "ai_read_only" }
        repository.updateSettingsForProfile(profileId) { it + ("liveEnableLocalDiagnostics" to enabled) }
    }
}
