package com.mutx163.qingyu.pages.import.warehouse

import com.mutx163.qingyu.core.MiniJson
import java.util.Locale

/**
 * 「复制网页调试报告给 AI」的现场采集脚本与纯 JVM 报告组装器（2026-12-28 用户要求）。
 *
 * 用户场景：教务网页出现「只有左上角 logo，表单看不见/点不中」这类故障时，定时探针和 logcat
 * 既慢又对不上肉眼画面。这里在**用户点按钮的那一刻**同步跑一次采集 JS，把：
 * - 布局视口 / 视觉视口（visualViewport 宽、高、缩放、偏移）与原生 WebView 尺寸/缩放并列；
 * - 非零尺寸的 form / input / 图片（优先展示）的几何框、计算样式与中心点真实命中栈；
 * - 主表单与可见 logo 各自的完整祖先链（含 `pointer-events` / `overflow` / `contain` /
 *   `content-visibility` / `transform` / `clip-path` / 背景色）——对照「能显示的」与「不能显示的」分叉点；
 * - 同源样式表（含 `@media` 内部规则）里命中 `html/body/form/login` 的关键 CSS 规则原文；
 * - 当前视觉可视区内 3×3 网格点的真实命中栈（屏幕各位置到底画的是谁）；
 * 整理成一段**英文标签 + 精确数值**的结构化文本（AI 直接可读；不含中文字面量，不涨 CJK 棘轮）。
 *
 * 隐私与脱敏硬约束：
 * - 绝不读取输入框内容（脚本里不出现 `.value`），密码/账号明文一律不进报告；
 * - 页面地址与图片地址一律去掉 query / hash / userinfo（CAS `ticket` 等票据不外泄）；
 * - 报告模板全部使用 ASCII 英文字面量，中文标签只通过 ARB 上屏，不走本文件。
 */
