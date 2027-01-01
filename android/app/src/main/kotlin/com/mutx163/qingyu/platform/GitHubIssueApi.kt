package com.mutx163.qingyu.platform

import android.content.Context
import com.mutx163.qingyu.app.FrozenValueCodec
import com.mutx163.qingyu.infra.ReportActionTrail
import com.mutx163.qingyu.pages.diagnostics.GitHubIssueDescription
import com.mutx163.qingyu.pages.diagnostics.GitHubIssueSubmitter
import com.mutx163.qingyu.pages.diagnostics.ProblemReportBundle
import com.mutx163.qingyu.pages.diagnostics.ProblemReportProgress
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

internal object GitHubTokenStore {
    private const val KEY_TOKEN = "github_issue_report_token"
    private const val KEY_LOGIN = "github_issue_report_login"

    fun token(context: Context): String? =
        PrefsKeyValueStore(context.applicationContext).getString(KEY_TOKEN)?.takeIf { it.isNotBlank() }

    fun login(context: Context): String? =
        PrefsKeyValueStore(context.applicationContext).getString(KEY_LOGIN)?.takeIf { it.isNotBlank() }

    fun save(context: Context, token: String, login: String, progress: ProblemReportProgress? = null): Boolean =
        context.applicationContext.getSharedPreferences(PrefsKeyValueStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(FrozenValueCodec.physicalKey(KEY_TOKEN), token)
            .putString(FrozenValueCodec.physicalKey(KEY_LOGIN), login)
            .commit().also { if (it) progress?.credentialsBound(login) }

    fun clear(context: Context) {
        val prefs = PrefsKeyValueStore(context.applicationContext)
        prefs.remove(KEY_TOKEN)
        prefs.remove(KEY_LOGIN)
    }
}

internal object GitHubIssueApi {
    sealed class SubmitResult {
        data class Success(val issueUrl: String) : SubmitResult()
        data class Failure(
            val statusCode: Int?,
            val reason: String,
            val rawDetail: String? = null,
            val uploadedGist: GitHubIssueSubmitter.UploadedGist? = null,
        ) : SubmitResult()
    }

    fun submitReport(
        context: Context,
        bundle: ProblemReportBundle,
        description: GitHubIssueDescription,
        previousGist: GitHubIssueSubmitter.UploadedGist?,
        authorize: () -> Boolean = { true },
        progress: ProblemReportProgress = ProblemReportProgress(),
        send: (QingyuHttp.HttpCallSpec) -> QingyuHttp.HttpResult = QingyuHttp::getText,
    ): SubmitResult {
        val token = GitHubTokenStore.token(context)
        if (token.isNullOrBlank()) {
            progress.submissionFailed(null, "unauthorized")
            return SubmitResult.Failure(null, "unauthorized")
        }
        val jsonType = "application/json; charset=utf-8".toMediaType()
        val headers = mapOf(
            "Authorization" to "Bearer $token",
            "Accept" to "application/vnd.github+json",
            "X-GitHub-Api-Version" to "2022-11-28",
        )

        val gist = GitHubIssueSubmitter.uploadOrReuse(GitHubTokenStore.login(context), previousGist) {
            if (!authorize()) {
                progress.submissionFailed(null, "authorization_changed")
                return SubmitResult.Failure(null, "authorization_changed")
            }
            progress.uploadStarted()
            val gistRes = send(
                QingyuHttp.HttpCallSpec(
                    url = "https://api.github.com/gists",
                    method = "POST",
                    headers = headers,
                    body = GitHubIssueSubmitter.buildGistBody(bundle).toRequestBody(jsonType),
                    connectTimeoutMs = 15_000L,
                    readTimeoutMs = 30_000L,
                ),
            )
            val gistUrl = gistRes.body?.let(GitHubIssueSubmitter::parseGistHtmlUrl)
            if (!gistRes.isSuccess || gistUrl == null) {
                val detail = gistRes.body?.let(GitHubIssueSubmitter::parseErrorMessage)
                progress.submissionFailed(gistRes.status, if (gistRes.status == 401 || gistRes.status == 403) "unauthorized" else "network")
                ReportActionTrail.action("github_submit", phase = "result", result = "failed", detail = "gist_${gistRes.status ?: 0}")
                return SubmitResult.Failure(gistRes.status, if (gistRes.status == 401 || gistRes.status == 403) "unauthorized" else "network", detail)
            }
            gistUrl
        }
        progress.uploaded(gist.url)
        if (!authorize()) {
            progress.submissionFailed(null, "authorization_changed")
            return SubmitResult.Failure(null, "authorization_changed", uploadedGist = gist)
        }
        progress.issueStarted()

        val issueUrlApi = "https://api.github.com/repos/${GitHubIssueSubmitter.OWNER}/${GitHubIssueSubmitter.REPO}/issues"
        val issueRes = send(
            QingyuHttp.HttpCallSpec(
                url = issueUrlApi,
                method = "POST",
                headers = headers,
                body = GitHubIssueSubmitter.buildIssueBody(bundle, description, gist.url).toRequestBody(jsonType),
                connectTimeoutMs = 15_000L,
                readTimeoutMs = 30_000L,
            ),
        )
        val issueHtml = issueRes.body?.let(GitHubIssueSubmitter::parseIssueHtmlUrl)
        if (!issueRes.isSuccess || issueHtml == null) {
            val detail = issueRes.body?.let(GitHubIssueSubmitter::parseErrorMessage)
            progress.submissionFailed(issueRes.status, if (issueRes.status == 401 || issueRes.status == 403) "unauthorized" else "network")
            ReportActionTrail.action("github_submit", phase = "result", result = "failed", detail = "issue_${issueRes.status ?: 0}")
            return SubmitResult.Failure(
                issueRes.status,
                if (issueRes.status == 401 || issueRes.status == 403) "unauthorized" else "network",
                detail,
                uploadedGist = gist,
            )
        }

        progress.submitted(issueHtml)
        ReportActionTrail.action("github_submit", phase = "result", result = "created")
        return SubmitResult.Success(issueHtml)
    }

    /** 校验 Token 并返回 GitHub 用户名；失败返回 null。 */
    fun verifyToken(token: String): String? {
        val res = QingyuHttp.getText(
            QingyuHttp.HttpCallSpec(
                url = "https://api.github.com/user",
                method = "GET",
                headers = mapOf("Authorization" to "Bearer $token", "Accept" to "application/vnd.github+json"),
                connectTimeoutMs = 12_000L,
                readTimeoutMs = 15_000L,
            ),
        )
        if (!res.isSuccess) return null
        val obj = com.mutx163.qingyu.core.MiniJson.tryParse(res.body) as? Map<*, *> ?: return null
        return (obj["login"] as? String)?.takeIf { it.isNotBlank() }
    }
}
