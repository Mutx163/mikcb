package com.mutx163.qingyu.pages.import.warehouse

import com.mutx163.qingyu.core.MiniJson

/**
 * 教务网页登录页「DOM 在、画面白」现场诊断探针（仅 `BuildConfig.DEBUG` 宿主侧开启）。
 *
 * 只产出三条短文本（由 [formatWarehouseDomDiagnosticLines] 组装），宿主走既有的
 * `recordWarehouseConsoleMessage("log", …)` 进导入执行日志（≤500 字/条，截断兜底 450）。
 *
 * 安全边界：
 * - 不读、不输出任何输入框的值（只报坐标、样式与标签结构）；
 * - URL 在 JS 里先剥成 `host + pathname`（不带 scheme、query、hash，不带 token 参数）；
 * - 纯 JVM 文件，L0 可直接测格式化逻辑。
 */

/** 尽早注入（`onPageStarted`），捕获资源加载失败与未处理 Promise 拒绝里的元素信息。 */
const val WAREHOUSE_DIAG_RESOURCE_PROBE_JS: String = """
(() => {
  if (window.__qingyuDiagProbeInstalled) return;
  window.__qingyuDiagProbeInstalled = true;
  window.__qingyuFailedRes = [];
  window.__qingyuRejects = [];
  const shortUrl = (u) => {
    if (!u) return 'empty';
    try { const x = new URL(String(u), location.href); return (x.host + x.pathname).slice(0, 65); } catch (_) { return String(u).slice(0, 40); }
  };
  window.addEventListener('error', (e) => {
    try {
      const t = e && e.target;
      if (!t || t === window || !t.tagName) return;
      const attr = t.getAttribute('src') || t.getAttribute('href') || '';
      const item = t.tagName + '[' + String(attr).slice(0, 35) + '=>' + shortUrl(t.src || t.href) + ']';
      const arr = window.__qingyuFailedRes;
      if (arr.indexOf(item) < 0 && arr.length < 6) arr.push(item);
    } catch (_) {}
  }, true);
  window.addEventListener('unhandledrejection', (e) => {
    try {
      const r = e && e.reason;
      const t = r && r.target;
      const desc = (t && t.tagName) ? (t.tagName + '[' + shortUrl(t.src || t.href) + ']') : String(r && r.message ? r.message : r).slice(0, 50);
      const arr = window.__qingyuRejects;
      if (arr.length < 3) arr.push(desc);
    } catch (_) {}
  });
})();
"""

/** 延迟采样：往上查祖先链 display/visibility/宽高/行内 style + 样式表加载情况 + 失败元素。 */
const val WAREHOUSE_DIAG_GEOMETRY_PROBE_JS: String = """
(() => {
  const r = (el) => {
    if (!el) return 'none';
    const b = el.getBoundingClientRect();
    return Math.round(b.x) + ',' + Math.round(b.y) + ',' + Math.round(b.width) + 'x' + Math.round(b.height);
  };
  const tag = (el) => {
    if (!el || !el.tagName) return 'none';
    const cls = (typeof el.className === 'string' && el.className.trim())
      ? '.' + el.className.trim().split(/\s+/).slice(0, 2).join('.')
      : '';
    return (el.tagName.toLowerCase() + (el.id ? '#' + el.id : '') + cls).slice(0, 28);
  };
  const html = document.documentElement;
  const body = document.body;
  const meta = document.querySelector('meta[name="viewport"]');
  const inp = document.querySelector('input[type="password"]') || document.querySelector('input');
  const chain = [];
  let p = inp;
  let depth = 0;
  while (p && depth < 4) {
    const c = getComputedStyle(p);
    const inline = p.getAttribute && p.getAttribute('style');
    chain.push(tag(p) + '[' + r(p) + ' ' + c.display + '/' + c.visibility + (inline ? ' st=' + inline.slice(0, 24) : '') + ']');
    p = p.parentElement;
    depth++;
  }
  // 找到第一个 computed visibility != visible 或 display == none 的非 input 祖先
  let hiddenAnc = 'none';
  let q = inp && inp.parentElement;
  while (q && q !== html) {
    const c = getComputedStyle(q);
    if (c.display === 'none' || c.visibility === 'hidden') {
      hiddenAnc = tag(q) + '(' + (q.getAttribute('style') || c.visibility) + ')';
      break;
    }
    q = q.parentElement;
  }
  let cssLinks = 0, cssLoaded = 0;
  document.querySelectorAll('link[rel="stylesheet"]').forEach((l) => {
    cssLinks++;
    try { if (l.sheet && l.sheet.cssRules && l.sheet.cssRules.length > 0) cssLoaded++; } catch (_) { cssLoaded++; }
  });
  const failed = (window.__qingyuFailedRes || []).slice(0, 2).join('|');
  const rej = (window.__qingyuRejects || []).slice(0, 2).join('|');
  return JSON.stringify({
    l1: 'loc=' + location.host + location.pathname.slice(0, 20) +
      ' html=' + r(html) + ' body=' + r(body) + ' css=' + cssLoaded + '/' + cssLinks +
      ' vp=' + (meta ? (meta.getAttribute('content') || '').slice(0, 40) : 'none'),
    l2: 'chain=' + (chain.join(' > ') || 'no-input') + ' hidAnc=' + hiddenAnc.slice(0, 70),
    l3: 'failed=' + (failed || 'none') + ' rej=' + (rej || 'none')
  });
})();
"""

/**
 * 把 `evaluateJavascript` 回传的 JSON 文本（含 `l1`/`l2`/`l3` 三键）与原生视图摘要组装成
 * 三条导入日志文本；坏 JSON 也回一条带 `js=null` 的诊断（方便分辨「脚本没跑」与「样式藏了」）。
 */
fun formatWarehouseDomDiagnosticLines(jsJson: String?, nativeSummary: String): List<String> {
    val map = MiniJson.tryParse(jsJson?.trim().orEmpty()) as? Map<*, *>
        ?: return listOf(("DOM-DIAG-1 $nativeSummary js=null").take(450))
    val l1 = (map["l1"] as? String).orEmpty()
    val l2 = (map["l2"] as? String).orEmpty()
    val l3 = (map["l3"] as? String).orEmpty()
    return listOf(
        ("DOM-DIAG-1 $nativeSummary $l1").take(450),
        ("DOM-DIAG-2 $l2").take(450),
        ("DOM-DIAG-3 $l3").take(450),
    )
}