const val WAREHOUSE_DEBUG_SNAPSHOT_JS: String = """(() => {
  try {
    const cleanUrl = (raw) => {
      const s = String(raw || '');
      if (!s) return '';
      if (s.indexOf('data:') === 0) return 'data:uri(len=' + s.length + ')';
      const cut = s.split('?')[0].split('#')[0];
      const sep = cut.indexOf('://');
      if (sep < 0) return cut.slice(0, 150);
      const head = cut.slice(0, sep + 3);
      const tail = cut.slice(sep + 3).replace(/^[^@/]*@/, '');
      return (head + tail).slice(0, 170);
    };
    const tag = (el) => {
      if (!el || !el.tagName) return 'none';
      let s = String(el.tagName).toLowerCase();
      if (el.id) s += '#' + String(el.id).slice(0, 24);
      const cls = (el.getAttribute('class') || '').trim().split(/\s+/);
      const first = cls.length > 0 ? cls[0] : '';
      if (first && first.indexOf('[') < 0 && first.length <= 24) s += '.' + first;
      return s.slice(0, 56);
    };
    const shortBg = (c) => (!c || c === 'rgba(0, 0, 0, 0)' || c === 'transparent') ? 'none' : c;
    const rectOf = (el) => {
      const r = el.getBoundingClientRect();
      return [Math.round(r.left), Math.round(r.top), Math.round(r.width), Math.round(r.height)];
    };
    const isSized = (el) => {
      const r = el.getBoundingClientRect();
      return r.width > 0 && r.height > 0;
    };
    const sizedFirst = (a, b) => ((isSized(a) ? 0 : 1) - (isSized(b) ? 0 : 1));
    const brief = (el) => {
      if (!el || !el.tagName) return 'none';
      const cs = getComputedStyle(el);
      const r = el.getBoundingClientRect();
      return tag(el) + '[xy=' + Math.round(r.left) + ',' + Math.round(r.top) +
        ' ' + Math.round(r.width) + 'x' + Math.round(r.height) +
        ' pos=' + cs.position + ' pe=' + cs.pointerEvents + ' bg=' + shortBg(cs.backgroundColor).slice(0, 24) + ']';
    };
    const stackInfo = (el, cx, cy) => {
      const list = document.elementsFromPoint(cx, cy) || [];
      const top = list[0] || null;
      const hitSelf = !!top && (top === el || (el.contains && el.contains(top)));
      return {
        hitSelf: hitSelf,
        stack: Array.prototype.slice.call(list, 0, 3).map(brief)
      };
    };
    const visCss = (el) => {
      const cs = getComputedStyle(el);
      return cs.display + '/' + cs.visibility + '/op=' + cs.opacity;
    };
    const fullCss = (el) => {
      const cs = getComputedStyle(el);
      let s = 'pe=' + cs.pointerEvents + ' pos=' + cs.position + ' z=' + cs.zIndex +
        ' op=' + cs.opacity + ' ov=' + cs.overflow + '/' + cs.overflowX +
        ' bg=' + shortBg(cs.backgroundColor).slice(0, 24);
      if (cs.transform && cs.transform !== 'none') s += ' tf=' + cs.transform.slice(0, 34);
      if (cs.contain && cs.contain !== 'none') s += ' contain=' + cs.contain;
      if (cs.contentVisibility && cs.contentVisibility !== 'visible') s += ' cv=' + cs.contentVisibility;
      if (cs.clipPath && cs.clipPath !== 'none') s += ' clipPath=' + cs.clipPath.slice(0, 28);
      if (cs.clip && cs.clip !== 'auto') s += ' clip=' + cs.clip;
      if (cs.maxHeight && cs.maxHeight !== 'none') s += ' maxH=' + cs.maxHeight;
      return s;
    };
    const rootCss = (el) => {
      if (!el) return 'missing';
      const cs = getComputedStyle(el);
      return 'display=' + cs.display + ' vis=' + cs.visibility + ' h=' + cs.height +
        ' pos=' + cs.position + ' ov=' + cs.overflow + '/' + cs.overflowX +
        ' pe=' + cs.pointerEvents + ' bg=' + shortBg(cs.backgroundColor).slice(0, 24);
    };
    const ancChain = (start) => {
      const chain = [];
      let cur = start;
      let k = 0;
      while (cur && cur.nodeType === 1 && k < 14) {
        const r = cur.getBoundingClientRect();
        chain.push(tag(cur) + ' [xy=' + Math.round(r.left) + ',' + Math.round(r.top) +
          ' ' + Math.round(r.width) + 'x' + Math.round(r.height) + ' ' + fullCss(cur) + ']');
        if (cur === document.documentElement) break;
        cur = cur.parentElement;
        k++;
      }
      return chain;
    };
    const allMetaVp = document.querySelectorAll('meta[name="viewport"]');
    const meta = allMetaVp.length > 0 ? allMetaVp[0] : null;
    const vv = window.visualViewport;
    const allForms = Array.prototype.slice.call(document.querySelectorAll('form'));
    allForms.sort(sizedFirst);
    const formEls = allForms.slice(0, 5);
    const forms = formEls.map((el) => {
      const r = el.getBoundingClientRect();
      const cx = Math.round(r.left + r.width / 2);
      const cy = Math.round(r.top + r.height / 2);
      const st = stackInfo(el, cx, cy);
      return {
        rect: rectOf(el),
        css: visCss(el),
        action: cleanUrl(el.getAttribute('action') || ''),
        method: String(el.method || 'get'),
        hitSelf: st.hitSelf,
        stack: st.stack
      };
    });
    const allInputs = Array.prototype.slice.call(
      document.querySelectorAll('input:not([type="hidden"]), select, textarea, button'));
    allInputs.sort(sizedFirst);
    const inputEls = allInputs.slice(0, 14);
    const inputs = inputEls.map((el) => {
      const r = el.getBoundingClientRect();
      const cx = Math.round(r.left + r.width / 2);
      const cy = Math.round(r.top + r.height / 2);
      const cs = getComputedStyle(el);
      const st = stackInfo(el, cx, cy);
      return {
        kind: el.tagName === 'INPUT' ? String(el.type) : String(el.tagName).toLowerCase(),
        name: String(el.getAttribute('name') || '').slice(0, 24),
        ph: String(el.getAttribute('placeholder') || '').slice(0, 20),
        rect: rectOf(el),
        css: visCss(el),
        pos: cs.position + '/z=' + cs.zIndex,
        pe: cs.pointerEvents,
        hitSelf: st.hitSelf,
        stack: st.stack
      };
    });
    const allImgs = Array.prototype.slice.call(document.querySelectorAll('img'));
    allImgs.sort(sizedFirst);
    const imgEls = allImgs.slice(0, 8);
    const imgs = imgEls.map((el) => {
      const r = el.getBoundingClientRect();
      const cx = Math.round(r.left + r.width / 2);
      const cy = Math.round(r.top + r.height / 2);
      const st = stackInfo(el, cx, cy);
      return {
        src: cleanUrl(el.currentSrc || el.src),
        rect: rectOf(el),
        loaded: !!(el.complete && el.naturalWidth > 0),
        nat: el.naturalWidth + 'x' + el.naturalHeight,
        css: visCss(el),
        inTop: st.hitSelf,
        stack: st.stack
      };
    });
    const mainForm = formEls.length > 0 ? formEls[0] : null;
    const firstLogo = imgEls.length > 0 ? imgEls[0] : null;
    const cssRules = [];
    const propsToRead = ['display', 'visibility', 'height', 'min-height', 'max-height', 'overflow',
      'overflow-x', 'overflow-y', 'position', 'pointer-events', 'contain', 'content-visibility', 'transform', 'opacity'];
    const pushRules = (rules) => {
      if (!rules || cssRules.length >= 20) return;
      for (let i = 0; i < rules.length && cssRules.length < 20; i++) {
        const r = rules[i];
        if (r.cssRules && !r.selectorText) {
          try { pushRules(r.cssRules); } catch (_) {}
          continue;
        }
        if (!r.selectorText || !r.style) continue;
        const sel = r.selectorText;
        if (!/(^|[\s,>+])(html|body)|form|login|sw-|container|#app/i.test(sel)) continue;
        const st = r.style;
        const parts = [];
        for (const p of propsToRead) {
          const v = st.getPropertyValue(p);
          if (v) parts.push(p + ':' + v);
        }
        if (parts.length > 0) {
          cssRules.push((sel.slice(0, 70) + ' { ' + parts.join('; ') + ' }').slice(0, 210));
        }
      }
    };
    const sheets = document.styleSheets || [];
    for (let s = 0; s < sheets.length && cssRules.length < 20; s++) {
      try { pushRules(sheets[s].cssRules); } catch (_) {}
    }
    const vw = vv ? vv.width : window.innerWidth;
    const vh = vv ? vv.height : window.innerHeight;
    const vx = vv ? vv.offsetLeft : 0;
    const vy = vv ? vv.offsetTop : 0;
    const grid = [];
    [0.15, 0.5, 0.85].forEach((fx) => {
      [0.12, 0.5, 0.88].forEach((fy) => {
        const gx = Math.round(vx + vw * fx);
        const gy = Math.round(vy + vh * fy);
        const list = document.elementsFromPoint(gx, gy) || [];
        grid.push({
          fx: fx, fy: fy, x: gx, y: gy,
          stack: Array.prototype.slice.call(list, 0, 3).map(brief)
        });
      });
    });
    const iframeEls = Array.prototype.slice.call(document.querySelectorAll('iframe'), 0, 4);
    const iframes = iframeEls.map((el) => ({
      src: cleanUrl(el.getAttribute('src') || ''),
      rect: rectOf(el),
      css: visCss(el)
    }));
    const queryKeys = [];
    try {
      new URLSearchParams(location.search).forEach((_, k) => { queryKeys.push(String(k).slice(0, 30)); });
    } catch (_) {}
    const refreshMeta = document.querySelector('meta[http-equiv="refresh"], meta[http-equiv="Refresh"]');
    let metaRefresh = 'none';
    if (refreshMeta) {
      const rawC = String(refreshMeta.getAttribute('content') || '');
      const ui = rawC.indexOf('url=');
      metaRefresh = ui >= 0 ? (rawC.slice(0, ui + 4) + cleanUrl(rawC.slice(ui + 4))).slice(0, 180) : rawC.slice(0, 40);
    }
    const scriptSrcs = [];
    const scripts = document.scripts || [];
    let inlineTotal = 0;
    const hints = {};
    for (let i = 0; i < scripts.length; i++) {
      const sc = scripts[i];
      const src = sc.getAttribute('src');
      if (src) {
        if (scriptSrcs.length < 15) scriptSrcs.push(cleanUrl(src));
      } else {
        inlineTotal++;
        const t = sc.text || '';
        if (t.indexOf('.submit(') >= 0) hints['form.submit'] = (hints['form.submit'] || 0) + 1;
        if (t.indexOf('location.replace') >= 0) hints['location.replace'] = (hints['location.replace'] || 0) + 1;
        if (t.indexOf('location.href') >= 0) hints['location.href'] = (hints['location.href'] || 0) + 1;
        if (t.indexOf('location.reload') >= 0) hints['location.reload'] = (hints['location.reload'] || 0) + 1;
      }
    }
    return JSON.stringify({
      url: location.protocol + '//' + location.host + location.pathname,
      referrer: cleanUrl(document.referrer || ''),
      queryKeys: queryKeys,
      metaRefresh: metaRefresh,
      scriptSrcs: scriptSrcs,
      inlineScriptCount: inlineTotal,
      inlineScriptHints: hints,
      title: String(document.title || '').slice(0, 100),
      readyState: String(document.readyState || ''),
      metaVp: meta ? String(meta.getAttribute('content') || '') : 'none',
      metaVpParent: meta && meta.parentElement ? tag(meta.parentElement) : 'none',
      metaVpCount: allMetaVp.length,
      origMetaVp: (window.__qingyuOriginalViewport === undefined) ? 'not-captured' : String(window.__qingyuOriginalViewport),
      iw: window.innerWidth, ih: window.innerHeight, cw: document.documentElement.clientWidth,
      screenW: window.screen ? window.screen.width : 0,
      screenH: window.screen ? window.screen.height : 0,
      dpr: window.devicePixelRatio || 1,
      vv: vv ? {
        w: Math.round(vv.width * 100) / 100, h: Math.round(vv.height * 100) / 100,
        scale: Math.round(vv.scale * 10000) / 10000,
        ox: Math.round(vv.offsetLeft * 100) / 100, oy: Math.round(vv.offsetTop * 100) / 100,
        px: Math.round(vv.pageLeft * 100) / 100, py: Math.round(vv.pageTop * 100) / 100
      } : null,
      sx: Math.round(window.scrollX), sy: Math.round(window.scrollY),
      htmlCss: rootCss(document.documentElement),
      bodyCss: rootCss(document.body),
      mainFormCss: mainForm ? fullCss(mainForm) : 'no form',
      formAncestors: mainForm ? ancChain(mainForm.parentElement) : [],
      logoAncestors: firstLogo ? ancChain(firstLogo.parentElement) : [],
      cssRules: cssRules,
      text: String((document.body && document.body.innerText) || '').replace(/\s+/g, ' ').slice(0, 240),
      formCount: document.querySelectorAll('form').length,
      inputCount: document.querySelectorAll('input:not([type="hidden"])').length,
      iframeCount: document.querySelectorAll('iframe').length,
      forms: forms, inputs: inputs, imgs: imgs, grid: grid, iframes: iframes
    });
  } catch (err) {
    return JSON.stringify({ jsError: String(err).slice(0, 180) });
  }
})()
"""

