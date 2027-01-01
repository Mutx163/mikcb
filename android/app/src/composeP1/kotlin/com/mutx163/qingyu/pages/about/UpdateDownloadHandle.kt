package com.mutx163.qingyu.pages.about

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import com.mutx163.qingyu.DiagnosticLogMessages
import com.mutx163.qingyu.infra.isTrustedApkDownloadUrl
import com.mutx163.qingyu.isTrustedSystemDownloadUrl
import com.mutx163.qingyu.platform.AndroidApkDownloader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 下载结束后的终态（进度为 null 时由提示层决定显示哪句话）。 */
internal enum class UpdateDownloadOutcome {
    COMPLETE,
    FAILED,
    CANCELLED,
}

/** 当前下载走的是哪条通道：应用内流式 / 系统下载管理器。 */
internal enum class UpdateDownloadMode {
    IN_APP,
    SYSTEM,
}

/**
 * 更新安装包下载的**共享执行器**：版本更新页与首页更新弹窗用同一份实现。
 *
 * 为什么必须共享：下载链路里有信任根（只认官方直连 / 已选镜像）、SHA-256 摘要闸门、
 * 换源重试与安装器拉起。任何一条在第二个入口里重写一遍，都可能出现「这边校验、那边不校验」
 * 的安全缺口。两个入口只决定「什么时候调用、进度画在哪」，执行只在这里。
 *
 * 状态字段全部是 Compose 快照状态：调用方直接读，重组自动跟上。
 * 所有写入都发生在主线程（轮询协程也在主线程，IO 只读下载器快照）。
 *
 * @param settingsProvider 每次开始下载时现读设置：镜像前缀 / 是否系统下载器可能刚被改过。
 * @param appendLog 更新链路的诊断日志出口（受「记录应用日志」开关门控，由调用方决定）。
 * @param toast 屏上提示出口（应用内 Snackbar 或系统 Toast）。
 */
