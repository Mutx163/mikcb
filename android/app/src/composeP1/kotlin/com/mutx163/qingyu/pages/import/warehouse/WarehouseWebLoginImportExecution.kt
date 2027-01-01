package com.mutx163.qingyu.pages.import.warehouse

import android.content.Context
import android.util.Log
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.pages.import.ImportConfirmation
import com.mutx163.qingyu.pages.import.ImportFlowModel
import com.mutx163.qingyu.pages.import.ImportRandomColorStore
import com.mutx163.qingyu.pages.import.ImportReviewDraft
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import com.mutx163.qingyu.transfer.MAX_ALLOWED_SEMESTER_WEEK_COUNT
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class WarehouseCoursesImportSession(
    val draft: ImportReviewDraft,
    val randomColorsEnabled: Boolean,
    val receivedCount: Int,
    val droppedCount: Int,
    val weeksTrimmedCount: Int,
)

/** 完成提示（Done 文案口径与旧写回层一致，计数来自本次会话）。 */
internal fun warehouseCoursesImportDoneMessages(plan: WarehouseCoursesImportSession, importedCount: Int): List<String> {
    val messages = mutableListOf<String>()
    messages.add(
        when {
            importedCount == 0 -> WarehouseStrings.importNoCourseChanges.text
            !plan.draft.showImportChoice || plan.draft.replaceExisting ->
                WarehouseStrings.importOverwriteCount.filled("count", importedCount.toString())
            else -> WarehouseStrings.importUpdatedCount.filled("count", importedCount.toString())
        },
    )
    if (plan.droppedCount > 0) {
        messages.add(
            WarehouseStrings.importCourseRecordsDropped.filled(
                "imported" to plan.receivedCount.toString(),
                "dropped" to plan.droppedCount.toString(),
            ),
        )
    }
    if (plan.weeksTrimmedCount > 0) {
        messages.add(
            WarehouseStrings.importCourseWeeksTrimmed.filled("count", plan.weeksTrimmedCount.toString()),
        )
    }
    return messages
}

internal fun parseWarehouseCoursesImport(
    context: Context,
    payload: String,
    writer: ImportConfirmation,
    config: WarehouseCourseConfigResolution?,
    firstWeek: Int?,
    recorded: Map<String, Any?>?,
): WarehouseCoursesImportSession? {
    val decoded = MiniJson.tryParse(payload)
    if (decoded !is List<*>) return null
    var dropped = 0
    var trimmed = 0
    val courses = WarehouseCourseImportLogic.parse(
        rawCourses = decoded,
        idFactory = { UUID.randomUUID().toString() },
        unknownTeacher = WarehouseStrings.unknownTeacher.text,
        unknownLocation = WarehouseStrings.unknownLocation.text,
        maxWeek = MAX_ALLOWED_SEMESTER_WEEK_COUNT,
    ) { reason, _, _ ->
        when (reason) {
            WarehouseCourseImportLogic.SkipReason.MALFORMED,
            WarehouseCourseImportLogic.SkipReason.UNUSABLE,
            -> dropped += 1

            WarehouseCourseImportLogic.SkipReason.PARTIAL_WEEKS -> trimmed += 1
        }
    }
    val colors = ImportRandomColorStore(PrefsKeyValueStore(context)).snapshot()
    val draft = WarehouseCoursesImportApply.review(
        writer, ImportFlowModel.coursesWithOptionalRandomColors(courses, colors),
        config, firstWeek, recorded,
    ) ?: return null
    return WarehouseCoursesImportSession(draft, colors.enabled, courses.size + dropped, dropped, trimmed)
}

internal suspend fun applyWarehouseImportedTimeSchemes(
    repository: TimetableRepository,
    service: WarehouseRepositoryService,
    school: WarehouseSchoolEntry,
    adapter: WarehouseAdapterEntry,
    importedSections: List<SectionTime>,
    authorizeWrite: () -> String?,
    recordStep: (String, String, Map<String, Any?>) -> Unit,
) {
    // 轻屿专属教学楼/校区作息：必须在课程落库之后套用（课程教室分组据此把每门课分到对应作息）。
    // 必须在 onImported() 离开页面前完成；失败只记日志，绝不把已成功导入的课程翻成失败。
    val qingyuOnlyFile = adapter.timeSchemesFile
    if (qingyuOnlyFile.isNotEmpty()) {
        try {
            val scriptSections = importedSections.ifEmpty {
                repository.snapshot.settings.sections
            }
            val qoResult = withContext(Dispatchers.IO) {
                val fetched = service.fetchQingyuOnlyFile(school, qingyuOnlyFile)
                if (fetched is WarehouseLoad.Failed) {
                    recordStep("school_time_schemes", "failed", mapOf("code" to fetched.code))
                    return@withContext QingyuOnlyApplyResult.Failed(fetched.code)
                }
                applyQingyuOnlyTimeSchemesJson(
                    repository = repository,
                    jsonText = (fetched as WarehouseLoad.Ok).value,
                    scriptSections = scriptSections,
                    schoolId = school.id,
                    beforeWrite = { authorizeWrite() },
                    onSaved = { step, details -> recordStep("school_time_schemes:$step", "saved", details) },
                ).also { applied ->
                    when (applied) {
                        is QingyuOnlyApplyResult.Applied -> recordStep("school_time_schemes", "saved",
                            mapOf("campusId" to applied.campusId, "schemeCount" to applied.schemeCount, "groupCount" to applied.groupCount))
                        is QingyuOnlyApplyResult.Skipped -> recordStep("school_time_schemes", "skipped", mapOf("code" to applied.code))
                        is QingyuOnlyApplyResult.Failed -> recordStep("school_time_schemes", "failed", mapOf("code" to applied.code))
                        null -> recordStep("school_time_schemes", "skipped", emptyMap())
                    }
                }
            }
            Log.i(
                "WarehouseWebLogin",
                "qingyu_only time schemes result=${qoResult?.javaClass?.simpleName ?: "null"}",
            )
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            recordStep("school_time_schemes", "failed", mapOf("code" to "qingyu_only_apply_exception"))
            Log.w("WarehouseWebLogin", "qingyu_only time schemes skipped: ${error.javaClass.simpleName}")
        }
    }
}

