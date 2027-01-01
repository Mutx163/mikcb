package com.mutx163.qingyu.platform.ai

import android.content.Context
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.platform.AiLocalStore
import com.mutx163.qingyu.core.MiniJson
import kotlinx.coroutines.*

class AiOperationBindings(context: Context, private val repository: TimetableRepository, host: AiHostActions, session: AiSessionManagement,
    private val scope: CoroutineScope, holidayLogs: () -> List<com.mutx163.qingyu.calendar.HolidayLogLine> = { emptyList() },
    runtimeRefresh: (Context, TimetableRepository) -> Unit = ::refreshSettingsRuntime,
) : AiOperationExecutor, AiExternalOperationGateway {
    private val store = AiLocalStore(context.applicationContext)
    private val gateway by lazy { AiAsyncOperationGateway(this, host, scope) }
    private val interactionHost = object : AiHostActions {
        override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
            val commits = currentCoroutineContext()[AiOperationCommitState]
            val authorization = currentCoroutineContext()[AiOperationAuthorization]
            val protected = request.copy(authorize = { authorization?.check?.invoke() ?: request.authorize?.invoke() }, recordCommitted = { result ->
                commits?.record(result)
                request.recordCommitted?.invoke(result)
            }, authorizeSharedWrite = { authorization?.checkShared?.invoke() ?: request.authorizeSharedWrite?.invoke() })
            protected.authorize?.invoke()?.let { return it }
            val result = gateway.awaitUserAction(protected) { host.perform(protected) }
            request.onFinished?.invoke(result)
            commits?.committed?.let { return it }
            protected.authorize?.invoke()?.let { return it }
            return result
        }
    }
    private val catalog = AiCapabilityCatalog(
        createAiSettingsTools(context.applicationContext, repository, interactionHost, holidayLogs, runtimeRefresh) +
            createAiTimetableTools(context.applicationContext, repository, interactionHost) +
            createAiAppTools(context.applicationContext, repository, interactionHost) +
            listOf(AiAssistantTools(store, session, interactionHost), AiNavigationTools(context.applicationContext, repository, interactionHost)))

    private fun allowed(access: AiToolAccess) = access.permissions.all { store.permission(it.key) }

    private fun authorizeCurrent(definition: AiToolDefinition, arguments: Map<*, *>, context: AiExecutionContext, profileId: String?): AiOperationResult.Failed? =
        context.authorize?.invoke() ?: when {
            !allowed(definition.accessFor(arguments)) -> AiOperationResult.Failed("ai_permission_denied", "ai_permission_denied")
            definition.requiresActiveProfile(arguments) && profileId != repository.snapshot.activeProfileId -> AiOperationResult.Failed("ai_stale", "ai_stale")
            !scope.isActive -> AiOperationResult.Failed("ai_session_ended", "ai_session_ended")
            else -> null
        }

    override suspend fun authorizeCached(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationResult.Failed? {
        currentCoroutineContext().ensureActive()
        val definition = catalog.definitions(context).firstOrNull { it.name == name }
            ?: return AiOperationResult.Failed("ai_permission_denied", "ai_permission_denied")
        return authorizeCurrent(definition, context.arguments ?: MiniJson.parse(argumentsJson) as Map<*, *>, context, context.profileId)
    }

    override fun definitions(context: AiExecutionContext) = catalog.definitions(context).mapNotNull { definition ->
        if (definition.actionAccess.isEmpty()) return@mapNotNull definition.takeIf { allowed(it.access) }
        val actions = definition.actionAccess.filterValues(::allowed)
        if (actions.isEmpty()) return@mapNotNull null
        val schema = MiniJson.parse(definition.inputSchema) as Map<*, *>
        val properties = schema["properties"] as Map<*, *>
        val action = properties["action"] as Map<*, *>
        val allowedAction = action + mapOf("enum" to actions.keys.toList())
        val allowedProperties = properties + mapOf("action" to allowedAction)
        definition.copy(inputSchema = MiniJson.encode(schema + mapOf("properties" to allowedProperties)), actionAccess = actions)
    }

    override suspend fun execute(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationResult {
        val definition = catalog.definitions(context).firstOrNull { it.name == name }
            ?: return AiOperationResult.Failed("ai_permission_denied", "ai_permission_denied")
        val arguments = context.arguments ?: MiniJson.parse(argumentsJson) as Map<*, *>
        val operationJob = currentCoroutineContext()[Job]
        val expectedProfile = java.util.concurrent.atomic.AtomicReference(context.profileId)
        val plannedTarget = when {
            arguments["newProfileName"] != null -> context.operationId
            else -> arguments["targetId"] as? String ?: context.profileId
        }
        val resultProfile = java.util.concurrent.atomic.AtomicReference(when {
            name == "timetable_import" -> plannedTarget
            name == "timetable_profile" && arguments["action"] in setOf("create", "duplicate") -> context.operationId
            name == "timetable_profile" -> arguments["id"] as? String ?: context.profileId
            else -> context.profileId
        })
        val authorize = {
            operationJob?.ensureActive()
            authorizeCurrent(definition, arguments, context, expectedProfile.get())
        }
        val execution = context.copy(arguments = arguments, authorize = authorize,
            activateImportTarget = if (name == "timetable_import") { profileId ->
                require(profileId == plannedTarget && profileId == repository.snapshot.activeProfileId &&
                    repository.snapshot.profiles.any { it.id == profileId }) { "ai_stale" }
                resultProfile.set(profileId)
                context.activateImportTarget?.invoke(profileId)
                expectedProfile.set(profileId)
                context.onProfileActivated?.invoke(profileId)
            } else null,
            onProfileActivated = { profileId ->
                if (name == "timetable_profile" && arguments["action"] in setOf("create", "duplicate", "switch"))
                    resultProfile.set(profileId)
                context.onProfileActivated?.invoke(profileId)
            },
            authorizeSharedWrite = {
                authorize() ?: when {
                    !allowed(AiToolAccess(AiDataPermission.entries.toSet(), true)) -> AiOperationResult.Failed("ai_permission_denied", "ai_permission_denied")
                    context.authorizeSharedWrite != null -> context.authorizeSharedWrite.invoke()
                    context.authorize != null -> AiOperationResult.Failed("ai_forbidden", "ai_forbidden")
                    else -> null
                }
            })
        execution.checkpoint()?.let { return it }
        val commits = currentCoroutineContext()[AiOperationCommitState] ?: AiOperationCommitState()
        val outcome = try {
            withContext(Dispatchers.IO + commits + AiOperationAuthorization(requireNotNull(execution.authorize), execution.authorizeSharedWrite)) {
                catalog.execute(name, argumentsJson, execution)
            }
        } catch (cancelled: CancellationException) { commits.committed ?: throw cancelled }
        val result = if (outcome is AiOperationResult.Completed) outcome else commits.committed ?: outcome
        if (definition.accessFor(arguments).mutating && result is AiOperationResult.Completed) {
            val receipt = MiniJson.tryParse(result.text) as? Map<*, *>
            val fact = AiOperationFact(context.requestId, context.operationId, resultProfile.get(), name, result,
                undoOperationId = if (name == "timetable_change") receipt?.get("id") as? String else null,
                outcomes = receipt.orEmpty().filterKeys { it in setOf("status", "courseStatus", "macroStatus", "bindingStatus",
                    "interactionStatus", "settingsSaved", "runtimeRefreshed", "previewAction", "importedCount") }
                    .entries.associate { it.key as String to it.value.toString() })
            withContext(NonCancellable + Dispatchers.Main.immediate) { context.recordResult?.invoke(fact) }
        }
        return result
    }

    override fun submit(name: String, argumentsJson: String, context: AiExecutionContext) = gateway.submit(name, argumentsJson, context)
    override fun status(requestId: String) = gateway.status(requestId)
    override fun cancel(requestId: String) = gateway.cancel(requestId)
    override fun forget(requestId: String) = gateway.forget(requestId)
}
