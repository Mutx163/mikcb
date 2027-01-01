package com.mutx163.qingyu.app

/** A settings edit carries only fields changed by its owner, including delayed UI edits. */
class SettingsOperations(private val repository: TimetableRepository) {
    private data class Preview(val baseline: Map<String, Any?>, val written: MutableMap<String, Any?>, val grantId: String?)
    @Volatile private var preview: Pair<String?, Preview>? = null
    private var retired = false
    fun previewBaseline(): Map<String, Any?>? = preview?.second?.baseline

    @Synchronized fun retire() {
        cancelPreview()
        retired = true
    }

    @Synchronized fun beginPreview(profileId: String?, grantId: String? = null) {
        check(!retired) { "ai_session_ended" }
        check(preview == null) { "appearance_preview_already_started" }
        check(repository.snapshot.activeProfileId == profileId) { "settings_profile_changed" }
        preview = profileId to Preview(read().toJsonPatch(), linkedMapOf(), grantId)
    }

    @Synchronized fun finishPreview(profileId: String?, save: Boolean, grantId: String? = null) {
        val current = requireNotNull(preview) { "appearance_preview_not_started" }
        require(current.second.grantId == grantId) { "appearance_preview_owner_changed" }
        require(current.first == profileId) { "appearance_preview_profile_changed" }
        if (save) { preview = null; return }
        val edit = current.second
        try {
            repository.restoreSettingsOwnedBySession(profileId, edit.baseline, edit.written)
        } catch (error: IllegalArgumentException) {
            if (error.message != "settings_profile_missing") throw error
            val snapshot = repository.snapshot
            if (snapshot.profiles.any { it.id == profileId }) throw error
            val global = AppGlobalSettingsStore.globalKeysOnly(edit.written)
            if (global.isNotEmpty()) {
                repository.restoreSettingsOwnedBySession(snapshot.activeProfileId, edit.baseline, global)
            }
        }
        preview = null
    }

    @Synchronized fun cancelPreview(localOnly: Boolean = false, revokedGrant: String? = null) {
        val current = preview ?: return
        val owner = current.second.grantId
        if (localOnly && owner != null || revokedGrant != null && revokedGrant != owner) return
        finishPreview(current.first, false, owner)
    }

    fun read(): TimetableSettingsModel = TimetableSettingsModel.fromJson(repository.settingsJson())

    private fun recordPreviewWrite(profileId: String?, patch: Map<String, Any?>) {
        val current = preview ?: return
        current.second.written.putAll(if (current.first == profileId) patch else AppGlobalSettingsStore.globalKeysOnly(patch))
    }

    @Synchronized fun update(profileId: String?, grantId: String? = null, change: (TimetableSettingsModel) -> TimetableSettingsModel): TimetableSettingsModel {
        check(!retired) { "ai_session_ended" }
        preview?.let { require(it.second.grantId == grantId) { "appearance_preview_owner_changed" } }
        repository.updateSettingsForProfile(profileId) { json ->
            val before = TimetableSettingsModel.fromJson(json)
            val written = changedFields(before.toJsonPatch(), change(before).toJsonPatch())
            recordPreviewWrite(profileId, written)
            json + written
        }
        return read()
    }

    @Synchronized fun savePatch(profileId: String?, patch: Map<String, Any?>) {
        check(!retired) { "ai_session_ended" }
        require(preview?.second?.grantId == null) { "appearance_preview_owner_changed" }
        repository.updateSettingsForProfile(profileId) {
            recordPreviewWrite(profileId, patch)
            it + patch
        }
    }

    companion object {
        fun changedFields(before: Map<String, Any?>, after: Map<String, Any?>): Map<String, Any?> =
            after.filter { (key, value) -> before[key] != value }
    }
}

/** The UI debounce timer and its dispose flush share this field-only, profile-bound queue. */
class PendingSettingsEdits(private val store: TimetableSettingsModelStore, private val profileId: String?) {
    private val fields = linkedMapOf<String, Any?>()

    fun schedule(before: TimetableSettingsModel, after: TimetableSettingsModel) {
        fields.putAll(SettingsOperations.changedFields(before.toJsonPatch(), after.toJsonPatch()))
    }

    fun flush() {
        if (fields.isEmpty()) return
        val patch = fields.toMap()
        fields.clear()
        store.saveFieldPatch(patch, profileId)
    }
}
