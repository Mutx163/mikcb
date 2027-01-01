package com.mutx163.qingyu.platform.ai

import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.*
import com.mutx163.qingyu.pages.ai.*
import java.time.LocalDate
import java.util.concurrent.CancellationException
import kotlin.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class AiCourseToolsTest {
    private val date = LocalDate.of(2027, 1, 4)
    private val command = """{"action":"add_course","name":"Original","dayOfWeek":1,"startSection":1,"weeks":[1]}"""
    private val edit = AiOperationResult.Completed("""{"editedCommand":{"action":"propose_changes","changes":[
        {"action":"add_course","name":"Edited","dayOfWeek":2,"startSection":1,"endSection":null,"weeks":[1],"teacher":null,"location":null}
    ]}}""")
    private fun run(block: suspend () -> AiOperationResult): AiOperationResult {
        var value: Result<AiOperationResult>? = null
        block.startCoroutine(object : Continuation<AiOperationResult> {
            override val context = EmptyCoroutineContext
            override fun resumeWith(result: Result<AiOperationResult>) { value = result }
        })
        return requireNotNull(value).getOrThrow()
    }

    @Test fun undoRechecksLaterLocationMatchesBeforeWritingOnlyConfirmedProfiles() {
        val repo = TimetableRepository(TimetableStore(InMemoryKeyValueStore()))
        val base = repo.createTimeScheme("Base", listOf(SectionTime("08:00", "08:45")))
        val late = repo.createTimeScheme("Late", listOf(SectionTime("10:00", "10:45")))
        val first = AiCalendar.profile(repo.snapshot).copy(name = "A")
        val second = first.copy(id = "b", name = "B", settings = first.settings.copy(activeTimeSchemeId = base.id, sections = base.sections))
        repo.replaceAllProfiles(listOf(first, second, second.copy(id = "c", name = "C")), first.id)
        val changes = AiChanges(repo, { it }, { it })
        val group = LocationTimeGroup("g", "Lab", late.id, keywords = listOf(LocationKeyword("Lab")))
        val proposal = changes.prepare(AiCommand("upsert_location_group", locationGroup = group), date)
        changes.apply(proposal.id)
        val confirmations = mutableListOf<List<*>>()
        val host = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                confirmations.add((MiniJson.parse(request.payloadJson) as Map<*, *>)["affectedProfiles"] as List<*>)
                if (confirmations.size == 1) {
                    repo.setActiveProfile(second.id)
                    repo.addCourse(Course("physics", "Physics", teacher = "", location = "Lab", dayOfWeek = 1,
                        startSection = 1, endSection = 1, startTime = "08:00", endTime = "08:45", customWeeks = listOf(1)))
                    repo.setActiveProfile(first.id)
                }
                return AiOperationResult.Completed("confirmed")
            }
        }
        val checks = mutableListOf<Set<String>>()
        val context = AiExecutionContext("request", first.id, date, authorizeOperation = { checks.add(it.profileIds); null })
        val tools = AiCourseTools(repo, changes, host)
        fun undo() = run { tools.execute("timetable_operation", mapOf("action" to "undo", "id" to proposal.id), context) }
        val both = setOf(first.id, second.id)
        assertEquals("ai_stale", (undo() as AiOperationResult.Failed).code)
        assertEquals(listOf(setOf(first.id), both), checks)
        assertEquals("10:00", repo.snapshot.profiles.single { it.id == second.id }.courses.single().startTime)
        assertTrue(undo() is AiOperationResult.Completed)
        assertEquals(listOf(listOf("A"), listOf("A", "B")), confirmations)
        assertEquals(listOf(both, both), checks.takeLast(2))
        repo.reload()
        assertEquals("08:00", repo.snapshot.profiles.single { it.id == second.id }.courses.single().startTime)
    }

    @Test fun editedPreviewReleasesOldDraftAndCancellationKeepsCommittedUndo() {
        for ((commitBeforeCancel, throwCancellation) in listOf(false to false, true to false, false to true, true to true)) {
            val repo = TimetableRepository(TimetableStore(InMemoryKeyValueStore())).apply {
                updateSettings(snapshot.settings.copy(semesterStartDate = date.atStartOfDay()))
            }
            val changes = AiChanges(repo, { it }, { it })
            val ids = mutableListOf<String>()
            val host = object : AiHostActions {
                override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                    ids += request.id
                    if (ids.size == 1) return edit
                    if (commitBeforeCancel) changes.apply(request.id)
                    if (throwCancellation) throw CancellationException("user_cancelled")
                    return AiOperationResult.Cancelled("user_cancelled")
                }
            }
            val execute: () -> AiOperationResult = { run { AiCourseTools(repo, changes, host).execute("timetable_change", command,
                AiExecutionContext("request", repo.snapshot.activeProfileId, date)) } }
            if (throwCancellation) assertThrows(CancellationException::class.java) { execute() }
            if (!throwCancellation) assertTrue(execute() is AiOperationResult.Cancelled)
            assertEquals(2, ids.size)
            ids.forEach { id -> assertThrows(IllegalStateException::class.java) { changes.proposal(id) } }
            if (commitBeforeCancel) {
                assertEquals("Edited", repo.snapshot.courses.single().name)
                assertTrue(changes.operation(ids.last()).contains("applied"))
                changes.undo(ids.last())
            }
            assertTrue(repo.snapshot.courses.isEmpty())
        }
    }

    @Test fun cancellationAfterConfirmationReleasesPreview() = assertCancelledPreview(cancelAtCheck = 1)

    @Test fun cancellationAtCommitReleasesPreview() = assertCancelledPreview(cancelAtCheck = 2)

    @Test fun cancellationAfterReplacementReleasesEditedPreview() =
        assertCancelledPreview(cancelAtCheck = 1, editFirst = true)

    private fun assertCancelledPreview(cancelAtCheck: Int, editFirst: Boolean = false) {
        val repo = TimetableRepository(TimetableStore(InMemoryKeyValueStore()))
        val changes = AiChanges(repo, { it }, { it })
        val ids = mutableListOf<String>()
        val host = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                ids += request.id
                if (editFirst && ids.size == 1) return edit
                return AiOperationResult.Completed("{}")
            }
        }
        val cancelled = CancellationException("user_cancelled")
        val confirmation = if (editFirst) 2 else 1
        var checks = 0
        val context = AiExecutionContext("request", repo.snapshot.activeProfileId, date, authorize = {
            if (ids.size == confirmation && ++checks == cancelAtCheck) throw cancelled
            null
        })
        assertSame(cancelled, assertThrows(CancellationException::class.java) {
            run { AiCourseTools(repo, changes, host).execute("timetable_change", command, context) }
        })
        ids.forEach { id -> assertThrows(IllegalStateException::class.java) { changes.proposal(id) } }
        assertTrue(repo.snapshot.courses.isEmpty())
    }

    @Test fun singleCourseEditCannotAuthorizeBatchOrSettingsChanges() {
        val repo = TimetableRepository(TimetableStore(InMemoryKeyValueStore()))
        val changes = AiChanges(repo, { it }, { it })
        for (rows in listOf("$command,$command", """{"action":"update_setting","setting":"semesterWeekCount","value":"16"}""")) {
            var id = ""
            val host = object : AiHostActions {
                override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                    assertEquals("", id)
                    id = request.id
                    return AiOperationResult.Completed("""{"editedCommand":{"action":"propose_changes","changes":[$rows]}}""")
                }
            }
            val result = run { AiCourseTools(repo, changes, host).execute("timetable_change", command,
                AiExecutionContext("request", repo.snapshot.activeProfileId, date)) }
            assertEquals("ai_forbidden", (result as AiOperationResult.Failed).code)
            assertEquals("Original", changes.proposal(id).after.courses.single().name)
        }
    }

    @Test fun failedEditedReplacementKeepsOriginalPreview() {
        val repo = TimetableRepository(TimetableStore(InMemoryKeyValueStore()))
        val changes = AiChanges(repo, { it }, { it })
        var id = ""
        val host = object : AiHostActions {
            override suspend fun perform(request: AiUserActionRequest): AiOperationResult {
                id = request.id
                return AiOperationResult.Completed("""{"editedCommand":{"action":"delete_course","id":"missing"}}""")
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            run { AiCourseTools(repo, changes, host).execute("timetable_change", command,
                AiExecutionContext("request", repo.snapshot.activeProfileId, date)) }
        }
        assertEquals("Original", changes.proposal(id).after.courses.single().name)
        assertEquals("pending", (MiniJson.parse(changes.operation(id)) as Map<*, *>)["status"])
        assertTrue(repo.snapshot.courses.isEmpty())
    }
}
