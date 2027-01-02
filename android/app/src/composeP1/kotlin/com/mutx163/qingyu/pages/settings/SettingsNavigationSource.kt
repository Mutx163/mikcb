package com.mutx163.qingyu.pages.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.pages.BackAnimationMode
import com.mutx163.qingyu.pages.LocalShellNavigation
import com.mutx163.qingyu.pages.shellPageIdForRoute
import com.mutx163.qingyu.pages.shell.HomeDockNavModel
import kotlinx.coroutines.flow.first
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal class SettingsNavigationSource(val modifier: Modifier, val onClick: (() -> Unit)?)

/** rc08 SettingsPage 的来源绑定；保留原宿主导航回调及每次推页的新 token。 */
@Composable
internal fun rememberSettingsNavigationSource(
    row: SettingsRow,
    click: (() -> Unit)?,
    cornerRadius: Dp = 0.dp,
): SettingsNavigationSource {
    val navigation = LocalShellNavigation.current
    val target = row.actionTarget?.let(::shellPageIdForRoute)
    if (navigation == null || target == null || click == null || !row.enabled ||
        row.action !in setOf(SettingsAction.NAVIGATE, SettingsAction.MATERIAL_PANEL) ||
        HomeDockNavModel.zoomsFromHome(target) ||
        navigation.wiring.backAnimationMode != BackAnimationMode.Expansion
    ) return SettingsNavigationSource(Modifier, click)

    val scope = LocalNavTransitionScope.current
    val origin = scope.entryKey ?: return SettingsNavigationSource(Modifier, click)
    val source = remember(navigation, origin, row.id, target) { navigation.sourcePage(origin, row.id, target) }
    val top = navigation.backStack.lastOrNull()
    LaunchedEffect(source.opened, top, source.destination) {
        if (!source.opened || top != origin) return@LaunchedEffect
        snapshotFlow { !scope.isRunning && scope.relativeDepth == 0f }.first { it }
        navigation.renewSourcePage(source)
    }
    return SettingsNavigationSource(
        modifier = Modifier.navTransitionSource(
            route = source.destination,
            cornerRadius = cornerRadius,
            containerColor = MiuixTheme.colorScheme.surfaceContainer,
            sourceKey = source.sourceKey,
        ),
        onClick = {
            if (!source.opened) source.opened = navigation.withSourcePage(source.destination, click)
        },
    )
}
