package com.mutx163.qingyu.pages.timetable

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kotlin.math.max

/**
 * 日视图展开面板的几何（高度 + 圆角裁剪），**读数后移到测量期 / 绘制期**。
 *
 * 改前这两项都在组合期算：`heightFactor` / `cornerDp` 直接由 `dayExpand.value` 换算，
 * 于是 360ms 转场里外层组合体逐帧重组、日视图整棵子树每帧重新测量。
 * 这里把「高度」放进 measure 块、「圆角」放进 graphicsLayer 块：
 * 每帧只重新测量一层、重绘一层，不再牵动组合。
 *
 * 几何与 `Modifier.height(maxHeight * max(0.04f, p))` + `Modifier.clip(RoundedCornerShape(corner.dp))`
 * 逐项等价：高度同样夹到 `max(0.04f, p)`，圆角同样是 `28f * homeViewExpandCornerRadiusFactor(p)`，
 * 且两者都用**缓动后**的进度 `p`（与改前一致，不是夹过的 heightFactor）。
 *
 * [underlap] 是面板向上多占的带高（日页下穿用）：面板总高 = 可视内容高 + 带高，
 * 顶部那一截被顶栏玻璃盖住，下沿仍按进度长（见 [dayPanelHeightPx]）。
 *
 * [easedProgress] 必须在 measure / draw 阶段调用（本函数就是这么用的）——若在组合期先求
 * 值再传进来，就退化成改前的每帧重组，等于没改。
 */
internal fun Modifier.expandPanelGeometry(
    easedProgress: () -> Float,
    maxHeight: Dp,
    underlap: Dp = 0.dp,
): Modifier = this
    .layout { measurable, constraints ->
        val progress = easedProgress()
        val totalPx = maxHeight.toPx()
        val overlapPx = underlap.toPx().coerceIn(0f, totalPx)
        val heightPx = dayPanelHeightPx(
            totalHeightPx = totalPx,
            underlapPx = overlapPx,
            progress = progress,
        )
        val placeable = measurable.measure(
            constraints.copy(minHeight = heightPx, maxHeight = heightPx),
        )
        layout(placeable.width, heightPx) { placeable.place(0, 0) }
    }
    .graphicsLayer {
        val progress = easedProgress()
        shape = RoundedCornerShape((28f * homeViewExpandCornerRadiusFactor(progress)).dp)
        clip = true
    }

/**
 * 在本页停留期间把状态栏图标切成浅色 / 深色，离开时还原。
 *
 * 为什么是命令式：Compose 没有 `AnnotatedRegion<SystemUiOverlayStyle>` 的等价物，
 * 系统栏外观的唯一入口是窗口的 insets controller。壳只在自己的明暗主题变化时设置
 * 一次（`PagesShellActivity.applyShellSystemBars` / `ComposeP1Activity`），不区分
 * 当前是哪一页、也不知道壁纸颜色 —— 所以首页要把「壁纸上的墨色」临时覆盖上去，
 * 并在 `onDispose` 还原，否则去别的页面后状态栏会一直停在壁纸那一档。
 *
 * 做法与设置页 `AppearanceEditorScreen.ApplyLightSystemBarIcons` 相同（那一份是
 * private，跨不了文件）；这里不另造机制。
 *
 * @param lightIcons 图标是否用深色（= 浅底）。
 * @param themeDark 只作为「重新应用」的触发键：主题切换时 Activity 会按主题重设一次
 *   系统栏，而有壁纸时 [lightIcons] 不随主题变，不重挂就会被覆盖回去。
 */
@Composable
internal fun ApplyStatusBarInk(lightIcons: Boolean, themeDark: Boolean) {
    val view = LocalView.current
    val context = LocalContext.current
    DisposableEffect(view, lightIcons, themeDark) {
        val window = context.findHostActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val previous = controller?.isAppearanceLightStatusBars
        controller?.isAppearanceLightStatusBars = lightIcons
        onDispose {
            if (controller != null && previous != null) {
                controller.isAppearanceLightStatusBars = previous
            }
        }
    }
}

/**
 * 从 `LocalContext` 往上找宿主 `Activity`。
 *
 * 不能直接 `context as? Activity`：Activity 里的 Compose 上下文经常是
 * `ContextThemeWrapper`（主题包了一层），直接转型会得到 null、系统栏一句话都设不上。
 */
private fun Context.findHostActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
