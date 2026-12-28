package com.mutx163.qingyu.components.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.mutx163.qingyu.components.liquid.lens
import com.mutx163.qingyu.components.liquid.vibrancy
import com.mutx163.qingyu.core.GlassSpec
import com.mutx163.qingyu.core.GlassSpecResolver
import com.mutx163.qingyu.core.HomeMaterialRenderSpec
import com.mutx163.qingyu.core.dockGlassTuning
import com.mutx163.qingyu.theme.QingyuTheme
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlurEffect
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.EdgeStroke
import top.yukonga.miuix.kmp.material.edgeStroke
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 全站玻璃面的**唯一渲染实现**（2026-11-03；2026-12-04 去掉自研纵向渐隐着色器）。
 *
 * ## 规矩
 *
 * 除本文件外，任何页面 / 组件都不得直接调用 `drawBackdrop`、`blur`、`lens`、
 * `vibrancy`、`progressiveTextureBlurEffect`。调用方只给：
 *
 * 1. [spec]：口径唯一来源（`GlassSpecResolver.resolve` 的产物）；
 * 2. [backdrop]：采样源（全站统一为「壁纸 + 页面内容」的合成层；只录内容不含壁纸
 *    会在静止时糊空气，只录壁纸则折射看不出——见 TimetableWeekPage.bandGlassSource）；
 * 3. 形状与几何（形状差异属几何，不是配方）。
 *
 * 这样「同一份参数 ⇒ 同一效果」才有落地点：参数只在 [spec] 里被解释一次。
 *
 * ## 两种模式
 *
 * - [progressive] = null：均匀模糊（坞 / 浮钮 / 卡片）；
 * - [progressive] != null：官方渐进档（[progressiveTextureBlurEffect] + [ProgressiveBlur]，顶强底清）。
 *
 * 页面顶栏的渐进模糊由官方 [top.yukonga.miuix.kmp.glass.GlassTopAppBar] 的
 * `progressiveBlur` 负责，不在本文件另写渐隐着色器。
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
     * 采样 padding（dp）：0 = 用 miuix 按模糊/折射自动抬的量。
     *
     * `lens()` 会把采样点朝形状**外**推一个位移量，采样层不够大时那圈像素取不到，
     * 观感就是「折射拉满没反应」。玻璃坞那边固定 40dp（`GlassDockGeometry.SamplingPaddingReachDp`），
     * 顶栏带同样传 40，别让两处各写一个。
     */
    samplingPaddingDp: Float = 0f,
    progressive: ProgressiveBlur? = null,
    tintBrush: Brush? = null,
    /** 边缘高光；0.9.5 起由 [edgeStroke] 叠在玻璃面上，不再塞进 drawBackdrop。 */
    highlight: EdgeStroke? = null,
    highlightAlpha: Float = 1f,
    onDrawSurface: (DrawScope.() -> Unit)? = null,
    content: @Composable () -> Unit = {},
) {
    Box(
        modifier = modifier.qingyuGlassPanel(
            backdrop = backdrop,
            spec = spec,
            shape = shape,
            samplingPaddingDp = samplingPaddingDp,
            progressive = progressive,
            tintBrush = tintBrush,
            highlight = highlight,
            highlightAlpha = highlightAlpha,
            onDrawSurface = onDrawSurface,
        ),
    ) {
        content()
    }
}

/**
 * 液态玻璃渲染本体（[QingyuGlassSurface] / 浮钮等共用）：`drawBackdrop` + `lens` / `vibrancy`，
 * 边光走官方 [edgeStroke]。渐进模糊只走官方 [progressiveTextureBlurEffect]。
 */
@Composable
internal fun Modifier.qingyuGlassPanel(
    backdrop: Backdrop,
    spec: GlassSpec,
    shape: Shape,
    samplingPaddingDp: Float = 0f,
    progressive: ProgressiveBlur? = null,
    tintBrush: Brush? = null,
    highlight: EdgeStroke? = null,
    highlightAlpha: Float = 1f,
    onDrawSurface: (DrawScope.() -> Unit)? = null,
): Modifier {
    val density = LocalDensity.current
    // ── 参数硬保护（2026-11-16 P0）──
    // 任何非有限值（NaN / ±Inf）或负值，一旦进 shader 就是非法采样地址 —— 真机表现是
    // RenderThread SIGSEGV（SEGV_ACCERR），不是 Java 异常，堆栈里看不到我们。
    // 这里统一按「这一项不启用」处理（0），并把采样 padding 钳到 0..64dp。
    fun safe(value: Float): Float = if (value.isFinite() && value > 0f) value else 0f
    val safeBlurDp = safe(spec.blurSigmaDp)
    val safeBandDp = safe(spec.refractionBandDp)
    val safeAmountDp = safe(spec.refractionAmountDp)
    val safePaddingDp = safe(samplingPaddingDp).coerceAtMost(64f)
    val blurRadiusPx = with(density) { safeBlurDp.dp.toPx() }
    val refractionBandPx = with(density) { safeBandDp.dp.toPx() }
    val refractionAmountPx = with(density) { safeAmountDp.dp.toPx() }
    return this
        .drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                // 采样要够大：lens 会朝形状外取像素（与底栏同一条口径，先抬再 blur）。
                if (safePaddingDp > 0f) {
                    padding = maxOf(padding, with(density) { safePaddingDp.dp.toPx() })
                }
                if (safeBlurDp > 0f) {
                    if (progressive != null) {
                        // 渐进档：官方 progressiveTextureBlurEffect（顶强底清）。
                        progressiveTextureBlurEffect(
                            blurRadiusX = safeBlurDp,
                            gradient = progressive,
                            colors = BlurColors(saturation = spec.vibrancy),
                        )
                    } else {
                        blur(blurRadiusPx)
                        if (spec.vibrancy > 1f) vibrancy(spec.vibrancy)
                    }
                }
                if (refractionBandPx > 0f && refractionAmountPx > 0f &&
                    refractionBandPx.isFinite() && refractionAmountPx.isFinite()
                ) {
                    lens(
                        refractionHeight = refractionBandPx,
                        refractionAmount = refractionAmountPx,
                        chromaticAberration = spec.dispersion,
                    )
                }
            },
            onDrawSurface = when {
                tintBrush != null -> {
                    { drawRect(tintBrush) }
                }
                onDrawSurface != null -> onDrawSurface
                else -> null
            },
            progressiveGradient = progressive,
        )
        .then(
            if (highlight != null && highlightAlpha > 0f) {
                Modifier.edgeStroke(shape = shape, stroke = highlight, alpha = highlightAlpha)
            } else {
                Modifier
            },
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
        val backdrop = rememberLayerBackdrop(backgroundColor = pageBackground)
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
                highlight = GlassDockSpecular,
            ) {
                Box(modifier = Modifier.padding(16.dp)) {
                    Text(text = "玻璃面", style = MiuixTheme.textStyles.body2)
                }
            }
        }
    }
}