/** 去掉 URL 的 query / fragment（CAS ticket、session 参数不外发）。 */
internal fun stripWarehouseUrlQuery(raw: String?): String {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return "null"
    return text.substringBefore('?').substringBefore('#')
}

private fun asMap(v: Any?): Map<*, *>? = v as? Map<*, *>

private fun asList(v: Any?): List<*>? = v as? List<*>

private fun strField(m: Map<*, *>, key: String, fallback: String = "?"): String =
    m[key]?.toString() ?: fallback

private fun numField(m: Map<*, *>, key: String): Double? = (m[key] as? Number)?.toDouble()

private fun fmtNum(d: Double): String =
    if (d == Math.floor(d) && !d.isInfinite()) {
        d.toLong().toString()
    } else {
        String.format(Locale.US, "%.4f", d).trimEnd('0').trimEnd('.')
    }

private fun rectOfMap(m: Map<*, *>): List<Any?> = asList(m["rect"]) ?: emptyList<Any?>()

private fun isZeroSize(rect: List<Any?>): Boolean {
    val w = (rect.getOrNull(2) as? Number)?.toDouble() ?: 0.0
    val h = (rect.getOrNull(3) as? Number)?.toDouble() ?: 0.0
    return w <= 0.0 || h <= 0.0
}

private fun rectCenter(rect: List<Any?>): Pair<Double, Double> {
    val l = (rect.getOrNull(0) as? Number)?.toDouble() ?: 0.0
    val t = (rect.getOrNull(1) as? Number)?.toDouble() ?: 0.0
    val w = (rect.getOrNull(2) as? Number)?.toDouble() ?: 0.0
    val h = (rect.getOrNull(3) as? Number)?.toDouble() ?: 0.0
    return (l + w / 2.0) to (t + h / 2.0)
}

