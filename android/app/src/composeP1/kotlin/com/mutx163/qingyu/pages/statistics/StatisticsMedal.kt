package com.mutx163.qingyu.pages.statistics

import android.animation.ValueAnimator
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.mutx163.qingyu.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin

@Composable
internal fun StatisticsMedalThumbnail(id: String, unlocked: Boolean) {
    val art = medalArt(id)
    Box(Modifier.fillMaxWidth(0.78f), contentAlignment = Alignment.Center) {
        Box(Modifier.widthIn(max = 86.dp).aspectRatio(1f)) {
            Image(
                painter = painterResource(if (unlocked) art.front else art.locked),
                contentDescription = null,
                modifier = Modifier.fillMaxSize().shadow(if (unlocked) 5.dp else 2.dp, CircleShape),
                alpha = if (unlocked) 1f else 0.54f,
            )
            if (!unlocked) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Lock.toImageVector(),
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSurfaceContainer,
                    modifier = Modifier.align(Alignment.BottomEnd).size(22.dp)
                        .background(MiuixTheme.colorScheme.surfaceContainer, CircleShape).padding(4.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StatisticsMedal(achievement: AchievementView, visible: Boolean) {
    val motionEnabled = ValueAnimator.areAnimatorsEnabled()
    var yaw by remember { mutableFloatStateOf(if (motionEnabled) -22f else 0f) }
    var pitch by remember { mutableFloatStateOf(if (motionEnabled) -6f else 0f) }
    var spinning by remember { mutableStateOf(motionEnabled) }
    var target by remember { mutableStateOf<Float?>(null) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val active = visible && lifecycle == Lifecycle.State.RESUMED
    LaunchedEffect(active, spinning, target, motionEnabled) {
        if (!active) return@LaunchedEffect
        val end = target
        if (end != null) {
            val startYaw = yaw
            val startPitch = pitch
            if (motionEnabled) {
                val start = withFrameNanos { it }
                do {
                    val elapsed = withFrameNanos { it } - start
                    val remaining = (1f - elapsed / 460_000_000f).coerceAtLeast(0f)
                    val weight = remaining * remaining * remaining
                    yaw = end + (startYaw - end) * weight
                    pitch = startPitch * weight
                } while (remaining > 0f)
            }
            yaw = end % 360f
            pitch = 0f
            target = null
            return@LaunchedEffect
        }
        if (!motionEnabled || !spinning) return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (spinning) {
            withFrameNanos { now ->
                val seconds = (now - previous).coerceAtMost(65_000_000L) / 1_000_000_000f
                val edge = sin(yaw * DegreesToRadians)
                yaw = (yaw + seconds * (16f + 23f * edge * edge)) % 360f
                previous = now
            }
        }
    }

    val art = medalArt(achievement.id)
    val metal = if (achievement.isUnlocked) art.metal else Metal.Silver
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val stageHeight = (screenHeight * 0.38f).coerceIn(202.dp, 306.dp)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth().height(stageHeight).pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    spinning = false
                    target = null
                    down.consume()
                    do {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed || change.isConsumed) break
                        val delta = change.positionChange()
                        yaw = (yaw + delta.x / density * 1.24f) % 360f
                        pitch = (pitch - delta.y / density * 0.62f).coerceIn(-68f, 68f)
                        change.consume()
                    } while (true)
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            val diameter = (screenHeight * 0.33f).coerceIn(170.dp, 268.dp).coerceAtMost(maxWidth * 0.81f)
            Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(metal.glow.copy(alpha = 0.22f), Color.Transparent))))
            Canvas(Modifier.align(Alignment.BottomCenter).fillMaxWidth(0.47f).height(14.dp)) {
                drawOval(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.13f), Color.Transparent)))
            }
            if (!motionEnabled && pitch == 0f && yaw % 180f == 0f) {
                val face = when {
                    cos(yaw * DegreesToRadians) < 0f -> metal.back
                    achievement.isUnlocked -> art.front
                    else -> art.locked
                }
                Image(painterResource(face), contentDescription = null, modifier = Modifier.size(diameter))
            } else {
                val resources = LocalContext.current.resources
                val shader = remember(art.relief, metal, resources) {
                    RuntimeShader(MedalShader).apply {
                        for ((name, id) in listOf("obverse" to art.relief, "reverseMap" to R.drawable.stats_relief_reverse)) {
                            val bitmap = BitmapFactory.decodeResource(resources, id)
                            val texture = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                            texture.setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
                            setInputBuffer(name, texture)
                        }
                        setFloatUniform("metal", metal.red, metal.green, metal.blue)
                    }
                }
                val paint = remember(shader) { Paint().apply { this.shader = shader } }
                Canvas(Modifier.fillMaxSize()) {
                    val horizontal = yaw * DegreesToRadians
                    val vertical = pitch * DegreesToRadians
                    shader.setFloatUniform("rotation", sin(horizontal), cos(horizontal), sin(vertical), cos(vertical))
                    shader.setFloatUniform("tilt", pitch)
                    shader.setFloatUniform("stage", center.x, center.y, diameter.toPx() / 2f, density)
                    drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) }
                }
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = StatisticsStrings.statisticsMedalDrag.text,
                modifier = Modifier.align(Alignment.CenterVertically),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            if (motionEnabled) {
                MedalControl(if (spinning) StatisticsStrings.statisticsMedalPause.text else StatisticsStrings.statisticsMedalPlay.text) {
                    target = null
                    spinning = !spinning
                }
            }
            MedalControl(StatisticsStrings.statisticsMedalFlip.text) {
                spinning = false
                target = round(yaw / 180f) * 180f + 180f
            }
            MedalControl(StatisticsStrings.statisticsMedalReset.text) {
                spinning = false
                target = round(yaw / 360f) * 360f
            }
        }
    }
}

