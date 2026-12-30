package com.mutx163.qingyu.pages.about

/**
 * 首页更新弹窗是否该出现（纯判据，便于 JVM 单测）。
 *
 * 与旧 Flutter 版 `HomeUpdatePromptController.scheduleHomeUpdatePrompt` 同一组前提：
 * 有新版、拿到了 release 信息、「弹窗提醒」开着、首页当前可见，并且这次运行里
 * 还没为同一个版本弹过（用户关掉后不再反复打扰，直到下次启动）。
 */
fun shouldShowHomeUpdatePrompt(
    enabled: Boolean,
    homeActive: Boolean,
    promptEnabled: Boolean,
    hasUpdate: Boolean,
    releaseVersion: String?,
    dismissedVersion: String?,
): Boolean {
    if (!enabled || !homeActive || !promptEnabled || !hasUpdate) return false
    val version = releaseVersion?.trim().orEmpty()
    if (version.isEmpty()) return false
    return version != dismissedVersion?.trim()
}

/**
 * Release 标题是否只是把版本号又说了一遍（GitHub / GitCode 不填标题时就是 `v3.1`）。
 * 弹窗下面已经有「旧版本 → 新版本」，标题重复时不再占一行。
 */
fun releaseTitleRepeatsVersion(title: String, version: String): Boolean {
    fun normalize(value: String): String =
        value.trim().lowercase().removePrefix("v")

    val trimmed = title.trim()
    if (trimmed.isEmpty()) return true
    return normalize(trimmed) == normalize(version)
}

/** 下载进度的体积副文案：`12.4 MB / 32.0 MB`；总大小未知时只报已下载体积。 */
fun formatDownloadSizeSummary(downloadedBytes: Long, totalBytes: Long?): String =
    if (totalBytes != null && totalBytes > 0L) {
        "${formatBytes(downloadedBytes)} / ${formatBytes(totalBytes)}"
    } else {
        formatBytes(downloadedBytes)
    }
