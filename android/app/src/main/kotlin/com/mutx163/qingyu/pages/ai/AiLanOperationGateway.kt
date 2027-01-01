package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.core.MiniJson
import java.lang.ref.WeakReference

/** The LAN service outlives the Activity that supplies the current execution gateway. */
class AiLanOperationGateway(
    private val current: () -> AiExternalOperationGateway? = { AiGlobalOperations.gateway },
) : AiExternalOperationGateway {
    private data class Operation(val gateway: WeakReference<AiExternalOperationGateway>, var receipt: AiOperationReceipt)
    private val operations = linkedMapOf<String, Operation>()

    @Synchronized override fun submit(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationReceipt {
        status(context.requestId)?.let { return it }
        val gateway = current() ?: return AiOperationReceipt(context.requestId, name, AiOperationResult.Failed("ai_unavailable", "ai_unavailable"))
        val receipt = detached(gateway.submit(name, argumentsJson, context))
        operations[context.requestId] = Operation(WeakReference(gateway), receipt)
        return receipt
    }

    @Synchronized override fun status(requestId: String): AiOperationReceipt? {
        val operation = operations[requestId] ?: return null
        if (operation.receipt.status !in setOf(AiOperationStatus.RUNNING, AiOperationStatus.WAITING)) return operation.receipt
        val actual = operation.gateway.get()?.status(requestId)
        operation.receipt = actual?.let(::detached) ?: AiOperationReceipt(requestId, operation.receipt.toolName,
            AiOperationResult.Failed("ai_operation_expired", MiniJson.encode(mapOf(
                "lastKnownStatus" to operation.receipt.status.name, "outcomeUnknown" to true,
                "replayAllowed" to false))))
        return operation.receipt
    }

    @Synchronized override fun cancel(requestId: String): AiOperationReceipt? {
        operations[requestId]?.gateway?.get()?.cancel(requestId)
        return status(requestId)
    }

    @Synchronized override fun forget(requestId: String) {
        val receipt = status(requestId) ?: return
        if (receipt.status in setOf(AiOperationStatus.RUNNING, AiOperationStatus.WAITING)) return
        operations.remove(requestId)?.gateway?.get()?.forget(requestId)
    }

    private fun detached(receipt: AiOperationReceipt): AiOperationReceipt {
        val waiting = receipt.result as? AiOperationResult.NeedsUserAction ?: return receipt
        return receipt.copy(result = AiOperationResult.NeedsUserAction(waiting.request.copy(
            authorize = null, recordCommitted = null, authorizeSharedWrite = null, onFinished = null)))
    }
}
