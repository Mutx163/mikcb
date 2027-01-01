package com.mutx163.qingyu.pages.settings

import com.mutx163.qingyu.testutil.assertSourceContains
import com.mutx163.qingyu.testutil.assertSourceLacks
import com.mutx163.qingyu.testutil.readKotlinSourceNormalized
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DockMenuDragGuardTest {
    private val editor = readKotlinSourceNormalized(
        "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/settings/DockMenuEditors.kt",
    )
    private val previews = readKotlinSourceNormalized(
        "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/settings/DockMenuPreviews.kt",
    )
    private val reorder = previews.substringAfter("private fun rememberEditorItemModifier(")
        .substringBefore("private fun EditorRemoveButton(")

    @Test
    fun `菜单与底栏的可见条目共用长按排序`() {
        assertSourceContains(reorder, "pointerInput(index, ids, horizontal, layoutDirection)")
        assertSourceContains(reorder, "detectDragGesturesAfterLongPress(")
        assertSourceContains(reorder, "acc += if (horizontal) amount.x else amount.y")
        assertSourceContains(reorder, "currentOnMove(index, to)")
        assertSourceContains(reorder, "rememberUpdatedState(onMove)")
        assertEquals(2, Regex("val itemModifier = rememberEditorItemModifier").findAll(previews).count())
        assertEquals(1, Regex("detectDragGesturesAfterLongPress\\(").findAll(previews).count())
    }

    @Test
    fun `悬浮底栏按实际按钮宽度左右排序并适配从右到左布局`() {
        val dockPreview = previews.substringAfter("internal fun GlassDockEditorPreview(")
            .substringBefore("private fun rememberEditorItemModifier(")
        assertSourceContains(dockPreview, "horizontal = true, displaceNeighbors = true")
        assertSourceContains(reorder, "val pitch = if (horizontal) size.width.toFloat() else pitchPx")
        assertSourceContains(reorder, "horizontal && layoutDirection == LayoutDirection.Rtl")
        assertSourceContains(reorder, "translationX = if (horizontal) dragOffset else 0f")
        assertSourceContains(reorder, "translationY = if (horizontal) 0f else dragOffset")
    }

    @Test
    fun `长按排序使用菜单圆角压色保持原始尺寸并支持取消`() {
        assertSourceContains(reorder, "performHapticFeedback(HapticFeedbackType.LongPress)")
        assertSourceContains(reorder, "GlassPopupDefaults.itemPressedColor()")
        assertSourceContains(reorder, "GlassPopupDefaults.shape(GlassPopupDefaults.ItemPressRadius)")
        assertSourceLacks(reorder, "scaleX =")
        assertSourceLacks(reorder, "scaleY =")
        assertSourceLacks(reorder, "shadowElevation")
        assertSourceContains(reorder, "onSizeChanged")
        assertSourceContains(reorder, "dragTargetIndex")
        assertSourceContains(previews, "displaceNeighbors = settingsModel.homeMenuStyle == HomeMenuStyle.LIST")
        assertSourceContains(reorder, "onDragCancel")
        assertSourceContains(reorder, "draggingIndex = -1")
    }

    @Test
    fun `排序与删除直接位于已启用区`() {
        assertSourceContains(editor, "enabledContent()")
        assertSourceLacks(editor, "item(key = \"editor.preview\")")
        assertSourceLacks(editor, "EnabledReorderList(")
        assertSourceContains(previews, "itemModifier = itemModifier")
        assertSourceContains(previews, "itemOverlay =")
        assertSourceContains(previews, "canRemove && id != pinnedId")
        assertSourceContains(previews, "onClick = { onRemove(id) }")
    }

    @Test
    fun `提示句在已启用编辑区之前`() {
        val hint = editor.indexOf("item(key = \"editor.hint\")")
        val title = editor.indexOf("item(key = \"editor.enabled.title\")")
        assertTrue("提示句未找到", hint >= 0)
        assertTrue("已启用标题未找到", title >= 0)
        assertTrue(hint < title)
    }

    @Test
    fun `底栏固定在页面底部并直接点击移除`() {
        val dockEditor = editor.substringBefore("fun HomeMenuEditorScreen(")
        assertSourceContains(dockEditor, "floatingEnabled = true")
        val footer = editor.substringAfter("bottomBar = {").substringBefore("QingyuPageList(")
        assertSourceContains(footer, "if (floatingEnabled)")
        assertSourceContains(footer, "enabledContent()")
        val list = editor.substringAfter("QingyuPageList(")
        assertSourceContains(list, "if (!floatingEnabled)")
        val dockPreview = previews.substringAfter("internal fun GlassDockEditorPreview(")
            .substringBefore("private fun rememberEditorItemModifier(")
        assertSourceContains(dockPreview, "onSelect = onRemove")
        assertSourceContains(dockPreview, "backdrop = LocalQingyuPageBackdrop.current")
        assertSourceContains(dockPreview, "overWallpaper = false")
        assertSourceLacks(dockPreview, "EditorRemoveButton(")
        assertSourceLacks(dockPreview, "EditorPreviewSurface(")
    }

    @Test
    fun `底栏编辑时不用首页的滑动选择手势`() {
        val dock = readKotlinSourceNormalized(
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/shell/GlassDockNavigationBar.kt",
        )
        assertSourceContains(dock, "val editing = itemModifier != null")
        assertSourceContains(dock, "val hasSelection = !editing && selectedIndex in items.indices")
        assertSourceContains(dock, "isBlurActive && !editing")
        assertSourceContains(dock, "when (editing)")
        assertSourceContains(dock, "false -> dampedDrag.modifier")
        assertSourceContains(dock, "if (editorControls) itemOverlay?.invoke(this, index)")
        val activation = dock.substringAfter("fun activateTab(index: Int) {")
            .substringBefore("if (!isTabUpdated(index))")
        assertSourceContains(activation, "if (editing)")
        assertSourceContains(activation, "onSelectUpdated(index)")
        assertSourceContains(dock, "when (editing && editorControls)")
        assertSourceContains(dock, "true -> IconButton(")
        val host = readKotlinSourceNormalized(
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/shell/HomeGlassDock.kt",
        )
        assertSourceContains(host, "if (itemModifier != null) return@remember settingsModel.glassDockActions")
    }
}
