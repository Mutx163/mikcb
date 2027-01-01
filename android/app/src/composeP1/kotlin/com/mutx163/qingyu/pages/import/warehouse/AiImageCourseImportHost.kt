package com.mutx163.qingyu.pages.import.warehouse

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.pages.import.ImportConfirmation
import com.mutx163.qingyu.pages.import.ImportFlowModel
import com.mutx163.qingyu.pages.import.ImportRandomColorStore
import com.mutx163.qingyu.pages.import.ImportReviewConfirmation
import com.mutx163.qingyu.pages.import.ImportReviewDraft
import com.mutx163.qingyu.pages.import.ImportReviewMode
import com.mutx163.qingyu.pages.import.ImportReviewPage
import com.mutx163.qingyu.pages.import.ImportSharedModel
import com.mutx163.qingyu.pages.import.ImportShellBridge
import com.mutx163.qingyu.pages.import.ImportStrings
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import com.mutx163.qingyu.components.QingyuSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AiImageCourseImportHost(
    repository: TimetableRepository,
    onBack: () -> Unit,
    onOpenAssistant: (() -> Unit)? = null,
    confirmation: ImportConfirmation = remember(repository) {
        ImportConfirmation(repository, repository.snapshot.activeProfileId ?: TimetableRepository.DEFAULT_PROFILE_ID)
    },
    onImported: (String) -> Unit = {
        ImportShellBridge.markImported()
        onBack()
    },
) {
    val appSnackbar = LocalAppSnackbar.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colorStore = remember(context) { ImportRandomColorStore(PrefsKeyValueStore(context)) }
    val input = remember(confirmation) { mutableStateOf("") }
    var draft by remember(confirmation) { mutableStateOf<ImportReviewDraft?>(null) }
    var reviewing by remember(confirmation) { mutableStateOf(false) }
    var warningCount by remember(confirmation) { mutableStateOf(0) }
    var isImporting by remember(confirmation) { mutableStateOf(false) }
    var showPromptSheet by remember { mutableStateOf(false) }

    fun toast(message: String) {
        appSnackbar.show(message)
    }

    fun save(event: ImportReviewConfirmation) {
        if (isImporting) return
        isImporting = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val prefs = colorStore.snapshot()
                val courses = ImportFlowModel.coursesWithOptionalRandomColors(event.courses, prefs)
                confirmation.confirm(event.copy(courses = courses), prefs.enabled)
            }
            isImporting = false
            when (result) {
                is ImportConfirmation.Result.Applied -> {
                    toast(ImportSharedModel.buildImportResultMessage(
                        importedCount = result.importedCount,
                        replaceExisting = event.mode == ImportReviewMode.Replace,
                        warningCount = warningCount,
                    ))
                    onImported(result.profileId)
                }
                is ImportConfirmation.Result.Rejected -> {
                    val message = WarehouseStrings.schoolCheckStale.takeIf { result.serviceMessage == "import_target_changed" }
                        ?: WarehouseStrings.courseImportSectionCountInsufficientTitle
                    toast(message.text)
                }
                is ImportConfirmation.Result.Failed -> toast(WarehouseStrings.saveFailed.text)
                ImportConfirmation.Result.Unavailable -> Unit
            }
        }
    }

    if (reviewing) {
        ImportReviewPage(
            draft = requireNotNull(draft),
            onDraftChange = { draft = it },
            onBack = { if (!isImporting) reviewing = false },
            onConfirm = ::save,
        )
        return
    }

    fun cancel() {
        confirmation.cancel()
        onBack()
    }

    BackHandler(enabled = !showPromptSheet, onBack = ::cancel)
    AiImageCourseImportPage(
        onBack = ::cancel,
        onOpenAssistant = onOpenAssistant.takeIf { confirmation.target?.id == repository.snapshot.activeProfileId },
        input = input,
        previewingActiveProfile = confirmation.target?.id == confirmation.baseline.activeProfileId,
        onCopyPrompt = {
            copyToClipboard(context, PROMPT_CLIP_LABEL, AI_IMPORT_SYSTEM_PROMPT)
            toast(WarehouseStrings.promptCopiedHint.text)
        },
        onShowPromptSheet = { showPromptSheet = true },
        onPasteFromClipboard = {
            val text = readClipboardText(context)?.trim().orEmpty()
            if (text.isEmpty()) {
                toast(WarehouseStrings.clipboardNoText.text)
            }
            text
        },
        onConfirmImport = { result ->
            val review = AiImageImportApply.review(confirmation, result, draft)
            if (review == null) {
                val message = WarehouseStrings.schoolCheckStale.takeIf { confirmation.target == null }
                    ?: WarehouseStrings.courseImportSectionCountInsufficientTitle
                toast(message.text)
                return@AiImageCourseImportPage
            }
            draft = review
            warningCount = result.warnings.size
            reviewing = true
            if (review.sections.size < review.requiredMaxSection) toast(ImportStrings.importReviewEstimated.text)
        },
    )

    // 走共享弹层套件（统一 16dp 侧边距 + 底部手势区让位），不直接调官方 Overlay。
    QingyuSheet(
        show = showPromptSheet,
        title = WarehouseStrings.aiPromptSheetTitle.text,
        onDismissRequest = { showPromptSheet = false },
        // 内容根自己带 16dp；框架侧横向归零 ⇒ 单边仍是 16，不再叠成 32。
        // 标题行没有 start/end action，归零不影响标题。
        contentPadsHorizontally = true,
        // 正文里是 QingyuPageList（LazyColumn）：不传 contentScrolls 时套件在外面再套
        // 一层 verticalScroll，两个竖向滚动容器嵌套抢手势；改为内容自管滚动，
        // 底部让位按套件契约用末尾的 Spacer(bottomInset) 落实。
        contentScrolls = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Text(
                text = WarehouseStrings.aiPromptSheetSubtitle.text,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                lineHeight = 20.sp,
            )
            Spacer(modifier = Modifier.height(12.dp))
            // 提示词较长：用共享列表（内含官方滚动三件套与滚动条）承载，不自己拼
            // Column + verticalScroll（那会丢惰性组合，也不满足页面样式守卫）。
            QingyuPageList(
                innerPadding = PaddingValues(0.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                item(key = "prompt") {
                    Text(
                        text = AI_IMPORT_SYSTEM_PROMPT.trim(),
                        style = MiuixTheme.textStyles.body2,
                        lineHeight = 20.sp,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(bottomInset))
    }
}

private const val PROMPT_CLIP_LABEL = "ai-import-prompt"

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun readClipboardText(context: Context): String? {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = clipboard.primaryClip ?: return null
    if (clip.itemCount <= 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()
}
