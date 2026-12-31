package com.mutx163.qingyu.pages.statistics

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.sin

// 小端。两个 32 位计数后依次为顶点（float3 位置、short3 法线、short 材质号）、
// 16 位三角形索引、六格材质光照 PNG。坐标和面序来自同一枚 GLB。
internal class MedalMesh(val bytes: ByteArray) {
    companion object {
        const val Stride = 20
        const val Perspective = 0.2f
    }

    private val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    private val vertexCount = data.int
    val indexCount = data.int
    val vertices = ByteBuffer.wrap(bytes, 8, vertexCount * Stride).slice().order(ByteOrder.LITTLE_ENDIAN)
    val indices = ByteBuffer.wrap(bytes, 8 + vertices.capacity(), indexCount * 2).slice().order(ByteOrder.LITTLE_ENDIAN)
    val textureOffset = 8 + vertices.capacity() + indices.capacity()
    private val points = FloatArray(vertexCount * 3).also { xyz ->
        for (i in 0 until vertexCount) {
            xyz[i * 3] = vertices.getFloat(i * Stride)
            xyz[i * 3 + 1] = vertices.getFloat(i * Stride + 4)
            xyz[i * 3 + 2] = vertices.getFloat(i * Stride + 8)
        }
    }
    private val triangles = ShortArray(indexCount).also { indices.asShortBuffer().get(it) }
    private val horizontal = FloatArray(vertexCount)
    private val vertical = FloatArray(vertexCount)

    // 仅在按下时投影一次。与 medal.vert 同向，省略始终为正的透视除数。
    fun intersects(u: Float, v: Float, yaw: Float, pitch: Float): Boolean {
        val cy = cos(yaw)
        val sy = sin(yaw)
        val cp = cos(pitch)
        val sp = sin(pitch)
        for (i in 0 until vertexCount) {
            val x = points[i * 3]
            val y = points[i * 3 + 1]
            val z = points[i * 3 + 2]
            val depth = z * cy - x * sy
            val w = 1f - (depth * cp - y * sp) * Perspective
            horizontal[i] = x * cy + z * sy - u * w
            vertical[i] = y * cp + depth * sp - v * w
        }
        for (i in 0 until indexCount step 3) {
            val a = triangles[i].toInt() and 0xffff
            val b = triangles[i + 1].toInt() and 0xffff
            val c = triangles[i + 2].toInt() and 0xffff
            val ab = horizontal[a] * vertical[b] - vertical[a] * horizontal[b]
            if (ab < 0f) continue
            val bc = horizontal[b] * vertical[c] - vertical[b] * horizontal[c]
            if (bc < 0f) continue
            val ca = horizontal[c] * vertical[a] - vertical[c] * horizontal[a]
            if (ca >= 0f && ab + bc + ca > 0f) return true
        }
        return false
    }
}
