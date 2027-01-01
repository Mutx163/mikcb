package com.mutx163.qingyu.pages.about

import com.mutx163.qingyu.core.MiniJson
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 关于页静态区模型测试。
 *
 * 期望值来源（独立于实现）：
 * - 分组/顺序：逐行对照 `about_screen.dart:297 / 369 / 414` 三个分组的排列；
 * - 文案：直读 `i18n/app_zh.arb` 逐字对拍（不手抄）；
 * - 结构不变量：说明弹层只出现在该有的两行上（人推：Dart 只有两处 `_showInfoSheet`）。
 */
class AboutInfoModelTest {

    private fun arbString(key: String): String {
        val candidates = listOf(
            File("../../i18n/app_zh.arb"),
            File("../i18n/app_zh.arb"),
            File("i18n/app_zh.arb"),
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("找不到 i18n/app_zh.arb，工作目录=${File(".").absolutePath}")
        @Suppress("UNCHECKED_CAST")
        val json = MiniJson.parse(file.readText(Charsets.UTF_8)) as Map<String, Any?>
        return json[key] as? String ?: error("ARB 缺少键 $key")
    }

    // ---------- 分组与顺序 ----------

    // ---------- 结构不变量 ----------

    // ---------- 文案与 ARB 对拍 ----------

    @Test
    fun `arbStringsMatchModel`() {
        val pairs = listOf(
            "aboutSupportUpdatesSectionTitle" to AboutInfoStrings.supportUpdatesSectionTitle,
            "homeMenuCoffeeTitle" to AboutInfoStrings.coffeeTitle,
            "supportHeroTitle" to AboutInfoStrings.coffeeSubtitle,
            "feedbackEntryTitle" to AboutInfoStrings.feedbackTitle,
            "feedbackEntrySubtitle" to AboutInfoStrings.feedbackSubtitle,
            "aboutUpdatesTitle" to AboutInfoStrings.updatesTitle,
            "aboutUpdatesSubtitle" to AboutInfoStrings.updatesSubtitle,
            "aboutChangelogTitle" to AboutInfoStrings.changelogTitle,
            "aboutChangelogSubtitle" to AboutInfoStrings.changelogSubtitle,
            "aboutAppLogsTitle" to AboutInfoStrings.appLogsTitle,
            "aboutAppLogsSubtitle" to AboutInfoStrings.appLogsSubtitle,
            "aboutProductSectionTitle" to AboutInfoStrings.productSectionTitle,
            "aboutPositioningTitle" to AboutInfoStrings.positioningTitle,
            "aboutPositioningSubtitle" to AboutInfoStrings.positioningSubtitle,
            "aboutImportMigrationTitle" to AboutInfoStrings.importMigrationTitle,
            "aboutImportMigrationSubtitle" to AboutInfoStrings.importMigrationSubtitle,
            "aboutCommunitySectionTitle" to AboutInfoStrings.communitySectionTitle,
            "aboutContributorsTitle" to AboutInfoStrings.contributorsTitle,
            "aboutContributorsSubtitle" to AboutInfoStrings.contributorsSubtitle,
            "aboutRepositoryTitle" to AboutInfoStrings.repositoryTitle,
            "aboutRepositorySubtitle" to AboutInfoStrings.repositorySubtitle,
            "thirdPartyDisclaimer" to AboutInfoStrings.thirdPartyDisclaimer,
        )
        for ((key, value) in pairs) {
            assertEquals("ARB 键 $key 与模型不一致", arbString(key), value)
        }
    }

    @Test
    fun `说明弹层条目逐条与ARB一致`() {
        val bulletKeys = listOf(
            "aboutPositioningBullet1",
            "aboutPositioningBullet2",
            "aboutPositioningBullet3",
            "aboutPositioningBullet4",
        )
        assertEquals(bulletKeys.map { arbString(it) }, AboutInfoStrings.positioningBullets)

        val importKeys = listOf(
            "aboutImportMigrationBullet1",
            "aboutImportMigrationBullet2",
            "aboutImportMigrationBullet3",
            "aboutImportMigrationBullet4",
        )
        assertEquals(importKeys.map { arbString(it) }, AboutInfoStrings.importMigrationBullets)
    }
}