private fun fmtRect(rect: List<Any?>): String =
    "[" + (0 until 4).joinToString(",") { idx ->
        val n = (rect.getOrNull(idx) as? Number)?.toDouble()
        if (n == null) "?" else fmtNum(n)
    } + "]"

private fun fmtStack(m: Map<*, *>): String {
    val stack = asList(m["stack"]) ?: return "empty (no element hit at this point)"
    if (stack.isEmpty()) return "empty (no element hit at this point)"
    return stack.mapIndexed { idx, item -> "${idx + 1}) $item" }.joinToString("  |  ")
}

private fun appendChain(out: StringBuilder, label: String, list: List<*>) {
    out.appendLine("[$label]")
    if (list.isEmpty()) out.appendLine("(none)")
    list.forEachIndexed { idx, item -> out.appendLine("  anc[$idx] $item") }
}

/**
 * 把现场采集 JSON + 原生侧状态 + 近期日志组装成一份可直接粘贴给 AI 的英文结构化报告。
 *
 * 纯 JVM 无 Android 依赖：解析统一走 [MiniJson.tryParse]（坏 JSON 返回 null 不抛异常），
 * 字段缺失全部安全回落占位符；JS 超时或失败时照样输出原生上下文和近期日志。
 * 换行统一 `\n`（避免 Windows `\r\n` 混入剪贴板文本）。
 *
 * @param snapshotJson [WAREHOUSE_DEBUG_SNAPSHOT_JS] 的返回值（已去外层引号的 JSON 文本），null 表示未取到/超时
 * @param contextLines 原生 WebView 与会话状态行（调用方组装，每行一个 `k=v`）
 * @param recentLogLines 近期导入/桥/页面 console 日志（已脱敏，一行一条）
 */
