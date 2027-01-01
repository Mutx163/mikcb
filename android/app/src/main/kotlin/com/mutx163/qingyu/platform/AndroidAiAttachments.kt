package com.mutx163.qingyu.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream

class AndroidAiAttachments(private val context: Context) {
    fun read(uri: Uri, pageNumber: Int = 1): String {
        val bitmap = when (context.contentResolver.getType(uri)) {
            "application/pdf" -> {
                val descriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: error("ai_image_missing")
                descriptor.use { file ->
                    PdfRenderer(file).use { renderer ->
                        require(pageNumber in 1..renderer.pageCount) { "ai_page_missing" }
                        renderer.openPage(pageNumber - 1).use { page ->
                            val width = minOf(page.width * 2, 2200)
                            val image = Bitmap.createBitmap(width, page.height * width / page.width, Bitmap.Config.ARGB_8888)
                            image.eraseColor(android.graphics.Color.WHITE)
                            page.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            image
                        }
                    }
                }
            }
            else -> {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                require(bounds.outWidth > 0 && bounds.outHeight > 0) { "ai_image_missing" }
                val sample = generateSequence(1) { it * 2 }.first { maxOf(bounds.outWidth, bounds.outHeight) / it <= 3000 }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
                    ?: error("ai_image_missing")
            }
        }
        return try {
            val bytes = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes)
            require(bytes.size() <= 4 * 1024 * 1024) { "ai_image_too_large" }
            "data:image/png;base64," + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
        } finally { bitmap.recycle() }
    }
}
