package com.mutx163.qingyu.pages.course

import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.LocationTimeGroup
import com.mutx163.qingyu.core.LocationTimeMatchLogic
import com.mutx163.qingyu.core.TimeScheme
import com.mutx163.qingyu.core.TimeSchemeLogic
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.core.isClockSpanValid
import com.mutx163.qingyu.core.minutesToClock
import com.mutx163.qingyu.core.parseClockMinutesOrNull
import com.mutx163.qingyu.core.validSectionClockSpan
import com.mutx163.qingyu.course.CourseDomain
import com.mutx163.qingyu.transfer.buildExpandedSections

/**
 * 单条排课记录「时间模板」行的生效解析（发布版 `add_course_screen.dart:1300-1360`
 * 的 `_resolveEntryTimeScheme` + `clockHint` + 三分支文案）。
 *
 * 发布版口径：
 * - 生效模板按运行期的同一优先级解析：**覆盖 > 地点匹配 > 课表默认**；
 * - 行里显示「保存后真正会用的钟点」——适配脚本钉过时间的课（`hasCustomTime` 且节次未变）
 *   用的是那份权威时间，不是模板铃点，必须经 [CourseDomain.editCourseClock] 算出来；
 * - 「跟随自动」是模式不是模板：行内始终显示**生效模板名**，弹层副题再说明来源
 *   （地点组 / 课表默认）。
 *
 * 这里只做纯计算，不碰 Compose；页面负责把三个 ARB 键拼成最终文案。
 */
enum class AddCourseEntryTimeSchemeSource {
    /** 该条显式指定了模板。 */
    OVERRIDE,

    /** 跟随自动，且被地点分组命中。 */
    LOCATION_GROUP,

    /** 跟随自动，回落课表默认模板。 */
    TIMETABLE,

    /** 跟随自动且解析不到任何模板。 */
    NONE,
}

data class AddCourseEntryTimeSchemeInfo(
    /** 生效模板名（覆盖或解析出的那一个；null = 没解析到）。 */
    val effectiveSchemeName: String?,
    /** 生效模板的节数（0 = 未知 / 解析不到）——节次候选的上界靠它。 */
    val sectionCount: Int,
    val clock: AddCourseEntryClock,
    val clockHint: String?,
    /** 自动模式下生效来源（显式覆盖时为 [AddCourseEntryTimeSchemeSource.OVERRIDE]）。 */
    val autoSource: AddCourseEntryTimeSchemeSource,
    /** 地点分组名（仅 [AddCourseEntryTimeSchemeSource.LOCATION_GROUP]）。 */
    val autoGroupName: String?,
    /** 自动解析出的模板名（副题拼 `地点组 {group} → {scheme}` 用）。 */
    val autoSchemeName: String?,
)

object AddCourseEntryTimeSchemeLogic {

