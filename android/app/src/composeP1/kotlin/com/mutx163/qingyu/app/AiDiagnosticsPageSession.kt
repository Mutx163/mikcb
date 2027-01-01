package com.mutx163.qingyu.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mutx163.qingyu.pages.ai.AiOperationResult

object AiDiagnosticsPageSession {
    var logs: (suspend (Map<*, *>) -> AiOperationResult)? by mutableStateOf(null)
    var memory: (suspend (Map<*, *>) -> AiOperationResult)? by mutableStateOf(null)
    var performance: (suspend (Map<*, *>) -> AiOperationResult)? by mutableStateOf(null)
}
