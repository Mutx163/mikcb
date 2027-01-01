package com.mutx163.qingyu.pages.import.warehouse

import android.util.Log
import com.mutx163.qingyu.components.LocalAppSnackbar
import top.yukonga.miuix.kmp.glass.GlassDialog
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mutx163.qingyu.pages.settings.SettingsStrings
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val CUSTOM_DEBUG_LOG_TAG = "WarehouseCustomDebugHost"

/** 保存、删除和运行调试记录；运行复用教务 WebView 的脚本桥及导入核对。 */
@Composable
fun WarehouseCustomDebugHost(
    onBack: () -> Unit,
    repository: com.mutx163.qingyu.app.TimetableRepository? = null,
    fetch: WarehouseFetch = com.mutx163.qingyu.platform.OkHttpWarehouseFetch(),
    aiRequest: com.mutx163.qingyu.pages.ai.AiUserActionRequest? = null,
    onRun: ((WarehouseCustomDebugRecord) -> Unit)? = null,
) {
    val appSnackbar = LocalAppSnackbar.current

    val context = LocalContext.current
    val store = remember(context) { WarehouseCustomDebugStore(PrefsKeyValueStore(context)) }

    var records by remember { mutableStateOf<List<WarehouseCustomDebugRecord>>(emptyList()) }
    var pendingDelete by remember { mutableStateOf<WarehouseCustomDebugRecord?>(null) }
    var reloadToken by remember { mutableStateOf(0) }
    var running by remember { mutableStateOf<WarehouseCustomDebugRecord?>(null) }
    val loginState = remember { WarehouseShellState() }
    val prefs = remember(context) { WarehouseImportPrefs(PrefsKeyValueStore(context)) }
    running?.let { record ->
        WarehouseWebLoginHost(loginState, prefs, onBack = { running = null }, onOpenPage = { running = null },
            repository = repository, fetch = fetch, debugScript = record.script)
        return
    }

    LaunchedEffect(reloadToken) {
        records = withContext(Dispatchers.IO) {
            runCatching { store.load() }.getOrElse { error ->
                Log.w(CUSTOM_DEBUG_LOG_TAG, "records load failed: ${error.message}")
                emptyList()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        WarehouseCustomDebugPage(
            records = records,
            onBack = onBack,
            onRunDebug = { record ->
                val adapter = WarehouseAdapterEntry(record.id, record.name, "debug.js", importUrl = record.customUrl.orEmpty())
                when {
                    resolveWarehouseWebLoginTarget(adapter, null) == null || repository == null -> appSnackbar.show(WarehouseStrings.invalidImportUrl.text)
                    onRun != null -> onRun(record)
                    else -> {
                        loginState.school = WarehouseSchoolEntry("custom-debug", record.name, resourceFolder = "custom-debug")
                        loginState.adapter = adapter
                        running = record
                    }
                }
            },
            onSaveRecord = { record ->
                if (aiRequest?.authorize?.invoke() != null) return@WarehouseCustomDebugPage false
                val saved = runCatching { store.save(record) }.getOrElse { error ->
                    Log.w(CUSTOM_DEBUG_LOG_TAG, "save failed id=${record.id}: ${error.message}")
                    false
                }
                if (saved) {
                    aiRequest?.recordCommitted?.invoke(com.mutx163.qingyu.pages.ai.AiOperationResult.Completed(
                        com.mutx163.qingyu.core.MiniJson.encode(mapOf("status" to "debug_saved", "id" to record.id))))
                    records = runCatching { store.load() }.getOrDefault(records)
                }
                saved
            },
            onDeleteRecord = { recordId ->
                pendingDelete = records.firstOrNull { it.id == recordId }
            },
        )

        val target = pendingDelete
        // 退场动画期间保留最后一份非空记录：pendingDelete 置 null 触发关闭时，
        // 正文若直接跟着读 null 会塌成「删除「」？」——审核报告 P3（旧 :119）的
        // 「空板退场」。弹层常驻组合，show 仍由 pendingDelete 驱动。
        var shownDelete by remember { mutableStateOf<WarehouseCustomDebugRecord?>(null) }
        if (target != null) shownDelete = target
        GlassDialog(
            backdrop = LocalQingyuPageBackdrop.current,
            insideMargin = DpSize(16.dp, 16.dp),
            show = target != null,
            title = WarehouseStrings.deleteDebugRecordTitle.text,
            onDismissRequest = { pendingDelete = null },
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = WarehouseStrings.deleteDebugRecordMessage.filled(
                        "name",
                        shownDelete?.name.orEmpty(),
                    ),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    lineHeight = 20.sp,
                )
                Spacer(modifier = Modifier.height(16.dp))
                // 两动作横排等宽（取消在左、删除在右），与 Dart `HyperosDialog` 的两动作行
                // 一致；改用 TextButton——原来两颗 surfaceVariant 实心按钮在深色下与对话框底
                // 同为 #242424，按钮边界直接消失，取消字色还是 40% 透明的
                // onSurfaceVariantActions（审核报告 P2 旧 :126）。
                // 确认钮是 **primary 实心**、不是红色：发布版此确认钮为 primary
                // （`lib/widgets/app_dialogs.dart` 的 `showAppConfirmDialog` 里
                // `destructiveConfirm` 默认 false ⇒ `HyperosDialogAction(isPrimary = true)`），
                // 而 `warehouse_custom_debug_screen.dart` 的 `_deleteRecord` 没有传
                // `destructiveConfirm`。红色水洗属磨砂按钮 destructive 分支（列表行 / 底部弹层用），
                // 不适用于对话框确认钮。
                // 写法取本仓弹层体系现成档 `ButtonDefaults.textButtonColorsPrimary()`
                // （`color = primary` 底色 + `onPrimary` 字色，同 `TimeSchemeManagementDialogs`
                // 的 `DialogActionRow` 非破坏性确认键）；取消键保持中性 TextButton，
                // 避免深色下两颗实心钮与对话框底同色糊成一片（审核报告 P2 旧 :126）。
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextButton(
                        modifier = Modifier.weight(1f),
                        text = WarehouseStrings.cancelAction.text,
                        onClick = { pendingDelete = null },
                    )
                    TextButton(
                        modifier = Modifier.weight(1f),
                        text = WarehouseStrings.deleteAction.text,
                        onClick = {
                            aiRequest?.authorize?.invoke()?.let { appSnackbar.show(it.message); return@TextButton }
                            val record = pendingDelete
                            pendingDelete = null
                            if (record != null) {
                                val deleted = runCatching { store.delete(record.id) }.getOrElse { error ->
                                    Log.w(
                                        CUSTOM_DEBUG_LOG_TAG,
                                        "delete failed id=${record.id}: ${error.message}",
                                    )
                                    false
                                }
                                if (deleted) {
                                    aiRequest?.recordCommitted?.invoke(com.mutx163.qingyu.pages.ai.AiOperationResult.Completed(
                                        com.mutx163.qingyu.core.MiniJson.encode(mapOf("status" to "debug_deleted", "id" to record.id))))
                                    records = runCatching { store.load() }.getOrDefault(
                                        records.filterNot { it.id == record.id },
                                    )
                                    appSnackbar.show(WarehouseStrings.deletedDebugRecord.filled("name", record.name))
                                } else {
                                    appSnackbar.show(WarehouseStrings.saveFailed.text)
                                }
                            }
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }
}
