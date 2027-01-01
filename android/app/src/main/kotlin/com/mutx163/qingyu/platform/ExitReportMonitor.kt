package com.mutx163.qingyu.platform

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mutx163.qingyu.app.FrozenValueCodec
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.infra.recordingEnabledFromPrefs
import com.mutx163.qingyu.pages.diagnostics.ExitEventRecord
import com.mutx163.qingyu.pages.diagnostics.ExitReportPromptPreferences
import com.mutx163.qingyu.pages.guide.PrivacyConsentPreferences
import java.io.IOException

internal object ExitReportMonitor {
    private lateinit var store: PrefsKeyValueStore
    private lateinit var preferences: ExitReportPromptPreferences
    var enabled by mutableStateOf(false)
        private set

    private val watchedKeys = setOf(
        TimetableStore.KEY_SETTINGS, TimetableStore.KEY_PROFILES, TimetableStore.KEY_ACTIVE_PROFILE_ID,
        PrivacyConsentPreferences.KEY_ACCEPTED_PRIVACY_POLICY,
    ).map(FrozenValueCodec::physicalKey).toSet()
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key in watchedKeys) refresh()
    }

    fun install(context: Context) {
        store = PrefsKeyValueStore(context)
        preferences = ExitReportPromptPreferences(store)
        refresh()
        context.getSharedPreferences(PrefsKeyValueStore.PREFS_NAME, Context.MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(listener)
    }

    private fun refresh() {
        val allowed = PrivacyConsentPreferences(store).hasAcceptedPrivacyPolicy() && recordingEnabledFromPrefs(
            store.getString(TimetableStore.KEY_SETTINGS),
            store.getString(TimetableStore.KEY_PROFILES),
            store.getString(TimetableStore.KEY_ACTIVE_PROFILE_ID),
        )
        if (!allowed) enabled = false
        try {
            preferences.updateEnabled(allowed, System.currentTimeMillis())
            enabled = allowed
        } catch (failure: IOException) {
            enabled = false
            Log.w("ExitReportMonitor", "Cannot persist exit report consent", failure)
        }
    }

    fun claimLatest(context: Context, restoringTimestamp: Long?): ExitEventRecord? {
        if (!enabled) return null
        return preferences.claimLatest(ExitHistoryReader.read(context, mainProcessOnly = true), restoringTimestamp)
    }
}
