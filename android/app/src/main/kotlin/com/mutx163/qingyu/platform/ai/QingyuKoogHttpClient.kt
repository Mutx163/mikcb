package com.mutx163.qingyu.platform.ai

import ai.koog.http.client.KoogHttpClient
import com.mutx163.qingyu.pages.ai.AiEndpoint
import com.mutx163.qingyu.platform.QingyuHttp
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.*
import kotlinx.serialization.serializer
import kotlin.reflect.KClass
import kotlin.reflect.full.starProjectedType
import okhttp3.HttpUrl.Companion.toHttpUrl

@OptIn(kotlinx.coroutines.InternalCoroutinesApi::class)
class QingyuKoogHttpClient(
    private val endpoint: AiEndpoint,
    private val key: String,
    private val transport: (suspend (QingyuHttp.HttpCallSpec) -> String)? = null,
) : KoogHttpClient {
    override val clientName = "qingyu-ai"
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val calls = java.util.concurrent.ConcurrentHashMap.newKeySet<QingyuHttp.HttpCall>()
    @Volatile private var closed = false

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> serializer(type: KClass<T>) = json.serializersModule.serializer(type.starProjectedType) as KSerializer<T>
    private fun <R : Any> decode(type: KClass<R>, body: String): R =
        if (type == String::class) type.java.cast(body) else json.decodeFromString(serializer(type), body)

    override suspend fun <R : Any> get(path: String, responseType: KClass<R>, parameters: Map<String, String>, headers: Map<String, String>): R =
        decode(responseType, request(endpoint.modelsUrl, "GET", null, parameters, headers))

    override suspend fun <T : Any, R : Any> post(path: String, requestBody: T, requestBodyType: KClass<T>, responseType: KClass<R>, parameters: Map<String, String>, headers: Map<String, String>): R {
        val body = when (requestBody) {
            is String -> json.parseToJsonElement(requestBody).jsonObject
            else -> json.encodeToJsonElement(serializer(requestBodyType), requestBody).jsonObject
        }
        val fields = body.filterKeys { it !in setOf("temperature", "top_p", "max_tokens", "max_completion_tokens", "response_format") }
        val configured = buildJsonObject {
            fields.forEach { (name, value) -> put(name, value) }
            endpoint.temperature?.let { put("temperature", it) }
            endpoint.topP?.let { put("top_p", it) }
            endpoint.maxTokens?.let { put(endpoint.tokenParameter, it) }
        }
        return decode(responseType, request(endpoint.completionUrl, "POST", configured.toString(), parameters, headers))
    }

    private suspend fun request(url: String, method: String, body: String?, parameters: Map<String, String>, headers: Map<String, String>): String {
        check(!closed) { "ai_cancelled" }
        val target = url.toHttpUrl().newBuilder().apply {
            parameters.forEach { (name, value) -> addQueryParameter(name, value) }
        }.build().toString()
        val spec = QingyuHttp.HttpCallSpec(target, method, headers + mapOf("Authorization" to "Bearer $key", "Accept" to "application/json"),
            body?.let(QingyuHttp::jsonBody), connectTimeoutMs = 20_000, readTimeoutMs = endpoint.timeoutSeconds * 1000L,
            maxBytes = 2 * 1024 * 1024, followRedirects = false)
        transport?.let { return it(spec).also { check(!closed) { "ai_cancelled" } } }
        return withContext(Dispatchers.IO) {
            val bytes = ByteArrayOutputStream()
            val job = currentCoroutineContext()[Job]
            var handle: QingyuHttp.HttpCall? = null
            val timer = java.util.Timer("ai-koog-timeout", true)
            val cancellation = job?.invokeOnCompletion(onCancelling = true, invokeImmediately = true) { handle?.cancel() }
            try {
                val (_, response) = QingyuHttp.stream(spec, { chunk, count -> bytes.write(chunk, 0, count) }, onCallStarted = { started ->
                    handle = started
                    calls.add(started)
                    if (closed || job?.isActive == false) started.cancel()
                    timer.schedule(object : java.util.TimerTask() { override fun run() { started.cancel() } }, endpoint.timeoutSeconds * 1000L)
                })
                currentCoroutineContext().ensureActive()
                check(!closed) { "ai_cancelled" }
                check(response.isSuccess) { "ai_http_${response.status ?: response.failure}" }
                bytes.toString(Charsets.UTF_8.name())
            } finally {
                timer.cancel()
                cancellation?.dispose()
                handle?.let(calls::remove)
            }
        }
    }

    override fun <T : Any, R : Any, O : Any> sse(path: String, requestBody: T, requestBodyType: KClass<T>, dataFilter: (String?) -> Boolean, decodeStreamingResponse: (String) -> R, processStreamingChunk: (R) -> O?, parameters: Map<String, String>, headers: Map<String, String>): Flow<O> =
        flow { error("ai_streaming_not_enabled") }

    override fun <T : Any> lines(path: String, requestBody: T, requestBodyType: KClass<T>, parameters: Map<String, String>, headers: Map<String, String>): Flow<String> =
        flow { error("ai_streaming_not_enabled") }

    override fun close() { closed = true; calls.forEach { it.cancel() }; calls.clear() }
}
