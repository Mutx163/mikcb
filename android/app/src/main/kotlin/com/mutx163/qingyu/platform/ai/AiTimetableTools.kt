package com.mutx163.qingyu.platform.ai

import android.content.Context
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.pages.ai.AiChanges
import com.mutx163.qingyu.pages.ai.AiHostActions
import com.mutx163.qingyu.pages.ai.AiToolProvider
import com.mutx163.qingyu.platform.KeystoreSecretCipher
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import com.mutx163.qingyu.platform.OkHttpWarehouseFetch
import com.mutx163.qingyu.platform.readWarehouseFetchOptions
import com.mutx163.qingyu.platform.AndroidTransferShareAdapter
import com.mutx163.qingyu.pages.transfer.DataTransferPackageLogic
import com.mutx163.qingyu.pages.transfer.TransferPackageRequest
import com.mutx163.qingyu.pages.transfer.TransferPackageResult
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeManagementStrings
import com.mutx163.qingyu.pages.ai.AiOperationResult
import com.mutx163.qingyu.share.TransferScope
import com.mutx163.qingyu.share.TransferChannel
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.AiExecutionContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun createAiTimetableTools(context: Context, repository: TimetableRepository, host: AiHostActions): List<AiToolProvider> {
    val cipher = KeystoreSecretCipher("qingyu_ai_operations")
    val changes = AiChanges(repository, cipher::encrypt, cipher::decrypt)
    val prefs = PrefsKeyValueStore(context.applicationContext)
    return listOf(AiCourseTools(repository, changes, host), AiProfileTools(repository, host),
        AiTimeSchemeTools(repository, host, changes) { schemeId ->
            val scheme = repository.snapshot.timeSchemes.first { it.id == schemeId }
            when (val built = DataTransferPackageLogic.build(repository.snapshot, TransferPackageRequest(
                scope = TransferScope.TIME_TEMPLATE, channel = TransferChannel.FILE,
                packageId = java.util.UUID.randomUUID().toString(), now = java.time.LocalDateTime.now(), selectedTimeSchemeIds = setOf(schemeId)))) {
                is TransferPackageResult.Failure -> AiOperationResult.Failed(built.code, built.code)
                is TransferPackageResult.Success -> when (val outcome = AndroidTransferShareAdapter(context.applicationContext).share(
                    built.fileName, built.json, TimeSchemeManagementStrings.timeSchemeShareText.filled("name", scheme.name),
                    TimeSchemeManagementStrings.timeSchemeShareSubject.text)) {
                    is AndroidTransferShareAdapter.Outcome.Failed -> AiOperationResult.Failed("ai_share_failed", outcome.failure.name)
                    is AndroidTransferShareAdapter.Outcome.Launched -> AiOperationResult.Completed(MiniJson.encode(
                        mapOf("status" to "external_started", "fileName" to outcome.fileName, "delivered" to null)))
                }
            }
        }, AiImportTools(repository, prefs, host),
        AiWarehouseTools(OkHttpWarehouseFetch(), host, { com.mutx163.qingyu.pages.import.warehouse.WarehouseImportPrefs(prefs).customImportUrl(it) }) { readWarehouseFetchOptions(prefs) }).map { provider ->
        object : AiToolProvider by provider {
            override suspend fun execute(name: String, arguments: Map<String, Any?>, context: AiExecutionContext) =
                withContext(Dispatchers.IO) { provider.execute(name, arguments, context) }
        }
    }
}
