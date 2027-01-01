package com.mutx163.qingyu.pages.import

import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.core.TimetableProfileDraft
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicReference

/** 来源页在选定目标时创建，同一次导入持有到确认或取消。 */
class ImportConfirmation(
    private val repository: TimetableRepository,
    private val targetId: String,
    newProfile: TimetableProfileDraft? = null,
    private val clock: () -> LocalDateTime = LocalDateTime::now,
    private val authorize: () -> String? = { null },
    private val onApplied: (Result.Applied) -> Unit = {},
) {
    sealed interface Result {
        data class Applied(val profileId: String, val importedCount: Int) : Result
        data class Rejected(val serviceMessage: String) : Result
        data class Failed(val error: Exception) : Result
        data object Unavailable : Result
    }

    private enum class State { Open, Writing, Closed }

    val baseline = repository.snapshot
    private val draft = newProfile?.let {
        require(it.id == targetId)
        val now = clock()
        TimetableProfile(it.id, it.name, settings = it.settings, currentWeek = 1, createdAt = now, lastUsedAt = now)
    }
    val target = draft ?: baseline.profiles.firstOrNull { it.id == targetId }
        ?: baseline.takeIf { it.profiles.isEmpty() && targetId == TimetableRepository.DEFAULT_PROFILE_ID }?.let {
            val now = clock()
            TimetableProfile(
                id = targetId,
                name = TimetableRepository.DEFAULT_PROFILE_NAME,
                settings = it.settings,
                currentWeek = it.currentWeek.toLong(),
                createdAt = now,
                lastUsedAt = now,
            )
        }
    private val state = AtomicReference(State.Open)
    @Volatile var appliedResult: Result.Applied? = null
        private set

    fun cancel() = state.compareAndSet(State.Open, State.Closed)

    fun confirm(confirmation: ImportReviewConfirmation, randomColorsEnabled: Boolean = false): Result {
        if (target == null || confirmation.targetId != targetId) return Result.Rejected("import_target_changed")
        if (!state.compareAndSet(State.Open, State.Writing)) return Result.Unavailable
        var importedCount = confirmation.courses.size
        try {
            authorize()?.let { return Result.Rejected(it) }
            val rejection = repository.commitCourseImport(
                baseline, targetId, draft, confirmation.editedSections,
                prepare = { profile ->
                    val plan = confirmation.takeUnless { it.mode == ImportReviewMode.Manual }
                        ?.planApply(profile.courses, randomColorsEnabled)
                    importedCount = plan?.importedCount ?: confirmation.courses.size
                    val courses = plan?.courses ?: (profile.courses + confirmation.courses)
                    profile.copy(
                        settings = profile.settings.copy(
                            semesterStartDate = confirmation.semesterStartDate,
                            semesterWeekCount = ImportFlowModel.nextSemesterWeekCount(confirmation.semesterWeekCount, courses),
                        ),
                        courses = courses,
                        scheduleItems = profile.scheduleItems.takeUnless { confirmation.mode == ImportReviewMode.Replace }.orEmpty(),
                        lastUsedAt = clock(),
                    )
                },
                onCommitted = {
                    state.set(State.Closed)
                    val applied = Result.Applied(targetId, importedCount)
                    appliedResult = applied
                    onApplied(applied)
                },
            )
            if (rejection != null) return Result.Rejected(rejection)
            return Result.Applied(targetId, importedCount).also { appliedResult = it }
        } catch (error: Exception) {
            if (state.get() == State.Closed) throw error
            return Result.Failed(error)
        } finally {
            state.compareAndSet(State.Writing, State.Open)
        }
    }
}
