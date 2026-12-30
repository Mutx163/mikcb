package com.mutx163.qingyu.pages.statistics

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Inflater
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos

class MedalPoseTest {
    private val front = MedalPose(x = 140f, y = 210f, radius = 100f)

    @Test
    fun `正面命中天平轴且镂空可点穿`() {
        val profile = loadProfile("balanced")
        assertTrue(front.contains(140f, 210f, profile))
        assertFalse(front.contains(82f, 200f, profile))
        assertFalse(front.contains(140f, 340f, profile))
    }

    @Test
    fun `翻面后月牙实体和缺口互换`() {
        val profile = loadProfile("night_owl")
        val back = front.copy(yaw = MedalTurn / 2)
        assertTrue(front.contains(90f, 210f, profile))
        assertFalse(front.contains(190f, 210f, profile))
        assertFalse(back.contains(90f, 210f, profile))
        assertTrue(back.contains(190f, 210f, profile))
    }

    @Test
    fun `侧转只命中有厚度的窄边`() {
        val profile = loadProfile("balanced")
        val edge = front.copy(yaw = MedalTurn / 4)
        assertTrue(edge.contains(144f, 210f, profile))
        assertFalse(edge.contains(152f, 210f, profile))
    }

    @Test
    fun `拖动可以绕转并限制俯仰`() {
        val dragged = front.copy(yaw = MedalTurn - 0.1f).drag(10f, -1000f)
        assertEquals(0.116f, dragged.yaw, 0.0001f)
        assertEquals(1.18f, dragged.pitch, 0f)
        assertEquals(-1.18f, dragged.drag(0f, 1000f).pitch, 0f)
    }

    @Test
    fun `从缩略图沿弧线升起并回到原位`() {
        val origin = MedalPose(x = 30f, y = 320f, radius = 20f)
        val center = front.copy(dim = 0.73f, height = 1f)
        val start = origin.launch(center, 0f, 50f)
        assertEquals(0f, start.pitch, 0f)
        assertEquals(origin, start.copy(pitch = 0f))
        assertEquals(215f, origin.launch(center, 0.5f, 50f).y, 0.0001f)
        val opened = origin.launch(center, 1f, 50f)
        assertEquals(center.copy(yaw = MedalTurn + 0.22f, pitch = -0.10f), opened)
        val returned = opened.returnTo(origin, 1f)
        assertEquals(1f, cos(returned.yaw), 0.0001f)
        assertEquals(0f, returned.pitch, 0f)
        assertEquals(origin, returned.copy(yaw = 0f, pitch = 0f))
    }

    private fun loadProfile(id: String): MedalProfile {
        val path = "android/app/src/main/res/drawable-nodpi/stats_medal_$id.png"
        val imageFile = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, path) }
            .first { it.isFile }
        val png = readRgbPng(imageFile)
        val size = MedalProfileSize
        require(png.width >= size && png.height >= size) { "勋章贴图尺寸不足：${png.width}x${png.height}" }
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            System.arraycopy(png.pixels, y * png.width, pixels, y * size, size)
        }
        return MedalProfile(pixels)
    }

    /** 最小 PNG 解码（8bit RGB、非隔行）；Android 单测编译路径没有 `java.desktop`，不能用 ImageIO。 */
    private fun readRgbPng(file: File): DecodedPng {
        val bytes = file.readBytes()
        val signature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        require(bytes.size > 8 && signature.indices.all { bytes[it] == signature[it] }) { "不是 PNG：$file" }
        var pos = 8
        var width = 0
        var height = 0
        var bitDepth = 0
        var colorType = 0
        var interlace = 0
        val idat = ByteArrayOutputStream()
        while (pos + 8 <= bytes.size) {
            val length = beInt(bytes, pos)
            val type = String(bytes, pos + 4, 4, Charsets.US_ASCII)
            pos += 8
            when (type) {
                "IHDR" -> {
                    width = beInt(bytes, pos)
                    height = beInt(bytes, pos + 4)
                    bitDepth = bytes[pos + 8].toInt() and 0xFF
                    colorType = bytes[pos + 9].toInt() and 0xFF
                    interlace = bytes[pos + 12].toInt() and 0xFF
                }
                "IDAT" -> idat.write(bytes, pos, length)
                "IEND" -> break
            }
            pos += length + 4
        }
        require(bitDepth == 8 && colorType == 2 && interlace == 0) {
            "仅支持 8bit RGB 非隔行 PNG：bitDepth=$bitDepth colorType=$colorType interlace=$interlace"
        }
        val stride = width * 3
        val raw = ByteArray(height * (stride + 1))
        val inflater = Inflater()
        try {
            inflater.setInput(idat.toByteArray())
            var offset = 0
            while (offset < raw.size) {
                val read = inflater.inflate(raw, offset, raw.size - offset)
                if (read == 0) {
                    require(inflater.finished()) { "PNG 数据未完整解压" }
                    break
                }
                offset += read
            }
        } finally {
            inflater.end()
        }
        val bpp = 3
        for (y in 0 until height) {
            val row = y * (stride + 1)
            val filter = raw[row].toInt() and 0xFF
            val cur = row + 1
            val prev = row - (stride + 1) + 1
            for (x in 0 until stride) {
                val left = if (x >= bpp) raw[cur + x - bpp].toInt() and 0xFF else 0
                val up = if (y > 0) raw[prev + x].toInt() and 0xFF else 0
                val upLeft = if (y > 0 && x >= bpp) raw[prev + x - bpp].toInt() and 0xFF else 0
                val value = raw[cur + x].toInt() and 0xFF
                val decoded = when (filter) {
                    0 -> value
                    1 -> value + left
                    2 -> value + up
                    3 -> value + (left + up) / 2
                    4 -> value + paeth(left, up, upLeft)
                    else -> throw IllegalStateException("未知 PNG 过滤器：$filter")
                }
                raw[cur + x] = decoded.toByte()
            }
        }
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val cur = y * (stride + 1) + 1
            for (x in 0 until width) {
                val r = raw[cur + x * 3].toInt() and 0xFF
                val g = raw[cur + x * 3 + 1].toInt() and 0xFF
                val b = raw[cur + x * 3 + 2].toInt() and 0xFF
                pixels[y * width + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return DecodedPng(width, height, pixels)
    }

    private fun beInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)

    private fun paeth(a: Int, b: Int, c: Int): Int {
        val p = a + b - c
        val pa = abs(p - a)
        val pb = abs(p - b)
        val pc = abs(p - c)
        return when {
            pa <= pb && pa <= pc -> a
            pb <= pc -> b
            else -> c
        }
    }

    private class DecodedPng(val width: Int, val height: Int, val pixels: IntArray)
}
