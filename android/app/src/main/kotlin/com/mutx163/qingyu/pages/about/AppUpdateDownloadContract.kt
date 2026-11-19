package com.mutx163.qingyu.pages.about

import java.io.File

/**
 * 应用内下载（真正的 App 自己传字节）的落点契约（纯 Kotlin，L0 可测）。
 *
 * ## 为什么要独立成一个契约对象
 *
 * 「下载到的 APK 落在哪个目录」「FileProvider 里叫什么名」「MIME 是什么」这三件事
 * 跨了三个文件：本对象、`res/xml/file_paths.xml`、`AndroidManifest.xml` 的
 * `${applicationId}.fileprovider`。任何一处漂移，用户看到的是「下载完成后点安装没反应」，
 * 而且不会崩、只会静默失败。这里把值钉成常量，[AppUpdateDownloadContractTest] 直读 XML 对拍。
 *
 * ## 为什么不落公共 Downloads
 *
 * 系统下载器通道（`startSystemDownload`）落公共 Downloads，那是用户可见的成品；
 * 应用内下载的文件只是**交给安装器的一次性中间件**，落在自己的 `cacheDir/update-apk/`：
 * 不需要任何存储权限、不污染用户的下载列表、系统清缓存时一起清掉。
 * 校验失败时删除也只在自家目录里动手。
 *
 * 命名口径与同仓其它 FileProvider 白名单一致：Uri 别名用下划线、真实目录名用连字符
 *（见 `file_paths.xml` 头注释与 [com.mutx163.qingyu.pages.timetable.TimetableShareImageModel]）。
 */
object AppUpdateDownloadContract {

    /** 安装包 MIME（安装器只认这一个）。 */
    const val MIME_APK: String = "application/vnd.android.package-archive"

    /** FileProvider authority 后缀（↔ manifest 的 `${applicationId}.fileprovider`）。 */
    const val PROVIDER_AUTHORITY_SUFFIX: String = ".fileprovider"

    /** FileProvider 白名单里的 Uri 别名（↔ `file_paths.xml` 的 `name="update_apk"`）。 */
    const val PROVIDER_PATH_NAME: String = "update_apk"

    /** 真实子目录名（↔ `file_paths.xml` 的 `path="update-apk/"`；连字符）。 */
    const val CACHE_DIR_NAME: String = "update-apk"

    /**
     * 文件名前缀。时间戳后缀防覆盖：上一版的安装包还在等用户点安装时，
     * 同名会把它的内容换掉（装到一半的包被替换 = 校验和文件名对不上）。
     */
    const val FILE_PREFIX: String = "mikcb_update_"
    const val FILE_SUFFIX: String = ".apk"

    fun fileName(epochMillis: Long): String = "$FILE_PREFIX$epochMillis$FILE_SUFFIX"

    /** 相对 `cacheDir` 的落盘路径：`update-apk/mikcb_update_<ts>.apk`。 */
    fun cacheRelativePath(fileName: String): String = "$CACHE_DIR_NAME/$fileName"

    fun providerAuthority(applicationId: String): String = "$applicationId$PROVIDER_AUTHORITY_SUFFIX"

    /**
     * 下载前清理上一次留下的安装包（缓存目录里的中间件没有保留价值，
     * 长期不下载会一直占着几十 MB）。
     *
     * 只删 [FILE_PREFIX] 开头 + [FILE_SUFFIX] 结尾的文件，目录里别人的东西不碰。
     * 删除失败不抛（目录被系统清过 / 文件被占用都可能），返回删掉几个。
     */
    fun cleanStaleDownloads(dir: File): Int {
        if (!dir.isDirectory) return 0
        var removed = 0
        dir.listFiles()?.forEach { file ->
            val name = file.name
            if (file.isFile && name.startsWith(FILE_PREFIX) && name.endsWith(FILE_SUFFIX)) {
                if (file.delete()) removed++
            }
        }
        return removed
    }
}