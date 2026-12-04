package com.mutx163.qingyu.components.glass

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.pages.settings.LiquidGlassTuning
import top.yukonga.miuix.kmp.material.EdgeLightSource
import top.yukonga.miuix.kmp.material.EdgePeak
import top.yukonga.miuix.kmp.material.EdgeStroke

/**
 * 全站玻璃边缘高光（specular）的**唯一来源**。
 *
 * miuix 0.9.5 起 `blur.highlight` 已移除，边光改由官方 [EdgeStroke] + `Modifier.edgeStroke` 绘制。
 * 参数与旧 BloomStroke 一一对应：`innerBlurRadius` → `bevel`，`dualPeak` → [EdgePeak.Dual]。
 *
 * 底栏与课卡引用同一份，避免「同一材质参数、一处有边光一处没有」。
 */
internal val GlassDockSpecular: EdgeStroke = EdgeStroke(
    width = 1.dp,
    bevel = 2.0.dp,
    color = Color.White.copy(alpha = 0.12f),
    primary = EdgeLightSource(0.5f, -0.3f, -0.05f, color = Color.White, intensity = 1f),
    secondary = EdgeLightSource(0.5f, 0.8f, -0.5f, color = Color.White, intensity = 0.4f),
    peak = EdgePeak.Dual,
)

/**
 * 边光强度：出厂 `liquidRimStrength = 0.2` 对应原来的 0.75 alpha；旋钮拉到 0 = 完全不要边光。
 *
 * 底栏与课卡**同一口径**（都取 `material.liquidRimStrength`）。`rimStrength == null`
 * （拿不到材质快照）时按出厂值走，即 0.75。
 */
internal fun glassRimAlpha(rimStrength: Float?): Float {
    val defaultRimStrength = LiquidGlassTuning.DEFAULT_RIM_STRENGTH.toFloat()
    return (0.75f * ((rimStrength ?: defaultRimStrength) / defaultRimStrength)).coerceIn(0f, 1f)
}
