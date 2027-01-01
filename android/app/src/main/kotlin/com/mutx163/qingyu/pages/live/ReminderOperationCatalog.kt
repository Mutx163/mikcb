package com.mutx163.qingyu.pages.live

data class ReminderSettingOperation(val id: String, val title: String, val schema: Map<String, Any?>,
    val apply: (ReminderTimingState, Any?) -> ReminderTimingState)

object ReminderOperationCatalog {
    private fun boolean(id: String, title: String, apply: (ReminderTimingState, Boolean) -> ReminderTimingState) =
        ReminderSettingOperation(id, title, mapOf("type" to "boolean")) { state, value ->
            require(value is Boolean) { "boolean_required" }; apply(state, value)
        }
    private fun minutes(id: String, title: String, values: List<Int>, apply: (ReminderTimingState, Int) -> ReminderTimingState) =
        ReminderSettingOperation(id, title, mapOf("type" to "integer", "enum" to values)) { state, value ->
            require(value is Number && value.toDouble() == value.toInt().toDouble() && value.toInt() in values) { "invalid_minutes" }
            apply(state, value.toInt())
        }

    fun timing(state: ReminderTimingState, includeUnavailable: Boolean = false): List<ReminderSettingOperation> = buildList {
        add(boolean("before_class", "Before-class reminder") { s, v -> s.copy(liveEnableBeforeClass = v) })
        add(boolean("during_class", "During-class and before-end reminders") { s, v -> ReminderTimingLogic.withDuringClassReminderEnabled(s, v) })
        if (includeUnavailable || state.liveEnableBeforeClass) add(minutes("before_minutes", "Before-class lead minutes",
            ReminderTimingLogic.BEFORE_CLASS_MINUTES_OPTIONS) { s, v -> s.copy(liveShowBeforeClassMinutes = v) })
        if (includeUnavailable || ReminderTimingLogic.shouldShowLeadSelect(state)) {
            add(minutes("lead_minutes", "Island lead minutes before class ends; zero promotes immediately", ReminderTimingLogic.CLASS_REMINDER_START_MINUTES) { s, v -> s.copy(liveClassReminderStartMinutes = v) })
        }
        add(boolean("status_notification", "During-class status notification") { s, v -> s.copy(liveShowDuringClassNotification = v) })
        add(boolean("promote", "Promote to island") { s, v -> s.copy(livePromoteDuringClass = v) })
        add(minutes("seconds_threshold", "Before-end countdown seconds threshold", ReminderTimingLogic.END_SECONDS_OPTIONS) { s, v -> s.copy(liveEndSecondsCountdownThreshold = v) })
        add(minutes("correction_seconds", "Reminder correction seconds", (ReminderTimingLogic.TIME_CORRECTION_MIN..ReminderTimingLogic.TIME_CORRECTION_MAX).toList()) { s, v -> s.copy(liveTimeCorrectionSeconds = v) })
        add(ReminderSettingOperation("time_mode", "During-class time display", mapOf("type" to "string", "enum" to LiveDuringClassTimeDisplayMode.entries.map { it.value })) { s, v ->
            s.copy(liveDuringEndTimeDisplayMode = LiveDuringClassTimeDisplayMode.entries.firstOrNull { it.value == v } ?: error("invalid_time_mode"))
        })
    }
}
