package com.mutx163.qingyu.components

import com.mutx163.qingyu.infra.ReportActionTrail as Trail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * **底部弹层套件**：全 App 的底栏弹层都走这里，不要直接调官方 [GlassBottomSheet]。
 *
 * ## 为什么需要它
 *
 * 官方组件的默认值与本仓口径有几处不一致，而且都不编译报错、只有真机盯屏才看得出来：
 *
 * | # | 0.9.5 默认 | 本仓口径 | 症状 |
 * |---|---|---|---|
 * | S1 | `insideMargin = DpSize(12.dp, 0.dp)` | 16dp | 再叠上内容自己那 16dp 就是单边 40dp，卡片被挤成中间窄条 |
 * | S2 | 只让键盘（IME） | 手势区 / 导航栏 + 16dp 呼吸 | 最后一排按钮贴到屏幕最下沿、被小白条压住 |
 * | S3 | `title` 画成 18sp / w500 / 居中 | 17sp / w400 / 左对齐（headline1 + 行高 1.2） | 标题比全站其它地方大一号、重一档、还居中 |
 * | S4 | `cornerRadius = 28.dp` | 28dp，但显式钉住 | 今天数值相同；上游改默认值就跟着悄悄漂 |
 * | S5 | 只有「屏高 − 状态栏」兜底 | 同样默认不限高，要收就显式传档位 | 默认收成 0.88 会把矮弹层也拉成接近满屏 |
 *
 * ## 标题为什么走 `startAction` 槽（S3）
 *
 * 官方标题行里的文字是画死的（`title4` 字号、`FontWeight.Medium`、居中），没有样式口子。
 * 想对齐本仓的 17sp / w400 / 左对齐，只有两条路：自己在正文顶部再画一行标题（丢掉官方行的
 * 行高与动作槽结构），或者把标题交给同一个 header 行的动作槽。这里走后者：行高不变、
 * 样式归我们，也没有绕开官方组件的槽位语义。0.9.5 在标题与起止槽**全空时不画整行**，
 * 所以无标题弹层顶部只剩把手，不会多出空白标题位。
 *
 * ## 内边距：标题与内容共用同一份 16dp
 *
 * `contentPadsHorizontally = true` 表示**内容自己**带了左右主边距（≥ 12dp），此时框架侧
 * 横向内边距归零，避免叠成 32~40dp。但**有标题时不能归零**：标题也在同一层，归零会让标题
 * 贴到面板边上。所以有标题时保留 16dp，再用 [horizontalBleed] 把内容反向撑出去同样的宽度
 * ——标题有边距、内容仍按「自带边距」的契约拿满宽度。
 *
 * ⚠️ `contentPadsHorizontally` **带阈值，别机械照字面判**：内容自带的是 4dp 这类微调时
 * 应当传 `false`——归零会让内容只剩单边 4dp，比 16dp 口径更糟。经验线是「自带 ≥ 12dp
 * 才算内容的主边距」。
 *
 * 另有两个**只在特定组合下**才发作的缺口：
 *
 * - **键盘弹出时多一截空白**：官方在面板外做了 IME 让位，面板已被抬到键盘上方；本套件若仍按
 *   「导航栏 + 16」垫底部，就会多出 24~40dp。现在 IME > 0 时只留 16dp 呼吸。
 * - **标题动作贴边**：见上面的「内边距」一节（有标题时保留 16dp）。
 *
 * ## 底部让位为什么要走 `bottomInset` 参数
 *
 * 让位必须加在**滚动内容的里面**，不能垫在滚动视口外面：垫在外面时视口会在离屏幕底
 * 一段距离的地方停住，那一截永远是空的。所以：
 * - 内容**不**滚动（默认）：套件自己套 `verticalScroll`，并在末尾补 `Spacer(bottomInset)`；
 * - 内容**自己**滚动（内部有 `LazyColumn` / 自己的 `verticalScroll`）：调用方把
 *   [QingyuSheetContentScope.bottomInset] 塞进列表的 `contentPadding` / 末尾 spacer。
 *
 * ## 材质采样
 *
 * `backdrop` 取页面那条录像带（[LocalQingyuPageBackdrop]）：官方组件用它画玻璃面板，
 * 与顶栏共用同一份录制，不产生第二份全屏采样。`null`（不支持 RuntimeShader / 页面关采样 /
 * 非骨架页面）时官方自动退回不透明底色面板。
 *
 * @param show 是否显示。
 * @param onDismissRequest 点空白 / 返回键时回调。
 * @param title 弹层标题；`null` = 不画（内容自绘标题时用）。传了就走本仓口径
 *   （17sp / w400 / 左对齐，见 [QingyuSheetDefaults.TitleLineHeight]）。
 * @param contentPadsHorizontally 内容**自己**带了左右内边距时置 `true`；有标题时框架保留
 *   16dp 给标题、内容反向撑回满宽（阈值与判据见上）。
 * @param contentScrolls 内容**自己**管滚动时置 `true`：本组件不再套 `verticalScroll`，
 *   底部让位由内容自己用 [QingyuSheetContentScope.bottomInset] 落实。
 *   ⚠️ **两种布局，让位落点不同**：
 *   - 滚动区**直通屏幕底**（列表是最后一块）⇒ 把 `bottomInset` 塞进列表的 `contentPadding`；
 *   - 滚动区**下面还有固定件**（例如固定底部按钮排在列表之外）⇒ 让位要垫在**固定件之后**；
 *     塞进列表 `contentPadding` 会在固定按钮上方造出一截空白。
 * @param scrollState 外部滚动状态。调用方需要「换内容后滚回顶部」这类操作时传进来；
 *   不传则本组件自己记一个。⚠️ 只在 `contentScrolls = false` 时有意义。
 * @param maxHeightFraction 限高（屏高比例）。**默认 `null` = 不额外限高**，交给官方
 *   「屏高 − 状态栏」兜底。要收就显式传 [QingyuSheetDefaults.AllowedMaxHeightFractions] 里的一档；
 *   其它档位守卫会红。
 * @param content 内容；`this` 是可滚动列作用域，[QingyuSheetContentScope.bottomInset] 是
 *   「系统手势区 + 16dp」的让位值。
 */
