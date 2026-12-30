package com.mutx163.qingyu.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.glass.qingyuGlassPanel
import com.mutx163.qingyu.core.GlassSpecResolver
import com.mutx163.qingyu.core.HomeMaterialRenderSpec
import com.mutx163.qingyu.core.SurfaceMaterialState
import com.mutx163.qingyu.core.dockGlassTuning
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 「今」悬浮胶囊（日视图「回今日」/ 周视图「回本周」共用的唯一实现）。
 *
 * ## 形态
 *
 * 用户口径是「玻璃胶囊上的一个『今』」——不是圆形/圆球，也不是实心色块，**更不是
 * 「回今日 / 回本周」+ 定位图标的宽条**：这颗钮是用户特意设计的单字形态，只放一个字。
 * 2026-11-10 迁移退化审计曾给它加过定位图标与全文字，用户当天报坏
 * （「我特意设计的，今字」）——本件按用户设计意图回退，**有意偏离发布版**。
 *
 * | 层 | 做法 | 缺了会怎样 |
 * |---|---|---|
 * | 底 | 共享玻璃件 [qingyuGlassPanel]（液态 `drawBackdrop` + `lens`） | 只剩一块蒙雾的半透明塑料片，没有折射与边缘厚度 |
 * | 染色 | 主题主色 `primary × liquidTintAlpha` | 玻璃退化成灰色 |
 * | 亮棱 | 官方 `EdgeStroke` 边光（由玻璃件按 spec 生成） | 胶囊与背景之间没有一条能读作「玻璃边缘」的细光 |
 * | 投影 | `dropShadow`（主色 40%、10dp、下移 4dp） | 钮像贴在卡片上，浮不起来 |
 * | 字 | `title3`（20sp）+ `shiftWeight(MEDIUM)`，主题 `onPrimary` | 小一号的字会让胶囊显得又矮又空 |
 *
 * 材质档跟随**玻璃坞**（`material.dock`），不是课卡：浮钮与底栏是同一族控件。
 * `FROST` 与 `LIQUID_GLASS` 都走玻璃；其余档（实体 / OFF）画实底，
 * 无壁纸或设备画不出着色器时同样回落实底——不对着空气做模糊。
 *
 * ## 出入场
 *
 * `AnimatedVisibility` + 官方 `fadeIn` / `scaleIn`（自底部中心 0.6 → 1，320ms；退场
 * 200ms）。与 miuix 自己的 Tooltip 是同一套原语，不是自绘动画。
 *
 * @param onClick 点击回调（日视图回今天那一天；周视图回到本周）。
 * @param label 屏上可见文字（调用方传单字「今」的既有键）。
 * @param contentDescription 读屏完整语义（调用方传各自域的既有键）。
 * @param visible 是否显示；切换时播放出入场动画。**不要**用 `if` 在外面包一层，
 *   否则退场动画没有机会播。
 * @param backdrop 页面壁纸录像层；`null` = 不采样（实底回落）。
 * @param material 材质快照（`SettingsMaterialModel.renderSpecOf` 的唯一出口）。
 * @param hasBackdrop 当前有没有可用壁纸；没有壁纸时一律实底。
 * @param alpha 整钮透明度（周视图的「浮钮透明度」设置作用在染色与文字上；日视图恒 1）。
 *   不包住整块玻璃——包住会让采样层失去背后内容。
 */
