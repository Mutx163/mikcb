package com.mutx163.qingyu.pages.ai

import org.junit.Assert.*
import org.junit.Test

class AiProtocolTest {
    @Test fun endpointPreservesBasePath() {
        assertEquals("https://example.com/proxy/v1/chat/completions", AiEndpoint("a", "School", "https://example.com/proxy/v1/", "vision").completionUrl)
    }

    @Test fun rejectsCleartextAndCredentialUrls() {
        for (url in listOf("http://example.com", "https://user:pass@example.com", "https://example.com?key=secret")) {
            assertThrows(IllegalArgumentException::class.java) { AiEndpoint("a", "School", url, "vision") }
        }
    }

    @Test fun omittedParametersRemainOmitted() {
        val request = AiProtocol.request(AiEndpoint("a", "School", "https://example.com", "vision"), listOf(AiMessage("user", "hi")))
        assertFalse(request.contains("temperature"))
        assertFalse(request.contains("max_tokens"))
        assertTrue(request.contains("vision"))
    }

    @Test fun parsesQueryAndRejectsUnknownOperation() {
        val reply = AiProtocol.reply("""{"choices":[{"finish_reason":"stop","message":{"content":"{\"action\":\"query_schedule\",\"from\":\"2027-01-04\",\"to\":\"2027-01-05\"}"}}]}""")
        assertEquals("query_schedule", reply.command?.action)
        assertThrows(IllegalArgumentException::class.java) { AiProtocol.command("""{"action":"execute_shell","command":"delete"}""") }
    }

    @Test fun refusesTruncatedResponseEvenWhenTextIsValid() {
        assertThrows(IllegalArgumentException::class.java) { AiProtocol.reply("""{"choices":[{"finish_reason":"length","message":{"content":"{}"}}]}""") }
    }
}
