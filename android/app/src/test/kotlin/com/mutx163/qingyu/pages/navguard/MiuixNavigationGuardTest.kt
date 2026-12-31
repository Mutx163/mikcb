package com.mutx163.qingyu.pages.navguard

import com.mutx163.qingyu.testutil.readKotlinSourceNoStrings
import com.mutx163.qingyu.testutil.stripKotlinComments
import com.mutx163.qingyu.testutil.assertSourceContains
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** 路由转场只走 miuix；已审批的页内显隐不按路由转场拦截。 */
class MiuixNavigationGuardTest {

    @Test
    fun `主页面继承应用级预测性返回开关`() {
        val manifest = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(File(repoRoot(), "android/app/src/main/AndroidManifest.xml"))
        val android = "http://schemas.android.com/apk/res/android"
        val flag = "enableOnBackInvokedCallback"
        val app = manifest.getElementsByTagName("application").item(0) as Element
        val activities = app.getElementsByTagName("activity")
        val shell = (0 until activities.length).map { activities.item(it) as Element }
            .single { it.getAttributeNS(android, "name") == ".pages.PagesShellActivity" }
        assertFalse("主页面单独声明会覆盖运行时开关", shell.hasAttributeNS(android, flag))
        assertEquals("@bool/enable_predictive_back", app.getAttributeNS(android, flag))
    }

    @Test
    fun `禁用调用不能用限定名泛型换行或尾随块绕过`() {
        val samples = listOf(
            "AnimatedContent(state) { }" to "AnimatedContent",
            "androidx.compose.animation.AnimatedContent<Result<Item>>\n(state) { }" to "AnimatedContent",
            "AnimatedContent { }" to "AnimatedContent",
            "slideInHorizontally\n( )" to "slideInHorizontally",
            "slideOutHorizontally()" to "slideOutHorizontally",
            "slideInVertically()" to "slideInVertically",
            "slideOutVertically()" to "slideOutVertically",
            "slideIn()" to "slideIn",
            "slideOut()" to "slideOut",
            "PageRouteBuilder(pageBuilder)" to "PageRouteBuilder",
        )
        samples.forEach { (source, name) ->
            assertTrue("漏掉禁用调用：$source", name in forbiddenCalls(source, navigation = false))
        }
    }

    @Test
    fun `禁用导入不能通过别名绕过`() {
        val imports = listOf(
            "import androidx.compose.animation.AnimatedContent as RouteMotion",
            "import androidx.compose.animation.AnimatedContent as RouteMotion;",
            "import androidx.compose.animation.`AnimatedContent` as RouteMotion",
            "import androidx.compose.animation.AnimatedContent as `Route Motion`;",
            "import androidx.compose.animation.`AnimatedContent` as `Route Motion`;",
            "import /*\ncomment\n*/ androidx.compose.animation.AnimatedContent as RouteMotion",
            "import androidx./* segment */compose.animation.AnimatedContent as RouteMotion;",
        )
        imports.forEach { source ->
            assertEquals(source, listOf("AnimatedContent"), forbiddenCalls(stripKotlinComments(source, neutralizeStrings = true), navigation = false))
        }
    }

    @Test
    fun `注释字符串和已审批页内显隐不算路由违规`() {
        val source = listOf(
            "// AnimatedContent(state) { }",
            "/* slideInHorizontally() */",
            "val sample = \"PageRouteBuilder()\"",
            "fun page() { AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) { Text(sample) } }",
        ).joinToString("\n")
        assertEquals(emptyList<String>(), forbiddenCalls(stripKotlinComments(source, neutralizeStrings = true), navigation = false))
    }

    @Test
    fun `导航壳不许拼淡入淡出但页内动画保持合法`() {
        val source = "fun navigation() { NavDisplay(backStack) { fadeIn() + fadeOut() } }"
        assertEquals(listOf("fadeIn", "fadeOut"), forbiddenCalls(source, navigation = true))
        assertEquals(emptyList<String>(), forbiddenCalls(source, navigation = false))
    }

