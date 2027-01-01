package com.mutx163.qingyu.pages.feedback

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.mutx163.qingyu.app.ProblemReportHost
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.infra.ReportActionTrail
import com.mutx163.qingyu.pages.ShellWiring
import com.mutx163.qingyu.pages.diagnostics.DiagnosticsStrings
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import kotlinx.coroutines.launch

@Composable
internal fun FeedbackShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
) {
    val appSnackbar = LocalAppSnackbar.current
    val context = LocalContext.current
    val reportModel = remember(wiring.settingsRevision) { wiring.settingsModel.load() }
    val coreStore = remember(context) { TimetableStore(PrefsKeyValueStore(context)) }
    ProblemReportHost(reportModel, coreStore) { reportActive, reportReady, _, onReportAction, _ ->
        FeedbackPage(
            onBack = onBack,
            reportRecordingActive = reportActive,
            reportActionsReady = reportReady,
            onReportRecord = { onReportAction(true) },
            onReportList = { onReportAction(false) },
            onMarkProblem = {
                if (ReportActionTrail.markProblem()) {
                    appSnackbar.show(DiagnosticsStrings.problemReportMarked.text)
                }
            },
            onOpenChannel = { channel ->
                runFeedbackOpenPlan(
                    plan = feedbackOpenPlanFor(channel),
                    launch = { url -> FeedbackChannelHost.open(context, url) },
                    copy = { value -> FeedbackChannelHost.copy(context, value) },
                    notify = { message -> appSnackbar.show(message) },
                )
            },
            onCopyChannel = { channel ->
                FeedbackChannelHost.copy(context, channel.copyValue)
                appSnackbar.show(channel.copyToast)
            },
        )
    }
}

private object FeedbackChannelHost {

    private const val TAG = "FeedbackChannelHost"

    /** 拉起一条候选 URL；返回 true 只代表系统接了这次 Intent。 */
    fun open(context: Context, url: String): Boolean {
        if (!FeedbackLaunchRules.isAllowed(url)) {
            ReportActionTrail.action("external_link", phase = "result", result = "blocked", detail = "scheme")
            Log.w(TAG, "open: blocked scheme")
            return false
        }
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (error: ActivityNotFoundException) {
            ReportActionTrail.action("external_link", phase = "result", result = "failed", detail = "no_handler")
            Log.w(TAG, "open: no handler", error)
            false
        } catch (error: SecurityException) {
            ReportActionTrail.action("external_link", phase = "result", result = "failed", detail = "permission")
            Log.w(TAG, "open: permission", error)
            false
        } catch (error: IllegalArgumentException) {
            ReportActionTrail.action("external_link", phase = "result", result = "failed", detail = "invalid_intent")
            Log.w(TAG, "open: invalid intent", error)
            false
        } catch (error: Exception) {
            Log.e(TAG, "open: 未知失败 $url", error)
            false
        }
    }

    /** 写系统剪贴板（Android 10+ 只在应用在前台时可见，这正是需要的场景）。 */
    fun copy(context: Context, value: String) {
        if (value.isEmpty()) return
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (manager == null) {
            ReportActionTrail.action("clipboard", phase = "result", result = "failed", detail = "manager_missing")
            Log.w(TAG, "copy: clipboard unavailable")
            return
        }
        // 剪贴板条目标签用 ASCII：这是系统剪贴板里的「来源说明」，不是界面文案，
        // 走 ARB 反而要为一个不渲染的字符串加键；也避免撞渲染层的 CJK 字面量门禁。
        runCatching { manager.setPrimaryClip(ClipData.newPlainText("qingyu-feedback", value)) }
            .onFailure {
                ReportActionTrail.action("clipboard", phase = "result", result = "failed", detail = it::class.java.simpleName)
                Log.w(TAG, "copy: write failed", it)
            }
    }
}
