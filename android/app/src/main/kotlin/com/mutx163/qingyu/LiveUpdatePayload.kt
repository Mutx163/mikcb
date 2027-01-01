package com.mutx163.qingyu

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat

internal data class LiveUpdatePayload(
    val currentCourse: NativeCourse,
    val nextCourse: NativeCourse?,
    val stage: String,
    val startAtMillis: Long,
    val endAtMillis: Long,
    val beforeClassLeadMillis: Long,
    val endReminderLeadMillis: Long,
    val liveClassReminderStartMinutes: Int,
    val endSecondsCountdownThreshold: Int,
    val enableBeforeClass: Boolean,
    val enableDuringClass: Boolean,
    val enableBeforeEnd: Boolean,
    val promoteDuringClass: Boolean,
    val showNotificationDuringClass: Boolean,
    val display: LiveStageDisplay,
    val beforeClassQuickAction: String,
    val beforeClassQuickActionAutoLeadMillis: Long,
    val progressBreakOffsetsMillis: LongArray,
    val progressMilestoneLabels: List<String>,
    val progressMilestoneTimeTexts: List<String>,
    /** When true, ticker re-validates against the schedule snapshot (scheduler path). */
    val validateAgainstSchedule: Boolean = true,
)

internal fun liveMethodPayload(data: Map<String, Any>): LiveUpdatePayload {
    val current = (data["currentCourse"] as? Map<*, *>).orEmpty()
    val next = data["nextCourse"] as? Map<*, *>
    val islandConfig = (data["islandConfig"] as? Map<*, *>).orEmpty()
    val progressBreakOffsetsMillis =
        (data["progressBreakOffsetsMillis"] as? List<*>)?.mapNotNull {
            (it as? Number)?.toLong()
        }?.toLongArray() ?: longArrayOf()
    val progressMilestoneLabels =
        (data["progressMilestoneLabels"] as? List<*>)?.mapNotNull { it as? String }
            ?: emptyList()
    val progressMilestoneTimeTexts =
        (data["progressMilestoneTimeTexts"] as? List<*>)?.mapNotNull { it as? String }
            ?: emptyList()

    return LiveUpdatePayload(
        currentCourse = mapToNativeCourse(current),
        nextCourse = next?.let(::mapToNativeCourse),
        stage = data["stage"] as? String ?: "",
        startAtMillis = (data["startAtMillis"] as? Number)?.toLong() ?: 0L,
        endAtMillis = (data["endAtMillis"] as? Number)?.toLong() ?: 0L,
        beforeClassLeadMillis = (data["beforeClassLeadMillis"] as? Number)?.toLong() ?: 0L,
        endReminderLeadMillis = (data["endReminderLeadMillis"] as? Number)?.toLong()
            ?: 600_000L,
        liveClassReminderStartMinutes =
            (data["liveClassReminderStartMinutes"] as? Number)?.toInt() ?: 0,
        endSecondsCountdownThreshold =
            (data["endSecondsCountdownThreshold"] as? Number)?.toInt() ?: 60,
        enableBeforeClass = data["enableBeforeClass"] as? Boolean ?: true,
        enableDuringClass = data["enableDuringClass"] as? Boolean ?: true,
        enableBeforeEnd = data["enableBeforeEnd"] as? Boolean ?: true,
        promoteDuringClass = data["promoteDuringClass"] as? Boolean ?: true,
        showNotificationDuringClass =
            data["showNotificationDuringClass"] as? Boolean ?: true,
        display = LiveStageDisplay(
            showCountdown = data["showCountdown"] as? Boolean ?: true,
            countdownTextStyle = data["countdownTextStyle"] as? String ?: "smart",
            showStageText = data["showStageText"] as? Boolean ?: true,
            showCourseNameInIsland = islandConfig["showCourseName"] as? Boolean ?: true,
            showLocationInIsland = islandConfig["showLocation"] as? Boolean ?: true,
            useShortNameInIsland = islandConfig["useShortName"] as? Boolean ?: false,
            hidePrefixText = islandConfig["hidePrefixText"] as? Boolean ?: false,
            duringClassTimeDisplayMode =
                islandConfig["duringClassTimeDisplayMode"] as? String ?: "nearest",
            enableMiuiIslandLabelImage =
                islandConfig["enableMiuiIslandLabelImage"] as? Boolean ?: false,
            miuiIslandLabelStyle =
                islandConfig["miuiIslandLabelStyle"] as? String ?: "text_only",
            miuiIslandLabelContent =
                islandConfig["miuiIslandLabelContent"] as? String ?: "course_name",
            miuiIslandLabelFontColor =
                islandConfig["miuiIslandLabelFontColor"] as? String ?: "#FFFFFF",
            miuiIslandLabelFontWeight =
                islandConfig["miuiIslandLabelFontWeight"] as? String ?: "bold",
            miuiIslandLabelRenderQuality =
                islandConfig["miuiIslandLabelRenderQuality"] as? String ?: "standard",
            miuiIslandLabelFontSize =
                (islandConfig["miuiIslandLabelFontSize"] as? Number)?.toFloat() ?: 14f,
            miuiIslandLabelOffsetX =
                (islandConfig["miuiIslandLabelOffsetX"] as? Number)?.toFloat() ?: 0f,
            miuiIslandLabelOffsetY =
                (islandConfig["miuiIslandLabelOffsetY"] as? Number)?.toFloat() ?: 0f,
            miuiIslandLabelLogoPath =
                islandConfig["miuiIslandLabelLogoPath"] as? String,
            miuiIslandLabelLogoCornerRadius =
                (islandConfig["miuiIslandLabelLogoCornerRadius"] as? Number)?.toFloat() ?: 8f,
            miuiIslandExpandedIconMode =
                islandConfig["miuiIslandExpandedIconMode"] as? String ?: "app_icon",
            miuiIslandExpandedIconPath =
                islandConfig["miuiIslandExpandedIconPath"] as? String,
            // payload 来自同一次安装内的 Flutter，写法版本天然等于当前版本：
            // 名单即「要显示的字段」，不补齐（走 parseExpandedDetailFields 的默认参数）。
            expandedDetailFields =
                parseExpandedDetailFields(islandConfig["expandedDetailFields"]),
        ),
        beforeClassQuickAction =
            data["beforeClassQuickAction"] as? String ?: "none",
        beforeClassQuickActionAutoLeadMillis =
            ((data["beforeClassQuickActionAutoMinutes"] as? Number)?.toLong()
                ?: 0L) * 60_000L,
        progressBreakOffsetsMillis = progressBreakOffsetsMillis,
        progressMilestoneLabels = progressMilestoneLabels,
        progressMilestoneTimeTexts = progressMilestoneTimeTexts,
        // Production Flutter starts pass true so the ticker keeps
        // re-validating against the schedule snapshot after the app goes
        // to the background. Test sessions omit the flag (false) because
        // their fixture course is intentionally absent from the snapshot.
        validateAgainstSchedule =
            data["validateAgainstSchedule"] as? Boolean ?: false,
    )
}

