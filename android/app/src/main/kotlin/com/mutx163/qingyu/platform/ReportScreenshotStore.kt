package com.mutx163.qingyu.platform

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

internal object ReportScreenshotStore {
    const val MAX_EDGE_PX: Int = 1600
    const val JPEG_QUALITY: Int = 80
    const val MAX_SCREENSHOTS: Int = 20

    fun directory(context: android.content.Context): File =
        File(context.filesDir, "report_screenshots")

    /** 清理不属于当前时间窗的旧截图目录/文件，避免长期占盘。 */
    fun pruneOld(directory: File, keepSinceMs: Long, nowMs: Long = System.currentTimeMillis()) {
        if (!directory.isDirectory) return
        directory.listFiles()?.forEach { file ->
            if (file.lastModified() < nowMs - 24 * 3600_000L || file.lastModified() < keepSinceMs - 60_000L) {
                file.delete()
            }
        }
    }

    fun saveJpeg(directory: File, bitmap: Bitmap, capturedAtMs: Long, pageTag: String): File? {
        val scaled = scaleDown(bitmap, MAX_EDGE_PX)
        return try {
            val dir = File(directory, capturedAtMs.toString()).apply { mkdirs() }
            val safePage = pageTag.filter { it.isLetterOrDigit() || it == '_' || it == '.' }.take(30).ifEmpty { "page" }
            val file = File(dir, "screenshot-${safePage}-$capturedAtMs.jpg")
            file.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
            if (scaled !== bitmap) scaled.recycle()
            file
        } catch (_: Exception) {
            null
        }
    }

    fun listInWindow(directory: File, fromMs: Long, toMs: Long): List<Pair<String, File>> {
        if (!directory.isDirectory) return emptyList()
        val stamp = SimpleDateFormat("HHmmss", Locale.US)
        return directory.listFiles().orEmpty()
            .filter { it.isDirectory && (it.name.toLongOrNull() ?: 0L) in (fromMs - 60_000L)..toMs }
            .sortedBy { it.name }
            .flatMap { sub ->
                sub.listFiles { f -> f.isFile && f.name.endsWith(".jpg") }?.sortedBy { it.name }.orEmpty()
            }
            .takeLast(MAX_SCREENSHOTS)
            .mapIndexed { index, file ->
                val ts = file.lastModified().takeIf { it > 0L } ?: file.nameWithoutExtension.substringAfterLast('-').toLongOrNull() ?: 0L
                val tag = file.nameWithoutExtension.removePrefix("screenshot-").substringBeforeLast('-')
                "screenshots/${(index + 1).toString().padStart(2, '0')}-${tag}-${stamp.format(Date(ts))}.jpg" to file
            }
    }

    internal fun scaleDown(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= maxEdge || longest <= 0) return bitmap
        val ratio = maxEdge.toFloat() / longest
        val w = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val h = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }

    fun compressJpegBytes(bitmap: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        scaleDown(bitmap, MAX_EDGE_PX).compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        return out.toByteArray()
    }
}
