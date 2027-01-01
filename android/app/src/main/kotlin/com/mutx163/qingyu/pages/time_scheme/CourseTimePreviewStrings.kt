package com.mutx163.qingyu.pages.time_scheme

import com.mutx163.qingyu.app.TimeSchemePreview
import com.mutx163.qingyu.app.CourseTimePreview
import com.mutx163.qingyu.app.CourseTimeSource
import com.mutx163.qingyu.app.KeyValueStore
import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.core.Course
import java.time.LocalDate

fun TimetableSnapshot.previewWithRules(prefs: KeyValueStore) = TimeSchemePreview(
    snapshot = this,
    lastAppliedSignature = prefs.getString(TimetableStore.KEY_DATE_RULE_SIGNATURE),
    importedRuleIds = prefs.getString(TimetableStore.KEY_WAREHOUSE_COMBO_RULE_IDS)?.split(',').orEmpty(),
    comboBaseSchemeId = prefs.getString(TimetableStore.KEY_WAREHOUSE_COMBO_BASE_SCHEME_ID),
)

fun TimeSchemePreview.activeCourseTime(course: Course, date: LocalDate?): CourseTimePreview =
    resolve(snapshot.profiles.first { it.id == snapshot.activeProfileId }, course, date)

val CourseTimePreview.clockText: String?
    get() = clock?.let { "${it.startTime}-${it.endTime}" }

fun CourseTimePreview.description(): String {
    val origin = when (source) {
        CourseTimeSource.FIXED -> ArbText("importReviewFixed", "这门课使用固定时间").text
        CourseTimeSource.OVERRIDE -> ArbText("courseClockOverride", "单独指定").text
        CourseTimeSource.LOCATION -> "${location?.groupName} · ${location?.matchedKeyword?.pattern}"
        CourseTimeSource.DATE_RULE -> rule?.name
        CourseTimeSource.BUILT_IN -> ArbText("courseClockBuiltIn", "跟随内置作息").text
        CourseTimeSource.TIMETABLE, CourseTimeSource.PROFILE_SECTIONS ->
            ArbText("courseClockDefault", "课表默认作息").text
    }
    return buildList {
        addAll(listOfNotNull(origin, scheme?.name).distinct())
        if (estimated) add(ArbText("importReviewEstimated", "节次不足，钟点为推算值").text)
        if (clock == null) add(ArbText("courseClockMissing", "无法推算完整钟点，请核对节次").text)
    }.joinToString(" · ")
}
