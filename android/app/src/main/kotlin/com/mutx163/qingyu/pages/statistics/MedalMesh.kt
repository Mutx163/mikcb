package com.mutx163.qingyu.pages.statistics

import java.io.DataInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.InflaterInputStream
import kotlin.math.cos
import kotlin.math.sin

// 小端。两个 32 位计数后依次为顶点（float3 位置、short3 法线、short 材质号）、
// 16 位三角形索引、触摸点数与遮蔽图字节数（各 32 位）、16 位顶点映射、zlib 遮蔽图、六格材质 PNG。
internal class MedalMesh(val bytes: ByteArray) {
    companion object {
        const val Stride = 20
        const val Perspective = 0.2f
        const val FaceSize = 512
    }

    private val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    private val vertexCount = data.int
    val indexCount = data.int
    val vertices = ByteBuffer.wrap(bytes, 8, vertexCount * Stride).slice().order(ByteOrder.LITTLE_ENDIAN)
    val indices = ByteBuffer.wrap(bytes, 8 + vertices.capacity(), indexCount * 2).slice().order(ByteOrder.LITTLE_ENDIAN)
    private val profileOffset = 8 + vertices.capacity() + indices.capacity()
    private val pointCount = data.getInt(profileOffset)
    private val occlusionOffset = profileOffset + 8 + vertexCount * 2
    val textureOffset = occlusionOffset + data.getInt(profileOffset + 4)
    private val points = FloatArray(pointCount * 3)
    private val triangles = ShortArray(indexCount)
    private val horizontal = FloatArray(pointCount)
    private val vertical = FloatArray(pointCount)

    init {
        // 同一位置的棱边、不同材质各有绘制顶点，命中检测只需投影一次。
        val remap = ShortArray(vertexCount)
        data.position(profileOffset + 8)
        data.asShortBuffer().get(remap)
        for (i in 0 until vertexCount) {
            val offset = (remap[i].toInt() and 0xffff) * 3
            points[offset] = vertices.getFloat(i * Stride)
            points[offset + 1] = vertices.getFloat(i * Stride + 4)
            points[offset + 2] = vertices.getFloat(i * Stride + 8)
        }
        for (i in triangles.indices) {
            triangles[i] = remap[indices.getShort(i * 2).toInt() and 0xffff]
        }
    }

    fun decodeOcclusion(): ByteBuffer {
        val pixels = ByteArray(FaceSize * FaceSize * 2)
        val compressed = bytes.inputStream(occlusionOffset, textureOffset - occlusionOffset)
        DataInputStream(InflaterInputStream(compressed)).use { it.readFully(pixels) }
        return ByteBuffer.wrap(pixels)
    }

    // 仅在按下时投影一次。与 medal.vert 同向，省略始终为正的透视除数。
    fun intersects(u: Float, v: Float, yaw: Float, pitch: Float): Boolean {
        val cy = cos(yaw)
        val sy = sin(yaw)
        val cp = cos(pitch)
        val sp = sin(pitch)
        for (i in 0 until pointCount) {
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
