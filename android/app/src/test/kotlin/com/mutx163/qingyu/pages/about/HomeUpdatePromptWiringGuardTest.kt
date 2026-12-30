package com.mutx163.qingyu.pages.about

import com.mutx163.qingyu.testutil.assertSourceContains
import com.mutx163.qingyu.testutil.readKotlinSourceNormalized
import com.mutx163.qingyu.testutil.readKotlinSourceNoStrings
import org.junit.Test

/**
 * 首页更新弹窗的接线守卫（2026-12-18，恢复 3.0 起丢失的「弹窗提醒」）。
 *
 * 3.0 重写时只搬了红点 / 角标，`aboutUpdatePromptEnabled` 设置还在但没人读；
 * 这个守卫钉住三件事，防止再次静默掉线：
 *
 * 1. `TimetableHost` 真的组合了 `HomeUpdatePromptHost`；
 * 2. 弹窗读取用户的「弹窗提醒」开关（而不是恒开）；
 * 3. 外观编辑页的缩尺预览明确关掉弹窗（预览不是首页）。
 *
 * 咬合探针：删掉 `TimetableHost` 里的 `HomeUpdatePromptHost(...)`、把
 * `promptEnabled = settings.promptEnabled` 改成 `true`、或删掉外观编辑页的
 * `homeUpdatePromptEnabled = false`，对应用例必须红。
 */
class HomeUpdatePromptWiringGuardTest {

    private val timetableHostPath =
        "android/app/src/composeP1/kotlin/com/mutx163/qingyu/app/TimetableHost.kt"
    private val promptPath =
        "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/about/HomeUpdatePrompt.kt"
    private val appearanceEditorPath =
        "android/app/src/composeP1/kotlin/com/mutx163/qingyu/app/AppearanceEditorHost.kt"

    @Test
    fun `首页宿主组合更新弹窗`() {
        val host = readKotlinSourceNoStrings(timetableHostPath)
        assertSourceContains(
            host,
            "HomeUpdatePromptHost(",
            "TimetableHost（首页要组合更新弹窗宿主）",
        )
        assertSourceContains(
            host,
            "enabled = !previewMode && homeUpdatePromptEnabled",
            "TimetableHost（预览与外观编辑预览都不弹）",
        )
    }

    @Test
    fun `弹窗读取用户开关而不是恒开`() {
        val prompt = readKotlinSourceNoStrings(promptPath)
        assertSourceContains(
            prompt,
            "shouldShowHomeUpdatePrompt(",
            "HomeUpdatePrompt（显隐走纯判据）",
        )
        assertSourceContains(
            prompt,
            "promptEnabled = settings.promptEnabled",
            "HomeUpdatePrompt（必须读 appUpdatePromptEnabled）",
        )
    }

    @Test
    fun `查看详情进应用内版本更新页而不是浏览器`() {
        val prompt = readKotlinSourceNormalized(promptPath)
        assertSourceContains(
            prompt,
            "onOpenPage(\"a.update\")",
            "HomeUpdatePrompt（查看详情调 onOpenPage 打开 a.update）",
        )
        val host = readKotlinSourceNoStrings(timetableHostPath)
        assertSourceContains(
            host,
            "onOpenPage = { onOpenUpdatePage() }",
            "TimetableHost（把查看详情出口接给 HomeUpdatePromptHost）",
        )
    }

    @Test
    fun `外观编辑预览关掉更新弹窗`() {
        val editor = readKotlinSourceNoStrings(appearanceEditorPath)
        assertSourceContains(
            editor,
            "homeUpdatePromptEnabled = false",
            "AppearanceEditorHost（缩尺预览不该弹更新窗）",
        )
    }
}
