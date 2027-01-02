package com.mutx163.qingyu.pages.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.app.HomeMenuStyle
import com.mutx163.qingyu.app.HomeNavigationForm
import com.mutx163.qingyu.app.TimetableHomeViewMode
import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.app.rememberHomeBackdropChrome
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuSectionGap
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.pages.shell.HomeDockNavModel
import com.mutx163.qingyu.pages.shell.HomeGlassDock
import com.mutx163.qingyu.pages.shell.HomeNavIcons
import com.mutx163.qingyu.pages.shellTimetableMenuSupported
import com.mutx163.qingyu.pages.homeTopMenuItems
import com.mutx163.qingyu.pages.timetable.TimetableMenuGrid
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.glassSurface
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Sort
import top.yukonga.miuix.kmp.symbol.toImageVector
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 引导选择器显示真实菜单；预览外层负责拦截操作。 */
@Composable
internal fun AppearanceMenuSample(settingsModel: TimetableSettingsModel, grid: Boolean) {
    val entries = remember(settingsModel.homeGridMenuActions) { homeTopMenuItems(settingsModel) }
    val chrome = rememberHomeBackdropChrome(settingsModel)
    val backdrop = rememberLayerBackdrop()
    val glassAvailable = isRuntimeShaderSupported()
    val shape = GlassPopupDefaults.shape()
    val visuals = GlassPopupDefaults.visuals()
    val surface = glassSurface(backdrop.takeIf { glassAvailable }, visuals)(shape)
    Box(Modifier.fillMaxWidth()) {
        Box(
            Modifier.matchParentSize().background(MiuixTheme.colorScheme.background)
                .then(if (glassAvailable) Modifier.layerBackdrop(backdrop) else Modifier),
        ) { chrome.backdrop?.invoke(this) }
        if (grid) {
            TimetableMenuGrid(entries = entries.take(8), accent = MiuixTheme.colorScheme.primary, onSelect = {})
        }
        if (!grid) {
            Column(
                Modifier.align(Alignment.TopCenter).widthIn(
                    min = GlassPopupDefaults.MinWidth, max = GlassPopupDefaults.MaxWidth,
                ).width(IntrinsicSize.Max).then(surface)
                    .padding(vertical = GlassPopupDefaults.ContentPaddingVertical),
            ) {
                entries.forEach { item ->
                    GlassPopupItem(text = item.label, showArrow = item.children.isNotEmpty(), onClick = {})
                }
            }
        }
    }
}

