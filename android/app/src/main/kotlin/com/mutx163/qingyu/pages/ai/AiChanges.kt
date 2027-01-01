package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.*
import com.mutx163.qingyu.course.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID

data class AiProposal(val id: String, val baseline: TimetableSnapshot, val before: TimetableProfile,
    val after: TimetableProfile, val changes: List<AiCommand>, val settingsPatch: Map<String, String>, val conflicts: List<Pair<AiTimeBlock, AiTimeBlock>>,
    val dateRules: List<ScheduleDateRule> = baseline.scheduleDateRules, val locationGroups: List<LocationTimeGroup> = baseline.locationTimeGroups) {
    fun toJson() = mapOf("id" to id, "profileId" to after.id, "before" to before.toJson(), "after" to after.toJson(),
        "diff" to (buildAiDiff(before, after, settingsPatch) + buildAiRuleDiff(baseline.scheduleDateRules, dateRules, baseline.locationTimeGroups, locationGroups)).map(AiDiffRow::toJson),
        "globalDateRules" to dateRules.takeIf { it != baseline.scheduleDateRules }?.map(ScheduleDateRule::toJson),
        "globalLocationGroups" to locationGroups.takeIf { it != baseline.locationTimeGroups }?.map(LocationTimeGroup::toJsonMap),
        "affectedProfiles" to baseline.profiles.map { mapOf("id" to it.id, "name" to it.name) }.takeIf { dateRules != baseline.scheduleDateRules || locationGroups != baseline.locationTimeGroups },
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
        val prepared = draft.profile()
        val week = when (before.settings.semesterStartDate != prepared.settings.semesterStartDate || changes.any { it.action == "sync_current_week" }) {
            true -> WeekCalculator.calendarWeekForDate(today.atStartOfDay(), prepared.settings.semesterStartDate, 1).toLong()
            false -> prepared.currentWeek
        }
        val after = prepared.copy(currentWeek = clampCurrentWeekToSettings(week, prepared.settings),
            courses = TimeSchemeLogic.syncCoursesWithEffectiveTimeSchemes(prepared.courses,
            baseline.timeSchemes, prepared.settings, draft.groups, draft.rules))
        val from = minOf(before.settings.semesterStartDate?.toLocalDate() ?: today, after.settings.semesterStartDate?.toLocalDate() ?: today)
        val end = maxOf((before.settings.semesterStartDate?.toLocalDate() ?: today).plusWeeks(before.settings.semesterWeekCount.toLong()),
            (after.settings.semesterStartDate?.toLocalDate() ?: today).plusWeeks(after.settings.semesterWeekCount.toLong())).minusDays(1)
        val existing = when (before.settings.semesterStartDate) {
            null -> emptySet()
            else -> AiCalendar.conflicts(AiCalendar.blocks(baseline, from, end)).map { it.first.id to it.second.id }.toSet()
        }
        val next = baseline.copy(profiles = baseline.profiles.filterNot { it.id == after.id } + after, courses = after.courses,
            scheduleItems = after.scheduleItems, settings = after.settings, scheduleDateRules = draft.rules, locationTimeGroups = draft.groups)
        val conflicts = when (after.settings.semesterStartDate) {
            null -> emptyList()
            else -> AiCalendar.conflicts(AiCalendar.blocks(next, from, end)).filter { (it.first.id to it.second.id) !in existing }
        }
        val result = AiProposal(UUID.randomUUID().toString(), baseline, before, after, changes, patch, conflicts, draft.rules, draft.groups)
        proposals[result.id] = result
        return result
    }

    @Synchronized fun apply(id: String, allowConflict: Boolean = false): String {
        val proposal = proposal(id)
        repository.rawStoredJson("ai_operation:$id")?.let { return decrypt(it) ?: error("ai_receipt_unavailable") }
        require(allowConflict || proposal.conflicts.isEmpty()) { "ai_conflict" }
        val receipt = MiniJson.encode(mapOf("id" to id, "status" to "applied", "profileId" to proposal.after.id,
            "before" to proposal.before.toJson(), "after" to proposal.after.toJson(), "settingsPatch" to proposal.settingsPatch,
            "beforeRules" to proposal.baseline.scheduleDateRules.map(ScheduleDateRule::toJson), "afterRules" to proposal.dateRules.map(ScheduleDateRule::toJson),
            "beforeGroups" to proposal.baseline.locationTimeGroups.map(LocationTimeGroup::toJsonMap), "afterGroups" to proposal.locationGroups.map(LocationTimeGroup::toJsonMap),
            "previousPatch" to proposal.settingsPatch.mapValues { (key, _) -> repository.settingsJson()[key]?.toString() ?: when (key) { "liveEnableBeforeClass" -> "true"; else -> "20" } }))
        require(repository.commitAgentProfile(proposal.baseline, proposal.after, id, encrypt(receipt), proposal.settingsPatch,
            proposal.dateRules.takeIf { it != proposal.baseline.scheduleDateRules },
            proposal.locationGroups.takeIf { it != proposal.baseline.locationTimeGroups })) { "ai_stale" }
        return receipt
    }

    @Synchronized fun operation(id: String): String = repository.rawStoredJson("ai_operation:undo:$id")?.let(decrypt)
        ?: repository.rawStoredJson("ai_operation:$id")?.let(decrypt) ?: MiniJson.encode(proposal(id).toJson())

    @Synchronized fun undo(id: String): String {
        val undoId = "undo:$id"
        repository.rawStoredJson("ai_operation:$undoId")?.let { return decrypt(it) ?: error("ai_receipt_unavailable") }
        val raw = repository.rawStoredJson("ai_operation:$id") ?: error("ai_proposal_missing")
        val receipt = MiniJson.parse(decrypt(raw) ?: error("ai_receipt_unavailable")) as Map<*, *>
        fun read(key: String) = TimetableProfile.fromJson((receipt[key] as Map<*, *>).entries.associate { it.key as String to it.value })
        val before = read("before")
        val after = read("after")
        val baseline = repository.snapshot
        // 回执经序列化保存，当前值按同一精度及旧备注兼容口径比较。
        val current = TimetableProfile.fromJson(AiCalendar.profile(baseline).toJson())
        require(current.id == after.id) { "ai_stale" }
        fun <T> restore(old: List<T>, applied: List<T>, now: List<T>, identity: (T) -> String,
            json: (T) -> Map<String, Any?>, decode: (Map<String, Any?>) -> T): List<T> {
            val oldMap = old.associateBy(identity)
            val newMap = applied.associateBy(identity)
            val changed = (oldMap.keys + newMap.keys).filter { oldMap[it] != newMap[it] }.toSet()
            val nowMap = now.associateBy(identity)
            val restored = changed.associateWith { id ->
                val previous = oldMap[id]
                val saved = newMap[id]
                val actual = nowMap[id]
                if (previous == null || saved == null) {
                    require(actual == saved) { "ai_stale" }
                    return@associateWith previous
                }
                require(actual != null) { "ai_stale" }
                val left = json(previous)
                val right = json(saved)
                val currentFields = json(actual)
                val fields = (left.keys + right.keys).filter { left[it] != right[it] && it != "updatedAt" }
                require(fields.all { currentFields[it] == right[it] }) { "ai_stale" }
                decode(currentFields + fields.associateWith { left[it] })
            }
            return now.mapNotNull { if (identity(it) in changed) restored[identity(it)] else it } +
                old.filter { identity(it) in changed && identity(it) !in nowMap }
        }
        val restored = current.copy(courses = restore(before.courses, after.courses, current.courses, { it.id }, Course::toJson, Course::fromJson),
            tasks = restore(before.tasks, after.tasks, current.tasks, { it.id }, CourseTask::toJson, CourseTask::fromJson),
            exams = restore(before.exams, after.exams, current.exams, { it.id }, Exam::toJson, Exam::fromJson),
            scheduleItems = restore(before.scheduleItems, after.scheduleItems, current.scheduleItems, { it.id }, ScheduleItem::toJson, ScheduleItem::fromJson),
            dayMoves = restore(before.dayMoves, after.dayMoves, current.dayMoves, { it.from.toString() }, DayMove::toJson, { DayMove(LocalDate.parse(it["from"] as String), LocalDate.parse(it["to"] as String)) }),
            currentWeek = when (before.currentWeek != after.currentWeek) {
                true -> { require(current.currentWeek == after.currentWeek) { "ai_stale" }; before.currentWeek }
                false -> current.currentWeek
            },
            settings = when (before.settings != after.settings) {
                true -> {
                    val old = before.settings.toJson()
                    val applied = after.settings.toJson()
                    val actual = current.settings.toJson()
                    val changed = (old.keys + applied.keys).filter { old[it] != applied[it] }
                    require(changed.all { actual[it] == applied[it] }) { "ai_stale" }
                    TimetableSettings.fromJson(actual + changed.associateWith { old[it] })
                }
                false -> current.settings
            })
        val removedCourses = current.courses.map { it.id }.toSet() - restored.courses.map { it.id }.toSet()
        val removedTasks = current.tasks.map { it.id }.toSet() - restored.tasks.map { it.id }.toSet()
        require(restored.tasks.none { it.courseId in removedCourses } && restored.exams.none { it.courseId in removedCourses }) { "ai_stale" }
        require(restored.scheduleItems.none { it.taskId in removedTasks }) { "ai_stale" }
        require(restored.tasks.filter { it !in current.tasks }.all { task -> task.courseId == null || restored.courses.any { it.id == task.courseId } ||
            current.tasks.any { it.id == task.id && it.courseId == task.courseId } }) { "ai_stale" }
        require(restored.exams.filter { it !in current.exams }.all { exam -> restored.courses.any { it.id == exam.courseId } ||
            current.exams.any { it.id == exam.id && it.courseId == exam.courseId } }) { "ai_stale" }
        if (restored.settings.semesterStartDate != null) {
            val from = restored.settings.semesterStartDate.toLocalDate()
            val to = from.plusWeeks(restored.settings.semesterWeekCount.toLong()).minusDays(1)
            fun conflictKeys(profile: TimetableProfile): Set<Set<String>> {
                val snapshot = baseline.copy(profiles = baseline.profiles.filterNot { it.id == profile.id } + profile,
                    courses = profile.courses, scheduleItems = profile.scheduleItems, settings = profile.settings)
                return AiCalendar.conflicts(AiCalendar.blocks(snapshot, from, to)).map { setOf(it.first.id, it.second.id) }.toSet()
            }
            val permitted = conflictKeys(current) + conflictKeys(before)
            require(conflictKeys(restored).all { it in permitted }) { "ai_conflict" }
        }
        val patch = (receipt["settingsPatch"] as Map<*, *>).entries.associate { it.key as String to it.value as String }
        require(patch.all { repository.settingsJson()[it.key]?.toString() == it.value }) { "ai_stale" }
        val previous = (receipt["previousPatch"] as Map<*, *>).entries.associate { it.key as String to it.value as String }
        fun maps(key: String): List<Map<String, Any?>> = (receipt[key] as? List<*>)?.map { (it as Map<*, *>).entries.associate { entry -> entry.key as String to entry.value } }.orEmpty()
        val beforeRules = maps("beforeRules").map(ScheduleDateRule::fromJson)
        val afterRules = maps("afterRules").map(ScheduleDateRule::fromJson)
        val beforeGroups = maps("beforeGroups").map(LocationTimeGroup::fromJson)
        val afterGroups = maps("afterGroups").map(LocationTimeGroup::fromJson)
        val rules = restore(beforeRules, afterRules, baseline.scheduleDateRules, { it.id }, ScheduleDateRule::toJson, ScheduleDateRule::fromJson)
        val groups = restore(beforeGroups, afterGroups, baseline.locationTimeGroups, { it.id }, LocationTimeGroup::toJsonMap, LocationTimeGroup::fromJson)
        require(com.mutx163.qingyu.calendar.ScheduleDateRuleLogic.validateRules(rules) == null) { "ai_conflict" }
        val result = MiniJson.encode(mapOf("id" to undoId, "status" to "undone", "profileId" to current.id))
        require(repository.commitAgentProfile(baseline, restored, undoId, encrypt(result), previous,
            rules.takeIf { it != baseline.scheduleDateRules }, groups.takeIf { it != baseline.locationTimeGroups })) { "ai_stale" }
        return result
    }

    private fun plan(command: AiCommand, snapshot: TimetableSnapshot, today: LocalDate): List<AiCommand> {
        val from = command.from ?: today
        val to = command.to ?: from.plusDays(6)
        require(to >= from && java.time.temporal.ChronoUnit.DAYS.between(from, to) <= 30) { "ai_date_range" }
        val busy = AiCalendar.blocks(snapshot, from, to).toMutableList()
        val result = mutableListOf<AiCommand>()
        for (task in command.changes) {
            val stored = task.taskId?.let { id -> AiCalendar.profile(snapshot).tasks.firstOrNull { it.id == id } ?: error("ai_target_missing") }
            val duration = task.minutes ?: stored?.estimatedMinutes ?: command.minutes ?: throw IllegalArgumentException("ai_duration_missing")
            val minimum = task.minimumMinutes ?: minOf(30, duration)
            require(minimum <= duration) { "ai_invalid_parameters" }
            val dueDate = task.date ?: stored?.dueDate?.toLocalDate()
            val dueTime = task.startTime ?: stored?.dueTime
            val limit = dueDate?.let { it.atTime(dueTime?.let(LocalTime::parse) ?: LocalTime.MAX) } ?: to.atTime(22, 0)
            var remaining = duration
            val now = LocalDateTime.now().takeIf { it.toLocalDate() == today } ?: today.atStartOfDay()
            for (slot in AiCalendar.freeSlots(busy, from, to, minimum)) {
                val start = maxOf(slot.start, now)
                val finish = minOf(slot.end, limit)
                val capacity = java.time.Duration.between(start, finish).toMinutes().toInt()
                val available = minOf(remaining, capacity)
                val allocated = when {
                    available < minimum -> 0
                    remaining > available && remaining - available < minimum -> available - (minimum - (remaining - available))
                    else -> available
                }
                if (allocated < minimum) continue
                val end = start.plusMinutes(allocated.toLong())
                result += task.copy(action = "add_schedule", name = task.name ?: stored?.title,
                    date = start.toLocalDate(), to = start.toLocalDate(), startTime = start.toLocalTime().toString(), endTime = end.toLocalTime().toString())
                busy += slot.copy(id = UUID.randomUUID().toString(), kind = "schedule", start = start, end = end)
                remaining -= allocated
                if (remaining == 0) break
            }
            require(remaining == 0) { "ai_no_free_time" }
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
                val occurrenceWeek = change.sourceDate?.let { date ->
                    val start = port.settings.semesterStartDate ?: error("ai_calendar_missing")
                    val week = WeekCalculator.getWeekIndex(date.atStartOfDay(), start)?.toInt() ?: 0
                    require(old != null && old.dayOfWeek == date.dayOfWeek.value && old.isInWeek(week)) { "ai_target_missing" }
                    week
                }
                val weeks = occurrenceWeek?.let(::listOf) ?: change.weeks ?: old?.activeWeeks ?: throw IllegalArgumentException("ai_weeks_missing")
                require(weeks.isNotEmpty() && weeks.all { it <= port.semesterWeekCount }) { "ai_weeks_missing" }
                val name = change.name ?: old?.name ?: throw IllegalArgumentException("ai_information_missing")
                val start = change.startSection ?: old?.startSection ?: throw IllegalArgumentException("ai_information_missing")
                val end = change.endSection ?: old?.endSection ?: start
                val day = change.dayOfWeek ?: old?.dayOfWeek ?: throw IllegalArgumentException("ai_information_missing")
                require(name.isNotBlank() && end >= start) { "ai_information_missing" }
                val changedSections = old != null && (start != old.startSection || end != old.endSection)
                val course = (old ?: Course(UUID.randomUUID().toString(), name, teacher = "", location = "", dayOfWeek = day,
                    startSection = start, endSection = end, startTime = "", endTime = "")).copy(name = name,
                    teacher = change.teacher ?: old?.teacher.orEmpty(), location = change.location ?: old?.location.orEmpty(),
                    dayOfWeek = day, startSection = start, endSection = end, startWeek = weeks.first(), endWeek = weeks.last(), customWeeks = weeks,
                    startTime = change.startTime ?: old?.startTime.orEmpty(), endTime = change.endTime ?: old?.endTime.orEmpty(),
                    hasCustomTime = change.hasCustomTime ?: (change.startTime != null && change.endTime != null || old?.hasCustomTime == true && !changedSections),
                    shortName = when ("shortName" in change.clearFields) { true -> null; false -> change.shortName ?: old?.shortName },
                    description = when ("description" in change.clearFields) { true -> null; false -> change.description ?: old?.description },
                    textColor = when ("textColor" in change.clearFields) { true -> null; false -> change.textColor ?: old?.textColor },
                    note = when ("note" in change.clearFields) { true -> null; false -> change.note ?: old?.note },
                    color = change.color ?: old?.color ?: "#2196F3", courseNature = change.courseNature ?: old?.courseNature ?: CourseNature.REQUIRED,
                    credit = change.credit ?: old?.credit.orEmpty(),
                    timeSchemeIdOverride = when ("schemeId" in change.clearFields) { true -> null; false -> change.schemeId ?: old?.timeSchemeIdOverride },
                    sessionNotes = when ("sessionNotes" in change.clearFields) { true -> null; false -> change.sessionNotes ?: old?.sessionNotes })
                require(course.timeSchemeIdOverride == null || port.snapshot.timeSchemes.any { it.id == course.timeSchemeIdOverride }) { "ai_target_missing" }
                if (occurrenceWeek != null) {
                    val original = requireNotNull(old)
                    val remaining = original.activeWeeks.filter { it != occurrenceWeek }
                    val occurrence = course.copy(id = when (remaining.isEmpty()) { true -> original.id; false -> UUID.randomUUID().toString() },
                        isOddWeek = false, isEvenWeek = false,
                        suspendedWeeks = course.suspendedWeeks?.filter { it == occurrenceWeek },
                        sessionNotes = course.sessionNotes?.filterKeys { it == occurrenceWeek })
                    if (remaining.isEmpty()) {
                        TimetableCourseService.update(port, occurrence)
                        return
                    }
                    TimetableCourseService.update(port, original.copy(startWeek = remaining.first(), endWeek = remaining.last(),
                        customWeeks = remaining, isOddWeek = false, isEvenWeek = false,
                        sessionNotes = original.sessionNotesExcludingWeek(occurrenceWeek)))
                    TimetableCourseService.add(port, occurrence)
                    TimetableCourseService.update(port, occurrence, previousSharedName = original.name)
                    port.tasks = port.tasks.map { task ->
                        when (task.courseId == original.id && task.sourceWeek == occurrenceWeek.toLong()) {
                            true -> task.copy(courseId = occurrence.id)
                            false -> task
                        }
                    }
                    return
                }
                when (old) { null -> TimetableCourseService.add(port, course); else -> TimetableCourseService.update(port, course) }
            }
            "delete_course" -> {
                val course = id?.let(port::getCourseById) ?: throw IllegalArgumentException("ai_target_missing")
                val date = change.sourceDate
                if (date == null) { TimetableCourseService.delete(port, course.id); return }
                require(date.dayOfWeek.value == course.dayOfWeek) { "ai_target_missing" }
                val semester = port.settings.semesterStartDate ?: error("ai_calendar_missing")
                CourseActionDispatcher.deleteOccurrence(port, course.id, WeekCalculator.getWeekIndex(date.atStartOfDay(), semester)?.toInt() ?: 0)
            }
            "add_course_group", "update_course_group" -> {
                require(change.changes.isNotEmpty() && change.changes.all { it.action in setOf("add_course", "update_course") }) { "ai_information_missing" }
                val original = id?.let(port::getCourseById)
                if (change.action == "update_course_group") require(original != null) { "ai_target_missing" }
                val before = port.courses
                val originalGroup = original?.let { CourseDomain.coursesSharingName(before, it.name) }.orEmpty()
                require(change.changes.mapNotNull { it.id }.distinct().size == change.changes.mapNotNull { it.id }.size) { "ai_invalid_parameters" }
                require(change.changes.all { it.id == null || originalGroup.any { course -> course.id == it.id } }) { "ai_target_missing" }
                val ids = change.changes.map { entry ->
                    val existingIds = port.courses.map { it.id }.toSet()
                    applyDraft(port, entry.copy(action = when (entry.id) { null -> "add_course"; else -> "update_course" },
                        name = change.name ?: original?.name ?: entry.name, shortName = change.shortName ?: entry.shortName,
                        description = change.description ?: entry.description, color = change.color ?: entry.color,
                        textColor = change.textColor ?: entry.textColor, credit = change.credit ?: entry.credit,
                        teacher = entry.teacher ?: change.teacher, location = entry.location ?: change.location,
                        schemeId = entry.schemeId ?: change.schemeId, weeks = entry.weeks ?: change.weeks, clearFields = entry.clearFields + change.clearFields,
                        courseNature = change.courseNature ?: entry.courseNature), today, patch)
                    entry.id ?: port.courses.single { it.id !in existingIds }.id
                }
                val courses = ids.map { target -> port.getCourseById(target) ?: error("ai_target_missing") }
                port.courses = before
                when (original) { null -> TimetableCourseService.addGroup(port, courses); else -> TimetableCourseService.updateGroup(port, original.name, courses) }
                val removedIds = originalGroup.map { it.id }.toSet() - ids.toSet()
                port.exams = port.exams.filterNot { it.courseId in removedIds }
            }
            "delete_course_group" -> {
                val course = id?.let(port::getCourseById) ?: error("ai_target_missing")
                TimetableCourseService.deleteGroup(port, course.name)
            }
            "apply_course_template" -> {
                val target = id?.let(port::getCourseById) ?: error("ai_target_missing")
                val template = change.templateId?.let(port::getCourseById) ?: error("ai_target_missing")
                val group = CourseDomain.coursesSharingName(port.courses, target.name)
                TimetableCourseService.updateGroup(port, target.name, group.map {
                    CourseDomain.applySharedFields(it, template).copy(teacher = template.teacher, location = template.location)
                })
            }
            "set_course_notes" -> {
                val course = id?.let(port::getCourseById) ?: error("ai_target_missing")
                val date = change.sourceDate ?: error("ai_information_missing")
                val semester = port.settings.semesterStartDate ?: error("ai_calendar_missing")
                val week = WeekCalculator.getWeekIndex(date.atStartOfDay(), semester)?.toInt() ?: 0
                require(course.dayOfWeek == date.dayOfWeek.value && course.isInWeek(week)) { "ai_target_missing" }
                CourseActionDispatcher.saveCourseNotes(port, course.id, week,
                    when ("description" in change.clearFields) { true -> null; false -> change.description ?: course.description },
                    when ("note" in change.clearFields) { true -> null; false -> change.note ?: course.sessionNoteForWeek(week)?.text })
                if (change.hasHomework != null) {
                    val updated = requireNotNull(port.getCourseById(course.id))
                    val note = (updated.sessionNoteForWeek(week) ?: CourseSessionNote()).copy(hasHomework = change.hasHomework)
                    TimetableCourseService.update(port, updated.copy(sessionNotes = updated.withSessionNote(week, note.normalizedOrNull)))
                }
            }
            "move_course" -> {
                val source = change.sourceDate ?: throw IllegalArgumentException("ai_information_missing")
                val target = change.date ?: throw IllegalArgumentException("ai_information_missing")
                val semester = port.settings.semesterStartDate ?: throw IllegalArgumentException("ai_calendar_missing")
                val course = id?.let(port::getCourseById) ?: throw IllegalArgumentException("ai_target_missing")
                require(course.dayOfWeek == source.dayOfWeek.value) { "ai_target_missing" }
                if (course.hasCustomTime) port.courses = port.courses.map {
                    when (it.id == course.id) { true -> it.copy(hasCustomTime = false); false -> it }
                }
                CourseActionDispatcher.rescheduleOccurrence(port, course.id,
                    WeekCalculator.getWeekIndex(source.atStartOfDay(), semester)?.toInt() ?: 0,
                    WeekCalculator.getWeekIndex(target.atStartOfDay(), semester)?.toInt() ?: 0,
                    target.dayOfWeek.value, change.startSection ?: course.startSection, change.endSection ?: course.endSection, change.location)
            }
            "suspend_course", "resume_course" -> {
                val course = id?.let(port::getCourseById) ?: throw IllegalArgumentException("ai_target_missing")
                val weeks = change.weeks ?: throw IllegalArgumentException("ai_weeks_missing")
                require(weeks.isNotEmpty() && weeks.all { it <= port.semesterWeekCount && course.isInWeek(it) }) { "ai_weeks_missing" }
                val suspended = when (change.action) { "suspend_course" -> (course.suspendedWeeks.orEmpty() + weeks).distinct(); else -> course.suspendedWeeks.orEmpty() - weeks.toSet() }
                TimetableCourseService.update(port, course.copy(suspendedWeeks = suspended.takeIf { it.isNotEmpty() }))
            }
            "add_task", "update_task" -> {
                val old = port.tasks.firstOrNull { it.id == id }
                if (change.action == "update_task") require(old != null) { "ai_target_missing" }
                val task = (old ?: CourseTask(UUID.randomUUID().toString(), "", courseId = id,
                    createdAt = now, updatedAt = now)).copy(title = change.name ?: old?.title.orEmpty(),
                    isCompleted = change.completed ?: old?.isCompleted ?: false,
                    courseId = when ("courseId" in change.clearFields) { true -> null; false -> change.courseId ?: old?.courseId ?: id.takeIf { old == null } },
                    sourceWeek = when ("sourceWeek" in change.clearFields) { true -> null; false -> change.sourceWeek?.toLong() ?: old?.sourceWeek },
                    note = when ("note" in change.clearFields) { true -> null; false -> change.note ?: old?.note },
                    dueDate = when ("date" in change.clearFields) { true -> null; false -> change.date?.atStartOfDay() ?: old?.dueDate },
                    dueTime = when ("startTime" in change.clearFields || "date" in change.clearFields) { true -> null; false -> change.startTime ?: old?.dueTime },
                    estimatedMinutes = when ("minutes" in change.clearFields) { true -> null; false -> change.minutes ?: old?.estimatedMinutes },
                    isUserEdited = true, updatedAt = now)
                require(task.title.isNotBlank()) { "ai_information_missing" }
                require(task.dueTime == null || task.dueDate != null) { "ai_information_missing" }
                when (old) { null -> TimetableCourseService.addTask(port, task); else -> TimetableCourseService.updateTask(port, task) }
            }
            "delete_task" -> {
                require(id != null && port.tasks.any { it.id == id }) { "ai_target_missing" }
                TimetableCourseService.deleteTask(port, id)
                port.scheduleItems = port.scheduleItems.filterNot { it.taskId == id && it.startDate.toLocalDate() >= today }
            }
            "add_exam", "update_exam", "delete_exam" -> {
                val service = TimetableExamService(CoursePortExamAdapter(port)) { now }
                if (change.action == "delete_exam") { require(id != null && port.exams.any { it.id == id }) { "ai_target_missing" }; service.deleteExam(id); return }
                val old = port.exams.firstOrNull { it.id == id }
                if (change.action == "update_exam") require(old != null) { "ai_target_missing" }
                val exam = (old ?: Exam(UUID.randomUUID().toString(), id ?: "", change.name.orEmpty(), now, "", "", createdAt = now, updatedAt = now))
                    .copy(name = change.name ?: old?.name.orEmpty(), dateTime = change.date?.atStartOfDay() ?: old?.dateTime ?: now,
                        startTime = change.startTime ?: old?.startTime ?: throw IllegalArgumentException("ai_information_missing"),
                        endTime = change.endTime ?: old?.endTime ?: throw IllegalArgumentException("ai_information_missing"),
                        courseId = change.courseId ?: old?.courseId ?: id.orEmpty(),
                        location = when ("location" in change.clearFields) { true -> null; false -> change.location ?: old?.location },
                        note = when ("note" in change.clearFields) { true -> null; false -> change.note ?: old?.note },
                        seatNumber = when ("seatNumber" in change.clearFields) { true -> null; false -> change.seatNumber ?: old?.seatNumber },
                        reminderPreset = change.reminderPreset ?: old?.reminderPreset ?: ExamReminderPreset.DAY_1_AND_HOUR_1,
                        customReminderMinutes = change.customReminderMinutes ?: old?.customReminderMinutes.orEmpty(), updatedAt = now)
                require(change.date != null || old != null) { "ai_information_missing" }
                require(com.mutx163.qingyu.pages.exam.AddExamLogic.resolveSaveBlocker(
                    com.mutx163.qingyu.pages.exam.AddExamLogic.initialState(exam, now)) == null) { "ai_invalid_parameters" }
                require(port.courses.any { it.id == exam.courseId }) { "ai_target_missing" }
                when (old) { null -> service.addExam(exam); else -> service.updateExam(exam) }
            }
            "add_schedule", "update_schedule", "delete_schedule" -> {
                val old = port.scheduleItems.firstOrNull { it.id == id }
                if (change.action == "delete_schedule") {
                    require(old != null) { "ai_target_missing" }
                    when (val date = change.sourceDate) { null -> ScheduleItemService.delete(port, old.id); else -> ScheduleItemService.deleteOccurrence(port, old.id, date.atStartOfDay()) }
                    return
                }
                if (change.action == "update_schedule") require(old != null) { "ai_target_missing" }
                val date = change.date?.atStartOfDay() ?: old?.startDate ?: throw IllegalArgumentException("ai_information_missing")
                val item = (old ?: ScheduleItem(UUID.randomUUID().toString(), "", startDate = date, endDate = date, startTime = "", endTime = "", createdAt = now, updatedAt = now))
                    .copy(title = change.name ?: old?.title.orEmpty(), startDate = date, endDate = change.to?.atStartOfDay() ?: old?.endDate ?: date,
                        startTime = change.startTime ?: old?.startTime ?: throw IllegalArgumentException("ai_information_missing"),
                        endTime = change.endTime ?: old?.endTime ?: throw IllegalArgumentException("ai_information_missing"),
                        note = when ("note" in change.clearFields) { true -> null; false -> change.note ?: old?.note },
                        location = when ("location" in change.clearFields) { true -> null; false -> change.location ?: old?.location },
                        taskId = when ("taskId" in change.clearFields) { true -> null; false -> change.taskId ?: old?.taskId },
                        color = change.color ?: old?.color ?: "#5B9CF6",
                        reminderMinutesBefore = when ("reminderMinutesBefore" in change.clearFields) { true -> null; false -> change.reminderMinutesBefore?.toLong() ?: old?.reminderMinutesBefore },
                        enabled = change.enabled ?: old?.enabled ?: true, updatedAt = now,
                        recurrence = change.recurrence?.let(ScheduleRecurrence::fromValue) ?: old?.recurrence ?: ScheduleRecurrence.NONE)
                require(item.title.isNotBlank() && item.endDate >= item.startDate) { "ai_information_missing" }
                require(item.endDate.toLocalDate() > item.startDate.toLocalDate() || item.endTime > item.startTime) { "ai_invalid_parameters" }
                require(item.taskId == null || port.tasks.any { it.id == item.taskId }) { "ai_target_missing" }
                if (old != null && change.sourceDate != null) {
                    ScheduleItemService.updateOccurrence(port, old.id, change.sourceDate.atStartOfDay(), item, change.date != null)
                    return
                }
                when (old) { null -> ScheduleItemService.add(port, item); else -> ScheduleItemService.update(port, item) }
            }
            "sync_current_week" -> require(port.settings.semesterStartDate != null) { "ai_calendar_missing" }
            "update_setting" -> when (change.setting) {
                "semesterStartDate" -> port.settings = port.settings.copy(semesterStartDate = LocalDate.parse(change.value).atStartOfDay())
                "semesterWeekCount" -> { val weeks = change.value?.toInt() ?: 0; require(weeks in 1..30) { "ai_invalid_parameters" }; port.settings = port.settings.copy(semesterWeekCount = weeks) }
                "liveEnableBeforeClass" -> { change.value?.toBooleanStrict() ?: error("ai_information_missing"); patch[change.setting] = change.value }
                "liveShowBeforeClassMinutes" -> { require(change.value?.toInt() in 1..60) { "ai_invalid_parameters" }; patch[change.setting] = requireNotNull(change.value) }
                else -> throw IllegalArgumentException("ai_unknown_setting")
            }
            "day_move" -> { val move = DayMove(requireNotNull(change.from), requireNotNull(change.to)); require(DayMoveSchedule(port.courses, port.settings, port.moves, port.snapshot.timeSchemes, port.snapshot.scheduleDateRules, port.snapshot.locationTimeGroups).preview(move, false).issue == null) { "ai_conflict" }; port.moves = port.moves + move }
            "cancel_day_move" -> {
                require(port.moves.any { it.from == change.from }) { "ai_target_missing" }
                port.moves = port.moves.filterNot { it.from == change.from }
            }
            "set_sections" -> {
                val sections = change.sections ?: error("ai_information_missing")
                require(validateSectionTimes(sections) == null && port.courses.filterNot { it.hasCustomTime || it.timeSchemeIdOverride != null }.all { it.endSection <= sections.size }) { "ai_time_unknown" }
                port.settings = port.settings.copy(sections = sections, activeTimeSchemeId = null)
            }
            "apply_time_scheme" -> {
                val scheme = port.snapshot.timeSchemes.firstOrNull { it.id == change.schemeId } ?: error("ai_target_missing")
                require(port.courses.filterNot { it.hasCustomTime || it.timeSchemeIdOverride != null }.all { it.endSection <= scheme.sections.size }) { "ai_time_unknown" }
                port.settings = port.settings.copy(sections = scheme.sections, activeTimeSchemeId = scheme.id)
            }
            "upsert_date_rule" -> {
                val rule = change.dateRule ?: error("ai_information_missing")
                require(port.snapshot.timeSchemes.any { it.id == rule.timeSchemeId }) { "ai_target_missing" }
                val updated = rule.copy(id = rule.id.ifBlank { UUID.randomUUID().toString() })
                val rules = port.rules.filterNot { it.id == updated.id } + updated
                require(com.mutx163.qingyu.calendar.ScheduleDateRuleLogic.validateRules(rules) == null) { "ai_invalid_parameters" }
                port.rules = rules
            }
            "delete_date_rule" -> { require(port.rules.any { it.id == id }) { "ai_target_missing" }; port.rules = port.rules.filterNot { it.id == id } }
            "upsert_location_group" -> {
                val group = change.locationGroup ?: error("ai_information_missing")
                val original = port.groups.firstOrNull { it.id == group.id }
                val controller = com.mutx163.qingyu.pages.time_scheme.LocationTimeGroupController(port.groups,
                    port.snapshot.timeSchemes.map { com.mutx163.qingyu.pages.time_scheme.LocationTimeSchemeOption(it.id, it.name) },
                    idFactory = { group.id.ifBlank { UUID.randomUUID().toString() } })
                val result = controller.save(com.mutx163.qingyu.pages.time_scheme.LocationTimeGroupDraft(original?.id,
                    group.name, group.timeSchemeId, group.enabled, group.keywords))
                require(result is com.mutx163.qingyu.pages.time_scheme.LocationTimeGroupChange.Applied) { "ai_invalid_parameters" }
                port.groups = result.groups.map { item ->
                    when (item.id == result.target?.id && "priority" in change.locationGroupFields) {
                        true -> item.copy(priority = group.priority)
                        false -> item
                    }
                }
            }
            "delete_location_group" -> { require(port.groups.any { it.id == id }) { "ai_target_missing" }; port.groups = port.groups.filterNot { it.id == id } }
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
        var rules = snapshot.scheduleDateRules
        var groups = snapshot.locationTimeGroups
        override val semesterWeekCount get() = settings.semesterWeekCount
        fun profile() = original.copy(courses = courses, tasks = tasks, exams = exams, scheduleItems = scheduleItems, settings = settings, dayMoves = moves)
        override fun getCourseById(id: String) = courses.firstOrNull { it.id == id }
        override fun syncCourseWithEffectiveTimeScheme(course: Course): Course {
            if (course.hasCustomTime) return course
            val clock = TimeSchemePreview(snapshot.copy(scheduleDateRules = rules, locationTimeGroups = groups)).resolve(profile(), course, null)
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
