package com.mutx163.qingyu.pages.timetable

/**
 * 课表页内态切换（`c1.week` 的周 / 日 / 月）的两处时序判据。
 *
 * ## 为什么移除了 `outerPagerScrolling` 跳过（2026-12-30）
 *
 * 早期外层 Pager 是弹簧、页内月视图是 360ms 缓动，加上两套独立 `Animatable`，
 * 曾用 `outerPagerScrolling` 在外层滑行期把页内切换直接收成 `snapTo`。
 * 但 `PagerNavigationSpringSpec` 的末尾收敛尾巴很长，用户从「课程统计 → 日视图」
 * 滑完（视觉上已几乎停稳）立刻再点「月视图」时，`isScrollInProgress` 仍为 `true`，
 * 结果把本来该播的「日 → 月」横滑硬生生砍成闪现。
 *
 * 现在三档已是单状态机且与外层共用同一套弹簧规格，移除该跳过后，
 * 即使外层仍在尾段收敛，页内「日 ↔ 月 / 周」也能保持连续的弹簧横滑。
 */
object MonthSwitchMotion {

    /**
     * 是否**直接落定**（`snapTo`，不播逐帧形变）：
     * 1. 系统开启「减少动画」（`animatorDurationScale <= 0`）；
     * 2. 调用方明确要求不播（例如从「课程统计」等外层页切回课表时先在页内落定目标档，只让外层 Pager 滑入）。
     */
    fun shouldSnap(reducedMotion: Boolean, animate: Boolean): Boolean =
        reducedMotion || !animate

    /**
     * 打开重视图（日 / 月）时是否要**等首组合信号**：仅在「进入目标重视图、还没组好、且有内容可挂」时等。
     *
     * 等待期间起点层仍完整停在 `x = 0`，避免目标层首组合 / 首测量和动画第一帧挤在同一帧。
     * `hasContent == false` 时必须不等，否则永远等不到信号会导致命中层一直吃事件。
     */
    fun needsMountWait(monthMode: Boolean, contentComposed: Boolean, hasContent: Boolean): Boolean =
        monthMode && !contentComposed && hasContent
}
