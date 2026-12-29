package com.mutx163.qingyu.app

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.mutx163.qingyu.pages.diagnostics.ProblemReportBundle
import java.io.File

internal const val PROBLEM_REPORT_MIME_TYPE = "application/zip"

internal fun problemReportShareIntent(context: Context, bundle: ProblemReportBundle): Intent {
    val directory = File(context.cacheDir, "$LOG_SHARE_DIR_NAME/problem-reports").apply { mkdirs() }
    val expiry = System.currentTimeMillis() - 24 * 60 * 60 * 1_000L
    directory.listFiles()?.filter { it.lastModified() < expiry }?.forEach { it.delete() }
    val file = File.createTempFile("qingyu-report-", ".zip", directory)
    file.outputStream().use(bundle::writeZip)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = PROBLEM_REPORT_MIME_TYPE
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(file.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return Intent.createChooser(send, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
