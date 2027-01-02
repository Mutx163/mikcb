package com.mutx163.qingyu.pages.settings

import com.mutx163.qingyu.app.InMemoryKeyValueStore
import com.mutx163.qingyu.app.SettingsOperations
import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.app.TimetableSettingsModelStore
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.core.MiniJson

/** 首次引导及其图库、取景子页共用内存存储；确认时只合并本次改动的设置。 */
class FirstRunAppearanceDraft private constructor(
    private val preferences: InMemoryKeyValueStore,
    private val baseline: TimetableSettingsModel,
    private val profileId: String?,
    private val autoApplyInitially: Boolean,
    private val ledgerInitially: String?,
) {
    val settings = TimetableSettingsModelStore(TimetableStore(preferences))
    val wallpapers = BingWallpaperStore(preferences)

    fun applyTo(store: TimetableSettingsModelStore, bingStore: BingWallpaperStore): Boolean {
        val next = settings.load()
        val before = store.load()
        val beforeBing = bingStore.snapshot()
        try {
            store.saveChanges(baseline, next, profileId)
            if (wallpapers.autoApplyEnabled() != autoApplyInitially) {
                bingStore.setAutoApplyEnabled(wallpapers.autoApplyEnabled())
                check(bingStore.autoApplyEnabled() == wallpapers.autoApplyEnabled()) { "settings_save_failed" }
            }
            val original = com.mutx163.qingyu.weather.BingWallpaperLedger.fromJsonText(ledgerInitially)
            wallpapers.ledger().entries.filterNot { it in original.entries }.asReversed().forEach { entry ->
                val written = bingStore.recordApplied(
                    entry.dateKey, entry.resolution, entry.path,
                    autoApplied = entry.autoApplied, targetSize = entry.targetSize,
                )
                check(bingStore.ledger() == written.ledger) { "settings_save_failed" }
            }
            return true
        } catch (failure: Exception) {
            runCatching {
                store.restoreOwnedFields(
                    profileId, before.toJsonPatch(),
                    SettingsOperations.changedFields(baseline.toJsonPatch(), next.toJsonPatch()),
                )
            }.exceptionOrNull()?.let(failure::addSuppressed)
            runCatching { bingStore.restoreAfterFailedApply(beforeBing) }
                .exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }
    }

    fun save(): String = MiniJson.encode(
        mapOf(
            "baseline" to baseline.toJsonPatch(), "profileId" to profileId,
            "autoApply" to autoApplyInitially, "ledger" to ledgerInitially,
            "preferences" to preferences.keys().associateWith { preferences.getString(it) },
        ),
    )

    companion object {
        fun create(store: TimetableSettingsModelStore, bingStore: BingWallpaperStore): FirstRunAppearanceDraft {
            val baseline = store.load()
            val ledger = BingWallpaperStore.encodeLedger(bingStore.ledger())
            val preferences = InMemoryKeyValueStore()
            store.repository.rawStoredJson(TimetableStore.KEY_PROFILES)?.let {
                preferences.putString(TimetableStore.KEY_PROFILES, it)
            }
            store.activeProfileId?.let { preferences.putString(TimetableStore.KEY_ACTIVE_PROFILE_ID, it) }
            TimetableSettingsModelStore(TimetableStore(preferences)).save(baseline)
            preferences.putBool(BingWallpaperStore.PREF_AUTO_APPLY, bingStore.autoApplyEnabled())
            preferences.putString(BingWallpaperStore.PREF_LEDGER, ledger)
            return FirstRunAppearanceDraft(preferences, baseline, store.activeProfileId, bingStore.autoApplyEnabled(), ledger)
        }

        fun restore(raw: String): FirstRunAppearanceDraft {
            @Suppress("UNCHECKED_CAST")
            val json = MiniJson.parse(raw) as Map<String, Any?>
            @Suppress("UNCHECKED_CAST")
            val preferences = json["preferences"] as Map<String, String>
            @Suppress("UNCHECKED_CAST")
            val baseline = json["baseline"] as Map<String, Any?>
            return FirstRunAppearanceDraft(
                InMemoryKeyValueStore(preferences), TimetableSettingsModel.fromJson(baseline),
                json["profileId"] as String?, json["autoApply"] as Boolean, json["ledger"] as String?,
            )
        }
    }
}
