package com.mutx163.qingyu.app

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.mutx163.qingyu.pages.diagnostics.ProblemReportBundle
import java.io.File

internal const val PROBLEM_REPORT_MIME_TYPE = "application/zip"

internal val Context.problemReportDirectory: File
    get() = File(cacheDir, "$LOG_SHARE_DIR_NAME/problem-reports")

internal fun problemReportShareIntent(context: Context, bundle: ProblemReportBundle): Intent {
    val file = bundle.cacheZip(context.problemReportDirectory)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = PROBLEM_REPORT_MIME_TYPE
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(file.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    com.mutx163.qingyu.platform.IcsShareResultReceiver.begin()
    val sender = com.mutx163.qingyu.platform.AndroidShareAdapter(context).createResultSender()
    return Intent.createChooser(send, null, sender).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
