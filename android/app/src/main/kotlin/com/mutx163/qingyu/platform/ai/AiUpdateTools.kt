package com.mutx163.qingyu.platform.ai

import android.content.Context
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.infra.AppUpdateCheckResult
import com.mutx163.qingyu.infra.AppUpdateDownloadSource
import com.mutx163.qingyu.infra.buildDownloadUrl
import com.mutx163.qingyu.pages.about.*
import com.mutx163.qingyu.pages.ai.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.coroutineScope
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

internal class AiUpdateTools(private val context: Context, private val repository: TimetableRepository, private val host: AiHostActions) : AiToolProvider {
    private var latest: AppUpdateCheckResult? = null
    private fun settings() = AppUpdateSettings.fromJson(repository.readRawSettings())
    private var downloader: UpdateDownloadHandle? = null
    private var downloadOwner: String? = null

    override fun definitions(context: AiExecutionContext) = listOf(
        appTool("update_status", "Read actual app version, update settings and download progress. Installation remains pending system confirmation."),
        appTool("update_check", "Check updates using the existing official manifest race."),
        appTool("update_configure", "Patch only the supplied global update preferences.", true, mapOf("channel" to "string", "source" to "string",
            "includePrerelease" to "boolean", "promptEnabled" to "boolean", "useSystemDownloader" to "boolean", "mirrorPreset" to "string", "mirrorUrlPrefix" to "string"),
            choices = mapOf("channel" to listOf("github", "gitcode", "pgyer"), "source" to listOf("original", "mirror"),
                "mirrorPreset" to listOf("ghfast", "gh_llkk", "gh_proxy_com", "ghproxy_net", "custom"))),
        appTool("update_probe_mirrors", "Probe the official update package mirror candidates and return actual elapsed times."),
        appTool("update_download", "Confirm on phone, download using the existing checksum validation and launch system installation confirmation. Never claim installed.", true),
        appTool("update_cancel_download", "Cancel the package download owned by this AI session.", true),
    )

