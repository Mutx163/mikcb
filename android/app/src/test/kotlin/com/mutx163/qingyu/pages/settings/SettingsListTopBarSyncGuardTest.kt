package com.mutx163.qingyu.pages.settings

import com.mutx163.qingyu.testutil.SourceSlice
import com.mutx163.qingyu.testutil.assertSourceContains
import com.mutx163.qingyu.testutil.assertSourceLacks
import com.mutx163.qingyu.testutil.readKotlinSourceNoStrings
import org.junit.Test

class SettingsListTopBarSyncGuardTest {
    @Test
    fun `整页设置列表在固定顶栏和宽屏下仍传递滚动`() {
        val source = readKotlinSourceNoStrings(
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/settings/SettingsPageRenderers.kt",
        )
        assertSourceContains(source, "innerPadding = innerPadding,\n                scrollBehavior = scrollBehavior,")
        assertSourceLacks(source, "settingsListAttachesTopBarSync(")
        assertSourceLacks(source, "!wideScreen &&")
    }

    @Test
    fun `并排预览让列表下穿顶栏 上下预览保留独立列表`() {
        val source = readKotlinSourceNoStrings(
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/settings/SettingsPageRenderers.kt",
        )
        val preview = SourceSlice.between(source, "if (previewSlot != null && previewFlex != null && contentFlex != null)", "items(items = spec.nodes")
        assertSourceContains(preview, "if (controlsWidth == null) Modifier.padding(innerPadding) else Modifier")
        assertSourceContains(preview, "innerPadding = if (controlsWidth != null) innerPadding else PaddingValues(0.dp)")
        assertSourceContains(preview, "scrollBehavior = scrollBehavior.takeIf { controlsWidth != null }")
    }
}
