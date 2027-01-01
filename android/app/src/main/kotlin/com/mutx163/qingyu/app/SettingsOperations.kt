package com.mutx163.qingyu.app

import com.mutx163.qingyu.core.MiniJson

/** A settings edit carries only fields changed by its owner, including delayed UI edits. */
class SettingsOperations(private val repository: TimetableRepository) {
    private data class Preview(val baseline: Map<String, Any?>, val written: MutableMap<String, Any?>)
    @Volatile private var preview: Pair<String?, Preview>? = null
    fun previewBaseline(): Map<String, Any?>? = preview?.second?.baseline

    fun beginPreview(profileId: String?) {
        check(preview == null) { "appearance_preview_already_started" }
        check(repository.snapshot.activeProfileId == profileId) { "settings_profile_changed" }
        preview = profileId to Preview(read().toJsonPatch(), linkedMapOf())
    }

    fun finishPreview(profileId: String?, save: Boolean) {
        val current = requireNotNull(preview) { "appearance_preview_not_started" }
        require(current.first == profileId) { "appearance_preview_profile_changed" }
        if (save) { preview = null; return }
        try {
            repository.updateSettingsForProfile(profileId) { disk ->
                disk + current.second.written.filter { (key, value) -> MiniJson.encode(disk[key]) == MiniJson.encode(value) }
                    .mapValues { (key, _) -> current.second.baseline[key] }
            }
        } finally {
            preview = null
        }
    }

    fun cancelPreview() {
        val current = preview ?: return
        finishPreview(current.first, false)
    }

    fun read(): TimetableSettingsModel = TimetableSettingsModel.fromJson(repository.settingsJson())

    fun update(profileId: String?, change: (TimetableSettingsModel) -> TimetableSettingsModel): TimetableSettingsModel {
        repository.updateSettingsForProfile(profileId) { json ->
            val before = TimetableSettingsModel.fromJson(json)
            val written = changedFields(before.toJsonPatch(), change(before).toJsonPatch())
            preview?.takeIf { it.first == profileId }?.second?.written?.putAll(written)
            json + written
        }
        return read()
    }

    fun savePatch(profileId: String?, patch: Map<String, Any?>) {
        repository.updateSettingsForProfile(profileId) {
            preview?.takeIf { it.first == profileId }?.second?.written?.putAll(patch)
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
