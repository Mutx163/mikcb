package com.mutx163.qingyu.pages.import

import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.CourseColorPalette
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.core.WeekCalculator
import com.mutx163.qingyu.core.courseOccurrenceDate
import com.mutx163.qingyu.pages.import.warehouse.warehouseShiftCoursesToFirstWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale
import kotlin.random.Random

/**
 * 导入共享逻辑纯函数（P3-G1 · 移植 `lib/screens/import/import_shared.dart` 里
 * **不依赖 BuildContext/Provider 的那部分**；配色、周次对齐、节次解码、
 * 结果文案与格式化）。
 *
 * 偏好读取（随机配色开关）、对话框、Toast、Overlay 属应用/渲染层职责，
 * 不在本层——模型只收已经读好的布尔值/参数。
 */
object ImportSharedModel {

    // ------------------------------------------------------------------
    // 随机配色：覆盖还是保留本地颜色
    // ------------------------------------------------------------------

    /**
     * 颜色更新只在**覆盖导入**时生效：覆盖 + 随机色开启才让导入色盖掉本地色。
     * 更新/下拉快捷导入一律保留本地颜色——随机色此时只落到本地没有的新课上。
     */
    fun shouldOverrideLocalColorsOnImport(replaceExisting: Boolean, randomColorsEnabled: Boolean): Boolean =
        replaceExisting && randomColorsEnabled

    /** 是否保留与本地已有行匹配课程的颜色（与 override 互为补集）。 */
    fun shouldPreserveLocalColorsOnImport(replaceExisting: Boolean, randomColorsEnabled: Boolean): Boolean =
        !shouldOverrideLocalColorsOnImport(replaceExisting, randomColorsEnabled)

    // ------------------------------------------------------------------
    // 格式化
    // ------------------------------------------------------------------

    /**
     * `yyyy-MM-dd`（补零），用于学期开始日期等展示，**同时是导入落盘的日期键**。
     *
     * 必须显式 [Locale.ROOT]：默认 Locale 在 ar-EG/fa-IR 下会把 `%02d` 排成
     * `٢٠٢٦` 这类本地数字，落盘字节与 Dart `padLeft` 不一致（见 `LocaleFormatGuardTest`）。
     */
    fun importFormatDate(date: LocalDateTime): String =
        String.format(Locale.ROOT, "%04d-%02d-%02d", date.year, date.monthValue, date.dayOfMonth)

    /** 星期短名（一~日）；越界回数字（Dart switch default 语义）。 */
    fun importWeekdayLabel(dayOfWeek: Int): String = when (dayOfWeek) {
        1 -> ImportStrings.weekdayShortMonday.text
        2 -> ImportStrings.weekdayShortTuesday.text
        3 -> ImportStrings.weekdayShortWednesday.text
        4 -> ImportStrings.weekdayShortThursday.text
        5 -> ImportStrings.weekdayShortFriday.text
        6 -> ImportStrings.weekdayShortSaturday.text
        7 -> ImportStrings.weekdayShortSunday.text
        else -> dayOfWeek.toString()
    }

    /** 字节预算的可读形态：`20 MB` / `2 KB` / `512 B`（四舍五入到整数）。 */
    fun formatByteBudget(bytes: Long): String {
        if (bytes >= 1024 * 1024) {
            return "${Math.round(bytes.toDouble() / (1024 * 1024))} MB"
        }
        if (bytes >= 1024) {
            return "${Math.round(bytes.toDouble() / 1024)} KB"
        }
        return "$bytes B"
    }

    /**
     * 导入预览里一门课的周次摘要：空周次回「未提供」；≤6 周逐个列出；
     * 超长折成 `first-last · 总数`（周次列表在 Course.normalizeWeekList 里已升序，
     * first/last 就是范围两端）。
     */
    fun importPreviewWeekSummary(
        weeks: List<Int>,
        weekListSeparator: String,
        weekNotProvidedLabel: String,
        weeksCountLabel: (Int) -> String,
    ): String {
        if (weeks.isEmpty()) {
            return weekNotProvidedLabel
        }
        if (weeks.size <= 6) {
            return weeks.joinToString(weekListSeparator)
        }
        return "${weeks.first()}-${weeks.last()} · ${weeksCountLabel(weeks.size)}"
    }

