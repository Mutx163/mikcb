package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.infra.ReportRedactor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipInputStream

class ProblemReportBundleTest {
    @get:Rule val directory = TemporaryFolder()

    @Test fun completedRecordingPreservesFirstEntryAndInternalBlankLines() {
        val recording = checkNotNull(ReportRecording.completed(
            "recordingStartedAt=10\ntime=10\nmessage=first\n\n  continuation\n\n" +
                "time=20\nmessage=last\n\nrecordingStopped=timeout\nrecordingStoppedAt=20\n",
        ))
        assertEquals("timeout", recording.stopReason)
        assertEquals(listOf(10L, 20L), recording.entries.map { it.timeMillis })
        assertTrue(recording.entries.first().rawBlock.contains("first\n\n  continuation"))
        assertNull(ReportRecording.completed("recordingStartedAt=10\ntime=10\nmessage=unfinished\n"))
    }

    @Test fun recentLogsAreBoundedAndUntimedPreambleIsExcluded() {
        val recording = ReportRecording.recent(
            "header\n----\nignored\n\ntime=9\nmessage=before\n\n" +
                "time=10\nmessage=start\n\ntime=20\nmessage=end\n\ntime=21\nmessage=after", 10, 20,
        )
        assertEquals(listOf("start", "end"), recording.entries.map { it.message })
    }

    @Test fun secretsAreRemovedAtWriteAndRedactionIsIdempotent() {
        AppLogStore.initialize(directory.root)
        val file = checkNotNull(AppLogStore.startReportRecording())
        val raw = "Authorization: Bearer private-auth\nSet-Cookie: a=private-cookie; b=also-private\n" +
            "refresh_token=\"private token\"\n  token-continuation\n" +
            "courseName=Private Course Name\nmessage=https://user:pass@example.org/p?q=hidden\n" +
            "path=/storage/emulated/0/Private Folder\ncontact=somebody@example.edu"
        try {
            assertTrue(AppLogStore.appendReportRecordingPayload(raw))
            val safe = ReportRedactor.redact(raw)
            assertTrue(file.readText().contains(safe))
            assertEquals(safe, ReportRedactor.redact(safe))
            listOf("private-auth", "private-cookie", "also-private", "private token", "token-continuation",
                "Private Course", "example.org", "Private Folder", "somebody@example.edu").forEach {
                assertFalse(safe.contains(it))
            }
        } finally {
            AppLogStore.stopReportRecording()
        }
    }

    @Test fun restoredSaveUsesOnlyItsOwnCachedPreview() {
        val bundle = ProblemReportBundle.build(
            ReportRecording.recent("time=10\nmessage=first", 10, 20), ReportEnvironment("1", "Phone", 36),
            TimetableSettingsModel(), TimetableSettings(),
        )
        val pending = bundle.cacheZip(directory.root)
        val expected = pending.readBytes()
        val shared = bundle.cacheZip(directory.root)
        val destination = ByteArrayOutputStream()
        assertTrue(ProblemReportBundle.finishSave(directory.root, pending.name) { destination })
        assertTrue(expected.contentEquals(destination.toByteArray()))
        assertFalse(pending.exists())
        assertTrue(shared.isFile)
        assertThrows(IOException::class.java) {
            ProblemReportBundle.finishSave(directory.root, pending.name) { error("Missing source must not open destination") }
        }
    }

    @Test fun cancelledAndFailedSavesDiscardTheArchive() {
        val cancelled = directory.newFile()
        assertFalse(ProblemReportBundle.finishSave(directory.root, cancelled.name) { null })
        assertFalse(cancelled.exists())
        val failed = directory.newFile()
        assertThrows(IOException::class.java) {
            ProblemReportBundle.finishSave(directory.root, failed.name) { throw IOException("Cannot write") }
        }
        assertFalse(failed.exists())
    }

    @Test fun zipMatchesThePreviewAndSeparatesAllowedActionsFromLogs() {
        val recording = ReportRecording.recent(
            "time=10\nlevel=error\nmessage=token=private-value\n\n" +
                "time=11\ncategory=report_action\npage=c1.week\n\n" +
                "time=12\ncategory=report_action\npage=private-page\n", 10, 20,
        )
        val bundle = ProblemReportBundle.build(recording, ReportEnvironment("1.2", "Phone", 36),
            TimetableSettingsModel(), TimetableSettings())
        assertEquals(1, bundle.entryCount)
        assertEquals(1, bundle.errorCount)
        assertEquals("c1.week", bundle.lastPage)
        val output = ByteArrayOutputStream()
        bundle.writeZip(output)
        val extracted = ZipInputStream(output.toByteArray().inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.map { it.name to zip.readBytes().decodeToString() }.toList()
        }
        assertEquals(bundle.files.map { it.name to it.text }, extracted)
        assertEquals(listOf("report.json", "settings.json", "recording.log", "actions.json"), extracted.map { it.first })
        assertTrue(extracted.none { "private-" in it.second })
        assertFalse(extracted.first { it.first == "recording.log" }.second.contains("report_action"))
    }
}
