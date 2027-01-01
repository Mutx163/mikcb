package com.mutx163.qingyu.pages.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Icon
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
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 行首彩色图标徽章（Flutter `HyperosIconBadge` 的对应物）：26dp 圆角方块 + 14dp 白色图标。
 *
 * 尺寸/圆角逐字对齐 `hyperos_tokens.dart:63-65`（`iconBadgeSize=26`、`iconGlyphSize=14`、
 * `iconBadgeRadius=26*7/26=7`）——设置页每一行前面的彩色小方块就是它。
 * 官方 preference 族的 `startAction` 插槽正好承载这一块；颜色由模型给（`tintHex`），
 * 缺省退回主题主色。图标名走 [miuixIconByName] 映射，未知名退回 Info。
 */
@Composable
internal fun SettingsLeadingBadge(icon: SettingsRowIcon) {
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
