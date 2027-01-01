package com.mutx163.qingyu.platform

import com.mutx163.qingyu.pages.ai.AiEndpoint
import com.mutx163.qingyu.pages.ai.AiMessage
import com.mutx163.qingyu.pages.ai.AiProtocol
import com.mutx163.qingyu.pages.ai.AiReply
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream

class OkHttpAiClient {
    @Volatile private var call: QingyuHttp.HttpCall? = null
    @Volatile private var cancelled = false
    fun cancel() { cancelled = true; call?.cancel() }
    fun complete(endpoint: AiEndpoint, key: String, messages: List<AiMessage>): AiReply {
        check(!cancelled) { "ai_cancelled" }
        val bytes = ByteArrayOutputStream()
        val (_, result) = QingyuHttp.stream(
            QingyuHttp.HttpCallSpec(endpoint.completionUrl, "POST", mapOf("Authorization" to "Bearer $key", "Accept" to "application/json"),
                AiProtocol.request(endpoint, messages).toRequestBody("application/json".toMediaType()),
                connectTimeoutMs = 20_000, readTimeoutMs = endpoint.timeoutSeconds * 1000L, maxBytes = 2 * 1024 * 1024,
                followRedirects = false),
            onChunk = { chunk, count -> bytes.write(chunk, 0, count) },
            onCallStarted = { started -> call = started; if (cancelled) started.cancel() },
        )
        check(!cancelled) { "ai_cancelled" }
        require(result.isSuccess && result.status == 200) { "ai_http_${result.status ?: result.failure}" }
        return AiProtocol.reply(bytes.toString(Charsets.UTF_8.name()))
    }
}
