package com.mutx163.qingyu.pages.settings

import top.yukonga.miuix.kmp.glass.GlassTextField
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState

import com.mutx163.qingyu.infra.ReportActionTrail as Trail

import androidx.compose.foundation.background
import top.yukonga.miuix.kmp.glass.GlassDialog
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import com.mutx163.qingyu.components.QingyuGlassIconButton
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.blur.Backdrop
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.app.SettingsActionDispatcher
import com.mutx163.qingyu.R
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuLoadingInButtonLarge
import com.mutx163.qingyu.components.QingyuLoadingInline
import com.mutx163.qingyu.components.QingyuLoadingSlot
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageScaffold
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.components.settingsPaneWidth
import com.mutx163.qingyu.components.rememberQingyuWindowAdaptive
import com.mutx163.qingyu.core.QingyuAdaptiveRules
import com.mutx163.qingyu.components.QingyuSliderPreference
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.pages.timetable.TimetableStrings
import com.mutx163.qingyu.theme.QingyuFixedTokens
import com.mutx163.qingyu.theme.QingyuIconColors
import com.mutx163.qingyu.theme.QingyuShapes
import com.mutx163.qingyu.theme.QingyuTheme
import com.mutx163.qingyu.theme.QingyuTypography
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Alarm
import top.yukonga.miuix.kmp.icon.symbol.All
import top.yukonga.miuix.kmp.icon.symbol.Background
import top.yukonga.miuix.kmp.icon.symbol.Backup
import top.yukonga.miuix.kmp.icon.symbol.CloudFill
import top.yukonga.miuix.kmp.icon.symbol.ConvertFile
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.FavoritesFill
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.HomeFill
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.icon.symbol.Location
import top.yukonga.miuix.kmp.icon.symbol.Months
import top.yukonga.miuix.kmp.icon.symbol.Next
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Pin
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Report
import top.yukonga.miuix.kmp.icon.symbol.Show
import top.yukonga.miuix.kmp.icon.symbol.Sidebar
import top.yukonga.miuix.kmp.icon.symbol.Stopwatch
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.icon.symbol.Weeks
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

/**
 * 「已过去」的行降到的透明度（Flutter `Opacity(opacity: 0.55)`，`settings_holiday.dart:613-614`）。
 * 55% 是 Dart 侧写死的值，不是随手挑的——见 [SettingsRow.dimmed]。
 */
private const val ROW_DIMMED_ALPHA = 0.55f

/**
 * 顶栏动作行的 rowId：`SettingsTopAction` 没有「行」，但宿主仍需要一个稳定的
 * rowId 来区分「这个 NAVIGATE 是顶栏发出来的」。壳侧按它做分支即可。
 */
const val TOP_ACTION_ROW_ID = "topAction"

/**
 * 设置族三页的**渲染层**：把模型层的 [SettingsPageSpec] 喂给官方 Miuix 组件。
 *
 * 只放在 `composeP1` 源集：官方 Miuix 只挂在这个变体的 classpath 上
 * （`android/app/build.gradle:253-257`），main 源集全变体编译、不能 import 它。
 *
 * ## 组件落点（详见 [SettingsRowRenderTable]）
 *
 * 0.8.8 的设置行整套在 `top.yukonga.miuix.kmp.extra` 的 `Super*` 家族里，
 * 直接 import 使用，没有一处自绘控件：
 *
 * | 模型 | 组件 |
 * |---|---|
 * | [MiuixRowComponent.ARROW] | `extra.SuperArrow` |
 * | [MiuixRowComponent.SWITCH] | `extra.SuperSwitch` |
 * | [MiuixRowComponent.DROPDOWN] | `extra.SuperDropdown` |
 * | [MiuixRowComponent.RADIO] | `extra.SuperRadioButton` |
 * | [MiuixRowComponent.CHECKBOX] | `extra.SuperCheckbox` |
 * | [MiuixRowComponent.SLIDER] | `basic.BasicComponent` + `basic.Slider`（0.8.8 无 SuperSlider） |
 * | [MiuixRowComponent.COLOR_SWATCH] | `extra.SuperArrow` + 行尾 36dp 色块（官方无颜色行） |
 *
 * ## 颜色与尺寸一律走 theme/ 桥
 *
 * 页面底色/卡片/文字色全部取 `MiuixTheme.colorScheme`——由接线层（shell）按
 * `docs/plans/2026-10-26-compose-phase3-prep.md` §2.1 的对照表把 Flutter 色板填进
 * `lightColorScheme()/darkColorScheme()`，本文件不硬编码任何品牌色；
 * 官方没有的语义槽（危险色）取 [QingyuFixedTokens.DESTRUCTIVE]；
 * 字号/圆角/行内边距取 [QingyuTypography] / [QingyuShapes]。
 *
 * ## 本层不做的三件事（都在宿主接线层）
 *
 * 1. **下拉/选色/确认弹层的弹开**：行点击只回调 [onAction]，弹层由宿主接
 *    （官方 Overlay 系需要 Scaffold 内置 `MiuixPopupHost`，见选型文档 :44）；
 * 2. **课卡页顶部周预览**：官方无对应物（自绘白名单第 ② 项），由 [preview] 槽位注入；
 * 3. **设置写回与失败回滚**：模型只标 [SettingsAction]，行为在仓库既有 provider 层。
 */
/**
 * 滑杆「一次改动结束」的信号（松手 / 点轨道 / 数值弹窗确认），由宿主决定拿它做什么。
 *
 * 为什么要单独一条通道、而不是复用 [SettingsAction]：滑杆拖动中与拖动**结束**在模型层
 * 是同一件事（`WRITE_SETTING` + 同一个 rowId），但宿主对两者的处理必须不同——拖动中只改
 * 内存 + 防抖落盘，结束才把「全局换肤」（字号 / 字重 / 种子色）广播出去。给 [SettingsAction]
 * 加一个枚举值会让所有 `when (action)` 的消费点都要跟着改；这里只走一条渲染层内部的
 * CompositionLocal，宿主在 `SettingsPageScreen(...)` 上挂一个默认空实现即可（见 `SettingsHost`）。
 *
 * 2026-11-05（用户报「拖字号拉到一半就断，得松手重按」）：外观页的 `onModelChanged` 是壳的
 * `onSettingsChanged`，它把 `appTextScale` 变成 `QingyuPageTheme` 里的一层新 `LocalDensity`；
 * 逐帧换 density = 整棵页面树逐帧重排，滑杆的拖动会话就挂在被重排的那棵树上。发布版同一条
 * 口径：拖字号只改页面草稿（`settings_appearance.dart:267-304`），全局 `textScaler` 走
 * 防抖落盘后的 provider（`main.dart:561-564`）。
 */
internal val LocalSettingsSliderEditFinished = compositionLocalOf<(rowId: String) -> Unit> { {} }

internal val LocalSelectedSettingsRoute = compositionLocalOf<String?> { null }

/** 行尾按钮把位置与页面采样源交给弹层宿主，菜单不进入页面自己的采样层。 */
internal val LocalSettingsMenuAnchor = compositionLocalOf<(GlassPopupAnchor, Backdrop?, @Composable () -> Unit) -> Unit> { { _, _, _ -> } }

/** 把 [LocalSettingsSliderEditFinished] 下发到列表里的 [SliderRow]（见该 local 的 KDoc）。 */
@Composable
private fun SliderEditFinishedScope(
    onSliderEditFinished: (rowId: String) -> Unit,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalSettingsSliderEditFinished provides onSliderEditFinished,
        content = content,
    )
}

@Composable
fun SettingsPageScreen(
    spec: SettingsPageSpec,
    preview: (@Composable () -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    onAction: (action: SettingsAction, target: String?, rowId: String) -> Unit = { _, _, _ -> },
    /**
     * 滑杆**一次改动结束**（松手 / 点轨道 / 数值弹窗确认）的回调，参数是那一行的 rowId。
     *
     * 默认空实现：宿主不关心（或本来就没有逐帧的全局副作用）时什么都不用做。关心的是
     * `SettingsHost`——它把拖动期间压着的全局换肤在这里补广播一次。
     */
    onSliderEditFinished: (rowId: String) -> Unit = {},
    /**
     * 内联预览卡（`InlineKind.PREVIEW_CARD`）的**宿主注入槽**：node id → 真组件内容。
     *
     * 命中时由宿主画真内容（现用于首页导航页的「首页标题」预览：真壁纸样例 + 真玻璃带 +
     * 真标题行，见 `HomeTitlePreviewCard`）；**没命中时仍走通用样张色块**，所以主题 /
     * 字体 / 瓷贴那三处预览与本改动零关系。
     *
     * 默认空表：20 页设置里只有「要求看得出真实效果」的那一处才传（与 `preview` 槽同一思路）。
     * 槽位按 **node id** 取，不按页面 id：同一种卡片在别的页复用同一份模型节点时不串味。
     */
    inlineSlots: Map<String, @Composable () -> Unit> = emptyMap(),
) {
    // 顶栏 + 折叠行为 + 返回键统一交给共享骨架（规则 R1）：
    // 骨架内部自己持有一个 ScrollBehavior，并通过 content 槽把它交给下面的 QingyuPageList，
    // 于是「大标题跟着滚动收起」这条要求只需要在这里声明，不需要本页再手接一遍。
    //
    // 两个变体与 Dart 侧一一对应（`collapsibleLargeTitle`）：
    //   true  → 官方可折叠大标题（smallTopBar = false，与 HyperosSubpage 默认一致）；
    //   false → 官方 SmallTopAppBar（单行小标题，settings_course_card.dart:81 等本来就是它）。
    //
    // onBack 为 null 时骨架仍会画出返回键（套件的返回键是恒定存在的），这里退化成空实现：
    // 20 页的真实宿主（SettingsHost / ShellPageIndex）**都**传了 onBack，null 只出现在
    // 未接线的预览调用里，不构成「看得见却按不动」的线上路径。
    // 顶栏右侧动作（Flutter `HyperosSubpage(suffixes: [FHeaderAction(...)])`）与固定底栏
    // （Flutter `Column` 的最后一个子项）都在这里接——两件事都属「壳的能力」，不属单页：
    // 顶栏 action 槽由 [QingyuPageScaffold] 的 `actions` 承载，底栏由它的 `bottomBar` 承载。
    // 见 `settings_holiday.dart:466-478`（齿轮进高级页）与 `:792-812`（固定的检查更新按钮）。
    val dark = isSystemInDarkTheme()
    // 导航栏高度：**只给固定底栏自己垫**，不要再加进列表底距（2026-11-10 修双算）。
    //
    // 为什么不能再补进列表：`Scaffold` 的 `innerPadding.bottom` 本来就等于「底栏高度」
    // 或「导航栏高度」（M3 `ScaffoldLayout`：`bottom = bottomBarHeight ?: insets.bottom`），
    // 列表底距只需补发布版 `HyperosTokens.listPadding` 的 24dp。此前这里再加一次
    // `navBottom`，滚到底就多出「24 + 导航栏」一截空白（手势条约 24dp、三键约 48dp）。
    //
    // 历史账（别再纠结）：2026-11-07 那次「最后一行被导航栏盖住半行」补 `navBottom`
    // **当时是对的**——旧底栏是 `ControlCard`，自身不含导航栏内边距，底栏高度里没有 nav。
    // A1 换成 `FooterBar` 后（该函数自己 `bottom = 12.dp + navBottom`），底栏高度已含 nav，
    // 同一行就变成纯多算：A1 不是引入者，但它是触发者。
    // 守卫 `SettingsListBottomInsetGuardTest` 钉住「两处 contentPadding 不许再出现 navBottom」。
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val topAction = spec.topBarAction
    val footer = spec.footerNode
    val footerSlot: (@Composable () -> Unit)? = if (footer == null) {
        null
    } else if (footer is SettingsInline && footer.kind == InlineKind.CONTROL_CARD) {
        // 固定底栏是「栏」，不是「卡」（2026-11-10 A1，Chief 批）。
        // 发布版把「检查更新」写成 `Column` 的最后一个子项：实心栏 + 顶部 0.5dp 细线 +
        // 16/12 内边距 + 整宽主色按钮，**没有标题、没有圆角卡**（`settings_holiday.dart:777-798`）。
        // 旧写法把 footer 交给通用节点渲染，走的正是 CONTROL_CARD 那张「卡头 + 按钮」——
        // 于是屏上出现「大标题『检查更新』+ 灰色按钮『检查更新』」两遍，且不是栏。
        // 这里把 footer 分支收成栏：**只有 footerNode 走这条**（全仓 grep 仅节假日高级页），
        // nodes 里的 CONTROL_CARD（假期「添加假期」/主题卡/小组件「去授权」）行为完全不变。
        { FooterBar(node = footer, navBottom = navBottom, onAction = onAction) }
    } else {
        { SettingsNodeView(node = footer, onAction = onAction) }
    }
    val controlsWidth = if (preview != null) settingsPaneWidth() else null
    val wideScreen = rememberQingyuWindowAdaptive().isWideScreen
    QingyuPageScaffold(
        title = spec.title,
        maxContentWidth = controlsWidth?.plus(QingyuAdaptiveRules.DEFAULT_MAX_CONTENT_WIDTH_DP.dp),
        onBack = onBack ?: {},
        smallTopBar = !spec.collapsibleLargeTitle,
        actions = {
            if (topAction != null) {
                IconButton(
                    onClick = {
                        onAction(SettingsAction.NAVIGATE, topAction.route, TOP_ACTION_ROW_ID)
                    },
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Tune.toImageVector(),
                        contentDescription = topAction.semanticsLabel,
                        tint = Color(QingyuTheme.actionIcon(dark)),
                    )
                }
            }
        },
        bottomBar = footerSlot,
    ) {
        // 两个槽位在窗口缩放时保持原位，保留预览里的日视图和设置列表滚动位置。
        val previewSlot = preview
        val previewFlex = spec.previewFlex
        val contentFlex = spec.contentFlex
        if (previewSlot != null && previewFlex != null && contentFlex != null) {
            val previewFraction = previewFlex.toFloat() / (previewFlex + contentFlex)
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                val previewArea = when (controlsWidth) {
                    null -> Modifier.fillMaxWidth().fillMaxHeight(previewFraction)
                    else -> Modifier.fillMaxSize().padding(end = controlsWidth)
                }
                Box(modifier = previewArea) {
                    previewSlot()
                }
                QingyuPageList(
                    innerPadding = PaddingValues(0.dp),
                    modifier = when (controlsWidth) {
                        null -> Modifier.align(Alignment.BottomCenter).fillMaxHeight(1f - previewFraction).fillMaxWidth()
                        else -> Modifier.align(Alignment.CenterEnd).width(controlsWidth).fillMaxHeight()
                    },
                    // 顶栏折叠联动按顶栏形态分流（判据见 settingsListAttachesTopBarSync）：
                    // 小顶栏页挂了连接器会把向上滚动全部吞进「永不结束的幻影折叠」，列表滚不动。
                    scrollBehavior = scrollBehavior.takeIf {
                        !wideScreen && settingsListAttachesTopBarSync(spec.collapsibleLargeTitle)
                    },
                    // 顶部同样补 4dp：这两页（课程卡片 / 课表页面）虽然上面有预览区，
                    // 列表本身仍按发布版 `HyperosTokens.listPadding = (16, 4, 16, 24)`
                    // 起排（评审 三-13；无预览那一支见下方同名注释）。
                    contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                ) {
                    items(items = spec.nodes, key = { it.id }) { node ->
                        SliderEditFinishedScope(onSliderEditFinished) {
                            SettingsNodeView(node = node, onAction = onAction, inlineSlots = inlineSlots)
                        }
                    }
                }
            }
        } else {
            // 无预览的页面：列表直接做 Scaffold 的内容根、自己吃 innerPadding——
            // 与全站其它列表页（CourseOverviewPage 等）同一套配方。QingyuPageList 内部是
            // Box + LazyColumn(fillMaxSize)，只有把 innerPadding 交给它、让它贴着 Scaffold
            // 的内容区，才能拿到完整可视高度并正常滚动（旧写法把列表塞进一个 Column 再让它
            // fillMaxSize，长内容会被截断且滑不动）。
            // 顶栏联动同样按形态分流（与预览分栏分支同一条判据，缺顶栏不挂连接器）。
            QingyuPageList(
                innerPadding = innerPadding,
                scrollBehavior = scrollBehavior.takeIf {
                    !wideScreen && settingsListAttachesTopBarSync(spec.collapsibleLargeTitle)
                },
                // 顶部 4dp：发布版 `HyperosTokens.listPadding = (16, 4, 16, 24)`
                // （`hyperos_miuix_spec.dart:88`）——每个设置页的首个小标题/白卡都从
                // 顶栏下沿留 4dp 起排。此前这里只给了 bottom，页面全都贴着顶栏起排，
                // 观感上「第一块顶着标题栏」。（2026-11-10 B4，Chief 批；已 grep 确认
                // 没有任何页自己补过 top padding，不会双重补偿。预览分栏那支另计，
                // 因为它上面还有一块预览区，4dp 由谁来给要单看那两页。）
                contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
            ) {
                items(items = spec.nodes, key = { it.id }) { node ->
                    SliderEditFinishedScope(onSliderEditFinished) {
                        SettingsNodeView(node = node, onAction = onAction, inlineSlots = inlineSlots)
                    }
                }
            }
        }
    }
}

