package com.mutx163.qingyu.pages.timetable.month

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.glass.qingyuGlassPanel
import com.mutx163.qingyu.pages.settings.HomeMaterialRenderSpec
import com.mutx163.qingyu.pages.settings.SurfaceMaterialState
import com.mutx163.qingyu.pages.timetable.HomeTopBarBallGlassSpec
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val LocalMonthList = staticCompositionLocalOf<LazyListState> { error("Missing month list") }
internal val LocalMonthWallpaper = staticCompositionLocalOf<Backdrop?> { null }

internal fun monthFrostEnabled(hasBackdrop: Boolean, material: HomeMaterialRenderSpec?): Boolean =
    hasBackdrop && (material?.dock == SurfaceMaterialState.FROST ||
        material?.dock == SurfaceMaterialState.LIQUID_GLASS) && isRuntimeShaderSupported()

/** 两张卡只采样壁纸，避免把文字录进自己的背景。 */
@Composable
internal fun MonthSurface(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val wallpaper = LocalMonthWallpaper.current
    val radius = MonthMetrics.CARD_RADIUS.dp
    val surface = MonthPanelSurface.fill()
    val frost = if (wallpaper == null) Modifier else Modifier.qingyuGlassPanel(
        backdrop = wallpaper,
        spec = HomeTopBarBallGlassSpec,
        shape = RoundedCornerShape(radius),
    )
    QingyuCard(
        modifier = modifier.fillMaxWidth().then(frost),
        cornerRadius = radius,
        colors = CardDefaults.defaultColors(
            color = if (wallpaper == null) surface else surface.copy(alpha = 0.78f),
            contentColor = MonthPanelSurface.ink(),
        ),
        content = content,
    )
}

object MonthPanelSurface {
    /** 卡面填充（主题 `surfaceContainer`：亮色 #FFFFFF / 暗色 #2D2D2D，与日历卡同源）。 */
    @Composable
    fun fill(): Color = MiuixTheme.colorScheme.surfaceContainer

    /** 卡内主墨色（卡标题、议程行标题、概览大数字）。 */
    @Composable
    fun ink(): Color = MiuixTheme.colorScheme.onSurfaceContainer

    /**
     * 墨色降一档（Dart `ink.withValues(alpha: MonthInk.x)`）。
     *
     * 只允许传 [MonthInk] 里的档位：这五档是按**对比度**定的，随手传一个
     * 0.4 这类数字会掉到 3:1 以下（[MonthInk] 的注释里有实测值）。
     * 11sp 及以下的说明文字请用 [MonthInk.SECONDARY]，不要用 [MonthInk.TERTIARY]。
     */
    fun muted(base: Color, level: Double = MonthInk.SECONDARY): Color =
        base.copy(alpha = level.toFloat())
}

/** 卡头显示当前范围，右侧按钮在当日和整月间切换。 */
@Composable
fun MonthPanelCard(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String,
    onAction: () -> Unit,
    listMaxHeight: Dp = Dp.Unspecified,
    extraAction: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val ink = MonthPanelSurface.ink()
    MonthSurface(modifier) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = MonthMetrics.CARD_PADDING.dp)
                .padding(top = 8.dp, bottom = 8.dp),
        ) {
            Row(modifier = Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    modifier = Modifier.weight(1f),
                    style = MiuixTheme.textStyles.body1.shiftWeight(QingyuWeightDelta.BOLD),
                    color = ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(6.dp))
                extraAction()
                TextButton(
                    text = actionLabel,
                    onClick = onAction,
                    minWidth = 0.dp,
                    minHeight = 28.dp,
                    insideMargin = PaddingValues(horizontal = 10.dp),
                    textStyle = MiuixTheme.textStyles.footnote1,
                )
            }
            QingyuPageList(
                innerPadding = PaddingValues(0.dp),
                state = LocalMonthList.current,
                modifier = Modifier.heightIn(max = listMaxHeight),
                // 月历收起时列表可能刚好不再溢出，同一次手势仍需继续派发给外层。
                scrollOnlyOnOverflow = false,
                showScrollBar = false,
                content = content,
            )
        }
    }
}

/**
 * 概览 / 今日议程共用的**行容器**：可点、带圆角水波纹。
 *
 * 卡片本身不可点（它是容器），所以按压反馈落在行上 —— 与 Dart 的
 * `Material(type: transparency) + InkWell` 同义。Compose 侧的点按指示由
 * `MiuixTheme` 注入的 `LocalIndication` 提供，不需要自备 ripple。
 */
@Composable
fun MonthPanelRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = MonthMetrics.CELL_RADIUS.dp,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            // ⚠️ **不**在这里 `fillMaxWidth`：整行可点的（预览行 / 议程行）由调用方
            // 自己传，而「加课」胶囊要按内容宽 —— 收口时一旦写死，胶囊就变成一条
            // 通栏按钮。
            // clip 必须在 clickable 之前：水波纹要落在圆角里，不能溢出成方形。
            .clip(RoundedCornerShape(cornerRadius))
            .clickable(onClick = onClick),
    ) {
        content()
    }
}
