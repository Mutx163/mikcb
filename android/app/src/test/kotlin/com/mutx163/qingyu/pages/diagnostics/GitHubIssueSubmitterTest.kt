package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.core.TimetableSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubIssueSubmitterTest {
    @Test fun gistContainsRedactedTextFilesWithoutBinaryAttachments() {
        val rec = ReportRecording.recent("time=10\nlevel=info\nmessage=hello", 10, 20)
        val bundle = ProblemReportBundle.build(
            rec, ReportEnvironment("3.1.2", "Phone", 36), TimetableSettingsModel(), TimetableSettings(),
            screenshots = listOf("screenshots/01.jpg" to byteArrayOf(1, 2, 3)),
        )
        val json = GitHubIssueSubmitter.buildGistBody(bundle)
        val parsed = MiniJson.tryParse(json) as Map<*, *>
        assertTrue(parsed["public"] == false)
        val files = parsed["files"] as Map<*, *>
        assertTrue("timeline.txt" in files.keys)
        assertTrue("report.json" in files.keys)
        assertFalse(json.contains("screenshots/01.jpg"))
    }

    @Test fun issueBodyLinksGistAndParsesResponse() {
        val rec = ReportRecording.recent("", 10, 20)
        val bundle = ProblemReportBundle.build(rec, ReportEnvironment("3.1.2", "Phone", 36), TimetableSettingsModel(), TimetableSettings())
        val gist = "https://gist.github.com/octocat/abc123"
        val issueJson = GitHubIssueSubmitter.buildIssueBody(bundle, gist)
        assertTrue(issueJson.contains(gist))
        assertEquals("https://gist.github.com/octocat/abc123", GitHubIssueSubmitter.parseGistHtmlUrl("""{"html_url":"https://gist.github.com/octocat/abc123"}"""))
        assertEquals("https://github.com/Mutx163/mikcb/issues/42", GitHubIssueSubmitter.parseIssueHtmlUrl("""{"html_url":"https://github.com/Mutx163/mikcb/issues/42"}"""))
        assertTrue(GitHubIssueSubmitter.tokenSettingsUrl().contains("scopes=gist"))
    }
}