/**
 * 单个节点 → 官方 Miuix 组件。
 *
 * 可见性从 `private` 放宽到 `internal`（2026-10-29）：外观编辑页的两个底部面板是
 * **根覆盖层自插条目**，面板正文只能内联渲染，而它们的内容与设置列表同源
 * （同一批 [SettingsNode]）—— 面板那两页因此直接复用这里的行部件，不另写一套
 * 「长得像」的控件（两套方言迟早分叉：字号、圆角、按压反馈各走各的）。
 */
@Composable
internal fun SettingsNodeView(
    node: SettingsNode,
    onAction: (action: SettingsAction, target: String?, rowId: String) -> Unit,
    /**
     * 分组白卡的左右内缩；`null` = 用设置列表的默认轴线
     * （卡片 12 + 行 16 = 文字左缘 28，见 `docs/reference/compose-page-style-rules.md`）。
     *
     * 只有「嵌在底部弹层里」的那两处需要改它：弹层自己在官方 `insideMargin` 里已经给到
     * 16，卡片再垫 12 就成了 44，而行部件内部还有 16 ⇒ 比 Dart 面板多出整整 12。
     * 传 `0.dp` 后行左缘 = 弹层 16 + 行 16 = 32，与 Dart 面板一致。
     */
    rowInset: Dp? = null,
    /** 内联预览卡的宿主注入槽（见 [SettingsPageScreen] 的同名参数）；默认空 = 全走通用样张。 */
    inlineSlots: Map<String, @Composable () -> Unit> = emptyMap(),
) {
    when (node) {
        is SettingsLabel -> SectionLabel(text = node.text)
        is SettingsDescription -> SectionDescription(text = node.text)
        is SettingsGap -> Spacer(modifier = Modifier.height(node.heightDp.dp))
        is SettingsGroup -> SettingsGroupCard(group = node, onAction = onAction, rowInset = rowInset)
        is SettingsInline -> SettingsInlineView(node = node, onAction = onAction, inlineSlots = inlineSlots)
        is SettingsRow ->
            // 「已过去」的行整行降到 55% 透明度（Flutter `Opacity(0.55)`，settings_holiday.dart:613-614）。
            // 包在行外面而不是改组件内部颜色：卡片/背景/描边一起变淡才与原版一致，
            // 也不影响点击热区与禁用态语义（那两件事各有自己的字段）。
            Box(
                modifier = if (node.dimmed) {
                    Modifier.alpha(ROW_DIMMED_ALPHA)
                } else {
                    Modifier
                },
            ) {
                if (node.standaloneSummaryCard) {
                    SummaryCardRow(row = node, onAction = onAction)
                } else {
                    SettingsRowView(row = node, onAction = onAction)
                }
            }
    }
}

/**
 * 分组小标题（`HyperosSectionLabel`）。
 *
 * 2026-10-31（F20-B）从 `private` 放宽到 `internal`：桌面小组件的预览轮播有自己的
 * 复合区块（`HomeWidgetPreviewCarousel.WidgetPreviewSection`），顶部要用的正是**同一条**
 * 轴线与字阶。让它自己再抄一份样式，两处迟早会分叉（一处 13sp 一处 12sp、
 * 一处内缩 16 一处 14），所以开放同一个实现，而不是复制。
 */
@Composable
internal fun SectionLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = QingyuShapes.SECTION_LABEL_INSET.dp,
                end = QingyuShapes.SECTION_LABEL_INSET.dp,
                bottom = 8.dp,
            ),
        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
        style = MiuixTheme.textStyles.footnote1,
    )
}

@Composable
private fun SectionDescription(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = QingyuShapes.SECTION_LABEL_INSET.dp,
                end = QingyuShapes.SECTION_LABEL_INSET.dp,
                top = 8.dp,
            ),
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        style = MiuixTheme.textStyles.footnote1,
    )
}

/** 一个白卡分组（`HyperosListGroup`）。分组内**不自动加分隔线**：Flutter 侧也不加。 */
@Composable
private fun SettingsGroupCard(
    group: SettingsGroup,
    onAction: (action: SettingsAction, target: String?, rowId: String) -> Unit,
    rowInset: Dp? = null,
) {
    // 紧凑组（2026-11-10，Chief 批）：整组行都是 `SettingsRow.compact` 时，卡内改成
    // 「上下 12dp 内边距 + 条目间 6dp」，行自己不再带纵向内边距。
    // 出处：节假日高级页的更新日志卡是 `ListView.separated(padding: (16,12,16,12),
    // separator: 6dp)`（`settings_holiday.dart:720-769`）——条目之间本来就没有行高，
    // 只有一条 6dp 缝。普通设置行仍是「每行自带 13dp 纵向内边距」，不受影响。
    val compactGroup = group.children.isNotEmpty() &&
        group.children.all { it is SettingsRow && it.compact }
    QingyuCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = rowInset ?: QingyuShapes.ROW_PADDING_HORIZONTAL.dp),
        cornerRadius = QingyuShapes.SETTINGS_GROUP_RADIUS.dp,
        insideMargin = PaddingValues(0.dp),
    ) {
        if (compactGroup) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                group.children.forEach { child ->
                    SettingsNodeView(node = child, onAction = onAction, rowInset = rowInset)
                }
            }
        } else {
            group.children.forEach { child ->
                SettingsNodeView(node = child, onAction = onAction, rowInset = rowInset)
            }
        }
    }
}

