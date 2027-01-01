package com.mutx163.qingyu.components

import com.mutx163.qingyu.infra.ReportActionTrail as Trail

import android.animation.ValueAnimator
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.app.CommonUiStrings
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import com.mutx163.qingyu.pages.shell.ShellRootEntryRule
import com.mutx163.qingyu.theme.QingyuTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back

/**
 * 全站统一的「子页返回键」。
 *
 * ## 为什么要有这个文件（一次真实的一致性问题）
 *
 * 迁移期各页各写返回键，出现了好几种样子：图标有的用 [MiuixIcons.Symbol.Back.toImageVector()]、
 * 有的把 `Basic.ArrowRight` 转 180°（形状不同）；底色有的显式透明、有的走默认；
 * 颜色有的取 `actionIcon`、有的取 `onBackground`；位置有的在官方 [GlassTopAppBar]
 * 里、有的塞进手写 `Row` 再各自加内边距。用户实测反馈「各不一样」。
 *
 * 这里把「官方顶栏 + 标准左箭头」收成唯一一套实现，页面只声明标题和返回回调。
 *
 * ## 两个骨架变体
 *
 * - [smallTopBar] = false（默认）：官方 [GlassTopAppBar] 的可折叠大标题形态。
 *   适合本来就用大标题的页面（关于 / 导入 / 大多数列表页）。
 * - [smallTopBar] = true：同一个组件的 `expandable = false`，单行小标题、不可折叠。
 *   适合原本就是小标题的页面，避免强行塞一个大标题改变版式。
 *
 * 两个变体共用同一个 [QingyuBackIconButton]，所以返回键的图标、颜色、命中区、
 * 位置完全一致。
 */
/**
 * 顶栏右上动作键之间的横向间距。
 *
 * 官方 [GlassTopAppBar] 只把 `actions` 包进 `Row(Arrangement.End)`、子项之间**没有**间距，
 * 而共享玻璃钮是 44dp 圆底，多颗动作键就会贴成一排。4dp 与页面里的芯片 / 分组间距同一档。
 */
private val TopBarActionGap: Dp = 4.dp

/**
 * 顶栏图标按钮（**左上返回键 + 右上动作键**）的唯一实现：官方 [GlassIconButton] 的薄包装。
 *
 * ## 圆底由官方组件自己浮起
 *
 * 0.9.5 的 [GlassIconButton] 在 [GlassTopAppBar] / 玻璃弹层内部会继承栏的材质与动画：
 * 停在页顶时圆底透明（只剩图标），内容压到栏下才随栏的浮起进度长出玻璃圆底。
 * 骨架只通过 `surfaceAlpha` 下发「内容是否已压到顶栏带下」（[LocalQingyuBackButtonGlass]）：
 * 未压带 = 0（裸图标），压带 = 1（官方默认玻璃）。
 *
 * 未注入门控的场合（手拼顶栏的页面 / 独立预览）默认 0，同样画裸图标；这些页面没有实时
 * 采样源，左边返回键与右边动作键形态一致。页内自绘顶栏要常驻玻璃时，可显式
 * `LocalQingyuBackButtonGlass provides true`（与骨架注入的语义相同）。
 *
 * ## 无障碍：文案只念一次
 *
 * 标签写进按钮**自己的 modifier**（`.semantics { this.contentDescription = … }`），里面的
 * [Icon] 传 `null`，读屏只念一遍。因此 [contentDescription] 是必填参数、没有默认值。
 * 禁用态同样落在语义里（`disabled()`），点击在包装层掐掉，配色不动。
 */
