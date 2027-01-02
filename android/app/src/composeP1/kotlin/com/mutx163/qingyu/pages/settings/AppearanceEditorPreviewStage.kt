package com.mutx163.qingyu.pages.settings

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuCardDefaults
import com.mutx163.qingyu.components.QingyuColorChipSize
import com.mutx163.qingyu.components.QingyuColorChips
import com.mutx163.qingyu.components.QingyuPageCardMargin
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageScaffold
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.components.QingyuPreviewCutout
import com.mutx163.qingyu.components.QingyuSectionGap
import com.mutx163.qingyu.components.QingyuSectionTitle
import com.mutx163.qingyu.pages.about.AboutUpdatePageStrings
import com.mutx163.qingyu.pages.guide.GuideSettingsMapping
import com.mutx163.qingyu.pages.guide.GuideSettingsPatch
import com.mutx163.qingyu.pages.guide.GuideSettingsSnapshot
import com.mutx163.qingyu.pages.guide.GuideStrings
import com.mutx163.qingyu.pages.guide.GuideThemeMode
import com.mutx163.qingyu.pages.timetable.day.calculateCardInk
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.nav.core.NavCornerClipMode
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun FirstRunAppearanceContent(
    settings: GuideSettingsSnapshot,
    seedColor: String,
    onChange: (GuideSettingsPatch) -> Unit,
    onSkip: () -> Unit,
    onApply: () -> Unit,
    onWallpaper: () -> Unit,
    materialPreview: @Composable (solid: Boolean) -> Unit,
    menuPreview: @Composable (grid: Boolean) -> Unit,
    bottomPanelFraction: Float = 0f,
    preview: @Composable () -> Unit,
) {
    val config = LocalContext.current.resources.configuration
    val listState = rememberLazyListState()
    LaunchedEffect(bottomPanelFraction) {
        if (bottomPanelFraction > 0f) listState.scrollToItem(0)
    }
    val dark = when (settings.themeMode) {
        GuideThemeMode.SYSTEM -> (config.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        GuideThemeMode.LIGHT -> false
        GuideThemeMode.DARK -> true
    }
    QingyuPageTheme(isDark = dark, seedColor = seedColor) {
        QingyuPageScaffold(
            title = GuideStrings.guidePersonalizePageTitle.text,
            onBack = onSkip,
            smallTopBar = true,
            actions = {
                Button(
                    onClick = onSkip,
                    insideMargin = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(color = Color.Transparent),
                ) {
                    Text(
                        AboutUpdatePageStrings.laterAction,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                }
            },
            bottomBar = {
                Button(
                    onClick = onApply,
                    modifier = Modifier.fillMaxWidth()
                        .background(MiuixTheme.colorScheme.background)
                        .navigationBarsPadding()
                        .padding(QingyuPageCardMargin),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(SettingsStrings.themeApply.text, color = calculateCardInk(MiuixTheme.colorScheme.primary))
                }
            },
        ) {
            QingyuPageList(
                innerPadding = innerPadding,
                state = listState,
                scrollBehavior = scrollBehavior,
                horizontalPadding = QingyuPageCardMargin,
                verticalArrangement = Arrangement.spacedBy(QingyuSectionGap),
            ) {
                item {
                    val visibleHeight = config.screenHeightDp.dp * (1f - bottomPanelFraction)
                    val previewHeight = minOf(307.dp, (visibleHeight - innerPadding.calculateTopPadding() - 16.dp).coerceAtLeast(0.dp))
                    BoxWithConstraints(Modifier.fillMaxWidth().height(previewHeight)) {
                        QingyuPreviewCutout(
                            contentWidth = maxWidth, contentHeight = maxHeight,
                            fitToBox = true, isolateGestures = false, content = preview,
                        )
                    }
                }
                item {
                    QingyuCard {
                        SwitchPreference(
                            title = SettingsStringsExt2.glassDockCustomizeSectionTitle.text,
                            summary = SettingsStringsExt2.homeNavigationFormGlassDockSubtitle.text,
                            checked = settings.bottomBarEnabled,
                            onCheckedChange = { onChange(GuideSettingsPatch.BottomBarEnabled(it)) },
                        )
                    }
                }
                item {
                    QingyuCard(insideMargin = QingyuCardDefaults.ContentInsideMargin) {
                        val seeds = GuideSettingsMapping.seedOptions().associate { it.hex to it.label }
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                GuideStrings.guidePersonalizeSeedColorTitle.text,
                                modifier = Modifier.weight(1f),
                                style = MiuixTheme.textStyles.body1,
                            )
                            Text(
                                seeds.getValue(settings.seedHex),
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        QingyuColorChips(
                            colors = seeds.keys.toList(),
                            selectedHex = settings.seedHex,
                            onSelect = { onChange(GuideSettingsPatch.SeedColor(it)) },
                            size = QingyuColorChipSize.Settings,
                            contentDescriptionFor = seeds::getValue,
                        )
                        FirstRunOptions(
                            title = GuideStrings.guidePersonalizeThemeModeTitle.text,
                            labels = listOf(
                                GuideStrings.themeModeSystem.text,
                                GuideStrings.themeModeLight.text,
                                GuideStrings.themeModeDark.text,
                            ),
                            selectedIndex = settings.themeMode.ordinal,
                        ) { onChange(GuideSettingsPatch.ThemeMode(GuideThemeMode.entries[it])) }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FirstRunVisualOptions(
                            modifier = Modifier.weight(1f),
                            title = GuideStrings.frostedGlassModeLabel.text,
                            labels = listOf(GuideStrings.frostedGlassModeLiquid.text, GuideStrings.guidePersonalizeVisualEffectSolid.text),
                            selectedIndex = if (settings.materialSolid) 1 else 0,
                            onSelect = { onChange(GuideSettingsPatch.MaterialSolid(it == 1)) },
                        ) { materialPreview(it == 1) }
                        FirstRunVisualOptions(
                            modifier = Modifier.weight(1f),
                            title = GuideStrings.guidePersonalizeMenuStyleTitle.text,
                            labels = listOf(GuideStrings.homeMenuStyleList.text, GuideStrings.homeMenuStyleGrid.text),
                            selectedIndex = if (settings.homeMenuGrid) 1 else 0,
                            onSelect = { onChange(GuideSettingsPatch.HomeMenuGrid(it == 1)) },
                        ) { menuPreview(it == 1) }
                    }
                }
                item {
                    QingyuCard {
                        ArrowPreference(
                            title = SettingsStringsExt1.homePageWallpaperTitle.text,
                            onClick = onWallpaper,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FirstRunVisualOptions(
    title: String,
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    sample: @Composable (Int) -> Unit,
) {
    Column(modifier) {
        QingyuSectionTitle(title, insideMargin = PaddingValues(start = 4.dp, bottom = 8.dp))
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            labels.forEachIndexed { index, label ->
                val chosen = index == selectedIndex
                QingyuCard(
                    modifier = Modifier.weight(1f)
                        .border(
                            width = 1.dp,
                            color = if (chosen) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(16.dp),
                        ),
                ) {
                    Box {
                        Column(Modifier.clearAndSetSemantics {}) {
                            BoxWithConstraints(Modifier.fillMaxWidth().height(82.dp)) {
                                val scale = maxWidth / 320.dp
                                ScaledFullScreenPage(scale, 320.dp, 82.dp / scale) { sample(index) }
                            }
                            Text(
                                label, modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 10.dp),
                                style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                            )
                        }
                        if (chosen) Icon(
                            MiuixIcons.Symbol.Ok.toImageVector(), null,
                            Modifier.align(Alignment.TopEnd).padding(4.dp).size(14.dp), tint = MiuixTheme.colorScheme.primary,
                        )
                        Button(
                            onClick = { onSelect(index) },
                            modifier = Modifier.matchParentSize().semantics { role = Role.RadioButton; selected = chosen },
                            colors = ButtonDefaults.buttonColors(color = Color.Transparent),
                            insideMargin = PaddingValues(0.dp),
                        ) { Text(label, color = Color.Transparent) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FirstRunOptions(
    title: String,
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    QingyuSectionTitle(title, insideMargin = PaddingValues(top = 16.dp, bottom = 8.dp))
    Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val chosen = selectedIndex == index
            val colors = MiuixTheme.colorScheme
            Button(
                onClick = { onSelect(index) },
                modifier = Modifier.weight(1f).fillMaxHeight().semantics {
                    role = Role.RadioButton
                    selected = chosen
                },
                minHeight = 48.dp,
                insideMargin = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                colors = ButtonDefaults.buttonColors(
                    color = when (chosen) {
                        true -> colors.primary.copy(alpha = 0.14f)
                        false -> colors.surface
                    },
                ),
            ) {
                Text(
                    text = label,
                    modifier = Modifier.weight(1f, fill = false).padding(horizontal = 2.dp),
                    style = MiuixTheme.textStyles.body2,
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                )
                if (chosen) {
                    Icon(MiuixIcons.Symbol.Ok.toImageVector(), null, Modifier.size(16.dp), tint = colors.onSurface)
                }
            }
        }
    }
}

/**
 * 外观编辑页预览区：真首页按整屏排版后等比缩进卡片；可选在卡片里
 * 重放一次页面转场（默认关，见 [APPEARANCE_EDITOR_TRANSITION_PREVIEW_ENABLED]）。
 *
 * ## 重放（默认关）是什么
 *
 * 打开时重放的是官方 `miuix-nav` 的 `NavDisplay`：
 *
 * * 转场几何与全站其它页面**同一套**（`NavTransitions.MiuixDefault`）；
 * * 前缘圆角「洞」由官方 `NavDisplayEffects` 的 `cornerClipMode = Leading` 提供，
 *   半径按缩尺比收小（[AppearanceEditorTransitionSpec.previewNotchRadiusDp]）；
 * * 被覆盖的那一屏是**真首页缩尺树**（宿主注入的 `preview` 槽），上层是外观编辑页
 *   自己的暗底 + 官方 chrome（`AppearanceEditorTopChrome` / `AppearanceEditorBottomChrome`
 *   按同一缩放比排进整屏 1:1 的盒子里）。
 *
 * 它是**对照工具**：卡片里发生的事与真机页面进出同源（同一份官方转场、同一份真内容），
 * 只是整体缩到了卡片大小。但它演示的是「官方滑动 + 旧的前缘圆角」，与 Dart 出货形态
 * （直角、无洞）不一致；放在出货页里会被读成「预览里多出一个页面」（2026-11-01 用户反馈），
 * 所以默认关闭，只在 L4 对照转场几何时打开。
 *
 * ## 与 Dart 的关系（先读，别误判）
 *
 * * Dart 本页的入场 / 退场是**缩放转场**（首页缩进卡片、退出再长回全屏），不是滑动；
 *   miuix-nav v1 没有缩放 / 共享元素预设，自动转场也无法按页覆盖（壳属于 Lead），
 *   所以 Kotlin 壳里这一页实际走的是官方滑动转场。打开重放时演示的就是**这条真实路径**。
 * * Dart 出货态的「前缘圆角」是**关闭**的（[AppearanceEditorTransitionSpec.NOTCH_SHIPPED_ENABLED]
 *   = false，直角、没有洞）；重放里把洞打开（[NOTCH_PREVIEW_ENABLED]）只为看清官方切口形态。
 * * 重放只影响这一页的预览区：它有自己的返回栈与 `NavDisplay`，不碰壳的全站转场。
 *
 * ## 开关
 *
 * [APPEARANCE_EDITOR_TRANSITION_PREVIEW_ENABLED] 是总开关（[AppearanceEditorScreen] 的
 * `enableTransitionPreview` 参数默认取它）。关掉时预览区就是纯静态缩尺卡，不建嵌套 `NavDisplay`。
 */

/**
 * 预览区转场重放的总开关（编译期常量；关掉后不建嵌套 `NavDisplay`）。
 *
 * **2026-11-01 起默认关**：用户真机看到「预览里又冒出一个编辑页、从右滑进来自动滑出去」，
 * 读成 bug。重放演示的是**官方滑动转场 + 旧的前缘圆角「洞」**，而 Dart 出货态早就把洞
 * 关掉了（[AppearanceEditorTransitionSpec.NOTCH_SHIPPED_ENABLED] = false），壳的真实转场
 * 用户进页时已经亲眼看了一遍 —— 在预览里再演一次只会造成「两个页面」的错觉。
 * 打开它只用于 L4 对照转场几何，不是出货形态。
 */
internal const val APPEARANCE_EDITOR_TRANSITION_PREVIEW_ENABLED = false

/**
 * 进页后等多久开始重放（毫秒）。
 *
 * 必须大于壳的页面转场时长（`NavTransitions.MiuixDefault` 程序化一步约 500ms，
 * 且会按用户「动效速度」放大），否则重放会叠在真实转场上、读成两次动画。
 */
internal const val APPEARANCE_EDITOR_REPLAY_START_DELAY_MS = 900L

/** 上层页面停稳后停留多久再退回（毫秒）。给用户看清「洞收掉、页面盖满」。 */
internal const val APPEARANCE_EDITOR_REPLAY_HOLD_MS = 500L

/** 演示用的两条返回栈路由（纯内存栈，不要求 @Serializable）。 */
private object AppearanceReplayBase : NavKey

private object AppearanceReplayEditor : NavKey

/**
 * 预览区舞台。
 *
 * @param dayView 缩尺首页看日课表还是周课表（只动预览，不写回真实浏览状态）。
 * @param scale 整屏 → 卡片的缩放比（[AppearanceEditorCardBox.scale]）。
 * @param screenWidth / screenHeight 整屏逻辑尺寸：缩尺首页按这个尺寸 1:1 排版。
 * @param topInset / bottomInset 系统栏高度：迷你 chrome 也要按同一套边距排。
 * @param replayTransition 是否重放转场；false 时只画静态缩尺卡。
 * @param preview 宿主注入的真课表页（日 / 周由 [dayView] 选）。
 */
@Composable
internal fun AppearanceEditorPreviewStage(
    dayView: Boolean,
    scale: Float,
    screenWidth: Dp,
    screenHeight: Dp,
    topInset: Dp,
    bottomInset: Dp,
    replayTransition: Boolean,
    glassSurfacesEnabled: Boolean = true,
    modifier: Modifier = Modifier,
    preview: @Composable (dayView: Boolean, glassSurfacesEnabled: Boolean) -> Unit,
) {
    // 外观编辑显示整屏缩略图，输入统一在舞台拦截；引导短窗口由 FirstRunAppearanceContent 承载。
    Box(modifier = modifier.consumeAllPointerEvents()) {
        if (replayTransition) {
            AppearanceTransitionReplay(
                dayView = dayView,
                scale = scale,
                screenWidth = screenWidth,
                screenHeight = screenHeight,
                topInset = topInset,
                bottomInset = bottomInset,
                glassSurfacesEnabled = glassSurfacesEnabled,
                preview = preview,
            )
        } else {
            ScaledFullScreenPage(
                scale = scale,
                screenWidth = screenWidth,
                screenHeight = screenHeight,
            ) {
                preview(dayView, glassSurfacesEnabled)
            }
        }
    }
}

/**
 * 静态缩尺：把 [screenWidth] × [screenHeight] 的整屏页面按 [scale] 画进卡片。
 *
 * 缩放在**绘制层**完成（`graphicsLayer`），不改子树任何一次 layout/measure ——
 * 这是「原样缩小」而不是「另排一套小屏布局」的根（外壳拿到的约束仍是整屏尺寸）。
 *
 * ⚠️ **不能用 `Modifier.requiredSize(整屏)` 再套 `graphicsLayer`**（2026-11-01 真机
 * 事故）：整屏页面比卡片大，`requiredSize` 遇到「内容超出父约束」时会把**上报尺寸
 * 收缩到父约束**、并把超出的内容**居中**（Compose 的 `Placeable.apparentToRealOffset`）。
 * 居中量 = (卡片 − 整屏) / 2，而卡片本身就是略缩并居中于屏幕的 —— 两者相消后页面左上角
 * 正好落回**屏幕**左上角，卡片这个窗口只看见页面右下角一块：标题行 / 星期栏 / 时间列 /
 * 左侧几列全被裁掉，「回本周」浮钮跑到卡片左半边。见 [fullScreenPageScaled]。
 */
@Composable
private fun ScaledFullScreenPage(
    scale: Float,
    screenWidth: Dp,
    screenHeight: Dp,
    content: @Composable () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fullScreenPageScaled(scale, screenWidth, screenHeight)) {
            content()
        }
    }
}

/**
 * 让内容按整屏尺寸 1:1 排版、再按 [scale] 缩进父容器，并**钉在父容器左上角**。
 *
 * 这里必须是自定义布局，不能用 `requiredSize`：
 *
 * * 内容（整屏 400×866dp）比父容器（卡片约 284×614dp）大；
 * * `requiredSize` 的语义是「父约束不生效」，但父布局只看到**收缩后**的尺寸，超出的
 *   那一截被**居中**（`Placeable.apparentToRealOffset`）；
 * * 于是页面的左上角被推出去 (卡片 − 整屏)/2 —— 数值上恰好等于卡片自身在屏幕上的偏移，
 *   看起来就是「预览里显示的是整页的右下角一块」。
 *
 * 改用 `layout`：内容仍拿固定的整屏约束（保证 1:1 排版），但**原样上报父给尺寸**、
 * 页面 `place(0, 0)`。上报更大的尺寸会重新触发上面那套收缩 + 居中，所以这里绝不能
 * 报页面尺寸。
 */
private fun Modifier.fullScreenPageScaled(
    scale: Float,
    screenWidth: Dp,
    screenHeight: Dp,
): Modifier = layout { measurable, constraints ->
    val pageWidthPx = screenWidth.roundToPx()
    val pageHeightPx = screenHeight.roundToPx()
    val placeable = measurable.measure(Constraints.fixed(pageWidthPx, pageHeightPx))
    // 上报父给的尺寸；父约束无界时（例如将来被放进 LazyColumn）退回页面尺寸，
    // 不能把 `Int.MAX_VALUE` 当节点尺寸报上去（2026-11-01 审计）。
    layout(
        width = if (constraints.hasBoundedWidth) constraints.maxWidth else pageWidthPx,
        height = if (constraints.hasBoundedHeight) constraints.maxHeight else pageHeightPx,
    ) {
        placeable.place(0, 0)
    }
}.graphicsLayer {
    scaleX = scale
    scaleY = scale
    transformOrigin = TransformOrigin(0f, 0f)
}

/**
 * 嵌套的官方导航：底层 = 真首页缩尺，顶层 = 迷你外观编辑页。
 *
 * 进页后等 [APPEARANCE_EDITOR_REPLAY_START_DELAY_MS] 再 push，停
 * [APPEARANCE_EDITOR_REPLAY_HOLD_MS] 后 pop —— 一次完整的「进页 / 退页」。
 * 只播一次（[played]），之后预览区就是静止的缩尺首页。
 */
@Composable
private fun AppearanceTransitionReplay(
    dayView: Boolean,
    scale: Float,
    screenWidth: Dp,
    screenHeight: Dp,
    topInset: Dp,
    bottomInset: Dp,
    glassSurfacesEnabled: Boolean = true,
    preview: @Composable (dayView: Boolean, glassSurfacesEnabled: Boolean) -> Unit,
) {
    val backStack = remember { navBackStackOf(AppearanceReplayBase) }
    var played by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (played) return@LaunchedEffect
        played = true
        delay(APPEARANCE_EDITOR_REPLAY_START_DELAY_MS)
        if (backStack.size == 1) {
            backStack.add(AppearanceReplayEditor)
        }
        delay(APPEARANCE_EDITOR_REPLAY_HOLD_MS)
        if (backStack.lastOrNull() == AppearanceReplayEditor) {
            backStack.removeLastOrNull()
        }
    }

    // 洞半径按缩尺比收小：预览里的一屏 = 真机一屏 × scale（见
    // AppearanceEditorTransitionSpec.previewNotchRadiusDp 的注释）。
    val notchRadius = appearanceEditorPreviewNotchRadius(scale)
    val effects = remember(notchRadius) {
        NavDisplayEffects(
            // 预览默认把 Dart 出货态关掉的洞**开出来**，方便看清官方切口形态；
            // 改成 NOTCH_PREVIEW_ENABLED = false 即与出货一致（直角、无洞）。
            enableCornerClip = AppearanceEditorTransitionSpec.NOTCH_PREVIEW_ENABLED,
            cornerClipRadius = notchRadius,
            cornerClipMode = NavCornerClipMode.Leading,
            // 压暗上限与 Dart 同值（hyperos_miuix_spec.dart:766）。
            dimAmount = AppearanceEditorTransitionSpec.DIM_AMOUNT,
            // 洞后面露出的就是被覆盖页自己的像素；这层底色只在卡片边界外/过渡边缘兜底，
            // 必须与整页暗底同值，否则接管那一帧会闪一下（Dart 同一条契约）。
            backdropColor = AppearanceEditorScrim,
        )
    }

    NavDisplay(
        backStack = backStack,
        modifier = Modifier.fillMaxSize(),
        onBack = {
            // 演示自己的栈：若这次系统返回落到嵌套显示上，只退掉演示这一层；
            // 没落到这里时仍由外层页面的 BackHandler 处理（= 取消本页）。
            if (backStack.size > 1) backStack.removeLastOrNull()
        },
        transition = NavTransitions.MiuixDefault,
        effects = effects,
    ) {
        entry<AppearanceReplayBase> {
            ScaledFullScreenPage(
                scale = scale,
                screenWidth = screenWidth,
                screenHeight = screenHeight,
            ) {
                preview(dayView, glassSurfacesEnabled)
            }
        }
        entry<AppearanceReplayEditor> {
            MiniAppearanceEditorPage(
                dayView = dayView,
                scale = scale,
                screenWidth = screenWidth,
                screenHeight = screenHeight,
                topInset = topInset,
                bottomInset = bottomInset,
            )
        }
    }
}

/**
 * 演示里的上层页面：外观编辑页的**暗底 + 上下 chrome**，按整屏 1:1 排好后同比缩进卡片。
 *
 * 不再套一层缩尺预览卡（那会递归）；它要说明的只是「转场里上层页面是什么样子」。
 * chrome 用的是本页真实组件，不是另画的近似件——所以字号、胶囊、圆钮、分段全都与真页一致。
 */
@Composable
private fun MiniAppearanceEditorPage(
    dayView: Boolean,
    scale: Float,
    screenWidth: Dp,
    screenHeight: Dp,
    topInset: Dp,
    bottomInset: Dp,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            // 洞裁的是这一层的边（entry 边界 = 卡片大小），所以底色必须画在这里。
            .background(AppearanceEditorScrim),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                // 与 [ScaledFullScreenPage] 同一条：整屏 1:1 排版、钉在卡片左上角再缩放
                // （不能用 `requiredSize`，它会把超出卡片的内容居中，见 [fullScreenPageScaled]）。
                modifier = Modifier
                    .fullScreenPageScaled(scale, screenWidth, screenHeight)
                    .background(AppearanceEditorScrim),
            ) {
                AppearanceEditorTopChrome(
                    dayView = dayView,
                    onDayViewChange = {},
                    onCancel = {},
                    onDone = {},
                    topInset = topInset,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
                AppearanceEditorBottomChrome(
                    onAdjustWallpaper = {},
                    onMaterial = {},
                    bottomInset = bottomInset,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}

/**
 * 当前预览的缩放比与屏幕圆角（给调用方在组合外算洞半径用；避免两处各写一遍乘法）。
 *
 * 与 [AppearanceEditorTransitionSpec.previewNotchRadiusDp] 同一口径。
 */
internal fun appearanceEditorPreviewNotchRadius(scale: Float): Dp =
    AppearanceEditorTransitionSpec.previewNotchRadiusDp(
        deviceCornerRadiusDp = AppearanceEditorTransitionSpec.SCREEN_CORNER_FALLBACK_DP,
        scale = scale,
    ).dp
