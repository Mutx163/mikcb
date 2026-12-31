package com.mutx163.qingyu.pages.import.warehouse

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebResourceErrorCompat
import androidx.webkit.WebViewClientCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import com.mutx163.qingyu.BuildConfig
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/**
 * 教务网页登录的**真 WebView 宿主**（能力缺口 B3，P3-G2 域）。
 *
 * 背景：`WarehouseWebLoginPage.kt` 的「WebView 视口占位与引导」原本只是一块灰 Box + 文案，
 * 全仓 `AndroidView` 出现 0 次——教务网页登录在 Compose 侧根本没有浏览器。本文件补上宿主。
 *
 * 硬约束：
 * - 底层引擎仍是系统 `android.webkit.WebView`，但平台对接走 Google 官方标准库
 *   `androidx.webkit`（`WebViewClientCompat` / `addWebMessageListener` / `addDocumentStartJavaScript`），
 *   不再手写平台回调分支与 JS 接口代理主路径（2026-12-28 用户拍板）；
 * - 纯逻辑（UA 选择 / 错误码分类 / Cookie 拼装 / 导航白名单 / JS 结果解码 / 视口脚本）
 *   全部在同包模型层 `main/.../WarehouseWebViewLogic.kt`，本文件只做「接到平台上」这一层。
 *
 * 参照物（只读）：`lib/screens/import/warehouse/warehouse_adapter_web_login_screen.dart`。
 * 接线方式见同目录 `WIRING-NOTE.md`（**由 Lead 执行**，本泳道不改 `WarehouseWebLoginPage.kt`）。
 *
 * ⚠️ 只有真机能验的部分（本泳道**未验**）：Cookie 在真实教务站上的同步时机、
 * `QingyuBridge` JS 通道的实际收发、键盘弹出时网页是否被 IME insets 挤压、
 * 明文 HTTP 站点是否被 NSC 拦成 `ERR_CLEARTEXT_NOT_PERMITTED`。
 */

/** 平台 JS 通道名，**逐字对齐 Dart**（`addJavaScriptChannel('QingyuBridge', …)`）。 */
const val WAREHOUSE_WEBVIEW_BRIDGE_NAME: String = "QingyuBridge"

/**
 * WebView 的操作句柄。渲染层从它发指令、页面层从它读状态。
 *
 * 状态字段是 Compose `State`，所以页面里读 `controller.currentUrl` / `loadingProgress`
 * 会随网页变化自动重组。
 *
 * 线程约定：所有方法都按**主线程调用**设计（`WebView` 本身只能在主线程碰）。
 * 唯一例外是 [cookiesForUrl] / [cookieHeaderForUrl]（只读 `CookieManager`，任意线程可用）。
 */
@Stable
class WarehouseWebViewController {

    /** 底层视图；未挂载（还没进组合）时为 null。 */
    internal var webView: WebView? = null
        private set

    /** 还没挂载时先记下来的目标地址，挂载后补发（避免「先点按钮、后进页面」丢导航）。 */
    private var pendingUrl: String? = null

    /** 当前是否为桌面版 UA。 */
    var isDesktopMode: Boolean by mutableStateOf(true)
        private set

    /** 最近一次「开始加载 / 加载完成」的地址。 */
    var currentUrl: String? by mutableStateOf(null)
        private set

    /** 加载进度 0..100（`WebChromeClient.onProgressChanged`）。 */
    var loadingProgress: Int by mutableIntStateOf(0)
        private set

    /** 最近一次**主框架**加载失败。 */
    var lastError: WarehouseWebViewError? by mutableStateOf(null)
        private set

    /**
     * 当前挂载视图的桥代理（null = 未挂载 / 已销毁）。
     *
     * [release] 借它把 [WarehouseBridgeProxy.released] 置位——JavaBridge 线程上的
     * 在途消息据此丢弃（销毁竞态防线）。字段本身只在主线程读写（bind / release 都
     * 由 AndroidView factory / onRelease 保证在主线程），无需同步。
     */
    internal var bridgeProxy: WarehouseBridgeProxy? = null
        private set

