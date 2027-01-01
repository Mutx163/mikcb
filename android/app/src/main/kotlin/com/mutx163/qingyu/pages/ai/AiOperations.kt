package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.core.MiniJson
import java.time.LocalDate

data class AiExecutionContext(
    val requestId: String,
    val profileId: String?,
    val date: LocalDate,
    val operationId: String = requestId,
    val authorize: (() -> AiOperationResult.Failed?)? = null,
    val recordResult: (suspend (AiOperationFact) -> Unit)? = null,
    val activateImportTarget: ((String) -> Unit)? = null,
    val authorizeSharedWrite: (() -> AiOperationResult.Failed?)? = null,
    val authorizeOperation: ((AiOperationImpact) -> AiOperationResult.Failed?)? = null,
    val onProfileActivated: ((String?) -> Unit)? = null,
    val grantId: String? = null,
)

enum class AiSharedOperationDomain { DATE_RULES, LOCATION_GROUPS, TIME_SCHEMES }

data class AiOperationImpact(
    val profileId: String,
    val profileIds: Set<String>,
    val sharedDomains: Set<AiSharedOperationDomain>,
    val timeSchemeIds: Set<String>,
)

enum class AiCapabilityScope { APP, PROFILE, INTERACTION }

enum class AiDataPermission(val key: String) { READ_TIMETABLE("read"), READ_SETTINGS("settings"), WRITE("write") }

data class AiToolAccess(val permissions: Set<AiDataPermission>, val mutating: Boolean = false)

data class AiToolDefinition(
    val name: String,
    val description: String,
    val inputSchema: String,
    val scope: AiCapabilityScope,
    val mutating: Boolean = false,
    val access: AiToolAccess = AiToolAccess(AiDataPermission.entries.toSet(), mutating),
    val actionAccess: Map<String, AiToolAccess> = emptyMap(),
    val identityUsesProfile: (Map<*, *>) -> Boolean = { false },
    val requiresActiveProfile: (Map<*, *>) -> Boolean = { scope == AiCapabilityScope.PROFILE },
) {
    fun accessFor(arguments: Map<*, *>) = actionAccess[arguments["action"]] ?: access
}

@Suppress("UNCHECKED_CAST")
internal fun decodeAiArguments(json: String): Map<String, Any?> =
    MiniJson.parse(json) as? Map<String, Any?> ?: error("ai_invalid_request")

interface AiToolProvider {
    fun definitions(context: AiExecutionContext): List<AiToolDefinition>
    suspend fun execute(name: String, arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult
    suspend fun execute(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationResult =
        execute(name, decodeAiArguments(argumentsJson), context)
}

sealed interface AiOperationResult {
    data class Completed(val text: String) : AiOperationResult
    data class NeedsUserAction(val request: AiUserActionRequest) : AiOperationResult
    data class Cancelled(val reason: String) : AiOperationResult
    data class Failed(val code: String, val message: String) : AiOperationResult
}

data class AiUserActionRequest(
    val id: String,
    val kind: AiUserActionKind,
    val pageId: String?,
    val title: String,
    val payloadJson: String,
    val profileId: String?,
    val authorize: (() -> AiOperationResult.Failed?)? = null,
    val recordCommitted: ((AiOperationResult.Completed) -> Unit)? = null,
    val authorizeSharedWrite: (() -> AiOperationResult.Failed?)? = null,
    val onFinished: ((AiOperationResult) -> Unit)? = null,
)

enum class AiUserActionKind { OPEN_PAGE, PICK_FILE, PICK_IMAGE, LOGIN, SHARE, REQUEST_PERMISSION, CONFIRM, EDIT_SERVICE }

interface AiHostActions {
    suspend fun perform(request: AiUserActionRequest): AiOperationResult
}

interface AiOperationExecutor : AiToolProvider {
    suspend fun authorizeCached(name: String, arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult.Failed? = context.checkpoint()
}

enum class AiOperationStatus { RUNNING, WAITING, COMPLETED, CANCELLED, FAILED }

data class AiOperationReceipt(
    val requestId: String,
    val toolName: String,
    val result: AiOperationResult? = null,
    val status: AiOperationStatus = when (result) {
        null -> AiOperationStatus.RUNNING
        is AiOperationResult.NeedsUserAction -> AiOperationStatus.WAITING
        is AiOperationResult.Completed -> AiOperationStatus.COMPLETED
        is AiOperationResult.Cancelled -> AiOperationStatus.CANCELLED
        is AiOperationResult.Failed -> AiOperationStatus.FAILED
    },
)

interface AiExternalOperationGateway {
    fun submit(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationReceipt
    fun status(requestId: String): AiOperationReceipt?
    fun cancel(requestId: String): AiOperationReceipt?
    fun forget(requestId: String) {}
    fun revokePreview(grantId: String) {}
}

object AiGlobalOperations {
    @Volatile var executor: AiOperationExecutor? = null
    @Volatile var gateway: AiExternalOperationGateway? = null
}
