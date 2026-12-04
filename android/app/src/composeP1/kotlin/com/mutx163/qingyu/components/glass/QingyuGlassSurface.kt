package com.mutx163.qingyu.components.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.core.GlassSpec
import com.mutx163.qingyu.core.GlassSpecResolver
import com.mutx163.qingyu.core.HomeMaterialRenderSpec
import com.mutx163.qingyu.core.dockGlassTuning
import com.mutx163.qingyu.theme.QingyuTheme
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.colorControls
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.EdgeLightSource
import top.yukonga.miuix.kmp.material.EdgeStroke
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.GlassStyle
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 全站玻璃面的**唯一渲染实现**（2026-11-03，2026-12 改用官方 miuix 0.9.5 玻璃组件）。
 *
 * ## 规矩
 *
 * 除本文件外，任何页面 / 组件都不得直接调用 [glassPanel]、[drawBackdrop]、[blur]、
 * [colorControls]。调用方只给：
 *
 * 1. [spec]：口径唯一来源（`GlassSpecResolver.resolve` 的产物）；
 * 2. [backdrop]：采样源（全站统一为「壁纸 + 页面内容」的合成层；只录内容不含壁纸
 *    会在静止时糊空气，只录壁纸则折射看不出——见 TimetableWeekPage.bandGlassSource）；
 * 3. 形状与几何（形状差异属几何，不是配方）。
 *
 * 这样「同一份参数 ⇒ 同一效果」才有落地点：参数只在 [spec] 里被解释一次。
 *
 * ## 两条实现路径
 *
 * - **官方玻璃**：形状是圆角（[CornerBasedShape]，含圆形 / 药丸 / 圆角矩形）时，直接走官方
 *   [glassPanel] + [GlassMaterial]：[GlassSpec.blurSigmaDp] 映射成材质的模糊半径，
 *   [GlassSpec.rimStrength] / [GlassSpec.rimWidthDp] 映射成官方 [EdgeStroke] 边光。
 *   折射、染色、饱和度由官方材质自行完成。
 * - **官方底层效果链**：形状不是圆角（如 [RectangleShape]，顶栏通栏带就是这种）时，退回官方
 *   [drawBackdrop] + [blur] / [colorControls]。这条路径没有折射与边光。
 *
 * ## 降级
 *
 * 调用方在设备不支持 RuntimeShader 时不应传 [backdrop]（传了也画不出），
 * 而是直接画压色 + 描边——见各调用点的统一退化分支。
 */
@Composable
fun QingyuGlassSurface(
    backdrop: Backdrop,
    spec: GlassSpec,
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
    /**
     * 采样 padding（dp）：0 = 用 miuix 按模糊自动抬的量。
     *
     * 只有退回 [drawBackdrop] 的那条路径会用到它（官方折射会把采样层自己撑起来）。
     * 玻璃坞那边固定 40dp（`GlassDockGeometry.SamplingPaddingReachDp`），
     * 顶栏带同样传 40，别让两处各写一个。
     */
    samplingPaddingDp: Float = 0f,
    tintBrush: Brush? = null,
    onDrawSurface: (DrawScope.() -> Unit)? = null,
    content: @Composable () -> Unit = {},
) {
    Box(
        modifier = modifier.qingyuGlassPanel(
            backdrop = backdrop,
            spec = spec,
            shape = shape,
            samplingPaddingDp = samplingPaddingDp,

            tintBrush = tintBrush,
            onDrawSurface = onDrawSurface,
        ),
    ) {
        content()
    }
}

/**
 * 玻璃渲染本体（[QingyuGlassSurface] 与课程卡共用的一份实现）。
 *
 * 返回的 Modifier 按「模糊面 → 染色 → 内容」的顺序绘制：染色层排在玻璃之后，
 * 因此压色压在模糊结果上、字与图标再压在染色上，与官方组件的内容排序一致。
 */
@Composable
internal fun Modifier.qingyuGlassPanel(
    backdrop: Backdrop,
    spec: GlassSpec,
    shape: Shape,
    samplingPaddingDp: Float = 0f,
    tintBrush: Brush? = null,
    onDrawSurface: (DrawScope.() -> Unit)? = null,
): Modifier {
    val density = LocalDensity.current
    val dark = isSystemInDarkTheme()
    // ── 参数硬保护（2026-11-16 P0）──
    // 任何非有限值（NaN / ±Inf）或负值，一旦进 shader 就是非法采样地址 —— 真机表现是
    // RenderThread SIGSEGV（SEGV_ACCERR），不是 Java 异常，堆栈里看不到我们。
    // 这里统一按「这一项不启用」处理（0），并把采样 padding 钳到 0..64dp。
    fun safe(value: Float): Float = if (value.isFinite() && value > 0f) value else 0f
    val safeBlurDp = safe(spec.blurSigmaDp)
    val safePaddingDp = safe(samplingPaddingDp).coerceAtMost(64f)
    val surfaceOverlay: Modifier = when {
        tintBrush != null -> Modifier.background(tintBrush, shape)
        onDrawSurface != null -> Modifier.drawBehind(onDrawSurface)
        else -> Modifier
    }
    val glassShape = (shape as? CornerBasedShape)?.toGlassShape()

    if (glassShape != null) {
        return this
            .glassPanel(
                backdrop = backdrop,
                shape = glassShape,
                // 折射作用带 / 位移映射到官方边缘几何（沿形状边界的玻璃厚度与反射位移）。
                style = glassStyleFor(spec, dark),
                // 模糊半径取 spec；染色 / 饱和度沿用官方薄玻璃材质的色层叠法。
                material = GlassMaterials.puredThinGlass(dark).copy(blurRadius = safeBlurDp.dp),
                stroke = spec.toEdgeStroke(),
                // 投影由调用方自己决定（卡片 / 胶囊各有自己的阴影口径），这里不叠。
                shadow = null,
                shading = true,
            )
            .then(surfaceOverlay)
    }

    val blurRadiusPx = with(density) { safeBlurDp.dp.toPx() }
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            // 采样要够大：先按调用方的要求抬采样层，再 blur（同官方「先抬再糊」的口径）。
            if (safePaddingDp > 0f) {
                padding = maxOf(padding, with(density) { safePaddingDp.dp.toPx() })
            }
            if (safeBlurDp > 0f) {
                blur(blurRadiusPx)
                if (spec.vibrancy > 1f) colorControls(saturation = spec.vibrancy)
            }
        },
        onDrawSurface = when {
            tintBrush != null -> {
                { drawRect(tintBrush) }
            }
            onDrawSurface != null -> onDrawSurface
            else -> null
        },
    )
}