    /** 当前挂载视图是否用的是官方 `WebMessageListener` 桥（release 时对应调官方拆卸）。 */
    internal var webMessageListenerActive: Boolean = false
        private set

    /** 兜底桥专用：注册平台 JS 接口时记录代理引用（仅 release 置 released 用）。 */
    internal fun attachFallbackProxy(proxy: WarehouseBridgeProxy) {
        bridgeProxy = proxy
        webMessageListenerActive = false
    }

    /** 官方桥注册成功后标记（release 时按此调 `WebViewCompat.removeWebMessageListener`）。 */
    internal fun markOfficialBridgeActive() {
        webMessageListenerActive = true
    }

    /**
     * 当前挂载视图的桥消息出口（null = 未挂载 / 已销毁）。
     *
     * [WarehouseBridgeProxy.postMessage] 在 JavaBridge 线程上读它后投回主线程；
     * `@Volatile` 保证 release 置 null 后其它线程可见。
     */
    @Volatile
    internal var onBridgeMessage: ((String) -> Unit)? = null

    // --- 导航 ---

    /** 加载地址；视图未挂载时先记住，挂载后补发。 */
    fun loadUrl(url: String) {
        val target = url.trim()
        if (target.isEmpty()) return
        val view = webView
        if (view == null) {
            pendingUrl = target
            currentUrl = target
            return
        }
        currentUrl = target
        view.loadUrl(target)
    }

    /** 重新加载当前页（顶栏「刷新」按钮）。 */
    fun reload() {
        webView?.reload()
    }

    /** 停止加载。 */
    fun stopLoading() {
        webView?.stopLoading()
    }

    /** 从 WebView 现取地址（可能比 [currentUrl] 更新，含 `#` 片段跳转）。 */
    fun liveUrl(): String? = webView?.url ?: currentUrl

    fun canGoBack(): Boolean = webView?.canGoBack() == true

    fun canGoForward(): Boolean = webView?.canGoForward() == true

    fun goBack(): Boolean {
        val view = webView ?: return false
        if (!view.canGoBack()) return false
        view.goBack()
        return true
    }

    fun goForward(): Boolean {
        val view = webView ?: return false
        if (!view.canGoForward()) return false
        view.goForward()
        return true
    }

    // --- 桌面 / 移动 ---

    /**
     * 切换桌面/移动版。**换 UA 之外还要重新加载**：教务站按 UA 决定回哪个登录页，
     * 不重载的话页面还是上一次渲染出来的那份，用户会以为按钮没生效（对齐 Dart
     * `_toggleWebPageMode`：`setUserAgent` 之后 `loadRequest(currentUrl)`）。
     */
    fun toggleDesktopMode(reload: Boolean = true) {
        setDesktopMode(!isDesktopMode, reload = reload)
    }

    /**
     * 设置桌面/移动版。
     *
     * @param reload 是否按 Dart 的口径重新加载当前地址；`false` 只换 UA（组合期同步用）。
     */
    fun setDesktopMode(desktop: Boolean, reload: Boolean = true) {
        val changed = isDesktopMode != desktop
        isDesktopMode = desktop
        val view = webView ?: return
        applyUserAgent(view, desktop)
        if (reload && changed) {
            val target = view.url ?: currentUrl
            loadingProgress = 0
            if (target.isNullOrEmpty()) view.reload() else view.loadUrl(target)
        }
    }

    /**
     * 组合期同步：只保证「视图上的 UA / 宽视口设置」与 [desktop] 一致，**不触发重载**。
     * 供宿主 `update` 调用，避免每次重组都重载页面。
     */
    internal fun syncDesktopMode(desktop: Boolean) {
        isDesktopMode = desktop
        webView?.let { applyUserAgent(it, desktop) }
    }

    /** 与 Dart 的 `setUseWideViewPort(true)` 对齐：恢复标准 viewport 语义，见 [warehouseViewportOverrideScript]。 */
    internal fun applyUserAgent(view: WebView, desktop: Boolean) {
        val ua = WarehouseWebViewUserAgents.forDesktopMode(desktop)
        if (view.settings.userAgentString != ua) {
            view.settings.userAgentString = ua
        }
    }

