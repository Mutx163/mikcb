// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package com.mutx163.qingyu.components

import android.animation.ValueAnimator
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
import androidx.compose.ui.graphics.luminance
import com.mutx163.qingyu.theme.QingyuIconColors
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.isActive
import top.yukonga.miuix.kmp.material.RuntimeShader
import top.yukonga.miuix.kmp.material.asBrush
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun QingyuBrandGlow(modifier: Modifier, visible: Boolean, fullPage: Boolean = false) {
    if (!visible) return
    val dark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val teal = Color(QingyuIconColors.TEAL)
    val cyan = Color(QingyuIconColors.CYAN)
    val strength = when {
        fullPage -> 1f
        dark -> 0.22f
        else -> 0.36f
    }
    val palettes = remember(fullPage, dark) {
        if (!fullPage) return@remember listOf(
            listOf(teal, lerp(cyan, Color.White, 0.35f), cyan, lerp(teal, Color.White, 0.45f)),
        )
        if (dark) return@remember listOf(
            listOf(
                Color(0xFF115A83).copy(alpha = 0.50f), Color(0xFF135D79).copy(alpha = 0.55f),
                Color(0xFF178C9B).copy(alpha = 0.55f), Color(0xFF215494).copy(alpha = 0.48f),
            ),
            listOf(
                Color(0xFF176E88).copy(alpha = 0.55f), Color(0xFF206596).copy(alpha = 0.48f),
                Color(0xFF1C758D).copy(alpha = 0.55f), Color(0xFF178C84).copy(alpha = 0.50f),
            ),
            listOf(
                Color(0xFF17697B).copy(alpha = 0.50f), Color(0xFF23598A).copy(alpha = 0.55f),
                Color(0xFF278B96).copy(alpha = 0.50f), Color(0xFF2253A0).copy(alpha = 0.55f),
            ),
        )
        listOf(
            listOf(Color(0xFFA1E0D8), Color(0xFFD5EEF7), Color(0xFF93C4ED), Color(0xFFB4E6E1)),
            listOf(Color(0xFF9FD6ED), Color(0xFFC5ECE9), Color(0xFFA6D6EF), Color(0xFF8ED9D1)),
            listOf(Color(0xFF9DDBD4), Color(0xFFACCEF0), Color(0xFFD4EEF5), Color(0xFFA1DCE7)),
        )
    }
    val shaderSupported = !LocalInspectionMode.current &&
        ValueAnimator.areAnimatorsEnabled() && isRuntimeShaderSupported()
    if (!shaderSupported) {
        Spacer(modifier.drawWithCache {
            if (fullPage) {
                val wash = Brush.linearGradient(
                    colors = palettes.first().take(3),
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
            0.8f, 0.2f, 1f,
            0.8f, 0.9f, 1f,
            0.2f, 0.9f, 1f,
            0.2f, 0.2f, 1f,
        )
        floatArrayOf(
            0.31f, 0.56f, 0.38f, 0.58f, 0.64f, 0.40f,
            0.68f, 0.45f, 0.36f, 0.44f, 0.42f, 0.38f,
        )
    }
    val positions = remember { FloatArray(8) }
    val colors = remember { FloatArray(16) }
    val shader = remember(points, palettes, strength) {
        RuntimeShader(BrandGlowShader).apply {
            setFloatUniform("uBound", floatArrayOf(0f, if (fullPage) 0.2f else 0f, 1f, if (fullPage) 0.8f else 1f))
            setFloatUniform("uTranslateY", 0f)
            setFloatUniform("uAlphaMulti", strength)
            setFloatUniform("uFadeEdges", if (fullPage) 0f else 1f)
            setFloatUniform("uNoiseScale", 1.5f)
            setFloatUniform("uPointRadiusMulti", 1f)
            setFloatUniform("uLightOffset", if (fullPage) (if (dark) 0f else 0.1f) else 0.06f)
            setFloatUniform("uSaturateOffset", if (fullPage) (if (dark) 0.17f else 0.2f) else 0.12f)
            setFloatUniform("uPoints", points)
        }
    }
    val phase = remember { mutableFloatStateOf(0f) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    // 沿用官方 BgEffectModifier 的暂停续播方式，转场只停时钟，不替换背景。
    LaunchedEffect(lifecycle) {
        if (lifecycle != Lifecycle.State.RESUMED) return@LaunchedEffect
        val startPhase = phase.floatValue
        val origin = withFrameNanos { it }
        var lastFrame = origin
        while (isActive) {
            withFrameNanos { now ->
                if (now - lastFrame < 1_000_000_000L / 30L) return@withFrameNanos
                lastFrame = now
                val elapsedPhase = (now - origin) / 1_000_000_000f
                phase.floatValue = startPhase + elapsedPhase
            }
        }
    }
    Spacer(modifier.drawWithCache {
        shader.setFloatUniform("uResolution", size.width, size.height)
        val brush = shader.asBrush()
        onDrawBehind {
            val time = phase.floatValue
            val angle = if (fullPage) time else time / 16f * (2 * Math.PI).toFloat()
            for (i in 0 until 4) {
                if (fullPage) {
                    val movement = if (dark) 0.4f else 0.2f
                    val x = points[3 * i] + sin(angle + points[3 * i + 1]) * movement
                    positions[2 * i] = x
                    positions[2 * i + 1] = points[3 * i + 1] + cos(angle + x) * movement
                    continue
                }
                val offset = angle + i * 1.57f
                positions[2 * i] = points[3 * i] + sin(offset) * 0.11f
                positions[2 * i + 1] = points[3 * i + 1] + cos(offset) * 0.09f
            }
            val stage = if (fullPage) time / 6f else 0f
            val fraction = stage - stage.toInt()
            val blend = fraction * fraction * (3f - 2f * fraction)
            val start = palettes[stage.toInt() % palettes.size]
            val end = palettes[(stage.toInt() + 1) % palettes.size]
            for (i in 0 until 4) {
                val color = lerp(start[i], end[i], blend)
                colors[4 * i] = color.red
                colors[4 * i + 1] = color.green
                colors[4 * i + 2] = color.blue
                colors[4 * i + 3] = color.alpha
            }
            shader.setFloatUniform("uColors", colors)
            shader.setFloatUniform("uPointsAnim", positions)
            shader.setFloatUniform("uAnimTime", if (fullPage) time else sin(angle))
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
