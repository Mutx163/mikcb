package com.mutx163.qingyu.pages.import.warehouse

import android.content.Context
import android.util.Log
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.mutx163.qingyu.components.AppSnackbarController
import com.mutx163.qingyu.pages.ai.AiOperationResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 网页凭据与调试交互；状态单元和协程作用域仍由登录宿主管理。 */
internal class WarehouseWebLoginInteraction(
    private val context: Context,
    private val scope: CoroutineScope,
    private val controller: WarehouseWebViewController,
    private val appSnackbar: AppSnackbarController,
    private val adapterId: String,
    private val trustedLoginHosts: Set<String>,
    private val rememberedStore: WarehouseRememberedLoginStore,
    sessionState: MutableState<WarehouseWebLoginSessionState>,
    storedLoginState: MutableState<WarehouseRememberedLogin?>,
    savePromptDocumentKeyState: MutableState<String?>,
) {
    private var session by sessionState
    private var storedLogin by storedLoginState
    private val savePromptDocumentKey by savePromptDocumentKeyState

    // 自动填充门禁：URL 一变就重算（跨站导航后立刻收回权限）。
    fun autofillAllowedOn(url: String?, login: WarehouseRememberedLogin?): Boolean =
        rememberedLoginAllowsUrl(login, url, trustedLoginHosts)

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
            Log.w("WarehouseWebLogin", "autofill refused: current host is not the credential's bound host")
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
            withContext(Dispatchers.IO) { rememberedStore.saveRememberedLogin(adapterId, bound) }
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
            withContext(Dispatchers.IO) { rememberedStore.clearRememberedLogin(adapterId) }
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
        authorize: (() -> AiOperationResult.Failed?)? = null,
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

}