    // --- Cookie ---

    /**
     * 取某地址能看到的 Cookie。`CookieManager.getCookie` 是同步的，不需要 WebView 实例，
     * 任意线程可调（宿主约定主线程）。
     */
    fun cookiesForUrl(url: String): List<WarehouseCookie> =
        parseWarehouseCookieHeader(CookieManager.getInstance().getCookie(url))

    /** 取某地址的 Cookie 请求头值（`a=1; b=2`），没有则空串。 */
    fun cookieHeaderForUrl(url: String): String = buildWarehouseCookieHeader(cookiesForUrl(url))

    /** 当前页面的 Cookie 请求头值。 */
    fun currentCookieHeader(): String {
        val url = liveUrl() ?: return ""
        return cookieHeaderForUrl(url)
    }

    // --- JS ---

    /** 注入脚本，不关心返回值。 */
    fun injectJavaScript(script: String) {
        if (script.isEmpty()) return
        webView?.evaluateJavascript(script, null)
    }

    /**
     * 注入脚本并取返回值。平台回调给的是 **JSON 文本**，这里已用
     * [decodeWarehouseJsResult] 解码：JS 字符串去掉引号与转义，`null`/`undefined` 归一成 null。
     */
    fun evaluateJavaScript(script: String, onResult: (String?) -> Unit) {
        val view = webView
        if (view == null) {
            onResult(null)
            return
        }
        view.evaluateJavascript(script) { raw -> onResult(decodeWarehouseJsResult(raw)) }
    }

    /** 网页调试报告用的原生侧只读快照：尺寸、原生缩放、原生滚动与视口开关（不修改任何状态）。 */
    @Suppress("DEPRECATION") // WebView.getScale() 已标弃用，但诊断报告正需要它与 visualViewport.scale 对照
    internal fun nativeWebViewDebugInfo(): Map<String, String> {
        val view = webView
        val map = LinkedHashMap<String, String>()
        map["bridgeMode"] = if (webMessageListenerActive) "official-web-message-listener" else "fallback-js-interface"
        map["isDesktopMode"] = isDesktopMode.toString()
        map["webMessageListenerActive"] = webMessageListenerActive.toString()
        if (view == null) {
            map["webViewMounted"] = "false"
            return map
        }
        map["webViewMounted"] = "true"
        map["nativeViewSizePx"] = "${view.width}x${view.height}"
        map["nativeWebViewScale"] = view.scale.toString()
        map["nativeViewScaleXY"] = "${view.scaleX},${view.scaleY}"
        map["nativeViewScrollPx"] = "${view.scrollX},${view.scrollY}"
        map["useWideViewPort"] = view.settings.useWideViewPort.toString()
        map["loadWithOverviewMode"] = view.settings.loadWithOverviewMode.toString()
        map["userAgent"] = view.settings.userAgentString.orEmpty()
        return map
    }

    // --- 生命周期（由宿主调用）---

    internal fun bind(view: WebView, onMessage: (String) -> Unit) {
        webView = view
        onBridgeMessage = onMessage
        view.settings.userAgentString = WarehouseWebViewUserAgents.forDesktopMode(isDesktopMode)
    }

    /**
     * 取走「挂载前请求过的地址」。挂载时若存在，它比构造参数里的 `initialUrl` 更新，
     * 宿主应优先加载它（见 [WarehouseWebViewHost] 的 factory）。
     */
    internal fun consumePendingUrl(): String? {
        val url = pendingUrl
        pendingUrl = null
        return url
    }

    internal fun onPageStarted(url: String?) {
        if (!url.isNullOrEmpty()) currentUrl = url
        loadingProgress = 0
        lastError = null
    }

    internal fun onPageFinished(url: String?) {
        if (!url.isNullOrEmpty()) currentUrl = url
        loadingProgress = 100
    }

    internal fun onProgress(progress: Int) {
        loadingProgress = progress.coerceIn(0, 100)
    }

    internal fun onError(error: WarehouseWebViewError) {
        lastError = error
    }

