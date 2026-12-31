package com.mutx163.qingyu.platform

import android.graphics.Bitmap
import com.mutx163.qingyu.infra.ReportCapture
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

    fun saveJpeg(recording: File, bitmap: Bitmap, pageTag: String): File? {
        val scaled = scaleDown(bitmap, MAX_EDGE_PX)
        return try {
            val dir = ReportCapture.screenshotDirectory(recording).apply { mkdirs() }
            val safePage = pageTag.filter { it.isLetterOrDigit() || it == '_' || it == '.' }.take(30).ifEmpty { "page" }
            val temp = File.createTempFile("screenshot-$safePage-", ".tmp", dir)
            try {
                val written = temp.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
                val file = File(dir, "${temp.nameWithoutExtension}.jpg")
                file.takeIf { written && temp.renameTo(file) }
            } finally {
                temp.delete()
            }
        } catch (_: Exception) {
            null
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    fun listForRecording(recording: File): List<Pair<String, File>> {
        val directory = ReportCapture.screenshotDirectory(recording)
        val stamp = SimpleDateFormat("HHmmss", Locale.US)
        return directory.listFiles { file -> file.isFile && file.name.endsWith(".jpg") }.orEmpty()
            .sortedWith(compareBy<File> { it.lastModified() }.thenBy { it.name })
            .takeLast(MAX_SCREENSHOTS)
            .mapIndexed { index, file ->
                val ts = file.lastModified()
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
