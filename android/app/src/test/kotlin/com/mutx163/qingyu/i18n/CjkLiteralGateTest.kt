package com.mutx163.qingyu.i18n

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** 失败样本直接调用统一 Python 判据；全仓检查由 pages/crossguard 执行。 */
class CjkLiteralGateTest {
    @Test
    fun `统一文案判据保留预览豁免并拦截真实新增`() {
        val root = generateSequence(File(System.getProperty("user.dir")).absoluteFile) { it.parentFile }
            .first { File(it, "scripts/i18n-cjk-baseline.py").isFile }
        val program = """
            import runpy
            from pathlib import Path
            cjk = runpy.run_path("scripts/i18n-cjk-baseline.py")
            gap = runpy.run_path("scripts/i18n-copy-gap.py")
            assert gap["do_probe"]() == 0
            for name in ("SettingsStrings.kt", "SomeArb.kt", "ImportServiceMessages.kt", "DiagnosticLogMessages.kt", "HolidayLogLocalizer.kt"):
                assert cjk["is_copy_table"](name), name
            for name in ("ShellPageIndexScreen.kt", "MemoryStatsModel.kt", "DataTransferPackageLogic.kt"):
                assert not cjk["is_copy_table"](name), name
            assert cjk["is_generated"](Path("generated/Screen.kt"))
            assert not cjk["is_generated"](Path("pages/Screen.kt"))
            for source, expected in (
                ('Log.w(TAG, "日志")', 0),
                ('.onFailure { Log.w(TAG, "日志") }', 0),
                ('Toast.makeText(context, "正文", 0)', 1),
                ('@Preview(name = "预览")\n@Composable\nfun demo() { val title = "样张" }', 0),
                ('val title = "正文"\n@Preview(name = "预览")\nfun demo() { Text(title) }', 1),
                ('// @Preview(name = "注释")\nval title = "正文"\nfun demo() { Text("操作") }', 2),
            ):
                actual = sum(cjk["count_line"](line) for line in cjk["blank_preview_spans"](source).splitlines())
                assert actual == expected, (source, actual, expected)
            import tempfile
            with tempfile.TemporaryDirectory() as temp:
                cjk["SOURCE_SETS"]["empty"] = (Path(temp), Path(temp) / "baseline.txt")
                try:
                    cjk["scan"]("empty")
                except SystemExit:
                    pass
                else:
                    raise AssertionError("缺少源码时不能空跑通过")
            assert cjk["compare"]({}, {}) == ([], [])
            assert cjk["compare"]({}, {"Screen.kt": 1}) == ([("Screen.kt", 0, 1)], [])
            assert cjk["compare"]({"Screen.kt": 1}, {}) == ([], [("Screen.kt", 1, 0)])
        """.trimIndent()
        val process = ProcessBuilder("python", "-X", "utf8", "-")
            .directory(root)
            .redirectErrorStream(true)
            .start()
        process.outputStream.use { it.write(program.toByteArray(Charsets.UTF_8)) }
        val output = process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        assertEquals(output, 0, process.waitFor())
    }
}
