package com.mutx163.qingyu.pages.import.warehouse

import com.mutx163.qingyu.testutil.SourceSlice
import com.mutx163.qingyu.testutil.assertSourceContains
import com.mutx163.qingyu.testutil.assertSourceLacks
import com.mutx163.qingyu.testutil.readKotlinSourceNoStrings
import com.mutx163.qingyu.testutil.readKotlinSourceNormalized
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 网页容器与 2.x（`webview_flutter_android`）默认行为对齐的**源码接线守卫**。
 *
 * ## 为什么需要它（Issue #63 重庆大学白屏）
 *
 * 2.1.4.1 用 `webview_flutter_android` 4.14.1，插件构造函数默认开了：
 * `loadWithOverviewMode=true` / `javaScriptCanOpenWindowsAutomatically=true` / `supportMultipleWindows=true`
 * 并在 `SecureWebChromeClient.onCreateWindow` 把新窗口 URL 转回主 WebView；
 * 3.x 重写裸 `WebView` 时只搬了 `useWideViewPort` 与 `javaScriptEnabled` 等四项，把上面几项漏了，
 * 导致桌面模式下注入的 `viewport width=1024` 只露左上角、`window.open` 被吞。
 * 另外 `onReceivedHttpError` 一直没覆盖，HTTP 412/400 空页完全静默。
 *
 * 宿主文件在 `composeP1` 源集（L0 不编译它），所以接线事实用本守卫读源码钉住。
 * 纯逻辑判据（`withProgressStage` 保留 ERROR）由 `WarehouseWebLoginWebStateTest` 直接调用验证。
 * 剥离档位统一 `readKotlinSourceNoStrings`（判据都是代码结构标识符，不靠字符串字面量满足），
 * 断言统一走 `assertSourceContains`（空读先红）。
 */
class WarehouseWebViewParityGuardTest {

    private val webViewHost: String by lazy {
        readKotlinSourceNoStrings(
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/import/warehouse/WarehouseWebViewHost.kt",
        )
    }
    private val loginHost: String by lazy {
        readKotlinSourceNoStrings(
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/import/warehouse/WarehouseWebLoginHost.kt",
        )
    }

    @Test
    fun `createWarehouseWebView 设置项对齐插件默认`() {
        val body = SourceSlice.functionBody(webViewHost, "private fun createWarehouseWebView(")
        assertSourceContains(body, "loadWithOverviewMode = true", "settings.loadWithOverviewMode")
        assertSourceContains(
            body,
            "javaScriptCanOpenWindowsAutomatically = true",
            "settings.javaScriptCanOpenWindowsAutomatically",
        )
        assertSourceContains(body, "setSupportMultipleWindows(true)", "settings.setSupportMultipleWindows")
    }

    @Test
    fun `onCreateWindow 把新窗口 URL 经白名单转回主 WebView`() {
        val body = SourceSlice.functionBody(webViewHost, "override fun onCreateWindow(")
        assertSourceContains(body, "warehouseAllowsMainFrameNavigation(target)", "onCreateWindow scheme gate")
        assertSourceContains(body, "view.loadUrl(target)", "onCreateWindow load in main view")
        assertSourceContains(body, "resultMsg.sendToTarget()", "onCreateWindow transport reply")
    }

    @Test
    fun `onReceivedHttpError 主框架上报错误并全部记日志`() {
        val body = SourceSlice.functionBody(webViewHost, "override fun onReceivedHttpError(")
        assertSourceContains(body, "recordWarehouseHttpError(statusCode, isMainFrame, url)", "http error log")
        assertSourceContains(body, "controller.onError(snapshot)", "http error controller callback")
        assertSourceContains(body, "onError(snapshot)", "http error host callback")
    }

    @Test
    fun `子资源网络失败记日志且宿主进度回调走 withProgressStage`() {
        val netErr = SourceSlice.functionBody(webViewHost, "override fun onReceivedError(")
        assertSourceContains(netErr, "recordWarehouseSubresourceError(", "subresource error log")

        assertSourceContains(loginHost, "session = session.withProgressStage(progress)", "host onWebProgress")
    }

    @Test
    fun `网页容器使用官方 androidx webkit 标准库并钉死依赖版本`() {
        assertSourceContains(webViewHost, "object : WebViewClientCompat()", "official WebViewClientCompat")
        assertSourceContains(webViewHost, "WebViewCompat.addWebMessageListener(", "official message bridge")
        assertSourceContains(webViewHost, "WebViewCompat.addDocumentStartJavaScript(", "official document-start script")

        val gradle = readKotlinSourceNormalized("android/app/build.gradle")
        assertSourceContains(gradle, "androidx.webkit:webkit:1.18.0", "build.gradle androidx.webkit pin")
    }

