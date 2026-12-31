package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.core.TimetableSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI
import java.net.URLDecoder

class GitHubIssueDraftTest {
    private val issuesUrl = "https://github.com/example/project/issues"

    @Test fun formUsesEncodedMetadataAndNeverIncludesReportFiles() {
        val bundle = ProblemReportBundle.build(
            ReportRecording.recent(
                "time=10\nlevel=error\nmessage=log-must-stay-local\n\n" +
                    "time=11\ncategory=report_action\npage=c1.week\n", 10, 12,
            ),
            ReportEnvironment("1.2+beta", "Phone & logs=other", 36),
            TimetableSettingsModel(), TimetableSettings(),
        )
        val uri = URI(githubIssueDraftUrl(bundle, issuesUrl, "课表 & #1", "a+b", "打开课表\n切换周次", ""))
        assertEquals("$issuesUrl/new", uri.toString().substringBefore('?'))
        val fields = uri.rawQuery.split('&').associate { item ->
            item.substringBefore('=') to URLDecoder.decode(item.substringAfter('='), "UTF-8")
        }
        assertEquals(setOf("template", "title", "version", "device", "actual", "steps", "expected", "logs"), fields.keys)
        assertEquals("课表 & #1", fields["title"])
        assertEquals("a+b", fields["actual"])
        assertEquals("打开课表\n切换周次", fields["steps"])
        assertEquals("", fields["expected"])
        assertEquals("bug_report.yml", fields["template"])
        assertEquals("1.2+beta", fields["version"])
        assertEquals("Phone & logs=other / Android SDK 36", fields["device"])
        assertTrue(fields.getValue("logs").contains(DiagnosticsStrings.problemReportIssueSummary.filled("count" to "2", "errors" to "1")))
        assertTrue(fields.getValue("logs").contains("c1.week"))
        assertFalse(uri.toString().contains("log-must-stay-local"))
    }

    @Test fun boundsEncodedMetadataWhenNoTrajectoryWasRecorded() {
        val bundle = ProblemReportBundle.build(
            ReportRecording.recent("", 10, 12),
            ReportEnvironment("版".repeat(400), "型".repeat(400), 36),
            TimetableSettingsModel(), TimetableSettings(),
        )
        val url = githubIssueDraftUrl(bundle, issuesUrl, "", "", "", "仍能打开")
        assertTrue(URLDecoder.decode(url, "UTF-8").contains("expected=仍能打开"))
        assertTrue(url.startsWith("$issuesUrl/new?template=bug_report.yml"))
        assertTrue(url.length < 2_000)
    }

    @Test fun issueRequiresAllFourFieldsAndTrimsSurroundingSpace() {
        assertNull(GitHubIssueDescription.fromInput(" ", "Actual", "Steps", "Expected"))
        assertNull(GitHubIssueDescription.fromInput("Title", " ", "Steps", "Expected"))
        assertNull(GitHubIssueDescription.fromInput("Title", "Actual", " ", "Expected"))
        assertNull(GitHubIssueDescription.fromInput("Title", "Actual", "Steps", " "))

        val description = requireNotNull(GitHubIssueDescription.fromInput(" Title ", " Actual ", " Steps ", " Expected "))
        assertEquals(listOf("Title", "Actual", "Steps", "Expected"), listOf(description.title, description.actual, description.steps, description.expected))
    }
}
