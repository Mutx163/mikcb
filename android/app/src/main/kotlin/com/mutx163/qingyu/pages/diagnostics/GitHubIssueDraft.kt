package com.mutx163.qingyu.pages.diagnostics

import java.net.URLEncoder

internal fun githubIssueDraftUrl(bundle: ProblemReportBundle, issuesUrl: String): String {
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
    }
    val fields = mutableMapOf(
        "template" to "bug_report.yml",
        "title" to "[Bug] ",
        "version" to bundle.environment.version.take(48),
        "device" to "${bundle.environment.model.take(72)} / Android SDK ${bundle.environment.sdk}",
        "logs" to logsLine,
    )
    val stepsText = buildString {
        if (bundle.stopReason == "exit_history") {
            append(DiagnosticsStrings.problemReportIssueExitSteps)
        } else {
            append(DiagnosticsStrings.problemReportIssueRecordedSteps)
        }
        if (pageHint != null) append("\n").append(pageHint)
    }
    fields["steps"] = stepsText.take(400)
    fields["actual"] = (pageHint ?: DiagnosticsStrings.problemReportIssueActualFallback.text).take(300)
    fields["expected"] = DiagnosticsStrings.problemReportIssueExpected.text.take(200)

    val query = fields.entries.joinToString("&") { (key, value) ->
        "$key=${URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")}"
    }
    return "$issuesUrl/new?$query"
}
