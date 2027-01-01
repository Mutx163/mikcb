package com.mutx163.qingyu.pages.ai

import java.net.URI

data class AiTranscriptionEndpoint(val url: String, val model: String, val credentialServiceId: String? = null, val timeoutSeconds: Int = 120) {
    init {
        val address = URI(url)
        require(address.scheme == "https" && !address.host.isNullOrBlank() && address.rawUserInfo == null && address.rawFragment == null) { "ai_invalid_address" }
        require(model.isNotBlank() && model.length <= 160 && model.none(Char::isISOControl)) { "ai_invalid_model" }
        require(timeoutSeconds in 10..600) { "ai_invalid_parameters" }
    }
    fun toJson() = mapOf("url" to url, "model" to model, "credentialServiceId" to credentialServiceId, "timeoutSeconds" to timeoutSeconds)
    companion object {
        fun fromJson(value: Map<*, *>) = AiTranscriptionEndpoint(value["url"] as String, value["model"] as String,
            value["credentialServiceId"] as? String, (value["timeoutSeconds"] as? Number)?.toInt() ?: 120)
    }
}
