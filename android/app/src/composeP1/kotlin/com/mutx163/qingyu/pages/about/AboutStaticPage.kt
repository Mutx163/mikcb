package com.mutx163.qingyu.pages.about

import android.content.ClipData
import com.mutx163.qingyu.components.LocalAppSnackbar
import top.yukonga.miuix.kmp.symbol.toImageVector
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.animation.ValueAnimator
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.derivedStateOf
import com.mutx163.qingyu.components.QingyuBrandGlow
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuCardDefaults
import com.mutx163.qingyu.components.QingyuPageCardMargin
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.components.QingyuSectionTitle
import com.mutx163.qingyu.components.QingyuSheet
import com.mutx163.qingyu.theme.QingyuTheme
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.glass.GlassCardDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Community
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.Import
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.MessagesFill
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Clock
import top.yukonga.miuix.kmp.icon.symbol.Report
import top.yukonga.miuix.kmp.icon.symbol.Update
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun BoxScope.AboutPageGlow(listState: LazyListState) {
    QingyuBrandGlow(
        modifier = Modifier
            .matchParentSize()
            .graphicsLayer {
                val header = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 }
                alpha = when {
                    listState.firstVisibleItemIndex > 0 -> 0f
                    header == null || header.size == 0 -> 1f
                    else -> (1f - listState.firstVisibleItemScrollOffset.toFloat() / header.size).coerceIn(0f, 1f)
                }
            },
        visible = listState.firstVisibleItemIndex == 0,
        fullPage = true,
    )
}

