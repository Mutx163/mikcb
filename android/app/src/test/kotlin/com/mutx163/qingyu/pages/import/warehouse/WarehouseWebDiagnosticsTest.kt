package com.mutx163.qingyu.pages.import.warehouse

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 时间轴诊断脚本的安全性/契约检查（纯 JVM）。 */
class WarehouseWebDiagnosticsTest {

    @Test
    fun `诊断脚本幂等且覆盖四个采样时间点`() {
        assertTrue(WAREHOUSE_DIAG_TIMELINE_JS.contains("__qingyuDiagTimelineStarted"))
        assertTrue(WAREHOUSE_DIAG_TIMELINE_JS.contains("[500, 2000, 4000, 8000]"))
        assertTrue(WAREHOUSE_DIAG_TIMELINE_JS.contains("DIAG-T"))
        assertTrue(WAREHOUSE_DIAG_TIMELINE_JS.contains("DIAG-RES"))
    }

    @Test
    fun `诊断脚本不读取输入框的值也不含字符串模板占位符`() {
        assertFalse(WAREHOUSE_DIAG_TIMELINE_JS.contains(".value"))
        assertFalse(WAREHOUSE_DIAG_TIMELINE_JS.contains("\${"))
    }
}
