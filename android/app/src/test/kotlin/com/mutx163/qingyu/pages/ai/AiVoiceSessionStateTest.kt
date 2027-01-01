package com.mutx163.qingyu.pages.ai

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class AiVoiceSessionStateTest {
    @Test fun repeatedPermissionClicksAndLateGrantsNeverStartCancelledAction() {
        val state = AiVoiceSessionState()
        assertTrue(state.beginPermission())
        assertFalse(state.beginPermission())
        state.cancel()
        assertFalse(state.permissionReturned(granted = true, enabled = true, foreground = true))
        assertTrue(state.beginPermission())
        assertFalse(state.permissionReturned(granted = true, enabled = false, foreground = true))
        assertTrue(state.beginPermission())
        assertFalse(state.permissionReturned(granted = true, enabled = true, foreground = false))
        assertTrue(state.beginPermission())
        assertFalse(state.permissionReturned(granted = false, enabled = true, foreground = true))
        assertTrue(state.beginPermission())
        assertTrue(state.permissionReturned(granted = true, enabled = true, foreground = true))
    }

    @Test fun cancellationOwnsAudioBeforeWorkerStartsAndLateCleanupCannotDeleteNewAudio() {
        val state = AiVoiceSessionState()
        val old = File.createTempFile("ai-voice-old", ".m4a")
        val next = File.createTempFile("ai-voice-next", ".m4a")
        try {
            state.own(old)
            state.cancel()
            assertFalse(old.exists())
            state.own(next)
            state.release(old)
            assertTrue(next.exists())
            state.cancel()
            assertFalse(next.exists())
        } finally { old.delete(); next.delete() }
    }
}
