package com.mutx163.qingyu.pages.about

import com.mutx163.qingyu.testutil.assertSourceContains
import com.mutx163.qingyu.testutil.assertSourceLacks
import com.mutx163.qingyu.testutil.readKotlinSourceNoStrings
import org.junit.Test

/**
 * 版本更新两条下载路径的接线守卫（2026-12-02 审计补建）。
 *
 * ## 它防的是哪一类事故
 *
 * 1. **系统下载器不校验摘要**：页面只把 URL 交给 `onSystemDownload`，宿主下完调
 *    `finishSystemDownload(manager, id, null)`，摘要判定恒落 `NOT_DECLARED` 放行——
 *    走系统下载管理器的包从不比对 sha256。
 *
 * ## 咬合探针（改本文件或改这几处接线时必须做）
 *
 * 1. 把 `finishSystemDownload(manager, id, expectedApkSha256)` 改回 `null` ⇒ 用例 1 红；
 * 2. 把页面 `onSystemDownload(direct, release?.expectedApkSha256)` 去掉第二参 ⇒ 用例 1 红；
 */
class AboutUpdateDownloadWiringGuardTest {

    private val hostPath =
        "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/about/AboutUpdateHost.kt"
    private val pagePath =
        "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/about/AboutUpdatePage.kt"

    @Test
    fun `系统下载器必须带着发布摘要去校验`() {
        val page = readKotlinSourceNoStrings(pagePath)
        assertSourceContains(
            page,
            "onSystemDownload(direct, release?.expectedApkSha256)",
            "AboutUpdatePage（系统下载要把发布摘要交给宿主）",
        )
        val host = readKotlinSourceNoStrings(hostPath)
        assertSourceContains(
            host,
            "finishSystemDownload(manager, id, expectedApkSha256)",
            "AboutUpdateHost（系统下载完成后按发布摘要校验）",
        )
        assertSourceLacks(
            host,
            "finishSystemDownload(manager, id, null)",
            "AboutUpdateHost（恒传 null = 系统下载从不校验）",
        )
    }

}
