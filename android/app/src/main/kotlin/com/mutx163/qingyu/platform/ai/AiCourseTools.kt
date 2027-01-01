package com.mutx163.qingyu.platform.ai

import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.course.AddCourseFormLogic
import com.mutx163.qingyu.pages.course.AddCourseTemplateLogic
import com.mutx163.qingyu.pages.schedule.kScheduleQuickPresets
import com.mutx163.qingyu.pages.schedule.resolveSchedulePresetWindow
import com.mutx163.qingyu.pages.schedule.scheduleQuickPresetTitle
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.CancellationException

class AiCourseTools(
    private val repository: TimetableRepository,
    private val changes: AiChanges,
    private val host: AiHostActions,
) : AiToolProvider {
    override fun definitions(context: AiExecutionContext) = listOf(
        AiToolDefinition("timetable_query", "Query full original courses, tasks, exams, schedules, clocks, free slots and conflicts. Query real IDs first. query_schedule returns derived occurrences; query_courses returns editable original rows.", schema, AiCapabilityScope.PROFILE,
            access = AiToolAccess(setOf(AiDataPermission.READ_TIMETABLE)),
            actionAccess = queries.associateWith { AiToolAccess(setOf(when (it) { "query_settings" -> AiDataPermission.READ_SETTINGS; else -> AiDataPermission.READ_TIMETABLE })) }),
        AiToolDefinition("timetable_change", "Edit all course fields, multiple meeting rows, notes and homework, tasks, exams, schedules, semester, day moves and date/location rules through the original confirmed batch transaction. sourceDate targets one occurrence; omit for a row or series. Shared fields broadcast to the course group. clearFields explicitly clears nullable fields. Group actions use a representative original course id and a complete changes array of add_course/update_course rows. All writes require preview confirmation.", schema, AiCapabilityScope.PROFILE, true,
            access = AiToolAccess(setOf(AiDataPermission.READ_TIMETABLE, AiDataPermission.WRITE), true),
            actionAccess = (AiProtocol.actions - queries - "reply").associateWith { AiToolAccess(
                when (it) { "update_setting", "set_sections", "apply_time_scheme", "upsert_date_rule", "delete_date_rule", "upsert_location_group", "delete_location_group", "propose_changes" -> AiDataPermission.entries.toSet(); else -> setOf(AiDataPermission.READ_TIMETABLE, AiDataPermission.WRITE) }, true) },
            identityUsesProfile = { true }),
        AiToolDefinition("timetable_operation", "Read status or undo a completed timetable change while preserving unrelated later changes.",
            """{"type":"object","properties":{"action":{"enum":["status","undo"]},"id":{"type":"string"}},"required":["action","id"],"additionalProperties":false}""", AiCapabilityScope.PROFILE, true,
            actionAccess = mapOf("status" to AiToolAccess(setOf(AiDataPermission.READ_TIMETABLE, AiDataPermission.READ_SETTINGS)),
                "undo" to AiToolAccess(AiDataPermission.entries.toSet(), true)), identityUsesProfile = { it["action"] == "undo" }),
        AiToolDefinition("timetable_course_form", "Use existing form computations: short_name, template, weeks; schedule_presets lists the built-in schedule templates, schedule_preset requires presetId/date/startTime and returns a draft with the original day-end time adjustment. Save the returned draft with timetable_change for preview confirmation.",
            """{"type":"object","properties":{"action":{"enum":["short_name","template","weeks","schedule_presets","schedule_preset"]},"name":{"type":"string"},"templateId":{"type":"string"},"presetId":{"type":"string"},"date":{"type":"string","format":"date"},"startTime":{"type":"string","pattern":"^([01][0-9]|2[0-3]):[0-5][0-9]$"},"startWeek":{"type":"integer","minimum":1,"maximum":30},"endWeek":{"type":"integer","minimum":1,"maximum":30},"parity":{"enum":["all","odd","even"]}},"required":["action"],"additionalProperties":false}""", AiCapabilityScope.PROFILE,
            access = AiToolAccess(setOf(AiDataPermission.READ_TIMETABLE))),
    )

    override suspend fun execute(name: String, arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult {
        val profile = AiCalendar.profile(repository.snapshot)
        if (context.profileId != profile.id) return AiOperationResult.Failed("ai_stale", AiStrings.stale.text)
        if (name == "timetable_course_form") {
            val args = arguments
            require(args.keys.all { it in setOf("action", "name", "templateId", "startWeek", "endWeek", "parity", "presetId", "date", "startTime") }) { "ai_invalid_parameters" }
            return when (args["action"]) {
                "schedule_presets" -> AiOperationResult.Completed(MiniJson.encode(kScheduleQuickPresets.map {
                    mapOf("id" to it.id, "title" to scheduleQuickPresetTitle(it.id), "color" to it.colorHex, "durationMinutes" to it.durationMinutes)
                }))
                "schedule_preset" -> {
                    val preset = kScheduleQuickPresets.firstOrNull { it.id == args["presetId"] } ?: error("ai_target_missing")
                    val date = LocalDate.parse(args["date"] as String)
                    val start = LocalTime.parse(args["startTime"] as String)
                    val window = resolveSchedulePresetWindow(start.hour * 60 + start.minute, preset.durationMinutes)
                    AiOperationResult.Completed(MiniJson.encode(mapOf("draft" to mapOf(
                        "action" to "add_schedule", "name" to scheduleQuickPresetTitle(preset.id), "color" to preset.colorHex,
                        "date" to date.toString(),
                        "startTime" to LocalTime.of(window.startMinutes / 60, window.startMinutes % 60).toString(),
                        "endTime" to LocalTime.of(window.endMinutes / 60, window.endMinutes % 60).toString(),
                    ))))
                }
                "short_name" -> AiOperationResult.Completed(MiniJson.encode(mapOf("shortName" to AddCourseFormLogic.autofillShortName(args["name"] as String))))
                "template" -> {
                    val template = profile.courses.firstOrNull { it.id == args["templateId"] } ?: error("ai_target_missing")
                    val fill = AddCourseTemplateLogic.fillFor(template)
                    AiOperationResult.Completed(MiniJson.encode(mapOf("name" to fill.name, "shortName" to fill.shortName, "teacher" to fill.teacher,
                        "location" to fill.location, "description" to fill.description, "color" to fill.color, "courseNature" to fill.courseNature.value)))
                }
                "weeks" -> {
                    val start = args["startWeek"] as? Number ?: error("ai_information_missing")
                    val end = args["endWeek"] as? Number ?: error("ai_information_missing")
                    require(start.toDouble() == start.toInt().toDouble() && end.toDouble() == end.toInt().toDouble() && start.toInt() in 1..end.toInt() && end.toInt() <= profile.settings.semesterWeekCount) { "ai_invalid_parameters" }
                    require(args["parity"] == null || args["parity"] in setOf("all", "odd", "even")) { "ai_invalid_parameters" }
                    AiOperationResult.Completed(MiniJson.encode(mapOf("weeks" to AddCourseFormLogic.weeksFromRangeSelection(start.toInt(), end.toInt(), args["parity"] == "odd", args["parity"] == "even"))))
                }
                else -> AiOperationResult.Failed("ai_unknown_action", AiStrings.error.text)
            }
        }
        if (name == "timetable_operation") {
            val args = arguments
            require(args.keys.all { it in setOf("action", "id") } && args["id"] is String) { "ai_invalid_parameters" }
            val id = args["id"] as String
            val baseline = repository.snapshot
            val impact = changes.operationImpact(id, baseline.takeIf { args["action"] == "undo" })
            context.authorizeOperation?.invoke(impact)?.let { return it }
            val receipt = MiniJson.parse(changes.operation(id)) as Map<*, *>
            require(receipt["profileId"] == context.profileId) { "ai_stale" }
            return when (args["action"]) {
                "status" -> AiOperationResult.Completed(MiniJson.encode(receipt))
                "undo" -> {
                    val profiles = baseline.profiles.filter { it.id in impact.profileIds }.map { it.name }
                    val confirmation = host.perform(AiUserActionRequest(context.operationId + ":undo", AiUserActionKind.CONFIRM, "ai_timetable_undo",
                        AiStrings.undo.text, MiniJson.encode(receipt + mapOf("affectedProfiles" to profiles,
                            "sharedDomains" to impact.sharedDomains.map { it.name })), context.profileId))
                    if (confirmation !is AiOperationResult.Completed) return confirmation
                    val current = repository.snapshot
                    val currentImpact = changes.operationImpact(id, current)
                    context.authorizeOperation?.invoke(currentImpact)?.let { return it }
                    if (currentImpact != impact) return AiOperationResult.Failed("ai_stale", AiStrings.stale.text)
                    context.commit { AiOperationResult.Completed(changes.undo(id, current)) }
                }
                else -> AiOperationResult.Failed("ai_unknown_action", AiStrings.error.text)
            }
        }
        val command = AiProtocol.command(arguments)
        if (name == "timetable_query") {
            require(command.action in queries) { "ai_unknown_action" }
            return AiOperationResult.Completed(AiCalendar.query(repository.snapshot, command, context.date))
        }
        require(name == "timetable_change" && command.action !in queries && command.action != "reply") { "ai_unknown_action" }
        val definition = definitions(context).first { it.name == name }
        fun permissions(command: AiCommand): Set<AiDataPermission> =
            definition.accessFor(mapOf("action" to command.action)).permissions + command.changes.flatMap(::permissions)
        fun hasGlobalRules(command: AiCommand): Boolean =
            command.action in setOf("upsert_date_rule", "delete_date_rule", "upsert_location_group", "delete_location_group") ||
                command.changes.any(::hasGlobalRules)
        val authorizedPermissions = permissions(command)
        val authorizedGlobalRules = hasGlobalRules(command)
        var commandPayload: Map<*, *> = arguments
        var proposal = changes.prepare(command, context.date)
        try {
            while (true) {
                if (repository.snapshot.activeProfileId != context.profileId) {
                    changes.discard(proposal.id)
                    return AiOperationResult.Failed("ai_stale", AiStrings.stale.text)
                }
                val confirmation = host.perform(AiUserActionRequest(proposal.id, AiUserActionKind.CONFIRM, "ai_timetable_change",
                    AiStrings.changesTitle.text, MiniJson.encode(proposal.toJson() + mapOf("command" to commandPayload)), context.profileId))
                if (confirmation !is AiOperationResult.Completed) {
                    if (confirmation !is AiOperationResult.NeedsUserAction) changes.discard(proposal.id)
                    return confirmation
                }
                context.checkpoint()?.let { changes.discard(proposal.id); return it }
                val edited = (MiniJson.tryParse(confirmation.text) as? Map<*, *>)?.get("editedCommand")
                if (edited == null) return context.commit { AiOperationResult.Completed(changes.apply(proposal.id, allowConflict = true)) }.also {
                    if (it !is AiOperationResult.Completed) changes.discard(proposal.id)
                }
                require(edited is Map<*, *>) { "ai_invalid_parameters" }
                commandPayload = edited
                val editedCommand = AiProtocol.command(edited)
                val draft = editedCommand.changes.singleOrNull()?.takeIf { row ->
                    editedCommand.action == "propose_changes" && command.action in setOf("add_course", "update_course") &&
                        row.action == command.action && row.id == command.id && row.sourceDate == command.sourceDate
                } ?: editedCommand
                require(draft.action !in queries && draft.action != "reply") { "ai_unknown_action" }
                if (!authorizedPermissions.containsAll(permissions(draft)) || hasGlobalRules(draft) && !authorizedGlobalRules) {
                    return AiOperationResult.Failed("ai_forbidden", AiStrings.permissionDenied.text)
                }
                proposal = changes.replace(proposal.id, draft, context.date)
            }
        } catch (cancelled: CancellationException) {
            changes.discard(proposal.id)
            throw cancelled
        }
    }

    companion object {
        private val queries = setOf("query_courses", "query_agenda", "query_schedule", "query_tasks", "query_exams", "query_settings", "query_statistics", "find_free_slots", "check_conflicts")
        private val properties = MiniJson.parse("""{
            "action":{"type":"string"},"id":{"type":"string"},"name":{"type":"string"},
            "teacher":{"type":"string"},"location":{"type":"string"},"note":{"type":"string"},
            "shortName":{"type":"string"},"description":{"type":"string"},"credit":{"type":"string"},
            "templateId":{"type":"string"},"weekExpression":{"type":"string"},"courseFilter":{"enum":["row","group","unlinked"]},"overdue":{"type":"boolean"},
            "color":{"type":"string","pattern":"^#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?$"},"textColor":{"type":"string"},
            "courseNature":{"enum":["required","elective"]},"courseId":{"type":"string"},"sourceWeek":{"type":"integer","minimum":1,"maximum":30},
            "sourceDate":{"type":"string","format":"date"},"date":{"type":"string","format":"date"},"from":{"type":"string","format":"date"},"to":{"type":"string","format":"date"},
            "startTime":{"type":"string"},"endTime":{"type":"string"},"dayOfWeek":{"type":"integer","minimum":1,"maximum":7},
            "startSection":{"type":"integer","minimum":1,"maximum":30},"endSection":{"type":"integer","minimum":1,"maximum":30},"weeks":{"type":"array","items":{"type":"integer","minimum":1,"maximum":30}},
            "schemeId":{"type":"string"},"hasCustomTime":{"type":"boolean"},"hasHomework":{"type":"boolean"},"sessionNotes":{"type":"object","additionalProperties":{"type":"object","properties":{"text":{"type":"string"},"hasHomework":{"type":"boolean"}}}},
            "clearFields":{"type":"array","items":{"type":"string"}},"completed":{"type":"boolean"},"minutes":{"type":"integer"},"minimumMinutes":{"type":"integer"},
            "taskId":{"type":"string"},"recurrence":{"enum":["none","daily","weekly"]},"enabled":{"type":"boolean"},"reminderMinutesBefore":{"type":"integer"},
            "seatNumber":{"type":"string"},"reminderPreset":{"enum":["none","min_30","hour_1","hour_1_and_min_30","day_1","day_1_and_hour_1","custom"]},"customReminderMinutes":{"type":"array","items":{"type":"integer"}},
            "setting":{"enum":["semesterStartDate","semesterWeekCount","liveEnableBeforeClass","liveShowBeforeClassMinutes"]},"value":{"type":"string"},
            "sections":{"type":"array","items":{"type":"object","properties":{"startTime":{"type":"string"},"endTime":{"type":"string"}}}},
            "dateRule":{"type":"object","properties":{"id":{"type":"string"},"name":{"type":"string"},"timeSchemeId":{"type":"string"},"startDate":{"type":"string"},"endDate":{"type":"string"},"enabled":{"type":"boolean"}}},
            "locationGroup":{"type":"object","properties":{"id":{"type":"string"},"name":{"type":"string"},"timeSchemeId":{"type":"string"},"enabled":{"type":"boolean"},"priority":{"type":"integer"},"keywords":{"type":"array","items":{"type":"object","properties":{"pattern":{"type":"string"},"mode":{"enum":["prefix","contains","exact"]}}}}}}
        }""") as Map<*, *>
        val schema = MiniJson.encode(mapOf("type" to "object", "required" to listOf("action"), "additionalProperties" to false,
            "properties" to properties + mapOf("action" to mapOf("enum" to (AiProtocol.actions - "reply").toList()),
                "changes" to mapOf("type" to "array", "maxItems" to 100, "items" to mapOf("type" to "object", "properties" to properties, "required" to listOf("action"))))))
    }
}
