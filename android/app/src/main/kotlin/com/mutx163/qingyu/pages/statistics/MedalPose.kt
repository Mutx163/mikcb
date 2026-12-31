package com.mutx163.qingyu.pages.statistics

import kotlin.math.PI
import kotlin.math.cos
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

    fun contains(touchX: Float, touchY: Float, profile: MedalMesh): Boolean {
        val u = (touchX - x) / radius
        val v = (y - touchY) / radius
        if (u * u + v * v > 1f) return false
        return profile.intersects(u, v, yaw, pitch)
    }

    private fun smooth(t: Float) = t * t * (3f - 2f * t)
}
