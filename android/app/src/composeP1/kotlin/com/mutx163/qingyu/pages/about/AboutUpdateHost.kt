package com.mutx163.qingyu.pages.about

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.core.content.FileProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.mutx163.qingyu.DiagnosticLogMessages
import com.mutx163.qingyu.app.DiagnosticsLogHost
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.infra.AppUpdateCheckResult
import com.mutx163.qingyu.infra.AppUpdateDotShare
import com.mutx163.qingyu.infra.AppUpdateDownloadChannel
import com.mutx163.qingyu.infra.AppUpdateManifestCandidate
import com.mutx163.qingyu.infra.AppUpdateManifestSource
import com.mutx163.qingyu.infra.appUpdateManifestCandidates
import com.mutx163.qingyu.infra.buildCheckResult
import com.mutx163.qingyu.infra.buildDownloadUrl
import com.mutx163.qingyu.infra.isTrustedApkDownloadUrl
import com.mutx163.qingyu.infra.isTrustedManifestUrl
import com.mutx163.qingyu.infra.recordingEnabledFromPrefs
import com.mutx163.qingyu.pages.settings.SettingsStringsExt2
import com.mutx163.qingyu.platform.AndroidApkDownloader
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import com.mutx163.qingyu.platform.QingyuHttp
import com.mutx163.qingyu.isTrustedSystemDownloadUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 版本更新页的**宿主装配层**：把 [AboutUpdatePage] / [AdvancedOptionsPage] 接到真实的
 * 检查更新（GitHub releases API）、系统下载（DownloadManager）、设置读写与镜像测速上。
 *
 * ## 分工
 *
 * - 纯逻辑（判据 / 解析 / 格式化）：见 main 层同类文件与 `AboutUpdateLogic`；
 * - 本文件只做「副作用接线」：网络、文件系统、DownloadManager、Intent、prefs。
 *
 * ## 两条下载路径（由高级选项「下载安装包方式」决定）
 *
 * - **应用内下载**（[startInAppDownload]）：App 自己走 [QingyuHttp.stream] 流式下载到
 *   `cacheDir/update-apk/`，边写边算 SHA-256，过摘要闸门后用 FileProvider 换 content Uri
 *   拉起系统安装器。进度只在页面弹窗，不发系统通知。
 * - **系统下载管理器**（[startSystemDownload]）：官方直连地址交给 `DownloadManager`，
 *   落公共 Downloads、走系统通知，完成后同样校验摘要再装包。
 *
 * 两者共用摘要闸门（[acceptDigest]）与装包段（[launchInstaller]）。
 *
 * ## 诚实边界（真机验收前别当成全链路）
 *
 * - **换源重试只有一层**：主地址失败后换 `fallbackUrl` 再试一次（目前只有 GitCode 渠道给
 *   GitHub 直连作备用）；Dart 那种逐个镜像前缀轮换没搬，备用也失败就提示失败。
 * - GitHub releases API 匿名请求有速率限制；失败按「检查更新失败」画（可重试）。
 * - 镜像测速用 HEAD 请求测耗时；结果只用于推荐，不改变下载地址信任根。
 * - 检查失败 / 下载入队失败 / 摘要不符等关键事件会按「记录应用日志」开关落盘（见 `appendLog`）。
 */
