package com.mutx163.qingyu.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.SnackbarDuration
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.SnackbarResult

/**
 * 全站唯一的轻提示出口：官方 miuix [SnackbarHost]，**壳里挂一次**，页面只发消息。
 *
 * ## 它替换掉的两样东西（2026-12-18）
 *
 * 1. `android.widget.Toast`（112 处 / 44 个文件）：系统 Toast 带应用图标、位置跟系统走，
 *    与应用内视觉是两套东西；Android 12+ 起还会在状态栏塞一个图标。
 * 2. 自绘胶囊 `AppToastCapsule`（9 处）：样式是照发布版重做的，但仍是我们自己画的。
 *    miuix **本来就提供** `SnackbarHost` / `SnackbarHostState` / `Snackbar`
 *    （`Snackbar.kt`，0.9.5-rc04），官方 demo `SnackbarSection.kt` 就是标准用法——
 *    之前那份「官方 Scaffold 无 snackbarHost 槽」的结论是读错了文档
 *    （见 `docs/reference/miuix-demo/我们的差距与修法.md` §3）。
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
 * ## 已去掉的观感（用户 2026-12-18 拍板「全用官方默认」）
 *
 * - 时长回到官方刻度：`Short` = 4 秒、`Long` = 10 秒（原自绘胶囊是 Dart 口径的 2 秒）；
 * - 失败提示不再单独染红（原 `isError`）：官方 Snackbar 只有一套配色，
 *   失败的语义由文案本身承担（「恢复失败：{原因}」这类）。
 */
@Stable
class AppSnackbarController internal constructor(
    internal val hostState: SnackbarHostState,
    private val scope: CoroutineScope,
) {
    /**
     * 发一条提示。
     *
     * @param actionLabel 非空时在正文右侧画一个动作胶囊（撤销 / 分享这类），点它先关提示再执行 [onAction]。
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
 * 宿主本身：官方 [SnackbarHost]，样式 / 超时 / 滑走 / 读屏播报全由它负责。
 *
 * `modifier` 由壳给：底中对齐 + 满宽 + 玻璃坞避让（见类注释）。
 */
@Composable
fun AppSnackbarHost(controller: AppSnackbarController, modifier: Modifier = Modifier) {
    SnackbarHost(state = controller.hostState, modifier = modifier)
}