internal fun selectionToPayload(
    context: Context,
    snapshot: NativeScheduleSnapshot,
    selection: ScheduledSelection,
    testStartedAtMillis: Long,
): LiveUpdatePayload {
    val settings = snapshot.settings
    val useBeforeClass = selection.stage == "beforeClass" || settings.liveDuringEndFollowBeforeClass
    val milestones = buildProgressMilestones(
        context, settings.sections, selection.currentCourse, selection.startAtMillis, selection.endAtMillis,
    )
    // 正式通知接管后，服务也按同一触发点决定自动动作。手动按钮照常保留。
    val actionAt = liveSchedulerQuickActionTriggerAt(
        autoMinutes = settings.liveBeforeClassQuickActionAutoMinutes,
        action = settings.liveBeforeClassQuickAction,
        startAtMillis = selection.startAtMillis,
        blockedUntilMillis = selection.blockedUntilMillis,
        nowMillis = Long.MIN_VALUE,
    )
    return LiveUpdatePayload(
        currentCourse = selection.currentCourse,
        nextCourse = selection.nextCourse,
        stage = selection.stage,
        startAtMillis = selection.startAtMillis,
        endAtMillis = selection.endAtMillis,
        beforeClassLeadMillis =
            settings.liveShowBeforeClassMinutes * 60_000L,
        endReminderLeadMillis = snapshot.endReminderLeadMillis,
        liveClassReminderStartMinutes =
            settings.liveClassReminderStartMinutes,
        endSecondsCountdownThreshold =
            settings.liveEndSecondsCountdownThreshold,
        enableBeforeClass = settings.liveEnableBeforeClass,
        enableDuringClass = settings.liveEnableDuringClass,
        enableBeforeEnd = settings.liveEnableBeforeEnd,
        promoteDuringClass = settings.livePromoteDuringClass,
        showNotificationDuringClass =
            selection.stage == "duringClassStatusBar" || settings.liveShowDuringClassNotification,
        display = if (useBeforeClass) settings.beforeClass else settings.duringAndEnd,
        beforeClassQuickAction = settings.liveBeforeClassQuickAction,
        beforeClassQuickActionAutoLeadMillis = actionAt?.takeIf { it >= testStartedAtMillis }
            ?.let { selection.startAtMillis - it } ?: 0L,
        progressBreakOffsetsMillis = milestones.map { it.first }.toLongArray(),
        progressMilestoneLabels = milestones.map { it.second.first },
        progressMilestoneTimeTexts = milestones.map { it.second.second },
        validateAgainstSchedule = true,
    )
}

