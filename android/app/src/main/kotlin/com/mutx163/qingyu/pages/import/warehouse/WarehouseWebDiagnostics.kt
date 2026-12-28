package com.mutx163.qingyu.pages.import.warehouse

import com.mutx163.qingyu.core.MiniJson

/**
 * 教务网页登录页「DOM 在、画面白」现场诊断探针（仅 `BuildConfig.DEBUG` 宿主侧开启）。
 *
 * 只产出三条短文本（由 [formatWarehouseDomDiagnosticLines] 组装），宿主走既有的
 * `recordWarehouseConsoleMessage("log", …)` 进导入执行日志（≤500 字/条，超长截断兜底 450）。
 *
 * 安全边界：
 * - 不读、不输出任何输入框的值（只报坐标与样式）；
 * - 失败资源 URL 在 JS 里先剥成 `host + pathname`（不带 `scheme://`、不带 query/hash，
 *   不带 token 参数），Kotlin 侧只负责长度截断；
 * - 纯 JVM 文件，L0 可直接测格式化逻辑。
 */

/** 尽早注入（`onPageStarted`），用捕获阶段 `error` 监听抓静态/分包/图片加载失败的具体元素地址。 */
const val WAREHOUSE_DIAG_RESOURCE_PROBE_JS: String = """
(() => {
  if (window.__qingyuDiagProbeInstalled) return;
  window.__qingyuDiagProbeInstalled = true;
  window.__qingyuFailedRes = [];
  window.addEventListener('error', (e) => {
    try {
      const t = e && e.target;
      if (!t || t === window) return;
      const u = t.src || t.href;
      if (!u) return;
      let s = String(u);
      try { const x = new URL(s, location.href); s = x.host + x.pathname; } catch (_) {}
      const arr = window.__qingyuFailedRes;
      if (arr.indexOf(s) < 0 && arr.length < 6) arr.push(s.slice(0, 70));
    } catch (_) {}
  }, true);
})();
"""

/** 延迟采样：原生侧视图参数由宿主补齐，这里只回传页面侧 l1 / l2 / l3 三串短文本。 */
const val WAREHOUSE_DIAG_GEOMETRY_PROBE_JS: String = """
(() => {
  const r = (el) => {
    if (!el) return 'none';
    const b = el.getBoundingClientRect();
    return Math.round(b.x) + ',' + Math.round(b.y) + ',' + Math.round(b.width) + 'x' + Math.round(b.height);
  };
  const st = (el) => {
    if (!el) return 'none';
    const c = getComputedStyle(el);
    return c.display + '/' + c.visibility + '/' + Number(c.opacity).toFixed(2);
  };
  const tag = (el) => {
    if (!el || !el.tagName) return 'none';
    const cls = (typeof el.className === 'string' && el.className.trim())
      ? '.' + el.className.trim().split(/\s+/).slice(0, 2).join('.')
      : '';
    return (el.tagName.toLowerCase() + (el.id ? '#' + el.id : '') + cls).slice(0, 36);
  };
  const body = document.body;
  const inp = document.querySelector('input[type="password"]') || document.querySelector('input');
  let hideBy = 'none';
  let p = inp;
  while (p && p !== document.documentElement) {
    const c = getComputedStyle(p);
    if (c.display === 'none' || c.visibility === 'hidden' || Number(c.opacity) < 0.05) {
      hideBy = tag(p) + ':' + c.display + '/' + c.visibility + '/' + Number(c.opacity).toFixed(2);
      break;
    }
    p = p.parentElement;
  }
  const centerEl = document.elementFromPoint(window.innerWidth / 2, window.innerHeight / 2);
  const meta = document.querySelector('meta[name="viewport"]');
  const failed = (window.__qingyuFailedRes || []).slice(0, 2).join('|');
  return JSON.stringify({
    l1: 'loc=' + location.host + location.pathname.slice(0, 24) +
      ' win=' + window.innerWidth + 'x' + window.innerHeight +
      ' docW=' + (document.documentElement ? document.documentElement.clientWidth : 0) +
      ' vp=' + (meta ? (meta.getAttribute('content') || '') : 'none'),
    l2: 'body=' + r(body) + ' [' + st(body) + '] bg=' + (body ? getComputedStyle(body).backgroundColor : 'none') +
      ' center=' + tag(centerEl),
    l3: 'inp=' + tag(inp) + ' rect=' + r(inp) + ' [' + st(inp) + '] hideBy=' + hideBy.slice(0, 70) +
      ' failed=' + (failed || 'none')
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
