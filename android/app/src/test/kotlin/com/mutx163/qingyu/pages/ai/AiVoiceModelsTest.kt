package com.mutx163.qingyu.pages.ai

import org.junit.Assert.*
import org.junit.Test

class AiVoiceModelsTest {
    @Test fun fullTranscriptionUrlKeepsProxyPathExactly() {
        val endpoint = AiTranscriptionEndpoint("https://example.com/proxy/v1/audio/transcriptions", "whisper-1", "chat-service")
        assertEquals("https://example.com/proxy/v1/audio/transcriptions", endpoint.url)
        assertEquals(endpoint, AiTranscriptionEndpoint.fromJson(endpoint.toJson()))
    }
    @Test fun rejectsAddressesWithCredentialsOrNonHttps() {
        listOf("http://example.com/audio", "https://secret@example.com/audio").forEach { url ->
            assertTrue(runCatching { AiTranscriptionEndpoint(url, "voice") }.isFailure)
        }
    }
}
