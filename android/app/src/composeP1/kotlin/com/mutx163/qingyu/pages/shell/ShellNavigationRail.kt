package com.mutx163.qingyu.pages.shell

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.mutx163.qingyu.app.TimetableSettingsModel
import java.time.LocalDate
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassNavigationRail
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationRailState

/** rc08 AppContent 的悬浮侧栏接线，条目、日期图标、动作与底栏同源。 */
@Composable
fun ShellNavigationRail(
    settingsModel: TimetableSettingsModel,
    selectedId: String?,
    isNavigable: (String) -> Boolean,
    onSelect: (String) -> Unit,
    onRoundButton: () -> Unit,
    state: GlassNavigationRailState,
    backdrop: Backdrop?,
    semesterStartDate: LocalDate? = null,
    semesterWeekCount: Int = 0,
    modifier: Modifier = Modifier,
) {
    val dockIds = remember(settingsModel, isNavigable) {
        HomeDockNavModel.resolveDockIds(settingsModel.glassDockActions, isNavigable)
    }
    val today = rememberDockToday()
    val items = remember(dockIds, today, semesterStartDate, semesterWeekCount) {
        HomeNavIcons.dockItems(dockIds, today, semesterStartDate, semesterWeekCount).map { item ->
            GlassNavigationItem(icon = item.icon, label = item.label)
        }
    }
    val roundActionId = HomeDockNavModel.roundButtonAction(settingsModel.glassDockButtonEntryId)
    // 官方玻璃侧栏没有 header 槽；动作放进同一胶囊，折叠后仍可使用。
    val navigationItems = if (settingsModel.glassDockShowAddButton) {
        items + GlassNavigationItem(
            icon = glassDockRoundButtonIcon(settingsModel.glassDockButtonIconName, roundActionId),
            label = HomeNavIcons.labelOf(roundActionId),
        )
    } else items
    GlassNavigationRail(
        items = navigationItems,
        selectedIndex = HomeDockNavModel.selectedIndex(dockIds, selectedId),
        onSelect = { index ->
            if (index == dockIds.size) onRoundButton()
            if (index < dockIds.size) onSelect(dockIds[index])
        },
        backdrop = backdrop,
        modifier = modifier,
        state = state,
    )
}

/** 随官方 morph 腾出面板或顶端胶囊的位置；系统安全区仍由页面与 Rail 各自消费一次。 */
@Composable
internal fun Modifier.shellRailContentInsets(state: GlassNavigationRailState, visible: Boolean): Modifier {
    val density = LocalDensity.current
    val safeTop = with(density) {
        WindowInsets.systemBars.union(WindowInsets.captionBar).union(WindowInsets.displayCutout).getTop(density).toDp()
    }
    val capsuleInset = (GlassNavigationRailDefaults.MinTopInset - safeTop).coerceAtLeast(0.dp) +
        GlassNavigationRailDefaults.CollapsedTop + GlassNavigationRailDefaults.CollapsedHeight + 4.dp
    return layout { measurable, constraints ->
        val start = if (visible) {
            ((GlassNavigationRailDefaults.Margin + GlassNavigationRailDefaults.ExpandedWidth) * state.progress).roundToPx()
        } else 0
        val top = if (visible) (capsuleInset * (1f - state.progress)).roundToPx() else 0
        val placeable = measurable.measure(constraints.offset(horizontal = -start, vertical = -top))
        layout(placeable.width + start, placeable.height + top) { placeable.placeRelative(start, top) }
    }
}
