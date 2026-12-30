package com.mutx163.qingyu.pages.diagnostics

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuSheet
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class PreviewItem(val name: String, val text: String?, val imageBytes: ByteArray?)

@Composable
internal fun ProblemReportSheet(
    bundle: ProblemReportBundle,
    exporting: Boolean,
    onDismiss: () -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit,
    onOpenIssue: () -> Unit,
) {
    val s = DiagnosticsStrings
    var selected by remember(bundle) { mutableStateOf<PreviewItem?>(null) }
    val current = selected
    val allItems = remember(bundle) {
        bundle.files.map { PreviewItem(it.name, it.text, null) } +
            bundle.attachments.map { PreviewItem(it.name, null, it.bytes) }
    }
    QingyuSheet(
        show = true,
        onDismissRequest = { if (current == null) onDismiss() else selected = null },
        title = current?.name ?: s.problemReportPreview.text,
        maxHeightFraction = 0.82f,
        contentScrolls = current != null,
    ) {
        if (current == null) {
            val source = if (bundle.stopReason == "exit_history") s.problemReportExitSource else s.problemReportRecorded
            Text(
                text = source.text + "\n" + s.problemReportReviewHint.text,
                style = MiuixTheme.textStyles.body2,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            allItems.forEach { entry ->
                ArrowPreference(title = entry.name, onClick = { selected = entry })
            }
            ArrowPreference(title = s.problemReportShareZip.text, enabled = !exporting, onClick = onShare)
            ArrowPreference(title = s.problemReportSaveZip.text, enabled = !exporting, onClick = onSave)
            Text(
                text = s.problemReportIssueHint.text,
                style = MiuixTheme.textStyles.body2,
                modifier = Modifier.padding(top = 12.dp),
            )
            ArrowPreference(title = s.problemReportOpenIssue.text, onClick = onOpenIssue)
            return@QingyuSheet
        }

        val backButton: @Composable () -> Unit = {
            ArrowPreference(title = s.problemReportBackToPreview.text, onClick = { selected = null })
        }
        val bytes = current.imageBytes
        if (bytes != null) {
            val bitmap = remember(current.name) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
            QingyuPageList(innerPadding = PaddingValues(bottom = bottomInset)) {
                item { backButton() }
                item {
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = current.name,
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxWidth().padding(8.dp),
                        )
                    } else {
                        Text(s.problemReportEmptyFile.text, style = MiuixTheme.textStyles.body2)
                    }
                }
            }
            return@QingyuSheet
        }

        val text = current.text.orEmpty()
        val lines = remember(current.name) { text.lineSequence().flatMap { it.chunked(2_048).ifEmpty { listOf("") } }.toList() }
        QingyuPageList(innerPadding = PaddingValues(bottom = bottomInset)) {
            item { backButton() }
            if (text.isEmpty()) {
                item { Text(s.problemReportEmptyFile.text, style = MiuixTheme.textStyles.body2) }
            } else {
                items(lines) { line -> Text(line.ifEmpty { " " }, style = MiuixTheme.textStyles.body2) }
            }
        }
    }
}
