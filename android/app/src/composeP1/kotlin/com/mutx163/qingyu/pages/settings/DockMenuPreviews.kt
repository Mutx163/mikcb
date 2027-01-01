package com.mutx163.qingyu.pages.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.app.HomeBackdropChrome
import com.mutx163.qingyu.app.HomeMenuStyle
import com.mutx163.qingyu.app.HomeNavigationForm
import com.mutx163.qingyu.app.TimetableHomeViewMode
import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.app.rememberHomeBackdropChrome
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuSectionGap
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.pages.shell.HomeDockNavModel
import com.mutx163.qingyu.pages.shell.HomeGlassDock
import com.mutx163.qingyu.pages.shell.HomeNavIcons
import com.mutx163.qingyu.pages.shellTimetableMenuSupported
import com.mutx163.qingyu.pages.timetable.TimetableMenuGrid
import top.yukonga.miuix.kmp.blur.Backdrop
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

@Composable
internal fun HomeMenuEditorPreview(
    settingsModel: TimetableSettingsModel,
    onRemove: (String) -> Unit,
    onMove: (Int, Int) -> Unit,
) {
    val ids = settingsModel.homeGridMenuActions
    val entries = ids.map { HomeNavIcons.menuItem(it) }
    val itemModifier = rememberEditorItemModifier(ids, onMove)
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
    val itemModifier = rememberEditorItemModifier(ids, onMove)
    val selectedId = when (settingsModel.timetableHomeViewMode) {
        TimetableHomeViewMode.WEEK -> HomeDockNavModel.ACTION_WEEK
        TimetableHomeViewMode.DAY -> HomeDockNavModel.ACTION_DAY
        TimetableHomeViewMode.MONTH -> "monthView"
    }
    EditorPreviewSurface(previewModel, 160.dp) { chrome, backdrop ->
        HomeGlassDock(
            settingsModel = previewModel,
            selectedId = selectedId,
            isNavigable = ::shellTimetableMenuSupported,
            onSelect = {},
            onRoundButton = {},
            backdrop = backdrop,
            wallpaperLuminance = chrome.bands?.dock,
            semesterStartDate = timetableSettings.semesterStartDate?.toLocalDate(),
            semesterWeekCount = timetableSettings.semesterWeekCount,
            modifier = Modifier.align(Alignment.BottomCenter),
            itemModifier = itemModifier,
            itemOverlay = { index ->
                EditorRemoveButton(
                    id = ids[index],
                    canRemove = ids.size > 1,
                    pinnedId = null,
                    onRemove = onRemove,
                    modifier = Modifier.align(Alignment.TopEnd),
                )
            },
        )
    }
}

/** 菜单行、宫格和底栏共用已有的长按后纵向排序口径。 */
@Composable
private fun rememberEditorItemModifier(
    ids: List<String>,
    onMove: (Int, Int) -> Unit,
): (Int) -> Modifier {
    val pitchPx = with(LocalDensity.current) { 64.dp.toPx() }
    val hapticFeedback = LocalHapticFeedback.current
    val currentOnMove by rememberUpdatedState(onMove)
    var draggingIndex by remember(ids) { mutableStateOf(-1) }
    var dragOffsetY by remember(ids) { mutableStateOf(0f) }
    return { index ->
        Modifier
            .zIndex(
                when (index == draggingIndex) {
                    true -> 1f
                    false -> 0f
                },
            )
            .pointerInput(index, ids) {
                var acc = 0f
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        acc = 0f
                        draggingIndex = index
                        dragOffsetY = 0f
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        acc += amount.y
                        dragOffsetY = acc
                    },
                    onDragEnd = {
                        val to = (index + (acc / pitchPx).roundToInt()).coerceIn(0, ids.lastIndex)
                        draggingIndex = -1
                        dragOffsetY = 0f
                        if (to != index) currentOnMove(index, to)
                    },
                    onDragCancel = {
                        draggingIndex = -1
                        dragOffsetY = 0f
                    },
                )
            }
            .graphicsLayer {
                if (draggingIndex == index) {
                    translationY = dragOffsetY
                    scaleX = 1.02f
                    scaleY = 1.02f
                    shadowElevation = 8.dp.toPx()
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

/** 录制实际壁纸，供顶栏按钮或玻璃坞采样。 */
@Composable
private fun EditorPreviewSurface(
    settingsModel: TimetableSettingsModel,
    height: Dp,
    content: @Composable BoxScope.(HomeBackdropChrome, Backdrop?) -> Unit,
) {
    val chrome = rememberHomeBackdropChrome(settingsModel)
    val backdrop = rememberLayerBackdrop()
    val glassAvailable = isRuntimeShaderSupported()
    QingyuCard(modifier = Modifier.fillMaxWidth().padding(bottom = QingyuSectionGap)) {
        Box(
            modifier = Modifier.fillMaxWidth().height(height)
                .background(chrome.pageColorArgb?.let { Color(it) } ?: MiuixTheme.colorScheme.background),
        ) {
            Box(
                modifier = Modifier.matchParentSize().then(
                    when (glassAvailable) {
                        true -> Modifier.layerBackdrop(backdrop)
                        false -> Modifier
                    },
                ),
            ) {
                chrome.backdrop?.invoke(this)
            }
            content(chrome, backdrop.takeIf { glassAvailable })
        }
    }
}
