package com.mutx163.qingyu.theme

import org.junit.Assert.assertEquals
import org.junit.Test

/** 明暗主题的语义颜色分支。 */
class QingyuPaletteTest {

    @Test fun `scaffoldBackground亮用实测灰暗用Miuix背景`() {
        assertEquals(0xFFF2F2F2L.toInt(), QingyuTheme.scaffoldBackground(dark = false))
        assertEquals(0xFF242424L.toInt(), QingyuTheme.scaffoldBackground(dark = true))
    }

    @Test fun `card亮用surfaceContainer暗用最高级`() {
        // 咬合点：暗 card 必须是 0xFF2D2D2D（surfaceContainerHighest），
        // 若误用 surfaceContainer（0xFF242424）则与页底同色、卡片隐形。
        assertEquals(0xFFFFFFFFL.toInt(), QingyuTheme.card(dark = false))
        assertEquals(0xFF2D2D2DL.toInt(), QingyuTheme.card(dark = true))
    }

    @Test fun `主次文字亮用覆写暗用Miuix`() {
        assertEquals(0xFF333333L.toInt(), QingyuTheme.primaryText(dark = false))
        assertEquals(0xE6FFFFFFL.toInt(), QingyuTheme.primaryText(dark = true))
        assertEquals(0xFF999999L.toInt(), QingyuTheme.secondaryText(dark = false))
        assertEquals(0x80FFFFFFL.toInt(), QingyuTheme.secondaryText(dark = true))
    }

    @Test fun `actionIcon与rowHighlight分支`() {
        assertEquals(0x66000000L.toInt(), QingyuTheme.actionIcon(dark = false))
        assertEquals(0x66FFFFFFL.toInt(), QingyuTheme.actionIcon(dark = true))
        assertEquals(0xFFE0E0E0L.toInt(), QingyuTheme.rowHighlight(dark = false))
        assertEquals(0xFF505050L.toInt(), QingyuTheme.rowHighlight(dark = true))
    }

    @Test fun `容器错误成功墨线分支`() {
        assertEquals(0xFFFFFFFFL.toInt(), QingyuTheme.surfaceContainer(dark = false))
        assertEquals(0xFF242424L.toInt(), QingyuTheme.surfaceContainer(dark = true))
        assertEquals(0xFFE8E8E8L.toInt(), QingyuTheme.surfaceContainerHighest(dark = false))
        assertEquals(0xFF2D2D2DL.toInt(), QingyuTheme.surfaceContainerHighest(dark = true))
        assertEquals(0xFFE94634L.toInt(), QingyuTheme.error(dark = false))
        assertEquals(0xFFF12522L.toInt(), QingyuTheme.error(dark = true))
        assertEquals(0xFF0E8043L.toInt(), QingyuTheme.success(dark = false))
        assertEquals(0xFF3FD684L.toInt(), QingyuTheme.success(dark = true))
        assertEquals(0xFFE0E0E0L.toInt(), QingyuTheme.dividerLine(dark = false))
        assertEquals(0xFF393939L.toInt(), QingyuTheme.dividerLine(dark = true))
        assertEquals(0xFFD9D9D9L.toInt(), QingyuTheme.outline(dark = false))
        assertEquals(0xFF404040L.toInt(), QingyuTheme.outline(dark = true))
    }

    @Test fun `textFieldContainer亮降一级暗维持默认`() {
        // 亮 secondary（#E6E6E6），不取 secondaryContainer（#F0F0F0，会融进页面）；
        // 暗维持 secondaryContainer（#434343）。
        assertEquals(0xFFE6E6E6L.toInt(), QingyuTheme.textFieldContainer(dark = false))
        assertEquals(0xFF434343L.toInt(), QingyuTheme.textFieldContainer(dark = true))
    }

    @Test fun `destructive与fieldLabel`() {
        assertEquals(0xFFE05D44L.toInt(), QingyuTheme.destructive())
        assertEquals(0xFF5A5A5AL.toInt(), QingyuTheme.fieldLabel(dark = false))
        assertEquals(0xFFB8B8B8L.toInt(), QingyuTheme.fieldLabel(dark = true))
    }

}