@Composable
fun QingyuSheet(
    show: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    contentPadsHorizontally: Boolean = false,
    contentScrolls: Boolean = false,
    scrollState: ScrollState? = null,
    maxHeightFraction: Float? = null,
    content: @Composable QingyuSheetContentScope.() -> Unit,
) {
    if (show && com.mutx163.qingyu.platform.ReportMonitor.active) {
        androidx.compose.runtime.DisposableEffect(Unit) {
            val page = Trail.visiblePage()
            Trail.popup(page, "sheet_open")
            onDispose { Trail.popup(page, "sheet_closed") }
        }
    }
    val density = LocalDensity.current
    // 先把可空标题收成局部 val：lambda 里要用非空值，靠它做智能转换（参数在 lambda 里的
    // 智能转换随 Kotlin 版本变，局部 val 是稳的）。**空白标题按「没有标题」处理**——
    // 否则会给出一行 6+12dp 的空白标题位，比不传更难看（评审 三-04）。
    val sheetTitle = title?.takeIf { it.isNotBlank() }
    val hasTitle = sheetTitle != null
    // S1：本仓口径 16dp；内容自带左右内边距时置 0，绝不叠成 32+。
    //
    // ⚠️ 但**标题**与内容共用同一个 `insideMargin`：没标题时归零没问题，有标题时归零会把
    // 标题贴到面板边上。此时保留 16dp，再把内容用 [horizontalBleed] 反向撑出去 16dp ——
    // 标题有边距、内容仍按「自带边距」的契约拿满宽度，两件事同时成立（S3 的落地依赖这一条）。
    val bleedContent = contentPadsHorizontally && hasTitle
    val insideWidth = if (contentPadsHorizontally && !hasTitle) 0.dp else QingyuSheetDefaults.InsideMargin
    // 标题走 start 槽（见 KDoc）。显式声明类型：@Composable 函数类型必须由**声明**给出上下文，
    // 让 `let` 之类去推断会推成普通 `() -> Unit`。
    val titleAction: (@Composable () -> Unit)? = if (sheetTitle == null) {
        null
    } else {
        { QingyuSheetTitle(sheetTitle) }
    }
    GlassBottomSheet(
        onDismissRequest = {
            Trail.popup(Trail.visiblePage(), "sheet_dismiss")
            onDismissRequest()
        },
        show = show,
        // 页面录像带：官方组件用它画玻璃面板，与顶栏共用同一份采样。
        backdrop = LocalQingyuPageBackdrop.current,
        modifier = modifier,
        // S3：标题走官方 header 行的 start 槽（`title` 槽画死 18sp/w500/居中，见 KDoc）。
        title = null,
        startAction = titleAction,
        // S4：圆角显式钉住（= 上游默认），防上游改默认值时本仓悄悄漂。
        cornerRadius = QingyuSheetDefaults.CornerRadius,
        insideMargin = DpSize(insideWidth, 0.dp),
    ) { _ ->
        // S2：底部让位 = 系统手势区 + 16dp 呼吸。
        //
        // 键盘弹出时**官方组件已经在面板外做过 IME 让位**——整个面板被抬到键盘上方，
        // 面板底边与键盘之间不再有系统手势区。此时再叠一次导航栏高度，就多出
        // 一截 24~40dp 的空白（手势导航 24~32 + 16 呼吸）。所以 IME > 0 时只留呼吸。
        val navBottom = WindowInsets.navigationBars
            .asPaddingValues()
            .calculateBottomPadding()
        val imeBottomPx = WindowInsets.ime.getBottom(density)
        val bottomInset = if (imeBottomPx > 0) {
            QingyuSheetDefaults.ContentBottomGap
        } else {
            navBottom + QingyuSheetDefaults.ContentBottomGap
        }
        val scope = QingyuSheetContentScope(bottomInset = bottomInset)
        var columnModifier = Modifier.fillMaxWidth()
        if (bleedContent) {
            // 内容是「满宽」的，但父级已经按 16dp 收过边：反向外扩同样的值。
            columnModifier = columnModifier.horizontalBleed(QingyuSheetDefaults.InsideMargin)
        }
        // S5：限高**默认不设**（发布版 46 个弹层都不设，交给官方「屏高 − 状态栏」兜底）；
        // 调用方显式传档位才收。垫在滚动内容里 ⇒「限高」与「底部让位在滚动内容里」
        // 同时成立（垫在视口外面就是那截永远空的板）。
        if (maxHeightFraction != null) {
            columnModifier = columnModifier.heightIn(max = rememberSheetMaxHeight(maxHeightFraction))
        }
        if (!contentScrolls) {
            // 内容不滚动时由本组件套滚动。
            val state = scrollState ?: rememberScrollState()
            columnModifier = columnModifier.verticalScroll(
                state = state,
                enabled = state.canScrollBackward || state.canScrollForward,
            )
        }
        CompositionLocalProvider(LocalQingyuScrollOnlyOnOverflow provides true) {
            Column(modifier = columnModifier) {
                scope.content()
                if (!contentScrolls) {
                    Spacer(modifier = Modifier.height(bottomInset))
                }
            }
        }
    }
}