@Composable
fun QingyuGlassIconButton(
    onClick: () -> Unit,
    /** 读屏念的那句话。**必填、没有默认值**：纯图标按钮的标签只能由调用方给。 */
    contentDescription: String,
    icon: ImageVector,
    tint: Color? = null,
    modifier: Modifier = Modifier,
    /** 禁用态（例如「没有数据时不可导出」）：只掐点击、不改配色，语义上标成禁用。 */
    enabled: Boolean = true,
    /**
     * 自定义内容槽：加载中 / 导出中要在按钮里换成转圈时用。给了它就替代 [icon] 的绘制，
     * 无障碍文案仍取 [contentDescription]。
     */
    content: (@Composable () -> Unit)? = null,
) {
    val dark = isSystemInDarkTheme()
    val iconTint = tint ?: Color(QingyuTheme.actionIcon(dark))
    val label = contentDescription
    // 取成局部 val：下面在 lambda 里用，避免依赖「参数跨 lambda 智能转型」这种细节。
    val slot = content
    // 官方 `surfaceAlpha` = 圆底那层玻璃纱的强度：0 只剩图标，1 = 官方默认玻璃。
    // 门控仍在这里（内容压到顶栏带下才给 1），静止态不会被玻璃纱盖住。
    val surfaceAlpha = if (LocalQingyuBackButtonGlass.current) 1f else 0f
    GlassIconButton(
        onClick = {
            Trail.action("icon_button", phase = "click", result = if (enabled) "invoked" else "disabled")
            if (enabled) onClick()
        },
        // 调用方的 `modifier` 必须透传：靠它测量/占位的调用方（如课程总览排序键的
        // `onGloballyPositioned`）不能丢，否则弹层锚点测不到。
        modifier = modifier.semantics {
            this.contentDescription = label
            if (!enabled) disabled()
        },
        surfaceAlpha = surfaceAlpha,
    ) {
        if (slot != null) {
            slot()
        } else {
            Icon(
                imageVector = icon,
                // 文案已在按钮节点上，图标这里必须是 null，否则读屏念两遍。
                contentDescription = null,
                tint = iconTint,
            )
        }
    }
}

/**
 * 顶栏图标按钮「圆底该不该出现」的**唯一门控**：内容是否已压到顶栏带下面。
 *
 * 左上返回键与右上动作键**共用这一个信号**：骨架在顶栏子树注入；不注入（手拼顶栏的页 /
 * 独立预览）默认 `false` = 裸图标。[QingyuGlassIconButton] 把它翻译成官方
 * `GlassIconButton` 的 `surfaceAlpha`（0 = 裸图标，1 = 官方玻璃圆底），浮起动画由官方组件
 * 自己按栏的滚动状态播放。
 *
 * 名字里的 `BackButton` 是历史名（既有调用点依赖字符串，未改名），语义已扩到整个顶栏 chrome。
 */
internal val LocalQingyuBackButtonGlass = staticCompositionLocalOf { false }

/**
 * 全站统一的「子页返回键」——就是 [QingyuGlassIconButton] 的一层薄封装（图标写死为
 * [MiuixIcons.Symbol.Back.toImageVector()]、文案默认「返回」）。
 *
 * 门控在 [QingyuGlassIconButton] 里，所以这里不再自己判显隐：静止是裸箭头、压带后长出圆底，
 * 与右上动作键逐帧同步。
 *
 * ## 图标为什么是 [MiuixIcons.Symbol.Back.toImageVector()] 而不是 `ChevronBackward`
 *
 * 2026-11-08 用户实报（教务网页导入页）：「左上角的返回键是圆圈内的多边形，很奇怪」。
 * 迁移期用的是 OS4 那颗细尖「‹」(`ChevronBackward`)：它只有约 11dp 宽、转角是直角，
 * 放大到顶标圆底里就不再读作箭头，而是一块多边形色块。换成官方标准返回箭头 `Back`（「←」，
 * 有线杆、宽高比也像箭头）后，圆底里才是一颗读得懂的返回键。**不要再改回 `ChevronBackward`**：
 * 它在本仓的语义是「翻页/展开方向」（月视图、列表行尾箭头），不是导航返回。
 */
@Composable
fun QingyuBackIconButton(
    onBack: () -> Unit,
    contentDescription: String = CommonUiStrings.back,
    tint: Color? = null,
) {
    QingyuGlassIconButton(
        onClick = {
            Trail.action("back", phase = "click", result = "invoked")
            onBack()
        },
        contentDescription = contentDescription,
        icon = MiuixIcons.Symbol.Back.toImageVector(),
        tint = tint,
    )
}

/**
 * 当前页面是否处在**「从底栏进入的根页」**环境（页面栈的栈底主屏）。
 *
 * 由壳在 miuix-nav 的 entry 分支注入：栈底主屏（`ShellRoute.Dock`）= `true`，
 * 推入页（`ShellRoute.Page` / `ZoomPage`）= `false`——页面栈的真实结构由壳声明，
 * 页面自己不传「我是不是根」的布尔。不注入（null）= 无壳环境（缩尺预览卡、独立预览），
 * 骨架保持原行为（显示返回键）。消费方只有 [QingyuPageScaffold]（经
 * [ShellRootEntryRule.shouldShowBackButton]），一处判定、全站生效。
 */
