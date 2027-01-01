package com.mutx163.qingyu.platform.ai

import com.mutx163.qingyu.pages.ai.AiTranscriptionEndpoint
import java.io.File
import kotlinx.coroutines.runBlocking
import okhttp3.MultipartBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class AiTranscriptionClientTest {
    @Test fun transcriptionKeepsFullUrlAndSendsMultipartFileAndModel() = runBlocking {
        val audio = File.createTempFile("voice-test", ".m4a")
        try {
            audio.writeBytes(byteArrayOf(0, 0, 0, 24, 102, 116, 121, 112, 77, 52, 65, 32))
            val client = AiTranscriptionClient { spec ->
                assertEquals("https://example.com/proxy/v1/audio/transcriptions", spec.url)
                val body = spec.body as MultipartBody
                val buffer = Buffer()
                body.writeTo(buffer)
                val multipart = buffer.readUtf8()
                assertTrue(multipart.contains("name=\"file\"; filename=\"recording.m4a\""))
                assertTrue(multipart.contains("name=\"model\""))
                assertTrue(multipart.contains("whisper-1"))
                "{\"text\":\"  修改背景  \"}"
            }
            assertEquals("修改背景", client.transcribe(AiTranscriptionEndpoint("https://example.com/proxy/v1/audio/transcriptions", "whisper-1"), "key", audio))
            client.close()
            assertTrue(runCatching { client.transcribe(AiTranscriptionEndpoint("https://example.com/audio", "voice"), "key", audio) }.isFailure)
            val empty = AiTranscriptionClient { "{\"text\":\"  \"}" }
            assertTrue(runCatching { empty.transcribe(AiTranscriptionEndpoint("https://example.com/audio", "voice"), "key", audio) }.isFailure)
        } finally { audio.delete() }
    }
}
