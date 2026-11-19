package com.mutx163.qingyu.pages.about

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * 应用内下载落点契约（[AppUpdateDownloadContract]）与资源文件的逐字对拍。
 *
 * 为什么必须对拍：这三处任何一处漂移，用户看到的是「下载完成后点安装没反应」——
 * 不崩、不报错，只是 FileProvider 拒发 content Uri。同仓三条分享链
 * （ICS / 传输包 / 课表图）用的是同一套「常量 ↔ XML ↔ manifest」三向对拍的做法。
 */
class AppUpdateDownloadContractTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun repoFile(relative: String): File {
        val candidates = listOf(
            File("../../$relative"),
            File("../$relative"),
            File(relative),
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("找不到 $relative，工作目录=${File(".").absolutePath}")
    }

    @Test
    fun `文件落点与 file_paths_xml 白名单逐字对拍`() {
        assertEquals("update_apk", AppUpdateDownloadContract.PROVIDER_PATH_NAME)
        assertEquals("update-apk", AppUpdateDownloadContract.CACHE_DIR_NAME)
        assertEquals(
            "update-apk/mikcb_update_1.apk",
            AppUpdateDownloadContract.cacheRelativePath("mikcb_update_1.apk"),
        )

        val xml = repoFile("android/app/src/main/res/xml/file_paths.xml").readText()
        assertTrue(
            "file_paths.xml 缺 update_apk 白名单条目（FileProvider 会拒发安装包 content Uri）",
            xml.contains("name=\"update_apk\"") && xml.contains("path=\"update-apk/\""),
        )
    }

    @Test
    fun `provider authority 与 manifest 后缀一致`() {
        assertEquals(".fileprovider", AppUpdateDownloadContract.PROVIDER_AUTHORITY_SUFFIX)
        assertEquals(
            "com.example.dev.fileprovider",
            AppUpdateDownloadContract.providerAuthority("com.example.dev"),
        )
        val manifest = repoFile("android/app/src/main/AndroidManifest.xml").readText()
        // Gradle 会替换 `${applicationId}`，所以这里按「字面量占位符 + 后缀」拼期望值。
        val expectedAuthorities = "android:authorities=\"\$" + "{applicationId}${AppUpdateDownloadContract.PROVIDER_AUTHORITY_SUFFIX}\""
        assertTrue(
            "manifest 里的 provider authority 与契约后缀不一致：期望 $expectedAuthorities",
            manifest.contains(expectedAuthorities),
        )
    }

    @Test
    fun `文件名带时间戳且 mime 是安装包`() {
        assertEquals("mikcb_update_1730000000000.apk", AppUpdateDownloadContract.fileName(1730000000000L))
        assertTrue(AppUpdateDownloadContract.fileName(1L) != AppUpdateDownloadContract.fileName(2L))
        assertEquals("application/vnd.android.package-archive", AppUpdateDownloadContract.MIME_APK)
    }

    @Test
    fun `清理只删本契约命名的旧安装包`() {
        val dir = temp.newFolder("update-apk")
        val stale1 = File(dir, "mikcb_update_111.apk").apply { writeBytes(byteArrayOf(1)) }
        val stale2 = File(dir, "mikcb_update_222.apk").apply { writeBytes(byteArrayOf(2)) }
        val foreign = File(dir, "someone_else.apk").apply { writeBytes(byteArrayOf(3)) }
        val subdir = File(dir, "mikcb_update_dir.apk").apply { mkdirs() }

        assertEquals(2, AppUpdateDownloadContract.cleanStaleDownloads(dir))
        assertTrue("旧安装包应被删", !stale1.exists() && !stale2.exists())
        assertTrue("别人的文件不碰", foreign.exists())
        assertTrue("目录不删", subdir.exists())
        assertEquals(0, AppUpdateDownloadContract.cleanStaleDownloads(temp.newFolder("missing")))
    }
}