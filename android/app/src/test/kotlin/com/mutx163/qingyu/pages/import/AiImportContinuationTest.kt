package com.mutx163.qingyu.pages.import

import com.mutx163.qingyu.app.*
import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test

class AiImportContinuationTest {
    private val text = """BEGIN:VCALENDAR
BEGIN:VEVENT
SUMMARY:Physics
DTSTART:20270104T080000
DTEND:20270104T094000
DESCRIPTION:第 1-2 节
END:VEVENT
END:VCALENDAR"""

    @Test fun originalParserReviewAndConfirmationWriteExactlyOnce() {
        val raw = InMemoryKeyValueStore()
        val repository = TimetableRepository(TimetableStore(raw))
        val confirmation = ImportConfirmation(repository, TimetableRepository.DEFAULT_PROFILE_ID)
        val parsed = IcsImportModel.parseWakeUpSchedule(text)
        val review = FileImportReview(requireNotNull(confirmation.target), TimeSchemePreview(confirmation.baseline), parsed.courses, parsed.semesterStart)
        AiImportSessions.register("request", AiImportSessions.Session(confirmation, "ics", review))
        try {
            val session = requireNotNull(AiImportSessions.find("request"))
            assertSame(confirmation, session.confirmation)
            val event = requireNotNull(review.draft.withStartDate(parsed.semesterStart.toLocalDate()).confirmation())
            assertNull(confirmation.appliedResult)
            assertTrue(confirmation.confirm(event) is ImportConfirmation.Result.Applied)
            assertEquals(1, confirmation.appliedResult?.importedCount)
            assertEquals(ImportConfirmation.Result.Unavailable, confirmation.confirm(event))
            val stored = TimetableRepository(TimetableStore(raw)).snapshot.courses
            assertEquals("Physics", stored.single().name)
        } finally { AiImportSessions.close("request") }
        assertNull(AiImportSessions.find("request"))
    }

    @Test fun cancelAndReselectCannotReviveOldConfirmation() {
        val repository = TimetableRepository(TimetableStore(InMemoryKeyValueStore()))
        val old = ImportConfirmation(repository, TimetableRepository.DEFAULT_PROFILE_ID)
        AiImportSessions.register("cancel", AiImportSessions.Session(old, "ics"))
        AiImportSessions.close("cancel")
        val parsed = IcsImportModel.parseWakeUpSchedule(text)
        val event = ImportReviewConfirmation(TimetableRepository.DEFAULT_PROFILE_ID, LocalDateTime.of(2027, 1, 4, 0, 0), 20, parsed.courses, null, ImportReviewMode.Replace)
        assertEquals(ImportConfirmation.Result.Unavailable, old.confirm(event))
        assertNull(old.appliedResult)
        val fresh = ImportConfirmation(repository, TimetableRepository.DEFAULT_PROFILE_ID)
        AiImportSessions.register("cancel", AiImportSessions.Session(fresh, "ics"))
        try {
            assertTrue(fresh.confirm(event) is ImportConfirmation.Result.Applied)
            assertNull(old.appliedResult)
        } finally { AiImportSessions.close("cancel") }
    }

    @Test fun strictRecognitionRejectsUnknownWeekAndFieldWithoutChangingLegacyParser() {
        val missing = """{"schema":"mikcb_ai_import_v1","courses":[{"name":"Physics","dayOfWeek":1,"startSection":1,"endSection":2}]}"""
        assertTrue(com.mutx163.qingyu.pages.import.warehouse.parseAiImageImportJson(missing).isValid)
        assertThrows(IllegalArgumentException::class.java) { com.mutx163.qingyu.pages.import.warehouse.parseAiImageImportJson(missing, true) }
        val unknown = """{"schema":"mikcb_ai_import_v1","courses":[{"name":"Physics","dayOfWeek":1,"startSection":1,"endSection":2,"customWeeks":[1],"invented":true}]}"""
        assertThrows(IllegalArgumentException::class.java) { com.mutx163.qingyu.pages.import.warehouse.parseAiImageImportJson(unknown, true) }
    }
}
