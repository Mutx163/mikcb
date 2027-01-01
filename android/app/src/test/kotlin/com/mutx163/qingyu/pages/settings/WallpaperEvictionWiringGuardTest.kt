package com.mutx163.qingyu.pages.settings

import com.mutx163.qingyu.testutil.readKotlinSourceNoStrings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 壁纸删除白名单的**接线守卫**。
 *
 * 纯逻辑在 [WallpaperEvictionSources]（由 `WallpaperEvictionSourcesTest` 钉），
 * 但宿主一旦不再把「所有档案的原始 JSON」传进去，逻辑再对也白搭——上一批正是
 * 「函数支持多档案、调用点只传当前课表」才漏掉的。宿主在 `composeP1` 源集，
 * `src/test` 编不进来，所以按 `SettingsRouteWiringGuardTest` 的同一套办法读源码文本；
 * 找不到文件**判失败而不是跳过**。
 *
 * ## 为什么走中性化档（2026-11-14）
 *
 * 原来 `hostSource()` 直接 `readText()`：把 `profilesJson = profilesJson` 那行**注释掉**，
 * 文本还留在注释里，`contains` 照样为真——实测 `pages/settings` 1089 例全绿。
 * 接线判据要代码骨架，所以换 [readKotlinSourceNoStrings]（剥注释 + 抹掉字符串内容）。
 */
class WallpaperEvictionWiringGuardTest {

    private fun hostSource(): String {
        val source = readKotlinSourceNoStrings(
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu/app/AppearanceEditorHost.kt",
        )
        // 否定式断言在空串上恒真：读不到就先红在这里，别让下面的 assertFalse 静默通过。
        assertTrue("宿主源码没读到内容（中性化档把整段擦掉了？）", source.isNotBlank())
        return source
    }

    @Test
    fun managedDeletionRechecksAllProfilesAndPendingEditors() {
        val source = hostSource()
        assertTrue(source.contains("SettingsImageReclaimer.schedule(context, repository, paths)"))
        val reclaimer = readKotlinSourceNoStrings(
            "android/app/src/main/kotlin/com/mutx163/qingyu/platform/SettingsImageReclaimer.kt",
        )
        assertTrue(reclaimer.isNotBlank())
        assertTrue(reclaimer.contains("repository.rawStoredJson(TimetableStore.KEY_PROFILES)"))
        assertTrue(reclaimer.contains("MiniJson.tryParse(rawProfiles)"))
        assertTrue(reclaimer.contains("references.addAll(retained)"))
        assertTrue(reclaimer.contains("file.parentFile == it"))
        assertFalse(source.contains("File(path).delete()"))
    }

    @Test
    fun `自动换与手动删除共用同一条删除入口`() {
        val source = hostSource()
        assertTrue(
            "自动换淘汰的文件必须交给 deleteWallpaperFiles 统一过白名单",
            source.contains("deleteWallpaperFiles(evicted)"),
        )
    }
}
