package com.mutx163.qingyu.pages.import.warehouse

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 网页调试报告组装器（[buildWarehouseWebDebugReport]）与采集脚本契约的纯 JVM 用例。
 *
 * 钉死四件事：
 * 1. AI 最需要的三个判定算得对：`visibleClientRect`、`inView`（元素中心是否落在视觉可视区）、
 *    遮挡现场（`hitSelf` 与真实命中栈原样呈现）；
 * 2. JS 超时 / 坏 JSON 时不崩，照样把原生 WebView 状态与近期日志交给用户复制；
 * 3. URL query / hash（CAS ticket 等）一律剥掉，绝不写进报告；
 * 4. 采集脚本不读输入框值（无 `.value`）、不采原始 query。
 */
class WarehouseWebDebugSnapshotTest {

    private val contextLines = listOf(
        "sessionStage=LOADED",
        "sessionUrl=https://cas.mku.edu.cn/cas/login",
        "nativeViewSizePx=1280x2155",
        "nativeWebViewScale=0.38",
    )

    @Test
    fun `正常快照计算可视矩形并给出表单与输入框的遮挡和出界判定`() {
        val json = """
            {
              "url": "https://cas.mku.edu.cn/cas/login?ticket=ST-SECRET#frag",
              "title": "教务系统",
              "readyState": "complete",
              "metaVp": "width=1024, initial-scale=0.3848",
              "metaVpParent": "head",
              "metaVpCount": 1,
              "origMetaVp": "width=device-width, initial-scale=1",
              "iw": 1024, "ih": 1762, "cw": 1024, "screenW": 394, "screenH": 853, "dpr": 3.25,
              "vv": {"w": 1024, "h": 1761, "scale": 0.3848, "ox": 0, "oy": 0, "px": 0, "py": 0},
              "sx": 0, "sy": 0,
              "htmlCss": "h=0px", "bodyCss": "h=0px",
              "text": "教务系统 账号密码登录",
              "formCount": 1, "inputCount": 2, "iframeCount": 0,
              "forms": [{"rect": [480,165,448,164], "css": "block/visible/op=1", "hitSelf": true, "stack": ["form"]}],
              "inputs": [
                {"kind":"text","name":"username","ph":"账号","rect":[480,165,448,40],"css":"inline-block/visible/op=1","pos":"static/z=auto","hitSelf":false,"stack":["div.mask-layer","input"]},
                {"kind":"password","name":"pwd","ph":"密码","rect":[1400,165,200,40],"css":"inline-block/visible/op=1","pos":"static/z=auto","hitSelf":true,"stack":["input"]}
              ],
              "imgs": [{"src":"https://cas.mku.edu.cn/logo.png?x=1","rect":[10,10,120,40],"loaded":true,"nat":"240x80","css":"block/visible/op=1","inTop":true,"stack":["img"]}],
              "grid": [{"fx":0.5,"fy":0.5,"x":512,"y":880,"stack":["div.bg","body"]}],
              "iframes": []
            }
        """.trimIndent()

        val report = buildWarehouseWebDebugReport(json, contextLines, listOf("12:00:00.000 FAILURE code=412"))

        assertTrue(report.take(900), report.contains("visibleClientRect=[0,0,1024,1761]"))
        assertTrue(report.contains("metaInitialScale=0.3848 vs visualViewport.scale=0.3848"))
        assertTrue(report.contains("metaViewport.current=width=1024, initial-scale=0.3848 (parent=head, count=1)"))
        assertTrue(report.contains("non-zero-sized inputs: cssVisible=2 centerInView=1 inViewAndHitSelf=0 (out of 2 non-zero listed)"))
        // 表单在屏内且未被遮挡
        assertTrue(report.contains("form[0] rect=[480,165,448,164] center=(704,247) inView=true hitSelf=true"))
        // 账号框在屏内但被 div.mask-layer 盖住（AI 一眼可判）
        assertTrue(report.contains("input[0] type=text name=username ph=账号 rect=[480,165,448,40] center=(704,185) inView=true hitSelf=false"))
        assertTrue(report.contains("1) div.mask-layer  |  2) input"))
        // 密码框中心 x=1500 超出可视区右边界 1024
        assertTrue(report.contains("inView=false hitSelf=true css=inline-block/visible/op=1"))
        // 网格与图片段落齐全
        assertTrue(report.contains("point(fx=0.5, fy=0.5) client=(512,880): 1) div.bg  |  2) body"))
        assertTrue(report.contains("loaded=true"))
        assertTrue(report.contains("12:00:00.000 FAILURE code=412"))
        // 脱敏：报告的 pageUrl 不允许带 CAS ticket
        assertTrue(report.contains("pageUrl=https://cas.mku.edu.cn/cas/login\n"))
        assertFalse("URL ticket 不得进入报告", report.contains("ST-SECRET"))
        assertFalse("图片 query 不得进入报告", report.contains("logo.png?x=1"))
    }

