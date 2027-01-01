package com.mutx163.qingyu.pages.loading

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 检查已迁入的页面与共享组件复用加载套件，避免裸加载圈回退。 */
class QingyuLoadingUsageGuardTest {

    @Test
    fun `扫描器必须真的扫到源码`() {
        val files = sourceFiles()
        assertTrue(
            "只扫到 ${files.size} 个 .kt（预期 >= $MIN_EXPECTED_FILES）—— 仓库根判定或目录名已变，" +
                "判据会空跑假绿。user.dir=${System.getProperty("user.dir")}",
            files.size >= MIN_EXPECTED_FILES,
        )
        assertTrue(
            "找不到加载态套件 $SUITE_PATH —— 文件改名/移动后必须同步更新本守卫",
            files.any { it.relativePath == SUITE_PATH },
        )
        // 判据 1 依赖「有文件 import 套件」；不足则说明套件被架空，判据变空跑。
        val importers = files.count { importsSuite(readSource(it.file)) }
        assertTrue(
            "只有 $importers 个文件 import 了加载态套件（预期 >= $MIN_EXPECTED_IMPORTERS）——" +
                "套件被架空或批量回退，判据 1 会静默失效。",
            importers >= MIN_EXPECTED_IMPORTERS,
        )
    }

    @Test
    fun `已迁入套件的文件不许再直接调官方加载组件`() {
        val offenders = linkedMapOf<String, List<Int>>()
        for (source in sourceFiles()) {
            if (source.relativePath == SUITE_PATH) continue
            if (!importsSuite(readSource(source.file))) continue
            val lines = directCalls(source.file)
            if (lines.isNotEmpty()) offenders[source.relativePath] = lines
        }
        assertTrue(
            buildString {
                appendLine("这些文件已经 import 了 components/QingyuLoading，却还留着直接调用。")
                appendLine("档位选择：")
                appendLine("  档 A 首载居中 → QingyuLoadingCenter(fillPage = true/false)")
                appendLine("  档 B 行内     → QingyuLoadingInline(slot = Button/IconSlot/Badge) / QingyuLoadingInButton()")
                appendLine("  档 C 局部遮罩 → QingyuLoadingScrim(color = …)  // 必须显式给色")
                appendLine("  档 D 确定进度 → QingyuLoadingProgressBar(progress)")
                appendLine("违规位置：")
                offenders.forEach { (path, lines) -> appendLine("    $path:${lines.joinToString(",")}") }
            },
            offenders.isEmpty(),
        )
    }

    @Test
    fun `sync 域必须零直接调用`() {
        val offenders = linkedMapOf<String, List<Int>>()
        for (source in sourceFiles()) {
            if (source.relativePath == SUITE_PATH) continue
            if (!source.relativePath.startsWith("$RECORDED_SYNC_PREFIX/") &&
                !source.relativePath.startsWith("$MAIN_SYNC_PREFIX/")
            ) {
                continue
            }
            val lines = directCalls(source.file)
            if (lines.isNotEmpty()) offenders[source.relativePath] = lines
        }
        assertTrue(
            "D1 批次 1 的完成态是「sync 域 11 个渲染点全走套件」，这里又出现了直接调用：\n" +
                offenders.map { (path, lines) -> "    $path:${lines.joinToString(",")}" }.joinToString("\n"),
            offenders.isEmpty(),
        )
    }

    @Test
    fun `共享件层只有套件能画加载圈`() {
        val offenders = linkedMapOf<String, List<Int>>()
        for (source in sourceFiles()) {
            if (source.relativePath == SUITE_PATH) continue
            if (!source.relativePath.contains("/components/")) continue
            val lines = directCalls(source.file)
            if (lines.isNotEmpty()) offenders[source.relativePath] = lines
        }
        assertTrue(
            "components/ 是共享件层，加载圈只能由 QingyuLoading.kt 提供，页面/套件不许各画各的：\n" +
                offenders.map { (path, lines) -> "    $path:${lines.joinToString(",")}" }.joinToString("\n"),
            offenders.isEmpty(),
        )
    }

