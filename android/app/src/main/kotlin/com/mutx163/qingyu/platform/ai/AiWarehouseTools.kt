package com.mutx163.qingyu.platform.ai

import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.import.warehouse.*

class AiWarehouseTools(private val fetch: WarehouseFetch, private val host: AiHostActions? = null,
    private val customUrl: (String) -> String? = { null }, private val options: () -> WarehouseFetchOptions) : AiToolProvider {
    override fun definitions(context: AiExecutionContext) = listOf(AiToolDefinition("timetable_warehouse_catalog",
        "Query or refresh real schools and adapters, search their names, and inspect adapter details and login/script addresses using existing channel and mirror preferences. Import with timetable_import and the returned schoolId/adapterId.",
        """{"type":"object","properties":{"action":{"enum":["schools","adapters","detail","copy_login_url","copy_script_url"]},"query":{"type":"string"},"schoolId":{"type":"string"},"adapterId":{"type":"string"}},"required":["action"],"additionalProperties":false}""", AiCapabilityScope.APP, access = AiToolAccess(setOf(AiDataPermission.READ_SETTINGS)),
        actionAccess = setOf("schools", "adapters", "detail").associateWith { AiToolAccess(setOf(AiDataPermission.READ_SETTINGS)) } +
            setOf("copy_login_url", "copy_script_url").associateWith { AiToolAccess(setOf(AiDataPermission.READ_SETTINGS), true) }))

    override suspend fun execute(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationResult {
        require(name == "timetable_warehouse_catalog") { "ai_unknown_action" }
        val args = context.arguments ?: MiniJson.parse(argumentsJson) as Map<*, *>
        require(args.keys.all { it in setOf("action", "query", "schoolId", "adapterId") } &&
            args.values.all { it is String }) { "ai_invalid_parameters" }
        val service = WarehouseRepositoryService(fetch, options = options())
        val root = service.loadRootIndex()
        if (root is WarehouseLoad.Failed) return AiOperationResult.Failed(root.code, root.code)
        val schools = (root as WarehouseLoad.Ok).value.schools
        val query = (args["query"] as? String).orEmpty()
        if (args["action"] == "schools") return AiOperationResult.Completed(MiniJson.encode(schools.filter {
            query.isBlank() || it.name.contains(query, true) || it.id.contains(query, true) || it.resourceFolder.contains(query, true)
        }.map { mapOf("id" to it.id, "name" to it.name, "resourceFolder" to it.resourceFolder) }))
        val school = schools.firstOrNull { it.id == args["schoolId"] } ?: return AiOperationResult.Failed("ai_target_missing", "ai_target_missing")
        val index = service.loadAdaptersIndex(school)
        if (index is WarehouseLoad.Failed) return AiOperationResult.Failed(index.code, index.code)
        val adapters = mergeQingyuOnlyUpgrades((index as WarehouseLoad.Ok).value.adapters, service.loadQingyuOnlyAdapters(school))
        val selected = when (args["action"]) {
            "adapters" -> adapters.filter { query.isBlank() || it.name.contains(query, true) || it.id.contains(query, true) || it.description.contains(query, true) }
            "detail", "copy_login_url", "copy_script_url" -> listOf(adapters.firstOrNull { it.id == args["adapterId"] } ?: return AiOperationResult.Failed("ai_target_missing", "ai_target_missing"))
            else -> return AiOperationResult.Failed("ai_unknown_action", "ai_unknown_action")
        }
        if (args["action"] in setOf("copy_login_url", "copy_script_url")) {
            context.checkpoint()?.let { return it }
            val adapter = selected.single()
            val text = when (args["action"]) {
                "copy_login_url" -> customUrl(adapter.id) ?: adapter.importUrl
                else -> WarehouseRepositoryUrls.rawGitHubUrl(WarehouseRepositorySource.DEFAULT, warehouseAdapterScriptPath(school, adapter))
            }
            if (text.isBlank() || args["action"] == "copy_script_url" && adapter.script.isBlank()) return AiOperationResult.Failed("ai_target_missing", AiStrings.missingInfo.text)
            val commitState = kotlin.coroutines.coroutineContext[AiOperationCommitState]
            return (host ?: return AiOperationResult.Failed("ai_host_required", AiStrings.continuationUnavailable.text)).perform(
                AiUserActionRequest(context.operationId + ":copy", AiUserActionKind.SHARE, "ai_import_warehouse_action", AiStrings.share.text,
                    MiniJson.encode(mapOf("action" to "copy_address", "text" to text)), context.profileId, context.authorize, { commitState?.record(it) }))
        }
        return AiOperationResult.Completed(MiniJson.encode(selected.map { mapOf("schoolId" to school.id, "id" to it.id, "name" to it.name,
            "description" to it.description, "category" to it.category, "maintainer" to it.maintainer,
            "importUrl" to (customUrl(it.id) ?: it.importUrl), "scriptPath" to warehouseAdapterScriptPath(school, it),
            "scriptUrl" to WarehouseRepositoryUrls.rawGitHubUrl(WarehouseRepositorySource.DEFAULT, warehouseAdapterScriptPath(school, it)), "updated" to it.updated) }))
    }
}
