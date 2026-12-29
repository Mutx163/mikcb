package com.mutx163.qingyu.pages.timetable

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints

/**
 * 让内容「向上顶进带子底下」：多量 [overlapPx] 的高度、并向上平移同样的量。
 *
 * 关键约束（别改成 `offset`）：
 *
 * - **上报尺寸不变**：父布局（`weight(1f)` 的视口）看到的仍是原高度，所以下面的
 *   日视图 / 月视图叠加层、滚动余量、`weekSectionHeight` 的可用高度都不受牵连；
 *   `offset` 不改测量结果，会留下一条同高的空隙，所以不用它。
 * - **必须挂在 `matchParentSize()` 的盒子上**：这个修饰符只吃 `overlapPx`，
 *   尺寸来自布局约束（`min == max`）。节点上报 `constraints.maxWidth × maxHeight`，
 *   与 `matchParentSize` 写入的 `Alignment.Center` 对齐算出的偏移恒为 `(0, 0)`。
 * - `overlapPx` 每次测量重新读：带子高度是 `onSizeChanged` 回填的状态，首帧为 0
 *   （这一帧不下穿），下一帧测量就带上真值。
 */
internal fun Modifier.bandUnderlap(overlapPx: () -> Int): Modifier = layout { measurable, constraints ->
    val overlap = if (constraints.hasBoundedHeight) {
        overlapPx().coerceIn(0, constraints.maxHeight)
    } else {
        0
    }
    if (overlap <= 0 || !constraints.hasBoundedWidth) {
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    } else {
        val placeable = measurable.measure(
            Constraints.fixed(
                width = constraints.maxWidth,
                height = constraints.maxHeight + overlap,
            ),
        )
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.place(0, -overlap)
        }
    }
}
