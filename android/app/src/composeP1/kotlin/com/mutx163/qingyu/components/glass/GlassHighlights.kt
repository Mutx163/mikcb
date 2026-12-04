package com.mutx163.qingyu.components.glass

import com.mutx163.qingyu.pages.settings.LiquidGlassTuning

/**
 * 边光强度：出厂 `liquidRimStrength = 0.2` 对应原来的 0.75 alpha；旋钮拉到 0 = 完全不要边光。
 *
 * 底栏与课卡**同一口径**（都取 `material.liquidRimStrength`）。`rimStrength == null`
 * （拿不到材质快照）时按出厂值走，即 0.75。
 *
 * 纯函数：只做比例换算，不读任何表面上下文。边光本身由官方 `EdgeStroke` 承载，
 * 这里只负责把强度换成 alpha。
 */
internal fun glassRimAlpha(rimStrength: Float?): Float {
    val defaultRimStrength = LiquidGlassTuning.DEFAULT_RIM_STRENGTH.toFloat()
    return (0.75f * ((rimStrength ?: defaultRimStrength) / defaultRimStrength)).coerceIn(0f, 1f)
}
