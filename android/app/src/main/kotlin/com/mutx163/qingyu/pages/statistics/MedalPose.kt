package com.mutx163.qingyu.pages.statistics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.round
import kotlin.math.sin

internal const val MedalTurn = (2 * PI).toFloat()

/** 中心与半径用同一画布的像素，角度用弧度。 */
internal data class MedalPose(
    val x: Float,
    val y: Float,
    val radius: Float,
    val yaw: Float = 0f,
    val pitch: Float = 0f,
    val dim: Float = 0f,
    val height: Float = 0f,
) {
    fun launch(center: MedalPose, progress: Float, lift: Float): MedalPose {
        val weight = smooth(progress)
        val sine = sin(PI.toFloat() * progress)
        val arc = sine * sine
        return MedalPose(
            x = x + (center.x - x) * weight,
            y = y + (center.y - y) * weight - lift * arc,
            radius = radius + (center.radius - radius) * weight,
            yaw = MedalTurn * weight + 0.22f * progress,
            pitch = -0.10f * weight - 0.58f * arc,
            dim = 0.73f * smooth((progress * 2.2f).coerceAtMost(1f)),
            height = weight + arc,
        )
    }

    fun returnTo(origin: MedalPose, progress: Float): MedalPose {
        val weight = smooth(progress)
        return MedalPose(
            x = x + (origin.x - x) * weight,
            y = y + (origin.y - y) * weight,
            radius = radius + (origin.radius - radius) * weight,
            yaw = yaw + (round(yaw / MedalTurn) * MedalTurn - yaw) * weight,
            pitch = pitch * (1f - weight),
            dim = dim * (1f - weight),
            height = height * (1f - weight),
        )
    }

    fun drag(dx: Float, dy: Float) = copy(
        yaw = (yaw + dx * 0.0216f) % MedalTurn,
        pitch = (pitch - dy * 0.0108f).coerceIn(-1.18f, 1.18f),
    )

    fun spin(seconds: Float): MedalPose {
        val edge = sin(yaw)
        return copy(yaw = (yaw + seconds * (0.28f + 0.4f * edge * edge)) % MedalTurn)
    }

    // 使用 MedalShader 同一条视线，检查端面和有厚度的外缘、孔壁。
    fun contains(touchX: Float, touchY: Float, profile: MedalProfile): Boolean {
        val u = (touchX - x) / radius
        val v = (touchY - y) / radius
        if (u * u + v * v >= 1.52f) return false
        val sinYaw = sin(yaw)
        val cosYaw = cos(yaw)
        val sinPitch = sin(pitch)
        val cosPitch = cos(pitch)
        val px = u * cosYaw + v * sinPitch * sinYaw
        val py = v * cosPitch
        val pz = u * sinYaw - v * sinPitch * cosYaw
        val rawRx = -0.16f * px - cosPitch * sinYaw
        val rawRy = -0.16f * py + sinPitch
        val rawRz = -0.16f * pz + cosPitch * cosYaw
        val norm = kotlin.math.sqrt(rawRx * rawRx + rawRy * rawRy + rawRz * rawRz)
        val rx = rawRx / norm
        val ry = rawRy / norm
        val rz = rawRz / norm
        val depth = 0.088f
        var low = -1.52f
        var high = 1.52f
        if (abs(rz) > 0.00001f) {
            val side = if (rz < 0f) -1f else 1f
            low = maxOf(low, (-side * depth - pz) / rz)
            high = minOf(high, (side * depth - pz) / rz)
        }
        if (abs(rz) <= 0.00001f && abs(pz) > depth) return false
        if (low > high) return false

        val faceX = px + rx * high
        val faceY = py + ry * high
        val faceZ = pz + rz * high
        if (abs(rz) > 0.00001f && abs(abs(faceZ) - depth) < 0.0001f &&
            maxOf(abs(faceX), abs(faceY)) <= 1f && profile.margin(faceX, faceY) >= 0f
        ) return true

        val speed = hypot(rx, ry)
        if (speed < 0.0001f) return false
        var t = high
        repeat(38) {
            if (t < low) return false
            val hitX = px + rx * t
            val hitY = py + ry * t
            val excess = hypot((abs(hitX) - 1f).coerceAtLeast(0f), (abs(hitY) - 1f).coerceAtLeast(0f))
            val distance = profile.margin(hitX, hitY) - excess
            if (distance >= -0.002f) return true
            t += minOf(-0.0035f, (distance + 0.0008f) * 0.90f) / speed
        }
        return false
    }

    private fun smooth(t: Float) = t * t * (3f - 2f * t)
}

internal const val MedalProfileSize = 256

/** 贴图左上象限的蓝通道存有符号距离，正值在金属内，负值在空隙内。 */
internal class MedalProfile(private val pixels: IntArray) {
    fun margin(x: Float, y: Float): Float {
        // 与贴图线性过滤一致，像素中心在半整数上。
        val u = ((x + 1f) * 128f - 0.5f).coerceIn(0f, 255f)
        val v = ((y + 1f) * 128f - 0.5f).coerceIn(0f, 255f)
        val left = u.toInt()
        val top = v.toInt()
        val right = minOf(left + 1, 255)
        val bottom = minOf(top + 1, 255)
        val fx = u - left
        val fy = v - top
        val upper = blue(left, top) * (1f - fx) + blue(right, top) * fx
        val lower = blue(left, bottom) * (1f - fx) + blue(right, bottom) * fx
        return (upper * (1f - fy) + lower * fy - 128f) / 512f
    }

    private fun blue(x: Int, y: Int) = pixels[y * MedalProfileSize + x] and 255
}