    @Test
    fun `首次 loadUrl 必须等待非零尺寸布局（不在 factory 内 0x0 立即加载）`() {
        val createBody = SourceSlice.functionBody(webViewHost, "private fun createWarehouseWebView(")
        assertSourceContains(createBody, "webView.addOnLayoutChangeListener(firstLoadLayoutListener)", "first load layout listener")
        assertSourceContains(createBody, "if (v.width > 0 && v.height > 0) startFirstLoad(", "non-zero gate before loadUrl")
        assertSourceContains(createBody, "webView.postDelayed(", "timeout fallback via postDelayed")
        assertSourceContains(createBody, "if (!firstLoadStarted)", "idempotent start guard")
        assertSourceContains(createBody, "webView.removeOnLayoutChangeListener(firstLoadLayoutListener)", "listener removed on load")
        assertSourceContains(createBody, "if (webView.width > 0 && webView.height > 0)", "non-zero size check present")
        assertSourceLacks(
            createBody,
            "controller.loadUrl(controller.consumePendingUrl() ?: initialUrl)",
            "no direct unmeasured loadUrl in factory",
        )
        assertTrue("切片必须非空", createBody.isNotBlank())
    }

    @Test
    fun `更多菜单复制网页调试报告接通现场采集与剪贴板`() {
        assertSourceContains(webViewHost, "internal fun nativeWebViewDebugInfo(", "controller native snapshot api")
        val nativeBody = SourceSlice.functionBody(webViewHost, "internal fun nativeWebViewDebugInfo(")
        assertSourceContains(nativeBody, "view.scale", "native WebView getScale read")

        val menuSection = SourceSlice.between(
            loginHost,
            "text = WarehouseStrings.webDebugReportCopyAction.text",
            "private fun WarehouseWebLoginMissingUrlPage(",
        )
        assertSourceContains(menuSection, "copyWebDebugReport()", "menu button calls copyWebDebugReport")

        val fnBody = SourceSlice.functionBody(loginHost, "fun copyWebDebugReport(")
        assertSourceContains(fnBody, "WAREHOUSE_DEBUG_SNAPSHOT_JS", "snapshot js used")
        assertSourceContains(fnBody, "buildWarehouseWebDebugReport(", "report formatter used")
        assertSourceContains(fnBody, "stripWarehouseUrlQuery(", "session url query stripped")
        assertSourceContains(fnBody, "copyTextToClipboard(", "result written to clipboard")
        assertSourceContains(fnBody, "webDebugReportCopiedTip", "copied tip shown")
    }

    @Test
    fun `根高度塌缩修复在文档开头注入且 release 包同样生效`() {
        // 切出从 useDocStartRootFix 声明到 controller.bind( 之前的完整注册块，
        // 同时钉住「调用了官方 document-start 注册」与「整个条件块不被 DEBUG 包住」。
        val regBlock = SourceSlice.between(webViewHost, "val useDocStartRootFix =", "controller.bind(webView,")
        assertSourceContains(
            regBlock,
            "WebViewCompat.addDocumentStartJavaScript(webView, WAREHOUSE_ROOT_HEIGHT_FIX_JS",
            "root height fix registered via document-start script",
        )
        assertSourceLacks(regBlock, "BuildConfig.DEBUG", "root fix registration block not gated by BuildConfig.DEBUG")
        // 不支持 DOCUMENT_START_SCRIPT 的老内核回退手动注入
        val startBody = SourceSlice.functionBody(webViewHost, "override fun onPageStarted(")
        assertSourceContains(startBody, "!useDocStartRootFix", "fallback condition tied to document-start support")
        assertSourceContains(startBody, "WAREHOUSE_ROOT_HEIGHT_FIX_JS", "fallback injects root height fix js")
    }

    @Test
    fun `桌面视口提前到文档开头注入且 release 包同样生效`() {
        val regBlock = SourceSlice.between(webViewHost, "val useDocStartViewport =", "controller.bind(webView,")
        assertSourceContains(
            regBlock,
            "WebViewCompat.addDocumentStartJavaScript(webView, WAREHOUSE_VIEWPORT_DOCUMENT_START_JS",
            "viewport doc-start script registered",
        )
        assertSourceLacks(regBlock, "BuildConfig.DEBUG", "viewport doc-start not debug-only")
        val startBody = SourceSlice.functionBody(webViewHost, "override fun onPageStarted(")
        assertSourceContains(startBody, "!useDocStartViewport", "viewport fallback when doc-start unsupported")
        assertSourceContains(startBody, "warehouseViewportOverrideScript(", "viewport fallback script used")
    }
}
