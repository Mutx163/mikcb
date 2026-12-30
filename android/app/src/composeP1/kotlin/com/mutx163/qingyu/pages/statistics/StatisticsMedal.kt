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
                drawMedal(paint, MedalPose(center.x, center.y, size.minDimension / 2f, yaw = 0.14f, pitch = -0.06f), unlocked)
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
    val extent = pose.radius * 1.28f
    drawIntoCanvas {
        it.nativeCanvas.drawRect(pose.x - extent, pose.y - extent, pose.x + extent, pose.y + pose.radius * 1.65f, paint)
    }
}

private enum class Metal(val red: Float, val green: Float, val blue: Float) {
    Gold(1f, 0.75f, 0.28f),
    Silver(0.90f, 0.94f, 0.99f),
    Bronze(0.95f, 0.54f, 0.30f),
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

// 左上存 4x 超采样轮廓距离和梯度，右上存多尺度正面浮雕，左下存背面凹刻。投影、厚度和侧边追踪与 MedalPose.contains 一致。
private const val MedalShader = """
uniform shader medalMap;
uniform shader reverseMap;
uniform float4 rotation;
uniform float4 stage;
uniform float3 metal;
uniform float3 reverseRelief;

const float depth = 0.088;
const float persp = 0.16;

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

float sdfAt(float2 p) {
    float2 excess = max(abs(p) - 1.0, 0.0);
    return margin(profile(p)) - length(excess);
}

float3 localToCam(float3 v) {
    float x = v.x * rotation.y + v.z * rotation.x;
    float z = -v.x * rotation.x + v.z * rotation.y;
    return float3(x, v.y * rotation.w - z * rotation.z, v.y * rotation.z + z * rotation.w);
}

// Studio environment reflection in CAMERA space (lights stay fixed as the medal spins!)
float3 studioEnv(float3 r, float3 baseMetal) {
    float sky = smoothstep(-0.30, 0.78, -r.y);
    float darkBand = exp(-12.0 * (r.y - 0.08) * (r.y - 0.08));
    float softbox1 = exp(-9.0 * dot(r.xy - float2(-0.36, -0.46), r.xy - float2(-0.36, -0.46)));
    float softbox2 = exp(-14.0 * dot(r.xy - float2(0.48, 0.22), r.xy - float2(0.48, 0.22)));
    float horizon = exp(-24.0 * (r.y + 0.04) * (r.y + 0.04));
    float3 darkMetal = baseMetal * 0.16;
    float3 brightMetal = mix(baseMetal, float3(1.0, 0.98, 0.93), 0.14);
    float3 env = mix(darkMetal, brightMetal, sky * 0.80 + 0.08);
    env *= 1.0 - 0.52 * darkBand;
    env += mix(baseMetal, float3(1.0, 0.96, 0.88), 0.28) * (softbox1 * 0.86 + softbox2 * 0.30);
    env += float3(0.86, 0.92, 1.0) * horizon * 0.14;
    return env;
}

float3 shadeSurface(float3 n, float3 viewDir, float2 uv, float side, float ao, float specBoost, float grain) {
    float ndv = clamp(dot(n, viewDir), 0.001, 1.0);
    float3 refl = reflect(-viewDir, n);
    float3 camRefl = localToCam(refl);
    float fresnel = 0.16 + 0.84 * pow(1.0 - ndv, 3.0);

    // Camera-space lights transformed to medal-local coordinates
    float3 keyDir = normalize(localRay(float3(-0.58, -0.52, -0.62)));
    float3 fillDir = normalize(localRay(float3(0.64, 0.36, -0.68)));
    float3 rimDir = normalize(localRay(float3(0.18, -0.76, 0.62)));

    float keyDiff = max(0.0, dot(n, keyDir));
    float fillDiff = max(0.0, dot(n, fillDir));
    float keyHalf = max(0.0, dot(n, normalize(keyDir + viewDir)));
    float fillHalf = max(0.0, dot(n, normalize(fillDir + viewDir)));
    float rim = max(0.0, dot(n, rimDir));

    float3 env = studioEnv(camRefl, metal);
    float3 warmSpec = mix(metal, float3(1.0, 0.96, 0.86), 0.28);
    float3 coolFill = mix(metal, float3(0.84, 0.91, 1.0), 0.22);

    // Real brushed/minted metal: deep warm creases, saturated metallic reflections, crisp glints
    float3 base = metal * (0.14 + 0.36 * keyDiff + 0.10 * fillDiff);
    float3 color = base * ao
                 + env * (0.62 + 0.28 * fresnel) * (0.30 + 0.70 * ao)
                 + warmSpec * (pow(keyHalf, 32.0) * (0.62 + specBoost) + pow(keyHalf, 8.0) * 0.24 * ao)
                 + coolFill * pow(fillHalf, 12.0) * 0.16 * ao
                 + mix(metal, float3(1.0, 0.98, 0.95), 0.30) * rim * fresnel * 0.32;
    color += metal * grain;
    // Soft highlight roll-off preserves metallic saturation while preventing white blowout
    float lum = dot(color, float3(0.299, 0.587, 0.114));
    float scale = lum > 0.60 ? (0.60 + (lum - 0.60) / (1.0 + (lum - 0.60) * 1.15)) / lum : 1.0;
    return clamp(color * scale, 0.0, 1.0);
}

half3 faceColor(float2 uv, float side, float3 edge, float3 viewDir) {
    float2 muv = float2(uv.x * side, uv.y);
    float2 txy = tile(muv);
    float2 n = float2(0.0);
    float tone = 0.58;
    float ao = 1.0;

    if (side > 0.0) {
        float3 field = medalMap.eval(txy + float2(256.0, 0.0)).rgb;
        n = (field.rg * 255.0 - 128.0) / 124.0;
        tone = field.b;
        ao = clamp(0.32 + 0.86 * tone, 0.25, 1.12);
    } else {
        float2 art = (muv - reverseRelief.xy) / max(reverseRelief.z, 0.01);
        float inlay = (1.0 - smoothstep(0.53, 0.66, abs(art.x))) * (1.0 - smoothstep(0.36, 0.49, abs(art.y + 0.14)));
        if (inlay > 0.0 && reverseRelief.z > 0.0) {
            float3 field = reverseMap.eval((art + 1.0) * 256.0).rgb;
            n = (field.rg * 255.0 - 128.0) * (1.08 / 127.0) * inlay;
            tone = mix(0.60, field.b, 0.68 * inlay);
            ao = mix(1.0, clamp(0.38 + 0.82 * field.b, 0.30, 1.08), inlay);
        } else {
            ao = 0.94;
        }
        float3 engraving = medalMap.eval(txy + float2(0.0, 256.0)).rgb;
        float2 engN = (engraving.rg * 255.0 - 128.0) * (1.45 / 124.0);
        n += engN;
        float carve = engraving.b;
        ao *= 1.0 - 0.56 * carve;
        tone *= 1.0 - 0.35 * carve;
    }

    // Crisp minted rim: raised outer fillet bevel, recessed channel, fine inner bead
    float border = edge.z;
    float fillet = 1.0 - smoothstep(0.0, 0.044, border);
    float filletCurve = sin(fillet * 1.5707963);
    float channel = smoothstep(0.040, 0.050, border) - smoothstep(0.057, 0.068, border);
    float bead = smoothstep(0.062, 0.070, border) - smoothstep(0.078, 0.088, border);
    float2 edgeGrad = float2(edge.x * side, edge.y);
    n = n * (1.0 - 0.65 * fillet) - edgeGrad * (filletCurve * 0.92 + (bead - channel) * 0.12);
    ao = ao * (1.0 - 0.28 * channel) + 0.09 * bead;
    float specBoost = filletCurve * 0.42 + bead * 0.14;

    float nz = sqrt(max(0.08, 1.0 - clamp(dot(n, n), 0.0, 0.92)));
    // Outward normal faces the camera (viewDir.z has sign -side!)
    float3 normal = normalize(float3(n.x * side, n.y, -nz * side));
    float grain = (sin(muv.y * 520.0 + sin(muv.x * 113.0) * 0.5) * 0.008
                 + sin(muv.y * 230.0) * 0.004) * (1.0 - fillet * 0.7);
    float3 col = shadeSurface(normal, viewDir, muv, side, ao, specBoost, grain);
    // Subtle dark satin contrast inside recessed tone valleys
    col *= 0.86 + 0.24 * tone;
    return half3(clamp(col, 0.0, 1.0));
}

half3 sideColor(float3 hit, float3 viewDir, float2 outGrad) {
    float2 gnorm = -normalize(outGrad + float2(1e-5, 0.0));
    float layer = abs(hit.z) / depth;
    // True curved top/bottom bevel rolling smoothly into vertical reeded side wall
    float filletAmt = smoothstep(0.58, 1.0, layer);
    float zTilt = sign(hit.z) * pow(filletAmt, 1.35) * 0.78;
    float3 normal = normalize(float3(gnorm.x, gnorm.y, zTilt));
    // Subtle satin coin edge reeding & center parting line
    float reeding = sin((atan(gnorm.y, gnorm.x)) * 64.0) * 0.008 * (1.0 - filletAmt);
    float lip = smoothstep(0.66, 0.96, layer);
    float groove = smoothstep(0.32, 0.44, layer) - smoothstep(0.49, 0.61, layer);
    float ao = 0.68 + 0.34 * lip - 0.14 * groove;
    float3 col = shadeSurface(normal, viewDir, hit.xy, sign(hit.z), ao, lip * 0.34, reeding);
    return half3(clamp(col, 0.0, 1.0));
}

half4 shadowColor(float2 pos) {
    float height = stage.w;
    float2 q = (pos - float2(0.10 * rotation.x, 0.94 + 0.20 * height)) /
        float2(0.24 + 0.44 * abs(rotation.y) + 0.12 * height, 0.095 + 0.055 * height);
    float alpha = (0.28 + 0.18 * min(height, 1.0)) * exp(-dot(q, q) * 1.48) / (1.0 + height * 0.45);
    return half4(float3(0.06, 0.065, 0.06) * alpha, alpha);
}

half4 main(float2 xy) {
    float2 pos = (xy - stage.xy) / stage.z;
    float px = 1.0 / max(stage.z, 1.0);
    if (dot(pos, pos) >= 1.52) return shadowColor(pos);

    float3 p = localRay(float3(pos, 0.0));
    float3 ray = normalize(localRay(float3(-pos * persp, 1.0)));
    float3 viewDir = -ray;
    float side = ray.z < 0.0 ? -1.0 : 1.0;

    float low = -1.52;
    float high = 1.52;
    if (abs(ray.z) > 0.00001) {
        high = min(high, (side * depth - p.z) / ray.z);
        low = max(low, (-side * depth - p.z) / ray.z);
    } else if (abs(p.z) > depth) {
        return shadowColor(pos);
    }
    if (low > high) return shadowColor(pos);

    // Check front/back face intersection with smooth pixel-width anti-aliasing
    float faceCov = 0.0;
    half3 faceCol = half3(0.0);
    float aaWidth = max(px * 1.35, 0.0020);

    float3 fHit = p + ray * high;
    float fD = -1.0;
    float3 fEdge = float3(0.0);
    if (max(abs(fHit.x), abs(fHit.y)) <= 1.04 && abs(ray.z) > 0.00001 && abs(abs(fHit.z) - depth) < 0.0005) {
        fEdge = profile(fHit.xy);
        float2 excess = max(abs(fHit.xy) - 1.0, 0.0);
        fD = margin(fEdge) - length(excess);
        faceCov = smoothstep(-aaWidth, aaWidth, fD);
        if (faceCov > 0.001) {
            float3 grad = float3((fEdge.xy * 255.0 - 128.0) / 122.0, max(0.0, fD));
            faceCol = faceColor(fHit.xy, side, grad, viewDir);
        }
    }
    if (faceCov >= 0.999) {
        return half4(faceCol, 1.0);
    }

    // Raymarch the extruded side wall with binary refinement + closest-approach AA!
    float speed = max(length(ray.xy), 0.0001);
    float tPrev = high;
    float dPrev = fD;
    float t = high;
    float maxD = fD;
    float bestT = high;
    float sideCov = 0.0;
    half3 sideCol = half3(0.0);
    bool hitWall = false;

    for (int i = 0; i < 48; ++i) {
        float3 cur = p + ray * t;
        float d = sdfAt(cur.xy);
        if (d > maxD) {
            maxD = d;
            bestT = t;
        }
        if (i > 0 && d >= 0.0) {
            // 5-step binary refinement for sub-pixel exact wall surface
            float a = tPrev;
            float b = t;
            for (int j = 0; j < 5; ++j) {
                float mid = (a + b) * 0.5;
                if (sdfAt((p + ray * mid).xy) >= 0.0) {
                    b = mid;
                } else {
                    a = mid;
                }
            }
            bestT = b;
            hitWall = true;
            break;
        }
        tPrev = t;
        dPrev = d;
        float stepD = max(-d, 0.0030) * 0.82;
        t -= stepD / speed;
        if (t < low) break;
    }

    if (hitWall) {
        float3 sHit = p + ray * bestT;
        float3 sEdge = profile(sHit.xy);
        sideCol = sideColor(sHit, viewDir, sEdge.xy * 255.0 - 128.0);
        sideCov = 1.0;
    } else if (maxD > -aaWidth * 1.65) {
        // Continuous silhouette closest-approach anti-aliasing (hits 1.0 right at maxD = 0!)
        float3 sHit = p + ray * bestT;
        float3 sEdge = profile(sHit.xy);
        sideCol = sideColor(sHit, viewDir, sEdge.xy * 255.0 - 128.0);
        sideCov = smoothstep(-aaWidth * 1.55, 0.0, maxD);
    }

    half4 bg = shadowColor(pos);
    float totalCov = max(faceCov, sideCov);
    if (totalCov <= 0.001) return bg;

    // Composite face smoothly over side wall (no hard seam!)
    half3 medalRgb = mix(sideCol, faceCol, faceCov);
    return half4(mix(bg.rgb, medalRgb, totalCov), mix(bg.a, 1.0, totalCov));
}
"""