    @Test
    fun `导航宿主必须保留官方显示器默认转场及系统圆角效果`() {
        val activity = readKotlinSourceNoStrings("android/app/src/main/kotlin/com/mutx163/qingyu/pages/PagesShellActivity.kt")
        val backAnimation = readKotlinSourceNoStrings("android/app/src/main/kotlin/com/mutx163/qingyu/pages/NavigationBackAnimation.kt")
        assertSourceContains(activity, "NavDisplay(", "PagesShellActivity.kt")
        assertSourceContains(activity, "rememberNavSystemCornerRadius()", "PagesShellActivity.kt")
        assertSourceContains(activity, "NavDisplayEffects(", "PagesShellActivity.kt")
        assertSourceContains(activity, "NavCornerClipMode.All", "PagesShellActivity.kt")
        assertSourceContains(activity, "NavCornerClipMode.Leading", "PagesShellActivity.kt")
        assertSourceContains(backAnimation, "NavTransitions.MiuixDefault", "NavigationBackAnimation.kt")
    }

    @Test
    fun `应用全部源码不许引入自研路由转场`() {
        val root = repoRoot()
        val files = SOURCE_ROOTS.flatMap { relative ->
            val directory = File(root, relative)
            assertTrue("找不到源码目录：$relative", directory.isDirectory)
            val sources = directory.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
            assertTrue("源码目录为空，拒绝空跑：$relative", sources.isNotEmpty())
            sources
        }
        val scannedPaths = files.map { it.relativeTo(root).invariantSeparatorsPath }.toSet()
        assertTrue("导航名单未进入实际扫描：${NAVIGATION_FILES - scannedPaths}", scannedPaths.containsAll(NAVIGATION_FILES))
        val problems = files.sortedBy { it.path }.flatMap { file ->
            val relative = file.relativeTo(root).invariantSeparatorsPath
            val code = readKotlinSourceNoStrings(relative)
            assertTrue("源码读取为空：$relative", code.isNotBlank())
            forbiddenCalls(code, navigation = relative in NAVIGATION_FILES).map { "$relative：$it" }
        }
        assertEquals("路由转场必须使用 miuix，禁止调用：\n${problems.joinToString("\n")}", emptyList<String>(), problems)
    }

    private fun forbiddenCalls(code: String, navigation: Boolean): List<String> {
        val names = (FORBIDDEN_CALLS + listOf("fadeIn", "fadeOut").filter { navigation }).joinToString("|")
        val calls = Regex("""(?<![\w`])`?($names)`?(?:\s*<[^(){};]*>)?\s*[({]""")
        val imports = Regex("""(?m)^[ \t]*import\s+(?:[\w`]+\s*\.\s*)*`?($names)`?(?=\s|;|$)""")
        return (calls.findAll(code).map { it.groupValues[1] } + imports.findAll(code).map { it.groupValues[1] })
            .distinct()
            .sorted()
            .toList()
    }

    private fun repoRoot(): File {
        var directory: File? = File("").absoluteFile
        while (directory != null) {
            if (File(directory, "android/app/build.gradle").isFile) return directory
            directory = directory.parentFile
        }
        error("找不到 android/app/build.gradle，拒绝空跑导航守卫")
    }

    private companion object {
        val FORBIDDEN_CALLS = listOf(
            "AnimatedContent",
            "slideInHorizontally",
            "slideOutHorizontally",
            "slideInVertically",
            "slideOutVertically",
            "slideIn",
            "slideOut",
            "PageRouteBuilder",
        )
        val SOURCE_ROOTS = listOf(
            "android/app/src/main/kotlin/com/mutx163/qingyu",
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu",
        )
        val NAVIGATION_FILES = setOf(
            "android/app/src/main/kotlin/com/mutx163/qingyu/pages/PagesShellActivity.kt",
            "android/app/src/main/kotlin/com/mutx163/qingyu/pages/ShellRoute.kt",
            "android/app/src/main/kotlin/com/mutx163/qingyu/pages/ShellPageIndex.kt",
        )
    }
}
