package com.mutx163.qingyu.pages.transfer

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class DataTransferPageLayoutGuardTest {

    /** 页面源码去 `//` 行注释：注释里写「原先是 FlowRow」不算复发。 */
    private val pageSource: String by lazy { stripLineComments(readRepoFile(PAGE_PATH)) }

    @Test
    fun `动作组不再用 FlowRow 换行排布`() {
        assertTrue(pageSource.isNotBlank())
        assertTrue(
            "DataTransferPage 又用上 FlowRow( 了——动作组一换行就 2+1 穿位，" +
                "应走 Column 整宽竖排 + fillWidth",
            !pageSource.contains("FlowRow("),
        )
    }

    @Test
    fun `文件备份恢复和日历导出在首页可直接操作`() {
        val start = pageSource.indexOf("""item(key = "file-backup")""")
        val end = pageSource.indexOf("""item(key = "overview")""")
        assertTrue(start >= 0 && end > start)
        val home = pageSource.substring(start, end)
        for (callback in listOf(
            "onExportAllData", "onExportCurrent", "onExportTimeTemplate",
            "onChooseFileAndImport", "onOpenIcsExport",
        )) {
            assertTrue("首页缺少直达操作 $callback", home.contains("onClick = $callback"))
        }
        assertTrue(home.contains("showQrActions = true"))
        assertTrue(
            Regex("""if \(viewState\.isExporting\)\s*\{\s*CircularProgressIndicator\(""")
                .containsMatchIn(home),
        )
    }

    @Test
    fun `二维码弹层先显示明文提示再提供收发操作`() {
        val qr = pageSource.substringAfter("QingyuSheet(show = showQrActions").substringBefore("QrScopeDialog(")
        val actions = listOf("QrPlaintextWarningBanner(", "qrTransferSendCurrent", "qrTransferSendAll", "qrTransferScanReceive").map { qr.indexOf(it) }
        assertTrue(actions.first() >= 0 && actions.zipWithNext().all { (a, b) -> b > a })
    }

    @Test
    fun `明文警告是独立横幅且措辞原样`() {
        assertTrue(
            "警告横幅必须有警示图标 MiuixIcons.Report（独立提示形态）",
            pageSource.contains("MiuixIcons.Symbol.Report.toImageVector()"),
        )
        assertTrue(
            "警告文字必须仍取 TransferStrings.qrTransferPlaintextWarning（措辞不改）",
            pageSource.contains("TransferStrings.qrTransferPlaintextWarning.text"),
        )
        assertTrue(
            "警告横幅必须挂独立成段的私有组件" +
                "（不能再回到正文里的裸红字 Text）",
            pageSource.contains("private fun QrPlaintextWarningBanner("),
        )
    }

    @Test
    fun `概览行之间有分割线`() {
        assertTrue(
            "概览行应有行间分割线（与日历导航的堆叠行视觉统一）",
            pageSource.contains("HorizontalDivider(") &&
                pageSource.contains("QingyuTheme.dividerLine("),
        )
    }

    @Test
    fun `行为红线未动`() {
        for (anchor in listOf(
            // 导出中的禁用判据。
            "enabled = !viewState.isExporting",
            "enabled = !viewState.isExporting && viewState.canExportTimeTemplate",
            // 导入中的忙碌转圈与禁用判据。
            "if (viewState.isImporting) CircularProgressIndicator(",
            "enabled = !viewState.isImporting",
            // 二维码收发分支：扫码只看 isImporting，不看 isExporting。
            "qrScopeDialogVisible = true",
            "onQrSendAll()",
            "onQrScan()",
            // 选课/范围弹层的入口与调用（红线 2）。
            "private fun QrScopeDialog(",
            "private fun CoursePickerSheet(",
            "DataTransferLogic.requiresCourseSelection(scope)",
            "DataTransferLogic.toggleCourseGroup(selectedCourseIds, group)",
            "DataTransferLogic.isCourseGroupSelected(selected, group)",
            "onQrSend(scope, selectedCourseIds)",
            // 导入的三个动作：覆盖 / 合并 / 导入为新（红线 3）。
            "fun TransferPreviewDialog(",
            "DataTransferLogic.previewActions(canMerge, canImportAsNew)",
            "TransferApplyMode.OVERWRITE",
        )) {
            assertTrue("行为红线锚点丢失：$anchor", pageSource.contains(anchor))
        }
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

    /** 行注释与块注释（KDoc/骨架说明）都剥掉：注释里写「MiuixIcons.Report」不算实现。 */
    private fun stripLineComments(text: String): String =
        text.replace(Regex("""/\*[\s\S]*?\*/"""), " ")
            .lineSequence().joinToString("\n") { line -> line.substringBefore("//") }

    private companion object {
        const val PAGE_PATH =
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/transfer/DataTransferPage.kt"
    }
}
