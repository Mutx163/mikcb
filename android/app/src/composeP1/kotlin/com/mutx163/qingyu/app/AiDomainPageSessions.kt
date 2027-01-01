package com.mutx163.qingyu.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mutx163.qingyu.pages.ai.AiOperationResult

object AiDomainPageSessions {
    var guide: (suspend (Map<*, *>) -> AiOperationResult)? by mutableStateOf(null)
    var showcase: (suspend (Map<*, *>) -> AiOperationResult)? by mutableStateOf(null)
    var hyperos: (suspend (Map<*, *>) -> AiOperationResult)? by mutableStateOf(null)
    var support: (suspend (Map<*, *>) -> AiOperationResult)? by mutableStateOf(null)
    var startup: (suspend (Map<*, *>) -> AiOperationResult)? by mutableStateOf(null)
    var statistics: (suspend (Map<*, *>) -> AiOperationResult)? by mutableStateOf(null)
}
