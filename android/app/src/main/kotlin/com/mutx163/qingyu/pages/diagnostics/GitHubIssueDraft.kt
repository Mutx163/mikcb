package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.pages.feedback.FeedbackContact
import java.net.URLEncoder

internal fun githubIssueDraftUrl(bundle: ProblemReportBundle): String {
    val fields = mutableMapOf(
        "template" to "bug_report.yml",
        "version" to bundle.environment.version.take(48),
        "device" to "${bundle.environment.model.take(72)} / Android SDK ${bundle.environment.sdk}",
        "logs" to DiagnosticsStrings.problemReportIssueSummary.filled(
            "count" to bundle.entryCount.toString(),
            "errors" to bundle.errorCount.toString(),
        ),
    )
    bundle.lastPage?.let { page ->
        fields["steps"] = DiagnosticsStrings.problemReportIssueLastPage.filled("page", page)
    }
    val query = fields.entries.joinToString("&") { (key, value) ->
        "$key=${URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")}"
    }
    return "${FeedbackContact.issuesUrl}/new?$query"
}