@Composable
internal fun HomeMenuEditorPreview(
    settingsModel: TimetableSettingsModel,
    onRemove: (String) -> Unit,
    onMove: (Int, Int) -> Unit,
) {
    val ids = settingsModel.homeGridMenuActions
    val entries = ids.map { HomeNavIcons.menuItem(it) }
    val itemModifier = rememberEditorItemModifier(
        ids, onMove, displaceNeighbors = settingsModel.homeMenuStyle == HomeMenuStyle.LIST,
    )
    if (settingsModel.homeMenuStyle == HomeMenuStyle.GRID) {
        QingyuCard(
            modifier = Modifier.fillMaxWidth().padding(bottom = QingyuSectionGap),
            insideMargin = PaddingValues(4.dp),
        ) {
            TimetableMenuGrid(
                entries = entries,
                accent = MiuixTheme.colorScheme.primary,
                onSelect = {},
                itemModifier = itemModifier,
                itemOverlay = { index ->
                    EditorDragHandle(modifier = Modifier.align(Alignment.TopStart).padding(8.dp))
                    EditorRemoveButton(
                        id = ids[index],
                        canRemove = ids.size > 1,
                        pinnedId = SettingsHomeMenuEditorPage.PINNED_ACTION_ID,
                        onRemove = onRemove,
                        modifier = Modifier.align(Alignment.TopEnd),
                    )
                },
            )
        }
        return
    }
    val chrome = rememberHomeBackdropChrome(settingsModel)
    val backdrop = rememberLayerBackdrop()
    val glassAvailable = isRuntimeShaderSupported()
    val shape = GlassPopupDefaults.shape()
    val visuals = GlassPopupDefaults.visuals()
    val surface = glassSurface(backdrop.takeIf { glassAvailable }, visuals)(shape)
    Box(
        modifier = Modifier.fillMaxWidth().padding(bottom = QingyuSectionGap),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = GlassPopupDefaults.MinWidth, max = GlassPopupDefaults.MaxWidth)
                .width(IntrinsicSize.Max),
        ) {
            Box(
                modifier = Modifier.matchParentSize()
                    .clip(shape)
                    .background(chrome.pageColorArgb?.let { Color(it) } ?: MiuixTheme.colorScheme.background)
                    .then(
                        when (glassAvailable) {
                            true -> Modifier.layerBackdrop(backdrop)
                            false -> Modifier
                        },
                    ),
            ) {
                chrome.backdrop?.invoke(this)
            }
            Column(
                modifier = Modifier.fillMaxWidth()
                    .then(surface)
                    .padding(vertical = GlassPopupDefaults.ContentPaddingVertical),
            ) {
                entries.forEachIndexed { index, item ->
                    Row(
                        modifier = Modifier.fillMaxWidth().then(itemModifier(index)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        EditorDragHandle(modifier = Modifier.padding(start = 8.dp))
                        GlassPopupItem(
                            text = item.label,
                            showArrow = item.children.isNotEmpty(),
                            onClick = {},
                            modifier = Modifier.weight(1f),
                        )
                        EditorRemoveButton(
                            id = item.id,
                            canRemove = ids.size > 1,
                            pinnedId = SettingsHomeMenuEditorPage.PINNED_ACTION_ID,
                            onRemove = onRemove,
                            modifier = Modifier.padding(end = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun GlassDockEditorPreview(
    settingsModel: TimetableSettingsModel,
    timetableSettings: TimetableSettings,
    onRemove: (String) -> Unit,
    onMove: (Int, Int) -> Unit,
) {
    val previewModel = settingsModel.copy(homeNavigationForm = HomeNavigationForm.GLASS_DOCK)
    val ids = settingsModel.glassDockActions
    val itemModifier = rememberEditorItemModifier(
        ids, onMove, horizontal = true, displaceNeighbors = true,
    )
    val selectedId = when (settingsModel.timetableHomeViewMode) {
        TimetableHomeViewMode.WEEK -> HomeDockNavModel.ACTION_WEEK
        TimetableHomeViewMode.DAY -> HomeDockNavModel.ACTION_DAY
        TimetableHomeViewMode.MONTH -> "monthView"
    }
    HomeGlassDock(
        settingsModel = previewModel,
        selectedId = selectedId,
        isNavigable = ::shellTimetableMenuSupported,
        onSelect = onRemove,
        onRoundButton = {},
        backdrop = LocalQingyuPageBackdrop.current,
        overWallpaper = false,
        semesterStartDate = timetableSettings.semesterStartDate?.toLocalDate(),
        semesterWeekCount = timetableSettings.semesterWeekCount,
        itemModifier = itemModifier,
    )
}

/** 菜单沿用上下排序，悬浮底栏按实际按钮宽度左右排序。 */
@Composable
private fun rememberEditorItemModifier(
    ids: List<String>,
    onMove: (Int, Int) -> Unit,
    horizontal: Boolean = false,
    displaceNeighbors: Boolean = false,
): (Int) -> Modifier {
    val initialPitchPx = with(LocalDensity.current) { 64.dp.toPx() }
    val hapticFeedback = LocalHapticFeedback.current
    val layoutDirection = LocalLayoutDirection.current
    val currentOnMove by rememberUpdatedState(onMove)
    val itemPitches = remember(ids, initialPitchPx) { FloatArray(ids.size) { initialPitchPx } }
    val dragColor = GlassPopupDefaults.itemPressedColor()
    val dragShape = GlassPopupDefaults.shape(GlassPopupDefaults.ItemPressRadius)
    var draggingIndex by remember(ids) { mutableStateOf(-1) }
    var dragOffset by remember(ids) { mutableStateOf(0f) }
    return { index ->
        Modifier
            .zIndex(
                when (index == draggingIndex) {
                    true -> 1f
                    false -> 0f
                },
            )
            .onSizeChanged {
                itemPitches[index] = when (horizontal) {
                    true -> it.width.toFloat()
                    false -> it.height.toFloat()
                }
            }
            .background(
                color = when (index == draggingIndex) {
                    true -> dragColor
                    false -> Color.Transparent
                },
                shape = dragShape,
            )
            .pointerInput(index, ids, horizontal, layoutDirection) {
                var acc = 0f
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        acc = 0f
                        draggingIndex = index
                        dragOffset = 0f
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        acc += if (horizontal) amount.x else amount.y
                        dragOffset = acc
                    },
                    onDragEnd = {
                        val pitchPx = itemPitches[index]
                        val pitch = if (horizontal) size.width.toFloat() else pitchPx
                        val direction = if (horizontal && layoutDirection == LayoutDirection.Rtl) -1 else 1
                        val to = (index + (acc / pitch).roundToInt() * direction).coerceIn(0, ids.lastIndex)
                        draggingIndex = -1
                        dragOffset = 0f
                        if (to != index) currentOnMove(index, to)
                    },
                    onDragCancel = {
                        draggingIndex = -1
                        dragOffset = 0f
                    },
                )
            }
            .graphicsLayer {
                translationX = 0f
                translationY = 0f
                if (draggingIndex < 0) return@graphicsLayer
                if (draggingIndex == index) {
                    translationX = if (horizontal) dragOffset else 0f
                    translationY = if (horizontal) 0f else dragOffset
                    return@graphicsLayer
                }
                if (!displaceNeighbors) return@graphicsLayer
                val pitch = itemPitches[draggingIndex]
                val direction = when (horizontal && layoutDirection == LayoutDirection.Rtl) {
                    true -> -1
                    false -> 1
                }
                val dragTargetIndex = (draggingIndex + (dragOffset / pitch).roundToInt() * direction)
                    .coerceIn(0, ids.lastIndex)
                if (dragTargetIndex > draggingIndex && index in draggingIndex + 1..dragTargetIndex) {
                    when (horizontal) {
                        true -> translationX = -pitch * direction
                        false -> translationY = -pitch
                    }
                    return@graphicsLayer
                }
                if (dragTargetIndex < draggingIndex && index in dragTargetIndex until draggingIndex) {
                    when (horizontal) {
                        true -> translationX = pitch * direction
                        false -> translationY = pitch
                    }
                }
            }
    }
}

@Composable
private fun EditorDragHandle(modifier: Modifier = Modifier) {
    Icon(
        imageVector = MiuixIcons.Symbol.Sort.toImageVector(),
        contentDescription = null,
        tint = MiuixTheme.colorScheme.onSurfaceContainerVariant,
        modifier = modifier.size(20.dp),
    )
}

@Composable
private fun EditorRemoveButton(
    id: String,
    canRemove: Boolean,
    pinnedId: String?,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val enabled = canRemove && id != pinnedId
    IconButton(
        onClick = { onRemove(id) },
        enabled = enabled,
        modifier = modifier.size(36.dp),
    ) {
        Icon(
            imageVector = MiuixIcons.Symbol.Delete.toImageVector(),
            contentDescription = when (id == pinnedId) {
                true -> SettingsStringsExt2.homeGridEditorPinnedTooltip.text
                false -> SettingsStringsExt2.homeGridEditorRemoveTooltip.text
            },
            tint = when (enabled) {
                true -> MiuixTheme.colorScheme.error
                false -> MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.4f)
            },
            modifier = Modifier.size(18.dp),
        )
    }
}
