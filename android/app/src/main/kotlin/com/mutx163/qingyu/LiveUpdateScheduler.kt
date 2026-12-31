package com.mutx163.qingyu

import com.mutx163.qingyu.app.LiveUpdateStageLogic
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.calendar.HolidayPreferences
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import com.mutx163.qingyu.pages.live.LiveNativeSnapshotBuilder
import com.mutx163.qingyu.pages.live.LiveSnapshotBuilder
import com.mutx163.qingyu.widgetdata.LiveTestingFixtureData
import com.mutx163.qingyu.infra.AppLogStore
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

internal fun liveSchedulerWeekExclusion(
    week: Int,
    startWeek: Int,
    endWeek: Int,
    isOddWeek: Boolean,
    isEvenWeek: Boolean,
    customWeeks: List<Int>?,
    suspendedWeeks: List<Int>?,
): String? {
    if (suspendedWeeks?.contains(week) == true) return "suspended"
    if (!customWeeks.isNullOrEmpty()) return "custom_week_mismatch".takeUnless { week in customWeeks }
    if (week < startWeek || week > endWeek) return "outside_week_range"
    if (isOddWeek && week % 2 == 0) return "odd_weeks_only"
    if (isEvenWeek && week % 2 != 0) return "even_weeks_only"
    return null
}

internal fun liveSchedulerCourseIsInWeek(
    week: Int,
    startWeek: Int,
    endWeek: Int,
    isOddWeek: Boolean,
    isEvenWeek: Boolean,
    customWeeks: List<Int>?,
): Boolean = liveSchedulerWeekExclusion(week, startWeek, endWeek, isOddWeek, isEvenWeek, customWeeks, null) == null

internal fun liveSchedulerCourseIsActiveInWeek(
    week: Int,
    suspendedWeeks: List<Int>?,
    startWeek: Int,
    endWeek: Int,
    isOddWeek: Boolean,
    isEvenWeek: Boolean,
    customWeeks: List<Int>?,
): Boolean = liveSchedulerWeekExclusion(
    week, startWeek, endWeek, isOddWeek, isEvenWeek, customWeeks, suspendedWeeks,
) == null

/**
 * The legacy snapshot-level `isHoliday` flag captures Flutter's full holiday
 * semantics (including adjusted workdays) but only for the day the snapshot
 * was synced. It must never be applied to later days, otherwise one holiday
 * sync would suppress the island for every following day until the app is
 * reopened.
 */
internal fun liveSchedulerIsLegacyHolidayFlagActive(
    isHoliday: Boolean,
    isHolidayDate: String?,
    year: Int,
    month: Int,
    dayOfMonth: Int,
): Boolean {
    if (!isHoliday) {
        return false
    }
    if (isHolidayDate.isNullOrBlank()) {
        return false
    }
    // Locale.US：设备语言为阿语/波斯语时，不带 Locale 的 String.format 会产出
    // ٢٠٢٦-١٠-٠٢ / ۲۰۲۶-۱۰-۰۲，而 Flutter 下发的假期键恒为 ASCII，两边永不相等
    // → 假期当天超级岛照开、自动静音照跑。同仓 ExamReminderScheduler.kt:226 对
    // 同一个格式串已经写了 Locale.US。
    return isHolidayDate == String.format(
        Locale.US,
        "%04d-%02d-%02d",
        year,
        month,
        dayOfMonth,
    )
}

/**
 * Same priority as Flutter [TimetableProvider.isHoliday]:
 * 1. Effective adjusted workday (makeup) → not holiday (beats override)
 * 2. holidayOverrideEnabled → holiday
 * 3. enableHolidayMarking off → not holiday
 * 4. Else membership in [holidayDates]
 */
internal fun liveSchedulerIsDateHoliday(
    holidayDates: Set<String>,
    holidayOverrideEnabled: Boolean,
    enableHolidayMarking: Boolean,
    year: Int,
    month: Int,
    dayOfMonth: Int,
    adjustedWorkdayDates: Set<String> = emptySet(),
): Boolean {
    val dateStr = String.format(
        Locale.US,
        "%04d-%02d-%02d",
        year,
        month,
        dayOfMonth,
    )
    if (adjustedWorkdayDates.contains(dateStr)) {
        return false
    }
    if (holidayOverrideEnabled) {
        return true
    }
    if (!enableHolidayMarking || holidayDates.isEmpty()) {
        return false
    }
    return holidayDates.contains(dateStr)
}

internal fun liveSchedulerCanDisplayDuring(
    liveEnableDuringClass: Boolean,
    livePromoteDuringClass: Boolean,
    liveShowDuringClassNotification: Boolean,
): Boolean {
    return liveEnableDuringClass &&
        (livePromoteDuringClass || liveShowDuringClassNotification)
}

internal fun liveSchedulerResolveStage(
    nowMillis: Long,
    startAtMillis: Long,
    endAtMillis: Long,
    blockedUntilMillis: Long?,
    liveShowBeforeClassMinutes: Int,
    liveClassReminderStartMinutes: Int,
    endReminderLeadMillis: Long,
    liveEnableBeforeClass: Boolean,
    liveEnableDuringClass: Boolean,
    liveEnableBeforeEnd: Boolean,
    livePromoteDuringClass: Boolean,
    liveShowDuringClassNotification: Boolean,
): String? {
    val beforeClassLeadMillis = liveShowBeforeClassMinutes * 60_000L
    // P1-13：算法本体在 `app/LiveUpdateStageLogic`（与 LiveUpdateService 共用）。这里只做
    // 「分钟 → 毫秒窗口」的换算；blockedUntil 照传（连堂课屏蔽点属于调度侧口径）。
    return LiveUpdateStageLogic.resolveStage(
        nowMillis = nowMillis,
        startAtMillis = startAtMillis,
        endAtMillis = endAtMillis,
        blockedUntilMillis = blockedUntilMillis,
        beforeClassLeadMillis = beforeClassLeadMillis,
        liveClassReminderStartMinutes = liveClassReminderStartMinutes,
        endReminderLeadMillis = endReminderLeadMillis,
        enableBeforeClass = liveEnableBeforeClass,
        enableDuringClass = liveEnableDuringClass,
        enableBeforeEnd = liveEnableBeforeEnd,
        promoteDuringClass = livePromoteDuringClass,
        showDuringClassNotification = liveShowDuringClassNotification,
    )
}

internal data class LiveSchedulerTestCourse(
    val id: String,
    val dayOfWeek: Int,
    val startSection: Int,
    val endSection: Int,
    val startTime: String,
    val endTime: String,
    val startWeek: Int,
    val endWeek: Int,
    val isOddWeek: Boolean = false,
    val isEvenWeek: Boolean = false,
    val customWeeks: List<Int>? = null,
    val suspendedWeeks: List<Int>? = null,
)

internal data class LiveSchedulerTestSettings(
    val liveShowBeforeClassMinutes: Int = 20,
    val liveClassReminderStartMinutes: Int = 0,
    val liveEnableBeforeClass: Boolean = true,
    val liveEnableDuringClass: Boolean = true,
    val liveEnableBeforeEnd: Boolean = true,
    val livePromoteDuringClass: Boolean = true,
    val liveShowDuringClassNotification: Boolean = true,
    val liveTimeCorrectionSeconds: Int = 0,
)

internal data class LiveSchedulerTestSnapshot(
    val currentWeek: Int,
    val semesterStartMillis: Long?,
    val endReminderLeadMillis: Long = 600_000L,
    val holidayDates: Set<String> = emptySet(),
    val adjustedWorkdayDates: Set<String> = emptySet(),
    val holidayOverrideEnabled: Boolean = false,
    val enableHolidayMarking: Boolean = true,
    val courses: List<LiveSchedulerTestCourse>,
    val settings: LiveSchedulerTestSettings = LiveSchedulerTestSettings(),
)

internal data class LiveSchedulerActiveSelection(
    val courseId: String,
    val stage: String,
)

internal fun liveSchedulerFindActiveSelection(
    snapshot: LiveSchedulerTestSnapshot,
    nowMillis: Long,
): LiveSchedulerActiveSelection? {
    if (snapshot.semesterStartMillis == null) {
        return null
    }

    val nowCalendar = Calendar.getInstance().apply { timeInMillis = nowMillis }
    if (
        liveSchedulerIsDateHoliday(
            holidayDates = snapshot.holidayDates,
            holidayOverrideEnabled = snapshot.holidayOverrideEnabled,
            enableHolidayMarking = snapshot.enableHolidayMarking,
            year = nowCalendar.get(Calendar.YEAR),
            month = nowCalendar.get(Calendar.MONTH) + 1,
            dayOfMonth = nowCalendar.get(Calendar.DAY_OF_MONTH),
            adjustedWorkdayDates = snapshot.adjustedWorkdayDates,
        )
    ) {
        return null
    }

    val targetWeek = liveSchedulerCalculateCalendarWeekForDate(
        semesterStartMillis = snapshot.semesterStartMillis,
        currentWeek = snapshot.currentWeek,
        dateMillis = nowMillis,
    )
    if (targetWeek < 1) {
        return null
    }

    val todayCourses = snapshot.courses
        .filter { course ->
            course.dayOfWeek ==
                nowCalendar.get(Calendar.DAY_OF_WEEK).toWeekday() &&
                liveSchedulerCourseIsActiveInWeek(
                    week = targetWeek,
                    suspendedWeeks = course.suspendedWeeks,
                    startWeek = course.startWeek,
                    endWeek = course.endWeek,
                    isOddWeek = course.isOddWeek,
                    isEvenWeek = course.isEvenWeek,
                    customWeeks = course.customWeeks,
                )
        }
        // 键必须与桌面卡片一致：同一节次的两门课（早读 07:00 与第一大节 08:00
        // 都被钉在第 1 节）只按 startSection 排，谁在前取决于导入数组顺序，
        // 于是"下节课"会取错、课前 blockedUntil 的窗口也跟着错。口径同 :1924-1928
        // ——那里改了一处，同族这三处当时漏了。
        .sortedWith(compareBy({ it.startSection }, { it.startTime }))
    if (todayCourses.isEmpty()) {
        return null
    }

    for ((index, course) in todayCourses.withIndex()) {
        val startAtMillis = liveSchedulerBuildCorrectedCourseDateTimeMillis(
            nowCalendar,
            course.startTime,
            snapshot.settings.liveTimeCorrectionSeconds,
        ) ?: continue
        val endAtMillis = liveSchedulerBuildCorrectedCourseDateTimeMillis(
            nowCalendar,
            course.endTime,
            snapshot.settings.liveTimeCorrectionSeconds,
        ) ?: continue
        val blockedUntilMillis = liveSchedulerResolveBeforeClassBlockedUntil(
            todayCourses,
            index,
            nowCalendar,
            snapshot.settings.liveTimeCorrectionSeconds,
        )
        val stage = liveSchedulerResolveStage(
            nowMillis = nowMillis,
            startAtMillis = startAtMillis,
            endAtMillis = endAtMillis,
            blockedUntilMillis = blockedUntilMillis,
            liveShowBeforeClassMinutes = snapshot.settings.liveShowBeforeClassMinutes,
            liveClassReminderStartMinutes = snapshot.settings.liveClassReminderStartMinutes,
            endReminderLeadMillis = snapshot.endReminderLeadMillis,
            liveEnableBeforeClass = snapshot.settings.liveEnableBeforeClass,
            liveEnableDuringClass = snapshot.settings.liveEnableDuringClass,
            liveEnableBeforeEnd = snapshot.settings.liveEnableBeforeEnd,
            livePromoteDuringClass = snapshot.settings.livePromoteDuringClass,
            liveShowDuringClassNotification = snapshot.settings.liveShowDuringClassNotification,
        ) ?: continue
        return LiveSchedulerActiveSelection(courseId = course.id, stage = stage)
    }
    return null
}

private fun liveSchedulerBuildCourseDateTimeMillis(
    dateCalendar: Calendar,
    courseTime: String,
): Long? = LiveClock.toMillis(dateCalendar, courseTime)

private fun liveSchedulerBuildCorrectedCourseDateTimeMillis(
    dateCalendar: Calendar,
    courseTime: String,
    liveTimeCorrectionSeconds: Int,
): Long? {
    val baseMillis = liveSchedulerBuildCourseDateTimeMillis(dateCalendar, courseTime) ?: return null
    return baseMillis + liveTimeCorrectionSeconds * 1000L
}

private fun liveSchedulerResolveBeforeClassBlockedUntil(
    sameDayCourses: List<LiveSchedulerTestCourse>,
    courseIndex: Int,
    dateCalendar: Calendar,
    liveTimeCorrectionSeconds: Int,
): Long? {
    if (courseIndex <= 0 || courseIndex >= sameDayCourses.size) {
        return null
    }

    val course = sameDayCourses[courseIndex]
    val courseStartAtMillis = liveSchedulerBuildCorrectedCourseDateTimeMillis(
        dateCalendar,
        course.startTime,
        liveTimeCorrectionSeconds,
    ) ?: return null

    var blockedUntilMillis: Long? = null
    for (index in 0 until courseIndex) {
        val previousCourse = sameDayCourses[index]
        val previousStartAtMillis = liveSchedulerBuildCorrectedCourseDateTimeMillis(
            dateCalendar,
            previousCourse.startTime,
            liveTimeCorrectionSeconds,
        ) ?: continue
        val previousEndAtMillis = liveSchedulerBuildCorrectedCourseDateTimeMillis(
            dateCalendar,
            previousCourse.endTime,
            liveTimeCorrectionSeconds,
        ) ?: continue
        if (previousStartAtMillis > courseStartAtMillis) {
            continue
        }
        blockedUntilMillis = maxOf(
            blockedUntilMillis ?: Long.MIN_VALUE,
            previousEndAtMillis,
        )
    }

    return blockedUntilMillis
}

