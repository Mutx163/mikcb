package com.mutx163.qingyu.app

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.infra.ReportActionTrail
import com.mutx163.qingyu.pages.diagnostics.DiagnosticsStrings
import com.mutx163.qingyu.platform.ReportMonitor
import com.mutx163.qingyu.platform.ReportScreenshotStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AddMarker
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 主动录制期间挂在 App 内壳层右上角的截图小窗（不申请 SYSTEM_ALERT_WINDOW，不盖其它 App）。
 * 点「截图」先隐藏小窗、等两帧后截窗口像素（PixelCopy，兼容毛玻璃），压成 JPEG 存进报告截图目录，
 * 结束录制时自动打进报告 ZIP。敏感页拒绝截图。
 */
@Composable
internal fun ProblemReportShotOverlayBox(
    activity: Activity,
    content: @Composable () -> Unit,
) {
    val overlayVisible = remember { mutableStateOf(true) }
    Box(modifier = Modifier) {
        content()
        if (ReportMonitor.active && overlayVisible.value) {
            ProblemReportShotOverlayCard(
                activity = activity,
                onOverlayVisibleChange = { show -> overlayVisible.value = show },
            )
        }
    }
}

@Composable
private fun ProblemReportShotOverlayCard(
    activity: Activity,
    onOverlayVisibleChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val snackbar = LocalAppSnackbar.current
    val scope = rememberCoroutineScope()
    var shotCount by remember { mutableIntStateOf(0) }
    var capturing by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 200.dp, start = 8.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Box(modifier = Modifier.width(152.dp)) {
            QingyuCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = DiagnosticsStrings.problemReportShotOverlayTitle.text,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = DiagnosticsStrings.problemReportShotCount.filled("count" to shotCount.toString()),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    IconButton(
                        onClick = {
                            if (capturing) return@IconButton
                            if (ReportActionTrail.markProblem()) {
                                snackbar.show(DiagnosticsStrings.problemReportMarked.text)
                            }
                        },
                        enabled = !capturing,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.AddMarker.toImageVector(),
                            contentDescription = DiagnosticsStrings.problemReportMark.text,
                            tint = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Button(
                        onClick = {
                            if (capturing) return@Button
                            if (AppLogStore.isReportSensitivePaused()) {
                                snackbar.show(DiagnosticsStrings.problemReportShotBlocked.text)
                                ReportActionTrail.action("screenshot", phase = "capture", result = "blocked", detail = "sensitive")
                                return@Button
                            }
                            capturing = true
                            onOverlayVisibleChange(false)
                            scope.launch {
                                try {
                                    delay(90)
                                    val bitmap = captureWindowPixels(activity)
                                    if (bitmap == null) {
                                        snackbar.show(DiagnosticsStrings.problemReportShotFailed.text)
                                        ReportActionTrail.action("screenshot", phase = "capture", result = "failed")
                                    } else {
                                        val ts = System.currentTimeMillis()
                                        val page = ReportActionTrail.visiblePage()
                                        val file = withContext(Dispatchers.IO) {
                                            ReportScreenshotStore.saveJpeg(
                                                ReportScreenshotStore.directory(context), bitmap, ts, page,
                                            )
                                        }
                                        bitmap.recycle()
                                        if (file != null) {
                                            shotCount++
                                            ReportActionTrail.action("screenshot", phase = "capture", result = "saved", detail = "count_$shotCount")
                                            snackbar.show(DiagnosticsStrings.problemReportShotSaved.text)
                                        } else {
                                            ReportActionTrail.action("screenshot", phase = "capture", result = "failed")
                                            snackbar.show(DiagnosticsStrings.problemReportShotFailed.text)
                                        }
                                    }
                                } finally {
                                    onOverlayVisibleChange(true)
                                    capturing = false
                                }
                            }
                        },
                        enabled = !capturing,
                    ) {
                        Text(text = DiagnosticsStrings.problemReportShotButton.text, style = MiuixTheme.textStyles.body2)
                    }
                }
            }
        }
    }
}

private suspend fun captureWindowPixels(activity: Activity): Bitmap? {
    val window = activity.window ?: return null
    val view = window.decorView
    val w = view.width
    val h = view.height
    if (w <= 0 || h <= 0) return null
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val ok = withContext(Dispatchers.Main) {
        suspendCancellablePixelCopy(window, bmp)
    }
    if (ok) return bmp
    bmp.recycle()
    return runCatching {
        val fallback = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(fallback))
        fallback
    }.getOrNull()
}

private suspend fun suspendCancellablePixelCopy(window: android.view.Window, bmp: Bitmap): Boolean {
    return kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        PixelCopy.request(window, bmp, { result ->
            if (cont.isActive) cont.resume(result == PixelCopy.SUCCESS) {}
        }, Handler(Looper.getMainLooper()))
    }
}
