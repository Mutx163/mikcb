package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.*
import com.mutx163.qingyu.course.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID

data class AiProposal(val id: String, val baseline: TimetableSnapshot, val before: TimetableProfile,
    val after: TimetableProfile, val changes: List<AiCommand>, val settingsPatch: Map<String, String>, val conflicts: List<Pair<AiTimeBlock, AiTimeBlock>>) {
    fun toJson() = mapOf("id" to id, "profileId" to after.id, "before" to before.toJson(), "after" to after.toJson(),
        "conflicts" to conflicts.map { mapOf("left" to it.first.toJson(), "right" to it.second.toJson()) }, "status" to "pending")
}

class AiChanges(private val repository: TimetableRepository, private val encrypt: (String) -> String,
    private val decrypt: (String) -> String?) {
    private val proposals = linkedMapOf<String, AiProposal>()

    @Synchronized fun proposal(id: String): AiProposal = proposals[id] ?: error("ai_proposal_missing")

    @Synchronized fun prepare(command: AiCommand, today: LocalDate): AiProposal {
        val baseline = repository.snapshot
        val before = AiCalendar.profile(baseline)
        require(!before.isPartnerImported) { "ai_read_only" }
        val draft = DraftPort(repository, baseline, before)
        val changes = when (command.action) {
            "propose_study_plan" -> plan(command, baseline, today)
            "propose_changes" -> command.changes
            else -> listOf(command)
        }
        require(changes.isNotEmpty()) { "ai_no_changes" }
        val patch = linkedMapOf<String, String>()
        for (change in changes) applyDraft(draft, change, today, patch)
        val after = draft.profile()
        val from = before.settings.semesterStartDate?.toLocalDate() ?: today
        val end = from.plusWeeks(after.settings.semesterWeekCount.toLong()).minusDays(1)
        val existing = when (before.settings.semesterStartDate) {
            null -> emptySet()
            else -> AiCalendar.conflicts(AiCalendar.blocks(baseline, from, end)).map { it.first.id to it.second.id }.toSet()
        }
        val next = baseline.copy(profiles = baseline.profiles.filterNot { it.id == after.id } + after, courses = after.courses,
            scheduleItems = after.scheduleItems, settings = after.settings)
        val conflicts = when (after.settings.semesterStartDate) {
            null -> emptyList()
            else -> AiCalendar.conflicts(AiCalendar.blocks(next, from, end)).filter { (it.first.id to it.second.id) !in existing }
        }
        val result = AiProposal(UUID.randomUUID().toString(), baseline, before, after, changes, patch, conflicts)
        proposals[result.id] = result
        return result
    }

    @Synchronized fun apply(id: String, allowConflict: Boolean = false): String {
        val proposal = proposal(id)
        repository.rawStoredJson("ai_operation:$id")?.let { return decrypt(it) ?: error("ai_receipt_unavailable") }
        require(allowConflict || proposal.conflicts.isEmpty()) { "ai_conflict" }
        val receipt = MiniJson.encode(mapOf("id" to id, "status" to "applied", "profileId" to proposal.after.id,
            "before" to proposal.before.toJson(), "after" to proposal.after.toJson(), "settingsPatch" to proposal.settingsPatch,
            "previousPatch" to proposal.settingsPatch.mapValues { (key, _) -> repository.settingsJson()[key]?.toString() ?: when (key) { "liveEnableBeforeClass" -> "true"; else -> "20" } }))
        require(repository.commitAgentProfile(proposal.baseline, proposal.after, id, encrypt(receipt), proposal.settingsPatch)) { "ai_stale" }
        return receipt
    }

    @Synchronized fun operation(id: String): String = repository.rawStoredJson("ai_operation:$id")?.let(decrypt)
        ?: MiniJson.encode(proposal(id).toJson())

    @Synchronized fun undo(id: String): String {
        val undoId = "undo:$id"
        repository.rawStoredJson("ai_operation:$undoId")?.let { return decrypt(it) ?: error("ai_receipt_unavailable") }
        val raw = repository.rawStoredJson("ai_operation:$id") ?: error("ai_proposal_missing")
        val receipt = MiniJson.parse(decrypt(raw) ?: error("ai_receipt_unavailable")) as Map<*, *>
        fun read(key: String) = TimetableProfile.fromJson((receipt[key] as Map<*, *>).entries.associate { it.key as String to it.value })
        val before = read("before")
        val after = read("after")
        val baseline = repository.snapshot
        val current = AiCalendar.profile(baseline)
        require(current.id == after.id) { "ai_stale" }
        fun <T> restore(old: List<T>, applied: List<T>, now: List<T>, identity: (T) -> String): List<T> {
            val oldMap = old.associateBy(identity)
            val newMap = applied.associateBy(identity)
            val changed = (oldMap.keys + newMap.keys).filter { oldMap[it] != newMap[it] }.toSet()
            val nowMap = now.associateBy(identity)
            require(changed.all { nowMap[it] == newMap[it] }) { "ai_stale" }
            return now.filter { identity(it) !in changed } + old.filter { identity(it) in changed }
        }
        val restored = current.copy(courses = restore(before.courses, after.courses, current.courses) { it.id },
            tasks = restore(before.tasks, after.tasks, current.tasks) { it.id }, exams = restore(before.exams, after.exams, current.exams) { it.id },
            scheduleItems = restore(before.scheduleItems, after.scheduleItems, current.scheduleItems) { it.id },
            dayMoves = restore(before.dayMoves, after.dayMoves, current.dayMoves) { it.from.toString() },
            settings = when (before.settings != after.settings) { true -> { require(current.settings == after.settings) { "ai_stale" }; before.settings }; false -> current.settings })
        require(restored.tasks.all { task -> task.courseId == null || restored.courses.any { it.id == task.courseId } } &&
            restored.exams.all { exam -> restored.courses.any { it.id == exam.courseId } }) { "ai_stale" }
        val patch = (receipt["settingsPatch"] as Map<*, *>).entries.associate { it.key as String to it.value as String }
        require(patch.all { repository.settingsJson()[it.key]?.toString() == it.value }) { "ai_stale" }
        val previous = (receipt["previousPatch"] as Map<*, *>).entries.associate { it.key as String to it.value as String }
        val result = MiniJson.encode(mapOf("id" to undoId, "status" to "undone", "profileId" to current.id))
        require(repository.commitAgentProfile(baseline, restored, undoId, encrypt(result), previous)) { "ai_stale" }
        return result
    }

    private fun plan(command: AiCommand, snapshot: TimetableSnapshot, today: LocalDate): List<AiCommand> {
        val from = command.from ?: today
        val to = command.to ?: from.plusDays(6)
        require(to >= from && java.time.temporal.ChronoUnit.DAYS.between(from, to) <= 30) { "ai_date_range" }
        val busy = AiCalendar.blocks(snapshot, from, to).toMutableList()
        val result = mutableListOf<AiCommand>()
        for (task in command.changes) {
            val duration = task.minutes ?: command.minutes ?: throw IllegalArgumentException("ai_duration_missing")
            val limit = task.date?.let { it.atTime(task.startTime?.let(LocalTime::parse) ?: LocalTime.MAX) } ?: to.atTime(22, 0)
            val slot = AiCalendar.freeSlots(busy, from, to, duration).firstOrNull { it.start.plusMinutes(duration.toLong()) <= minOf(it.end, limit) }
                ?: throw IllegalArgumentException("ai_no_free_time")
            val end = slot.start.plusMinutes(duration.toLong())
            result += task.copy(action = "add_schedule", date = slot.start.toLocalDate(), to = slot.start.toLocalDate(),
                startTime = slot.start.toLocalTime().toString(), endTime = end.toLocalTime().toString())
            busy += slot.copy(id = UUID.randomUUID().toString(), kind = "schedule", end = end)
        }
        return result
    }

    private fun applyDraft(port: DraftPort, change: AiCommand, today: LocalDate, patch: MutableMap<String, String>) {
        val now = today.atStartOfDay()
        val id = change.id
        when (change.action) {
            "add_course", "update_course" -> {
                val old = id?.let(port::getCourseById)
                if (change.action == "update_course") require(old != null) { "ai_target_missing" }
                val weeks = change.weeks ?: old?.activeWeeks ?: throw IllegalArgumentException("ai_weeks_missing")
                require(weeks.isNotEmpty() && weeks.all { it <= port.semesterWeekCount }) { "ai_weeks_missing" }
                val name = change.name ?: old?.name ?: throw IllegalArgumentException("ai_information_missing")
                val start = change.startSection ?: old?.startSection ?: throw IllegalArgumentException("ai_information_missing")
                val end = change.endSection ?: old?.endSection ?: start
                val day = change.dayOfWeek ?: old?.dayOfWeek ?: throw IllegalArgumentException("ai_information_missing")
                require(name.isNotBlank() && end >= start) { "ai_information_missing" }
                val course = (old ?: Course(UUID.randomUUID().toString(), name, teacher = "", location = "", dayOfWeek = day,
                    startSection = start, endSection = end, startTime = "", endTime = "")).copy(name = name,
                    teacher = change.teacher ?: old?.teacher.orEmpty(), location = change.location ?: old?.location.orEmpty(),
                    dayOfWeek = day, startSection = start, endSection = end, startWeek = weeks.first(), endWeek = weeks.last(), customWeeks = weeks,
                    note = change.note ?: old?.note, startTime = change.startTime ?: old?.startTime.orEmpty(), endTime = change.endTime ?: old?.endTime.orEmpty(),
                    hasCustomTime = change.startTime != null && change.endTime != null || old?.hasCustomTime == true)
                when (old) { null -> TimetableCourseService.add(port, course); else -> TimetableCourseService.update(port, course) }
            }
            "delete_course" -> { require(id != null && port.getCourseById(id) != null) { "ai_target_missing" }; TimetableCourseService.delete(port, id) }
            "move_course" -> {
                val source = change.sourceDate ?: throw IllegalArgumentException("ai_information_missing")
                val target = change.date ?: throw IllegalArgumentException("ai_information_missing")
                val semester = port.settings.semesterStartDate ?: throw IllegalArgumentException("ai_calendar_missing")
                val course = id?.let(port::getCourseById) ?: throw IllegalArgumentException("ai_target_missing")
                require(course.dayOfWeek == source.dayOfWeek.value) { "ai_target_missing" }
                CourseActionDispatcher.rescheduleOccurrence(port, course.id,
                    WeekCalculator.getWeekIndex(source.atStartOfDay(), semester)?.toInt() ?: 0,
                    WeekCalculator.getWeekIndex(target.atStartOfDay(), semester)?.toInt() ?: 0,
                    target.dayOfWeek.value, change.startSection ?: course.startSection, change.endSection ?: course.endSection, change.location)
            }
            "suspend_course", "resume_course" -> {
                val course = id?.let(port::getCourseById) ?: throw IllegalArgumentException("ai_target_missing")
                val weeks = change.weeks ?: throw IllegalArgumentException("ai_weeks_missing")
                val suspended = when (change.action) { "suspend_course" -> (course.suspendedWeeks.orEmpty() + weeks).distinct(); else -> course.suspendedWeeks.orEmpty() - weeks.toSet() }
                TimetableCourseService.update(port, course.copy(suspendedWeeks = suspended.takeIf { it.isNotEmpty() }))
            }
            "add_task", "update_task" -> {
                val old = port.tasks.firstOrNull { it.id == id }
                if (change.action == "update_task") require(old != null) { "ai_target_missing" }
                val task = (old ?: CourseTask(UUID.randomUUID().toString(), "", courseId = id,
                    createdAt = now, updatedAt = now)).copy(title = change.name ?: old?.title.orEmpty(), note = change.note ?: old?.note,
                    dueDate = change.date?.atStartOfDay() ?: old?.dueDate, dueTime = change.startTime ?: old?.dueTime,
                    estimatedMinutes = change.minutes ?: old?.estimatedMinutes, isCompleted = change.completed ?: old?.isCompleted ?: false,
                    isUserEdited = true, updatedAt = now)
                require(task.title.isNotBlank()) { "ai_information_missing" }
                when (old) { null -> TimetableCourseService.addTask(port, task); else -> TimetableCourseService.updateTask(port, task) }
            }
            "delete_task" -> { require(id != null && port.tasks.any { it.id == id }) { "ai_target_missing" }; TimetableCourseService.deleteTask(port, id) }
            "add_exam", "update_exam", "delete_exam" -> {
                val service = TimetableExamService(CoursePortExamAdapter(port)) { now }
                if (change.action == "delete_exam") { require(id != null && port.exams.any { it.id == id }) { "ai_target_missing" }; service.deleteExam(id); return }
                val old = port.exams.firstOrNull { it.id == id }
                if (change.action == "update_exam") require(old != null) { "ai_target_missing" }
                val exam = (old ?: Exam(UUID.randomUUID().toString(), id ?: "", change.name.orEmpty(), now, "", "", createdAt = now, updatedAt = now))
                    .copy(name = change.name ?: old?.name.orEmpty(), dateTime = change.date?.atStartOfDay() ?: old?.dateTime ?: now,
                        startTime = change.startTime ?: old?.startTime ?: throw IllegalArgumentException("ai_information_missing"),
                        endTime = change.endTime ?: old?.endTime ?: throw IllegalArgumentException("ai_information_missing"), location = change.location ?: old?.location, note = change.note ?: old?.note)
                require(change.date != null || old != null) { "ai_information_missing" }
                when (old) { null -> service.addExam(exam); else -> service.updateExam(exam) }
            }
            "add_schedule", "update_schedule", "delete_schedule" -> {
                val old = port.scheduleItems.firstOrNull { it.id == id }
                if (change.action == "delete_schedule") { require(old != null) { "ai_target_missing" }; ScheduleItemService.delete(port, old.id); return }
                if (change.action == "update_schedule") require(old != null) { "ai_target_missing" }
                val date = change.date?.atStartOfDay() ?: old?.startDate ?: throw IllegalArgumentException("ai_information_missing")
                val item = (old ?: ScheduleItem(UUID.randomUUID().toString(), "", startDate = date, endDate = date, startTime = "", endTime = "", createdAt = now, updatedAt = now))
                    .copy(title = change.name ?: old?.title.orEmpty(), startDate = date, endDate = change.to?.atStartOfDay() ?: old?.endDate ?: date,
                        startTime = change.startTime ?: old?.startTime ?: throw IllegalArgumentException("ai_information_missing"),
                        endTime = change.endTime ?: old?.endTime ?: throw IllegalArgumentException("ai_information_missing"), location = change.location ?: old?.location,
                        note = change.note ?: old?.note, taskId = old?.taskId ?: id?.takeIf { task -> port.tasks.any { it.id == task } })
                require(item.title.isNotBlank() && item.endDate >= item.startDate) { "ai_information_missing" }
                when (old) { null -> ScheduleItemService.add(port, item); else -> ScheduleItemService.update(port, item) }
            }
            "update_setting" -> when (change.setting) {
                "semesterStartDate" -> port.settings = port.settings.copy(semesterStartDate = LocalDate.parse(change.value).atStartOfDay())
                "semesterWeekCount" -> { val weeks = change.value?.toInt() ?: 0; require(weeks in 1..30) { "ai_invalid_parameters" }; port.settings = port.settings.copy(semesterWeekCount = weeks) }
                "liveEnableBeforeClass" -> { change.value?.toBooleanStrict() ?: error("ai_information_missing"); patch[change.setting] = change.value }
                "liveShowBeforeClassMinutes" -> { require(change.value?.toInt() in 1..60) { "ai_invalid_parameters" }; patch[change.setting] = requireNotNull(change.value) }
                else -> throw IllegalArgumentException("ai_unknown_setting")
            }
            "day_move" -> { val move = DayMove(requireNotNull(change.from), requireNotNull(change.to)); require(DayMoveSchedule(port.courses, port.settings, port.moves, port.snapshot.timeSchemes, port.snapshot.scheduleDateRules, port.snapshot.locationTimeGroups).preview(move, false).issue == null) { "ai_conflict" }; port.moves = port.moves + move }
            else -> throw IllegalArgumentException("ai_unknown_action")
        }
    }

    private class DraftPort(repository: TimetableRepository, val snapshot: TimetableSnapshot, private val original: TimetableProfile) :
        TimetableCoursePort by repository, TimetableScheduleItemPort by repository {
        override var courses = original.courses
        override var tasks = original.tasks
        override var exams = original.exams
        override var profiles = snapshot.profiles
        override var scheduleItems = original.scheduleItems
        var settings = original.settings
        var moves = original.dayMoves
        override val semesterWeekCount get() = settings.semesterWeekCount
        fun profile() = original.copy(courses = courses, tasks = tasks, exams = exams, scheduleItems = scheduleItems, settings = settings, dayMoves = moves)
        override fun getCourseById(id: String) = courses.firstOrNull { it.id == id }
        override fun syncCourseWithEffectiveTimeScheme(course: Course): Course {
            if (course.hasCustomTime) return course
            val clock = TimeSchemePreview(snapshot).resolve(profile(), course, null)
            require(!clock.estimated) { "ai_time_unknown" }
            val time = clock.clock ?: error("ai_time_unknown")
            return course.copy(startTime = time.startTime, endTime = time.endTime)
        }
        override fun initialize() = Unit
        override fun persistActiveProfileState() = Unit
        override fun notifyStateChanged() = Unit
        override fun syncExamReminders() = Unit
        override fun updateLiveActivity() = Unit
        override fun clearCurrentLiveCourseId() = Unit
        override fun recordTeacher(teacher: String) = Unit
        override fun recordLocation(location: String) = Unit
        override fun logEvent(name: String, parameters: Map<String, Any>) = Unit
    }
}