@Composable
private fun MedalControl(text: String, onClick: () -> Unit) {
    TextButton(
        text = text,
        onClick = onClick,
        textStyle = MiuixTheme.textStyles.footnote1.copy(color = MiuixTheme.colorScheme.primary),
        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        minWidth = 48.dp,
        minHeight = 36.dp,
    )
}

private const val DegreesToRadians = 0.017453292f

private enum class Metal(val red: Float, val green: Float, val blue: Float, val back: Int) {
    Gold(1f, 0.799f, 0.49f, R.drawable.stats_medal_back_gold),
    Silver(0.91f, 0.94f, 0.99f, R.drawable.stats_medal_back_silver),
    Bronze(1f, 0.645f, 0.421f, R.drawable.stats_medal_back_bronze);

    val glow = Color(red, green, blue)
}

private data class MedalArt(val front: Int, val locked: Int, val relief: Int, val metal: Metal)

private fun medalArt(id: String): MedalArt = when (id) {
    "early_bird" -> MedalArt(
        R.drawable.stats_medal_early_bird, R.drawable.stats_medal_early_bird_locked,
        R.drawable.stats_relief_early_bird, Metal.Gold,
    )
    "perfect_attendance" -> MedalArt(
        R.drawable.stats_medal_perfect_attendance, R.drawable.stats_medal_perfect_attendance_locked,
        R.drawable.stats_relief_perfect_attendance, Metal.Silver,
    )
    "weekend_warrior" -> MedalArt(
        R.drawable.stats_medal_weekend_warrior, R.drawable.stats_medal_weekend_warrior_locked,
        R.drawable.stats_relief_weekend_warrior, Metal.Silver,
    )
    "class_king" -> MedalArt(
        R.drawable.stats_medal_class_king, R.drawable.stats_medal_class_king_locked,
        R.drawable.stats_relief_class_king, Metal.Bronze,
    )
    "scholar" -> MedalArt(
        R.drawable.stats_medal_scholar, R.drawable.stats_medal_scholar_locked,
        R.drawable.stats_relief_scholar, Metal.Gold,
    )
    "balanced" -> MedalArt(
        R.drawable.stats_medal_balanced, R.drawable.stats_medal_balanced_locked,
        R.drawable.stats_relief_balanced, Metal.Silver,
    )
    "night_owl" -> MedalArt(
        R.drawable.stats_medal_night_owl, R.drawable.stats_medal_night_owl_locked,
        R.drawable.stats_relief_night_owl, Metal.Silver,
    )
    "explorer" -> MedalArt(
        R.drawable.stats_medal_explorer, R.drawable.stats_medal_explorer_locked,
        R.drawable.stats_relief_explorer, Metal.Bronze,
    )
    "full_day_king" -> MedalArt(
        R.drawable.stats_medal_full_day_king, R.drawable.stats_medal_full_day_king_locked,
        R.drawable.stats_relief_full_day_king, Metal.Gold,
    )
    "building_hopper" -> MedalArt(
        R.drawable.stats_medal_building_hopper, R.drawable.stats_medal_building_hopper_locked,
        R.drawable.stats_relief_building_hopper, Metal.Silver,
    )
    "morning_person" -> MedalArt(
        R.drawable.stats_medal_morning_person, R.drawable.stats_medal_morning_person_locked,
        R.drawable.stats_relief_morning_person, Metal.Bronze,
    )
    "gap_master" -> MedalArt(
        R.drawable.stats_medal_gap_master, R.drawable.stats_medal_gap_master_locked,
        R.drawable.stats_relief_gap_master, Metal.Silver,
    )
    else -> MedalArt(
        R.drawable.stats_medal_back_silver, R.drawable.stats_medal_back_silver,
        R.drawable.stats_relief_reverse, Metal.Silver,
    )
}

