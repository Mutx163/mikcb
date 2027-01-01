package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.core.TimetableSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.net.URLDecoder

class ExitHistoryModelTest {
    @Test fun emptyRecordsReturnNull() {
        assertNull(ExitHistoryModel.buildRecording(emptyList(), "", 1000L))
    }

    @Test fun lastAnrOnlyIncludesItsSurroundingLogs() {
        val now = 1_800_000_000_000L
        val anrAt = now - 10 * 60_000L
        val records = listOf(
            ExitEventRecord(anrAt, 6, "ANR", "Input dispatching timed out", "main thread trace\n  at foo.Bar.run"),
            ExitEventRecord(anrAt - 3600_000L, 5, "CRASH_NATIVE", "signal 11", null),
        )
        val logs = "time=${anrAt - 60_000}\nlevel=info\ncategory=ui\nmessage=before-crash\n\n" +
            "time=${anrAt + 30_000}\nlevel=info\ncategory=ui\nmessage=courseName=Secret Course token=abc123 path=/sdcard/x studentId=20231234567\n\n" +
            "time=${now - 5 * 24 * 3600_000}\nlevel=info\nmessage=far-old-log\n\n"
        val today = now + 7 * 24 * 3600_000L
        val rec = ExitHistoryModel.buildRecording(records, logs + "time=$today\nmessage=unrelated-today", today)!!
        assertEquals("exit_history", rec.stopReason)
        assertFalse(rec.complete)
        assertEquals(anrAt - 30 * 60_000L, rec.fromMillis)
        assertEquals(anrAt + 5 * 60_000L, rec.toMillis)
        assertEquals(1, rec.entries.count { it.category == "system_exit_info" })
        assertTrue(rec.entries.any { it.message == "before-crash" })
        assertTrue(rec.entries.none { it.message == "far-old-log" })
        val bundle = ProblemReportBundle.build(rec, ReportEnvironment("1", "Phone", 36), TimetableSettingsModel(), TimetableSettings())
        assertEquals(1, bundle.errorCount)
        val exported = bundle.files.first { it.name == "recording.log" }.text
        assertTrue(exported.contains("reason=ANR"))
        assertFalse(exported.contains("reason=CRASH_NATIVE"))
        assertFalse(exported.contains("unrelated-today"))
        assertTrue(exported.contains("foo.Bar.run"))
        assertFalse(exported.contains("Secret Course"))
        assertFalse(exported.contains("abc123"))
        assertFalse(exported.contains("20231234567"))
    }

    @Test fun recentNativeCrashStopsAtNow() {
        val now = 1_800_000_000_000L
        val crash = ExitEventRecord(now - 5_000, 5, "CRASH_NATIVE", "signal 11", null)
        val recording = ExitHistoryModel.buildRecording(listOf(crash), "", now)!!
        assertEquals(now, recording.toMillis)
        assertTrue(recording.entries.single().rawBlock.contains("reason=CRASH_NATIVE"))
    }

    @Test fun exitReportShowsLogTimeRangeAcrossYearBoundaryInPreviewAndIssue() {
        val from = LocalDateTime.of(2026, 12, 31, 23, 50).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val crash = ExitEventRecord(from + 30 * 60_000L, 5, "NATIVE_CRASH", null, null)
        val recording = requireNotNull(ExitHistoryModel.buildRecording(listOf(crash), "", from + 35 * 60_000L))
        val bundle = ProblemReportBundle.build(
            recording, ReportEnvironment("1", "Phone", 36), TimetableSettingsModel(), TimetableSettings(),
        )
        val range = DiagnosticsStrings.problemReportLogTimeRange.filled(
            "from" to "2026-12-31 23:50:00",
            "to" to "2027-01-01 00:25:00",
        )
        assertEquals(range, bundle.timeDescription())
        assertEquals(range + "\n" + DiagnosticsStrings.problemReportIssueSummary.filled("count" to "1", "errors" to "1"), bundle.summaryText())
        val description = requireNotNull(GitHubIssueDescription.fromInput("Title", "Actual", "Steps", "Expected"))
        val issue = com.mutx163.qingyu.core.MiniJson.parse(
            GitHubIssueSubmitter.buildIssueBody(bundle, description, "https://gist.github.com/example/report"),
        ) as Map<*, *>
        assertTrue((issue["body"] as String).contains(range))
        val draft = URLDecoder.decode(githubIssueDraftUrl(bundle, "https://github.com/example/project/issues", "", "", "", ""), "UTF-8")
        assertTrue(draft.contains(range))
    }

    @Test fun manualRecordingKeepsItsRecordedDuration() {
        val bundle = ProblemReportBundle.build(
            ReportRecording.recent("", 1_000L, 43_000L), ReportEnvironment("1", "Phone", 36),
            TimetableSettingsModel(), TimetableSettings(),
        )
        assertEquals(DiagnosticsStrings.problemReportIssueDuration.filled("seconds" to "42"), bundle.timeDescription())
        assertEquals(
            DiagnosticsStrings.problemReportSummaryLine.filled("seconds" to "42", "shots" to "0", "errors" to "0"),
            bundle.summaryText(),
        )
    }
}
