package com.mutx163.qingyu.pages.statistics

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.mutx163.qingyu.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.cos
import kotlin.math.sin

// 12 枚墙面缩略图共用同一个重力传感器监听，离开页面或退到后台即注销。
private object MedalWallTilt : SensorEventListener {
    private var manager: SensorManager? = null
    private var subscribers = 0
    var yaw by mutableFloatStateOf(0f)
        private set
    var pitch by mutableFloatStateOf(0f)
        private set

    fun acquire(context: Context) {
        if (subscribers++ > 0) return
        val service = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        val sensor = service.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: service.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            ?: return
        manager = service
        service.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    fun release() {
        if (subscribers <= 0) return
        if (--subscribers > 0) return
        manager?.unregisterListener(this)
        manager = null
        yaw = 0f
        pitch = 0f
    }

    override fun onSensorChanged(event: SensorEvent) {
        val targetYaw = (event.values[0] * -0.045f).coerceIn(-0.22f, 0.22f)
        val targetPitch = ((event.values[1] - 6.0f) * 0.032f).coerceIn(-0.14f, 0.14f)
        yaw += (targetYaw - yaw) * 0.12f
        pitch += (targetPitch - pitch) * 0.12f
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

@Composable
internal fun StatisticsMedalThumbnail(
    id: String,
    unlocked: Boolean,
    selected: Boolean,
    onPosition: (MedalPose) -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val tiltActive = lifecycle == Lifecycle.State.RESUMED && !selected && ValueAnimator.areAnimatorsEnabled()
    DisposableEffect(context, tiltActive) {
        if (tiltActive) MedalWallTilt.acquire(context)
        onDispose { if (tiltActive) MedalWallTilt.release() }
    }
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
                val pose = MedalPose(
                    x = center.x,
                    y = center.y,
                    radius = size.minDimension / 2f,
                    yaw = 0.14f + MedalWallTilt.yaw,
                    pitch = -0.06f + MedalWallTilt.pitch,
                )
                drawMedal(paint, pose, unlocked)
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
            setFloatUniform("accent", art.accent.red, art.accent.green, art.accent.blue)
            setFloatUniform("enamelStrength", if (unlocked) 1f else 0f)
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

private data class Accent(val red: Float, val green: Float, val blue: Float)

// 四象限贴图：左上轮廓距离/梯度，右上正面法线/遮蔽，左下背面凹刻，右下高度/粗糙度/微点缀遮罩。
private data class MedalArt(
    val map: Int,
    val metal: Metal,
    val accent: Accent,
    val reverseX: Int = 0,
    val reverseY: Int = 0,
    val reverseSize: Int = 0,
)

private fun medalArt(id: String): MedalArt = when (id) {
    "early_bird" -> MedalArt(R.drawable.stats_medal_early_bird, Metal.Gold, Accent(0.90f, 0.48f, 0.10f), 0, -10, 101)
    "perfect_attendance" -> MedalArt(R.drawable.stats_medal_perfect_attendance, Metal.Silver, Accent(0.18f, 0.38f, 0.46f), 0, -4, 110)
    "weekend_warrior" -> MedalArt(R.drawable.stats_medal_weekend_warrior, Metal.Silver, Accent(0.18f, 0.48f, 0.62f), -4, 21, 80)
    "class_king" -> MedalArt(R.drawable.stats_medal_class_king, Metal.Bronze, Accent(0.58f, 0.08f, 0.16f), 0, 23, 84)
    "scholar" -> MedalArt(R.drawable.stats_medal_scholar, Metal.Gold, Accent(0.12f, 0.24f, 0.48f), 0, -15, 120)
    "balanced" -> MedalArt(R.drawable.stats_medal_balanced, Metal.Silver, Accent(0.18f, 0.38f, 0.45f))
    "night_owl" -> MedalArt(R.drawable.stats_medal_night_owl, Metal.Silver, Accent(0.09f, 0.17f, 0.38f))
    "explorer" -> MedalArt(R.drawable.stats_medal_explorer, Metal.Bronze, Accent(0.14f, 0.48f, 0.46f))
    "full_day_king" -> MedalArt(R.drawable.stats_medal_full_day_king, Metal.Gold, Accent(0.58f, 0.08f, 0.16f), 0, 22, 88)
    "building_hopper" -> MedalArt(R.drawable.stats_medal_building_hopper, Metal.Silver, Accent(0.18f, 0.34f, 0.48f), 5, 0, 111)
    "morning_person" -> MedalArt(R.drawable.stats_medal_morning_person, Metal.Bronze, Accent(0.86f, 0.44f, 0.14f))
    "gap_master" -> MedalArt(R.drawable.stats_medal_gap_master, Metal.Silver, Accent(0.88f, 0.58f, 0.14f), 0, -50, 69)
    else -> error("Unknown statistics medal: $id")
}

// 投影、厚度和侧边追踪与 MedalPose.contains 一致。
private const val MedalShader = """
uniform shader medalMap;
uniform shader reverseMap;
uniform float4 rotation;
uniform float4 stage;
uniform float3 metal;
uniform float3 accent;
uniform float3 reverseRelief;
uniform float enamelStrength;

const float depth = 0.088;
const float persp = 0.16;

float3 localRay(float3 p) {
    float z = p.z * rotation.w - p.y * rotation.z;
    return float3(p.x * rotation.y - z * rotation.x,
                  p.y * rotation.w + p.z * rotation.z,
                  p.x * rotation.x + z * rotation.y);
}

float3 localToCam(float3 v) {
    float x = v.x * rotation.y + v.z * rotation.x;
    float z = -v.x * rotation.x + v.z * rotation.y;
    return float3(x, v.y * rotation.w - z * rotation.z, v.y * rotation.z + z * rotation.w);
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

float heightAt(float2 muv) {
    return medalMap.eval(tile(muv) + float2(256.0, 256.0)).r;
}

float3 studioEnv(float3 r, float3 baseColor, float rough) {
    float blur = 1.0 + rough * 3.8;
    float sky = smoothstep(-0.32 - rough * 0.2, 0.76 + rough * 0.2, -r.y);
    float darkBand = exp((-13.0 / blur) * (r.y - 0.07) * (r.y - 0.07));
    float softbox1 = exp((-11.0 / blur) * dot(r.xy - float2(-0.38, -0.46), r.xy - float2(-0.38, -0.46)));
    float softbox2 = exp((-15.0 / blur) * dot(r.xy - float2(0.46, 0.24), r.xy - float2(0.46, 0.24)));
    float horizon = exp((-22.0 / blur) * (r.y + 0.04) * (r.y + 0.04));
    float3 dark = baseColor * 0.14;
    float3 bright = mix(baseColor, float3(1.0, 0.98, 0.94), 0.16);
    float3 env = mix(dark, bright, sky * 0.80 + 0.10);
    env *= 1.0 - (0.56 - rough * 0.26) * darkBand;
    float boxGain = mix(1.05, 0.42, rough);
    env += mix(baseColor, float3(1.0, 0.97, 0.90), 0.30) * (softbox1 * 0.90 + softbox2 * 0.32) * boxGain;
    env += float3(0.85, 0.92, 1.0) * horizon * mix(0.22, 0.08, rough);
    return env;
}

float3 shadeSurface(float3 n, float3 viewDir, float3 baseColor, float rough, float ao, float selfShadow, float specBoost, float grain, float isEnamel) {
    float ndv = clamp(dot(n, viewDir), 0.001, 1.0);
    float3 refl = reflect(-viewDir, n);
    float3 camRefl = localToCam(refl);
    float fresnel = mix(0.18, 0.05, isEnamel) + mix(0.82, 0.95, isEnamel) * pow(1.0 - ndv, mix(3.0, 4.5, isEnamel));

    float3 keyDir = normalize(localRay(float3(-0.58, -0.52, -0.62)));
    float3 fillDir = normalize(localRay(float3(0.64, 0.36, -0.68)));
    float3 rimDir = normalize(localRay(float3(0.18, -0.76, 0.62)));

    float keyDiff = max(0.0, dot(n, keyDir));
    float fillDiff = max(0.0, dot(n, fillDir));
    float ndhKey = max(0.0, dot(n, normalize(keyDir + viewDir)));
    float ndhFill = max(0.0, dot(n, normalize(fillDir + viewDir)));
    float rim = max(0.0, dot(n, rimDir));

    // GGX-style microfacet specular exponent driven by local roughness!
    float alpha = max(0.09, rough * rough);
    float kExp = clamp(2.0 / (alpha * alpha) - 2.0, 6.0, 88.0);
    float specNorm = mix(0.88, 0.28, rough);
    float keySpec = pow(ndhKey, kExp) * (specNorm + specBoost) * (0.45 + 0.55 * selfShadow);
    float keySheen = pow(ndhKey, mix(14.0, 5.0, rough)) * mix(0.16, 0.26, rough) * ao * (0.60 + 0.40 * selfShadow);
    float fillSpec = pow(ndhFill, mix(26.0, 7.0, rough)) * mix(0.22, 0.12, rough) * ao;

    // For enamel/jewel inlays, specular reflects crisp white-tinted glass over deep saturated color!
    float3 envTint = mix(baseColor, float3(0.96, 0.98, 1.0), isEnamel * 0.72);
    float3 env = studioEnv(camRefl, envTint, rough);
    float3 specTint = mix(mix(baseColor, float3(1.0, 0.97, 0.88), 0.32), float3(1.0, 0.99, 0.97), isEnamel * 0.85);
    float3 fillTint = mix(baseColor, float3(0.84, 0.92, 1.0), 0.26 + isEnamel * 0.35);

    float shadowMix = 0.44 + 0.56 * selfShadow;
    float3 diffuse = baseColor * (mix(0.14, 0.18, isEnamel) + mix(0.34, 0.64, isEnamel) * keyDiff * shadowMix + 0.11 * fillDiff);
    float3 color = diffuse * ao
                 + env * mix(0.62 + 0.28 * fresnel, 0.16 + 0.66 * fresnel, isEnamel) * (0.30 + 0.70 * ao) * shadowMix
                 + specTint * (keySpec + keySheen)
                 + fillTint * fillSpec
                 + mix(baseColor, float3(1.0, 0.98, 0.95), 0.34) * rim * fresnel * 0.36;
    color += baseColor * grain;
    float lum = dot(color, float3(0.299, 0.587, 0.114));
    float scale = lum > 0.62 ? (0.62 + (lum - 0.62) / (1.0 + (lum - 0.62) * 1.12)) / lum : 1.0;
    return clamp(color * scale, 0.0, 1.0);
}

half3 faceColor(float2 uv, float side, float3 edge, float3 viewDir) {
    float2 muv = float2(uv.x * side, uv.y);
    float2 n = float2(0.0);
    float ao = 1.0;
    float rough = 0.28;
    float isEnamel = 0.0;
    float selfShadow = 1.0;
    float3 baseColor = metal;
    float2 sampUv = muv;

    if (side > 0.0) {
        // 6-step Parallax Occlusion Mapping (real 3D relief depth shift when rotating!)
        float2 viewOffset = float2(viewDir.x, viewDir.y) * (0.052 / max(abs(viewDir.z), 0.38));
        float prevH = 1.0;
        float prevDepth = 0.0;
        float2 bestUv = muv;
        float layerDepth = 1.0 / 6.0;
        for (int s = 1; s <= 6; ++s) {
            float curDepth = float(s) * layerDepth;
            float2 curUv = muv - viewOffset * curDepth;
            float h = heightAt(curUv);
            if (1.0 - h <= curDepth) {
                float after = (1.0 - h) - curDepth;
                float before = (1.0 - prevH) - prevDepth;
                float weight = after / min(after - before, -0.0001);
                bestUv = mix(curUv, muv - viewOffset * prevDepth, clamp(weight, 0.0, 1.0));
                break;
            }
            prevH = h;
            prevDepth = curDepth;
            bestUv = curUv;
        }
        sampUv = bestUv;

        float2 txy = tile(sampUv);
        float3 field = medalMap.eval(txy + float2(256.0, 0.0)).rgb;
        float3 mat = medalMap.eval(txy + float2(256.0, 256.0)).rgb;
        float h0 = mat.r;
        rough = mat.g;
        isEnamel = mat.b * enamelStrength;
        n = (field.rg * 255.0 - 128.0) / 124.0;
        ao = clamp(0.32 + 0.84 * field.b, 0.24, 1.12);
        baseColor = mix(metal, accent, isEnamel);

        // 4-step directional self-shadowing along key light!
        float3 keyDir = normalize(localRay(float3(-0.58, -0.52, -0.62)));
        float2 lStep = keyDir.xy * 0.022;
        float occ = 0.0;
        for (int k = 1; k <= 4; ++k) {
            float fk = float(k);
            float hs = heightAt(sampUv + lStep * fk);
            occ = max(occ, hs - h0 - fk * 0.085);
        }
        selfShadow = 1.0 - clamp(occ * 2.1, 0.0, 0.62);
    } else {
        float2 txy = tile(muv);
        float2 art = (muv - reverseRelief.xy) / max(reverseRelief.z, 0.01);
        float inlay = (1.0 - smoothstep(0.53, 0.66, abs(art.x))) * (1.0 - smoothstep(0.36, 0.49, abs(art.y + 0.14)));
        if (inlay > 0.0 && reverseRelief.z > 0.0) {
            float3 field = reverseMap.eval((art + 1.0) * 256.0).rgb;
            n = (field.rg * 255.0 - 128.0) * (1.12 / 127.0) * inlay;
            ao = mix(0.95, clamp(0.38 + 0.84 * field.b, 0.28, 1.10), inlay);
            rough = mix(0.52, 0.26, inlay * smoothstep(0.38, 0.72, field.b));
        } else {
            ao = 0.94;
            rough = 0.48;
        }
        float3 engraving = medalMap.eval(txy + float2(0.0, 256.0)).rgb;
        n += (engraving.rg * 255.0 - 128.0) * (1.55 / 124.0);
        float carve = engraving.b;
        ao *= 1.0 - 0.58 * carve;
        rough = mix(rough, 0.72, carve);
    }

    // Crisp minted rim: mirror-polished outer fillet bevel, recessed satin channel, fine raised bead
    float border = edge.z;
    float fillet = 1.0 - smoothstep(0.0, 0.044, border);
    float filletCurve = sin(fillet * 1.5707963);
    float channel = smoothstep(0.040, 0.050, border) - smoothstep(0.057, 0.068, border);
    float bead = smoothstep(0.062, 0.070, border) - smoothstep(0.078, 0.088, border);
    float2 edgeGrad = float2(edge.x * side, edge.y);
    n = n * (1.0 - 0.68 * fillet) - edgeGrad * (filletCurve * 0.94 + (bead - channel) * 0.14);
    ao = ao * (1.0 - 0.30 * channel) + 0.10 * bead;
    rough = mix(rough, 0.11, filletCurve * 0.85 + bead * 0.40);
    rough = mix(rough, 0.68, channel * 0.55);
    float specBoost = filletCurve * 0.52 + bead * 0.18;

    float nz = sqrt(max(0.08, 1.0 - clamp(dot(n, n), 0.0, 0.92)));
    float3 normal = normalize(float3(n.x * side, n.y, -nz * side));

    // Fine sandblasted micro-sparkle on matte areas vs sleek brushed grain on polished areas
    float sand = sin(sampUv.x * 610.0 + sin(sampUv.y * 430.0) * 1.9) * sin(sampUv.y * 570.0 + sampUv.x * 190.0);
    float brushed = sin(sampUv.y * 520.0 + sin(sampUv.x * 113.0) * 0.5);
    float grain = (brushed * 0.008 * (1.0 - rough) + sand * 0.016 * rough) * (1.0 - isEnamel * 0.85);

    float3 col = shadeSurface(normal, viewDir, baseColor, rough, ao, selfShadow, specBoost, grain, isEnamel);
    return half3(clamp(col, 0.0, 1.0));
}

half3 sideColor(float3 hit, float3 viewDir, float2 outGrad) {
    float2 gnorm = -normalize(outGrad + float2(1e-5, 0.0));
    float layer = abs(hit.z) / depth;
    float filletAmt = smoothstep(0.56, 1.0, layer);
    float zTilt = sign(hit.z) * pow(filletAmt, 1.35) * 0.78;
    float3 normal = normalize(float3(gnorm.x, gnorm.y, zTilt));
    float reeding = sin((atan(gnorm.y, gnorm.x)) * 64.0) * 0.010 * (1.0 - filletAmt);
    float lip = smoothstep(0.66, 0.96, layer);
    float groove = smoothstep(0.32, 0.44, layer) - smoothstep(0.49, 0.61, layer);
    float ao = 0.68 + 0.34 * lip - 0.16 * groove;
    float rough = mix(0.38, 0.12, filletAmt);
    float3 col = shadeSurface(normal, viewDir, metal, rough, ao, 1.0, lip * 0.40, reeding, 0.0);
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

    float faceCov = 0.0;
    half3 faceCol = half3(0.0);
    float aaWidth = max(px * 1.35, 0.0020);

    float3 fHit = p + ray * high;
    float fD = -1.0;
    if (max(abs(fHit.x), abs(fHit.y)) <= 1.04 && abs(ray.z) > 0.00001 && abs(abs(fHit.z) - depth) < 0.0005) {
        float3 fEdge = profile(fHit.xy);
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

    float speed = max(length(ray.xy), 0.0001);
    float tPrev = high;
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
        float3 sHit = p + ray * bestT;
        float3 sEdge = profile(sHit.xy);
        sideCol = sideColor(sHit, viewDir, sEdge.xy * 255.0 - 128.0);
        sideCov = smoothstep(-aaWidth * 1.55, 0.0, maxD);
    }

    half4 bg = shadowColor(pos);
    float totalCov = max(faceCov, sideCov);
    if (totalCov <= 0.001) return bg;

    half3 medalRgb = mix(sideCol, faceCol, faceCov);
    return half4(mix(bg.rgb, medalRgb, totalCov), mix(bg.a, 1.0, totalCov));
}
"""
