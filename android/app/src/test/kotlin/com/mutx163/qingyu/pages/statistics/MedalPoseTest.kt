package com.mutx163.qingyu.pages.statistics

import com.mutx163.qingyu.statistics.CourseStub
import com.mutx163.qingyu.statistics.StatisticsService
import java.io.File
import kotlin.math.cos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MedalPoseTest {
    private val front = MedalPose(x = 140f, y = 210f, radius = 100f)

    @Test
    fun `每项成就都有可绘制的网格和材质`() {
        val course = CourseStub("A", "", "", 1, 1, 2, "08:00", "09:40")
        val achievements = StatisticsService.calculateAchievements(listOf(course), currentWeek = 1)
        assertEquals(12, achievements.map { it.id }.distinct().size)
        for (achievement in achievements) {
            val mesh = loadProfile(achievement.id)
            assertTrue(mesh.indexCount > 0 && mesh.indexCount % 3 == 0)
            val vertexCount = mesh.vertices.capacity() / MedalMesh.Stride
            val indices = mesh.indices.asShortBuffer()
            while (indices.hasRemaining()) {
                assertTrue(achievement.id, (indices.get().toInt() and 0xffff) < vertexCount)
            }
            assertEquals("PNG", String(mesh.bytes, mesh.textureOffset + 1, 3, Charsets.US_ASCII))
            val shade = mesh.decodeOcclusion()
            val facePixels = MedalMesh.FaceSize * MedalMesh.FaceSize
            assertEquals(2 * facePixels, shade.remaining())
            for (start in listOf(0, facePixels)) {
                assertTrue(achievement.id, (start until start + facePixels).any { shade.get(it).toInt() > 40 })
            }
        }
    }

    @Test
    fun `正面命中天平轴且镂空可点穿`() {
        val profile = loadProfile("balanced")
        assertTrue(front.contains(140f, 210f, profile))
        assertTrue(front.contains(82f, 200f, profile)) // 左托盘上方的斜边
        assertFalse(front.contains(83f, 213f, profile))
        assertFalse(front.contains(197f, 213f, profile))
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

    private fun loadProfile(id: String): MedalMesh {
        val path = "android/app/src/main/assets/medals/$id.mesh"
        val file = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, path) }.first { it.isFile }
        return MedalMesh(file.readBytes())
    }
}
