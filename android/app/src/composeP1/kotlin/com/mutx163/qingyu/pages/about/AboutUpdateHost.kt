package com.mutx163.qingyu.pages.about

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import com.mutx163.qingyu.infra.isTrustedManifestUrl
import com.mutx163.qingyu.infra.recordingEnabledFromPrefs
import com.mutx163.qingyu.pages.LocalNestedBackStacks
import com.mutx163.qingyu.pages.LocalShellNavEffects
import com.mutx163.qingyu.pages.LocalShellSwipeDismiss
import com.mutx163.qingyu.pages.LocalShellTransition
import com.mutx163.qingyu.pages.effectsForDisplay
import com.mutx163.qingyu.pages.settings.SettingsStringsExt2
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import com.mutx163.qingyu.platform.QingyuHttp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf

private object UpdateOverview : NavKey
private object UpdateOptions : NavKey
private object UpdateLogs : NavKey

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
 * 下载执行本身已抽到 [UpdateDownloadHandle]（首页更新弹窗共用同一份实现）：
 *
 * - **应用内下载**：App 自己走 [QingyuHttp.stream] 流式下载到 `cacheDir/update-apk/`，
 *   边写边算 SHA-256，过摘要闸门后用 FileProvider 换 content Uri 拉起系统安装器。
 *   进度只在页面弹窗，不发系统通知。
 * - **系统下载管理器**：官方直连地址交给 `DownloadManager`，落公共 Downloads、走系统通知，
 *   完成后同样校验摘要再装包。
 *
 * 本文件只把页面设置、Snackbar 与日志开关接给 [UpdateDownloadHandle]。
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
    var packageInfo by remember(context) { mutableStateOf(readHostPackageInfo(context)) }
    val updateListState = rememberLazyListState()

    var settings by remember { mutableStateOf(AppUpdateSettings.fromJson(store.loadSettingsJson())) }
    var result by remember { mutableStateOf<AppUpdateCheckResult?>(null) }
    var checking by remember { mutableStateOf(packageInfo != null) }
    var checkJob by remember { mutableStateOf<Job?>(null) }
    val backStack = remember { navBackStackOf(UpdateOverview) }
    var probing by remember { mutableStateOf(false) }
    var probeStates by remember { mutableStateOf<Map<MirrorPreset, DownloadProbeResult>>(emptyMap()) }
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
        val info = packageInfo ?: readHostPackageInfo(context) ?: return
        packageInfo = info
        checkJob?.cancel()
        checking = true
        checkJob = scope.launch {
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
                // 离页或新请求取代旧请求时，取消不能写入失败状态。
                throw cancelled
            } catch (error: Throwable) {
                result = null
                appendLog("warn", UPDATE_LOG_CATEGORY_CHECK, UPDATE_LOG_CHECK_FAILED)
                appendLog("warn", UPDATE_LOG_CATEGORY_CHECK, error.message ?: error.javaClass.simpleName)
            } finally {
                if (isActive) checking = false
            }
        }
    }

    LaunchedEffect(settings.includePrerelease) {
        if (packageInfo != null) runCheck()
    }

    fun toast(msg: String) = appSnackbar.show(msg)

    // 下载执行与首页更新弹窗共用同一份（见 [UpdateDownloadHandle] KDoc）：
    // 这里只负责把页面级设置与提示出口接进去。
    val downloadHandle = remember(context, scope) {
        UpdateDownloadHandle(
            context = context,
            scope = scope,
            settingsProvider = { settings },
            appendLog = { level, category, message -> appendLog(level, category, message) },
            toast = { msg -> toast(msg) },
        )
    }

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

    // 检查、下载和列表位置留在导航外，打开高级选项或日志不会中断更新。
    val swipeDismiss = LocalShellSwipeDismiss.current
    val shellTransition = LocalShellTransition.current
    val transition = remember(shellTransition) { shellTransition.forNestedDisplay() }
    LocalNestedBackStacks.current?.let { stacks ->
        val host = checkNotNull(LocalNavTransitionScope.current.entryKey)
        DisposableEffect(stacks, host, backStack) {
            stacks[host] = backStack
            onDispose { stacks.remove(host) }
        }
    }
    val top = backStack.last()
    NavDisplay(
        backStack = backStack,
        onBack = {
            if (top != UpdateOverview && backStack.last() == top) backStack.removeLastOrNull()
        },
        modifier = Modifier.fillMaxSize(),
        transition = transition,
        effects = transition.effectsForDisplay(LocalShellNavEffects.current),
    ) {
        entry<UpdateOverview> {
            transition.BindTop(backStack)
            AboutUpdatePage(
                onBack = { if (backStack.last() == UpdateOverview) onBack() },
                packageInfoAvailable = packageInfo != null,
                checking = checking,
                result = result,
                settings = settings,
                appName = packageInfo?.appName.orEmpty(),
                download = downloadHandle.ui,
                listState = updateListState,
                onRefresh = {
                    updateListState.requestScrollToItem(0)
                    runCheck()
                },
                onOpenAdvancedOptions = {
                    if (backStack.last() == UpdateOverview) backStack.add(UpdateOptions)
                },
                onOpenUrl = { openUrl(it) },
                // 两条路径分别接：应用内（App 自己流式下载 + FileProvider 装包）/
                // 系统下载管理器（DownloadManager）。见两个 start* 的 KDoc。
                // 绝不丢弃 expectedApkSha256：Dart 那条「摘要不符就拒绝安装」的判据必须跟着搬过来。
                onInAppDownload = { url, expectedApkSha256, fallbackUrl ->
                    downloadHandle.startInAppDownload(url, expectedApkSha256, fallbackUrl)
                },
                onSystemDownload = { url, expectedApkSha256 ->
                    downloadHandle.startSystemDownload(url, expectedApkSha256)
                },
                onSystemDownloadUnavailable = { toast(AboutUpdatePageStrings.systemDownloaderFailed) },
                onCancelDownload = { downloadHandle.cancel() },
            )
        }
        entry<UpdateOptions>(swipeDismiss = swipeDismiss) {
            transition.BindTop(backStack)
            AdvancedOptionsPage(
                onBack = {
                    if (backStack.last() == UpdateOptions) backStack.removeLastOrNull()
                },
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
                onMirrorPrefixSubmit = submit@{ raw ->
                    val normalized = normalizeMirrorUrlPrefix(raw)
                    if (raw.isNotEmpty() && normalized == null) {
                        toast(AboutUpdatePageStrings.mirrorPrefixInvalid)
                        return@submit
                    }
                    persist(settings.copy(mirrorUrlPrefix = normalized ?: ""))
                    toast(AboutUpdatePageStrings.mirrorSaved)
                },
                onOpenDiagnostics = {
                    if (backStack.last() == UpdateOptions) {
                        onOpenPage?.invoke("h.log") ?: backStack.add(UpdateLogs)
                    }
                },
            )
        }
        entry<UpdateLogs>(swipeDismiss = swipeDismiss) {
            transition.BindTop(backStack)
            DiagnosticsLogHost(onBack = {
                if (backStack.last() == UpdateLogs) backStack.removeLastOrNull()
            })
        }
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
 *    正式包走真检查，检查失败静默（不打扰用户，版本页自己有失败态）；
 * 4. **交给弹窗**：同一份 [AppUpdateCheckResult] 通过 [HomeUpdateState] 返回给
 *    [HomeUpdatePromptHost]，不重复发网络请求。
 *
 * @param enabled `false` = 完全不查（外观编辑页的缩尺预览：[TimetableHost] 传
 *   `!previewMode`）。
 */
@Composable
fun rememberHomeUpdateAvailability(enabled: Boolean = true): HomeUpdateState {
    val context = LocalContext.current
    val store = remember(context) { TimetableStore(PrefsKeyValueStore(context)) }
    // 与版本更新页同一份读侧口径（`appUpdateIncludePrerelease` 等 7 键）；首页只读一次。
    val updateSettings = remember { AppUpdateSettings.fromJson(store.loadSettingsJson()) }
    val packageInfo = remember(context) { readHostPackageInfo(context) }
    var hasUpdate by remember { mutableStateOf(AppUpdateDotShare.hasUpdate) }
    var latestResult by remember { mutableStateOf<AppUpdateCheckResult?>(null) }

    LaunchedEffect(enabled, updateSettings.includePrerelease, packageInfo?.version) {
        if (!enabled) return@LaunchedEffect
        if (!isDebuggableBuild(context)) {
            val info = packageInfo
            val check = if (info == null) {
                null
            } else {
                // 与版本更新页同一条竞速链路（渠道取同一份设置），首页红点不再单独写一套。
                // R-3 同口径：任何异常都只当「这次没查到」，不许把 LaunchedEffect 炸掉
                //（首页红点是旁路功能，失败静默，不打扰用户）。
                runCatching {
                    checkForUpdatesAcrossManifestSources(
                        currentVersion = info.version,
                        channel = updateSettings.downloadChannel,
                        includePrerelease = updateSettings.includePrerelease,
                    )
                }.getOrNull()
            }
            latestResult = check
            val latest = check?.hasUpdate == true
            AppUpdateDotShare.publish(latest)
            hasUpdate = latest
        } else {
            // 发布版同口径：非 release 构建把「有更新」当作真，供人工验红点/角标。
            // 调试包没有真实 release 信息，所以不弹首页更新弹窗。
            latestResult = null
            AppUpdateDotShare.publish(true)
            hasUpdate = true
        }
    }
    return HomeUpdateState(hasUpdate = hasUpdate, result = latestResult)
}

/** 首页更新检查结果：红点只读 [hasUpdate]，弹窗还需要 [result] 里的 release。 */
data class HomeUpdateState(
    val hasUpdate: Boolean,
    val result: AppUpdateCheckResult?,
)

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
private const val UPDATE_LOG_CHECK_FAILED = DiagnosticLogMessages.LOG_UPDATE_CHECK_FAILED

internal data class HostPackageInfo(val appName: String, val version: String)

internal fun readHostPackageInfo(context: Context): HostPackageInfo? = runCatching {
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
internal suspend fun checkForUpdatesAcrossManifestSources(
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

/**
 * HEAD 请求测速：2xx/3xx 视为成功，记录耗时。
 *
 * 2026-11-14 起走统一入口 [QingyuHttp]（不再自带 `HttpURLConnection`）：失败四类
 * 与耗时都由地基写进 `AppLogStore` 的 `category=network`，诊断页可筛。
 */
internal fun probeUrlHead(url: String): DownloadProbeResult = runCatching {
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