@Composable
private fun SettingsRowView(
    row: SettingsRow,
    onAction: (action: SettingsAction, target: String?, rowId: String) -> Unit,
) {
    val click: (() -> Unit)? = row.action?.let { action ->
        {
            Trail.action("setting", phase = "click", result = action.name.lowercase())
            onAction(action, row.actionTarget, row.id)
        }
    }
    val icon = row.icon
    val currentDetail = row.actionTarget != null && row.actionTarget == LocalSelectedSettingsRoute.current
    when (row.component) {
        MiuixRowComponent.SWITCH -> SwitchPreference(
            checked = row.switchValue ?: false,
            onCheckedChange = {
                Trail.action("switch", phase = "request", result = if (it) "enable" else "disable", detail = safeRowToken(row.id))
                onAction(row.action ?: SettingsAction.WRITE_SETTING, row.actionTarget, row.id)
            },
            title = row.title,
            summary = row.subtitle,
            enabled = row.enabled,
            startAction = if (icon != null) {
                { SettingsLeadingBadge(icon) }
            } else {
                null
            },
        )

        MiuixRowComponent.ARROW -> when {
            // 上下两行（高级页的更新日志：时刻在上、正文在下，Flutter `:750-781`）。
            row.stacked -> StackedRow(row = row)
            // 长按行（自定义假期的长按删除，Flutter `:568-570`）。
            row.longPressAction != null -> LongPressArrowRow(
                row = row,
                icon = icon,
                click = click,
                onAction = onAction,
            )
            else -> ArrowPreference(
                modifier = if (currentDetail) Modifier.semantics { selected = true } else Modifier,
                title = row.title,
                titleColor = titleColors(row, currentDetail),
                summary = row.subtitle,
                onClick = click,
                enabled = row.enabled,
                startAction = if (icon != null) {
                    { SettingsLeadingBadge(icon) }
                } else {
                    null
                },
                endActions = {
                    TrailingText(SettingsRowRenderTable.trailingText(row))
                    // 行尾进行中（发布版 `_MiuixSettingsPreference(endActions: [SizedBox(16,16,
                    // CircularProgressIndicator(strokeWidth: 2))])`，`settings_weather.dart:71-78`）。
                    // 走共享件（评审 P6-1）：按钮档 16dp / 2dp 线宽、取主题主色，与发布版同值；
                    // 默认 false ⇒ 既有行零变化。
                    if (row.trailingSpinner) {
                        QingyuLoadingInline(slot = QingyuLoadingSlot.Button)
                    }
                    row.trailingAction?.let { TrailingActionHint(it) }
                },
            )
        }

        MiuixRowComponent.SLIDER -> SliderRow(row = row, onAction = onAction)

        MiuixRowComponent.DROPDOWN -> {
            val items = row.options.map { it.label }
            val selected = row.options.indexOfFirst { it.id == row.selectedOptionId }
            val leading: (@Composable () -> Unit)? = icon?.let { badge ->
                { SettingsLeadingBadge(badge) }
            }
            val select: (Int) -> Unit = { index ->
                val option = row.options.getOrNull(index)
                Trail.action("dropdown", phase = "select", result = "selected", detail = safeRowToken(option?.id ?: row.id))
                onAction(
                    row.action ?: SettingsAction.WRITE_SETTING,
                    option?.id ?: row.actionTarget,
                    row.id,
                )
            }
            // 切换缩放档会同时改变导航裁剪和退出方向行，让菜单在独立窗口退场，避免反复采样变化中的页面。
            if (row.id == SettingsGeneralPage.ROW_BACK_ANIMATION) {
                WindowDropdownPreference(
                    items = items,
                    selectedIndex = selected,
                    title = row.title,
                    summary = row.subtitle,
                    enabled = row.enabled,
                    startAction = leading,
                    onSelectedIndexChange = select,
                )
                return
            }
            GlassDropdownPreference(
                backdrop = LocalQingyuPageBackdrop.current,
                items = items,
                selectedIndex = selected,
                title = row.title,
                summary = row.subtitle,
                enabled = row.enabled,
                startAction = leading,
                onSelectedIndexChange = select,
            )
        }

        // 单选项有两种形态，靠 `options` 的条数区分：
        // * 一条 = 本仓设置族的常规写法「一选项一行」（`SettingsAppearancePage` 那批），
        //   行本身就是那颗单选钮；
        // * 多条 = **一行里横排全部分段**（材质面板的「默认材质 / 首页顶栏玻璃 /
        //   卡片外观」三处，Dart 是 `_MaterialSegmented`，即官方 `TabRow` 的轮廓轨道 +
        //   连续滑动指示器）。上一版只读 `selectedOptionId`、不画 `options`，
        //   于是这三处在屏上是「一行单选、选项既看不见也点不到」。
        MiuixRowComponent.RADIO -> if (row.options.size > 1) {
            SegmentedRow(row = row, onAction = onAction)
        } else {
            // 行首色点（发布版 `HyperosChoiceTile(prefix: HyperosColorDot(...))`）：
            // 主题预设 11 档取 `options[0].seedHex`；已存主题没有 seedHex，取
            // `previewColors.first()`（发布版 `savedThemeSeedHex` 的兜底就是它，
            // `theme_manage_sheets.dart:320-325`）。
            val dotHex = row.options.firstOrNull()?.seedHex ?: row.previewColors.firstOrNull()
            RadioButtonPreference(
                title = row.title,
                selected = row.selectedOptionId != null,
                onClick = click ?: {},
                summary = row.subtitle,
                enabled = row.enabled,
                startAction = if (dotHex != null) {
                    { ColorDot(hex = dotHex) }
                } else {
                    null
                },
                endActions = {
                    // 行尾动作（发布版已存主题行的 `more_horiz` IconButton + tooltip，
                    // `theme_manage_sheets.dart:585-599`）：必须**真能点**。用官方
                    // `TextButton` 承载文案，target 走页内动作 id，宿主据此把
                    // 「点行 = 预览」和「点行尾 = 动作表」分成两条路。
                    row.trailingAction?.let { label ->
                        val kind = row.trailingActionKind
                        if (kind != null) {
                            val onMenuAnchor = LocalSettingsMenuAnchor.current
                            val menuBackdrop = LocalQingyuPageBackdrop.current
                            val menuAnchor = rememberGlassPopupAnchor()
                            val menuIcon: @Composable () -> Unit = {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.More.toImageVector(),
                                    contentDescription = null,
                                )
                            }
                            QingyuGlassIconButton(
                                modifier = Modifier.glassPopupAnchor(
                                    menuAnchor,
                                    cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                                ),
                                contentDescription = label,
                                icon = MiuixIcons.Symbol.More.toImageVector(),
                                content = { Box(Modifier.glassPopupAnchorContent(menuAnchor)) { menuIcon() } },
                                onClick = {
                                    onMenuAnchor(menuAnchor, menuBackdrop, menuIcon)
                                    onAction(kind, trailingTargetOf(row), row.id)
                                },
                            )
                        } else {
                            TrailingActionHint(label)
                        }
                    }
                },
                // 已存主题的四枚预览色点（发布版 `subtitle: ThemePreviewDots(previewColors)`）。
                // 官方行的 `summary` 只收文本，所以走同一个组件的 `bottomAction` —— 它就是
                // 标题/摘要下方那一行（`BasicComponent` 里 8dp 间隔后渲染），位置与摘要一致。
                bottomAction = if (row.previewColors.isNotEmpty()) {
                    { ThemePreviewDots(colors = row.previewColors) }
                } else {
                    null
                },
            )
        }

        MiuixRowComponent.CHECKBOX -> CheckboxPreference(
            title = row.title,
            checked = row.switchValue ?: false,
            onCheckedChange = {
                Trail.action("switch", phase = "request", result = if (it) "enable" else "disable", detail = safeRowToken(row.id))
                onAction(row.action ?: SettingsAction.WRITE_SETTING, row.actionTarget, row.id)
            },
            summary = row.subtitle,
            enabled = row.enabled,
        )

        MiuixRowComponent.COLOR_SWATCH -> ArrowPreference(
            title = row.title,
            titleColor = titleColors(row),
            onClick = click,
            enabled = row.enabled,
            endActions = { ColorSwatch(hex = row.value) },
        )
    }
    // 行尾附加按钮（已存主题的「更多操作」）在 RADIO 分支里由官方 TextButton 承载并
    // 真接点击；target 经 trailingTargetOf 换成页内动作 id，宿主据此与「点行=预览」分流。
}

/**
 * 上下两行的行（[SettingsRow.stacked]）：第一行 [SettingsRow.title] 用次要色小字，
 * 第二行 [SettingsRow.subtitle] 用正文字色——逐字对齐 Flutter 高级页的更新日志条目
 * （`settings_holiday.dart:750-781`：时刻 `listDetail` + tabular 数字，正文 `listDetail`
 * + `primaryText` 色）。
 *
 * 用官方 `BasicComponent` 的 content 槽承载，不自绘行容器；`enabled = false` 让它不响应点击
 * （原版日志条目本来就不可点）。tabular 数字（`tnum`）在 Dart 侧是
 * `FontFeature.tabularFigures()`，Compose 的同义写法是 `fontFeatureSettings = "tnum"`。
 *
 * 行内边距按 [SettingsRow.compact] 分两档（2026-11-10，Chief 批 B）：默认仍是官方
 * `BasicComponentDefaults.InsideMargin`（16dp 四边），紧凑档见 [CompactStackedInsideMargin]。
 */
@Composable
private fun StackedRow(row: SettingsRow) {
    if (row.compact) {
        // 紧凑档（评审 三-09）：**不走 `BasicComponent`**。
        // 官方 `BasicComponent` 内部写死 `.heightIn(min = 56.dp)`
        // （`miuix 0.9.5 官方 basic/Component.kt:161`），行高永远压不到发布版那条
        // 「一卡多条目」的节奏（更新日志一条约 36dp = 两行 14sp + 2dp 缝）。
        // 发布版这里本来就不是「一行 preference」，而是卡内一组 Text 列
        // （`settings_holiday.dart:736-767`），所以直接照它排：左右 16dp、上下 0，
        // 纵向节奏由卡层的 `spacedBy(6.dp)` + 卡内 12dp 承担。
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp),
        ) {
            Text(
                text = row.title,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.body2.copy(fontFeatureSettings = "tnum"),
            )
            if (!row.subtitle.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = row.subtitle!!,
                    color = MiuixTheme.colorScheme.onBackground,
                    style = MiuixTheme.textStyles.body2,
                )
            }
        }
        return
    }
    BasicComponent(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = BasicComponentDefaults.InsideMargin,
        enabled = row.enabled,
    ) {
        Text(
            text = row.title,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.body2.copy(fontFeatureSettings = "tnum"),
        )
        if (!row.subtitle.isNullOrEmpty()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = row.subtitle!!,
                color = MiuixTheme.colorScheme.onBackground,
                style = MiuixTheme.textStyles.body2,
            )
        }
    }
}

/**
 * 支持长按的行（[SettingsRow.longPressAction]）：外观与官方 `ArrowPreference` 一致
 * （标题 / 摘要 / 行首徽章 / 行尾文本 + 右箭头），但点击与长按都挂在我们自己的
 * `Modifier.combinedClickable` 上。
 *
 * 为什么要重画这一行：官方 `ArrowPreference` **没有长按回调**（0.9.4 `ArrowPreference.kt:49-62`
 * 的形参表里只有 `onClick`），而 Flutter 侧的自定义假期行有 `onLongPress`（`:568-570`）。
 * `BasicComponent` 只在 `onClick != null` 时才自己挂 `clickable`（`Component.kt:146-158`），
 * 所以这里传 `onClick = null`、由外层 `combinedClickable` 同时接管点击与长按——
 * 仍然是官方组件 + 官方指示（`LocalIndication`），没有自研控件。
 */
@Composable
private fun LongPressArrowRow(
    row: SettingsRow,
    icon: SettingsRowIcon?,
    click: (() -> Unit)?,
    onAction: (action: SettingsAction, target: String?, rowId: String) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val longPress = row.longPressAction ?: return
    BasicComponent(
        modifier = Modifier.combinedClickable(
            interactionSource = interaction,
            indication = LocalIndication.current,
            enabled = row.enabled,
            onLongClick = { onAction(longPress, row.longPressTarget, row.id) },
            onClick = { click?.invoke() },
        ),
        title = row.title,
        titleColor = titleColors(row),
        summary = row.subtitle,
        startAction = if (icon != null) {
            { SettingsLeadingBadge(icon) }
        } else {
            null
        },
        endActions = {
            // 与官方 ArrowPreference 同一套排布：行尾读数（有的话）在前、右箭头在后。
            val trailing = SettingsRowRenderTable.trailingText(row)
            if (!trailing.isNullOrEmpty()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .padding(end = 8.dp),
                ) {
                    TrailingText(trailing)
                }
            }
            ArrowEndAction(enabled = row.enabled)
        },
        enabled = row.enabled,
        interactionSource = interaction,
    )
}

/**
 * 行尾右箭头：逐字对齐官方 `ArrowPreference` 的 `ArrowPreferenceEndAction`
 * （`MiuixIcons.Symbol.Next` + `SymbolWeights.Light`、布局盒 10×16dp + 无界绘制 12×32dp、
 * `onSurfaceVariantActions` / 禁用 `disabledOnSecondaryVariant`）。
 * 此前用 `ChevronForward` 硬塞进 10×16dp 会明显偏小。
 */
@Composable
private fun RowScope.ArrowEndAction(enabled: Boolean) {
    val tint = if (enabled) {
        MiuixTheme.colorScheme.onSurfaceVariantActions
    } else {
        MiuixTheme.colorScheme.disabledOnSecondaryVariant
    }
    val tintFilter = remember(tint) { ColorFilter.tint(tint) }
    val flipModifier = if (LocalLayoutDirection.current == LayoutDirection.Rtl) {
        Modifier.graphicsLayer { scaleX = -1f }
    } else {
        Modifier
    }
    Image(
        modifier = Modifier
            .size(width = 10.dp, height = 16.dp)
            .align(Alignment.CenterVertically)
            .wrapContentSize(unbounded = true)
            .size(width = 12.dp, height = 32.dp)
            .then(flipModifier),
        painter = rememberSymbolPainter(MiuixIcons.Symbol.Next, weight = SymbolWeights.Light),
        contentDescription = null,
        colorFilter = tintFilter,
    )
}

