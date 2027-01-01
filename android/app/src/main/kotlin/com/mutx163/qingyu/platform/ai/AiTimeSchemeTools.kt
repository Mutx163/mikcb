package com.mutx163.qingyu.platform.ai

import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.core.*
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.time_scheme.*
import java.util.concurrent.CancellationException

class AiTimeSchemeTools(private val repository: TimetableRepository, private val host: AiHostActions,
    private val changes: AiChanges? = null,
    private val share: ((String) -> AiOperationResult)? = null) : AiToolProvider {
    override fun definitions(context: AiExecutionContext) = listOf(AiToolDefinition("timetable_time_scheme",
        "List schemes and references; create, rename, duplicate, delete, edit sections, generate, apply or share. sections replaces the complete section list, supporting add/remove/reset. quick specifies morning/afternoon/evening counts and start times, lesson and break durations, and break overrides. Shared edits preview affected courses. Date and location rules use timetable_change.", schema, AiCapabilityScope.APP, true,
        actionAccess = setOf("list", "share").associateWith { AiToolAccess(setOf(AiDataPermission.READ_TIMETABLE, AiDataPermission.READ_SETTINGS), it == "share") } +
            setOf("create", "rename", "duplicate", "delete", "update", "apply", "apply_location_rules").associateWith { AiToolAccess(AiDataPermission.entries.toSet(), true) },
        identityUsesProfile = { it["action"] in setOf("apply", "apply_location_rules") },
        requiresActiveProfile = { it["action"] != "list" }))

    override suspend fun execute(name: String, arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult {
        require(name == "timetable_time_scheme") { "ai_unknown_action" }
        val args = arguments
        require(args.keys.all { it in setOf("action", "id", "name", "sections", "quick") }) { "ai_invalid_parameters" }
        val action = args["action"] as? String ?: error("ai_invalid_parameters")
        require(args["name"] == null || args["name"] is String && (args["name"] as String).isNotBlank()) { "ai_information_missing" }
        require(args["sections"] == null || args["quick"] == null) { "ai_invalid_parameters" }
        require(action in setOf("create", "update") || args["sections"] == null && args["quick"] == null) { "ai_invalid_parameters" }
        val before = repository.snapshot
        val usage = TimeSchemeUsageIndexFactory.build(before.timeSchemes, before.profiles, before.locationTimeGroups, before.scheduleDateRules)
        if (action == "list") return AiOperationResult.Completed(MiniJson.encode(mapOf("activeId" to before.activeTimeSchemeId,
            "schemes" to before.timeSchemes.map { scheme -> scheme.toJson() + mapOf("courses" to usage.courseReferences(scheme.id).map {
                mapOf("profileId" to it.profileId, "courseId" to it.courseId, "courseName" to it.courseName) },
                "profiles" to usage.directProfiles[scheme.id].orEmpty().map { it.name },
                "dateRules" to usage.dateRules[scheme.id].orEmpty().map { it.name }, "locationGroups" to usage.locationGroups[scheme.id].orEmpty().map { it.name }) })))
        if (context.profileId != before.activeProfileId) return AiOperationResult.Failed("ai_stale", AiStrings.stale.text)
        if (action == "apply_location_rules") {
            val profile = AiCalendar.profile(before)
            if (profile.isPartnerImported) return AiOperationResult.Failed("ai_read_only", AiStrings.permissionDenied.text)
            val plan = LocationTimeApplyLogic.plan(profile.courses, before.timeSchemes, profile.settings, before.locationTimeGroups, before.scheduleDateRules)
            val updates = plan.courses.filter { next -> profile.courses.first { it.id == next.id } != next }.map {
                AiCommand("update_course", id = it.id, hasCustomTime = false, clearFields = setOf("schemeId"))
            }
            if (updates.isEmpty()) return AiOperationResult.Completed(MiniJson.encode(mapOf("updated" to 0, "overflow" to plan.stats.sectionOverflow)))
            val executor = changes ?: return AiOperationResult.Failed("ai_unavailable", AiStrings.continuationUnavailable.text)
            val proposal = executor.prepare(AiCommand("propose_changes", changes = updates), context.date)
            try {
                val approval = host.perform(AiUserActionRequest(proposal.id, AiUserActionKind.CONFIRM, "ai_timetable_change",
                    AiStrings.changesTitle.text, MiniJson.encode(proposal.toJson()), context.profileId))
                if (approval !is AiOperationResult.Completed) {
                    if (approval !is AiOperationResult.NeedsUserAction) executor.discard(proposal.id)
                    return approval
                }
                return context.commit { AiOperationResult.Completed(executor.apply(proposal.id, allowConflict = true)) }.also {
                    if (it !is AiOperationResult.Completed) executor.discard(proposal.id)
                }
            } catch (cancelled: CancellationException) {
                executor.discard(proposal.id)
                throw cancelled
            }
        }
        context.checkpoint()?.let { return it }
        val commitState = kotlin.coroutines.coroutineContext[AiOperationCommitState]
        val id = args["id"] as? String
        val original = id?.let { target -> before.timeSchemes.firstOrNull { it.id == target } ?: error("ai_target_missing") }
        if (action == "share") {
            val scheme = requireNotNull(original)
            val exporter = share ?: return AiOperationResult.Failed("ai_share_unavailable", AiStrings.continuationUnavailable.text)
            val confirmed = host.perform(AiUserActionRequest(context.operationId, AiUserActionKind.CONFIRM, "ai_time_scheme_share",
                AiStrings.share.text, MiniJson.encode(scheme.toJson()), context.profileId))
            if (confirmed !is AiOperationResult.Completed) return confirmed
            if (repository.snapshot != before) return AiOperationResult.Failed("ai_stale", AiStrings.stale.text)
            context.checkpoint()?.let { return it }
            return exporter(scheme.id).also { if (it is AiOperationResult.Completed) commitState?.record(it) }
        }
        if (action == "rename") {
            val renamed = repository.renameTimeScheme(requireNotNull(id), requireNotNull(args["name"] as? String))
                ?: return AiOperationResult.Failed("ai_target_missing", AiStrings.missingInfo.text)
            return AiOperationResult.Completed(MiniJson.encode(renamed.toJson())).also { commitState?.record(it) }
        }
        if (action == "duplicate") {
            val copy = repository.duplicateTimeScheme(requireNotNull(id), args["name"] as? String)
                ?: return AiOperationResult.Failed("ai_target_missing", AiStrings.missingInfo.text)
            return AiOperationResult.Completed(MiniJson.encode(copy.toJson())).also { commitState?.record(it) }
        }
        if (action == "delete") {
            val confirmation = host.perform(AiUserActionRequest(context.operationId, AiUserActionKind.CONFIRM, "ai_time_scheme_change",
                AiStrings.delete.text, MiniJson.encode(requireNotNull(original).toJson() + ("action" to action)), context.profileId))
            if (confirmation !is AiOperationResult.Completed) return confirmation
            if (repository.snapshot != before) return AiOperationResult.Failed("ai_stale", AiStrings.stale.text)
            context.checkpoint()?.let { return it }
            return when (repository.deleteTimeScheme(requireNotNull(id))) {
                true -> AiOperationResult.Completed(MiniJson.encode(mapOf("deleted" to id))).also { commitState?.record(it) }
                false -> AiOperationResult.Failed("ai_scheme_in_use", AiStrings.error.text)
            }
        }
        require(action in setOf("create", "update", "apply")) { "ai_unknown_action" }
        val sections = when {
            args["quick"] != null -> {
                val quick = args["quick"] as Map<*, *>
                require(quick.keys.all { it in setOf("morningCount", "afternoonCount", "eveningCount", "morningStartTime", "afternoonStartTime", "eveningStartTime", "classDurationMinutes", "breakDurationMinutes", "breakOverrideRules") }) { "ai_invalid_parameters" }
                fun number(key: String): Int {
                    val number = quick[key] as? Number ?: error("ai_invalid_parameters")
                    require(number.toDouble() == number.toInt().toDouble()) { "ai_invalid_parameters" }
                    return number.toInt()
                }
                TimeSchemeQuickGeneratePreset(number("morningCount"), number("afternoonCount"), number("eveningCount"),
                    quick["morningStartTime"] as? String, quick["afternoonStartTime"] as? String, quick["eveningStartTime"] as? String,
                    number("classDurationMinutes"), number("breakDurationMinutes"), (quick["breakOverrideRules"] as? List<*>).orEmpty().map { raw ->
                        val rule = raw as Map<*, *>
                        BreakOverrideRule((rule["afterSection"] as Number).toInt(), (rule["breakDurationMinutes"] as Number).toInt())
                    }).toSections()
            }
            args["sections"] != null -> (args["sections"] as List<*>).map { SectionTime.fromJson(it as Map<*, *>) }
            else -> original?.sections ?: before.settings.sections
        }
        require(validateSectionTimes(sections) == null) { "ai_invalid_parameters" }
        if (action == "create") {
            val created = repository.createTimeScheme(requireNotNull(args["name"] as? String), sections)
            return AiOperationResult.Completed(MiniJson.encode(created.toJson())).also { commitState?.record(it) }
        }
        val scheme = requireNotNull(original)
        val next = scheme.copy(name = args["name"] as? String ?: scheme.name, sections = sections)
        val proposed = before.copy(timeSchemes = before.timeSchemes.map { when (it.id) { scheme.id -> next; else -> it } })
        val impact = before.profiles.filter { action != "apply" || it.id == context.profileId }.flatMap { profile ->
            com.mutx163.qingyu.app.TimeSchemePreview(before).impact(profile, com.mutx163.qingyu.app.TimeSchemePreview(proposed),
                when (action) { "apply" -> profile.settings.copy(activeTimeSchemeId = scheme.id, sections = sections); else -> profile.settings })
        }
        val changed = impact.filter { it.clockChanged }
        val courses = changed.distinctBy { it.profileId to it.course.id }
        val confirmation = host.perform(AiUserActionRequest(context.operationId, AiUserActionKind.CONFIRM, "ai_time_scheme_change",
            AiStrings.changesTitle.text, MiniJson.encode(mapOf(
                "action" to action, "before" to scheme.toJson(), "after" to next.toJson(),
                "affectedCourses" to courses.map { it.course.name }, "affectedCourseCount" to courses.size,
                "affectedOccurrenceCount" to changed.size,
                "affectedProfiles" to before.profiles.filter { profile -> courses.any { it.profileId == profile.id } }.map { it.name },
            )), context.profileId))
        if (confirmation !is AiOperationResult.Completed) return confirmation
        if (repository.snapshot != before) return AiOperationResult.Failed("ai_stale", AiStrings.stale.text)
        context.checkpoint()?.let { return it }
        val rejection = when (action) {
            "apply" -> repository.applyTimeScheme(scheme.id)
            else -> repository.updateTimeScheme(scheme.id, next.name, sections, confirmedShared = before)
        }
        if (rejection != null) return AiOperationResult.Failed(rejection, rejection)
        return AiOperationResult.Completed(MiniJson.encode(mapOf("schemeId" to scheme.id, "sections" to sections.map { it.toJson() }))).also { commitState?.record(it) }
    }

    companion object {
        private const val schema = """{"type":"object","properties":{"action":{"enum":["list","create","rename","duplicate","delete","update","apply","share","apply_location_rules"]},"id":{"type":"string"},"name":{"type":"string"},"sections":{"type":"array","items":{"type":"object","properties":{"startTime":{"type":"string"},"endTime":{"type":"string"}},"required":["startTime","endTime"]}},"quick":{"type":"object","properties":{"morningCount":{"type":"integer"},"afternoonCount":{"type":"integer"},"eveningCount":{"type":"integer"},"morningStartTime":{"type":"string"},"afternoonStartTime":{"type":"string"},"eveningStartTime":{"type":"string"},"classDurationMinutes":{"type":"integer"},"breakDurationMinutes":{"type":"integer"},"breakOverrideRules":{"type":"array","items":{"type":"object","properties":{"afterSection":{"type":"integer"},"breakDurationMinutes":{"type":"integer"}}}}}}},"required":["action"],"additionalProperties":false}"""
    }
}