    @Test
    fun `档 B 行内加载不许传 tint`() {
        val offenders = linkedMapOf<String, List<Int>>()
        for (source in sourceFiles()) {
            if (source.relativePath == SUITE_PATH) continue
            val stripped = stripCommentsAndStrings(readSource(source.file))
            val lines = callArguments(stripped, "QingyuLoadingInline(")
                .filter { (_, args) -> TOP_LEVEL_TINT.containsMatchIn(args) }
                .map { (line, _) -> line }
            if (lines.isNotEmpty()) offenders[source.relativePath] = lines
        }
        assertTrue(
            buildString {
                appendLine("档 B 不许传 tint：发布版图标位是裸 `HyperosCircularProgress(18, 2)`（miuix 默认主色），")
                appendLine("传 actionIcon 之类的灰/彩色就等于自造观感升级（2026-11-10 已与发布版逐处核对，四处全裸圈）。")
                appendLine("违规位置：")
                offenders.forEach { (path, lines) -> appendLine("    $path:${lines.joinToString(",")}") }
            },
            offenders.isEmpty(),
        )
    }

    // ------------------------------------------------------------------
    // 判据实现
    // ------------------------------------------------------------------

    private data class SourceFile(val relativePath: String, val file: File)

    /** 仓库根：从 user.dir 往上找含 `android/app/src` 的目录（与既有守卫同一套写法）。 */
    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            if (File(dir, "android/app/src").isDirectory) return dir
            dir = dir.parentFile
        }
        throw AssertionError(
            "找不到仓库根（android/app/src）—— 守卫无法验证，按失败处理（不许静默跳过）。" +
                "user.dir=${System.getProperty("user.dir")}",
        )
    }


    /**
     * 读源码并**归一行尾**（`\r\n`→`\n`）：本仓 `core.autocrlf=true` + `* text=auto`，索引是 LF、
     * 工作区是 CRLF（`git ls-files --eol` 显示 `i/lf w/crlf` 属正常，**不许手工整文件改回 LF**）。
     * 判据里有跨行字面量（如 `fun QingyuLoadingScrim(` 后紧跟参数行），不归一会假红。
     */
    private fun readSource(file: File): String = file.readText().replace("\r\n", "\n")

    private fun sourceFiles(): List<SourceFile> {
        val root = repoRoot()
        val bases = listOf(
            "android/app/src/main/kotlin",
            "android/app/src/composeP1/kotlin",
        )
        return bases.flatMap { base ->
            val dir = File(root, base)
            if (!dir.isDirectory) {
                emptyList()
            } else {
                dir.walkTopDown()
                    .filter { it.isFile && it.extension == "kt" }
                    .map { SourceFile(it.relativeTo(root).invariantSeparatorsPath, it) }
                    .toList()
            }
        }
    }

    /** 一个文件里直接调用官方加载组件的行号。 */
    private fun directCalls(file: File): List<Int> {
        val stripped = stripCommentsAndStrings(readSource(file))
        return INDICATOR_CALL.findAll(stripped)
            .map { stripped.take(it.range.first).count { ch -> ch == '\n' } + 1 }
            .toList()
    }

    /** 取 `call(` 每个调用的实参文本与起始行号（跳过 `fun ` 定义）。 */
    private fun callArguments(stripped: String, call: String): List<Pair<Int, String>> {
        val result = mutableListOf<Pair<Int, String>>()
        var from = 0
        while (true) {
            val start = stripped.indexOf(call, from)
            if (start < 0) break
            val before = stripped.take(start).trimEnd()
            if (before.endsWith("fun")) {
                from = start + call.length
                continue
            }
            val openParen = start + call.length - 1
            val close = matchingParen(stripped, openParen)
            if (close < 0) break
            result += (stripped.take(start).count { it == '\n' } + 1) to
                stripped.substring(openParen + 1, close)
            from = close
        }
        return result
    }

    private fun matchingParen(text: String, openIndex: Int): Int {
        var depth = 0
        var i = openIndex
        while (i < text.length) {
            when (text[i]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
            i++
        }
        return -1
    }

    /**
     * 把注释与字符串字面量内容抹成空格（换行保留），避免 KDoc 里写一句
     * 「同 Dart `LinearProgressIndicator(minHeight: 6)`」就被判成真实调用。
     */
    private fun stripCommentsAndStrings(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        fun blank(from: Int, count: Int) {
            repeat(count) { offset ->
                out.append(if (text[from + offset] == '\n') '\n' else ' ')
            }
        }
        while (i < text.length) {
            when {
                text.startsWith("//", i) -> {
                    val end = text.indexOf('\n', i).let { if (it < 0) text.length else it }
                    blank(i, end - i)
                    i = end
                }
                text.startsWith("/*", i) -> {
                    val end = text.indexOf("*/", i + 2).let { if (it < 0) text.length else it + 2 }
                    blank(i, end - i)
                    i = end
                }
                text.startsWith("\"\"\"", i) -> {
                    val end = text.indexOf("\"\"\"", i + 3).let { if (it < 0) text.length else it + 3 }
                    blank(i, end - i)
                    i = end
                }
                text[i] == '"' || text[i] == '\'' -> {
                    val quote = text[i]
                    var j = i + 1
                    while (j < text.length) {
                        when {
                            text[j] == '\\' -> j += 2
                            text[j] == quote -> {
                                j++
                                break
                            }
                            text[j] == '\n' -> break
                            else -> j++
                        }
                    }
                    val end = minOf(j, text.length)
                    blank(i, end - i)
                    i = end
                }
                else -> {
                    out.append(text[i])
                    i++
                }
            }
        }
        return out.toString()
    }

    private companion object {
        const val SUITE_PATH =
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu/components/QingyuLoading.kt"

        /**
         * 套件导入 token：**逐个公开入口点名，不含通配**。
         *
         * 2026-11-10 评审 D1-7：原先只有一条前缀常量 `...components.QingyuLoading`，
         * 用 `import com.mutx163.qingyu.components.*` 星号导入的文件判据 1 会漏（前缀不匹配 →
         * 该文件被当成「没迁入套件」，于是「迁入后又回退直调」抓不到）。这里列全入口，
         * 新增公开入口必须同步加进来；同时提供 [importsSuite] 统一判定。
         */
        val SUITE_IMPORT_TOKENS = listOf(
            "import com.mutx163.qingyu.components.QingyuLoadingCenter",
            "import com.mutx163.qingyu.components.QingyuLoadingInline",
            "import com.mutx163.qingyu.components.QingyuLoadingInButton",
            "import com.mutx163.qingyu.components.QingyuLoadingScrim",
            "import com.mutx163.qingyu.components.QingyuLoadingProgressBar",
            "import com.mutx163.qingyu.components.QingyuLoadingAccentGlyph",
            "import com.mutx163.qingyu.components.QingyuLoadingDefaults",
            "import com.mutx163.qingyu.components.QingyuLoadingSlot",
        )

        /** 该源码文本是否导入了套件（任一公开入口）。 */
        fun importsSuite(text: String): Boolean = SUITE_IMPORT_TOKENS.any { text.contains(it) }

        const val RECORDED_SYNC_PREFIX =
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/sync"

        const val MAIN_SYNC_PREFIX = "android/app/src/main/kotlin/com/mutx163/qingyu/pages/sync"

        /** 空跑哨兵：当前实测 831 个 .kt，留足余量。 */
        const val MIN_EXPECTED_FILES = 700

        /** 2026-11-10 下午实测已有 15 个文件 import 套件（AccentGlyph 到货后），留余量。 */
        const val MIN_EXPECTED_IMPORTERS = 8

        /** 名称前不能是字母（排除 `MiuixCircularProgressIndicator(` 之类别名）。 */
        val INDICATOR_CALL = Regex(
            """(?<!\w)(CircularProgressIndicator|LinearProgressIndicator|InfiniteProgressIndicator)\s*\(""",
        )

        /** 顶层 `tint = …` 实参（不碰 `tint:` 之类声明）。 */
        val TOP_LEVEL_TINT = Regex("""(?<![\w.])tint\s*=""")
    }
}