private fun buildProgressMilestones(
    context: Context,
    sections: List<NativeSectionTime>,
    course: NativeCourse,
    startAtMillis: Long,
    endAtMillis: Long,
): List<Pair<Long, Pair<String, String>>> {
    if (course.endSection - course.startSection + 1 < 2) {
        return emptyList()
    }
    val firstSectionIndex = course.startSection - 1
    val lastSectionIndex = course.endSection - 1
    if (firstSectionIndex < 0 || lastSectionIndex >= sections.size) {
        return emptyList()
    }
    val sectionStartMinutes = LiveClock.minutesOfDay(sections[firstSectionIndex].startTime) ?: return emptyList()
    val sectionEndMinutes = LiveClock.minutesOfDay(sections[lastSectionIndex].endTime) ?: return emptyList()
    if (sectionEndMinutes <= sectionStartMinutes) {
        return emptyList()
    }
    val referenceTotalMinutes = sectionEndMinutes - sectionStartMinutes
    val totalDurationMillis = endAtMillis - startAtMillis
    if (totalDurationMillis <= 0L) {
        return emptyList()
    }

    val milestones = mutableListOf<Pair<Long, Pair<String, String>>>()
    for (sectionIndex in firstSectionIndex until lastSectionIndex) {
        val currentSection = sections[sectionIndex]
        val nextSection = sections[sectionIndex + 1]
        val currentEndMinutes = LiveClock.minutesOfDay(currentSection.endTime) ?: continue
        val nextStartMinutes = LiveClock.minutesOfDay(nextSection.startTime) ?: continue
        if (nextStartMinutes <= currentEndMinutes) {
            continue
        }
        val breakStartOffsetMillis =
            ((((currentEndMinutes - sectionStartMinutes).toDouble() / referenceTotalMinutes) *
                totalDurationMillis).toLong()).coerceIn(1L, totalDurationMillis - 1L)
        val breakEndOffsetMillis =
            ((((nextStartMinutes - sectionStartMinutes).toDouble() / referenceTotalMinutes) *
                totalDurationMillis).toLong()).coerceIn(1L, totalDurationMillis - 1L)
        milestones += breakStartOffsetMillis to (
            context.getString(R.string.milestone_recent_end) to currentSection.endTime
        )
        milestones += breakEndOffsetMillis to (
            context.getString(R.string.milestone_next_start) to nextSection.startTime
        )
    }
    return milestones.sortedBy { it.first }
}

