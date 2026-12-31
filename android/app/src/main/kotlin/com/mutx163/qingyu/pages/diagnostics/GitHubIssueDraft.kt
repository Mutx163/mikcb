package com.mutx163.qingyu.pages.diagnostics

import java.net.URLEncoder

internal class GitHubIssueDescription private constructor(
    val title: String,
    val actual: String,
    val steps: String,
    val expected: String,
) {
    companion object {
        fun fromInput(title: String, actual: String, steps: String, expected: String): GitHubIssueDescription? {
            if (title.isBlank() || actual.isBlank() || steps.isBlank() || expected.isBlank()) return null
            return GitHubIssueDescription(title.trim(), actual.trim(), steps.trim(), expected.trim())
        }
    }
}

internal fun githubIssueDraftUrl(
    bundle: ProblemReportBundle,
    issuesUrl: String,
    title: String,
    actual: String,
    steps: String,
    expected: String,
): String {
    val seconds = ((bundle.toMillis - bundle.fromMillis).coerceAtLeast(0L) / 1000L).toInt()
    val shots = bundle.attachments.size
    val pageHint = bundle.lastPage?.let { DiagnosticsStrings.problemReportIssueLastPage.filled("page", it) }
    val summaryLine = DiagnosticsStrings.problemReportIssueSummary.filled(
        "count" to bundle.entryCount.toString(),
        "errors" to bundle.errorCount.toString(),
    )
    val logsLine = buildString {
        append(summaryLine)
        if (shots > 0) append(DiagnosticsStrings.problemReportIssueShots.filled("shots" to shots.toString()))
        append(" (").append(DiagnosticsStrings.problemReportIssueDuration.filled("seconds" to seconds.toString())).append(")")
        if (pageHint != null) append('\n').append(pageHint)
    }
    val fields = mapOf(
        "template" to "bug_report.yml",
        "title" to title.ifBlank { "[Bug] " },
        "actual" to actual,
        "steps" to steps,
        "expected" to expected,
        "version" to bundle.environment.version.take(48),
        "device" to "${bundle.environment.model.take(72)} / Android SDK ${bundle.environment.sdk}",
        "logs" to logsLine,
    )
    val query = fields.entries.joinToString("&") { (key, value) ->
        "$key=${URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")}"
    }
    return "$issuesUrl/new?$query"
}
