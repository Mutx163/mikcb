package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.infra.ReportRedactor

/** 纯 JVM 可测的 GitHub Gist + Issue 自动提交载荷构造与响应解析。 */
internal object GitHubIssueSubmitter {
    const val OWNER: String = "Mutx163"
    const val REPO: String = "mikcb"
    private const val MAX_GIST_FILE_CHARS: Int = 600_000

    fun tokenSettingsUrl(): String =
        "https://github.com/settings/tokens/new?scopes=gist,public_repo&description=qingyu-issue-report"

    fun buildGistBody(bundle: ProblemReportBundle): String {
        val files = linkedMapOf<String, Any>()
        for (file in bundle.files) {
            if (file.name !in setOf("timeline.txt", "report.json", "settings.json", "recording.log")) continue
            val text = file.text.take(MAX_GIST_FILE_CHARS)
            if (text.isNotEmpty()) files[file.name] = mapOf("content" to text)
        }
        val payload = mapOf(
            "description" to "qingyu report ${bundle.environment.version} ${bundle.fromMillis}",
            "public" to false,
            "files" to files,
        )
        return MiniJson.encode(payload)
    }

    fun parseGistHtmlUrl(responseBody: String): String? {
        val map = MiniJson.tryParse(responseBody) as? Map<*, *> ?: return null
        return (map["html_url"] as? String)?.takeIf { it.startsWith("https://gist.github.com/") }
    }

    fun buildIssueBody(bundle: ProblemReportBundle, gistUrl: String): String {
        val safeGist = gistUrl.takeIf { it.startsWith("https://gist.github.com/") && it.none(Char::isWhitespace) }.orEmpty()
        val seconds = ((bundle.toMillis - bundle.fromMillis).coerceAtLeast(0L) / 1000L).toInt()
        val pageLine = bundle.lastPage?.let { DiagnosticsStrings.problemReportIssueLastPage.filled("page", it) }
            ?: DiagnosticsStrings.problemReportIssueActualFallback.text
        val steps = buildList {
            add(
                if (bundle.stopReason == "exit_history") DiagnosticsStrings.problemReportIssueExitSteps.text
                else DiagnosticsStrings.problemReportIssueRecordedSteps.text,
            )
            if (bundle.lastPage != null) add(pageLine)
            add("**Full report (logs, trail & metadata)**: $safeGist")
        }.joinToString("\n")

        val bodyMarkdown = buildString {
            append("### ").append(DiagnosticsStrings.problemReportIssueAutoSummaryTitle.text).append('\n')
            append("**Version**: ").append(bundle.environment.version.take(48)).append('\n')
            append("**Device**: ").append(bundle.environment.model.take(72)).append(" (Android SDK ").append(bundle.environment.sdk).append(")\n")
            append("**Stats**: duration ").append(seconds).append("s · errors ").append(bundle.errorCount).append('\n')
            if (bundle.attachments.isNotEmpty()) {
                append("**Note**: ").append(DiagnosticsStrings.problemReportIssueScreenshotsLocalNote.text).append('\n')
            }
            append("\n### Steps\n").append(steps).append('\n')
            append("\n### Expected\n").append(DiagnosticsStrings.problemReportIssueExpected.text).append('\n')
            append("\n### Report\n").append(safeGist).append('\n')
        }
        return MiniJson.encode(
            mapOf(
                "title" to ("[Bug] $pageLine").take(120),
                "body" to bodyMarkdown,
            ),
        )
    }

    fun parseIssueHtmlUrl(responseBody: String): String? {
        val map = MiniJson.tryParse(responseBody) as? Map<*, *> ?: return null
        val url = map["html_url"] as? String
        return url?.takeIf { it.startsWith("https://github.com/") }
    }

    fun parseErrorMessage(responseBody: String): String {
        val map = MiniJson.tryParse(responseBody) as? Map<*, *> ?: return "error"
        val msg = (map["message"] as? String).orEmpty()
        return ReportRedactor.redact(msg).take(120).ifEmpty { "error" }
    }
}
