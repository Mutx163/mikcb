package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.app.KeyValueStore

internal class ExitReportPromptPreferences(private val store: KeyValueStore) {
    @Synchronized
    fun updateEnabled(enabled: Boolean, nowMillis: Long) {
        val since = store.getLong(KEY_ENABLED_SINCE, 0)
        if (!enabled) {
            if (since != 0L) store.putLong(KEY_ENABLED_SINCE, 0)
            return
        }
        if (since == 0L) store.putLong(KEY_ENABLED_SINCE, nowMillis)
    }

    @Synchronized
    fun claimLatest(records: List<ExitEventRecord>, restoringTimestamp: Long? = null): ExitEventRecord? {
        val since = store.getLong(KEY_ENABLED_SINCE, 0)
        if (since == 0L) return null
        val latest = records.maxByOrNull { it.timestampMs } ?: return null
        if (latest.timestampMs < since) return null
        if (latest.timestampMs == restoringTimestamp) return latest
        if (latest.timestampMs <= store.getLong(KEY_LAST_PROMPTED, 0)) return null
        store.putLong(KEY_LAST_PROMPTED, latest.timestampMs)
        return latest
    }

    private companion object {
        const val KEY_ENABLED_SINCE = "exit_report_logging_enabled_since"
        const val KEY_LAST_PROMPTED = "exit_report_last_prompted_at"
    }
}