internal fun liveSchedulerCalculateWeekForDate(
    semesterStartMillis: Long?,
    currentWeek: Int,
    dateMillis: Long,
    semesterWeekCount: Int? = null,
): Int {
    if (semesterStartMillis == null) {
        return currentWeek
    }
    val normalizedDate = Calendar.getInstance().apply {
        timeInMillis = dateMillis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, -(get(Calendar.DAY_OF_WEEK).toWeekday() - 1))
    }
    val normalizedStart = Calendar.getInstance().apply {
        timeInMillis = semesterStartMillis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, -(get(Calendar.DAY_OF_WEEK).toWeekday() - 1))
    }
    // Round instead of truncate so a DST transition inside the range
    // (23h/25h day) cannot shift the whole diff down by one day.
    val diffDays = Math.round(
        (normalizedDate.timeInMillis - normalizedStart.timeInMillis) / 86_400_000.0
    ).toInt()
    val week = (diffDays / 7) + 1
    if (week < 1) {
        return 0
    }
    if (semesterWeekCount != null && week > semesterWeekCount) {
        return semesterWeekCount
    }
    return week
}

/** Calendar week for live-activity scheduling (no [semesterWeekCount] clamp). */
internal fun liveSchedulerCalculateCalendarWeekForDate(
    semesterStartMillis: Long?,
    currentWeek: Int,
    dateMillis: Long,
): Int {
    return liveSchedulerCalculateWeekForDate(
        semesterStartMillis = semesterStartMillis,
        currentWeek = currentWeek,
        dateMillis = dateMillis,
        semesterWeekCount = null,
    )
}

private data class NativeSectionTime(
    val startTime: String,
    val endTime: String,
)

private data class NativeCourse(
    val id: String,
    val name: String,
    val shortName: String?,
    val teacher: String,
    val location: String,
    val dayOfWeek: Int,
    val startSection: Int,
    val endSection: Int,
    val startTime: String,
    val endTime: String,
    val startWeek: Int,
    val endWeek: Int,
    val isOddWeek: Boolean,
    val isEvenWeek: Boolean,
    val customWeeks: List<Int>?,
    val suspendedWeeks: List<Int>?,
    val note: String?,
) {
    fun weekExclusion(week: Int) = liveSchedulerWeekExclusion(
        week, startWeek, endWeek, isOddWeek, isEvenWeek, customWeeks, suspendedWeeks,
    )

    fun isInWeek(week: Int) = weekExclusion(week) == null
}

private data class NativeLiveSettings(
    val sections: List<NativeSectionTime>,
    val semesterWeekCount: Int,
    val liveShowCourseName: Boolean,
    val liveShowLocation: Boolean,
    val liveShowCountdown: Boolean,
    val liveCountdownTextStyle: String,
    val liveShowStageText: Boolean,
    val liveEnableBeforeClass: Boolean,
    val liveEnableDuringClass: Boolean,
    val liveEnableBeforeEnd: Boolean,
    val livePromoteDuringClass: Boolean,
    val liveShowDuringClassNotification: Boolean,
    val liveUseShortName: Boolean,
    val liveHidePrefixText: Boolean,
    val liveDuringClassTimeDisplayMode: String,
    val liveEnableMiuiIslandLabelImage: Boolean,
    val liveDuringEndShowCourseName: Boolean,
    val liveDuringEndShowLocation: Boolean,
    val liveDuringEndShowCountdown: Boolean,
    val liveDuringEndCountdownTextStyle: String,
    val liveDuringEndShowStageText: Boolean,
    val liveDuringEndUseShortName: Boolean,
    val liveDuringEndHidePrefixText: Boolean,
    val liveDuringEndFollowBeforeClass: Boolean,
    val liveDuringEndTimeDisplayMode: String,
    val liveDuringEndEnableMiuiIslandLabelImage: Boolean,
    val liveMiuiIslandLabelStyle: String,
    val liveMiuiIslandLabelContent: String,
    val liveMiuiIslandLabelFontColor: String,
    val liveMiuiIslandLabelFontWeight: String,
    val liveMiuiIslandLabelRenderQuality: String,
    val liveMiuiIslandLabelFontSize: Float,
    val liveMiuiIslandLabelOffsetX: Float,
    val liveMiuiIslandLabelOffsetY: Float,
    val liveMiuiIslandLabelLogoPath: String?,
    val liveMiuiIslandLabelLogoCornerRadius: Float,
    val liveMiuiIslandExpandedIconMode: String,
    val liveMiuiIslandExpandedIconPath: String?,
    val liveDuringEndMiuiIslandLabelStyle: String,
    val liveDuringEndMiuiIslandLabelContent: String,
    val liveDuringEndMiuiIslandLabelFontColor: String,
    val liveDuringEndMiuiIslandLabelFontWeight: String,
    val liveDuringEndMiuiIslandLabelRenderQuality: String,
    val liveDuringEndMiuiIslandLabelFontSize: Float,
    val liveDuringEndMiuiIslandLabelOffsetX: Float,
    val liveDuringEndMiuiIslandLabelOffsetY: Float,
    val liveDuringEndMiuiIslandLabelLogoPath: String?,
    val liveDuringEndMiuiIslandLabelLogoCornerRadius: Float,
    val liveDuringEndMiuiIslandExpandedIconMode: String,
    val liveDuringEndMiuiIslandExpandedIconPath: String?,
    val liveExpandedDetailFields: List<String>?,
    val liveDuringEndExpandedDetailFields: List<String>?,
    val liveShowBeforeClassMinutes: Int,
    val liveClassReminderStartMinutes: Int,
    val liveEndSecondsCountdownThreshold: Int,
    val liveTimeCorrectionSeconds: Int,
    val liveBeforeClassQuickAction: String,
    val liveBeforeClassQuickActionAutoMinutes: Int,
)

private data class NativeScheduleSnapshot(
    val currentWeek: Int,
    val semesterStartMillis: Long?,
    val endReminderLeadMillis: Long,
    val isHoliday: Boolean,
    /** Date (yyyy-MM-dd) the [isHoliday] flag was computed for; flag is only valid on that day. */
    val isHolidayDate: String?,
    val holidayDates: Set<String>,
    val adjustedWorkdayDates: Set<String>,
    val holidayOverrideEnabled: Boolean,
    val enableHolidayMarking: Boolean,
    val courses: List<NativeCourse>,
    val settings: NativeLiveSettings,
)

private data class ScheduledSelection(
    val currentCourse: NativeCourse,
    val nextCourse: NativeCourse?,
    val stage: String,
    val triggerAtMillis: Long,
    val blockedUntilMillis: Long?,
    val startAtMillis: Long,
    val endAtMillis: Long,
    val progressBreakOffsetsMillis: LongArray,
    val progressMilestoneLabels: List<String>,
    val progressMilestoneTimeTexts: List<String>,
)

private data class FutureStageTrigger(
    val stage: String,
    val triggerAtMillis: Long,
)

private class ScheduleTrace(private val snapshot: NativeScheduleSnapshot) {
    private val counts = linkedMapOf<String, Int>()
    private var phase = "initial"

    fun begin(phase: String, week: Int) {
        val alignment = if (snapshot.currentWeek == week) "aligned" else "different_week"
        this.phase = "$phase.$alignment"
    }

    fun course(result: String) {
        val reason = result.replace('=', '.')
        counts[reason] = (counts[reason] ?: 0) + 1
    }

    fun finish(result: String, selection: ScheduledSelection? = null) {
        val stage = selection?.stage ?: "none"
        val summary = counts.entries.joinToString("+") { "${it.key}.${it.value}" }
        AppLogStore.recordScheduleDecision("$phase.$result.$stage+$summary")
        counts.clear()
    }
}

/** Future alarm time for the auto before-class quick action, or null when
 *  disabled / not strictly in the future. Honors [blockedUntilMillis] so the
 *  trigger of a later course never fires while an earlier course still runs. */
internal fun liveSchedulerQuickActionTriggerAt(
    autoMinutes: Int,
    action: String,
    startAtMillis: Long,
    blockedUntilMillis: Long?,
    nowMillis: Long,
): Long? {
    val leadMillis = autoMinutes * 60_000L
    if (leadMillis <= 0L || action == "none") {
        return null
    }
    val triggerAt = maxOf(
        startAtMillis - leadMillis,
        blockedUntilMillis ?: Long.MIN_VALUE,
    )
    return triggerAt.takeIf { it > nowMillis && it < startAtMillis }
}

/** Whether the auto quick action window [startAt - lead, startAt) already
 *  covers [nowMillis] (due to apply now, e.g. after an alarm or app open). */
/**
 * 服务侧自动课前动作的触发窗：**只在 [startAtMillis - leadMillis, startAtMillis) 内**成立。
 *
 * 与 [liveSchedulerQuickActionIsDue] 同判据（那里写的是 `nowMillis >= startAtMillis →
 * false`，注释原话 "Window closed"）。服务侧原来只判下界，于是用户**上课之后**才把
 * 岛拉起来时，它会立刻执行课前动作：08:00-09:40 的课、自动静音提前 20 分钟，09:00
 * 起岛 → 当场把铃声设为静音，恢复点排在 09:40，用户正在上课却被静音半节课。
 */
internal fun liveSchedulerAutoQuickActionIsDue(
    leadMillis: Long,
    action: String,
    startAtMillis: Long,
    nowMillis: Long,
): Boolean {
    if (leadMillis <= 0L || action == BeforeClassQuickActionRestore.ACTION_NONE) {
        return false
    }
    if (nowMillis >= startAtMillis) {
        return false
    }
    return nowMillis >= startAtMillis - leadMillis
}

internal fun liveSchedulerQuickActionIsDue(
    autoMinutes: Int,
    action: String,
    startAtMillis: Long,
    blockedUntilMillis: Long?,
    nowMillis: Long,
    testStartedAtMillis: Long = Long.MIN_VALUE,
): Boolean {
    if (nowMillis >= startAtMillis) {
        return false
    }
    return liveSchedulerQuickActionTriggerAt(
        autoMinutes = autoMinutes,
        action = action,
        startAtMillis = startAtMillis,
        blockedUntilMillis = blockedUntilMillis,
        nowMillis = Long.MIN_VALUE,
    )?.let { it in testStartedAtMillis..nowMillis } ?: false
}

private data class LiveUpdatePayload(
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
    val showCountdown: Boolean,
    val countdownTextStyle: String,
    val showStageText: Boolean,
    val showCourseNameInIsland: Boolean,
    val showLocationInIsland: Boolean,
    val useShortNameInIsland: Boolean,
    val hidePrefixText: Boolean,
    val duringClassTimeDisplayMode: String,
    val enableMiuiIslandLabelImage: Boolean,
    val miuiIslandLabelStyle: String,
    val miuiIslandLabelContent: String,
    val miuiIslandLabelFontColor: String,
    val miuiIslandLabelFontWeight: String,
    val miuiIslandLabelRenderQuality: String,
    val miuiIslandLabelFontSize: Float,
    val miuiIslandLabelOffsetX: Float,
    val miuiIslandLabelOffsetY: Float,
    val miuiIslandLabelLogoPath: String?,
    val miuiIslandLabelLogoCornerRadius: Float,
    val miuiIslandExpandedIconMode: String,
    val miuiIslandExpandedIconPath: String?,
    val expandedDetailFields: List<String>?,
    val beforeClassQuickAction: String,
    val beforeClassQuickActionAutoLeadMillis: Long,
    val progressBreakOffsetsMillis: LongArray,
    val progressMilestoneLabels: List<String>,
    val progressMilestoneTimeTexts: List<String>,
    /** When true, ticker re-validates against the schedule snapshot (scheduler path). */
    val validateAgainstSchedule: Boolean = true,
)

private fun normalizeNullableText(value: String?): String? {
    val normalized = value?.trim() ?: return null
    if (normalized.isEmpty() || normalized.equals("null", ignoreCase = true)) {
        return null
    }
    return normalized
}

private fun normalizeText(value: String?): String = normalizeNullableText(value) ?: ""

/**
 * 展开详情默认行序（非提升态：状态栏通知展开）。
 *
 * 这是 **历史固定顺序**，也是快照缺失/老版本 APK 时的兜底；设置页的
 * 「展开详情」只是在这条顺序上做显隐与调序，默认值必须与它逐字一致，
 * 否则「加了自定义功能以后展开态长得和以前不一样」。
 * 改这里等于改所有缺省用户的展开态，务必同步 LiveUpdateService 的
 * `expandedDetailDefaultOrder` 与设置枚举 [LiveExpandedDetailField] 顺序。
 */
internal val EXPANDED_DETAIL_DEFAULT_ORDER: List<String> = listOf(
    "stage", "shortName", "progress", "status",
    "time", "location", "teacher", "next", "note",
)

/**
 * 提升态（超级岛展开）默认行序：与 [EXPANDED_DETAIL_DEFAULT_ORDER] 同一套
 * 字段，但历史默认不含 stage 首行、且 progress 在 status 之前的顺序略有
 * 不同。同样必须与 LiveUpdateService 逐字一致。
 */
internal val PROMOTED_EXPANDED_DETAIL_DEFAULT_ORDER: List<String> = listOf(
    "progress", "status", "time", "location",
    "teacher", "shortName", "next", "note",
)

/**
 * 展开详情字段名单的**写法版本**。
 *
 * 名单里「没提到某个字段」有两种含义——「用户把它关掉了」与「发送方不认识这个
 * 字段（老 APK 写的快照）」——只能靠发送方声明的写法版本区分：
 * - 版本 ≥ 本常量：名单是完整语义，没提到 = 用户关掉，必须原样保留；
 * - 版本缺失/更老：缺字段可能只是它不认识，按默认顺序补齐，保住历史全显示。
 *
 * 快照 JSON 的 `settings.liveExpandedDetailSchemaVersion` 由 Dart 侧
 * `kLiveExpandedDetailSchemaVersion` 写入，两侧必须同步；payload 路径是同一次
 * 安装内的 Flutter → 原生，天然同版本，直接用本常量。
 */
