package com.mutx163.qingyu

import android.content.Context
import android.widget.RemoteViews
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import com.mutx163.qingyu.TodayWidgetSupport.CoupleMergedSource
import com.mutx163.qingyu.TodayWidgetSupport.DEFAULT_CORNER_RADIUS_DP
import com.mutx163.qingyu.TodayWidgetSupport.DEFAULT_HEIGHT_ADJUSTMENT_DP
import com.mutx163.qingyu.TodayWidgetSupport.shouldBuildTomorrowCourses
import com.mutx163.qingyu.TodayWidgetSupport.readPartnerBinding
import com.mutx163.qingyu.TodayWidgetSnapshots.readActiveProfileJson
import com.mutx163.qingyu.TodayWidgetSnapshots.readProfileJsonById
import com.mutx163.qingyu.TodayWidgetSnapshots.loadHolidayEntriesForDate
import com.mutx163.qingyu.TodayWidgetSnapshots.parseSourceCourses
import com.mutx163.qingyu.TodayWidgetSnapshots.sanitizeNullableField

internal object TodayWidgetAgenda {
    fun buildSnapshotFromFlutterState(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
        profileJson: JSONObject? = null,
    ): TodayWidgetSnapshotInfo? {
        val profile = profileJson ?: readActiveProfileJson(context) ?: return null
        // 预览会话内把宿主正在编辑的设置合并进来（F20-B）：设置页改了圆角/背景/显示项
        // 但还没同步进 profile 时，预览会一直显示上一档。合并而不是整份替换——
        // 理由见 [WidgetPreviewSession.mergedSettings] 的注释。
        val settingsJson = WidgetPreviewSession.mergedSettings(profile.optJSONObject("settings"))
        val nowCalendar = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val todayDateStr = widgetFormatDate(
            year = nowCalendar.get(Calendar.YEAR),
            month = nowCalendar.get(Calendar.MONTH) + 1,
            dayOfMonth = nowCalendar.get(Calendar.DAY_OF_MONTH),
        )
        val holidayEntries = loadHolidayEntriesForDate(context, nowCalendar)
        val enableHolidayMarking = settingsJson.optBoolean("enableHolidayMarking", true)
        val holidayOverrideEnabled = settingsJson.optBoolean("holidayOverrideEnabled", false)
        // Prefer full holiday resolution from Flutter prefs. The legacy profile-level
        // isHoliday flag is only a same-day hint and is usually missing entirely.
        val isHoliday = profile.optJSONObject("dayMoveDates")?.has(todayDateStr) != true && (widgetResolveIsHoliday(
            entries = holidayEntries,
            dateStr = todayDateStr,
            enableHolidayMarking = enableHolidayMarking,
            holidayOverrideEnabled = holidayOverrideEnabled,
        ) || liveSchedulerIsLegacyHolidayFlagActive(
            isHoliday = profile.optBoolean("isHoliday", false),
            isHolidayDate = profile.optString("isHolidayDate").takeIf { it.isNotBlank() },
            year = nowCalendar.get(Calendar.YEAR),
            month = nowCalendar.get(Calendar.MONTH) + 1,
            dayOfMonth = nowCalendar.get(Calendar.DAY_OF_MONTH),
        ))
        val holidayName = if (isHoliday) {
            widgetResolveHolidayName(holidayEntries, todayDateStr)
        } else {
            null
        }
        val semesterWeekCount = settingsJson.optInt("semesterWeekCount", 20).coerceAtLeast(1)
        val semesterStartMillis = settingsJson.optLong("semesterStartDate").takeIf { it > 0L }
        // Course filtering must use calendar week (no semesterWeekCount clamp).
        // Clamping to the last teaching week after the term ends would revive
        // endWeek=N courses on every matching weekday forever.
        val scheduleWeek = liveSchedulerCalculateCalendarWeekForDate(
            semesterStartMillis = settingsJson.optLong("semesterStartDate").takeIf { it > 0L },
            currentWeek = profile.optInt("currentWeek", 1).coerceAtLeast(1),
            dateMillis = nowMillis,
        )
        // Label can stay UI-clamped for browsing consistency; filtering uses scheduleWeek.
        val currentWeek = if (scheduleWeek < 1) {
            1
        } else {
            scheduleWeek.coerceIn(1, semesterWeekCount)
        }
        val todayWeekday = nowCalendar.get(Calendar.DAY_OF_WEEK).let(::calendarDayToWeekday)
        val allCourses = parseSourceCourses(profile.optJSONArray("courses"))
        // 含停课的原始课程数（用于区分"没课"和"课都停了"）
        val originalTodayCourseCount = if (isHoliday) 0 else {
            allCourses.count { it.dayOfWeek == todayWeekday && it.isInWeekIgnoringSuspension(scheduleWeek) }
        }
        val todayCourses = if (isHoliday) {
            emptyList()
        } else {
            allCourses
                .filter { it.dayOfWeek == todayWeekday && it.isInWeek(scheduleWeek) }
                .sortedWith(compareBy<WidgetSourceCourse>({ it.startSection }, { it.startTime }))
        }
        val currentCourse = if (isHoliday) {
            null
        } else {
            todayCourses.firstOrNull { course ->
                val startMillis = buildCourseDateTimeMillis(nowMillis, course.startTime) ?: return@firstOrNull false
                val endMillis = buildCourseDateTimeMillis(nowMillis, course.endTime) ?: return@firstOrNull false
                nowMillis in startMillis..endMillis
            }
        }
        val upcomingCourse = if (isHoliday) {
            null
        } else {
            todayCourses.firstOrNull { course ->
                val startMillis = buildCourseDateTimeMillis(nowMillis, course.startTime) ?: return@firstOrNull false
                startMillis > nowMillis
            }
        }
        val hideCompletedCourses = settingsJson.optBoolean("widgetHideCompletedCourses", false)
        val visibleTodayCourses = if (isHoliday) {
            emptyList()
        } else if (hideCompletedCourses) {
            todayCourses.filter { course ->
                val endMillis = buildCourseDateTimeMillis(nowMillis, course.endTime) ?: return@filter false
                endMillis > nowMillis
            }
        } else {
            todayCourses
        }
        val state = when {
            isHoliday -> "holiday"
            todayCourses.isEmpty() && originalTodayCourseCount == 0 -> "no_course"
            currentCourse != null -> "ongoing"
            upcomingCourse != null -> "upcoming"
            else -> "completed"
        }
        // 周末文案档位：与 Dart resolveWeekendMood 同口径，独立算一遍（App 没跑过时
        // 也要对）。调休补班标记不看 profile 开关，只认全局假期数据。
        //
        // hasCourseOnWeekend：当前查看周里周六/周日**排了**课（含停课）就不能算「周末」。
        // 用户 2026-11 实报：周末满课的人周五仍弹「周末要开始了」——旧判据只看今天有没有课上完。
        val weekendMood = resolveWeekendMood(
            context = context,
            nowCalendar = nowCalendar,
            todayDateStr = todayDateStr,
            holidayEntries = holidayEntries,
            isHolidayToday = isHoliday,
            todayWeekday = todayWeekday,
            hasAnyCourseToday = todayCourses.isNotEmpty() || originalTodayCourseCount > 0,
            hasRemainingCourseToday = currentCourse != null || upcomingCourse != null,
            hasCourseOnWeekend = allCourses.any { it.dayOfWeek == 6 || it.dayOfWeek == 7 },
        )
        val widgetShowCountdown = settingsJson.optBoolean("widgetShowCountdown", false)
        val countdownLeadMinutes = settingsJson.optInt("widgetCountdownLeadMinutes", 20)
        val effectiveShowCountdown = when {
            !widgetShowCountdown -> false
            countdownLeadMinutes == 0 -> true
            state == "ongoing" -> true
            state == "upcoming" && upcomingCourse != null -> {
                val startMillis = buildCourseDateTimeMillis(nowMillis, upcomingCourse.startTime)
                if (startMillis != null) {
                    val threshold = startMillis - countdownLeadMinutes * 60_000L
                    nowMillis >= threshold
                } else {
                    false
                }
            }
            else -> false
        }
        // Find next upcoming exam
        val examsArray = profile.optJSONArray("exams")
        var nextExamName: String? = null
        var nextExamDate: String? = null
        var nextExamDaysUntil: Int? = null
        var nextExamLocation: String? = null
        var nextExamStartTime: String? = null
        var nextExamEndTime: String? = null
        if (examsArray != null) {
            var bestDate: String? = null
            var bestStartTime: String? = null
            for (i in 0 until examsArray.length()) {
                val exam = examsArray.optJSONObject(i) ?: continue
                val dateStr = exam.optString("dateTime").takeIf { it.isNotBlank() } ?: continue
                val dateOnly = dateStr.take(10) // "yyyy-MM-dd"
                if (dateOnly < todayDateStr) continue // fully past days
                val startTime = sanitizeNullableField(exam.optString("startTime"))
                val endTime = sanitizeNullableField(exam.optString("endTime"))
                // Same calendar day: hide after exam end (match Flutter Exam.isExpired).
                if (dateOnly == todayDateStr && !endTime.isNullOrBlank()) {
                    val endMillis = buildCourseDateTimeMillis(nowMillis, endTime)
                    if (endMillis != null && nowMillis >= endMillis) {
                        continue
                    }
                }
                val isBetter = when {
                    bestDate == null -> true
                    dateOnly < bestDate!! -> true
                    dateOnly == bestDate -> {
                        // Prefer earlier start time on the same day.
                        val candidate = startTime.orEmpty()
                        val current = bestStartTime.orEmpty()
                        candidate.isNotEmpty() && (current.isEmpty() || candidate < current)
                    }
                    else -> false
                }
                if (isBetter) {
                    bestDate = dateOnly
                    bestStartTime = startTime
                    nextExamName = sanitizeNullableField(exam.optString("name"))
                        ?: context.getString(R.string.widget_exam_fallback_name)
                    nextExamDate = dateOnly
                    nextExamLocation = sanitizeNullableField(exam.optString("location"))
                    nextExamStartTime = startTime
                    nextExamEndTime = endTime
                }
            }
            if (bestDate != null) {
                // 按日历日算「还有几天」，并让畸形日期安全地当成「没有考试」，
                // 见 widgetExamDaysUntil 的注释。
                nextExamDaysUntil = widgetExamDaysUntil(bestDate!!, nowMillis)
            }
        }

        // 明天课程：算数据的口径见 shouldBuildTomorrowCourses（比"卡片切到明天"更宽，
        // 长条高卡在上课中途也要拿到明日首课）。
        var tomorrowCourses: List<TodayWidgetCourseInfo> = emptyList()
        var tomorrowWeek = currentWeek
        var tomorrowDayOfWeek = 0
        val showTomorrowCourses = settingsJson.optBoolean("widgetShowTomorrowCourses", true)
        if (shouldBuildTomorrowCourses(state, isHoliday, showTomorrowCourses)) {
            val tomorrowCal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            tomorrowDayOfWeek = tomorrowCal.get(Calendar.DAY_OF_WEEK).let(::calendarDayToWeekday)
            val tomorrowWeekday = tomorrowDayOfWeek
            val tomorrowScheduleWeek = liveSchedulerCalculateCalendarWeekForDate(
                semesterStartMillis = semesterStartMillis,
                currentWeek = currentWeek,
                dateMillis = tomorrowCal.timeInMillis,
            )
            tomorrowWeek = if (tomorrowScheduleWeek < 1) {
                1
            } else {
                tomorrowScheduleWeek.coerceIn(1, semesterWeekCount)
            }
            val tomorrowDateStr = widgetFormatDate(
                year = tomorrowCal.get(Calendar.YEAR),
                month = tomorrowCal.get(Calendar.MONTH) + 1,
                dayOfMonth = tomorrowCal.get(Calendar.DAY_OF_MONTH),
            )
            val tomorrowHolidayEntries = loadHolidayEntriesForDate(context, tomorrowCal)
            val isTomorrowHoliday = profile.optJSONObject("dayMoveDates")?.has(tomorrowDateStr) != true && widgetResolveIsHoliday(
                entries = tomorrowHolidayEntries,
                dateStr = tomorrowDateStr,
                enableHolidayMarking = enableHolidayMarking,
                holidayOverrideEnabled = holidayOverrideEnabled,
            )
            tomorrowCourses = if (isTomorrowHoliday) {
                emptyList()
            } else {
                allCourses
                    .filter { it.dayOfWeek == tomorrowWeekday && it.isInWeek(tomorrowScheduleWeek) }
                    .sortedWith(compareBy<WidgetSourceCourse>({ it.startSection }, { it.startTime }))
                    .map { it.toWidgetCourseInfo() }
            }
        }

        return TodayWidgetSnapshotInfo(
            profileName = profile.optString("name", context.getString(R.string.widget_app_name)),
            currentWeek = currentWeek,
            state = state,
            backgroundStyle = settingsJson.optString("widgetBackgroundStyle", "solid"),
            courseAccentMode = WidgetCourseAccentMode.fromValue(
                settingsJson.optString(
                    "widgetCourseAccentMode",
                    WidgetCourseAccentMode.BAR_AND_TEXT.value,
                ),
            ),
            showLocation = settingsJson.optBoolean("widgetShowLocation", true),
            showCountdown = effectiveShowCountdown,
            countdownTextStyle = settingsJson.optString("widgetCountdownTextStyle", "smart"),
            hideCompletedCourses = hideCompletedCourses,
            heightAdjustment = settingsJson.optDouble(
                "widgetHeightAdjustment",
                DEFAULT_HEIGHT_ADJUSTMENT_DP.toDouble(),
            ),
            cornerRadius = settingsJson.optDouble(
                "widgetCornerRadius",
                DEFAULT_CORNER_RADIUS_DP.toDouble(),
            ),
            totalTodayCourseCount = todayCourses.size,
            todayCourses = todayCourses.map { it.toWidgetCourseInfo() },
            visibleTodayCourses = visibleTodayCourses.map { it.toWidgetCourseInfo() },
            highlightedCourse = (currentCourse ?: upcomingCourse)?.toWidgetCourseInfo(),
            nextCourse = upcomingCourse?.toWidgetCourseInfo(),
            nextExamName = nextExamName,
            nextExamDate = nextExamDate,
            nextExamDaysUntil = nextExamDaysUntil,
            nextExamLocation = nextExamLocation,
            nextExamStartTime = nextExamStartTime,
            nextExamEndTime = nextExamEndTime,
            holidayName = widgetLocalizeHolidayName(context, holidayName),
            tomorrowCourses = tomorrowCourses,
            tomorrowWeek = tomorrowWeek,
            tomorrowDayOfWeek = tomorrowDayOfWeek,
            weekendMood = weekendMood,
        )
    }

