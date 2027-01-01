package com.mutx163.qingyu.pages.import.warehouse

import com.mutx163.qingyu.platform.readWarehouseFetchOptions

import android.os.Build
import com.mutx163.qingyu.components.LocalAppSnackbar
import top.yukonga.miuix.kmp.glass.GlassDialog
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.BuildConfig
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuCardDefaults
import com.mutx163.qingyu.components.QingyuPageCardMargin
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageScaffold
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.pages.import.ImportConfirmation
import com.mutx163.qingyu.pages.import.ImportReviewConfirmation
import com.mutx163.qingyu.pages.import.ImportReviewDraft
import com.mutx163.qingyu.pages.import.ImportReviewMode
import com.mutx163.qingyu.pages.import.ImportReviewPage
import com.mutx163.qingyu.core.TimetableProfileDraft
import com.mutx163.qingyu.pages.import.ImportFlowModel
import com.mutx163.qingyu.pages.ai.AiStrings
import com.mutx163.qingyu.pages.import.ImportRandomColorStore
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeServiceMessages
import com.mutx163.qingyu.platform.KeystoreSecretCipher
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import com.mutx163.qingyu.transfer.MAX_ALLOWED_SEMESTER_WEEK_COUNT
import com.mutx163.qingyu.transfer.SchoolCourseApply
import com.mutx163.qingyu.transfer.SchoolCourseUpdate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.IOException
import java.time.LocalDateTime
import java.util.UUID

/**
 * `g2.webLogin` 的**真宿主**（F28，补派工大表 I2 的最后一段壳侧缺口）。
 *
 * ## 之前为什么是空态
 *
 * 不是「没有学校数据」：学校清单（`index/root_index.yaml`）与适配器（`resources/<学校>/adapters.yaml`）
 * 早就由 [WarehouseRepositoryService] 真网络拉取，`g2.warehouseImport` / `g2.schoolAdapters` /
 * `g2.adapterDetail` 也已接上真宿主。**只有 `g2.webLogin` 这一条**还挂在
 * `ShellWarehouseEmptyPage` 上（壳里没接），所以用户永远看到「未找到有效的教务登录地址」。
 * 本文件把这条链路补齐，壳侧只需一行分支（见 `WIRING-NOTE.md` 与认领文件）。
 *
 * ## 这一页现在做什么
 *
 * | 步骤 | 落点 |
 * |---|---|
 * | 取当前学校 + 适配器 | [WarehouseShellState]（选校页/适配器页已写入） |
 * | 解析登录地址 | [resolveWarehouseWebLoginTarget]：自定义覆盖 > 仓库 `import_url` |
 * | 真 WebView | [WarehouseWebLoginPage] → [WarehouseWebViewHost] |
 * | 加载进度 / 错误上屏 | [WarehouseWebLoginWebState]（错误文案优先取 ARB） |
 * | 「执行导入脚本」 | 拉脚本（[WarehouseRepositoryService.loadAdapterScript]，含 SHA-256 校验）→ 包桥接垫片 → 注入 |
 * | 脚本回传 `courses` | [ImportReviewPage] 核对原始周次、校历与作息，确认后由 [ImportConfirmation] 一次写入 |
 * | 网页 `toast` / `error` | 轻提示显示脚本原文（error 缺省兜底固定文案） |
 * | 网页 `confirm` / `prompt` / 单选 | [WarehouseBridgeDialogHost] 原生弹层（F32 收口），回传契约见模型层文件头 |
 * | 网页 `saveCourseConfig` | 确认表单后暂存本轮校历，回复脚本并继续收课 |
 * | 网页 `savePresetTimeSlots` | 载荷是节次数组、无界面可弹：直接走写链路（[WarehousePresetTimeSlotsWriteBack]）→ 落盘成功 `true` / 失败 `false` |
 * | 桥接消息 | 已由页面过了 §6.2 门禁；这里按类型分发 |
 *
 * ## 诚实边界（别删）
 *
 * 1. 网页和回放都走综合核对，缺少日期才补选。更新检查仍走逐条差异确认。
 * 2. **`savePresetTimeSlots` 没有界面，但它不是「用户输入」型交互**：脚本的语义就是
 *    「存这套全局作息」，直接落盘并套用（解析 → 校验 → 仓储 createTimeScheme/updateTimeScheme
 *    + applyTimeScheme）；写链路失败回 `false` 并提示，不静默、也不画一个什么都不存的确认框。
 * 3. CQCST 会话探针仅影响前台提示，录制和回放沿用原流程。
 * 4. **宏录制已接（P1）**：手动开关 / 首次导入自动录制 / 成功后询问保存，存储与
 *    Dart 同键共读；**回放（快捷导入）仍未移植**，保存的宏本期只落盘不回放（P2）。
 * 5. 真机未验：仓库能不能拉到脚本、教务站能不能登录并通过脚本抓课，只有用户真机可见。
 */

/**
 * 录制完成后的保存询问载荷：转出的步骤 + 来自哪个入口（自动完成 / 手动停止）。
 * 正文文案与 successfulImportCount 都按它区分（Dart widget.autoRecord 同语义）。
 */
private class WarehouseMacroSavePrompt(
    val steps: List<WarehouseMacroStep>,
    val autoRecord: Boolean,
)

private const val LOG_TAG = "WarehouseWebLogin"

/**
 * 一次「执行导入脚本」的预算（毫秒）：**只累计没有用户交互的时间**。
 *
 * 原来是 `30_000` 且自述「逐字对齐 Dart `_importTimeout = Duration(seconds: 30)`」。改成 60 秒
 * 是因为那个 30 秒把**用户读弹窗的时间**也算进了预算：弹窗挂着时超时照跑，到点还会把用户
 * 正在看的对话框按「取消」掐掉——用户看到对话框自己消失，脚本拿到一个他从没给过的回答。
 *
 * 新模型见 [WarehouseExecutionTimerPolicy] 文件头：预算挂在「没有用户交互」的时间上，
 * 暂停期间不走表。60 秒仍是硬上限（网页真挂死时必须有反馈），只是不再替用户读弹窗。
 */
private const val SCRIPT_EXECUTION_TIMEOUT_MS = 60_000L

/** 执行预算的轮询间隔：每拍问一次 [WarehouseExecutionTimerPolicy.shouldFire]。 */
private const val EXECUTION_TIMER_POLL_INTERVAL_MS = 250L

/**
 * 预算只剩这么多时把状态行换成「网络较慢」那句（`executeStageSlowNetwork`）。
 *
 * 为什么要有它：60 秒里前 50 秒用户看到的一直是「正在抓取课表」，到 50 秒换成
 * 「网络较慢时会久一些，请再等一下」——让他知道是慢、不是卡住，而不是等到超时才说。
 */
private const val EXECUTION_SLOW_NETWORK_REMAINING_MS = 10_000L

private data class WarehouseCoursesImportSession(
    val draft: ImportReviewDraft,
    val randomColorsEnabled: Boolean,
    val receivedCount: Int,
    val droppedCount: Int,
    val weeksTrimmedCount: Int,
)

/**
 * @param state 选校/适配器暂存（壳里 `remember { WarehouseShellState() }`）
 * @param prefs 自定义登录地址（键名与 Dart 逐字一致）
 * @param repository 脚本抓回的课表写到哪；**壳必须传 `wiring.timetable`**。
 *   为 null 时用户会看到「不可用」提示（不要拿假成功糊弄）。
 * @param onOpenPage 壳的导航入口；没有选中适配器时退回选校页
 */
