package com.mutx163.qingyu.pages.import.warehouse

/**
 * 加速回放（P2 / N2 后半）：为快捷导入构造更短的回放路径——登录前缀 +
 * `navigate(scriptPageUrl)`，跳过登录后的菜单点击。
 *
 * 沿用旧版导航加速，登录输入只认账号、密码和验证码，保留登录后的表单操作。
 */

/**
 * 构造更短的回放路径；不划算或缺 `scriptPageUrl` 时原样返回 [originalSteps]。
 *
 * 不加速的情况：
 * - 没有可识别的登录输入，无从确定登录在哪一步结束；
 * - 登录后还有表单输入，直接打开脚本页无法还原筛选条件；
 * - 登录后的剩余步骤不足 2 步（跳不出多少，不值得冒回退风险）；
 * - 有 `scriptPageUrl` 但脱敏后不可用且与入口页相同之外的兜底路径也不适用（见下）。
 */
fun buildWarehouseAcceleratedMacroSteps(
    originalSteps: List<WarehouseMacroStep>,
    scriptPageUrl: String?,
    importUrl: String?,
): List<WarehouseMacroStep> {
    if (originalSteps.isEmpty()) return originalSteps

    val authPrefix = warehouseMacroAuthPrefixSteps(originalSteps)
    // 没有可识别的登录前缀 → 不能安全跳过任何东西。
    if (authPrefix.isEmpty()) return originalSteps
    if (originalSteps.drop(authPrefix.size).any {
            it.type == WarehouseMacroStepType.FILL_FIELD || it.type == WarehouseMacroStepType.WAIT_FOR_MANUAL_INPUT
        }
    ) return originalSteps
    val droppedStepCount = originalSteps.size - authPrefix.size
    // 登录后至少还剩 2 步，跳过才划算。
    if (droppedStepCount < 2) return originalSteps

    val sanitizedScriptPageUrl = sanitizeWarehouseScriptPageUrl(scriptPageUrl)
    val sanitizedImportUrl = sanitizeWarehouseScriptPageUrl(importUrl)

    // 优先显式脚本页（如成绩/课表 HTML）。入口页就是脚本页时只保留前缀：
    // 全量录制里登录后的导航是多余的。
    if (sanitizedScriptPageUrl != null) {
        if (sanitizedImportUrl != null && sanitizedImportUrl == sanitizedScriptPageUrl) {
            return authPrefix
        }
        return authPrefix +
            WarehouseMacroStep.navigate(sanitizedScriptPageUrl) +
            WarehouseMacroStep.delay(1000)
    }

    // 没有脚本页的旧宏：保留登录、丢掉其余（许多 API 型适配器在任意已登录页都能跑）。
    return authPrefix
}

/**
 * 从最后一次账号、密码或验证码输入，沿补充字段和等待找到其后的第一次点击
 * （含紧随 delay）。普通字段不能单独建立登录前缀，提交后的学期查询也不归入前缀。
 *
 * 登录动作以「填账号/密码（或等验证码）」收尾，随后一拍内通常有一次点提交；
 * 前缀取到这次点击为止，后面的菜单点击全部属于「登录后」。
 */
fun warehouseMacroAuthPrefixSteps(originalSteps: List<WarehouseMacroStep>): List<WarehouseMacroStep> {
    var lastAuthStepIndex = -1
    for (index in originalSteps.indices) {
        val step = originalSteps[index]
        if ((step.type == WarehouseMacroStepType.FILL_FIELD ||
                step.type == WarehouseMacroStepType.WAIT_FOR_MANUAL_INPUT) &&
            (step.fieldType == "username" || isSensitiveMacroFieldType(step.fieldType))
        ) {
            lastAuthStepIndex = index
        }
    }
    if (lastAuthStepIndex < 0) return emptyList()

    for (index in lastAuthStepIndex + 1 until originalSteps.size) {
        val type = originalSteps[index].type
        if (type == WarehouseMacroStepType.CLICK) {
            val endExclusive = index + 1 +
                if (originalSteps.getOrNull(index + 1)?.type == WarehouseMacroStepType.DELAY) 1 else 0
            return originalSteps.take(endExclusive)
        }
        if (type == WarehouseMacroStepType.DELAY ||
            type == WarehouseMacroStepType.FILL_FIELD ||
            type == WarehouseMacroStepType.WAIT_FOR_MANUAL_INPUT
        ) {
            continue
        }
        break
    }
    val trailingDelayCount = originalSteps.drop(lastAuthStepIndex + 1)
        .takeWhile { it.type == WarehouseMacroStepType.DELAY }.size
    return originalSteps.take(lastAuthStepIndex + 1 + trailingDelayCount)
}
