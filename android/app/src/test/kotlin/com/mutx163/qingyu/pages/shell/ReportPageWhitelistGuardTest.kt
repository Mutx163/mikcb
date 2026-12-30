package com.mutx163.qingyu.pages.shell

import com.mutx163.qingyu.infra.ReportActionTrail
import com.mutx163.qingyu.testutil.readSourceNormalized
import com.mutx163.qingyu.testutil.stripKotlinComments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 问题报告页面白名单守卫：壳目录里的每一条路由都必须能被轨迹记录认出，
 * 且壳 `visiblePage` 映射的底栏条目必须映射到路由 id 而不是底栏条目名（`week` 等）。
 */
class ReportPageWhitelistGuardTest {
    @Test
    fun `壳目录全部路由都在问题报告白名单内`() {
        val missing = ShellPageCatalog.batches.flatMap { it.pages }
            .filter { it.kind != ShellPageDataKind.ALWAYS_VISIBLE }
            .map { it.id }
            .filter { ReportActionTrail.safePageId(it) == "unknown_page" }
        assertEquals(emptyList<String>(), missing)
        assertEquals("c1.week", ReportActionTrail.safePageId("c1.week"))
    }

    @Test
    fun `壳visiblePage把底栏条目名映射成页面路由`() {
        val source = stripKotlinComments(readSourceNormalized("android/app/src/main/kotlin/com/mutx163/qingyu/pages/PagesShellActivity.kt"))
        assertTrue("缺少 ROOT_WEEK 分支", source.contains("ROOT_WEEK -> when (wiring.homeViewMode)"))
        assertTrue("首页高亮/更新弹窗仍把路由名与底栏条目名比较", !source.contains("pagerState.currentPage) == ROOT_WEEK_PAGE_ID"))
        assertTrue("根页映射缺 rootPageIdFor(root.orEmpty())", source.contains("else -> rootPageIdFor(root.orEmpty())"))
    }
}