@Composable
fun AboutUpdateHostPage(
    onBack: () -> Unit,
    /**
     * 壳内推页出口（可选）。壳里传的应当是 `{ onOpenPage(it) }`，
     * 这样「打开日志页」走到真正的 `h.log` 分支（同一个页面实例栈，返回键行为与 Dart 一致）。
     *
     * 不传时降级为**页内嵌日志查看器**（同一份真数据、真交互），而不是留一个死行。
     */
    onOpenPage: ((String) -> Unit)? = null,
) {
    val appSnackbar = LocalAppSnackbar.current

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { TimetableStore(PrefsKeyValueStore(context)) }
    val packageInfo = remember(context) { readHostPackageInfo(context) }

    var settings by remember { mutableStateOf(AppUpdateSettings.fromJson(store.loadSettingsJson())) }
    var result by remember { mutableStateOf<AppUpdateCheckResult?>(null) }
    var checking by remember { mutableStateOf(packageInfo != null) }
    var download by remember { mutableStateOf<AboutUpdateDownloadUi?>(null) }
    var showAdvanced by remember { mutableStateOf(false) }
    var probing by remember { mutableStateOf(false) }
    var probeStates by remember { mutableStateOf<Map<MirrorPreset, DownloadProbeResult>>(emptyMap()) }
    var cancelPolling by remember { mutableStateOf(false) }
    // 正在轮询的系统下载任务（取消时要 remove 它，不然「取消」只停了 UI、APK 继续下）。
    var activeDownload by remember { mutableStateOf<Pair<DownloadManager, Long>?>(null) }
    // 正在跑的应用内下载器（取消时让它下一块就停）。
    var inAppDownloader by remember { mutableStateOf<AndroidApkDownloader?>(null) }
    // 没有壳出口时的页内日志查看器（真实 DiagnosticsLogHost，MERGED 源）。
    var showLogs by remember { mutableStateOf(false) }
    // 「记录应用日志」开关的真值（IO 线程读一次；见 [appendLog]）。
    var loggingEnabled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        loggingEnabled = withContext(Dispatchers.IO) {
            val prefs = context.getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
            recordingEnabledFromPrefs(
                settingsJson = prefs.getString("flutter.timetable_settings", null),
                profilesJson = prefs.getString("flutter.timetable_profiles", null),
                activeProfileId = prefs.getString("flutter.active_timetable_profile_id", null),
            )
        }
    }

    fun persist(updated: AppUpdateSettings) {
        val previous = settings
        settings = updated
        val saved = runCatching { store.saveSettingsPatch(updated.toPatch()) }.isSuccess
        if (!saved) {
            // 写盘失败必须让用户知道，并把界面退回旧值：不能停在「看着改了、其实没存」的假成功态。
            settings = previous
            appSnackbar.show(SettingsStringsExt2.saveFailed.text)
        }
    }

    /**
     * 更新链路的关键事件落盘（Dart `update_check_controller.dart:56 AppLogService.instance.warn`
     * / 下载失败分支同样会写）。**门控与 Dart 一致**：只有用户打开「记录应用日志」才写，
     * 关闭时一条都不落——隐私口径不能因为换了个壳就松掉。
     *
     * 门控值在 IO 线程算一次缓存住（见上面的 `LaunchedEffect`），
     * 避免每个事件都在主线程解析两份设置 JSON。
     */
    fun appendLog(level: String, category: String, message: String) {
        if (!loggingEnabled) return
        AppLogStore.append(level = level, category = category, message = message)
    }

    fun runCheck() {
        val info = packageInfo ?: run { checking = false; return }
        checking = true
        scope.launch {
            // 2026-11-11 R-3：竞速/解析路径里任何未捕获异常都必须把「检查中」复位，
            // 否则异常逃出协程后 `checking` 永远停在 true —— 页面就是「一直转」。
            try {
                val outcome = checkForUpdatesAcrossManifestSources(
                    currentVersion = info.version,
                    channel = settings.downloadChannel,
                    includePrerelease = settings.includePrerelease,
                )
                result = outcome
                if (outcome == null) {
                    appendLog("warn", UPDATE_LOG_CATEGORY_CHECK, UPDATE_LOG_CHECK_FAILED)
                }
            } catch (cancelled: CancellationException) {
                // 页面离开导致的取消：原样抛出，不动 UI 状态（作用域已经结束）。
                throw cancelled
            } catch (error: Throwable) {
                result = null
                appendLog("warn", UPDATE_LOG_CATEGORY_CHECK, UPDATE_LOG_CHECK_FAILED)
                appendLog("warn", UPDATE_LOG_CATEGORY_CHECK, error.message ?: error.javaClass.simpleName)
            } finally {
                checking = false
            }
        }
    }

    LaunchedEffect(packageInfo != null, settings.includePrerelease) {
        if (packageInfo != null) runCheck() else checking = false
    }

    fun toast(msg: String) = appSnackbar.show(msg)

    fun openUrl(url: String?) {
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isEmpty()) return
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(trimmed))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /**
     * 摘要判定（两条下载路径共用）：不符 / 算不出来都拒绝安装，提示区分开。
     *
     * @return true = 可以继续装包
     */
    fun acceptDigest(expectedApkSha256: String?, actualSha256: String?): Boolean =
        when (apkDigestVerdict(expectedApkSha256, actualSha256)) {
            ApkDigestVerdict.MATCH, ApkDigestVerdict.NOT_DECLARED -> true
            ApkDigestVerdict.MISMATCH -> {
                toast(AboutUpdatePageStrings.hashMismatch)
                appendLog("error", UPDATE_LOG_CATEGORY_DOWNLOAD, UPDATE_LOG_HASH_MISMATCH)
                false
            }
            ApkDigestVerdict.UNVERIFIABLE -> {
                toast(AboutUpdatePageStrings.sha256Unverified)
                appendLog("error", UPDATE_LOG_CATEGORY_DOWNLOAD, UPDATE_LOG_SHA_UNVERIFIED)
                false
            }
        }

    /** 拉起系统安装器；打不开时提示并落日志。 */
    fun launchInstaller(uri: Uri) {
        val install = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, AppUpdateDownloadContract.MIME_APK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(install) }.isSuccess) {
            toast(AboutUpdatePageStrings.installReady)
        } else {
            toast(AboutUpdatePageStrings.openInstallerFailed("no-activity"))
            appendLog("warn", UPDATE_LOG_CATEGORY_DOWNLOAD, UPDATE_LOG_INSTALLER_FAILED)
        }
    }

    /** 系统下载完成后的**校验 + 装包**（Dart `app_update_service.downloadAndInstallUpdate` 的等价段）。 */
    suspend fun finishSystemDownload(manager: DownloadManager, id: Long, expectedApkSha256: String?) {
        val uri = runCatching { manager.getUriForDownloadedFile(id) }.getOrNull()
        val actual = uri?.let { downloadUri ->
            withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(downloadUri)?.use { sha256Hex(it) }
                }.getOrNull()
            }
        }
        if (!acceptDigest(expectedApkSha256, actual)) {
            runCatching { manager.remove(id) }
            return
        }
        if (uri == null) {
            toast(AboutUpdatePageStrings.openInstallerFailed("no-uri"))
            return
        }
        launchInstaller(uri)
    }

    /**
     * 真取消：系统下载器 `remove` 任务、应用内下载让下一块就停，两条路径都真停传输
     *（Dart `_cancelDownload` 等价物）。取消要等下载器确认，所以先把弹窗切成「正在取消」。
     */
    fun cancelDownload() {
        cancelPolling = true
        val active = activeDownload
        if (active != null) {
            runCatching { active.first.remove(active.second) }
        }
        activeDownload = null
        val downloader = inAppDownloader
        if (downloader == null) {
            download = null
        } else {
            download = download?.copy(cancelling = true)
            downloader.cancel()
        }
    }

    /**
     * **应用内下载**：App 自己走 [QingyuHttp.stream] 把 APK 流式写进
     * `cacheDir/update-apk/`，边写边算 SHA-256，完成后过摘要闸门、用 FileProvider
     * 换成 content Uri 拉起安装器。
     *
     * 与 Dart `AppUpdateDownloadController` 行为对齐的部分：进度条在页面里、可取消、
     * 下载完自动拉起安装、摘要不符拒绝安装；主地址**下载失败**（非取消、非摘要不符）时
     * 自动换 [fallbackUrl] 重试一次（Dart 的 `fallbackUrl` 换源，目前只有 GitCode 渠道给
     * GitHub 直连作备用），备用地址同样要过信任根与摘要闸门。
     *
     * 与「系统下载管理器」选项的区别：不落公共 Downloads、不发系统通知、不走系统断点续传，
     * 一条 `useSystemDownloader` 设置决定走本函数还是 [startSystemDownload]。
     *
     * @param url 应用内下载地址（可带镜像外壳）
     * @param expectedApkSha256 发布元数据里的 sha256；null = 没声明（放行，Dart 同口径）
     * @param fallbackUrl 主地址失败后换用的备用地址；null / 与主地址相同 = 不重试
     */
    fun startInAppDownload(url: String?, expectedApkSha256: String?, fallbackUrl: String? = null) {
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isEmpty()) return
        if (!isTrustedApkDownloadUrl(trimmed, mirrorUrlPrefix = resolveMirrorUrlPrefix(settings.mirrorPreset, settings.mirrorUrlPrefix))) {
            // 不在信任根里的地址绝不下：与系统下载器通道的「不信任就不下」同义。
            toast(AboutUpdatePageStrings.downloadUrlUntrusted)
            appendLog("warn", UPDATE_LOG_CATEGORY_DOWNLOAD, UPDATE_LOG_URL_UNTRUSTED)
            return
        }
        val downloader = AndroidApkDownloader(context)
        inAppDownloader = downloader
        download = AboutUpdateDownloadUi(downloadedBytes = 0, totalBytes = null)
        scope.launch {
            // 进度由主线程按帧读下载器的 volatile 快照：IO 线程只写原子字段，
            // 不直接写 Compose 状态（跨线程写快照会丢更新，且状态写入本就该在主线程）。
            val poller = launch {
                while (true) {
                    // `cancelling` 由 [cancelDownload] 置位，轮询只保留它、不覆盖回 false。
                    download = AboutUpdateDownloadUi(
                        downloadedBytes = downloader.receivedBytes,
                        totalBytes = downloader.totalBytes,
                        cancelling = download?.cancelling == true,
                    )
                    delay(PROGRESS_POLL_MS)
                }
            }
            val outcome = withContext(Dispatchers.IO) { downloader.download(trimmed) }
            poller.cancel()
            inAppDownloader = null
            download = null
            when (outcome) {
                is AndroidApkDownloader.Outcome.Cancelled -> {
                    toast(AboutUpdatePageStrings.downloadCancelled)
                }

                is AndroidApkDownloader.Outcome.Failed -> {
                    appendLog("warn", UPDATE_LOG_CATEGORY_DOWNLOAD, UPDATE_LOG_DOWNLOAD_FAILED)
                    val retryUrl = fallbackUrl?.trim()?.takeIf { it.isNotEmpty() && it != trimmed }
                    if (retryUrl != null) {
                        // 换源只试一次：备用地址再失败就按失败提示，不再递归。
                        startInAppDownload(retryUrl, expectedApkSha256, fallbackUrl = null)
                        return@launch
                    }
                    if (outcome.status != null) {
                        toast(AboutUpdatePageStrings.downloadHttpFailed(outcome.status))
                    } else {
                        toast(AboutUpdatePageStrings.downloadInstallError(outcome.detail.orEmpty()))
                    }
                }

                is AndroidApkDownloader.Outcome.Success -> {
                    if (!acceptDigest(expectedApkSha256, outcome.sha256)) {
                        outcome.file.delete()
                        return@launch
                    }
                    val uri = runCatching {
                        FileProvider.getUriForFile(
                            context,
                            AppUpdateDownloadContract.providerAuthority(context.packageName),
                            outcome.file,
                        )
                    }.getOrNull()
                    if (uri == null) {
                        outcome.file.delete()
                        toast(AboutUpdatePageStrings.openInstallerFailed("provider"))
                        appendLog("warn", UPDATE_LOG_CATEGORY_DOWNLOAD, UPDATE_LOG_INSTALLER_FAILED)
                        return@launch
                    }
                    launchInstaller(uri)
                }
            }
        }
    }

    /**
     * **系统下载器**：把官方直连地址交给 `DownloadManager`，下完同样过摘要闸门再装包。
     *
     * 摘要来自发布元数据（镜像渠道拿到的清单已被 `withDigestTrustMark` 剥掉摘要，
     * 那时为 null ⇒ `NOT_DECLARED` 放行，与应用内下载同口径）。早先这里恒传 null，
     * 系统下载的包从不校验（审计 P1-7 的诚实登记，2026-12-02 补上）。
     *
     * @param url 官方直连地址（镜像外壳会被 `isTrustedSystemDownloadUrl` 拒绝）
     * @param expectedApkSha256 发布元数据里的 sha256；null = 没声明（放行）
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
            toast(AboutUpdatePageStrings.systemDownloaderFailed)
            return
        }
        val fileName = AppUpdateDownloadContract.fileName(System.currentTimeMillis())
        val request = DownloadManager.Request(Uri.parse(trimmed)).apply {
            setMimeType(AppUpdateDownloadContract.MIME_APK)
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
        }
        val id = runCatching { manager.enqueue(request) }.getOrNull()
        if (id == null) {
            toast(AboutUpdatePageStrings.systemDownloaderFailed)
            appendLog("warn", UPDATE_LOG_CATEGORY_DOWNLOAD, UPDATE_LOG_DOWNLOAD_ENQUEUE_FAILED)
            return
        }
        toast(AboutUpdatePageStrings.systemDownloaderQueued)
        cancelPolling = false
        activeDownload = manager to id
        scope.launch {
            while (true) {
                if (cancelPolling) {
                    download = null
                    return@launch
                }
                val progress = withContext(Dispatchers.IO) { queryDownload(manager, id) }
                if (progress == null) {
                    download = null
                    break
                }
                download = AboutUpdateDownloadUi(
                    downloadedBytes = progress.downloadedBytes,
                    totalBytes = progress.totalBytes.takeIf { it > 0 },
                )
                if (progress.status == DownloadManager.STATUS_SUCCESSFUL) {
                    download = null
                    finishSystemDownload(manager, id, expectedApkSha256)
                    break
                }
                if (progress.status == DownloadManager.STATUS_FAILED) {
                    download = null
                    toast(AboutUpdatePageStrings.systemDownloaderFailed)
                    appendLog("warn", UPDATE_LOG_CATEGORY_DOWNLOAD, UPDATE_LOG_DOWNLOAD_FAILED)
                    break
                }
                delay(500)
            }
            activeDownload = null
        }
    }

    fun probeMirrors() {
        val release = result?.latestRelease ?: return
        val original = release.downloadUrl ?: return
        probing = true
        scope.launch {
            val candidates = buildMirrorPresetCandidates(settings.mirrorUrlPrefix)
            val collected = LinkedHashMap<MirrorPreset, DownloadProbeResult>()
            for ((preset, prefix) in candidates) {
                val probeUrl = buildDownloadUrl(original, com.mutx163.qingyu.infra.AppUpdateDownloadSource.MIRROR, prefix)
                collected[preset] = withContext(Dispatchers.IO) { probeUrlHead(probeUrl) }
            }
            probeStates = collected
            probing = false
            resolveRecommendedMirrorPreset(collected)?.let { recommended ->
                if (recommended != settings.mirrorPreset) persist(settings.copy(mirrorPreset = recommended))
            }
        }
    }

    // 页内日志查看器优先：从「高级选项 → 打开日志页」进来时，高级选项的状态要留着，
    // 返回时还在原位（Dart 是 push 一层路由，语义一致）。
    if (showLogs) {
        // 页内嵌的日志查看器是同一宿主里的**一层子视图**（不是壳路由）：系统返回键要先退这一层，
        // 不能让它冒泡到壳把整个「版本更新」页 pop 掉——否则就是"多退一层"回到「关于」。
        BackHandler { showLogs = false }
        DiagnosticsLogHost(onBack = { showLogs = false })
    } else if (showAdvanced) {
        // 高级选项同样是本宿主的页内子页（showAdvanced 状态层）：系统返回键只退回版本更新页，
        // 版本更新页再按返回才回关于页（逐层退）。缺了这颗 BackHandler 就会越级退出。
        BackHandler { showAdvanced = false }
        AdvancedOptionsPage(
            onBack = { showAdvanced = false },
            settings = settings,
            result = result,
            probeStates = probeStates,
            probing = probing,
            onPromptEnabledChange = { persist(settings.copy(promptEnabled = it)) },
            onIncludePrereleaseChange = { persist(settings.copy(includePrerelease = it)) },
            onDownloadChannelChange = { persist(settings.copy(downloadChannel = it)) },
            onUseSystemDownloaderChange = { persist(settings.copy(useSystemDownloader = it)) },
            onMirrorPresetChange = { persist(settings.copy(mirrorPreset = it)) },
            onProbeMirrors = { probeMirrors() },
            // 自定义镜像地址：归一化后写设置（Dart `_editMirrorUrlPrefix`，:2259-2288）。
            onMirrorPrefixSubmit = { raw ->
                val normalized = normalizeMirrorUrlPrefix(raw)
                if (raw.isNotEmpty() && normalized == null) {
                    // 渲染层已经拦过一次；这里兜住「万一」——不写非法值。
                    toast(AboutUpdatePageStrings.mirrorPrefixInvalid)
                } else {
                    persist(settings.copy(mirrorUrlPrefix = normalized ?: ""))
                    toast(AboutUpdatePageStrings.mirrorSaved)
                }
            },
            // 「打开日志页」：Dart 是真 push 日志查看器（about_screen.dart:1246）。
            // 壳给了出口就走壳（h.log，与其它入口同一个实例栈），没给就页内嵌同一个真宿主。
            onOpenDiagnostics = {
                val openPage = onOpenPage
                if (openPage != null) openPage("h.log") else showLogs = true
            },
        )
    } else {
        AboutUpdatePage(
            onBack = onBack,
            packageInfoAvailable = packageInfo != null,
            checking = checking,
            result = result,
            settings = settings,
            appName = packageInfo?.appName.orEmpty(),
            download = download,
            onRefresh = { runCheck() },
            onOpenAdvancedOptions = { showAdvanced = true },
            onOpenUrl = { openUrl(it) },
            // 两条路径分别接：应用内（App 自己流式下载 + FileProvider 装包）/
            // 系统下载管理器（DownloadManager）。见两个 start* 的 KDoc。
            // 绝不丢弃 expectedApkSha256：Dart 那条「摘要不符就拒绝安装」的判据必须跟着搬过来。
            onInAppDownload = { url, expectedApkSha256, fallbackUrl ->
                startInAppDownload(url, expectedApkSha256, fallbackUrl)
            },
            onSystemDownload = { url, expectedApkSha256 -> startSystemDownload(url, expectedApkSha256) },
            onSystemDownloadUnavailable = { toast(AboutUpdatePageStrings.systemDownloaderFailed) },
            onCancelDownload = { cancelDownload() },
        )
    }
}

/**
 * 首页顶栏「待更新」状态（发布版 `_scheduleUpdateCheckIfNeeded` / `_runUpdateCheck`，
 * `lib/screens/timetable_screen.dart:7467-7517`；调度在
 * `timetable_update_download_part.dart:36-50`）。
 *
 * 只做三件事：
 * 1. **查一次**：进首页时按存档的「检测测试版」开关拉一次清单（与版本更新页同一条
 *    三路竞速链路：[checkForUpdatesAcrossManifestSources] + [parseGithubResponses] /
 *    [parseGitCodeReleasesResponse] / [parseReleasesPageHtml]，没有第二套检查逻辑），
 *    并按当前安装版本判定有没有新版；
 * 2. **登记**：结果写 [AppUpdateDotShare]（跨页面共享的「有更新」登记，未查过读
 *    false）。首页三处提示都读它：「更多」按钮红点、八宫格「更新」瓷贴角标、
 *    列表档「更新」行提示；
 * 3. **调试构建**：与发布版一致——`!kReleaseMode` 直接把「有更新」置真
 *    （`timetable_screen.dart:7467-7475`），开发包不必真发一版就能验红点/角标；
 *    正式包走真检查，检查失败静默（不打扰用户，版本页自己有失败态）。
 *
 * @param enabled `false` = 完全不查（外观编辑页的缩尺预览：[TimetableHost] 传
 *   `!previewMode`）。
 */