val LocalQingyuPageIsRootEntry = staticCompositionLocalOf<Boolean?> { null }

/**
 * 「顶栏该不该画返回键」的**唯一取法**（组合局部判据，2026-11-03）。
 *
 * 壳注入的根页标记（[LocalQingyuPageIsRootEntry]）经 [ShellRootEntryRule.shouldShowBackButton]
 * 收敛成一个布尔。消费者两类：[QingyuPageScaffold]（全站骨架）与**手拼顶栏的少数页面**
 * （任务清单 / 日程列表 / 课程总览 / 局域网传输——它们不走骨架，但取法必须同这一处，
 * 守卫 `RootEntryBackGuardTest` 钉住「谁再自己读 local 另判一套 → 红」）。
 */
@Composable
fun rememberShellShouldShowBackButton(): Boolean =
    ShellRootEntryRule.shouldShowBackButton(LocalQingyuPageIsRootEntry.current)

/** 内容槽拿到的东西：内边距与顶栏折叠行为。 */
class QingyuPageContentScope(
    val innerPadding: PaddingValues,
    val scrollBehavior: ScrollBehavior,
)

/**
 * 顶栏导航槽的内容：根页（[showBackButton] 为 false）给**空**——即 miuix
 * `navigationIcon` 参数的默认值形态（官方「无返回键」的用法），不画任何东西；
 * 其余页面给标准返回键。显隐判据见 [ShellRootEntryRule.shouldShowBackButton]。
 */
private fun backIconOrNull(
    showBackButton: Boolean,
    onBack: () -> Unit,
): @Composable () -> Unit =
    if (showBackButton) {
        { QingyuBackIconButton(onBack = onBack) }
    } else {
        {}
    }

/**
 * 全站统一的页面骨架：官方 [GlassTopAppBar] + 返回键 + 顶栏玻璃。
 *
 * ## 顶栏玻璃（0.9.5 官方 `miuix-glass`）
 *
 * 采样链路三步，顺序与依赖不能换：
 *
 * 1. [rememberQingyuBlurBackdrop] 造一个「录像带」（`LayerBackdrop`），并先铺一层页面底色；
 * 2. `Modifier.layerBackdrop(backdrop)` 挂在**页面内容**容器上，把已画出的像素录进去；
 * 3. [GlassTopAppBar] 接收这份 `backdrop` 与 `progressiveBlur = true`，由官方组件自己画
 *    渐进模糊带、按滚动进度浮起按钮并叠上栏底色渐变——骨架不再自绘磨砂面与白纱。
 *
 * 三步缺一：只有 3 会采样到空气（黑/透明），只有 2 则毫无视觉变化。
 *
 * ## 退化路径（不会白屏/闪烁）
 *
 * 见 [rememberQingyuBlurBackdrop]：设备不支持 `RuntimeShader`、系统关了动画，或页面显式
 * `enableTopBarBlur = false`（含 WebView / 视频 / 相机等自绘控件）时返回 null。此时顶栏带上
 * 不挂录屏层、`progressiveBlur = false`，官方组件按页面底色画渐变带，内容与按钮照常可用。
 *
 * ## 宽屏（2026-11-03 第一批落地，判据见 core/QingyuAdaptiveRules.kt）
 *
 * 三档以**窗口宽度**为准（紧凑 <600dp / 中宽 / 宽屏），页面侧零改动，全部由骨架兜底：
 *
 * - **中宽与宽档**：内容列限宽 640dp 居中（[maxContentWidth] 缺省时由骨架给默认值）；
 *   顶栏内容同步限制到**同一根内容列**（栏底色带仍然通栏），大标题 / 返回键 / 动作键
 *   与正文共用一条左缘——不这么做的话标题贴窗口边缘、正文居中，两套左缘错开。
 * - **宽屏档**：同一组件的 `expandable = false`，单行小标题、不可折叠；[scrollBehavior]
 *   照常下发，按钮浮起与渐变带仍按滚动状态走。
 * - **紧凑档**（手机竖屏 <600dp）：与宽屏适配落地前逐像素一致。
 *
 * 壳层（Rail 批次）接入后应通过 [QingyuLocalWindowAdaptive] 在根部注入统一取值；
 * 未注入时骨架按窗口自算，平板 / 折叠屏竖屏宽窗立即生效，不依赖壳层改造。
 *
 * @param maxContentWidth 页面显式限宽；null（默认）时中宽/宽档自动用 640dp，紧凑档不限宽。
 * @param enableTopBarBlur 是否给页面内容挂顶栏实时模糊采样层；含 WebView / 视频 / 相机等
 *   自绘控件的页面传 `false`（否则会持续闪烁/重绘）。逐条说明见 [QingyuPageScaffoldBody]。
 * @param background 位于正文后方的背景，覆盖整个页面，不受正文限宽影响。
 */