/**
 * 弹层标题：本仓口径 = 17sp / w400 / 左对齐 / 行高 1.2。
 *
 * 字号取自官方字阶 `headline1`（0.9.5 = 17sp），字重由 `QingyuPageTheme` 注入的「设计字重
 * 平移」给出（headline1 的设计字重就是 w400），所以**不要**在这里写 `fontWeight` /
 * `fontSize`（那会盖掉用户的「应用字重 / 系统粗体」，见 `QingyuTextStyles.kt` 的
 * `shiftWeight` 说明）。
 */
@Composable
private fun QingyuSheetTitle(title: String) {
    Text(
        text = title,
        style = MiuixTheme.textStyles.headline1.copy(lineHeight = QingyuSheetDefaults.TitleLineHeight),
        color = MiuixTheme.colorScheme.onSurface,
    )
}

/**
 * 让内容在自己的布局边界之外**左右各多占** [bleed]。
 *
 * 用在「miuix 的 `insideMargin` 同时管标题与内容」这一处：给标题保留 16dp 之后，
 * 内容要拿回被这 16dp 收掉的宽度。子项按 `宽 + 2×bleed` 测量、放在 `-bleed`，
 * 布局自身仍报告原宽度 —— 于是父级布局不变，只有内容绘制/命中区铺到面板边。
 *
 * 只用于**水平**方向；`maxWidth` 无界（极少数不受限父级）时原样放行，不做减法。
 */
