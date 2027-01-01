package com.mutx163.qingyu.pages.settings

import com.mutx163.qingyu.testutil.assertSourceContains
import com.mutx163.qingyu.testutil.assertSourceLacks
import com.mutx163.qingyu.testutil.readKotlinSourceNormalized
import org.junit.Test

class DockMenuPreviewWiringGuardTest {
    private val editors = readKotlinSourceNormalized(
        "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/settings/DockMenuEditors.kt",
    )
    private val host = readKotlinSourceNormalized(
        "android/app/src/composeP1/kotlin/com/mutx163/qingyu/app/SettingsHost.kt",
    )
    private val topBar = readKotlinSourceNormalized(
        "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/timetable/TimetableTopBar.kt",
    )

    @Test
    fun `编辑页使用真实菜单与底栏并沿用当前设置`() {
        assertSourceContains(editors, "HomeMenuEditorPreview(")
        assertSourceContains(editors, "GlassDockEditorPreview(")
        assertSourceContains(editors, "settingsModel.copy(homeGridMenuActions = enabled)")
        assertSourceContains(editors, "settingsModel.copy(glassDockActions = enabled)")
        assertSourceLacks(editors, "item(key = \"editor.preview\")")
        assertSourceContains(editors, "enabledContent()")
        assertSourceLacks(editors, "private fun EditorPreviewCard(")
        assertSourceLacks(editors, "private fun dockGlyph(")
        assertSourceContains(editors, "HomeNavIcons.iconOf(")
        val dockHost = host.substringAfter("fun GlassDockEditorHost(").substringBefore("fun HomeMenuEditorHost(")
        val menuHost = host.substringAfter("fun HomeMenuEditorHost(").substringBefore("private const val CLIPBOARD_LABEL_THEME")
        assertSourceContains(dockHost, "settingsModel = model")
        assertSourceContains(menuHost, "settingsModel = model")
    }

    @Test
    fun `真实八宫格与预览复用同一个网格`() {
        val sheet = topBar.substringAfter("private fun TimetableHomeMenuSheet(")
            .substringBefore("internal fun TimetableMenuGrid(")
        assertSourceContains(sheet, "TimetableMenuGrid(")
        assertSourceContains(topBar, "internal fun TimetableMenuGrid(")
    }

    @Test
    fun `预览保留首页图标材质和圆钮且点击不改设置`() {
        val previews = readKotlinSourceNormalized(
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/settings/DockMenuPreviews.kt",
        )
        assertSourceContains(previews, "HomeGlassDock(")
        assertSourceContains(previews, "settingsModel = previewModel")
        assertSourceContains(previews, "isNavigable = ::shellTimetableMenuSupported")
        assertSourceContains(previews, "semesterStartDate = timetableSettings.semesterStartDate?.toLocalDate()")
        assertSourceContains(previews, "semesterWeekCount = timetableSettings.semesterWeekCount")
        assertSourceContains(previews, "onRoundButton = {}")
        assertSourceContains(previews, "TimetableMenuGrid(")
        assertSourceContains(previews, "GlassPopupItem(")
        assertSourceContains(previews, "onRemove = onRemove")
        assertSourceContains(previews, "rememberEditorItemModifier(")
        assertSourceContains(previews, "itemOverlay =")
        assertSourceContains(previews, "GlassPopupDefaults.MinWidth")
        assertSourceContains(previews, "GlassPopupDefaults.MaxWidth")
        assertSourceContains(previews, "GlassPopupDefaults.visuals()")
        assertSourceContains(previews, "glassSurface(")
        assertSourceContains(previews, "EditorDragHandle(")
        assertSourceContains(previews, "MiuixIcons.Symbol.Sort.toImageVector()")
        assertSourceLacks(previews, "PopupLayout(")
        assertSourceLacks(previews, "TimetableTopBar(")
        assertSourceLacks(previews, "store.save(")
    }
}
