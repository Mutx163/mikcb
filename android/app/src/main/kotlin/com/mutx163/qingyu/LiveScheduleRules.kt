package com.mutx163.qingyu

import com.mutx163.qingyu.app.LiveUpdateStageLogic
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