    /**
     * 宿主离开组合时销毁底层视图。
     *
     * ⚠️ 销毁 = 这一页的 JS 执行上下文没了（Cookie 由 `CookieManager` 留在进程级）。
     * 后台导入（Dart 的 `runInBackground`）要求 WebView 在导入期间一直活着，
     * 所以那条路径**不能让宿主离开组合**（放在尺寸 >0 的离屏容器里，而不是条件插拔）。
     */
    internal fun release(view: WebView) {
        if (webView === view) webView = null
        // 先断开消息出口与桥，再 destroy：在途消息投递前会看到 sink == null 直接丢弃。
        bridgeProxy?.released = true
        if (webMessageListenerActive && WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            runCatching { WebViewCompat.removeWebMessageListener(view, WAREHOUSE_WEBVIEW_BRIDGE_NAME) }
        }
        webMessageListenerActive = false
        bridgeProxy = null
        onBridgeMessage = null
        view.stopLoading()
        view.destroy()
    }

    /** 主动销毁（页面级收尾，等价于宿主离开组合）。 */
    fun destroy() {
        val view = webView ?: return
        release(view)
    }
}

/** 记住一个跨重组存活的控制器。 */
@Composable
fun rememberWarehouseWebViewController(): WarehouseWebViewController =
    remember { WarehouseWebViewController() }

/**
 * 兜底 JS 接口代理：只在设备 WebView 不支持官方 `WebViewFeature.WEB_MESSAGE_LISTENER` 时使用。
 * 主路径是 `WebViewCompat.addWebMessageListener`（官方桥直接注入同名 `window.QingyuBridge.postMessage`）。
 * `@JavascriptInterface` 方法在 JavaBridge 线程跑，只转发给统一投递函数（投回主线程），本身不解析不落日志。
 */
internal class WarehouseBridgeProxy {
    /** true = 底层 WebView 已销毁；在途消息一律丢弃（JavaBridge 写、主线程写/读，必须 `@Volatile`）。 */
    @Volatile
    var released = false

    var onMessage: ((String) -> Unit)? = null

    @JavascriptInterface
    fun postMessage(message: String) {
        if (released) return
        onMessage?.invoke(message)
    }
}

/**
 * Compose 侧的 WebView 宿主。
 *
 * 用法（接线细节见 `WIRING-NOTE.md`）：
 * ```
 * val controller = rememberWarehouseWebViewController()
 * WarehouseWebViewHost(
 *     initialUrl = state.currentUrl,
 *     controller = controller,
 *     modifier = Modifier.fillMaxSize(),
 *     onProgress = { ... },
 *     onError = { err -> ... },
 *     onBridgeMessage = { raw -> ... },   // 记得按 Dart 门禁过滤 UI 类消息
 * )
 * ```
 *
 * @param initialUrl 首次加载地址（对齐 Dart 的 `initialUrl`）。
 * @param controller 操作句柄；默认用 [rememberWarehouseWebViewController]。
 * @param desktopMode 桌面/移动版；默认跟随 [WarehouseWebViewController.isDesktopMode]，
 *   切换请调 `controller.toggleDesktopMode()`（它会重载页面）。
 * @param autoInjectViewportOverride 加载完成后是否自动注入视口改写脚本（对齐 Dart
 *   `_applyViewportOverrideJs`）。桌面/移动的布局差异靠它才真的出现。
 * @param onProgress 加载进度 0..100。
 * @param onPageStarted / onPageFinished 主框架导航起止（地址已做非空归一）。
 * @param onError 主框架加载失败（子资源失败不会回调到这里）。
 * @param onNavigationBlocked 被导航 scheme 白名单拦下的地址（见 [warehouseAllowsMainFrameNavigation]）。
 * @param onConsoleMessage 网页 console，`level` 为小写（`error` / `warn` / `log` / `debug`）。
 * @param onBridgeMessage `QingyuBridge` 收到的原始消息文本；为 null 时消息被直接丢弃
 *   （通道本身仍按 Dart 一样常驻注册）。**接线时务必用
 *   [shouldProcessWarehouseBridgeMessage] 过滤 UI 类消息**，否则任意网页都能在原生层弹窗。
 */
