package com.mutx163.qingyu.pages.import.warehouse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 自定义脚本调试记录管理与验证单元测试。
 */
class WarehouseCustomDebugModelTest {

    @Test
    fun `调试记录合法性校验：名称与脚本文本必填`() {
        val blankName = WarehouseCustomDebugRecord(name = "   ", script = "console.log('hi');")
        assertEquals(WarehouseStrings.debugRecordNameRequired.key, blankName.validate())

        val blankScript = WarehouseCustomDebugRecord(name = "测试调试", script = "  ")
        assertEquals(WarehouseStrings.debugScriptRequired.key, blankScript.validate())

        val valid = WarehouseCustomDebugRecord(name = "测试调试", script = "console.log('ok');")
        assertNull(valid.validate())
        assertEquals(18, valid.scriptLength)
    }

}