@Composable
fun QingyuPageScaffold(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: (@Composable () -> Unit)? = null,
    smallTopBar: Boolean = false,
    maxContentWidth: Dp? = null,
    enableTopBarBlur: Boolean = true,
    background: @Composable BoxScope.() -> Unit = {},
    bottomContent: @Composable () -> Unit = {},
    content: @Composable QingyuPageContentScope.() -> Unit,
) {
    // ⚠️ 主题桥必须罩在**最外层**，把整个 `Scaffold`（顶栏、底栏、内容）都包进来。
    // 两个壳用的是无参 `MiuixTheme { }`（配色恒亮）；只包内容槽的话，官方
    // `GlassTopAppBar` 仍取亮色板 ⇒ 深色下全站约 50 页的顶栏发白。
    //
    // 嵌套安全（本项目既有的前提，仍然成立）：`QingyuPageTheme` 以**外层
    // `LocalQingyuBaseDensity`** 为基准缩放字号，桥套桥不会把倍率乘两次；四个外观形参
    // 的默认值取自 `LocalQingyuPageAppearance`，嵌套时读到的就是外层同一档 ⇒ 幂等。
    // 见 `QingyuPageTheme.kt:147-159`（字号）与 `:58-63`（默认继承外层）。
    QingyuPageTheme {
        QingyuPageScaffoldBody(
            title = title,
            onBack = onBack,
            actions = actions,
            bottomBar = bottomBar,
            smallTopBar = smallTopBar,
            maxContentWidth = maxContentWidth,
            enableTopBarBlur = enableTopBarBlur,
            background = background,
            bottomContent = bottomContent,
            content = content,
        )
    }
}

/**
 * 骨架主体（[QingyuPageScaffold] 的实现），**只由外面那层主题桥调用**。
 *
 * 单独抽出来，是为了让 [QingyuPageTheme] 能罩住 `Scaffold` 整体（含顶栏 / 底栏），
 * 同时保持参数列表与公开签名一一对应——51 处调用点零改动。
 */
