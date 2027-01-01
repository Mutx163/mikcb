package com.mutx163.qingyu.platform.ai

import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.platform.AiLocalStore
import com.mutx163.qingyu.platform.OkHttpAiClient
import com.mutx163.qingyu.platform.QingyuHttp
import kotlinx.coroutines.*

interface AiSessionManagement {
    fun currentConversation(): AiConversation
    fun isTemporary(): Boolean
    fun newConversation(temporary: Boolean)
    fun selectConversation(conversation: AiConversation)
    fun clearConversation()
}

class AiAssistantTools(private val store: AiLocalStore, private val session: AiSessionManagement, private val host: AiHostActions,
    private val visionSend: ((QingyuHttp.HttpCallSpec) -> String)? = null,
) : AiToolProvider {
    override fun definitions(context: AiExecutionContext) = listOf(
        AiToolDefinition("ai_manage", "Manage AI services, conversations and learning preferences. API keys are never accepted or returned. Service editing and permission increases require the user. test_service vision=true tests image recognition; false tests tool support. Transcription key clearing affects only the independent key, never a referenced service key.",
            """{"type":"object","properties":{"action":{"type":"string","enum":["list_services","select_service","edit_service","delete_service","clear_key","configure_service","test_service","list_models","list_conversations","new_conversation","select_conversation","clear_history","read_preferences","save_preferences","permissions","read_transcription","configure_transcription","edit_transcription","clear_transcription_key"]},"id":{"type":"string"},"temporary":{"type":"boolean"},"vision":{"type":"boolean"},"text":{"type":"string"},"name":{"type":"string"},"model":{"type":"string"},"baseUrl":{"type":"string"},"temperature":{"type":["number","null"]},"topP":{"type":["number","null"]},"maxTokens":{"type":["integer","null"]},"timeoutSeconds":{"type":"integer"},"tokenParameter":{"type":"string"},"responseFormat":{"type":"string","enum":["prompt","json_object"]},"url":{"type":"string"},"credentialServiceId":{"type":["string","null"]}},"required":["action"],"additionalProperties":false}""", AiCapabilityScope.APP, true,
            actionAccess = listOf("list_services", "select_service", "edit_service", "delete_service", "clear_key", "configure_service",
                "test_service", "list_models", "list_conversations", "new_conversation", "select_conversation", "clear_history",
                "read_preferences", "save_preferences", "permissions", "read_transcription", "configure_transcription", "edit_transcription", "clear_transcription_key").associateWith { action ->
                val read = if (action in setOf("list_conversations", "select_conversation", "clear_history")) AiDataPermission.READ_TIMETABLE else AiDataPermission.READ_SETTINGS
                val mutation = action !in setOf("list_services", "list_models", "test_service", "list_conversations", "read_preferences", "permissions", "read_transcription")
                AiToolAccess(if (action == "permissions") emptySet() else if (mutation) setOf(read, AiDataPermission.WRITE) else setOf(read), mutation)
            }, identityUsesProfile = { it["action"] in setOf("save_preferences", "clear_history", "select_conversation") }))

    override suspend fun execute(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationResult {
        val args = context.arguments ?: MiniJson.parse(argumentsJson) as Map<*, *>
        val action = args["action"] as String
        val id = args["id"] as? String
        if (action in setOf("edit_service", "clear_key", "permissions", "edit_transcription", "clear_transcription_key") ||
            action == "configure_service" && args.containsKey("baseUrl") ||
            action == "configure_transcription" && (store.transcription() == null || args.containsKey("url") || args.containsKey("credentialServiceId"))) return host.perform(AiUserActionRequest(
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
                "read_transcription" -> MiniJson.encode(store.transcriptionState())
                "configure_transcription" -> {
                    val endpoint = requireNotNull(store.transcription())
                    val changed = AiTranscriptionEndpoint.fromJson(endpoint.toJson() + args.entries.associate { it.key as String to it.value })
                    return@withContext context.commit {
                        store.updateTranscription(changed)
                        AiOperationResult.Completed(MiniJson.encode(store.transcriptionState()))
                    }
                }
                "select_service" -> return@withContext context.commit { store.select(requireNotNull(id), args["vision"] == true); AiOperationResult.Completed("selected") }
                "delete_service" -> return@withContext context.commit { store.delete(requireNotNull(id)); AiOperationResult.Completed("deleted") }
                "configure_service" -> {
                    val endpoint = store.endpoints().first { it.id == id }
                    val changed = AiEndpoint.fromJson(endpoint.toJson() + args.entries.associate { it.key as String to it.value }.filterKeys { it != "action" })
                    return@withContext context.commit { store.update(changed); AiOperationResult.Completed(MiniJson.encode(changed.toJson())) }
                }
                "test_service" -> {
                    val endpoint = store.endpoints().first { it.id == id }
                    if (args["vision"] == true) return@withContext AiOperationResult.Completed(serviceRequest {
                        verifyAiVision(it, endpoint, store.key(endpoint.id))
                        "vision_supported"
                    })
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
        val client = OkHttpAiClient(visionSend)
        val cancellation = currentCoroutineContext()[Job]?.invokeOnCompletion(onCancelling = true, invokeImmediately = true) { client.cancel() }
        try { return request(client).also { currentCoroutineContext().ensureActive() } }
        finally { cancellation?.dispose(); client.cancel() }
    }
}

internal fun verifyAiVision(client: OkHttpAiClient, endpoint: AiEndpoint, key: String) {
    val response = client.complete(endpoint, key, listOf(AiMessage("user",
        "Read the text in this image. Reply as JSON: {\"action\":\"reply\",\"reply\":\"exact image text\"}",
        listOf("data:image/png;base64," + AI_VISION_TEST_IMAGE))))
    require(response.text.contains("123")) { "ai_invalid_response" }
}

private const val AI_VISION_TEST_IMAGE = "iVBORw0KGgoAAAANSUhEUgAAAMgAAABkCAYAAADDhn8LAAAAAXNSR0IArs4c6QAAAARnQU1BAACxjwv8YQUAAAAJcEhZcwAADsMAAA7DAcdvqGQAAASXSURBVHhe7dvtdaMwEIVhl+eCXI57oRV3wh4cO0Ej6eqDkRfw+5yjP9kgQJqLhOO9zACyLvYHAP4QEEAgIIBAQACBgAACAQEEAgIIBAQQCAggEBBAICCAQEAAgYAAAgEBBAICCAQEEAgIIBAQQCAggEBAAIGAAAIBAQQCAggEBBAICCAQEED4UEAe8/16mS+XdLveH/aArMf92n2sNd3W13GdN3QlTPPtdY7bZP+twuM+XxNj1tufHb/f1tPZFxgbkOkWT4Rst7k8TTZsnYVtrm1L0JR1CJtqUATDtqp+K+di1Dgc1aCA2CJua8VJssVzvc+FI4y/p3rf8XXs07qqkBeVxVzdd2t/srPvMiAgpvhKg26LvfT7L7b4iqFa+cTWyl7f0gq39BKPX+rewntYWmb1TYxvfB3xOePf+U7OAUmsHLVP58REpgrjjz1XZaF/YGsVF2990YXBKtxTxb2E15IJ0ZMZz9p5OznXgNinZmrCNPskKxSIDVVxUgdvrez1mFYOSFikNeMXBCC6n/B+i/0F16/C9D0cA2KKr1wNabbICv20hHLc1soG+6fdprDgC7di7r3y+oJVxBb1+vwV/fWc/+TcAtK0NShoK+TKrZbZjhSLtUluZdoSEFvsGT3H5MiwfSengJgiLVZCgVlF1KrwZFedwlZj8/VF3v3bcDYGpIdbUY8eo2NyCkjjXreoPXB2q7U+pP5FtddjfiRveXxAgnvrPIEduzFjdEw+AQmeYvYp2ke/fKbYrdZrkodurUoGB8SsnPX9p9+Z6sf6e+w2IOFTrfKJFm3NpuaVyNfIgGz5WDYfkO2r/7m4BKSrmAt6+8z9DaKlDz+jAmJXy8aHkn1ni1pjfyd2uoDkno5+xdliREBsOHz6jR8shGThEpDdbLHe7HePPCqoi3dAxoTj127GbT8GBMRn0tpf0tfCVcTjevp4BiReGbf1l+b596wz8AnIDj7mDZ0sINE7w8DC7f5k7JycArLlE5WE6NOo1t5OFBC77Wndbjbby9jtg1NAOpbmacpO9Kb3j6e9TPK2gER/wGt88ATHVx+7l7HbB7eA2IEtTcj6HSNYIex2omuG9jLJ/QGJwtFy8FvPhyc9x5yYY0BaJjV+4fxZKezPe1aPxbEDUj+OBR1b1fFfyzkW14DYgng2tZJE++uw9dbFoQNix6TqoLyWb0bbYNYE6uycA7JIhERNtN1SuUzOUQPi/GHHIjG+8djaldvp3CcwICCLTEgaW7mgcg4aELt6NLfMCtHcL1urt0EBeWmemFTLTLp0zIDEX/dobWKsEitJsrFyBMYG5FdpRVlPbGK5T24LlCMGpDRGNU0E5C330CIYSR8KSAfP/0oKdNpvQFamiXjg/zhEQID/hYAAAgEBBAICCAQEEAgIIBAQQCAggEBAAIGAAAIBAQQCAggEBBAICCAQEEAgIIBAQACBgAACAQEEAgIIBAQQCAggEBBAICCAQEAAgYAAAgEBBAICCAQEEAgIIBAQQCAggEBAAIGAAAIBAQQCAggEBBAICCAQEEAgIIBAQACBgAACAQEEAgIIBAQQ/gHQeLHOyYZwbwAAAABJRU5ErkJggg=="