@Composable
fun WarehouseWebViewHost(
    initialUrl: String,
    controller: WarehouseWebViewController = rememberWarehouseWebViewController(),
    modifier: Modifier = Modifier,
    desktopMode: Boolean = controller.isDesktopMode,
    autoInjectViewportOverride: Boolean = true,
    onProgress: (Int) -> Unit = {},
    onPageStarted: (String) -> Unit = {},
    onPageFinished: (String) -> Unit = {},
    onError: (WarehouseWebViewError) -> Unit = {},
    onNavigationBlocked: (String) -> Unit = {},
    onConsoleMessage: (String, String) -> Unit = { _, _ -> },
    checkOnly: Boolean = false,
    onBridgeMessage: ((String) -> Unit)? = null,
) {
    // 回调用 rememberUpdatedState 兜住：WebViewClient 只在 factory 里建一次，
    // 直接捕获形参会永远调用第一次组合时的那份 lambda（重组后就是旧的）。
    val currentOnProgress by rememberUpdatedState(onProgress)
    val currentOnPageStarted by rememberUpdatedState(onPageStarted)
    val currentOnPageFinished by rememberUpdatedState(onPageFinished)
    val currentOnError by rememberUpdatedState(onError)
    val currentOnNavigationBlocked by rememberUpdatedState(onNavigationBlocked)
    val currentOnConsoleMessage by rememberUpdatedState(onConsoleMessage)
    val currentOnBridgeMessage by rememberUpdatedState(onBridgeMessage)
    val currentAutoInject by rememberUpdatedState(autoInjectViewportOverride)
    val currentDesktopMode by rememberUpdatedState(desktopMode)

    AndroidView(
        factory = { context ->
            createWarehouseWebView(
                context = context,
                controller = controller,
                initialUrl = initialUrl,
                checkOnly = checkOnly,
                desktopMode = currentDesktopMode,
                onProgress = { currentOnProgress(it) },
                onPageStarted = { currentOnPageStarted(it) },
                onPageFinished = {
                    if (currentAutoInject) {
                        controller.injectJavaScript(
                            warehouseViewportOverrideScript(controller.isDesktopMode),
                        )
                    }
                    currentOnPageFinished(it)
                },
                onError = { currentOnError(it) },
                onNavigationBlocked = { currentOnNavigationBlocked(it) },
                onConsoleMessage = { level, message -> currentOnConsoleMessage(level, message) },
                onBridgeMessage = { raw -> currentOnBridgeMessage?.invoke(raw) },
            )
        },
        modifier = modifier,
        update = { view -> controller.syncDesktopMode(desktopMode) },
        onRelease = { view -> controller.release(view) },
    )
}

/**
 * 建视图并把平台回调接到 [controller] 上。
 *
 * 平台对接走 Google 官方 `androidx.webkit` 标准库（`WebViewClientCompat` / `WebViewCompat`），
 * 与 2.x 行为的对应关系逐条写在各自回调旁。
 */
