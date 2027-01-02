package com.mutx163.qingyu.platform

import android.content.Context
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.AiEndpoint
import com.mutx163.qingyu.pages.ai.AiConversation
import com.mutx163.qingyu.pages.ai.AiMessage
import com.mutx163.qingyu.pages.ai.AiMessageKind
import com.mutx163.qingyu.pages.ai.AiOperationFact
import com.mutx163.qingyu.pages.ai.AiOperationResult
import com.mutx163.qingyu.pages.ai.AiAttachmentInfo
import com.mutx163.qingyu.pages.ai.AiOperationTarget
import com.mutx163.qingyu.pages.ai.AiTranscriptionEndpoint
import java.time.LocalDate
import java.io.IOException

class AiLocalStore(context: Context, private val cipher: SecretCipher = KeystoreSecretCipher("qingyu_ai_credentials")) {
    private val prefs = context.getSharedPreferences("qingyu_ai_private", Context.MODE_PRIVATE)
    fun endpoints(): List<AiEndpoint> = (MiniJson.tryParse(prefs.getString("endpoints", null)) as? List<*>)
        ?.map { AiEndpoint.fromJson(it as Map<*, *>) }.orEmpty()
    fun selected(vision: Boolean = false): AiEndpoint? = endpoints().let { entries ->
        entries.firstOrNull { it.id == prefs.getString(when (vision) { true -> "vision"; false -> "selected" }, null) } ?: entries.firstOrNull()
    }
    fun key(id: String): String = prefs.getString("key:$id", null)?.let(cipher::decrypt).orEmpty()
    fun save(endpoint: AiEndpoint, key: String, vision: Boolean) {
        require(key.isNotBlank() && key.none(Char::isISOControl)) { "ai_invalid_key" }
        val entries = endpoints().filterNot { it.id == endpoint.id } + endpoint
        val editor = prefs.edit().putString("endpoints", MiniJson.encode(entries.map(AiEndpoint::toJson)))
            .putString("key:${endpoint.id}", cipher.encrypt(key)).putString("selected", endpoint.id)
        if (vision) editor.putString("vision", endpoint.id)
        if (!editor.commit()) throw IOException("ai_save_failed")
    }
    fun delete(id: String) {
        if (!prefs.edit().putString("endpoints", MiniJson.encode(endpoints().filterNot { it.id == id }.map(AiEndpoint::toJson)))
                .remove("key:$id").commit()) throw IOException("ai_save_failed")
    }
    fun conversations(profileId: String): List<AiConversation> = (MiniJson.tryParse(prefs.getString("history:$profileId", null)) as? List<*>)
        ?.map { entry ->
            val map = entry as Map<*, *>
            AiConversation(map["id"] as String, profileId, map["title"] as String, LocalDate.parse(map["date"] as String),
                (map["messages"] as List<*>).map { raw ->
                    val message = raw as Map<*, *>
                    val receipt = if (message["role"] == "assistant" && map["lastOperation"] != null)
                        MiniJson.tryParse(message["text"] as String) as? Map<*, *> else null
                    val linkedReceipt = receipt != null && receipt.keys == setOf("id", "status", "profileId") &&
                        receipt["id"] == map["lastOperation"] && receipt["profileId"] == profileId &&
                        receipt["status"] in setOf("applied", "undone")
                    AiMessage(message["role"] as String, message["text"] as String, visible = message["visible"] as? Boolean ?: true,
                        kind = when {
                            message["kind"] != null -> AiMessageKind.valueOf(message["kind"] as String)
                            linkedReceipt -> AiMessageKind.OPERATION_RECEIPT
                            else -> AiMessageKind.DIALOGUE
                        }, attachments = (message["attachments"] as? List<*>).orEmpty().map { item ->
                            val attachment = item as Map<*, *>
                            AiAttachmentInfo(attachment["name"] as String, attachment["mimeType"] as String,
                                (attachment["page"] as? Number)?.toInt())
                        })
                }, map["draft"] as? String ?: "", map["lastOperation"] as? String,
                operations = (map["operations"] as? List<*>).orEmpty().map { raw ->
                    val fact = raw as Map<*, *>
                    AiOperationFact(fact["requestId"] as String, fact["operationId"] as String, fact["profileId"] as? String,
                        fact["toolName"] as String, AiOperationResult.Completed(fact["receipt"] as String), fact["undoOperationId"] as? String,
                        (fact["outcomes"] as Map<*, *>).entries.associate { it.key as String to it.value as String },
                        requestText = fact["requestText"] as? String ?: "", messageCount = (fact["messageCount"] as? Number)?.toInt(),
                        targets = (fact["targets"] as? List<*>).orEmpty().map { item ->
                            val target = item as Map<*, *>
                            AiOperationTarget(target["action"] as String, target["name"] as String)
                        })
                })
        }.orEmpty()
    fun historyVersion(profileId: String): Long = prefs.getLong("historyVersion:$profileId", 0)
    fun saveConversation(conversation: AiConversation, expectedVersion: Long = historyVersion(conversation.profileId)) = synchronized(prefs) {
        if (historyVersion(conversation.profileId) != expectedVersion) return@synchronized
        val entries = (conversations(conversation.profileId).filterNot { it.id == conversation.id } + conversation).takeLast(50)
        if (!prefs.edit().putString("history:${conversation.profileId}", "[${entries.joinToString(",") { it.encode() }}]").commit()) throw IOException("ai_save_failed")
    }
    fun clearHistory(profileId: String) = synchronized(prefs) {
        if (!prefs.edit().putLong("historyVersion:$profileId", historyVersion(profileId) + 1).remove("history:$profileId").commit()) throw IOException("ai_save_failed")
    }
    fun permission(name: String): Boolean = prefs.getBoolean("permission:$name", true)
    fun savePermission(name: String, allowed: Boolean) {
        if (!prefs.edit().putBoolean("permission:$name", allowed).commit()) throw IOException("ai_save_failed")
    }
    fun preferences(profileId: String): String = prefs.getString("preference:$profileId", "").orEmpty()
    fun savePreferences(profileId: String, text: String) {
        require(text.length <= 2000) { "ai_invalid_parameters" }
        if (!prefs.edit().putString("preference:$profileId", text).commit()) throw IOException("ai_save_failed")
    }
    fun clearKey(id: String) { if (!prefs.edit().remove("key:$id").commit()) throw IOException("ai_save_failed") }
    fun select(id: String, vision: Boolean = false) {
        require(endpoints().any { it.id == id }) { "ai_invalid_service" }
        if (!prefs.edit().putString(if (vision) "vision" else "selected", id).commit()) throw IOException("ai_save_failed")
    }
    fun update(endpoint: AiEndpoint) {
        require(endpoints().any { it.id == endpoint.id }) { "ai_invalid_service" }
        if (!prefs.edit().putString("endpoints", MiniJson.encode(endpoints().map { if (it.id == endpoint.id) endpoint.toJson() else it.toJson() })).commit()) throw IOException("ai_save_failed")
    }
    fun pendingAction(): String? = prefs.getString("pendingAction", null)
    @Synchronized fun savePendingAction(description: String?) {
        if (!prefs.edit().putString("pendingAction", description).commit()) throw IOException("ai_save_failed")
    }
    @Synchronized fun clearPendingAction(expected: String) {
        if (prefs.getString("pendingAction", null) != expected) return
        savePendingAction(null)
    }
    fun transcription(): AiTranscriptionEndpoint? = (MiniJson.tryParse(prefs.getString("transcription", null)) as? Map<*, *>)?.let(AiTranscriptionEndpoint::fromJson)
    fun transcriptionState(): Map<String, Any?> = transcription().let { endpoint ->
        endpoint?.toJson().orEmpty() + mapOf("hasKey" to (endpoint?.let(::transcriptionKey)?.isNotBlank() == true))
    }
    fun clearTranscriptionKey() {
        if (!prefs.edit().remove("transcriptionKey").commit()) throw IOException("ai_save_failed")
    }
    fun transcriptionKey(endpoint: AiTranscriptionEndpoint): String {
        endpoint.credentialServiceId?.let { id ->
            if (endpoints().none { it.id == id }) return ""
            return key(id)
        }
        return prefs.getString("transcriptionKey", null)?.let(cipher::decrypt).orEmpty()
    }
    fun updateTranscription(endpoint: AiTranscriptionEndpoint) {
        val saved = requireNotNull(transcription()) { "ai_invalid_service" }
        require(endpoint.url == saved.url && endpoint.credentialServiceId == saved.credentialServiceId) { "ai_invalid_parameters" }
        if (!prefs.edit().putString("transcription", MiniJson.encode(endpoint.toJson())).commit()) throw IOException("ai_save_failed")
    }
    fun saveTranscription(endpoint: AiTranscriptionEndpoint, key: String) {
        val editor = prefs.edit().putString("transcription", MiniJson.encode(endpoint.toJson()))
        if (endpoint.credentialServiceId == null) {
            require(key.isNotBlank() || prefs.contains("transcriptionKey")) { "ai_invalid_key" }
            require(key.none(Char::isISOControl)) { "ai_invalid_key" }
            if (key.isNotBlank()) editor.putString("transcriptionKey", cipher.encrypt(key))
        }
        if (!editor.commit()) throw IOException("ai_save_failed")
    }
}
