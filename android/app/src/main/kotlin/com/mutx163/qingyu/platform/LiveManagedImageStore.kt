package com.mutx163.qingyu.platform

import android.content.Context
import android.net.Uri
import com.mutx163.qingyu.ExternalImportReader
import com.mutx163.qingyu.pages.live.LiveImagePickLogic
import java.io.File

sealed interface LiveImagePickOutcome {
    data class Stored(val path: String) : LiveImagePickOutcome
    data object TooLarge : LiveImagePickOutcome
    data object Failed : LiveImagePickOutcome
}

object LiveManagedImageStore {
    fun store(context: Context, uri: Uri, directoryName: String, filePrefix: String): LiveImagePickOutcome {
        return try {
            val declaredLength = context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
            if (declaredLength > LiveImagePickLogic.MAX_BYTES) return LiveImagePickOutcome.TooLarge
            val bytes = context.contentResolver.openInputStream(uri)?.use { ExternalImportReader.readCapped(it, LiveImagePickLogic.MAX_BYTES) }
            when (LiveImagePickLogic.classify(declaredLength, bytes)) {
                LiveImagePickLogic.Outcome.TOO_LARGE -> return LiveImagePickOutcome.TooLarge
                LiveImagePickLogic.Outcome.FAILED -> return LiveImagePickOutcome.Failed
                LiveImagePickLogic.Outcome.OK -> Unit
            }
            val payload = requireNotNull(bytes)
            val root = context.filesDir.parentFile ?: context.filesDir
            val directory = File(File(root, "app_flutter"), directoryName)
            if (!directory.exists() && !directory.mkdirs()) return LiveImagePickOutcome.Failed
            val fileName = LiveImagePickLogic.fileNameFor(filePrefix + "_" + java.util.UUID.randomUUID(), context.contentResolver.getType(uri))
            val target = File(directory, fileName)
            target.writeBytes(payload)
            LiveImagePickOutcome.Stored(target.absolutePath)
        } catch (_: Exception) {
            LiveImagePickOutcome.Failed
        }
    }
}