/**
 * 折射作用带 / 位移映射成官方 [GlassStyle] 的 [top.yukonga.miuix.kmp.material.GlassEdge]：
 * 两者都按 [GlassDefaults.SourceDensity] 折算成官方口径的像素量，随屏幕密度等比缩放。
 * 色散在官方材质里没有独立旋钮，由材质的折射自行决定。
 */
private fun glassStyleFor(spec: GlassSpec, dark: Boolean): GlassStyle {
    val base = GlassDefaults.style(dark)
    // 与 blur 同一套硬保护：非有限值 / 非正值直接按 0 处理，别让它们进着色器。
    val thickness = spec.refractionAmountDp.takeIf { it.isFinite() && it > 0f } ?: 0f
    val reflectOffset = spec.refractionBandDp.takeIf { it.isFinite() && it > 0f } ?: 0f
    return base.copy(
        edge = base.edge.copy(
            thickness = thickness * GlassDefaults.SourceDensity,
            reflectOffset = reflectOffset * GlassDefaults.SourceDensity,
        ),
    )
}

/** 圆角形状转官方 [GlassShape]：四个角尺寸直接取，官方会连同圆角平滑一起处理。 */
private fun CornerBasedShape.toGlassShape(): GlassShape =
    GlassShape(topStart, topEnd, bottomEnd, bottomStart)

/**
 * 边光：把 [GlassSpec] 的强度 / 宽度映射成官方 [EdgeStroke]。
 *
 * 强度沿用 `glassRimAlpha` 的口径（出厂 0.2 ⇒ 0.75），为 0 时干脆不画，
 * 避免给本来就是磨砂档的表面凭空加一圈亮棱。
 */
private fun GlassSpec.toEdgeStroke(): EdgeStroke? {
    if (rimStrength <= 0f || rimWidthDp <= 0f) return null
    val alpha = glassRimAlpha(rimStrength)
    return EdgeStroke(
        width = rimWidthDp.dp,
        bevel = 1.2.dp,
        color = Color.White.copy(alpha = 0.10f * alpha),
        primary = EdgeLightSource(0.2f, 0.5f, 0f, Color.White.copy(alpha = 0.6f * alpha)),
        secondary = EdgeLightSource(0.5f, 0.95f, -0.5f, Color.White.copy(alpha = 0.3f * alpha)),
    )
}

// ─────────────────────────────────────────────────────────────────────────────
// IDE 预览（2026-11-10 组件预览补齐批）：一屏档 400×900、预览名中文。
// 采样源用一层 layer backdrop（全站「页面内容合成层」的对位），只给 IDE 看玻璃面形态，
// 不进业务路径；真机由调用方按设备 shader 能力决定是否走玻璃。
// ─────────────────────────────────────────────────────────────────────────────

private val PreviewGlassSpec: GlassSpec =
    GlassSpecResolver.resolve(HomeMaterialRenderSpec().dockGlassTuning())

@Suppress("unused")
@Preview(name = "1 玻璃面", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun QingyuGlassSurfacePreview() {
    QingyuPageTheme {
        val pageBackground = Color(QingyuTheme.scaffoldBackground(false))
        val backdrop = rememberLayerBackdrop {
            drawRect(pageBackground)
            drawContent()
        }
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .matchParentSize()
                    .layerBackdrop(backdrop)
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                repeat(5) { index ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(88.dp)
                            .background(
                                Color(QingyuTheme.primary(dark = false)).copy(alpha = 0.15f + index * 0.06f),
                            ),
                    )
                }
            }
            QingyuGlassSurface(
                backdrop = backdrop,
                spec = PreviewGlassSpec,
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp)
                    .height(160.dp),
                shape = RoundedCornerShape(24.dp),
                tintBrush = SolidColor(Color.White.copy(alpha = 0.25f)),
            ) {
                Box(modifier = Modifier.padding(16.dp)) {
                    Text(text = "玻璃面", style = MiuixTheme.textStyles.body2)
                }
            }
        }
    }
}