    fun resolve(
        schemes: List<TimeScheme>,
        settings: TimetableSettings,
        locationTimeGroups: List<LocationTimeGroup> = emptyList(),
        timeSchemeIdOverride: String?,
        location: String,
        startSection: Int,
        endSection: Int,
        originalCourse: Course? = null,
    ): AddCourseEntryTimeSchemeInfo {
        val effective = TimeSchemeLogic.resolveCourseTimeScheme(
            schemes = schemes,
            settings = settings,
            course = syntheticCourse(
                location = location,
                startSection = startSection,
                endSection = endSection,
                timeSchemeIdOverride = timeSchemeIdOverride,
            ),
            locationTimeGroups = locationTimeGroups,
        )
        // 自动模式那一路单独解析一次（忽略覆盖），供弹层副题说明来源。
        val autoScheme = if (timeSchemeIdOverride == null) {
            effective
        } else {
            TimeSchemeLogic.resolveCourseTimeScheme(
                schemes = schemes,
                settings = settings,
                course = syntheticCourse(
                    location = location,
                    startSection = startSection,
                    endSection = endSection,
                    timeSchemeIdOverride = null,
                ),
                locationTimeGroups = locationTimeGroups,
            )
        }
        val locationMatch = if (timeSchemeIdOverride == null) {
            LocationTimeMatchLogic.match(location, locationTimeGroups)
        } else {
            null
        }
        val matchedScheme = locationMatch?.let { TimeSchemeLogic.getSchemeById(schemes, it.timeSchemeId) }
        val source = when {
            timeSchemeIdOverride != null -> AddCourseEntryTimeSchemeSource.OVERRIDE
            matchedScheme != null -> AddCourseEntryTimeSchemeSource.LOCATION_GROUP
            autoScheme != null -> AddCourseEntryTimeSchemeSource.TIMETABLE
            else -> AddCourseEntryTimeSchemeSource.NONE
        }
        val schemeSpan = validSectionClockSpan(effective?.sections, startSection, endSection)
        val templateSpan = schemeSpan
            ?: validSectionClockSpan(settings.sections, startSection, endSection)
            ?: resolveFallbackSpan(
                settings = settings,
                originalCourse = originalCourse,
                startSection = startSection,
                endSection = endSection,
            )
        val clock = CourseDomain.editCourseClock(
            original = originalCourse,
            startSection = startSection,
            endSection = endSection,
            templateStartTime = templateSpan.first,
            templateEndTime = templateSpan.second,
        )
        return AddCourseEntryTimeSchemeInfo(
            effectiveSchemeName = effective?.name,
            sectionCount = effective?.sections?.size ?: 0,
            clock = AddCourseEntryClock(clock.startTime, clock.endTime, clock.hasCustomTime),
            clockHint = "${clock.startTime}-${clock.endTime}".takeIf { clock.hasCustomTime || schemeSpan != null },
            autoSource = source,
            autoGroupName = locationMatch?.groupName,
            autoSchemeName = autoScheme?.name,
        )
    }

    private fun resolveFallbackSpan(
        settings: TimetableSettings,
        originalCourse: Course?,
        startSection: Int,
        endSection: Int,
    ): Pair<String, String> {
        if (originalCourse != null &&
            originalCourse.startSection == startSection &&
            originalCourse.endSection == endSection &&
            isClockSpanValid(originalCourse.startTime, originalCourse.endTime)
        ) {
            return originalCourse.startTime to originalCourse.endTime
        }
        val startIndex = (startSection - 1).coerceAtLeast(0)
        val endIndex = (endSection - 1).coerceAtLeast(startIndex)
        val expanded = if (settings.sections.isNotEmpty()) {
            val candidate = buildExpandedSections(settings.sections, endSection)
            validSectionClockSpan(candidate, startSection, endSection)?.let { return it }
            candidate
        } else {
            emptyList()
        }
        val rawStart = parseClockMinutesOrNull(expanded.getOrNull(startIndex)?.startTime.orEmpty())
        val rawEnd = parseClockMinutesOrNull(expanded.getOrNull(endIndex)?.endTime.orEmpty())
        if (rawStart != null && rawEnd != null && rawEnd > rawStart) {
            return minutesToClock(rawStart) to minutesToClock(rawEnd)
        }
        val step = 55
        val duration = 45
        val span = ((endIndex - startIndex) * step.toLong() + duration).coerceAtMost(24 * 60L).toInt()
        if (rawStart != null) {
            val endMinutes = (rawStart + span).coerceAtMost(24 * 60)
            if (endMinutes > rawStart) return minutesToClock(rawStart) to minutesToClock(endMinutes)
        }
        if (rawEnd != null) {
            val startMinutes = (rawEnd - span).coerceAtLeast(0)
            if (rawEnd > startMinutes) return minutesToClock(startMinutes) to minutesToClock(rawEnd)
        }
        val startMinutes = (8 * 60L + startIndex * step.toLong()).coerceAtMost((24 * 60 - span).toLong()).toInt()
        val endMinutes = startMinutes + span
        return minutesToClock(startMinutes) to minutesToClock(endMinutes)
    }

    /** 只为解析构造的临时课（字段与发布版 `_resolveEntryTimeScheme` 的匿名 Course 同口径）。 */
    private fun syntheticCourse(
        location: String,
        startSection: Int,
        endSection: Int,
        timeSchemeIdOverride: String?,
    ): Course = Course(
        id = "entry-probe",
        name = "_",
        teacher = "",
        location = location,
        dayOfWeek = 1,
        startSection = startSection,
        endSection = endSection,
        startTime = "08:00",
        endTime = "09:00",
        timeSchemeIdOverride = timeSchemeIdOverride,
    )
}
