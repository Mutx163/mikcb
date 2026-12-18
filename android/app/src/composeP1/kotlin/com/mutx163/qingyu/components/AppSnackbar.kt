package com.mutx163.qingyu.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.theme.QingyuTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.SnackbarData
import top.yukonga.miuix.kmp.basic.SnackbarDuration
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.SnackbarResult
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 全站唯一的轻提示出口：官方 miuix [SnackbarHost]，**壳里挂一次**，页面只发消息。
 *
 * ## 它替换掉的两样东西（2026-12-18）
 *
 * 1. `android.widget.Toast`（112 处 / 44 个文件）：系统 Toast 带应用图标、位置跟系统走，
 *    与应用内视觉是两套东西；Android 12+ 起还会在状态栏塞一个图标。
 * 2. 自绘胶囊 `AppToastCapsule`（9 处）的**外壳**：队列 / 超时 / 滑走 / 读屏播报全部
 *    交给官方 `SnackbarHost`，只保留它那颗贴内容的胶囊外观（见 [AppSnackbarHost]）。
 *
 * miuix 0.9.5-rc04 **本来就提供** `SnackbarHost` / `SnackbarHostState` / `Snackbar`
 * （`Snackbar.kt`），官方 demo `SnackbarSection.kt` 就是标准用法——之前那份
 * 「官方 Scaffold 无 snackbarHost 槽」的结论是读错了文档
 * （见 `docs/reference/miuix-demo/我们的差距与修法.md` §3）。
 *
 * ## 为什么是「壳里挂一次」而不是每页挂一个
 *
 * 逐页挂 `SnackbarHostState` 会让同一句话在不同页有不同队列、不同生命周期：页面被
 * miuix-nav 保持组合时，提示可能在该页退场后还在播；跳页瞬间发的消息则直接丢。
 * 这里把 state 提到壳的组合层（`PagesShellActivity.setContent`），全站只此一份。
 *
 * ## 为什么宿主画在壳的根 `Box` 顶层，而不是塞进 `Scaffold.snackbarHost` 槽
 *
 * 官方 `Scaffold` 的绘制顺序是「内容 → 顶栏 → Snackbar → 底栏 → 弹层」，弹层**最后画**，
 * 会盖住 Snackbar；而我们的提示经常在底部弹层开着时出现（情侣同步连接框、导出面板）。
 * 所以宿主挂在壳根 `Box` 的最后一个子节点上：压在所有页面与弹层之上，
 * 与系统 Toast 的层级等价。
 *
 * 底部让位由壳算：`rememberHomeFloatingInsets(...).contentBottom`（玻璃坞 + 系统手势条），
 * 见 `PagesShellActivity` 的挂载点。
 *
 * ## 队列口径：**后到的顶掉前一条**
 *
 * 系统 Toast 是排队播的，这里**不排队**：先 `dismiss()` 当前那条再发新的。
 * 仓库登录页一连发十几条提示，排队会让最后一条排到一分钟后。
 *
 * ## 时长与配色（用户 2026-12-18 拍板「全用官方默认」）
 *
 * - 时长回到官方刻度：`Short` = 4 秒、`Long` = 10 秒（原自绘胶囊是 Dart 口径的 2 秒）；
 * - 失败提示不再单独染红（原 `isError`）：失败的语义由文案本身承担
 *   （「恢复失败：{原因}」这类）。
 */
@Stable
class AppSnackbarController internal constructor(
    internal val hostState: SnackbarHostState,
    private val scope: CoroutineScope,
) {
    /**
     * 发一条提示。
     *
     * @param actionLabel 非空时在正文右侧画一个动作（撤销 / 分享这类），点它先关提示再执行 [onAction]。
     * @param duration 默认 [SnackbarDuration.Short]（4 秒）；原来用 `Toast.LENGTH_LONG` 的传
     *   [SnackbarDuration.Long]（10 秒）。
     * @param onDismiss 超时 / 划走时回调（点动作不算在内）。「提示看完再收页」这类顺序靠它，
     *   与自绘胶囊时代的 `onDismiss` 同义。
     */
    fun show(
        message: String,
        duration: SnackbarDuration = SnackbarDuration.Short,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
        onDismiss: (() -> Unit)? = null,
    ) {
        scope.launch {
            // 后到的顶掉前一条（理由见类注释的「队列口径」）。
            hostState.newestSnackbarData()?.dismiss()
            val result = hostState.showSnackbar(
                message = message,
                actionLabel = actionLabel,
                duration = duration,
            )
            when (result) {
                SnackbarResult.ActionPerformed -> onAction?.invoke()
                SnackbarResult.Dismissed -> onDismiss?.invoke()
            }
        }
    }
}

/**
 * 当前的提示控制器。壳在 `setContent` 里注入，页面用 `LocalAppSnackbar.current` 取。
 *
 * 用 `staticCompositionLocalOf` + `error` 默认值：这个控制器在壳的生命周期内不变，
 * 不需要可观察重建；**没有壳就没有提示**，所以在缺注入时立刻报错，
 * 而不是静默吞掉（吞掉等于「点了没反应」，是最难查的一类问题）。
 */
