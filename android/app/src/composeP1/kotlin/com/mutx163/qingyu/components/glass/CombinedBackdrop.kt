package com.mutx163.qingyu.components.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import top.yukonga.miuix.kmp.blur.Backdrop

/**
 * 把两个 [Backdrop] 按顺序叠成一个采样源：先画 [first]，再画 [second]。
 *
 * ## 用途（为什么不能只用一个）
 *
 * 顶栏玻璃带要同时采到两样东西：
 *
 * 1. 壁纸（`first`，全屏不透明，静止时带子下方只有它）；
 * 2. 带子以下的页面内容（`second`，带子自己不在里面）。
 *
 * 只采 ①，带子对内容是「糊空气」，看不出折射；只采 ②，带子静止时那截是透明留白。
 * 叠成**一个** backdrop 之后，玻璃面只需要一次采样，两层之间不会出现接缝。
 *
 * 两层都不含正在画玻璃的那个节点，所以不会出现「读自己正在写的图层」的采样环。
 */
@Stable
class CombinedBackdrop(
    val first: Backdrop,
    val second: Backdrop,
) : Backdrop {

    override val isCoordinatesDependent: Boolean =
        first.isCoordinatesDependent || second.isCoordinatesDependent

    override val offsetResidualX: Float get() = first.offsetResidualX
    override val offsetResidualY: Float get() = first.offsetResidualY

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
        downscaleFactor: Float,
    ) {
        with(first) { drawBackdrop(density, coordinates, layerBlock, downscaleFactor) }
        with(second) { drawBackdrop(density, coordinates, layerBlock, downscaleFactor) }
    }
}

/** 记住一个 [CombinedBackdrop]；两个输入不变时不重建。 */
@Composable
fun rememberCombinedBackdrop(first: Backdrop, second: Backdrop): Backdrop =
    remember(first, second) { CombinedBackdrop(first, second) }
