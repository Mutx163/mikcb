package com.mutx163.qingyu.pages.shell

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.pages.settings.GlassDockIconVectors
import com.mutx163.qingyu.pages.settings.HomeMaterialRenderSpec
import com.mutx163.qingyu.pages.settings.SurfaceMaterialState
import com.mutx163.qingyu.theme.QingyuTheme
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 底栏的一个条目。 */
data class GlassDockItem(
    val icon: ImageVector,
    val label: String?,
    val contentDescription: String? = null,
)

/**
 * 圆钮（药丸右侧独立按钮）该画哪个图标。
 *
 * 先看用户在「圆钮图标」里挑的名字（`settings.glassDockButtonIconName`）：
 * 名字为空 / 未知 / 矢量表缺项时，回退到圆钮**绑定动作**的目录图标
 * （[HomeNavIcons.iconOf]；缺省动作 = 加课 = 加号）。
 *
 * 「点下去做什么」与「画什么」都由宿主决定，所以回退也放在这里：两处默认值各写一份、
 * 日后分叉，就会出现按钮画着 A、点下去做 B。**也不在这里复制图标表**：名字 → 矢量只经
 * [GlassDockIconVectors.byName]，与设置挑选页共用同一份键表。
 *
 * @param chosenName `TimetableSettingsModel.glassDockButtonIconName`；null = 用户没自定义。
 * @param roundActionId `HomeDockNavModel.roundButtonAction(...)` 的结果（缺省 `addCourse`）。
 */
fun glassDockRoundButtonIcon(
    chosenName: String?,
    roundActionId: String,
): ImageVector {
    val custom = chosenName
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.let { GlassDockIconVectors.byName(it) }
    return custom ?: HomeNavIcons.iconOf(roundActionId)
}

/**
 * **玻璃底栏**——miuix 0.9.5 官方 [GlassNavigationBar] 的薄适配层。
 *
 * ## 谁在画
 *
 * 玻璃胶囊、选中指示器、拖拽跟手、按压反馈、键盘 / 读屏语义全部由官方组件负责。
 * 本文件不再自建折射层、图标采样副本或指示器几何，只做四件事：
 *
 * 1. **条目映射**：[GlassDockItem] → [GlassNavigationItem]（图标 / 文案 / 无障碍名）；
 * 2. **墨色**：[DockInkRule] 按「药丸染色 + 底下壁纸」算出的深 / 浅墨，分别喂给官方的
 *    `selectedColor` / `unselectedColor` —— 图标与文案共用同一份色，不会再一深一浅；
 * 3. **材质门控**：[material] 决定要不要把 [backdrop] 交给官方组件采样，染色强度映射到
 *    官方 `alpha`；实体档 / 关闭档传 null，官方组件自己降级成主题色实底；
 * 4. **外层几何**：底部避让（[HomeFloatingMetrics]）、[maxWidthDp] 限宽、右侧独立圆钮
 *    （官方 `trailingAction` 已支持，间距与收起动画都由它给）。
 *
 * ## 选中态
 *
 * 官方组件要求非负索引，所以 `selectedIndex == -1`（当前主屏内容不在底栏排列里）时内部按 0
 * 传，同时把指示器色设成全透明、选中墨色退回未选中墨色 —— 屏上仍然**不亮任何一格**。
 * 指示器停在哪一格完全由外部 [selectedIndex] 决定：点开是推一层页面的条目时，调用方不改
 * [selectedIndex]，指示器自然留在原来的格子上。
 *
 * @param items 条目（2~5 个）。
 * @param selectedIndex 当前选中；-1 合法（整栏不亮），越界值会被钳住。
 * @param onSelect 选中回调；拖拽松手、键盘、读屏激活都会回调。
 * @param backdrop 背景采样源（宿主用 `Modifier.layerBackdrop` 录制的页面内容）。
 * @param material 材质快照（`SettingsMaterialModel.renderSpecOf`）。null = 老行为（恒液态档）。
 *   现在只消费 [HomeMaterialRenderSpec.dock]（要不要采样）与 `liquidTintAlpha`（染色强度）；
 *   折射、模糊半径、边光强度这些自绘旋钮在官方组件里没有对应物，已不再读取。
 * @param wallpaperLuminance 药丸底下那条壁纸的亮度（0~1，来自 `HomeBackgroundModel.InkBands.dock`）。
 *   null = 底下不是壁纸（内嵌实色页 / 没有壁纸），墨色按主题面判。
 * @param overWallpaper 这一页底下是否是**壁纸**（周 / 日 / 月视图为 true；任务、设置等内嵌实色页为 false）。
 * @param hasWallpaper 用户是否**真的设了壁纸**（壁纸路径非空）。没有壁纸时墨色按页面底色判。
 * @param modifier 外层修饰符（壳把它对齐到屏幕底部）。
 * @param maxWidthDp 药丸组的宽度上限（窄屏被两侧 24dp 留白再夹一次）。
 * @param trailingContent 药丸右侧的独立圆钮；为空时药丸居中、宽度上限仍是 [maxWidthDp]。
 * @param isTab 这一格点下去会不会**换主屏内容**。只用于「点当前项要不要回调」：
 *   推页条目照常回调，选中态仍由外部 [selectedIndex] 决定。
 */
