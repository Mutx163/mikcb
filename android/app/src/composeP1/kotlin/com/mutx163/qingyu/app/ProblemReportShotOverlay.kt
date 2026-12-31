package com.mutx163.qingyu.app

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.infra.ReportActionTrail
import com.mutx163.qingyu.infra.ReportCapture
import com.mutx163.qingyu.pages.diagnostics.DiagnosticsStrings
import com.mutx163.qingyu.pages.diagnostics.ProblemReportBundle
import com.mutx163.qingyu.pages.diagnostics.ReportRecording
import com.mutx163.qingyu.platform.ReportMonitor
import com.mutx163.qingyu.platform.ReportScreenshotStore
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AddMarker
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Photos
import top.yukonga.miuix.kmp.icon.symbol.Recording
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 主动录制期间挂在 App 内壳层上的极简半透明悬浮胶囊（不申请 SYSTEM_ALERT_WINDOW，不盖其它 App）。
 * - 任意位置拖放，截图隐藏再恢复后保留原位置与截图数，尺寸变化时自动约束在屏幕内；
 * - 单行操作：红点（含截图计数）+ 截图 + 小旗 + 结束；点「结束」切换为「取消 / 确认」，
 *   确认后结束录制并弹出分享/保存/上传报告弹窗。
 */
@Composable
internal fun ProblemReportShotOverlayBox(
    activity: Activity,
    model: TimetableSettingsModel,
    coreSettings: () -> TimetableSettings,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val snackbar = LocalAppSnackbar.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var overlayVisible by remember { mutableStateOf(true) }
    var preview by remember { mutableStateOf<ProblemReportBundle?>(null) }
    var capturing by remember { mutableStateOf(false) }
    var stopping by remember { mutableStateOf(false) }
    var shotCount by remember { mutableIntStateOf(0) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var cardSize by remember { mutableStateOf(IntSize.Zero) }
    var offsetX by remember { mutableFloatStateOf(with(density) { 8.dp.toPx() }) }
    var offsetY by remember { mutableFloatStateOf(with(density) { 200.dp.toPx() }) }

    LaunchedEffect(ReportMonitor.active) {
        val recording = ReportCapture.screenshotToken()?.recording
        shotCount = if (recording == null) 0 else withContext(Dispatchers.IO) {
            ReportScreenshotStore.listForRecording(recording).size
        }
    }

    fun notifyScreenshotBlocked() {
        if (!AppLogStore.isReportSensitivePaused()) return
        snackbar.show(DiagnosticsStrings.problemReportShotBlocked.text)
        ReportActionTrail.action("screenshot", phase = "capture", result = "blocked", detail = "sensitive")
    }

    fun captureScreenshot() {
        if (capturing || stopping) return
        val token = ReportCapture.screenshotToken() ?: return notifyScreenshotBlocked()
        capturing = true
        scope.launch {
            try {
                shotCount = withContext(Dispatchers.IO) { ReportScreenshotStore.listForRecording(token.recording).size }
                if (shotCount >= ReportScreenshotStore.MAX_SCREENSHOTS) {
                    snackbar.show(DiagnosticsStrings.problemReportShotLimit.filled("count" to shotCount.toString()))
                    return@launch
                }
                overlayVisible = false
                delay(90)
                if (ReportCapture.screenshotToken() !== token) return@launch notifyScreenshotBlocked()
                val file = captureWindowPixels(activity)?.let { bitmap ->
                    val page = ReportActionTrail.visiblePage()
                    try {
                        withContext(Dispatchers.IO) {
                            if (ReportCapture.screenshotToken() !== token) return@withContext null
                            ReportScreenshotStore.saveJpeg(token.recording, bitmap, page)
                        }
                    } finally {
                        bitmap.recycle()
                    }
                }
                if (ReportCapture.screenshotToken() !== token) {
                    if (file == null) notifyScreenshotBlocked()
                    return@launch
                }
                if (file == null) {
                    ReportActionTrail.action("screenshot", phase = "capture", result = "failed")
                    snackbar.show(DiagnosticsStrings.problemReportShotFailed.text)
                    return@launch
                }
                shotCount++
                ReportActionTrail.action("screenshot", phase = "capture", result = "saved", detail = "count_$shotCount")
                snackbar.show(DiagnosticsStrings.problemReportShotSaved.text)
            } finally {
                overlayVisible = true
                capturing = false
            }
        }
    }

    // 结束录制与打包必须跑在 Box 级协程作用域里：一旦 stopReportRecording 把 ReportMonitor.active
    // 置为 false，内层悬浮胶囊会立刻卸载；若用卡片自己的 scope 会被取消，导致报告弹窗永远弹不出来。
    fun stopAndShowReport() {
        if (stopping) return
        stopping = true
        scope.launch {
            try {
                val report = withContext(Dispatchers.IO) {
                    val stopped = AppLogStore.stopReportRecording()
                    val file = stopped ?: AppLogStore.latestReportRecording() ?: return@withContext null
                    val recording = ReportRecording.completed(file.readText()) ?: throw IOException("Invalid recording")
                    val shotBytes = ReportScreenshotStore.listForRecording(file)
                        .map { (zipName, f) -> zipName to f.readBytes() }
                    if (stopped == null) return@withContext ProblemReportBundle.fromRecording(recording, shotBytes)
                    buildProblemReportBundle(
                        context = context,
                        recording = recording,
                        model = model,
                        coreSettings = coreSettings(),
                        screenshots = shotBytes,
                    )
                }
                if (report == null) {
                    snackbar.show(DiagnosticsStrings.problemReportNone.text)
                } else {
                    preview = report
                }
            } catch (_: SecurityException) {
                snackbar.show(DiagnosticsStrings.problemReportReadFailed.text)
            } catch (_: IOException) {
                snackbar.show(DiagnosticsStrings.problemReportReadFailed.text)
            } finally {
                stopping = false
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it },
    ) {
        content()
        if (ReportMonitor.active && overlayVisible) {
            val maxX = (containerSize.width - cardSize.width).coerceAtLeast(0).toFloat()
            val maxY = (containerSize.height - cardSize.height).coerceAtLeast(0).toFloat()
            ProblemReportShotOverlayCard(
                shotCount = shotCount,
                busy = capturing || stopping,
                onCaptureShot = ::captureScreenshot,
                onMarkProblem = {
                    if (ReportActionTrail.markProblem()) snackbar.show(DiagnosticsStrings.problemReportMarked.text)
                },
                onStopAndReport = ::stopAndShowReport,
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = offsetX.coerceIn(0f, maxX).roundToInt(),
                            y = offsetY.coerceIn(0f, maxY).roundToInt(),
                        )
                    }
                    .onSizeChanged { cardSize = it }
                    .pointerInput(containerSize, cardSize) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val boundX = (containerSize.width - cardSize.width).coerceAtLeast(0).toFloat()
                            val boundY = (containerSize.height - cardSize.height).coerceAtLeast(0).toFloat()
                            offsetX = (offsetX + dragAmount.x).coerceIn(0f, boundX)
                            offsetY = (offsetY + dragAmount.y).coerceIn(0f, boundY)
                        }
                    },
            )
        }
        val bundle = preview
        if (bundle != null) {
            // 悬浮窗位于 PagesShell 的根 Scaffold 之外；仅在展示报告弹窗时补一层透明 Scaffold 托管弹层。
            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
            ) { _ ->
                ProblemReportBundleSheet(
                    bundle = bundle,
                    onDismiss = { preview = null },
                )
            }
        }
    }
}