internal const val EXPANDED_DETAIL_SCHEMA_VERSION = 1

/**
 * 只做清洗：丢掉不认识的字段、去重，保留用户给的顺序。**不补齐**。
 */
internal fun sanitizeExpandedDetailOrder(declared: List<String>): List<String> {
    val known = EXPANDED_DETAIL_DEFAULT_ORDER.toSet()
    val result = ArrayList<String>(declared.size)
    for (key in declared) {
        if (key in known && key !in result) {
            result += key
        }
    }
    return result
}

/**
 * 解析展开详情字段列表。
 *
 * 语义：
 * - 快照/Intent **没有这个 key**（null / 未知类型）→ 返回 [EXPANDED_DETAIL_DEFAULT_ORDER]
 *   等价的全显示顺序，让老快照保持历史展开态；
 * - 显式空数组 → 空列表 = 全隐藏（用户真的把每一项都关了）；
 * - [senderSchemaVersion] ≥ [EXPANDED_DETAIL_SCHEMA_VERSION] → 只清洗，没提到的
 *   字段就是用户关掉的，原样生效；
 * - [senderSchemaVersion] 更老（老快照）→ 保持用户顺序、末尾补齐没提到的字段，
 *   避免字段新增后整块详情凭空消失。
 *
 * 注意：**不要返回 null**。原生下拉的 `expandedDetailFields ?: listOf(...)`
 * 兜底两处默认顺序不同（非提升态 9 行、提升态 8 行且无 stage），一旦把
 * 一个「未读快照」也解析成那个顺序，那些从未进过设置页的用户在课中看到
 * 的超级岛展开态就会被换成非提升态顺序（多出阶段行、进度换成状态行），
 * 即 issue 里「展开态长得和之前不一样」。用本函数的返回值覆盖请求顺序，
 * 下拉顺序只影响字段完整缺失的极端情形。
 */
internal fun parseExpandedDetailFields(
    raw: Any?,
    senderSchemaVersion: Int = EXPANDED_DETAIL_SCHEMA_VERSION,
): List<String> {
    val declared = when (raw) {
        is JSONArray -> buildList {
            for (index in 0 until raw.length()) {
                raw.optString(index).takeIf { it.isNotEmpty() }?.let(::add)
            }
        }
        is List<*> -> raw.mapNotNull { it as? String }.filter { it.isNotEmpty() }
        else -> null
    } ?: return EXPANDED_DETAIL_DEFAULT_ORDER
    if (declared.isEmpty()) {
        return declared
    }
    return if (senderSchemaVersion >= EXPANDED_DETAIL_SCHEMA_VERSION) {
        sanitizeExpandedDetailOrder(declared)
    } else {
        // 老发送方保持原语义：先过滤未知项，再按默认顺序补齐。
        completeExpandedDetailOrder(declared)
    }
}

/**
 * 补齐 [declared] 里没有的字段：保持用户顺序，未知/重复项丢弃，末尾按默认
 * 顺序补全。空列表原样保留（全隐藏由设置页的「全关」表达）。
 *
 * **只给老发送方用**（见 [parseExpandedDetailFields] 的写法版本分支）：对本版本的
 * 名单调用它会把用户关掉的字段补回来，即隐藏失效。
 */
internal fun completeExpandedDetailOrder(
    declared: List<String>,
    defaults: List<String> = EXPANDED_DETAIL_DEFAULT_ORDER,
): List<String> {
    if (declared.isEmpty()) {
        return declared
    }
    val known = defaults.toSet()
    val result = ArrayList<String>(defaults.size)
    for (key in declared) {
        if (key in known && key !in result) {
            result += key
        }
    }
    for (key in defaults) {
        if (key !in result) {
            result += key
        }
    }
    return result
}

private fun parseIntList(raw: Any?): List<Int>? {
    return when (raw) {
        is JSONArray -> buildList {
            for (index in 0 until raw.length()) {
                val value = raw.opt(index)
                when (value) {
                    is Number -> add(value.toInt())
                    is String -> value.toIntOrNull()?.let(::add)
                }
            }
        }.takeIf { it.isNotEmpty() }
        is List<*> -> raw.mapNotNull {
            when (it) {
                is Number -> it.toInt()
                is String -> it.toIntOrNull()
                else -> null
            }
        }.takeIf { it.isNotEmpty() }
        else -> null
    }
}

/** FGS 后台启动被拒后的重试参数：指数退避（60s→120s→240s→…），封顶 15 分钟；
 *  超过次数上限后放弃本次 FGS 拉起、降级为普通通知，链条交由下一课节闹钟自愈。 */
private const val FGS_RETRY_BASE_DELAY_MILLIS = 60_000L
private const val FGS_RETRY_MAX_DELAY_MILLIS = 15 * 60_000L
const val FGS_RETRY_MAX_ATTEMPTS = 3

/// 第 [attempt] 次重试（从 1 计）前的退避时长；纯函数，单测与调度共用。
fun liveSchedulerFgsRetryDelayMillis(attempt: Int): Long =
    (FGS_RETRY_BASE_DELAY_MILLIS shl (attempt - 1).coerceAtMost(4))
        .coerceAtMost(FGS_RETRY_MAX_DELAY_MILLIS)

/// [LiveUpdateScheduler.rescheduleDetailed] 的结果：调用方据其决定超级岛的生死。
enum class LiveUpdateRescheduleOutcome {
    /// 本次已成功拉起/刷新前台服务。
    STARTED,

    /// 拉起被拒，退避重试闹钟已排（岛必须保持，等重试送达新负载）。
    RETRY_PENDING,

    /// 当前无活跃课节，已排下一次课节闹钟（岛应停止）。
    SCHEDULED,

    /// 无快照/假期/无后续课节（岛应停止）。
    IDLE,

    /// 测试会话接管调度（岛保持现状）。
    SUSPENDED,
}

object LiveUpdateScheduler {
    private const val TAG = "LiveUpdateScheduler"
    private const val PREFS_NAME = "live_update_scheduler"
    private const val KEY_SNAPSHOT_JSON = "snapshot_json"
    private const val KEY_SNAPSHOT_VERSION = "snapshot_version"
    private const val KEY_SUSPEND_UNTIL_MILLIS = "suspend_until_millis"
    private const val REQUEST_CODE_TRIGGER = 2002

    private const val KEY_FGS_RETRY_COUNT = "fgs_retry_count"
    private const val KEY_FGS_LAST_ATTEMPT_MILLIS = "fgs_last_attempt_millis"
    private const val FALLBACK_NOTIFICATION_TAG = "live_update_fallback"
    private const val FALLBACK_NOTIFICATION_ID = 3002
    private const val FALLBACK_NOTIFICATION_REQUEST_CODE = 3003

    /** Upper bound for the week lookahead scan so a corrupt/huge endWeek
     *  cannot make [findNextSelection] loop over thousands of weeks. */
    private const val MAX_LOOKAHEAD_WEEKS = 104

    const val ACTION_TRIGGER = "com.mutx163.qingyu.ACTION_TRIGGER_LIVE_UPDATE"

    // 自检只替换用于显示的快照，正式闹钟始终从磁盘上的真实课程读取动作。
    private data class SelfCheck(val snapshot: NativeScheduleSnapshot, val untilMillis: Long)

    @Volatile
    private var selfCheck: SelfCheck? = null

    // 自检切换阶段和退出时都可能重排，不能借此补做测试开始前已错过的动作。
    @Volatile
    private var testStartedAtMillis = Long.MIN_VALUE

    private fun activeSelfCheck(now: Long): SelfCheck? = selfCheck?.takeIf { now < it.untilMillis }

    val selfCheckActive: Boolean get() = activeSelfCheck(System.currentTimeMillis()) != null

