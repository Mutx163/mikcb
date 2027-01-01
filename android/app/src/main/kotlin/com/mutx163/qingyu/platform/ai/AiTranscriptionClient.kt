package com.mutx163.qingyu.platform.ai

import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.AiTranscriptionEndpoint
import com.mutx163.qingyu.platform.QingyuHttp
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody

@OptIn(InternalCoroutinesApi::class)
class AiTranscriptionClient(private val transport: (suspend (QingyuHttp.HttpCallSpec) -> String)? = null) : AutoCloseable {
    @Volatile private var call: QingyuHttp.HttpCall? = null
    @Volatile private var cancelled = false

    suspend fun transcribe(endpoint: AiTranscriptionEndpoint, key: String, audio: File): String {
        check(!cancelled) { "ai_cancelled" }
        require(key.isNotBlank()) { "ai_invalid_key" }
        val body = MultipartBody.Builder().setType(MultipartBody.FORM).addFormDataPart("model", endpoint.model)
            .addFormDataPart("file", "recording.m4a", audio.asRequestBody("audio/mp4".toMediaType())).build()
        val spec = QingyuHttp.HttpCallSpec(endpoint.url, "POST", mapOf("Authorization" to "Bearer $key", "Accept" to "application/json"),
            body, connectTimeoutMs = 20_000, readTimeoutMs = endpoint.timeoutSeconds * 1000L, maxBytes = 1024 * 1024, followRedirects = false)
        val response = transport?.invoke(spec) ?: withContext(Dispatchers.IO) {
            val bytes = ByteArrayOutputStream()
            val job = currentCoroutineContext()[Job]
            val cancellation = job?.invokeOnCompletion(onCancelling = true, invokeImmediately = true) { call?.cancel() }
            val timer = java.util.Timer("ai-transcription-timeout", true)
            try {
                val (_, result) = QingyuHttp.stream(spec, { chunk, count -> bytes.write(chunk, 0, count) }, onCallStarted = { started ->
                    call = started
                    if (cancelled || job?.isActive == false) started.cancel()
                    timer.schedule(object : java.util.TimerTask() { override fun run() { started.cancel() } }, endpoint.timeoutSeconds * 1000L)
                })
                currentCoroutineContext().ensureActive()
                check(result.isSuccess) { "ai_http_${result.status ?: result.failure}" }
                bytes.toString(Charsets.UTF_8.name())
            } finally { timer.cancel(); cancellation?.dispose(); call = null }
        }
        check(!cancelled) { "ai_cancelled" }
        val value = MiniJson.parse(response) as? Map<*, *> ?: error("ai_invalid_response")
        return (value["text"] as? String)?.trim()?.takeIf(String::isNotEmpty) ?: error("ai_empty_transcription")
    }

    override fun close() { cancelled = true; call?.cancel() }
}
