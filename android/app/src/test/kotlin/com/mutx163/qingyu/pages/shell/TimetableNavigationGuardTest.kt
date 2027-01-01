package com.mutx163.qingyu.pages.shell

import com.mutx163.qingyu.testutil.readKotlinSourceNormalized
import org.junit.Assert.assertTrue
import org.junit.Test

class TimetableNavigationGuardTest {
    private val pages = "android/app/src/main/kotlin/com/mutx163/qingyu/pages"
    private val activity = readKotlinSourceNormalized("$pages/PagesShellActivity.kt")
    private val index = readKotlinSourceNormalized("$pages/ShellPageIndex.kt")
    private val wiring = readKotlinSourceNormalized("$pages/ShellWiring.kt")

    @Test
    fun `首启与系统返回保留入口且恢复和存课分别完成`() {
        assertTrue("firstRunPage = routePageId" in activity)
        assertTrue("""popPage("predictive_back", topRoute)""" in activity)
        assertTrue("""popPage("nav_back", topRoute)""" in activity)
        assertTrue("""popPage("page_back", route)""" in activity)
        assertTrue("entry.onCancel" in activity && "GuideTarget.Welcome" in activity)
        assertTrue("returnToWelcome = true" in index)
        assertTrue("entry.afterSuccess" in activity && "TimetableSuccess.CoursesSaved" in activity)
        assertTrue("TimetableSuccess.BackupRestored" in activity && "GuideTarget.Appearance" in activity)
        assertTrue("FirstRunAppearanceHost(" in index)
        assertTrue("BackupRestoreResult.Success -> onBackToRoot()" in index)
        assertTrue("BackupRestoreResult.Cancelled -> onBack()" in index)
        assertTrue("BackupRestoreResult.Failed -> Unit" in index)
        val sync = readKotlinSourceNormalized(
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/sync/SyncShellHost.kt",
        )
        val backups = sync.substringAfter("fun BackupListShellHost(", "")
        assertTrue("onRestoreResult = onRestoreResult" in backups.substringAfter("CloudBackupDetailHost(", ""))
        for (host in listOf("BackupListShellHost", "DataTransferHost")) {
            assertTrue(host, "onRestoreResult = onRestoreResult" in index.substringAfter("$host(", "").take(550))
        }
    }

    @Test
    fun `新表与续填传目标并保留日常编辑及外部导入`() {
        assertTrue("navigation = TimetableProfileNavigation(" in index)
        assertTrue("onEmptyTimetableAction =" in wiring)
        assertTrue("manualConfirmation =" in index && "onManualSaved =" in index)
        assertTrue("wiring.applyAddCourseSave(payload)" in index)
        assertTrue("onNewProfile =" in index)
        for (host in listOf("IcsImportHost", "SpreadsheetImportHost", "AiImageCourseImportHost")) {
            val call = index.substringAfter("$host(", "").substringBefore("\n        )")
            assertTrue(host, "confirmation =" in call && "onImported =" in call)
        }
        val web = index.substringAfter("WarehouseWebLoginHost(", "").substringBefore("\n        )")
        assertTrue("targetId =" in web && "newProfile =" in web && "onImported = onBackToRoot" in web)
        assertTrue("WarehouseImportHandoff.publish(" in wiring && "WarehouseRoutes.WEB_LOGIN" in wiring)
        assertTrue("ShellExternalEntryEffect(" in activity && "ImportShellBridge.markImported()" in index)
    }

    @Test
    fun `课表详情和地点预览都收到档案快照`() {
        assertTrue("snapshot = snapshot" in wiring.substringAfter("CourseActionSheet(\n                course =", "").take(500))
        assertTrue("snapshot = snapshot" in index.substringAfter("LocationTimeMatchHost(", "").take(500))
    }
}
