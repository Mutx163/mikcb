package com.mutx163.qingyu.platform.ai

import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.*
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class AiLanOperationGatewayTest {
    private val execution = AiExecutionContext("lan-operation", "original", LocalDate.of(2027, 1, 1))

    @Test fun revokingDuringCommitKeepsActualResultAfterUnbindAndReleasesOriginalReceipt() = runBlocking {
        val committed = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val executor = object : AiOperationExecutor {
            override fun definitions(context: AiExecutionContext) = emptyList<AiToolDefinition>()
            override suspend fun execute(name: String, arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult = withContext(Dispatchers.IO) {
                context.commit {
                    committed.complete(Unit)
                    release.await()
                    AiOperationResult.Completed("actually_saved")
                }
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val gateway = AiAsyncOperationGateway(executor, unusedHost(), scope)
        val previous = AiGlobalOperations.gateway
        AiGlobalOperations.gateway = gateway
        val bridge = AiLanOperationGateway()
        try {
            bridge.submit("save", "{}", execution.copy(grantId = "sender"))
            committed.await()
            AiGlobalOperations.gateway = null
            bridge.cancel(execution.requestId)
            bridge.revokePreview("sender")
            release.countDown()
            withTimeout(3000) { while (gateway.status(execution.requestId) != null) yield() }
            assertEquals(AiOperationResult.Completed("actually_saved"), bridge.status(execution.requestId)?.result)
            bridge.forget(execution.requestId)
            assertNull(bridge.status(execution.requestId))
        } finally { release.countDown(); scope.cancel(); AiGlobalOperations.gateway = previous }
    }

    @Test fun dynamicBridgeKeepsRealWaitingCancellationAndRejectsReplayAfterReceiptExpires() = runBlocking {
        val answer = CompletableDeferred<AiOperationResult>()
        val host = object : AiHostActions { override suspend fun perform(request: AiUserActionRequest) = answer.await() }
        var writes = 0
        val executor = object : AiOperationExecutor {
            override fun definitions(context: AiExecutionContext) = emptyList<AiToolDefinition>()
            override suspend fun execute(name: String, arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult {
                if (name == "wait") return AiOperationResult.NeedsUserAction(AiUserActionRequest("confirmation", AiUserActionKind.CONFIRM,
                    null, "Confirm", "{}", context.profileId, authorize = { null }, recordCommitted = {}, authorizeSharedWrite = { null }, onFinished = {}))
                writes++
                return AiOperationResult.Completed("saved")
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val gateway = AiAsyncOperationGateway(executor, host, scope)
        var current: AiExternalOperationGateway? = gateway
        val bridge = AiLanOperationGateway { current }
        try {
            bridge.submit("wait", "{}", execution)
            val waiting = bridge.status(execution.requestId)?.result as AiOperationResult.NeedsUserAction
            assertNull(waiting.request.authorize)
            assertNull(waiting.request.recordCommitted)
            assertNull(waiting.request.authorizeSharedWrite)
            assertNull(waiting.request.onFinished)
            current = null
            scope.cancel()
            assertEquals(AiOperationStatus.CANCELLED, bridge.status(execution.requestId)?.status)
            answer.complete(AiOperationResult.Completed("late"))
            assertEquals(AiOperationStatus.CANCELLED, bridge.status(execution.requestId)?.status)
        } finally { scope.cancel() }
        val nextScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val next = AiAsyncOperationGateway(executor, unusedHost(), nextScope)
            current = next
            val id = execution.copy(requestId = "unobserved-terminal")
            bridge.submit("save", "{}", id)
            next.forget(id.requestId)
            current = null
            val saved = AiOperationResult.Completed("saved")
            assertEquals(saved, bridge.status(id.requestId)?.result)
            current = next
            assertEquals(saved, bridge.submit("save", "{}", id).result)
            bridge.forget(id.requestId)
            current = gateway
            assertEquals("ai_request_expired", (bridge.submit("save", "{}", id).result as AiOperationResult.Failed).code)
            assertEquals(1, writes)

            current = object : AiExternalOperationGateway by next {}
            val unobserved = execution.copy(requestId = "poll-only")
            bridge.submit("save", "{}", unobserved)
            next.forget(unobserved.requestId)
            current = null
            val expired = bridge.status(unobserved.requestId)?.result as AiOperationResult.Failed
            assertEquals("ai_operation_expired", expired.code)
            assertEquals(true, (MiniJson.parse(expired.message) as Map<*, *>)["outcomeUnknown"])
            current = next
            assertEquals(expired, bridge.submit("save", "{}", unobserved).result)
            assertEquals(2, writes)
        } finally { nextScope.cancel() }
    }

    private fun unusedHost() = object : AiHostActions {
        override suspend fun perform(request: AiUserActionRequest): AiOperationResult = error("unexpected")
    }
}