val LocalAppSnackbar = staticCompositionLocalOf<AppSnackbarController> {
    error("LocalAppSnackbar is not provided: mount AppSnackbarHost in PagesShellActivity.setContent")
}

/** 创建壳级控制器（state + 协程作用域都跟着壳的组合走，Activity 重建即重建）。 */
@Composable
fun rememberAppSnackbarController(): AppSnackbarController {
    val hostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    return remember(hostState, scope) { AppSnackbarController(hostState, scope) }
}

/**
 * 宿主：官方 [SnackbarHost] 负责队列 / 超时 / 滑走 / 进出场 / 读屏播报，**内容槽**换成
 * 旧胶囊那颗「贴内容、正文居中」的样子。
 *
 * `modifier` 由壳给：底中对齐 + 满宽 + 玻璃坞避让（见类注释）。
 *
 * ## 为什么不直接用官方 `Snackbar`
 *
 * 官方 `Snackbar` 是**满宽横条 + 左对齐正文**（`Row(defaultMinSize(48.dp))` +
 * `Text(weight(1f))`）：一句「已保存」会铺成一条几乎满屏、右边大片空白的横幅，
 * 与发布版那颗「贴着内容的一小颗」差得非常远（用户 2026-12-18 实报「框框那么大」，
 * 要求「用官方组件、视觉回到原来的样子」）。
 *
 * 所以这里用官方公开的 `content` 槽重画**外观**，行为仍全在官方宿主里：
 * 队列、`SnackbarDuration` 计时、左右滑走、`AnimatedVisibility` 进场、`liveRegion` 播报
 * 都不由我们实现。形状本身是官方 `Card`（[QingyuCard] 薄包），不是自绘路径。
 *
 * 例外登记：`docs/reference/miuix-component-first-standard.md` 的「例外审批登记」表
 * （2026-12-18，用户明确要求）。
 */
@Composable
fun AppSnackbarHost(controller: AppSnackbarController, modifier: Modifier = Modifier) {
    SnackbarHost(state = controller.hostState, modifier = modifier) { data ->
        AppToastCapsule(data)
    }
}

/**
 * 提示本体（发布版 `HyperosToastCapsule` 的观感）：贴内容、圆角 16、正文居中、
 * 动作是右侧一行纯文字，宽度上限 = 屏宽 × 0.78。
 *
 * 只负责「长什么样」：出现 / 消失的时机与动画都由 [SnackbarHost] 驱动。
 */
@Composable
private fun AppToastCapsule(data: SnackbarData) {
    val dark = isSystemInDarkTheme()
    val scope = rememberCoroutineScope()
    // 上限同发布版 `HyperosMiuixSnackbar.maxWidthFraction`：只让长文本换行，短提示仍贴内容。
    val maxCapsuleWidth = (LocalConfiguration.current.screenWidthDp * MAX_WIDTH_FRACTION).dp
    QingyuCard(
        modifier = Modifier
            .widthIn(max = maxCapsuleWidth)
            // 自绘内容不会像系统 Toast 那样被读屏自动播报；合并成一个节点标成 polite
            // live region，让 TalkBack 在提示出现时补念整句（不抢焦点）。
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        cornerRadius = 16.dp,
        insideMargin = PaddingValues(horizontal = 28.dp, vertical = 14.dp),
    ) {
        // `width(IntrinsicSize.Max)` = 发布版的 `IntrinsicWidth`：宽度跟着内容走
        // （短提示就是一小颗胶囊），只有超过宽度上限时才换行。
        Row(
            modifier = Modifier.width(IntrinsicSize.Max),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = data.visuals.message,
                style = MiuixTheme.textStyles.body2,
                color = Color(QingyuTheme.primaryText(dark)),
                textAlign = TextAlign.Center,
                // 4 行：失败提示的「第二行建议」并进了同一条 message（官方 Snackbar 只有一段，
                // 见 WarehouseImportHosts / PickupCodesHost），两行不够时会截断原因。
                maxLines = MAX_MESSAGE_LINES,
                overflow = TextOverflow.Ellipsis,
            )
            val actionLabel = data.visuals.actionLabel
            if (!actionLabel.isNullOrEmpty()) {
                // 发布版动作是一行纯文字（不是填充按钮），字重 w500 走仓库的字重平移 API，
                // 跟随用户「应用字重 / 系统粗体」。
                Text(
                    text = actionLabel,
                    style = MiuixTheme.textStyles.body2.shiftWeight(QingyuWeightDelta.MEDIUM),
                    color = MiuixTheme.colorScheme.primary,
                    maxLines = 1,
                    modifier = Modifier
                        .clickable(role = Role.Button) {
                            scope.launch { data.performAction() }
                        }
                        .padding(horizontal = 2.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/** 提示宽度上限（占屏宽比例）：与发布版 `HyperosMiuixSnackbar.maxWidthFraction` 同值。 */
private const val MAX_WIDTH_FRACTION = 0.78f

/**
 * 正文最多几行。发布版是「正文 2 行 + 说明 4 行」两段，收口到官方 `showSnackbar`
 * 的单一 `message` 后并成一段，留 4 行给「失败原因 + 建议」这类两句话的提示。
 */
private const val MAX_MESSAGE_LINES = 4
