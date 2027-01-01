package com.mutx163.qingyu.pages.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.app.SettingsActionDispatcher
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuLoadingInButtonLarge
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.theme.QingyuShapes
import com.mutx163.qingyu.theme.QingyuTheme
import com.mutx163.qingyu.theme.QingyuTypography
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun SettingsInlineView(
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
internal fun FooterBar(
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