internal suspend fun injectWarehouseAdapterScript(
    controller: WarehouseWebViewController,
    service: WarehouseRepositoryService,
    school: WarehouseSchoolEntry,
    adapter: WarehouseAdapterEntry,
    fetchOptions: WarehouseFetchOptions,
    debugScript: String?,
    evalJsNormalized: suspend (String) -> String?,
    isCurrent: () -> Boolean,
    onInjecting: (String) -> Unit,
    onInjected: () -> Unit,
    endScriptWindow: (String) -> Unit,
    finishPlaybackWaitingWithError: (String) -> Unit,
    showMessage: (String) -> Unit,
) {
    // 时刻 B：网页里的上一轮脚本可能还活着。取消回放只停宿主侧的计时与 stage，
    // **网页里没有取消原语** —— 旧脚本仍在抓数据、仍可能自己弹原生对话框。
    // 此时直接注入 = 同一页面两个脚本实例并发跑：
    //   ① 各回一条 courses，`coursesSession` 在解析窗口内挡不住第二条；
    //   ② 两个实例各弹一次 confirm，第二条会被「同刻已有挂起」的兜底**自动答 true**
    //      —— 用户从没见过的那句确认被原生替他点了。
    // 所以注入前先问网页里的运行哨兵（wrapper 置位、脚本收尾时复位），为真就跳过本轮。
    if (evalJsNormalized(WAREHOUSE_IMPORT_RUNNING_PROBE_JS) == "true") {
        Log.w("WarehouseWebLogin", "execute import skipped: previous script instance still running")
        val message = WarehouseStrings.courseImportScriptStillRunning.text
        WarehouseImportLogLifecycle.recordFailure("script.previous-instance-running")
        WarehouseImportLogLifecycle.failIfOpen("previous-script-running")
        endScriptWindow(message)
        // 回放等课程阶段的「上一轮脚本还活着」也是失败出口之一：
        // 只弹 toast 的话覆盖层会一直转（W1 / P0-1 同类）。
        finishPlaybackWaitingWithError(message)
        showMessage(message)
        return
    }
    val loaded = withContext(Dispatchers.IO) {
        debugScript?.let { WarehouseLoad.Ok(it, "custom-debug", 0) } ?: service.loadAdapterScript(school, adapter)
    }
    if (!isCurrent()) return
    when (loaded) {
        is WarehouseLoad.Ok -> {
            // 对齐 Dart：脚本外面要包一层 AndroidBridge / shiguangBridge 垫片，
            // 否则上游脚本找不到桥对象会直接抛错。
            onInjecting(controller.liveUrl().orEmpty())
            controller.injectJavaScript(
                warehouseImportScriptWrapper(
                    script = loaded.value,
                    confirmText = WarehouseStrings.confirmImportAction.text,
                ),
            )
            // 执行预算：脚本挂死时必须有反馈，且要能把 stage 放回
            // LOADED（否则用户连重试都被闸门拒掉）。
            onInjected()
        }

        is WarehouseLoad.Failed -> {
            Log.w(
                "WarehouseWebLogin",
                "adapter script load failed code=${loaded.code} attempts=${loaded.attempts}",
            )
            // 脚本没拉下来 = 这一轮的真实失败原因，必须进日志（以前只有 Log.w，
            // 用户导出后只看得到 table 头和一个 running）。
            WarehouseImportLogLifecycle.recordFailure(
                "script.load-failed",
                "detail" to loaded.code,
                "attempts" to loaded.attempts.toString(),
            )
            WarehouseImportLogLifecycle.failIfOpen("script-load-failed")
            // 拉脚本失败也走统一收尾：stage 回到 LOADED（页面本身是好的），
            // 网络恢复后用户可以直接再点一次，不用先刷新页面。
            //
            // 文案带出**试过哪些源**（2026-11-10 用户报「不知道选了哪个」）：
            // attempts + 偏好快照能还原「GitHub 直连 / GitCode 渠道 + N 个镜像」，
            // 比原来那句光秃秃的「脚本执行失败」能指导处置（换网络还是换渠道）。
            val message = warehouseScriptLoadFailedMessage(fetchOptions, loaded.attempts)
            endScriptWindow(message)
            // 回放等课程阶段拉脚本失败：覆盖层收掉再提示（以前只 toast，
            // 覆盖层永远停在「正在执行导入脚本」——W1 / P0-1 第 1 条）。
            finishPlaybackWaitingWithError(message)
            showMessage(message)
        }
    }
}
