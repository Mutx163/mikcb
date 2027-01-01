package com.mutx163.qingyu.pages.exam

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 检查考试列表传入页面内边距与顶栏滚动行为，防止内容遮挡和标题无法折叠。 */
class ExamListScrollGuardTest {

    private fun androidSrc(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "android/app/src")
            if (candidate.isDirectory) return candidate
            val direct = File(dir, "app/src")
            if (direct.isDirectory && File(dir, "app/build.gradle").isFile) return direct
            dir = dir.parentFile
        }
        throw AssertionError(
            "找不到 android/app/src —— 守卫无法验证，按失败处理（不许静默跳过）。" +
                "当前工作目录：${System.getProperty("user.dir")}",
        )
    }

    private val pageFile: File
        get() = File(
            androidSrc(),
            "composeP1/kotlin/com/mutx163/qingyu/pages/exam/ExamListPage.kt",
        )

    /**
     * 去掉注释后的代码文本：行尾 `//` 之后一律丢掉，整行注释行置空。
     *
     * 「注释掉就红」靠的就是这一步——把 `QingyuPageList(` 注释掉之后，
     * 它不再是代码行，正向判据自然不成立。
     */
    private fun codeText(text: String): String =
        text.lineSequence().joinToString("\n") { line ->
            val trimmed = line.trimStart()
            val commented = trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")
            if (commented) "" else line.substringBefore("//")
        }

    private fun read(): String {
        val file = pageFile
        assertTrue("受管页面文件不存在：${file.path}", file.isFile)
        return codeText(file.readText())
    }

    @Test
    fun `走共享列表时必须把 innerPadding 与 scrollBehavior 接上`() {
        val text = read()
        // 换成组件但漏传 innerPadding = 内容钻到顶栏/手势条底下；
        // 漏传 scrollBehavior = 大标题收不起来（见 PageScaffoldGuardTest）。
        assertTrue(
            "QingyuPageList 调用里没有 innerPadding = innerPadding（版面会钻到顶栏/手势条底下）。",
            "innerPadding = innerPadding" in text,
        )
        assertTrue(
            "QingyuPageList 调用里没有 scrollBehavior（折叠大标题收不起来）。",
            Regex("QingyuPageList\\([\\s\\S]{0,600}?scrollBehavior").containsMatchIn(text),
        )
    }
}
