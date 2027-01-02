package com.mutx163.qingyu.platform.ai

import android.content.Context
import android.os.Build
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.platform.AiLocalStore
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.settings.SettingsOperationCatalog
import kotlinx.coroutines.*

class AiOperationBindings(context: Context, private val repository: TimetableRepository, host: AiHostActions, session: AiSessionManagement,
    private val scope: CoroutineScope, holidayLogs: () -> List<com.mutx163.qingyu.calendar.HolidayLogLine> = { emptyList() },
    runtimeRefresh: (Context, TimetableRepository) -> Unit = ::refreshSettingsRuntime,
) : AiOperationExecutor, AiExternalOperationGateway, AiLanReceiptObserver {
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
    private val settings = com.mutx163.qingyu.app.SettingsOperations(repository)
    private val catalog = AiCapabilityCatalog(
        createAiSettingsTools(context.applicationContext, repository, interactionHost, holidayLogs, runtimeRefresh, settings) +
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

    override suspend fun authorizeCached(name: String, arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult.Failed? {
        currentCoroutineContext().ensureActive()
        val definition = catalog.definitions(context).firstOrNull { it.name == name }
            ?: return AiOperationResult.Failed("ai_permission_denied", "ai_permission_denied")
        return authorizeCurrent(definition, arguments, context, context.profileId)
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

    override suspend fun execute(name: String, arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult {
        val baseline = repository.snapshot
        val definition = catalog.definitions(context).firstOrNull { it.name == name }
            ?: return AiOperationResult.Failed("ai_permission_denied", "ai_permission_denied")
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
        val execution = context.copy(authorize = authorize,
            activateImportTarget = if (name == "timetable_import") { profileId ->
                require(profileId == plannedTarget && profileId == repository.snapshot.activeProfileId &&
                    repository.snapshot.profiles.any { it.id == profileId }) { "ai_stale" }
                resultProfile.set(profileId)
                context.activateImportTarget?.invoke(profileId)
                expectedProfile.set(profileId)
                context.onProfileActivated?.invoke(profileId)
            } else null,
            onProfileActivated = { profileId ->
                if (name == "transfer_restore" || name == "transfer_undo") {
                    expectedProfile.set(profileId)
                    resultProfile.set(profileId)
                }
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
                catalog.execute(name, arguments, execution)
            }
        } catch (cancelled: CancellationException) { commits.committed ?: throw cancelled }
        val result = if (outcome is AiOperationResult.Completed) outcome else commits.committed ?: outcome
        if (definition.accessFor(arguments).mutating && result is AiOperationResult.Completed) {
            val profile = baseline.profiles.firstOrNull { it.id == context.profileId } ?: AiCalendar.profile(baseline)
            val commands = when (name) {
                "timetable_change" -> (arguments["changes"] as? List<*>)?.map { it as Map<*, *> } ?: listOf(arguments)
                else -> listOf(arguments)
            }
            val targets = commands.map { command ->
                val id = command["id"] ?: command["taskId"] ?: command["courseId"] ?: command["targetId"] ?: command["schemeId"]
                val setting = when (name) {
                    "settings_update" -> SettingsOperationCatalog.rows(baseline.settings, Build.VERSION.SDK_INT >= 34)
                        .firstOrNull { it.id == command["operationId"] }
                    else -> null
                }
                val targetName = setting?.title ?: command["name"] as? String ?: command["title"] as? String
                    ?: profile.courses.firstOrNull { it.id == id }?.name
                    ?: profile.tasks.firstOrNull { it.id == id }?.title
                    ?: profile.exams.firstOrNull { it.id == id }?.name
                    ?: profile.scheduleItems.firstOrNull { it.id == id }?.title
                    ?: baseline.profiles.firstOrNull { it.id == id }?.name
                    ?: baseline.timeSchemes.firstOrNull { it.id == id }?.name
                    ?: command["fileName"] as? String ?: command["date"] as? String ?: ""
                val action = when {
                    name == "settings_update" && command["value"] == true -> "enable"
                    name == "settings_update" && command["value"] == false -> "disable"
                    name.endsWith("_enabled") && command["enabled"] == true -> "enable"
                    name.endsWith("_enabled") && command["enabled"] == false -> "disable"
                    else -> command["action"] as? String ?: name
                }
                AiOperationTarget(action, targetName)
            }
            val receipt = MiniJson.tryParse(result.text) as? Map<*, *>
            val outcomes = buildMap {
                for (key in listOf("status", "courseStatus", "macroStatus", "bindingStatus", "interactionStatus",
                    "settingsSaved", "runtimeRefreshed", "previewAction", "importedCount")) {
                    receipt?.get(key)?.let { put(key, it.toString()) }
                }
                if (name == "transfer_restore") {
                    val undo = receipt?.get("undo") as? Map<*, *>
                    val undoArguments = undo?.get("arguments") as? Map<*, *>
                    (undoArguments?.get("id") as? String)?.let { put("undoId", it) }
                    (undoArguments?.get("scope") as? String)?.let { put("undoScope", it) }
                }
                val shared = receipt?.get("sharedSteps") as? Map<*, *> ?: return@buildMap
                for (key in listOf("preset_time", "school_time_schemes", "combo_schedule")) {
                    val step = shared[key] as? Map<*, *> ?: continue
                    val status = step["status"] as? String ?: continue
                    if (status == "skipped" && step["code"] == null) continue
                    if (status in setOf("saved", "failed", "skipped")) put(key, status)
                }
            }
            val fact = AiOperationFact(context.requestId, context.operationId, resultProfile.get(), name, result,
                undoOperationId = if (name == "timetable_change") receipt?.get("id") as? String else null,
                outcomes = outcomes, targets = targets)
            withContext(NonCancellable + Dispatchers.Main.immediate) { context.recordResult?.invoke(fact) }
        }
        return result
    }

    override fun submit(name: String, argumentsJson: String, context: AiExecutionContext) = gateway.submit(name, argumentsJson, context)
    override fun status(requestId: String) = gateway.status(requestId)
    override fun onTerminal(requestId: String, receive: (AiOperationReceipt) -> Unit) = gateway.onTerminal(requestId, receive)
    override fun cancel(requestId: String) = gateway.cancel(requestId)
    override fun forget(requestId: String) = gateway.forget(requestId)
    internal fun cancelPreview(localOnly: Boolean = false) = runCatching { settings.cancelPreview(localOnly) }
    override fun revokePreview(grantId: String) {
        runCatching { settings.cancelPreview(revokedGrant = grantId) }.onFailure {
            android.util.Log.w("AiSettings", "Preview rollback failed", it)
        }
    }
}
