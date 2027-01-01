package com.mutx163.qingyu.pages.shell

import com.mutx163.qingyu.testutil.readKotlinSourceNormalized
import org.junit.Assert.assertTrue
import org.junit.Test

class TimetableNavigationGuardTest {
    private val pages = "android/app/src/main/kotlin/com/mutx163/qingyu/pages"
    private val activity = readKotlinSourceNormalized("$pages/PagesShellActivity.kt")
    private val index = readKotlinSourceNormalized("$pages/ShellPageIndex.kt")
    private val wiring = readKotlinSourceNormalized("$pages/ShellWiring.kt")
    private val navigation = readKotlinSourceNormalized("$pages/ShellNavigation.kt")
    private val timetable = readKotlinSourceNormalized("$pages/ShellTimetableHost.kt")
    private val course = readKotlinSourceNormalized("android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/course/CourseShellHost.kt")
    private val timeScheme = readKotlinSourceNormalized("android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/time_scheme/TimeSchemeShellHost.kt")

    @Test
    fun `首启与系统返回保留入口且恢复和存课分别完成`() {
        assertTrue("firstRunPage = routePageId" in activity)
        assertTrue("""popPage("predictive_back", topRoute)""" in activity)
        assertTrue("""popPage("nav_back", topRoute)""" in activity)
        assertTrue("""popPage("page_back", route)""" in activity)
        assertTrue("entry.onCancel" in navigation && "GuideTarget.Welcome" in navigation)
        assertTrue("returnToWelcome = true" in index)
        assertTrue("entry.afterSuccess" in navigation && "TimetableSuccess.CoursesSaved" in navigation)
        assertTrue("TimetableSuccess.BackupRestored" in navigation && "GuideTarget.Appearance" in navigation)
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
        val profiles = readKotlinSourceNormalized("android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/timetable/TimetableShellHost.kt")
        assertTrue("ProfilesShellHost(wiring, onBack, onBackToRoot)" in index)
        assertTrue("navigation = TimetableProfileNavigation(" in profiles)
        assertTrue("onEmptyTimetableAction =" in timetable)
        assertTrue("CourseEditorShellHost(wiring, onBack, onBackToRoot, onReloadEditor, timetableTarget)" in index)
        assertTrue("manualConfirmation =" in course && "onManualSaved =" in course)
        assertTrue("wiring.applyAddCourseSave(payload)" in course)
        assertTrue("onNewProfile =" in index)
        for (host in listOf("IcsImportHost", "SpreadsheetImportHost", "AiImageCourseImportHost")) {
            val call = index.substringAfter("$host(", "").substringBefore("\n        )")
            assertTrue(host, "confirmation =" in call && "onImported =" in call)
        }
        val web = index.substringAfter("WarehouseWebLoginHost(", "").substringBefore("\n        )")
        assertTrue("targetId =" in web && "newProfile =" in web && "onImported = onBackToRoot" in web)
        assertTrue("WarehouseImportHandoff.publish(" in timetable && "WarehouseRoutes.WEB_LOGIN" in timetable)
        assertTrue("ShellExternalEntryEffect(" in activity && "ImportShellBridge.markImported()" in index)
    }

    @Test
    fun `课表详情和地点预览都收到档案快照`() {
        val actions = readKotlinSourceNormalized("$pages/ShellCourseActions.kt")
        assertTrue("snapshot = snapshot" in actions.substringAfter("CourseActionSheet(", "").take(500))
        assertTrue("LocationMatchShellHost(wiring, onBack)" in index)
        assertTrue("snapshot = snapshot" in timeScheme.substringAfter("LocationTimeMatchHost(", "").take(500))
    }
}
