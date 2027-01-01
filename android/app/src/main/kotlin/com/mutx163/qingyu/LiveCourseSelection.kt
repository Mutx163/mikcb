package com.mutx163.qingyu

import com.mutx163.qingyu.infra.AppLogStore
import android.content.Context
import java.util.Calendar

internal data class ScheduledSelection(
    val currentCourse: NativeCourse,
    val nextCourse: NativeCourse?,
    val stage: String,
    val triggerAtMillis: Long,
    val blockedUntilMillis: Long?,
    val startAtMillis: Long,
    val endAtMillis: Long,
)

private data class FutureStageTrigger(
    val stage: String,
    val triggerAtMillis: Long,
)

internal class ScheduleTrace(private val snapshot: NativeScheduleSnapshot) {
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

/** Upper bound for the week lookahead scan so a corrupt/huge endWeek
 *  cannot make [findNextSelection] loop over thousands of weeks. */
private const val MAX_LOOKAHEAD_WEEKS = 104

internal fun isLegacyHolidayFlagActive(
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

internal fun findActiveSelection(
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
        return ScheduledSelection(
            currentCourse = course,
            nextCourse = todayCourses.getOrNull(index + 1),
            stage = stage,
            triggerAtMillis = startAtMillis,
            blockedUntilMillis = blockedUntilMillis,
            startAtMillis = startAtMillis,
            endAtMillis = endAtMillis,
        )
    }
    return null
}

internal fun findNextSelection(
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
            val selection = ScheduledSelection(
                currentCourse = course,
                nextCourse = sameDayCourses.getOrNull(currentIndex + 1),
                stage = nextTrigger.stage,
                triggerAtMillis = nextTrigger.triggerAtMillis,
                blockedUntilMillis = blockedUntilMillis,
                startAtMillis = startAtMillis,
                endAtMillis = endAtMillis,
            )
            if (bestSelection == null || selection.triggerAtMillis < bestSelection.triggerAtMillis) {
                bestSelection = selection
            }
            break
        }
    }

    return bestSelection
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
    val baseMillis = LiveClock.toMillis(dateCalendar, courseTime) ?: return null
    return baseMillis + settings.liveTimeCorrectionSeconds * 1000L
}

private fun canDisplayDuring(settings: NativeLiveSettings): Boolean {
    return liveSchedulerCanDisplayDuring(
        liveEnableDuringClass = settings.liveEnableDuringClass,
        livePromoteDuringClass = settings.livePromoteDuringClass,
        liveShowDuringClassNotification = settings.liveShowDuringClassNotification,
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

internal fun Int.toWeekday(): Int {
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

/** 试弹排闹钟时只查下一次正式动作，实际执行由到点的正式闹钟负责。 */
internal fun processAutoQuickActions(
    context: Context,
    snapshot: NativeScheduleSnapshot,
    nowMillis: Long,
    applyDue: Boolean,
    testStartedAtMillis: Long,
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


internal fun NativeScheduleSnapshot.activeLiveSelection(
    nowMillis: Long,
    selfCheck: Boolean,
): ScheduledSelection? {
    if (semesterStartMillis == null && !selfCheck) return null
    val today = Calendar.getInstance().apply { timeInMillis = nowMillis }
    if (isLegacyHolidayFlagActive(this, today)) return null
    return findActiveSelection(this, nowMillis)
}
