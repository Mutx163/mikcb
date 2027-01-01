package com.mutx163.qingyu.pages.ai

import org.junit.Assert.*
import org.junit.Test

class AiPendingActionTest {
    private fun request(id: String) = AiUserActionRequest(id, AiUserActionKind.PICK_FILE, "g1.importEntry", "Import", "{}", "original")

    @Test fun lateAndDuplicateCallbacksCannotResumeAnotherRequest() {
        val pending = AiPendingAction()
        pending.begin(request("old"))
        pending.cancel("old")
        pending.begin(request("new"))
        assertFalse(pending.complete("old", AiOperationResult.Completed("wrong")))
        assertEquals("new", pending.request?.id)
        assertTrue(pending.complete("new", AiOperationResult.Completed("file")))
        assertFalse(pending.complete("new", AiOperationResult.Completed("duplicate")))
        assertEquals(AiOperationResult.Completed("file"), pending.result)
    }

    @Test fun restoredDescriptionDoesNotContainACompletedResult() {
        val encoded = AiPendingAction.encode(request("original"))
        val restored = AiPendingAction.decode(encoded)
        assertEquals(request("original"), restored)
        val pending = AiPendingAction()
        pending.begin(restored)
        assertNull(pending.result)
        assertEquals("original", pending.request?.profileId)
    }
}
