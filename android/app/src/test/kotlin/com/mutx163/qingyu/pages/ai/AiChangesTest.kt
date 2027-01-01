package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class AiChangesTest {
    private val today = LocalDate.of(2027, 1, 4)
    private fun repository() = TimetableRepository(TimetableStore(InMemoryKeyValueStore())).apply {
        updateSettings(snapshot.settings.copy(semesterStartDate = today.atStartOfDay()))
    }
    private fun addition() = AiCommand("add_course", name = "Physics", dayOfWeek = 1, startSection = 1, endSection = 2, weeks = listOf(1, 3))

    @Test fun previewDoesNotWriteAndRepeatedApplyDoesNotDuplicate() {
        val repository = repository()
        val changes = AiChanges(repository, { it }, { it })
        val proposal = changes.prepare(addition(), today)
        assertTrue(repository.snapshot.courses.isEmpty())
        changes.apply(proposal.id)
        changes.apply(proposal.id)
        assertEquals(1, repository.snapshot.courses.size)
        assertEquals(listOf(1, 3), repository.snapshot.courses.single().customWeeks)
        changes.undo(proposal.id)
        assertTrue(repository.snapshot.courses.isEmpty())
    }
    @Test fun failedBatchIsNotPartiallyApplied() {
        val repository = repository()
        val changes = AiChanges(repository, { it }, { it })
        assertThrows(IllegalArgumentException::class.java) {
            changes.prepare(AiCommand("propose_changes", changes = listOf(addition(), AiCommand("delete_course", id = "missing"))), today)
        }
        assertTrue(repository.snapshot.courses.isEmpty())
    }
    @Test fun changedTargetInvalidatesPendingProposal() {
        val repository = repository()
        val changes = AiChanges(repository, { it }, { it })
        val proposal = changes.prepare(addition(), today)
        repository.updateSettings(repository.snapshot.settings.copy(semesterWeekCount = 16))
        assertThrows(IllegalArgumentException::class.java) { changes.apply(proposal.id) }
        assertTrue(repository.snapshot.courses.isEmpty())
    }
    @Test fun undoPreservesUnrelatedLaterCourse() {
        val repository = repository()
        val changes = AiChanges(repository, { it }, { it })
        val proposal = changes.prepare(addition(), today)
        changes.apply(proposal.id)
        repository.addCourse(repository.snapshot.courses.single().copy(id = "other", name = "Other", dayOfWeek = 2))
        changes.undo(proposal.id)
        assertEquals(listOf("other"), repository.snapshot.courses.map { it.id })
    }
}
