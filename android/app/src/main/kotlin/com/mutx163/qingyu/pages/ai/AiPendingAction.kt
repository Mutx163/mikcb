package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.core.MiniJson

class AiPendingAction {
    var request: AiUserActionRequest? = null
        private set
    var result: AiOperationResult? = null
        private set

    fun begin(request: AiUserActionRequest) {
        check(this.request == null) { "ai_interaction_busy" }
        this.request = request
        result = null
    }

    fun complete(id: String, result: AiOperationResult): Boolean {
        if (request?.id != id) return false
        this.result = result
        request = null
        return true
    }

    fun cancel(id: String) = complete(id, AiOperationResult.Cancelled("ai_cancelled"))

    companion object {
        fun encode(request: AiUserActionRequest): String = MiniJson.encode(mapOf(
            "id" to request.id, "kind" to request.kind.name, "pageId" to request.pageId,
            "title" to request.title, "payloadJson" to request.payloadJson, "profileId" to request.profileId,
        ))

        fun decode(json: String): AiUserActionRequest {
            val value = MiniJson.parse(json) as Map<*, *>
            return AiUserActionRequest(value["id"] as String, AiUserActionKind.valueOf(value["kind"] as String),
                value["pageId"] as? String, value["title"] as String, value["payloadJson"] as String, value["profileId"] as? String)
        }
    }
}
