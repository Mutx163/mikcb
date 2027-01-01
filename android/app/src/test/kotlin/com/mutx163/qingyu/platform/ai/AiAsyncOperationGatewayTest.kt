package com.mutx163.qingyu.platform.ai

import com.mutx163.qingyu.pages.ai.*
import java.time.LocalDate
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class AiAsyncOperationGatewayTest {
    private val execution = AiExecutionContext("stable-request", "original", LocalDate.of(2027, 1, 1))

    @Test fun cancellingAfterSynchronousCommitKeepsTheCommittedReceipt() = runBlocking {
        val committed = CompletableDeferred<Unit>()
        val release = java.util.concurrent.CountDownLatch(1)
        val executor = object : AiOperationExecutor {
            override fun definitions(context: AiExecutionContext) = emptyList<AiToolDefinition>()
            override suspend fun execute(name: String, arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult = withContext(Dispatchers.IO) {
                context.commit {
                    committed.complete(Unit)
                    release.await()
                    AiOperationResult.Completed("really_saved")
                }
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val gateway = AiAsyncOperationGateway(executor, unusedHost(), scope)
            gateway.submit("save", "{}", execution)
            committed.await()
            gateway.cancel(execution.requestId)
            release.countDown()
            withTimeout(3000) { while (gateway.status(execution.requestId)?.status == AiOperationStatus.RUNNING) yield() }
            assertEquals(AiOperationResult.Completed("really_saved"), gateway.status(execution.requestId)?.result)
        } finally { release.countDown(); scope.cancel() }
    }

    @Test fun endedScopeRejectsSubmissionInsteadOfLeavingRunningReceipt() {
        val scope = CoroutineScope(Job())
        scope.cancel()
        val executor = object : AiOperationExecutor {
            override fun definitions(context: AiExecutionContext) = emptyList<AiToolDefinition>()
            override suspend fun execute(name: String, arguments: Map<String, Any?>, context: AiExecutionContext) = error("must not run")
        }
        assertEquals(AiOperationStatus.FAILED, AiAsyncOperationGateway(executor, unusedHost(), scope).submit("save", "{}", execution).status)
    }

    @Test fun synchronousSubmissionReturnsBeforeExecutionAndNeverReplaysSameIdentity() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var writes = 0
        val executor = object : AiOperationExecutor {
            override fun definitions(context: AiExecutionContext) = emptyList<AiToolDefinition>()
            override suspend fun execute(name: String, arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult {
                assertEquals("original", context.profileId)
                gate.await()
                writes++
                return AiOperationResult.Completed("saved")
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val gateway = AiAsyncOperationGateway(executor, unusedHost(), scope)
            assertEquals(AiOperationStatus.RUNNING, gateway.submit("assign", "{}", execution).status)
            gateway.submit("assign", "{}", execution)
            val otherGrant = gateway.submit("assign", "{}", execution.copy(grantId = "another"))
            assertEquals("ai_request_reused", (otherGrant.result as AiOperationResult.Failed).code)
            assertEquals(0, writes)
            gateway.forget(execution.requestId)
            assertEquals(AiOperationStatus.RUNNING, gateway.status(execution.requestId)?.status)
            gate.complete(Unit)
            assertEquals(AiOperationStatus.COMPLETED, gateway.status(execution.requestId)?.status)
            gateway.submit("assign", "{}", execution)
            assertEquals(1, writes)
            assertEquals(AiOperationStatus.FAILED, gateway.submit("assign", "different", execution).status)
            scope.cancel()
            assertEquals(AiOperationResult.Completed("saved"), gateway.submit("assign", "{}", execution).result)
            gateway.forget(execution.requestId)
            assertNull(gateway.status(execution.requestId))
            assertEquals(AiOperationStatus.FAILED, gateway.submit("assign", "{}", execution).status)
            assertEquals(1, writes)
        } finally { scope.cancel() }
    }

    @Test fun waitingReceiptAndCancellationRemainTerminalAfterLateAnswer() = runBlocking {
        val answer = CompletableDeferred<AiOperationResult>()
        val host = object : AiHostActions { override suspend fun perform(request: AiUserActionRequest) = answer.await() }
        val executor = object : AiOperationExecutor {
            override fun definitions(context: AiExecutionContext) = emptyList<AiToolDefinition>()
            override suspend fun execute(name: String, arguments: Map<String, Any?>, context: AiExecutionContext) =
                AiOperationResult.NeedsUserAction(AiUserActionRequest("confirm", AiUserActionKind.CONFIRM, null, "Confirm", "{}", context.profileId))
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val gateway = AiAsyncOperationGateway(executor, host, scope)
            gateway.submit("assign", "{}", execution)
            assertEquals(AiOperationStatus.WAITING, gateway.status(execution.requestId)?.status)
            assertEquals(AiOperationStatus.CANCELLED, gateway.cancel(execution.requestId)?.status)
            answer.complete(AiOperationResult.Completed("late"))
            assertEquals(AiOperationStatus.CANCELLED, gateway.status(execution.requestId)?.status)
        } finally { scope.cancel() }
    }

    private fun unusedHost() = object : AiHostActions { override suspend fun perform(request: AiUserActionRequest): AiOperationResult = error("unexpected") }
}
