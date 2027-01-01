package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.core.TimetableSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubIssueSubmitterTest {
    @Test fun reportSaveRecordsActualStreamFailureAndClosePreservesEarlierEffects() {
        val bundle = ProblemReportBundle.build(ReportRecording.recent("message=save", 10, 20),
            ReportEnvironment("test", "Phone", 36), TimetableSettingsModel(), TimetableSettings())
        val changes = mutableListOf<Map<String, Any?>>()
        val progress = ProblemReportProgress { changes.add(it) }
        progress.credentialsBound("alice")
        progress.uploaded("https://gist.github.com/alice/report")
        assertFalse(progress.saveZip(bundle) { null })
        assertEquals(null, changes[changes.lastIndex - 1]["saved"])
        assertEquals(false, changes.last()["saved"])
        assertEquals("output_stream_unavailable", changes.last()["saveError"])
        assertFalse(progress.saveZip(bundle) { throw java.io.IOException("disk_full") })
        assertEquals("disk_full", changes.last()["saveError"])
        progress.finished("cancelled", "report_closed")
        assertEquals(false, changes.last()["saved"])
        assertEquals("https://gist.github.com/alice/report", changes.last()["attachmentUrl"])
        assertEquals(true, changes.last()["credentialBound"])
        val bytes = java.io.ByteArrayOutputStream()
        assertTrue(progress.saveZip(bundle) { bytes })
        assertEquals(true, changes.last()["saved"])
        assertEquals(null, changes.last()["saveError"])
        val names = java.util.zip.ZipInputStream(bytes.toByteArray().inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.map { it.name }.toList()
        }
        assertEquals(bundle.files.map { it.name }.toSet(), names.toSet())
    }

    @Test fun retryReusesUploadedReportOnlyForTheSameAccount() {
        val first = GitHubIssueSubmitter.uploadOrReuse("alice", null) { "https://gist.github.com/alice/first" }
        val retry = GitHubIssueSubmitter.uploadOrReuse("alice", first) { error("duplicate upload") }
        assertEquals(first, retry)
        val switched = GitHubIssueSubmitter.uploadOrReuse("bob", first) { "https://gist.github.com/bob/second" }
        assertEquals("https://gist.github.com/bob/second", switched.url)
        assertEquals("bob", switched.login)
    }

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

    @Test fun gistIncludesRedactedPerfReport() {
        val rec = ReportRecording.recent("time=10\nlevel=info\nmessage=hello", 10, 20)
        val bundle = ProblemReportBundle.build(
            rec, ReportEnvironment("3.1.2", "Phone", 36), TimetableSettingsModel(), TimetableSettings(),
            perfReportText = "[perf-probe] janky=2/10\ntoken=private-token\n",
        )
        val json = GitHubIssueSubmitter.buildGistBody(bundle)
        val files = (MiniJson.tryParse(json) as Map<*, *>)["files"] as Map<*, *>
        assertTrue("perf-report.txt" in files.keys)
        val perf = (files["perf-report.txt"] as Map<*, *>)["content"] as String
        assertTrue("janky=2/10" in perf)
        assertFalse(perf.contains("private-token"))
        assertTrue("token=***" in perf)
    }

    @Test fun issueBodyLinksGistAndParsesResponse() {
        val rec = ReportRecording.recent("time=11\ncategory=report_action\npage=c1.week\n", 10, 20)
        val bundle = ProblemReportBundle.build(rec, ReportEnvironment("3.1.2", "Phone", 36), TimetableSettingsModel(), TimetableSettings())
        val gist = "https://gist.github.com/octocat/abc123"
        val description = requireNotNull(GitHubIssueDescription.fromInput(
            "课表周次切换后不更新", "仍然显示上一周", "打开课表并切到下一周", "显示下一周的课程",
        ))
        val issue = MiniJson.tryParse(GitHubIssueSubmitter.buildIssueBody(bundle, description, gist)) as Map<*, *>
        val body = issue["body"] as String
        assertEquals(description.title, issue["title"])
        val (userText, diagnostics) = body.split("### " + DiagnosticsStrings.problemReportIssueAutoSummaryTitle.text, limit = 2)
        assertTrue(listOf(description.actual, description.steps, description.expected).all { it in userText })
        assertTrue(gist in diagnostics)
        assertTrue("c1.week" in diagnostics)
        assertEquals("https://gist.github.com/octocat/abc123", GitHubIssueSubmitter.parseGistHtmlUrl("""{"html_url":"https://gist.github.com/octocat/abc123"}"""))
        assertEquals("https://github.com/Mutx163/mikcb/issues/42", GitHubIssueSubmitter.parseIssueHtmlUrl("""{"html_url":"https://github.com/Mutx163/mikcb/issues/42"}"""))
        assertTrue(GitHubIssueSubmitter.tokenSettingsUrl().contains("scopes=gist"))
    }
}
