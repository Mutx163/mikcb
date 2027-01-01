package com.mutx163.qingyu.pages.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuSliderPreference
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import kotlinx.coroutines.flow.drop
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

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

/** 把 [LocalSettingsSliderEditFinished] 下发到列表里的 [SliderRow]（见该 local 的 KDoc）。 */
@Composable
internal fun SliderEditFinishedScope(
    onSliderEditFinished: (rowId: String) -> Unit,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalSettingsSliderEditFinished provides onSliderEditFinished,
        content = content,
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
internal fun SliderRow(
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
