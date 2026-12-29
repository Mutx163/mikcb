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
 * 仅当 html 高度不足 5px 且存在有尺寸的表单控件时，撑开根元素；
 * 如果 body 仍塌缩，也同步它的高度。百分比子容器随父级重排，主动折叠的区域保留原高度。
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
    if (finished) return false;
    const de = document.documentElement;
    const body = document.body;
    if (!de || !body) return false;
    const innerH = Math.round(window.innerHeight || 0);
    if (innerH < 100) return false;
    const rootH = de.getBoundingClientRect().height;
    if (rootH >= 5) return false;
    const fields = document.querySelectorAll('form, input:not([type="hidden"]), select, button');
    let hasSizedField = false;
    for (let i = 0; i < fields.length; i++) {
      if (fields[i].getBoundingClientRect().height >= 10) { hasSizedField = true; break; }
    }
    if (!hasSizedField) return false;
    setH(de, innerH);
    track(de);
    if (body.getBoundingClientRect().height < 5) {
      setH(body, innerH);
      track(body);
    }
    finished = true;
    obs.disconnect();
    bindResize();
    console.log('ROOT-HEIGHT-FIX applied trigger=' + trigger +
      ' rootHBefore=' + Math.round(rootH) + ' innerH=' + innerH);
    return true;
  };
  const obs = new MutationObserver(() => {
    try { tryFix('mutation'); } catch (_) {}
  });
  try { obs.observe(document, { childList: true, subtree: true }); } catch (_) {}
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
