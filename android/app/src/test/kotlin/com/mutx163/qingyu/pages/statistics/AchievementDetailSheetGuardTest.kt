package com.mutx163.qingyu.pages.statistics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 详情弹层的显隐和旋转接线。 */
class AchievementDetailSheetGuardTest {

    @Test
    fun `扫描器必须真的扫到弹层源文件`() {
        assertTrue(
            "AchievementDetailSheet.kt 不在预期位置，扫描根疑似失效（门禁空跑会假绿）",
            sheetFile().isFile,
        )
        assertTrue(
            "CourseStatisticsPage.kt 不在预期位置，扫描根疑似失效（门禁空跑会假绿）",
            pageFile().isFile,
        )
    }

    @Test
    fun `详情弹层常驻组合 show 驱动 且有退场快照`() {
        val text = codeLines(sheetFile())
        assertTrue(
            "AchievementDetailSheet 必须常驻组合、用 `show = achievement != null` 驱动显隐",
            text.contains("show = achievement != null"),
        )
        assertTrue(
            "AchievementDetailSheet 必须用 rememberLastNonNull 钉住最后一份非空成就（退场动画期间照常渲染）",
            text.contains("rememberLastNonNull(achievement)"),
        )
        assertFalse(
            "禁止条件挂载弹层：`if (achievement == null) return` 会让退场动画一次都不播",
            text.contains("if (achievement == null) return"),
        )
        assertFalse(
            "禁止 `show = true` 静态挂载：显隐必须交给入参判空驱动",
            text.contains("show = true"),
        )
    }

    @Test
    fun `id切换重置勋章 退场不再自转`() {
        val text = codeLines(sheetFile())
        assertTrue(text.contains("key(view.id)"))
        assertTrue(text.contains("StatisticsMedal(achievement = view, visible = achievement != null)"))
        assertTrue(text.contains("AchievementModel.accentOf(view.id)"))

        val page = codeLines(pageFile())
        assertTrue(page.contains("StatisticsMedalThumbnail(id = item.id, unlocked = item.isUnlocked)"))
        assertTrue(page.contains("AchievementModel.accentOf(item.id)"))
    }

    // ------------------------------------------------------------------

    /**
     * 只取**代码行**（与 `scripts/compose-style-lint.ps1` 同口径）：
     * 行首是行注释 / 块注释续行标记的注释行不参与判定——KDoc 里摆着「原来是 `show = true`」
     * 这类反面示例，不能把它当成代码命中。
     */
    private fun codeLines(file: File): String = file.readLines()
        .filter { line ->
            val t = line.trimStart()
            !t.startsWith("//") && !t.startsWith("*") && !t.startsWith("/*")
        }
        .joinToString("\n")

    private fun sheetFile(): File = File(
        repoRoot(),
        "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/statistics/AchievementDetailSheet.kt",
    )

    private fun pageFile(): File = File(
        repoRoot(),
        "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/statistics/CourseStatisticsPage.kt",
    )

    /** 与 `ComposeSheetGuardTest.repoRoot()` 同一口径。 */
    private fun repoRoot(): String {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            if (File(dir, "android/app/src").isDirectory) {
                var up: File? = dir
                while (up != null) {
                    if (File(up, "lib/screens").isDirectory && File(up, "pubspec.yaml").isFile) {
                        return up.path
                    }
                    up = up.parentFile
                }
                return dir.path
            }
            dir = dir.parentFile
        }
        throw AssertionError(
            "找不到仓库根（android/app/src）—— 守卫无法验证，按失败处理（不许静默跳过）。" +
                "当前工作目录：${System.getProperty("user.dir")}",
        )
    }
}