private fun Modifier.horizontalBleed(bleed: Dp): Modifier = layout { measurable, constraints ->
    val bleedPx = bleed.roundToPx()
    if (bleedPx <= 0 || constraints.maxWidth == Constraints.Infinity) {
        val placeable = measurable.measure(constraints)
        return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
    val childMaxWidth = constraints.maxWidth + bleedPx * 2
    val childMinWidth = if (constraints.minWidth > 0) {
        (constraints.minWidth + bleedPx * 2).coerceAtMost(childMaxWidth)
    } else {
        0
    }
    val placeable = measurable.measure(
        constraints.copy(minWidth = childMinWidth, maxWidth = childMaxWidth),
    )
    val width = (placeable.width - bleedPx * 2).coerceIn(constraints.minWidth, constraints.maxWidth)
    layout(width, placeable.height) {
        placeable.place(-bleedPx, 0)
    }
}

/**
 * [QingyuSheet] 内容的作用域。
 *
 * 目前只带一个值，但**必须用作用域而不是让调用方自己算**：底部让位的口径将来若要
 * 跟着系统手势栏变（三键导航 / 全屏手势高度不同），只有这里一处要改。
 */
class QingyuSheetContentScope internal constructor(
    /**
     * 底部让位 = 系统手势区高度 + [QingyuSheetDefaults.ContentBottomGap]；
     * 键盘弹出时系统手势区那一段已由官方组件的窗口内边距让掉，只留呼吸。
     *
     * `contentScrolls = true` 时由调用方落实（列表 `contentPadding` / 末尾 `Spacer`）；
     * 否则套件已经补好了，调用方不用管。
     */
    val bottomInset: Dp,
)

/** [QingyuSheet] 的口径常量。数值来源都在 KDoc 里，别在这里发明新值。 */
object QingyuSheetDefaults {

    /**
     * 弹层内容的左右内边距。
     *
     * 0.9.5 官方默认 12dp；本仓统一 16dp——内容自己再带一层 12~16dp 时，
     * 单边也不会被挤成 28dp 以上的窄条。
     */
    val InsideMargin: Dp = 16.dp

    /**
     * 底部呼吸（系统手势区之外那一截）。
     *
     * = `hyperosMiuixBottomSheetContentBottomGap`（16）。
     */
    val ContentBottomGap: Dp = 16.dp

    /**
     * 面板上沿圆角。
     *
     * = miuix `BottomSheetDefaults.cornerRadius`（28dp）= 发布版的
     * `hyperosMiuixBottomSheetCornerRadius`（Dart 那边也是「引用上游默认值」）。
     * 今天两边数值相同；显式钉住是为了**上游改默认值时不跟着悄悄漂**。
     */
    val CornerRadius: Dp = 28.dp

    /**
     * 发布版里实际出现过的限高档位（`git grep -n "maxHeight" v2.1.4.1 -- lib/screens` +
     * 评审组补齐的七档：0.52 / 0.56 / 0.65 / 0.82 / 0.84 / 0.85 / 0.86）。
     *
     * **默认不设限**：发布版 46 个弹层就不设，交给官方「屏高 − 状态栏」兜底；
     * 只有确实要收的（矮屏不把按钮顶出屏外那类）才显式传这里的一档。
     * 随手写 0.9 / 0.95 会让面板顶到接近满屏、读起来像整页 —— 守卫
     * `QingyuSheetScaleGuardTest` 会拦住白名单外的字面量。
     */
    val AllowedMaxHeightFractions: List<Float> = listOf(
        0.5f, 0.52f, 0.55f, 0.56f, 0.6f, 0.62f, 0.64f, 0.65f, 0.68f, 0.72f,
        0.75f, 0.8f, 0.82f, 0.84f, 0.85f, 0.86f, 0.88f,
    )

    /**
     * 标题行高 = 17sp × 1.2 = 20.4sp。
     *
     * 1.2 来自 Dart `HyperosTypography.sheetTitle`（`hyperos_theme.dart:546`）；
     * 字号本身从 `MiuixTheme.textStyles.headline1` 来，这里只补行高（miuix 的 headline1
     * 不指定行高，平台默认约 1.35，比发布版松）。
     *
     * ## 一处登记的上游缺口（评审 三-03）
     *
     * 发布版「标题 → 正文」的间距是 **16dp**（`hyperos_sheet.dart:406` 的 `SizedBox`）；
     * 本套件吃的是 miuix 标题行的**行内**下边距 12dp（`BottomSheetContentLayout.kt:806`
     * 写死 `padding(top = 6.dp, bottom = 12.dp)`）。差 4dp。
     * **不补**：补的话要么在这行下再垫 4dp（54 个弹层顶部统一抬高 4dp，用户已经抱怨过
     * 顶部空档），要么绕开官方标题行自己排版（会丢掉官方行的居中对齐与动作槽位）。
     * 记在这里，等上游把行内边距开放出来再对齐。
     */
    val TitleLineHeight: TextUnit = 20.4.sp
}

/**
 * 预览用示例文案：**只在 Android Studio 的 `@Preview` 里画，不上屏**。
 *
 * CJK 棘轮（`i18n/CjkLiteralGateTest`）按文件计中文字面量，这两条会给本文件新增字面量；
 * 已按既有口径（预览中文是 IDE 标签 / 占位、不是屏上文案）在 `cjk-literal-baseline.txt`
 * 登记 `components/QingyuSheet.kt` 的新条目，理由随条目一起报，由串行提交统一落盘。
 */
private const val PreviewSheetTitle = "示例标题"
private const val PreviewSheetBody = "正文内容示例"

/**
 * 预览：弹层套件一屏档（标题 + 一行正文）。
 *
 * **必须包一层 miuix [Scaffold]**：官方 [GlassBottomSheet] 由根 Scaffold 托管（弹层槽），
 * 裸 `@Preview` 里没有这个 host，面板根本不会被画出来。所以这层不是装饰，
 * 是预览能不能出图的前提。
 */
@Preview(name = "1 弹层套件 · 整屏", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewQingyuSheet() {
    QingyuPageTheme(isDark = false, textScale = 1f) {
        Scaffold { _ ->
            QingyuSheet(
                show = true,
                onDismissRequest = {},
                title = PreviewSheetTitle,
            ) {
                Text(
                    text = PreviewSheetBody,
                    style = MiuixTheme.textStyles.body1,
                    color = MiuixTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/**
 * 预览：标题行本身（S3 口径 = 17sp / w400 / 左对齐 / 行高 1.2）。
 *
 * 单独一档是为了核字号与字重：整屏预览里标题只占 20.4sp 一行，肉眼比对太吃力。
 * 左内边距用 [QingyuSheetDefaults.InsideMargin]，与标题在面板里的真实落点一致。
 */
@Preview(name = "2 弹层标题行 · 整屏", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewQingyuSheetTitle() {
    QingyuPageTheme(isDark = false, textScale = 1f) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = QingyuSheetDefaults.InsideMargin, vertical = 16.dp),
        ) {
            QingyuSheetTitle(PreviewSheetTitle)
        }
    }
}