    @Test
    fun `visualViewport 偏移非零时 inView 按视觉可视区而非 layout 原点计算`() {
        val json = """
            {
              "url": "https://example.com/", "title": "t", "readyState": "complete",
              "metaVp": "width=device-width", "origMetaVp": "width=device-width",
              "iw": 800, "ih": 900, "cw": 800, "screenW": 400, "screenH": 800, "dpr": 2,
              "vv": {"w": 500, "h": 800, "scale": 1.6, "ox": 100, "oy": 50, "px": 100, "py": 50},
              "sx": 0, "sy": 0, "htmlCss": "h=900px", "bodyCss": "h=900px", "text": "",
              "formCount": 2, "inputCount": 0, "iframeCount": 0,
              "forms": [
                {"rect": [50,60,80,80], "css": "block/visible/op=1", "hitSelf": true, "stack": ["form#a"]},
                {"rect": [120,60,80,80], "css": "block/visible/op=1", "hitSelf": true, "stack": ["form#b"]}
              ],
              "inputs": [], "imgs": [], "grid": [], "iframes": []
            }
        """.trimIndent()

        val report = buildWarehouseWebDebugReport(json, contextLines, emptyList())
        assertTrue(report.contains("visibleClientRect=[100,50,600,850]"))
        // form#a 中心 x=90 < 左边界 100：虽然几何可见但在当前可视窗口左侧外面
        assertTrue(report.contains("center=(90,100) inView=false"))
        // form#b 中心 x=160 落在 [100,600] 内
        assertTrue(report.contains("center=(160,100) inView=true"))
    }

    @Test
    fun `null 空串与非 JSON 快照都输出兜底报告且保留原生状态与日志`() {
        for (bad in listOf(null, "", "not-json", "[]")) {
            val report = buildWarehouseWebDebugReport(bad, contextLines, listOf("log-line-1"))
            assertTrue(report.contains("snapshot=UNAVAILABLE"))
            assertTrue(report.contains("nativeWebViewScale=0.38"))
            assertTrue(report.contains("nativeViewSizePx=1280x2155"))
            assertTrue(report.contains("log-line-1"))
        }
    }

    @Test
    fun `stripWarehouseUrlQuery 去掉 query 与 fragment`() {
        val stripped = stripWarehouseUrlQuery("https://cas.mku.edu.cn/cas/login?service=x&ticket=ST-123#top")
        assertTrue(stripped == "https://cas.mku.edu.cn/cas/login")
        assertTrue(stripWarehouseUrlQuery("") == "null")
        assertTrue(stripWarehouseUrlQuery(null) == "null")
    }

    @Test
    fun `采集脚本同步返回 JSON 且不采集输入值与原始 query`() {
        val script = WAREHOUSE_DEBUG_SNAPSHOT_JS
        assertTrue("脚本必须非空，否则下面的否定式断言恒真", script.isNotBlank())
        assertTrue(script.startsWith("(() => {") && script.trimEnd().endsWith("})()"))
        assertTrue(script.contains("return JSON.stringify("))
        assertTrue(script.contains("elementsFromPoint"))
        assertTrue(script.contains("visualViewport"))
        assertTrue(script.contains("grid"))
        assertTrue(script.contains("pointer-events"))
        assertTrue(script.contains("content-visibility"))
        assertFalse("绝不读取输入框内容", script.contains(".value"))
        // 只放宽「只枚举参数名」那一行（防中转页卡死看不到 URL 结构）；其余任何地方出现 location.search 一律判红
        val searchLines = script.lines().filter { it.contains("location.search") }
        assertTrue("location.search 只允许出现在唯一一行只取键代码中", searchLines.size == 1)
        assertTrue(
            "只允许 URLSearchParams 枚举参数名，绝不读取参数值",
            searchLines[0].trim() ==
                "new URLSearchParams(location.search).forEach((_, k) => { queryKeys.push(String(k).slice(0, 30)); });",
        )
        assertFalse(
            "不读取原始 location.href 属性（引号包裹的脚本特征检测字面量除外）",
            Regex("""(?<!['"])location\.href(?!['"])""").containsMatchIn(script),
        )
    }

