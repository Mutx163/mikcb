package com.mutx163.qingyu.platform

import com.mutx163.qingyu.pages.ai.AiEndpoint
import com.mutx163.qingyu.pages.ai.AiMessage
import com.mutx163.qingyu.pages.ai.AiProtocol
import com.mutx163.qingyu.pages.ai.AiReply
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import com.mutx163.qingyu.core.MiniJson

class OkHttpAiClient {
    @Volatile private var call: QingyuHttp.HttpCall? = null
    @Volatile private var cancelled = false
    fun cancel() { cancelled = true; call?.cancel() }
    fun complete(endpoint: AiEndpoint, key: String, messages: List<AiMessage>): AiReply {
        check(!cancelled) { "ai_cancelled" }
        val bytes = ByteArrayOutputStream()
        val timer = java.util.Timer("ai-request-timeout", true)
        timer.schedule(object : java.util.TimerTask() { override fun run() { call?.cancel() } }, endpoint.timeoutSeconds * 1000L)
        try {
        val (_, result) = QingyuHttp.stream(
            QingyuHttp.HttpCallSpec(endpoint.completionUrl, "POST", mapOf("Authorization" to "Bearer $key", "Accept" to "application/json"),
                AiProtocol.request(endpoint, messages).toRequestBody("application/json".toMediaType()),
                connectTimeoutMs = 20_000, readTimeoutMs = minOf(endpoint.timeoutSeconds * 1000L, 60_000), maxBytes = 2 * 1024 * 1024,
                followRedirects = false),
            onChunk = { chunk, count -> bytes.write(chunk, 0, count) },
            onCallStarted = { started -> call = started; if (cancelled) started.cancel() },
        )
        check(!cancelled) { "ai_cancelled" }
        require(result.isSuccess && result.status == 200) { "ai_http_${result.status ?: result.failure}" }
        return AiProtocol.reply(bytes.toString(Charsets.UTF_8.name()))
        } finally { timer.cancel(); call = null }
    }
    fun models(endpoint: AiEndpoint, key: String): List<String> {
        val result = QingyuHttp.getText(QingyuHttp.HttpCallSpec(endpoint.modelsUrl,
            headers = mapOf("Authorization" to "Bearer $key"), connectTimeoutMs = 20_000, readTimeoutMs = 30_000,
            maxBytes = 1024 * 1024, followRedirects = false))
        require(result.isSuccess && result.status == 200) { "ai_http_${result.status ?: result.failure}" }
        val root = MiniJson.parse(requireNotNull(result.body)) as? Map<*, *> ?: error("ai_invalid_response")
        return (root["data"] as? List<*>)?.map { (it as? Map<*, *>)?.get("id") as? String ?: error("ai_invalid_response") }
            ?: error("ai_invalid_response")
    }
}