    // ------------------------------------------------------------------
    // 节次 JSON 按位对齐解码
    // ------------------------------------------------------------------

    /**
     * 教务页下发的节次 JSON → **按位对齐**的节次表；`null` 表示没有可用节次。
     *
     * 坏位留空（作息页渲染成 `-`）而不是跳过——跳过会让一条坏记录把它之后
     * 每一节的时间整体前移一档（`Course.startSection` 是这张表的位置下标）。
     * 整表皆坏（healedCount == size）也返回 null。
     */
    fun decodeAlignedImportedSections(decoded: Any?): List<SectionTime>? {
        if (decoded !is List<*>) {
            return null
        }
        val (sections, healedCount) = SectionTime.parseListAligned(decoded) { emptyList() }
        if (sections.isEmpty() || healedCount == sections.size) {
            return null
        }
        return sections
    }

    // ------------------------------------------------------------------
    // 导入结果 Toast 文案
    // ------------------------------------------------------------------

    /** 构建导入完成后的提示文案（含警告后缀）。 */
    fun buildImportResultMessage(
        importedCount: Int,
        replaceExisting: Boolean,
        warningCount: Int = 0,
    ): String {
        val warningSuffix = if (warningCount == 0) {
            ""
        } else {
            ImportStrings.aiWarningExtraSuffix.filled("count", warningCount.toString())
        }
        if (importedCount > 0) {
            return (if (replaceExisting) {
                ImportStrings.importOverwriteCount.filled("count", importedCount.toString())
            } else {
                ImportStrings.importUpdatedCount.filled("count", importedCount.toString())
            }) + warningSuffix
        }
        return ImportStrings.importNoCourseChanges.text + warningSuffix
    }

    // ------------------------------------------------------------------
    // 随机取色
    // ------------------------------------------------------------------

    /**
     * 预设课程色板：2026-11-02 下沉到 [CourseColorPalette]（局域网 meta 接口也要用，
     * 而 `transfer/` 不能依赖 pages/import）。此处保留原名转发，引用方与测试不改。
     * 与 Dart `kPresetCourseColorHexes` 逐字一致。
     */
    val PRESET_COURSE_COLOR_HEXES: List<String> = CourseColorPalette.PRESET_COURSE_COLOR_HEXES

    /** 选色行的横向快选色（与 Dart `kCourseColorQuickPickHexes` 逐字一致）。 */
    val COURSE_COLOR_QUICK_PICK_HEXES: List<String> = listOf(
        "#2196F3", "#EF4444", "#F97316", "#F59E0B", "#FACC15",
        "#84CC16", "#22C55E", "#10B981", "#14B8A6", "#06B6D4",
        "#0EA5E9", "#6366F1", "#8B5CF6", "#A855F7", "#D946EF",
        "#EC4899", "#F43F5E", "#64748B", "#78716C",
    )

    /** 「全部颜色」颜色组的保留 id。 */
    const val COURSE_COLOR_GROUP_ALL_ID = "all"

