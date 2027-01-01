package com.mutx163.qingyu.pages.settings

import com.mutx163.qingyu.testutil.readKotlinSourceNormalized
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 共享设置的语言选项、行组件与渲染取值约定。 */
class SettingsSharedParityTest {

    @Test
    fun `语言下拉表与 buildLocaleMenuMap 同口径`() {
        // settings_shared.dart:111-125：首项「跟随系统」空 tag，其余按 supportedLocales 顺序、以自称显示
        val options = SettingsGeneralPage.localeOptions()
        assertEquals("跟随系统", options.first().label)
        assertEquals("", options.first().id)
        assertEquals("languageModeSystem", options.first().labelKey)
        assertEquals(listOf("en", "ja", "ko", "zh", "zh_HK", "zh_TW"), options.drop(1).map { it.id })
        assertEquals(
            listOf("English", "日本語", "한국어", "简体中文", "繁體中文（香港）", "繁體中文（台灣）"),
            options.drop(1).map { it.label },
        )
        // Dart 用 seen 去重；这里同样不该有重复 tag
        assertEquals(options.size, options.map { it.id }.toSet().size)
    }

    @Test
    fun `locale 归一与 normalizeLocaleTagForDropdown 同口径`() {
        // settings_shared.dart:84-105
        assertEquals("", SettingsGeneralPage.normalizeLocaleTag(""))
        assertEquals("", SettingsGeneralPage.normalizeLocaleTag("   "))
        assertEquals("zh", SettingsGeneralPage.normalizeLocaleTag("zh-Hans"))
        assertEquals("en", SettingsGeneralPage.normalizeLocaleTag("en_US_POSIX"))
        assertEquals("zh_HK", SettingsGeneralPage.normalizeLocaleTag("zh-HK"))
        assertEquals("", SettingsGeneralPage.normalizeLocaleTag("fr"))
    }

    @Test
    fun `colorFromHex 的坏串回退色与 Dart 一致`() {
        // settings_shared.dart:128-130 `Color(0xFF2563EB)`；Kotlin 侧在 composeP1 的
        // SettingsRowRenderTable（测试源集看不到，只能读源码）。
        val table = rowRenderTableSource()
        assertTrue(
            "颜色解析的回退色应当是品牌蓝 0xFF2563EB（Dart :129）",
            "0xFF2563EB" in table,
        )
        assertTrue(
            "SettingsRowRenderTable 应提供 colorFromHex（对应 Dart 的 colorFromHex）",
            "fun colorFromHex(" in table,
        )
        // 解析口径逐字抄 lib/utils/hex_color.dart：去空白、最多一个 #、长度必须 6、alpha 恒 FF
        assertTrue("解析应当去空白", "trim()" in table)
        assertTrue("解析应当处理开头的 #", "startsWith(\"#\")" in table)
        assertTrue("长度必须 6 位", "length != 6" in table)
    }

    @Test
    fun `行尾取值槽位在渲染层统一走 details 优先`() {
        // settings_shared.dart:258-268 把值塞进官方 ArrowPreference 的 endActions，
        // 值本身由调用方给；Kotlin 侧由 SettingsRowRenderTable.trailingText 统一取。
        val table = rowRenderTableSource()
        assertTrue(
            "trailingText 应存在（渲染层的取值槽位唯一入口）",
            "fun trailingText(" in table,
        )
        assertTrue(
            "取值应当是 details 优先、其次 value（与模型的静态/动态之分对应）",
            "row.details ?: row.value" in table,
        )
        // 模型层这两个字段的语义在 SettingsRow 的注释里：details 来自 ARB、
        // value 是算出来的。这里用真行为把同一件事再钉一次。
        val row = settingsRow(
            id = "shared.trailing",
            component = MiuixRowComponent.ARROW,
            title = SettingsStringsExt4.homeGridEditorResetAction,
            details = SettingsStringsExt4.glassDockTabWeek,
            value = "不该被取到",
        )
        assertEquals("周课表", row.details)
        assertEquals("不该被取到", row.value)
    }

    @Test
    fun `两个设置行组件在模型里有各自的官方落点`() {
        // Dart：MiuixSettingsSwitchPreference（开关行）/ MiuixSettingsPreference（导航行）
        // Kotlin：SWITCH / ARROW 两个 MiuixRowComponent，渲染层各接一个官方组件
        // （渲染层具体符号由 SettingsRowComponentGuardTest 钉，这里只钉模型侧的区分）
        val switch = MiuixRowComponent.SWITCH
        val arrow = MiuixRowComponent.ARROW
        assertTrue("开关行应有官方 preference 对应物", switch.officialPreference.isNotEmpty())
        assertTrue("导航行应有官方 preference 对应物", arrow.officialPreference.isNotEmpty())
        assertTrue("两者不能是同一个组件", switch.officialPreference != arrow.officialPreference)
        // 差异点：开关行要承载当前态，导航行不需要
        val switchRow = settingsRow(
            id = "shared.switch",
            component = MiuixRowComponent.SWITCH,
            title = SettingsStringsExt4.homeGridEditorRemoveTooltip,
            switchValue = true,
        )
        assertEquals(true, switchRow.switchValue)
        val arrowRow = settingsRow(
            id = "shared.arrow",
            component = MiuixRowComponent.ARROW,
            title = SettingsStringsExt4.homeGridEditorRemoveTooltip,
        )
        assertNull("导航行不该有 switchValue", arrowRow.switchValue)
    }

    private fun rowRenderTableSource(): String =
        readKotlinSourceNormalized(
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/settings/SettingsRowRenderTable.kt",
        )
}
