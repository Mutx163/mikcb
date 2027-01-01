package com.mutx163.qingyu.pages.ai

import java.io.File

class AiVoiceSessionState {
    private var generation = 0L
    private var permissionToken: Long? = null
    private var audio: File? = null

    fun beginPermission(): Boolean {
        if (permissionToken != null) return false
        generation++
        permissionToken = generation
        return true
    }

    fun permissionReturned(granted: Boolean, enabled: Boolean, foreground: Boolean): Boolean {
        val token = permissionToken
        permissionToken = null
        return token == generation && granted && enabled && foreground
    }

    fun own(file: File) {
        check(audio == null)
        audio = file
    }

    fun release(file: File) {
        if (audio == file) audio = null
        file.delete()
    }

    fun cancel() {
        generation++
        audio?.delete()
        audio = null
    }
}
