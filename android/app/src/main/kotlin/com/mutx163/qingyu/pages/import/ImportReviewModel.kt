package com.mutx163.qingyu.pages.import

import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.core.TimeSchemeLogic
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.pages.import.ImportWeekAlignment.Need
import com.mutx163.qingyu.pages.import.ImportWeekAlignment.SemesterStart
import com.mutx163.qingyu.app.TimeSchemePreview
import java.time.LocalDate
import java.time.LocalDateTime

/** 由入口持有，离开核对页编辑课程或作息时保留同一份原始周次。 */
data class ImportReviewDraft(
    val target: TimetableProfile,
    val calendar: ImportWeekAlignment.Draft,
    val times: TimeSchemePreview,
    val manual: Boolean = false,
    val editedSections: List<SectionTime>? = null,
    val editingCalendar: Boolean = false,
    val sectionsExpanded: Boolean = false,
    val replaceExisting: Boolean = false,
) {
    val alignment = calendar.preview()
    val showCalendar = editingCalendar || Need.ConfirmStartDate in alignment.needs
    val showImportChoice = !manual && (target.courses.isNotEmpty() || target.scheduleItems.isNotEmpty())
    val sections = editedSections ?: TimeSchemeLogic.getSchemeById(
        times.snapshot.timeSchemes, target.settings.activeTimeSchemeId,
    )?.sections ?: target.settings.sections

    val requiredMaxSection: Int
        get() {
            val retained = target.courses.takeUnless { showImportChoice && replaceExisting }.orEmpty()
            return ImportFlowModel.requiredSectionCount((retained + alignment.courses).filterNot { it.hasCustomTime })
        }

    val firstTime = alignment.firstLesson?.let { lesson ->
        // 只替换草稿的默认作息，保留模板库供指定作息、地点和日期规则解析。
        val settings = editedSections?.let { target.settings.copy(activeTimeSchemeId = null, sections = it) }
            ?: target.settings
        times.resolve(target.copy(settings = settings), lesson.course, lesson.date)
    }

    fun withStartDate(date: LocalDate) = copy(
        calendar = calendar.copy(semesterStart = SemesterStart.UserConfirmed(date.atStartOfDay())),
        editingCalendar = true,
    )

    fun toggleSections() = copy(sectionsExpanded = !sectionsExpanded)

    fun replaceCourse(id: String, replacements: List<Course>): ImportReviewDraft {
        require(calendar.originalCourses.any { it.id == id }) { "ai_target_missing" }
        return copy(calendar = calendar.copy(originalCourses = calendar.originalCourses.flatMap { course ->
            when (course.id) { id -> replacements; else -> listOf(course) }
        }))
    }

    fun confirmation(): ImportReviewConfirmation? {
        if (alignment.needs.isNotEmpty() || firstTime?.clock == null) return null
        val mode = when (manual) {
            true -> ImportReviewMode.Manual
            false -> ImportReviewMode.Update.takeIf { showImportChoice && !replaceExisting }
                ?: ImportReviewMode.Replace
        }
        return ImportReviewConfirmation(
            targetId = target.id,
            semesterStartDate = requireNotNull(calendar.semesterStart.date),
            semesterWeekCount = calendar.semesterWeekCount,
            courses = alignment.courses,
            editedSections = editedSections,
            mode = mode,
        )
    }
}

enum class ImportReviewMode { Manual, Update, Replace }

/** courses 已对齐校历，提交时不可再次顺延。editedSections 为空表示沿用目标作息。 */
data class ImportReviewConfirmation(
    val targetId: String,
    val semesterStartDate: LocalDateTime,
    val semesterWeekCount: Int,
    val courses: List<Course>,
    val editedSections: List<SectionTime>?,
    val mode: ImportReviewMode,
) {
    fun planApply(existingCourses: List<Course>, randomColorsEnabled: Boolean): ImportFlowModel.ApplyPlan {
        val replace = mode == ImportReviewMode.Replace
        return ImportFlowModel.planApply(
            existingCourses, courses, replace,
            ImportFlowModel.shouldPreserveLocalColors(replace, randomColorsEnabled),
        )
    }
}