    /** 预设颜色组：id → 色值（显示名在 ImportStrings 的 colorGroup* 键）。 */
    val COURSE_COLOR_GROUPS: List<Pair<String, List<String>>> = listOf(
        "pastel" to listOf(
            "#FCA5A5", "#FDBA74", "#FCD34D", "#FDE047", "#BEF264",
            "#86EFAC", "#6EE7B7", "#5EEAD4", "#67E8F9", "#7DD3FC",
            "#93C5FD", "#A5B4FC", "#C4B5FD", "#D8B4FE", "#F0ABFC",
            "#F9A8D4", "#FDA4AF", "#CBD5E1", "#D6D3D1",
        ),
        "vibrant" to listOf(
            "#EF4444", "#F97316", "#F59E0B", "#EAB308", "#84CC16",
            "#22C55E", "#10B981", "#14B8A6", "#06B6D4", "#0EA5E9",
            "#3B82F6", "#6366F1", "#8B5CF6", "#A855F7", "#D946EF",
            "#EC4899", "#F43F5E", "#64748B", "#78716C",
        ),
        "deep" to listOf(
            "#B91C1C", "#C2410C", "#B45309", "#A16207", "#4D7C0F",
            "#15803D", "#047857", "#0F766E", "#0E7490", "#0369A1",
            "#1D4ED8", "#4338CA", "#6D28D9", "#7E22CE", "#A21CAF",
            "#BE185D", "#BE123C", "#334155", "#44403C",
        ),
        "dopamine" to listOf(
            "#F87171", "#FB923C", "#FBBF24", "#FACC15", "#A3E635",
            "#4ADE80", "#34D399", "#2DD4BF", "#22D3EE", "#38BDF8",
            "#60A5FA", "#818CF8", "#A78BFA", "#A855F7", "#D946EF",
            "#EC4899", "#F43F5E",
        ),
        "sunset" to listOf(
            "#FACC15", "#FBBF24", "#F59E0B", "#FF9800", "#FB923C",
            "#F97316", "#EA580C", "#FF5722", "#F87171", "#EF4444",
            "#FB7185", "#F43F5E", "#F472B6", "#EC4899", "#E91E63",
            "#C084FC", "#A855F7",
        ),
        "ocean" to listOf(
            "#34D399", "#10B981", "#059669", "#2DD4BF", "#14B8A6",
            "#0D9488", "#22D3EE", "#06B6D4", "#0891B2", "#38BDF8",
            "#0EA5E9", "#0284C7", "#60A5FA", "#3B82F6", "#2563EB",
            "#818CF8", "#6366F1",
        ),
    )

    /** 解析随机取色色板：'all' 与未知 id（历史残留值）都兜底回全量色板。 */
    fun courseColorGroupPalette(groupId: String): List<String> {
        if (groupId != COURSE_COLOR_GROUP_ALL_ID) {
            for ((id, hexes) in COURSE_COLOR_GROUPS) {
                if (id == groupId) return hexes
            }
        }
        return PRESET_COURSE_COLOR_HEXES
    }

    /** 颜色组显示名（预设组沿用配色风格标签，「全部颜色」为全量色板）。 */
    fun colorGroupDisplayName(groupId: String): String = when (groupId) {
        "pastel" -> ImportStrings.colorGroupPastel.text
        "vibrant" -> ImportStrings.colorGroupVibrant.text
        "deep" -> ImportStrings.colorGroupDeep.text
        "dopamine" -> ImportStrings.colorGroupDopamine.text
        "sunset" -> ImportStrings.colorGroupSunset.text
        "ocean" -> ImportStrings.colorGroupOcean.text
        else -> ImportStrings.colorGroupAll.text
    }

    /**
     * 给导入课程分配预设色：同名同教师共享一色，不同组轮转打乱后的色板。
     * [groupKeyBuilder] 覆盖分组键（如导入后重配色的「同名同色」不变式）。
     */
    fun applyRandomImportCourseColors(
        courses: List<Course>,
        palette: List<String> = PRESET_COURSE_COLOR_HEXES,
        assignMatchingTextColor: Boolean = false,
        random: Random = Random.Default,
        groupKeyBuilder: ((Course) -> String)? = null,
    ): List<Course> {
        if (courses.isEmpty() || palette.isEmpty()) {
            return courses.toList()
        }

        val resolveGroupKey = groupKeyBuilder ?: { course ->
            buildImportCourseColorGroupKey(name = course.name, teacher = course.teacher)
        }
        val shuffledPalette = palette.shuffled(random)

        val groupColorByKey = HashMap<String, String>()
        var nextGroupIndex = 0

        return courses.map { course ->
            val groupKey = resolveGroupKey(course)
            val assignedColor = groupColorByKey.getOrPut(groupKey) {
                val colorHex = shuffledPalette[nextGroupIndex % shuffledPalette.size]
                nextGroupIndex += 1
                colorHex
            }
            course.copy(
                color = assignedColor,
                textColor = if (assignMatchingTextColor) {
                    matchingCourseTextColorHex(assignedColor)
                } else {
                    null
                },
            )
        }
    }

    /** 分组键：名字 + `\u0000` + 教师（各段做空白归一）。 */
    fun buildImportCourseColorGroupKey(name: String, teacher: String): String =
        "${normalizeImportColorKeyPart(name)}\u0000${normalizeImportColorKeyPart(teacher)}"

