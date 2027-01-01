package com.mutx163.qingyu.pages.transfer

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Only the manual external-open entry has a separate import-as-new action.
 * Persistence, rollback and full undo are exercised by DataTransferApplyLogicTest. */
class DataTransferAsNewWiringGuardTest {

    /** 宿主源码去 `//` 行注释：注释里写「原先没接」不算复发。 */
    private val hostSource: String by lazy { stripLineComments(readRepoFile(HOST_PATH)) }

    @Test
    fun `导入为新课表必须走真执行入口`() {
        assertTrue(
            "DataTransferHost 里没有 applyImportAsNew(——动作摆出来却没有落盘实现",
            hostSource.contains("applyImportAsNew("),
        )
    }

    @Test
    fun `入口只在外部打开备份时开启且全量包有防御`() {
        assertTrue(
            "外部打开备份必须传 ImportEntry.EXTERNAL_OPEN（否则那条入口看不到这条动作）",
            hostSource.contains("ImportEntry.EXTERNAL_OPEN"),
        )
        assertTrue(
            "预览弹窗必须按入口决定是否给「导入为新课表」（canImportAsNew = …）",
            hostSource.contains("canImportAsNew ="),
        )
        assertTrue(
            "全量备份的防御判据必须接 importAsNewRejectionCode(",
            hostSource.contains("DataTransferApplyLogic.importAsNewRejectionCode("),
        )
        // 三处判据不仅要有 entry，**方向也必须对**（只验字面量出现会把「==」写成「!=」也放过）：
        // 1) 弹窗按钮 canMerge：外部打开必须 `!=`（关掉合并）；
        // 2) 弹窗 canImportAsNew：外部打开必须 `==`（只有它开）；
        // 3) 正文局部 canMerge：外部打开必须 `!=`（正文不许出现合并段）。
        for ((label, anchor, direction) in listOf(
            Triple("弹窗按钮 canMerge", "canMerge = pendingImport", "!="),
            Triple("弹窗 canImportAsNew", "canImportAsNew = pendingImport", "=="),
            Triple("正文局部 canMerge", "val canMerge =", "!="),
        )) {
            val at = hostSource.indexOf(anchor)
            check(at >= 0) { "DataTransferHost.kt 里找不到「$label」（$anchor）" }
            val expr = hostSource.substring(at, minOf(at + 260, hostSource.length))
            assertTrue(
                "「$label」的判据方向必须是 `entry $direction ImportEntry.EXTERNAL_OPEN`（外部打开必须与其它入口区别开）：$expr",
                expr.contains("entry $direction ImportEntry.EXTERNAL_OPEN"),
            )
        }
        // 外部打开这条入口的正文必须是发布版那句话（selectImportModeMessage），不带 channel/scope/差异段。
        assertTrue(
            "外部打开备份的预览正文必须只用 selectImportModeMessage（发布版那条弹框正文只有一句）",
            hostSource.contains("if (entry == ImportEntry.EXTERNAL_OPEN)") &&
                hostSource.contains("TransferStrings.selectImportModeMessage"),
        )
    }

    // ------------------------------------------------------------------ 定位

    private fun readRepoFile(relative: String): String {
        var dir: File? = File("").absoluteFile
        repeat(8) {
            val candidate = File(dir, relative)
            if (candidate.isFile) return candidate.readText(Charsets.UTF_8)
            dir = dir?.parentFile
        }
        error("找不到 $relative（工作目录 ${File("").absolutePath}）")
    }

    private fun stripLineComments(text: String): String =
        text.lineSequence().joinToString("\n") { line -> line.substringBefore("//") }

    private companion object {
        const val HOST_PATH =
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/transfer/DataTransferHost.kt"
    }
}