@Composable
private fun ProblemReportShotOverlayCard(
    shotCount: Int,
    busy: Boolean,
    onCaptureShot: () -> Unit,
    onMarkProblem: () -> Unit,
    onStopAndReport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmStop by remember { mutableStateOf(false) }
    val pillShape = RoundedCornerShape(18.dp)

    QingyuCard(
        modifier = modifier.border(
            width = 0.5.dp,
            color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.14f),
            shape = pillShape,
        ),
        cornerRadius = 18.dp,
        colors = CardDefaults.defaultColors(
            color = MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.52f),
            contentColor = MiuixTheme.colorScheme.onSurface,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Box(
                modifier = Modifier
                    .padding(start = 4.dp, end = if (shotCount > 0) 2.dp else 4.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(MiuixTheme.colorScheme.error),
            )
            if (shotCount > 0 && !confirmStop) {
                Text(
                    text = shotCount.toString(),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(end = 2.dp),
                )
            }
            if (confirmStop) {
                IconButton(
                    onClick = { confirmStop = false },
                    enabled = !busy,
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Close1.toImageVector(),
                        contentDescription = DiagnosticsStrings.problemReportContinueRecording.text,
                        tint = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp),
                    )
                }
                IconButton(
                    onClick = {
                        if (busy) return@IconButton
                        confirmStop = false
                        onStopAndReport()
                    },
                    enabled = !busy,
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Ok.toImageVector(),
                        contentDescription = DiagnosticsStrings.problemReportStopAndCreateReport.text,
                        tint = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            } else {
                IconButton(
                    onClick = {
                        if (busy) return@IconButton
                        confirmStop = false
                        onCaptureShot()
                    },
                    enabled = !busy,
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Photos.toImageVector(),
                        contentDescription = DiagnosticsStrings.problemReportShotButton.text,
                        tint = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp),
                    )
                }
                IconButton(
                    onClick = onMarkProblem,
                    enabled = !busy,
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.AddMarker.toImageVector(),
                        contentDescription = DiagnosticsStrings.problemReportMark.text,
                        tint = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp),
                    )
                }
                IconButton(
                    onClick = {
                        if (!busy) confirmStop = true
                    },
                    enabled = !busy,
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Recording.toImageVector(),
                        contentDescription = DiagnosticsStrings.problemReportStop.text,
                        tint = MiuixTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp),
                    )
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