internal fun buildServiceIntent(context: Context, payload: LiveUpdatePayload): Intent {
    return Intent(context, LiveUpdateService::class.java).apply {
        putExtra("courseName", payload.currentCourse.name)
        putExtra("shortName", payload.currentCourse.shortName ?: "")
        putExtra("location", payload.currentCourse.location)
        putExtra("teacher", payload.currentCourse.teacher)
        putExtra("note", payload.currentCourse.note ?: "")
        putExtra("startTime", payload.currentCourse.startTime)
        putExtra("endTime", payload.currentCourse.endTime)
        putExtra("nextName", payload.nextCourse?.name ?: "")
        putExtra("autoDismissAfterStartMinutes", 0)
        putExtra("stage", payload.stage)
        putExtra("beforeClassLeadMillis", payload.beforeClassLeadMillis)
        putExtra("startAtMillis", payload.startAtMillis)
        putExtra("endAtMillis", payload.endAtMillis)
        putExtra("endReminderLeadMillis", payload.endReminderLeadMillis)
        putExtra("liveClassReminderStartMinutes", payload.liveClassReminderStartMinutes)
        putExtra(
            "endSecondsCountdownThreshold",
            payload.endSecondsCountdownThreshold
        )
        putExtra("enableBeforeClass", payload.enableBeforeClass)
        putExtra("enableDuringClass", payload.enableDuringClass)
        putExtra("enableBeforeEnd", payload.enableBeforeEnd)
        putExtra("promoteDuringClass", payload.promoteDuringClass)
        putExtra(
            "showNotificationDuringClass",
            payload.showNotificationDuringClass
        )
        putExtra("showCountdown", payload.display.showCountdown)
        putExtra("countdownTextStyle", payload.display.countdownTextStyle)
        putExtra("showStageText", payload.display.showStageText)
        putExtra("progressBreakOffsetsMillis", payload.progressBreakOffsetsMillis)
        putStringArrayListExtra(
            "progressMilestoneLabels",
            ArrayList(payload.progressMilestoneLabels)
        )
        putStringArrayListExtra(
            "progressMilestoneTimeTexts",
            ArrayList(payload.progressMilestoneTimeTexts)
        )
        putExtra("showCourseNameInIsland", payload.display.showCourseNameInIsland)
        putExtra("showLocationInIsland", payload.display.showLocationInIsland)
        putExtra("useShortNameInIsland", payload.display.useShortNameInIsland)
        putExtra("hidePrefixText", payload.display.hidePrefixText)
        putExtra("duringClassTimeDisplayMode", payload.display.duringClassTimeDisplayMode)
        putExtra("enableMiuiIslandLabelImage", payload.display.enableMiuiIslandLabelImage)
        putExtra("miuiIslandLabelStyle", payload.display.miuiIslandLabelStyle)
        putExtra("miuiIslandLabelContent", payload.display.miuiIslandLabelContent)
        putExtra("miuiIslandLabelFontColor", payload.display.miuiIslandLabelFontColor)
        putExtra("miuiIslandLabelFontWeight", payload.display.miuiIslandLabelFontWeight)
        putExtra("miuiIslandLabelRenderQuality", payload.display.miuiIslandLabelRenderQuality)
        putExtra("miuiIslandLabelFontSize", payload.display.miuiIslandLabelFontSize)
        putExtra("miuiIslandLabelOffsetX", payload.display.miuiIslandLabelOffsetX)
        putExtra("miuiIslandLabelOffsetY", payload.display.miuiIslandLabelOffsetY)
        putExtra("miuiIslandLabelLogoPath", payload.display.miuiIslandLabelLogoPath)
        putExtra(
            "miuiIslandLabelLogoCornerRadius",
            payload.display.miuiIslandLabelLogoCornerRadius,
        )
        putExtra("miuiIslandExpandedIconMode", payload.display.miuiIslandExpandedIconMode)
        putExtra("miuiIslandExpandedIconPath", payload.display.miuiIslandExpandedIconPath)
        putStringArrayListExtra(
            "expandedDetailFields",
            payload.display.expandedDetailFields?.let { ArrayList(it) },
        )
        putExtra("beforeClassQuickAction", payload.beforeClassQuickAction)
        putExtra(
            "quickActionAutoLeadMillis",
            payload.beforeClassQuickActionAutoLeadMillis
        )
        putExtra("validateAgainstSchedule", payload.validateAgainstSchedule)
    }
}

internal fun startLiveUpdateService(context: Context, payload: LiveUpdatePayload): Boolean {
    return try {
        UmengDiagnosticReporter.record(
            context = context.applicationContext,
            category = "live_update_payload_selected",
            message = DiagnosticLogMessages.LIVE_UPDATE_PAYLOAD_SELECTED,
            extras = mapOf(
                "stage" to payload.stage,
                "courseName" to payload.currentCourse.name,
                "showCourseNameInIsland" to payload.display.showCourseNameInIsland,
                "showLocationInIsland" to payload.display.showLocationInIsland,
                "showCountdown" to payload.display.showCountdown,
                "showStageText" to payload.display.showStageText,
                "promoteDuringClass" to payload.promoteDuringClass,
                "showNotificationDuringClass" to payload.showNotificationDuringClass,
                "enableMiuiIslandLabelImage" to payload.display.enableMiuiIslandLabelImage,
                "miuiIslandLabelFontSize" to payload.display.miuiIslandLabelFontSize,
                "miuiIslandLabelOffsetX" to payload.display.miuiIslandLabelOffsetX,
                "miuiIslandLabelOffsetY" to payload.display.miuiIslandLabelOffsetY,
                "miuiIslandExpandedIconMode" to payload.display.miuiIslandExpandedIconMode,
            )
        )
        ContextCompat.startForegroundService(context, buildServiceIntent(context, payload))
        true
    } catch (e: Exception) {
        Log.w("LiveUpdateScheduler", DiagnosticLogMessages.LOG_START_LIVE_UPDATE_SERVICE_FAILED, e)
        UmengDiagnosticReporter.report(
            context = context.applicationContext,
            category = "live_update_scheduler_start_failed",
            message = DiagnosticLogMessages.LIVE_UPDATE_SCHEDULER_START_FAILED,
            throwable = e,
            dedupeKey = "live_update_scheduler_start_failed",
            bypassThrottle = true,
            extras = mapOf(
                "courseName" to payload.currentCourse.name,
                "stage" to payload.stage,
            )
        )
        false
    }
}
