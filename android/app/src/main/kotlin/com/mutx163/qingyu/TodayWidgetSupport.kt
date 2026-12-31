package com.mutx163.qingyu

import android.appwidget.AppWidgetManager
import android.app.PendingIntent
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.core.DayMoveSchedule
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

data class TodayWidgetCourseInfo(
    val id: String,
    val name: String,
    val shortName: String?,
    val location: String,
    val startTime: String,
    val endTime: String,
    /** 课程颜色（#RRGGBB）；空串 = 老快照/无颜色，整条课程色链路静默回落。 */
    val colorHex: String = "",
)

data class TodayWidgetSnapshotInfo(
    val profileName: String,
    val currentWeek: Int,
    val state: String,
    val backgroundStyle: String,
    /** 课程色贯穿档位，与 Dart 侧 WidgetCourseAccentMode 同名取值。 */
    val courseAccentMode: WidgetCourseAccentMode = WidgetCourseAccentMode.BAR_AND_TEXT,
    val showLocation: Boolean,
    val showCountdown: Boolean,
    val countdownTextStyle: String,
    val hideCompletedCourses: Boolean,
    // Dart `HomeWidgetSnapshot.heightAdjustment/cornerRadius` 是 double（默认 -11.0 / 22.0）：
    // 这里必须是 Double，否则 JSON 落成 `8` 而 Dart 是 `8.0`，跨端字节对不上。
    val heightAdjustment: Double,
    val cornerRadius: Double,
    val totalTodayCourseCount: Int,
    val todayCourses: List<TodayWidgetCourseInfo>,
    val visibleTodayCourses: List<TodayWidgetCourseInfo>,
    val highlightedCourse: TodayWidgetCourseInfo?,
    val nextCourse: TodayWidgetCourseInfo?,
    val nextExamName: String?,
    val nextExamDate: String?,
    val nextExamDaysUntil: Int?,
    val nextExamLocation: String?,
    val nextExamStartTime: String?,
    val nextExamEndTime: String?,
    val holidayName: String? = null,
    /** 今天课程已结束时，显示明天的课程列表 */
    val tomorrowCourses: List<TodayWidgetCourseInfo> = emptyList(),
    /** 今天课程已结束时，明天是第几周 */
    val tomorrowWeek: Int = currentWeek,
    /** 今天课程已结束时，明天的星期几 (1=周一 ... 7=周日) */
    val tomorrowDayOfWeek: Int = 0,
    /**
     * 「周末文案」档位（见 [WidgetWeekendMood]）。
     *
     * 独立于 [state]：周末有课必须照常走课程呈现，所以这个字段在周末有课时
     * 恒为 NONE，绝不允许靠把周末塞进 `isHoliday` 来省事。
     */
    val weekendMood: WidgetWeekendMood = WidgetWeekendMood.NONE,
)

/** TA 绑定信息：周偏移（已钳制）+ 情侣三色（空值回落默认色板）。 */
internal data class WidgetPartnerBindingInfo(
    val weekOffset: Int,
    val colors: WidgetCoupleMergeLogic.CoupleColors,
)

data class TodayWidgetSizeProfile(
    val widthDp: Int,
    val heightDp: Int,
) {
    val isNarrow: Boolean get() = widthDp < 130
    val isShort: Boolean get() = heightDp < 150
    val isTall: Boolean get() = heightDp > 250
    val isWide: Boolean get() = widthDp > heightDp + 36
}

internal data class WidgetSourceCourse(
    val id: String,
    val name: String,
    val shortName: String?,
    val location: String,
    val startTime: String,
    val endTime: String,
    val dayOfWeek: Int,
    val startSection: Int,
    val endSection: Int,
    val startWeek: Int,
    val endWeek: Int,
    val isOddWeek: Boolean,
    val isEvenWeek: Boolean,
    val customWeeks: List<Int>?,
    val suspendedWeeks: List<Int>?,
    val courseNature: String = "required",
    /** 课程颜色（#RRGGBB），实时计算通路的颜色来源。 */
    val color: String = "",
) {
    /** 节数 = 结束节 - 开始节 + 1（对齐 Course.sectionCount）。 */
    val sectionCount: Int get() = endSection - startSection + 1

    fun isInWeek(week: Int): Boolean {
        // 停课周次检查
        if (suspendedWeeks?.contains(week) == true) {
            return false
        }
        return isInWeekIgnoringSuspension(week)
    }

    fun isInWeekIgnoringSuspension(week: Int): Boolean {
        val normalizedCustomWeeks = customWeeks
            ?.filter { it > 0 }
            ?.distinct()
            ?.sorted()
            ?.takeIf { it.isNotEmpty() }
        if (normalizedCustomWeeks != null) {
            return normalizedCustomWeeks.contains(week)
        }
        if (week < startWeek || week > endWeek) {
            return false
        }
        if (isOddWeek && week % 2 == 0) {
            return false
        }
        if (isEvenWeek && week % 2 != 0) {
            return false
        }
        return true
    }

    fun toWidgetCourseInfo(): TodayWidgetCourseInfo {
        return TodayWidgetCourseInfo(
            id = id,
            name = name,
            shortName = shortName,
            location = location,
            startTime = startTime,
            endTime = endTime,
            colorHex = color,
        )
    }
}

object TodayWidgetSupport {
    private const val FLUTTER_PREFS_NAME = "FlutterSharedPreferences"
    private const val KEY_TIMETABLE_PROFILES = "flutter.timetable_profiles"
    private const val KEY_ACTIVE_PROFILE_ID = "flutter.active_timetable_profile_id"
    private const val KEY_CUSTOM_HOLIDAYS = "flutter.custom_holidays"
    private const val KEY_HOLIDAY_DATA_PREFIX = "flutter.holiday_data_"
    /** TA 绑定（周偏移 + 情侣三色），与 Dart partner_timetable_binding 同源。 */
    private const val KEY_PARTNER_BINDING = "flutter.partner_timetable_binding"

    /**
     * `flutter.timetable_profiles` 的**单槽解析缓存**：一轮刷新里 10 张卡各读一次同一份
     * 档案，原来每张卡都 `JSONArray(...)` 全量解析一遍（7 今日/考试 + 3 统计×2 + 重排 ≈ 14 次）。
     *
     * 缓存里存的是 [CachedProfile]（id + 原始 JSON 字符串，**全不可变**），
     * 需要 `JSONObject` 的调用方每次现解析一份自己的对象——不共享可变 JSON（M4）。
     * 解析失败也缓存（M3），同一轮不会每张卡各抛一次；失败与「空档案」分开记，
     * 失败在这里打一条 warning，否则卡片空白时日志里什么都查不到。
     */
    private val profilesCache = WidgetParseCache<List<CachedProfile>>(
        parse = { payload ->
            val array = JSONArray(payload)
            buildList {
                for (index in 0 until array.length()) {
                    val profile = array.optJSONObject(index) ?: continue
                    add(CachedProfile(id = profile.optString("id"), raw = profile.toString()))
                }
            }
        },
        onParseFailed = { _, error ->
            Log.w("WidgetRefresh", "timetable_profiles parse failed; widget cards fall back to empty", error)
        },
    )


    /** 无档案可读时的外观兜底，必须与 TimetableSettings 默认值一致。 */
    const val DEFAULT_CORNER_RADIUS_DP = 22
    const val DEFAULT_HEIGHT_ADJUSTMENT_DP = -11