@Composable
fun WarehouseWebLoginHost(
    state: WarehouseShellState,
    prefs: WarehouseImportPrefs,
    onBack: () -> Unit,
    /** 导入真的落盘成功后的出口；默认退一层（壳可接到「回栈底」实现自动回首页）。 */
    onImported: () -> Unit = onBack,
    onOpenPage: (String) -> Unit,
    repository: TimetableRepository? = null,
    fetch: WarehouseFetch,
    courseChecks: WarehouseChecks? = null,
    targetId: String? = null,
    newProfile: TimetableProfileDraft? = null,
    providedConfirmation: ImportConfirmation? = null,
    onConfirmationCancelled: (() -> Unit)? = null,
    aiSessionId: String? = null,
    aiControlProfileId: String? = null,
    aiAuthorize: (() -> com.mutx163.qingyu.pages.ai.AiOperationResult.Failed?)? = null,
    debugScript: String? = null,
    aiRecordCommitted: ((com.mutx163.qingyu.pages.ai.AiOperationResult.Completed) -> Unit)? = null,
    aiAuthorizeSharedWrite: (() -> com.mutx163.qingyu.pages.ai.AiOperationResult.Failed?)? = null,
) {
    val appSnackbar = LocalAppSnackbar.current

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 壳给每个路由条目单独 `remember { WarehouseShellState() }`（条目彼此是独立组合作用域），
    // 所以上一页写进 state 的学校和适配器到不了这一页。来源页点按钮时已
    // [WarehouseImportHandoff.publish]，这里首次组合取走（取走即清）。
    androidx.compose.runtime.DisposableEffect(courseChecks) {
        courseChecks?.enterManual()
        onDispose { courseChecks?.manual = false }
    }
    val handoff = remember { WarehouseImportHandoff.take() }
    val school = state.school ?: handoff?.school
    val adapter = state.adapter ?: handoff?.adapter

    if (school == null || adapter == null) {
        // 拿不到目标（只可能从页面清单直接点进来）：给一句实话 + 返回键，
        // **不再静默退回选校页**——用户实报的「点网页导入，回答学校列表页面」就是那一下静默跳转。
        LaunchedEffect(Unit) { Log.w(LOG_TAG, "webLogin opened without school/adapter") }
        WarehouseNoTargetPage(WarehouseStrings.webLoginImport.text, onBack)
        return
    }

    // 交接件落进本页状态：宏的「自动录制 / 待回放」各自只消费一次（与页内路径同一套消费逻辑）。
    LaunchedEffect(Unit) {
        if (state.school == null) state.school = school
        if (state.adapter == null) state.adapter = adapter
        if (handoff?.autoRecordMacro == true) state.autoRecordMacro = true
        if (handoff?.playbackMacro != null) state.playbackMacro = handoff.playbackMacro
    }

    val customUrl = prefs.customImportUrl(adapter.id)
    val target = remember(adapter.id, adapter.importUrl, customUrl) {
        resolveWarehouseWebLoginTarget(adapter, customUrl)
    }
    if (target == null) {
        // 自定义地址与仓库地址都不合法：给一句实话，不加载空白网页。
        WarehouseWebLoginMissingUrlPage(onBack = onBack)
        return
    }

    // 受信登录地址（loginAttempt 门禁的「受信 host」放行锚点）：适配器登记地址 +
    // 受信自定义地址，与 Dart 侧同一来源口径；host 化在门禁里做。
    val trustedLoginUrls = remember(adapter.importUrl, customUrl) {
        listOfNotNull(adapter.importUrl.takeIf { it.isNotBlank() }, customUrl?.takeIf { it.isNotBlank() })
    }

    val controller = rememberWarehouseWebViewController()
    // 拉取偏好（更新下载渠道 → GitCode / 镜像前缀）：与两个列表页同一条口径。
    //
    // 2026-11-10 修：这里原先直接 `WarehouseRepositoryService(fetch)`，偏好快照没传进去
    // ⇒ 「执行导入」拉适配器脚本**固定走 GitHub raw**，设置里切 GitCode / 镜像对这一路
    // 完全没用（发布版是透传的，移植时丢了）。用户实报的「执行导入超时」就是这条路：
    // 国内网络 raw 被丢包，而列表页走 GitCode 是通的。
    val fetchOptions = remember(context) { readWarehouseFetchOptions(PrefsKeyValueStore(context)) }
    val service = remember(fetch, fetchOptions) { WarehouseRepositoryService(fetch, options = fetchOptions) }
    var session by remember(target.loginUrl) {
        mutableStateOf(initialWarehouseWebLoginSession(target))
    }
    var isExecuting by remember { mutableStateOf(false) }
    // 课程落库（写盘）窗口：交给页面禁掉主按钮 + 换「导入中……」（`importWriting` 契约）。
    // 发布版 `_isExecutingImport` 一直保持到写成功——不接的话写盘期间还能再点一次，
    // 同一份课程会被并发写两遍。
    var importWriting by remember { mutableStateOf(false) }
    var coursesSession by remember { mutableStateOf<WarehouseCoursesImportSession?>(null) }
    val selectedId = remember(repository, targetId, newProfile) {
        newProfile?.id ?: targetId ?: repository?.snapshot?.activeProfileId ?: TimetableRepository.DEFAULT_PROFILE_ID
    }
    var attempt by remember { mutableIntStateOf(0) }
    val confirmation = remember(repository, selectedId, newProfile, attempt, providedConfirmation) {
        providedConfirmation ?: repository?.let { ImportConfirmation(it, selectedId, newProfile) }
    }
    androidx.compose.runtime.DisposableEffect(confirmation) {
        onDispose { if (providedConfirmation == null) confirmation?.cancel() }
    }
    var webConfig by remember { mutableStateOf<WarehouseCourseConfigResolution?>(null) }
    var webFirstWeek by remember { mutableStateOf<Int?>(null) }
    var coursesFinalizePlan by remember { mutableStateOf<ImportReviewConfirmation?>(null) }
    var courseParsing by remember { mutableStateOf(false) }
    var importPage by remember { mutableStateOf("") }
    var courseCheck by remember { mutableStateOf<WarehouseCourseCheck?>(null) }
    var courseCheckParsing by remember { mutableStateOf<WarehouseCourseCheck?>(null) }
    var courseUpdate by remember { mutableStateOf<SchoolCourseUpdate?>(null) }
    var retryCourseCheck by remember { mutableStateOf(false) }
    // 脚本执行期窗口：注入成功到 complete/error/网页跳转之间。
    // 回传的 courses 与对话框回答只在这个窗口内处理——不然任意网页都能塞一份假课表。
    var scriptActive by remember(target.loginUrl) { mutableStateOf(false) }
    // 当前挂起的原生对话框请求（F32：脚本的 Promise 在等用户回答）。
    // 同刻至多一个：脚本按 await 串行发问；同刻又来一条说明脚本没等，后者走降级。
    var pendingDialog by remember { mutableStateOf<WarehouseBridgeDialogRequest?>(null) }
    // 本次脚本会话里已落盘生效的节次签名（对齐 Dart `_appliedImportedSectionsSignature`）：
    // 同一份载荷不重复落盘，新脚本窗口（重新执行 / 页面跳转）清零。
    var appliedSectionsSignature by remember { mutableStateOf<String?>(null) }
    // 本轮脚本会话的组合作息/专属作息上下文（去 Flutter 化 P4-C 后补回 qingyu_only 与 saveComboSchedule）。
    var presetTimeSlotsSavedInSession by remember { mutableStateOf(false) }
    var comboScheduleSavedInSession by remember { mutableStateOf(false) }
    var lastImportedPresetSections by remember { mutableStateOf<List<SectionTime>>(emptyList()) }
    var lastImportedPresetSchemeId by remember { mutableStateOf<String?>(null) }
    var lastImportedBaseSchemeName by remember { mutableStateOf("") }

    // ---- 记住账号 / 密码（F28 收尾）----
    // 凭据**只以密文落盘**：AndroidKeyStore 里的 AES-256-GCM（`KeystoreSecretCipher`），
    // 键名与 Dart 逐字一致（`warehouse_secure_remembered_login_<adapterId>`）；
    // 旧版本写在普通 prefs 里的**明文**键在首次读取时迁移进密钥库并删除，见存储类 KDoc。
    // 存储层只收「加密 / 解密」两个函数引用（模型层不能依赖 platform/，见其 KDoc）。
    val rememberedStore = remember(context) {
        val cipher = KeystoreSecretCipher(WarehouseRememberedLoginStore.KEY_ALIAS)
        WarehouseRememberedLoginStore(
            store = PrefsKeyValueStore(context),
            encrypt = cipher::encrypt,
            decrypt = cipher::decrypt,
        )
    }
    // 已记住的凭据（内存镜像）：站点门禁、保存后回填、提示卡都要它。
    // 与 session.rememberedAccount 分开存是因为「门禁挡住自动填充」时仍要知道
    // 「这个适配器已经记过账号」——那决定保存提示问不问。
    var storedLogin by remember { mutableStateOf<WarehouseRememberedLogin?>(null) }
    var rememberedLoginLoaded by remember(adapter.id) { mutableStateOf(false) }
    /**
     * 触发「记住密码」卡片时所在的文档（`warehouseDocumentKey`）。
     *
     * 卡片会活到跳转之后；保存时只有当前文档仍是这张才算「人还在登录页」，
     * 才允许把凭据回填进页面。否则（登录后落地页，哪怕同 host）只落盘、不注入，
     * 避免把学号写进搜索框 / 个人中心表单。
     */
    var savePromptDocumentKey by remember(adapter.id) { mutableStateOf<String?>(null) }
    // 「更多」菜单（发布版 `HyperosAnchorMenuPopup` 的 Compose 等价形态）：顶栏那颗
    // 图标只回调 `onMoreOptions`，菜单本体与动作都落在宿主（页面不碰凭据）。
    var showMoreMenu by remember { mutableStateOf(false) }
    val initialMenuAnchor = rememberGlassPopupAnchor()
    var moreMenuAnchor by remember { mutableStateOf(initialMenuAnchor) }
    var moreMenuIcon by remember { mutableStateOf<@Composable () -> Unit>({}) }
    // 受信 host（适配器登记地址 + 自定义覆盖地址）：凭据**没绑 host**（老数据）时只认这几个站。
    val trustedLoginHosts = remember(adapter.importUrl, customUrl) {
        warehouseTrustedLoginHosts(adapter.importUrl, customUrl)
    }
    // 自动填充门禁：URL 一变就重算（跨站导航后立刻收回权限）。
    fun autofillAllowedOn(url: String?, login: WarehouseRememberedLogin?): Boolean =
        rememberedLoginAllowsUrl(login, url, trustedLoginHosts)

    // 读已记凭据：解密与磁盘 IO 都放 IO 线程（密钥库首次取密钥在部分机型上不便宜）。
    LaunchedEffect(adapter.id) {
        val loaded = withContext(Dispatchers.IO) { rememberedStore.rememberedLogin(adapter.id) }
        storedLogin = loaded
        session = session.copy(
            rememberedAccount = loaded,
            autofillHostAllowed = autofillAllowedOn(controller.liveUrl() ?: session.currentUrl, loaded),
        )
        rememberedLoginLoaded = true
    }

    // 导入日志的会话边界：同学校 + 同适配器共用一只 buffer，换目标才清（见
    // WarehouseImportLogLifecycle 的三条语义）。放在这里而不是执行入口，是因为执行入口
    // 每点一次都跑，重置会把同一会话里的重试现场吞掉。
    LaunchedEffect(school.id, adapter.id) {
        WarehouseImportLogLifecycle.beginSession("${school.id}/${adapter.id}")
    }

    // ---- 宏录制（P1）：录制态 / 事件缓冲 / 弹窗应答存入 ----
    // 存储与适配器列表宿主同一套键（Dart SharedPreferences 同键共读，D1）。
    val macroStore = remember(context) { WarehouseMacroStore(PrefsKeyValueStore(context)) }
    var macroState by remember { mutableStateOf(WarehouseMacroActionState.IDLE) }
    var recordedStepsCount by remember { mutableIntStateOf(0) }
    var macroRawEvents by remember { mutableStateOf<List<Map<String, Any?>>>(emptyList()) }
    // 弹窗应答（N6 存入侧）：用户作答后写入，保存时进 record.dialogResponses。
    val macroDialogResponses = remember { LinkedHashMap<String, Any?>() }
    // 当前挂起弹层的应答 key（录制态收到对话框请求时算好，作答时用）。
    var pendingDialogResponseKey by remember { mutableStateOf<String?>(null) }
    // 保存询问（0 步骤不问；对齐 Dart _completeMacroAndPop / _stopMacroRecording 的确认框）。
    var macroSavePrompt by remember { mutableStateOf<WarehouseMacroSavePrompt?>(null) }
    var macroBusy by remember { mutableStateOf(false) }
    var recordingPaused by remember { mutableStateOf(false) }

    // ---- 宏录制方法（P1，对齐 Dart _startMacroRecording / _stopMacroRecording / _completeMacroAndPop）----
    // 注意：这段必须声明在 confirmCoursesImport / finalizeCoursesImport 之前——
    // Kotlin 局部函数只能使用在声明点之前已声明的符号（导入成功的自动完成是前向调用）。

    fun resetMacroRecording() {
        macroState = WarehouseMacroActionState.IDLE
        recordingPaused = false
        recordedStepsCount = 0
        macroRawEvents = emptyList()
        macroDialogResponses.clear()
        pendingDialogResponseKey = null
    }

    fun recordImportFact(values: Map<String, Any?>) {
        aiRecordCommitted?.invoke(com.mutx163.qingyu.pages.ai.AiOperationResult.Completed(MiniJson.encode(values)))
    }
    fun startMacroRecording(autoRecord: Boolean) {
        if (courseCheck != null || courseCheckParsing != null || courseUpdate != null || importWriting) return
        if (macroState == WarehouseMacroActionState.RECORDING || macroBusy) return
        macroState = WarehouseMacroActionState.RECORDING
        recordImportFact(mapOf("macroStatus" to "recording"))
        recordedStepsCount = 0
        macroRawEvents = emptyList()
        // 每次录制从干净的应答表开始：上次「停止但不保存」（或同一 WebView 上重录）
        // 不能把旧应答泄漏进新宏（Dart _startMacroRecording 的防泄漏注释同款）。
        macroDialogResponses.clear()
        controller.injectJavaScript(WarehouseMacroRecorderJs.INJECT_SCRIPT)
        controller.injectJavaScript("window.__qingyuMacroRecordedSteps = []; window.__qingyuMacroRecorderPaused = false;")
        recordingPaused = false
        appSnackbar.show(
            if (autoRecord) {
                WarehouseStrings.courseImportAutoRecordingStartedTip.text
            } else {
                WarehouseStrings.courseImportRecordingStartedTip.text
            },
        )
    }

    /** dump 补收：把页面缓冲里的尾部事件并进已收列表（桥不可用时的兜底，失败留痕不中断）。 */
    fun dumpRecordedEvents(onDone: () -> Unit) {
        controller.evaluateJavaScript(WarehouseMacroRecorderJs.DUMP_SCRIPT) { result ->
            if (!result.isNullOrEmpty() && result != "[]") {
                val decoded = MiniJson.tryParse(result)
                if (decoded is List<*>) {
                    val merged = macroRawEvents.toMutableList()
                    for (item in decoded) {
                        val map = item as? Map<*, *> ?: continue
                        val event = LinkedHashMap<String, Any?>()
                        for ((k, v) in map) {
                            if (k is String) event[k] = v
                        }
                        merged.add(event)
                    }
                    macroRawEvents = merged
                }
            }
            onDone()
        }
    }

    fun stopMacroRecording() {
        if (macroState != WarehouseMacroActionState.RECORDING || macroBusy) return
        macroState = WarehouseMacroActionState.STOPPED
        macroBusy = true
        dumpRecordedEvents {
            val steps = WarehouseMacroRecordingConverter.convert(macroRawEvents)
            macroBusy = false
            if (steps.isEmpty()) {
                // 未录到任何操作：回 IDLE + 提示，不问保存（Dart 同款）。
                resetMacroRecording()
                appSnackbar.show(WarehouseStrings.courseImportRecordingEmptyTip.text)
                recordImportFact(mapOf("macroStatus" to "empty"))
            } else {
                macroSavePrompt = WarehouseMacroSavePrompt(steps = steps, autoRecord = false)
                recordImportFact(mapOf("macroStatus" to "awaiting_save"))
            }
        }
    }

    /** 导入成功自动完成：0 步骤直接退出不打扰（导入本身已成功），有步骤则问保存。 */
    fun completeMacroAndPop() {
        if (macroState != WarehouseMacroActionState.RECORDING || macroBusy) return
        macroState = WarehouseMacroActionState.STOPPED
        macroBusy = true
        dumpRecordedEvents {
            val steps = WarehouseMacroRecordingConverter.convert(macroRawEvents)
            macroBusy = false
            if (steps.isEmpty()) {
                resetMacroRecording()
                // 导入成功自动完成：没有步骤也直接回首页（发布版 `_completeMacroAndPop` 同口径）。
                recordImportFact(mapOf("macroStatus" to "empty"))
                onImported()
            } else {
                macroSavePrompt = WarehouseMacroSavePrompt(steps = steps, autoRecord = true)
                recordImportFact(mapOf("macroStatus" to "awaiting_save"))
            }
        }
    }

    fun recordSharedStep(step: String, status: String, details: Map<String, Any?> = emptyMap()) {
        recordImportFact(mapOf("sharedSteps" to mapOf(step to (details + mapOf("status" to status)))))
    }
    fun authorizeSharedWrite(): com.mutx163.qingyu.pages.ai.AiOperationResult.Failed? {
        aiAuthorize?.invoke()?.let { return it }
        if (aiSessionId == null) return null
        if (repository?.snapshot?.activeProfileId != selectedId) return com.mutx163.qingyu.pages.ai.AiOperationResult.Failed("ai_stale", AiStrings.stale.text)
        val authorize = aiAuthorizeSharedWrite
            ?: return com.mutx163.qingyu.pages.ai.AiOperationResult.Failed("ai_forbidden", AiStrings.permissionDenied.text)
        return authorize()
    }
    fun saveCurrentMacro(authorize: (() -> com.mutx163.qingyu.pages.ai.AiOperationResult.Failed?)? = aiAuthorize, onCommitted: (() -> Unit)? = null, onSaved: ((Boolean) -> Unit)? = null) {
        val prompt = macroSavePrompt ?: return
        if (authorize?.invoke() != null) { recordImportFact(mapOf("macroStatus" to "denied")); onSaved?.invoke(false); return }
        macroBusy = true
        scope.launch {
            val scriptPageUrl = sanitizeWarehouseScriptPageUrl(
                controller.liveUrl() ?: session.currentUrl.ifEmpty { target.loginUrl },
            )
            val desktopMode = controller.isDesktopMode
            val saved = withContext(Dispatchers.IO) {
                try {
                    if (authorize?.invoke() != null) { recordImportFact(mapOf("macroStatus" to "denied")); return@withContext false }
                    val now = LocalDateTime.now()
                    macroStore.saveMacro(
                        WarehouseMacroRecord(
                            schoolId = school.id,
                            adapterId = adapter.id,
                            schoolName = school.name,
                            adapterName = adapter.adapterName,
                            importUrl = target.loginUrl,
                            // 脚本页地址按旧版同款脱敏（session id 之类不进宏 / 不进云同步）。
                            scriptPageUrl = scriptPageUrl,
                            schoolResourceFolder = school.resourceFolder,
                            adapterAssetJsPath = adapter.script,
                            steps = prompt.steps,
                            dialogResponses = LinkedHashMap<String, Any?>(macroDialogResponses),
                            createdAt = now,
                            updatedAt = now,
                            // 自动完成（导入成功）计一次成功；手动停止保存不计（Dart 同口径）。
                            successfulImportCount = if (prompt.autoRecord) 1 else 0,
                            useDesktopMode = desktopMode,
                        ),
                    )
                    val completed = com.mutx163.qingyu.pages.ai.AiOperationResult.Completed(MiniJson.encode(mapOf(
                        "macroStatus" to "saved", "macroSaved" to true, "schoolId" to school.id, "adapterId" to adapter.id)))
                    aiRecordCommitted?.invoke(completed)
                    onCommitted?.invoke()
                    true
                } catch (error: Exception) {
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    recordImportFact(mapOf("macroStatus" to "failed"))
                    Log.w(LOG_TAG, "macro save failed: ${error.javaClass.simpleName}")
                    false
                }
            }
            onSaved?.invoke(saved)
            macroBusy = false
            macroSavePrompt = null
            resetMacroRecording()
            if (saved) {
                appSnackbar.show(
                    WarehouseStrings.courseImportRecordingSavedStatus
                        .filled("count", prompt.steps.size.toString()),
                )
                // 只有「导入成功自动完成」（autoRecord=true）才回首页；
                // 手动停止录制保存宏不离开原页——用户可能还要继续操作。
                if (prompt.autoRecord) onImported()
            } else {
                appSnackbar.show(WarehouseStrings.saveFailed.text)
            }
        }
    }

    fun discardCurrentMacro() {
        // 发布版两种问答去向不同：导入成功自动完成那一问，存不存都回首页；
        // 手动停止录制那一问，不保存就留在原页继续操作（用户实报的误弹回首页）。
        val leaveAfterImport = macroSavePrompt?.autoRecord == true
        recordImportFact(mapOf("macroStatus" to "discarded", "macroDiscarded" to true))
        macroSavePrompt = null
        resetMacroRecording()
        if (leaveAfterImport) onImported()
    }

    /** `macro:event` 分支：录制态收事件进缓冲（坏 payload 丢这一条，不中断录制）。 */
    fun handleMacroEvent(raw: String) {
        if (macroState != WarehouseMacroActionState.RECORDING || recordingPaused) return
        val event = parseWarehouseMacroEventPayload(raw) ?: return
        macroRawEvents = macroRawEvents + event
        recordedStepsCount += 1
    }

    /** 录制态把挂起弹层的应答 key 算好（key 口径与 Dart warehouseDialogResponseKey 逐字一致）。 */
    fun rememberPendingDialogKey(raw: String) {
        if (macroState != WarehouseMacroActionState.RECORDING) {
            pendingDialogResponseKey = null
            return
        }
        val message = MiniJson.tryParse(raw) as? Map<*, *>
        val type = warehouseBridgeMessageType(raw)
        pendingDialogResponseKey = if (message == null || type == null) {
            null
        } else {
            warehouseDialogResponseKey(type, message)
        }
    }

    /**
     * 用户作答后把应答存进录制表：confirm 存 bool（取消也是 false）；
     * prompt 存文本（取消 null 不存）；单选存「所选项文字」（宿主日后调整
     * 选项顺序也不会选错，回放时还原成下标属 P2）。
     */
    fun recordMacroDialogResponse(value: Any?) {
        if (macroState != WarehouseMacroActionState.RECORDING || recordingPaused) return
        val key = pendingDialogResponseKey ?: return
        if (value == null) return
        macroDialogResponses[key] = value
    }

    // ---- 宏回放（P2，对齐 Dart _startPlayback / PlaybackUiState / 完成处置）----
    // 本会话要回放的宏（快捷导入入口从适配器列表/课程导入页带来，消费一次即清）。
    var playbackMacroRecord by remember { mutableStateOf<WarehouseMacroRecord?>(null) }
    var playbackJob by remember { mutableStateOf<Job?>(null) }
    var playbackUiState by remember { mutableStateOf<WarehousePlaybackUiState?>(null) }
    var playbackProgress by remember { mutableStateOf<WarehouseReplayProgress?>(null) }
    // 暂停「继续/取消」的续跑闸：覆盖层按钮改这个状态。回调 → suspend 的桥接必须
    // 有一个续体容器；与 Dart 裸 Completer 的差别是取消路径**必** resume（见下），
    // 不存在悬挂（方案 §4.6 反对的是忘 complete 的裸 Completer，不是这个桥本身）。
    var pauseGate by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    // complete 处置（N10）：回放自动执行脚本后等课程期间 = true；写回落定后复位。
    var playbackWaitingForCourses by remember { mutableStateOf(false) }
    // 完成 sheet 一次性闸（Dart _quickImportResultHandled：complete 在定局后到达即忽略）。
    var quickResultHandled by remember { mutableStateOf(false) }
    var showFinishedSheet by remember { mutableStateOf(false) }
    var finishedScriptStatus by remember { mutableStateOf<String?>(null) }
    // 回放完成后的「自动执行导入脚本」请求：onComplete 在前部声明（不能前向引用
    // executeImportScript），由后部 LaunchedEffect 消费（延迟 500ms，Dart 同款）。
    var autoExecuteRequested by remember { mutableStateOf(false) }

    /**
     * 宏会话是否还在进行——**不是**「回放协程是否还在跑」。
     *
     * 为什么不能只判 [playbackJob]：脚本跑完后协程就结束了，但宏会话还要往下走——自动
     * 执行导入脚本、等课程回传、写盘确认。这整段里页面的 `foregroundReplayActive` 必须
     * 继续为真，否则顶栏的「录制」「桌面/移动切换」会重新出现：桌面切换会 reload 直接
     * 打断正在跑的导入，录制会把脚本自己的操作录成新宏并覆盖用户原来那份。
     *
     * 同一判据还管着三件事，都要求「整场」而不是「协程」：脚本执行期的 confirm / prompt
     * 继续按录制应答直接回答（发布版判据是 `widget.macroRecord != null`，覆盖整场）、
     * 成功/进度类脚本 toast 继续抑制、`complete` 的处置判定。
     *
     * 收口：FINISHED（写盘完成）/ ERROR（失败）/ 取消或关闭覆盖层（uiState 清空）之后
     * 立刻回 false——那之后按钮就该还给用户。
     */
    fun isMacroReplaying(): Boolean {
        // 回放协程在跑：PLAYING / PAUSED_FOR_INPUT 两态都由它驱动，必然在宏会话里。
        if (playbackJob?.isActive == true) return true
        // 脚本跑完、自动执行导入脚本 → 等课程回传：协程已结束，会话还没完。
        if (playbackWaitingForCourses) return true
        return when (playbackUiState) {
            WarehousePlaybackUiState.PLAYING,
            WarehousePlaybackUiState.PAUSED_FOR_INPUT,
            WarehousePlaybackUiState.EXECUTING_IMPORT,
            -> true

            WarehousePlaybackUiState.FINISHED,
            WarehousePlaybackUiState.ERROR,
            null,
            -> false
        }
    }

    // 只有 CQCST 声明了课表探针，其他学校不为缺失的文件等待网络。
    val probeOrigin = remember(adapter.importUrl) { warehouseSessionOrigin(adapter.importUrl) }
    val probeEnabled = school.resourceFolder == "CQCST" && probeOrigin != null &&
        warehouseSessionOrigin(target.loginUrl) == probeOrigin &&
        macroState != WarehouseMacroActionState.RECORDING && !state.autoRecordMacro
    var finishedProbeUrl by remember(school.id, adapter.id, target.loginUrl) { mutableStateOf<String?>(null) }
    var probe by remember(school.id, adapter.id, target.loginUrl, probeEnabled) {
        mutableStateOf(WarehouseSessionProbe(loading = probeEnabled))
    }

    fun advanceProbe(next: WarehouseSessionProbe) {
        val url = finishedProbeUrl?.takeIf { it == controller.liveUrl() }
        probe = next.startIfReady(url, SystemClock.elapsedRealtime())
    }

    LaunchedEffect(school.id, adapter.id, target.loginUrl, probeEnabled) {
        if (!probeEnabled) return@LaunchedEffect
        val config = withContext(Dispatchers.IO) { service.loadSessionProbeConfig(school, adapter.importUrl) }
        advanceProbe(probe.copy(loading = false, config = config))
    }

    LaunchedEffect(probe.requestId) {
        val id = probe.requestId ?: return@LaunchedEffect
        val config = probe.config ?: return@LaunchedEffect
        controller.injectJavaScript(warehouseSessionProbeScript(config.url, id))
        delay(SESSION_PROBE_TIMEOUT_MS)
        probe = probe.timeout(id)
    }

    /** 求值 JS 并归一化结果（suspend 桥：`evaluateJavascript` 是回调；结果已解引号转义）。 */
    suspend fun evalJsNormalized(script: String): String? =
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            try {
                controller.evaluateJavaScript(script) { result ->
                    if (cont.isActive) cont.resume(result, onCancellation = null)
                }
            } catch (error: Exception) {
                // 视图已离开组合等：按「这一拍读不到」处理，轮询下一拍重试。
                if (cont.isActive) cont.resume(null, onCancellation = null)
            }
        }

    // ---- 执行窗口：一个收尾出口 + 执行预算（放在这里的原因见下）----
    // 「执行导入脚本」进来之后的所有收尾（complete / error / 落盘完成 / 用户取消 /
    // 取消回放 / 重试回放 / 超时）都必须复位执行态，否则 stage 停在 EXECUTING，而重执行
    // 闸门 `planWarehouseScriptExecution` 硬要求 `stage == LOADED` ⇒ 一次导入完成后
    // （页面没跳转）再点「执行导入脚本」恒被拒，用户唯一出路是自己想到刷新。
    // 之所以收成一个函数而不是多处各写一遍：这些出口本来就该只有一种收尾语义，
    // 分散写必然会漏掉某处的某一行（2026-11-05 用户实报的正是这种漏）。
    //
    // ⚠️ 声明顺序：局部函数**先声明后使用**。本块必须排在 `cancelMacroPlayback` /
    // `retryMacroPlayback` 之前（它们也要走这条收尾）；而 `onScriptExecutionTimeout`
    // 依赖后面的 `cancelPendingDialog`，所以那两个函数留在 `executeImportScript` 之前。

    /**
     * 当前这一轮脚本执行的预算计时（每 250ms 轮询一次 [WarehouseExecutionTimerPolicy]）；
     * null = 没有在执行。
     */
    var importTimeoutJob by remember { mutableStateOf<Job?>(null) }

    /**
     * 执行预算的纯逻辑：累计「没有用户交互」的时间、暂停/恢复、判断该不该收尾。
     *
     * 刻意**不是** Compose state：计时靠协程轮询，不靠重组驱动；会变化、且要影响界面的
     * 只有「剩余多少」，那一个值由下面的阶段提示 ticker 单独落到 state 上。
     */
    val executionTimer = remember { WarehouseExecutionTimerPolicy() }

    /**
     * 超时弹窗是否在屏上（「重试 / 改用手动导入」两个真按钮）。
     *
     * 只做一次性提示：用户选任一个动作后置假；挡住点外部关闭，不许「关了但还是超时态」。
     */
    var showExecutionTimeoutDialog by remember { mutableStateOf(false) }

    /**
     * 执行日志面板是否展开。
     *
     * 面板由页面侧叠在登录页之上（见 `WarehouseWebLoginPage.showImportLog`），宿主只持有这个
     * 布尔：顶栏图标与超时弹窗的「查看日志」都只是置真，关闭由面板自己的返回键回写。
     * 面板展开期间超时弹窗先收起（否则它压在日志上），关闭面板后自动恢复。
     */
    var showImportLog by remember { mutableStateOf(false) }

    /**
     * 执行窗口当前该显示的那一句阶段提示（null = 这一页此刻没什么要说的）。
     *
     * 由下面的 ticker 按「阶段 + 有没有挂起弹窗 + 剩余预算」算出；页面只负责把它渲染在
     * 状态行里（`WarehouseWebLoginPage(executionStageHint = …)`）。
     */
    var executionStageHint by remember { mutableStateOf<WarehouseArbText?>(null) }

    /** 停掉预算轮询（不动 stage / scriptActive：换页等场景各自还要走自己的收尾）。 */
    fun cancelImportTimeout() {
        importTimeoutJob?.cancel()
        importTimeoutJob = null
        executionTimer.reset()
    }

    /**
     * 挂起的原生弹窗出现 → 预算暂停（**用户读弹窗的时间不计入**）。
     *
     * 暂停写在这里而不是渲染层：宿主是唯一创建挂起请求的地方（`pendingDialog = request`），
     * 「有没有弹窗挡着用户」只有它知道。
     */
    fun pauseExecutionBudget() {
        executionTimer.pause(SystemClock.elapsedRealtime())
    }

    /**
     * 用户应答 / 弹层被排空 → 预算恢复（**不重置**累计，见 [WarehouseExecutionTimerPolicy]）。
     *
     * 两个清理点都必须调：`answerAndClose`（用户作答）与 [cancelPendingDialog]（窗口结束排空）。
     * 漏掉后者，脚本窗口结束时正好挂着弹窗的那一轮会永远停在暂停态。
     */
    fun resumeExecutionBudget() {
        executionTimer.resume(SystemClock.elapsedRealtime())
    }

    /**
     * 网页是否正在导航（`onPageStarted` 置真，`onPageFinished` / `onWebError` 置假）。
     *
     * 为什么收尾要看它：回放中途被取消时，页面很可能正被 `loadUrl` 带向新文档。
     * 此时若把 stage 直接放回 `LOADED`，「执行导入脚本」闸门就是开着的——脚本会注入到
     * **即将被销毁的旧文档**里，什么都不回，用户白等 30 秒才看到一条 timeout；
     * 更糟的是脚本抢跑成功时，courses 赶在导航前回来，用户明明取消了回放却又收到一次
     * 导入确认。所以导航中只落到 `LOADING`（闸门关闭），加载完成/失败时由
     * `onWebPageFinished` / `onWebError` 自然推进到 `LOADED` / `ERROR`。
     */
    var pageNavigating by remember { mutableStateOf(false) }

    /**
     * 把当前快照落两处：`last.txt`（导出用）与应用日志一条 `warehouse.import`（诊断页按
     * category 也能看到）。同步写是刻意的：`scope` 随组合销毁，点返回时的收尾不该被连带取消
     * （最需要日志的一条）。
     *
     * 抽成独立函数的原因：定局点不止 [endScriptWindow]。写库结果回调、闸门拒绝都发生在
     * 脚本窗口之外，那几处改完 run 状态后也要把**同一份**终稿落盘，否则文件里还写着 running。
     *
     * 顺序是硬要求：**先脱敏、再 append**——应用日志是第三个出口，多一个出口就多一次
     * 「把没脱敏的文本递进去」的机会；8 KiB 截断与写失败兜底在
     * [appendWarehouseImportLogToAppLog] 里（它内部还会再脱敏一次）。
     */
    fun persistImportLog() {
        val logSnapshot = WarehouseImportLog.snapshot()
        val logDeviceInfo = WarehouseDeviceInfo(Build.MODEL, Build.VERSION.RELEASE, BuildConfig.VERSION_NAME)
        val appLogText = WarehouseLogRedaction.redactText(
            WarehouseImportLogExport.buildText(logSnapshot, logDeviceInfo),
        )
        writeWarehouseImportLogFile(context.filesDir, logDeviceInfo)
        appendWarehouseImportLogToAppLog(snapshot = logSnapshot, text = appLogText)
    }

    /**
     * 结束本轮脚本执行窗口：停超时、清执行期、**按页面实际状态**放回 `LOADED` 或 `LOADING`。
     *
     * @param errorMessage 本轮结束时的错误文案（失败路径传；成功/取消传 null 清掉旧错误）。
     */
    fun endScriptWindow(errorMessage: String? = null) {
        courseCheck = null
        courseCheckParsing = null
        // 回放等课程期间**不许**把预算兜底拆掉：脚本窗口可能先结束（页面导航换页、
        // 文档被重建……）而课程还没回来，此时这个计时是唯一还能把「正在执行导入脚本」
        // 收掉的东西（2026-11-10 W1 / P0-1）。正常写盘在 finalizeCoursesImport 里显式
        // 停表——那一步有自己的成败收尾，不该被「脚本没回课程」的文案误伤。
        if (!playbackWaitingForCourses) cancelImportTimeout()
        scriptActive = false
        // 脚本窗口关闭后不再接受新的作息写入（基础节次快照保留给随后 finalizeCoursesImport 套 qingyu_only 用）。
        presetTimeSlotsSavedInSession = false
        comboScheduleSavedInSession = false
        // 导航进行中 → 只落 LOADING：闸门据此关着，等新文档加载完再开（见 [pageNavigating]）。
        val stage = if (pageNavigating) {
            WarehouseWebLoginStage.LOADING
        } else {
            WarehouseWebLoginStage.LOADED
        }
        session = session.withStage(stage, errorMessage)
        // 收尾落两处、正文同一份（见 persistImportLog 的 KDoc）。
        persistImportLog()
    }

    fun resetPlaybackUi() {
        playbackUiState = null
        playbackProgress = null
    }

    /**
     * 回放「等脚本回课程」阶段结束在失败上：把覆盖层从 EXECUTING_IMPORT 收到 ERROR。
     *
     * 为什么必须有这个统一出口：脚本窗口的几条异常分支（执行闸门被挡 / 适配脚本拉
     * 不下来 / 脚本自报 error / 上一轮脚本还活着 / 用户在两步确认里点取消 / 脚本只回了
     * 空课程）以前只弹一句 toast（或什么都不弹），覆盖层却永远停在「回放完成，正在
     * 执行导入脚本……」，而执行态没有取消按钮——用户只能杀 App（2026-11-10 审核 P0-1）。
     * 发布版在这些出口统一走 `_showMacroReplayImportError(message)`：切 error + 把原因
     * 写进进度行，这里按同一语义收口。
     *
     * 只处理「回放正在等课程」的那一轮：普通手动导入没有覆盖层，这里直接返回、不碰
     * 任何状态量（否则会把用户从正在跑的脚本窗口里踢出去）。
     */
    fun finishPlaybackWaitingWithError(message: String) {
        if (!playbackWaitingForCourses &&
            playbackUiState != WarehousePlaybackUiState.EXECUTING_IMPORT
        ) {
            return
        }
        playbackWaitingForCourses = false
        // 回放完成后的「自动执行导入」请求可能还排着：本轮已定局，别让它再起一次。
        autoExecuteRequested = false
        // 结果已由这里报出：预算兜底到此为止，否则同一轮晚期会再报一次 timeout。
        cancelImportTimeout()
        playbackUiState = WarehousePlaybackUiState.ERROR
        playbackProgress = playbackProgress?.copy(
            status = ReplayStepStatus.FAILED,
            errorMessage = message,
        )
    }

    fun cancelMacroPlayback() {
        playbackJob?.cancel()
        playbackJob = null
        // 先放掉等待标志：`endScriptWindow` 会按「还在等课程」把预算兜底留着
        // （见它的注释），用户主动取消时不该留一颗迟到的 timeout 在后台。
        playbackWaitingForCourses = false
        // 用户取消 = 这一轮正常结束（不是失败）：日志按 cancelled 收口，别留 running。
        WarehouseImportLogLifecycle.endIfOpen("cancelled")
        // 取消回放也要收掉**脚本执行窗口**：回放完成后 `executeImportScript` 可能已经起了
        // 执行预算，不并入同一条收尾的话，用户取消之后超时仍会跑——屏上冒一条
        // 「导入失败：timeout」，而 stage 还挂在 EXECUTING 让重试被拒。
        endScriptWindow()
        // 取消路径必须续跑闸也释放（协程已取消，resume(false) 会被 cont.isActive 拦下，
        // 但闸要清空，避免泄漏旧闭包）。
        pauseGate?.invoke(false)
        pauseGate = null
        resetPlaybackUi()
    }

    fun startMacroPlayback(record: WarehouseMacroRecord) {
        if (courseCheck != null || courseCheckParsing != null || courseUpdate != null || importWriting) return
        if (playbackJob?.isActive == true) return
        playbackMacroRecord = record
        playbackUiState = WarehousePlaybackUiState.PLAYING
        playbackProgress = null
        quickResultHandled = false
        playbackWaitingForCourses = false
        playbackJob = scope.launch {
            snapshotFlow { rememberedLoginLoaded }.first { it }
            val replayer = WarehouseMacroReplayer(
                evalJs = { script -> evalJsNormalized(script) },
                loadUrl = { url -> controller.loadUrl(url) },
                // 生产等待原语：协程 delay（响应取消）；时钟用默认系统毫秒。
                sleep = { kotlinx.coroutines.delay(it) },
                onSkipLog = { Log.w(LOG_TAG, it) },
                rememberedLogin = storedLogin,
                trustedLoginHosts = trustedLoginHosts,
                sessionVerdict = {
                    when {
                        !probeEnabled -> null
                        else -> withTimeoutOrNull(SESSION_PROBE_TIMEOUT_MS) {
                            snapshotFlow { probe }.first { !it.pending }.verdict
                        }
                    }
                },
                callbacks = object : WarehouseMacroReplayer.Callbacks {
                    override fun onProgress(progress: WarehouseReplayProgress) {
                        playbackProgress = progress
                    }

                    override suspend fun onPauseForManualInput(
                        step: WarehouseMacroStep,
                        reason: String,
                    ): Boolean = kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                        playbackProgress = playbackProgress?.copy(
                            status = ReplayStepStatus.PAUSED_FOR_INPUT,
                            pauseReason = reason,
                        )
                        playbackUiState = WarehousePlaybackUiState.PAUSED_FOR_INPUT
                        pauseGate = { shouldContinue ->
                            pauseGate = null
                            if (cont.isActive) {
                                if (shouldContinue) {
                                    playbackUiState = WarehousePlaybackUiState.PLAYING
                                    playbackProgress = playbackProgress?.copy(
                                        status = ReplayStepStatus.RUNNING,
                                        pauseReason = null,
                                    )
                                }
                                cont.resume(shouldContinue, onCancellation = null)
                            }
                        }
                    }

                    override fun onShowTip(message: String) {
                        appSnackbar.show(message)
                    }

                    override fun onComplete(success: Boolean, errorMessage: String?) {
                        when {
                            success -> {
                                // 回放完成 → 覆盖层切「执行导入脚本」；真正的执行由
                                // 后部 LaunchedEffect 消费（延迟 500ms，Dart
                                // _autoExecuteImportAfterPlayback 同款——不能在这里
                                // 直接调 executeImportScript：局部函数没有前向引用）。
                                playbackWaitingForCourses = true
                                autoExecuteRequested = true
                                playbackUiState = WarehousePlaybackUiState.EXECUTING_IMPORT
                            }

                            errorMessage != null -> {
                                playbackUiState = WarehousePlaybackUiState.ERROR
                                playbackProgress = playbackProgress?.copy(
                                    status = ReplayStepStatus.FAILED,
                                    errorMessage = errorMessage,
                                )
                            }

                            else -> {
                                // 用户取消：cancelMacroPlayback 已复位 UI，这里兜底收层。
                                playbackUiState = null
                            }
                        }
                    }
                },
            )
            replayer.execute(record)
        }
    }

    fun retryMacroPlayback() {
        val record = playbackMacroRecord ?: return
        playbackJob?.cancel()
        playbackJob = null
        // 重试 = 上一轮作废：先放掉等待标志（理由同 cancelMacroPlayback），再走同样的
        // 收尾语义（停执行预算、stage 回 LOADED），否则旧一轮的计时会在新一轮中途
        // 误报超时。
        playbackWaitingForCourses = false
        endScriptWindow()
        // Dart _retryPlayback：重载入口地址后从头回放（从干净页面起步）。
        controller.loadUrl(target.loginUrl)
        startMacroPlayback(record)
    }

    /** 把一条回答 resolve 给网页并收起挂起弹层（requestId 不可信时脚本是空串，注入为安全 no-op）。 */
    fun answerAndClose(answer: WarehouseBridgeDialogAnswer) {
        pendingDialog = null
        // 用户答完了：预算恢复走表。**累计值不重置**——「应答本身不重置预算」是刻意口径
        // （每次应答都重开满额，用户多点几下就等于没有上限）。
        resumeExecutionBudget()
        val script = warehouseBridgeResolveScript(answer.requestId, answer.jsonValue)
        if (script.isNotEmpty()) {
            controller.injectJavaScript(script)
            // 真回话了才记：requestId 不可信时脚本是空串、网页什么都没拿到，记 resolved 是假证据。
            recordWarehouseBridgeResolved(answer.requestId)
        }
        Log.i(LOG_TAG, "bridge dialog ${answer.kind.messageType} answered via native dialog")
    }

    /**
     * 脚本窗口结束（complete / error / 新导航 / 重新执行）时排空挂起弹层：
     * 按旧版「用户取消」的同一回传结构回话——旧版导入超时不回话，脚本 Promise
     * 悬死到页面关闭；这里补上明确回应（回传结构与用户取消完全一致）。
     *
     * ⚠️ **超时不再走这里**：新模型下「到点时还挂着弹窗」不可达（见
     * [WarehouseExecutionTimerPolicy] 的不变量 ①），超时分支不许再排空弹层——那等于替用户
     * 把正在读的对话框按了「取消」。
     */
    fun cancelPendingDialog(reason: String) {
        val pending = pendingDialog ?: return
        pendingDialog = null
        // 弹层被排空 = 没有东西再挡着用户：预算恢复（累计值不重置，同 answerAndClose）。
        resumeExecutionBudget()
        val answer = warehouseBridgeDialogCancelAnswer(pending)
        val script = warehouseBridgeResolveScript(answer.requestId, answer.jsonValue)
        if (script.isNotEmpty()) {
            controller.injectJavaScript(script)
            // 排空也是真回话：reason 记实际原因（complete / error / page navigation / re-execute）。
            recordWarehouseBridgeDrain(answer.requestId, reason)
        }
        Log.i(LOG_TAG, "bridge dialog ${pending.kind.messageType} cancelled at script window end ($reason)")
    }

    /**
     * 超时收尾：文案按 Dart 的两个分叉，然后统一走 [endScriptWindow]。
     *
     * 与老实现的两处差别就是新模型的两条不变量：
     * - **不变量 ①**：进来先断言此刻没有挂起的原生弹窗（`pendingDialogCount == 0`）。暂停逻辑
     *   真失效时这里当场失败，而不是替用户把正在读的对话框关掉；
     * - **不变量 ②**：不再排空挂起弹层（老代码这里是 `cancelPendingDialog(...)`）。暂停模型下
     *   「到点时还挂着弹窗」不可达；真到了就是 ① 该抓到的事，不该静默收场。
     *
     * 用户可见出口也从一条 Toast 换成两个真按钮的超时弹窗（重试 / 改用手动导入）。
     */
    fun onScriptExecutionTimeout() {
        retryCourseCheck = courseCheck != null
        // 回放等课程期间脚本窗口可能已由 endScriptWindow 收掉（scriptActive 已 false），
        // 但覆盖层还停在 EXECUTING_IMPORT——这时计时器仍必须能报出失败，否则又回到
        // 「永远停在正在执行导入脚本」那个洞（W1 / P0-1 第 3 条）。
        if (!scriptActive && !playbackWaitingForCourses) return
        // 不变量 ①：进入超时收尾时 pendingDialogCount 必须为 0。shouldFire 已经把
        // 「还有弹窗」挡在外面，这道断言是第二道闸——挂起点忘了 pause 这类实现 bug
        // 会在这里当场炸，而不是悄悄把用户正在读的对话框按「取消」关掉。
        val pendingDialogCount = if (pendingDialog != null) 1 else 0
        check(pendingDialogCount == 0) { "timeout fired while dialog pending" }
        // 预算用完了：停表（本函数余下部分无挂起点，自取消不会截断它们）。
        cancelImportTimeout()
        // 回放完成后在等课程：Dart 用 `courseImportScriptNoCourses`（脚本没回课程数据），
        // 其余（脚本卡死）用 `executeFailedWithError('timeout')`。
        val waitingForCourses = playbackWaitingForCourses
        val message = if (waitingForCourses) {
            WarehouseStrings.courseImportScriptNoCourses.text
        } else {
            WarehouseStrings.executeFailedWithError.filled("error", "timeout")
        }
        Log.w(
            LOG_TAG,
            "import script timeout after ${SCRIPT_EXECUTION_TIMEOUT_MS / 1000}s without user input " +
                "waitingForCourses=$waitingForCourses",
        )
        // 超时是失败收尾：endReason=timeout，且这条 FAILURE 是用户导出后能看懂的那一行
        // （以前超时只进 Log.w，日志面板里那一轮永远停在 running）。
        WarehouseImportLogLifecycle.recordFailure(
            "timeout",
            "waitingForCourses" to waitingForCourses.toString(),
            "budgetMs" to SCRIPT_EXECUTION_TIMEOUT_MS.toString(),
        )
        WarehouseImportLogLifecycle.failIfOpen("timeout")
        endScriptWindow(errorMessage = message)
        // 回放覆盖层收干净：与其它失败出口走同一个助手（切 ERROR + 把原因写进进度行、
        // 复位等待与自动执行标志）。手动导入没有覆盖层时它是 no-op。
        finishPlaybackWaitingWithError(message)
        // 超时弹窗（标题带秒数、正文给建议、两个真按钮）就是这次的用户可见出口：
        // 不再叠一条 Toast——同一件事两个表面，用户还得自己找哪个才是结论。
        showExecutionTimeoutDialog = true
    }

    // ⚠️ 顺序要求：局部函数**先声明后使用**，所以 onScriptExecutionTimeout 必须排在
    // armImportTimeout 之前。
    /**
     * 起执行预算：每 [EXECUTION_TIMER_POLL_INTERVAL_MS] 轮询一次，**不再一次 delay 到点收尾**。
     *
     * 为什么要轮询而不是 `delay(60_000)`：预算要能暂停。弹窗挂着时 `executionTimer` 停在
     * 暂停态、`shouldFire` 恒假；用户答完 resume，剩下的预算接着走（不重开满额）。
     * 每一拍都现读 `pendingDialog` 再问 `shouldFire`——挂起数是即时的，不是缓存的。
     */
    fun armImportTimeout() {
        importTimeoutJob?.cancel()
        executionTimer.start(SystemClock.elapsedRealtime())
        importTimeoutJob = scope.launch {
            try {
                while (isActive) {
                    delay(EXECUTION_TIMER_POLL_INTERVAL_MS)
                    // 宿主至多一个挂起弹窗（脚本 await 串行发问）；这里算的是**当下**的值。
                    val pendingDialogCount = if (pendingDialog != null) 1 else 0
                    // 自愈：弹窗挂着而预算没暂停（说明挂起点漏了 pause）→ 这一拍补上。
                    // 宁可晚一拍暂停，也不许把「用户读弹窗的时间」算进预算。
                    if (pendingDialogCount > 0 && !executionTimer.paused) {
                        executionTimer.pause(SystemClock.elapsedRealtime())
                    }
                    val fire = executionTimer.shouldFire(
                        nowMs = SystemClock.elapsedRealtime(),
                        limitMs = SCRIPT_EXECUTION_TIMEOUT_MS,
                        pendingDialogCount = pendingDialogCount,
                    )
                    if (fire) {
                        onScriptExecutionTimeout()
                        return@launch
                    }
                }
            } catch (t: Throwable) {
                // 取消必须**第一步**原样放行：吞掉它 = 留下一条无法取消的轮询协程，
                // 用户退出页面后它还在跑，下一轮导入可能撞上游离的超时定时器
                // （「修崩溃时顺手引入泄漏」的经典形态）。
                if (t is CancellationException) throw t
                // 走到这里 = 不变量（onScriptExecutionTimeout 开头的 check）真被踩了。
                // `scope` 没有 CoroutineExceptionHandler，冒出去就是未捕获异常（FATAL）；
                // 用户看到的不该是「App 崩了」，而是与超时**同一个**失败出口。
                Log.e(LOG_TAG, "import budget invariant violated", t)
                WarehouseImportLog.record(
                    WarehouseLogCategory.INTERNAL,
                    linkedMapOf(
                        "where" to "armImportTimeout",
                        "error" to (t.message ?: t.javaClass.simpleName),
                    ),
                )
                // 不变量被踩 = 这一轮已经收不了尾：按失败定局，别让 verdict 永远 running。
                WarehouseImportLogLifecycle.recordFailure("timeout.invariant")
                WarehouseImportLogLifecycle.failIfOpen("timeout")
                // 文案复用超时出口的那一句（不新增键）：用户动作建议与超时相同。
                val message = WarehouseStrings.executeFailedWithError.filled("error", "timeout")
                cancelImportTimeout()
                endScriptWindow(errorMessage = message)
                finishPlaybackWaitingWithError(message)
                showExecutionTimeoutDialog = true
            }
        }
    }

    fun executeImportScript(checkOnly: Boolean = false) {
        if (aiAuthorize?.invoke() != null) return
        if (isExecuting || scriptActive || importWriting || courseParsing || coursesSession != null ||
            coursesFinalizePlan != null || courseCheckParsing != null || courseUpdate != null
        ) return
        if (checkOnly && (repository == null || macroState == WarehouseMacroActionState.RECORDING ||
                isMacroReplaying() || playbackWaitingForCourses)
        ) return
        // 每次执行 = 一轮 run：先开轮把表头（school / adapter）填上，再让闸门 / 桥 / console
        // 的记录落进这一轮。此前 beginRun 在生产里零调用，所有尝试都挤进 auto-1（表头为空）。
        WarehouseImportLogLifecycle.beginAttempt(school.name, adapter.id)
        when (val plan = planWarehouseScriptExecution(session.stage, school, adapter)) {
            is WarehouseScriptExecutionPlan.Blocked -> {
                Log.w(LOG_TAG, "execute import blocked: ${plan.reason}")
                // **具体原因必须上屏**：以前这里一律弹「脚本执行失败」，用户读作
                // 「点了没反应」（审核 G1 的根因之一）。两类原因分开说，各自可行动：
                // - 没有脚本 = 这所学校确实导不了，去反馈/换学校；
                // - 页面没加载完 = 稍等一下再点。
                val message = when (plan.reason) {
                    WarehouseScriptBlockReason.NO_SCRIPT_PATH -> WarehouseStrings.scriptEmpty.text
                    WarehouseScriptBlockReason.PAGE_NOT_LOADED ->
                        WarehouseStrings.macroReplayWaitPageLoad.text
                }
                appSnackbar.show(message)
                // 闸门拒了也是「这一轮没跑起来」：日志必须落到 failure 而不是永远 running，
                // 且表头已经有 school / adapter（beginAttempt 在进闸门之前）。
                WarehouseImportLogLifecycle.recordFailure(
                    "gate.blocked",
                    "reason" to plan.reason.name,
                    "stage" to session.stage.name,
                )
                WarehouseImportLogLifecycle.failIfOpen("blocked:${plan.reason.name}")
                // 闸门拒绝发生在脚本窗口之外：这里也要把终稿落盘，否则 last.txt 还是 running。
                persistImportLog()
                // 回放完成后的自动执行被闸门挡住：覆盖层必须收掉。以前这里只弹 toast，
                // 「回放完成，正在执行导入脚本」就永远停着（W1 / P0-1 第 1 条）；
                // 手动导入没有覆盖层，助手是 no-op。
                finishPlaybackWaitingWithError(message)
            }

            is WarehouseScriptExecutionPlan.Ready -> {
                val check = if (checkOnly) WarehouseCourseCheck(requireNotNull(repository).snapshot) else null
                courseCheck = check
                webConfig = null
                webFirstWeek = null
                retryCourseCheck = checkOnly
                isExecuting = true
                session = session.withStage(WarehouseWebLoginStage.INJECTING_SCRIPT)
                // 新一轮执行前排空上一轮可能还挂着的弹层（正常已被 complete/error/导航排空）。
                cancelPendingDialog("re-execute")
                appliedSectionsSignature = null
                lastImportedPresetSections = emptyList()
                lastImportedPresetSchemeId = null
                lastImportedBaseSchemeName = ""
                scope.launch {
                    // 时刻 B：网页里的上一轮脚本可能还活着。取消回放只停宿主侧的计时与 stage，
                    // **网页里没有取消原语** —— 旧脚本仍在抓数据、仍可能自己弹原生对话框。
                    // 此时直接注入 = 同一页面两个脚本实例并发跑：
                    //   ① 各回一条 courses，`coursesSession` 在解析窗口内挡不住第二条；
                    //   ② 两个实例各弹一次 confirm，第二条会被「同刻已有挂起」的兜底**自动答 true**
                    //      —— 用户从没见过的那句确认被原生替他点了。
                    // 所以注入前先问网页里的运行哨兵（wrapper 置位、脚本收尾时复位），为真就跳过本轮。
                    if (evalJsNormalized(WAREHOUSE_IMPORT_RUNNING_PROBE_JS) == "true") {
                        Log.w(LOG_TAG, "execute import skipped: previous script instance still running")
                        val message = WarehouseStrings.courseImportScriptStillRunning.text
                        WarehouseImportLogLifecycle.recordFailure("script.previous-instance-running")
                        WarehouseImportLogLifecycle.failIfOpen("previous-script-running")
                        endScriptWindow(message)
                        // 回放等课程阶段的「上一轮脚本还活着」也是失败出口之一：
                        // 只弹 toast 的话覆盖层会一直转（W1 / P0-1 同类）。
                        finishPlaybackWaitingWithError(message)
                        appSnackbar.show(message)
                        isExecuting = false
                        return@launch
                    }
                    val loaded = withContext(Dispatchers.IO) {
                        debugScript?.let { WarehouseLoad.Ok(it, "custom-debug", 0) } ?: service.loadAdapterScript(school, adapter)
                    }
                    if (check != null && courseCheck !== check) {
                        isExecuting = false
                        return@launch
                    }
                    when (loaded) {
                        is WarehouseLoad.Ok -> {
                            // 对齐 Dart：脚本外面要包一层 AndroidBridge / shiguangBridge 垫片，
                            // 否则上游脚本找不到桥对象会直接抛错。
                            importPage = controller.liveUrl().orEmpty()
                            controller.injectJavaScript(
                                warehouseImportScriptWrapper(
                                    script = loaded.value,
                                    confirmText = WarehouseStrings.confirmImportAction.text,
                                ),
                            )
                            session = session.withStage(WarehouseWebLoginStage.EXECUTING)
                            scriptActive = true
                            // 执行预算：脚本挂死时必须有反馈，且要能把 stage 放回
                            // LOADED（否则用户连重试都被闸门拒掉）。
                            armImportTimeout()
                        }

                        is WarehouseLoad.Failed -> {
                            Log.w(
                                LOG_TAG,
                                "adapter script load failed code=${loaded.code} attempts=${loaded.attempts}",
                            )
                            // 脚本没拉下来 = 这一轮的真实失败原因，必须进日志（以前只有 Log.w，
                            // 用户导出后只看得到 table 头和一个 running）。
                            WarehouseImportLogLifecycle.recordFailure(
                                "script.load-failed",
                                "detail" to loaded.code,
                                "attempts" to loaded.attempts.toString(),
                            )
                            WarehouseImportLogLifecycle.failIfOpen("script-load-failed")
                            // 拉脚本失败也走统一收尾：stage 回到 LOADED（页面本身是好的），
                            // 网络恢复后用户可以直接再点一次，不用先刷新页面。
                            //
                            // 文案带出**试过哪些源**（2026-11-10 用户报「不知道选了哪个」）：
                            // attempts + 偏好快照能还原「GitHub 直连 / GitCode 渠道 + N 个镜像」，
                            // 比原来那句光秃秃的「脚本执行失败」能指导处置（换网络还是换渠道）。
                            val message = warehouseScriptLoadFailedMessage(fetchOptions, loaded.attempts)
                            endScriptWindow(message)
                            // 回放等课程阶段拉脚本失败：覆盖层收掉再提示（以前只 toast，
                            // 覆盖层永远停在「正在执行导入脚本」——W1 / P0-1 第 1 条）。
                            finishPlaybackWaitingWithError(message)
                            appSnackbar.show(message)
                        }
                    }
                    isExecuting = false
                }
            }
        }
    }

    /**
     * 一批提示（导入完成常同时给「已导入 N 门」+「已跳过 M 条」两句）。
     *
     * 合成一条发出：提示出口是「后到顶掉前到」的口径（见 AppSnackbarController），
     * 逐条发只会剩下最后一句，前一句用户永远看不到。
     */
    fun showToasts(messages: List<String>) {
        val text = messages.filter { it.isNotBlank() }.joinToString("\n")
        if (text.isNotEmpty()) appSnackbar.show(text)
    }

    // ---- 超时弹窗的两个真按钮 ----
    // 刻意都排在这里：它们要调 executeImportScript / retryMacroPlayback，而 Kotlin 的局部
    // 函数**先声明后使用**，放在这两个函数之前等于编译不过。

    /**
     * 超时弹窗的「重试」：回到**同一条**既有重试口径，不另开新路。
     *
     * 回放会话里重跑回放（[retryMacroPlayback]：重载入口地址 + 从头回放）；手动导入则重新
     * 执行导入脚本（[executeImportScript]：超时收尾已把 stage 放回 LOADED，闸门是开的）。
     */
    fun retryAfterExecutionTimeout() {
        showExecutionTimeoutDialog = false
        val record = playbackMacroRecord
        if (record != null && playbackUiState != null) {
            retryMacroPlayback()
        } else {
            executeImportScript(checkOnly = retryCourseCheck)
        }
    }

    /**
     * 超时弹窗的「改用手动导入」：放弃脚本这条路，**重进登录页且不带任何自动动作**。
     *
     * 复用的就是列表页那条既有路径（[WarehouseRoutes.WEB_LOGIN]）：交接件只带「学校 + 适配器」，
     * 不带 `autoRecordMacro` / `playbackMacro` ⇒ 新页面不会自动开录、也不会自动回放，
     * 用户自己在网页上手动完成这次导入。先停掉这一轮的计时与回放，免得旧协程跟着带进新页。
     */
    fun switchToManualImportAfterTimeout() {
        showExecutionTimeoutDialog = false
        playbackWaitingForCourses = false
        autoExecuteRequested = false
        cancelMacroPlayback()
        WarehouseImportHandoff.publish(school, adapter)
        onOpenPage(WarehouseRoutes.WEB_LOGIN)
    }

    // ---- 登录态观察（「记住账号 / 密码」的数据源，对齐 Dart `_handleLoginStateMessage`）----

    /**
     * `loginState`：页面里的观察脚本回传「用户正在敲的账号密码 + 有没有密码框」。
     *
     * 只更新**候选账号**（内存），不落盘、不进日志（里面有口令）；同时按当前页 host
     * 重算自动填充权限——跨站页面永远拿不到填充资格（钓鱼页防护）。
     */
    fun handleLoginState(raw: String) {
        val snapshot = warehouseLoginStateSnapshot(raw) ?: return
        val liveUrl = controller.liveUrl() ?: session.currentUrl
        // 登录提交后的新页面也会立刻 collect() 一次（通常没有密码框 ⇒ 空口令）。
        // 已提交、未作答的候选由模型层钉住，否则「记住密码」卡片会闪一下就消失。
        val incoming = WarehouseRememberedLogin(
            username = snapshot.username,
            password = snapshot.password,
            // 采集当时就带密码框 = 当前真在登录页：把宿主 host 一起记下。
            // 卡片会活到跳转之后，保存时不能再按「当时页面」算 host：统一认证常从
            // `cas.x` 跳到 `jw.x`，按跳转后的页面绑会让下次在登录页的填充永远被门禁拒掉。
            host = if (snapshot.hasPasswordField) warehouseUrlHost(liveUrl) else "",
        )
        val candidate = warehouseLoginCandidateAfterState(
            previous = session.candidateAccount,
            incoming = incoming,
            hasLoginAttempt = session.hasLoginAttempt,
            hasPromptedSave = session.hasPromptedSave,
        )
        session = session.copy(
            candidateAccount = candidate,
            hasPasswordField = snapshot.hasPasswordField,
            autofillHostAllowed = autofillAllowedOn(liveUrl, storedLogin),
        )
    }

    /** `loginAttempt`：用户真的点了登录 / 提交表单——从现在起才问「要不要记住密码」。 */
    fun handleLoginAttempt() {
        finishedProbeUrl = null
        probe = probe.invalidate()
        if (session.hasLoginAttempt) return
        savePromptDocumentKey = warehouseDocumentKey(controller.liveUrl() ?: session.currentUrl)
        session = session.copy(hasLoginAttempt = true)
    }

    /** 「自动填充」：把记住的凭据填进页面；**先过站点门禁**，跨站一律拒绝。 */
    fun fillRememberedLogin() {
        val login = storedLogin
        if (login == null) {
            session = session.copy(hasPromptedAutofill = true)
            return
        }
        val liveUrl = controller.liveUrl() ?: session.currentUrl
        if (!autofillAllowedOn(liveUrl, login)) {
            // 钓鱼页 / 换站：宁可什么都不填，也不把口令送出去。
            Log.w(LOG_TAG, "autofill refused: current host is not the credential's bound host")
            session = session.copy(hasPromptedAutofill = true)
            return
        }
        controller.injectJavaScript(warehouseAutofillLoginScript(login))
        session = session.copy(hasPromptedAutofill = true)
    }

    /** 「暂不填充」：只记下问过，别一直追着问。 */
    fun dismissAutofillPrompt() {
        session = session.copy(hasPromptedAutofill = true)
    }

    /**
     * 「记住并自动填充」：候选凭据绑**采集时**的站点 host 后加密落盘。
     *
     * 回填自带来源校验：卡片会活到跳转之后，只有当前文档仍是触发卡片的那一页
     * （[savePromptDocumentKey]）且这页确实还有密码框时才注入，避免在登录后的
     * 落地页把学号写进搜索框 / 个人中心表单（发布版弹模态框时人还在登录页，
     * 所以它没有这个后置问题）。
     */
    fun saveRememberedLogin() {
        val candidate = session.candidateAccount
        val liveUrl = controller.liveUrl() ?: session.currentUrl
        val promptKey = savePromptDocumentKey
        if (candidate.username.isEmpty() || candidate.password.isEmpty()) {
            session = session.copy(hasPromptedSave = true)
            // 页面上还没填账号/密码（菜单「记住当前输入」被点、或卡片弹出后用户把输入
            // 清空了）：给一句实话，否则点了没反应（发布版 `noUsernameOrPasswordRecognized`）。
            appSnackbar.show(WarehouseStrings.noUsernameOrPasswordRecognized.text)
            return
        }
        // 已绑定的 host 保持不变（同一份凭据不因为换了子域就悄悄改绑）；新凭据绑当前页 host。
        val bound = if (candidate.host.isNotEmpty()) {
            candidate
        } else {
            candidate.copy(host = warehouseUrlHost(liveUrl))
        }
        session = session.copy(
            hasPromptedSave = true,
            // 作答即结束这次「登录尝试」：把口令从会话状态里抹掉，并记下「自动填充问过」，
            // 免得卡片刚消失又弹一张「要不要帮你填」。
            hasLoginAttempt = false,
            hasPromptedAutofill = true,
            candidateAccount = candidate.copy(password = ""),
        )
        scope.launch {
            withContext(Dispatchers.IO) { rememberedStore.saveRememberedLogin(adapter.id, bound) }
            storedLogin = bound
            session = session.copy(rememberedAccount = bound)
            val nowUrl = controller.liveUrl() ?: session.currentUrl
            if (session.hasPasswordField &&
                promptKey != null &&
                promptKey == warehouseDocumentKey(nowUrl) &&
                autofillAllowedOn(nowUrl, bound)
            ) {
                controller.injectJavaScript(warehouseAutofillLoginScript(bound))
            }
            appSnackbar.show(WarehouseStrings.rememberedCurrentLoginSuccess.text)
        }
    }

    /** 「不记住」：这次不问而已；盘上已有的凭据保持原样（清除是另一条明确动作）。 */
    fun dismissSavePrompt() {
        session = session.copy(
            hasPromptedSave = true,
            // 作答即结束这次尝试：口令不再留在会话状态里，也不再追问自动填充。
            hasLoginAttempt = false,
            hasPromptedAutofill = true,
            candidateAccount = session.candidateAccount.copy(password = ""),
        )
    }

    /**
     * 「清除已记住账号」：菜单里的显式动作（发布版 `_clearRememberedLogin`）。
     *
     * 为什么必须有：换号、借别人电脑、教务密码改过之后，用户没有别的入口把密文凭据
     * 删掉——存储层的 [WarehouseRememberedLoginStore.clearRememberedLogin] 之前全仓
     * 没有调用方（2026-11-10 审核「已记住账号没有管理入口」）。
     */
    fun clearRememberedLogin() {
        scope.launch {
            withContext(Dispatchers.IO) { rememberedStore.clearRememberedLogin(adapter.id) }
            storedLogin = null
            session = session.copy(
                rememberedAccount = null,
                // 清完不追问自动填充：否则卡片刚消失又弹一句「要不要帮你填」。
                hasPromptedAutofill = true,
            )
            appSnackbar.show(WarehouseStrings.clearedRememberedLoginSuccess.text)
        }
    }

    /** 菜单「复制当前地址」：与顶栏那颗「更多」同一份来源（liveUrl 优先，其次会话地址）。 */
    fun copyCurrentWarehouseUrl(): Boolean {
        val url = controller.liveUrl() ?: session.currentUrl
        if (url.isBlank()) {
            toastUnavailable(appSnackbar, "copy address: empty current url")
            return false
        }
        copyTextToClipboard(context, "warehouse-current-url", url)
        appSnackbar.show(WarehouseStrings.copiedCurrentAddress.text)
        return true
    }

    /**
     * 「更多」菜单「复制网页调试报告」（2026-12-28 用户要求）：现场采一次当前网页几何/样式/命中栈，
     * 连同原生 WebView 尺寸缩放与近期日志组装成 AI 可直接阅读的脱敏报告复制到剪贴板。
     * 1.5s 超时兜底：若页面 JS 主线程卡死导致 `evaluateJavaScript` 不回调，照样复制原生状态与日志。
     */
    fun copyWebDebugReport(
        authorize: (() -> com.mutx163.qingyu.pages.ai.AiOperationResult.Failed?)? = null,
        onCopied: ((Boolean) -> Unit)? = null,
    ) {
        val safeSessionUrl = stripWarehouseUrlQuery(session.currentUrl)
        val pageContext = listOf(
            "sessionStage=${session.stage.name}",
            "sessionUrl=$safeSessionUrl",
            "loadingProgress=${controller.loadingProgress}",
            "sessionError=${session.errorMessage?.take(120) ?: "none"}",
        ) + controller.nativeWebViewDebugInfo().map { (k, v) -> "$k=$v" }
        val recentLogs = WarehouseImportLog.snapshot().runs
            .flatMap { it.entries }
            .sortedBy { it.tsMs }
            .takeLast(40)
            .map { WarehouseImportLogView.formatEntryLine(it) }
        var finished = false
        val deliver: (String?) -> Unit = deliver@{ json ->
            if (!finished) {
                finished = true
                val denied = try { authorize?.invoke() } catch (_: CancellationException) {
                    onCopied?.invoke(false)
                    return@deliver
                }
                if (denied != null) { onCopied?.invoke(false); return@deliver }
                val report = buildWarehouseWebDebugReport(json, pageContext, recentLogs)
                copyTextToClipboard(context, "qingyu-web-debug-report", report)
                appSnackbar.show(WarehouseStrings.webDebugReportCopiedTip.text)
                onCopied?.invoke(true)
            }
        }
        controller.evaluateJavaScript(WAREHOUSE_DEBUG_SNAPSHOT_JS, deliver)
        scope.launch {
            delay(1_500L)
            deliver(null)
        }
    }

    fun cancelCoursesImport(interrupted: Boolean = false) {
        if (importWriting) return
        confirmation?.cancel()
        attempt++
        coursesSession = null
        coursesFinalizePlan = null
        // 第三步（节次补齐确认）取消落在「导入已中断」，与旧版 capacity 路径同文案。
        val message = if (interrupted) {
            WarehouseStrings.importInterruptedStatus.text
        } else {
            WarehouseStrings.importCancelledStatus.text
        }
        // 回放等课程期间用户取消确认：覆盖层必须从 EXECUTING_IMPORT 收掉——发布版
        // 三条取消路径（覆盖/更新、开学日/首周、节次补齐）都走 `_showMacroReplayImportError`；
        // 这里以前只清等待标志，覆盖层会永远停在「正在执行导入脚本」（W1 / P0-1 第 2 条）。
        // 助手同时复位等待/自动执行标志——其后到达的 complete 走 IGNORE，不把取消翻成
        // 成功（N10 的定局口径）。
        finishPlaybackWaitingWithError(message)
        // 用户中止 = 这一轮正常结束（不是失败）：日志按 cancelled 收口，别留 running。
        WarehouseImportLogLifecycle.endIfOpen("cancelled")
        // 取消也是「执行窗口结束」：走统一收尾，stage 回 LOADED，用户可以直接重试。
        endScriptWindow()
        Log.i(LOG_TAG, "courses import cancelled by user interrupted=$interrupted")
        showToasts(listOf(message))
        onConfirmationCancelled?.invoke()
    }

    /** 完成提示（Done 文案口径与旧写回层一致，计数来自本次会话）。 */
    fun doneMessagesFor(plan: WarehouseCoursesImportSession, importedCount: Int): List<String> {
        val messages = mutableListOf<String>()
        messages.add(
            when {
                importedCount == 0 -> WarehouseStrings.importNoCourseChanges.text
                !plan.draft.showImportChoice || plan.draft.replaceExisting ->
                    WarehouseStrings.importOverwriteCount.filled("count", importedCount.toString())
                else -> WarehouseStrings.importUpdatedCount.filled("count", importedCount.toString())
            },
        )
        if (plan.droppedCount > 0) {
            messages.add(
                WarehouseStrings.importCourseRecordsDropped.filled(
                    "imported" to plan.receivedCount.toString(),
                    "dropped" to plan.droppedCount.toString(),
                ),
            )
        }
        if (plan.weeksTrimmedCount > 0) {
            messages.add(
                WarehouseStrings.importCourseWeeksTrimmed.filled("count", plan.weeksTrimmedCount.toString()),
            )
        }
        return messages
    }

    fun finalizeCoursesImport(review: ImportReviewConfirmation) {
        if (importWriting) return
        val repo = repository ?: return
        val plan = coursesSession ?: return
        val writer = confirmation ?: return
        coursesFinalizePlan = null
        // 课程已收齐、开始落盘：本轮脚本窗口到此结束（stage 回 LOADED，可再次导入）。
        endScriptWindow()
        // 脚本阶段到此为止：写盘有自己的成败收尾（Done / Failed 两个分支都在下面），
        // 别再让「脚本没回课程」的预算兜底挂在头上——写盘超过预算会误报失败，
        // 而课程其实已经收齐了（W1 / P0-1 第 3 条）。
        cancelImportTimeout()
        // 写盘窗口置位：页面据此换「导入中……」并禁用主按钮（发布版 `_isExecutingImport`
        // 一直保持到写成功）。成败都在 finally 清。
        importWriting = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    WarehouseCoursesImportApply.apply(writer, review, plan.randomColorsEnabled)
                }
                when (result) {
                    is WarehouseCoursesImportApply.Result.Done -> {
                        coursesSession = null
                        attempt++
                        if (macroState == WarehouseMacroActionState.RECORDING) {
                            macroDialogResponses["replaceExisting"] = review.mode == ImportReviewMode.Replace
                            macroDialogResponses["semesterConfig"] = mapOf(
                                "startDate" to review.semesterStartDate.toLocalDate().toString(),
                                "firstCourseWeek" to plan.draft.calendar.weekOffset + 1,
                                "weekCount" to review.semesterWeekCount,
                            )
                        }
                        // 课程真的落库了才记「最近使用」（发布版 Dart:2504 同位：`addRecentSchool`
                        // 在 importedCount 判定之前）。点学校即记会把误点也顶进 ★ 分组；
                        // 这里不阻塞主流程（独立协程，写失败不改变导入结果）。
                        scope.launch {
                            withContext(Dispatchers.IO) { prefs.recordRecentSchool(school.id) }
                        }
                        if (result.importedCount > 0 && (aiSessionId == null ||
                            aiAuthorize?.invoke() == null && repo.snapshot.activeProfileId == selectedId)) {
                            courseChecks?.offerBinding(school, adapter, importPage)
                        }
                        Log.i(LOG_TAG, "courses import done importedCount=${result.importedCount}")
                        // 轻屿专属教学楼/校区作息：必须在课程落库之后套用（课程教室分组据此把每门课分到对应作息）。
                        // 必须在 onImported() 离开页面前完成；失败只记日志，绝不把已成功导入的课程翻成失败。
                        val qingyuOnlyFile = adapter.timeSchemesFile
                        if (qingyuOnlyFile.isNotEmpty()) {
                            try {
                                val scriptSections = lastImportedPresetSections.ifEmpty {
                                    repo.snapshot.settings.sections
                                }
                                val qoResult = withContext(Dispatchers.IO) {
                                    val fetched = service.fetchQingyuOnlyFile(school, qingyuOnlyFile)
                                    if (fetched is WarehouseLoad.Failed) {
                                        recordSharedStep("school_time_schemes", "failed", mapOf("code" to fetched.code))
                                        return@withContext QingyuOnlyApplyResult.Failed(fetched.code)
                                    }
                                    applyQingyuOnlyTimeSchemesJson(
                                        repository = repo,
                                        jsonText = (fetched as WarehouseLoad.Ok).value,
                                        scriptSections = scriptSections,
                                        schoolId = school.id,
                                        beforeWrite = { authorizeSharedWrite()?.code },
                                        onSaved = { step, details -> recordSharedStep("school_time_schemes:$step", "saved", details) },
                                    ).also { applied ->
                                        when (applied) {
                                            is QingyuOnlyApplyResult.Applied -> recordSharedStep("school_time_schemes", "saved",
                                                mapOf("campusId" to applied.campusId, "schemeCount" to applied.schemeCount, "groupCount" to applied.groupCount))
                                            is QingyuOnlyApplyResult.Skipped -> recordSharedStep("school_time_schemes", "skipped", mapOf("code" to applied.code))
                                            is QingyuOnlyApplyResult.Failed -> recordSharedStep("school_time_schemes", "failed", mapOf("code" to applied.code))
                                            null -> recordSharedStep("school_time_schemes", "skipped")
                                        }
                                    }
                                }
                                Log.i(
                                    LOG_TAG,
                                    "qingyu_only time schemes result=${qoResult?.javaClass?.simpleName ?: "null"}",
                                )
                            } catch (error: Exception) {
                                if (error is CancellationException) throw error
                                recordSharedStep("school_time_schemes", "failed", mapOf("code" to "qingyu_only_apply_exception"))
                                Log.w(LOG_TAG, "qingyu_only time schemes skipped: ${error.javaClass.simpleName}")
                            }
                        }
                        // 写库成功 = 这一轮的真正终点（complete 可能先到或后到，两边都用
                        // endIfOpen，已定局时是 no-op——N10 的「迟到 complete 不改写」）。
                        if (WarehouseImportLogLifecycle.endIfOpen("complete")) persistImportLog()
                        showToasts(doneMessagesFor(plan, result.importedCount))
                        // 普通导入成功（非录制、非回放）：对齐发布版 `navigator.pop(true)`，
                        // 立即离开网页页。录制/回放各有自己的收尾（保存询问 / 完成 sheet），
                        // 不在这里抢跑；`importedCount == 0` 也不返回（发布版同口径）。
                        val playbackFinishing = playbackWaitingForCourses
                        if (result.importedCount > 0 &&
                            macroState != WarehouseMacroActionState.RECORDING &&
                            macroSavePrompt == null &&
                            !macroBusy &&
                            !playbackFinishing
                        ) {
                            onImported()
                        }
                        // 导入成功（写回课程数 > 0）且正在录制：自动完成录制并询问保存
                        // （对齐 Dart `importedCount > 0 && recording → _completeMacroAndPop`）。
                        if (result.importedCount > 0 && macroState == WarehouseMacroActionState.RECORDING) {
                            completeMacroAndPop()
                        }
                        // 回放成功收尾（对齐 Dart `_markMacroImportCompleted`）：记账
                        // （成功计数 +1、scriptPageUrl 更新为本次脱敏地址；**绝不抛**——
                        // 导入已成功，存储异常不能把成功翻成失败）→ 覆盖层切 FINISHED →
                        // 弹「导入完成」sheet（一次性闸置位，其后到达的 complete 一律忽略）。
                        if (playbackWaitingForCourses) {
                            playbackWaitingForCourses = false
                            quickResultHandled = true
                            playbackUiState = WarehousePlaybackUiState.FINISHED
                            finishedScriptStatus = doneMessagesFor(plan, result.importedCount)
                                .joinToString(separator = " ")
                            scope.launch {
                                val scriptPageUrl = sanitizeWarehouseScriptPageUrl(controller.liveUrl() ?: target.loginUrl)
                                val responses = playbackMacroRecord?.dialogResponses.orEmpty() + mapOf(
                                    "replaceExisting" to (review.mode == ImportReviewMode.Replace),
                                    "semesterConfig" to mapOf(
                                        "startDate" to review.semesterStartDate.toLocalDate().toString(),
                                        "firstCourseWeek" to plan.draft.calendar.weekOffset + 1,
                                        "weekCount" to review.semesterWeekCount,
                                    ),
                                )
                                withContext(Dispatchers.IO) {
                                    macroStore.recordSuccessfulImport(
                                        schoolId = school.id,
                                        adapterId = adapter.id,
                                        scriptPageUrl = scriptPageUrl,
                                        dialogResponses = responses,
                                    )
                                }
                                showFinishedSheet = true
                            }
                        }
                    }

                    is WarehouseCoursesImportApply.Result.Failed -> {
                        // 服务码（如节次补不满）过本地化再展示；其余落固定文案。
                        val targetChanged = result.serviceMessage == "import_target_changed"
                        if (targetChanged || playbackWaitingForCourses) {
                            coursesSession = null
                            attempt++
                        }
                        val text = WarehouseStrings.schoolCheckStale.text.takeIf { targetChanged }
                            ?: result.serviceMessage?.let { TimeSchemeServiceMessages.localize(it) }
                            ?: WarehouseStrings.importFailedStatus.text
                        Log.w(LOG_TAG, "courses import failed serviceMessage=${result.serviceMessage}")
                        // 写库失败 = 失败收尾：原因先落 FAILURE（服务码原样、脱敏在 buffer 入队时做）。
                        WarehouseImportLogLifecycle.recordFailure(
                            "import.apply-failed",
                            "service" to (result.serviceMessage ?: "none"),
                        )
                        if (WarehouseImportLogLifecycle.failIfOpen("import-apply-failed")) persistImportLog()
                        showToasts(listOf(text))
                        // 回放等课程期间的写回失败：覆盖层切 ERROR（失败可重试/关闭），
                        // 等待标志复位——其后到达的 complete 走 IGNORE，不再翻成成功。
                        if (playbackWaitingForCourses) {
                            playbackWaitingForCourses = false
                            playbackUiState = WarehousePlaybackUiState.ERROR
                            playbackProgress = playbackProgress?.copy(
                                status = ReplayStepStatus.FAILED,
                                errorMessage = text,
                            )
                        }
                    }
                }
            } finally {
                // 成败都清：写盘失败/抛异常时主按钮不能永久停在「导入中……」。
                importWriting = false
            }
        }
    }

    fun confirmCoursesImport(review: ImportReviewConfirmation) {
        val draft = coursesSession?.draft ?: return
        if (draft.requiredMaxSection > draft.sections.size) {
            coursesFinalizePlan = review
            return
        }
        finalizeCoursesImport(review)
    }

    fun handleCoursesMessage(raw: String) {
        // 发布版对缺 payload 的 courses 按空数组处理（`payload ?? '[]'`），走
        // 「没有可导入课程」的兜底提示；这里以前只留一条日志就 return，回放等课程
        // 时覆盖层会一直转（W1 第 4 条）。两种缺法（键缺失 / 值不是字符串）同待遇。
        val payload = warehouseBridgeCoursesPayload(raw)
        if (payload == null) {
            Log.w(LOG_TAG, "courses message without payload; treated as empty course list")
            // 脚本回了空载荷 = 这一轮拿不到课程，日志按失败定局（以前只有 toast）。
            WarehouseImportLogLifecycle.recordFailure("courses.empty-payload")
            WarehouseImportLogLifecycle.failIfOpen("no-courses")
            val message = WarehouseStrings.noImportableCoursesFromScript.text
            showToasts(listOf(message))
            finishPlaybackWaitingWithError(message)
            return
        }
        val writer = confirmation
        if (writer == null) {
            WarehouseImportLogLifecycle.recordFailure("courses.repository-missing")
            WarehouseImportLogLifecycle.failIfOpen("repository-missing")
            val message = WarehouseStrings.importFailedStatus.text
            showToasts(listOf(message))
            finishPlaybackWaitingWithError(message)
            return
        }
        if (courseParsing || coursesSession != null) {
            // 上一次导入还挂着确认弹层：丢弃新包（对齐旧版模态弹窗期间不收新 courses）。
            Log.w(LOG_TAG, "courses dropped: previous import session still open")
            return
        }
        courseParsing = true
        val recorded = playbackMacroRecord?.takeIf { isMacroReplaying() }?.dialogResponses
        val config = webConfig
        val firstWeek = webFirstWeek
        scope.launch {
            val parsed = withContext(Dispatchers.IO) {
                val decoded = MiniJson.tryParse(payload)
                if (decoded !is List<*>) return@withContext null
                var dropped = 0
                var trimmed = 0
                val courses = WarehouseCourseImportLogic.parse(
                    rawCourses = decoded,
                    idFactory = { UUID.randomUUID().toString() },
                    unknownTeacher = WarehouseStrings.unknownTeacher.text,
                    unknownLocation = WarehouseStrings.unknownLocation.text,
                    maxWeek = MAX_ALLOWED_SEMESTER_WEEK_COUNT,
                ) { reason, _, _ ->
                    when (reason) {
                        WarehouseCourseImportLogic.SkipReason.MALFORMED,
                        WarehouseCourseImportLogic.SkipReason.UNUSABLE,
                        -> dropped += 1

                        WarehouseCourseImportLogic.SkipReason.PARTIAL_WEEKS -> trimmed += 1
                    }
                }
                val colors = ImportRandomColorStore(PrefsKeyValueStore(context)).snapshot()
                val draft = WarehouseCoursesImportApply.review(
                    writer, ImportFlowModel.coursesWithOptionalRandomColors(courses, colors),
                    config, firstWeek, recorded,
                ) ?: return@withContext null
                WarehouseCoursesImportSession(draft, colors.enabled, courses.size + dropped, dropped, trimmed)
            }
            courseParsing = false
            if (parsed == null) {
                // 载荷不是数组：对齐旧版直接报格式错误，不进弹窗。回放等课程时
                // 同属「脚本没给出可用课程」，覆盖层收掉而不是干等预算兜底。
                val message = WarehouseStrings.invalidCourseDataFormat.text
                WarehouseImportLogLifecycle.recordFailure("courses.invalid-payload")
                WarehouseImportLogLifecycle.failIfOpen("invalid-course-data")
                showToasts(listOf(message))
                finishPlaybackWaitingWithError(message)
                return@launch
            }
            val dropped = parsed.droppedCount
            if (parsed.draft.calendar.originalCourses.isEmpty()) {
                // 对齐旧版：解析后一门都没有 → 提示 + 丢弃计数，不进弹窗。
                val message = WarehouseStrings.noImportableCoursesFromScript.text
                WarehouseImportLogLifecycle.recordFailure(
                    "courses.none-importable",
                    "dropped" to dropped.toString(),
                )
                WarehouseImportLogLifecycle.failIfOpen("no-importable-courses")
                val toasts = mutableListOf(message)
                if (dropped > 0) {
                    toasts.add(
                        WarehouseStrings.importCourseRecordsDropped.filled(
                            "imported" to parsed.receivedCount.toString(),
                            "dropped" to dropped.toString(),
                        ),
                    )
                }
                showToasts(toasts)
                finishPlaybackWaitingWithError(message)
                return@launch
            }
            cancelImportTimeout()
            coursesSession = parsed
            if (playbackWaitingForCourses && parsed.droppedCount == 0 && parsed.weeksTrimmedCount == 0) {
                val automatic = WarehouseCoursesImportApply.automaticConfirmation(parsed.draft, recorded)
                if (automatic != null) finalizeCoursesImport(automatic)
            }
        }
    }

    /**
     * 网页对话框降级：给一个确定的默认回答，避免脚本的 Promise 永远悬着。
     * 原生界面可用时（消息能解析成请求且没有别的弹层挂着）不再走这里；
     * 剩余场景：坏载荷 / savePresetTimeSlots 的数组载荷 / 同刻第二条弹层。
     */
    fun handleDialogFallback(raw: String) {
        val answer = warehouseBridgeFallbackAnswer(raw)
        if (answer == null) {
            Log.w(LOG_TAG, "bridge dialog ignored: unsafe requestId or unknown type")
            return
        }
        val script = warehouseBridgeResolveScript(answer.requestId, answer.jsonValue)
        if (script.isEmpty()) return
        controller.injectJavaScript(script)
        // 兜底回答不是用户选的：单独标 fallback=true，日志里一眼能分清「他点的」与「替他的」。
        recordWarehouseBridgeFallback(answer.requestId)
        Log.i(
            LOG_TAG,
            "bridge dialog ${answer.kind.messageType} answered with fallback value",
        )
    }

    /** 网页等待回复才继续发课。此处只接受表单，退出核对不改变原档。 */
    fun handleSaveConfig(action: WarehouseBridgeDialogUserAction.SaveConfig) {
        if (repository == null) {
            answerAndClose(warehouseBridgeSaveConfigAnswer(action.requestId, saved = false))
            showToasts(listOf(WarehouseStrings.saveFailed.text))
            return
        }
        val resolution = warehouseCourseConfigResolution(action.values)
        // 上游会下发本 App 收不下的键（firstDayOfWeek 等）：记执行日志，不静默丢弃
        // （对齐 Dart `_handleSaveCourseConfig` 的 received-but-unsupported 日志）。
        val ignoredKeys = warehouseUnsupportedCourseConfigKeysIn(action.values)
        if (ignoredKeys.isNotEmpty()) {
            Log.i(LOG_TAG, "courseConfig received-but-unsupported keys=$ignoredKeys")
        }
        webConfig = resolution.copy(
            semesterWeekCount = resolution.semesterWeekCount ?: webConfig?.semesterWeekCount,
            semesterStartDate = resolution.semesterStartDate ?: webConfig?.semesterStartDate,
        )
        webFirstWeek = warehouseCourseConfigCoerceInt(action.values["firstCourseWeek"]) ?: webFirstWeek
        answerAndClose(warehouseBridgeSaveConfigAnswer(action.requestId, saved = true))
    }

    fun answerRequest(requestId: String, jsonValue: String, kind: String) {
        val script = warehouseBridgeResolveScript(requestId, jsonValue)
        if (script.isNotEmpty()) {
            controller.injectJavaScript(script)
            // 与 answerAndClose 同一类证据：真回话了才记 resolved。
            recordWarehouseBridgeResolved(requestId)
        }
        Log.i(LOG_TAG, "bridge $kind answered with $jsonValue")
    }

    /**
     * `saveComboSchedule`：上游组合作息方案（必须先成功 `savePresetTimeSlots`）。
     * 成功 resolve `true`；失败 resolve JSON 编码的错误码字符串（JS 桥把它抛成 `Error`，与上游 `.d.ts` 一致）。
     */
    fun handleSaveComboSchedule(raw: String) {
        val request = warehouseComboScheduleRequest(raw)
        if (request == null) {
            // 结构坏了也尽量回话，别让 Promise 永远悬着（不可信 requestId 绝不拼进 JS）。
            val parsed = MiniJson.tryParse(raw) as? Map<*, *>
            val rawId = (parsed?.get("requestId") as? String)?.trim().orEmpty()
            if (isSafeWarehouseBridgeRequestId(rawId)) {
                answerRequest(
                    rawId,
                    MiniJson.encode("warehouse_combo_schedule_invalid_format"),
                    kind = "saveComboSchedule",
                )
            }
            return
        }
        val repo = repository
        if (repo == null || !presetTimeSlotsSavedInSession || lastImportedPresetSections.isEmpty()) {
            Log.w(LOG_TAG, "saveComboSchedule rejected: missing preset time slots in session")
            answerRequest(
                request.requestId,
                MiniJson.encode("warehouse_combo_schedule_base_missing"),
                kind = "saveComboSchedule",
            )
            return
        }
        val baseSections = lastImportedPresetSections
        val baseSchemeId = lastImportedPresetSchemeId
        val baseName = lastImportedBaseSchemeName
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                synchronized(repo) {
                    authorizeSharedWrite()?.let {
                        recordSharedStep("combo_schedule", "skipped", mapOf("code" to it.code))
                        return@synchronized WarehouseComboScheduleWriteBack.PayloadResult.Failed(it.code)
                    }
                    WarehouseComboScheduleWriteBack.applyPayload(
                        repository = repo,
                        payload = request.payload,
                        baseSections = baseSections,
                        baseSchemeId = baseSchemeId,
                        baseSchemeName = baseName,
                        prefs = PrefsKeyValueStore(context),
                    ).also { result ->
                        if (result is WarehouseComboScheduleWriteBack.PayloadResult.Applied) {
                            recordSharedStep("combo_schedule", "saved", mapOf("rules" to result.ruleCount))
                        }
                        if (result !is WarehouseComboScheduleWriteBack.PayloadResult.Applied) {
                            recordSharedStep("combo_schedule", "failed", mapOf("code" to WarehouseComboScheduleWriteBack.failureCode(result)))
                        }
                    }
                }
            }
            if (result is WarehouseComboScheduleWriteBack.PayloadResult.Applied) {
                comboScheduleSavedInSession = true
                Log.i(LOG_TAG, "saveComboSchedule applied rules=${result.ruleCount}")
                answerRequest(request.requestId, "true", kind = "saveComboSchedule")
            } else {
                val code = WarehouseComboScheduleWriteBack.failureCode(result)
                Log.w(LOG_TAG, "saveComboSchedule failed code=$code")
                answerRequest(request.requestId, MiniJson.encode(code), kind = "saveComboSchedule")
            }
        }
    }

    /**
     * `savePresetTimeSlots`：节次数组载荷直接落盘（不是「用户输入」型交互，不弹确认框）。
     * 解析 / 校验 / 落盘全在 [WarehousePresetTimeSlotsWriteBack]，走仓储时间方案写入口；
     * 成功 resolve `true`，任何一步失败 resolve `false` 并提示可读原因（不静默）。
     * 同一份载荷在同一脚本会话内不重复落盘（对齐 Dart 的签名去重，按成功回话）。
     */
    fun handleSavePresetTimeSlots(raw: String) {
        val request = warehousePresetTimeSlotsRequest(raw)
        if (request == null) {
            // 坏结构（坏 JSON / requestId 不可信 / payload 缺失）：按旧降级口径回答
            // （可信 id 回 false；不可信 id 不注入任何东西）。
            handleDialogFallback(raw)
            return
        }
        val repo = repository
        if (repo == null) {
            // 壳没传仓储：作息没落盘，不能回 true 骗脚本（与 saveCourseConfig 同一口径）。
            answerRequest(request.requestId, "false", kind = "savePresetTimeSlots")
            showToasts(listOf(WarehouseStrings.saveFailed.text))
            return
        }
        // 上游顺序约束：saveComboSchedule 成功后本轮禁止再写基础时间（防止覆盖组合作息状态）。
        if (comboScheduleSavedInSession) {
            Log.w(LOG_TAG, "savePresetTimeSlots rejected: combo schedule already applied in session")
            answerRequest(request.requestId, "false", kind = "savePresetTimeSlots")
            return
        }
        val schemeName = WarehouseStrings.warehouseImportedTimeSchemeName
            .filled("schoolName", school.name)
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                WarehousePresetTimeSlotsWriteBack.applyPayload(
                    repository = repo,
                    payload = request.payload,
                    schemeName = schemeName,
                    beforeWrite = { authorizeSharedWrite()?.code },
                    onSaved = { step, details -> recordSharedStep("preset_time:$step", "saved", details) },
                ).also { result ->
                    if (result is WarehousePresetTimeSlotsWriteBack.PayloadResult.Applied) {
                        recordSharedStep("preset_time", "saved", mapOf("schemeId" to result.schemeId, "sectionCount" to result.sectionCount))
                    }
                    if (result !is WarehousePresetTimeSlotsWriteBack.PayloadResult.Applied) {
                        recordSharedStep("preset_time", "failed", mapOf("code" to (result as? WarehousePresetTimeSlotsWriteBack.PayloadResult.Failed)?.errorCode))
                    }
                }
            }
            when (result) {
                is WarehousePresetTimeSlotsWriteBack.PayloadResult.Applied -> {
                    appliedSectionsSignature = result.signature
                    presetTimeSlotsSavedInSession = true
                    lastImportedPresetSections = result.sections
                    lastImportedPresetSchemeId = result.schemeId
                    lastImportedBaseSchemeName = schemeName
                    answerRequest(request.requestId, "true", kind = "savePresetTimeSlots")
                }

                is WarehousePresetTimeSlotsWriteBack.PayloadResult.InvalidFormat -> {
                    answerRequest(request.requestId, "false", kind = "savePresetTimeSlots")
                    showToasts(listOf(WarehouseStrings.invalidSectionTimeFormat.text))
                }

                is WarehousePresetTimeSlotsWriteBack.PayloadResult.NoSectionTimes -> {
                    answerRequest(request.requestId, "false", kind = "savePresetTimeSlots")
                    showToasts(listOf(WarehouseStrings.noSectionTimesToSave.text))
                }

                is WarehousePresetTimeSlotsWriteBack.PayloadResult.Failed -> {
                    val rawReason = result.errorCode
                        ?: result.cause?.javaClass?.simpleName
                        ?: "unknown"
                    Log.w(LOG_TAG, "preset time slots write failed: $rawReason")
                    // 错误码过时间方案服务消息本地化（认不出的码原样返回，不会变空串）；
                    // 异常类名不是 service message 码，保持原文不喂本地化器。
                    val reason = result.errorCode
                        ?.let { TimeSchemeServiceMessages.localize(it) }
                        ?: rawReason
                    answerRequest(request.requestId, "false", kind = "savePresetTimeSlots")
                    showToasts(
                        listOf(
                            WarehouseStrings.saveSectionTimesFailedWithError.filled("error", reason),
                        ),
                    )
                }
            }
        }
    }

    // 首次导入 / 显式「录制导入」入口的自动录制（Dart initState postFrame 的等价位）。
    // 意图消费一次即清：从页面清单直接回到这一页时不应再自动开录制。
    LaunchedEffect(target.loginUrl) {
        if (state.autoRecordMacro) {
            state.autoRecordMacro = false
            startMacroRecording(autoRecord = true)
        }
        // 快捷导入入口（P2）：列表页/课程导入页带来的宏，进页即自动回放
        //（Dart initState postFrame → _startPlayback 的等价位，同样消费一次即清）。
        val pendingReplay = state.playbackMacro
        if (pendingReplay != null) {
            state.playbackMacro = null
            startMacroPlayback(pendingReplay)
        }
    }

    // 回放完成 → 自动执行导入脚本（延迟 500ms，Dart _autoExecuteImportAfterPlayback 同款）。
    // 放在 executeImportScript 声明之后：局部函数没有前向引用。
    LaunchedEffect(playbackUiState) {
        if (playbackUiState == WarehousePlaybackUiState.EXECUTING_IMPORT && autoExecuteRequested) {
            autoExecuteRequested = false
            kotlinx.coroutines.delay(500)
            executeImportScript()
        }
    }

    /**
     * 回放旁路（N6 取用侧）：confirm / prompt / singleSelection 用录制的应答直接
     * resolve，不进挂起弹层；配置表单仅在已确认的同一学期内自动回答。
     *
     * 兜底口径（逐字对齐 Dart §1.5 表）：confirm 未记录**默认 true**（自动化导入
     * 不因旧宏没见过该弹窗而被取消）；prompt 未记录用脚本 defaultValue；
     * singleSelection 未记录/答案过期回退脚本 selectedIndex。
     */
    fun resolveReplayDialogAnswer(record: WarehouseMacroRecord, raw: String) {
        val request = warehouseBridgeDialogRequest(raw)
        if (request == null) {
            handleDialogFallback(raw)
            return
        }
        val type = warehouseBridgeMessageType(raw).orEmpty()
        val key = warehouseDialogResponseKey(
            type,
            MiniJson.tryParse(raw) as? Map<*, *> ?: emptyMap<Any?, Any?>(),
        )
        val recorded = record.dialogResponses[key]
        when (request) {
            is WarehouseBridgeDialogRequest.Confirm ->
                answerRequest(
                    request.requestId,
                    ((recorded as? Boolean) ?: true).toString(),
                    kind = "confirm(replay)",
                )

            is WarehouseBridgeDialogRequest.Prompt ->
                answerRequest(
                    request.requestId,
                    MiniJson.encode((recorded as? String) ?: request.defaultValue),
                    kind = "prompt(replay)",
                )

            is WarehouseBridgeDialogRequest.SingleSelection -> {
                val index = resolveWarehouseRecordedSelectionIndex(
                    recorded = recorded,
                    options = request.options,
                    fallbackIndex = request.selectedIndex,
                ) ?: request.selectedIndex
                answerRequest(request.requestId, index.toString(), kind = "singleSelection(replay)")
            }

            is WarehouseBridgeDialogRequest.SaveConfig -> {
                val values = WarehouseCoursesImportApply.replayCourseConfig(
                    request.fields.associate { it.key to it.value }, record.dialogResponses,
                )
                if (values == null) {
                    pendingDialog = request
                    pauseExecutionBudget()
                    return
                }
                handleSaveConfig(WarehouseBridgeDialogUserAction.SaveConfig(request.requestId, values))
            }
        }
    }

    fun handleBridgeMessage(raw: String) {
        val type = warehouseBridgeMessageType(raw)
        val check = courseCheck
        if (check != null && scriptActive) {
            when (type) {
                "courses" -> { check.receiveCourses(raw); return }
                "toast" -> return
                "saveCourseConfig" -> {
                    val request = warehouseBridgeDialogRequest(raw) as? WarehouseBridgeDialogRequest.SaveConfig
                    if (request == null) handleDialogFallback(raw)
                    if (request != null) {
                        check.acceptConfig(request)
                        answerRequest(request.requestId, "true", type)
                    }
                    return
                }
                "savePresetTimeSlots" -> {
                    val request = warehousePresetTimeSlotsRequest(raw)
                    if (request == null) handleDialogFallback(raw)
                    if (request != null) answerRequest(request.requestId, "true", type)
                    return
                }
                "saveComboSchedule" -> {
                    val request = warehouseComboScheduleRequest(raw)
                    if (request == null) handleDialogFallback(raw)
                    if (request != null) answerRequest(request.requestId, "true", type)
                    return
                }
                "complete" -> {
                    cancelPendingDialog("check complete")
                    WarehouseImportLogLifecycle.endIfOpen("check-complete")
                    endScriptWindow()
                    courseCheckParsing = check
                    scope.launch {
                        val update = withContext(Dispatchers.Default) { check.preview(requireConfirmedStart = false) }
                        if (courseCheckParsing !== check) return@launch
                        courseCheckParsing = null
                        if (update == null) appSnackbar.show(WarehouseStrings.schoolCheckUnavailable.text)
                        if (update != null && update.changes.isEmpty() && update.review.isEmpty()) {
                            appSnackbar.show(WarehouseStrings.schoolCheckUnchanged.text)
                        }
                        if (update != null && (update.changes.isNotEmpty() || update.review.isNotEmpty())) {
                            courseUpdate = update
                        }
                    }
                    return
                }
            }
        }
        when (type) {
            "courses" -> {
                if (scriptActive) {
                    handleCoursesMessage(raw)
                } else {
                    Log.w(LOG_TAG, "courses message dropped outside import execution")
                }
            }

            "toast" -> {
                // 对齐旧版（`_handleBridgeMessage` 的 toast 分支）：正文取脚本给的
                // message 原文，空不弹。脚本「正在获取课表…」「成功导入 N 条」全靠它。
                // 回放期间成功/进度类脚本提示抑制（N9）：完成 sheet / 覆盖层已会
                // 展示结果，不叠两条提示。
                val text = warehouseBridgeMessageText(raw)
                val suppressedByReplay = isMacroReplaying() &&
                    (isWarehouseScriptImportSuccessToast(text) ||
                        isWarehouseScriptImportProgressToast(text))
                if (text != null && !suppressedByReplay) {
                    appSnackbar.show(text)
                }
            }

            "confirm",
            "prompt",
            "singleSelection",
            "saveCourseConfig",
            -> {
                if (!scriptActive) {
                    Log.w(LOG_TAG, "dialog message dropped outside import execution: $type")
                } else {
                    val request = warehouseBridgeDialogRequest(raw)
                    when {
                        // 解析不出界面（坏载荷等）：降级默认值回答。
                        request == null -> handleDialogFallback(raw)

                        // 同刻已有挂起：脚本本应 await 串行；后到的按降级回答，不吞（避免第二个 Promise 挂死）。
                        pendingDialog != null -> {
                            Log.w(LOG_TAG, "bridge dialog $type answered by fallback: another dialog is pending")
                            handleDialogFallback(raw)
                        }

                        else -> {
                            val replayRecord = playbackMacroRecord
                            if (replayRecord != null && isMacroReplaying()) {
                                // 回放旁路（N6 取用侧）：录过的答案直接 resolve，
                                // 不进挂起弹层（门禁后、分发前，对齐方案 §4.12）。
                                resolveReplayDialogAnswer(replayRecord, raw)
                            } else {
                                rememberPendingDialogKey(raw)
                                pendingDialog = request
                                // 弹窗挡住用户了：执行预算从这里开始暂停（用户读多久都不算），
                                // 直到 answerAndClose / cancelPendingDialog 清掉它再恢复。
                                pauseExecutionBudget()
                            }
                        }
                    }
                }
            }

            // savePresetTimeSlots 不是「用户输入」型交互：没有界面可弹，
            // 解析载荷直接落盘并套用（写链路见 WarehousePresetTimeSlotsWriteBack）。
            "savePresetTimeSlots" -> {
                if (!scriptActive) {
                    Log.w(LOG_TAG, "dialog message dropped outside import execution: $type")
                } else {
                    handleSavePresetTimeSlots(raw)
                }
            }
            "saveComboSchedule" -> {
                if (!scriptActive) {
                    Log.w(LOG_TAG, "saveComboSchedule dropped outside import execution")
                } else {
                    handleSaveComboSchedule(raw)
                }
            }

            // 宏录制事件（P1）：门禁已按录制态放行，这里再自检一道（纵深防御，
            // 与 Dart `_handleMacroEvent` 开头的状态判断同口径）。
            "macro:event" -> handleMacroEvent(raw)

            "complete" -> {
                cancelPendingDialog("complete")
                // complete 的处置判定（N10）：saveImportedCourses 在 JS 侧是
                // fire-and-forget，complete 完全可能落在「本轮已定局」之后——
                // 不忽略它，取消掉的导入会在状态栏显示成功。判定顺序：
                // 已定局（执行期已结束）> 回放等课程（只更新状态文字）> 正常收尾。
                val action = warehouseImportCompletionAction(
                    importExecutionActive = scriptActive,
                    macroReplayActive = isMacroReplaying() || playbackWaitingForCourses,
                    playbackWaitingForCourses = playbackWaitingForCourses,
                    quickResultHandled = quickResultHandled,
                )
                when (action) {
                    WarehouseImportCompletionAction.FINALIZE -> {
                        // 脚本报完成 = 本轮执行窗口结束。**必须复位 stage**，
                        // 否则 page 没跳转时 stage 停在 EXECUTING，重执行闸门会一直拒。
                        //
                        // 日志收尾有前提：complete 可能在课程写回**之前**到（saveImportedCourses
                        // 是 fire-and-forget）。还在等用户确认 / 正在写盘时这里不收尾，交给写库
                        // 结果回调；否则 write-back 的条目会落进下一只 auto run（N10 的同一个坑）。
                        if (coursesSession == null && !importWriting && !courseParsing) {
                            WarehouseImportLogLifecycle.endIfOpen("complete")
                        }
                        endScriptWindow()
                        Log.i(LOG_TAG, "bridge complete: finalize")
                    }

                    WarehouseImportCompletionAction.SHOW_STATUS_ONLY -> {
                        // 回放还在等课程：保持执行期（courses 随后到达），complete 本身不动收尾。
                        Log.i(LOG_TAG, "bridge complete during playback waiting for courses: status only")
                    }

                    WarehouseImportCompletionAction.IGNORE -> {
                        Log.i(LOG_TAG, "bridge complete after settlement: ignored")
                    }
                }
            }

            "error" -> {
                cancelPendingDialog("error")
                // 对齐旧版：轻提示显示脚本上报的具体原因，缺省才落到固定文案。
                // 收尾走统一出口：脚本报错也要能把 stage 放回 LOADED 再重试。
                val errorText = warehouseBridgeMessageText(raw)
                    ?: WarehouseStrings.courseImportScriptFailed.text
                Log.w(LOG_TAG, "bridge error reported by adapter script")
                // 脚本自报 error = 失败收尾，原因先落 FAILURE 再定局（endScriptWindow 随后落盘）。
                WarehouseImportLogLifecycle.recordFailure(
                    "bridge.error",
                    "message" to errorText,
                )
                WarehouseImportLogLifecycle.failIfOpen("bridge.error")
                endScriptWindow(errorMessage = errorText)
                // 回放等课程阶段脚本自报 error：同一套错误出口。以前只弹 toast，
                // 覆盖层会永远停在「正在执行导入脚本」（W1 / P0-1 第 1 条）。
                finishPlaybackWaitingWithError(errorText)
                showToasts(listOf(errorText))
            }

            // 登录态观察（记住账号 / 密码）：账号口令只进内存做判定，不落盘、不进日志。
            "loginState" -> handleLoginState(raw)

            "sessionProbe" -> probe = probe.receive(raw, controller.liveUrl() ?: session.currentUrl)

            // 用户点了登录 / 提交表单：从这里起才允许问「要不要记住密码」。
            "loginAttempt" -> handleLoginAttempt()

            else -> Log.i(LOG_TAG, "bridge message type=$type")
        }
    }

    val currentAiControl by androidx.compose.runtime.rememberUpdatedState<suspend (AiWarehouseControl) -> com.mutx163.qingyu.pages.ai.AiOperationResult>({ control ->
        withContext(Dispatchers.Main.immediate) {
            control.authorize?.invoke()?.let { return@withContext it }
            val action = control.action
            val enabled = control.enabled
            aiAuthorize?.invoke()?.let { return@withContext it }
            fun result(status: String) = com.mutx163.qingyu.pages.ai.AiOperationResult.Completed(MiniJson.encode(mapOf(
                "status" to status, "stage" to session.stage.name, "recording" to macroState.name,
                "paused" to recordingPaused, "recordedSteps" to recordedStepsCount, "desktop" to controller.isDesktopMode)))
            when (action) {
                "status" -> result("observed")
                "refresh" -> { controller.reload(); result("reload_requested") }
                "desktop" -> { controller.setDesktopMode(requireNotNull(enabled) { "ai_information_missing" }); result("assigned") }
                "copy_login_url", "copy_script_path" -> {
                    val text = when (action) { "copy_login_url" -> target.loginUrl; else -> WarehouseRepositoryUrls.rawGitHubUrl(WarehouseRepositorySource.DEFAULT, warehouseAdapterScriptPath(school, adapter)) }
                    if (text.isBlank()) return@withContext com.mutx163.qingyu.pages.ai.AiOperationResult.Failed("ai_target_missing", WarehouseStrings.scriptEmpty.text)
                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText(action, text))
                    result("copied").also { control.recordCommitted?.invoke(it) }
                }
                "copy_current_url" -> {
                    if (!copyCurrentWarehouseUrl()) return@withContext com.mutx163.qingyu.pages.ai.AiOperationResult.Failed("ai_target_missing", WarehouseStrings.scriptEmpty.text)
                    result("copied").also { control.recordCommitted?.invoke(it) }
                }
                "copy_web_debug_report" -> {
                    val copied = kotlinx.coroutines.suspendCancellableCoroutine<Boolean> { continuation ->
                        copyWebDebugReport(authorize = check@{
                            if (!continuation.isActive) return@check com.mutx163.qingyu.pages.ai.AiOperationResult.Failed("ai_cancelled", AiStrings.cancelled.text)
                            aiAuthorize?.invoke() ?: control.authorize?.invoke()
                        }, onCopied = { copied ->
                            if (copied) control.recordCommitted?.invoke(result("copied"))
                            if (continuation.isActive) continuation.resumeWith(Result.success(copied))
                        })
                    }
                    if (!copied) return@withContext com.mutx163.qingyu.pages.ai.AiOperationResult.Failed("ai_cancelled", AiStrings.cancelled.text)
                    result("copied")
                }
                "execute_import" -> {
                    if (isExecuting || scriptActive || importWriting || coursesSession != null) return@withContext result("busy")
                    executeImportScript()
                    result(if (isExecuting) "started" else "blocked")
                }
                "record_start" -> { startMacroRecording(false); result(if (macroState == WarehouseMacroActionState.RECORDING) "recording" else "blocked") }
                "record_pause", "record_resume" -> {
                    require(macroState == WarehouseMacroActionState.RECORDING && !macroBusy) { "ai_recording_inactive" }
                    val paused = action == "record_pause"
                    val changed = kotlinx.coroutines.suspendCancellableCoroutine<Boolean> { continuation ->
                        controller.evaluateJavaScript("window.__qingyuMacroRecorderPaused = $paused; window.__qingyuMacroRecorderPaused === $paused;") { value ->
                            if (continuation.isActive) continuation.resumeWith(Result.success(value == "true"))
                        }
                    }
                    require(changed) { "ai_webview_unavailable" }
                    recordingPaused = paused
                    result(if (paused) "paused" else "recording")
                }
                "record_stop" -> {
                    require(macroState == WarehouseMacroActionState.RECORDING && !macroBusy) { "ai_recording_inactive" }
                    stopMacroRecording()
                    snapshotFlow { macroBusy }.first { !it }
                    result(if (macroSavePrompt == null) "empty" else "awaiting_save")
                }
                "record_save" -> {
                    require(macroSavePrompt != null && !macroBusy) { "ai_recording_not_stopped" }
                    val saved = kotlinx.coroutines.suspendCancellableCoroutine<Boolean> { continuation ->
                        saveCurrentMacro(authorize = { aiAuthorize?.invoke() ?: control.authorize?.invoke() }, onCommitted = {
                            control.recordCommitted?.invoke(com.mutx163.qingyu.pages.ai.AiOperationResult.Completed(MiniJson.encode(mapOf("status" to "macro_saved"))))
                        }, onSaved = { saved ->
                            if (continuation.isActive) continuation.resumeWith(Result.success(saved))
                        })
                    }
                    if (!saved) return@withContext com.mutx163.qingyu.pages.ai.AiOperationResult.Failed("ai_save_failed", WarehouseStrings.saveFailed.text)
                    result("saved")
                }
                "record_discard" -> { require(!macroBusy); discardCurrentMacro(); result("discarded") }
                "replay_cancel" -> { cancelMacroPlayback(); result("cancelled") }
                "replay_retry" -> { retryMacroPlayback(); result("retry_requested") }
                "replay_continue" -> { val gate = requireNotNull(pauseGate) { "ai_replay_not_paused" }; gate(true); result("continued") }
                "manual" -> { switchToManualImportAfterTimeout(); result("manual_started") }
                else -> com.mutx163.qingyu.pages.ai.AiOperationResult.Failed("ai_unknown_action", "ai_unknown_action")
            }
        }
    })
    androidx.compose.runtime.DisposableEffect(aiSessionId, selectedId) {
        val registration = aiSessionId?.let { id -> AiWarehouseControls.register(id, aiControlProfileId ?: selectedId) { control -> currentAiControl(control) } }
        onDispose { registration?.close() }
    }

    // ---- 执行窗口的阶段提示（六条 ARB 阶段文案接到现有状态）----
    // 为什么要有这一行字：以前执行期状态行只有一句「等待页面加载」，用户分不清是网页慢、
    // 还是 App 正在等他点确认/选择/输入。暂停模型下「谁在占着时间」正是最该说清的事。
    //
    // 只写一次变化量：每拍都写 state 会让整页 4Hz 重组（WebView 就在里面），所以文本真的变了
    // 才落 state（一个执行窗口通常只变 3~4 次）。ticker 只在执行窗口开着时跑。
    val executionWindowActive = scriptActive || playbackWaitingForCourses
    LaunchedEffect(session.stage, pendingDialog, executionWindowActive) {
        while (true) {
            val hint = warehouseExecutionStageHint(
                stage = session.stage,
                dialogKind = pendingDialog?.kind,
                remainingMs = executionTimer.remainingMs(
                    nowMs = SystemClock.elapsedRealtime(),
                    limitMs = SCRIPT_EXECUTION_TIMEOUT_MS,
                ),
            )
            if (hint?.key != executionStageHint?.key) executionStageHint = hint
            if (!executionWindowActive) break
            delay(EXECUTION_TIMER_POLL_INTERVAL_MS)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        WarehouseWebLoginPage(
            // 对齐发布版（Dart `title: const SizedBox.shrink()`）：校名一律被截成两三个字，
            // 顶栏不再显示；网页页头本身就有学校名，返回上一级也能看到。
            title = "",
            sessionState = session.withSessionProbe(
                probe,
                eligible = probeEnabled && warehouseSessionOrigin(session.currentUrl) == probeOrigin,
            ).copy(
                macroState = macroState,
                recordedStepsCount = recordedStepsCount,
            ),
            webViewController = controller,
            trustedLoginUrls = trustedLoginUrls,
            foregroundReplayActive = isMacroReplaying(),
            importWriting = importWriting,
            executionStageHint = executionStageHint?.text,
            onBack = {
                // 用户主动离开：还开着的 run 按 left-page 收口，不把 running 丢给下一次打开。
                if (WarehouseImportLogLifecycle.endIfOpen("left-page")) persistImportLog()
                if (macroSavePrompt != null || macroState == WarehouseMacroActionState.RECORDING) recordImportFact(mapOf("macroStatus" to "cancelled"))
                onBack()
            },
            onWebProgress = { progress ->
                session = session.withProgressStage(progress)
            },
            onWebPageStarted = { url ->
                finishedProbeUrl = null
                probe = probe.navigating(url)
                // 新导航会重建 JS 上下文：上一轮的脚本窗口随之结束。
                // 挂着的对话框先按「取消」回话（旧 JS 上下文若还活着能收到，收不到也无害）。
                cancelPendingDialog("page navigation")
                // 导航一开始就置真：`endScriptWindow` 据此只落 LOADING（闸门关着），
                // 不让脚本注入到即将被销毁的旧文档（否则用户白等 30 秒才见一条 timeout）。
                pageNavigating = true
                // 换文档 = 旧脚本上下文没了：这一轮按 page-navigation 收口（否则它永远 running）。
                // 课程写回还挂着时先不收——结果随后会到，由写库结果回调收尾。
                if (coursesSession == null && !importWriting && !courseParsing) {
                    WarehouseImportLogLifecycle.endIfOpen("page-navigation")
                }
                // 旧脚本窗口的执行预算必须一起停：否则计时在下一拍还会替新页面误报超时。
                // 走统一收尾（导航中 → 只落 LOADING），加载完/失败由下面两个回调推进。
                endScriptWindow()
                appliedSectionsSignature = null
                session = session.copy(
                    currentUrl = url,
                    stage = WarehouseWebLoginStage.LOADING,
                    errorMessage = null,
                    // 换页 = 换了一组输入框：「问过没有」全部作废，自动填充权限在页面
                    // 加载完/收到 loginState 时按新 host 重算（Dart 在 `_onPageStarted`
                    // 里同样重置 `_hasPromptedAutofill`）。
                    //
                    // candidateAccount / hasLoginAttempt **不清**（2026-11-07 用户实报
                    // 「第一次输密码不弹记住密码」）：填完账号密码点「登录」会触发表单
                    // 提交 ⇒ 跳转 ⇒ 新页面，`loginAttempt` 常在新文档注入观察脚本
                    // **之前/同时**到达，候选账号也往往来不及在新页面重采。这时清零的
                    // 后果：门禁收到 loginAttempt 时 `hasLoginAttempt` 又是 false、
                    // 候选是空的 ⇒ 「记住密码」卡片永远不出现。Dart 只重置
                    // `_hasPromptedAutofill`（`onPageStarted`，:390），
                    // `_latestLoginCandidate` / `_hasPromptedSave` 都留在内存里等
                    // `_handleLoginAttempt` 消费——同口径保留。
                    hasPasswordField = false,
                    hasPromptedAutofill = false,
                    autofillHostAllowed = false,
                )
            },
            onWebPageFinished = { url ->
                // 导航结束：闸门恢复由 stage 决定（正常推进到 LOADED，报过错则保留 ERROR）。
                pageNavigating = false
                // 主框架报过错之后平台仍会回调 finished；不要把 ERROR 覆盖回 LOADED，
                // 否则用户看到的错误一闪就没（真正的新导航会先经过 onPageStarted 重置为 LOADING）。
                session = if (session.stage == WarehouseWebLoginStage.ERROR) {
                    session.copy(currentUrl = url)
                } else {
                    session.copy(
                        currentUrl = url,
                        stage = WarehouseWebLoginWebState.stageForProgress(100),
                        errorMessage = null,
                    )
                }
                // 录制中每个页面加载完都重注入录制 JS（安装哨兵让重复注入变 no-op；
                // 新导航重建 JS 上下文，不重注入的话后几页收不到任何事件——Dart 同款）。
                if (macroState == WarehouseMacroActionState.RECORDING) {
                    controller.injectJavaScript(WarehouseMacroRecorderJs.INJECT_SCRIPT)
                }
                // 登录态观察脚本（**记住账号/密码的数据源**）：每页加载完注入一次，
                // 脚本自带 `__qingyuLoginWatcherInstalled` 哨兵，重复注入是 no-op。
                // 不注入就没有候选账号 ⇒ 保存提示永远不会问（这正是「记住密码」以前整条失效的原因）。
                finishedProbeUrl = url.takeIf { session.stage != WarehouseWebLoginStage.ERROR }
                if (probeEnabled) advanceProbe(probe)
                controller.injectJavaScript(WarehouseLoginWatcherJs.INSTALL_SCRIPT)
                // 页面换站后立刻重算自动填充权限：跨站必须收回（钓鱼页防护）。
                session = session.copy(
                    autofillHostAllowed = autofillAllowedOn(url, storedLogin),
                )
            },
            onWebError = { error ->
                finishedProbeUrl = null
                probe = probe.invalidate()
                // 加载失败也算导航结束：别让「导航中」的标志永远挂着把闸门锁死。
                pageNavigating = false
                if (courseCheck != null || courseCheckParsing != null) {
                    cancelPendingDialog("web error")
                    WarehouseImportLogLifecycle.failIfOpen("web-error")
                    endScriptWindow()
                }
                val message = WarehouseWebLoginWebState.errorText(error) { key ->
                    when (key) {
                        WarehouseStrings.importCleartextBlockedHint.key ->
                            WarehouseStrings.importCleartextBlockedHint.text

                        else -> null
                    }
                }
                session = session.copy(
                    stage = WarehouseWebLoginWebState.stageForError(),
                    errorMessage = message,
                )
            },
            onWebBridgeMessage = { raw ->
                // 能走到这里的消息已经过页面的 §6.2 门禁（UI 类消息只在 EXECUTING 放行）。
                // 数据回传（courses）与对话框分发在这里处理；正文不进日志（课表里有学号/课表内容）。
                handleBridgeMessage(raw)
            },
            onMoreOptions = { showMoreMenu = true },
            onMoreAnchorChanged = { anchor, icon ->
                moreMenuAnchor = anchor
                moreMenuIcon = icon
            },
            // ---- 记住账号 / 密码的四条回调（以前全是页面默认空实现 ⇒ 两张卡永远不出现）----
            onAutofillLogin = { fillRememberedLogin() },
            onDismissAutofill = { dismissAutofillPrompt() },
            onSaveRememberedLogin = { saveRememberedLogin() },
            onDismissSaveLogin = { dismissSavePrompt() },
            onToggleMacroRecording = {
                if (macroState == WarehouseMacroActionState.RECORDING) {
                    stopMacroRecording()
                } else {
                    startMacroRecording(autoRecord = false)
                }
            },
            onExecuteImport = { executeImportScript() },
            // 执行日志：入口在顶栏「更多」菜单里（与超时弹窗共用同一个面板状态——
            // 同一页，不是两个入口两套实现）。
            showImportLog = showImportLog,
            onCloseImportLog = { showImportLog = false },
        )

        // 网页对话框原生界面（F32）：挂在页面之上，常驻组合、show 由 pendingDialog 驱动。
        WarehouseBridgeDialogHost(
            request = pendingDialog,
            onAction = { action ->
                when (action) {
                    is WarehouseBridgeDialogUserAction.SaveConfig -> handleSaveConfig(action)

                    is WarehouseBridgeDialogUserAction.Dismiss -> {
                        val pending = pendingDialog
                        // requestId 对得上才答：弹层已换人时旧动作作废（脚本 requestId 唯一）。
                        if (pending != null && pending.requestId == action.requestId) {
                            // 录制态：confirm 的取消也记成 false（Dart 同口径）；
                            // prompt / 单选的取消不记（Dart 只在结果非 null 时存）。
                            if (pending is WarehouseBridgeDialogRequest.Confirm) {
                                recordMacroDialogResponse(false)
                            }
                            answerAndClose(warehouseBridgeDialogCancelAnswer(pending))
                        }
                    }

                    is WarehouseBridgeDialogUserAction.Confirm -> {
                        recordMacroDialogResponse(action.confirmed)
                        answerAndClose(warehouseBridgeConfirmAnswer(action.requestId, action.confirmed))
                    }

                    is WarehouseBridgeDialogUserAction.Prompt -> {
                        recordMacroDialogResponse(action.text)
                        answerAndClose(warehouseBridgePromptAnswer(action.requestId, action.text))
                    }

                    is WarehouseBridgeDialogUserAction.Selection -> {
                        // 录制存「所选项文字」不存下标（Dart 同款：选项顺序变了也不会选错）。
                        val pending = pendingDialog
                        if (pending is WarehouseBridgeDialogRequest.SingleSelection &&
                            action.index in pending.options.indices
                        ) {
                            recordMacroDialogResponse(pending.options[action.index])
                        }
                        answerAndClose(warehouseBridgeSelectionAnswer(action.requestId, action.index))
                    }
                }
            },
        )

        WarehouseSchoolCourseUpdateSheet(
            update = courseUpdate,
            onDismiss = { courseUpdate = null },
            onApply = { selected ->
                val update = requireNotNull(courseUpdate)
                val repo = requireNotNull(repository)
                courseUpdate = null
                importWriting = true
                scope.launch {
                    try {
                        val result = withContext(Dispatchers.IO) { repo.applySchoolCourseUpdate(update, selected) }
                        appSnackbar.show(when (result) {
                            SchoolCourseApply.APPLIED -> WarehouseStrings.schoolCheckApplied.text
                            SchoolCourseApply.STALE -> WarehouseStrings.schoolCheckStale.text
                            SchoolCourseApply.UNCHANGED -> WarehouseStrings.schoolCheckUnchanged.text
                        })
                    } catch (failure: IOException) {
                        courseUpdate = update
                        appSnackbar.show(WarehouseStrings.saveFailed.text)
                    } finally {
                        importWriting = false
                    }
                }
            },
        )
        val importSession = coursesSession
        if (importSession != null && !importWriting) {
            ImportReviewPage(
                draft = importSession.draft,
                onDraftChange = { coursesSession = importSession.copy(draft = it) },
                onBack = { cancelCoursesImport() },
                onConfirm = ::confirmCoursesImport,
            )
        }
        val finalizePlan = coursesFinalizePlan
        WarehouseSectionExpansionDialog(
            show = finalizePlan != null,
            currentSectionCount = importSession?.draft?.sections?.size ?: 0,
            requiredSectionCount = importSession?.draft?.requiredMaxSection ?: 0,
            onConfirm = { finalizePlan?.let(::finalizeCoursesImport) },
            onCancel = { cancelCoursesImport(interrupted = true) },
        )

        // 录制保存询问（P1）：常驻组合、show 由 macroSavePrompt 驱动；
        // 保存 → 构造记录落盘（键与 Dart 同键共读）；取消 → 清状态不留痕。
        val savePrompt = macroSavePrompt
        WarehouseMacroSaveRecordingDialog(
            show = savePrompt != null,
            stepCount = savePrompt?.steps?.size ?: 0,
            autoRecord = savePrompt?.autoRecord ?: false,
            onSave = { saveCurrentMacro() },
            onDiscard = { discardCurrentMacro() },
        )

        // 回放过程覆盖层（P2 / N11）：常驻组合、内容按 uiState 渲染，hidden（null）不出内容。
        WarehouseMacroPlaybackOverlay(
            uiState = playbackUiState.takeIf { importSession == null || importWriting },
            progress = playbackProgress,
            schoolName = school.name,
            adapterName = adapter.adapterName,
            onCancel = { cancelMacroPlayback() },
            onRetry = { retryMacroPlayback() },
            onDismiss = { resetPlaybackUi() },
            onContinueAfterPause = { pauseGate?.invoke(true) },
        )

        // 快捷导入完成 sheet（P2 / N12）：常驻组合、show 由状态驱动；「完成」退页。
        WarehouseQuickImportFinishedDialog(
            show = showFinishedSheet,
            schoolName = school.name,
            adapterName = adapter.adapterName,
            scriptStatus = finishedScriptStatus,
            onDismiss = {
                showFinishedSheet = false
                finishedScriptStatus = null
                resetPlaybackUi()
                onImported()
            },
        )

        // 执行窗口超时弹窗：三颗真按钮（重试 / 改用手动导入 / 查看日志）。
        // 为什么不再用 Toast：超时是「这一轮结束了，你来选下一步」，一句话的 Toast 留不下
        // 任何可点的东西。第三颗「查看日志」接的是 `WarehouseImportLogPage`（与顶栏那颗日志
        // 图标同一个面板），点下去就有东西看，不再是占位的死按钮。
        // 面板展开期间先收起弹窗（否则弹窗压在新面板上）；关闭面板后弹窗状态还在，自动恢复。
        WarehouseExecutionTimeoutDialog(
            show = showExecutionTimeoutDialog && !showImportLog,
            onRetry = { retryAfterExecutionTimeout() },
            onSwitchToManual = { switchToManualImportAfterTimeout() },
            onViewLog = { showImportLog = true },
        )

        // 「更多」菜单（发布版 `HyperosAnchorMenuPopup` 的 Compose 等价形态）：唯一入口是
        // 顶栏最后一颗图标（页面只回调 `onMoreOptions`，凭据动作都留在宿主）。
        // 发布版六项里只接五项：
        // - 「执行导入脚本」已有底栏整宽主按钮，菜单里再来一份就是两套入口；
        // - 「导入执行日志」**在这里**（2026-11-14 用户实报：顶栏单独一颗玻璃球跟同页
        //   其它动作键长得不一样，又多出第二套入口。入口只留这一行 miuix `TextButton`，
        //   顶栏不再画那颗按钮，见 `WarehouseWebLoginPage` 的动作区）；
        // - 记住账号三项正好补上「清除」这个全仓都没有调用方的能力（2026-11-10 审核）。
        // WebView 不参与实时采样；官方玻璃菜单使用不透明底色，保留边缘与阴影。
        GlassTransformPopup(
            backdrop = null,
            show = showMoreMenu,
            anchor = moreMenuAnchor,
            anchorContent = moreMenuIcon,
            onDismissRequest = { showMoreMenu = false },
        ) {
            GlassPopupItem(
                text = WarehouseStrings.schoolCheckAction.text,
                enabled = showMoreMenu && repository != null && !isExecuting && !scriptActive && !importWriting &&
                    !courseParsing && courseCheckParsing == null && coursesSession == null &&
                    coursesFinalizePlan == null && courseUpdate == null && !isMacroReplaying() &&
                    macroState != WarehouseMacroActionState.RECORDING,
                onClick = {
                    showMoreMenu = false
                    executeImportScript(checkOnly = true)
                },
            )
            if (repository?.canUndoSchoolCourseUpdate() == true) {
                GlassPopupItem(
                    text = WarehouseStrings.schoolCheckUndo.text,
                    enabled = showMoreMenu && !isExecuting && !scriptActive && !importWriting && !courseParsing &&
                        courseCheckParsing == null && coursesSession == null && coursesFinalizePlan == null,
                    onClick = {
                        showMoreMenu = false
                        val repo = repository
                        importWriting = true
                        scope.launch {
                            try {
                                val result = withContext(Dispatchers.IO) { repo.undoSchoolCourseUpdate() }
                                appSnackbar.show(WarehouseStrings.schoolCheckUndone.filled(
                                    "restored" to result.restored.toString(), "skipped" to result.skipped.toString(),
                                ))
                            } catch (failure: IOException) {
                                appSnackbar.show(WarehouseStrings.saveFailed.text)
                            } finally {
                                importWriting = false
                            }
                        }
                    },
                )
            }
            GlassPopupItem(
                text = WarehouseStrings.rememberCurrentInputTooltip.text,
                enabled = showMoreMenu,
                onClick = {
                    showMoreMenu = false
                    saveRememberedLogin()
                },
            )
            GlassPopupItem(
                text = WarehouseStrings.fillRememberedTooltip.text,
                // 与发布版一致：没记过账号时该项不可点（不是点了没反应）。
                enabled = showMoreMenu && storedLogin != null,
                onClick = {
                    showMoreMenu = false
                    fillRememberedLogin()
                },
            )
            GlassPopupItem(
                text = WarehouseStrings.clearRememberedTooltip.text,
                contentColor = MiuixTheme.colorScheme.error,
                enabled = showMoreMenu && storedLogin != null,
                onClick = {
                    showMoreMenu = false
                    clearRememberedLogin()
                },
            )
            GlassPopupItem(
                text = WarehouseStrings.copyCurrentAddressTooltip.text,
                enabled = showMoreMenu,
                onClick = {
                    showMoreMenu = false
                    copyCurrentWarehouseUrl()
                },
            )
            // 导入执行日志：文案复用面板标题那一个键（不新增 ARB），面板状态即
            // 超时弹窗第三颗按钮用的同一个 `showImportLog`。
            GlassPopupItem(
                text = WarehouseStrings.warehouseImportExecutionLogMenuLabel.text,
                enabled = showMoreMenu,
                onClick = {
                    showMoreMenu = false
                    showImportLog = true
                },
            )
            GlassPopupItem(
                text = WarehouseStrings.webDebugReportCopyAction.text,
                enabled = showMoreMenu,
                onClick = {
                    showMoreMenu = false
                    copyWebDebugReport()
                },
            )
        }
    }
}

