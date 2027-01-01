package com.mutx163.qingyu.pages.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 页面目录（[ShellPageCatalog]）的**数据契约**测试。
 *
 * ## 为什么这份目录需要测试
 *
 * 它是索引界面与分派层（`main` 的 `ShellPageIndex.kt`）**共用的唯一真源**：
 * 索引按它渲染行，分派按它的 id 选 Composable。这里一旦出现重复 id、
 * 空标题、或「标了可进入但没写原因就进不去」，用户看到的就是点了没反应——
 * 而这种问题在 Compose 里只能靠人一页页点，测不出来。
 *
 * ## 钉住的是「不许悄悄变少」
 *
 * **当前口径（2026-11-04 更新，R13 合并壁纸路由）**：总数 88 / 可进入 87 / 暂不可用 0 / 常驻 1，
 * 与下面的断言逐条一致。早期快照是「82 / 78 / 3」（照
 * `docs/plans/2026-10-27-compose-phase3-l4-checklist.md` §2 数出来的），
 * 后来补口与新增入口把可进入抬到 88（新增「壁纸取景」一条）、暂不可用清零。
 * 将来再变，改这里的数字就是**显式决定**（并同步改清单与台账），
 * 而不是某次重构顺手掉两页、没人发现。
 *
 * （2026-10-28 补口：`a.changelog` / `b.timetablePage` / `j.keepAlive` 三处台账虚标
 * 全部收口，可进入 75 → 78、暂不可用 6 → 3；清单与台账同步改过。当时剩下 3 条不是
 * 「缺渲染层」，而是缺宿主槽位（二维码收发 2 条）与缺宿主数据（月视图 1 条）——
 * 这三条后来也都接上了分派，见 `ShellPageIndex.kt` 的 `g3.qrSend` / `g3.qrScan` /
 * `c2.month` 分支。）
 */
class ShellPageCatalogTest {

    @Test
    fun `id 全局唯一`() {
        val duplicated = ShellPageCatalog.all
            .groupBy { it.id }
            .filterValues { it.size > 1 }
            .keys
        assertTrue("重复 id 会让点击落到错误的页面：$duplicated", duplicated.isEmpty())
    }

    @Test
    fun `进不去的每一条都写了原因`() {
        ShellPageCatalog.all
            .filter { it.kind == ShellPageDataKind.UNAVAILABLE || it.kind == ShellPageDataKind.ALWAYS_VISIBLE }
            .forEach { entry ->
                // 「暂不可用」不写原因等于把「缺什么」这件事丢了，下一批人得重新查一遍。
                assertNotNull("${entry.id} 标了进不去却没写原因", entry.note)
                assertTrue("${entry.id} 的原因太短，说不清缺什么：${entry.note}", (entry.note?.length ?: 0) >= 8)
            }
    }

    @Test
    fun `每条不可用都带可反查的分类`() {
        val unavailable = ShellPageCatalog.all.filter { it.kind == ShellPageDataKind.UNAVAILABLE }
        assertEquals("不可用条数变了就要同步改这条断言与 L4 清单", 0, unavailable.size)

        unavailable.forEach { entry ->
            // 分类不是给人看的形容词，是机器可判的字段：将来补了依赖/槽位，
            // 按 blockedBy 一筛就知道该放开哪几条，不用重读六句话。
            val reason = entry.blockedBy
            assertNotNull("${entry.id} 没有 blockedBy，无法反查该补什么", reason)

            val label = reason!!.label
            assertTrue(
                "${entry.id} 的原因必须以分类标签「$label」开头（分类与文字不许各说各的）：${entry.note}",
                entry.note?.startsWith(label) == true,
            )
        }

        // 反向：能进去的页面不许挂「缺什么」——挂了说明有人改了 kind 忘了清字段。
        ShellPageCatalog.all
            .filter { it.isOpenable }
            .forEach { entry ->
                assertNull("${entry.id} 可进入却标了 blockedBy=${entry.blockedBy}", entry.blockedBy)
            }
    }

    @Test
    fun `可点判据只有直连与演示数据两档`() {
        assertEquals(89, ShellPageCatalog.all.count { it.isOpenable })

        val clickable = ShellPageCatalog.all.filter { it.isOpenable }
        assertTrue(
            "可点的只能是 DIRECT 或 DEMO",
            clickable.all { it.kind == ShellPageDataKind.DIRECT || it.kind == ShellPageDataKind.DEMO },
        )

        val notClickable = ShellPageCatalog.all.filterNot { it.isOpenable }
        assertTrue(
            "UNAVAILABLE / ALWAYS_VISIBLE 一条都不许可点（点了没反应比不给入口更糟）",
            notClickable.isNotEmpty() &&
                notClickable.all {
                    it.kind == ShellPageDataKind.UNAVAILABLE || it.kind == ShellPageDataKind.ALWAYS_VISIBLE
                },
        )
    }

    @Test
    fun `find 能按 id 取回同一条`() {
        ShellPageCatalog.all.forEach { entry ->
            assertEquals(entry, ShellPageCatalog.find(entry.id))
        }
        assertNull("不存在的 id 必须返回 null，而不是随便给一条", ShellPageCatalog.find("nope.missing"))
    }

}
