package com.mutx163.qingyu.pages.import.warehouse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** DOM 几何诊断格式化的纯 JVM 用例（`WarehouseWebDiagnostics.kt`）。 */
class WarehouseWebDiagnosticsTest {

    @Test
    fun `正常回传组装成三条带前缀的短日志`() {
        val json = """{"l1":"win=1024x800 vp=width=1024","l2":"body=0,0,1024x800","l3":"inp=input rect=312,200,320x44"}"""
        val lines = formatWarehouseDomDiagnosticLines(json, "native=400x700 vis=0 alpha=1.0 sc=0.4")
        assertEquals(3, lines.size)
        assertTrue(lines[0].startsWith("DOM-DIAG-1 native=400x700 vis=0 alpha=1.0 sc=0.4 win=1024x800"))
        assertEquals("DOM-DIAG-2 body=0,0,1024x800", lines[1])
        assertEquals("DOM-DIAG-3 inp=input rect=312,200,320x44", lines[2])
        assertTrue(lines.all { it.length <= 450 })
    }

    @Test
    fun `空或坏 JSON 回退一条含 js=null 的原生诊断行`() {
        for (bad in listOf(null, "", "null", "not-json", "[]")) {
            val lines = formatWarehouseDomDiagnosticLines(bad, "native=null")
            assertEquals(1, lines.size)
            assertEquals("DOM-DIAG-1 native=null js=null", lines[0])
        }
    }

    @Test
    fun `超长内容被截断在日志上限内`() {
        val long = "x".repeat(2000)
        val json = """{"l1":"$long","l2":"$long","l3":"$long"}"""
        val lines = formatWarehouseDomDiagnosticLines(json, "native=1x1")
        assertEquals(3, lines.size)
        assertTrue(lines.all { it.length <= 450 && it.isNotBlank() })
    }

    @Test
    fun `诊断脚本自身不包含输入值采集`() {
        assertFalse(WAREHOUSE_DIAG_GEOMETRY_PROBE_JS.contains(".value"))
    }
}
