package com.mutx163.qingyu

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

internal data class NativeSectionTime(
    val startTime: String,
    val endTime: String,
)

internal data class NativeCourse(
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

internal data class LiveStageDisplay(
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
)

internal data class NativeLiveSettings(
    val sections: List<NativeSectionTime>,
    val semesterWeekCount: Int,
    val liveEnableBeforeClass: Boolean,
    val liveEnableDuringClass: Boolean,
    val liveEnableBeforeEnd: Boolean,
    val livePromoteDuringClass: Boolean,
    val liveShowDuringClassNotification: Boolean,
    val liveDuringEndFollowBeforeClass: Boolean,
    val beforeClass: LiveStageDisplay,
    val duringAndEnd: LiveStageDisplay,
    val liveShowBeforeClassMinutes: Int,
    val liveClassReminderStartMinutes: Int,
    val liveEndSecondsCountdownThreshold: Int,
    val liveTimeCorrectionSeconds: Int,
    val liveBeforeClassQuickAction: String,
    val liveBeforeClassQuickActionAutoMinutes: Int,
)

internal data class NativeScheduleSnapshot(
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


// 停课先写入课表，页面稍后才同步提醒快照。按课表原文缓存，避免每秒重新解析。
private val suspensionCache = WidgetParseCache<Map<String, List<Int>?>>(
    parse = { raw ->
        TodayWidgetSupport.parseSourceCourses(JSONObject(raw).optJSONArray("courses"))
            .associate { it.id to it.suspendedWeeks }
    },
    onParseFailed = { _, error -> Log.w("LiveUpdateScheduler", "Failed to read course suspensions", error) },
)

internal fun parseLiveSnapshot(json: JSONObject, activeProfileJson: String? = null): NativeScheduleSnapshot {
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
        liveEnableBeforeClass = settingsJson.optBoolean("liveEnableBeforeClass", true),
        liveEnableDuringClass = settingsJson.optBoolean("liveEnableDuringClass", true),
        liveEnableBeforeEnd = settingsJson.optBoolean("liveEnableBeforeEnd", true),
        livePromoteDuringClass = settingsJson.optBoolean("livePromoteDuringClass", true),
        liveShowDuringClassNotification =
            settingsJson.optBoolean("liveShowDuringClassNotification", true),
        liveDuringEndFollowBeforeClass =
            settingsJson.optBoolean("liveDuringEndFollowBeforeClass", true),
        beforeClass = LiveStageDisplay(
            showCourseNameInIsland = settingsJson.optBoolean("liveShowCourseName", true),
            showLocationInIsland = settingsJson.optBoolean("liveShowLocation", true),
            showCountdown = settingsJson.optBoolean("liveShowCountdown", true),
            countdownTextStyle =
                settingsJson.optString("liveCountdownTextStyle", "smart"),
            showStageText = settingsJson.optBoolean("liveShowStageText", true),
            useShortNameInIsland = settingsJson.optBoolean("liveUseShortName", true),
            // 缺键默认 **true**（发布 tag `v2.1.4.1` 的 `timetable_settings.dart:1530` 是
            // `?? true`；构造默认也是 true，:824）。设置页 `LiveDisplayStore.kt:168` 同样按
            // true 显示——这里若落 false，新装/快照缺键时会出现「开关显示开、实况却仍带前缀」两套真值。
            hidePrefixText = settingsJson.optBoolean("liveHidePrefixText", true),
            duringClassTimeDisplayMode =
                settingsJson.optString("liveDuringClassTimeDisplayMode", "nearest"),
            enableMiuiIslandLabelImage =
                settingsJson.optBoolean("liveEnableMiuiIslandLabelImage", false),
            miuiIslandLabelStyle =
                settingsJson.optString("liveMiuiIslandLabelStyle", "text_only"),
            miuiIslandLabelContent =
                settingsJson.optString("liveMiuiIslandLabelContent", "course_name"),
            miuiIslandLabelFontColor =
                settingsJson.optString("liveMiuiIslandLabelFontColor", "#FFFFFF"),
            miuiIslandLabelFontWeight =
                settingsJson.optString("liveMiuiIslandLabelFontWeight", "bold"),
            miuiIslandLabelRenderQuality =
                settingsJson.optString("liveMiuiIslandLabelRenderQuality", "standard"),
            miuiIslandLabelFontSize =
                settingsJson.optDouble("liveMiuiIslandLabelFontSize", 14.0).toFloat(),
            miuiIslandLabelOffsetX =
                settingsJson.optDouble("liveMiuiIslandLabelOffsetX", 0.0).toFloat(),
            miuiIslandLabelOffsetY =
                settingsJson.optDouble("liveMiuiIslandLabelOffsetY", 0.0).toFloat(),
            miuiIslandLabelLogoPath =
                settingsJson.optString("liveMiuiIslandLabelLogoPath").takeIf { it.isNotBlank() },
            miuiIslandLabelLogoCornerRadius =
                settingsJson.optDouble("liveMiuiIslandLabelLogoCornerRadius", 8.0).toFloat(),
            miuiIslandExpandedIconMode =
                settingsJson.optString("liveMiuiIslandExpandedIconMode", "app_icon"),
            miuiIslandExpandedIconPath =
                settingsJson.optString("liveMiuiIslandExpandedIconPath").takeIf { it.isNotBlank() },
            expandedDetailFields =
                parseExpandedDetailFields(
                    settingsJson.optJSONArray("liveExpandedDetailFields"),
                    expandedDetailSchemaVersion,
                ),
        ),
        duringAndEnd = LiveStageDisplay(
            showCourseNameInIsland =
                settingsJson.optBoolean(
                    "liveDuringEndShowCourseName",
                    settingsJson.optBoolean("liveShowCourseName", true),
                ),
            showLocationInIsland =
                settingsJson.optBoolean(
                    "liveDuringEndShowLocation",
                    settingsJson.optBoolean("liveShowLocation", true),
                ),
            showCountdown =
                settingsJson.optBoolean(
                    "liveDuringEndShowCountdown",
                    settingsJson.optBoolean("liveShowCountdown", true),
                ),
            countdownTextStyle =
                settingsJson.optString(
                    "liveDuringEndCountdownTextStyle",
                    settingsJson.optString("liveCountdownTextStyle", "smart"),
                ),
            showStageText =
                settingsJson.optBoolean(
                    "liveDuringEndShowStageText",
                    settingsJson.optBoolean("liveShowStageText", true),
                ),
            useShortNameInIsland =
                settingsJson.optBoolean(
                    "liveDuringEndUseShortName",
                    settingsJson.optBoolean("liveUseShortName", true),
                ),
            // 下课段回退同发布 tag `:1555-1557`：本键缺 → 用上课段的值；上课段也缺 → true。
            hidePrefixText =
                settingsJson.optBoolean(
                    "liveDuringEndHidePrefixText",
                    settingsJson.optBoolean("liveHidePrefixText", true),
                ),
            duringClassTimeDisplayMode =
                settingsJson.optString(
                    "liveDuringEndTimeDisplayMode",
                    settingsJson.optString("liveDuringClassTimeDisplayMode", "nearest"),
                ),
            enableMiuiIslandLabelImage =
                settingsJson.optBoolean(
                    "liveDuringEndEnableMiuiIslandLabelImage",
                    settingsJson.optBoolean("liveEnableMiuiIslandLabelImage", false),
                ),
            miuiIslandLabelStyle =
                settingsJson.optString(
                    "liveDuringEndMiuiIslandLabelStyle",
                    settingsJson.optString("liveMiuiIslandLabelStyle", "text_only"),
                ),
            miuiIslandLabelContent =
                settingsJson.optString(
                    "liveDuringEndMiuiIslandLabelContent",
                    settingsJson.optString("liveMiuiIslandLabelContent", "course_name"),
                ),
            miuiIslandLabelFontColor =
                settingsJson.optString(
                    "liveDuringEndMiuiIslandLabelFontColor",
                    settingsJson.optString("liveMiuiIslandLabelFontColor", "#FFFFFF"),
                ),
            miuiIslandLabelFontWeight =
                settingsJson.optString(
                    "liveDuringEndMiuiIslandLabelFontWeight",
                    settingsJson.optString("liveMiuiIslandLabelFontWeight", "bold"),
                ),
            miuiIslandLabelRenderQuality =
                settingsJson.optString(
                    "liveDuringEndMiuiIslandLabelRenderQuality",
                    settingsJson.optString("liveMiuiIslandLabelRenderQuality", "standard"),
                ),
            miuiIslandLabelFontSize =
                settingsJson.optDouble(
                    "liveDuringEndMiuiIslandLabelFontSize",
                    settingsJson.optDouble("liveMiuiIslandLabelFontSize", 14.0),
                ).toFloat(),
            miuiIslandLabelOffsetX =
                settingsJson.optDouble(
                    "liveDuringEndMiuiIslandLabelOffsetX",
                    settingsJson.optDouble("liveMiuiIslandLabelOffsetX", 0.0),
                ).toFloat(),
            miuiIslandLabelOffsetY =
                settingsJson.optDouble(
                    "liveDuringEndMiuiIslandLabelOffsetY",
                    settingsJson.optDouble("liveMiuiIslandLabelOffsetY", 0.0),
                ).toFloat(),
            miuiIslandLabelLogoPath =
                settingsJson.optString("liveDuringEndMiuiIslandLabelLogoPath")
                    .takeIf { it.isNotBlank() }
                    ?: settingsJson.optString("liveMiuiIslandLabelLogoPath")
                        .takeIf { it.isNotBlank() },
            miuiIslandLabelLogoCornerRadius =
                settingsJson.optDouble(
                    "liveDuringEndMiuiIslandLabelLogoCornerRadius",
                    settingsJson.optDouble("liveMiuiIslandLabelLogoCornerRadius", 8.0),
                ).toFloat(),
            miuiIslandExpandedIconMode =
                settingsJson.optString(
                    "liveDuringEndMiuiIslandExpandedIconMode",
                    settingsJson.optString("liveMiuiIslandExpandedIconMode", "app_icon"),
                ),
            miuiIslandExpandedIconPath =
                settingsJson.optString("liveDuringEndMiuiIslandExpandedIconPath")
                    .takeIf { it.isNotBlank() }
                    ?: settingsJson.optString("liveMiuiIslandExpandedIconPath")
                        .takeIf { it.isNotBlank() },
            // 课中/下课档未单独设置时回退课前档；两处都缺失 parse 会返回
            // 默认全显示顺序，因此 `?:` 只在课中档为 null 时生效（永不 null）。
            expandedDetailFields =
                parseExpandedDetailFields(
                    settingsJson.optJSONArray("liveDuringEndExpandedDetailFields")
                        ?: settingsJson.optJSONArray("liveExpandedDetailFields"),
                    expandedDetailSchemaVersion,
                ),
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
    val adjustedWorkdayDates = mutableSetOf<String>()
    for (key in listOf("adjustedWorkdayDates", "dayMoveDates")) {
        val dates = json.optJSONArray(key) ?: continue
        for (i in 0 until dates.length()) {
            val dateStr = dates.optString(i)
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

internal fun mapToNativeCourse(data: Map<*, *>): NativeCourse {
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
