package com.mutx163.qingyu.pages.import.warehouse

import com.mutx163.qingyu.app.BatchKeyValueStore
import com.mutx163.qingyu.app.InMemoryKeyValueStore
import com.mutx163.qingyu.app.KeyValueStore
import com.mutx163.qingyu.app.StoredValue
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.transfer.SchoolCourseApply
import com.mutx163.qingyu.transfer.SchoolCourseUndo
import com.mutx163.qingyu.transfer.previewSchoolCourseUpdate
import java.io.IOException
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SchoolCourseUpdateTest {
    private val start = LocalDateTime.of(2026, 9, 7, 0, 0)
    private val math = Course("math", "数学", teacher = "张", location = "A101", dayOfWeek = 1,
        startSection = 1, endSection = 2, startTime = "08:00", endTime = "09:40",
        suspendedWeeks = listOf(2), color = "#112233", note = "带作业", description = "带作业")
    private val physics = math.copy(id = "physics", name = "物理", startSection = 3, endSection = 4)

    private fun repository(vararg courses: Course, store: KeyValueStore = InMemoryKeyValueStore()): TimetableRepository {
        val timetableStore = TimetableStore(store)
        timetableStore.saveProfiles(listOf(TimetableProfile(
            id = "main", name = "主课表", courses = courses.toList(), currentWeek = 1,
            settings = TimetableSettings.defaults().copy(semesterStartDate = start), createdAt = start, lastUsedAt = start,
        )))
        return TimetableRepository(timetableStore)
    }

    @Test fun unmatchedSameNameIsReviewedAndMissingCoursesAreKept() {
        val repo = repository(math, physics)
        val incoming = math.copy(id = "incoming", dayOfWeek = 2, suspendedWeeks = null)
        val preview = requireNotNull(previewSchoolCourseUpdate(repo.snapshot, listOf(incoming)))
        assertEquals(listOf(incoming), preview.review)
        assertEquals(SchoolCourseApply.UNCHANGED, repo.applySchoolCourseUpdate(preview, emptySet()))
        assertEquals(listOf(math, physics), repo.snapshot.courses)
    }

    @Test fun selectionPreservesLocalFieldsAndUndoKeepsLaterEdit() {
        val repo = repository(math, physics)
        val preview = requireNotNull(previewSchoolCourseUpdate(repo.snapshot, listOf(
            math.copy(id = "incoming1", teacher = "李", note = null, suspendedWeeks = null),
            physics.copy(id = "incoming2", teacher = "王", suspendedWeeks = null),
            math.copy(id = "chemistry", name = "化学", dayOfWeek = 3),
        )))
        val selected = preview.changes.indices.filter { preview.changes[it].after.id != physics.id }.toSet()
        assertEquals(2, selected.size)
        assertEquals(SchoolCourseApply.APPLIED, repo.applySchoolCourseUpdate(preview, selected))
        val edited = math.copy(teacher = "李", note = "更新后编辑")
        assertEquals(math.copy(teacher = "李"), repo.snapshot.courses.first())
        repo.updateCourse(edited)
        assertEquals(SchoolCourseUndo(1, 1), repo.undoSchoolCourseUpdate())
        assertEquals(listOf(edited, physics), repo.snapshot.courses)
    }

    @Test fun partialReviewSurvivesReopeningAndKeepsAmbiguousEntries() {
        val disk = InMemoryKeyValueStore()
        val repo = repository(math, physics, store = disk)
        val checks = WarehouseBoundCourseCheckStore(disk)
        val binding = WarehouseCheckBinding("main", start.toLocalDate().toEpochDay(), "s", "a", "https://school.edu/table")
        checks.bind(binding)
        val update = requireNotNull(previewSchoolCourseUpdate(repo.snapshot, listOf(
            math.copy(teacher = "李"), physics.copy(teacher = "王"), math.copy(id = "ambiguous", dayOfWeek = 2),
        )))
        assertEquals(2, update.changes.size)
        assertEquals(1, update.review.size)
        assertTrue(checks.saveDraft(binding, update))
        assertEquals(SchoolCourseApply.APPLIED, checks.applyDraft(repo, update, setOf(0)))
        val reopened = TimetableRepository(TimetableStore(disk))
        val pending = requireNotNull(WarehouseBoundCourseCheckStore(disk).draft(reopened.snapshot))
        assertEquals(listOf("李", "张"), reopened.snapshot.courses.map { it.teacher })
        assertEquals(listOf("physics"), pending.changes.map { it.after.id })
        assertEquals(listOf("ambiguous"), pending.review.map { it.id })
        assertEquals(SchoolCourseApply.APPLIED, checks.applyDraft(reopened, pending, setOf(0)))
        assertEquals(listOf("ambiguous"), checks.draft(reopened.snapshot)?.review?.map { it.id })
    }

    @Test fun draftAndCoursesCommitTogetherAndRejectReplacedPreview() {
        val backing = InMemoryKeyValueStore()
        var fail = true
        val disk = object : KeyValueStore by backing, BatchKeyValueStore {
            override fun putBatch(values: Map<String, StoredValue>) {
                if (fail) throw IOException("disk full")
                backing.putBatch(values)
            }
        }
        val repo = repository(math, store = disk)
        val checks = WarehouseBoundCourseCheckStore(disk)
        val binding = WarehouseCheckBinding("main", start.toLocalDate().toEpochDay(), "s", "a", "https://school.edu/table")
        checks.bind(binding)
        val first = requireNotNull(previewSchoolCourseUpdate(repo.snapshot, listOf(math.copy(teacher = "李"))))
        val next = requireNotNull(previewSchoolCourseUpdate(repo.snapshot, listOf(math.copy(teacher = "王"))))
        checks.saveDraft(binding, first)
        checks.saveDraft(binding, next)
        assertEquals(SchoolCourseApply.STALE, checks.applyDraft(repo, first, setOf(0)))
        assertThrows(IOException::class.java) { checks.applyDraft(repo, next, setOf(0)) }
        assertEquals(listOf(math), repo.snapshot.courses)
        val reopened = TimetableRepository(TimetableStore(disk))
        val retry = requireNotNull(checks.draft(reopened.snapshot))
        fail = false
        assertEquals(SchoolCourseApply.APPLIED, checks.applyDraft(reopened, retry, setOf(0)))
        assertEquals("王", reopened.snapshot.courses.single().teacher)
        assertNull(checks.draft(reopened.snapshot))
    }

    @Test fun staleAndFailedWritesLeaveCoursesAndUndoIntact() {
        val backing = InMemoryKeyValueStore()
        var fail = false
        val disk = object : KeyValueStore by backing {
            override fun putString(key: String, value: String) {
                if (fail && key == "timetable_profiles") throw IOException("disk full")
                backing.putString(key, value)
            }
        }
        val repo = repository(math, store = disk)
        val changed = math.copy(teacher = "李", suspendedWeeks = null)
        val stale = requireNotNull(previewSchoolCourseUpdate(repo.snapshot, listOf(changed)))
        repo.updateCourse(math.copy(note = "后改"))
        assertEquals(SchoolCourseApply.STALE, repo.applySchoolCourseUpdate(stale, setOf(0)))
        val before = repo.snapshot.courses
        val update = requireNotNull(previewSchoolCourseUpdate(repo.snapshot, listOf(changed)))
        fail = true
        assertThrows(IOException::class.java) { repo.applySchoolCourseUpdate(update, setOf(0)) }
        assertEquals(before, repo.snapshot.courses)
        fail = false
        assertEquals(SchoolCourseApply.APPLIED, repo.applySchoolCourseUpdate(update, setOf(0)))
        fail = true
        assertThrows(IOException::class.java) { repo.undoSchoolCourseUpdate() }
        assertTrue(repo.canUndoSchoolCourseUpdate())
        fail = false
        assertEquals(SchoolCourseUndo(1, 0), repo.undoSchoolCourseUpdate())
        assertEquals(before, repo.snapshot.courses)
    }

    @Test fun boundCheckRequiresMatchingTermAndRestoresOnlyCurrentDraft() {
        val snapshot = repository(math).snapshot
        val prefs = InMemoryKeyValueStore()
        val store = WarehouseBoundCourseCheckStore(prefs)
        val adapter = WarehouseAdapterEntry("a", "school", "course.js", importUrl = "https://school.edu/login")
        assertNull(WarehouseCheckBinding.candidate(snapshot, "s", adapter, "https://other.edu/table"))
        assertNull(WarehouseCheckBinding.candidate(snapshot, "s", adapter, "https://school.edu/table?x=1"))
        val binding = requireNotNull(WarehouseCheckBinding.candidate(snapshot, "s", adapter, "https://school.edu/table"))
        store.bind(binding)
        val check = WarehouseCourseCheck(snapshot)
        check.receiveCourses(MiniJson.encode(mapOf("type" to "courses", "payload" to MiniJson.encode(listOf(mapOf(
            "name" to "数学", "teacher" to "李", "day" to 1, "startSection" to 1, "endSection" to 2, "weeks" to listOf(1),
        ))))))
        assertNull(check.preview(true))
        check.acceptConfig(WarehouseBridgeDialogRequest.SaveConfig("config", "", listOf(
            WarehouseBridgeFormField("semesterStartDate", "2026-09-07"),
        )))
        val update = requireNotNull(check.preview(true))
        assertTrue(store.saveDraft(binding, update))
        store.recordSuccess(binding, start)
        store.recordAttempt(binding, start.plusHours(1))
        val reopened = WarehouseBoundCourseCheckStore(prefs)
        assertEquals(start, reopened.lastSuccess(binding))
        assertEquals(start.plusHours(1), reopened.lastAttempt(binding))
        assertNull(reopened.draft(snapshot.copy(activeProfileId = "other")))
        val draft = requireNotNull(reopened.draft(snapshot))
        assertEquals(update.changes, draft.changes)
        reopened.ignore(draft)
        assertTrue(!reopened.saveDraft(binding, requireNotNull(check.preview(true))))
        assertNull(store.draft(snapshot))
        store.bind(binding.copy(adapterId = "new"))
        assertNull(store.lastSuccess(binding))
        assertTrue(store.saveDraft(binding.copy(adapterId = "new"), update))
        assertNull(store.draft(snapshot.copy(courses = emptyList())))
        assertNull(store.binding(snapshot.copy(semesterStartEpochDay = 123)))
        assertNull(store.binding(snapshot))
    }

    @Test fun refusesDuplicateBridgePayloadAndOutOfRangeSections() {
        val baseline = repository(math).snapshot
        val payload = MiniJson.encode(mapOf("type" to "courses", "payload" to MiniJson.encode(listOf(mapOf(
            "name" to "数学", "day" to 1, "startSection" to 1, "endSection" to 2, "weeks" to listOf(1),
        )))))
        val check = WarehouseCourseCheck(baseline)
        check.receiveCourses(payload)
        assertNull(check.preview(requireConfirmedStart = true))
        check.receiveCourses(payload)
        assertNull(check.preview(requireConfirmedStart = false))
        assertNull(previewSchoolCourseUpdate(baseline, listOf(math.copy(endSection = 99))))
    }
}