/** 学期摘要和右侧入口共用整卡点击区域。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SummaryCardRow(
    row: SettingsRow,
    onAction: (action: SettingsAction, target: String?, rowId: String) -> Unit,
) {
    val click: (() -> Unit)? = row.action?.let { action ->
        {
            Trail.action("setting", phase = "click", result = action.name.lowercase())
            onAction(action, row.actionTarget, row.id)
        }
    }
    QingyuCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = QingyuShapes.ROW_PADDING_HORIZONTAL.dp),
        cornerRadius = QingyuShapes.SETTINGS_GROUP_RADIUS.dp,
        // 内边距从卡片挪进内容（2026-11-10 按压热区修复）：miuix `Card` 的 clickable 节点挂在
        // `insideMargin` **外面**，测的就是整卡热区；而把 16dp 留在 `insideMargin`、点击挂在里层
        // `Row` 上时，热区只剩「卡片减去四周 16dp」的中间小长方形（用户真机实报：按压只亮中间一块）。
        insideMargin = PaddingValues(0.dp),
        // 整卡可点（发布版 `HyperosSummaryCard` → `HyperosPressableRow` 铺满整行）。
        onClick = click,
        // 只要水洗、不要 Sink 缩放：发布版的按压是 25ms 延迟的整面 alpha 水洗，没有下沉缩放。
        pressFeedbackType = PressFeedbackType.None,
    ) {
        val compact = LocalConfiguration.current.screenWidthDp < 370
        val progress = row.semesterProgress
        val colors = MiuixTheme.colorScheme
        val styles = MiuixTheme.textStyles
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 84.dp)
                .then(if (compact) Modifier.padding(12.dp) else Modifier.padding(16.dp)),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 9.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (row.leadingAppIcon) {
                Image(
                    painter = painterResource(id = R.mipmap.ic_launcher_background),
                    contentDescription = null,
                    modifier = Modifier.size(46.dp).clip(RoundedCornerShape(13.dp)),
                    contentScale = ContentScale.Crop,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = progress?.let { TimetableStrings.formatWeekLabel(it.week) } ?: row.title,
                        modifier = Modifier.alignByBaseline(),
                        style = styles.title3.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                        color = colors.onBackground,
                    )
                    if (progress != null) {
                        Text(
                            text = TimetableStrings.availableWeeks(progress.total),
                            modifier = Modifier.alignByBaseline(),
                            style = styles.footnote1,
                            color = colors.onSurfaceVariantSummary,
                        )
                    }
                }
                row.subtitle?.let { subtitle ->
                    Text(text = subtitle, style = styles.footnote1, color = colors.onSurfaceVariantSummary)
                }
                if (progress != null) {
                    Spacer(Modifier.height(6.dp))
                    val teal = Color(QingyuIconColors.TEAL)
                    Row(
                        modifier = Modifier.widthIn(max = 164.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        for (week in 1..progress.total) {
                            val color = when {
                                week < progress.week -> teal.copy(alpha = 0.42f)
                                week == progress.week -> teal
                                else -> colors.onSurfaceVariantSummary.copy(alpha = 0.18f)
                            }
                            QingyuCard(
                                modifier = Modifier.weight(1f).height(4.dp),
                                cornerRadius = 2.dp,
                                colors = CardDefaults.defaultColors(color = color),
                            ) {}
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val settings = SettingsStringsExt2.settingsSemesterScreenTitle
                val label = if (row.titleKey == settings.key) SettingsStringsExt2.semesterSetup else settings
                Row(modifier = Modifier.padding(end = 8.dp)) {
                    TrailingText(label.text)
                }
                ArrowEndAction(enabled = row.enabled)
            }
        }
    }
}

/**
 * 行首彩色图标徽章（Flutter `HyperosIconBadge` 的对应物）：26dp 圆角方块 + 14dp 白色图标。
 *
 * 尺寸/圆角逐字对齐 `hyperos_tokens.dart:63-65`（`iconBadgeSize=26`、`iconGlyphSize=14`、
 * `iconBadgeRadius=26*7/26=7`）——设置页每一行前面的彩色小方块就是它。
 * 官方 preference 族的 `startAction` 插槽正好承载这一块；颜色由模型给（`tintHex`），
 * 缺省退回主题主色。图标名走 [miuixIconByName] 映射，未知名退回 Info。
 */
@Composable
private fun SettingsLeadingBadge(icon: SettingsRowIcon) {
    SettingsIconBadge(glyph = miuixIconByName(icon.name), tintHex = icon.tintHex)
}

/**
 * [SettingsLeadingBadge] 的矢量直入版：图标已经是 [ImageVector]、不经名字映射时用这个。
 *
 * 2026-11-02 开放给 `DockMenuEditors`（玻璃坞 / 八宫格编辑器的候选行）：那两页的行
 * 不走 [SettingsRow] 模型（宿主页自己建行），但 Dart 侧候选行与设置导航行是**同一个**
 * `HyperosListTile`（`settings_glass_dock_editor.dart:139-144`），行首徽章必须是同一块
 * ——尺寸、圆角、图标本色分毫不能差，各抄一份迟早分叉（`SectionLabel` 放宽的同一理由）。
 * `tintHex = null` 时退主题主色：候选行在 Dart 传的是固定 accent（`HyperosIconColors.blue`），
 * 本仓行内徽章统一跟主题主色走（预览卡 / 已启用行同款），与设置族「模型不给色就退主色」
 * 是同一条规则。
 */
@Composable
internal fun SettingsIconBadge(glyph: ImageVector, tintHex: String?) {
    val tint = parseHexColor(tintHex) ?: MiuixTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(tint),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = glyph,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(14.dp),
        )
    }
}

/**
 * 模型里的图标名 → miuix 官方图标。
 *
 * 名字与 Flutter 侧 `MiuixIcons.extended.byName('layers')` 的字符串**逐字一致**
 * （见 `timetable_settings_screen.dart` 各行 `settingsIconBadge(...)`）。
 * 认不出的名字退回 Info；新增图标时**两边一起加**，并有守卫测试扫源码防漏。
 */
private fun miuixIconByName(name: String): ImageVector = when (name) {
    "pin" -> MiuixIcons.Symbol.Pin.toImageVector()
    "location" -> MiuixIcons.Symbol.Location.toImageVector()
    "refresh" -> MiuixIcons.Symbol.Refresh.toImageVector()
    "layers" -> MiuixIcons.Symbol.Layers.toImageVector()
    "timer" -> MiuixIcons.Symbol.Timer.toImageVector()
    "favorites" -> MiuixIcons.Symbol.Favorites.toImageVector()
    "favoritesFill" -> MiuixIcons.Symbol.FavoritesFill.toImageVector()
    "gridView" -> MiuixIcons.Symbol.GridView.toImageVector()
    "months" -> MiuixIcons.Symbol.Months.toImageVector()
    "weeks" -> MiuixIcons.Symbol.Weeks.toImageVector()
    "cloudFill" -> MiuixIcons.Symbol.CloudFill.toImageVector()
    "alarm" -> MiuixIcons.Symbol.Alarm.toImageVector()
    "home" -> MiuixIcons.Symbol.HomeFill.toImageVector()
    "theme" -> MiuixIcons.Symbol.Theme.toImageVector()
    "sidebar" -> MiuixIcons.Symbol.Sidebar.toImageVector()
    "tune" -> MiuixIcons.Symbol.Tune.toImageVector()
    "convertFile" -> MiuixIcons.Symbol.ConvertFile.toImageVector()
    "backup" -> MiuixIcons.Symbol.Backup.toImageVector()
    "link" -> MiuixIcons.Symbol.Link.toImageVector()
    "notes" -> MiuixIcons.Symbol.Notes.toImageVector()
    "report" -> MiuixIcons.Symbol.Report.toImageVector()
    "info" -> MiuixIcons.Symbol.Info.toImageVector()
    "background" -> MiuixIcons.Symbol.Background.toImageVector()
    "stopwatch" -> MiuixIcons.Symbol.Stopwatch.toImageVector()
    "listView" -> MiuixIcons.Symbol.ListView.toImageVector()
    // 「HyperOS 组件展示」入口行（开发者选项，调试构建可见）：与坞图标表
    // `GlassDockIconVectors.kt:184` 的 `"all" to MiuixIcons.Symbol.All.toImageVector()` 同源，别用别的字形。
    "all" -> MiuixIcons.Symbol.All.toImageVector()
    "show" -> MiuixIcons.Symbol.Show.toImageVector()
    else -> MiuixIcons.Symbol.Info.toImageVector()
}

private fun parseHexColor(hex: String?): Color? {
    val raw = hex?.trim()?.removePrefix("#") ?: return null
    if (raw.length != 6) return null
    val value = raw.toLongOrNull(16) ?: return null
    // 动态十六进制色（来自用户课程色），不是写死的设计色；用 RGB 分量构造，
    // 语义等价（不透明），同时避开样式守卫对 `Color(0x…)` 固定色的拦截。
    return Color(
        red = ((value shr 16) and 0xFF).toFloat() / 255f,
        green = ((value shr 8) and 0xFF).toFloat() / 255f,
        blue = (value and 0xFF).toFloat() / 255f,
        alpha = 1f,
    )
}

/**
 * 滑杆行。
 *
 * 2026-10-27 起用**官方** `preference.SliderPreference`（0.9.4 才有这个组件）。
 * 在此之前这里是「`basic.BasicComponent` + `basic.Slider` 包一层」的手写实现
 * ——那是 0.8.8 时代没有官方滑杆行的临时方案，现在官方有了就不该再自绘
 * （规格 Failure mode 6：官方已有组件直接 import，不许重复造轮子）。
 *
 * 2026-11-02：官方 `Slider` 不认「点轨道」（纯点不越过 touch slop，`draggable`
 * 不启动），换成 [QingyuSliderPreference] —— 它是官方行的逐字副本，只把内层
 * `Slider` 换成 [com.mutx163.qingyu.components.QingyuSlider]（补点击跳转）。
 *
 * `steps` 口径差异照旧：模型层 [SettingsSliderSpec.divisions] 是「区间数」，
 * 而官方 `steps`（Material 口径）是「端点之间的档数」→ 差 1。
 */
@Composable
private fun SliderRow(
    row: SettingsRow,
    onAction: (action: SettingsAction, target: String?, rowId: String) -> Unit,
) {
    val spec = row.slider ?: return
    val value = row.sliderValue ?: spec.defaultValue
    // 「点开数值输入框」：Dart `HyperosSliderTile.tapToEdit` 默认 true（:491-660），
    // 点行或数值 → `showHyperosSliderValueDialog`（:339-395）→ 确认后 `onChanged`。
    // 只有模型给了 `dialogHelper` 的行才开这个入口：没给的（全站其它滑杆）保持
    // `onClick = null`，该组件因此既不画行尾箭头、点行也没反应——与改动前完全一致。
    var editing by remember(row.id) { mutableStateOf(false) }
    // 一次改动的**终点**（松手 / 点轨道 / 数值确认）单独报一次：模型层分不出「拖动中」
    // 与「松手」，而宿主对两者的处理必须不同（拖动中不广播全局换肤）。见
    // [LocalSettingsSliderEditFinished] 的 KDoc。
    val onEditFinished = LocalSettingsSliderEditFinished.current
    QingyuSliderPreference(
        value = value.toFloat(),
        onValueChange = { changed ->
            onAction(
                SettingsAction.WRITE_SETTING,
                changed.toString(),
                row.id,
            )
        },
        // miuix `Slider` 的两条收尾都落到这里：`draggable` 的 `onDragStopped`，以及
        // `QingyuSlider` 补的「点轨道跳值」在抬手时补的那一次。
        onValueChangeFinished = { onEditFinished(row.id) },
        title = row.title,
        summary = row.subtitle,
        valueText = row.value,
        enabled = row.enabled,
        // `onClick != null` 时官方组件会在行尾补一个箭头（`SliderPreference.kt:112`
        // `val showArrow = onClick != null`），观感等同 Dart 的 `HyperosChevron`。
        onClick = spec.dialogHelper?.let { { editing = true } },
        valueRange = spec.min.toFloat()..spec.max.toFloat(),
        steps = (spec.divisions - 1).coerceAtLeast(0),
        // 建议点位原样交给官方组件（它自己画刻点并按 `magnetThreshold` 吸附）：
        // 材质面板那几根旋钮在 Dart 侧就是靠这个把「预设档」变得好停
        // （`settings_appearance_editor.dart:1441-1444` / :1492-1495 等）。
        showKeyPoints = spec.showKeyPoints && !spec.keyPoints.isNullOrEmpty(),
        keyPoints = spec.keyPoints?.map { it.toFloat() },
    )
    val helper = spec.dialogHelper
    if (helper != null) {
        // 弹窗常驻组合：关闭只把 `editing` 置 false，`show` 驱动官方退场动画
        //（条件挂载会让 OverlayDialog 整棵离开组合、动画一次都不播）。
        SliderValueDialog(
            show = editing,
            title = row.title,
            helper = helper,
            initialValue = value,
            min = spec.min,
            max = spec.max,
            divisions = spec.divisions,
            onDismiss = { editing = false },
            onConfirm = { changed ->
                editing = false
                // 与拖动滑杆**同一条**写入口：同一个值串格式、同一个 rowId。
                onAction(SettingsAction.WRITE_SETTING, changed.toString(), row.id)
                // 弹窗确认也是一次「改完」：宿主据此把压着的全局换肤补上（否则字号改了、
                // 整页字号要等离开页面才生效）。
                onEditFinished(row.id)
            },
        )
    }
}