@SuppressLint("SetJavaScriptEnabled")
private fun createWarehouseWebView(
    context: Context,
    controller: WarehouseWebViewController,
    initialUrl: String,
    desktopMode: Boolean,
    checkOnly: Boolean,
    onProgress: (Int) -> Unit,
    onPageStarted: (String) -> Unit,
    onPageFinished: (String) -> Unit,
    onError: (WarehouseWebViewError) -> Unit,
    onNavigationBlocked: (String) -> Unit,
    onConsoleMessage: (String, String) -> Unit,
    onBridgeMessage: (String) -> Unit,
): WebView {
    val webView = WebView(context)

    // --- WebSettings：对齐 Dart initState 里的 controller 配置 ---
    webView.settings.apply {
        // Dart: setJavaScriptMode(JavaScriptMode.unrestricted)
        javaScriptEnabled = true
        // 教务站登录态大多存 localStorage / sessionStorage
        domStorageEnabled = true
        // Dart: enableZoom(true)
        setSupportZoom(true)
        builtInZoomControls = true
        displayZoomControls = false
        // Dart: setUseWideViewPort(true)——桌面/移动的布局视口差异靠它 + 视口脚本才出现
        useWideViewPort = true
        // 对齐 webview_flutter_android 默认（AndroidWebViewController 构造函数）：
        // 桌面模式会注入 viewport width=1024，不开 overview 缩放时 1024px 画布按 1:1 只露左上角，
        // 居中的登录卡片会被甩到右侧屏幕外（2.1.4.1 插件默认 true，3.x 重写时漏搬）。
        loadWithOverviewMode = true
        // 对齐 webview_flutter_android 默认：允许 JS 自动开窗口 + 支持多窗口；
        // 新窗口 URL 统一由下方 onCreateWindow 转回本 WebView（同插件 SecureWebChromeClient）。
        javaScriptCanOpenWindowsAutomatically = true
        setSupportMultipleWindows(true)
        userAgentString = WarehouseWebViewUserAgents.forDesktopMode(desktopMode)
    }
    val mainHandler = Handler(Looper.getMainLooper())
    // 官方桥与兜底桥共用的唯一投递出口：保证主线程执行、销毁后丢弃、先记日志再交页面门禁。
    val deliverBridgeMessage: (String) -> Unit = { raw ->
        val deliver = {
            val sink = controller.onBridgeMessage
            if (sink != null) {
                recordWarehouseBridgeRequest(raw)
                sink(raw)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) deliver() else mainHandler.post { deliver() }
    }

    // 官方白名单桥（JS 侧仍注入 window.QingyuBridge.postMessage，291 校脚本零改动）：
    // allowedOriginRules 用官方通配符 "*" 与旧桥暴露面对齐，UI 类消息仍由页面 §6.2 门禁按阶段/受信 host 拦截。
    val useOfficialMessageBridge = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
    if (useOfficialMessageBridge) {
        WebViewCompat.addWebMessageListener(
            webView,
            WAREHOUSE_WEBVIEW_BRIDGE_NAME,
            setOf("*"),
            object : WebViewCompat.WebMessageListener {
                override fun onPostMessage(
                    view: WebView,
                    message: WebMessageCompat,
                    sourceOrigin: Uri,
                    isMainFrame: Boolean,
                    replyProxy: JavaScriptReplyProxy,
                ) {
                    if (checkOnly && (!isMainFrame || warehouseSessionOrigin(sourceOrigin.toString()) != warehouseSessionOrigin(initialUrl))) return
                    val raw = if (message.getType() == WebMessageCompat.TYPE_STRING) message.getData() else null
                    if (raw != null) deliverBridgeMessage(raw)
                }
            },
        )
        controller.markOfficialBridgeActive()
    } else {
        val fallbackProxy = WarehouseBridgeProxy()
        fallbackProxy.onMessage = deliverBridgeMessage
        webView.addJavascriptInterface(fallbackProxy, WAREHOUSE_WEBVIEW_BRIDGE_NAME)
        controller.attachFallbackProxy(fallbackProxy)
    }

    // 时间轴诊断探针（仅调试包）：用官方 DOCUMENT_START 脚本在每个新文档最开头自动注入，
    // 替掉手写「onPageStarted/onPageFinished 各投一次 + 哨兵猜时机」；设备不支持该特性才回退手动注入。
    val useDocStartScript = BuildConfig.DEBUG && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
    if (useDocStartScript) {
        WebViewCompat.addDocumentStartJavaScript(webView, WAREHOUSE_DIAG_TIMELINE_JS, setOf("*"))
    }

    // 根高度塌缩修复（正式修复，release 同样注入）：部分教务页 html 高度算成 0，整条 height:100% 链归零后
    // 被 overflow:hidden/auto 的 0 高容器把表单整块裁掉（MKU/CQU 真机命中栈只剩 html 实测证实）。
    val useDocStartRootFix = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
    if (useDocStartRootFix) {
        WebViewCompat.addDocumentStartJavaScript(webView, WAREHOUSE_ROOT_HEIGHT_FIX_JS, setOf("*"))
    }

    // 桌面视口提前到文档开头生效（release 同样注入）：不等 onPageFinished（慢资源常拖到数秒后导致先窄后宽跳变）。
    val useDocStartViewport = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
    if (useDocStartViewport) {
        WebViewCompat.addDocumentStartJavaScript(webView, WAREHOUSE_VIEWPORT_DOCUMENT_START_JS, setOf("*"))
    }

    controller.bind(webView, onBridgeMessage)
    controller.syncDesktopMode(desktopMode)

    // 明文 http 的教务站要能存 Cookie（NSC 白名单由仓库的网络安全配置负责，不在这里放开）
    CookieManager.getInstance().setAcceptCookie(true)

    webView.webViewClient = object : WebViewClientCompat() {
        /**
         * Dart: NavigationDelegate.onNavigationRequest + `warehouseAllowsMainFrameNavigation`。
         * 返回 true = 由宿主吞掉这次导航（不回给 WebView），即拒绝。
         * 子框架导航不会走到这里。
         */
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url?.toString() ?: return false
            if (checkOnly && request.isForMainFrame && url != initialUrl) {
                onNavigationBlocked(url)
                return true
            }
            if (warehouseAllowsMainFrameNavigation(url)) return false
            onNavigationBlocked(url)
            return true
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            controller.onPageStarted(url)
            if (BuildConfig.DEBUG && !useDocStartScript) {
                controller.injectJavaScript(WAREHOUSE_DIAG_TIMELINE_JS)
            }
            if (!useDocStartRootFix) {
                controller.injectJavaScript(WAREHOUSE_ROOT_HEIGHT_FIX_JS)
            }
            if (!useDocStartViewport) {
                controller.injectJavaScript(warehouseViewportOverrideScript(controller.isDesktopMode))
            }
            onPageStarted(url)
        }

        override fun onPageFinished(view: WebView, url: String) {
            if (BuildConfig.DEBUG && !useDocStartScript) {
                controller.injectJavaScript(WAREHOUSE_DIAG_TIMELINE_JS)
            }
            controller.onPageFinished(url)
            onPageFinished(url)
        }

        /**
         * 官方 `WebViewClientCompat` 统一网络错误回调（其平台 `WebResourceError` 重载是 final 不能覆盖）。
         * 主框架进页面 ERROR 态并写日志；子资源只写日志，不改页面阶段、不禁用导入按钮。
         */
        override fun onReceivedError(
            view: WebView,
            request: WebResourceRequest,
            error: WebResourceErrorCompat,
        ) {
            val description = error.description?.toString().orEmpty()
            val errorCode = error.errorCode
            val isMainFrame = request.isForMainFrame
            if (!isMainFrame) {
                recordWarehouseSubresourceError(
                    errorCode = errorCode,
                    description = description,
                    url = request.url?.toString(),
                )
                return
            }
            // 主框架网络失败也写进日志（不带「mainFrame=false」误导字段，走统一错误文本函数）。
            recordWarehouseConsoleMessage(
                "error",
                warehouseSubresourceNetworkErrorLogText(errorCode, "main-frame: $description", request.url?.toString()),
            )
            val url = request.url?.toString() ?: view.url ?: controller.currentUrl
            val snapshot = WarehouseWebViewError(
                errorCode = errorCode,
                description = description,
                url = url,
            )
            controller.onError(snapshot)
            onError(snapshot)
        }

        /**
         * HTTP 状态码错误（4xx/5xx）：官方 `WebViewClientCompat` 回调。
         * 主框架报进页面错误态（底栏如实显示 `HTTP <code>`）；子资源只记日志，不阻断导入。
         */
        override fun onReceivedHttpError(
            view: WebView,
            request: WebResourceRequest,
            errorResponse: WebResourceResponse,
        ) {
            val statusCode = errorResponse.statusCode
            val isMainFrame = request.isForMainFrame
            val url = request.url?.toString()
            recordWarehouseHttpError(statusCode, isMainFrame, url)
            if (!isMainFrame) return
            val snapshot = WarehouseWebViewError(
                errorCode = statusCode,
                description = "HTTP $statusCode",
                url = url ?: view.url ?: controller.currentUrl,
            )
            controller.onError(snapshot)
            onError(snapshot)
        }
    }

    webView.webChromeClient = object : WebChromeClient() {
        private fun stopForInteraction(result: android.webkit.JsResult): Boolean {
            if (!checkOnly) return false
            result.cancel()
            onNavigationBlocked(initialUrl)
            return true
        }

        override fun onJsAlert(view: WebView, url: String, message: String, result: android.webkit.JsResult) =
            stopForInteraction(result)

        override fun onJsConfirm(view: WebView, url: String, message: String, result: android.webkit.JsResult) =
            stopForInteraction(result)

        override fun onJsPrompt(view: WebView, url: String, message: String, defaultValue: String?, result: android.webkit.JsPromptResult) =
            stopForInteraction(result)

        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            controller.onProgress(newProgress)
            onProgress(newProgress)
        }

        /** Dart: setOnConsoleMessage——网页 console 进导入执行日志，排障全靠它。 */
        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
            val message = consoleMessage ?: return false
            val level = message.messageLevel().name.lowercase()
            val text = message.message().orEmpty()
            // SCRIPT 一条（截断 500 字 + URL 只留 host 在纯逻辑层做，见 WarehouseConsoleLog）；
            // error 级另记一条 FAILURE，面板只看失败列也不会漏掉网页自己报的错。
            recordWarehouseConsoleMessage(level, text)
            onConsoleMessage(level, text)
            return false
        }

        /**
         * `window.open` / `target="_blank"` 新窗口：转回本 WebView 加载（对齐
         * `webview_flutter_android` 的 `SecureWebChromeClient.onCreateWindow`）。
         * scheme 白名单与主框架导航同口径（`warehouseAllowsMainFrameNavigation`）。
         */
        override fun onCreateWindow(
            view: WebView,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message,
        ): Boolean {
            if (checkOnly) {
                onNavigationBlocked(initialUrl)
                return false
            }
            val windowView = WebView(view.context)
            windowView.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    windowWebView: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    val target = request?.url?.toString()
                    if (target != null) {
                        if (warehouseAllowsMainFrameNavigation(target)) {
                            view.loadUrl(target)
                        } else {
                            onNavigationBlocked(target)
                        }
                    }
                    return true
                }
            }
            val transport = resultMsg.obj as WebView.WebViewTransport
            transport.setWebView(windowView)
            resultMsg.sendToTarget()
            return true
        }
    }

    // 首次加载必须等 WebView 有非零宽高布局之后再发：
    // 本函数由 AndroidView.factory 调用，此时 WebView 刚 new 出来、未 attach 未测量（宽高 0×0），
    // 立即 loadUrl 会让 Chromium 在 0 高视口里解析 html{height:100%}，在部分 WebView（Android 17 实测）
    // 上根百分比高度卡死为 0px（页面后续挂上 DOM 也高度塌陷、表单错位不可见）。2s 兜底防极端不布局死等。
    val firstTarget = controller.consumePendingUrl() ?: initialUrl
    var firstLoadStarted = false
    lateinit var firstLoadLayoutListener: View.OnLayoutChangeListener
    val startFirstLoad: (String) -> Unit = { trigger ->
        if (!firstLoadStarted) {
            firstLoadStarted = true
            webView.removeOnLayoutChangeListener(firstLoadLayoutListener)
            recordWarehouseConsoleMessage(
                "log",
                "DIAG-LOAD first loadUrl trigger=$trigger view=${webView.width}x${webView.height} measured=${webView.measuredWidth}x${webView.measuredHeight}",
            )
            controller.loadUrl(firstTarget)
        }
    }
    firstLoadLayoutListener = object : View.OnLayoutChangeListener {
        override fun onLayoutChange(
            v: View,
            left: Int, top: Int, right: Int, bottom: Int,
            oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int,
        ) {
            if (v.width > 0 && v.height > 0) startFirstLoad("non-zero-layout")
        }
    }
    if (webView.width > 0 && webView.height > 0) {
        startFirstLoad("already-sized")
    } else {
        webView.addOnLayoutChangeListener(firstLoadLayoutListener)
        webView.postDelayed({ startFirstLoad("2s-fallback") }, 2_000L)
    }
    return webView
}
