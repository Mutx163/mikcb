package com.mutx163.qingyu.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuCardDefaults
import com.mutx163.qingyu.pages.diagnostics.DiagnosticsStrings
import com.mutx163.qingyu.pages.settings.SettingsStringsExt3
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.icon.symbol.Recording
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 问题报告卡片：录制 / 报告列表 / 录制中标记问题时刻。
 *
 * 诊断页与问题反馈页共用这一张卡，保证两处入口的状态、文案与按钮行为一致。
 * 状态与动作由调用方注入（诊断页走 [ProblemReportHost]，反馈页在壳里同样接它）。
 */
@Composable
internal fun ProblemReportCard(
    recording: Boolean,
    actionsReady: Boolean,
    modifier: Modifier = Modifier,
    onRecord: () -> Unit,
    onHistory: () -> Unit,
    onMark: () -> Unit = {},
) {
    val colors = MiuixTheme.colorScheme
    QingyuCard(
        modifier = modifier,
        cornerRadius = QingyuCardDefaults.SettingsGroupCorner,
        insideMargin = QingyuCardDefaults.ContentInsideMargin,
        colors = CardDefaults.defaultColors(color = colors.surfaceContainer),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(DiagnosticsStrings.problemReportGroupTitle.text, style = MiuixTheme.textStyles.title3)
            Text(
                if (recording) DiagnosticsStrings.problemReportGroupRecording.text else DiagnosticsStrings.problemReportGroupHint.text,
                style = MiuixTheme.textStyles.body2,
                color = colors.onSurfaceVariantSummary,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onRecord,
                    enabled = actionsReady,
                    modifier = Modifier.weight(1f),
                    insideMargin = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                    colors = ButtonDefaults.buttonColors(color = colors.primary, contentColor = colors.onPrimary),
                ) {
                    Icon(MiuixIcons.Symbol.Recording.toImageVector(), null, modifier = Modifier.size(16.dp))
                    Text(
                        text = if (recording) {
                            SettingsStringsExt3.problemReportStop.text
                        } else {
                            SettingsStringsExt3.problemReportStart.text
                        },
                        modifier = Modifier.padding(start = 6.dp),
                        style = MiuixTheme.textStyles.button,
                    )
                }
                Button(
                    onClick = onHistory,
                    enabled = actionsReady && !recording,
                    modifier = Modifier.weight(1f),
                    insideMargin = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                ) {
                    Icon(MiuixIcons.Symbol.ListView.toImageVector(), null, modifier = Modifier.size(16.dp))
                    Text(
                        text = SettingsStringsExt3.problemReportListTitle.text,
                        modifier = Modifier.padding(start = 6.dp),
                        style = MiuixTheme.textStyles.button,
                    )
                }
            }
            if (recording) {
                Button(
                    onClick = onMark,
                    enabled = actionsReady,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(SettingsStringsExt3.problemReportMark.text, style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}