@Composable
fun rememberHomeUpdateAvailability(enabled: Boolean = true): Boolean {
    val context = LocalContext.current
    val store = remember(context) { TimetableStore(PrefsKeyValueStore(context)) }
    // 与版本更新页同一份读侧口径（`appUpdateIncludePrerelease` 等 7 键）；首页只读一次。
    val updateSettings = remember { AppUpdateSettings.fromJson(store.loadSettingsJson()) }
    val packageInfo = remember(context) { readHostPackageInfo(context) }
    var hasUpdate by remember { mutableStateOf(AppUpdateDotShare.hasUpdate) }

    LaunchedEffect(enabled, updateSettings.includePrerelease, packageInfo?.version) {
        if (!enabled) return@LaunchedEffect
        if (!isDebuggableBuild(context)) {
            val info = packageInfo
            val latest = if (info == null) {
                false
            } else {
                // 与版本更新页同一条竞速链路（渠道取同一份设置），首页红点不再单独写一套。
                // R-3 同口径：任何异常都只当「这次没查到」，不许把 LaunchedEffect 炸掉
                //（首页红点是旁路功能，失败静默，不打扰用户）。
                val check = runCatching {
                    checkForUpdatesAcrossManifestSources(
                        currentVersion = info.version,
                        channel = updateSettings.downloadChannel,
                        includePrerelease = updateSettings.includePrerelease,
                    )
                }.getOrNull()
                check?.hasUpdate == true
            }
            AppUpdateDotShare.publish(latest)
            hasUpdate = latest
        } else {
            // 发布版同口径：非 release 构建把「有更新」当作真，供人工验红点/角标。
            AppUpdateDotShare.publish(true)
            hasUpdate = true
        }
    }
    return hasUpdate
}

