package com.mutx163.qingyu.pages.topbar

import com.mutx163.qingyu.testutil.SourceSlice
import com.mutx163.qingyu.testutil.assertSourceContains
import com.mutx163.qingyu.testutil.assertSourceLacks
import com.mutx163.qingyu.testutil.readKotlinSourceNoStrings
import com.mutx163.qingyu.testutil.stripKotlinComments
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TopBarScrollWiringGuardTest {
    @Test
    fun `云同步备份和平板课程侧栏连接同一顶栏滚动实例`() {
        val wiring = Regex("""QingyuPageList\(\s*innerPadding\s*=\s*innerPadding\s*,\s*(?:state\s*=[^,\n]+,\s*)?scrollBehavior\s*=\s*scrollBehavior\s*,""")
        for (page in listOf("sync/CloudSyncPage.kt", "sync/CloudBackupListPage.kt", "course/CourseActionSheet.kt")) {
            val source = readKotlinSourceNoStrings("android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/$page")
            assertTrue("$page 列表未连接玻璃顶栏的滚动实例", wiring.containsMatchIn(source))
        }
        for (sample in listOf(
            "QingyuPageList(innerPadding = innerPadding,)",
            "QingyuPageList(innerPadding = innerPadding, scrollBehavior = null,)",
            "// QingyuPageList(innerPadding = innerPadding, scrollBehavior = scrollBehavior,)",
        )) {
            assertFalse("缺失、禁用或注释接线的样本不能通过", wiring.containsMatchIn(stripKotlinComments(sample)))
        }
    }

    @Test
    fun `实时活动列表下穿顶栏且浮钮保留底部避让`() {
        val source = readKotlinSourceNoStrings("android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/live/DisplaySettingsPage.kt")
        val page = SourceSlice.between(source, "QingyuPageScaffold(title = title", "StagePreviewFab(")
        assertSourceContains(page, "innerPadding = innerPadding,")
        assertSourceLacks(page, ".padding(innerPadding)")
        assertSourceContains(source, ".padding(bottom = innerPadding.calculateBottomPadding())")
    }

    @Test
    fun `诊断固定筛选条进官方顶栏槽且列表下穿模糊带`() {
        val source = readKotlinSourceNoStrings("android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/diagnostics/LiveDiagnosticsLogPage.kt")
        val header = SourceSlice.between(source, "bottomContent = {", ") {\n        Column(")
        assertSourceContains(header, "DiagnosticsLevelFilterBar(")
        val listCall = SourceSlice.between(source, "DiagnosticsLogList(", "QingyuSheet(")
        assertSourceContains(listCall, "innerPadding = innerPadding,")
        assertSourceContains(listCall, "scrollBehavior = scrollBehavior,")
        val list = SourceSlice.between(source, "private fun DiagnosticsLogList(", "private fun DiagnosticsRawEntryCard(")
        assertSourceContains(list, "innerPadding = innerPadding,")
        assertSourceLacks(list, "innerPadding = PaddingValues(0.dp)")
        val scaffold = readKotlinSourceNoStrings("android/app/src/composeP1/kotlin/com/mutx163/qingyu/components/QingyuPageScaffold.kt")
        assertSourceContains(scaffold, "bottomContent = bottomContent,")
    }
}