    /**
     * 情侣合并视图数据源：我的当前课表 + TA 课表（按周偏移平移到我的周次坐标、
     * 去重同行程、情侣三色着色）。无我的课表 / TA 解绑 / 无绑定信息时返回 null，
     * 调用方按绑定失效回落。
     */
    internal fun buildCoupleMergedSource(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
    ): CoupleMergedSource? {
        val myProfile = readActiveProfileJson(context) ?: return null
        val partnerProfile =
            readProfileJsonById(context, WidgetBindingStore.PARTNER_PROFILE_ID) ?: return null
        val binding = readPartnerBinding(context) ?: return null
        // 配对需要「我的当前周」（与快照核心的 scheduleWeek 同一口径：日历周、
        // 不按 semesterWeekCount 钳制），保证同行程配对只发生在双方本周都有效的
        // 课程之间，与 Dart 侧逐周合并的行为一致。
        val mySettings = myProfile.optJSONObject("settings") ?: JSONObject()
        val semesterStartMillis = mySettings.optLong("semesterStartDate").takeIf { it > 0L }
        val fallbackWeek = myProfile.optInt("currentWeek", 1).coerceAtLeast(1)
        val myWeek = liveSchedulerCalculateCalendarWeekForDate(
            semesterStartMillis = semesterStartMillis,
            currentWeek = fallbackWeek,
            dateMillis = nowMillis,
        )
        // 快照会同时展示今天/明天；跨教学周时（周日→周一）配对必须按
        // 各自日历周分别进行，否则「明天」沿用今天一起/TA 消费结果，
        // 与 Dart _liveCoupleMergedDayCourses 逐日合并不一致。
        val todayWeekday = Calendar.getInstance().apply {
            timeInMillis = nowMillis
        }.get(Calendar.DAY_OF_WEEK).let(::calendarDayToWeekday)
        val tomorrowCal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, 1)
        }
        val tomorrowWeek = liveSchedulerCalculateCalendarWeekForDate(
            semesterStartMillis = semesterStartMillis,
            currentWeek = fallbackWeek,
            dateMillis = tomorrowCal.timeInMillis,
        )
        val dayWeeks = mapOf(
            todayWeekday to myWeek,
            tomorrowCal.get(Calendar.DAY_OF_WEEK).let(::calendarDayToWeekday) to tomorrowWeek,
        )
        val mine = parseSourceCourses(myProfile.optJSONArray("courses"))
        val partnerShifted =
            parseSourceCourses(partnerProfile.optJSONArray("courses"))
                .map { WidgetCoupleMergeLogic.shiftPartnerCourseToMyWeeks(it, binding.weekOffset) }
        // TA 的补课日按合并后的教学周判断，双方开学日可能不同。
        if (partnerProfile.has("dayMoves")) {
            val dates = myProfile.optJSONObject("dayMoveDates") ?: JSONObject()
            for (day in listOf(Calendar.getInstance().apply { timeInMillis = nowMillis }, tomorrowCal)) {
                val weekday = calendarDayToWeekday(day.get(Calendar.DAY_OF_WEEK))
                val week = dayWeeks.getValue(weekday)
                if (partnerShifted.any { it.id.startsWith("day-move:") && it.dayOfWeek == weekday && it.isInWeek(week) }) {
                    dates.put(widgetFormatDate(day.get(Calendar.YEAR), day.get(Calendar.MONTH) + 1, day.get(Calendar.DAY_OF_MONTH)), true)
                }
            }
            myProfile.put("dayMoveDates", dates)
        }
        val merged = WidgetCoupleMergeLogic.mergeCoupleCoursesForDays(
            mine = mine,
            partnerShifted = partnerShifted,
            colors = binding.colors,
            defaultWeek = myWeek,
            dayWeeks = dayWeeks,
        )
        return CoupleMergedSource(myProfileJson = myProfile, mergedCourses = merged)
    }

    /**
     * 情侣合并视图快照：把合并课程全集写回「我的当前课表」的拷贝后复用单课表
     * 实时计算核心——学期/节假日/考试/外观/倒计时语义全部继承我方口径，课程
     * 过滤（今天/明天、周次、停课、隐藏已结束）对合并后的同一份列表统一生效。
     */
    fun buildCoupleMergedSnapshotFromFlutterState(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
    ): TodayWidgetSnapshotInfo? {
        val source = buildCoupleMergedSource(context, nowMillis) ?: return null
        val profile = JSONObject(source.myProfileJson.toString())
        profile.put("courses", coupleMergedCoursesToJson(source.mergedCourses))
        return buildSnapshotFromFlutterState(context, nowMillis, profileJson = profile)
    }

    /** 合并课程序列化：字段与 [parseSourceCourses] 一一对应，round-trip 无损。 */
    private fun coupleMergedCoursesToJson(courses: List<WidgetSourceCourse>): JSONArray {
        val array = JSONArray()
        for (course in courses) {
            array.put(
                JSONObject().apply {
                    put("id", course.id)
                    put("name", course.name)
                    if (course.shortName != null) put("shortName", course.shortName)
                    put("location", course.location)
                    put("startTime", course.startTime)
                    put("endTime", course.endTime)
                    put("dayOfWeek", course.dayOfWeek)
                    put("startSection", course.startSection)
                    put("endSection", course.endSection)
                    put("startWeek", course.startWeek)
                    put("endWeek", course.endWeek)
                    put("isOddWeek", course.isOddWeek)
                    put("isEvenWeek", course.isEvenWeek)
                    if (course.customWeeks != null) put("customWeeks", JSONArray(course.customWeeks))
                    if (course.suspendedWeeks != null) put("suspendedWeeks", JSONArray(course.suspendedWeeks))
                    put("courseNature", course.courseNature)
                    put("color", course.color)
                },
            )
        }
        return array
    }

        /**
     * 筛"今天有哪些课"时该用的周次；返回 null 表示这天不在教学周内，不该排任何刷新/闹钟。
     *
     * 关键点：**不能钳到最后一周**。快照侧 :285-288 的注释已经把这条口径写死了
     * （"Clamping to the last teaching week after the term ends would revive
     * endWeek=N courses on every matching weekday forever"），
     * 而刷新排程那侧原先调的是 `calculateWeekForDate`，它把周次钳进 `1..semesterWeekCount`，
     * 并且把"开学日之前"强行算成第 1 周（那是给卡片显示用的 UI 兜底）。
     * 后果：放假以后，每个与最后一周课表星期相符的日子都照样按那天的铃点
     * 逐个排精确闹钟与倒计时刷新 —— 学期已经结束，卡片写着"无课"，闹钟却天天排。
     *
     * 与 Dart 侧 `WeekCalculator` 一样：学期未设置开学日时退回档内 currentWeek。
     */
    internal fun widgetScheduleWeekForFiltering(
        semesterStartMillis: Long?,
        fallbackWeek: Int,
        semesterWeekCount: Int,
        scheduleWeek: Int,
    ): Int? {
        if (semesterWeekCount < 1) {
            return null
        }
        if (semesterStartMillis == null) {
            return fallbackWeek.coerceIn(1, semesterWeekCount)
        }
        if (scheduleWeek < 1 || scheduleWeek > semesterWeekCount) {
            return null
        }
        return scheduleWeek
    }

    internal fun findNextRefreshAtMillis(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
        profileJson: JSONObject? = null,
        coursesOverride: List<WidgetSourceCourse>? = null,
        snapshotOverride: TodayWidgetSnapshotInfo? = null,
    ): Long? {
        val profile = profileJson ?: readActiveProfileJson(context) ?: return null
        val settingsJson = profile.optJSONObject("settings") ?: JSONObject()
        val nowCalendar = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val todayDateStr = widgetFormatDate(
            year = nowCalendar.get(Calendar.YEAR),
            month = nowCalendar.get(Calendar.MONTH) + 1,
            dayOfMonth = nowCalendar.get(Calendar.DAY_OF_MONTH),
        )
        val isHoliday = profile.optJSONObject("dayMoveDates")?.has(todayDateStr) != true && (widgetResolveIsHoliday(
            entries = loadHolidayEntriesForDate(context, nowCalendar),
            dateStr = todayDateStr,
            enableHolidayMarking = settingsJson.optBoolean("enableHolidayMarking", true),
            holidayOverrideEnabled = settingsJson.optBoolean("holidayOverrideEnabled", false),
        ) || liveSchedulerIsLegacyHolidayFlagActive(
            isHoliday = profile.optBoolean("isHoliday", false),
            isHolidayDate = profile.optString("isHolidayDate").takeIf { it.isNotBlank() },
            year = nowCalendar.get(Calendar.YEAR),
            month = nowCalendar.get(Calendar.MONTH) + 1,
            dayOfMonth = nowCalendar.get(Calendar.DAY_OF_MONTH),
        ))
        // On a holiday there are no same-day course flip points, but still schedule
        // a midnight refresh so the widget can leave holiday mode the next day.
        if (isHoliday) {
            val tomorrowStart = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            return if (tomorrowStart > nowMillis) tomorrowStart else null
        }
        val semesterWeekCount = settingsJson.optInt("semesterWeekCount", 20).coerceAtLeast(1)
        val semesterStartMillis = settingsJson.optLong("semesterStartDate").takeIf { it > 0L }
        val fallbackWeek = profile.optInt("currentWeek", 1).coerceAtLeast(1)
        val currentWeek = widgetScheduleWeekForFiltering(
            semesterStartMillis = semesterStartMillis,
            fallbackWeek = fallbackWeek,
            semesterWeekCount = semesterWeekCount,
            scheduleWeek = liveSchedulerCalculateCalendarWeekForDate(
                semesterStartMillis = semesterStartMillis,
                currentWeek = fallbackWeek,
                dateMillis = nowMillis,
            ),
        )
        if (currentWeek == null) {
            // 学期外（寒暑假 / 开学前）：今天没有课，但**午夜刷新不能跟着一起丢**。
            // 原先这里是 `?: return null`，整条刷新链在假期从头断到尾，首页卡只能靠
            // 15 分钟的 WorkManager 兜底 —— 开学第一天会长时间顶着假期/旧周次的内容。
            // 与上面 :700-712 的假日分支同口径：连"今天是假日"都特意保留午夜刷新
            // （好让卡片第二天自己离开假日态），学期外更没有理由不留。
            val tomorrowStart = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            return if (tomorrowStart > nowMillis) tomorrowStart else null
        }
        val weekday = Calendar.getInstance().apply {
            timeInMillis = nowMillis
        }.get(Calendar.DAY_OF_WEEK).let(::calendarDayToWeekday)
        val todayCourses = (coursesOverride
            ?: parseSourceCourses(profile.optJSONArray("courses")))
            .filter { it.dayOfWeek == weekday && it.isInWeek(currentWeek) }
            .sortedWith(compareBy<WidgetSourceCourse>({ it.startSection }, { it.startTime }))

        val countdownLeadMinutes = settingsJson.optInt("widgetCountdownLeadMinutes", 20)
        val triggers = mutableListOf<Long>()
        for (course in todayCourses) {
            val startMillis = buildCourseDateTimeMillis(nowMillis, course.startTime)
            val endMillis = buildCourseDateTimeMillis(nowMillis, course.endTime)
            if (startMillis != null && startMillis > nowMillis) {
                triggers += startMillis
                if (countdownLeadMinutes > 0) {
                    val activation = startMillis - countdownLeadMinutes * 60_000L
                    if (activation > nowMillis) {
                        triggers += activation
                    }
                }
            }
            if (endMillis != null && endMillis > nowMillis) {
                triggers += endMillis + 1000L
            }
        }
        // Refresh at next exam start/end so "今天考试" flips to "考试中" on time.
        val snapshotForExam = snapshotOverride
            ?: buildSnapshotFromFlutterState(context, nowMillis, profileJson = profile)
        val examStart = snapshotForExam?.nextExamStartTime
            ?.takeIf { it.isNotBlank() }
            ?.let { buildCourseDateTimeMillis(nowMillis, it) }
        val examEnd = snapshotForExam?.nextExamEndTime
            ?.takeIf { it.isNotBlank() }
            ?.let { buildCourseDateTimeMillis(nowMillis, it) }
        if (examStart != null && examStart > nowMillis) {
            triggers += examStart
        }
        if (examEnd != null && examEnd > nowMillis) {
            triggers += examEnd + 1000L
        }
        // 倒计时可见时每 60 秒刷新一次 —— 这是**用户打开「显示倒计时」之后**的档位。
        //
        // 为什么保留每分钟（而不是改用 chronometer 走字）：桌面小部件是 RemoteViews，
        // 不吃 systemui 的通知走字能力；卡片上「还有 N 分钟上课」这类文本倒计时只能靠
        // 定时重绘推进。**默认关闭**（缺键 false），所以不必为所有人付这份电；愿意要
        // 实时的用户在设置页显式打开，并在那一行看到耗电提示。
        // 没有实例时走不到这里：上游 rescheduleRefresh 已加 WidgetRefreshGate 零实例门。
        val snapshot = snapshotForExam
        // 每分钟心跳只在用户显式打开「显示倒计时」时才排（默认关闭 = 省电档）。
        // 判据收在 [WidgetRefreshPolicy]，与设置页开关共用同一口径。
        if (snapshot != null &&
            WidgetRefreshPolicy.shouldScheduleMinuteHeartbeat(snapshot.showCountdown, snapshot.state)
        ) {
            triggers += nowMillis + 60_000L
        }
        triggers += buildNextMidnightMillis(nowMillis) + 1000L
        return triggers.filter { it > nowMillis }.minOrNull()
    }

    /**
     * 周末文案档位（离线重算，App 没跑过时也要算对）。
     *
     * 调休补班标记不看 profile 的开关（Dart 侧 `TimetableProvider.isAdjustedWorkday`
     * 也不看），只认全局假期数据；自定义放假条目优先于调休补班。
     *
     * 只有周末 / 周五才需要读明天的假期数据：周一～周四直接短路，省掉一次
     * SharedPreferences + JSON 解析（卡片刷新很频繁，这条路径每次刷新都走）。
     */
    private fun resolveWeekendMood(
        context: Context,
        nowCalendar: Calendar,
        todayDateStr: String,
        holidayEntries: List<WidgetHolidayEntry>,
        isHolidayToday: Boolean,
        todayWeekday: Int,
        hasAnyCourseToday: Boolean,
        hasRemainingCourseToday: Boolean,
        hasCourseOnWeekend: Boolean,
    ): WidgetWeekendMood {
        if (isHolidayToday) {
            return WidgetWeekendMood.NONE
        }
        val isWeekend = todayWeekday == 6 || todayWeekday == 7
        if (!isWeekend && todayWeekday != 5) {
            return WidgetWeekendMood.NONE
        }
        val isAdjustedWorkdayToday = widgetResolveIsAdjustedWorkday(holidayEntries, todayDateStr)
        val tomorrowCal = Calendar.getInstance().apply {
            timeInMillis = nowCalendar.timeInMillis
            add(Calendar.DAY_OF_YEAR, 1)
        }
        val tomorrowDateStr = widgetFormatDate(
            year = tomorrowCal.get(Calendar.YEAR),
            month = tomorrowCal.get(Calendar.MONTH) + 1,
            dayOfMonth = tomorrowCal.get(Calendar.DAY_OF_MONTH),
        )
        val isAdjustedWorkdayTomorrow = widgetResolveIsAdjustedWorkday(
            loadHolidayEntriesForDate(context, tomorrowCal),
            tomorrowDateStr,
        )
        return widgetResolveWeekendMood(
            dayOfWeek = todayWeekday,
            hasAnyCourse = hasAnyCourseToday,
            hasRemainingCourse = hasRemainingCourseToday,
            hasCourseOnWeekend = hasCourseOnWeekend,
            isHolidayToday = isHolidayToday,
            isAdjustedWorkdayToday = isAdjustedWorkdayToday,
            isAdjustedWorkdayTomorrow = isAdjustedWorkdayTomorrow,
        )
    }

    internal fun buildCourseDateTimeMillis(
        nowMillis: Long,
        courseTime: String,
    ): Long? = LiveClock.toMillis(nowMillis, courseTime)

    private fun buildNextMidnightMillis(nowMillis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun calendarDayToWeekday(dayOfWeek: Int): Int {
        return when (dayOfWeek) {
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
}
