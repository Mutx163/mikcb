package com.mutx163.qingyu.pages.ai

interface AiClient {
    fun cancel()
    fun complete(
        endpoint: AiEndpoint,
        key: String,
        messages: List<AiMessage>,
        decodeCommand: Boolean = true,
    ): AiReply
    fun models(endpoint: AiEndpoint, key: String): List<String>
}