    @Test
    fun `报告输出祖先链样式规则并把零尺寸元素单独标记不误导 inView`() {
        val json = """
            {
              "url": "https://cas.mku.edu.cn/cas/login", "title": "t", "readyState": "complete",
              "metaVp": "width=1024", "origMetaVp": "width=device-width",
              "iw": 1024, "ih": 1762, "cw": 1024, "screenW": 394, "screenH": 853, "dpr": 3.25,
              "vv": {"w": 1024, "h": 1761, "scale": 0.3848, "ox": 0, "oy": 0, "px": 0, "py": 0},
              "sx": 0, "sy": 0, "htmlCss": "h=0px", "bodyCss": "h=0px",
              "mainFormCss": "pe=none pos=static bg=none", "formAncestors": ["div.sw-login [xy=0,0 1024x0 pe=none ov=hidden]"],
              "logoAncestors": ["div.logo-wrap [xy=0,0 394x120 pe=auto ov=visible]"],
              "cssRules": ["body { height:0; overflow:hidden }"],
              "text": "教务系统", "formCount": 1, "inputCount": 2, "iframeCount": 0,
              "forms": [{"rect":[480,165,448,164],"css":"block/visible/op=1","hitSelf":false,"stack":["html"]}],
              "inputs": [
                {"kind":"button","ph":"","rect":[0,0,0,0],"css":"inline-block/visible/op=1","pos":"static/z=auto","pe":"none","hitSelf":false,"stack":["html"]},
                {"kind":"text","ph":"账号","rect":[480,165,448,40],"css":"inline-block/visible/op=1","pos":"static/z=auto","pe":"none","hitSelf":false,"stack":["html"]}
              ],
              "imgs": [], "grid": [], "iframes": []
            }
        """.trimIndent()

        val report = buildWarehouseWebDebugReport(json, contextLines, emptyList())
        assertTrue(report.contains("mainForm.fullCss: pe=none pos=static bg=none"))
        assertTrue(report.contains("anc[0] div.sw-login [xy=0,0 1024x0 pe=none ov=hidden]"))
        assertTrue(report.contains("[Logo Ancestors (visible reference group)]"))
        assertTrue(report.contains("css[0] body { height:0; overflow:hidden }"))
        assertTrue(report.contains("zeroSizeListedInputs=1"))
        assertTrue(report.contains("input[0] type=button ph= zeroSize rect=[0,0,0,0]"))
        assertTrue(report.contains("pe=none\n"))
    }

    @Test
    fun `中转页线索只输出参数名与脚本特征计数不输出参数值`() {
        val js = WAREHOUSE_DEBUG_SNAPSHOT_JS
        assertTrue(js.contains("new URLSearchParams(location.search).forEach((_, k)"))
        assertFalse("只读参数名，绝不遍历参数值", js.contains("URLSearchParams(location.search).forEach((v"))

        val json = """
            {
              "url": "https://sso.cqu.edu.cn/login?ticket=ST-SECRET-VALUE", "title": "统一身份认证平台",
              "readyState": "complete", "metaVp": "width=device-width", "origMetaVp": "width=device-width",
              "iw": 394, "ih": 663, "cw": 394, "screenW": 394, "screenH": 853, "dpr": 3.25,
              "vv": {"w": 394, "h": 663, "scale": 1, "ox": 0, "oy": 0, "px": 0, "py": 0},
              "sx": 0, "sy": 0, "htmlCss": "h=0px", "bodyCss": "h=0px", "text": "",
              "referrer": "https://my.cqu.edu.cn/workspace?token=REF-SECRET",
              "queryKeys": ["ticket", "service"], "metaRefresh": "none",
              "scriptSrcs": ["https://sso.cqu.edu.cn/login.js?ts=123"], "inlineScriptCount": 1,
              "inlineScriptHints": {"form.submit": 1},
              "formCount": 1, "inputCount": 0, "iframeCount": 0,
              "forms": [{"rect":[0,0,0,0],"css":"block/visible/op=1","action":"https://sso.cqu.edu.cn/cas/login?p=1","method":"post","hitSelf":false,"stack":[]}],
              "inputs": [], "imgs": [], "grid": [], "iframes": []
            }
        """.trimIndent()

        val report = buildWarehouseWebDebugReport(json, contextLines, emptyList())
        assertTrue(report.contains("[Navigation / Redirect Middle-Page Clues"))
        assertTrue(report.contains("queryParamNames=ticket,service"))
        assertTrue(report.contains("inlineScriptCount=1 inlineScriptHints(form.submit/location.replace/href/reload counts)=form.submit=1"))
        assertTrue(report.contains("method=post"))
        assertTrue(report.contains("scriptSrc[0]=https://sso.cqu.edu.cn/login.js"))
        assertFalse(report.contains("ST-SECRET-VALUE"))
        assertFalse(report.contains("REF-SECRET"))
    }
}