    override suspend fun execute(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationResult {
        val args = appArguments(argumentsJson, definitions(context).first { it.name == name }, context.arguments)
        when (name) {
            "update_status" -> return withContext(Dispatchers.Main) {
                appCompleted(mapOf("version" to readHostPackageInfo(this@AiUpdateTools.context)?.version, "settings" to settings().toPatch(),
                    "download" to downloader?.ui?.let { mapOf("received" to it.downloadedBytes, "total" to it.totalBytes) },
                    "status" to if (downloader?.outcome == UpdateDownloadOutcome.COMPLETE) "waiting_system_confirmation" else downloader?.outcome?.name,
                    "error" to downloader?.failureMessage, "installed" to null))
            }
            "update_check" -> {
                val current = readHostPackageInfo(this.context) ?: return AiOperationResult.Failed("version_unavailable", "version_unavailable")
                val prefs = settings()
                latest = checkForUpdatesAcrossManifestSources(current.version, prefs.downloadChannel, prefs.includePrerelease)
                val check = latest ?: return AiOperationResult.Failed("check_failed", "check_failed")
                return appCompleted(mapOf("currentVersion" to check.currentVersion, "hasUpdate" to check.hasUpdate, "hasRelease" to check.hasRelease,
                    "latest" to check.latestRelease?.let { mapOf("version" to it.version, "title" to it.title, "body" to it.body, "url" to it.releaseUrl) }))
            }
            "update_configure" -> return withContext(Dispatchers.IO) {
                val current = settings()
                val channel = args["channel"] as? String
                val source = args["source"] as? String
                val mirror = args["mirrorPreset"] as? String
                require(channel == null || channel in setOf("github", "gitcode", "pgyer"))
                require(source == null || source in setOf("original", "mirror"))
                require(mirror == null || mirror in setOf("ghfast", "gh_llkk", "gh_proxy_com", "ghproxy_net", "custom"))
                val prefix = (args["mirrorUrlPrefix"] as? String)?.let { requireNotNull(normalizeMirrorUrlPrefix(it)) { "invalid_mirror_url" } }
                val next = current.copy(downloadChannel = channel?.let(::downloadChannelFromValue) ?: current.downloadChannel,
                    downloadSource = source?.let(::downloadSourceFromValue) ?: current.downloadSource,
                    mirrorPreset = mirror?.let(::mirrorPresetFromValue) ?: current.mirrorPreset, mirrorUrlPrefix = prefix ?: current.mirrorUrlPrefix,
                    includePrerelease = args["includePrerelease"] as? Boolean ?: current.includePrerelease,
                    promptEnabled = args["promptEnabled"] as? Boolean ?: current.promptEnabled, useSystemDownloader = args["useSystemDownloader"] as? Boolean ?: current.useSystemDownloader)
                val keys = mapOf("channel" to "appUpdateDownloadChannel", "source" to "appUpdateDownloadSource",
                    "mirrorPreset" to "appUpdateMirrorPreset", "mirrorUrlPrefix" to "appUpdateMirrorUrlPrefix",
                    "includePrerelease" to "appUpdateIncludePrerelease", "promptEnabled" to "appUpdatePromptEnabled", "useSystemDownloader" to "appUpdateUseSystemDownloader")
                context.checkpoint()?.let { return@withContext it }
                context.commit {
                    repository.updateSettingsPatch(next.toPatch().filterKeys { it in args.keys.map { key -> keys.getValue(key as String) } })
                    latest = null
                    appCompleted(settings().toPatch())
                }
            }
            "update_probe_mirrors" -> {
                val url = latest?.latestRelease?.downloadUrl ?: return AiOperationResult.Failed("check_required", "check_required")
                val results = withContext(Dispatchers.IO) { buildMirrorPresetCandidates(settings().mirrorUrlPrefix).associate { (preset, prefix) ->
                    preset to probeUrlHead(buildDownloadUrl(url, AppUpdateDownloadSource.MIRROR, prefix))
                } }
                return appCompleted(results.map { (preset, probe) -> mapOf("preset" to mirrorPresetValue(preset), "success" to probe.isSuccess, "milliseconds" to probe.elapsedMillis, "httpStatus" to probe.statusCode) })
            }
            "update_download" -> {
                val release = latest?.latestRelease ?: return AiOperationResult.Failed("check_required", "check_required")
                val url = release.downloadUrl?.takeIf { it.isNotBlank() } ?: return AiOperationResult.Failed("download_url_missing", "download_url_missing")
                val baseline = settings()
                val confirmation = host.perform(appRequest(context, AiUserActionKind.CONFIRM, "update_download", com.mutx163.qingyu.core.MiniJson.encode(mapOf("version" to release.version))))
                if (confirmation !is AiOperationResult.Completed) return confirmation
                context.checkpoint()?.let { return it }
                require(baseline == settings()) { "ai_stale" }
                return withContext(Dispatchers.Main) { coroutineScope {
                    if (downloadOwner != null) return@coroutineScope AiOperationResult.Failed("download_busy", "download_busy")
                    val prefs = settings()
                    if (prefs.useSystemDownloader && !com.mutx163.qingyu.isTrustedSystemDownloadUrl(url))
                        return@coroutineScope AiOperationResult.Failed("system_download_url_untrusted", "system_download_url_untrusted")
                    val completed = appCompleted(mapOf("status" to "waiting_system_confirmation", "installed" to null))
                    val commits = coroutineContext[AiOperationCommitState]
                    val handle = UpdateDownloadHandle(this@AiUpdateTools.context, this, ::settings,
                        appendLog = { level, category, message -> if (repository.readRawSettings()["liveEnableLocalDiagnostics"] == true) AppLogStore.append(level, category, message) },
                        toast = {}, beforeInstall = { context.authorize?.invoke() == null && coroutineContext[kotlinx.coroutines.Job]?.isActive == true },
                        onInstallStarted = { commits?.record(completed) })
                    downloader = handle
                    downloadOwner = context.requestId.substringBefore(':', "local")
                    try {
                        if (prefs.useSystemDownloader) handle.startSystemDownload(url, release.expectedApkSha256)
                        if (!prefs.useSystemDownloader) handle.startInAppDownload(buildDownloadUrl(url, prefs.downloadSource, resolveMirrorUrlPrefix(prefs.mirrorPreset, prefs.mirrorUrlPrefix)), release.expectedApkSha256)
                        when (snapshotFlow { handle.outcome }.filterNotNull().first()) {
                            UpdateDownloadOutcome.COMPLETE -> completed
                            UpdateDownloadOutcome.CANCELLED -> AiOperationResult.Cancelled("download_cancelled")
                            UpdateDownloadOutcome.FAILED -> AiOperationResult.Failed("download_failed", handle.failureMessage ?: "download_failed")
                        }
                    } finally {
                        if (handle.outcome != UpdateDownloadOutcome.COMPLETE) handle.cancel()
                        downloadOwner = null
                    }
                } }
            }
            "update_cancel_download" -> return withContext(Dispatchers.Main) {
                require(downloadOwner == context.requestId.substringBefore(':', "local")) { "ai_forbidden" }
                downloader?.cancel()
                appCompleted(mapOf("status" to "cancellation_requested"))
            }
        }
        return AiOperationResult.Failed("unknown_tool", name)
    }
}