    /** 当天本地零点 millis：缓存 key 的一部分，保证快照跨天必然失配。 */
    fun dayStartMillis(): Long = Calendar.getInstance().apply {
        timeInMillis = System.currentTimeMillis()
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis


    const val EXTRA_WIDGET_LAUNCH = "widget_launch"
    const val EXTRA_WIDGET_LAUNCH_APP_WIDGET_ID = "widget_launch_app_widget_id"

    /**
     * 「跟随当前课表」的快照：先实时算，算不出来才用 Flutter 同步过来的静态快照。
     *
     * 预览会话里实时算这一步会读到宿主给的设置覆盖（[WidgetPreviewSession.mergedSettings]），
     * 所以设置页出图时不需要先落盘同步 profile——这正是 F20-B 要让预览「改了立刻见」的地方。
     */
    fun readSnapshot(context: Context): TodayWidgetSnapshotInfo? {
        // Prefer real-time computed snapshot (state reflects current time).
        // The stored snapshot from Flutter has a stale `state` that doesn't
        // update when a class ends, causing the widget to show "上课中"
        // after the countdown reaches zero.
        val computed = buildSnapshotFromFlutterState(context)
        if (computed != null) {
            return computed
        }
        // Fallback: stored snapshot from Flutter sync.
        val payload = HomeWidgetStorage.getSnapshotJson(context)
        if (payload != null) {
            try {
                return parseSnapshot(context, JSONObject(payload))
            } catch (_: Exception) {
                // fall through
            }
        }
        return null
    }

    /**
     * 按卡片读取快照：先看该卡片的绑定档案——绑定的课表按它自己的数据实时计算
     * （回退 Flutter 为它同步的专属快照）；未登记或绑定的课表已不存在
     * （删除/TA 解绑）时回落「跟随当前课表」。统计/考试卡片不走这里，恒跟当前课表。
     */
    fun readSnapshotForWidget(context: Context, appWidgetId: Int): TodayWidgetSnapshotInfo? {
        // 预览会话（设置页「效果预览」，id 恒为 [WidgetPreviewSession.PREVIEW_APP_WIDGET_ID]）：
        // 它没有绑定、也不该去读「某张卡的专属快照」——那条路在预览里是空的（id 0 没人
        // 同步过），于是预览会一路掉到静态快照上，永远显示同一份旧数据。这里直接把
        // 「按宿主给的设置实时算」放到最前面，算不出来才回落 [readSnapshot]。
        if (appWidgetId == WidgetPreviewSession.PREVIEW_APP_WIDGET_ID &&
            WidgetPreviewSession.isActive
        ) {
            buildSnapshotFromFlutterState(context)?.let { return it }
            return readSnapshot(context)
        }
        val boundProfileId = WidgetBindingStore.getBoundProfileId(context, appWidgetId)
        if (boundProfileId != null) {
            if (boundProfileId == WidgetBindingStore.COUPLE_MERGED_BINDING_ID) {
                // 情侣课表（合并视图）：按「我的当前课表 + TA 课表（按周偏移平移、
                // 去重同行程、三色着色）」实时计算，与 TA 课表绑定同级的实时性；
                // TA 解绑/无数据时回落 Flutter 为该卡片推送的专属快照，再回落
                // 「跟随当前课表」。
                val couple = buildCoupleMergedSnapshotFromFlutterState(context)
                if (couple != null) {
                    return couple
                }
                if (readActiveProfileJson(context)?.has("dayMoves") == true) return readSnapshot(context)
                val couplePayload = HomeWidgetStorage.getWidgetSnapshotJson(context, appWidgetId)
                if (couplePayload != null) {
                    try {
                        return parseSnapshot(context, JSONObject(couplePayload))
                    } catch (_: Exception) {
                        // fall through
                    }
                }
                return readSnapshot(context)
            }
            val profileJson = readProfileJsonById(context, boundProfileId)
            if (profileJson != null) {
                val computed = buildSnapshotFromFlutterState(context, profileJson = profileJson)
                if (computed != null) {
                    return computed
                }
                // 实时计算失败时用 Flutter 为该卡片同步的专属快照兜底。
                val payload = HomeWidgetStorage.getWidgetSnapshotJson(context, appWidgetId)
                if (payload != null) {
                    try {
                        return parseSnapshot(context, JSONObject(payload))
                    } catch (_: Exception) {
                        // fall through
                    }
                }
            }
            // 绑定的课表已不存在：继续走跟随当前课表，绑定记录保留
            // （重新导入 TA / 同 id 课表重现时自动恢复）。
        }
        return readSnapshot(context)
    }

    fun updateAll(context: Context) {
        TodayCompactWidgetProvider.updateAll(context)
        TodayMiniListWidgetProvider.updateAll(context)
        TodayMediumWidgetProvider.updateAll(context)
        TodayLargeWidgetProvider.updateAll(context)
        TodayStripWidgetProvider.updateAll(context)
        ExamCountdownWidgetProvider.updateAll(context)
        TodayWideWidgetProvider.updateAll(context)
    }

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

    // —— 情侣课表（合并视图）绑定卡片的实时计算 ——

    /** 情侣合并视图数据源：我的当前课表 + 合并后的课程全集（我的周次坐标）。 */
    internal data class CoupleMergedSource(
        val myProfileJson: JSONObject,
        val mergedCourses: List<WidgetSourceCourse>,
    )

    /**
     * 读取 TA 绑定（weekOffset + 情侣三色），与 Dart PartnerTimetableBinding.fromJson
     * 同字段同默认值；未导入 TA（无绑定 JSON）时返回 null。
     */
    internal fun readPartnerBinding(context: Context): WidgetPartnerBindingInfo? {
        val raw = context.getSharedPreferences(FLUTTER_PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PARTNER_BINDING, null) ?: return null
        return try {
            val json = JSONObject(raw)
            WidgetPartnerBindingInfo(
                weekOffset = WidgetCoupleMergeLogic.clampWeekOffset(json.optInt("weekOffset", 0)),
                colors = WidgetCoupleMergeLogic.CoupleColors(
                    mine = sanitizeNullableField(json.optString("mineColorHex"))
                        ?: WidgetCoupleMergeLogic.MINE_COLOR_DEFAULT,
                    partner = sanitizeNullableField(json.optString("partnerColorHex"))
                        ?: WidgetCoupleMergeLogic.PARTNER_COLOR_DEFAULT,
                    together = sanitizeNullableField(json.optString("togetherColorHex"))
                        ?: WidgetCoupleMergeLogic.TOGETHER_COLOR_DEFAULT,
                ),
            )
        } catch (_: Exception) {
            null
        }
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
     * 尺寸画像：优先用启动器回报的格位尺寸；尚未回报时（首次添加、开机恢复的第一帧）
     * 回落到各自 appwidget-provider 声明的 minWidth/minHeight（单位同为 dp），
     * 而不是统一按 110dp 兜底——那会把 4×1 横条当成方卡、把 4×4 列表当成矮卡，
     * 而 isShort / isWide 字号档与自适应内边距都由这两个值决定，首帧就会选错档。
     */
    fun sizeProfile(
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
    ): TodayWidgetSizeProfile {
        // 设置页预览：目标尺寸由预览会话显式给定。预览没有真实 widget id，
        // 去问系统只会拿到一张空 options，进而把每种卡片都判成同一档。
        WidgetPreviewSession.sizeOverride?.let { (widthDp, heightDp) ->
            return TodayWidgetSizeProfile(widthDp = widthDp, heightDp = heightDp)
        }
        val options: Bundle = appWidgetManager.getAppWidgetOptions(appWidgetId)
        var width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        var height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        if (width <= 0 || height <= 0) {
            val info = appWidgetManager.getAppWidgetInfo(appWidgetId)
            if (width <= 0) {
                width = info?.minWidth?.takeIf { it > 0 } ?: 110
            }
            if (height <= 0) {
                height = info?.minHeight?.takeIf { it > 0 } ?: 110
            }
        }
        return TodayWidgetSizeProfile(widthDp = width, heightDp = height)
    }

    /**
     * 只调根视图的垂直内边距（随尺寸画像与「高度微调」变化）。
     * 水平内边距一律由各自 layout 中卡片的静态 padding 提供，此处恒为 0，
     * 避免与卡片静态 padding 叠加。
     */
    fun applyAdaptiveVerticalPadding(
        views: RemoteViews,
        rootId: Int,
        profile: TodayWidgetSizeProfile,
        baseVerticalDp: Int,
        heightAdjustmentDp: Int,
        targetAspect: Float = 1f,
        maxAdaptiveInsetDp: Int = 18,
    ) {
        // 预览里铺满格位：跳过这次内边距，卡片背景就等于格位本身（方卡变正方形）。
        // 桌面路径不受影响——WidgetPreviewSession 只在预览会话期间非空。
        if (WidgetPreviewSession.fillCell) {
            return
        }
        val vertical = adaptiveVerticalPaddingValue(
            profile,
            baseVerticalDp,
            heightAdjustmentDp,
            targetAspect,
            maxAdaptiveInsetDp,
        )
        views.setViewPadding(rootId, 0, vertical, 0, vertical)
    }

    /**
     * [applyAdaptiveVerticalPadding] 的纯计算部分：只算根视图该用的垂直内边距，
     * 不触碰 RemoteViews。供需要在「下发前」先拿边距值做内容适配预算的卡片
     * （如统计方卡按可用高度裁明细行）复用，公式必须与原实现逐位一致。
     */
    fun adaptiveVerticalPaddingValue(
        profile: TodayWidgetSizeProfile,
        baseVerticalDp: Int,
        heightAdjustmentDp: Int,
        targetAspect: Float = 1f,
        maxAdaptiveInsetDp: Int = 18,
    ): Int {
        var vertical = baseVerticalDp

        val targetHeight = profile.widthDp / targetAspect
        if (profile.heightDp > targetHeight) {
            vertical += ((profile.heightDp - targetHeight) / 4f)
                .toInt()
                .coerceIn(0, maxAdaptiveInsetDp)
        } else if (profile.isShort) {
            vertical = (baseVerticalDp - 6).coerceAtLeast(0)
        }
        vertical = (vertical - heightAdjustmentDp).coerceIn(0, baseVerticalDp + maxAdaptiveInsetDp + 24)
        return vertical
    }

    /**
     * 统计方卡（2×2）的「必修·选修」明细行显示判据，返回 0 或 1。
     *
     * 学期进度百分比已并入进度条同一行，不再按整行参与高度预算。剩下的
     * 预算口径是：可用高度 = 格位高 − 双层内边距（根视图自适应边距按
     * [adaptiveVerticalPaddingValue] 现算，与 Provider 实际下发一致；它会随
     * 「格位比方格高多少」增长、并被「高度微调」平移）− 系统字体缩放放大倍数
     * [STATS_FONT_SCALE_EXTRA_DP]（dp 估高对大字体会偏乐观，宁可先收明细行）。
     * 核心四行（chip / 进度行 / 节数 / 环比）按 [STATS_CONTENT_CORE_DP] 估，
     * 加「必修·选修」一行按 [STATS_CONTENT_CORE_PLUS_NATURE_DP] 估；装不下就收起，
     * 也不让最后一行被垂直居中布局裁出卡外。极端字体缩放（>150%）不冒裁切风险，
     * 直接按 150% 兜底。[heightAdjustmentDp] 是用户设置的「高度微调」，同样参与预算。
     */
    fun statsCompactDetailRowCount(
        profile: TodayWidgetSizeProfile,
        heightAdjustmentDp: Int,
    ): Int {
        val baseVerticalDp = 14
        val cardPaddingDp = 14
        val adaptive = adaptiveVerticalPaddingValue(
            profile,
            baseVerticalDp,
            heightAdjustmentDp,
            targetAspect = 1f,
        )
        val available = profile.heightDp -
            2 * (adaptive + cardPaddingDp) -
            STATS_FONT_SCALE_EXTRA_DP
        return if (available >= STATS_CONTENT_CORE_PLUS_NATURE_DP) 1 else 0
    }

    /** 统计方卡核心四行（chip+进度行+节数+环比）的内容估高，含行间距。 */
    private const val STATS_CONTENT_CORE_DP = 71

    /** 统计方卡五行（核心四行 + 必修·选修）的内容估高，含行间距。 */
    private const val STATS_CONTENT_CORE_PLUS_NATURE_DP = 95

    /** 默认字体缩放下系统会给 dp 内容额外长出来的高度；大字体超支从这里预留。 */
    private const val STATS_FONT_SCALE_EXTRA_DP = 12


    fun setTextSizeSp(views: RemoteViews, viewId: Int, sizeSp: Float) {
        views.setTextViewTextSize(viewId, TypedValue.COMPLEX_UNIT_SP, sizeSp)
    }

    /**
     * 主课名左侧色条在横向占掉的宽度（dp）：条 3dp + 与课名的间距 6dp。
     *
     * 与各卡布局里 `*_accent` 的 `layout_width` / `layout_marginEnd` 同源
     * （如 `widget_today_compact.xml` 的 `widget_course_name_accent`），
     * 布局里改这两个值必须同步改这里，否则同一列文字又会错开
     * （`HeroAccentGutterLayoutTest` 会盯着这组数字）。
     */
    internal const val HERO_ACCENT_GUTTER_DP = 9

    /**
     * 把「主课名那一行」的色条占位补到同列其它文字上。
     *
     * 色条只存在于主课名行：条亮着时课名被顶开 [HERO_ACCENT_GUTTER_DP]，
     * 而同列的时间/教室行没有这份缩进，读起来就是「时间起止字比课名左出
     * 9dp」（顶部状态胶囊里的文字也在同一条参考线上）。这里按色条是否真的
     * 亮着决定补不补：档位关闭 / 这节课没有颜色时色条被隐藏，课名回到卡片
     * 默认边距，补了反而会错开。
     *
     * `setViewPadding` 收的是**像素**（不是 dp，与 [applyAdaptiveVerticalPadding]
     * 那里直接喂 dp 的口径不同），所以这里用 [dpToPx] 换算。
     */
    internal fun applyHeroTextGutter(
        views: RemoteViews,
        viewId: Int,
        accentBarVisible: Boolean,
        context: Context,
        gutterDp: Int = HERO_ACCENT_GUTTER_DP,
    ) {
        val gutterPx = if (accentBarVisible) dpToPx(context, gutterDp) else 0
        views.setViewPadding(viewId, gutterPx, 0, 0, 0)
    }

    /** dp → px：下发里那些收像素的接口（如 `setViewPadding`）别直接喂 dp。 */
    internal fun dpToPx(context: Context, dp: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp.toFloat(),
            context.resources.displayMetrics,
        ).toInt()

    fun miniListVisibleRows(profile: TodayWidgetSizeProfile): Int {
        return when {
            profile.heightDp >= 190 -> 3
            profile.heightDp >= 150 -> 2
            else -> 1
        }
    }

    /**
     * 迷你列表卡要不要把这门课列进"今天还剩几节"。
     *
     * 原先是 `c.endTime > nowTime`，而 `nowTime` 来自
     * `SimpleDateFormat("HH:mm", Locale.getDefault())`（TodayMiniListWidgetProvider.kt:99-106），
     * 两个问题：
     * 1) 默认 Locale 用阿拉伯-印度数字时（ar 等），格式化出来的是 `١٠:٣٠`
     *    而快照里的 endTime 是 ASCII `10:30`，字典序比较整体失真 ——
     *    全天课程都被判成"已结束"，卡上只剩主角课，而"还有 N 门"仍按真实数显示；
     * 2) 教务适配器下发的钟点可能没补零（`8:00`，见
     *    `test/services/statistics_metric_scope_test.dart:99`），
     *    `'8' > '1'` 让已结束的课继续占位。
     * 改成按"当日分钟数"比较（与 Dart 侧 ClockTime 同一口径），
     * 解析不了的 endTime 一律保留该行 —— 宁可多列一行，也不把用户的课吞掉。
     */
    fun miniListShouldListCourse(endTime: String?, nowMinutes: Int): Boolean {
        val endMinutes = LiveClock.minutesOfDay(endTime) ?: return true
        return endMinutes > nowMinutes
    }

    /**
     * 迷你列表卡的「显示哪几行」与「还剩 N 门」必须同源。
     *
     * 旧实现里 rows 来自按 [miniListShouldListCourse] 过滤后的列表，而剩余数用的是
     * snapshot.visibleTodayCourses.size - rows.size（TodayMiniListWidgetProvider.kt:132）
     * —— 那份是**没过滤**的全天课表（widgetHideCompletedCourses 默认 false，:329）。
     * 于是当天 5 节里 3 节已经上完、maxRows=2 时，卡片显示「+3 门」而实际一门都不剩，
     * 点进去什么也没有。:856-863 那段注释当年正是把这种数字不一致当成旧 bug 的证据，
     * 却只修了行的过滤、没修计数。
     */
    fun miniListLayout(
        courses: List<TodayWidgetCourseInfo>,
        highlighted: TodayWidgetCourseInfo?,
        nowMinutes: Int,
        maxRows: Int,
    ): Pair<List<TodayWidgetCourseInfo>, Int> {
        val ordered = mutableListOf<TodayWidgetCourseInfo>()
        if (highlighted != null) ordered.add(highlighted)
        for (course in courses) {
            if (course.id == highlighted?.id) continue
            if (miniListShouldListCourse(course.endTime, nowMinutes)) {
                ordered.add(course)
            }
        }
        val rows = ordered.take(maxRows)
        return rows to (ordered.size - rows.size).coerceAtLeast(0)
    }

    fun mediumVisibleRows(profile: TodayWidgetSizeProfile): Int {
        return when {
            profile.heightDp >= 250 -> 3
            profile.heightDp >= 210 -> 2
            else -> 1
        }
    }

    fun largeVisibleRows(profile: TodayWidgetSizeProfile): Int {
        return when {
            profile.heightDp >= 360 -> 5
            profile.heightDp >= 300 -> 4
            else -> 3
        }
    }

    fun backgroundRes(style: String, cornerRadius: Int): Int {
        val radius = normalizedCornerRadius(cornerRadius)
        return when (style) {
            "glass" -> glassBackgroundRes(radius)
            "gradient" -> gradientBackgroundRes(radius)
            else -> solidBackgroundRes(radius)
        }
    }

    /**
     * 小组件渲染用的「系统当下深浅档」，**不能**读 `context.resources.configuration`。
     *
     * 进程自己的配置要等 `ACTION_CONFIGURATION_CHANGED` 真正派发给本进程才会更新；
     * MIUI/HyperOS 在后台保活下可能长期不派发，于是系统已换档、进程档还停在旧档。
     * 卡片底色由桌面按系统当下档解析（drawable-night），字色若按进程旧档现算，
     * 就会出现「深底深字 / 浅底浅字」，直到打开 App 让进程配置追上才恢复。
     * `UiModeManager.getNightMode` 反映系统设置里**当下**的档，不走进程本地配置缓存。
     * 定时切换（AUTO/CUSTOM）时系统档随时间变化，这里退回进程配置做兜底——
     * 手动切深浅（用户主诉场景）恒为 YES/NO，直读即可，不受进程配置过期影响。
     *
     * 2026-10-14 补 CUSTOM 档：Android 11+ 的「定时/自定义时段」报
     * [UiModeManager.MODE_NIGHT_CUSTOM]，原先只对 AUTO 回落，CUSTOM 落进
     * `else -> configured`，`isDarkMode` 恒 false → 夜间字色取浅色档、
     * 底色仍由桌面按夜间资源取深色，深底深字。
     */
    fun isDarkMode(context: Context): Boolean = WidgetPreviewSession.nightModeOverride
        ?: (currentSystemNightMode(context) == UiModeManager.MODE_NIGHT_YES)

    private fun currentSystemNightMode(context: Context): Int {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val configured = uiModeManager?.nightMode
            ?: UiModeManager.MODE_NIGHT_AUTO
        return when (configured) {
            // 跟时间走的档：日落日出（AUTO）与自定义时段（CUSTOM，Android 11+）。
            // 系统档本身不告诉用户"此刻亮不亮"，回落到进程配置的当下档。
            UiModeManager.MODE_NIGHT_AUTO,
            UiModeManager.MODE_NIGHT_CUSTOM,
            -> if (isNightNow(context)) {
                UiModeManager.MODE_NIGHT_YES
            } else {
                UiModeManager.MODE_NIGHT_NO
            }
            else -> configured
        }
    }

    private fun isNightNow(context: Context): Boolean {
        val uiMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return uiMode == Configuration.UI_MODE_NIGHT_YES
    }

    fun primaryTextColor(style: String, context: Context? = null): Int {
        if (style == "gradient") return Color.WHITE
        if (context != null && isDarkMode(context)) return Color.parseColor("#E2E8F0")
        return Color.parseColor("#0F172A")
    }

    fun secondaryTextColor(style: String, context: Context? = null): Int {
        if (style == "gradient") return Color.parseColor("#DDE7FF")
        if (context != null && isDarkMode(context)) return Color.parseColor("#94A3B8")
        return Color.parseColor("#64748B")
    }

    /**
     * 状态芯片文字色：按芯片底色联动，与 [statusBackgroundRes] 共用 [isStrongChipState]
     * 这一份状态事实来源。
     *
     * - gradient 风格（日夜同底）：夜间无独立资源、回落 [R.drawable.widget_today_bg_gradient_r16]
     *   亮色青→蓝渐变，白色半透明芯片（#55FFFFFF / #40FFFFFF）日夜一致，
     *   故文字统一深色 #0F172A，对比度 strong 6.2:1、dim 5.3:1（WCAG AA ≥4.5 达标）；
     * - 深色模式（非 gradient）：夜间芯片 #FF2C4A73 / #FF324561，统一近白 #E2E8F0，
     *   对比度 ≥7:1；
     * - 浅色模式（非 gradient）：strong 芯片浅蓝底 #E0EAFF 用品牌蓝 #1D4ED8（5.5:1），
     *   dim 芯片浅灰底 #EEF2F7 用深灰 #334155（9.2:1）。
     *
     * 此前各 Provider 直接复用 secondaryTextColor——浅色模式下「浅底+灰字」
     * 对比度不足，深色模式下「深蓝底+灰字」几乎不可读。
     * [state] 决定浅色模式 strong/dim 芯片的文字分档，与背景资源保持一致。
     */
    fun statusChipTextColor(state: String, style: String, context: Context? = null): Int {
        return chipTextColor(isStrongChipState(state), style, context)
    }

    /**
     * 芯片文字色的唯一事实来源：[statusChipTextColor] 按状态分档，[inkFallback] 按角色分档，
     * 两处都走这里，避免「背景用 strong 档、文字按 dim 档」这种分档漂移。
     */
    fun chipTextColor(strong: Boolean, style: String, context: Context? = null): Int {
        return when {
            style == "gradient" -> Color.parseColor("#0F172A")
            context != null && isDarkMode(context) -> Color.parseColor("#E2E8F0")
            !strong -> Color.parseColor("#334155")
            else -> Color.parseColor("#1D4ED8")
        }
    }

    /**
     * [WidgetInk] 在「不能走主题属性」那条路上的回落值（渐变风格 / Android 12 以下）。
     *
     * 必须与 `values/colors.xml` 与 `values-night/colors.xml` 里的四个 `widget_ink_*` 同值：
     * 那四个是宿主解析属性时用的，这里是 App 渲染时算的，两条路在不同机型/API 上生效。
     * 只改一边就会出现「同一个角色在两台设备上不是一个颜色」。
     */
    fun inkFallback(role: WidgetInk, style: String, context: Context? = null): Int {
        return when (role) {
            WidgetInk.PRIMARY -> primaryTextColor(style, context)
            WidgetInk.SECONDARY -> secondaryTextColor(style, context)
            WidgetInk.CHIP_STRONG -> chipTextColor(strong = true, style, context)
            WidgetInk.CHIP_DIM -> chipTextColor(strong = false, style, context)
        }
    }

    /**
     * strong 芯片状态集合：[statusBackgroundRes] 的 strong 分支与
     * [statusChipTextColor] 的文字分档共用此判断，保证背景/文字联动只有一份事实来源。
     */
    fun isStrongChipState(state: String): Boolean {
        return state == "ongoing" || state == "upcoming" || state == "holiday"
    }


    /**
     * 课程色贯穿的两件产物：色条颜色与文字颜色。
     *
     * 档位关闭（[WidgetCourseAccentMode.OFF]）时两者都返回 null，provider 直接
     * 沿用原有中性色 → 与加色之前的观感逐像素一致；[WidgetCourseAccentMode.BAR]
     * 只给色条、字回落中性色。
     */
    internal fun accentBar(
        snapshot: TodayWidgetSnapshotInfo?,
        course: TodayWidgetCourseInfo?,
        style: String,
        context: Context,
    ): Int? {
        if (snapshot == null) return null
        if (!snapshot.courseAccentMode.showsBar) return null
        val hex = course?.colorHex ?: return null
        if (hex.isBlank()) return null
        return CourseWidgetAccent.accentBarArgb(
            colorHex = hex,
            backgroundStyle = style,
            darkMode = isDarkMode(context),
        )
    }

    internal fun accentText(
        snapshot: TodayWidgetSnapshotInfo?,
        course: TodayWidgetCourseInfo?,
        style: String,
        context: Context,
    ): Int? {
        if (snapshot == null) return null
        if (!snapshot.courseAccentMode.showsText) return null
        val hex = course?.colorHex ?: return null
        if (hex.isBlank()) return null
        return CourseWidgetAccent.accentTextArgb(
            colorHex = hex,
            backgroundStyle = style,
            darkMode = isDarkMode(context),
        )
    }

    /**
     * 上色或隐藏课程色条：无课程色 / 档位关闭时隐藏，避免残留一根灰条。
     *
     * [barId] 指向的必须是 TextView（六个今日卡型的色条视图都是 TextView，里面是
     * 3dp 宽居中裁出的整块字符「███」）。颜色同时下发**文字色**与**背景色**两条
     * 通道：
     * - 文字色：与课程名同一条通道，实测在 MIUI/HyperOS 上每次重渲染都会刷新；
     * - 背景色：多数 ROM 上的常规做法，但在 MIUI/HyperOS 上实测**日常的原地重渲染里
     *   不生效**——色条会一直停在上一次渲染的颜色上（用户看到的「字是绿的、色条是红的」
     *   就是这么来的：课程名的字色刷新了，色条没跟着刷新；只有视图重新 inflate 时，
     *   色条才会再拿到一次当时的新颜色）。
     *
     * 两条通道发的是同一个颜色，谁生效都不冲突：文字色生效就是实心字符竖条，背景色
     * 生效就是同色实心块。写成 LinearLayout + 只发背景色会在部分 ROM 上退化成
     * 「永远不刷新的旧颜色」。
     *
     * 布局里色条字符的 `android:textColor` 是 transparent：万一某个 ROM 只认背景色
     * 通道，条就退化成一块纯色（而不是黑字压在色块上）；两个通道都失效时条不可见，
     * 不会留下错色。
     */
    internal fun applyAccentBar(
        views: RemoteViews,
        barId: Int,
        color: Int?,
    ) {
        if (color == null) {
            views.setViewVisibility(barId, View.GONE)
            return
        }
        views.setViewVisibility(barId, View.VISIBLE)
        views.setTextColor(barId, color)
        views.setInt(barId, "setBackgroundColor", color)
    }

    fun statusText(context: Context, state: String): String {
        return when (state) {
            "ongoing" -> context.getString(R.string.widget_status_ongoing)
            "upcoming" -> context.getString(R.string.widget_status_upcoming)
            "completed" -> context.getString(R.string.widget_status_completed)
            "holiday" -> context.getString(R.string.widget_status_holiday)
            else -> context.getString(R.string.widget_status_no_course)
        }
    }

    /**
     * Course [state] alone can be "completed" while an exam is still in progress.
     * When the next exam is live, elevate chrome to exam-first so chips don't say "今日已结束".
     */
    enum class ExamWidgetPhase {
        NONE,
        FUTURE_DAYS,
        TODAY_BEFORE,
        ONGOING,
        ENDED_TODAY,
    }

    fun resolveExamPhase(
        snapshot: TodayWidgetSnapshotInfo,
        nowMillis: Long = System.currentTimeMillis(),
    ): ExamWidgetPhase {
        if (snapshot.nextExamName.isNullOrBlank()) {
            return ExamWidgetPhase.NONE
        }
        val daysUntil = snapshot.nextExamDaysUntil ?: return ExamWidgetPhase.NONE
        if (daysUntil < 0) {
            return ExamWidgetPhase.NONE
        }
        if (daysUntil > 0) {
            return ExamWidgetPhase.FUTURE_DAYS
        }

        val startMillis = snapshot.nextExamStartTime
            ?.takeIf { it.isNotBlank() }
            ?.let { buildCourseDateTimeMillis(nowMillis, it) }
        val endMillis = snapshot.nextExamEndTime
            ?.takeIf { it.isNotBlank() }
            ?.let { buildCourseDateTimeMillis(nowMillis, it) }

        return when {
            startMillis != null && endMillis != null &&
                nowMillis >= startMillis && nowMillis < endMillis -> ExamWidgetPhase.ONGOING
            endMillis != null && nowMillis >= endMillis -> ExamWidgetPhase.ENDED_TODAY
            startMillis != null && nowMillis < startMillis -> ExamWidgetPhase.TODAY_BEFORE
            // Missing end time but already past start: treat as ongoing until day rolls.
            startMillis != null && nowMillis >= startMillis -> ExamWidgetPhase.ONGOING
            else -> ExamWidgetPhase.TODAY_BEFORE
        }
    }

    fun isExamOngoing(
        snapshot: TodayWidgetSnapshotInfo,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean = resolveExamPhase(snapshot, nowMillis) == ExamWidgetPhase.ONGOING

    fun examDisplayName(snapshot: TodayWidgetSnapshotInfo): String? {
        return snapshot.nextExamName?.takeIf { it.isNotBlank() }
    }

    fun examOngoingMetaText(
        context: Context,
        snapshot: TodayWidgetSnapshotInfo,
    ): String {
        val endTimeText = snapshot.nextExamEndTime.orEmpty()
        val rawLocation = snapshot.nextExamLocation.orEmpty()
        val location = if (rawLocation.isNotBlank() && !rawLocation.equals("null", ignoreCase = true)) {
            " · $rawLocation"
        } else {
            ""
        }
        return if (endTimeText.isNotBlank()) {
            context.getString(R.string.widget_exam_until, endTimeText) + location
        } else {
            context.getString(R.string.widget_status_exam_ongoing) + location
        }
    }

    /** Status chip / label text, exam-first when an exam is in progress. */
    fun displayStatusText(
        context: Context,
        snapshot: TodayWidgetSnapshotInfo,
        nowMillis: Long = System.currentTimeMillis(),
    ): String {
        if (isExamOngoing(snapshot, nowMillis)) {
            return context.getString(R.string.widget_status_exam_ongoing)
        }
        if (isShowingTomorrowCourses(snapshot, nowMillis)) {
            return context.getString(R.string.widget_tomorrow_courses)
        }
        if (isDayOff(snapshot)) {
            return dayOffStatusText(context, snapshot)
        }
        return statusText(context, snapshot.state)
    }

    /** Chip visual state; map live exam to "ongoing" styling. */
    fun displayStatusState(
        snapshot: TodayWidgetSnapshotInfo,
        nowMillis: Long = System.currentTimeMillis(),
    ): String {
        if (isExamOngoing(snapshot, nowMillis)) {
            return "ongoing"
        }
        // 周末两档复用放假态的强调底色 / 胶囊配色：这个值只驱动样式（
        // statusBackgroundRes / chipInkRole），不参与任何逻辑判断。
        if (snapshot.state == "holiday" || snapshot.weekendMood != WidgetWeekendMood.NONE) {
            return "holiday"
        }
        return snapshot.state
    }

    /**
     * 「明天课程」这份数据要不要算进快照。
     *
     * 与下面的展示门禁 `isShowingTomorrowCourses` 是**两条**规则：那条决定卡片整体
     * 切到明天（只在今天上完/今天没课时成立），这条只决定快照里带不带明天的列表。
     * 分开是因为长条高卡 `TodayStripWidgetProvider.kt:227-230` 在"今天还在上课"时
     * 也要读这份数据放"明日首课预告"。
     */
    private val tomorrowCourseDataStates = setOf(
        "completed",
        "no_course",
        // 修 2026-10-06：长条高卡（`TodayStripWidgetProvider.kt:227-230`）在"今天还在
        // 上课"时也要放明日首课预告，而原先这条门禁与展示门禁是同一条，这两个状态
        // 下 `tomorrowCourses` 恒为空 → 那一行永远空白。
        "ongoing",
        "upcoming",
    )

    internal fun shouldBuildTomorrowCourses(
        state: String,
        isHoliday: Boolean,
        settingEnabled: Boolean,
    ): Boolean = state in tomorrowCourseDataStates && !isHoliday && settingEnabled

    /** Returns true when today is done or has no courses AND tomorrow has courses to show. */
    fun isShowingTomorrowCourses(
        snapshot: TodayWidgetSnapshotInfo,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        // Don't demote a live exam in favor of tomorrow's course preview.
        if (isExamOngoing(snapshot, nowMillis)) {
            return false
        }
        // 周末文案优先于「明日课程」预告：切到明天会把整屏换成明天的列表，
        // 周末没课的那张卡应该说的是「周末愉快」，不是「明天 3 节课」。
        // 规则必须落在这里——它是唯一正源（有架构测试盯着 provider 不许内联）。
        if (snapshot.weekendMood != WidgetWeekendMood.NONE) {
            return false
        }
        return (snapshot.state == "completed" || snapshot.state == "no_course")
            && snapshot.tomorrowCourses.isNotEmpty()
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

    /**
     * 「休息 / 放假」的统一谓词：假期态与周末两档共用同一套空态样式与文案。
     *
     * 原生侧原先散着二十余处 `state == "holiday"` 字面量比较；换成这个谓词后，
     * 新增休息态只要改这里一处，六张卡片自动跟着走。
     */
    enum class DayOffKind { NONE, HOLIDAY, WEEKEND, WEEKEND_AHEAD }

    fun dayOffKind(snapshot: TodayWidgetSnapshotInfo?): DayOffKind {
        if (snapshot == null) {
            return DayOffKind.NONE
        }
        if (snapshot.state == "holiday") {
            return DayOffKind.HOLIDAY
        }
        return when (snapshot.weekendMood) {
            WidgetWeekendMood.REST -> DayOffKind.WEEKEND
            WidgetWeekendMood.AHEAD -> DayOffKind.WEEKEND_AHEAD
            WidgetWeekendMood.NONE -> DayOffKind.NONE
        }
    }

    /** 今天整体切到「没课」的空态（假期 / 周末 / 即将周末）。 */
    fun isDayOff(snapshot: TodayWidgetSnapshotInfo?): Boolean =
        dayOffKind(snapshot) != DayOffKind.NONE

    /** 休息态胶囊文案：今日假期 / 周末 / 即将周末。 */
    fun dayOffStatusText(context: Context, snapshot: TodayWidgetSnapshotInfo): String {
        return when (dayOffKind(snapshot)) {
            DayOffKind.HOLIDAY -> context.getString(R.string.widget_status_holiday)
            DayOffKind.WEEKEND -> context.getString(R.string.widget_status_weekend)
            DayOffKind.WEEKEND_AHEAD -> context.getString(R.string.widget_status_weekend_ahead)
            DayOffKind.NONE -> statusText(context, snapshot.state)
        }
    }

    /** 休息态大字：假期名 / 周末愉快 / 周末要开始了。 */
    fun dayOffHeadline(context: Context, snapshot: TodayWidgetSnapshotInfo): String {
        return when (dayOffKind(snapshot)) {
            DayOffKind.HOLIDAY ->
                snapshot.holidayName ?: context.getString(R.string.widget_on_holiday)
            DayOffKind.WEEKEND -> context.getString(R.string.widget_weekend_headline)
            DayOffKind.WEEKEND_AHEAD -> context.getString(R.string.widget_weekend_ahead_headline)
            DayOffKind.NONE -> heroCourseName(context, snapshot)
        }
    }

    /** 休息态副文案：好好休息 / 明天就是周末了。 */
    fun dayOffSubline(context: Context, snapshot: TodayWidgetSnapshotInfo): String {
        return when (dayOffKind(snapshot)) {
            DayOffKind.WEEKEND_AHEAD -> context.getString(R.string.widget_weekend_ahead_meta)
            else -> context.getString(R.string.widget_rest_well)
        }
    }

    fun headingText(
        context: Context,
        snapshot: TodayWidgetSnapshotInfo,
        nowMillis: Long = System.currentTimeMillis(),
    ): String {
        if (isExamOngoing(snapshot, nowMillis)) {
            return context.getString(R.string.widget_status_exam_ongoing)
        }
        // 大卡的胶囊与其它卡型的胶囊必须同一句文案，否则同一时刻两张卡对不上。
        if (isDayOff(snapshot)) {
            return dayOffStatusText(context, snapshot)
        }
        return if (isShowingTomorrowCourses(snapshot, nowMillis)) {
            context.getString(R.string.widget_tomorrow_courses)
        } else {
            context.getString(R.string.widget_today_courses)
        }
    }

    fun statusBackgroundRes(state: String, style: String): Int {
        val strong = isStrongChipState(state)
        return when {
            strong && style == "gradient" -> R.drawable.widget_status_chip_light
            strong -> R.drawable.widget_status_chip_strong
            style == "gradient" -> R.drawable.widget_status_chip_dim_light
            else -> R.drawable.widget_status_chip_dim
        }
    }

    fun heroCourseName(context: Context, snapshot: TodayWidgetSnapshotInfo): String {
        if (isDayOff(snapshot)) {
            return dayOffHeadline(context, snapshot)
        }
        return when {
            snapshot.highlightedCourse != null -> snapshot.highlightedCourse.name
            isShowingTomorrowCourses(snapshot) ->
                snapshot.tomorrowCourses.first().name
            snapshot.state == "completed" -> context.getString(R.string.widget_today_ended)
            else -> context.getString(R.string.widget_no_courses_today)
        }
    }

    fun heroTimeText(context: Context, snapshot: TodayWidgetSnapshotInfo): String {
        if (isDayOff(snapshot)) {
            return dayOffSubline(context, snapshot)
        }
        val highlighted = snapshot.highlightedCourse
        return when {
            highlighted != null &&
                highlighted.startTime.isNotBlank() &&
                highlighted.endTime.isNotBlank() -> {
                "${highlighted.startTime} - ${highlighted.endTime}"
            }
            isShowingTomorrowCourses(snapshot) -> {
                val first = snapshot.tomorrowCourses.first()
                "${first.startTime} - ${first.endTime}"
            }
            snapshot.state == "completed" -> context.getString(R.string.widget_no_more_courses)
            else -> context.getString(R.string.widget_take_a_break)
        }
    }

    fun heroMetaText(context: Context, snapshot: TodayWidgetSnapshotInfo): String {
        if (snapshot.state == "holiday") {
            return context.getString(R.string.widget_week_number, snapshot.currentWeek)
        }
        if (isShowingTomorrowCourses(snapshot)) {
            val first = snapshot.tomorrowCourses.first()
            return if (snapshot.showLocation && first.location.isNotBlank()) {
                first.location
            } else {
                context.getString(R.string.widget_week_number, snapshot.tomorrowWeek)
            }
        }
        val highlighted = snapshot.highlightedCourse
        return when {
            !snapshot.showLocation -> context.getString(R.string.widget_week_number, snapshot.currentWeek)
            highlighted != null && highlighted.location.isNotBlank() -> highlighted.location
            snapshot.totalTodayCourseCount > 0 ->
                context.getString(
                    R.string.widget_week_with_count,
                    snapshot.currentWeek,
                    snapshot.totalTodayCourseCount,
                )
            else -> context.getString(R.string.widget_week_number, snapshot.currentWeek)
        }
    }

    fun compactMetaText(context: Context, snapshot: TodayWidgetSnapshotInfo): String {
        if (isDayOff(snapshot)) {
            return dayOffSubline(context, snapshot)
        }
        val highlighted = snapshot.highlightedCourse
        return when {
            highlighted == null -> heroTimeText(context, snapshot)
            snapshot.showLocation && highlighted.location.isNotBlank() ->
                "${heroTimeText(context, snapshot)}\n${highlighted.location}"
            else -> heroTimeText(context, snapshot)
        }
    }

    fun countdownText(
        context: Context,
        snapshot: TodayWidgetSnapshotInfo,
        nowMillis: Long = System.currentTimeMillis(),
    ): String? {
        if (!snapshot.showCountdown) return null
        val course = snapshot.highlightedCourse ?: return null
        val style = snapshot.countdownTextStyle
        return when (snapshot.state) {
            "ongoing" -> {
                val endMillis = buildCourseDateTimeMillis(nowMillis, course.endTime) ?: return null
                val durationMillis = endMillis - nowMillis
                if (durationMillis <= 0) return null
                context.getString(
                    R.string.widget_countdown_until_end,
                    formatCountdownWithLocalizedUnits(context, durationMillis, style),
                )
            }
            "upcoming" -> {
                val startMillis = buildCourseDateTimeMillis(nowMillis, course.startTime) ?: return null
                val durationMillis = startMillis - nowMillis
                if (durationMillis <= 0) return null
                context.getString(
                    R.string.widget_countdown_until_start,
                    formatCountdownWithLocalizedUnits(context, durationMillis, style),
                )
            }
            else -> null
        }
    }

    fun examCountdownText(
        context: Context,
        snapshot: TodayWidgetSnapshotInfo,
        nowMillis: Long = System.currentTimeMillis(),
    ): String? {
        val name = snapshot.nextExamName?.takeIf { it.isNotBlank() } ?: return null
        val phase = resolveExamPhase(snapshot, nowMillis)
        if (phase == ExamWidgetPhase.NONE || phase == ExamWidgetPhase.ENDED_TODAY) {
            return null
        }

        val timeRange = if (!snapshot.nextExamStartTime.isNullOrBlank() && !snapshot.nextExamEndTime.isNullOrBlank()) {
            " ${snapshot.nextExamStartTime}-${snapshot.nextExamEndTime}"
        } else if (!snapshot.nextExamStartTime.isNullOrBlank()) {
            " ${snapshot.nextExamStartTime}"
        } else {
            ""
        }
        val rawLocation = snapshot.nextExamLocation.orEmpty()
        val location = if (rawLocation.isNotBlank() && !rawLocation.equals("null", ignoreCase = true)) {
            " $rawLocation"
        } else {
            ""
        }

        return when (phase) {
            ExamWidgetPhase.FUTURE_DAYS -> {
                val daysUntil = snapshot.nextExamDaysUntil ?: return null
                context.getString(
                    R.string.widget_exam_countdown,
                    name,
                    daysUntil,
                    timeRange,
                    location,
                )
            }
            ExamWidgetPhase.ONGOING -> {
                val endTimeText = snapshot.nextExamEndTime.orEmpty()
                context.getString(
                    R.string.widget_exam_ongoing,
                    name,
                    endTimeText,
                    location,
                )
            }
            ExamWidgetPhase.TODAY_BEFORE -> {
                context.getString(R.string.widget_exam_today, name, timeRange, location)
            }
            ExamWidgetPhase.NONE, ExamWidgetPhase.ENDED_TODAY -> null
        }
    }

    fun rightInfoText(context: Context, snapshot: TodayWidgetSnapshotInfo): String {
        val cal = Calendar.getInstance()
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val dayNames = arrayOf(
            context.getString(R.string.widget_day_sun),
            context.getString(R.string.widget_day_mon),
            context.getString(R.string.widget_day_tue),
            context.getString(R.string.widget_day_wed),
            context.getString(R.string.widget_day_thu),
            context.getString(R.string.widget_day_fri),
            context.getString(R.string.widget_day_sat),
        )
        val dow = dayNames[cal.get(Calendar.DAY_OF_WEEK) - 1]
        val datePart = "${month}/${day} $dow"

        val isShowingTomorrow = isShowingTomorrowCourses(snapshot)
        val week = if (isShowingTomorrow) snapshot.tomorrowWeek else snapshot.currentWeek

        return when {
            snapshot.state == "holiday" ->
                context.getString(R.string.widget_week_holiday, week)
            isShowingTomorrow ->
                context.getString(R.string.widget_week_tomorrow_count, week, snapshot.tomorrowCourses.size)
            snapshot.totalTodayCourseCount == 0 ->
                context.getString(R.string.widget_week_date, week, datePart)
            snapshot.state == "completed" ->
                context.getString(R.string.widget_week_date, week, datePart)
            else ->
                context.getString(
                    R.string.widget_week_date_count,
                    week,
                    datePart,
                    snapshot.totalTodayCourseCount,
                )
        }
    }

    fun footerText(context: Context, snapshot: TodayWidgetSnapshotInfo): String {
        return when {
            snapshot.state == "holiday" ->
                context.getString(
                    R.string.widget_footer_holiday,
                    snapshot.profileName,
                    snapshot.holidayName ?: context.getString(R.string.widget_on_holiday),
                )
            isShowingTomorrowCourses(snapshot) ->
                context.getString(
                    R.string.widget_footer_tomorrow,
                    snapshot.profileName,
                    snapshot.tomorrowCourses.size,
                )
            snapshot.totalTodayCourseCount > 0 ->
                context.getString(
                    R.string.widget_footer_today,
                    snapshot.profileName,
                    snapshot.totalTodayCourseCount,
                )
            else ->
                context.getString(
                    R.string.widget_footer_week,
                    snapshot.profileName,
                    snapshot.currentWeek,
                )
        }
    }

    fun secondaryCourses(snapshot: TodayWidgetSnapshotInfo, limit: Int): List<TodayWidgetCourseInfo> {
        if (isShowingTomorrowCourses(snapshot)) {
            // 明日课程：第一个作为 hero，其余作为 secondary
            return snapshot.tomorrowCourses.drop(1).take(limit)
        }
        val highlightedId = snapshot.highlightedCourse?.id
        val courses = if (highlightedId == null) {
            snapshot.visibleTodayCourses
        } else {
            snapshot.visibleTodayCourses.filterNot { it.id == highlightedId }
        }
        return courses.take(limit)
    }

    /**
     * 卡片点击的启动 Intent：目标由 [NotificationLaunchTarget] 解析（正式包 / dev / perf
     * 落到 Compose 壳，itest 落到 Flutter 宿主），并携带 appWidgetId。
     *
     * Flutter 宿主收到这两个 extra 后按卡片的绑定档案分流（切普通课表 / 开情侣覆盖层 /
     * 未绑定=普通打开）；**Compose 壳当前不读这组 extra**，只按默认主屏打开
     *（周视图或月视图，见 [NotificationLaunchTarget] 的落点说明）。extras 保留原协议，
     * 不因目标切换而丢失——itest 变体仍按原行为分流。
     *
     * requestCode 恒等于 appWidgetId：它跨全部卡型全局唯一，可避免不同卡型
     * 间 requestCode 撞车导致 PendingIntent 被 extras 互相覆盖。
     */
    fun buildLaunchPendingIntent(context: Context, appWidgetId: Int): PendingIntent {
        val intent = NotificationLaunchTarget.intent(context).apply {
            putExtra(EXTRA_WIDGET_LAUNCH, true)
            putExtra(EXTRA_WIDGET_LAUNCH_APP_WIDGET_ID, appWidgetId)
        }
        return PendingIntent.getActivity(
            context,
            appWidgetId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun parseSnapshot(context: Context, json: JSONObject): TodayWidgetSnapshotInfo {
        val allCourses = parseCourses(json.optJSONArray("todayCourses"))
        val visibleCourses = json.optJSONArray("visibleTodayCourses")?.let(::parseCourses)
            ?: allCourses
        return TodayWidgetSnapshotInfo(
            profileName = json.optString("profileName", context.getString(R.string.widget_app_name)),
            currentWeek = json.optInt("currentWeek", 1),
            state = json.optString("state", "no_course"),
            backgroundStyle = json.optString("backgroundStyle", "solid"),
            courseAccentMode = WidgetCourseAccentMode.fromValue(
                json.optString("courseAccentMode"),
            ),
            showLocation = json.optBoolean("showLocation", true),
            showCountdown = json.optBoolean("showCountdown", true),
            countdownTextStyle = json.optString("countdownTextStyle", "smart"),
            hideCompletedCourses = json.optBoolean("hideCompletedCourses", false),
            heightAdjustment = json.optDouble(
                "heightAdjustment",
                DEFAULT_HEIGHT_ADJUSTMENT_DP.toDouble(),
            ),
            cornerRadius = json.optDouble(
                "cornerRadius",
                DEFAULT_CORNER_RADIUS_DP.toDouble(),
            ),
            totalTodayCourseCount = json.optInt(
                "totalTodayCourseCount",
                allCourses.size
            ),
            todayCourses = allCourses,
            visibleTodayCourses = visibleCourses,
            highlightedCourse = json.optJSONObject("highlightedCourse")?.let(::parseCourse),
            nextCourse = json.optJSONObject("nextCourse")?.let(::parseCourse),
            nextExamName = sanitizeNullableField(json.optString("nextExamName")),
            nextExamDate = sanitizeNullableField(json.optString("nextExamDate")),
            nextExamDaysUntil = json.optInt("nextExamDaysUntil", -1).takeIf { it >= 0 },
            nextExamLocation = sanitizeNullableField(json.optString("nextExamLocation")),
            nextExamStartTime = sanitizeNullableField(json.optString("nextExamStartTime")),
            nextExamEndTime = sanitizeNullableField(json.optString("nextExamEndTime")),
            holidayName = widgetLocalizeHolidayName(
                context,
                sanitizeNullableField(json.optString("holidayName")),
            ),
            tomorrowCourses = json.optJSONArray("tomorrowCourses")?.let(::parseCourses) ?: emptyList(),
            tomorrowWeek = json.optInt("tomorrowWeek", json.optInt("currentWeek", 1)),
            tomorrowDayOfWeek = json.optInt("tomorrowDayOfWeek", 0),
            // Flutter 2026-10 起的快照才带这个键；老快照 / 老版本 App 一律回落 NONE。
            weekendMood = WidgetWeekendMood.fromValue(
                json.optString("weekendMood", WidgetWeekendMood.NONE.value),
            ),
        )
    }

    private fun parseCourses(json: JSONArray?): List<TodayWidgetCourseInfo> {
        if (json == null) {
            return emptyList()
        }
        return buildList {
            for (index in 0 until json.length()) {
                val item = json.optJSONObject(index) ?: continue
                add(parseCourse(item))
            }
        }
    }

    private fun parseCourse(json: JSONObject): TodayWidgetCourseInfo {
        return TodayWidgetCourseInfo(
            id = json.optString("id"),
            name = json.optString("name"),
            shortName = json.optString("shortName").takeIf { it.isNotBlank() },
            location = json.optString("location"),
            startTime = json.optString("startTime"),
            endTime = json.optString("endTime"),
            colorHex = sanitizeColorField(json.optString("color")),
        )
    }

    /**
     * 课程色字段归一：只接受 #RRGGBB / RRGGBB，其余（空、"null"、长度不符）
     * 一律空串。渲染侧约定空串 = 无课程色，色条不画、文字回落中性色，
     * 老快照与第三方数据源缺色时天然安全。
     */
    internal fun sanitizeColorField(value: String?): String {
        val raw = value?.trim().orEmpty()
        if (raw.isEmpty() || raw.equals("null", ignoreCase = true)) return ""
        val hex = if (raw.startsWith("#")) raw.substring(1) else raw
        if (hex.length != 6) return ""
        return try {
            Integer.parseInt(hex, 16)
            "#${hex.uppercase()}"
        } catch (_: NumberFormatException) {
            ""
        }
    }

    /**
     * 读取活动档案的原始 JSON 字符串（仍处于 JSONArray 包裹结构内，未解析）。
     * 供 StatsWidgetSupport 做同轮刷新缓存——key 用原始字符串，解析与否由调用方决定。
     */
    fun readActiveProfileRawJson(context: Context): String? {
        val flutterPrefs = context.getSharedPreferences(FLUTTER_PREFS_NAME, Context.MODE_PRIVATE)
        val activeProfileId = flutterPrefs.getString(KEY_ACTIVE_PROFILE_ID, null)
        val profiles = cachedProfiles(context) ?: return null
        if (profiles.isEmpty()) return null
        val active = profiles.firstOrNull { !activeProfileId.isNullOrBlank() && it.id == activeProfileId }
        return (active ?: profiles.first()).raw
    }

    /**
     * 活动档案的 `JSONObject`：**每次现解析一份新对象**，不与缓存或其它卡片共享。
     *
     * 这是 M4 修正后的形状：缓存只存不可变字符串，谁要 JSON 谁自己解析——
     * 拿到之后即使 `put` 也不会污染下一张卡。
     */
    fun readActiveProfileJson(context: Context): JSONObject? {
        val raw = readActiveProfileRawJson(context) ?: return null
        return try {
            widgetProfile(context, raw)
        } catch (_: Exception) {
            null
        }
    }

    /** 按 id 找任意课表（含 TA 课表）；找不到 = 课表已被删除/解绑。返回新建对象，不共享。 */
    fun readProfileJsonById(context: Context, profileId: String): JSONObject? {
        if (profileId.isBlank()) return null
        val profiles = cachedProfiles(context) ?: return null
        val entry = profiles.firstOrNull { it.id == profileId } ?: return null
        return try {
            widgetProfile(context, entry.raw)
        } catch (_: Exception) {
            null
        }
    }

    internal fun widgetProfile(context: Context, raw: String): JSONObject {
        val json = JSONObject(raw)
        if (!json.has("dayMoves")) return json
        val profile = TimetableProfile.fromJsonString(raw)
        val store = TimetableStore(PrefsKeyValueStore(context))
        val courses = DayMoveSchedule(
            profile.courses, profile.settings, profile.dayMoves, store.loadTimeSchemes().schemes,
            store.loadScheduleDateRules(), store.loadLocationTimeGroups(),
        ).resolve()
        val dates = JSONObject()
        for (course in courses) {
            val move = course.dayMove ?: continue
            dates.put(move.to.toString(), true)
        }
        json.put("dayMoveDates", dates)
        json.put("courses", JSONArray(MiniJson.encode(courses.map { it.toJson() })))
        return json
    }

    /**
     * 缓存里的课表档案列表（**一次刷新内只解析一次**，[profilesCache]）。
     *
     * 缓存按源文本比对，课表被写/换档后文本必变 ⇒ 自动重新解析；
     * 解析失败返回 null，与改造前「坏 JSON 当作无档案」的行为一致。
     */
    private fun cachedProfiles(context: Context): List<CachedProfile>? {
        val flutterPrefs = context.getSharedPreferences(FLUTTER_PREFS_NAME, Context.MODE_PRIVATE)
        val payload = flutterPrefs.getString(KEY_TIMETABLE_PROFILES, null) ?: return null
        return profilesCache.get(payload)
    }

    /**
     * Load holiday entries for [calendar]'s year (and next year near year-end)
     * from Flutter SharedPreferences, matching [HolidayService] cache keys.
     */
    private fun loadHolidayEntriesForDate(
        context: Context,
        calendar: Calendar,
    ): List<WidgetHolidayEntry> {
        val flutterPrefs = context.getSharedPreferences(FLUTTER_PREFS_NAME, Context.MODE_PRIVATE)
        val year = calendar.get(Calendar.YEAR)
        val years = buildList {
            add(year)
            // Semester / custom ranges near Dec 31 or Jan 1 may need adjacent year's cache.
            if (calendar.get(Calendar.MONTH) >= Calendar.NOVEMBER) {
                add(year + 1)
            } else if (calendar.get(Calendar.MONTH) == Calendar.JANUARY) {
                add(year - 1)
            }
        }
        val entries = mutableListOf<WidgetHolidayEntry>()
        for (targetYear in years) {
            entries += widgetParseHolidayEntriesFromHolidayDataJson(
                flutterPrefs.getString("$KEY_HOLIDAY_DATA_PREFIX$targetYear", null),
            )
        }
        entries += widgetParseHolidayEntriesFromCustomJson(
            flutterPrefs.getString(KEY_CUSTOM_HOLIDAYS, null),
        )
        return entries
    }

    internal fun parseSourceCourses(json: JSONArray?): List<WidgetSourceCourse> {
        if (json == null) {
            return emptyList()
        }
        return buildList {
            for (index in 0 until json.length()) {
                val item = json.optJSONObject(index) ?: continue
                add(
                    WidgetSourceCourse(
                        id = item.optString("id"),
                        name = item.optString("name"),
                        shortName = item.optString("shortName").takeIf { it.isNotBlank() },
                        location = item.optString("location"),
                        startTime = item.optString("startTime"),
                        endTime = item.optString("endTime"),
                        dayOfWeek = item.optInt("dayOfWeek", 1),
                        startSection = item.optInt("startSection", 1),
                        endSection = item.optInt("endSection", 1),
                        startWeek = item.optInt("startWeek", 1),
                        endWeek = item.optInt("endWeek", 20),
                        isOddWeek = item.optBoolean("isOddWeek", false),
                        isEvenWeek = item.optBoolean("isEvenWeek", false),
                        customWeeks = item.optJSONArray("customWeeks")?.let { rawWeeks ->
                            buildList {
                                for (weekIndex in 0 until rawWeeks.length()) {
                                    val week = rawWeeks.optInt(weekIndex, 0)
                                    if (week > 0) {
                                        add(week)
                                    }
                                }
                            }
                        },
                        suspendedWeeks = item.optJSONArray("suspendedWeeks")?.let { rawWeeks ->
                            buildList {
                                for (weekIndex in 0 until rawWeeks.length()) {
                                    val week = rawWeeks.optInt(weekIndex, 0)
                                    if (week > 0) {
                                        add(week)
                                    }
                                }
                            }
                        },
                        courseNature = item.optString("courseNature", "required"),
                        color = sanitizeColorField(item.optString("color")),
                    )
                )
            }
        }
    }

    /** Returns null if the string is null, blank, or the literal "null". */
    private fun sanitizeNullableField(value: String?): String? {
        return value?.takeIf {
            it.isNotBlank() && !it.equals("null", ignoreCase = true)
        }
    }

    private fun buildCourseDateTimeMillis(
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

    private fun normalizedCornerRadius(cornerRadius: Int): Int {
        return (cornerRadius.coerceIn(0, 36) / 2) * 2
    }

    private fun glassBackgroundRes(radius: Int): Int {
        return when (radius) {
            0 -> R.drawable.widget_today_bg_glass_r00
            2 -> R.drawable.widget_today_bg_glass_r02
            4 -> R.drawable.widget_today_bg_glass_r04
            6 -> R.drawable.widget_today_bg_glass_r06
            8 -> R.drawable.widget_today_bg_glass_r08
            10 -> R.drawable.widget_today_bg_glass_r10
            12 -> R.drawable.widget_today_bg_glass_r12
            14 -> R.drawable.widget_today_bg_glass_r14
            16 -> R.drawable.widget_today_bg_glass_r16
            18 -> R.drawable.widget_today_bg_glass_r18
            20 -> R.drawable.widget_today_bg_glass_r20
            22 -> R.drawable.widget_today_bg_glass_r22
            24 -> R.drawable.widget_today_bg_glass_r24
            26 -> R.drawable.widget_today_bg_glass_r26
            28 -> R.drawable.widget_today_bg_glass_r28
            30 -> R.drawable.widget_today_bg_glass_r30
            32 -> R.drawable.widget_today_bg_glass_r32
            34 -> R.drawable.widget_today_bg_glass_r34
            else -> R.drawable.widget_today_bg_glass_r36
        }
    }

    private fun solidBackgroundRes(radius: Int): Int {
        return when (radius) {
            0 -> R.drawable.widget_today_bg_solid_r00
            2 -> R.drawable.widget_today_bg_solid_r02
            4 -> R.drawable.widget_today_bg_solid_r04
            6 -> R.drawable.widget_today_bg_solid_r06
            8 -> R.drawable.widget_today_bg_solid_r08
            10 -> R.drawable.widget_today_bg_solid_r10
            12 -> R.drawable.widget_today_bg_solid_r12
            14 -> R.drawable.widget_today_bg_solid_r14
            16 -> R.drawable.widget_today_bg_solid_r16
            18 -> R.drawable.widget_today_bg_solid_r18
            20 -> R.drawable.widget_today_bg_solid_r20
            22 -> R.drawable.widget_today_bg_solid_r22
            24 -> R.drawable.widget_today_bg_solid_r24
            26 -> R.drawable.widget_today_bg_solid_r26
            28 -> R.drawable.widget_today_bg_solid_r28
            30 -> R.drawable.widget_today_bg_solid_r30
            32 -> R.drawable.widget_today_bg_solid_r32
            34 -> R.drawable.widget_today_bg_solid_r34
            else -> R.drawable.widget_today_bg_solid_r36
        }
    }

    private fun gradientBackgroundRes(radius: Int): Int {
        return when (radius) {
            0 -> R.drawable.widget_today_bg_gradient_r00
            2 -> R.drawable.widget_today_bg_gradient_r02
            4 -> R.drawable.widget_today_bg_gradient_r04
            6 -> R.drawable.widget_today_bg_gradient_r06
            8 -> R.drawable.widget_today_bg_gradient_r08
            10 -> R.drawable.widget_today_bg_gradient_r10
            12 -> R.drawable.widget_today_bg_gradient_r12
            14 -> R.drawable.widget_today_bg_gradient_r14
            16 -> R.drawable.widget_today_bg_gradient_r16
            18 -> R.drawable.widget_today_bg_gradient_r18
            20 -> R.drawable.widget_today_bg_gradient_r20
            22 -> R.drawable.widget_today_bg_gradient_r22
            24 -> R.drawable.widget_today_bg_gradient_r24
            26 -> R.drawable.widget_today_bg_gradient_r26
            28 -> R.drawable.widget_today_bg_gradient_r28
            30 -> R.drawable.widget_today_bg_gradient_r30
            32 -> R.drawable.widget_today_bg_gradient_r32
            34 -> R.drawable.widget_today_bg_gradient_r34
            else -> R.drawable.widget_today_bg_gradient_r36
        }
    }
}
