package com.mutx163.qingyu.platform.ai

import com.mutx163.qingyu.pages.ai.*
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class AiKoogRunnerTest {
    @Test fun stoppedConnectionNeverStartsAnotherModelRequest() = runBlocking {
        val endpoint = AiEndpoint("service", "service", "https://example.com/v1", "model")
        var requests = 0
        val http = QingyuKoogHttpClient(endpoint, "key") { requests++; error("request after stop") }
        http.close()
        val failure = runCatching { AiKoogRunner().verifyToolSupport(endpoint, http) }.exceptionOrNull()
        assertEquals(0, requests)
        assertTrue(generateSequence(failure) { it.cause }.any { it.message == "ai_cancelled" })
    }
    @Test fun ordinaryTextDoesNotPassToolSupportTest() = runBlocking {
        val endpoint = AiEndpoint("service", "service", "https://example.com/v1", "model")
        val http = QingyuKoogHttpClient(endpoint, "key") { response("""{"role":"assistant","content":"OK"}""", "stop") }
        val failure = runCatching { AiKoogRunner().verifyToolSupport(endpoint, http) }.exceptionOrNull()
        assertEquals("ai_tools_unsupported", failure?.message)
    }
    @Test fun retriesKeepOperationIdentityWhileNewMutationsAndQueriesExecute() = runBlocking {
        val endpoint = AiEndpoint("service", "service", "https://example.com/v1/", "model")
        val calls = listOf("create" to "one", "create" to "one", "read" to null, "create" to "two", "read" to null)
        var request = 0
        var writes = 0
        val reads = mutableListOf<Int>()
        val identities = mutableSetOf<String>()
        val http = QingyuKoogHttpClient(endpoint, "key") {
            val call = calls.getOrNull(request++)
            if (call == null) response("""{"role":"assistant","content":"done"}""", "stop")
            else {
                val arguments = JsonObject(call.second?.let { mapOf("_operationId" to JsonPrimitive(it)) } ?: emptyMap())
                response("""{"role":"assistant","content":null,"tool_calls":[{"id":"call_$request","type":"function","function":{"name":"${call.first}","arguments":${JsonPrimitive(arguments.toString())}}}]}""", "tool_calls")
            }
        }
        val executor = object : AiOperationExecutor {
            override fun definitions(context: AiExecutionContext) = listOf(
                AiToolDefinition("create", "Create", "{\"type\":\"object\",\"properties\":{}}", AiCapabilityScope.PROFILE, true),
                AiToolDefinition("read", "Read", "{\"type\":\"object\",\"properties\":{}}", AiCapabilityScope.PROFILE))
            override suspend fun execute(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationResult {
                assertFalse(argumentsJson.contains("_operationId"))
                if (name == "create") { writes++; identities += context.operationId }
                if (name == "read") reads += writes
                return AiOperationResult.Completed(writes.toString())
            }
        }
        AiKoogRunner().run(endpoint, http, listOf(AiMessage("user", "Create twice and read after each")),
            AiExecutionContext("run", "profile", LocalDate.of(2027, 1, 1)), executor,
            object : AiHostActions { override suspend fun perform(request: AiUserActionRequest): AiOperationResult = error("unexpected") })
        assertEquals(2, writes)
        assertEquals(2, identities.size)
        assertEquals(listOf(1, 2), reads)
    }
    @Test fun realKoogLoopSendsToolsAndActualResultsWithProxyPath() = runBlocking {
        val requests = mutableListOf<JsonObject>()
        val endpoint = AiEndpoint("service", "service", "https://example.com/proxy/v1/", "custom-model")
        val http = QingyuKoogHttpClient(endpoint, "private-key") { spec ->
            assertEquals("https://example.com/proxy/v1/chat/completions", spec.url)
            val buffer = Buffer()
            spec.body!!.writeTo(buffer)
            val request = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
            requests += request
            assertFalse(request.containsKey("temperature"))
            assertFalse(request.containsKey("max_completion_tokens"))
            assertFalse(request.containsKey("response_format"))
            if (requests.size <= 2) response("""{"role":"assistant","content":null,"tool_calls":[{"id":"call_${requests.size}","type":"function","function":{"name":"assign_value","arguments":"{\"value\":false}"}}]}""", "tool_calls")
            else response("""{"role":"assistant","content":"Saved false"}""", "stop")
        }
        var saved: Boolean? = null
        var executions = 0
        val executor = object : AiOperationExecutor {
            override fun definitions(context: AiExecutionContext) = listOf(AiToolDefinition("assign_value", "Assign explicitly",
                """{"type":"object","properties":{"value":{"type":"boolean"}},"required":["value"]}""", AiCapabilityScope.PROFILE, true))
            override suspend fun execute(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationResult {
                assertEquals("original", context.profileId)
                executions++
                saved = Json.parseToJsonElement(argumentsJson).jsonObject.getValue("value").jsonPrimitive.boolean
                return AiOperationResult.Completed("actual_saved_false")
            }
        }
        val host = object : AiHostActions { override suspend fun perform(request: AiUserActionRequest): AiOperationResult = error("unexpected interaction") }
        val result = AiKoogRunner().run(endpoint, http, listOf(AiMessage("user", "Set false")), AiExecutionContext("req", "original", LocalDate.of(2027, 1, 1)), executor, host)
        assertEquals(false, saved)
        assertTrue(result.contains("Saved false"))
        assertEquals(3, requests.size)
        assertEquals(1, executions)
        assertTrue(requests.first().getValue("tools").toString().contains("assign_value"))
        assertTrue(requests.last().getValue("messages").toString().contains("actual_saved_false"))
        assertFalse(requests.last().toString().contains("private-key"))
    }

    private fun response(message: String, reason: String) = """{"id":"chatcmpl-test","object":"chat.completion","created":1798761600,"model":"custom-model","choices":[{"index":0,"message":$message,"finish_reason":"$reason"}],"usage":{"prompt_tokens":10,"completion_tokens":5,"total_tokens":15}}"""
}
