package com.mutx163.qingyu.pages.ai

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext

class AiOperationAuthorization(val check: () -> AiOperationResult.Failed?,
    val checkShared: (() -> AiOperationResult.Failed?)? = null,
) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<AiOperationAuthorization>
}

class AiOperationCommitState : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<AiOperationCommitState>
    @Volatile var committed: AiOperationResult.Completed? = null
        private set
    fun record(result: AiOperationResult.Completed) { committed = result }
}

suspend fun AiExecutionContext.checkpoint(): AiOperationResult.Failed? {
    return authorize?.invoke()
}

/** Call at the actual synchronous persistence boundary, after any user wait. */
suspend fun AiExecutionContext.commit(block: () -> AiOperationResult.Completed): AiOperationResult {
    checkpoint()?.let { return it }
    val state = coroutineContext[AiOperationCommitState]
    return block().also { state?.record(it) }
}
