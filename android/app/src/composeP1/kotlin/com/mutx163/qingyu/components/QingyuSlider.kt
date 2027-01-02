package com.mutx163.qingyu.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.BasicComponentColors
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SliderColors
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.preference.SliderPreference

/** 保留应用调用入口，轨道点击、拖动与触感交给官方 [Slider]。 */
@Composable
fun QingyuSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    reverseDirection: Boolean = false,
    height: Dp = SliderDefaults.MinHeight,
    colors: SliderColors = SliderDefaults.sliderColors(),
    hapticEffect: SliderDefaults.SliderHapticEffect = SliderDefaults.DefaultHapticEffect,
    showKeyPoints: Boolean = false,
    keyPoints: List<Float>? = null,
    magnetThreshold: Float = 0.02f,
) {
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        valueRange = valueRange,
        steps = steps,
        onValueChangeFinished = onValueChangeFinished,
        reverseDirection = reverseDirection,
        height = height,
        colors = colors,
        hapticEffect = hapticEffect,
        showKeyPoints = showKeyPoints,
        keyPoints = keyPoints,
        magnetThreshold = magnetThreshold,
    )
}

/** 官方 [SliderPreference] 的薄封装，保留数值弹窗等调用方接线。 */
@Composable
@NonRestartableComposable
fun QingyuSliderPreference(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    titleColor: BasicComponentColors = BasicComponentDefaults.titleColor(),
    summary: String? = null,
    summaryColor: BasicComponentColors = BasicComponentDefaults.summaryColor(),
    startAction: @Composable (() -> Unit)? = null,
    valueText: String? = null,
    endActions: @Composable (RowScope.() -> Unit)? = null,
    bottomAction: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    holdDownState: Boolean = false,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    reverseDirection: Boolean = false,
    sliderHeight: Dp = SliderDefaults.MinHeight,
    sliderColors: SliderColors = SliderDefaults.sliderColors(),
    hapticEffect: SliderDefaults.SliderHapticEffect = SliderDefaults.DefaultHapticEffect,
    showKeyPoints: Boolean = false,
    keyPoints: List<Float>? = null,
    magnetThreshold: Float = 0.02f,
    insideMargin: PaddingValues = BasicComponentDefaults.InsideMargin,
) {
    SliderPreference(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        title = title,
        titleColor = titleColor,
        summary = summary,
        summaryColor = summaryColor,
        startAction = startAction,
        valueText = valueText,
        endActions = endActions,
        bottomAction = bottomAction,
        onClick = onClick,
        holdDownState = holdDownState,
        enabled = enabled,
        valueRange = valueRange,
        steps = steps,
        onValueChangeFinished = onValueChangeFinished,
        reverseDirection = reverseDirection,
        sliderHeight = sliderHeight,
        sliderColors = sliderColors,
        hapticEffect = hapticEffect,
        showKeyPoints = showKeyPoints,
        keyPoints = keyPoints,
        magnetThreshold = magnetThreshold,
        insideMargin = insideMargin,
    )
}

// ─────────────────────────────────────────────────────────────────────────────
// IDE 预览（2026-11-10 组件预览补齐批）
//
// 一屏档 400×900、预览名中文；只给实现/评审在 IDE 里看形态，不进业务路径。
// 三段分别覆盖：基础连续滑杆 / 关键点与磁吸 / 设置行（标题 + 读数 + 箭头）。
// ─────────────────────────────────────────────────────────────────────────────

@Suppress("unused")
@Preview(name = "1 基础滑杆", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun QingyuSliderPreviewBasic() {
    QingyuPageTheme {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            QingyuSlider(value = 0.35f, onValueChange = {}, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Suppress("unused")
@Preview(name = "2 关键点与磁吸", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun QingyuSliderPreviewKeyPoints() {
    QingyuPageTheme {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            QingyuSlider(
                value = 40f,
                onValueChange = {},
                modifier = Modifier.fillMaxWidth(),
                valueRange = 0f..100f,
                steps = 3,
                showKeyPoints = true,
                keyPoints = listOf(0f, 25f, 50f, 75f, 100f),
            )
        }
    }
}

@Suppress("unused")
@Preview(name = "3 设置行滑杆", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun QingyuSliderPreviewRow() {
    QingyuPageTheme {
        Column(modifier = Modifier.fillMaxWidth()) {
            QingyuSliderPreference(
                value = 18f,
                onValueChange = {},
                title = "左侧文字大小 18",
                valueText = "18",
                valueRange = 1f..32f,
                steps = 30,
                onClick = {},
            )
        }
    }
}
