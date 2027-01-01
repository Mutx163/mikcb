// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package com.mutx163.qingyu.components

import android.animation.ValueAnimator
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.mutx163.qingyu.theme.QingyuIconColors
import com.mutx163.qingyu.theme.QingyuTheme
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.isActive
import top.yukonga.miuix.kmp.material.RuntimeShader
import top.yukonga.miuix.kmp.material.asBrush
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun QingyuBrandGlow(modifier: Modifier, visible: Boolean, fullPage: Boolean = false) {
    if (!visible) return
    val dark = isSystemInDarkTheme()
    val teal = Color(QingyuIconColors.TEAL)
    val cyan = Color(QingyuIconColors.CYAN)
    val strength = if (dark) 0.22f else 0.36f
    val palette = remember(fullPage, dark) {
        if (fullPage) {
            val surface = Color(QingyuTheme.scaffoldBackground(dark))
            return@remember listOf(
                teal,
                lerp(cyan, surface, 0.72f),
                lerp(cyan, Color(QingyuIconColors.BLUE), 0.60f),
                lerp(teal, surface, 0.48f),
            )
        }
        listOf(teal, lerp(cyan, Color.White, 0.35f), cyan, lerp(teal, Color.White, 0.45f))
    }
    val shaderSupported = !LocalInspectionMode.current &&
        ValueAnimator.areAnimatorsEnabled() && isRuntimeShaderSupported()
    if (!shaderSupported) {
        Spacer(modifier.drawWithCache {
            if (fullPage) {
                val wash = Brush.linearGradient(
                    colors = listOf(palette[0], palette[1], palette[2]).map { it.copy(alpha = strength) },
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                )
                return@drawWithCache onDrawBehind { drawRect(wash) }
            }
            val glow = Brush.radialGradient(
                colors = listOf(lerp(teal, cyan, 0.4f).copy(alpha = strength), Color.Transparent),
                center = Offset(size.width / 2, size.height / 2),
                radius = size.minDimension / 2,
            )
            onDrawBehind { drawRect(glow) }
        })
        return
    }

    val points = remember(fullPage) {
        if (fullPage) return@remember floatArrayOf(
            0.04f, 0.90f, 0.94f,
            0.92f, 0.72f, 0.92f,
            0.87f, 0.06f, 1.00f,
            0.09f, 0.19f, 0.88f,
        )
        floatArrayOf(
            0.31f, 0.56f, 0.38f, 0.58f, 0.64f, 0.40f,
            0.68f, 0.45f, 0.36f, 0.44f, 0.42f, 0.38f,
        )
    }
    val positions = remember { FloatArray(8) }
    val shader = remember(points, palette, strength) {
        RuntimeShader(BrandGlowShader).apply {
            setFloatUniform("uBound", floatArrayOf(0f, 0f, 1f, 1f))
            setFloatUniform("uTranslateY", 0f)
            setFloatUniform("uAlphaMulti", strength)
            setFloatUniform("uFadeEdges", if (fullPage) 0f else 1f)
            setFloatUniform("uNoiseScale", 1.5f)
            setFloatUniform("uPointRadiusMulti", 1f)
            setFloatUniform("uLightOffset", 0.06f)
            setFloatUniform("uSaturateOffset", 0.12f)
            setFloatUniform("uPoints", points)
            val colors = FloatArray(palette.size * 4)
            palette.forEachIndexed { index, color ->
                colors[index * 4] = color.red
                colors[index * 4 + 1] = color.green
                colors[index * 4 + 2] = color.blue
                colors[index * 4 + 3] = color.alpha
            }
            setFloatUniform("uColors", colors)
        }
    }
    val phase = remember { mutableFloatStateOf(0f) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    // 沿用官方 BgEffectModifier 的暂停续播方式，转场只停时钟，不替换背景。
    LaunchedEffect(lifecycle) {
        if (lifecycle != Lifecycle.State.RESUMED) return@LaunchedEffect
        val startPhase = phase.floatValue
        val cycle = (2 * Math.PI).toFloat()
        val origin = withFrameNanos { it }
        while (isActive) {
            withFrameNanos { now ->
                val elapsedPhase = (now - origin) % 16_000_000_000L / 16_000_000_000f * cycle
                phase.floatValue = (startPhase + elapsedPhase) % cycle
            }
        }
    }
    Spacer(modifier.drawWithCache {
        shader.setFloatUniform("uResolution", size.width, size.height)
        val brush = shader.asBrush()
        onDrawBehind {
            val angle = phase.floatValue
            for (i in 0 until 4) {
                val offset = angle + i * 1.57f
                positions[2 * i] = points[3 * i] + sin(offset) * 0.11f
                positions[2 * i + 1] = points[3 * i + 1] + cos(offset) * 0.09f
            }
            shader.setFloatUniform("uPointsAnim", positions)
            shader.setFloatUniform("uAnimTime", sin(angle))
            drawRect(brush)
        }
    })
}

private const val BrandGlowShader = """
    uniform vec2 uResolution;
    uniform float uAnimTime;
    uniform vec4 uBound;
    uniform float uTranslateY;
    uniform vec3 uPoints[4];
    uniform vec2 uPointsAnim[4];
    uniform vec4 uColors[4];
    uniform float uAlphaMulti;
    uniform float uFadeEdges;
    uniform float uNoiseScale;
    uniform float uPointRadiusMulti;
    uniform float uSaturateOffset;
    uniform float uLightOffset;

    vec3 rgb2hsv(vec3 c) {
        vec4 K = vec4(0.0, -1.0 / 3.0, 2.0 / 3.0, -1.0);
        vec4 p = mix(vec4(c.bg, K.wz), vec4(c.gb, K.xy), step(c.b, c.g));
        vec4 q = mix(vec4(p.xyw, c.r), vec4(c.r, p.yzx), step(p.x, c.r));
        float d = q.x - min(q.w, q.y);
        float e = 1.0e-10;
        return vec3(abs(q.z + (q.w - q.y) / (6.0 * d + e)), d / (q.x + e), q.x);
    }

    vec3 hsv2rgb(vec3 c) {
        vec4 K = vec4(1.0, 2.0 / 3.0, 1.0 / 3.0, 3.0);
        vec3 p = abs(fract(c.xxx + K.xyz) * 6.0 - K.www);
        return c.z * mix(K.xxx, clamp(p - K.xxx, 0.0, 1.0), c.y);
    }

    float hash(vec2 p) {
        vec3 p3 = fract(vec3(p.xyx) * 0.13);
        p3 += dot(p3, p3.yzx + 3.333);
        return fract((p3.x + p3.y) * p3.z);
    }

    float perlin(vec2 x) {
        vec2 i = floor(x); vec2 f = fract(x);

        float a = hash(i); float b = hash(i + vec2(1.0, 0.0));
        float c = hash(i + vec2(0.0, 1.0)); float d = hash(i + vec2(1.0, 1.0));

        vec2 u = f * f * (3.0 - 2.0 * f);
        return mix(a, b, u.x) + (c - a) * u.y * (1.0 - u.x) + (d - b) * u.x * u.y;
    }

    float gradientNoise(in vec2 uv) {
        return fract(52.9829189 * fract(dot(uv, vec2(0.06711056, 0.00583715))));
    }

    vec4 main(vec2 fragCoord){
        vec2 vUv = fragCoord/uResolution;
        vUv.y = 1.0-vUv.y;
        vec2 uv = vUv;
        uv -= vec2(0., uTranslateY);
        uv.xy -= uBound.xy;
        uv.xy /= uBound.zw;

        vec4 color = vec4(0.0);
        float noiseValue = perlin(vUv * uNoiseScale + vec2(-uAnimTime, -uAnimTime));

        for (int i = 0; i < 4; i++){
            vec4 pointColor = uColors[i];
            pointColor.rgb *= pointColor.a;
            vec2 point = uPointsAnim[i];
            float rad = uPoints[i].z * uPointRadiusMulti;

            float d = distance(uv, point);
            float pct = 1.0 - smoothstep(0., rad, d);
            color.rgb = mix(color.rgb, pointColor.rgb, pct);
            color.a = mix(color.a, pointColor.a, pct);
        }

        float oppositeNoise = smoothstep(0., 1., noiseValue);
        color.rgb /= max(color.a, 0.0001);
        vec3 hsv = rgb2hsv(color.rgb);
        hsv.y = mix(hsv.y, 0.0, oppositeNoise * uSaturateOffset);
        color.rgb = hsv2rgb(hsv);
        color.rgb += oppositeNoise * uLightOffset;

        color.a = clamp(color.a, 0., 1.);
        color.a *= uAlphaMulti;

        color += (10.0 / 255.0) * gradientNoise(fragCoord.xy) - (5.0 / 255.0);
        color.a = clamp(color.a, 0., 1.);
        if (uFadeEdges > 0.5) {
            color.a *= smoothstep(0., 0.18, vUv.y) * smoothstep(0., 0.18, 1. - vUv.y)
                * smoothstep(0., 0.13, vUv.x) * smoothstep(0., 0.13, 1. - vUv.x);
        }
        return vec4(color.rgb * color.a, color.a);
    }
"""