@Composable
fun BackToTodayFab(
    onClick: () -> Unit,
    trailControl: String = "back_to_today",
    label: String,
    contentDescription: String,
    visible: Boolean = true,
    backdrop: Backdrop? = null,
    material: HomeMaterialRenderSpec? = null,
    hasBackdrop: Boolean = false,
    alpha: Float = 1f,
    modifier: Modifier = Modifier,
) {
    val shape = remember { RoundedCornerShape(percent = 50) }
    val opacity = alpha.coerceIn(0f, 1f)
    val primary = MiuixTheme.colorScheme.primary
    val dockState = material?.dock
    // 与玻璃坞同一档：真有壁纸 + 设备支持 runtime shader + 坞本身就是玻璃材质。
    val glassActive = backdrop != null &&
        hasBackdrop &&
        isRuntimeShaderSupported() &&
        (dockState == SurfaceMaterialState.LIQUID_GLASS || dockState == SurfaceMaterialState.FROST)
    val solidColor = primary.copy(alpha = opacity)
    val tint = primary.copy(
        alpha = ((material?.liquidTintAlpha ?: FAB_DEFAULT_TINT_ALPHA) * opacity).coerceIn(0f, 1f),
    )
    val shadow = remember(primary, opacity) {
        Shadow(
            radius = FAB_SHADOW_RADIUS_DP.dp,
            color = primary,
            alpha = FAB_SHADOW_ALPHA * opacity,
            offset = DpOffset(0.dp, FAB_SHADOW_OFFSET_Y_DP.dp),
        )
    }
    // 与玻璃坞同一套口径：模糊 / 染色 / 折射 / 边光都从同一份材质快照解释一次。
    val glassSpec = remember(material) {
        GlassSpecResolver.resolve((material ?: HomeMaterialRenderSpec()).dockGlassTuning())
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(FAB_ENTER_MS, easing = FastOutSlowInEasing)) +
            scaleIn(
                initialScale = FAB_APPEAR_SCALE,
                animationSpec = tween(FAB_ENTER_MS, easing = FastOutSlowInEasing),
                transformOrigin = TransformOrigin(0.5f, 1f),
            ),
        exit = fadeOut(tween(FAB_EXIT_MS)) +
            scaleOut(
                targetScale = FAB_APPEAR_SCALE,
                animationSpec = tween(FAB_EXIT_MS),
                transformOrigin = TransformOrigin(0.5f, 1f),
            ),
        modifier = modifier,
    ) {
        Box(
            // 给阴影留出外扩空间：`dropShadow` 的位图是「胶囊 + 2×(radius+spread)」、在胶囊布局
            // 矩形**之外**绘制。出场动画（`AnimatedVisibility` 的 fadeIn + scaleIn）那一瞬是
            // 分数倍缩放 + α 合成，越界阴影位图的矩形边界会被露出来 → 读作「矩形框把阴影套住」，
            // 落定后（scale=1、瞬时层撤掉）又恢复正常。这里把阴影兜进动画节点自己的 bounds 内，
            // 任何瞬时 α/scale 层都框不到它。调用点再把底部边距减回同一值，胶囊屏上位置不变。
            modifier = Modifier.padding(FAB_SHADOW_REACH_DP.dp),
        ) {
            Row(
                modifier = Modifier
                    // 命中区下限 48dp；左右内边距留出「单字居中、胶囊不显扁」的呼吸。
                    .heightIn(min = BACK_TO_TODAY_FAB_MIN_HEIGHT_DP.dp)
                    .dropShadow(shape, shadow)
                    .semantics { this.contentDescription = contentDescription }
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        role = Role.Button,
                        onClick = {
                            com.mutx163.qingyu.infra.ReportActionTrail.action(trailControl, phase = "click", result = "invoked")
                            onClick()
                        },
                    )
                    .then(
                        if (glassActive && backdrop != null) {
                            Modifier.qingyuGlassPanel(
                                backdrop = backdrop,
                                spec = glassSpec,
                                shape = shape,
                                tintBrush = SolidColor(tint),
                            )
                        } else {
                            Modifier.background(solidColor, shape)
                        },
                    )
                    .padding(
                        horizontal = BACK_TO_TODAY_FAB_HORIZONTAL_PADDING_DP.dp,
                        vertical = BACK_TO_TODAY_FAB_VERTICAL_PADDING_DP.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 屏上只有这一个字（用户设计意图）：不允许再挂定位图标或全文字。
                Text(
                    text = label,
                    style = MiuixTheme.textStyles.title3.shiftWeight(QingyuWeightDelta.MEDIUM),
                    color = MiuixTheme.colorScheme.onPrimary.copy(alpha = opacity),
                )
            }
        }
    }
}

/** 视觉高度下限（dp）；胶囊会随字号撑高，但不会低于 48dp 的命中下限。 */
const val BACK_TO_TODAY_FAB_MIN_HEIGHT_DP = 48f

/**
 * 阴影外扩留白（dp）：= 投影 radius(10) + 下移 offsetY(4)。
 *
 * `dropShadow` 画在胶囊布局矩形之外；出场动画的 α/scale 瞬时层会把它的矩形边界露出来。
 * 用这笔留白把阴影兜进动画节点自己的 bounds，任何瞬时层都框不到它。四边取同一个值：
 * 侧向需要 radius(10)、上沿 radius−offsetY(6)、下沿 radius+offsetY(14)，14 一次盖住。
 * 调用点须把底部边距减回同一值，胶囊屏上位置才不动。
 */
const val FAB_SHADOW_REACH_DP = 14f

/** 文字左右呼吸（dp）：单字居中后胶囊仍有足够的横向体量。 */
const val BACK_TO_TODAY_FAB_HORIZONTAL_PADDING_DP = 30f

/** 文字上下呼吸（dp）。 */
const val BACK_TO_TODAY_FAB_VERTICAL_PADDING_DP = 8f

/** 材质快照没给染色强度时的兜底（与 `HomeMaterialRenderSpec.liquidTintAlpha` 默认同值）。 */
private const val FAB_DEFAULT_TINT_ALPHA = 0.70f

/** 出入场的起止缩放：从底边中心长出来，而不是凭空出现。 */
private const val FAB_APPEAR_SCALE = 0.6f

private const val FAB_ENTER_MS = 320
private const val FAB_EXIT_MS = 200

/** 投影：主色、40%、10dp 模糊、下移 4dp。 */
private const val FAB_SHADOW_RADIUS_DP = 10f
private const val FAB_SHADOW_OFFSET_Y_DP = 4f
private const val FAB_SHADOW_ALPHA = 0.4f

// ─────────────────────────────────────────────────────────────────────────────
// IDE 预览（2026-11-10 组件预览补齐批）：一屏档 400×900、预览名中文。
// 这里走**无采样源**的实心回落分支（预览里没有真实壁纸层）；玻璃档由页内宿主提供 backdrop。
// ─────────────────────────────────────────────────────────────────────────────

@Suppress("unused")
@Preview(name = "1 回到今天浮钮", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun BackToTodayFabPreview() {
    QingyuPageTheme {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            BackToTodayFab(
                onClick = {},
                label = "回到今天",
                contentDescription = "回到今天",
            )
        }
    }
}
