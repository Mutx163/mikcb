package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.infra.ReportRedactor

/** 纯 JVM 可测的 GitHub Gist + Issue 自动提交载荷构造与响应解析。 */
internal object GitHubIssueSubmitter {
    const val OWNER: String = "Mutx163"
    const val REPO: String = "mikcb"
    private const val MAX_GIST_FILE_CHARS: Int = 600_000

    data class UploadedGist(val login: String?, val url: String)

    inline fun uploadOrReuse(login: String?, previous: UploadedGist?, upload: () -> String): UploadedGist {
        if (previous != null && login != null && login == previous.login) return previous
        return UploadedGist(login, upload())
    }

    fun tokenSettingsUrl(): String =
        "https://github.com/settings/tokens/new?scopes=gist,public_repo&description=qingyu-issue-report"

    fun buildGistBody(bundle: ProblemReportBundle): String {
        val files = linkedMapOf<String, Any>()
        for (file in bundle.files) {
            val scene = file.name in setOf("environment.jsonl", "scene-summary.txt", "timetable.jsonl") ||
                file.name.matches(Regex("profile-[0-9]+-v[0-9]+[.]mikcb"))
            if (!scene && file.name !in setOf("timeline.txt", "report.json", "settings.json", "recording.log", "perf-report.txt")) continue
            val text = if (scene) file.text else file.text.take(MAX_GIST_FILE_CHARS)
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

    fun buildIssueBody(bundle: ProblemReportBundle, description: GitHubIssueDescription, gistUrl: String): String {
        val s = DiagnosticsStrings
        val safeGist = gistUrl.takeIf { it.startsWith("https://gist.github.com/") && it.none(Char::isWhitespace) }.orEmpty()
        val seconds = ((bundle.toMillis - bundle.fromMillis).coerceAtLeast(0L) / 1000L).toInt()
        val bodyMarkdown = buildString {
            append("### ").append(s.problemReportFormActual.text).append('\n').append(description.actual).append("\n\n")
            append("### ").append(s.problemReportFormSteps.text).append('\n').append(description.steps).append("\n\n")
            append("### ").append(s.problemReportFormExpected.text).append('\n').append(description.expected).append("\n\n")
            append("### ").append(s.problemReportIssueAutoSummaryTitle.text).append('\n')
            append(bundle.environment.version.take(48)).append(" · ")
                .append(bundle.environment.model.take(72)).append(" · Android SDK ").append(bundle.environment.sdk).append("\n\n")
            append(s.problemReportSummaryLine.filled(
                "seconds" to seconds.toString(),
                "shots" to bundle.attachments.size.toString(),
                "errors" to bundle.errorCount.toString(),
            )).append("\n\n")
            bundle.lastPage?.let { append(s.problemReportIssueLastPage.filled("page", it)).append("\n\n") }
            append(safeGist).append('\n')
            if (bundle.attachments.isNotEmpty()) {
                append('\n').append(s.problemReportIssueScreenshotsLocalNote.text).append('\n')
            }
        }
        return MiniJson.encode(
            mapOf(
                "title" to description.title,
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