@Composable
fun GlassDockNavigationBar(
    items: List<GlassDockItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    backdrop: Backdrop? = null,
    material: HomeMaterialRenderSpec? = null,
    wallpaperLuminance: Double? = null,
    overWallpaper: Boolean = false,
    hasWallpaper: Boolean = true,
    modifier: Modifier = Modifier,
    maxWidthDp: Int = 380,
    trailingContent: (@Composable () -> Unit)? = null,
    isTab: (index: Int) -> Boolean = { true },
) {
    if (items.isEmpty()) return
    // `selectedIndex == -1` 是**合法状态**，不是越界：当前主屏内容不在底栏排列里时
    // （例如用户把「日课表」从底栏删了、却仍停在日视图），整栏不亮、不画指示器。
    // 钳成 0 会硬亮一格**根本没打开**的视图，用户以为点错了。官方组件需要一个非负
    // 数值起点，所以 `safeIndex` 只给内部用，屏上表现由 [hasSelection] 决定。
    val hasSelection = selectedIndex in items.indices
    val safeIndex = if (hasSelection) selectedIndex else 0
    val surfaceContainer = MiuixTheme.colorScheme.surfaceContainer
    val isDark = surfaceContainer.luminanceIsDark()

    // 只有「有采样源 + 设备支持 runtime shader + 这一表面不是实体档」才把 backdrop 交给
    // 官方组件。少判一个，低版本机上会得到黑块而不是「没效果」，实体档也会画回玻璃。
    val dockSurface = material?.dock
    val isBlurActive = backdrop != null &&
        isRuntimeShaderSupported() &&
        dockSurface != SurfaceMaterialState.SOLID &&
        dockSurface != SurfaceMaterialState.OFF
    // 染色强度（0~0.9，实体档 1）：液态档 = 材质面板那根 `tintAlpha`；磨砂档厚一点；
    // 没传材质时沿用老档 0.4。官方 `alpha` 是材质层的不透明度乘数，与旧染色同一个意思。
    val tintAlpha = when {
        !isBlurActive -> 1f
        dockSurface == SurfaceMaterialState.FROST -> 0.55f
        material != null -> material.liquidTintAlpha.coerceIn(0f, 0.9f)
        else -> 0.4f
    }

    // ── 标签 / 图标墨色（唯一判据 DockInkRule）──
    //
    // 把「药丸染色 + 底下壁纸」合成成一个有效亮度，再按 0.45 阈值翻黑 / 白。
    // 壁纸亮度只在真有采样、且宿主确认「这一页底下是壁纸」时参与
    // （`wallpaperLuminance == null` ⇒ 内嵌实色页，按主题面判）。
    val surfaceLuminance = HomeBackgroundModel.relativeLuminance(surfaceContainer.toArgb())
    val dockLuminance = DockInkRule.effectiveLuminance(
        surfaceLuminance = surfaceLuminance,
        // 内嵌实色页（`overWallpaper=false`）底下不是壁纸，亮壁纸带不能参与：
        // 壳会把页面量好的 `bands.dock` 传进来，不看这个门就会把实色页也按壁纸判。
        wallpaperLuminance = if (isBlurActive && overWallpaper) wallpaperLuminance else null,
        tintAlpha = tintAlpha.toDouble(),
    )
    // 页面底色亮度：坞是半透明药丸，压在页面底色上。没有壁纸时，坞底下**真实露出的**
    // 就是主题页底，按它判墨（浅底深字、深底白字）。
    val pageBackgroundLuminance = HomeBackgroundModel.relativeLuminance(
        QingyuTheme.scaffoldBackground(isDark),
    )
    // 墨色三分支（判据全在 DockInkRule）：
    // ① **没有壁纸**（纯色 / 纯背景页）→ 按**页面底色**判，绝不能用「壁纸未知→浅墨」兜底；
    // ② 有壁纸 + 玻璃在采样 + 壁纸亮度**未知**（缓存冷 / 异步未到）→ 保守取浅墨，
    //    避免近黑字压在暗 / 黑壁纸上看不见；真值到位后自动精确翻面；
    // ③ 其余（有壁纸且亮度已知，或实体档按主题面）→ 用药丸 + 壁纸合成亮度判。
    val inkState = when {
        !hasWallpaper -> DockInkRule.resolveOpaquePage(pageBackgroundLuminance)
        overWallpaper && isBlurActive && wallpaperLuminance == null ->
            DockInkRule.resolve(0.0, isDarkTheme = isDark)
        else -> DockInkRule.resolve(dockLuminance, isDarkTheme = isDark)
    }
    // 墨色本体：浅墨走主题近白；深墨必须用**近黑令牌** `ON_LIGHT_INK_ARGB`（#1A1A1A，
    // 与首页 chrome 同源），不能再用 `primaryText(dark=false)` 的 #333——压在白底上发灰。
    val baseInk = if (inkState.useLightInk) {
        Color(QingyuTheme.primaryText(dark = true))
    } else {
        Color(HomeBackgroundModel.ON_LIGHT_INK_ARGB)
    }
    // 选中 / 未选中**同墨同色**，只差一点 alpha（选中更实）；选中态由官方指示器胶囊区分。
    val selectedInk = baseInk.copy(alpha = inkState.selectedAlpha)
    val unselectedInk = baseInk.copy(alpha = inkState.unselectedAlpha)

    // 底部内边距的口径在 HomeFloatingMetrics 一份：首页两颗浮钮、可滚动内容都要按
    // 「药丸占用」避让，不能在这里和页面各写一遍（写两遍必然漂）。
    val navBarBottomPadding = WindowInsets.navigationBars
        .only(WindowInsetsSides.Bottom)
        .asPaddingValues()
        .calculateBottomPadding()

    val navigationItems = remember(items) {
        items.map { item ->
            GlassNavigationItem(
                icon = item.icon,
                label = item.label,
                contentDescription = item.contentDescription,
            )
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        // 宽屏时 maxWidthDp 生效，药丸不能再贴着左边、右边留一大片空白。
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GlassNavigationBar(
            items = navigationItems,
            selectedIndex = safeIndex,
            // 点当前项不回调（主屏没换、指示器也不动）；推页条目照常回调，由调用方决定去向。
            // `!hasSelection` 时第一格也必须能点——否则 -1 状态下它永远是「当前项」。
            onSelect = { index ->
                if (!isTab(index)) {
                    onSelect(index)
                } else if (index != safeIndex || !hasSelection) {
                    onSelect(index)
                }
            },
            backdrop = if (isBlurActive) backdrop else null,
            modifier = Modifier
                .padding(
                    bottom = HomeFloatingMetrics
                        .dockBottomPaddingDp(navBarBottomPadding.value)
                        .dp,
                    start = 24.dp,
                    end = 24.dp,
                )
                .widthIn(max = maxWidthDp.dp),
            // 底部 / 左右安全区都在外面算好了：官方不要再叠一层窗口内边距。
            defaultWindowInsetsPadding = false,
            height = GlassDockGeometry.HeightDp.dp,
            alpha = tintAlpha,
            // 选中 / 未选中都走同一条墨色判据；-1 时选中墨色也退回未选中，第一格不亮。
            selectedColor = if (hasSelection) selectedInk else unselectedInk,
            unselectedColor = unselectedInk,
            // -1 时不画指示器：给官方一个透明填充，拖动、松手后仍会回到透明。
            indicatorColor = if (hasSelection) {
                GlassNavigationBarDefaults.indicatorColor()
            } else {
                Color.Transparent
            },
            trailingAction = trailingContent,
        )
    }
}

/** 判断一个颜色够不够暗（用来给墨色与页面底色选深 / 浅主题档）。 */
private fun Color.luminanceIsDark(): Boolean {
    val r = red
    val g = green
    val b = blue
    // Rec.709 相对亮度；这里只需要一个阈值判断，不必走完整的 sRGB 线性化。
    return (0.2126f * r + 0.7152f * g + 0.0722f * b) < 0.5f
}
