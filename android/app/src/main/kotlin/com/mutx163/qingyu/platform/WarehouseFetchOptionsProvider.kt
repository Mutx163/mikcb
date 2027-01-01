package com.mutx163.qingyu.platform

import com.mutx163.qingyu.app.KeyValueStore
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.infra.AppUpdateDownloadChannel
import com.mutx163.qingyu.infra.AppUpdateDownloadSource
import com.mutx163.qingyu.pages.about.AppUpdateSettings
import com.mutx163.qingyu.pages.about.resolveMirrorUrlPrefix
import com.mutx163.qingyu.pages.import.warehouse.WarehouseFetchOptions

fun readWarehouseFetchOptions(prefs: KeyValueStore): WarehouseFetchOptions {
    val settings = AppUpdateSettings.fromJson(TimetableStore(prefs).loadSettingsJson())
    val preferGitCode = settings.downloadChannel == AppUpdateDownloadChannel.GITCODE ||
        settings.downloadChannel == AppUpdateDownloadChannel.PGYER
    val mirrorUrlPrefix = when (settings.downloadSource == AppUpdateDownloadSource.MIRROR) {
        true -> resolveMirrorUrlPrefix(settings.mirrorPreset, settings.mirrorUrlPrefix)
        false -> null
    }
    return WarehouseFetchOptions(preferGitCode = preferGitCode, mirrorUrlPrefix = mirrorUrlPrefix)
}
