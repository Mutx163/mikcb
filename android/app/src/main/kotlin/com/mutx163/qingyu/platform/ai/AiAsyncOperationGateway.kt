package com.mutx163.qingyu.platform.ai

import com.mutx163.qingyu.pages.ai.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.*

class AiAsyncOperationGateway(
    private val executor: AiOperationExecutor,
    private val host: AiHostActions,
    private val scope: CoroutineScope,
) : AiExternalOperationGateway, AiLanReceiptObserver {
    private class Execution(val id: String) : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<Execution>
    }
    companion object {
        internal suspend fun currentExecutionId(): String? = currentCoroutineContext()[Execution]?.id
    }
    private val receipts = ConcurrentHashMap<String, AiOperationReceipt>()
    private val jobs = ConcurrentHashMap<String, Job>()
    private val observers = mutableMapOf<String, (AiOperationReceipt) -> Unit>()
    private val requests = ConcurrentHashMap<String, List<String?>>()
    private val forgotten = ConcurrentHashMap.newKeySet<String>()

    suspend fun awaitUserAction(request: AiUserActionRequest, action: suspend () -> AiOperationResult): AiOperationResult {
        val id = currentCoroutineContext()[Execution]?.id
        if (id != null) receipts.computeIfPresent(id) { _, receipt ->
            AiOperationReceipt(id, receipt.toolName, AiOperationResult.NeedsUserAction(request))
        }
        val result = action()
        if (id != null) receipts.computeIfPresent(id) { _, receipt ->
            AiOperationReceipt(id, receipt.toolName)
        }
        return result
    }

    @Synchronized override fun submit(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationReceipt {
        if (context.requestId in forgotten) return AiOperationReceipt(context.requestId, name, AiOperationResult.Failed("ai_request_expired", "ai_request_expired"))
        val request = listOf(name, argumentsJson, context.profileId, context.date.toString(), context.operationId, context.grantId)
        val prior = requests[context.requestId]
        if (prior != null && prior != request) return AiOperationReceipt(context.requestId, name, AiOperationResult.Failed("ai_request_reused", "ai_request_reused"))
        receipts[context.requestId]?.let { return it }
        if (!scope.isActive) return AiOperationReceipt(context.requestId, name, AiOperationResult.Failed("ai_session_ended", "ai_session_ended"))
        val receipt = AiOperationReceipt(context.requestId, name)
        requests[context.requestId] = request
        receipts[context.requestId] = receipt
        val commits = AiOperationCommitState()
        val job = scope.launch(Execution(context.requestId) + commits, start = CoroutineStart.LAZY) {
            val result = try {
                val result = executor.execute(name, argumentsJson, context)
                if (result is AiOperationResult.NeedsUserAction) awaitUserAction(result.request) { host.perform(result.request) } else result
            } catch (cancelled: CancellationException) { commits.committed ?: AiOperationResult.Cancelled("ai_cancelled") }
            catch (error: Exception) { commits.committed ?: AiOperationResult.Failed("ai_execution_failed", error.message ?: "ai_execution_failed") }
            receipts.computeIfPresent(context.requestId) { _, _ ->
                AiOperationReceipt(context.requestId, name, result)
            }
        }
        jobs[context.requestId] = job
        job.invokeOnCompletion {
            val terminal = receipts.computeIfPresent(context.requestId) { _, current ->
                if (current.status in setOf(AiOperationStatus.RUNNING, AiOperationStatus.WAITING))
                    AiOperationReceipt(context.requestId, name, commits.committed ?: AiOperationResult.Cancelled("ai_cancelled"))
                else current
            }
            jobs.remove(context.requestId, job)
            val receive = synchronized(observers) { observers.remove(context.requestId) }
            if (terminal != null) receive?.invoke(terminal)
        }
        job.start()
        return receipt
    }

    override fun status(requestId: String) = receipts[requestId]

    override fun onTerminal(requestId: String, receive: (AiOperationReceipt) -> Unit) {
        synchronized(observers) {
            if (jobs.containsKey(requestId)) {
                observers[requestId] = receive
                return
            }
        }
        receipts[requestId]?.let(receive)
    }

    @Synchronized override fun forget(requestId: String) {
        receipts.computeIfPresent(requestId) { _, receipt ->
            if (receipt.status in setOf(AiOperationStatus.RUNNING, AiOperationStatus.WAITING)) return@computeIfPresent receipt
            forgotten.add(requestId)
            requests.remove(requestId)
            null
        }
    }
    override fun cancel(requestId: String): AiOperationReceipt? {
        jobs[requestId]?.cancel()
        return receipts[requestId]
    }
}
