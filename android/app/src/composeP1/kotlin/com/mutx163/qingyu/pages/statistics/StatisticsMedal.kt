package com.mutx163.qingyu.pages.statistics

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun StatisticsMedalThumbnail(
    id: String,
    unlocked: Boolean,
    selected: Boolean,
    onPosition: (MedalPose) -> Unit,
) {
    Box(Modifier.fillMaxWidth(0.78f), contentAlignment = Alignment.Center) {
        Box(
            Modifier.widthIn(max = 86.dp).aspectRatio(1f).onGloballyPositioned {
                val corner = it.positionInWindow()
                val radius = it.size.width / 2f
                onPosition(MedalPose(corner.x + radius, corner.y + radius, radius))
            }.alpha(if (selected) 0f else 1f),
        ) {
            val paint = medalPaint(id, unlocked, rememberMedalMap(id), thumbnail = true)
            Canvas(Modifier.fillMaxSize()) {
                drawMedal(paint, MedalPose(center.x, center.y, size.minDimension / 2f), unlocked)
            }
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

@Composable
internal fun StatisticsMedal(
    achievement: AchievementView,
    map: Bitmap,
    pose: () -> MedalPose,
    modifier: Modifier,
) {
    val paint = medalPaint(achievement.id, achievement.isUnlocked, map, thumbnail = false)
    Canvas(modifier) {
        val frame = pose()
        drawRect(Color.Black.copy(alpha = frame.dim))
        drawMedal(paint, frame, achievement.isUnlocked)
    }
}

@Composable
internal fun rememberMedalMap(id: String): Bitmap {
    val resources = LocalContext.current.resources
    return remember(resources, id) { BitmapFactory.decodeResource(resources, medalArt(id).map) }
}

@Composable
private fun medalPaint(id: String, unlocked: Boolean, map: Bitmap, thumbnail: Boolean): Paint {
    val resources = LocalContext.current.resources
    val reverse = remember(resources, thumbnail, map) {
        if (thumbnail) map else BitmapFactory.decodeResource(resources, R.drawable.stats_relief_reverse)
    }
    return remember(id, unlocked, map, reverse) {
        val art = medalArt(id)
        val metal = if (unlocked) art.metal else Metal.Silver
        val shader = RuntimeShader(MedalShader).apply {
            for ((name, bitmap) in listOf("medalMap" to map, "reverseMap" to reverse)) {
                val texture = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                texture.setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
                setInputBuffer(name, texture)
            }
            setFloatUniform("metal", metal.red, metal.green, metal.blue)
            setFloatUniform("reverseRelief", art.reverseX / 128f, art.reverseY / 128f, art.reverseSize / 128f)
        }
        Paint().apply { this.shader = shader }
    }
}

private fun DrawScope.drawMedal(paint: Paint, pose: MedalPose, unlocked: Boolean) {
    val shader = paint.shader as RuntimeShader
    shader.setFloatUniform("rotation", sin(pose.yaw), cos(pose.yaw), sin(pose.pitch), cos(pose.pitch))
    shader.setFloatUniform("stage", pose.x, pose.y, pose.radius, pose.height)
    paint.alpha = if (unlocked) 255 else 155 + (100 * pose.height.coerceAtMost(1f)).toInt()
    val extent = pose.radius * 1.22f
    drawIntoCanvas {
        it.nativeCanvas.drawRect(pose.x - extent, pose.y - extent, pose.x + extent, pose.y + pose.radius * 1.65f, paint)
    }
}

private enum class Metal(val red: Float, val green: Float, val blue: Float) {
    Gold(1f, 0.799f, 0.49f),
    Silver(0.91f, 0.94f, 0.99f),
    Bronze(1f, 0.645f, 0.421f),
}

// 校舍浮雕以贴图中心为原点，尺寸为 0 时留白，避免挤压背面刻字。
private data class MedalArt(
    val map: Int,
    val metal: Metal,
    val reverseX: Int = 0,
    val reverseY: Int = 0,
    val reverseSize: Int = 0,
)

private fun medalArt(id: String): MedalArt = when (id) {
    "early_bird" -> MedalArt(R.drawable.stats_medal_early_bird, Metal.Gold, 0, -10, 101)
    "perfect_attendance" -> MedalArt(R.drawable.stats_medal_perfect_attendance, Metal.Silver, 0, -4, 110)
    "weekend_warrior" -> MedalArt(R.drawable.stats_medal_weekend_warrior, Metal.Silver, -4, 21, 80)
    "class_king" -> MedalArt(R.drawable.stats_medal_class_king, Metal.Bronze, 0, 23, 84)
    "scholar" -> MedalArt(R.drawable.stats_medal_scholar, Metal.Gold, 0, -15, 120)
    "balanced" -> MedalArt(R.drawable.stats_medal_balanced, Metal.Silver)
    "night_owl" -> MedalArt(R.drawable.stats_medal_night_owl, Metal.Silver)
    "explorer" -> MedalArt(R.drawable.stats_medal_explorer, Metal.Bronze)
    "full_day_king" -> MedalArt(R.drawable.stats_medal_full_day_king, Metal.Gold, 0, 22, 88)
    "building_hopper" -> MedalArt(R.drawable.stats_medal_building_hopper, Metal.Silver, 5, 0, 111)
    "morning_person" -> MedalArt(R.drawable.stats_medal_morning_person, Metal.Bronze)
    "gap_master" -> MedalArt(R.drawable.stats_medal_gap_master, Metal.Silver, 0, -50, 69)
    else -> error("Unknown statistics medal: $id")
}

// 左上存轮廓距离和梯度，右上存正面浮雕，左下存背面刻字。投影和侧边追踪与 MedalPose.contains 一致。
private const val MedalShader = """
uniform shader medalMap;
uniform shader reverseMap;
uniform float4 rotation;
uniform float4 stage;
uniform float3 metal;
uniform float3 reverseRelief;

const float depth = 0.070;

float3 localRay(float3 p) {
    float z = p.z * rotation.w - p.y * rotation.z;
    return float3(p.x * rotation.y - z * rotation.x,
                  p.y * rotation.w + p.z * rotation.z,
                  p.x * rotation.x + z * rotation.y);
}

float2 tile(float2 uv) {
    return clamp((uv + 1.0) * 128.0, float2(0.5), float2(255.5));
}

float3 profile(float2 uv) {
    return medalMap.eval(tile(uv)).rgb;
}

float margin(float3 edge) {
    return (edge.z * 255.0 - 128.0) / 512.0;
}

half4 faceColor(float2 uv, float side, float3 edge, float slope) {
    uv.x *= side;
    float2 n = float2(0.0);
    float tone = 0.54;
    if (side > 0.0) {
        float spread = min(1.3, 26.0 / (stage.z * max(slope, 0.16)));
        float2 c = tile(uv);
        float3 field = (medalMap.eval(clamp(c - float2(spread, 0.0), 0.5, 255.5) + float2(256.0, 0.0)).rgb
                      + medalMap.eval(clamp(c + float2(spread, 0.0), 0.5, 255.5) + float2(256.0, 0.0)).rgb) * 0.5;
        n = (field.rg * 255.0 - 128.0) / 127.0;
        tone = field.b;
    }
    if (side < 0.0) {
        float2 art = (uv - reverseRelief.xy) / max(reverseRelief.z, 0.01);
        float inlay = (1.0 - smoothstep(0.53, 0.66, abs(art.x))) * (1.0 - smoothstep(0.36, 0.49, abs(art.y + 0.14)));
        if (inlay > 0.0 && reverseRelief.z > 0.0) {
            float3 field = reverseMap.eval((art + 1.0) * 256.0).rgb;
            n = (field.rg * 255.0 - 128.0) * (0.37 / 127.0) * inlay;
            tone = mix(tone, field.b, 0.34 * inlay);
        }
    }
    float lettering = 0.0;
    if (side < 0.0) {
        float3 engraving = medalMap.eval(tile(uv) + float2(0.0, 256.0)).rgb;
        n += (engraving.rg * 255.0 - 128.0) * (0.53 / 127.0);
        lettering = engraving.b;
    }
    float border = edge.z;
    float bevel = 1.0 - smoothstep(0.002, 0.039, border);
    float channel = smoothstep(0.039, 0.048, border) - smoothstep(0.055, 0.066, border);
    float bead = smoothstep(0.060, 0.067, border) - smoothstep(0.074, 0.083, border);
    n = mix(n, -edge.xy * float2(side, 1.0) * 0.74, bevel);
    float3 normal = normalize(float3(n, sqrt(max(0.04, 1.0 - dot(n, n)))));
    float shift = rotation.x * side * 0.87 + rotation.z * 0.45;
    float diffuse = dot(normal, normalize(float3(-0.43 + shift * 0.34, -0.54, 0.72)));
    float shine = pow(max(0.0, dot(normal, normalize(float3(-0.28 + shift * 0.45, -0.28, 0.9)))), 12.0);
    float band = uv.x * 0.7 + uv.y * 0.45 + shift * 0.72;
    float reflection = 0.19 * exp(-16.0 * (band + 0.23) * (band + 0.23))
                     + 0.09 * exp(-44.0 * (band - 0.44) * (band - 0.44));
    float grain = sin(uv.y * 490.0 + sin(uv.x * 107.0) * 0.4) * 0.003;
    float3 rgb = metal * ((0.22 + 0.40 * diffuse + reflection + grain) * (0.46 + 0.65 * tone)
                          + 0.32 * tone + bevel * 0.24 - channel * 0.10 + bead * 0.085)
               + float3(1.0, 0.94, 0.84) * shine * (0.11 + 0.11 * bevel);
    rgb *= 1.0 - 0.39 * lettering;
    return half4(clamp(rgb, 0.0, 1.0), 1.0);
}

half4 shadowColor(float2 pos) {
    float height = stage.w;
    float2 q = (pos - float2(0.11 * rotation.x, 0.91 + 0.23 * height)) /
        float2(0.22 + 0.41 * abs(rotation.y) + 0.12 * height, 0.091 + 0.055 * height);
    float alpha = (0.23 + 0.17 * min(height, 1.0)) * exp(-dot(q, q) * 1.45) / (1.0 + height * 0.5);
    return half4(float3(0.08, 0.085, 0.075) * alpha, alpha);
}

half4 main(float2 xy) {
    float2 pos = (xy - stage.xy) / stage.z;
    if (dot(pos, pos) >= 1.48) return shadowColor(pos);
    float3 p = localRay(float3(pos, 0.0));
    float3 ray = localRay(float3(-pos * 0.12, 1.0));
    float side = ray.z < 0.0 ? -1.0 : 1.0;
    float low = -1.45;
    float high = 1.45;
    if (abs(ray.z) > 0.00001) {
        high = min(high, (side * depth - p.z) / ray.z);
        low = max(low, (-side * depth - p.z) / ray.z);
    } else if (abs(p.z) > depth) {
        return shadowColor(pos);
    }
    if (low > high) return shadowColor(pos);
    float3 hit = p + ray * high;
    if (max(abs(hit.x), abs(hit.y)) <= 1.0) {
        float3 edge = profile(hit.xy);
        float d = margin(edge);
        if (d >= 0.0 && abs(abs(hit.z) - depth) < 0.0001 && abs(ray.z) > 0.00001) {
            return faceColor(hit.xy, side, float3((edge.xy * 255.0 - 128.0) / 127.0, d), abs(ray.z));
        }
    }
    float speed = length(ray.xy);
    if (speed < 0.0001) return shadowColor(pos);
    float t = high;
    for (int i = 0; i < 38; ++i) {
        if (t < low) break;
        hit = p + ray * t;
        float2 excess = max(abs(hit.xy) - 1.0, 0.0);
        float3 edge = profile(hit.xy);
        float d = margin(edge) - length(excess);
        if (d >= -0.002) {
            float2 normal = -normalize((edge.xy * 255.0 - 128.0) + 0.0001);
            float layer = abs(hit.z) / depth;
            float lip = smoothstep(0.58, 0.83, layer);
            float seam = smoothstep(0.26, 0.39, layer) - smoothstep(0.43, 0.56, layer);
            float shine = max(0.0, dot(normal, normalize(float2(-0.64 + rotation.x * 0.57, -0.62))));
            return half4(metal * (0.36 + 0.43 * shine + 0.28 * lip - 0.08 * seam), 1.0);
        }
        t += min(-0.0035, (d + 0.0008) * 0.90) / speed;
    }
    return shadowColor(pos);
}
"""