@Composable
private fun QingyuPageScaffoldBody(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: (@Composable () -> Unit)? = null,
    smallTopBar: Boolean = false,
    maxContentWidth: Dp? = null,
    /**
     * 是否给「页面内容」挂顶栏玻璃的实时采样层（`Modifier.layerBackdrop`）。
     *
     * 含 **WebView / 视频 / 相机等自绘控件** 的页面必须传 `false`：这些控件被录进实时
     * backdrop 层、随顶栏模糊逐帧重录时会出现**持续闪烁/重绘**（教务导入 WebView 实测）。
     * 关掉后顶栏退回页面底色的渐变带（无实时模糊），页面其余部分不受影响。
     * 默认 `true`。
     */
    enableTopBarBlur: Boolean = true,
    background: @Composable BoxScope.() -> Unit,
    bottomContent: @Composable () -> Unit,
    content: @Composable QingyuPageContentScope.() -> Unit,
) {
    val dark = isSystemInDarkTheme()
    // 每个页面实例一个折叠状态：返回后重新进入应从展开态开始。
    val scrollBehavior = MiuixScrollBehavior()
    // 返回键显隐的唯一判定（2026-11-03）：从底栏进入的根页没有上一级可回，不画返回键；
    // 推入的二级/更深页照常画。壳在 entry 分支注入页面栈的真实结构，这里一处消费——
    // 页面零传参，51 处调用点全站生效；取法本体在 rememberShellShouldShowBackButton
    // （手拼顶栏页与骨架共用同一份），纯函数在 ShellRootEntryRule（JVM 单测钉住）。
    val showBackButton = rememberShellShouldShowBackButton()
    // 顶栏与页面底色必须同源：采样层先铺它兜底，否则内容里的透明区
    // 会在大标题下糊出色块。
    val pageBackground = Color(QingyuTheme.scaffoldBackground(dark))
    // 栏底色渐变：颜色固定，Brush 只建一次（与官方默认值的 remember 口径一致）。
    val bandBrush = remember(pageBackground) { GlassTopAppBarDefaults.bandBrush(pageBackground) }
    val backdrop = rememberQingyuBlurBackdrop(pageBackground, enabled = enableTopBarBlur)
    // 宽屏三档取值：页面显式传入的 maxContentWidth 优先，缺省时中宽/宽档用 640dp 默认值。
    val adaptive = rememberQingyuWindowAdaptive()
    val cap = maxContentWidth ?: adaptive.maxContentWidth
    // 可折叠大标题的判定：与旧的两个固定栏分支同口径——小标题页与宽屏档都不展开大标题。
    // 判据本体走 [isContentUnderTopBar]：可折叠大标题看 heightOffset（位置量），
    // 钉住的单行栏恒为 true（保留统一前的静止观感，别改成看滚动量）。
    val collapsibleTopBar = !smallTopBar && !adaptive.isWideScreen
    // 右上动作键之间的横向间距。官方 [GlassTopAppBar] 只把 actions 包进
    // `Row(horizontalArrangement = Arrangement.End)`、**不给子项间距**，而共享玻璃钮是 44dp 圆底
    // ⇒ 多颗动作键（日志页有 4 颗）会严丝合缝贴成一排。在骨架里统一补 4dp：
    // 页面仍然只写 `actions = { QingyuGlassIconButton(…) }`，不用各自套 Row。
    val topBarActions: @Composable RowScope.() -> Unit = {
        Row(
            horizontalArrangement = Arrangement.spacedBy(TopBarActionGap),
            verticalAlignment = Alignment.CenterVertically,
            content = actions,
        )
    }
    // 「内容已压到顶栏带下」**只算这一次**：官方的按钮浮起与 [QingyuGlassIconButton] 的
    // 玻璃纱强度共用同一个信号，静止停在页顶时两边都是裸图标。
    val contentUnderHeader by remember(scrollBehavior, collapsibleTopBar) {
        derivedStateOf { isContentUnderTopBar(scrollBehavior, collapsibleTopBar) }
    }
    Scaffold(
        containerColor = pageBackground,
        topBar = {
            CompositionLocalProvider(
                // 顶栏子树不在正文那层 CompositionLocalProvider 里，这里补一份采样源。
                LocalQingyuPageBackdrop provides backdrop,
                LocalQingyuBackButtonGlass provides contentUnderHeader,
            ) {
                // 宽屏 / 中宽档把顶栏内容限制到与正文同一根内容列（栏底色带仍然通栏）：
                // 标题 / 返回键 / 动作键与正文左缘保持对齐。
                val bar: @Composable () -> Unit = {
                    GlassTopAppBar(
                        title = title,
                        // 可折叠大标题：小标题页与宽屏档不展开（与旧的两个固定栏分支同口径）。
                        expandable = collapsibleTopBar,
                        // 官方渐进模糊带需要采样源；backdrop 为 null 时（不支持 RuntimeShader /
                        // 系统关动效 / 页面关采样）自动退回页面底色的渐变带。
                        progressiveBlur = backdrop != null,
                        backdrop = backdrop,
                        // 栏底色用页面底色：与页面同源，静止时看不出分割线。
                        bandBrush = bandBrush,
                        scrollBehavior = scrollBehavior,
                        navigationIcon = backIconOrNull(showBackButton, onBack),
                        actions = topBarActions,
                        bottomContent = bottomContent,
                    )
                }
                if (cap != null) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .widthIn(max = cap),
                        ) {
                            bar()
                        }
                    }
                } else {
                    bar()
                }
            }
        },
        bottomBar = { bottomBar?.invoke() },
    ) { innerPadding ->
        // 内容容器：把「录像带」（[rememberQingyuBlurBackdrop] 的采样源）挂在这一层。
        // 不支持模糊时完全不挂，省掉一层图层录制。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier),
        ) {
            background()
            val contentModifier = if (cap != null) {
                Modifier
                    .fillMaxHeight()
                    // 列宽恒为 min(父宽, cap)：不加 fillMaxWidth 时，内容自己不铺满的页
                    // 会把整列缩到内容宽，居中位置跟着内容飘。
                    .widthIn(max = cap)
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
            } else {
                Modifier.fillMaxSize()
            }
            Box(modifier = contentModifier) {
                // 主题桥已在最外层（罩住顶栏 / 底栏 / 内容），这里不再重复包一层；
                // 只补「弹层材质」的采样源：官方 GlassBottomSheet / GlassDialog 与顶栏共用
                // 这条录像带采样页面内容，不另录第二份图层；backdrop 为 null 时官方组件
                // 自动降级为底色面板。
                CompositionLocalProvider(LocalQingyuPageBackdrop provides backdrop) {
                    QingyuPageContentScope(innerPadding, scrollBehavior).content()
                }
            }
        }
    }
}

