package com.mutx163.qingyu.architecture

import com.mutx163.qingyu.testutil.stripKotlinComments
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 「全站提示只有一个出口」守卫（2026-12-18）。
 *
 * ## 为什么需要它
 *
 * 系统 `Toast` 与应用内提示是两套观感：Toast 带应用图标、位置跟系统走，Android 12+ 还会在
 * 状态栏塞一个图标。2026-12-18 之前全仓有 112 处 `Toast.makeText` 和 9 处自绘胶囊，
 * 同一句「保存失败」在不同页长得都不一样。收口后**唯一出口**是壳里挂一次的官方
 * [top.yukonga.miuix.kmp.basic.SnackbarHost]（见 `components/AppSnackbar.kt`）。
 *
 * 这份守卫钉三件事，缺一条就红：
 *
 * 1. 渲染层与壳不再出现 `Toast.makeText`（唯一例外：前台服务 [`LiveUpdateService`]，
 *    它没有界面，Snackbar 挂不上去——见 [SERVICE_EXCEPTION]）；
 * 2. 提示出口**只有一个**：`appSnackbar.show(` / `AppSnackbar` 的宿主只在壳里挂一次，
 *    页面自己不许再 `remember { SnackbarHostState() }` 建第二套队列；
 * 3. 壳确实注入了 CompositionLocal（`LocalAppSnackbar provides`）并挂了宿主
 *    （`AppSnackbarHost(`），否则页面里的 `.current` 会直接在组合期崩。
 *
 * 为什么第 2 条要查 `SnackbarHostState()`：逐页各建一个 state 是最容易复发的退化——
 * 那样同一句话在不同页有不同队列与生命周期，跳页瞬间发的消息会直接丢。
 */
class AppSnackbarOnlyGuardTest {

    /** 前台服务：没有 Activity / 组合树，系统 Toast 是唯一能上屏的通道。 */
    private val serviceException = "LiveUpdateService.kt"

    private val sourceRoots = listOf(
        "android/app/src/main/kotlin",
        "android/app/src/composeP1/kotlin",
    )

    @Test
    fun `系统 Toast 必须绝迹（前台服务除外）`() {
        val offenders = mutableListOf<String>()
        scanKotlinFiles().forEach { file ->
            if (file.name == serviceException) return@forEach
            if (TOAST_CALL.containsMatchIn(stripKotlinComments(file.readText()))) {
                offenders += repoRelativePath(file)
            }
        }
        assertTrue(
            buildString {
                appendLine("这些文件还在用系统 Toast（应改成 LocalAppSnackbar.current.show(...)）：")
                offenders.forEach { appendLine("  - $it") }
            },
            offenders.isEmpty(),
        )
    }

    @Test
    fun `提示宿主只许在壳里挂一次`() {
        // `components/AppSnackbar.kt` 就是那个唯一实例（控制器 + 宿主本体），跳过它自己。
        val hostOwners = scanKotlinFiles().filter { file ->
            file.name != "AppSnackbar.kt" &&
                REMEMBER_HOST_STATE.containsMatchIn(stripKotlinComments(file.readText()))
        }
        assertTrue(
            buildString {
                appendLine("这些文件自己建了 SnackbarHostState（会有第二套队列，页面不许这么干）：")
                hostOwners.forEach { appendLine("  - ${repoRelativePath(it)}") }
            },
            hostOwners.isEmpty(),
        )
    }

    @Test
    fun `壳必须注入提示出口并挂上宿主`() {
        val shell = File(repoRoot(), "android/app/src/main/kotlin/com/mutx163/qingyu/pages/PagesShellActivity.kt")
        assertTrue("取不到壳源码（路径变了要同步本守卫）", shell.isFile)
        // 注释先剥：否则把判据目标行注释掉照样绿（元守卫 GuardSourceStrippingPolicyTest 同口径）。
        val source = stripKotlinComments(shell.readText())
        assertTrue(
            "壳没有注入 CompositionLocal（LocalAppSnackbar provides ...），页面里的 .current 会组合期崩",
            source.contains("LocalAppSnackbar provides"),
        )
        assertTrue(
            "壳没有挂官方 SnackbarHost（AppSnackbarHost(...)）",
            source.contains("AppSnackbarHost("),
        )
        assertFalse(
            "壳又用回系统 Toast",
            TOAST_CALL.containsMatchIn(source),
        )
    }

    // ── 扫描 ────────────────────────────────────────────────────────────

    private fun scanKotlinFiles(): List<File> = sourceRoots
        .map { File(repoRoot(), it) }
        .flatMap { root ->
            check(root.isDirectory) { "找不到源码根：${root.absolutePath}" }
            root.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }.toList()
        }

    private fun repoRelativePath(file: File): String =
        repoRoot().toPath().relativize(file.toPath()).toString().replace('\\', '/')

    private fun repoRoot(): File {
        var dir: File? = File("").absoluteFile
        repeat(8) {
            if (File(dir, "i18n/app_zh.arb").isFile) return dir!!
            dir = dir?.parentFile
        }
        error("找不到仓库根（未定位到 i18n/app_zh.arb）")
    }

    private companion object {
        val TOAST_CALL = Regex("""\bToast\.makeText\s*\(""")
        val REMEMBER_HOST_STATE = Regex("""SnackbarHostState\s*\(\s*\)""")
    }
}