// 把视线变换到勋章的局部坐标，分别求端面和圆柱侧面的交点。侧立时齿边仍有完整厚度。
private const val MedalShader = """
uniform shader obverse;
uniform shader reverseMap;
uniform float4 rotation;
uniform float tilt;
uniform float4 stage;
uniform float3 metal;

float3 localRay(float3 p) {
    float z = p.z * rotation.w - p.y * rotation.z;
    return float3(p.x * rotation.y - z * rotation.x,
                  p.y * rotation.w + p.z * rotation.z,
                  p.x * rotation.x + z * rotation.y);
}

half4 main(float2 xy) {
    float2 pos = (xy - stage.xy) / stage.z;
    float3 p = localRay(float3(pos, 0.0));
    float3 ray = localRay(float3(-pos * stage.z / (920.0 * stage.w), 1.0));
    float depth = 9.0 * stage.w / stage.z;
    float side = sign(ray.z);
    if (abs(ray.z) > 0.0001) {
        float2 uv = p.xy + ray.xy * ((side * depth - p.z) / ray.z);
        if (dot(uv, uv) < 0.990025) {
            uv.x *= side;
            float2 coord = (uv + 1.0) * 256.0;
            float3 field = side > 0.0 ? obverse.eval(coord).rgb : reverseMap.eval(coord).rgb;
            float2 n = (field.rg * 255.0 - 128.0) / 127.0;
            float nz = sqrt(max(0.0, 1.0 - dot(n, n)));
            float shift = rotation.x * side * 0.87 + tilt * 0.008;
            float light = dot(n, float2(0.42 + shift * 0.65, 0.68 + tilt * 0.006)) + nz * 0.64;
            float u = dot(uv, float2(0.76, 0.58)) + shift + dot(n, float2(0.83, 0.53));
            float band = 1.0 / (1.0 + 18.0 * (u + 0.54) * (u + 0.54))
                       + 0.72 / (1.0 + 44.0 * (u - 0.65) * (u - 0.65));
            float spec = max(0.0, light - 0.77);
            float shine = spec * spec * 385.0 + max(0.0, band - 0.76) * 130.0;
            float brightness = field.b * (88.0 + light * 85.0 + band * 133.0 + min(0.0, light) * 52.0);
            float3 rgb = metal * brightness + float3(1.0, 1.0, 0.94) * shine;
            return half4(clamp(rgb / 255.0, 0.0, 1.0), 1.0);
        }
    }
    float a = dot(ray.xy, ray.xy);
    float b = dot(p.xy, ray.xy);
    float disc = b * b - a * (dot(p.xy, p.xy) - 0.990025);
    if (disc < 0.0 || a < 0.000001) return half4(0.0);
    float3 hit = p + ray * ((sqrt(disc) - b) / a);
    if (abs(hit.z) > depth) return half4(0.0);
    float tooth = fract((atan(hit.y, hit.x) / 6.2831853 + 0.5) * 171.0);
    float ridge = smoothstep(0.39, 0.51, tooth) - smoothstep(0.72, 0.86, tooth);
    float layer = floor(hit.z * 9.0 / depth + 0.5);
    float edge = 0.48 + 0.4 * ridge + 0.08 * cos(layer * 3.14159);
    float rim = smoothstep(7.0, 9.0, abs(layer));
    return half4(metal * (edge + 0.13 * rim), 1.0);
}
"""
