package com.mutx163.qingyu.pages.import.warehouse

import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.core.MiniJson

/**
 * `qingyu_only/` 专属适配登记与标准适配的合并（Dart `mergeQingyuOnlyUpgrades` /
 * `_parseQingyuOnlyAdapterEntries` 的 Kotlin 接线，去 Flutter 化 P4-C 后补回主流程）。
 *
 * 规则与 Dart 一致：
 * - `qingyu_only/<目录>/adapters.yaml` 里声明的 `asset_js_path` 与标准条目是同一份上游脚本，
 *   只是多挂了 `time_schemes_file`；合并到同脚本的**标准条目**上，不让用户二选一；
 * - 若专属条目自身的 `adapter_id` 在标准列表里已存在（撞 ID），不合并（保守不串条目）；
 * - 没合并掉的专属条目（不同 `adapter_id` 且未撞标准 ID）作为新适配器追加进列表，
 *   `isQingyuOnly = true`、`timeSchemesFile` 原样保留。
 */
fun parseQingyuOnlyAdapters(
    content: String,
    school: WarehouseSchoolEntry,
): List<WarehouseAdapterEntry> {
    val rows = WarehouseYamlList.parse(content, topLevelKey = "adapters")
    return rows.map { row ->
        WarehouseAdapterEntry(
            id = row["adapter_id"].orEmpty(),
            name = row["adapter_name"].orEmpty(),
            script = row["asset_js_path"].orEmpty(),
            description = row["description"].orEmpty(),
            category = row["category"].orEmpty().ifEmpty { "BACHELOR_AND_ASSOCIATE" },
            maintainer = row["maintainer"].orEmpty(),
            importUrl = row["import_url"].orEmpty(),
            schoolCode = school.id,
            sha256 = row["sha256"].orEmpty(),
            timeSchemesFile = row["time_schemes_file"].orEmpty(),
            isQingyuOnly = true,
        )
    }.filter { it.id.isNotEmpty() && it.script.isNotEmpty() }
        .distinctBy { it.id }
}

/** Dart `mergeQingyuOnlyUpgrades`：把专属增强并进同脚本的标准条目；其余不撞 ID 的专属条目追加。 */
fun mergeQingyuOnlyUpgrades(
    standard: List<WarehouseAdapterEntry>,
    extras: List<WarehouseAdapterEntry>,
): List<WarehouseAdapterEntry> {
    if (extras.isEmpty()) return standard

    val upgrades = mutableMapOf<String, WarehouseAdapterEntry>()
    val mergedIndices = mutableSetOf<Int>()

    for (i in extras.indices) {
        val extra = extras[i]
        if (extra.script.isEmpty()) continue
        if (standard.any { it.id == extra.id }) continue
        val targets = standard.filter { it.script == extra.script && it.id !in upgrades }
        if (targets.isEmpty() || extra.timeSchemesFile.isEmpty()) continue
        for (target in targets) {
            upgrades[target.id] = target.copy(
                timeSchemesFile = extra.timeSchemesFile,
                isQingyuOnly = true,
            )
        }
        mergedIndices.add(i)
    }

    return standard.map { upgrades[it.id] ?: it } +
        extras.filterIndexed { i, extra ->
            i !in mergedIndices && standard.none { it.id == extra.id }
        }
}

/** 同目录文件名守卫（对齐 Dart `fetchQingyuOnlyText` 的目录穿越检查）。 */
fun isSafeQingyuOnlyRelativeName(name: String): Boolean =
    name.isNotEmpty() && !name.contains('/') && !name.contains('\\') && !name.contains("..")

/**
 * 课程成功落库后应用 `qingyu_only` 教学楼/校区作息的纯入口（供宿主在 IO 线程调用）。
 *
 * 不抛异常：`jsonText` 为 null/空白返回 `null`（本校无专属配置）；解析失败返回
 * [QingyuOnlyApplyResult.Skipped]；写盘问题返回 [QingyuOnlyApplyResult.Failed]。
 * 任何非 [QingyuOnlyApplyResult.Applied] 的结果都不破坏已导入的课程。
 */
fun applyQingyuOnlyTimeSchemesJson(
    repository: TimetableRepository,
    jsonText: String?,
    scriptSections: List<com.mutx163.qingyu.core.SectionTime>,
    schoolId: String,
    beforeWrite: () -> String? = { null },
    onSaved: (String, Map<String, Any?>) -> Unit = { _, _ -> },
): QingyuOnlyApplyResult? {
    if (jsonText.isNullOrBlank()) return null
    val parsed = try {
        QingyuOnlyTimeSchemesLogic.parse(MiniJson.tryParse(jsonText))
    } catch (e: QingyuOnlyTimeSchemesException) {
        return QingyuOnlyApplyResult.Skipped(e.code)
    } catch (e: Exception) {
        return QingyuOnlyApplyResult.Skipped("qingyu_only_time_schemes_format")
    }
    return try {
        QingyuOnlyTimeSchemesApplier.apply(
            repository = repository,
            schemes = parsed,
            scriptSections = scriptSections,
            schoolId = schoolId,
            beforeWrite = beforeWrite,
            onSaved = onSaved,
        )
    } catch (e: java.util.concurrent.CancellationException) {
        throw e
    } catch (e: Exception) {
        QingyuOnlyApplyResult.Failed("qingyu_only_apply_exception")
    }
}
