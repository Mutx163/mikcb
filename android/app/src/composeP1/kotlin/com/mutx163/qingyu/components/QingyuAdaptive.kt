package com.mutx163.qingyu.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.core.QingyuAdaptiveRules
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults

/**
 * 页面骨架消费的宽屏自适应取值，由 [rememberQingyuWindowAdaptive] 按**窗口宽度**算出。
 *
 * @param isWideScreen 宽屏档（≥840dp，或 ≥600dp 且横扁）：可折叠大标题收成单行小标题。
 * @param maxContentWidth 内容列上限；null = 紧凑档保持通栏（现状），非 null = 限宽居中。
 */
data class QingyuWindowAdaptive(
    val isWideScreen: Boolean,
    val maxContentWidth: Dp?,
    val widthDp: Float,
    val heightDp: Float,
)

@Composable
fun settingsPaneWidth(): Dp? {
    val area = rememberQingyuWindowAdaptive()
    return QingyuAdaptiveRules.settingsPaneWidthDp(area.widthDp, area.heightDp, LocalDensity.current.fontScale)?.dp
}

/** 按导航栏旁实际分配的空间判断页面布局。独立预览没有宿主注入时用窗口尺寸。 */
val QingyuLocalWindowAdaptive = staticCompositionLocalOf<QingyuWindowAdaptive?> { null }

/**
 * 读当前窗口的宽屏自适应取值：壳层注入优先；未注入时按 [LocalWindowInfo] 的容器尺寸
 * 自算（与 demo `AdaptiveUtils.kt:12-21` 同一读法，拿的是真实窗口而非设备型号）。
 */
@Composable
fun rememberQingyuWindowAdaptive(): QingyuWindowAdaptive {
    val injected = QingyuLocalWindowAdaptive.current
    if (injected != null) return injected
    val density = LocalDensity.current
    val containerSize = LocalWindowInfo.current.containerSize
    return remember(containerSize, density) {
        val widthDp = with(density) { containerSize.width.toDp().value }
        val heightDp = with(density) { containerSize.height.toDp().value }
        qingyuAdaptiveFor(widthDp, heightDp)
    }
}

/** 由一组 dp 尺寸换算页面自适应取值（限宽列 = 640dp 或不限）。 */
internal fun qingyuAdaptiveFor(widthDp: Float, heightDp: Float): QingyuWindowAdaptive =
    QingyuWindowAdaptive(
        widthDp = widthDp,
        heightDp = heightDp,
        isWideScreen = QingyuAdaptiveRules.isWideScreen(widthDp, heightDp),
        maxContentWidth = if (QingyuAdaptiveRules.shouldLimitContentWidth(widthDp)) {
            QingyuAdaptiveRules.DEFAULT_MAX_CONTENT_WIDTH_DP.dp
        } else {
            null
        },
    )

/** 窗口决定侧栏的显隐和默认展开状态，用户仍能手动开合。 */
class QingyuShellRailAdaptive(
    val railVisible: Boolean,
    val railExpanded: Boolean,
)

@Composable
fun rememberQingyuShellRailAdaptive(railEnabled: Boolean = true): QingyuShellRailAdaptive {
    val density = LocalDensity.current
    val containerSize = LocalWindowInfo.current.containerSize
    return remember(containerSize, density, railEnabled) {
        val widthDp = with(density) { containerSize.width.toDp().value }
        val heightDp = with(density) { containerSize.height.toDp().value }
        val railVisible = railEnabled && QingyuAdaptiveRules.isWideScreen(widthDp, heightDp)
        QingyuShellRailAdaptive(
            railVisible = railVisible,
            railExpanded = railVisible && QingyuAdaptiveRules.shouldExpandNavigationRail(
                widthDp = widthDp,
                railWidthDp = (GlassNavigationRailDefaults.Margin + GlassNavigationRailDefaults.ExpandedWidth).value,
                fontScale = density.fontScale,
            ),
        )
    }
}

/**
 * 弹层正文的限高（`heightIn(max = …)` 用）：高窗口 = 屏高 × [fraction]，
 * 矮窗口（横屏 / 分屏 / 自由窗口）自动放宽。
 *
 * 为什么收成一处：全仓原本 16 个调用点各自写 `screenHeightDp * 比例`，矮窗下同一个
 * 问题要改 16 遍，且新页面很容易漏。判据本体在 [QingyuAdaptiveRules.sheetMaxHeightDp]
 * （纯 Kotlin，L0 可测）；本函数只做 Compose 接线，读数仍是 `screenHeightDp`
 * ——与改造前完全同源，所以高窗口（手机竖屏 / 平板竖屏）逐像素不变。
 */
@Composable
fun rememberSheetMaxHeight(fraction: Float): Dp {
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    return remember(screenHeightDp, fraction) {
        QingyuAdaptiveRules.sheetMaxHeightDp(screenHeightDp.toFloat(), fraction).dp
    }
}

/**
 * 写死 dp 上限的弹层用：矮窗口下夹到「屏高 − 180dp」，高窗口原样返回 [desired]。
 *
 * 与 [rememberSheetMaxHeight] 同一套账；区别是调用方本来就有个固定上限（380 / 420dp）。
 */
@Composable
fun rememberCappedSheetHeight(desired: Dp): Dp {
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    return remember(screenHeightDp, desired) {
        QingyuAdaptiveRules.cappedSheetHeightDp(screenHeightDp.toFloat(), desired.value).dp
    }
}
