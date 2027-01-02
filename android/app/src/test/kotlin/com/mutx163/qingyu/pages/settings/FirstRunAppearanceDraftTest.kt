package com.mutx163.qingyu.pages.settings

import com.mutx163.qingyu.app.InMemoryKeyValueStore
import com.mutx163.qingyu.app.KeyValueStore
import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.app.TimetableSettingsModelStore
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.weather.BingWallpaperResolution
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class FirstRunAppearanceDraftTest {
    @Test
    fun `应用中途失败撤销本次主题与壁纸改动并允许重试`() {
        for (failedKey in listOf(BingWallpaperStore.PREF_AUTO_APPLY, BingWallpaperStore.PREF_LEDGER)) {
            for (failureMode in listOf("before", "after", "dropped")) {
                val memory = InMemoryKeyValueStore()
                var failed = false
                val prefs = object : KeyValueStore by memory {
                    override fun putBool(key: String, value: Boolean) {
                        if (key != failedKey || failed) return memory.putBool(key, value)
                        failed = true
                        if (failureMode == "dropped") return
                        if (failureMode == "after") memory.putBool(key, value)
                        throw IOException("write failed")
                    }

                    override fun putString(key: String, value: String) {
                        if (key != failedKey || failed) return memory.putString(key, value)
                        failed = true
                        if (failureMode == "dropped") return
                        if (failureMode == "after") memory.putString(key, value)
                        throw IOException("write failed")
                    }
                }
                val store = TimetableSettingsModelStore(TimetableStore(prefs))
                store.save(TimetableSettingsModel())
                val bing = BingWallpaperStore(prefs)
                val draft = FirstRunAppearanceDraft.create(store, bing)
                draft.settings.save(draft.settings.load().copy(themeSeedColor = "#8B5CF6"))
                draft.wallpapers.setAutoApplyEnabled(true)
                draft.wallpapers.recordApplied("20270102", BingWallpaperResolution.HIGH, "/wallpapers/trial.jpg")
                store.save(store.load().copy(screenshotSharePromptEnabled = true))
                val before = store.load()
                val beforeBing = bing.snapshot()

                assertFalse(runCatching { draft.applyTo(store, bing) }.getOrDefault(false))
                assertEquals(before, store.load())
                assertEquals(beforeBing, bing.snapshot())
                assertTrue(draft.applyTo(store, bing))
                assertEquals("#8B5CF6", store.load().themeSeedColor)
                assertTrue(store.load().screenshotSharePromptEnabled)
                assertTrue(bing.autoApplyEnabled())
            }
        }
    }

    @Test
    fun `跳过前试选壁纸和自动换均不写正式存储`() {
        val prefs = InMemoryKeyValueStore()
        val store = TimetableSettingsModelStore(TimetableStore(prefs))
        store.save(TimetableSettingsModel())
        val original = prefs.rawSnapshot()
        val draft = FirstRunAppearanceDraft.create(store, BingWallpaperStore(prefs))
        draft.settings.save(draft.settings.load().copy(homePageWallpaperPath = "/wallpapers/trial.jpg"))
        draft.wallpapers.setAutoApplyEnabled(true)
        draft.wallpapers.recordApplied("20270102", BingWallpaperResolution.HIGH, "/wallpapers/trial.jpg")
        assertEquals(original, prefs.rawSnapshot())
    }

    @Test
    fun `草稿恢复后应用壁纸取景并保留正式存储中其他设置`() {
        val prefs = InMemoryKeyValueStore()
        val store = TimetableSettingsModelStore(TimetableStore(prefs))
        store.save(TimetableSettingsModel())
        val bing = BingWallpaperStore(prefs)
        val draft = FirstRunAppearanceDraft.create(store, bing)
        draft.settings.save(draft.settings.load().copy(
            homePageWallpaperPath = "/wallpapers/selected.jpg",
            homePageWallpaperAlignX = 0.4, homePageWallpaperAlignY = -0.3, homePageWallpaperScale = 1.8,
            homePageWallpaperBlurSigma = 12.0, themeSeedColor = "#8B5CF6",
        ))
        store.save(store.load().copy(screenshotSharePromptEnabled = true))
        val restored = FirstRunAppearanceDraft.restore(draft.save())
        assertTrue(restored.applyTo(store, bing))
        val saved = TimetableSettingsModelStore(TimetableStore(prefs)).load()
        assertEquals("/wallpapers/selected.jpg", saved.homePageWallpaperPath)
        assertEquals(0.4, saved.homePageWallpaperAlignX, 0.0)
        assertEquals(-0.3, saved.homePageWallpaperAlignY, 0.0)
        assertEquals(1.8, saved.homePageWallpaperScale, 0.0)
        assertEquals(12.0, saved.homePageWallpaperBlurSigma, 0.0)
        assertEquals("#8B5CF6", saved.themeSeedColor)
        assertTrue(saved.screenshotSharePromptEnabled)
    }

    @Test
    fun `应用自动换台账保持新到旧顺序且保留并发下载`() {
        val prefs = InMemoryKeyValueStore()
        val store = TimetableSettingsModelStore(TimetableStore(prefs))
        store.save(TimetableSettingsModel())
        val bing = BingWallpaperStore(prefs)
        bing.recordApplied("20261230", BingWallpaperResolution.HIGH, "/wallpapers/original.jpg")
        val draft = FirstRunAppearanceDraft.create(store, bing)
        draft.wallpapers.setAutoApplyEnabled(true)
        draft.wallpapers.recordApplied("20270101", BingWallpaperResolution.HIGH, "/wallpapers/one.jpg")
        draft.wallpapers.recordApplied("20270102", BingWallpaperResolution.HIGH, "/wallpapers/two.jpg")
        bing.recordApplied("20261231", BingWallpaperResolution.HIGH, "/wallpapers/concurrent.jpg")
        val restored = FirstRunAppearanceDraft.restore(draft.save())
        assertTrue(restored.applyTo(store, bing))
        assertTrue(bing.autoApplyEnabled())
        assertEquals(
            listOf("/wallpapers/two.jpg", "/wallpapers/one.jpg", "/wallpapers/concurrent.jpg", "/wallpapers/original.jpg"),
            bing.ledger().entries.map { it.path },
        )
    }
}
