package com.mutx163.qingyu.pages.statistics

import com.mutx163.qingyu.testutil.assertSourceContains
import com.mutx163.qingyu.testutil.assertSourceLacks
import com.mutx163.qingyu.testutil.readKotlinSourceNoStrings
import org.junit.Test

class AchievementMedalViewerGuardTest {
    private val sourceDir = "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/statistics"

    @Test
    fun `统计页从缩略图原位打开查看器`() {
        val page = readKotlinSourceNoStrings("$sourceDir/CourseStatisticsPage.kt")
        assertSourceContains(page, "AchievementMedalViewer(", "统计页")
        assertSourceContains(page, "origin = medalOrigins.getValue(selected.id)", "统计页")
        assertSourceLacks(page, "AchievementDetailSheet(", "统计页")
    }

    @Test
    fun `查看器使用官方容器按钮和返回处理`() {
        val viewer = readKotlinSourceNoStrings("$sourceDir/AchievementMedalViewer.kt")
        assertSourceContains(viewer, "import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.PopupLayout")
        assertSourceContains(viewer, "import top.yukonga.miuix.kmp.basic.IconButton")
        assertSourceContains(viewer, "import androidx.activity.compose.BackHandler")
        assertSourceContains(viewer, "PopupLayout(")
        assertSourceContains(viewer, "IconButton(")
        assertSourceContains(viewer, "BackHandler(onBack = close)")
    }

    @Test
    fun `查看器按真实轮廓接管手势并在缩回后关闭`() {
        val viewer = readKotlinSourceNoStrings("$sourceDir/AchievementMedalViewer.kt")
        assertSourceContains(viewer, "pose.contains(down.position.x, down.position.y, profile)")
        assertSourceContains(viewer, "onLoaded = { model = it },")
        assertSourceContains(
            viewer.replace(Regex("""\s+"""), " "),
            "if (motion) animateMedal(290) { pose = start.returnTo(pickup, it) } mounted.value = false onDismiss()",
        )
    }

    @Test
    fun `查看器为已获取和未获取勋章展示获取规则与进度`() {
        val viewer = readKotlinSourceNoStrings("$sourceDir/AchievementMedalViewer.kt")
        assertSourceContains(viewer, "achievement.name", "查看器")
        assertSourceContains(viewer, "achievement.statusLabel", "查看器")
        assertSourceContains(viewer, "achievement.description", "查看器")
        assertSourceContains(viewer, "achievement.detail", "查看器")
        assertSourceContains(viewer, "LinearProgressIndicator(", "查看器")
    }
}