    internal fun reportState(context: Context): Map<String, Any> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return mapOf(
            "liveSelfCheck" to selfCheckActive,
            "liveSuspended" to (suspendedUntilMillis(context) > System.currentTimeMillis()),
            "liveSnapshotPresent" to prefs.contains(KEY_SNAPSHOT_JSON),
            "liveSnapshotCurrentVersion" to (prefs.getString(KEY_SNAPSHOT_VERSION, null) == resolveAppVersionToken(context)),
            "liveServiceRetries" to prefs.getInt(KEY_FGS_RETRY_COUNT, 0),
        )
    }

    fun startSelfCheck(context: Context, snapshotJson: String, untilMillis: Long, repository: TimetableRepository) {
        suspendScheduleTriggers(context, 0)
        testStartedAtMillis = System.currentTimeMillis()
        selfCheck = SelfCheck(parseSnapshot(JSONObject(snapshotJson)), untilMillis)
        syncTimetable(context, repository)
    }

    // 课表刷新与设置写回串行，避免旧课程在读改写之间覆盖刚同步的课表。
    @Synchronized
    fun syncTimetable(context: Context, repository: TimetableRepository) {
        val snapshot = repository.snapshot
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = LiveNativeSnapshotBuilder.buildJson(
            courses = snapshot.courses,
            settingsJson = repository.settingsJson(),
            currentWeek = snapshot.currentWeek,
            semesterStartMillis = LiveNativeSnapshotBuilder.semesterStartMillis(snapshot),
            existingSnapshotJson = prefs.getString(KEY_SNAPSHOT_JSON, null),
            holidays = LiveNativeSnapshotBuilder.readHolidays(HolidayPreferences(PrefsKeyValueStore(context))) { year ->
                context.assets.open("holidays/$year.json").bufferedReader().use { it.readText() }
            },
        )
        syncSnapshot(context, json)
    }

    @Synchronized
    fun syncSettings(context: Context, settings: Map<String, Any?>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val merged = LiveSnapshotBuilder.withSettings(prefs.getString(KEY_SNAPSHOT_JSON, null), settings) ?: return
        syncSnapshot(context, merged)
    }

    private fun syncSnapshot(context: Context, snapshotJson: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SNAPSHOT_JSON, snapshotJson)
            .putString(KEY_SNAPSHOT_VERSION, resolveAppVersionToken(context))
            .apply()
        // Diagnostic: log key settings from the synced snapshot
        try {
            val settingsJson = JSONObject(snapshotJson).optJSONObject("settings")
            if (settingsJson != null) {
                UmengDiagnosticReporter.record(
                    context = context.applicationContext,
                    category = "live_update_snapshot_settings",
                    message = DiagnosticLogMessages.LIVE_UPDATE_SNAPSHOT_SETTINGS,
                    extras = mapOf(
                        "liveEnableDuringClass" to settingsJson.optBoolean("liveEnableDuringClass", true),
                        "liveEnableBeforeEnd" to settingsJson.optBoolean("liveEnableBeforeEnd", true),
                        "liveEnableBeforeClass" to settingsJson.optBoolean("liveEnableBeforeClass", true),
                        "livePromoteDuringClass" to settingsJson.optBoolean("livePromoteDuringClass", true),
                    )
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "record live snapshot settings diagnostics failed", e)
        }
        UmengDiagnosticReporter.record(
            context = context.applicationContext,
            category = "live_update_snapshot_synced",
            message = DiagnosticLogMessages.LIVE_UPDATE_SNAPSHOT_SYNCED,
            extras = mapOf(
                "snapshotLength" to snapshotJson.length
            )
        )
        // Allow immediate start: syncing inside an already-open before-class
        // window must show the island right away. Otherwise resolveNextTrigger
        // only finds future triggers and the reminder is silently skipped
        // until the next stage boundary.
        // stopStaleSessions=true: a holiday/empty selection snapshot must stop
        // any session still showing courses from before the holiday sync.
        reschedule(
            context,
            allowImmediateStart = true,
            stopStaleSessions = true,
        )
        // WorkManager backup: ensures live update can still trigger
        // when AlarmManager is suppressed (e.g. MIUI + accessibility).
        LiveUpdateRefreshWorker.ensureScheduled(context)
    }

    fun clearSnapshot(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_SNAPSHOT_JSON)
            .remove(KEY_SNAPSHOT_VERSION)
            .apply()
        UmengDiagnosticReporter.record(
            context = context.applicationContext,
            category = "live_update_snapshot_cleared",
            message = DiagnosticLogMessages.LIVE_UPDATE_SNAPSHOT_CLEARED,
        )
        cancelPendingTriggers(context)
        LiveUpdateRefreshWorker.cancel(context)
    }

    /** Cancel AlarmManager triggers without clearing the schedule snapshot. */
    fun cancelPendingTriggers(context: Context) {
        cancelScheduledAlarm(context)
    }

    fun handleAlarm(context: Context) {
        UmengDiagnosticReporter.record(
            context = context.applicationContext,
            category = "live_update_alarm_triggered",
            message = DiagnosticLogMessages.LIVE_UPDATE_ALARM_TRIGGERED,
        )
        val now = System.currentTimeMillis()
        if (suspendedUntilMillis(context) > now || activeSelfCheck(now) != null) {
            BeforeClassQuickActionRestore.restoreIfClassEnded(context, now)
            loadSnapshot(context)?.let { processAutoQuickActions(context, it, now, applyDue = true) }
        }
        reschedule(context, allowImmediateStart = true, stopStaleSessions = true)
    }

    /** Pause scheduler-driven session management until [untilMillis] (used by live-update tests). */
    fun suspendScheduleTriggers(context: Context, untilMillis: Long) {
        selfCheck = null
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_SUSPEND_UNTIL_MILLIS, untilMillis)
            .apply()
        cancelScheduledAlarm(context)
        val now = System.currentTimeMillis()
        if (untilMillis > now) {
            testStartedAtMillis = now
            scheduleAlarm(context, untilMillis)
        }
    }

    private fun suspendedUntilMillis(context: Context): Long {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_SUSPEND_UNTIL_MILLIS, 0L)
    }

    /** Whether the persisted schedule snapshot still has a course to show right now. */
    fun hasActiveLiveSelection(context: Context, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val snapshot = activeSelfCheck(nowMillis)?.snapshot ?: loadSnapshot(context) ?: return false
        return hasActiveLiveSelection(snapshot, context, nowMillis)
    }

    /** Stop the foreground live-update service without clearing the schedule snapshot. */
    fun stopRunningLiveUpdate(context: Context) {
        context.stopService(Intent(context, LiveUpdateService::class.java))
    }

    fun handleBootReschedule(context: Context) {
        BeforeClassQuickActionRestore.restoreOnBoot(context.applicationContext)
        reschedule(context, allowImmediateStart = true, stopStaleSessions = true)
    }

    fun handleTimeReschedule(context: Context) {
        testStartedAtMillis = Long.MIN_VALUE
        reschedule(context, allowImmediateStart = true, stopStaleSessions = true)
    }

    fun onLiveUpdateStopped(context: Context) {
        UmengDiagnosticReporter.record(
            context = context.applicationContext,
            category = "live_update_scheduler_resume",
            message = DiagnosticLogMessages.LIVE_UPDATE_SCHEDULER_RESUME,
        )
        reschedule(context, allowImmediateStart = false)
    }

    fun buildServiceIntentFromMethodPayload(
        context: Context,
        data: Map<String, Any>,
    ): Intent {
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

        val payload = LiveUpdatePayload(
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
        return buildServiceIntent(context, payload)
    }

    // 兼容旧布尔语义：仅当本次成功拉起前台服务时为 true。
    fun reschedule(
        context: Context,
        allowImmediateStart: Boolean,
        stopStaleSessions: Boolean = false,
    ): Boolean {
        return rescheduleDetailed(context, allowImmediateStart, stopStaleSessions) ==
            LiveUpdateRescheduleOutcome.STARTED
    }

    // 重排调度并返回结构化结果；岛的生死由结果决定（详见 [LiveUpdateRescheduleOutcome]）。
    fun rescheduleDetailed(
        context: Context,
        allowImmediateStart: Boolean,
        stopStaleSessions: Boolean = false,
    ): LiveUpdateRescheduleOutcome {
        cancelScheduledAlarm(context)
        val recording = AppLogStore.isReportRecordingActive()
        val suspendUntil = suspendedUntilMillis(context)
        if (suspendUntil > System.currentTimeMillis()) {
            // A live-update test session owns the island right now; defer any
            // scheduler-driven start/stop so it cannot overwrite the test.
            scheduleAlarm(context, suspendUntil)
            if (recording) AppLogStore.recordScheduleDecision("suspended")
            return LiveUpdateRescheduleOutcome.SUSPENDED
        }
        val test = activeSelfCheck(System.currentTimeMillis())
        val snapshot = test?.snapshot ?: loadSnapshot(context) ?: run {
            if (recording) AppLogStore.recordScheduleDecision("no_snapshot")
            if (stopStaleSessions) {
                stopRunningLiveUpdate(context)
            }
            resetFgsRetryCountIfNoActiveClass(context)
            return LiveUpdateRescheduleOutcome.IDLE
        }
        val trace = if (recording) ScheduleTrace(snapshot) else null
        if (test == null && stopStaleSessions && snapshot.semesterStartMillis == null) {
            trace?.finish("semester_start_missing")
            stopRunningLiveUpdate(context)
            UmengDiagnosticReporter.record(
                context = context.applicationContext,
                category = "live_update_semester_start_missing",
                message = DiagnosticLogMessages.LIVE_UPDATE_SEMESTER_START_MISSING,
            )
            resetFgsRetryCountIfNoActiveClass(context)
            return LiveUpdateRescheduleOutcome.IDLE
        }
        // 日期列表由当前课、快捷动作和未来候选各自按日期过滤，今天放假也要排节后的闹钟。
        val nowCalendar = Calendar.getInstance()
        if (isLegacyHolidayFlagActive(snapshot, nowCalendar)) {
            trace?.finish("holiday")
            if (stopStaleSessions) {
                stopRunningLiveUpdate(context)
            }
            UmengDiagnosticReporter.record(
                context = context.applicationContext,
                category = "live_update_reschedule_holiday",
                message = DiagnosticLogMessages.LIVE_UPDATE_RESCHEDULE_HOLIDAY,
            )
            resetFgsRetryCountIfNoActiveClass(context)
            return LiveUpdateRescheduleOutcome.IDLE
        }
        val now = System.currentTimeMillis()
        val activeSelection = findActiveSelection(context, snapshot, now, trace)
        if (activeSelection == null) {
            // 课节已结束/未开始：本课节的退避计数失去意义，复位，避免残留计数
            // 让下一课节继承缩短的重试预算、甚至首次被拒即放弃（2026-09 审计修复）。
            resetFgsRetryCountIfNoActiveClass(context)
        }
        if (allowImmediateStart) {
            if (activeSelection != null) {
                trace?.finish("selected_active", activeSelection)
                UmengDiagnosticReporter.record(
                    context = context.applicationContext,
                    category = "live_update_reschedule_active",
                    message = DiagnosticLogMessages.LIVE_UPDATE_RESCHEDULE_ACTIVE,
                    extras = mapOf(
                        "courseName" to activeSelection.currentCourse.name,
                        "stage" to activeSelection.stage,
                    )
                )
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val attempts = prefs.getInt(KEY_FGS_RETRY_COUNT, 0)
                val lastAttemptAt = prefs.getLong(KEY_FGS_LAST_ATTEMPT_MILLIS, 0L)
                // 退避窗口内不重复尝试：ticker 每秒会重入本函数，若无此闸，
                // 保持岛的同时会演变成每秒一次的 startForegroundService 风暴。
                // 本函数开头已 cancel 旧闹钟，必须把退避重试闹钟补排回来。
                if (attempts > 0 &&
                    now - lastAttemptAt < liveSchedulerFgsRetryDelayMillis(attempts)
                ) {
                    scheduleAlarm(
                        context,
                        lastAttemptAt + liveSchedulerFgsRetryDelayMillis(attempts),
                    )
                    return LiveUpdateRescheduleOutcome.RETRY_PENDING
                }
                val started = startForegroundService(
                    context,
                    selectionToPayload(snapshot, activeSelection),
                )
                if (started) {
                    prefs.edit().putInt(KEY_FGS_RETRY_COUNT, 0).apply()
                    if (test != null) scheduleAlarm(context, test.untilMillis)
                    return LiveUpdateRescheduleOutcome.STARTED
                }
                // FGS start can be blocked in the background（A 类：ContextImpl 拒绝，
                // 服务根本没起来）。旧实现固定 60s 无限重试，且假设"闹钟广播授予临时
                // 豁免"——在 HyperOS 3 (sdkInt>=36) 上实测不成立。改为指数退避 +
                // 次数上限，耗尽后降级为普通通知，本课节提醒不丢。
                val nextAttempt = attempts + 1
                prefs.edit()
                    .putInt(KEY_FGS_RETRY_COUNT, nextAttempt)
                    .putLong(KEY_FGS_LAST_ATTEMPT_MILLIS, now)
                    .apply()
                if (nextAttempt <= FGS_RETRY_MAX_ATTEMPTS) {
                    val backoff = liveSchedulerFgsRetryDelayMillis(nextAttempt)
                    UmengDiagnosticReporter.record(
                        context = context.applicationContext,
                        category = "live_update_fgs_retry_scheduled",
                        message = DiagnosticLogMessages.LIVE_UPDATE_FGS_RETRY_SCHEDULED,
                        extras = mapOf(
                            "courseName" to activeSelection.currentCourse.name,
                            "attempt" to nextAttempt,
                            "backoffMillis" to backoff,
                        )
                    )
                    scheduleAlarm(context, now + backoff)
                    return LiveUpdateRescheduleOutcome.RETRY_PENDING
                }
                // 退避耗尽：放弃本次 FGS，降级普通通知；计数复位，继续走下方
                // 下一课节闹钟调度（返回 SCHEDULED/IDLE，岛由调用方停止）。
                prefs.edit().putInt(KEY_FGS_RETRY_COUNT, 0).apply()
                UmengDiagnosticReporter.record(
                    context = context.applicationContext,
                    category = "live_update_fgs_start_gave_up",
                    message = DiagnosticLogMessages.LIVE_UPDATE_FGS_START_GAVE_UP,
                    extras = mapOf(
                        "courseName" to activeSelection.currentCourse.name,
                        "stage" to activeSelection.stage,
                    )
                )
                postFallbackNotification(context, activeSelection)
            } else if (stopStaleSessions) {
                stopRunningLiveUpdate(context)
                UmengDiagnosticReporter.record(
                    context = context.applicationContext,
                    category = "live_update_stopped_no_active_selection",
                    message = DiagnosticLogMessages.LIVE_UPDATE_STOPPED_NO_ACTIVE_SELECTION,
                )
            }
        }

        // Restore overdue quick actions first so a new apply for the next
        // course extends rather than swallows the pending restore window.
        BeforeClassQuickActionRestore.restoreIfClassEnded(context)
        if (test == null) processAutoQuickActions(context, snapshot, now, applyDue = true)

        val nextSelection = findNextSelection(context, snapshot, now, trace)
        if (nextSelection == null) {
            if (test != null) scheduleAlarm(context, test.untilMillis)
            trace?.finish("no_future_trigger")
            return LiveUpdateRescheduleOutcome.IDLE
        }
        trace?.finish("selected_earliest", nextSelection)
        UmengDiagnosticReporter.record(
            context = context.applicationContext,
            category = "live_update_reschedule_scheduled",
            message = DiagnosticLogMessages.LIVE_UPDATE_RESCHEDULE_SCHEDULED,
            extras = mapOf(
                "courseName" to nextSelection.currentCourse.name,
                "stage" to nextSelection.stage,
                "triggerAtMillis" to nextSelection.triggerAtMillis,
            )
        )
        scheduleAlarm(context, nextSelection.triggerAtMillis)
        return LiveUpdateRescheduleOutcome.SCHEDULED
    }

    /** 课节已不存在时清除残留的 FGS 退避计数：计数是每课节语义，跨课节残留
     *  会让下一课节继承缩短的重试预算、甚至首次被拒即放弃；已为 0 时不写盘。 */
    private fun resetFgsRetryCountIfNoActiveClass(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getInt(KEY_FGS_RETRY_COUNT, 0) != 0) {
            prefs.edit().putInt(KEY_FGS_RETRY_COUNT, 0).apply()
        }
    }

    /** FGS 反复被拒后的兜底：以普通（非前台服务）通知把本课节提醒送达用户。 */
    private fun postFallbackNotification(context: Context, selection: ScheduledSelection) {
        try {
            val manager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // 与 LiveUpdateService.CHANNEL_ID (v2) 同渠道；顺带清理旧版本低优先级渠道。
                try {
                    manager.deleteNotificationChannel("live_update_channel")
                } catch (e: Exception) {
                    Log.w(TAG, "delete legacy live update channel failed", e)
                }
                manager.createNotificationChannel(
                    NotificationChannel(
                        LiveUpdateService.CHANNEL_ID,
                        context.getString(R.string.notification_channel_live_update_name),
                        NotificationManager.IMPORTANCE_HIGH,
                    ).apply {
                        description = context.getString(
                            R.string.notification_channel_live_update_desc,
                        )
                        setShowBadge(true)
                        setBypassDnd(true)
                    },
                )
            }
            val contentIntent = PendingIntent.getActivity(
                context,
                FALLBACK_NOTIFICATION_REQUEST_CODE,
                context.packageManager.getLaunchIntentForPackage(context.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val builder = Notification.Builder(context, LiveUpdateService.CHANNEL_ID)
                .setContentTitle(
                    context.getString(
                        R.string.notification_course_reminder_title,
                        selection.currentCourse.name,
                    ),
                )
                .setContentText(context.getString(R.string.notification_fgs_fallback_text))
                .setSmallIcon(R.drawable.ic_course)
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
            manager.notify(
                FALLBACK_NOTIFICATION_TAG,
                FALLBACK_NOTIFICATION_ID,
                builder.build(),
            )
        } catch (e: Exception) {
            Log.w(TAG, DiagnosticLogMessages.LOG_POST_FALLBACK_NOTIFICATION_FAILED, e)
        }
    }

    /** 试弹排闹钟时只查下一次正式动作，实际执行由到点的正式闹钟负责。 */
    private fun processAutoQuickActions(
        context: Context,
        snapshot: NativeScheduleSnapshot,
        nowMillis: Long,
        applyDue: Boolean,
    ): Long? {
        val settings = snapshot.settings
        if (settings.liveBeforeClassQuickActionAutoMinutes <= 0 ||
            settings.liveBeforeClassQuickAction == "none" || snapshot.semesterStartMillis == null
        ) return null
        val nowCalendar = Calendar.getInstance().apply { timeInMillis = nowMillis }
        if (isLegacyHolidayFlagActive(snapshot, nowCalendar) || isDateHoliday(snapshot, nowCalendar)) return null
        val targetWeek = calculateCalendarWeekForDate(snapshot, nowCalendar)
        val todayCourses = snapshot.courses
            .filter {
                it.dayOfWeek == nowCalendar.get(Calendar.DAY_OF_WEEK).toWeekday() &&
                    it.isInWeek(targetWeek)
            }
            // 同 :1924-1928：节次相同再按钟点，别让导入数组顺序决定"下一节"。
            .sortedWith(compareBy({ it.startSection }, { it.startTime }))
        var earliest: Long? = null
        for ((index, course) in todayCourses.withIndex()) {
            val startAtMillis =
                buildCorrectedCourseDateTimeMillis(nowCalendar, course.startTime, settings)
                    ?: continue
            if (nowMillis >= startAtMillis) {
                // Window closed; later courses may still be pending today.
                continue
            }
            val endAtMillis =
                buildCorrectedCourseDateTimeMillis(nowCalendar, course.endTime, settings)
                    ?: continue
            val blockedUntilMillis =
                resolveBeforeClassBlockedUntil(todayCourses, index, nowCalendar, settings)
            if (!applyDue) {
                val trigger = liveSchedulerQuickActionTriggerAt(
                    settings.liveBeforeClassQuickActionAutoMinutes, settings.liveBeforeClassQuickAction,
                    startAtMillis, blockedUntilMillis, nowMillis,
                ) ?: continue
                earliest = minOf(earliest ?: trigger, trigger)
                continue
            }
            val isDue = liveSchedulerQuickActionIsDue(
                autoMinutes = settings.liveBeforeClassQuickActionAutoMinutes,
                action = settings.liveBeforeClassQuickAction,
                startAtMillis = startAtMillis,
                blockedUntilMillis = blockedUntilMillis,
                nowMillis = nowMillis,
                testStartedAtMillis = testStartedAtMillis,
            )
            if (!isDue) {
                continue
            }
            BeforeClassQuickActionRestore.applyAutoQuickAction(
                context = context.applicationContext,
                action = settings.liveBeforeClassQuickAction,
                triggerKeyMillis = startAtMillis,
                restoreAtMillis = endAtMillis,
            )
            return null
        }
        return earliest
    }

    private fun loadSnapshot(context: Context): NativeScheduleSnapshot? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val snapshotJson = prefs.getString(KEY_SNAPSHOT_JSON, null) ?: return null
        val snapshotVersion = prefs.getString(KEY_SNAPSHOT_VERSION, null)
        val currentVersion = resolveAppVersionToken(context)
        if (snapshotVersion.isNullOrBlank() || (
                !currentVersion.isNullOrBlank() &&
                    snapshotVersion != currentVersion
                )
        ) {
            invalidateSnapshotForVersionChange(
                context = context,
                storedSnapshotVersion = snapshotVersion,
                currentVersion = currentVersion,
            )
            return null
        }
        return try {
            // 旧版曾把自检预设课写到正式快照，升级后不能把它们当成真课。
            val snapshot = parseSnapshot(JSONObject(snapshotJson), TodayWidgetSupport.readActiveProfileRawJson(context))
            snapshot.copy(courses = snapshot.courses.filterNot { LiveTestingFixtureData.isPresetCourseId(it.id) })
        } catch (e: Exception) {
            Log.w(TAG, DiagnosticLogMessages.LOG_PARSE_SNAPSHOT_FAILED, e)
            UmengDiagnosticReporter.report(
                context = context.applicationContext,
                category = "live_update_snapshot_parse_failed",
                message = DiagnosticLogMessages.LIVE_UPDATE_SNAPSHOT_PARSE_FAILED,
                throwable = e,
                dedupeKey = "live_update_snapshot_parse_failed",
            )
            null
        }
    }

    private fun invalidateSnapshotForVersionChange(
        context: Context,
        storedSnapshotVersion: String?,
        currentVersion: String?,
    ) {
        // 版本令牌不匹配只说明"旧版写入"，不代表新版解析器读不懂：先尝试解析旧
        // JSON，通过则保留数据、仅刷新版本令牌——升级后闹钟/Worker 可立即用旧快照
        // 恢复上岛，无需等用户打开 App 重新同步（此前直接清空导致升级后空转）。
        // 解析失败（格式真漂移）才维持原样作废，保留格式漂移安全性。
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val salvaged = if (currentVersion != null) {
            prefs.getString(KEY_SNAPSHOT_JSON, null)?.let { raw ->
                try {
                    parseSnapshot(JSONObject(raw))
                } catch (e: Exception) {
                    Log.w(TAG, DiagnosticLogMessages.LOG_PARSE_SNAPSHOT_FAILED, e)
                    null
                }
            }
        } else {
            // 版本令牌解析失败时无法回写有效令牌，保持旧路径（作废），
            // 避免 loadSnapshot 反复进入失效分支。
            null
        }
        if (salvaged != null) {
            prefs.edit().putString(KEY_SNAPSHOT_VERSION, currentVersion).apply()
            UmengDiagnosticReporter.record(
                context = context.applicationContext,
                category = "live_update_snapshot_salvaged_after_upgrade",
                message = DiagnosticLogMessages.LIVE_UPDATE_SNAPSHOT_SALVAGED,
                extras = mapOf(
                    "storedSnapshotVersion" to (storedSnapshotVersion ?: "missing"),
                    "currentVersion" to (currentVersion ?: "unknown"),
                )
            )
            // 外层 loadSnapshot 正常返回快照，reschedule 继续执行：闹钟与上岛自恢复。
        } else {
            prefs.edit()
                .remove(KEY_SNAPSHOT_JSON)
                .remove(KEY_SNAPSHOT_VERSION)
                .apply()
            cancelScheduledAlarm(context)
            context.stopService(Intent(context, LiveUpdateService::class.java))
            UmengDiagnosticReporter.record(
                context = context.applicationContext,
                category = "live_update_snapshot_invalidated_after_upgrade",
                message = DiagnosticLogMessages.LIVE_UPDATE_SNAPSHOT_INVALIDATED,
                extras = mapOf(
                    "storedSnapshotVersion" to (storedSnapshotVersion ?: "missing"),
                    "currentVersion" to (currentVersion ?: "unknown"),
                )
            )
        }
        // 升级后兜底 Worker 必须在位：UPDATE 策略幂等。
        LiveUpdateRefreshWorker.ensureScheduled(context)
    }

    private fun resolveAppVersionToken(context: Context): String? {
        return try {
            val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                packageInfo.versionCode.toLong()
            }
            "${packageInfo.versionName ?: ""}:$versionCode"
        } catch (e: Exception) {
            Log.w(TAG, DiagnosticLogMessages.LOG_RESOLVE_APP_VERSION_FAILED, e)
            null
        }
    }

    // 停课先写入课表，页面稍后才同步提醒快照。按课表原文缓存，避免每秒重新解析。
    private val suspensionCache = WidgetParseCache<Map<String, List<Int>?>>(
        parse = { raw ->
            TodayWidgetSupport.parseSourceCourses(JSONObject(raw).optJSONArray("courses"))
                .associate { it.id to it.suspendedWeeks }
        },
        onParseFailed = { _, error -> Log.w(TAG, "Failed to read course suspensions", error) },
    )

    private fun parseSnapshot(json: JSONObject, activeProfileJson: String? = null): NativeScheduleSnapshot {
        val suspensions = activeProfileJson?.let(suspensionCache::get).orEmpty()
        val settingsJson = json.optJSONObject("settings") ?: JSONObject()
        // 快照里的展开详情写法版本：缺失 = 修复前的老版本 APK 写的，名单没提到
        // 的字段可能只是它不认识，仍走补齐；本版本起写入 EXPANDED_DETAIL_SCHEMA_VERSION，
        // 没提到 = 用户关掉，必须原样保留（详见 parseExpandedDetailFields）。
        val expandedDetailSchemaVersion =
            settingsJson.optInt("liveExpandedDetailSchemaVersion", 0)
        val sectionsJson = settingsJson.optJSONArray("sections") ?: JSONArray()
        val sections = mutableListOf<NativeSectionTime>()
        for (index in 0 until sectionsJson.length()) {
            val sectionJson = sectionsJson.optJSONObject(index) ?: continue
            sections += NativeSectionTime(
                startTime = sectionJson.optString("startTime"),
                endTime = sectionJson.optString("endTime"),
            )
        }
        val settings = NativeLiveSettings(
            sections = sections,
            semesterWeekCount = settingsJson.optInt("semesterWeekCount", 20),
            liveShowCourseName = settingsJson.optBoolean("liveShowCourseName", true),
            liveShowLocation = settingsJson.optBoolean("liveShowLocation", true),
            liveShowCountdown = settingsJson.optBoolean("liveShowCountdown", true),
            liveCountdownTextStyle =
                settingsJson.optString("liveCountdownTextStyle", "smart"),
            liveShowStageText = settingsJson.optBoolean("liveShowStageText", true),
            liveEnableBeforeClass = settingsJson.optBoolean("liveEnableBeforeClass", true),
            liveEnableDuringClass = settingsJson.optBoolean("liveEnableDuringClass", true),
            liveEnableBeforeEnd = settingsJson.optBoolean("liveEnableBeforeEnd", true),
            livePromoteDuringClass = settingsJson.optBoolean("livePromoteDuringClass", true),
            liveShowDuringClassNotification =
                settingsJson.optBoolean("liveShowDuringClassNotification", true),
            liveUseShortName = settingsJson.optBoolean("liveUseShortName", true),
            // 缺键默认 **true**（发布 tag `v2.1.4.1` 的 `timetable_settings.dart:1530` 是
            // `?? true`；构造默认也是 true，:824）。设置页 `LiveDisplayStore.kt:168` 同样按
            // true 显示——这里若落 false，新装/快照缺键时会出现「开关显示开、实况却仍带前缀」两套真值。
            liveHidePrefixText = settingsJson.optBoolean("liveHidePrefixText", true),
            liveDuringClassTimeDisplayMode =
                settingsJson.optString("liveDuringClassTimeDisplayMode", "nearest"),
            liveEnableMiuiIslandLabelImage =
                settingsJson.optBoolean("liveEnableMiuiIslandLabelImage", false),
            liveDuringEndShowCourseName =
                settingsJson.optBoolean(
                    "liveDuringEndShowCourseName",
                    settingsJson.optBoolean("liveShowCourseName", true),
                ),
            liveDuringEndShowLocation =
                settingsJson.optBoolean(
                    "liveDuringEndShowLocation",
                    settingsJson.optBoolean("liveShowLocation", true),
                ),
            liveDuringEndShowCountdown =
                settingsJson.optBoolean(
                    "liveDuringEndShowCountdown",
                    settingsJson.optBoolean("liveShowCountdown", true),
                ),
            liveDuringEndCountdownTextStyle =
                settingsJson.optString(
                    "liveDuringEndCountdownTextStyle",
                    settingsJson.optString("liveCountdownTextStyle", "smart"),
                ),
            liveDuringEndShowStageText =
                settingsJson.optBoolean(
                    "liveDuringEndShowStageText",
                    settingsJson.optBoolean("liveShowStageText", true),
                ),
            liveDuringEndUseShortName =
                settingsJson.optBoolean(
                    "liveDuringEndUseShortName",
                    settingsJson.optBoolean("liveUseShortName", true),
                ),
            // 下课段回退同发布 tag `:1555-1557`：本键缺 → 用上课段的值；上课段也缺 → true。
            liveDuringEndHidePrefixText =
                settingsJson.optBoolean(
                    "liveDuringEndHidePrefixText",
                    settingsJson.optBoolean("liveHidePrefixText", true),
                ),
            liveDuringEndFollowBeforeClass =
                settingsJson.optBoolean("liveDuringEndFollowBeforeClass", true),
            liveDuringEndTimeDisplayMode =
                settingsJson.optString(
                    "liveDuringEndTimeDisplayMode",
                    settingsJson.optString("liveDuringClassTimeDisplayMode", "nearest"),
                ),
            liveDuringEndEnableMiuiIslandLabelImage =
                settingsJson.optBoolean(
                    "liveDuringEndEnableMiuiIslandLabelImage",
                    settingsJson.optBoolean("liveEnableMiuiIslandLabelImage", false),
                ),
            liveMiuiIslandLabelStyle =
                settingsJson.optString("liveMiuiIslandLabelStyle", "text_only"),
            liveMiuiIslandLabelContent =
                settingsJson.optString("liveMiuiIslandLabelContent", "course_name"),
            liveMiuiIslandLabelFontColor =
                settingsJson.optString("liveMiuiIslandLabelFontColor", "#FFFFFF"),
            liveMiuiIslandLabelFontWeight =
                settingsJson.optString("liveMiuiIslandLabelFontWeight", "bold"),
            liveMiuiIslandLabelRenderQuality =
                settingsJson.optString("liveMiuiIslandLabelRenderQuality", "standard"),
            liveMiuiIslandLabelFontSize =
                settingsJson.optDouble("liveMiuiIslandLabelFontSize", 14.0).toFloat(),
            liveMiuiIslandLabelOffsetX =
                settingsJson.optDouble("liveMiuiIslandLabelOffsetX", 0.0).toFloat(),
            liveMiuiIslandLabelOffsetY =
                settingsJson.optDouble("liveMiuiIslandLabelOffsetY", 0.0).toFloat(),
            liveMiuiIslandLabelLogoPath =
                settingsJson.optString("liveMiuiIslandLabelLogoPath").takeIf { it.isNotBlank() },
            liveMiuiIslandLabelLogoCornerRadius =
                settingsJson.optDouble("liveMiuiIslandLabelLogoCornerRadius", 8.0).toFloat(),
            liveMiuiIslandExpandedIconMode =
                settingsJson.optString("liveMiuiIslandExpandedIconMode", "app_icon"),
            liveMiuiIslandExpandedIconPath =
                settingsJson.optString("liveMiuiIslandExpandedIconPath").takeIf { it.isNotBlank() },
            liveExpandedDetailFields =
                parseExpandedDetailFields(
                    settingsJson.optJSONArray("liveExpandedDetailFields"),
                    expandedDetailSchemaVersion,
                ),
            liveDuringEndMiuiIslandLabelStyle =
                settingsJson.optString(
                    "liveDuringEndMiuiIslandLabelStyle",
                    settingsJson.optString("liveMiuiIslandLabelStyle", "text_only"),
                ),
            liveDuringEndMiuiIslandLabelContent =
                settingsJson.optString(
                    "liveDuringEndMiuiIslandLabelContent",
                    settingsJson.optString("liveMiuiIslandLabelContent", "course_name"),
                ),
            liveDuringEndMiuiIslandLabelFontColor =
                settingsJson.optString(
                    "liveDuringEndMiuiIslandLabelFontColor",
                    settingsJson.optString("liveMiuiIslandLabelFontColor", "#FFFFFF"),
                ),
            liveDuringEndMiuiIslandLabelFontWeight =
                settingsJson.optString(
                    "liveDuringEndMiuiIslandLabelFontWeight",
                    settingsJson.optString("liveMiuiIslandLabelFontWeight", "bold"),
                ),
            liveDuringEndMiuiIslandLabelRenderQuality =
                settingsJson.optString(
                    "liveDuringEndMiuiIslandLabelRenderQuality",
                    settingsJson.optString("liveMiuiIslandLabelRenderQuality", "standard"),
                ),
            liveDuringEndMiuiIslandLabelFontSize =
                settingsJson.optDouble(
                    "liveDuringEndMiuiIslandLabelFontSize",
                    settingsJson.optDouble("liveMiuiIslandLabelFontSize", 14.0),
                ).toFloat(),
            liveDuringEndMiuiIslandLabelOffsetX =
                settingsJson.optDouble(
                    "liveDuringEndMiuiIslandLabelOffsetX",
                    settingsJson.optDouble("liveMiuiIslandLabelOffsetX", 0.0),
                ).toFloat(),
            liveDuringEndMiuiIslandLabelOffsetY =
                settingsJson.optDouble(
                    "liveDuringEndMiuiIslandLabelOffsetY",
                    settingsJson.optDouble("liveMiuiIslandLabelOffsetY", 0.0),
                ).toFloat(),
            liveDuringEndMiuiIslandLabelLogoPath =
                settingsJson.optString("liveDuringEndMiuiIslandLabelLogoPath")
                    .takeIf { it.isNotBlank() }
                    ?: settingsJson.optString("liveMiuiIslandLabelLogoPath")
                        .takeIf { it.isNotBlank() },
            liveDuringEndMiuiIslandLabelLogoCornerRadius =
                settingsJson.optDouble(
                    "liveDuringEndMiuiIslandLabelLogoCornerRadius",
                    settingsJson.optDouble("liveMiuiIslandLabelLogoCornerRadius", 8.0),
                ).toFloat(),
            liveDuringEndMiuiIslandExpandedIconMode =
                settingsJson.optString(
                    "liveDuringEndMiuiIslandExpandedIconMode",
                    settingsJson.optString("liveMiuiIslandExpandedIconMode", "app_icon"),
                ),
            liveDuringEndMiuiIslandExpandedIconPath =
                settingsJson.optString("liveDuringEndMiuiIslandExpandedIconPath")
                    .takeIf { it.isNotBlank() }
                    ?: settingsJson.optString("liveMiuiIslandExpandedIconPath")
                        .takeIf { it.isNotBlank() },
            // 课中/下课档未单独设置时回退课前档；两处都缺失 parse 会返回
            // 默认全显示顺序，因此 `?:` 只在课中档为 null 时生效（永不 null）。
            liveDuringEndExpandedDetailFields =
                parseExpandedDetailFields(
                    settingsJson.optJSONArray("liveDuringEndExpandedDetailFields")
                        ?: settingsJson.optJSONArray("liveExpandedDetailFields"),
                    expandedDetailSchemaVersion,
                ),
            liveShowBeforeClassMinutes = settingsJson.optInt("liveShowBeforeClassMinutes", 20),
            liveClassReminderStartMinutes =
                settingsJson.optInt("liveClassReminderStartMinutes", 0),
            liveEndSecondsCountdownThreshold =
                settingsJson.optInt("liveEndSecondsCountdownThreshold", 60),
            liveTimeCorrectionSeconds =
                settingsJson.optInt("liveTimeCorrectionSeconds", 0),
            liveBeforeClassQuickAction =
                settingsJson.optString("liveBeforeClassQuickAction", "none"),
            liveBeforeClassQuickActionAutoMinutes =
                settingsJson.optInt("liveBeforeClassQuickActionAutoMinutes", 0),
        )

        val coursesJson = json.optJSONArray("courses") ?: JSONArray()
        val courses = mutableListOf<NativeCourse>()
        for (index in 0 until coursesJson.length()) {
            val courseJson = coursesJson.optJSONObject(index) ?: continue
            val id = normalizeText(courseJson.opt("id")?.toString())
            courses += NativeCourse(
                id = id,
                name = normalizeText(courseJson.opt("name")?.toString()),
                shortName = normalizeNullableText(courseJson.opt("shortName")?.toString()),
                teacher = normalizeText(courseJson.opt("teacher")?.toString()),
                location = normalizeText(courseJson.opt("location")?.toString()),
                dayOfWeek = courseJson.optInt("dayOfWeek", 1),
                startSection = courseJson.optInt("startSection", 1),
                endSection = courseJson.optInt("endSection", 1),
                startTime = normalizeText(courseJson.opt("startTime")?.toString()),
                endTime = normalizeText(courseJson.opt("endTime")?.toString()),
                startWeek = courseJson.optInt("startWeek", 1),
                endWeek = courseJson.optInt("endWeek", 16),
                isOddWeek = courseJson.optBoolean("isOddWeek", false),
                isEvenWeek = courseJson.optBoolean("isEvenWeek", false),
                customWeeks = parseIntList(courseJson.opt("customWeeks")),
                suspendedWeeks = suspensions.getOrDefault(id, parseIntList(courseJson.opt("suspendedWeeks"))),
                // Dart 侧 Course.liveNote 已把 description 合并进 note 再下发；
                // 这里再兜一层旧快照（note 空、description 有值的历史数据）。
                note = normalizeNullableText(
                    listOfNotNull(
                        courseJson.opt("note")?.toString(),
                        courseJson.opt("description")?.toString()
                    ).firstOrNull { it.isNotBlank() }
                ),
            )
        }

        val holidayDatesArray = json.optJSONArray("holidayDates")
        val holidayDates = mutableSetOf<String>()
        if (holidayDatesArray != null) {
            for (i in 0 until holidayDatesArray.length()) {
                val dateStr = holidayDatesArray.optString(i)
                if (dateStr.isNotBlank()) holidayDates.add(dateStr)
            }
        }
        val adjustedWorkdayDatesArray = json.optJSONArray("adjustedWorkdayDates")
        val adjustedWorkdayDates = mutableSetOf<String>()
        if (adjustedWorkdayDatesArray != null) {
            for (i in 0 until adjustedWorkdayDatesArray.length()) {
                val dateStr = adjustedWorkdayDatesArray.optString(i)
                if (dateStr.isNotBlank()) adjustedWorkdayDates.add(dateStr)
            }
        }

        return NativeScheduleSnapshot(
            currentWeek = json.optInt("currentWeek", 1),
            semesterStartMillis = json.optLong("semesterStartMillis").takeIf { it > 0L },
            endReminderLeadMillis = json.optLong("endReminderLeadMillis", 600_000L),
            isHoliday = json.optBoolean("isHoliday", false),
            isHolidayDate = json.optString("isHolidayDate").takeIf { it.isNotBlank() },
            holidayDates = holidayDates,
            adjustedWorkdayDates = adjustedWorkdayDates,
            holidayOverrideEnabled = json.optBoolean("holidayOverrideEnabled", false),
            enableHolidayMarking = json.optBoolean("enableHolidayMarking", true),
            courses = courses,
            settings = settings,
        )
    }

    private fun buildServiceIntent(context: Context, payload: LiveUpdatePayload): Intent {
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
            putExtra("showCountdown", payload.showCountdown)
            putExtra("countdownTextStyle", payload.countdownTextStyle)
            putExtra("showStageText", payload.showStageText)
            putExtra("progressBreakOffsetsMillis", payload.progressBreakOffsetsMillis)
            putStringArrayListExtra(
                "progressMilestoneLabels",
                ArrayList(payload.progressMilestoneLabels)
            )
            putStringArrayListExtra(
                "progressMilestoneTimeTexts",
                ArrayList(payload.progressMilestoneTimeTexts)
            )
            putExtra("showCourseNameInIsland", payload.showCourseNameInIsland)
            putExtra("showLocationInIsland", payload.showLocationInIsland)
            putExtra("useShortNameInIsland", payload.useShortNameInIsland)
            putExtra("hidePrefixText", payload.hidePrefixText)
            putExtra("duringClassTimeDisplayMode", payload.duringClassTimeDisplayMode)
            putExtra("enableMiuiIslandLabelImage", payload.enableMiuiIslandLabelImage)
            putExtra("miuiIslandLabelStyle", payload.miuiIslandLabelStyle)
            putExtra("miuiIslandLabelContent", payload.miuiIslandLabelContent)
            putExtra("miuiIslandLabelFontColor", payload.miuiIslandLabelFontColor)
            putExtra("miuiIslandLabelFontWeight", payload.miuiIslandLabelFontWeight)
            putExtra("miuiIslandLabelRenderQuality", payload.miuiIslandLabelRenderQuality)
            putExtra("miuiIslandLabelFontSize", payload.miuiIslandLabelFontSize)
            putExtra("miuiIslandLabelOffsetX", payload.miuiIslandLabelOffsetX)
            putExtra("miuiIslandLabelOffsetY", payload.miuiIslandLabelOffsetY)
            putExtra("miuiIslandLabelLogoPath", payload.miuiIslandLabelLogoPath)
            putExtra(
                "miuiIslandLabelLogoCornerRadius",
                payload.miuiIslandLabelLogoCornerRadius,
            )
            putExtra("miuiIslandExpandedIconMode", payload.miuiIslandExpandedIconMode)
            putExtra("miuiIslandExpandedIconPath", payload.miuiIslandExpandedIconPath)
            putStringArrayListExtra(
                "expandedDetailFields",
                payload.expandedDetailFields?.let { ArrayList(it) },
            )
            putExtra("beforeClassQuickAction", payload.beforeClassQuickAction)
            putExtra(
                "quickActionAutoLeadMillis",
                payload.beforeClassQuickActionAutoLeadMillis
            )
            putExtra("validateAgainstSchedule", payload.validateAgainstSchedule)
        }
    }

    private fun mapToNativeCourse(data: Map<*, *>): NativeCourse {
        // note 与 parseSnapshot 同一回落：payload 路径 Dart 侧已合并，快照
        // 路径的历史数据可能只写 description，两路都要能取到备注。
        val mergedNote = normalizeNullableText(
            listOfNotNull(
                data["note"] as? String,
                data["description"] as? String
            ).firstOrNull { it.isNotBlank() }
        )
        return NativeCourse(
            id = normalizeText(data["id"] as? String),
            name = normalizeText(data["name"] as? String),
            shortName = normalizeNullableText(data["shortName"] as? String),
            teacher = normalizeText(data["teacher"] as? String),
            location = normalizeText(data["location"] as? String),
            dayOfWeek = (data["dayOfWeek"] as? Number)?.toInt() ?: 1,
            startSection = (data["startSection"] as? Number)?.toInt() ?: 1,
            endSection = (data["endSection"] as? Number)?.toInt() ?: 1,
            startTime = normalizeText(data["startTime"] as? String),
            endTime = normalizeText(data["endTime"] as? String),
            startWeek = (data["startWeek"] as? Number)?.toInt() ?: 1,
            endWeek = (data["endWeek"] as? Number)?.toInt() ?: 16,
            isOddWeek = data["isOddWeek"] as? Boolean ?: false,
            isEvenWeek = data["isEvenWeek"] as? Boolean ?: false,
            customWeeks = parseIntList(data["customWeeks"]),
            suspendedWeeks = parseIntList(data["suspendedWeeks"]),
            note = mergedNote,
        )
    }

    private fun hasActiveLiveSelection(
        snapshot: NativeScheduleSnapshot,
        context: Context,
        nowMillis: Long,
    ): Boolean {
        if (snapshot.semesterStartMillis == null && activeSelfCheck(nowMillis) == null) {
            return false
        }
        val nowCalendar = Calendar.getInstance().apply { timeInMillis = nowMillis }
        if (isLegacyHolidayFlagActive(snapshot, nowCalendar) ||
            isDateHoliday(snapshot, nowCalendar)
        ) {
            return false
        }
        return findActiveSelection(context, snapshot, nowMillis) != null
    }

    private fun isLegacyHolidayFlagActive(
        snapshot: NativeScheduleSnapshot,
        dateCalendar: Calendar,
    ): Boolean {
        return liveSchedulerIsLegacyHolidayFlagActive(
            isHoliday = snapshot.isHoliday,
            isHolidayDate = snapshot.isHolidayDate,
            year = dateCalendar.get(Calendar.YEAR),
            month = dateCalendar.get(Calendar.MONTH) + 1,
            dayOfMonth = dateCalendar.get(Calendar.DAY_OF_MONTH),
        )
    }

    private fun findActiveSelection(
        context: Context,
        snapshot: NativeScheduleSnapshot,
        nowMillis: Long,
        trace: ScheduleTrace? = null,
    ): ScheduledSelection? {
        val nowCalendar = Calendar.getInstance().apply { timeInMillis = nowMillis }
        // Skip if today is a holiday
        if (isDateHoliday(snapshot, nowCalendar)) {
            return null
        }
        val targetWeek = calculateCalendarWeekForDate(snapshot, nowCalendar)
        trace?.begin("active", targetWeek)
        val weekday = nowCalendar.get(Calendar.DAY_OF_WEEK).toWeekday()
        val todayCourses = snapshot.courses
            .filter { course ->
                val reason = if (course.dayOfWeek != weekday) "weekday_mismatch" else course.weekExclusion(targetWeek)
                if (reason != null) trace?.course("skip=$reason")
                reason == null
            }
            // 键必须与桌面卡片一致：只按 startSection 排，同一节次的两门课（早读
            // 07:00 与第一大节 08:00 都被钉在第 1 节）谁在前取决于导入数组顺序，
            // 于是「下节课」会取到 getOrNull(index + 1) = null，岛上干脆不显示
            // 下节课；课前 blockedUntil 与自动课前动作的窗口也跟着错。
            .sortedWith(compareBy({ it.startSection }, { it.startTime }))
        if (todayCourses.isEmpty()) {
            return null
        }

        for ((index, course) in todayCourses.withIndex()) {
            val startAtMillis =
                buildCorrectedCourseDateTimeMillis(
                    nowCalendar,
                    course.startTime,
                    snapshot.settings,
                )
            val endAtMillis =
                buildCorrectedCourseDateTimeMillis(
                    nowCalendar,
                    course.endTime,
                    snapshot.settings,
                )
            if (startAtMillis == null || endAtMillis == null) {
                trace?.course("skip=invalid_time")
                continue
            }
            val blockedUntilMillis =
                resolveBeforeClassBlockedUntil(
                    todayCourses,
                    index,
                    nowCalendar,
                    snapshot.settings,
                )
            val stage =
                resolveStage(
                    snapshot,
                    nowMillis,
                    startAtMillis,
                    endAtMillis,
                    blockedUntilMillis,
                )
            if (stage == null) {
                trace?.course("skip=" + when {
                    nowMillis >= endAtMillis -> "ended"
                    blockedUntilMillis != null && nowMillis < blockedUntilMillis -> "blocked_until=$blockedUntilMillis"
                    nowMillis < startAtMillis - snapshot.settings.liveShowBeforeClassMinutes * 60_000L -> "before_window"
                    nowMillis < startAtMillis -> "before_class_disabled"
                    else -> "during_stage_disabled"
                })
                continue
            }
            trace?.course("active_stage=$stage")
            val progressMilestones =
                buildProgressMilestones(context, snapshot.settings.sections, course, startAtMillis, endAtMillis)
            return ScheduledSelection(
                currentCourse = course,
                nextCourse = todayCourses.getOrNull(index + 1),
                stage = stage,
                triggerAtMillis = startAtMillis,
                blockedUntilMillis = blockedUntilMillis,
                startAtMillis = startAtMillis,
                endAtMillis = endAtMillis,
                progressBreakOffsetsMillis =
                    progressMilestones.map { it.first }.toLongArray(),
                progressMilestoneLabels = progressMilestones.map { it.second.first },
                progressMilestoneTimeTexts = progressMilestones.map { it.second.second },
            )
        }
        return null
    }

    private fun findNextSelection(
        context: Context,
        snapshot: NativeScheduleSnapshot,
        nowMillis: Long,
        trace: ScheduleTrace?,
    ): ScheduledSelection? {
        val nowCalendar = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val targetWeek = calculateCalendarWeekForDate(snapshot, nowCalendar)
        trace?.begin("future", targetWeek)
        val todayStart = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val maxWeek = (snapshot.courses.maxOfOrNull { it.endWeek } ?: targetWeek)
            .coerceAtMost(targetWeek + MAX_LOOKAHEAD_WEEKS)

        var bestSelection: ScheduledSelection? = null

        for (course in snapshot.courses) {
            for (week in targetWeek..maxWeek) {
                val exclusion = course.weekExclusion(week)
                if (exclusion != null) {
                    trace?.course("skip=$exclusion")
                    continue
                }
                val dayOffset =
                    ((week - targetWeek) * 7) + course.dayOfWeek - nowCalendar.get(Calendar.DAY_OF_WEEK).toWeekday()
                if (dayOffset < 0) {
                    trace?.course("skip=past_day")
                    continue
                }
                val candidateDate = Calendar.getInstance().apply {
                    timeInMillis = todayStart.timeInMillis
                    add(Calendar.DAY_OF_YEAR, dayOffset)
                }
                // Skip courses that fall on a holiday
                if (isDateHoliday(snapshot, candidateDate)) {
                    trace?.course("skip=holiday")
                    continue
                }
                val startAtMillis =
                    buildCorrectedCourseDateTimeMillis(
                        candidateDate,
                        course.startTime,
                        snapshot.settings,
                    )
                val endAtMillis =
                    buildCorrectedCourseDateTimeMillis(
                        candidateDate,
                        course.endTime,
                        snapshot.settings,
                    )
                if (startAtMillis == null || endAtMillis == null) {
                    trace?.course("skip=invalid_time")
                    continue
                }
                val sameDayCourses = snapshot.courses
                    .filter { it.dayOfWeek == course.dayOfWeek && it.isInWeek(week) }
                    // 同 :1924-1928：这一份直接喂 `resolveBeforeClassBlockedUntil`，
                    // 顺序错 = 课前静音 / 自动课前动作的窗口提前进状态。
                    .sortedWith(compareBy({ it.startSection }, { it.startTime }))
                val currentIndex = sameDayCourses.indexOfFirst { it.id == course.id }
                if (currentIndex == -1) {
                    trace?.course("skip=missing_day_entry")
                    continue
                }
                val blockedUntilMillis =
                    resolveBeforeClassBlockedUntil(
                        sameDayCourses,
                        currentIndex,
                        candidateDate,
                        snapshot.settings,
                    )
                val nextTrigger =
                    resolveNextTrigger(
                        snapshot,
                        startAtMillis,
                        endAtMillis,
                        nowMillis,
                        blockedUntilMillis,
                    )
                if (nextTrigger == null) {
                    val reason = if (nowMillis >= endAtMillis) "ended" else "no_remaining_stage"
                    trace?.course("skip=$reason")
                    continue
                }
                if (nextTrigger.triggerAtMillis <= nowMillis) {
                    trace?.course("skip=trigger_passed")
                    continue
                }
                trace?.course("candidate=${nextTrigger.stage}")
                val progressMilestones =
                    buildProgressMilestones(context, snapshot.settings.sections, course, startAtMillis, endAtMillis)
                val selection = ScheduledSelection(
                    currentCourse = course,
                    nextCourse = sameDayCourses.getOrNull(currentIndex + 1),
                    stage = nextTrigger.stage,
                    triggerAtMillis = nextTrigger.triggerAtMillis,
                    blockedUntilMillis = blockedUntilMillis,
                    startAtMillis = startAtMillis,
                    endAtMillis = endAtMillis,
                    progressBreakOffsetsMillis =
                        progressMilestones.map { it.first }.toLongArray(),
                    progressMilestoneLabels = progressMilestones.map { it.second.first },
                    progressMilestoneTimeTexts = progressMilestones.map { it.second.second },
                )
                if (bestSelection == null || selection.triggerAtMillis < bestSelection.triggerAtMillis) {
                    bestSelection = selection
                }
                break
            }
        }

        return bestSelection
    }

    private fun selectionToPayload(
        snapshot: NativeScheduleSnapshot,
        selection: ScheduledSelection,
    ): LiveUpdatePayload {
        val isBeforeClass = selection.stage == "beforeClass"
        val followBeforeClass =
            !isBeforeClass && snapshot.settings.liveDuringEndFollowBeforeClass
        val showCourseName = if (isBeforeClass) {
            snapshot.settings.liveShowCourseName
        } else if (followBeforeClass) {
            snapshot.settings.liveShowCourseName
        } else {
            snapshot.settings.liveDuringEndShowCourseName
        }
        val showLocation = if (isBeforeClass) {
            snapshot.settings.liveShowLocation
        } else if (followBeforeClass) {
            snapshot.settings.liveShowLocation
        } else {
            snapshot.settings.liveDuringEndShowLocation
        }
        val showCountdown = if (isBeforeClass) {
            snapshot.settings.liveShowCountdown
        } else if (followBeforeClass) {
            snapshot.settings.liveShowCountdown
        } else {
            snapshot.settings.liveDuringEndShowCountdown
        }
        val countdownTextStyle = if (isBeforeClass) {
            snapshot.settings.liveCountdownTextStyle
        } else if (followBeforeClass) {
            snapshot.settings.liveCountdownTextStyle
        } else {
            snapshot.settings.liveDuringEndCountdownTextStyle
        }
        val showStageText = if (isBeforeClass) {
            snapshot.settings.liveShowStageText
        } else if (followBeforeClass) {
            snapshot.settings.liveShowStageText
        } else {
            snapshot.settings.liveDuringEndShowStageText
        }
        val useShortName = if (isBeforeClass) {
            snapshot.settings.liveUseShortName
        } else if (followBeforeClass) {
            snapshot.settings.liveUseShortName
        } else {
            snapshot.settings.liveDuringEndUseShortName
        }
        val hidePrefixText = if (isBeforeClass) {
            snapshot.settings.liveHidePrefixText
        } else if (followBeforeClass) {
            snapshot.settings.liveHidePrefixText
        } else {
            snapshot.settings.liveDuringEndHidePrefixText
        }
        val duringClassTimeDisplayMode = if (isBeforeClass) {
            snapshot.settings.liveDuringClassTimeDisplayMode
        } else if (followBeforeClass) {
            snapshot.settings.liveDuringClassTimeDisplayMode
        } else {
            snapshot.settings.liveDuringEndTimeDisplayMode
        }
        val enableMiuiIslandLabelImage = if (isBeforeClass) {
            snapshot.settings.liveEnableMiuiIslandLabelImage
        } else if (followBeforeClass) {
            snapshot.settings.liveEnableMiuiIslandLabelImage
        } else {
            snapshot.settings.liveDuringEndEnableMiuiIslandLabelImage
        }
        val miuiIslandLabelStyle = if (isBeforeClass) {
            snapshot.settings.liveMiuiIslandLabelStyle
        } else if (followBeforeClass) {
            snapshot.settings.liveMiuiIslandLabelStyle
        } else {
            snapshot.settings.liveDuringEndMiuiIslandLabelStyle
        }
        val miuiIslandLabelContent = if (isBeforeClass) {
            snapshot.settings.liveMiuiIslandLabelContent
        } else if (followBeforeClass) {
            snapshot.settings.liveMiuiIslandLabelContent
        } else {
            snapshot.settings.liveDuringEndMiuiIslandLabelContent
        }
        val miuiIslandLabelFontColor = if (isBeforeClass) {
            snapshot.settings.liveMiuiIslandLabelFontColor
        } else if (followBeforeClass) {
            snapshot.settings.liveMiuiIslandLabelFontColor
        } else {
            snapshot.settings.liveDuringEndMiuiIslandLabelFontColor
        }
        val miuiIslandLabelFontWeight = if (isBeforeClass) {
            snapshot.settings.liveMiuiIslandLabelFontWeight
        } else if (followBeforeClass) {
            snapshot.settings.liveMiuiIslandLabelFontWeight
        } else {
            snapshot.settings.liveDuringEndMiuiIslandLabelFontWeight
        }
        val miuiIslandLabelRenderQuality = if (isBeforeClass) {
            snapshot.settings.liveMiuiIslandLabelRenderQuality
        } else if (followBeforeClass) {
            snapshot.settings.liveMiuiIslandLabelRenderQuality
        } else {
            snapshot.settings.liveDuringEndMiuiIslandLabelRenderQuality
        }
        val miuiIslandLabelFontSize = if (isBeforeClass) {
            snapshot.settings.liveMiuiIslandLabelFontSize
        } else if (followBeforeClass) {
            snapshot.settings.liveMiuiIslandLabelFontSize
        } else {
            snapshot.settings.liveDuringEndMiuiIslandLabelFontSize
        }
        val miuiIslandLabelOffsetX = if (isBeforeClass) {
            snapshot.settings.liveMiuiIslandLabelOffsetX
        } else if (followBeforeClass) {
            snapshot.settings.liveMiuiIslandLabelOffsetX
        } else {
            snapshot.settings.liveDuringEndMiuiIslandLabelOffsetX
        }
        val miuiIslandLabelOffsetY = if (isBeforeClass) {
            snapshot.settings.liveMiuiIslandLabelOffsetY
        } else if (followBeforeClass) {
            snapshot.settings.liveMiuiIslandLabelOffsetY
        } else {
            snapshot.settings.liveDuringEndMiuiIslandLabelOffsetY
        }
        val miuiIslandLabelLogoPath = if (isBeforeClass) {
            snapshot.settings.liveMiuiIslandLabelLogoPath
        } else if (followBeforeClass) {
            snapshot.settings.liveMiuiIslandLabelLogoPath
        } else {
            snapshot.settings.liveDuringEndMiuiIslandLabelLogoPath
        }
        val miuiIslandLabelLogoCornerRadius = if (isBeforeClass) {
            snapshot.settings.liveMiuiIslandLabelLogoCornerRadius
        } else if (followBeforeClass) {
            snapshot.settings.liveMiuiIslandLabelLogoCornerRadius
        } else {
            snapshot.settings.liveDuringEndMiuiIslandLabelLogoCornerRadius
        }
        val miuiIslandExpandedIconMode = if (isBeforeClass) {
            snapshot.settings.liveMiuiIslandExpandedIconMode
        } else if (followBeforeClass) {
            snapshot.settings.liveMiuiIslandExpandedIconMode
        } else {
            snapshot.settings.liveDuringEndMiuiIslandExpandedIconMode
        }
        val miuiIslandExpandedIconPath = if (isBeforeClass) {
            snapshot.settings.liveMiuiIslandExpandedIconPath
        } else if (followBeforeClass) {
            snapshot.settings.liveMiuiIslandExpandedIconPath
        } else {
            snapshot.settings.liveDuringEndMiuiIslandExpandedIconPath
        }
        val expandedDetailFields = if (isBeforeClass) {
            snapshot.settings.liveExpandedDetailFields
        } else if (followBeforeClass) {
            snapshot.settings.liveExpandedDetailFields
        } else {
            snapshot.settings.liveDuringEndExpandedDetailFields
        }

        // 正式通知接管后，服务也按同一触发点决定自动动作。手动按钮照常保留。
        val actionAt = liveSchedulerQuickActionTriggerAt(
            autoMinutes = snapshot.settings.liveBeforeClassQuickActionAutoMinutes,
            action = snapshot.settings.liveBeforeClassQuickAction,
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
                snapshot.settings.liveShowBeforeClassMinutes * 60_000L,
            endReminderLeadMillis = snapshot.endReminderLeadMillis,
            liveClassReminderStartMinutes =
                snapshot.settings.liveClassReminderStartMinutes,
            endSecondsCountdownThreshold =
                snapshot.settings.liveEndSecondsCountdownThreshold,
            enableBeforeClass = snapshot.settings.liveEnableBeforeClass,
            enableDuringClass = snapshot.settings.liveEnableDuringClass,
            enableBeforeEnd = snapshot.settings.liveEnableBeforeEnd,
            promoteDuringClass = snapshot.settings.livePromoteDuringClass,
            showNotificationDuringClass =
                if (selection.stage == "duringClassStatusBar") {
                    true
                } else {
                    snapshot.settings.liveShowDuringClassNotification
                },
            showCountdown = showCountdown,
            countdownTextStyle = countdownTextStyle,
            showStageText = showStageText,
            showCourseNameInIsland = showCourseName,
            showLocationInIsland = showLocation,
            useShortNameInIsland = useShortName,
            hidePrefixText = hidePrefixText,
            duringClassTimeDisplayMode = duringClassTimeDisplayMode,
            enableMiuiIslandLabelImage = enableMiuiIslandLabelImage,
            miuiIslandLabelStyle = miuiIslandLabelStyle,
            miuiIslandLabelContent = miuiIslandLabelContent,
            miuiIslandLabelFontColor = miuiIslandLabelFontColor,
            miuiIslandLabelFontWeight = miuiIslandLabelFontWeight,
            miuiIslandLabelRenderQuality = miuiIslandLabelRenderQuality,
            miuiIslandLabelFontSize = miuiIslandLabelFontSize,
            miuiIslandLabelOffsetX = miuiIslandLabelOffsetX,
            miuiIslandLabelOffsetY = miuiIslandLabelOffsetY,
            miuiIslandLabelLogoPath = miuiIslandLabelLogoPath,
            miuiIslandLabelLogoCornerRadius = miuiIslandLabelLogoCornerRadius,
            miuiIslandExpandedIconMode = miuiIslandExpandedIconMode,
            miuiIslandExpandedIconPath = miuiIslandExpandedIconPath,
            expandedDetailFields = expandedDetailFields,
            beforeClassQuickAction = snapshot.settings.liveBeforeClassQuickAction,
            beforeClassQuickActionAutoLeadMillis = actionAt?.takeIf { it >= testStartedAtMillis }
                ?.let { selection.startAtMillis - it } ?: 0L,
            progressBreakOffsetsMillis = selection.progressBreakOffsetsMillis,
            progressMilestoneLabels = selection.progressMilestoneLabels,
            progressMilestoneTimeTexts = selection.progressMilestoneTimeTexts,
            validateAgainstSchedule = true,
        )
    }

    private fun resolveNextTrigger(
        snapshot: NativeScheduleSnapshot,
        startAtMillis: Long,
        endAtMillis: Long,
        nowMillis: Long,
        blockedUntilMillis: Long?,
    ): FutureStageTrigger? {
        val settings = snapshot.settings
        val beforeClassLeadMillis = settings.liveShowBeforeClassMinutes * 60_000L
        val aheadTime = maxOf(
            startAtMillis - beforeClassLeadMillis,
            blockedUntilMillis ?: Long.MIN_VALUE,
        )
        val reminderStartMillis = if (settings.liveClassReminderStartMinutes == 0) {
            startAtMillis
        } else {
            maxOf(startAtMillis, endAtMillis - settings.liveClassReminderStartMinutes * 60_000L)
        }
        val endReminderStart = maxOf(startAtMillis, endAtMillis - snapshot.endReminderLeadMillis)
        val candidates = mutableListOf<FutureStageTrigger>()
        if (settings.liveEnableBeforeClass && aheadTime > nowMillis && aheadTime < startAtMillis) {
            candidates += FutureStageTrigger("beforeClass", aheadTime)
        }
        // Auto quick action: wake once before the before-class window so the
        // selected mode (silent/DND) is applied without any user interaction.
        liveSchedulerQuickActionTriggerAt(
            autoMinutes = settings.liveBeforeClassQuickActionAutoMinutes,
            action = settings.liveBeforeClassQuickAction,
            startAtMillis = startAtMillis,
            blockedUntilMillis = blockedUntilMillis,
            nowMillis = nowMillis,
        )?.let { candidates += FutureStageTrigger("quickAction", it) }
        if (settings.liveClassReminderStartMinutes == 0 &&
            canDisplayDuring(settings) &&
            startAtMillis > nowMillis
        ) {
            candidates += FutureStageTrigger("duringClass", startAtMillis)
        }
        if (settings.liveClassReminderStartMinutes > 0) {
            if (settings.liveEnableDuringClass &&
                settings.liveShowDuringClassNotification &&
                startAtMillis > nowMillis
            ) {
                candidates += FutureStageTrigger("duringClassStatusBar", startAtMillis)
            }
            if (settings.liveEnableBeforeEnd && reminderStartMillis > nowMillis) {
                candidates += FutureStageTrigger("beforeEnd", reminderStartMillis)
            } else if (canDisplayDuring(settings) && reminderStartMillis > nowMillis) {
                candidates += FutureStageTrigger("duringClass", reminderStartMillis)
            }
        } else if (settings.liveEnableBeforeEnd && endReminderStart > nowMillis) {
            candidates += FutureStageTrigger("beforeEnd", endReminderStart)
        }
        return candidates.minByOrNull { it.triggerAtMillis }
    }

    private fun resolveStage(
        snapshot: NativeScheduleSnapshot,
        nowMillis: Long,
        startAtMillis: Long,
        endAtMillis: Long,
        blockedUntilMillis: Long?,
    ): String? {
        val settings = snapshot.settings
        return liveSchedulerResolveStage(
            nowMillis = nowMillis,
            startAtMillis = startAtMillis,
            endAtMillis = endAtMillis,
            blockedUntilMillis = blockedUntilMillis,
            liveShowBeforeClassMinutes = settings.liveShowBeforeClassMinutes,
            liveClassReminderStartMinutes = settings.liveClassReminderStartMinutes,
            endReminderLeadMillis = snapshot.endReminderLeadMillis,
            liveEnableBeforeClass = settings.liveEnableBeforeClass,
            liveEnableDuringClass = settings.liveEnableDuringClass,
            liveEnableBeforeEnd = settings.liveEnableBeforeEnd,
            livePromoteDuringClass = settings.livePromoteDuringClass,
            liveShowDuringClassNotification = settings.liveShowDuringClassNotification,
        )
    }

    private fun resolveBeforeClassBlockedUntil(
        sameDayCourses: List<NativeCourse>,
        courseIndex: Int,
        dateCalendar: Calendar,
        settings: NativeLiveSettings,
    ): Long? {
        if (courseIndex <= 0 || courseIndex >= sameDayCourses.size) {
            return null
        }

        val course = sameDayCourses[courseIndex]
        val courseStartAtMillis =
            buildCorrectedCourseDateTimeMillis(
                dateCalendar,
                course.startTime,
                settings,
            ) ?: return null

        var blockedUntilMillis: Long? = null
        for (index in 0 until courseIndex) {
            val previousCourse = sameDayCourses[index]
            val previousStartAtMillis =
                buildCorrectedCourseDateTimeMillis(
                    dateCalendar,
                    previousCourse.startTime,
                    settings,
                ) ?: continue
            val previousEndAtMillis =
                buildCorrectedCourseDateTimeMillis(
                    dateCalendar,
                    previousCourse.endTime,
                    settings,
                ) ?: continue
            if (previousStartAtMillis > courseStartAtMillis) {
                continue
            }
            blockedUntilMillis = maxOf(
                blockedUntilMillis ?: Long.MIN_VALUE,
                previousEndAtMillis,
            )
        }

        return blockedUntilMillis
    }

    private fun buildCorrectedCourseDateTimeMillis(
        dateCalendar: Calendar,
        courseTime: String,
        settings: NativeLiveSettings,
    ): Long? {
        val baseMillis = buildCourseDateTimeMillis(dateCalendar, courseTime) ?: return null
        return baseMillis + settings.liveTimeCorrectionSeconds * 1000L
    }

    private fun canDisplayDuring(settings: NativeLiveSettings): Boolean {
        return liveSchedulerCanDisplayDuring(
            liveEnableDuringClass = settings.liveEnableDuringClass,
            livePromoteDuringClass = settings.livePromoteDuringClass,
            liveShowDuringClassNotification = settings.liveShowDuringClassNotification,
        )
    }

    private fun calculateWeekForDate(
        snapshot: NativeScheduleSnapshot,
        dateCalendar: Calendar,
    ): Int {
        return liveSchedulerCalculateWeekForDate(
            semesterStartMillis = snapshot.semesterStartMillis,
            currentWeek = snapshot.currentWeek,
            dateMillis = dateCalendar.timeInMillis,
            semesterWeekCount = snapshot.settings.semesterWeekCount,
        )
    }

    private fun calculateCalendarWeekForDate(
        snapshot: NativeScheduleSnapshot,
        dateCalendar: Calendar,
    ): Int {
        return liveSchedulerCalculateCalendarWeekForDate(
            semesterStartMillis = snapshot.semesterStartMillis,
            currentWeek = snapshot.currentWeek,
            dateMillis = dateCalendar.timeInMillis,
        )
    }

    /** Check whether a specific date should be treated as a holiday
     *  (courses should be hidden) based on the snapshot's holiday data. */
    private fun isDateHoliday(
        snapshot: NativeScheduleSnapshot,
        dateCalendar: Calendar,
    ): Boolean {
        return liveSchedulerIsDateHoliday(
            holidayDates = snapshot.holidayDates,
            holidayOverrideEnabled = snapshot.holidayOverrideEnabled,
            enableHolidayMarking = snapshot.enableHolidayMarking,
            year = dateCalendar.get(Calendar.YEAR),
            month = dateCalendar.get(Calendar.MONTH) + 1,
            dayOfMonth = dateCalendar.get(Calendar.DAY_OF_MONTH),
            adjustedWorkdayDates = snapshot.adjustedWorkdayDates,
        )
    }

    private fun buildCourseDateTimeMillis(
        dateCalendar: Calendar,
        courseTime: String,
    ): Long? = LiveClock.toMillis(dateCalendar, courseTime)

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
        val sectionStartMinutes = parseClockMinutes(sections[firstSectionIndex].startTime) ?: return emptyList()
        val sectionEndMinutes = parseClockMinutes(sections[lastSectionIndex].endTime) ?: return emptyList()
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
            val currentEndMinutes = parseClockMinutes(currentSection.endTime) ?: continue
            val nextStartMinutes = parseClockMinutes(nextSection.startTime) ?: continue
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

    private fun parseClockMinutes(value: String): Int? =
        LiveClock.minutesOfDay(value)

    private fun scheduleAlarm(context: Context, requestedAtMillis: Long) {
        val now = System.currentTimeMillis()
        val testEnd = activeSelfCheck(now)?.untilMillis ?: suspendedUntilMillis(context)
        val triggerAtMillis = testEnd.takeIf { it > now }?.let { until ->
            val nextAction = loadSnapshot(context)?.let { processAutoQuickActions(context, it, now, applyDue = false) }
            val restoreAt = BeforeClassQuickActionRestore.pendingRestoreAtMillis(context)
            minOf(
                requestedAtMillis, until, nextAction ?: Long.MAX_VALUE,
                restoreAt.takeIf { it > now } ?: Long.MAX_VALUE,
            )
        } ?: requestedAtMillis
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = buildTriggerPendingIntent(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && alarmManager.canScheduleExactAlarms()) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        } else {
            alarmManager.set(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        }
    }

    private fun cancelScheduledAlarm(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        alarmManager.cancel(buildTriggerPendingIntent(context))
    }

    private fun buildTriggerPendingIntent(context: Context): PendingIntent {
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_TRIGGER,
            Intent(context, LiveUpdateReceiver::class.java).apply {
                action = ACTION_TRIGGER
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun startForegroundService(context: Context, payload: LiveUpdatePayload): Boolean {
        return try {
            UmengDiagnosticReporter.record(
                context = context.applicationContext,
                category = "live_update_payload_selected",
                message = DiagnosticLogMessages.LIVE_UPDATE_PAYLOAD_SELECTED,
                extras = mapOf(
                    "stage" to payload.stage,
                    "courseName" to payload.currentCourse.name,
                    "showCourseNameInIsland" to payload.showCourseNameInIsland,
                    "showLocationInIsland" to payload.showLocationInIsland,
                    "showCountdown" to payload.showCountdown,
                    "showStageText" to payload.showStageText,
                    "promoteDuringClass" to payload.promoteDuringClass,
                    "showNotificationDuringClass" to payload.showNotificationDuringClass,
                    "enableMiuiIslandLabelImage" to payload.enableMiuiIslandLabelImage,
                    "miuiIslandLabelFontSize" to payload.miuiIslandLabelFontSize,
                    "miuiIslandLabelOffsetX" to payload.miuiIslandLabelOffsetX,
                    "miuiIslandLabelOffsetY" to payload.miuiIslandLabelOffsetY,
                    "miuiIslandExpandedIconMode" to payload.miuiIslandExpandedIconMode,
                )
            )
            ContextCompat.startForegroundService(context, buildServiceIntent(context, payload))
            true
        } catch (e: Exception) {
            Log.w(TAG, DiagnosticLogMessages.LOG_START_LIVE_UPDATE_SERVICE_FAILED, e)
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
}

class LiveUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED ->
                LiveUpdateScheduler.handleBootReschedule(context)
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED ->
                LiveUpdateScheduler.handleTimeReschedule(context)
            LiveUpdateScheduler.ACTION_TRIGGER -> LiveUpdateScheduler.handleAlarm(context)
        }
    }
}

private fun Int.toWeekday(): Int {
    return when (this) {
        Calendar.MONDAY -> 1
        Calendar.TUESDAY -> 2
        Calendar.WEDNESDAY -> 3
        Calendar.THURSDAY -> 4
        Calendar.FRIDAY -> 5
        Calendar.SATURDAY -> 6
        Calendar.SUNDAY -> 7
        else -> 1
    }
}
