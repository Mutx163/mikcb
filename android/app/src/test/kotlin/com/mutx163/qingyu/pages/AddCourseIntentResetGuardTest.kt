package com.mutx163.qingyu.pages

import com.mutx163.qingyu.testutil.readKotlinSourceNormalized
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 进加课页（`d1.addCourse`）的每个入口都必须**显式定下整组编辑意图**（2026-12-02 审计补建）。
 *
 * ## 它防的是哪一类事故
 *
 * 加课页的「新建 / 编辑」由壳上的跨子树意图决定：`pendingEditGroup` 非空 ⇒ 以「编辑课程」载入
 * 那一组课，保存走整组替换。编辑页的顶栏返回会 `clearAddCourseIntent()`，但**系统返回手势**
 * （表单没改过时）直接走壳的 `popPage()`，不清意图。于是「点开一门课看一眼 → 手势返回 →
 * 点底栏圆钮 / 月视图加课」时，旧组还挂在壳上：用户以为在新建，实际在编辑旧组，保存即覆盖。
 * 当时圆钮与月视图两个入口只清单课、不清整组。
 *
 * ## 判据
 *
 * 每处 `…("d1.addCourse")` 导航之前 [WINDOW] 行内必须出现以下之一：
 * `clearAddCourseIntent()`（新建全清）、`seedAddCourseFromMenu(`（菜单新建，内部全清）、
 * `pendingEditGroup =`（编辑入口显式给组或置空）。
 *
 * ## 咬合探针
 *
 * 把壳圆钮的 `wiring.clearAddCourseIntent()` 换回只清单课两行 ⇒ 本用例红。
 */
class AddCourseIntentResetGuardTest {

    private val files = listOf(
        "android/app/src/main/kotlin/com/mutx163/qingyu/pages/ShellPageIndex.kt",
        "android/app/src/main/kotlin/com/mutx163/qingyu/pages/ShellNavigation.kt",
        "android/app/src/main/kotlin/com/mutx163/qingyu/pages/ShellAddActions.kt",
        "android/app/src/main/kotlin/com/mutx163/qingyu/pages/ShellCourseActions.kt",
        "android/app/src/main/kotlin/com/mutx163/qingyu/pages/ShellTimetableHost.kt",
        "android/app/src/main/kotlin/com/mutx163/qingyu/pages/CourseOverviewHost.kt",
        "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/course/CourseShellHost.kt",
        "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/statistics/StatisticsShellHost.kt",
        "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/task/TaskShellHost.kt",
        "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/timetable/TimetableShellHost.kt",
    )

    private val navigation = Regex("""\b(onOpenPage|pushPage|onNavigate)\("d1\.addCourse"\)""")
    private val resets = listOf("clearAddCourseIntent()", "seedAddCourseFromMenu(", "pendingEditGroup =")

    @Test
    fun `每个加课入口都必须定下整组编辑意图`() {
        var checked = 0
        val offenders = mutableListOf<String>()
        for (path in files) {
            val lines = readKotlinSourceNormalized(path).lines()
            assertTrue("读不到源码：$path", lines.size > 10)
            lines.forEachIndexed { index, line ->
                if (!navigation.containsMatchIn(line)) return@forEachIndexed
                checked++
                val window = lines.subList((index - WINDOW).coerceAtLeast(0), index).joinToString("\n")
                if (resets.none { window.contains(it) }) {
                    offenders += "${path.substringAfterLast('/')}:${index + 1}  ${line.trim()}"
                }
            }
        }
        // 正向兜底：入口一个都没扫到说明正则或路径失效，不能让下面的否定式恒真。
        assertTrue("一个加课入口都没扫到（$checked）", checked >= 10)
        assertTrue(
            "这些加课入口没清 / 没定 pendingEditGroup，残留的整组编辑意图会把新建表单变成编辑旧组：\n" +
                offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }

    private companion object {
        const val WINDOW = 25
    }
}