/**
 * 滑杆的数值输入弹框（Dart `showHyperosSliderValueDialog` →
 * `_HyperosSliderValueSheetBody`，`lib/ui/hyperos/hyperos_controls.dart:339-470`）。
 *
 * 与 Dart 的形态差异（有意，且都只为「不新造界面方言」）：
 * - Dart 是 `HyperosSheetFrame(chrome: floating)` 的浮动面板；这里用官方 [OverlayDialog]——
 *   miuix 0.9.4 的 sheet 家族要走 `show` + 自定义 chrome，为一个数字输入框拉一套
 *   面板容器得不偿失，且设置页其它弹框（`SettingsHost` 的说明框）也都用 OverlayDialog；
 * - Dart `autofocus: true`（进来即弹键盘）；这里不抢焦点：Compose 侧自动弹键盘会让
 *   系统返回手势先收键盘、用户得点两次才关得掉弹框，收益不如代价。
 *
 * 校验口径与 Dart 一致：解析不出数字就停在原地并显示提示语（Dart `_errorText`），
 * 能解析则按 [SettingsSliderValueLogic.normalize] 吸附档位 + 夹到区间。
 */
@Composable
private fun SliderValueDialog(
    show: Boolean,
    title: String,
    helper: String,
    initialValue: Double,
    min: Double,
    max: Double,
    divisions: Int,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit,
) {
    val textState = remember {
        TextFieldState(SettingsSliderValueLogic.inputText(initialValue, min, max, divisions))
    }
    var invalid by remember { mutableStateOf(false) }
    LaunchedEffect(textState) {
        snapshotFlow { textState.text.toString() }.drop(1).collect { invalid = false }
    }
    // 弹窗常驻组合（关闭不摘组件，官方退场动画才播得出来）：每次重新打开
    // 都按当前值重置输入——`remember` 的初值只在首次组合时算一次，靠这里补。
    LaunchedEffect(show) {
        if (show) {
            textState.setTextAndPlaceCursorAtEnd(SettingsSliderValueLogic.inputText(initialValue, min, max, divisions))
            invalid = false
        }
    }
    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        show = show,
        title = title,
        onDismissRequest = onDismiss,
        // 内容自留 8dp（与镜像地址弹框同一口径）；框架侧也 8 ⇒ 单边 16，不是默认 24 + 8。
        insideMargin = DpSize(8.dp, 16.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlassTextField(
                lineLimits = TextFieldLineLimits.SingleLine,
                state = textState,
                modifier = Modifier.fillMaxWidth(),
                // Dart `TextInputType.numberWithOptions(decimal: true)`：小数键盘。
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            Text(
                // Dart 解析失败时把 `helper` 塞进 `_errorText`，文案不变、只是变红。
                text = helper,
                style = MiuixTheme.textStyles.footnote1,
                color = if (invalid) {
                    MiuixTheme.colorScheme.error
                } else {
                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 官方配方（CHEATSHEET §4.16）：取消走文字按钮，确认才是主色实心；
                // 原来两颗都是灰实心，主次读不出来。
                TextButton(
                    modifier = Modifier.weight(1f),
                    text = SettingsStringsExt4.cancelAction.text,
                    onClick = onDismiss,
                )
                Button(
                    onClick = {
                        val parsed = textState.text.toString().trim().toDoubleOrNull()
                        if (parsed == null) {
                            invalid = true
                        } else {
                            val changed = SettingsSliderValueLogic.normalize(parsed, min, max, divisions)
                            // Dart：`if (result == null || result == value) return;`
                            // ——输入等于当前值就只关框，不产生一次无意义的写盘。
                            if (changed == initialValue) onDismiss() else onConfirm(changed)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(text = SettingsStrings.confirmAction.text)
                }
            }
        }
    }
}

/**
 * 「一行里横排全部分段」的单选行。
 *
 * ## 它对应 Dart 的哪个控件
 *
 * `_MaterialSegmented`（`settings_appearance_editor.dart:2358-2398`）—— 薄适配层，真正
 * 的控件是全 App 共用的 `HyperosTabRow`，内部即官方 `MiuixTabRowWithContour`
 * （超椭圆轨道 + 一整块连续滑动的指示器 + 选中态自动加粗 + 每格自带
 * 「第几个 / 共几个、是否选中」的读屏语义）。Compose 侧因此直接用它，
 * **不要再手搓灰轨道 + 全圆胶囊**：那一版 2026-09-26 已被否掉（圆角塌成胶囊撞上
 * 本项目的圆角规矩），而且会造出全项目第二个分段方言。
 *
 * ## 为什么要把 min/max 宽度改成 0 / ∞
 *
 * 上游默认按 62~84dp 定宽从左排，格数少时右边空一大块（`calculateTabWidth` 把
 * 理想宽度夹到这个区间）。Dart 的适配层把这一条改掉了（「默认铺满整行」），
 * 这里用同一手法：夹取区间放到两端，于是 `idealWidth = 可用宽 / 格数` 原样生效。
 *
 * ## 为什么这一行不画 `row.title`
 *
 * 材质面板三处（默认材质 / 首页顶栏玻璃 / 卡片外观）在 Dart 里都是
 * 「`HyperosSectionLabel` 分组标题 + 分段」，分段自身没有标题；模型里的
 * `row.title` 只是给文案对照测试用的元数据，画出来会和分组标题重复一遍。
 */
@Composable
private fun SegmentedRow(
    row: SettingsRow,
    onAction: (action: SettingsAction, target: String?, rowId: String) -> Unit,
) {
    val selectedIndex = row.options.indexOfFirst { it.id == row.selectedOptionId }
        .coerceAtLeast(0)
    TabRowWithContour(
        tabs = row.options.map { it.label },
        selectedTabIndex = selectedIndex,
        onTabSelected = { index ->
            val option = row.options.getOrNull(index)
            if (option != null) {
                onAction(row.action ?: SettingsAction.WRITE_SETTING, option.id, row.id)
            }
        },
        minWidth = 0.dp,
        maxWidth = Dp.Infinity,
        // 与行内其它控件同一条左缘轴线（官方 preference 的 `insideMargin` 是 16）。
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** 行尾读数（`HyperosSliderTile.valueLabel` / `HyperosNavTile.details` 同一槽位）。 */
@Composable
private fun RowScope.TrailingText(text: String?) {    if (text.isNullOrEmpty()) return
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
        style = MiuixTheme.textStyles.body2,
    )
}

@Composable
private fun RowScope.TrailingActionHint(text: String) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        style = MiuixTheme.textStyles.footnote1,
    )
}

/**
 * 行尾动作的 target：`SHEET` 专指「已存主题的更多操作」。
 *
 * 该行的行点击也是 `SHEET`（发布版点行进预览弹层），所以行尾这次必须带一个
 * 能区分的页内 target（[SettingsActionDispatcher.SAVED_THEME_ACTIONS_TARGET]），
 * 否则宿主会把两次点击都当成同一个动作。其余动作（编辑器里的 `DIALOG` /
 * `WRITE_SETTING`）沿用行自己的 `actionTarget`。
 */
private fun trailingTargetOf(row: SettingsRow): String? =
    if (row.trailingActionKind == SettingsAction.SHEET) {
        SettingsActionDispatcher.SAVED_THEME_ACTIONS_TARGET
    } else {
        row.actionTarget
    }

/** 行尾色块（`timetable_text_color_settings.dart:320-334`：36dp、圆角 10、1px 描边）。 */
@Composable
private fun RowScope.ColorSwatch(hex: String?) {
    val argb = SettingsRowRenderTable.colorFromHex(hex)
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(argb))
            .border(
                width = 1.dp,
                color = MiuixTheme.colorScheme.outline,
                shape = RoundedCornerShape(10.dp),
            ),
    )
}

/** 行首色点（`ui/hyperos/widgets/indicators.dart:8-26` 的 `HyperosColorDot`：16dp 实心圆、无描边）。 */
@Composable
private fun ColorDot(hex: String) {
    Box(
        modifier = Modifier
            .size(16.dp)
            .clip(CircleShape)
            .background(Color(SettingsRowRenderTable.colorFromHex(hex))),
    )
}

/**
 * 已存主题的预览色点（`widgets/theme_manage_sheets.dart:238-260` 的 `ThemePreviewDots`）：
 * 最多 4 枚、14dp 圆点、间距 4dp、0.5dp 描边（描边色取 `ThemeColorDot` 同款的界面边框色）。
 */
@Composable
private fun ThemePreviewDots(colors: List<String>) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        colors.take(4).forEach { hex ->
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(Color(SettingsRowRenderTable.colorFromHex(hex)))
                    .border(0.5.dp, MiuixTheme.colorScheme.outline, CircleShape),
            )
        }
    }
}

/** 危险操作行的标题色：官方没有 destructive 槽，取 theme/ 桥的固定 token。 */
@Composable
private fun titleColors(row: SettingsRow, currentDetail: Boolean = false): top.yukonga.miuix.kmp.basic.BasicComponentColors {
    if (!row.destructive) return BasicComponentDefaults.titleColor(
        if (currentDetail) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onBackground,
        MiuixTheme.colorScheme.disabledOnSurface,
    )
    val destructive = Color(QingyuFixedTokens.DESTRUCTIVE)
    return BasicComponentDefaults.titleColor(destructive, destructive.copy(alpha = 0.45f))
}

@Composable
private fun SettingsInlineView(
    node: SettingsInline,
    onAction: (action: SettingsAction, target: String?, rowId: String) -> Unit,
    inlineSlots: Map<String, @Composable () -> Unit>,
) {
    when (node.kind) {
        InlineKind.PREVIEW_CARD -> PreviewCard(node = node, injected = inlineSlots[node.id])
        InlineKind.FONT_PREVIEW -> FontPreview(node = node)
        InlineKind.COLOR_CHIP_GROUP -> ColorChipGroup(node = node, onAction = onAction)
        InlineKind.CONTROL_CARD -> ControlCard(node = node, onAction = onAction)
        // 桌面小组件「效果预览」：十张真实卡片位图的横向轮播
        // （`settings_home_widget.dart:405-499`）。它与 PREVIEW_CARD 完全不是一套管线，
        // 所以单独一个 kind、单独一个组件。
        InlineKind.WIDGET_PREVIEW -> WidgetPreviewSection(node = node)
    }
}

/** 主题/字体微缩预览（`settings_appearance.dart:116-193`）。 */
@Composable
private fun PreviewCard(
    node: SettingsInline,
    /**
     * 宿主注入的真组件内容（`inlineSlots[node.id]`）。非 null 时**整块替换**样张色块：
     * 卡片外壳（圆角 / 内缩 / 内边距）仍由本函数给，宿主只负责卡片里面那部分。
     */
    injected: (@Composable () -> Unit)? = null,
) {
    val colors = MiuixTheme.colorScheme
    QingyuCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = QingyuShapes.ROW_PADDING_HORIZONTAL.dp),
        cornerRadius = QingyuShapes.CARD_CORNER.dp,
        insideMargin = PaddingValues(QingyuShapes.SHEET_INSET.dp),
    ) {
        // 预览标题为空时不要留一行空 headline + 12dp 空白（首页标题预览就是这种：
        // `titleStylePreview` 不给 label）。那会表现成卡片顶部一大块空白。
        // 判空走模型层 `controlCardTitle`：与 `ControlCard` 同一个结论，别两处各写一套。
        controlCardTitle(node.label)?.let { title ->
            Text(
                text = title,
                color = colors.onBackground,
                style = MiuixTheme.textStyles.headline1
                    .shiftWeight(QingyuWeightDelta.MEDIUM),
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
        // 样张数量按 texts 决定：只有 1~2 条（首页标题 classic / brand）时画**一整张**。
        // 旧写法恒画两张半宽：第二张取 texts[2]，首页标题页永远没有，于是右半边白底白字，
        // 屏上看起来就是「一张半宽蓝块 + 一大片空白」。
        if (injected != null) {
            // 宿主注入型预览（首页导航页的「首页标题」→ `HomeTitlePreviewCard`）：
            // 真壁纸 + 真玻璃带 + 真标题行，**不再画样张色块**（那是"看不出真实效果"的旧形态）。
            injected()
        } else if (node.texts.isEmpty()) {
            // 模型没给样张、宿主也没注入 ⇒ 不画空块（旧注释写的「外观编辑页真首页烤图」已迁走：
            // 那一页的预览走 `AppearanceEditorPreviewStage`，根本不进这个渲染器）。
        } else if (node.texts.size >= 3) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PreviewTile(
                    modifier = Modifier.weight(1f),
                    container = colors.primary,
                    contentColor = colors.onPrimary,
                    label = node.texts.getOrNull(0)?.text.orEmpty(),
                    sublabel = node.texts.getOrNull(1)?.text.orEmpty(),
                )
                PreviewTile(
                    modifier = Modifier.weight(1f),
                    container = colors.surfaceContainer,
                    // 第二块是「卡片色 + 正文色」的样张（Dart 用默认 listDetail 字色）。
                    // 以前两块的文字都取 `onPrimary`，亮色下第二块是白底白字、整块看不见。
                    contentColor = colors.onSurfaceContainer,
                    label = node.texts.getOrNull(2)?.text.orEmpty(),
                    sublabel = null,
                )
            }
        } else {
            PreviewTile(
                modifier = Modifier.fillMaxWidth(),
                container = colors.primary,
                contentColor = colors.onPrimary,
                label = node.texts.getOrNull(0)?.text.orEmpty(),
                sublabel = node.texts.getOrNull(1)?.text.orEmpty(),
            )
        }
    }
}

