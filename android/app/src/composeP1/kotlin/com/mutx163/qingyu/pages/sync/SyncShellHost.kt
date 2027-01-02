package com.mutx163.qingyu.pages.sync

import com.mutx163.qingyu.components.LocalAppSnackbar
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.platform.AppLocalSnapshotStore
import com.mutx163.qingyu.platform.KeystoreSecretCipher
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import com.mutx163.qingyu.platform.WebdavConfigStoreImpl
import com.mutx163.qingyu.pages.transfer.BackupRestoreResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun rememberCloudSyncController(repository: TimetableRepository): CloudSyncController {
    val context = LocalContext.current
    val configStore = remember(context) {
        WebdavConfigStoreImpl(
            store = PrefsKeyValueStore(context),
            cipher = KeystoreSecretCipher(),
        )
    }
    val deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
    val deviceLabel = DeviceLabelResolver.resolveDeviceLabel(
        stored = configStore.readDeviceLabel(),
        deviceModel = deviceModel,
        fallback = SyncStrings.cloudBackupDefaultDeviceLabel.text,
    )
    return remember(configStore, repository) {
        CloudSyncController(
            store = configStore,
            snapshotStore = AppLocalSnapshotStore(context),
            deviceLabel = deviceLabel,
            persistDeviceLabel = configStore::writeDeviceLabel,
            repository = repository,
            passwordProvider = { configStore.readPassword() },
        )
    }
}

@Composable
internal fun CloudSyncShellHost(
    repository: TimetableRepository,
    onBack: () -> Unit,
    onViewAllBackups: () -> Unit,
    onConnected: (() -> Unit)? = null,
    onRestoreResult: ((BackupRestoreResult) -> Unit)? = null,
) {
    val controller = rememberCloudSyncController(repository)
    val appSnackbar = LocalAppSnackbar.current
    var showConnect by remember { mutableStateOf(false) }
    var openBackupId by remember { mutableStateOf<String?>(null) }
    var sheetTesting by remember { mutableStateOf(false) }
    var sheetConnecting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    CloudSyncPage(
        controller = controller,
        onBack = onBack,
        onConnect = { showConnect = true },
        onOpenBackup = { entryId -> openBackupId = entryId },
        onViewAllBackups = onViewAllBackups,
    )
    CloudBackupDetailHost(
        controller = controller,
        entryId = openBackupId,
        onDismiss = { openBackupId = null },
        onRestoreResult = onRestoreResult,
    )
    if (showConnect) {
        WebdavConnectSheet(
            initialUsername = controller.config.username,
            testing = sheetTesting,
            connecting = sheetConnecting,
            onTestConnection = { u, p ->
                scope.launch {
                    sheetTesting = true
                    val ok = withContext(Dispatchers.IO) { controller.testConnection(u, p) }
                    sheetTesting = false
                    if (!ok) {
                        appSnackbar.show(SyncStrings.localizeSyncError(controller.lastErrorCode))
                    }
                }
            },
            onConfirm = { u, p ->
                scope.launch {
                    sheetConnecting = true
                    val result = withContext(Dispatchers.IO) { controller.connect(u, p) }
                    sheetConnecting = false
                    if (result.success) {
                        showConnect = false
                        onConnected?.invoke()
                        return@launch
                    }
                    appSnackbar.show(SyncStrings.localizeSyncError(result.errorCode))
                }
            },
            onCancel = { showConnect = false },
        )
    }
}

@Composable
internal fun BackupListShellHost(
    repository: TimetableRepository,
    onBack: () -> Unit,
    onRestoreResult: ((BackupRestoreResult) -> Unit)?,
) {
    val controller = rememberCloudSyncController(repository)
    var configureConnection by rememberSaveable { mutableStateOf(!controller.hasActiveConnection()) }
    if (configureConnection) {
        CloudSyncShellHost(
            repository = repository,
            onBack = onBack,
            onViewAllBackups = { configureConnection = false },
            onConnected = { configureConnection = false },
            onRestoreResult = onRestoreResult,
        )
        return
    }
    var openBackupId by remember { mutableStateOf<String?>(null) }
    CloudBackupListPage(
        controller = controller,
        onBack = onBack,
        onOpenBackup = { entryId -> openBackupId = entryId },
    )
    CloudBackupDetailHost(
        controller = controller,
        entryId = openBackupId,
        onDismiss = { openBackupId = null },
        onRestoreResult = onRestoreResult,
    )
}
