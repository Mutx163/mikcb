package com.mutx163.qingyu.platform.ai

import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.platform.AiLocalStore
import com.mutx163.qingyu.platform.OkHttpAiClient
import kotlinx.coroutines.*

interface AiSessionManagement {
    fun currentConversation(): AiConversation
    fun isTemporary(): Boolean
    fun newConversation(temporary: Boolean)
    fun selectConversation(conversation: AiConversation)
    fun clearConversation()
}

class AiAssistantTools(private val store: AiLocalStore, private val session: AiSessionManagement, private val host: AiHostActions) : AiToolProvider {
    override fun definitions(context: AiExecutionContext) = listOf(
        AiToolDefinition("ai_manage", "Manage AI services, conversations and learning preferences. API keys are never accepted or returned. Service editing and permission increases require the user.",
            """{"type":"object","properties":{"action":{"type":"string","enum":["list_services","select_service","edit_service","delete_service","clear_key","configure_service","test_service","list_models","list_conversations","new_conversation","select_conversation","clear_history","read_preferences","save_preferences","permissions"]},"id":{"type":"string"},"temporary":{"type":"boolean"},"vision":{"type":"boolean"},"text":{"type":"string"},"name":{"type":"string"},"model":{"type":"string"},"baseUrl":{"type":"string"},"temperature":{"type":["number","null"]},"topP":{"type":["number","null"]},"maxTokens":{"type":["integer","null"]},"timeoutSeconds":{"type":"integer"},"tokenParameter":{"type":"string"}},"required":["action"],"additionalProperties":false}""", AiCapabilityScope.APP, true,
            actionAccess = listOf("list_services", "select_service", "edit_service", "delete_service", "clear_key", "configure_service",
                "test_service", "list_models", "list_conversations", "new_conversation", "select_conversation", "clear_history",
                "read_preferences", "save_preferences", "permissions").associateWith { action ->
                val read = if (action in setOf("list_conversations", "select_conversation", "clear_history")) AiDataPermission.READ_TIMETABLE else AiDataPermission.READ_SETTINGS
                val mutation = action !in setOf("list_services", "list_models", "test_service", "list_conversations", "read_preferences", "permissions")
                AiToolAccess(if (action == "permissions") emptySet() else if (mutation) setOf(read, AiDataPermission.WRITE) else setOf(read), mutation)
            }))

    override suspend fun execute(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationResult {
        val args = context.arguments ?: MiniJson.parse(argumentsJson) as Map<*, *>
        val action = args["action"] as String
        val id = args["id"] as? String
        if (action in setOf("edit_service", "clear_key", "permissions") || action == "configure_service" && args.containsKey("baseUrl")) return host.perform(AiUserActionRequest(
            context.operationId + ":service", AiUserActionKind.EDIT_SERVICE, "ai.settings", AiStrings.services.text, argumentsJson, context.profileId))
        if (action in setOf("delete_service", "clear_history")) {
            val approval = host.perform(AiUserActionRequest(context.operationId + ":confirm", AiUserActionKind.CONFIRM, null,
                if (action == "clear_history") AiStrings.clearHistory.text else AiStrings.delete.text, argumentsJson, context.profileId))
            if (approval !is AiOperationResult.Completed) return approval
        }
        context.checkpoint()?.let { return it }
        val temporary = withContext(Dispatchers.Main.immediate) { session.isTemporary() }
        if (temporary && action in setOf("read_preferences", "save_preferences"))
            return AiOperationResult.Failed("ai_temporary_preferences", "temporary_conversation")
        if (action == "clear_history") {
            val committed = currentCoroutineContext()[AiOperationCommitState]
            return withContext(NonCancellable) {
                context.authorize?.invoke()?.let { return@withContext it }
                withContext(Dispatchers.Main.immediate) { session.clearConversation() }
                withContext(Dispatchers.IO) { store.clearHistory(requireNotNull(context.profileId)) }
                AiOperationResult.Completed("cleared").also { committed?.record(it) }
            }
        }
        return withContext(Dispatchers.IO) {
            val result = when (action) {
                "list_services" -> MiniJson.encode(store.endpoints().map { it.toJson() + mapOf("hasKey" to store.key(it.id).isNotBlank(), "selected" to (store.selected()?.id == it.id)) })
                "select_service" -> return@withContext context.commit { store.select(requireNotNull(id), args["vision"] == true); AiOperationResult.Completed("selected") }
                "delete_service" -> return@withContext context.commit { store.delete(requireNotNull(id)); AiOperationResult.Completed("deleted") }
                "configure_service" -> {
                    val endpoint = store.endpoints().first { it.id == id }
                    val changed = AiEndpoint.fromJson(endpoint.toJson() + args.entries.associate { it.key as String to it.value }.filterKeys { it != "action" })
                    return@withContext context.commit { store.update(changed); AiOperationResult.Completed(MiniJson.encode(changed.toJson())) }
                }
                "test_service" -> {
                    val endpoint = store.endpoints().first { it.id == id }
                    AiKoogRunner().verifyToolSupport(endpoint, QingyuKoogHttpClient(endpoint, store.key(endpoint.id)))
                    "tools_supported"
                }
                "list_models" -> { val endpoint = store.endpoints().first { it.id == id }; serviceRequest { MiniJson.encode(it.models(endpoint, store.key(endpoint.id))) } }
                "list_conversations" -> MiniJson.encode(store.conversations(requireNotNull(context.profileId)).map { mapOf("id" to it.id, "title" to it.title, "date" to it.date.toString()) })
                "new_conversation" -> { withContext(Dispatchers.Main.immediate) { session.newConversation(args["temporary"] == true) }; "created" }
                "select_conversation" -> {
                    val conversation = store.conversations(requireNotNull(context.profileId)).first { it.id == id }
                    withContext(Dispatchers.Main.immediate) { session.selectConversation(conversation) }
                    "selected"
                }
                "read_preferences" -> store.preferences(requireNotNull(context.profileId))
                "save_preferences" -> return@withContext context.commit { store.savePreferences(requireNotNull(context.profileId), args["text"] as String); AiOperationResult.Completed("saved") }
                else -> return@withContext AiOperationResult.Failed("ai_unknown_action", "ai_unknown_action")
            }
            AiOperationResult.Completed(result)
        }
    }

    @OptIn(InternalCoroutinesApi::class)
    private suspend fun serviceRequest(request: (OkHttpAiClient) -> String): String {
        val client = OkHttpAiClient()
        val cancellation = currentCoroutineContext()[Job]?.invokeOnCompletion(onCancelling = true, invokeImmediately = true) { client.cancel() }
        try { return request(client).also { currentCoroutineContext().ensureActive() } }
        finally { cancellation?.dispose(); client.cancel() }
    }
}
