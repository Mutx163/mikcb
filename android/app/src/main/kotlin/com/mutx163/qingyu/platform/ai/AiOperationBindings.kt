package com.mutx163.qingyu.platform.ai

import android.content.Context
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.platform.AiLocalStore
import com.mutx163.qingyu.core.MiniJson
import kotlinx.coroutines.*

class AiOperationBindings(context: Context, private val repository: TimetableRepository, host: AiHostActions, session: AiSessionManagement,
    private val scope: CoroutineScope, holidayLogs: () -> List<com.mutx163.qingyu.calendar.HolidayLogLine> = { emptyList() },
    private val onResult: (String, AiOperationResult, AiExecutionContext) -> Unit = { _, _, _ -> }) : AiOperationExecutor, AiExternalOperationGateway {
    private val store = AiLocalStore(context.applicationContext)
    private val gateway by lazy { AiAsyncOperationGateway(this, host, scope) }
    private val interactionHost = object : AiHostActions {
        override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
            val commits = currentCoroutineContext()[AiOperationCommitState]
            val authorization = currentCoroutineContext()[AiOperationAuthorization]?.check
            val protected = request.copy(authorize = { authorization?.invoke() ?: request.authorize?.invoke() }, recordCommitted = { result ->
                request.recordCommitted?.invoke(result)
                commits?.record(result)
            })
            protected.authorize?.invoke()?.let { return it }
            val result = gateway.awaitUserAction(protected) { host.perform(protected) }
            if (result is AiOperationResult.Completed && commits?.committed == result) return result
            protected.authorize?.invoke()?.let { return it }
            return result
        }
    }
    private val catalog = AiCapabilityCatalog(
        createAiSettingsTools(context.applicationContext, repository, interactionHost, holidayLogs) +
            createAiTimetableTools(context.applicationContext, repository, interactionHost) +
            createAiAppTools(context.applicationContext, repository, interactionHost) +
            listOf(AiAssistantTools(store, session, interactionHost), AiNavigationTools(context.applicationContext, repository, interactionHost)))

    private fun allowed(access: AiToolAccess) = access.permissions.all { store.permission(it.key) }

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
        val execution = context.copy(arguments = arguments, authorize = {
            operationJob?.ensureActive()
            context.authorize?.invoke() ?: when {
                !allowed(definition.accessFor(arguments)) -> AiOperationResult.Failed("ai_permission_denied", "ai_permission_denied")
                definition.scope == AiCapabilityScope.PROFILE && context.profileId != repository.snapshot.activeProfileId -> AiOperationResult.Failed("ai_stale", "ai_stale")
                !scope.isActive -> AiOperationResult.Failed("ai_session_ended", "ai_session_ended")
                else -> null
            }
        })
        execution.checkpoint()?.let { return it }
        val commits = currentCoroutineContext()[AiOperationCommitState] ?: AiOperationCommitState()
        val result = try {
            withContext(Dispatchers.IO + commits + AiOperationAuthorization(requireNotNull(execution.authorize))) { catalog.execute(name, argumentsJson, execution) }
        } catch (cancelled: CancellationException) { commits.committed ?: throw cancelled }
        if (definition.accessFor(arguments).mutating) withContext(NonCancellable + Dispatchers.Main.immediate) { onResult(name, result, execution) }
        return result
    }

    override fun submit(name: String, argumentsJson: String, context: AiExecutionContext) = gateway.submit(name, argumentsJson, context)
    override fun status(requestId: String) = gateway.status(requestId)
    override fun cancel(requestId: String) = gateway.cancel(requestId)
    override fun forget(requestId: String) = gateway.forget(requestId)
}
