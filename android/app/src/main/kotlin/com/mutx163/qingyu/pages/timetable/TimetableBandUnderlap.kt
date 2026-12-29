package com.mutx163.qingyu.pages.timetable

import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 周网格「钻进顶栏玻璃带底下」的两件几何夹具（2026-11-08）。
 *
 * ## 为什么需要它
 *
 * 2026-11-08 之前，星期栏那条带和下面的网格是**上下两块**：带子在 `Column` 上半段，
 * 网格装在 `weight(1f)` 的盒子里。网格视口的上边界就是带子的下边界，滚动容器把内容
 * 裁在那条线上 —— 课卡滑到星期栏下沿就被硬切掉，从来没有一帧画进带子区域，
 * 于是「滑进去被玻璃糊住」这件事根本不可能发生（连带折射也谈不上）。
 *
 * 现在的做法：
 *
 * 1. [bandUnderlap] 让网格**多量出带子那一截高度**、并向上平移同样的量 ——
 *    自己报给父布局的尺寸不变（`weight(1f)` 的视口不动，日/月视图叠加层几何不动），
 *    但网格内容从屏幕 y = 0 开始画，于是能滑进带子底下；
 * 2. 网格滚动内容顶部补一个等高 `Spacer`（`underlapHeightDp`），第 1 节仍然停在
 *    带子下沿 —— 观感与改前一致，只是「滑上去以后」不再被硬切；
 * 3. 带子按 `zIndex` 画在网格**之后**，玻璃盖住钻进去的那部分；
 * 4. 玻璃带第二遍采样「课卡录像层」，只录带子那一条
 *    （[timetableBandStripPx]），不整屏离屏重画。
 *
 * ## 录制条带为什么比带子高一点
 *
 * 玻璃采样不是只在带盒内取样：`blur` 的高斯核和 `lens` 的折射位移都会朝形状外多读
 * 一圈（miuix 内部叫 `padding`，等于模糊半径 / 折射位移）。条带正好卡在带子高度时，
 * 带子下沿那一圈会采到空像素，读成一条发黑的边。多录 [TIMETABLE_BAND_STRIP_MARGIN_DP]
 * 就是给这圈采样留料。
 */
const val TIMETABLE_BAND_STRIP_MARGIN_DP = 24f

/**
 * 计算「课卡录像层」要录多高（px）。
 *
 * @param bandHeightPx 玻璃带自身高度（px，含状态栏留白 / 标题行 / 星期栏）。
 * @param marginPx 下沿余量（px，见 [TIMETABLE_BAND_STRIP_MARGIN_DP]）。
 * @param contentHeightPx 录制节点自身高度（px）——条带不许超出它，否则录不到。
 * @return 要录的高度（px）；带子还没量出来（0）时返回 0 = 这一帧不录。
 */
fun timetableBandStripPx(
    bandHeightPx: Int,
    marginPx: Int,
    contentHeightPx: Int,
): Int {
    if (bandHeightPx <= 0) return 0
    val wanted = bandHeightPx.toLong() + marginPx.coerceAtLeast(0).toLong()
    return wanted.coerceAtMost(contentHeightPx.coerceAtLeast(0).toLong()).toInt()
}

/**
 * 日视图展开面板高度的纯函数（px），**日页下穿**用。
 *
 * - `totalHeightPx` = 可视内容高 + 下穿带高；
 * - `underlapPx` = 下穿带高（面板顶部伸进顶栏的那一截）；
 * - `progress` = 缓动后的展开进度。
 *
 * 高度 = (总高 − 下穿) × max(0.04, 进度) + 下穿。
 *
 * 这样面板下沿 = 内容区顶 + 内容高 × 进度，与未下穿时**逐像素一致**；多出来的下穿只在
 * 顶部带子里，被玻璃盖住。若不减掉下穿再乘进度，日页会先空一截再长出来。
 */
fun dayPanelHeightPx(
    totalHeightPx: Float,
    underlapPx: Float,
    progress: Float,
): Int {
    val total = totalHeightPx.coerceAtLeast(0f)
    val overlap = underlapPx.coerceIn(0f, total)
    val content = total - overlap
    return (content * max(0.04f, progress) + overlap)
        .roundToInt()
        .coerceIn(0, total.roundToInt())
}
