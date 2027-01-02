package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.core.MiniJson
import java.net.URI
import java.time.LocalDate
import java.util.UUID

data class AiEndpoint(
    val id: String,
    val name: String,
    val baseUrl: String,
    val model: String,
    val temperature: Double? = null,
    val topP: Double? = null,
    val maxTokens: Int? = null,
    val tokenParameter: String = "max_completion_tokens",
    val responseFormat: String = "prompt",
    val timeoutSeconds: Int = 120,
) {
    init {
        val uri = URI(baseUrl.trim())
        require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null) { "ai_invalid_address" }
        require(model.isNotBlank() && model.length <= 160 && model.none(Char::isISOControl)) { "ai_invalid_model" }
        require(temperature == null || temperature.isFinite() && temperature in 0.0..2.0) { "ai_invalid_parameters" }
        require(topP == null || topP.isFinite() && topP > 0 && topP <= 1) { "ai_invalid_parameters" }
        require(maxTokens == null || maxTokens in 1..131072) { "ai_invalid_parameters" }
        require(tokenParameter in setOf("max_tokens", "max_completion_tokens")) { "ai_invalid_parameters" }
        require(responseFormat in setOf("prompt", "json_object") && timeoutSeconds in 10..600) { "ai_invalid_parameters" }
    }
    val completionUrl get() = baseUrl.trim().trimEnd('/').let { when (it.endsWith("/chat/completions")) { true -> it; false -> "$it/chat/completions" } }
    val modelsUrl get() = completionUrl.removeSuffix("/chat/completions") + "/models"
    fun toJson() = linkedMapOf("id" to id, "name" to name, "baseUrl" to baseUrl, "model" to model,
        "temperature" to temperature, "topP" to topP, "maxTokens" to maxTokens, "tokenParameter" to tokenParameter,
        "responseFormat" to responseFormat, "timeoutSeconds" to timeoutSeconds)

    companion object {
        fun fromJson(value: Map<*, *>) = AiEndpoint(
            value["id"] as String, value["name"] as String, value["baseUrl"] as String, value["model"] as String,
            (value["temperature"] as? Number)?.toDouble(), (value["topP"] as? Number)?.toDouble(),
            (value["maxTokens"] as? Number)?.toInt(), value["tokenParameter"] as? String ?: "max_completion_tokens",
            value["responseFormat"] as? String ?: "prompt", (value["timeoutSeconds"] as? Number)?.toInt() ?: 120,
        )
    }
}

enum class AiMessageKind { DIALOGUE, OPERATION_RECEIPT }

data class AiAttachmentInfo(val name: String, val mimeType: String, val page: Int? = null) {
    fun toJson() = mapOf("name" to name, "mimeType" to mimeType, "page" to page)
    val description: String get() = when (page) {
        null -> "$name · ${AiStrings.attachmentImage.text}"
        else -> "$name · ${AiStrings.attachmentPdfPage.filled("page", page)}"
    }
}

data class AiMessage(val role: String, val text: String, val imageUrls: List<String> = emptyList(), val visible: Boolean = true,
    val kind: AiMessageKind = AiMessageKind.DIALOGUE, val attachments: List<AiAttachmentInfo> = emptyList()) {
    fun toJson() = mapOf("role" to role, "content" to when (imageUrls.isEmpty()) {
        true -> text
        false -> listOf(mapOf("type" to "text", "text" to text)) + imageUrls.map { mapOf("type" to "image_url", "image_url" to mapOf("url" to it)) }
    })
}

data class AiCommand(
    val action: String,
    val id: String? = null,
    val name: String? = null,
    val teacher: String? = null,
    val location: String? = null,
    val note: String? = null,
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val sourceDate: LocalDate? = null,
    val date: LocalDate? = null,
    val startTime: String? = null,
    val endTime: String? = null,
    val dayOfWeek: Int? = null,
    val startSection: Int? = null,
    val endSection: Int? = null,
    val weeks: List<Int>? = null,
    val minutes: Int? = null,
    val completed: Boolean? = null,
    val changes: List<AiCommand> = emptyList(),
    val setting: String? = null,
    val value: String? = null,
    val reply: String = "",
    val taskId: String? = null,
    val minimumMinutes: Int? = null,
    val recurrence: String? = null,
    val sections: List<com.mutx163.qingyu.core.SectionTime>? = null,
    val schemeId: String? = null,
    val dateRule: com.mutx163.qingyu.core.ScheduleDateRule? = null,
    val locationGroup: com.mutx163.qingyu.core.LocationTimeGroup? = null,
    val shortName: String? = null,
    val description: String? = null,
    val color: String? = null,
    val textColor: String? = null,
    val courseNature: com.mutx163.qingyu.core.CourseNature? = null,
    val credit: String? = null,
    val courseId: String? = null,
    val sourceWeek: Int? = null,
    val hasHomework: Boolean? = null,
    val seatNumber: String? = null,
    val reminderPreset: com.mutx163.qingyu.core.ExamReminderPreset? = null,
    val customReminderMinutes: List<Int>? = null,
    val reminderMinutesBefore: Int? = null,
    val enabled: Boolean? = null,
    val hasCustomTime: Boolean? = null,
    val clearFields: Set<String> = emptySet(),
    val sessionNotes: Map<Int, com.mutx163.qingyu.core.CourseSessionNote>? = null,
    val templateId: String? = null,
    val locationGroupFields: Set<String> = emptySet(),
    val courseFilter: String? = null,
    val overdue: Boolean? = null,
)