/**
 * 调试/性能包判据（发布版 `!kReleaseMode` 的等价物）：debuggable 包 = 调试/性能包。
 *
 * 用运行时 `ApplicationInfo.FLAG_DEBUGGABLE` 而不是 `BuildConfig.DEBUG`：`BuildConfig`
 * 是 AGP 生成的变体类，composeP1 的免 Gradle 类型检查通道（`scripts/typecheck-compose.ps1`）
 * 看不到它，会把新引用记成 unresolved（假错，还得往基线里加行——纪律不许）。
 */
private fun isDebuggableBuild(context: Context): Boolean =
    (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

/**
 * 更新链路落盘用的分类与消息（Dart `home_update_check_failed` 等事件的等价物）。
 *
 * 消息正文（中文）集中登记在 `com.mutx163.qingyu.DiagnosticLogMessages`：这些字串只进
 * logcat 与本地诊断日志、不上屏，属于「内部日志」而不是界面文案；放在渲染层源集里
 * 会被 i18n 棘轮当作待翻译的中文字面量计入（2026-10-29 质量审核发现并搬走）。
 */
private const val UPDATE_LOG_CATEGORY_CHECK = "update_check"
private const val UPDATE_LOG_CATEGORY_DOWNLOAD = "update_download"
private const val UPDATE_LOG_CHECK_FAILED = DiagnosticLogMessages.LOG_UPDATE_CHECK_FAILED
private const val UPDATE_LOG_DOWNLOAD_ENQUEUE_FAILED = DiagnosticLogMessages.LOG_UPDATE_DOWNLOAD_ENQUEUE_FAILED
private const val UPDATE_LOG_DOWNLOAD_FAILED = DiagnosticLogMessages.LOG_UPDATE_DOWNLOAD_FAILED
private const val UPDATE_LOG_HASH_MISMATCH = DiagnosticLogMessages.LOG_UPDATE_HASH_MISMATCH
private const val UPDATE_LOG_SHA_UNVERIFIED = DiagnosticLogMessages.LOG_UPDATE_SHA_UNVERIFIED
private const val UPDATE_LOG_INSTALLER_FAILED = DiagnosticLogMessages.LOG_UPDATE_INSTALLER_FAILED
private const val UPDATE_LOG_URL_UNTRUSTED = DiagnosticLogMessages.LOG_UPDATE_URL_UNTRUSTED

private data class HostPackageInfo(val appName: String, val version: String)

private fun readHostPackageInfo(context: Context): HostPackageInfo? = runCatching {
    @Suppress("DEPRECATION")
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    val name = context.applicationInfo.loadLabel(context.packageManager).toString()
    val version = info.versionName.orEmpty()
    HostPackageInfo(appName = name, version = version)
}.getOrNull()

/**
 * 三路清单竞速（发布版 `app_update_service.dart:256-307` 的 `raceFutures` + `:396-434`
 * 的摘要回填）。
 *
 * ## 为什么必须三路
 *
 * 2026-11-10 联网审计：此前只接了 GitHub API 一条（4s 连接 / 6s 读超时），国内网络下
 * `api.github.com` 常被丢包 ⇒ 「检查更新」基本必挂。发布版是 **GitHub API + Release 页 HTML
 * + GitCode API** 三路并行，谁先拿到可用版本用谁；渠道只决定顺序（见
 * [appUpdateManifestCandidates]），**不裁源**。
 *
 * ## 2026-11-14：竞速交给统一入口（用户拍板「全部网络请求改走 OkHttp」）
 *
 * 竞速由 `QingyuHttp.firstSuccess(..., lingerMs = DIGEST_BACKFILL_WINDOW_MS)` 完成：
 * 赢家一出现就返回，但**保留一个窗口**让跑完的兄弟路把结果收进 `successes`（按到达顺序），
 * 窗口到点再取消未完成的。原来手写的线程池内核（`UpdateManifestRace.kt`）连同它的单测
 * 一并删除——它的语义已被地基完整覆盖，留着就是「生产代码零调用、却有一组断言守着」的死代码。
 *
 * ## 摘要回填
 *
 * Release 页 HTML 赢家没有 asset 级摘要；兄弟路若在窗口内到达且**同版本 + 直连渠道**，
 * 就把它的 SHA 补上（安装闸门据此决定「直接装」还是「引导去 Release 页」）。
 * 窗口宽度由宿主用 [DIGEST_BACKFILL_WINDOW_MS] 定，地基只认参数、不写死数字。
 */
private suspend fun checkForUpdatesAcrossManifestSources(
    currentVersion: String,
    channel: AppUpdateDownloadChannel,
    includePrerelease: Boolean,
): AppUpdateCheckResult? = withContext(Dispatchers.IO) {
    // 信任根兜底：清单只认官方直连（镜像候选永远不该出现在这条链里）。
    val candidates = appUpdateManifestCandidates(channel).filter { candidate ->
        isTrustedManifestUrl(candidate.url)
    }
    if (candidates.isEmpty()) return@withContext null
    val byUrl = candidates.associateBy { it.url }
    val raced = QingyuHttp.firstSuccess(
        specs = candidates.map { candidate -> candidate.toManifestSpec() },
        lingerMs = DIGEST_BACKFILL_WINDOW_MS,
    )
    val winner = raced.winner
        ?.takeIf { it.isSuccess }
        ?.let { result ->
            byUrl[result.url]?.let { candidate ->
                parseCandidate(candidate, currentVersion, result.body.orEmpty(), includePrerelease)
            }
        }
        ?: return@withContext null
    // 兄弟路（含赢家，按到达顺序）：窗口内到达的成功结果解析后交给摘要回填。
    // 超限（failure=too_large）与非 2xx 的路不在这里——它们没有可用正文。
    val successes = LinkedHashMap<AppUpdateManifestCandidate, AppUpdateCheckResult>()
    raced.successes.forEach { success ->
        if (!success.result.isSuccess) return@forEach
        val candidate = byUrl[success.result.url] ?: return@forEach
        parseCandidate(candidate, currentVersion, success.result.body.orEmpty(), includePrerelease)
            ?.let { parsed -> successes[candidate] = parsed }
    }
    mergeDigestFromSiblings(winner, successes)
}

/**
 * 胜者没有摘要时，从窗口内到达的兄弟路回填（同版本 + 直连渠道才有资格）。
 *
 * 窗口本身由 `QingyuHttp.firstSuccess` 的 `lingerMs` 控制，这里只做纯查表——不再有
 * 120ms 轮询与 `withTimeoutOrNull`：**等待发生在竞速里，不在这里**。
 */
private fun mergeDigestFromSiblings(
    winner: AppUpdateCheckResult,
    successes: Map<*, AppUpdateCheckResult>,
): AppUpdateCheckResult {
    val release = winner.latestRelease ?: return winner
    if (release.expectedApkSha256 != null) return winner
    val sibling = successes.values.firstNotNullOfOrNull { other ->
        other.latestRelease?.takeIf {
            it.version == release.version &&
                it.digestFromDirectChannel &&
                it.expectedApkSha256 != null
        }
    } ?: return winner
    return buildCheckResult(
        currentVersion = winner.currentVersion,
        release = release.copy(
            expectedApkSha256 = sibling.expectedApkSha256,
            digestFromDirectChannel = true,
        ),
    )
}

/** 一条清单候选 → 统一入口的请求参数（超时 / UA / Accept / 体积上限与迁移前逐项一致）。 */
private fun AppUpdateManifestCandidate.toManifestSpec(): QingyuHttp.HttpCallSpec =
    QingyuHttp.HttpCallSpec(
        url = url,
        headers = mapOf(
            "User-Agent" to ABOUT_UPDATE_USER_AGENT,
            "Accept" to when (source) {
                AppUpdateManifestSource.GITHUB_API -> "application/vnd.github+json"
                AppUpdateManifestSource.GITCODE_API -> "application/json"
                AppUpdateManifestSource.RELEASES_PAGE_HTML -> "text/html"
            },
        ),
        connectTimeoutMs = MANIFEST_CONNECT_TIMEOUT_MS,
        readTimeoutMs = MANIFEST_READ_TIMEOUT_MS,
        // 体积上限交给地基做有界读：超限那一路落 failure=too_large，兄弟路照常竞速。
        maxBytes = MANIFEST_MAX_BYTES,
    )

/** 解析一路清单：没有发布版本（`hasRelease == false`）不算赢家。 */
private fun parseCandidate(
    candidate: AppUpdateManifestCandidate,
    currentVersion: String,
    body: String,
    includePrerelease: Boolean,
): AppUpdateCheckResult? =
    parseManifestBody(candidate, currentVersion, body, includePrerelease)
        ?.takeIf { it.hasRelease }

/**
 * 清单响应体上限（2MB）。
 *
 * 三条来源的正文都在几十 KB 量级；2MB 是「够宽松、又能挡住异常大响应」的折中值。
 * 2026-11-14 起这个上限**交给统一入口做有界读**（`HttpCallSpec.maxBytes`）：超限那一路
 * 落 `failure=too_large`、按该路失败让兄弟接手，绝不 partial 解析——半截 JSON/HTML 解析
 * 出来的版本号与摘要都不可信。宿主里不再有手写流式计数与 `Content-Length` 预检。
 */
private const val MANIFEST_MAX_BYTES: Long = 2L * 1024L * 1024L

/** 清单竞速的逐请求超时（迁移前就是 4s 连接 / 6s 读，不改）。 */
private const val MANIFEST_CONNECT_TIMEOUT_MS: Long = 4_000L
private const val MANIFEST_READ_TIMEOUT_MS: Long = 6_000L

/**
 * 摘要回填窗口：赢家出现后，兄弟路还能在这个窗口内把结果补进来（发布版同值 1600ms）。
 *
 * 这个数**只属于宿主**：地基 `firstSuccess` 的 `lingerMs` 默认 0、不许写死数字，
 * 窗口宽度由调用点显式传（守卫按「两边引用同一个常量名」钉）。
 */
private const val DIGEST_BACKFILL_WINDOW_MS: Long = 1600L

/** 应用内下载的进度读数间隔（弹窗里的小数百分比不需要更密）。 */
private const val PROGRESS_POLL_MS: Long = 200L

/** 按来源分派到对应的纯解析核；解析不出来返回 null（该路让位给兄弟策略）。 */
private fun parseManifestBody(
    candidate: AppUpdateManifestCandidate,
    currentVersion: String,
    body: String,
    includePrerelease: Boolean,
): AppUpdateCheckResult? = when (candidate.source) {
    AppUpdateManifestSource.GITHUB_API ->
        parseGithubResponses(currentVersion, body, includePrerelease)

    AppUpdateManifestSource.GITCODE_API ->
        when (val outcome = parseGitCodeReleasesResponse(currentVersion, body, includePrerelease)) {
            is AppUpdateCheckOutcome.Success -> outcome.result
            AppUpdateCheckOutcome.Malformed -> null
        }

    AppUpdateManifestSource.RELEASES_PAGE_HTML ->
        when (val outcome = parseReleasesPageHtml(currentVersion, body, includePrerelease)) {
            is AppUpdateCheckOutcome.Success -> outcome.result
            AppUpdateCheckOutcome.Malformed -> null
        }
}

/** 摘要回填轮询间隔（发布版 `_mergeDigestFromOtherStrategies` 同值）。 */
private const val DIGEST_BACKFILL_POLL_MS = 120L

/** 摘要回填最多等多久（发布版同值；超过就按「无摘要」交出，安装闸门照常拒装）。 */
private const val DIGEST_BACKFILL_DEADLINE_MS = 1600L

/** 解析检查结果：Malformed → null（检查失败）。 */
private fun parseGithubResponses(
    currentVersion: String,
    jsonText: String?,
    includePrerelease: Boolean,
): AppUpdateCheckResult? = when (
    val outcome = parseGithubReleasesResponse(currentVersion, jsonText, includePrerelease)
) {
    is AppUpdateCheckOutcome.Success -> outcome.result
    AppUpdateCheckOutcome.Malformed -> null
}

private data class DownloadProgressSnapshot(
    val status: Int,
    val downloadedBytes: Long,
    val totalBytes: Long,
)

private fun queryDownload(manager: DownloadManager, id: Long): DownloadProgressSnapshot? {
    val cursor = runCatching { manager.query(DownloadManager.Query().setFilterById(id)) }.getOrNull() ?: return null
    cursor.use {
        if (!it.moveToFirst()) return null
        val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
        val downloaded = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
        val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
        return DownloadProgressSnapshot(status, downloaded, total)
    }
}

/**
 * HEAD 请求测速：2xx/3xx 视为成功，记录耗时。
 *
 * 2026-11-14 起走统一入口 [QingyuHttp]（不再自带 `HttpURLConnection`）：失败四类
 * 与耗时都由地基写进 `AppLogStore` 的 `category=network`，诊断页可筛。
 */
private fun probeUrlHead(url: String): DownloadProbeResult = runCatching {
    val result = QingyuHttp.getText(
        QingyuHttp.HttpCallSpec(
            url = url,
            method = "HEAD",
            headers = mapOf("User-Agent" to ABOUT_UPDATE_USER_AGENT),
            connectTimeoutMs = PROBE_TIMEOUT_MS,
            readTimeoutMs = PROBE_TIMEOUT_MS,
        ),
    )
    val code = result.status
    if (code == null) {
        // 传输层失败（DNS / 超时 / TLS）：message 带上失败档位与错误类，别只留一句「失败」。
        DownloadProbeResult(
            isSuccess = false,
            elapsedMillis = result.elapsedMs,
            message = listOfNotNull(result.failure, result.errorClass).joinToString(":"),
        )
    } else {
        DownloadProbeResult(
            isSuccess = code in 200..399,
            elapsedMillis = result.elapsedMs,
            statusCode = code,
        )
    }
}.getOrElse {
    DownloadProbeResult(
        isSuccess = false,
        elapsedMillis = 0L,
        message = it.message,
    )
}

/** 测速的超时（旧实现在 `connectTimeout` / `readTimeout` 上都写 4000，迁移不改）。 */
private const val PROBE_TIMEOUT_MS: Long = 4000L

/** 更新检查的 UA（GitHub / GitCode 都要求可识别来源）。 */
private const val ABOUT_UPDATE_USER_AGENT: String = "mikcb-android"