@Composable
fun AboutStaticPage(
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit,
    versionOverride: String? = null,
) {
    val appSnackbar = LocalAppSnackbar.current

    val listState = rememberLazyListState()
    val heroVisible by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
    val sections = aboutInfoSections()
    var infoSheetEntry by remember { mutableStateOf<AboutInfoEntry?>(null) }
    var repositorySheetOpen by remember { mutableStateOf(false) }
    // 退场动画期间保留最后一份非空快照：弹层常驻组合、只翻 show（2026-11-02 弹窗审核 P3，
    // 「条件成立才组合」会让关闭时的下滑退场一次都不播）。
    var lastInfoEntry by remember { mutableStateOf<AboutInfoEntry?>(null) }
    LaunchedEffect(infoSheetEntry) { infoSheetEntry?.let { lastInfoEntry = it } }
    val context = LocalContext.current
    val dark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val pageBackground = Color(QingyuTheme.scaffoldBackground(dark))
    // 品牌区和卡片只采背景，避免采到自身后逐帧叠影；顶栏继续使用骨架的整页采样。
    val glowBackdrop = if (!LocalInspectionMode.current &&
        isRuntimeShaderSupported() && ValueAnimator.areAnimatorsEnabled()
    ) rememberLayerBackdrop(backgroundColor = pageBackground) else null

    QingyuPageScaffold(
        title = if (heroVisible) "" else AboutInfoStrings.aboutTitle,
        onBack = onBack,
        smallTopBar = true,
        background = {
            Box(
                Modifier.matchParentSize()
                    .then(if (glowBackdrop != null) Modifier.layerBackdrop(glowBackdrop) else Modifier)
                    .background(pageBackground),
            ) {
                AboutPageGlow(listState)
            }
        },
    ) {
        Box(Modifier.fillMaxSize()) {
            QingyuPageList(
                innerPadding = innerPadding,
                state = listState,
                scrollBehavior = scrollBehavior,
                // 官方配方：页面横向留白由每个块自己带（Card 12dp），
                // 不在 contentPadding 里加左右内边距——否则滚动条贴不到屏幕边缘。
                horizontalPadding = QingyuPageCardMargin,
                contentPadding = PaddingValues(bottom = AboutPageListBottomPadding),
                verticalArrangement = AboutPageListSpacing,
            ) {
                item(key = "about-hero") {
                    AboutHeader(versionOverride, listState, glowBackdrop)
                }

                // ── 三段列表：一段一张设置组卡（圆角 24），行走官方 ArrowPreference ──
                // （2026-11-03 版面收口：原先一行一张自拼卡、行内 Row+箭头手拼，
                //   与高级选项页的官方 preference 形态不一致。）
                for (section in sections) {
                    // 一组 = 一个 item（官方配方）：标题与卡片之间不再夹一层 12dp 列表间距，
                    // 标题到卡片顶只剩 SmallTitle 自带的 8dp，与 demo 的「段首贴合」一致。
                    item(key = "group-${section.label}") {
                        QingyuSectionTitle(
                            text = section.label,
                            // 列表已统一加 12dp（horizontalPadding = QingyuPageCardMargin），标题这里
                            // 必须只让 16dp，才能和卡内 Preference 的 16dp 落在同一条 28dp 轴线；
                            // 继续用默认 28 ⇒ 12 + 28 = 40，标题比整张卡缩进一格（2026-11-08 修）。
                            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        )
                        QingyuCard(
                            modifier = Modifier.fillMaxWidth().then(
                                if (glowBackdrop != null) Modifier.textureBlur(
                                    backdrop = glowBackdrop,
                                    shape = RoundedCornerShape(QingyuCardDefaults.SettingsGroupCorner),
                                    colors = BlurDefaults.blurColors(),
                                ) else Modifier,
                            ),
                            cornerRadius = QingyuCardDefaults.SettingsGroupCorner,
                            colors = if (glowBackdrop != null) GlassCardDefaults.colors() else CardDefaults.defaultColors(),
                        ) {
                            section.entries.forEach { entry ->
                                AboutEntryRow(
                                    entry = entry,
                                    onClick = {
                                        when (entry.kind) {
                                            // 说明层：页内弹层，不外跳。
                                            AboutEntryKind.POSITIONING,
                                            AboutEntryKind.IMPORT_MIGRATION -> infoSheetEntry = entry
                                            // 仓库说明：页内弹层，含三个动作。
                                            AboutEntryKind.REPOSITORY -> repositorySheetOpen = true
                                            // 其余都是「推一页」，交给壳把它们转成壳页面 id。
                                            else -> onOpenPage(routeOf(entry.kind))
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                // ── 页尾免责声明（2026-11-09 从头部卡移出）──
                item(key = "about-legal") {
                    AboutLegalFooter()
                }
            }
        }
    }

    val renderedInfoEntry = infoSheetEntry ?: lastInfoEntry
    if (renderedInfoEntry != null) {
        AboutInfoSheet(
            show = infoSheetEntry != null,
            entry = renderedInfoEntry,
            onDismiss = { infoSheetEntry = null },
        )
    }
    AboutRepositorySheet(
        show = repositorySheetOpen,
        onDismiss = { repositorySheetOpen = false },
        onOpenMainRepo = { openUrl(context, AboutRepositoryStrings.mainRepoUrl) },
        onOpenWarehouseRepo = { openUrl(context, AboutRepositoryStrings.warehouseRepoUrl) },
        onCopyAddress = {
            copyToClipboard(context, AboutRepositoryStrings.mainRepoUrl)
            appSnackbar.show(AboutRepositoryStrings.copiedAddress)
        },
    )
}

/**
 * 入口种类 → 壳页面 id。
 *
 * 只映射**导航类**入口；说明类（POSITIONING / IMPORT_MIGRATION / REPOSITORY）在上面的 when 里已
 * 就地处理，不会走到这里。
 */
private fun routeOf(kind: AboutEntryKind): String = when (kind) {
    AboutEntryKind.COFFEE -> "a.support"
    AboutEntryKind.FEEDBACK -> "k.feedback"
    AboutEntryKind.UPDATES -> "a.update"
    AboutEntryKind.CHANGELOG -> "a.changelog"
    AboutEntryKind.APP_LOGS -> "h.log"
    AboutEntryKind.CONTRIBUTORS -> "a.contributors"
    AboutEntryKind.OPEN_SOURCE_LICENSES -> "a.licenses"
    // 说明/仓库类不会到这里；给个安全兜底（回关于页自身，绝不崩）。
    AboutEntryKind.POSITIONING,
    AboutEntryKind.IMPORT_MIGRATION,
    AboutEntryKind.REPOSITORY -> "a.about"
}

/**
 * 一行入口：官方 [ArrowPreference] + 行首单色图标。
 *
 * 图标语义仍由模型层给（[AboutInfoEntry.icon]），渲染层只负责翻译成官方矢量；**配色统一**
 * 走官方 demo 的 `onBackground` 单色（`ArrowSection.kt:49-70`），不再逐行取彩豆色
 * （2026-11-09 A 方案：彩豆色亮暗差异过大，五色并排也压不住）。图标外面那圈 8dp 是同一
 * 官方配方的固定间距（不包的话图标贴住标题）。
 */
@Composable
private fun AboutEntryRow(entry: AboutInfoEntry, onClick: () -> Unit) {
    ArrowPreference(
        title = entry.title,
        summary = entry.subtitle.takeIf { it.isNotEmpty() },
        startAction = {
            Box(modifier = Modifier.padding(end = 8.dp)) {
                Icon(
                    imageVector = entry.icon.toMiuixIcon(),
                    // 标题已经把这一行说清楚了，图标只是装饰，读屏不再重复念一遍。
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onBackground,
                )
            }
        },
        onClick = onClick,
    )
}

/** 模型层的语义图标 → 官方图标包里的矢量（模型层不依赖 Compose，翻译只能在渲染层做）。 */
private fun AboutRowIcon.toMiuixIcon(): ImageVector = when (this) {
    AboutRowIcon.FAVORITES -> MiuixIcons.Symbol.Favorites.toImageVector()
    AboutRowIcon.MESSAGES -> MiuixIcons.Symbol.MessagesFill.toImageVector()
    AboutRowIcon.UPDATE -> MiuixIcons.Symbol.Update.toImageVector()
    AboutRowIcon.RECENT -> MiuixIcons.Symbol.Clock.toImageVector()
    AboutRowIcon.NOTES -> MiuixIcons.Symbol.Notes.toImageVector()
    AboutRowIcon.INFO -> MiuixIcons.Symbol.Info.toImageVector()
    AboutRowIcon.IMPORT -> MiuixIcons.Symbol.Import.toImageVector()
    AboutRowIcon.COMMUNITY -> MiuixIcons.Symbol.Community.toImageVector()
    AboutRowIcon.LINK -> MiuixIcons.Symbol.Link.toImageVector()
    AboutRowIcon.REPORT -> MiuixIcons.Symbol.Report.toImageVector()
}

/** 读本机安装版本；读不到返回 null（IDE 预览 / 包信息异常时不画假版本行）。 */
private fun readInstalledVersion(context: Context): String? = runCatching {
    @Suppress("DEPRECATION")
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    val name = info.versionName.orEmpty().trim()
    val code = if (android.os.Build.VERSION.SDK_INT >= 28) {
        info.longVersionCode
    } else {
        @Suppress("DEPRECATION")
        info.versionCode.toLong()
    }
    when {
        name.isNotEmpty() && code > 0 -> AboutInfoStrings.versionLabel("$name ($code)")
        name.isNotEmpty() -> AboutInfoStrings.versionLabel(name)
        code > 0 -> AboutInfoStrings.versionLabel("$code")
        else -> null
    }
}.getOrNull()

@Composable
private fun AboutHeader(versionOverride: String?, listState: LazyListState, backdrop: LayerBackdrop?) {
    val context = LocalContext.current
    val version = remember(context, versionOverride) {
        versionOverride?.let(AboutInfoStrings::versionLabel) ?: readInstalledVersion(context)
    }
    val dark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val scrollProgress = {
        val header = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 }
        when {
            listState.firstVisibleItemIndex > 0 -> 1f
            header == null || header.size == 0 -> 0f
            else -> (listState.firstVisibleItemScrollOffset.toFloat() / header.size).coerceIn(0f, 1f)
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 280.dp)
            .graphicsLayer { translationY = listState.firstVisibleItemScrollOffset.toFloat() }
            .padding(start = 16.dp, end = 16.dp, top = 34.dp, bottom = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(92.dp).graphicsLayer {
                val progress = ((scrollProgress() - 0.35f) / 0.15f).coerceIn(0f, 1f)
                alpha = 1f - progress
                scaleX = 1f - progress * 0.05f
                scaleY = scaleX
            },
        ) {
            AboutAppIconBadge(size = 92.dp)
            if (backdrop != null) {
                Spacer(
                    Modifier.matchParentSize()
                        .graphicsLayer { alpha = 0.14f }
                        .textureBlur(
                            backdrop = backdrop,
                            shape = RoundedCornerShape(26.dp),
                            colors = BlurDefaults.blurColors(),
                        ),
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            AboutInfoStrings.appName,
            style = MiuixTheme.textStyles.title1,
            modifier = Modifier.graphicsLayer {
                val progress = ((scrollProgress() - 0.20f) / 0.15f).coerceIn(0f, 1f)
                alpha = 1f - progress
                scaleX = 1f - progress * 0.05f
                scaleY = scaleX
            }.then(
                if (backdrop != null) Modifier.textureBlur(
                    backdrop = backdrop,
                    shape = RoundedCornerShape(16.dp),
                    colors = BlurDefaults.blurColors(
                        brightness = if (dark) 0.25f else -0.4f,
                        saturation = 1.6f,
                    ),
                    contentBlendMode = BlendMode.DstIn,
                ) else Modifier,
            ),
        )
        if (version != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                version,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.graphicsLayer {
                    val progress = ((scrollProgress() - 0.05f) / 0.15f).coerceIn(0f, 1f)
                    alpha = 1f - progress
                    scaleX = 1f - progress * 0.05f
                    scaleY = scaleX
                },
            )
        }
    }
}

/**
 * 页尾第三方免责声明（2026-11-09 从头部卡移出）。
 *
 * 12sp 是设计指定值：字阶只有 footnote2 11 / footnote1 13 两档，所以从 footnote1 派生并只改
 * 字号——保留用户字重、字族与 appTextScale 的缩放；这一处已在
 * `tool/compose_style_exceptions/about.txt` 登记 R4 例外。左对齐、整宽折行，按法律文本读，
 * 不再居中造成右侧参差。
 */
@Composable
private fun AboutLegalFooter() {
    val dark = isSystemInDarkTheme()
    Text(
        text = AboutInfoStrings.thirdPartyDisclaimer,
        style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
        lineHeight = 18.sp,
        textAlign = TextAlign.Start,
        color = Color(QingyuTheme.secondaryText(dark)),
        modifier = Modifier
            .fillMaxWidth()
            // 列表已带 12dp 页边；再加 16dp 落到卡内文字同一条 28dp 轴线。
            .padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

/**
 * 说明弹层（Dart `_showInfoSheet` + `AboutInfoSheetBody`）：标题 + 若干条正文段落。
 *
 * 与 Dart 一致：正文是**普通段落**（不是一行一张卡），完整折行、可读优先。
 */
@Composable
private fun AboutInfoSheet(
    show: Boolean,
    entry: AboutInfoEntry,
    onDismiss: () -> Unit,
) {
    val dark = isSystemInDarkTheme()
    QingyuSheet(
        show = show,
        title = entry.title,
        onDismissRequest = onDismiss,
        // 内容那 4dp 只是面板内的微调，不足以顶掉套件的 16dp 口径：置 true 会把正文贴到
        // 面板边缘（单边只剩 4dp）。保持 false ⇒ 单边 16 + 4 = 20dp（Dart `HyperosSheetFrame` 是 16）。
        contentPadsHorizontally = false,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = entry.subtitle,
                style = MiuixTheme.textStyles.footnote1,
                color = Color(QingyuTheme.secondaryText(dark)),
            )
            for (bullet in entry.bullets) {
                Text(
                    text = bullet,
                    style = MiuixTheme.textStyles.footnote1,
                    lineHeight = 20.sp,
                    color = Color(QingyuTheme.primaryText(dark)),
                )
            }
        }
    }
}

/**
 * 开源仓库弹层（Dart `_showRepositorySheet`）：地址 + 说明 + 三个动作。
 *
 * 动作按钮用官方 [Button] / [TextButton]，不塞进实心卡片（Dart 注释说明按钮应落在磨砂弹层表面）。
 */
@Composable
private fun AboutRepositorySheet(
    show: Boolean,
    onDismiss: () -> Unit,
    onOpenMainRepo: () -> Unit,
    onOpenWarehouseRepo: () -> Unit,
    onCopyAddress: () -> Unit,
) {
    val dark = isSystemInDarkTheme()
    QingyuSheet(
        show = show,
        title = AboutRepositoryStrings.sheetTitle,
        onDismissRequest = onDismiss,
        // 同 AboutInfoSheet：内容只有 4dp 微调，套件的 16dp 侧边距保留。
        contentPadsHorizontally = false,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = AboutRepositoryStrings.mainRepoUrl,
                style = MiuixTheme.textStyles.footnote1,
                color = Color(QingyuTheme.primaryText(dark)),
            )
            Text(
                text = AboutRepositoryStrings.sheetHint,
                style = MiuixTheme.textStyles.footnote1,
                lineHeight = 20.sp,
                color = Color(QingyuTheme.secondaryText(dark)),
            )
            Button(
                onClick = onOpenMainRepo,
                modifier = Modifier.fillMaxWidth(),
                // Dart `_showRepositorySheet` 里这颗是 `HyperosButton(...)` 默认（primary）；
                // `buttonColors()` 是 secondaryVariant 灰底，主操作会看起来点不动。
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(AboutRepositoryStrings.openGitHubAction)
            }
            RepositorySecondaryButton(
                text = AboutRepositoryStrings.openWarehouseRepoAction,
                onClick = onOpenWarehouseRepo,
            )
            RepositorySecondaryButton(
                text = AboutRepositoryStrings.copyAddress,
                onClick = onCopyAddress,
            )
        }
    }
}

/**
 * 开源仓库弹层的**次级按钮**（打开适配仓 / 复制地址）。
 *
 * 为什么不用 `TextButton`：miuix `TextButton` 其实不是透明文字按钮，它的填充来自
 * `ButtonDefaults.textButtonColors()` 的 `color = secondaryVariant`；本仓 `QingyuPageTheme`
 * 把 `surfaceContainerHigh`（= secondaryVariant 的来源）覆写成了 `card` 色（亮 #FFFFFF / 暗 #2D2D2D），
 * 而 `QingyuSheet` 面板底是 `background`（亮 #F2F2F2 / 暗 #242424）——两者几乎同色，按钮就“融进弹层”。
 *
 * 按 Flutter v2.1.4.1 `_showRepositorySheet` 在磨砂面板上的做法（次级按钮要有可见边界）：
 * **主题 card 底色 + 1dp 主题 outline 描边**，主按钮仍是主色实心，主次一眼可分；官方 `Button` + 主题语义色，不自造控件。
 */
@Composable
private fun RepositorySecondaryButton(text: String, onClick: () -> Unit) {
    val dark = isSystemInDarkTheme()
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = Color(QingyuTheme.outline(dark)),
                shape = RoundedCornerShape(16.dp),
            ),
        colors = ButtonDefaults.buttonColors(
            color = Color(QingyuTheme.card(dark)),
            contentColor = Color(QingyuTheme.primaryText(dark)),
            disabledColor = Color(QingyuTheme.card(dark)),
            disabledContentColor = Color(QingyuTheme.secondaryText(dark)),
        ),
    ) {
        Text(text = text)
    }
}

/** 用系统浏览器打开一个外部链接。 */
private fun openUrl(context: Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}

/** 复制文本到剪贴板。 */
private fun copyToClipboard(context: Context, text: String) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    manager?.setPrimaryClip(ClipData.newPlainText("", text))
}

// ─────────────────────────────────────────────────────────────────────────────
// IDE 预览（2026-11-08，照 ContributorsPage 样板铺）
//
// 只给实现阶段看效果，不进业务路径。三段入口由 `aboutInfoSections()` 现算；版本号生产环境
// 由 PackageManager 现读，Preview 读不到真值，统一用 [PreviewVersion] 注入（否则版本行整行不画，
// 评审看不到真实高度）。渲染层拿到的只有两个回调，所以只铺外观三档：
//   · 亮色 / 暗色 —— 暗色档防「白字落在白卡片上」（壳用无参 MiuixTheme，页面取色却走
//     isSystemInDarkTheme()，历史上真出现过）；
//   · 大字号 —— 行内文案 11 / 17 字的折行点，只在字被放大后才暴露。
//
// 固定写法同 ContributorsPage：主题一律包 QingyuPageTheme(isDark = …)、字号走 textScale
//（不用 @Preview(fontScale = …)）、宽度按 400dp。
// ─────────────────────────────────────────────────────────────────────────────

/**
 * 预览用假版本号：Preview 里 PackageManager 读不到真实包信息，不注入就会把版本行整行省掉，
 * 评审时看不到真实高度。取一个真实长度的版本串，三档共用。
 */
private const val PreviewVersion = "2.1.4-1 (100140)"

/** 一档预览的公共身体：只翻外观档位。 */
@Composable
private fun PreviewAboutStaticPage(
    dark: Boolean = false,
    textScale: Float = 1f,
) {
    QingyuPageTheme(isDark = dark, textScale = textScale) {
        AboutStaticPage(
            onBack = {},
            onOpenPage = {},
            versionOverride = PreviewVersion,
        )
    }
}

@Suppress("unused")
@Preview(name = "1 亮色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun AboutStaticPagePreviewLight() {
    PreviewAboutStaticPage()
}

@Suppress("unused")
@Preview(name = "2 暗色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun AboutStaticPagePreviewDark() {
    PreviewAboutStaticPage(dark = true)
}

@Suppress("unused")
@Preview(name = "3 大字号 1.3", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun AboutStaticPagePreviewLargeText() {
    PreviewAboutStaticPage(textScale = 1.3f)
}