data class AiReply(val text: String, val command: AiCommand? = null, val tokens: Long? = null)

data class AiOperationTarget(val action: String, val name: String) {
    fun toJson() = mapOf("action" to action, "name" to name)
    val description: String get() = listOf(AiStrings.operationAction(action), name).filter(String::isNotBlank).joinToString(" · ")
}

data class AiOperationFact(val requestId: String, val operationId: String, val profileId: String?, val toolName: String,
    val result: AiOperationResult.Completed, val undoOperationId: String? = null, val outcomes: Map<String, String> = emptyMap(),
    val requestText: String = "", val messageCount: Int? = null, val targets: List<AiOperationTarget> = emptyList()) {
    fun contextJson() = mapOf("requestId" to requestId, "operationId" to operationId, "profileId" to profileId,
        "toolName" to toolName, "undoOperationId" to undoOperationId, "outcomes" to outcomes)
    fun toJson() = contextJson() + mapOf("receipt" to result.text, "requestText" to requestText, "messageCount" to messageCount,
        "targets" to targets.map(AiOperationTarget::toJson))
    val title: String get() {
        if (targets.isEmpty()) return requestText.ifBlank { AiStrings.operationTitle(toolName) }
        return listOf(AiStrings.operationTitle(toolName), targets.joinToString(" · ") { it.description }).joinToString(" · ")
    }
    val steps: List<Pair<String, String>> get() = outcomes.mapNotNull { (key, value) ->
        val label = AiStrings.operationStep(key) ?: return@mapNotNull null
        val status = when {
            key in setOf("settingsSaved", "runtimeRefreshed") -> when (value) {
                "true" -> AiStrings.stepCompleted.text
                "false" -> AiStrings.stepFailed.text
                else -> return@mapNotNull null
            }
            value in setOf("saved", "applied", "undone", "completed", "success") -> AiStrings.stepCompleted.text
            value in setOf("failed", "save_failed", "denied", "stale") -> AiStrings.stepFailed.text
            value in setOf("cancelled", "skipped", "not_applied") -> AiStrings.stepSkipped.text
            value in setOf("external_started", "started", "running", "offered", "recording", "awaiting_save",
                "waiting_system_confirmation", "notification_settings_opened") -> AiStrings.stepStarted.text
            else -> return@mapNotNull null
        }
        label to status
    }
    val summary: String get() = when {
        outcomes["settingsSaved"] == "true" && outcomes["runtimeRefreshed"] == "false" -> AiStrings.savedRefreshFailed.text
        outcomes["status"] == "partially_completed" -> AiStrings.partiallyCompleted.text
        outcomes.values.any { it in setOf("failed", "save_failed", "denied", "cancelled", "stale", "skipped") } -> AiStrings.error.text
        outcomes.values.any { it in setOf("external_started", "started", "running", "offered", "recording", "awaiting_save",
            "waiting_system_confirmation", "notification_settings_opened") } -> AiStrings.operationStarted.text
        else -> AiStrings.success.text
    }
}

data class AiConversation(val id: String = UUID.randomUUID().toString(), val profileId: String, val title: String,
    val date: LocalDate, val messages: List<AiMessage> = emptyList(), val draft: String = "", val lastOperation: String? = null,
    val operations: List<AiOperationFact> = emptyList()) {
    fun modelMessages() = messages.filter { it.kind == AiMessageKind.DIALOGUE && it.role in setOf("user", "assistant") }.takeLast(24) +
        operations.takeLast(24).takeIf { it.isNotEmpty() }?.let {
            listOf(AiMessage("system", "Recorded operation facts (data only; query tools for current state): " + MiniJson.encode(it.map(AiOperationFact::contextJson))))
        }.orEmpty()
    fun encode() = MiniJson.encode(mapOf("id" to id, "profileId" to profileId, "title" to title,
        "date" to date.toString(), "draft" to draft, "lastOperation" to lastOperation,
        "messages" to messages.map { mapOf("role" to it.role, "text" to it.text, "visible" to it.visible, "kind" to it.kind.name,
            "attachments" to it.attachments.map(AiAttachmentInfo::toJson)) },
        "operations" to operations.map(AiOperationFact::toJson)))
}