    private fun normalizeImportColorKeyPart(value: String): String =
        value.trim().replace(Regex("""\s+"""), " ")

    /**
     * 按感知亮度（ITU-R BT.601）为背景色挑可读墨色：亮底深墨、暗底白墨。
     */
    fun matchingCourseTextColorHex(backgroundHex: String): String {
        val hex = backgroundHex.replace("#", "").trim()
        if (hex.length < 6) {
            return "#FFFFFF"
        }
        val r = hex.substring(0, 2).toIntOrNull(16) ?: 0
        val g = hex.substring(2, 4).toIntOrNull(16) ?: 0
        val b = hex.substring(4, 6).toIntOrNull(16) ?: 0
        val luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255
        return if (luminance > 0.6) "#1F1F1F" else "#FFFFFF"
    }
}

/**
 * 学期周次对齐（移植 `lib/services/import_week_alignment_service.dart`）：
 * ICS 导入把「文件里最早的上课日期」对齐到用户确认的校历第 N 周。
 */
object ImportWeekAlignment {

    /**
     * 按日历日推算首课所在的校历周次；早于开学日回 1。
     * 用日历日而不是绝对经过时间：夏令时那一周本地时差会让 7 天算成 6 天。
     */
    fun inferFirstCourseWeek(semesterStartDate: LocalDateTime, firstCourseDate: LocalDateTime): Int =
        WeekCalculator.getWeekIndex(firstCourseDate, semesterStartDate)?.toInt() ?: 1

    fun shiftCoursesToSemesterWeeks(courses: List<Course>, firstCourseWeek: Int): List<Course> =
        warehouseShiftCoursesToFirstWeek(courses, firstCourseWeek)

    sealed interface SemesterStart {
        val date: LocalDateTime?

        data class WebConfirmed(override val date: LocalDateTime) : SemesterStart
        data class FileProvided(override val date: LocalDateTime) : SemesterStart
        data class UserConfirmed(override val date: LocalDateTime) : SemesterStart
        data class Inferred(override val date: LocalDateTime) : SemesterStart
        data object Missing : SemesterStart { override val date = null }
    }

    enum class Need { ConfirmStartDate, ReviewWeeks, AddCourses }

    data class FirstLesson(val course: Course, val week: Int, val date: LocalDate?)

    data class Preview(
        val courses: List<Course>,
        val firstLesson: FirstLesson?,
        val needs: Set<Need>,
    )

    /** 反复编辑只改校历参数，顺延量始终相对原课表。 */
    data class Draft(
        val originalCourses: List<Course>,
        val semesterStart: SemesterStart,
        val semesterWeekCount: Int,
        val weekOffset: Int = 0,
    ) {
        fun preview(): Preview {
            val courses = shiftCoursesToSemesterWeeks(originalCourses, weekOffset + 1).map { course ->
                val suspended = course.suspendedWeeks ?: return@map course
                course.copy(suspendedWeeks = suspended.map { it + weekOffset })
            }

            val needs = mutableSetOf<Need>()
            if (semesterStart is SemesterStart.Missing || semesterStart is SemesterStart.Inferred) {
                needs.add(Need.ConfirmStartDate)
            }
            // 自定义周超出第 30 周会被 Course 归一化丢弃，先从原始有效周判断越界。
            val semesterWeeks = 1..semesterWeekCount
            val firstLesson = originalCourses.mapIndexedNotNull { index, original ->
                val weeks = original.activeWeeks.map { it + weekOffset }
                if (weeks.any { it !in semesterWeeks }) needs.add(Need.ReviewWeeks)
                val week = weeks.firstOrNull { it in semesterWeeks } ?: return@mapIndexedNotNull null
                val course = courses[index]
                FirstLesson(course, week, courseOccurrenceDate(semesterStart.date, course, week)?.toLocalDate())
            }.minWithOrNull(compareBy({ it.week }, { it.course.dayOfWeek }, { it.course.startSection }))
            if (firstLesson == null && Need.ReviewWeeks !in needs) needs.add(Need.AddCourses)
            return Preview(courses, firstLesson, needs)
        }
    }
}