@Stable
internal class UpdateDownloadHandle(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settingsProvider: () -> AppUpdateSettings,
    private val appendLog: (level: String, category: String, message: String) -> Unit,
    private val toast: (String) -> Unit,
    private val beforeInstall: () -> Boolean = { true },
    private val onInstallStarted: () -> Unit = {},
) {
    /** 进行中的下载快照；null = 当前没有可画的进度（页面据此开关进度弹窗）。 */
    var ui: AboutUpdateDownloadUi? by mutableStateOf(null)
        private set

    /** 系统下载器处于排队 / 暂停（进度条之外还要说一句「在系统通知里看」）。 */
    var queued: Boolean by mutableStateOf(false)
        private set

    /** 终态；开始新下载时清空。 */
    var outcome: UpdateDownloadOutcome? by mutableStateOf(null)
        private set

    /** 当前通道；没有在下载时为 null。 */
    var mode: UpdateDownloadMode? by mutableStateOf(null)
        private set

    /** 失败 / 取消时给用户看的原因（已本地化）。 */
    var failureMessage: String? by mutableStateOf(null)
        private set

    private var cancelPolling = false
    private var activeDownload: Pair<DownloadManager, Long>? = null
    private var inAppDownloader: AndroidApkDownloader? = null

    /** 换了一个发布版本 / 弹窗重新打开时清掉上一次的终态，避免顶着旧失败条。 */
    fun reset() {
        ui = null
        queued = false
        mode = null
        outcome = null
        failureMessage = null
    }

    fun cancel() {
        cancelPolling = true
        val active = activeDownload
        if (active != null) {
            runCatching { active.first.remove(active.second) }
            activeDownload = null
            ui = null
            queued = false
            mode = null
            outcome = UpdateDownloadOutcome.CANCELLED
            failureMessage = null
        }
        val downloader = inAppDownloader
        if (downloader == null) {
            if (active == null) {
                ui = null
                mode = null
            }
        } else {
            ui = ui?.copy(cancelling = true)
            downloader.cancel()
        }
    }

    /**
     * 应用内下载：流式写入 cacheDir，边写边算 SHA-256，过摘要闸门后交给安装器。
     *
     * 主地址**下载失败**（非取消、非摘要不符）时自动换 [fallbackUrl] 重试一次。
     */
    fun startInAppDownload(url: String?, expectedApkSha256: String?, fallbackUrl: String? = null) {
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isEmpty()) return
        val mirrorPrefix = resolveMirrorUrlPrefix(
            settingsProvider().mirrorPreset,
            settingsProvider().mirrorUrlPrefix,
        )
        if (!isTrustedApkDownloadUrl(trimmed, mirrorUrlPrefix = mirrorPrefix)) {
            appendLog("warn", UPDATE_LOG_CATEGORY_DOWNLOAD, UPDATE_LOG_URL_UNTRUSTED)
            fail(AboutUpdatePageStrings.downloadUrlUntrusted)
            return
        }
        outcome = null
        failureMessage = null
        queued = false
        mode = UpdateDownloadMode.IN_APP
        val downloader = AndroidApkDownloader(context)
        inAppDownloader = downloader
        ui = AboutUpdateDownloadUi(downloadedBytes = 0, totalBytes = null)
        scope.launch {
            // 进度由主线程按帧读下载器的 volatile 快照：IO 线程只写原子字段，
            // 不直接写 Compose 状态（跨线程写快照会丢更新）。
            val poller = launch {
                while (true) {
                    ui = AboutUpdateDownloadUi(
                        downloadedBytes = downloader.receivedBytes,
                        totalBytes = downloader.totalBytes,
                        cancelling = ui?.cancelling == true,
                    )
                    delay(PROGRESS_POLL_MS)
                }
            }
            val result = withContext(Dispatchers.IO) { downloader.download(trimmed) }
            poller.cancel()
            inAppDownloader = null
            ui = null
            mode = null
            when (result) {
                is AndroidApkDownloader.Outcome.Cancelled -> {
                    outcome = UpdateDownloadOutcome.CANCELLED
                    toast(AboutUpdatePageStrings.downloadCancelled)
                }

                is AndroidApkDownloader.Outcome.Failed -> {
                    appendLog("warn", UPDATE_LOG_CATEGORY_DOWNLOAD, UPDATE_LOG_DOWNLOAD_FAILED)
                    val retryUrl = fallbackUrl?.trim()?.takeIf { it.isNotEmpty() && it != trimmed }
                    if (retryUrl != null) {
                        startInAppDownload(retryUrl, expectedApkSha256, fallbackUrl = null)
                        return@launch
                    }
                    val message = if (result.status != null) {
                        AboutUpdatePageStrings.downloadHttpFailed(result.status)
                    } else {
                        AboutUpdatePageStrings.downloadInstallError(result.detail.orEmpty())
                    }
                    fail(message)
                }

                is AndroidApkDownloader.Outcome.Success -> {
                    digestFailure(expectedApkSha256, result.sha256)?.let { message ->
                        result.file.delete()
                        fail(message)
                        return@launch
                    }
                    val uri = runCatching {
                        FileProvider.getUriForFile(
                            context,
                            AppUpdateDownloadContract.providerAuthority(context.packageName),
                            result.file,
                        )
                    }.getOrNull()
                    if (uri == null) {
                        result.file.delete()
                        appendLog("warn", UPDATE_LOG_CATEGORY_DOWNLOAD, UPDATE_LOG_INSTALLER_FAILED)
                        fail(AboutUpdatePageStrings.openInstallerFailed("provider"))
                        return@launch
                    }
                    launchInstaller(uri)
                }
            }
        }
    }

    /**
     * 系统下载器：把官方直连地址交给 DownloadManager，下完同样过摘要闸门再装包。
     *
     * 镜像外壳地址会被信任根拒绝，改走浏览器打开（与更新页同一口径）。
     */
    fun startSystemDownload(url: String?, expectedApkSha256: String?) {
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isEmpty()) return
        if (!isTrustedSystemDownloadUrl(trimmed)) {
            openUrl(trimmed)
            return
        }
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
        if (manager == null) {
            fail(AboutUpdatePageStrings.systemDownloaderFailed)
            return
        }
        outcome = null
        failureMessage = null
        queued = true
        mode = UpdateDownloadMode.SYSTEM
        val fileName = AppUpdateDownloadContract.fileName(System.currentTimeMillis())
        val request = DownloadManager.Request(Uri.parse(trimmed)).apply {
            setMimeType(AppUpdateDownloadContract.MIME_APK)
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
        }
        val id = runCatching { manager.enqueue(request) }.getOrNull()
        if (id == null) {
            appendLog("warn", UPDATE_LOG_CATEGORY_DOWNLOAD, UPDATE_LOG_DOWNLOAD_ENQUEUE_FAILED)
            fail(AboutUpdatePageStrings.systemDownloaderFailed)
            return
        }
        toast(AboutUpdatePageStrings.systemDownloaderQueued)
        cancelPolling = false
        activeDownload = manager to id
        ui = AboutUpdateDownloadUi(downloadedBytes = 0, totalBytes = null)
        scope.launch {
            while (true) {
                if (cancelPolling) {
                    ui = null
                    queued = false
                    mode = null
                    return@launch
                }
                val progress = withContext(Dispatchers.IO) { queryDownload(manager, id) }
                if (progress == null) {
                    ui = null
                    queued = false
                    mode = null
                    break
                }
                queued = progress.status == DownloadManager.STATUS_PENDING ||
                    progress.status == DownloadManager.STATUS_PAUSED
                ui = AboutUpdateDownloadUi(
                    downloadedBytes = progress.downloadedBytes,
                    totalBytes = progress.totalBytes.takeIf { it > 0 },
                )
                if (progress.status == DownloadManager.STATUS_SUCCESSFUL) {
                    ui = null
                    // 校验摘要 / 拉起安装期间保持「系统下载中」态：只给关闭按钮，
                    // 避免用户在几秒的校验窗口里再点一次下载。
                    finishSystemDownload(manager, id, expectedApkSha256)
                    break
                }
                if (progress.status == DownloadManager.STATUS_FAILED) {
                    ui = null
                    queued = false
                    appendLog("warn", UPDATE_LOG_CATEGORY_DOWNLOAD, UPDATE_LOG_DOWNLOAD_FAILED)
                    fail(AboutUpdatePageStrings.systemDownloaderFailed)
                    break
                }
                delay(SYSTEM_PROGRESS_POLL_MS)
            }
            activeDownload = null
        }
    }

    private suspend fun finishSystemDownload(
        manager: DownloadManager,
        id: Long,
        expectedApkSha256: String?,
    ) {
        val uri = runCatching { manager.getUriForDownloadedFile(id) }.getOrNull()
        val actual = uri?.let { downloadUri ->
            withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(downloadUri)?.use { sha256Hex(it) }
                }.getOrNull()
            }
        }
        digestFailure(expectedApkSha256, actual)?.let { message ->
            runCatching { manager.remove(id) }
            fail(message)
            return
        }
        if (uri == null) {
            fail(AboutUpdatePageStrings.openInstallerFailed("no-uri"))
            return
        }
        launchInstaller(uri)
    }

    private fun digestFailure(expected: String?, actual: String?): String? =
        when (apkDigestVerdict(expected, actual)) {
            ApkDigestVerdict.MATCH, ApkDigestVerdict.NOT_DECLARED -> null
            ApkDigestVerdict.MISMATCH -> {
                appendLog("error", UPDATE_LOG_CATEGORY_DOWNLOAD, UPDATE_LOG_HASH_MISMATCH)
                AboutUpdatePageStrings.hashMismatch
            }

            ApkDigestVerdict.UNVERIFIABLE -> {
                appendLog("error", UPDATE_LOG_CATEGORY_DOWNLOAD, UPDATE_LOG_SHA_UNVERIFIED)
                AboutUpdatePageStrings.sha256Unverified
            }
        }

    private fun launchInstaller(uri: Uri) {
        if (!beforeInstall()) {
            outcome = UpdateDownloadOutcome.CANCELLED
            return
        }
        val install = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, AppUpdateDownloadContract.MIME_APK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(install) }.isSuccess) {
            onInstallStarted()
            outcome = UpdateDownloadOutcome.COMPLETE
            failureMessage = null
            queued = false
            mode = null
            toast(AboutUpdatePageStrings.installReady)
        } else {
            appendLog("warn", UPDATE_LOG_CATEGORY_DOWNLOAD, UPDATE_LOG_INSTALLER_FAILED)
            fail(AboutUpdatePageStrings.openInstallerFailed("no-activity"))
        }
    }

    private fun fail(message: String) {
        outcome = UpdateDownloadOutcome.FAILED
        failureMessage = message
        ui = null
        queued = false
        mode = null
        toast(message)
    }

    private fun openUrl(url: String) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    private data class DownloadProgressSnapshot(
        val status: Int,
        val downloadedBytes: Long,
        val totalBytes: Long,
    )

    private fun queryDownload(manager: DownloadManager, id: Long): DownloadProgressSnapshot? {
        val cursor = runCatching {
            manager.query(DownloadManager.Query().setFilterById(id))
        }.getOrNull() ?: return null
        cursor.use {
            if (!it.moveToFirst()) return null
            val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val downloaded = it.getLong(
                it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR),
            )
            val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            return DownloadProgressSnapshot(status, downloaded, total)
        }
    }
}

/** 应用内下载的进度读数间隔（弹窗里的小数百分比不需要更密）。 */
internal const val PROGRESS_POLL_MS: Long = 200L

private const val SYSTEM_PROGRESS_POLL_MS: Long = 500L

private const val UPDATE_LOG_CATEGORY_DOWNLOAD = "update_download"
private const val UPDATE_LOG_DOWNLOAD_FAILED = DiagnosticLogMessages.LOG_UPDATE_DOWNLOAD_FAILED
private const val UPDATE_LOG_DOWNLOAD_ENQUEUE_FAILED = DiagnosticLogMessages.LOG_UPDATE_DOWNLOAD_ENQUEUE_FAILED
private const val UPDATE_LOG_HASH_MISMATCH = DiagnosticLogMessages.LOG_UPDATE_HASH_MISMATCH
private const val UPDATE_LOG_SHA_UNVERIFIED = DiagnosticLogMessages.LOG_UPDATE_SHA_UNVERIFIED
private const val UPDATE_LOG_INSTALLER_FAILED = DiagnosticLogMessages.LOG_UPDATE_INSTALLER_FAILED
private const val UPDATE_LOG_URL_UNTRUSTED = DiagnosticLogMessages.LOG_UPDATE_URL_UNTRUSTED