/**
 * 没有任何可用登录地址时的诚实空态（不加载空白 WebView）。
 *
 * 骨架/列表/卡片全部走共享套件（R1/R2/R3）；文案取 ARB 原文，不在 Kotlin 里另写。
 */
@Composable
private fun WarehouseWebLoginMissingUrlPage(onBack: () -> Unit) {
    QingyuPageScaffold(
        title = WarehouseStrings.webLoginImport.text,
        onBack = onBack,
    ) {
        QingyuPageList(
            innerPadding = innerPadding,
            scrollBehavior = scrollBehavior,
        ) {
            item(key = "missing-url") {
                QingyuCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = QingyuPageCardMargin, vertical = 12.dp),
                    insideMargin = QingyuCardDefaults.ContentInsideMargin,
                ) {
                    Text(
                        text = WarehouseStrings.noValidWarehouseLoginUrl.text,
                        style = MiuixTheme.textStyles.body1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}

/**
 * 宿主拿不到「学校 / 适配器」时的诚实空态（只可能从页面清单直接点进来）。
 *
 * 为什么不跳回选校页：用户实报「点网页导入，回答学校列表页面」——静默跳转既不解释、
 * 又像点错了地方。这里留在原页，给一句「该去哪选」+ 返回键，行为可预期。
 * 文案复用既有键（`warehouseSchoolTapHint`），不新增 ARB。
 */
@Composable
internal fun WarehouseNoTargetPage(title: String, onBack: () -> Unit) {
    QingyuPageScaffold(
        title = title,
        onBack = onBack,
    ) {
        QingyuPageList(
            innerPadding = innerPadding,
            scrollBehavior = scrollBehavior,
        ) {
            item(key = "no-target") {
                QingyuCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = QingyuPageCardMargin, vertical = 12.dp),
                    insideMargin = QingyuCardDefaults.ContentInsideMargin,
                ) {
                    Text(
                        text = WarehouseStrings.warehouseSchoolTapHint.text,
                        style = MiuixTheme.textStyles.body1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}

/**
 * 执行窗口「现在在等谁」的一句话（六条 ARB 阶段文案的唯一映射点）。
 *
 * 优先级按**谁在占着时间**排，不按状态机枚举排：
 * 1. 有原生弹窗挂着 → 那一定在等用户（确认 / 选择 / 输入），其余状态说什么都不对；
 * 2. 脚本执行中 → 抓取中；只剩 ≤10 秒才能说「网络较慢」（提前说的话是把慢当结论）；
 * 3. 页面加载 / 注入中 → 等网页；
 * 4. 其余（LOADED / SUCCESS / ERROR / IDLE）→ 不说（状态行有自己的错误/空闲文案）。
 *
 * 为什么这六句必须落在宿主里（而不是渲染层）：它们描述的是**宿主的执行窗口**，
 * 页面只拿到算好的一句字；源码守卫 `WarehouseTimeoutWiringGuardTest` 钉着这六处引用。
 */
private fun warehouseExecutionStageHint(
    stage: WarehouseWebLoginStage,
    dialogKind: WarehouseBridgeDialogKind?,
    remainingMs: Long,
): WarehouseArbText? = when {
    dialogKind == WarehouseBridgeDialogKind.CONFIRM -> WarehouseStrings.executeStageAwaitConfirm
    dialogKind == WarehouseBridgeDialogKind.SINGLE_SELECTION -> WarehouseStrings.executeStageAwaitSelection
    // 表单（saveCourseConfig）本质也是「等你填」，与 prompt 同一句：不新增文案。
    dialogKind == WarehouseBridgeDialogKind.PROMPT ||
        dialogKind == WarehouseBridgeDialogKind.SAVE_COURSE_CONFIG ->
        WarehouseStrings.executeStageAwaitInput

    stage == WarehouseWebLoginStage.EXECUTING -> if (remainingMs <= EXECUTION_SLOW_NETWORK_REMAINING_MS) {
        WarehouseStrings.executeStageSlowNetwork
    } else {
        WarehouseStrings.executeStageFetching
    }

    stage == WarehouseWebLoginStage.LOADING ||
        stage == WarehouseWebLoginStage.INJECTING_SCRIPT -> WarehouseStrings.executeStageWaitingPage

    else -> null
}

/**
 * 执行窗口超时的用户可见出口：标题带秒数、正文给建议、**三个真按钮**。
 *
 * ## 为什么是弹窗而不是 Toast（2026-11-13）
 *
 * 超时的语义是「这一轮结束了，你选下一步」：重试 / 改用手动导入 / 查看日志。一句话的 Toast
 * 既留不下可点的东西，也会在用户低头看网页时自己消失。老实现的 Toast 与
 * `executeFailedWithError` 的错误行一起弹，用户看到的是「导入失败：timeout」加一句英文样的
 * 东西，学不到任何对策。
 *
 * ## 为什么现在有三颗
 *
 * 前两颗是「继续这一轮」（重试 / 改用手动导入），第三颗「查看日志」（`executeViewLogAction`）
 * 打开 `WarehouseImportLogPage` —— 超时最常见的原因是脚本卡在某一步，用户先看日志里的
 * 桥事件与 console 再决定重试还是手动，比盲点重试有用。顶栏那颗日志图标打开的是同一个面板，
 * 两处入口共用宿主里的一个 `showImportLog`，不是两套实现。
 *
 * ## 为什么挡住点外部关闭
 *
 * `onDismissRequest` 给空实现：点遮罩就让弹窗自己消失的话，用户会停在「超时了但什么都没选」
 * 的状态，看不出还可以重试。要离开必须点一个真按钮。
 */
@Composable
private fun WarehouseExecutionTimeoutDialog(
    show: Boolean,
    onRetry: () -> Unit,
    onSwitchToManual: () -> Unit,
    onViewLog: () -> Unit,
) {
    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        insideMargin = DpSize(16.dp, 16.dp),
        show = show,
        // 秒数与预算常量同源：改预算这里跟着变，不会出现「文案 30 秒、实际 60 秒」。
        title = WarehouseStrings.executeTimeoutTitle
            .filled("seconds", (SCRIPT_EXECUTION_TIMEOUT_MS / 1000L).toString()),
        summary = WarehouseStrings.executeTimeoutAdvice.text,
        onDismissRequest = {},
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 主按钮 = 重试（复用快捷导入的同一条重试路径，文案也是同一个键）。
            Button(
                onClick = onRetry,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(text = WarehouseStrings.quickImportRetryAction.text)
            }
            TextButton(
                modifier = Modifier.fillMaxWidth(),
                text = WarehouseStrings.executeSwitchToManualAction.text,
                onClick = onSwitchToManual,
            )
            // 第三颗 = 查看日志（面板已落地：打开 `WarehouseImportLogPage`，不是占位按钮）。
            TextButton(
                modifier = Modifier.fillMaxWidth(),
                text = WarehouseStrings.executeViewLogAction.text,
                onClick = onViewLog,
            )
        }
    }
}
