package com.mutx163.qingyu.pages.import.warehouse

/**
 * 教务网页登录页「画面白 / 只显示 logo」时间轴诊断探针（仅 `BuildConfig.DEBUG` 注入）。
 *
 * 通过官方 `addDocumentStartJavaScript`（不支持时 `onPageFinished` 补注）注入（哨兵防重），
 * 网页自己按 t=0.5s / 2s / 4s / 8s 用 `console.log`
 * 打出 `DIAG-T` 快照，直接复用 `onConsoleMessage` 日志管道进「课表导入执行日志」；
 * 静态资源（script / link / img / iframe）加载失败当场打 `DIAG-RES`。
 *
 * 安全约束：不读任何输入框 `value`，URL 一律去掉 `?` / `#` 参数且截断；纯 JVM 字符串常量。
 */
const val WAREHOUSE_DIAG_TIMELINE_JS: String = """
(() => {
  if (window.__qingyuDiagTimelineStarted) return;
  window.__qingyuDiagTimelineStarted = true;
  const rect = (el) => {
    if (!el) return 'none';
    const b = el.getBoundingClientRect();
    return Math.round(b.x) + ',' + Math.round(b.y) + ',' + Math.round(b.width) + 'x' + Math.round(b.height);
  };
  const visOf = (el) => {
    if (!el) return '';
    const c = getComputedStyle(el);
    return c.display + '/' + c.visibility;
  };
  const snap = (label) => {
    try {
      const html = document.documentElement;
      const body = document.body;
      const meta = document.querySelector('meta[name="viewport"]');
      const vp = meta ? (meta.getAttribute('content') || '') : 'none';
      const vv = window.visualViewport;
      const vvStr = vv ? (Math.round(vv.width) + 'x' + Math.round(vv.height) + '@' + Number(vv.scale).toFixed(2) + ' left=' + Math.round(vv.offsetLeft)) : 'none';
      const form = document.querySelector('#normalLoginForm') || document.querySelector('form.login-form');
      const nameInp = document.querySelector('#nameInput') || (form ? form.querySelector('input[type="text"]') : null) || document.querySelector('input:not([type="hidden"])');
      const pwdInp = document.querySelector('input[type="password"]');
      const pwdInfo = pwdInp ? (rect(pwdInp) + ' ' + visOf(pwdInp)) : 'none';
      const nameInfo = nameInp ? (rect(nameInp) + ' ' + visOf(nameInp)) : 'none';
      const txt = (body ? (body.innerText || '') : '').replace(/\s+/g, ' ').slice(0, 40);
      const htmlCs = html ? getComputedStyle(html) : null;
      const bodyCs = body ? getComputedStyle(body) : null;
      const ancParts = [];
      let a = form || body;
      let k = 0;
      while (a && a !== html && k < 4) {
        const ac = getComputedStyle(a);
        const tf = ac.transform !== 'none' ? ac.transform.replace(/\s+/g, '') : 'none';
        const stl = (a.getAttribute('style') || '').replace(/\s+/g, '').slice(0, 42);
        const shortTag = (a.tagName.toLowerCase() + (a.id ? '#' + a.id : '')).slice(0, 14);
        ancParts.push(shortTag + '[h=' + ac.height + ',tf=' + tf.slice(0, 26) + ',v=' + ac.visibility + ',s=' + stl + ']');
        a = a.parentElement;
        k++;
      }
      console.log('DIAG-T ' + label + ' path=' + location.pathname.slice(0, 20) +
        ' iw=' + window.innerWidth + ' ih=' + window.innerHeight + ' cw=' + (html ? html.clientWidth : 0) +
        ' vv=' + vvStr + ' sx=' + Math.round(window.scrollX) + ' sy=' + Math.round(window.scrollY));
      console.log('DIAG-C1 ' + label + ' htmlH=' + (htmlCs ? htmlCs.height : '') + ' bodyH=' + (bodyCs ? bodyCs.height : '') +
        ' form=' + rect(form) + ' inp=' + nameInfo.slice(0, 40) + ' txt=' + txt.slice(0, 24));
      console.log('DIAG-C2 ' + label + ' anc=' + ancParts.join('>').slice(0, 390));
    } catch (e) {
      console.log('DIAG-E ' + String(e).slice(0, 80));
    }
  };
  [500, 2000, 4000, 8000].forEach((ms) => {
    window.setTimeout(() => snap('t' + (ms / 1000) + 's'), ms);
  });
  window.addEventListener('error', (e) => {
    try {
      const t = e && e.target;
      if (!t || t === window || !t.tagName) return;
      const attr = String(t.getAttribute('src') || t.getAttribute('href') || '').split('?')[0].split('#')[0];
      console.log('DIAG-RES fail tag=' + t.tagName + ' attr=' + attr.slice(0, 70));
    } catch (_) {}
  }, true);
})();
"""
