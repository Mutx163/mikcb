package com.mutx163.qingyu.platform.ai

import androidx.lifecycle.ViewModelStore
import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.import.AiImportSessions
import com.mutx163.qingyu.platform.AiLocalStore
import java.time.LocalDate
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AiOperationRuntimeTest {
    @Test fun clearingOldOwnerEndsOnlyItsWaitAndLeavesReplacementPreviewAndSessionBound() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val application = AiRuntimeIntegrationTest.TestApplication()
        val oldOwner = ViewModelStore()
        val newOwner = ViewModelStore()
        try {
            val repository = TimetableRepository(TimetableStore(InMemoryKeyValueStore()))
            val original = AiSessionViewModel(application, runtimeRefresh = { _, _ -> })
            oldOwner.put("assistant", original)
            original.bind(repository)
            val first = original.executor as AiExternalOperationGateway
            val bridge = AiLanOperationGateway()
            val request = AiExecutionContext("grant:import", repository.snapshot.activeProfileId, LocalDate.of(2027, 1, 1), grantId = "grant")
            val preview = AiExecutionContext("preview", request.profileId, request.date)
            val settings = SettingsOperations(repository)
            settings.update(request.profileId) { it.copy(timetablePageBackgroundColor = "#FFFFFF") }
            val begin = mapOf("action" to "begin")
            assertTrue(original.executor.execute("appearance_preview_edit", begin, preview) is AiOperationResult.Completed)
            original.executor.execute("appearance_background_color", mapOf("color" to "#FF0000"), preview)
            assertEquals("#FF0000", settings.read().timetablePageBackgroundColor)
            val source = """{"source":"image"}"""
            bridge.submit("timetable_import", source, request)
            val store = AiLocalStore(application)
            withTimeout(3000) { while (store.pendingAction() == null) yield() }
            val wait = requireNotNull(original.pending)
            val token = original.actionToken
            original.bind(repository)
            assertTrue(original.isCurrent(wait.id, token))
            assertSame(first, AiGlobalOperations.gateway)

            val replacement = AiSessionViewModel(application, runtimeRefresh = { _, _ -> })
            newOwner.put("assistant", replacement)
            replacement.bind(repository)
            assertEquals("#FFFFFF", settings.read().timetablePageBackgroundColor)
            val begun = replacement.executor.execute("appearance_preview_edit", begin, preview)
            assertTrue(begun.toString(), begun is AiOperationResult.Completed)
            assertTrue(original.executor.execute("appearance_preview_edit", begin, preview) is AiOperationResult.Failed)
            oldOwner.clear()
            withTimeout(3000) { while (bridge.status(request.requestId)?.status in setOf(AiOperationStatus.RUNNING, AiOperationStatus.WAITING)) yield() }
            assertNull(store.pendingAction())
            assertNull(AiImportSessions.find(wait.id))
            assertFalse(original.complete(wait.id, AiOperationResult.Completed("late"), token))
            assertEquals(AiOperationStatus.CANCELLED, bridge.submit("timetable_import", source, request).status)
            assertNull(replacement.pending)
            assertSame(replacement.executor, AiGlobalOperations.executor)
            assertNotNull(aiSettingsPreviewBaseline(repository))
            replacement.executor.execute("appearance_background_color", mapOf("color" to "#0000FF"), preview)
            assertEquals("#0000FF", settings.read().timetablePageBackgroundColor)
            val next = request.copy(requestId = "grant:next", operationId = "grant:next")
            bridge.submit("ai_manage", """{"action":"new_conversation","temporary":true}""", next)
            withTimeout(3000) { while (bridge.status(next.requestId)?.result == null) yield() }
            assertEquals(AiOperationStatus.COMPLETED, bridge.status(next.requestId)?.status)
            assertTrue(replacement.isTemporary())
            assertFalse(original.isTemporary())
            assertNull(aiSettingsPreviewBaseline(repository))
            assertEquals("#FFFFFF", settings.read().timetablePageBackgroundColor)
            newOwner.clear()
            assertNull(AiGlobalOperations.executor)
            assertNull(AiGlobalOperations.gateway)
        } finally {
            oldOwner.clear()
            newOwner.clear()
            Dispatchers.resetMain()
            application.directory.deleteRecursively()
        }
    }
}
