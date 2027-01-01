package com.mutx163.qingyu.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object AiSelfCheckSession {
    var setAutoRefresh: ((Boolean) -> Unit)? by mutableStateOf(null)
        internal set
    var autoRefresh: Boolean? by mutableStateOf(null)
        internal set
}