@Composable
private fun PreviewTile(
    modifier: Modifier,
    container: Color,
    contentColor: Color,
    label: String,
    sublabel: String?,
) {
    Column(
        modifier = modifier
            .height(72.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(container)
            .padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            color = contentColor,
            style = MiuixTheme.textStyles.body2,
        )
        if (!sublabel.isNullOrEmpty()) {
            Text(
                text = sublabel,
                color = contentColor.copy(alpha = 0.7f),
                style = MiuixTheme.textStyles.footnote1,
            )
        }
    }
}

/**
 * 字阶里的 `TextUnit` 按倍率缩放；`Unspecified` 原样返回。
 *
 * `TextUnit` 的 `times` 内部会 `checkArithmetic`，对 `Unspecified` 直接抛异常，所以先判再用
 * （行高 / 字距在官方字阶里可能是未指定，字号则可能是 Em —— 三种都要能安全过一遍）。
 */
private fun TextUnit.scaledOrSame(scale: Float): TextUnit =
    if (this == TextUnit.Unspecified) this else this * scale

/** 字号 / 字重实时预览（`settings_appearance.dart:297-318`）。 */
@Composable
private fun FontPreview(node: SettingsInline) {
    val colors = MiuixTheme.colorScheme
    // 样例句按**当前草稿字号**就地缩放（发布版同一处：`fontSize: 16 * _draft.appTextScale`）：
    // 拖字号滑杆时这句话当场变大 / 变小，而整页的全局字号只在松手后换——拖动中换
    // `LocalDensity` 会把滑杆自己的拖动会话打断（见 [LocalSettingsSliderEditFinished]）。
    // 只在官方字阶已有的值上乘倍率，不写死字号（R4）；未指定（`Unspecified`）的字段原样保留
    //——`TextUnit` 的算术在 `Unspecified` 上会抛，必须先判。
    val baseStyle = MiuixTheme.textStyles.body1
    val scale = node.textScaleFactor.toFloat()
    val scaledStyle = if (scale == 1f) {
        baseStyle
    } else {
        baseStyle.copy(
            fontSize = baseStyle.fontSize.scaledOrSame(scale),
            lineHeight = baseStyle.lineHeight.scaledOrSame(scale),
            letterSpacing = baseStyle.letterSpacing.scaledOrSame(scale),
        )
    }
    // 字重同理按**草稿档位**跟手（发布版 `fontWeight: FontWeight(_draft.appFontWeight)`）：
    // 用 [shiftWeight] 的**相对增量**（草稿字重 − 当前已生效字重），不写死 `fontWeight`
    // ——规则 R7 要求走它，且它的平移语义与全局字阶一致（不会把设计层级压平）。
    val appliedWeight = baseStyle.fontWeight?.weight ?: QingyuTypography.WEIGHT_DEFAULT
    val weightDelta = node.textWeight?.let { it - appliedWeight } ?: 0
    val sampleStyle = scaledStyle.shiftWeight(weightDelta)
    QingyuCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = QingyuShapes.ROW_PADDING_HORIZONTAL.dp,
                end = QingyuShapes.ROW_PADDING_HORIZONTAL.dp,
                top = 8.dp,
                bottom = 12.dp,
            ),
        cornerRadius = 12.dp,
        insideMargin = PaddingValues(12.dp),
    ) {
        Text(
            text = node.texts.firstOrNull()?.text.orEmpty(),
            color = colors.onBackground,
            style = sampleStyle,
        )
    }
}

/**
 * 统一课卡色的八色板（`settings_course_card.dart:286-299`）。
 *
 * 2026-10-28（task-15）：色块以前**没有 `clickable`**，点了没反应——用户说的「按钮点击都
 * 没有反应」有一处就是它。现在每个色块走的是与其它行**同一条** `onAction` 通路：
 * `WRITE_SETTING` + `target = 该色值` + `rowId = ROW_CARD_COLOR_CHIPS`；
 * 「点这个色值意味着什么」的判据仍在分派器里，渲染层只负责转达。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorChipGroup(
    node: SettingsInline,
    onAction: (action: SettingsAction, target: String?, rowId: String) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    QingyuCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = QingyuShapes.ROW_PADDING_HORIZONTAL.dp,
                end = QingyuShapes.ROW_PADDING_HORIZONTAL.dp,
                top = 8.dp,
                bottom = 20.dp,
            ),
        cornerRadius = QingyuShapes.CARD_CORNER.dp,
        insideMargin = PaddingValues(12.dp),
    ) {
        // 2026-11-10（评审·颜色统一配方 v2）：色板由固定 `Row` 改 `FlowRow` 自动换行。
        // 原来横排、不换行，八色板再长一格就横向溢出（真 bug：卡片被裁、末尾颜色点不到）。
        // KDoc 口径：最终形态要迁共享件 `components/QingyuColorChips`（美化十二建），
        // 这里先把溢出修掉；组件落地后这一块整体换调用，不再自绘。
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            node.colors.forEach { hex ->
                val selected = hex.equals(node.selectedColor, ignoreCase = true)
                val argb = SettingsRowRenderTable.colorFromHex(hex)
                Box(
                    modifier = Modifier
                        .size(QingyuShapes.ICON_BADGE_SIZE.dp)
                        .clip(RoundedCornerShape(QingyuShapes.ICON_BADGE_RADIUS.dp))
                        .background(Color(argb))
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) colors.primary else colors.outline,
                            shape = RoundedCornerShape(QingyuShapes.ICON_BADGE_RADIUS.dp),
                        )
                        .clickable {
                            // 2026-11-01 F25：回传**这一组**的 rowId（`node.id`），不再写死课卡色。
                            // 写死会让课表页背景色板也写成「课卡统一色」——宿主里还留着一层
                            // 从 ROW_CARD_COLOR_CHIPS 到 ROW_TP_BG_CHIPS 的翻译兜底，但那是补丁。
                            onAction(
                                SettingsAction.WRITE_SETTING,
                                hex,
                                node.id,
                            )
                        },
                )
            }
        }
    }
}

/**
 * 控制卡头（`HyperosControlCard`）：标题 + 取值 + 可选按钮。
 *
 * 2026-10-28（task-15）：按钮以前是 `onClick = { }`（空实现），点不动。
 * 现在按 Dart `settings_appearance.dart:471-504` 的主题管理段接上：
 * - 「重置为预设」（ARB 键 `themeResetToPreset`）→ `WRITE_SETTING` +
 *   `rowId = ROW_THEME_CURRENT_RESET`，分派器把 `themeCheckpointConfig` 写回去；
 * - 「保存当前主题」（`themeSaveCurrent`）→ `DIALOG` + `rowId = ROW_THEME_CURRENT_SAVE`，
 *   对话框本体属宿主/页面层。
 *
 * 这里只做「按钮 → 动作」的翻译，**判据一律在分派器里**；认不出的键不给点击
 * （宁可点不动，也不要在渲染层猜一个语义）。
 */
