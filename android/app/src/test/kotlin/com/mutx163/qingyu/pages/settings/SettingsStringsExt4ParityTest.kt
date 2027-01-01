package com.mutx163.qingyu.pages.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P3-B-4 文案逐字对照 ARB（`i18n/app_zh.arb` = template，见 `l10n.yaml`）。
 *
 * 验收门槛 3：界面文字与 ARB 原文一字不差。这条测试同时钉三件事：
 *
 * 1. [SettingsStringsExt4.allTexts] 里每一条的键都在 ARB 里存在；
 * 2. 每一条的 zh 值都与 ARB 逐字相等（带占位符的按「模板片段按序出现」判）；
 * 3. 图标编辑与重置模型中的每一处文案，都能在 ARB 里追到（不只看文案表，要看实际接线）。
 */
class SettingsStringsExt4ParityTest {

    private fun specs(): List<SettingsPageSpec> = listOf(
        SettingsGlassDockIconEditorPage.spec(
            SettingsPageState(),
            IconPickerState(
                names = listOf("alarm-clock", "camera"),
                selectedName = "camera",
                query = "",
            ),
            contentWidthDp = 328.0,
        ),
        SettingsResetPage.spec(SettingsPageState()),
    )

    @Test
    fun `文案表里每一条都在 arb 里且逐字一致`() {
        val texts = SettingsStringsExt4.allTexts
        // 防空转：文案表若被清空，下面「零违规」也会绿
        assertTrue("文案条数不该少于 80 条，当前 ${texts.size}", texts.size >= 80)
        for (item in texts) {
            val template = ArbZh.value(item.key)
            assertMatchesArb(item.key, item.zh, template)
        }
    }

    @Test
    fun `文案表里没有重复键`() {
        val keys = SettingsStringsExt4.allTexts.map { it.key }
        val duplicated = keys.groupingBy { it }.eachCount().filter { it.value > 1 }.keys
        assertEquals("这些键在文案表里出现了多次：$duplicated", emptySet<String>(), duplicated)
    }

    @Test
    fun `图标编辑与重置模型中的每处文案都能在 arb 里追到`() {
        var checked = 0
        for (spec in specs()) {
            for ((key, text) in spec.allArbTexts()) {
                assertMatchesArb(key, text, ArbZh.value(key))
                checked++
            }
        }
        // 图标页 2 处，五个重置作用域共 11 处；旧底栏模型不再计入。
        assertTrue("逐字对照的文案条数太少（$checked），遍历器可能失效", checked >= 13)
    }

    @Test
    fun `带占位符的模板按片段比对`() {
        val key = "glassDockEditorHintBody"
        val template = ArbZh.value(key)
        val hint = SettingsStringsExt4.glassDockEditorHintBody.filled("max", "5")
        assertEquals(template.replace("{max}", "5"), hint)
        assertMatchesArb(key, hint, template)
        val failed = runCatching {
            assertMatchesArb(key, "最多放 5 个，按住条目可排序", template)
        }
        assertTrue("改掉模板片段应当比对失败", failed.isFailure)
    }

    private fun assertMatchesArb(key: String, text: String, template: String) {
        if (!template.contains('{')) {
            assertEquals("ARB 键 `$key` 的屏上文案与 arb 不一致", template, text)
            return
        }
        val segments = template.split(Regex("""\{[^}]*\}""")).filter { it.isNotEmpty() }
        var cursor = 0
        for (segment in segments) {
            val idx = text.indexOf(segment, cursor)
            assertTrue(
                "键 `$key` 的渲染值『$text』里找不到模板片段『$segment』（模板：$template）",
                idx >= 0,
            )
            cursor = idx + segment.length
        }
    }
}
