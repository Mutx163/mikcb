package com.mutx163.qingyu.platform.ai

import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.timetable.TimetableProfileActionResult
import com.mutx163.qingyu.pages.timetable.TimetableProfilesController

class AiProfileTools(private val repository: TimetableRepository, private val host: AiHostActions) : AiToolProvider {
    override fun definitions(context: AiExecutionContext) = listOf(AiToolDefinition("timetable_profile",
        "List, create, switch, duplicate, rename, delete profiles or clear current courses. Create and duplicate activate the result. Delete and clear retain existing confirmation. Clear preserves manual tasks and exams. Always use exact IDs.",
        """{"type":"object","properties":{"action":{"enum":["list","create","switch","duplicate","rename","delete","clear_courses"]},"id":{"type":"string"},"name":{"type":"string"}},"required":["action"],"additionalProperties":false}""", AiCapabilityScope.APP, true,
        actionAccess = mapOf("list" to AiToolAccess(setOf(AiDataPermission.READ_TIMETABLE, AiDataPermission.READ_SETTINGS))) +
            setOf("create", "switch", "duplicate", "rename", "delete", "clear_courses").associateWith { AiToolAccess(AiDataPermission.entries.toSet(), true) },
        identityUsesProfile = { it["action"] in setOf("rename", "clear_courses") && it["id"] == null },
        requiresActiveProfile = { it["action"] != "list" }))

    override suspend fun execute(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationResult {
        require(name == "timetable_profile") { "ai_unknown_action" }
        val args = context.arguments ?: MiniJson.parse(argumentsJson) as Map<*, *>
        require(args.keys.all { it in setOf("action", "id", "name") } && args["action"] is String &&
            (args["id"] == null || args["id"] is String) && (args["name"] == null || args["name"] is String)) { "ai_invalid_parameters" }
        val controller = TimetableProfilesController(repository, idFactory = { context.operationId }, onProfileActivated = context.onProfileActivated)
        val before = repository.snapshot
        if (args["action"] == "list") return AiOperationResult.Completed(MiniJson.encode(mapOf("activeProfileId" to before.activeProfileId,
            "profiles" to controller.items().map { item ->
                val profile = before.profiles.single { it.id == item.id }
                mapOf("id" to profile.id, "name" to profile.name, "readOnly" to profile.isPartnerImported,
                    "courses" to profile.courses.size, "settings" to profile.settings.toJson())
            })))
        if (context.profileId != before.activeProfileId) return AiOperationResult.Failed("ai_stale", AiStrings.stale.text)
        val action = args["action"] as String
        require(action in setOf("create", "switch", "duplicate", "rename", "delete", "clear_courses")) { "ai_unknown_action" }
        val id = args["id"] as? String ?: context.profileId
        if (action != "create") require(controller.items().any { it.id == id }) { "ai_target_missing" }
        if (action in setOf("delete", "clear_courses")) {
            val confirmation = host.perform(AiUserActionRequest(context.operationId, AiUserActionKind.CONFIRM, "ai_profile_change",
                AiStrings.confirm.text, argumentsJson, id))
            if (confirmation !is AiOperationResult.Completed) return confirmation
            if (repository.snapshot != before) return AiOperationResult.Failed("ai_stale", AiStrings.stale.text)
        }
        if (action == "switch" && before.activeProfileId == id) return AiOperationResult.Completed(MiniJson.encode(mapOf("activeProfileId" to id)))
        if (action in setOf("create", "duplicate") && before.profiles.any { it.id == context.operationId })
            return AiOperationResult.Completed(MiniJson.encode(mapOf("profileId" to context.operationId)))
        context.checkpoint()?.let { return it }
        val commitState = kotlin.coroutines.coroutineContext[AiOperationCommitState]
        val result = when (action) {
            "create" -> controller.createProfile(requireNotNull(args["name"] as? String))
            "switch" -> controller.switchProfile(requireNotNull(id))
            "duplicate" -> controller.duplicateProfile(requireNotNull(id), args["name"] as? String ?: "")
            "rename" -> controller.renameProfile(requireNotNull(id), requireNotNull(args["name"] as? String))
            "delete" -> controller.deleteProfile(requireNotNull(id))
            else -> controller.clearCourses(requireNotNull(id))
        }
        return when (result) {
            is TimetableProfileActionResult.Success -> AiOperationResult.Completed(MiniJson.encode(mapOf("message" to result.toast, "activeProfileId" to repository.snapshot.activeProfileId)))
            is TimetableProfileActionResult.Rejected -> AiOperationResult.Failed("ai_profile_rejected", result.message ?: AiStrings.error.text)
            is TimetableProfileActionResult.Failed -> AiOperationResult.Failed("ai_save_failed", result.message)
        }.also { if (it is AiOperationResult.Completed) commitState?.record(it) }
    }
}
