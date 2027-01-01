package com.mutx163.qingyu.platform.ai

import com.mutx163.qingyu.pages.ai.*
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class AiKoogRunnerTest {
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
            if (requests.size == 1) response("""{"role":"assistant","content":null,"tool_calls":[{"id":"call_1","type":"function","function":{"name":"assign_value","arguments":"{\"value\":false}"}}]}""", "tool_calls")
            else response("""{"role":"assistant","content":"Saved false"}""", "stop")
        }
        var saved: Boolean? = null
        val executor = object : AiOperationExecutor {
            override fun definitions(context: AiExecutionContext) = listOf(AiToolDefinition("assign_value", "Assign explicitly",
                """{"type":"object","properties":{"value":{"type":"boolean"}},"required":["value"]}""", AiCapabilityScope.PROFILE, true))
            override suspend fun execute(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationResult {
                assertEquals("original", context.profileId)
                saved = Json.parseToJsonElement(argumentsJson).jsonObject.getValue("value").jsonPrimitive.boolean
                return AiOperationResult.Completed("actual_saved_false")
            }
        }
        val host = object : AiHostActions { override suspend fun perform(request: AiUserActionRequest): AiOperationResult = error("unexpected interaction") }
        val result = AiKoogRunner().run(endpoint, http, listOf(AiMessage("user", "Set false")), AiExecutionContext("req", "original", LocalDate.of(2027, 1, 1)), executor, host)
        assertEquals(false, saved)
        assertTrue(result.contains("Saved false"))
        assertEquals(2, requests.size)
        assertTrue(requests.first().getValue("tools").toString().contains("assign_value"))
        assertTrue(requests.last().getValue("messages").toString().contains("actual_saved_false"))
        assertFalse(requests.last().toString().contains("private-key"))
    }

    private fun response(message: String, reason: String) = """{"id":"chatcmpl-test","object":"chat.completion","created":1798761600,"model":"custom-model","choices":[{"index":0,"message":$message,"finish_reason":"$reason"}],"usage":{"prompt_tokens":10,"completion_tokens":5,"total_tokens":15}}"""
}
