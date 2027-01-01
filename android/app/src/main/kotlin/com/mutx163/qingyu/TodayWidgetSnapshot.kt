package com.mutx163.qingyu

import android.content.Context
import android.util.Log
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.core.DayMoveSchedule
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import com.mutx163.qingyu.TodayWidgetSupport.DEFAULT_CORNER_RADIUS_DP
import com.mutx163.qingyu.TodayWidgetSupport.sanitizeColorField
import com.mutx163.qingyu.TodayWidgetSupport.DEFAULT_HEIGHT_ADJUSTMENT_DP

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

internal object TodayWidgetSnapshots {
    const val FLUTTER_PREFS_NAME = "FlutterSharedPreferences"
    private const val KEY_TIMETABLE_PROFILES = "flutter.timetable_profiles"
    private const val KEY_ACTIVE_PROFILE_ID = "flutter.active_timetable_profile_id"
    private const val KEY_CUSTOM_HOLIDAYS = "flutter.custom_holidays"
    private const val KEY_HOLIDAY_DATA_PREFIX = "flutter.holiday_data_"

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

    internal fun parseSnapshot(context: Context, json: JSONObject): TodayWidgetSnapshotInfo {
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
    internal fun loadHolidayEntriesForDate(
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
    internal fun sanitizeNullableField(value: String?): String? {
        return value?.takeIf {
            it.isNotBlank() && !it.equals("null", ignoreCase = true)
        }
    }
}
