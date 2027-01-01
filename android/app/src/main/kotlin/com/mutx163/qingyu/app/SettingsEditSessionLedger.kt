package com.mutx163.qingyu.app

import com.mutx163.qingyu.core.MiniJson

/** Explicit credentials survive child navigation and process recreation, never inferred from disk diffs. */
class SettingsEditSessionLedger(private val prefs: KeyValueStore) {
    private fun key(id: String) = "appearance_edit_session_$id"

    private fun read(id: String): Map<String, Any?> {
        @Suppress("UNCHECKED_CAST")
        return MiniJson.parse(requireNotNull(prefs.getString(key(id)))) as Map<String, Any?>
    }

    @Synchronized
    fun begin(id: String, profileId: String?, baseline: Map<String, Any?>) {
        if (prefs.getString(key(id)) != null) return
        prefs.putString(key(id), MiniJson.encode(mapOf("profileId" to profileId, "baseline" to baseline, "written" to emptyMap<String, Any?>())))
    }

    @Synchronized
    fun record(id: String, patch: Map<String, Any?>) {
        val session = read(id)
        val written = session["written"] as Map<*, *>
        prefs.putString(key(id), MiniJson.encode(session + ("written" to written + patch)))
    }

    @Synchronized
    fun rollback(id: String, store: TimetableSettingsModelStore): TimetableSettingsModel {
        val session = read(id)
        @Suppress("UNCHECKED_CAST")
        val baseline = session["baseline"] as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val written = session["written"] as Map<String, Any?>
        val result = store.restoreOwnedFields(session["profileId"] as String?, baseline, written)
        finish(id)
        return result
    }

    fun finish(id: String) = prefs.remove(key(id))
}
