package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.core.MiniJson
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.IdentityHashMap

interface AiLanReceiptObserver {
    fun onTerminal(requestId: String, receive: (AiOperationReceipt) -> Unit)
}

/** The LAN service outlives the Activity that supplies the current execution gateway. */
class AiLanOperationGateway(
    private val current: () -> AiExternalOperationGateway? = { AiGlobalOperations.gateway },
) : AiExternalOperationGateway {
    private class Operation(val gateway: WeakReference<AiExternalOperationGateway>, var receipt: AiOperationReceipt, val grantId: String?)
    private val operations = linkedMapOf<String, Operation>()
    private val retired = mutableSetOf<String>()
    private val owners = mutableMapOf<String, MutableList<WeakReference<AiExternalOperationGateway>>>()

    @Synchronized override fun submit(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationReceipt {
        val id = context.requestId
        if (id in retired) return AiOperationReceipt(id, name, AiOperationResult.Failed("ai_request_expired", "ai_request_expired"))
        operations[id]?.let {
            if (it.grantId != context.grantId) return AiOperationReceipt(id, name, AiOperationResult.Failed("ai_request_reused", "ai_request_reused"))
            return requireNotNull(status(id))
        }
        val gateway = current() ?: return AiOperationReceipt(context.requestId, name, AiOperationResult.Failed("ai_unavailable", "ai_unavailable"))
        val receipt = detached(gateway.submit(name, argumentsJson, context))
        val operation = Operation(WeakReference(gateway), receipt, context.grantId)
        operations[id] = operation
        context.grantId?.let { grant ->
            val targets = owners.getOrPut(grant) { mutableListOf() }
            targets.removeAll { it.get() == null }
            if (targets.none { it.get() === gateway }) targets.add(operation.gateway)
        }
        if (gateway is AiLanReceiptObserver && receipt.status in setOf(AiOperationStatus.RUNNING, AiOperationStatus.WAITING)) {
            gateway.onTerminal(id) { terminal ->
                synchronized(this) {
                    operation.receipt = terminal
                    if (operation.grantId != null && operation.grantId !in owners) operation.gateway.get()?.forget(id)
                }
            }
        }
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
        retired.add(requestId)
        operations.remove(requestId)?.gateway?.get()?.forget(requestId)
    }

    override fun revokePreview(grantId: String) {
        val targets = Collections.newSetFromMap(IdentityHashMap<AiExternalOperationGateway, Boolean>())
        synchronized(this) {
            owners.remove(grantId)?.mapNotNullTo(targets) { it.get() }
            current()?.let(targets::add)
        }
        targets.forEach { it.revokePreview(grantId) }
    }

    private fun detached(receipt: AiOperationReceipt): AiOperationReceipt {
        val waiting = receipt.result as? AiOperationResult.NeedsUserAction ?: return receipt
        return receipt.copy(result = AiOperationResult.NeedsUserAction(waiting.request.copy(
            authorize = null, recordCommitted = null, authorizeSharedWrite = null, onFinished = null)))
    }
}
