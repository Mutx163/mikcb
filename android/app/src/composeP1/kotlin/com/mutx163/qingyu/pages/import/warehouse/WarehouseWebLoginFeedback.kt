package com.mutx163.qingyu.pages.import.warehouse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuCardDefaults
import com.mutx163.qingyu.components.QingyuPageCardMargin
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageScaffold
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 没有任何可用登录地址时的诚实空态（不加载空白 WebView）。
 *
 * 骨架/列表/卡片全部走共享套件（R1/R2/R3）；文案取 ARB 原文，不在 Kotlin 里另写。
 */
@Composable
internal fun WarehouseWebLoginMissingUrlPage(onBack: () -> Unit) {
    QingyuPageScaffold(
        title = WarehouseStrings.webLoginImport.text,
        onBack = onBack,
    ) {
        QingyuPageList(
            innerPadding = innerPadding,
            scrollBehavior = scrollBehavior,
        ) {
            item(key = "missing-url") {
                QingyuCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = QingyuPageCardMargin, vertical = 12.dp),
                    insideMargin = QingyuCardDefaults.ContentInsideMargin,
                ) {
                    Text(
                        text = WarehouseStrings.noValidWarehouseLoginUrl.text,
                        style = MiuixTheme.textStyles.body1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}

/**
 * 宿主拿不到「学校 / 适配器」时的诚实空态（只可能从页面清单直接点进来）。
 *
 * 为什么不跳回选校页：用户实报「点网页导入，回答学校列表页面」——静默跳转既不解释、
 * 又像点错了地方。这里留在原页，给一句「该去哪选」+ 返回键，行为可预期。
 * 文案复用既有键（`warehouseSchoolTapHint`），不新增 ARB。
 */
@Composable
internal fun WarehouseNoTargetPage(title: String, onBack: () -> Unit) {
    QingyuPageScaffold(
        title = title,
        onBack = onBack,
    ) {
        QingyuPageList(
            innerPadding = innerPadding,
            scrollBehavior = scrollBehavior,
        ) {
            item(key = "no-target") {
                QingyuCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = QingyuPageCardMargin, vertical = 12.dp),
                    insideMargin = QingyuCardDefaults.ContentInsideMargin,
                ) {
                    Text(
                        text = WarehouseStrings.warehouseSchoolTapHint.text,
                        style = MiuixTheme.textStyles.body1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}

/**
 * 执行窗口超时的用户可见出口：标题带秒数、正文给建议、**三个真按钮**。
 *
 * ## 为什么是弹窗而不是 Toast（2026-11-13）
 *
 * 超时的语义是「这一轮结束了，你选下一步」：重试 / 改用手动导入 / 查看日志。一句话的 Toast
 * 既留不下可点的东西，也会在用户低头看网页时自己消失。老实现的 Toast 与
 * `executeFailedWithError` 的错误行一起弹，用户看到的是「导入失败：timeout」加一句英文样的
 * 东西，学不到任何对策。
 *
 * ## 为什么现在有三颗
 *
 * 前两颗是「继续这一轮」（重试 / 改用手动导入），第三颗「查看日志」（`executeViewLogAction`）
 * 打开 `WarehouseImportLogPage` —— 超时最常见的原因是脚本卡在某一步，用户先看日志里的
 * 桥事件与 console 再决定重试还是手动，比盲点重试有用。顶栏那颗日志图标打开的是同一个面板，
 * 两处入口共用宿主里的一个 `showImportLog`，不是两套实现。
 *
 * ## 为什么挡住点外部关闭
 *
 * `onDismissRequest` 给空实现：点遮罩就让弹窗自己消失的话，用户会停在「超时了但什么都没选」
 * 的状态，看不出还可以重试。要离开必须点一个真按钮。
 */
@Composable
internal fun WarehouseExecutionTimeoutDialog(
    show: Boolean,
    onRetry: () -> Unit,
    onSwitchToManual: () -> Unit,
    onViewLog: () -> Unit,
) {
    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        insideMargin = DpSize(16.dp, 16.dp),
        show = show,
        // 秒数与预算常量同源：改预算这里跟着变，不会出现「文案 30 秒、实际 60 秒」。
        title = WarehouseStrings.executeTimeoutTitle
            .filled("seconds", (SCRIPT_EXECUTION_TIMEOUT_MS / 1000L).toString()),
        summary = WarehouseStrings.executeTimeoutAdvice.text,
        onDismissRequest = {},
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 主按钮 = 重试（复用快捷导入的同一条重试路径，文案也是同一个键）。
            Button(
                onClick = onRetry,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(text = WarehouseStrings.quickImportRetryAction.text)
            }
            TextButton(
                modifier = Modifier.fillMaxWidth(),
                text = WarehouseStrings.executeSwitchToManualAction.text,
                onClick = onSwitchToManual,
            )
            // 第三颗 = 查看日志（面板已落地：打开 `WarehouseImportLogPage`，不是占位按钮）。
            TextButton(
                modifier = Modifier.fillMaxWidth(),
                text = WarehouseStrings.executeViewLogAction.text,
                onClick = onViewLog,
            )
        }
    }
}
