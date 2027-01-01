package com.mutx163.qingyu.pages.settings

import com.mutx163.qingyu.testutil.SourceSlice
import com.mutx163.qingyu.testutil.readKotlinSourceNoStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「课程卡片 / 课表页面两页的挖洞预览不跟草稿」的判据与守卫（2026-11-03 用户实报：
 * 改开关 / 拖滑杆预览不动，必须退出重进）。
 *
 * ## 根因（为什么要这条守卫）
 *
 * 两页的预览槽由壳注入（`SettingsShellHost.SettingsTimetablePreviewSlot`），旧实现在槽里
 * 自己 `remember(wiring) { wiring.settingsModel.load() }` 读了一次盘；而页面里的写入
 * 走「先改内存草稿、滑杆 250ms 防抖才落盘」⇒ 预览永远停在进页那一刻的存档。
 *
 * 修法：宿主把当前草稿顺着 `preview(model)` 传给槽，取用口径收在 [settingsPreviewDraft]
 * 一条窄函数里（签名只有草稿，没有存档入口）。
 *
 * 源码判据**先剥注释**；找不到文件判失败而不是跳过。
 */
class SettingsPreviewDraftGuardTest {

    // ── 源码守卫 ────────────────────────────────────────────────────────

    @Test
    fun `两个宿主都按同一份草稿回推预览`() {
        val code = listOf("SettingsHost.kt", "TimetablePageSettingsHost.kt").joinToString("\n") {
            readKotlinSourceNoStrings("android/app/src/composeP1/kotlin/com/mutx163/qingyu/app/$it")
        }

        assertEquals(
            "课程卡片 / 课表页面两个宿主都要收「草稿 → 预览」的回推参数（不许一个跟一个不跟）",
            2,
            Regex("""preview:\s*\(@Composable\s*\(TimetableSettingsModel\)\s*->\s*Unit\)\?""")
                .findAll(code)
                .count(),
        )
        assertEquals(
            "两处必须走同一个取用口径 settingsPreviewDraft(model)",
            2,
            Regex("""settingsPreviewDraft\(model\)""").findAll(code).count(),
        )
        assertEquals(
            "两个宿主的 SettingsPageScreen 都要喂回推后的槽，不许裸传 preview",
            2,
            Regex("""preview\s*=\s*previewSlot""").findAll(code).count(),
        )
        assertFalse(
            "宿主不许再把原始 preview（无草稿）直接交给渲染层",
            Regex("""preview\s*=\s*preview,""").containsMatchIn(code),
        )
    }

    @Test
    fun `壳的预览槽接草稿且不再自己读盘`() {
        val index = readKotlinSourceNoStrings(
            "android/app/src/main/kotlin/com/mutx163/qingyu/pages/ShellPageIndex.kt",
        )
        val host = readKotlinSourceNoStrings(
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/settings/SettingsShellHost.kt",
        )

        assertEquals(
            "课程卡片 / 课表页面两处都必须把草稿传进同一个预览槽",
            2,
            Regex("""preview\s*=\s*\{\s*SettingsTimetablePreviewSlot\(wiring, it\)\s*}""")
                .findAll(index + "\n" + host).count(),
        )
        val declaration = "fun SettingsTimetablePreviewSlot(wiring: ShellWiring, settingsModel: TimetableSettingsModel)"
        assertTrue(
            "预览槽必须收宿主草稿（两个参数），否则只能回头自己读盘",
            declaration in host,
        )
        val body = SourceSlice.functionBody(host, declaration)
        assertFalse(
            "预览槽内部又读盘了：preview 会停在进页时的存档，改开关要重进才变",
            "wiring.settingsModel.load()" in body,
        )
        assertTrue(
            "预览槽要把收到的草稿交给 TimetableHost",
            "settingsModel = settingsModel" in body,
        )
    }
}
