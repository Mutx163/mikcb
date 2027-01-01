package com.mutx163.qingyu.pages.shell

import com.mutx163.qingyu.testutil.SourceSlice
import com.mutx163.qingyu.testutil.readKotlinSourceNoStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「三个首页视图的『更多』菜单同源」守卫（2026-11-10 建）。
 *
 * ## 它防的是哪一类事故
 *
 * 首页的周 / 日 / 月三个视图各画一次八宫格菜单，条目必须都来自**同一处解析**：
 * `homeTopMenuItems(settings)`（读用户存档 `homeGridMenuActions` + 目录清洗
 * + 弹层动作白名单 + 空表回退发布版默认八项）。
 *
 * 2026-10-28 迁移期月视图偷懒传了死表 `TimetableMenuDefaults.entries()`，于是：
 * 用户自定义的八宫格**在月视图不生效**，同一台手机上三个视图出现两套菜单。
 * 2026-11-10 评审 5-6 把月视图改回 `homeTopMenuItems(appSettings)`，本守卫钉住它不许退回。
 *
 * ## 判据（源码级，无需 Compose classpath）
 *
 * - `ShellTimetableHost.kt`（周视图接线）至少一处 `homeMenuItems = homeTopMenuItems(`；
 * - `TimetableShellHost.kt` 的日、月视图各一处同一写法；
 * - 两文件都不许出现 `homeMenuItems = TimetableMenuDefaults.entries()`（死表）。
 */
class HomeMenuSingleSourceGuardTest {
    private val week = readKotlinSourceNoStrings("android/app/src/main/kotlin/com/mutx163/qingyu/pages/ShellTimetableHost.kt")
    private val timetable = readKotlinSourceNoStrings("android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/timetable/TimetableShellHost.kt")
    private val views = listOf("DayShellHost", "MonthShellHost").associateWith {
        SourceSlice.functionBody(timetable, "fun $it(")
    }

    @Test
    fun `三个首页视图的更多菜单都读用户存档`() {
        val call = Regex("""homeMenuItems\s*=\s*homeTopMenuItems\(""")

        assertTrue(
            "周视图没有接 homeTopMenuItems（ShellTimetableHost.kt）",
            call.containsMatchIn(week),
        )
        for ((name, body) in views) {
            assertEquals("$name 必须接一次 homeTopMenuItems", 1, call.findAll(body).count())
        }
        for ((name, text) in listOf("ShellTimetableHost.kt" to week, "TimetableShellHost.kt" to timetable)) {
            assertFalse(
                "$name 又出现死表 TimetableMenuDefaults.entries() —— 月视图 5-6 的退化会回来",
                Regex("""homeMenuItems\s*=\s*TimetableMenuDefaults\.entries\(""").containsMatchIn(text),
            )
        }
    }

    @Test
    fun `三个首页视图的点击分流都接弹层动作通道`() {
        val host = readKotlinSourceNoStrings("android/app/src/composeP1/kotlin/com/mutx163/qingyu/app/TimetableHost.kt")

        // 周视图：配色在 ShellTimetableHost 的分流里直接弹面板；分享由 TimetableHost 在宿主层拦截
        // （`SHARE_TIMETABLE_MENU_ID`，要带「当前可见周/日视图」上下文，页面自己发）。
        assertTrue(
            "周视图没有接 courseRecolor 动作通道",
            week.contains("id == HomeMenuNavModel.ACTION_COURSE_RECOLOR -> showRecolorSheet = true"),
        )
        assertTrue(
            "TimetableHost 没有拦截 shareTimetable（周视图分享通道）",
            host.contains("SHARE_TIMETABLE_MENU_ID"),
        )

        // 月/日两个独立页：两条动作都必须有分支，不然用户排进八宫格后点了没反应。
        val recolorBranch = Regex("""id\s*==\s*HomeMenuNavModel\.ACTION_COURSE_RECOLOR\s*->""")
        val shareBranch = Regex("""id\s*==\s*HomeMenuNavModel\.ACTION_SHARE_TIMETABLE\s*->""")
        for ((name, body) in views) {
            assertEquals("$name 必须接一次 courseRecolor", 1, recolorBranch.findAll(body).count())
            assertEquals("$name 必须接一次 shareTimetable", 1, shareBranch.findAll(body).count())
        }
    }

    @Test
    fun `守卫本身没有空转`() {
        // 如果源码定位失败，上面的断言会 error 而不是假绿；这里再钉一次「确实读到了两个文件」。
        assertTrue("ShellTimetableHost.kt 读出来太短", week.length > 10_000)
        assertTrue("TimetableShellHost.kt 读出来太短", timetable.length > 10_000)
    }
}
