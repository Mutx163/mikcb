package com.mutx163.qingyu.pages.import.warehouse

/**
 * 根高度塌缩修复脚本（正式修复，DEBUG 与 release 均注入，2026-12-28）。
 *
 * ## 真机证据（一键「复制网页调试报告」实测 MKU + CQU）
 *
 * 两所不同学校（MKU Vue / CQU Angular）的页面都出现了 `<html>` 计算高度 `0px`、矩形高度 `0`：
 * - `window.innerHeight` 正常（MKU 1762 / CQU 677，与原生 WebView 高 2202px ÷ 缩放吻合），
 *   但 `<html>` 的 used height 为 0，导致整页 `height: 100%` 祖先链 14 层全部解析为 `0px`；
 * - MKU：`.sw-login-main`（半透明白卡片）高度 0 且 `overflow: hidden`，把内部 372px 高的表单整块裁掉；
 * - CQU：`body` 高度 0 且 `overflow-y: auto`，把内部 482px 高的登录面板整块裁掉（仅 `position: absolute`
 *   跳出 body 裁剪的小 logo 幸存，表现为「左上角只有 logo 和校名，其余全白」）；
 * - 两家的 `getBoundingClientRect()` 对子孙元素仍返回正常宽高、computed `visibility` 为 `visible`，
 *   而 `overflow` 裁剪盒外既不绘制也不参与 `elementsFromPoint` 命中——所以旧探针全部误报「正常」。
 *
 * ## 触发条件（严格收窄，绝不动正常页面）
 *
 * 只有同时满足「页面里存在几何高度 ≥ 10px 的真实表单/按钮元素」且：
 * 1. 根元素 `<html>` 高度 < 5px（把 `html` 高度显式设为 `window.innerHeight` px；若 `body` 仍为 0 高也一并补）；
 * 2. 或有表单祖先容器同时满足「`overflowY !== 'visible'`（会裁剪）」且「自身高度 < 5px」
 *    （把该裁剪盒 inline 高度设为 `window.innerHeight` px，解除 0 高裁切）；
 * 才写入样式，并在窗口 resize 时同步已接管容器的高度。正常页面 `html` 高度非 0、裁剪盒高度正常，零写入。
 *
 * - CQU 等 Angular/Ionic 登录页需拉取完远程配置才挂载表单（实测 ~6.5s），因此观察器上限设为 15s（修好即停，不长期挂监听）。
 * 纯 JVM 字符串常量，不读取任何输入框内容（无 `.value`）。
 */
const val WAREHOUSE_ROOT_HEIGHT_FIX_JS: String = """(() => {
  if (window.__qingyuRootHeightFixInstalled) return;
  window.__qingyuRootHeightFixInstalled = true;
  let finished = false;
  let resizeBound = false;
  const managed = [];
  const track = (el) => {
    if (managed.indexOf(el) < 0) managed.push(el);
  };
  const setH = (el, h) => {
    const cur = el.getBoundingClientRect().height;
    if (Math.abs(cur - h) >= 1) {
      el.style.setProperty('height', h + 'px', 'important');
    }
  };
  const bindResize = () => {
    if (resizeBound) return;
    resizeBound = true;
    window.addEventListener('resize', () => {
      const nh = Math.round(window.innerHeight || 0);
      if (nh < 100) return;
      for (let i = 0; i < managed.length; i++) {
        if (managed[i].isConnected) setH(managed[i], nh);
      }
    });
  };
  const tryFix = (trigger) => {
    const de = document.documentElement;
    const body = document.body;
    if (!de || !body) return false;
    const innerH = Math.round(window.innerHeight || 0);
    if (innerH < 100) return false;
    const fields = document.querySelectorAll('form, input:not([type="hidden"]), select, button');
    let hasSizedField = false;
    for (let i = 0; i < fields.length; i++) {
      if (fields[i].getBoundingClientRect().height >= 10) { hasSizedField = true; break; }
    }
    if (!hasSizedField) return false;
    const rootH = de.getBoundingClientRect().height;
    const rootCollapsed = rootH < 5;
    if (rootCollapsed) {
      setH(de, innerH);
      track(de);
      if (body.getBoundingClientRect().height < 5) {
        setH(body, innerH);
        track(body);
      }
    }
    let clipFixed = 0;
    const visited = [];
    for (let i = 0; i < fields.length; i++) {
      const f = fields[i];
      if (f.getBoundingClientRect().height < 10) continue;
      let p = f.parentElement;
      while (p && p !== de) {
        if (visited.indexOf(p) < 0) {
          visited.push(p);
          const cs = getComputedStyle(p);
          const ph = p.getBoundingClientRect().height;
          if (cs.overflowY !== 'visible' && ph < 5) {
            setH(p, innerH);
            track(p);
            clipFixed++;
          }
        }
        p = p.parentElement;
      }
    }
    if (rootCollapsed || clipFixed > 0) {
      finished = true;
      bindResize();
      console.log('ROOT-HEIGHT-FIX applied trigger=' + trigger +
        ' rootHBefore=' + Math.round(rootH) + ' innerH=' + innerH + ' clipBoxesFixed=' + clipFixed);
      return true;
    }
    return false;
  };
  const obs = new MutationObserver(() => {
    if (finished) { obs.disconnect(); return; }
    try { tryFix('mutation'); } catch (_) {}
  });
  try { obs.observe(document.documentElement, { childList: true, subtree: true }); } catch (_) {}
  window.addEventListener('DOMContentLoaded', () => { try { tryFix('domcontentloaded'); } catch (_) {} });
  window.addEventListener('load', () => { try { tryFix('load'); } catch (_) {} });
  setTimeout(() => { if (!finished) { try { tryFix('t300'); } catch (_) {} } }, 300);
  setTimeout(() => { if (!finished) { try { tryFix('t1000'); } catch (_) {} } }, 1000);
  setTimeout(() => { if (!finished) { try { tryFix('t2500'); } catch (_) {} } }, 2500);
  setTimeout(() => { if (!finished) { try { tryFix('t5000'); } catch (_) {} } }, 5000);
  setTimeout(() => { if (!finished) { try { tryFix('t10000'); } catch (_) {} } }, 10000);
  setTimeout(() => {
    if (!finished) { try { tryFix('t15000'); } catch (_) {} }
    obs.disconnect();
  }, 15000);
})()
"""
