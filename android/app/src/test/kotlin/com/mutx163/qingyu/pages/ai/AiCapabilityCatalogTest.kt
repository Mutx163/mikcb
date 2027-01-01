package com.mutx163.qingyu.pages.ai

import java.time.LocalDate
import kotlin.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class AiCapabilityCatalogTest {
    @Test fun catalogUsesLiveAvailabilityAndKeepsOriginalProfile() {
        var available = true
        var actual: AiExecutionContext? = null
        val provider = object : AiToolProvider {
            override fun definitions(context: AiExecutionContext) = if (available) listOf(
                AiToolDefinition("set_value", "Assign", "{}", AiCapabilityScope.PROFILE, true)) else emptyList()
            override suspend fun execute(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationResult {
                actual = context
                return AiOperationResult.Completed(argumentsJson)
            }
        }
        val context = AiExecutionContext("request", "original", LocalDate.of(2027, 1, 1))
        val catalog = AiCapabilityCatalog(listOf(provider))
        suspend { catalog.execute("set_value", "{}", context) }.startCoroutine(object : Continuation<AiOperationResult> {
            override val context = EmptyCoroutineContext
            override fun resumeWith(result: Result<AiOperationResult>) { assertEquals(AiOperationResult.Completed("{}"), result.getOrThrow()) }
        })
        assertEquals(context, actual)
        available = false
        suspend { catalog.execute("set_value", "{}", context) }.startCoroutine(object : Continuation<AiOperationResult> {
            override val context = EmptyCoroutineContext
            override fun resumeWith(result: Result<AiOperationResult>) { assertTrue(result.getOrThrow() is AiOperationResult.Failed) }
        })
    }
}
