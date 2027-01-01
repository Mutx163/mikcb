package com.mutx163.qingyu.pages.import.warehouse

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

@Composable
internal fun WarehouseImportBranch(
    state: WarehouseShellState,
    prefs: WarehouseImportPrefs,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit,
    fetch: WarehouseFetch,
) {
    // 先看**交接件**、再判本条目的 `state`：
    // 上面两个 id 共用本函数，而壳给**每个路由条目独立**的 WarehouseShellState。
    // 从选校页推过来时新条目 state.school 必为 null，只看 state 就会把选校页再画一遍
    // ——用户得把同一所学校点两遍（2026-11-05 用户实报）。
    // 判断锁在条目首次组合：交接件是一次性的，里面的适配器宿主 take() 之后 peek 就空了，
    // 而那之后 state.school 才由宿主补写；按实时值判会闪回一次选校页。
    val selectedSchool = remember(state) {
        state.school ?: WarehouseImportHandoff.peek()?.school
    }
    if (selectedSchool == null) {
        WarehouseImportPickerHost(
            state = state,
            prefs = prefs,
            onBack = onBack,
            onOpenPage = onOpenPage,
            fetch = fetch,
        )
    } else {
        WarehouseSchoolAdaptersHost(
            state = state,
            onBack = onBack,
            onOpenPage = onOpenPage,
            fetch = fetch,
        )
    }
}