/** 可折叠大标题栏「内容已压到带下」的滚动判据（px）：`heightOffset < -该值` 即视为压带。 */
private const val UnderHeaderScrollEpsilonPx = 0.5f

/**
 * 「内容已压到顶栏带下」的**唯一判据**（顶栏图标按钮的玻璃纱门控）。
 *
 * ## 判据按栏型取量
 *
 * - **钉住的单行栏**（`smallTopBar` / 宽屏档）：**门控常开**（返回 `true`）。这类栏的
 *   `heightOffset` 被钉成 0，位置量给不出「压没压带」，而 `contentOffset` 只在滚动里才为负。
 *   门控常开时，圆底什么时候长出来完全由官方组件按滚动进度决定。
 * - **可折叠大标题栏**（`collapsible = true`）：看 `state.heightOffset`——它是**位置量**
 *   （0 = 完全展开 = 停在页顶），滚动收起时由 miuix 逐帧写入，回到顶部时被同一状态机夹回 0。
 *   于是「已到顶 ⇒ 自动关玻璃」是结构性成立的，不依赖任何额外判断。
 *   `heightOffsetLimit == 0` 表示大标题还没量出高度（首帧 / 标题为空），此时位置量恒 0 不可用，
 *   退回累积滚动量 `state.contentOffset`（≈ 列表滚动位移）——静止时它同样是 0，不会误开玻璃。
 *
 * ## 谁在读
 *
 * 骨架算一次、经 `LocalQingyuBackButtonGlass` 下发给 [QingyuGlassIconButton]，后者翻译成官方
 * `GlassIconButton` 的 `surfaceAlpha`。官方组件自己的浮起进度决定圆底何时淡入，这里决定
 * 「有没有圆底可淡入」，两处读同一个滚动状态。
 */
private fun isContentUnderTopBar(
    scrollBehavior: ScrollBehavior,
    collapsible: Boolean,
): Boolean {
    // 钉住栏门控常开（圆底的出现时机由官方组件按滚动进度播放）。
    if (!collapsible) return true
    val state = scrollBehavior.state
    if (state.heightOffsetLimit == 0f) {
        // 大标题还没量出高度：位置量不可用，退回累积滚动量。
        return state.contentOffset < -UnderHeaderScrollEpsilonPx
    }
    return state.heightOffset < -UnderHeaderScrollEpsilonPx
}

/**
 * 造顶栏 / 弹层的采样源（官方 `rememberLayerBackdrop()` 的页面级用法）。
 *
 * 退化条件（任一不满足就返回 null，调用方一律走「无采样源」分支，画面不会白屏或闪烁）：
 * - `isRuntimeShaderSupported()` 为 false：官方玻璃 / 模糊效果依赖 `RuntimeShader`；
 * - 系统「关闭动画 / 移除动画」（`ValueAnimator.areAnimatorsEnabled()` 为 false）：
 *   系统级「减少动效」偏好，不再额外做实时模糊。
 *
 * `backgroundColor` 不能省：`layerBackdrop` 只录自己这一层，不含父级底色；
 * 内容若有透明区，模糊会把颜色扩散成色块。
 */
@Composable
private fun rememberQingyuBlurBackdrop(pageBackground: Color, enabled: Boolean = true): LayerBackdrop? {
    // 关闭实时采样层（含 WebView/视频等自绘控件的页面走这条）：返回 null ⇒ 不挂
    // `layerBackdrop`、不逐帧重录内容，顶栏只画页面底色的渐变带。
    if (!enabled) return null
    if (!isRuntimeShaderSupported() || !ValueAnimator.areAnimatorsEnabled()) return null
    return rememberLayerBackdrop(backgroundColor = pageBackground)
}
