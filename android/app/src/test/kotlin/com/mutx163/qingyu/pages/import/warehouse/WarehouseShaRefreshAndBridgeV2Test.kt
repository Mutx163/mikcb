package com.mutx163.qingyu.pages.import.warehouse

import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.testutil.assertSourceContains
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WarehouseShaRefreshAndBridgeV2Test {

    private val school = WarehouseSchoolEntry(
        id = "TEST",
        name = "测试学校",
        initial = "T",
        resourceFolder = "TEST",
    )

    private fun shaHex(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(Locale.ROOT, it) }

    private class MapFetch(
        val handler: (String) -> WarehouseHttpResponse?,
    ) : WarehouseFetch {
        val calls = mutableListOf<String>()
        override fun get(url: String): WarehouseHttpResponse? {
            calls.add(url)
            return handler(url)
        }
    }

    private fun adaptersYamlWithSha(sha: String) = """
adapters:
  - adapter_id: "T1"
    adapter_name: "测试脚本"
    asset_js_path: "s.js"
    sha256: "$sha"
""".trimIndent()

    @Test
    fun `缓存旧 sha256 与新脚本不符时自动刷新清单重试一次成功`() {
        val newScript = "console.log('upstream latest script');"
        val oldSha = shaHex("console.log('old version');")
        val newSha = shaHex(newScript)
        val fetch = MapFetch { url ->
            when {
                url.endsWith("/adapters.yaml") -> WarehouseHttpResponse(200, adaptersYamlWithSha(newSha))
                url.endsWith("/s.js") -> WarehouseHttpResponse(200, newScript)
                else -> null
            }
        }
        val service = WarehouseRepositoryService(fetch, mirrorUrlPrefix = null)
        val staleAdapter = WarehouseAdapterEntry(id = "T1", name = "测试脚本", script = "s.js", sha256 = oldSha)

        val result = service.loadAdapterScript(school, staleAdapter)
        assertTrue("应为 Ok，实际 $result", result is WarehouseLoad.Ok)
        assertEquals(newScript, (result as WarehouseLoad.Ok).value)
        assertEquals(2, fetch.calls.count { it.endsWith("/s.js") })
        assertEquals(1, fetch.calls.count { it.endsWith("/adapters.yaml") })
    }

    @Test
    fun `清单刷新后 sha256 未变时不重拉脚本 直接报校验失败`() {
        val script = "console.log('tampered or mismatching');"
        val staleSha = shaHex("expected content")
        val fetch = MapFetch { url ->
            when {
                url.endsWith("/adapters.yaml") -> WarehouseHttpResponse(200, adaptersYamlWithSha(staleSha))
                url.endsWith("/s.js") -> WarehouseHttpResponse(200, script)
                else -> null
            }
        }
        val service = WarehouseRepositoryService(fetch, mirrorUrlPrefix = null)
        val adapter = WarehouseAdapterEntry(id = "T1", name = "测试脚本", script = "s.js", sha256 = staleSha)

        val result = service.loadAdapterScript(school, adapter)
        assertTrue(result is WarehouseLoad.Failed)
        assertEquals(WarehouseFeedCodes.SCRIPT_CHECKSUM_FAILED, (result as WarehouseLoad.Failed).code)
        assertEquals(1, fetch.calls.count { it.endsWith("/s.js") })
        assertEquals(1, fetch.calls.count { it.endsWith("/adapters.yaml") })
    }

    @Test
    fun `清单刷新了 sha256 但脚本仍旧错误 最多重试一次不无限循环`() {
        val newSha = shaHex("real new script that server fails to serve")
        val fetch = MapFetch { url ->
            when {
                url.endsWith("/adapters.yaml") -> WarehouseHttpResponse(200, adaptersYamlWithSha(newSha))
                url.endsWith("/s.js") -> WarehouseHttpResponse(200, "wrong body")
                else -> null
            }
        }
        val service = WarehouseRepositoryService(fetch, mirrorUrlPrefix = null)
        val staleAdapter = WarehouseAdapterEntry(id = "T1", name = "测试脚本", script = "s.js", sha256 = shaHex("old"))

        val result = service.loadAdapterScript(school, staleAdapter)
        assertTrue(result is WarehouseLoad.Failed)
        assertEquals(WarehouseFeedCodes.SCRIPT_CHECKSUM_FAILED, (result as WarehouseLoad.Failed).code)
        assertEquals(2, fetch.calls.count { it.endsWith("/s.js") })
    }

    @Test
    fun `sha256 匹配时正常返回且不额外拉清单`() {
        val script = "console.log(1);"
        val fetch = MapFetch { url ->
            when {
                url.endsWith("/s.js") -> WarehouseHttpResponse(200, script)
                else -> null
            }
        }
        val service = WarehouseRepositoryService(fetch, mirrorUrlPrefix = null)
        val adapter = WarehouseAdapterEntry(
            id = "T1", name = "测试脚本", script = "s.js", sha256 = shaHex(script),
        )
        val result = service.loadAdapterScript(school, adapter)
        assertTrue(result is WarehouseLoad.Ok)
        assertEquals(1, fetch.calls.count { it.endsWith("/s.js") })
        assertEquals(0, fetch.calls.count { it.endsWith("adapters.yaml") })
    }

    @Test
    fun `qingyu_only 列表走单请求主地址探测 404 安静回空不转镜像`() {
        val fetch = MapFetch { url ->
            if (url.endsWith("qingyu_only/CQCST/adapters.yaml")) WarehouseHttpResponse(404, "")
            else WarehouseHttpResponse(200, "should not be fetched")
        }
        val service = WarehouseRepositoryService(fetch)
        assertEquals(emptyList<WarehouseAdapterEntry>(), service.loadQingyuOnlyAdapters(school))
        assertEquals(1, fetch.calls.size)
    }

    @Test
    fun `qingyu_only 文件拉取拦截目录穿越且不发起网络请求`() {
        val fetch = MapFetch { _ -> WarehouseHttpResponse(200, "x") }
        val service = WarehouseRepositoryService(fetch)
        val result = service.fetchQingyuOnlyFile(school, "../../etc/passwd")
        assertTrue(result is WarehouseLoad.Failed)
        assertEquals(0, fetch.calls.size)
    }

    @Test
    fun `教务导入解析 credit 数字与字符串 拒绝脏字符串`() {
        val list = listOf(
            mapOf("name" to "A", "teacher" to "t", "position" to "p", "day" to 1, "startSection" to 1, "endSection" to 2, "weeks" to listOf(1, 2), "credit" to 2.5),
            mapOf("name" to "B", "teacher" to "t", "position" to "p", "day" to 2, "startSection" to 1, "endSection" to 2, "weeks" to listOf(1), "credit" to "4.0"),
            mapOf("name" to "C", "teacher" to "t", "position" to "p", "day" to 3, "startSection" to 1, "endSection" to 2, "weeks" to listOf(1), "credit" to "脏值"),
            mapOf("name" to "D", "teacher" to "t", "position" to "p", "day" to 4, "startSection" to 1, "endSection" to 2, "weeks" to listOf(1)),
        )
        val courses = WarehouseCourseImportLogic.parse(
            rawCourses = list,
            idFactory = { "id" },
            unknownTeacher = "unknown",
            unknownLocation = "unknown",
        )
        assertEquals(4, courses.size)
        assertEquals("2.5", courses[0].credit)
        assertEquals("4.0", courses[1].credit)
        assertEquals("", courses[2].credit)
        assertEquals("", courses[3].credit)
    }

    @Test
    fun `JS 垫片暴露 saveComboSchedule 且 showPrompt 接入校验函数循环`() {
        val wrapped = warehouseImportScriptWrapper("console.log('x');", "确认")
        assertSourceContains(wrapped, "saveComboSchedule: async (json) => {")
        assertSourceContains(wrapped, "type: 'saveComboSchedule'")
        assertSourceContains(wrapped, "if (res === true) return true;")
        assertSourceContains(wrapped, "throw new Error(")
        assertSourceContains(wrapped, "const resolved = eval(vName);")
        assertSourceContains(wrapped, "verdict = validatorFn(text);")
        assertSourceContains(wrapped, "window.AndroidBridge.showToast(errText);")
        assertSourceContains(wrapped, "if (lastRejected !== null && lastRejected === text) return null;")
        assertSourceContains(wrapped, "window.shiguangBridgePromise = window.AndroidBridgePromise;")
    }

    @Test
    fun `宿主把 saveComboSchedule 与 qingyu_only 与 sha 清单探测接进主流程`() {
        val host = readRepoFile(
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/import/warehouse/WarehouseWebLoginHost.kt",
        )
        val stripped = stripKotlinComments(host)
        assertSourceContains(stripped, "\"saveComboSchedule\" ->")
        assertSourceContains(stripped, "WarehouseComboScheduleWriteBack.applyPayload(")
        // Kotlin 局部 fun 只对其声明之后的代码可见：answerRequest 必须在两个调用者之前声明
        val ansIdx = stripped.indexOf("fun answerRequest(")
        val comboIdx = stripped.indexOf("fun handleSaveComboSchedule(")
        val presetIdx = stripped.indexOf("fun handleSavePresetTimeSlots(")
        assertTrue("answerRequest 必须先于 handleSaveComboSchedule 声明", ansIdx in 1 until comboIdx)
        assertTrue("answerRequest 必须先于 handleSavePresetTimeSlots 声明", ansIdx in 1 until presetIdx)
        assertSourceContains(stripped, "if (comboScheduleSavedInSession) {")
        assertSourceContains(stripped, "applyQingyuOnlyTimeSchemesJson(")
        assertSourceContains(stripped, "service.fetchQingyuOnlyFile(school, qingyuOnlyFile)")
        // qingyu_only 套用必须出现在 courses import done 之后（课程先落库再按教学楼分作息）
        val doneIdx = stripped.indexOf("is WarehouseCoursesImportApply.Result.Done ->")
        val qoIdx = stripped.indexOf("applyQingyuOnlyTimeSchemesJson(", doneIdx)
        assertTrue("必须能在 Done 分支找到 qingyu_only 调用", doneIdx >= 0 && qoIdx > doneIdx)

        val importHosts = stripKotlinComments(
            readRepoFile(
                "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/import/warehouse/WarehouseImportHosts.kt",
            ),
        )
        assertSourceContains(importHosts, "service.loadQingyuOnlyAdapters(school)")
        assertSourceContains(importHosts, "mergeQingyuOnlyUpgrades(")

        // 与日期规则自动换档 prefs 键逐字对拍（防止 L0 模块边界内不能引用 pages.schedule 而漂移）
        val autoHost = readRepoFile(
            "android/app/src/main/kotlin/com/mutx163/qingyu/pages/schedule/ScheduleDateRuleAutoApplyHost.kt",
        )
        assertSourceContains(
            autoHost,
            "const val KEY_LAST_APPLIED_SIGNATURE = \"$WAREHOUSE_DATE_RULE_SIGNATURE_PREF_KEY\"",
        )
    }

    private fun readRepoFile(relative: String): String {
        var dir: File? = File("").absoluteFile
        repeat(8) {
            val f = File(dir, relative)
            if (f.isFile) return f.readText(Charsets.UTF_8)
            dir = dir?.parentFile
        }
        error("找不到文件 $relative（cwd=${File("").absolutePath}）")
    }

    private fun stripKotlinComments(source: String): String {
        // 轻量剥 // 与 /* */（本测试只查标识符接线，需保证注释掉的接线不算数）
        val noBlock = Regex("""/\*[\s\S]*?\*/""").replace(source) { m -> "\n".repeat(m.value.count { it == '\n' }) }
        return noBlock.lineSequence().filterNot { it.trimStart().startsWith("//") }.joinToString("\n")
    }
}
