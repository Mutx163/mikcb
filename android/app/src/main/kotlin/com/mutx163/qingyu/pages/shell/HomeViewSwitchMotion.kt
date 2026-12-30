package com.mutx163.qingyu.pages.shell

import com.mutx163.qingyu.app.TimetableHomeViewMode

/**
 * 首页三档（周 / 日 / 月）页内切换的**方向与几何判据**。
 *
 * ## 历史与现状（2026-12-30 收敛）
 *
 * 早期 `dayExpand` 与 `monthExpand` 是两套独立进度，三档被隐式排成 `日 | 周 | 月`，
 * 导致 `日 ↔ 月` 两个进度同时播时会露出中间的淡出周网格，只能用 `directAcrossWeek`
 * 强制收成 0ms 直切（用户反馈「月视图闪动、动画不连贯」）。
 *
 * 现在 `TimetableWeekPage` 已改成单状态机（`fromMode → toMode` + 单个 `Animatable`）：
 * 任意两档切换都只挂载起点与终点两层，**不会再路过周视图**，因此不再需要强制直切。
 * 横滑方向改按用户底栏实际排列计算，与外层 `HorizontalPager` 方向规则完全一致。
 */
object HomeViewSwitchMotion {

    /** 任一档不在底栏排列里时的兜底逻辑顺序：`日 | 周 | 月`。 */
    private val DEFAULT_ORDER: List<TimetableHomeViewMode> = listOf(
        TimetableHomeViewMode.DAY,
        TimetableHomeViewMode.WEEK,
        TimetableHomeViewMode.MONTH,
    )

    /** 视图档对应的底栏条目 id。 */
    fun itemIdOf(mode: TimetableHomeViewMode): String = when (mode) {
        TimetableHomeViewMode.DAY -> HomeDockNavModel.ACTION_DAY
        TimetableHomeViewMode.WEEK -> HomeDockNavModel.ACTION_WEEK
        TimetableHomeViewMode.MONTH -> "monthView"
    }

    /**
     * 计算页内横向切换方向：
     * - `+1`：目标在右侧（新层从右滑入 `+W → 0`，旧层向左退 `0 → -W`）；
     * - `-1`：目标在左侧（新层从左滑入 `-W → 0`，旧层向右退 `0 → +W`）；
     * - `0`：同档无位移。
     *
     * 优先取用户底栏排列 [dockIds] 的真实先后关系；任一档不在底栏时回退 [DEFAULT_ORDER]。
     */
    fun slideDirection(
        from: TimetableHomeViewMode,
        to: TimetableHomeViewMode,
        dockIds: List<String>,
    ): Int {
        if (from == to) return 0
        val fromDock = dockIds.indexOf(itemIdOf(from))
        val toDock = dockIds.indexOf(itemIdOf(to))
        if (fromDock >= 0 && toDock >= 0 && fromDock != toDock) {
            return if (toDock > fromDock) 1 else -1
        }
        val fromDefault = DEFAULT_ORDER.indexOf(from)
        val toDefault = DEFAULT_ORDER.indexOf(to)
        return if (toDefault > fromDefault) 1 else -1
    }

    /**
     * 这一对切换是否必须走横滑：涉及月视图的切换一律横滑（月视图没有日视图的顶部展开几何）；
     * 其余（周 ↔ 日）尊重调用方指定的 [requestedHorizontal]（底栏两格互点横滑，点星期栏上下翻）。
     */
    fun useHorizontalSlide(
        from: TimetableHomeViewMode,
        to: TimetableHomeViewMode,
        requestedHorizontal: Boolean,
    ): Boolean = requestedHorizontal ||
        from == TimetableHomeViewMode.MONTH ||
        to == TimetableHomeViewMode.MONTH
}
