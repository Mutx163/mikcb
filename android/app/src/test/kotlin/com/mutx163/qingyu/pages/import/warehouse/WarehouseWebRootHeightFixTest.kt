package com.mutx163.qingyu.pages.import.warehouse

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 根高度塌缩修复脚本（[WAREHOUSE_ROOT_HEIGHT_FIX_JS]）的纯 JVM 契约用例。
 *
 * 钉死的是「精准治病、不误伤正常页、不长期挂监听」这几条设计红线：
 * 正常页面 `<html>` 高度 ≥ 5 不动；只有真实有尺寸表单被 0 高容器困住时才把容器撑到 `innerHeight`；
 * MutationObserver 最多 15s 后必断开（覆盖 Angular/Ionic 等慢挂载登录页）；脚本不读任何输入值。
 */
class WarehouseWebRootHeightFixTest {

    @Test
    fun `脚本幂等且只在真实表单尺寸存在时处理近零高度根或裁剪盒`() {
        val js = WAREHOUSE_ROOT_HEIGHT_FIX_JS
        assertTrue("脚本非空，防否定断言恒真", js.isNotBlank())
        assertTrue(js.startsWith("(() => {") && js.trimEnd().endsWith("})()"))
        assertTrue(js.contains("__qingyuRootHeightFixInstalled"))
        // 高度阈值：根与裁剪盒均按 < 5 判塌缩；字段按 >= 10 判有真实尺寸
        assertTrue(js.contains("innerH < 100"))
        assertTrue(js.contains("rootH < 5"))
        assertTrue(js.contains("ph < 5"))
        assertTrue(js.contains("getBoundingClientRect().height >= 10"))
        assertTrue(js.contains("getBoundingClientRect().height < 10"))
        // 裁剪盒判据必须同时检查 overflowY 非 visible（只修裁剪容器，不乱碰普通流式容器）
        assertTrue(js.contains("cs.overflowY !== 'visible'"))
        assertTrue(js.contains("window.innerHeight"))
        assertTrue(js.contains("setProperty('height'"))
        // 修复后 resize 同步高度；observer 在修复成功或 15s 后必断开（覆盖 CQU 等慢 SPA）
        assertTrue(js.contains("addEventListener('resize'"))
        assertTrue(js.contains("obs.disconnect()"))
        assertTrue(js.contains("15000"))
    }

    @Test
    fun `脚本不读取输入值也不含模板占位符或中文`() {
        val js = WAREHOUSE_ROOT_HEIGHT_FIX_JS
        assertTrue(js.isNotBlank())
        assertFalse("绝不读取输入框内容", js.contains(".value"))
        assertFalse("不含字符串模板占位符", js.contains("\${"))
        assertFalse("脚本不含 CJK 字面量", js.any { it.code in 0x4E00..0x9FFF })
    }
}