@Composable
private fun ControlCard(
    node: SettingsInline,
    onAction: (action: SettingsAction, target: String?, rowId: String) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    QingyuCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = QingyuShapes.ROW_PADDING_HORIZONTAL.dp),
        cornerRadius = QingyuShapes.SETTINGS_GROUP_RADIUS.dp,
        insideMargin = PaddingValues(QingyuShapes.SHEET_INSET.dp),
    ) {
        // label 为空时**不画标题**（2026-11-10，Chief 批 A）：发布版有些控制卡里只有一颗整宽
        // 按钮，卡本身没有标题（假期「添加假期」`:562-578`、节假日高级页「检查更新」`:777-798`）。
        // 传空串仍会占一行 headline1 的高度，屏上就是卡片顶部一条莫名其妙的空白带。
        // 判空口径收在模型层 `controlCardTitle`（纯函数、JVM 单测钉住），这里只消费结果：
        // 两处读同一个结论，将来不会一边判空、一边漏判。
        controlCardTitle(node.label)?.let { title ->
            Text(
                text = title,
                color = colors.onBackground,
                style = MiuixTheme.textStyles.headline1
                    .shiftWeight(QingyuWeightDelta.MEDIUM),
            )
        }
        node.value?.let { value ->
            Text(
                text = value,
                modifier = Modifier.padding(top = 4.dp),
                color = colors.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.body2,
            )
        }
        if (node.texts.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // 无标题卡（headerless）不额外加这一段：发布版 `headerlessBodyPadding` 顶部就是
                    // 卡片自身内边距 16dp（`hyperos_controls.dart` 的 `defaultHorizontalPadding`），
                    // 旧写法再加 12dp ⇒ 卡顶到按钮之间 28dp，比发布版松一档（评审 三-10）。
                    .padding(top = if (controlCardTitle(node.label) == null) 0.dp else 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                node.texts.forEach { action ->
                    val wiring = controlCardWiring(action.key)
                    Button(
                        onClick = {
                            // busy 期间吞掉点击：Dart 的 `onPressed: _refreshing ? null : …`（`:807`）。
                            if (wiring != null && !node.busy) {
                                onAction(wiring.first, null, wiring.second)
                            }
                        },
                        enabled = !node.busy,
                        // 宽度对齐 Dart 原版：单按钮的控制卡（假期「添加假期」/「检查更新」、
                        // 小组件页「去授权」）原版都是 `expand: true` 整宽
                        // （settings_holiday.dart:576-592 / settings_home_widget.dart:1053-1061）；
                        // 双按钮卡（主题卡 settings_appearance.dart:478-501 是 Wrap 并排）在
                        // 仓库既有配方（:913-934 弹框按钮、SettingsHolidayHost:522-538）里
                        // 统一 weight 平分整宽。裸 `Button(` 无宽度约束会缩成左上一小块
                        // （用户 2026-11-03 实报「偏左的一小块」）。
                        modifier = if (node.texts.size == 1) {
                            Modifier.fillMaxWidth()
                        } else {
                            Modifier.weight(1f)
                        },
                        // Dart `HyperosButtonVariant.secondary` = `secondary` 灰底 + `onSecondaryVariant`
                        // 墨（hyperos_controls.dart:719-727）。官方默认 `buttonColors()` 取
                        // `secondaryVariant`（亮 #F0F0F0），与卡片白底/页底 #F2F2F2 对比比 ~1.02-1.05，
                        // 再叠主色蓝字就成了「看不出是按钮的一小块」；这里显式降一级灰。
                        colors = ButtonDefaults.buttonColors(
                            color = colors.secondary,
                            contentColor = colors.onSecondaryVariant,
                        ),
                    ) {
                        // busy 态（评审 P6-1 落点 + 发布版同款）：`HyperosButton(loading)` 把
                        // 文案整块换成一颗圈（`hyperos_controls.dart` 的 `labelChild`），
                        // 不是「圈 + 文案并排」。圈走共享件的按钮大档（18/2，发布版
                        // `HyperosButton(loading)` 的同一个 `SizedBox(18×18)`），吃
                        // `LocalContentColor`（这颗按钮是 secondary 底，禁用态自动取
                        // disabledContentColor）。
                        if (node.busy) {
                            QingyuLoadingInButtonLarge()
                        } else {
                            Text(
                                text = action.text,
                                // 墨色随 `contentColor`（Dart 是 onSecondaryVariant 深灰）。
                                style = MiuixTheme.textStyles.button,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 固定底栏（`SettingsPageSpec.footerNode` 的**栏式**渲染）。
 *
 * 发布版把这类动作写成 `Column` 的最后一个子项（`settings_holiday.dart:777-798`）：
 *
 * ```dart
 * Material(color: cardColor,
 *   child: DecoratedBox(border: Border(top: BorderSide(color: divider, width: .5)),
 *     child: SafeArea(top: false,
 *       child: Padding(EdgeInsets.fromLTRB(16, 12, 16, 12),
 *         child: HyperosButton(label: …, expand: true, loading: …, onPressed: …)))))
 * ```
 *
 * 即：**实心栏 + 0.5dp 上边线 + 16/12 内边距 + SafeArea + 整宽主色按钮**，没有标题、没有圆角。
 * 旧写法让 footer 走通用节点、落到 `ControlCard` 那张「卡头 + 双色按钮」上，于是按钮名被当
 * 大标题又画一遍、按钮还是灰的——两处都与发布版不符（2026-11-10 A1 修）。
 *
 * 为什么只对 footer 生效：`nodes` 里的 `ControlCard`（假期「添加假期」、主题卡、小组件
 * 「去授权」）在发布版里**本来就是卡 + secondary 按钮**，不能一起改；这条分支只由
 * `footerSlot` 调用，而全仓 `footerNode` 只有节假日高级页在用（`grep` 可验）。
 *
 * @param navBottom 导航栏高度（`WindowInsets.navigationBars`）。发布版用 `SafeArea(top: false)`
 *   把按钮垫到系统栏上方；这里等价地把这段高度加到栏自己的下内边距里，让**栏的底色**
 *   一起铺到屏幕底（只给内容加 padding 会在栏下方漏出一条页底）。
 */
@Composable
private fun FooterBar(
    node: SettingsInline,
    navBottom: Dp,
    onAction: (action: SettingsAction, target: String?, rowId: String) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // 栏底 = 卡片色（发布版 `HyperosColors.card`），与页面底色区分开。
            .background(colors.surfaceContainer),
    ) {
        // 顶部 0.5dp 细线（发布版 `Border(top: BorderSide(width: 0.5))`）。
        // 用一条 Box 而不是 `HorizontalDivider`：这是**栏的边框**，不是列表行间线；
        // `RowDividerGuardTest` 的白名单只登记行间线，别为一条边框去扩白名单。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(colors.dividerLine),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 16.dp,
                    top = 12.dp,
                    end = 16.dp,
                    bottom = 12.dp + navBottom,
                ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            node.texts.forEach { action ->
                val wiring = controlCardWiring(action.key)
                // 按钮配色（评审 三-07）：miuix `Button` 的**默认**色是 `secondaryVariant`
                // （灰），不是主色——旧注释「官方默认=主色」是错的，屏上就是一颗灰按钮。
                // 发布版这里的 `HyperosButton` 不传 variant ⇒ 默认 primary = 主题主色实心
                // （`hyperos_controls.dart` 的 `HyperosButtonVariant.primary`），所以显式取
                // `buttonColorsPrimary()`。
                //
                // busy 态（评审 三-08）：发布版 `HyperosButton(loading: true)` 把**文案整块换成**
                // 一颗 18dp / 2dp 的圈，并且按钮取 disabled 主色（`hyperos_controls.dart`：
                // `labelChild = loading ? SizedBox(18,18,CircularProgressIndicator(strokeWidth:2,
                // color: enabled ? fg : disabledFg)) : …`）——不是「圈 + 文案并排」。
                // 圈走共享件的**按钮大档** `QingyuLoadingInButtonLarge()`（18/2、吃
                // `LocalContentColor`，禁用态自动取 disabledContentColor），与发布版同尺寸；
                // 与 16/2 那颗（云同步 `_buttonLoadingPrefix` 口径）是两个语义档，别互相替换。
                val dark = isSystemInDarkTheme()
                Button(
                    onClick = {
                        // busy 期间吞掉点击（Dart `onPressed: _refreshing ? null : …`，`:807`）。
                        if (wiring != null && !node.busy) {
                            onAction(wiring.first, null, wiring.second)
                        }
                    },
                    enabled = !node.busy,
                    colors = if (node.busy) {
                        ButtonDefaults.buttonColorsPrimary(
                            disabledColor = Color(QingyuTheme.disabledPrimary(dark = dark)),
                            disabledContentColor = Color(QingyuTheme.disabledOnPrimary(dark = dark)),
                        )
                    } else {
                        ButtonDefaults.buttonColorsPrimary()
                    },
                    // 单按钮铺满整栏（Dart `expand: true`）；多按钮时平分。
                    modifier = Modifier.weight(1f),
                ) {
                    if (node.busy) {
                        QingyuLoadingInButtonLarge()
                    } else {
                        Text(
                            text = action.text,
                            style = MiuixTheme.textStyles.button,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 控制卡按钮 → `(动作, rowId)`；认不出的 ARB 键返回 `null`（不给点击）。
 *
 * 键名是 `SettingsInline.texts[].key`（ARB 键），与
 * `SettingsStrings.themeResetToPreset` / `themeSaveCurrent` 一致。
 */
private fun controlCardWiring(textKey: String): Pair<SettingsAction, String>? = when (textKey) {
    "themeResetToPreset" -> SettingsAction.WRITE_SETTING to
        SettingsActionDispatcher.ROW_THEME_CURRENT_RESET

    "themeSaveCurrent" -> SettingsAction.DIALOG to
        SettingsActionDispatcher.ROW_THEME_CURRENT_SAVE

    // 节假日两页的两颗整宽按钮（2026-10-29）。键与行 id 都是页面模型里写死的那两处：
    // - 「添加假期」：`SettingsHolidayPage` 的 `holiday.card.add`（原版 `settings_holiday.dart:576-592`）；
    // - 「检查更新」：`SettingsHolidayAdvancedPage` 的 `holidayAdvanced.card.refresh`（`:792-812`）。
    // 动作语义：前者弹新增弹层（SHEET），后者立刻刷数据（RUN_NOW）；
    // 宿主按 rowId 认，两个都只当「界面意图」转出去，渲染层不碰业务判据。
    "customHolidayAdd" -> SettingsAction.SHEET to "holiday.card.add"

    "holidayCheckUpdate" -> SettingsAction.RUN_NOW to "holidayAdvanced.card.refresh"

    // 小组件页「精确闹钟未授权」引导条上的「去授权」（2026-10-31，F20-B）。
    // Dart :1043-1059 的 `HyperosButton(onPressed: _requestExactAlarmPermission)`；
    // 动作语义是 RUN_NOW（宿主按 rowId 走 `WidgetSystemActions.requestScheduleExactAlarm`），
    // 不走 WRITE_SETTING —— 分派器对这两行只回纯意图，不写设置。
    "homeWidgetExactAlarmGrantAction" -> SettingsAction.RUN_NOW to
        SettingsActionDispatcher.ROW_HOME_WIDGET_ALARM_GRANT

    // 「实时活动自检」页（b.liveSelfCheck，2026-10-31 F23）。这三个键原先不在白名单里，
    // 于是 `SettingsInlineText` 拿到 null wiring ⇒ onClick 为 null ⇒ **看着能点、点了没反应**
    // （认领文件 F23 §2 实测）。rowId 由宿主 `LiveSelfCheckHost` 自己的常量认领，
    // 不进 `SettingsActionDispatcher`（先例 `SettingsHolidayAdvancedHost.kt:23`）：
    // - 清空日志 → `AppLogStore.clear()` + `clearNative()`；
    // - 查看手机日志 → `onOpenPage("h.log")`；
    // - 更多测试者选项 → 诚实提示 `aboutUnavailable`（Kotlin 侧没有这个页面）。
    // 清空进行中的「正在清空…」不登记（那一瞬间按钮本就该无动作）。
    "liveTestingClearLogsAction" -> SettingsAction.RUN_NOW to
        "liveSelfCheck.card.localLogs.clear"

    "liveTestingViewPhoneLogsAction" -> SettingsAction.RUN_NOW to
        "liveSelfCheck.card.localLogs.view"

    "liveTestingMoreTesterOptionsAction" -> SettingsAction.RUN_NOW to
        "liveSelfCheck.card.localLogs.more"

    // 上岛状态卡「刷新诊断」：宿主收到 rowId 后立刻重读一次 `buildDebugStatus`。
    // 顺带登记「正在刷新…」那一个键——首次读取失败时它会一直留在按钮上，
    // 不登记就成了一条新的「看着能点、点了没反应」。
    "liveTestingRefreshAction" -> SettingsAction.RUN_NOW to "liveSelfCheck.island.refresh"

    "liveTestingRefreshing" -> SettingsAction.RUN_NOW to "liveSelfCheck.island.refresh"

    // 2026-11-01 F24：自检页剩余控件收口。同样由宿主常量认领 rowId，不进分派器。
    // - 导出并分享日志：主路径调原生 `UmengDiagnosticReporter.exportLiveDiagnosticsFile`，
    //   拿不到文件时回退到脱敏诊断快照（Dart `settings_live.dart:330-382` 同口径）；
    // - 测试通知四颗：崩溃 / 卡顿按 `MainActivity` 的 UMENG 通道分支搬运，真触发；
    //   开始/取消测试与选课测试原生侧没有入口 ⇒ 诚实提示不可用。
    // 「导出中」也登记到同一个 rowId：控制卡没有 busy 态，不登记就是又一颗点不动的死按钮；
    // 宿主开头有 `if (exportingDiagnostics) return`，重复点击是安全空操作。
    "liveTestingExportAction" -> SettingsAction.RUN_NOW to "liveSelfCheck.island.export"

    "liveTestingExporting" -> SettingsAction.RUN_NOW to "liveSelfCheck.island.export"

    "liveTestingStartAction" -> SettingsAction.RUN_NOW to "liveSelfCheck.notification.start"

    "liveTestingCancelAction" -> SettingsAction.RUN_NOW to "liveSelfCheck.notification.cancel"

    "liveTestingCourseTestAction" -> SettingsAction.RUN_NOW to
        "liveSelfCheck.notification.courseTest"

    "liveTestingCourseTestStopAction" -> SettingsAction.RUN_NOW to
        "liveSelfCheck.notification.courseTestStop"

    "liveTestingCrashAction" -> SettingsAction.RUN_NOW to "liveSelfCheck.notification.crashTest"

    "liveTestingAnrAction" -> SettingsAction.RUN_NOW to "liveSelfCheck.notification.anrTest"

    else -> null
}

/**
 * 只渲染节点列表、**不带页面骨架**的入口。
 *
 * 给「外观编辑」页的两个底部面板用（材质 / 壁纸）。面板是**根覆盖层自插条目**：
 * 任何二级路由 / 弹层都会落在它背面被挡住（2026-09-19 真机实锤），所以面板正文
 * 只能是内联的一层——但它的内容与设置列表**同源**（同一批 [SettingsNode]），
 * 于是这里把「列表那半」单独开放出来，行部件继续共用 [SettingsNodeView]。
 *
 * 与 [SettingsPageScreen] 的两处差异（有意）：
 * * 不带顶栏 / 返回键 / 大标题折叠——面板顶上是它自己的翻页胶囊，那才是这一层的标题；
 * * 不由本函数吃 `innerPadding`：面板的左右内缩来自官方弹层的 `insideMargin`，
 *   再垫一层就是 32。调用方按自己的面板几何传 [contentPadding]。
 *
 * @param rowInset 分组白卡的左右内缩；面板里传 `0.dp`（弹层的 `insideMargin` 已经是
 *   Dart 那个 16，卡片再垫 12 会让行左缘比 Dart 多 12）。`null` = 设置列表的默认轴线。
 */
@Composable
fun SettingsNodeList(
    nodes: List<SettingsNode>,
    onAction: (action: SettingsAction, target: String?, rowId: String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(bottom = 24.dp),
    rowInset: Dp? = null,
) {
    QingyuPageList(
        innerPadding = PaddingValues(0.dp),
        modifier = modifier,
        contentPadding = contentPadding,
    ) {
        items(items = nodes, key = { it.id }) { node ->
            SettingsNodeView(node = node, onAction = onAction, rowInset = rowInset)
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// IDE 预览（2026-11-08）
//
// 只给实现阶段看效果，不进业务路径。
//
// 这一页是「一个渲染层喂二十份 spec」的通用壳，所以预览按**结构**分档，不按数据状态分档
// （设置页没有加载 / 失败态：spec 由模型层在进入组合之前就算好了）：
//
//   1 常规列表 —— 七种行组件 + 学期摘要卡 + 控制卡 + 整宽说明，一屏看全；
//   2 暗色     —— 同一份 spec，只换外观；
//   3 大字号 1.3 —— 同一份 spec，只换字号；
//   4 分栏 4:6 —— 顶部预览槽 + 下方列表那条结构分支（课程卡片 / 课表页走它），
//                 顺带覆盖「不可折叠小顶栏」「顶栏齿轮」「固定底栏」，以及
//                 危险行 / 变淡 + 长按行 / 上下两行的画法。
//
// 为什么偏偏是这几档：
//   · 七种行组件各有自己的控件与行尾槽（见 SettingsRowRenderTable），改一处最容易只对了一行；
//   · 分栏分支的 padding / weight 与常规列表完全不同，只在滚动这条路上才会暴露
//     「列表被截断、滑不动」；
//   · 暗色 —— 历史上出现过「白字落在白卡片上」（壳用无参 MiuixTheme，页面取色却走
//     isSystemInDarkTheme()）；这一档就是防它复发；
//   · 大字号 —— 行内文案 11 / 17 字的折行点，只在字被放大后才暴露。
//
// 固定写法（与 about/ContributorsPage.kt 尾部那批同口径，照抄，别自己想）：
//   • 主题一律包 QingyuPageTheme(isDark = …)，不要直接 MiuixTheme { }：页面里取色走
//     isSystemInDarkTheme()，只有它会把 LocalConfiguration 的 uiMode 一起改写，预览才和
//     真机同口径；
//   • 字号用 QingyuPageTheme(textScale = …)，不要用 @Preview(fontScale = …)：后者只改
//     基准 density，绕过了应用的 appTextScale 口径；
//   • 宽度按 400dp（本仓折行实测口径），高度给一屏多，避免列表被截断看不清。
// ─────────────────────────────────────────────────────────────────────────────

/**
 * 预览用的一页设置：七种行组件 + 学期摘要卡 + 整宽说明 + 控制卡各来一份。
 *
 * 字面量是**预览假数据**，键一律留 [NON_ARB_TEXT]（与「不来自 ARB 的运行时文案」同一条
 * 约定），不参与 ARB 对照；要核对真实文案请看各页模型。
 */
private fun previewSettingsSpec(): SettingsPageSpec = SettingsPageSpec(
    id = "preview.settings",
    titleKey = NON_ARB_TEXT,
    title = "设置",
    nodes = listOf(
        SettingsRow(
            id = "preview.summary",
            component = MiuixRowComponent.ARROW,
            titleKey = NON_ARB_TEXT,
            title = "第 12 周 · 共 20 周",
            subtitleKey = NON_ARB_TEXT,
            subtitle = "开学日期 2026-09-01",
            standaloneSummaryCard = true,
            leadingAppIcon = true,
            semesterProgress = SemesterProgress(12, 20),
            action = SettingsAction.NAVIGATE,
            actionTarget = "b.semester",
        ),
        SettingsLabel(
            id = "preview.label.general",
            textKey = NON_ARB_TEXT,
            text = "通用",
        ),
        SettingsGroup(
            id = "preview.group.general",
            children = listOf(
                // ARROW：行首徽章 + 行尾读数 + 右箭头。
                SettingsRow(
                    id = "preview.row.arrow",
                    component = MiuixRowComponent.ARROW,
                    titleKey = NON_ARB_TEXT,
                    title = "语言",
                    subtitleKey = NON_ARB_TEXT,
                    subtitle = "界面语言与课程名翻译",
                    details = "简体中文",
                    icon = SettingsRowIcon(name = "theme"),
                    action = SettingsAction.NAVIGATE,
                    actionTarget = "b.language",
                ),
                // SWITCH：行首徽章 + 开关。
                SettingsRow(
                    id = "preview.row.switch",
                    component = MiuixRowComponent.SWITCH,
                    titleKey = NON_ARB_TEXT,
                    title = "深色模式",
                    subtitleKey = NON_ARB_TEXT,
                    subtitle = "跟随系统",
                    switchValue = true,
                    icon = SettingsRowIcon(name = "background"),
                    action = SettingsAction.WRITE_SETTING,
                    actionTarget = "themeMode",
                ),
                // SLIDER：行尾读数 + 建议点位（材质面板那几根旋钮靠它好停）。
                SettingsRow(
                    id = "preview.row.slider",
                    component = MiuixRowComponent.SLIDER,
                    titleKey = NON_ARB_TEXT,
                    title = "字号",
                    subtitleKey = NON_ARB_TEXT,
                    subtitle = "整页文字大小",
                    value = "16sp",
                    sliderValue = 16.0,
                    slider = SettingsSliderSpec(
                        min = 12.0,
                        max = 24.0,
                        divisions = 12,
                        defaultValue = 16.0,
                        showKeyPoints = true,
                        keyPoints = listOf(14.0, 16.0, 18.0),
                        dialogHelper = "可输入 12~24 之间的值",
                    ),
                ),
                // DROPDOWN：行尾当前项。
                SettingsRow(
                    id = "preview.row.dropdown",
                    component = MiuixRowComponent.DROPDOWN,
                    titleKey = NON_ARB_TEXT,
                    title = "每周起始日",
                    subtitleKey = NON_ARB_TEXT,
                    subtitle = "课表第一列从哪天算",
                    options = listOf(
                        SettingsOption(id = "mon", labelKey = NON_ARB_TEXT, label = "星期一"),
                        SettingsOption(id = "sun", labelKey = NON_ARB_TEXT, label = "星期日"),
                    ),
                    selectedOptionId = "mon",
                    action = SettingsAction.WRITE_SETTING,
                ),
                // CHECKBOX：方框勾选（开关之外的另一形态）。
                SettingsRow(
                    id = "preview.row.checkbox",
                    component = MiuixRowComponent.CHECKBOX,
                    titleKey = NON_ARB_TEXT,
                    title = "显示周末",
                    subtitleKey = NON_ARB_TEXT,
                    subtitle = "课表里保留周六日两列",
                    switchValue = false,
                    action = SettingsAction.WRITE_SETTING,
                ),
                // COLOR_SWATCH：行尾 36dp 色块（官方没有承载任意色值的行）。
                SettingsRow(
                    id = "preview.row.color",
                    component = MiuixRowComponent.COLOR_SWATCH,
                    titleKey = NON_ARB_TEXT,
                    title = "卡片文字色",
                    value = "#1F1F1F",
                    action = SettingsAction.COLOR_PICKER,
                ),
                // RADIO（多选项）：一行里横排全部分段（材质面板那三处）。
                SettingsRow(
                    id = "preview.row.segmented",
                    component = MiuixRowComponent.RADIO,
                    titleKey = NON_ARB_TEXT,
                    title = "默认材质",
                    options = listOf(
                        SettingsOption(id = "glass", labelKey = NON_ARB_TEXT, label = "玻璃"),
                        SettingsOption(id = "solid", labelKey = NON_ARB_TEXT, label = "实心"),
                        SettingsOption(id = "paper", labelKey = NON_ARB_TEXT, label = "纸张"),
                    ),
                    selectedOptionId = "glass",
                    action = SettingsAction.WRITE_SETTING,
                ),
            ),
        ),
        SettingsGap(id = "preview.gap"),
        // 整宽说明：不在单行 11 / 17 字口径内，本来就该折行。
        SettingsDescription(
            id = "preview.description",
            textKey = NON_ARB_TEXT,
            text = "以上只用于预览排版，数值与文案都不是真实设置。",
        ),
        // 控制卡：标题 + 取值 + 两颗按钮（双按钮走 weight 平分分支）。
        SettingsInline(
            id = "preview.control.theme",
            kind = InlineKind.CONTROL_CARD,
            note = "预览用：官方 preference 族没有「标题 + 取值 + 按钮」的卡头",
            labelKey = NON_ARB_TEXT,
            label = "当前主题",
            value = "基于默认蓝修改",
            texts = listOf(
                // 键必须是 controlCardWiring 认得的，否则按钮画得出、点不动。
                SettingsInlineText(key = "themeResetToPreset", text = "重置"),
                SettingsInlineText(key = "themeSaveCurrent", text = "保存当前主题"),
            ),
        ),
    ),
)

/**
 * 分栏页（预览区 4 : 列表 6）用的 spec：小顶栏 + 顶栏齿轮 + 固定底栏，行只放三种
 * 特殊形态。这是 [SettingsPageScreen] 另一条结构分支的输入。
 */
private fun previewSettingsSplitSpec(): SettingsPageSpec = SettingsPageSpec(
    id = "preview.settings.split",
    titleKey = NON_ARB_TEXT,
    title = "课程卡片",
    // 小顶栏：课程卡片页 / 课表页不折叠大标题，列表也不挂折叠联动。
    collapsibleLargeTitle = false,
    previewFlex = 4,
    contentFlex = 6,
    // 顶栏右侧齿轮（节假日标记页右上角那颗）。
    topBarAction = SettingsTopAction(route = "b.advanced", semanticsLabel = "高级设置"),
    // 固定底栏：不随列表滚动（节假日高级页的「检查更新」就是 Column 的最后一个子项）。
    footerNode = SettingsInline(
        id = "preview.footer",
        kind = InlineKind.CONTROL_CARD,
        note = "预览用：固定底栏，单颗按钮（走 fillMaxWidth 整宽分支）",
        labelKey = NON_ARB_TEXT,
        label = "节假日数据",
        texts = listOf(SettingsInlineText(key = "holidayCheckUpdate", text = "检查更新")),
    ),
    nodes = listOf(
        SettingsLabel(
            id = "preview.label.holiday",
            textKey = NON_ARB_TEXT,
            text = "法定节假日",
        ),
        SettingsGroup(
            id = "preview.group.holiday",
            children = listOf(
                // 危险行：标题取 QingyuFixedTokens.DESTRUCTIVE。
                SettingsRow(
                    id = "preview.row.destructive",
                    component = MiuixRowComponent.ARROW,
                    titleKey = NON_ARB_TEXT,
                    title = "恢复默认设置",
                    destructive = true,
                    action = SettingsAction.RESET_SCOPE,
                ),
                // 变淡行 + 长按：整行 55% 透明度，点击与长按各是一条通路。
                SettingsRow(
                    id = "preview.row.dimmed",
                    component = MiuixRowComponent.ARROW,
                    titleKey = NON_ARB_TEXT,
                    title = "国庆节",
                    subtitleKey = NON_ARB_TEXT,
                    subtitle = "已过去",
                    dimmed = true,
                    longPressAction = SettingsAction.DIALOG,
                ),
                // 上下两行：时刻在上、正文在下（高级页的日志条目）。
                SettingsRow(
                    id = "preview.row.stacked",
                    component = MiuixRowComponent.ARROW,
                    titleKey = NON_ARB_TEXT,
                    title = "10-08 09:12",
                    subtitleKey = NON_ARB_TEXT,
                    subtitle = "节假日数据已更新",
                    stacked = true,
                ),
            ),
        ),
    ),
)

/** 一档预览的公共身体：一页 spec + 外观档位（分栏页另传预览槽）。 */
@Composable
private fun PreviewSettingsPageScreen(
    spec: SettingsPageSpec,
    preview: (@Composable () -> Unit)? = null,
    dark: Boolean = false,
    textScale: Float = 1f,
) {
    QingyuPageTheme(isDark = dark, textScale = textScale) {
        SettingsPageScreen(spec = spec, preview = preview)
    }
}

/** 分栏页顶部「预览区」的占位：真实宿主在这里注入课程卡片 / 课表。 */
@Composable
private fun PreviewSettingsSlotPlaceholder() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "预览区",
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

// ── 单档：结构与外观 ───────────────────────────────────────────────────────

@Suppress("unused")
@Preview(name = "1 常规列表", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun SettingsPageScreenPreviewList() {
    PreviewSettingsPageScreen(previewSettingsSpec())
}

@Suppress("unused")
@Preview(name = "2 暗色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun SettingsPageScreenPreviewDark() {
    PreviewSettingsPageScreen(previewSettingsSpec(), dark = true)
}

@Suppress("unused")
@Preview(name = "3 大字号 1.3", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun SettingsPageScreenPreviewLargeText() {
    PreviewSettingsPageScreen(previewSettingsSpec(), textScale = 1.3f)
}

@Suppress("unused")
@Preview(name = "4 分栏 4:6", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun SettingsPageScreenPreviewSplit() {
    PreviewSettingsPageScreen(
        spec = previewSettingsSplitSpec(),
        preview = { PreviewSettingsSlotPlaceholder() },
    )
}

// ── 整页档：900 一屏会截断，这一档按整页高度渲染（2026-11-10，评审派单：全仓预览系统性截断）

@Suppress("unused")
@Preview(name = "5 整页 1600", showBackground = true, widthDp = 400, heightDp = 1600)
@Composable
private fun SettingsPageScreenPreviewFullPage() {
    PreviewSettingsPageScreen(previewSettingsSpec())
}

@Suppress("unused")
@Preview(name = "6 整页 1600 暗色", showBackground = true, widthDp = 400, heightDp = 1600)
@Composable
private fun SettingsPageScreenPreviewFullPageDark() {
    PreviewSettingsPageScreen(previewSettingsSpec(), dark = true)
}

@Suppress("unused")
@Preview(name = "7 整页 1600 大字号 1.3", showBackground = true, widthDp = 400, heightDp = 1600)
@Composable
private fun SettingsPageScreenPreviewFullPageLargeText() {
    PreviewSettingsPageScreen(previewSettingsSpec(), textScale = 1.3f)
}


/** 只放行英文标识符样式的 row id / option id（不含中文标题、不含用户输入）。 */
private fun safeRowToken(raw: String): String =
    raw.takeIf { it.length in 1..60 && it.all { ch -> ch.isLetterOrDigit() || ch == '_' || ch == '.' || ch == '-' } } ?: "item"