fun buildWarehouseWebDebugReport(
    snapshotJson: String?,
    contextLines: List<String>,
    recentLogLines: List<String>,
): String {
    val out = StringBuilder(12000)
    out.appendLine("=== QINGYU WEBVIEW DEBUG REPORT (paste to AI for diagnosis) ===")
    out.appendLine("Coordinate guide: rect=[left,top,width,height] and hit-test points are in client CSS px (same space as getBoundingClientRect / elementFromPoint).")
    out.appendLine("visibleClientRect is the on-screen visible area inside that same client space. inView=true means element center is inside visibleClientRect.")
    out.appendLine("hitSelf=true means the topmost element at the center point IS this element. If inView=true but hitSelf=false, inspect stack: either an overlay is above it, or an ancestor disables hit-testing/painting (check pe=pointer-events, contain, cv=content-visibility, ov=overflow in ancestor chains).")
    out.appendLine("nativeWebViewScale note: Android WebView.getScale() is physical px per CSS px (expected ≈ dpr * visualViewport.scale), NOT the CSS pageScaleFactor itself.")
    out.appendLine("Privacy: input values/passwords are never collected; URL query/hash/tickets are stripped.")
    out.appendLine()
    out.appendLine("[App & Native WebView]")
    contextLines.forEach { out.appendLine(it) }

    val root = snapshotJson?.let { MiniJson.tryParse(it) } as? Map<*, *>
    if (root == null) {
        out.appendLine()
        out.appendLine("[Page Snapshot]")
        out.appendLine("snapshot=UNAVAILABLE (JS did not return JSON in time; page main thread may be blocked, or WebView unavailable)")
        out.appendLine("rawResultPreview=" + (snapshotJson?.take(240) ?: "null"))
        appendRecentLogs(out, recentLogLines)
        return out.toString().replace("\r\n", "\n")
    }

    val vv = asMap(root["vv"])
    val vx = vv?.let { numField(it, "ox") } ?: 0.0
    val vy = vv?.let { numField(it, "oy") } ?: 0.0
    val vw = vv?.let { numField(it, "w") } ?: numField(root, "iw") ?: 0.0
    val vh = vv?.let { numField(it, "h") } ?: numField(root, "ih") ?: 0.0
    val vvLeft = vx
    val vvTop = vy
    val vvRight = vx + vw
    val vvBottom = vy + vh

    fun inView(center: Pair<Double, Double>): Boolean =
        center.first >= vvLeft && center.first <= vvRight && center.second >= vvTop && center.second <= vvBottom

    val forms = asList(root["forms"]) ?: emptyList<Any?>()
    val inputs = asList(root["inputs"]) ?: emptyList<Any?>()
    val imgs = asList(root["imgs"]) ?: emptyList<Any?>()
    val grid = asList(root["grid"]) ?: emptyList<Any?>()

    val parsedInputs = inputs.mapNotNull { asMap(it) }
    val sizedInputs = parsedInputs.filter { !isZeroSize(rectOfMap(it)) }
    val visibleInputCount = sizedInputs.count { strField(it, "css").contains("/visible/") }
    val inViewInputCount = sizedInputs.count { inView(rectCenter(rectOfMap(it))) }
    val inViewAndHitSelfCount = sizedInputs.count { inView(rectCenter(rectOfMap(it))) && it["hitSelf"] == true }

    out.appendLine()
    out.appendLine("[Summary Cross-Checks]")
    out.appendLine("jsError=" + strField(root, "jsError", "none"))
    out.appendLine("visibleClientRect=[${fmtNum(vvLeft)},${fmtNum(vvTop)},${fmtNum(vvRight)},${fmtNum(vvBottom)}] (width=${fmtNum(vw)}, height=${fmtNum(vh)})")
    val vvScaleText = vv?.let { numField(it, "scale")?.let(::fmtNum) } ?: "?"
    val metaScale = Regex("initial-scale\\s*=\\s*([0-9.]+)")
        .find(strField(root, "metaVp", ""))?.groupValues?.getOrNull(1) ?: "not-in-meta"
    out.appendLine("scale comparison: metaInitialScale=$metaScale vs visualViewport.scale=$vvScaleText (compare nativeWebViewScale above against dpr*visualViewport.scale)")
    out.appendLine("layout inner=${root["iw"]}x${root["ih"]} clientWidth=${root["cw"]} vs screen=${root["screenW"]}x${root["screenH"]} dpr=${root["dpr"]}")
    out.appendLine("counts: totalForms=${root["formCount"]} totalInputs=${root["inputCount"]} totalIframes=${root["iframeCount"]} listedForms=${forms.size} listedInputs=${parsedInputs.size} zeroSizeListedInputs=${parsedInputs.size - sizedInputs.size}")
    out.appendLine("non-zero-sized inputs: cssVisible=$visibleInputCount centerInView=$inViewInputCount inViewAndHitSelf=$inViewAndHitSelfCount (out of ${sizedInputs.size} non-zero listed)")
    out.appendLine("pageUrl=${stripWarehouseUrlQuery(strField(root, "url", ""))}")
    out.appendLine("title=${strField(root, "title")}")
    out.appendLine("readyState=${strField(root, "readyState")}")

    out.appendLine()
    out.appendLine("[Navigation / Redirect Middle-Page Clues (names & counts only, no param values)]")
    out.appendLine("referrer=${stripWarehouseUrlQuery(strField(root, "referrer", "none"))}")
    val qk = asList(root["queryKeys"])?.map { it.toString() } ?: emptyList()
    out.appendLine("queryParamNames=${if (qk.isEmpty()) "(none)" else qk.joinToString(",")}")
    out.appendLine("metaRefresh=${strField(root, "metaRefresh", "none")}")
    val hints = asMap(root["inlineScriptHints"])
    val hintsText = if (hints == null || hints.isEmpty()) {
        "none"
    } else {
        hints.entries.joinToString(", ") { "${it.key}=${it.value}" }
    }
    out.appendLine("inlineScriptCount=${root["inlineScriptCount"]} inlineScriptHints(form.submit/location.replace/href/reload counts)=$hintsText")
    val srcs = asList(root["scriptSrcs"]) ?: emptyList<Any?>()
    srcs.forEachIndexed { idx, s -> out.appendLine("  scriptSrc[$idx]=${stripWarehouseUrlQuery(s?.toString())}") }

    out.appendLine()
    out.appendLine("[Viewport & Root Styles]")
    out.appendLine("metaViewport.current=${strField(root, "metaVp")} (parent=${strField(root, "metaVpParent", "?")}, count=${root["metaVpCount"] ?: "?"})")
    out.appendLine("metaViewport.original=${strField(root, "origMetaVp")}")
    val vvDesc = if (vv == null) {
        "unavailable"
    } else {
        "w=${vv["w"]} h=${vv["h"]} scale=${vv["scale"]} offset=(${vv["ox"]},${vv["oy"]}) page=(${vv["px"]},${vv["py"]})"
    }
    out.appendLine("visualViewport: $vvDesc")
    out.appendLine("window.scroll=(${root["sx"]},${root["sy"]})")
    out.appendLine("html: ${strField(root, "htmlCss")}")
    out.appendLine("body: ${strField(root, "bodyCss")}")
    out.appendLine()
    out.appendLine("[Visible Body Text (first 240 chars, whitespace collapsed)]")
    out.appendLine(strField(root, "text", "").ifBlank { "(empty innerText)" })

    out.appendLine()
    out.appendLine("[Main Form Own Style & Ancestor Chain (top-down from parent of form)]")
    out.appendLine("mainForm.fullCss: ${strField(root, "mainFormCss", "none")}")
    appendChain(out, "Form Ancestors", asList(root["formAncestors"]) ?: emptyList<Any?>())

    out.appendLine()
    appendChain(out, "Logo Ancestors (visible reference group)", asList(root["logoAncestors"]) ?: emptyList<Any?>())

    out.appendLine()
    out.appendLine("[Matched CSS Rules (same-origin sheets & @media, first 20)]")
    val cssRules = asList(root["cssRules"]) ?: emptyList<Any?>()
    if (cssRules.isEmpty()) out.appendLine("(none matched or cross-origin sheets only)")
    cssRules.forEachIndexed { idx, item -> out.appendLine("  css[$idx] $item") }

    out.appendLine()
    out.appendLine("[Forms]")
    if (forms.isEmpty()) out.appendLine("(no form elements)")
    forms.forEachIndexed { idx, item ->
        val m = asMap(item) ?: return@forEachIndexed
        val rect = rectOfMap(m)
        if (isZeroSize(rect)) {
            out.appendLine(
                "form[$idx] zeroSize rect=${fmtRect(rect)} css=${strField(m, "css")} " +
                    "action=${stripWarehouseUrlQuery(strField(m, "action"))} method=${strField(m, "method", "?")} (0-size)",
            )
            return@forEachIndexed
        }
        val c = rectCenter(rect)
        out.appendLine(
            "form[$idx] rect=${fmtRect(rect)} center=(${fmtNum(c.first)},${fmtNum(c.second)}) " +
                "inView=${inView(c)} hitSelf=${m["hitSelf"]} css=${strField(m, "css")} " +
                "action=${stripWarehouseUrlQuery(strField(m, "action"))} method=${strField(m, "method", "?")}\n    stack: ${fmtStack(m)}",
        )
    }

    out.appendLine()
    out.appendLine("[Inputs / Selects / Buttons] (non-zero size listed first)")
    if (parsedInputs.isEmpty()) out.appendLine("(no input/select/textarea/button elements)")
    parsedInputs.forEachIndexed { idx, m ->
        val rect = rectOfMap(m)
        if (isZeroSize(rect)) {
            out.appendLine("input[$idx] type=${strField(m, "kind")} ph=${strField(m, "ph", "")} zeroSize rect=${fmtRect(rect)} css=${strField(m, "css")}")
            return@forEachIndexed
        }
        val c = rectCenter(rect)
        out.appendLine(
            "input[$idx] type=${strField(m, "kind")} name=${strField(m, "name", "")} ph=${strField(m, "ph", "")} " +
                "rect=${fmtRect(rect)} center=(${fmtNum(c.first)},${fmtNum(c.second)}) inView=${inView(c)} " +
                "hitSelf=${m["hitSelf"]} css=${strField(m, "css")} pos=${strField(m, "pos")} pe=${strField(m, "pe", "?")}\n    stack: ${fmtStack(m)}",
        )
    }

    out.appendLine()
    out.appendLine("[Images / Logo]")
    if (imgs.isEmpty()) out.appendLine("(no img elements)")
    imgs.forEachIndexed { idx, item ->
        val m = asMap(item) ?: return@forEachIndexed
        val rect = rectOfMap(m)
        if (isZeroSize(rect)) {
            out.appendLine("img[$idx] zeroSize src=${stripWarehouseUrlQuery(strField(m, "src"))} rect=${fmtRect(rect)}")
            return@forEachIndexed
        }
        val c = rectCenter(rect)
        out.appendLine(
            "img[$idx] src=${stripWarehouseUrlQuery(strField(m, "src"))} rect=${fmtRect(rect)} loaded=${m["loaded"]} nat=${strField(m, "nat")} " +
                "inView=${inView(c)} onTopAtCenter=${m["inTop"]} css=${strField(m, "css")}",
        )
    }

    out.appendLine()
    out.appendLine("[Screen Hit Grid — top 3 elements actually hit at 9 points across visibleClientRect]")
    out.appendLine("Each point is expressed as fractions (fx, fy) of visibleClientRect width/height from its top-left corner.")
    grid.forEach { item ->
        val m = asMap(item) ?: return@forEach
        out.appendLine(
            "point(fx=${m["fx"]}, fy=${m["fy"]}) client=(${m["x"]},${m["y"]}): ${fmtStack(m)}",
        )
    }

    val iframes = asList(root["iframes"]) ?: emptyList<Any?>()
    if (iframes.isNotEmpty()) {
        out.appendLine()
        out.appendLine("[Iframes]")
        iframes.forEachIndexed { idx, item ->
            val m = asMap(item) ?: return@forEachIndexed
            out.appendLine("iframe[$idx] src=${stripWarehouseUrlQuery(strField(m, "src"))} rect=${fmtRect(rectOfMap(m))} css=${strField(m, "css")}")
        }
    }

    appendRecentLogs(out, recentLogLines)
    return out.toString().replace("\r\n", "\n")
}

private fun appendRecentLogs(out: StringBuilder, recentLogLines: List<String>) {
    out.appendLine()
    out.appendLine("[Recent App Import / Bridge / Console Logs] (last ${recentLogLines.size}, sanitized)")
    if (recentLogLines.isEmpty()) {
        out.appendLine("(no buffered logs)")
    }
    recentLogLines.forEach { out.appendLine(it.take(500)) }
}
