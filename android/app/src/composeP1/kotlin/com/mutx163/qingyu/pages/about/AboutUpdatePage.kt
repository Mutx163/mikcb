package com.mutx163.qingyu.pages.about

import android.animation.ValueAnimator
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.mutx163.qingyu.components.LocalQingyuBackButtonGlass
import com.mutx163.qingyu.components.QingyuBackIconButton
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuCardDefaults
import com.mutx163.qingyu.components.QingyuPageCardMargin
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.components.QingyuGlassIconButton
import com.mutx163.qingyu.components.QingyuLoadingProgressBar
import com.mutx163.qingyu.components.QingyuSectionTitle
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.rememberShellShouldShowBackButton
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.infra.AppReleaseInfo
import com.mutx163.qingyu.infra.AppUpdateCheckResult
import com.mutx163.qingyu.infra.AppUpdateDownloadChannel
import com.mutx163.qingyu.infra.getEffectiveDownloadUrl
import com.mutx163.qingyu.infra.getSystemDownloaderUrl
import com.mutx163.qingyu.infra.releaseListUrlFor
import com.mutx163.qingyu.theme.QingyuIconColors
import com.mutx163.qingyu.theme.QingyuTheme
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.material.RuntimeShader
import top.yukonga.miuix.kmp.material.asBrush
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale

/** 下载进行时的 UI 快照（宿主每帧喂入）。 */
data class AboutUpdateDownloadUi(
    val downloadedBytes: Long,
    val totalBytes: Long?,
    val cancelling: Boolean = false,
)

/**
 * 版本更新页 · Compose 渲染层（2026-12-29 落地「精修 A」方案）。
 *
 * 当前版面骨架：
 * - 顶部保留两颗玻璃圆钮（左返回 / 右高级选项），不画折叠顶栏、不给列表挂 `scrollBehavior`
 *   （2026-11-10 真机事故根因：`MiuixScrollBehavior` 无顶栏时 `heightOffsetLimit` 停在默认值，
 *   会把向上滚动整段吃掉；守卫 `FoldBehaviorNeedsTopBarGuardTest` 钉着）。
 * - 展示区：应用图标 + 软件名 + 当前版本，背后一层 [UpdateBrandGlow] 局部流光；状态句
 *   （「发现新版本 …」或绿点「已是最新版本」）直接排在流光下，不包状态白卡。
 * - 按钮组：药丸形主按钮（有更新才出）+ 药丸形次按钮（重新检查 / 查看 Release）放在卡片外，
 *   横向与下方 24dp「更新说明」卡严格对齐；「已是最新」不再把结论塞进右侧灰胶囊。
 * - 更新说明：直接全量展开共享 `ReleaseNotesGroupedEntries` 完整分组列表，不做折叠、
 *   不提供收起按钮（用户 2026-12-29 拍板：下面没有其他内容，收起没有意义）。
 *
 * 下载执行在宿主 [AboutUpdateHostPage] 与 [UpdateDownloadHandle]；本文件只画界面，
 * 下载中的进度通过 [DownloadProgressDialog]（`GlassDialog` + [QingyuLoadingProgressBar]）呈现。
 */

@Composable
fun AboutUpdatePage(
    onBack: () -> Unit,
    packageInfoAvailable: Boolean = false,
    checking: Boolean = true,
    result: AppUpdateCheckResult? = null,
    settings: AppUpdateSettings = AppUpdateSettings(),
    appName: String = "",
    download: AboutUpdateDownloadUi? = null,
    onRefresh: () -> Unit = {},
    onOpenAdvancedOptions: () -> Unit = {},
    onOpenUrl: (String?) -> Unit = {},
    onInAppDownload: (url: String, expectedApkSha256: String?, fallbackUrl: String?) -> Unit = { _, _, _ -> },
    onSystemDownload: (url: String, expectedApkSha256: String?) -> Unit = { _, _ -> },
    onSystemDownloadUnavailable: () -> Unit = {},
    onCancelDownload: () -> Unit = {},
) {
    val phase = resolveAboutUpdatePagePhase(packageInfoAvailable, checking, result)
    QingyuPageTheme {
        val dark = isSystemInDarkTheme()
        val colors = MiuixTheme.colorScheme
        // 本页**不向列表挂折叠行为**（`rememberQingyuScrollBehavior()` 已删，2026-11-10）：
        // 本页没有 `TopAppBar`，`MiuixScrollBehavior` 的 `TopAppBarState.heightOffsetLimit`
        // 会停在默认 `-Float.MAX_VALUE`，于是它的 `onPreScroll` 把每一段向上滚动都当成
        // 「收起（不存在的）大标题」整段吃掉 —— 展开更新说明后整页就滑不动了。
        // 没有栏可折，就不该建这个行为：列表不传 `scrollBehavior`（套件默认 null）。
        // 这一页**不画顶栏**：没有标题、没有栏底、没有毛玻璃。
        // 只有两颗胶囊浮在状态栏下面，页面内容直接在它们下面开始。
        // 背景的蓝白渐变画在**最底层、不随内容滚动**（之前它做了列表的第一项，
        // 一滑就被推走，看起来就是“壁纸在跟着动”）。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(QingyuTheme.scaffoldBackground(dark))),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to colors.primary.copy(alpha = 0.10f),
                            0.28f to colors.primary.copy(alpha = 0.045f),
                            0.65f to Color.Transparent,
                        ),
                    ),
            )
            Column(modifier = Modifier.fillMaxSize()) {
                // 顶栏两枚按钮用全站同一套：返回键 [QingyuBackIconButton]、右上动作键
                // [QingyuGlassIconButton]，都是圆底玻璃钮。
                // 骨架默认只在内容压到栏下时才给返回键长圆底；本页没有栏，就显式把
                // `LocalQingyuBackButtonGlass` 置 true，让左边与右边从一开始就是同一颗圆钮。
                //
                // 返回键的**显隐**走全站唯一判据（与 `QingyuPageScaffold` 同一条）：
                // 从首页八宫格进入时壳把本页标成顶级目的地 ⇒ 不画返回胶囊；从关于页
                // 等嵌套路径进入时照常画。左右两侧统一 8dp：原先 start=4 / end=8，
                // 两颗同尺寸玻璃钮离屏幕边缘差 4dp（2026-11-10 用户实报）。
                CompositionLocalProvider(LocalQingyuBackButtonGlass provides true) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .padding(start = 8.dp, top = 4.dp, end = 8.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // 写法与 `RootEntryBackGuardTest` 对「手拼顶栏页」的期望一致：
                        // 直接在 if 里调唯一取法（该守卫若将来把本页加进名单，不会因写法不合而红）。
                        if (rememberShellShouldShowBackButton()) {
                            QingyuBackIconButton(onBack = onBack)
                        } else {
                            // 顶级目的地：不画返回胶囊，但**占住同尺寸空位**——
                            // `Row` 是 `SpaceBetween`，只剩一个子项时右上那颗会贴到左边。
                            Spacer(Modifier.size(44.dp))
                        }
                        QingyuGlassIconButton(
                            onClick = onOpenAdvancedOptions,
                            contentDescription = AboutUpdatePageStrings.advancedOptionsTitle,
                            icon = MiuixIcons.Symbol.Tune.toImageVector(),
                        )
                    }
                }

                val contentInsets = PaddingValues(
                    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                )
                when (phase) {
                    AboutUpdatePagePhase.CHECKING -> AboutUpdateCheckingView(
                        appName = appName,
                        innerPadding = contentInsets,
                    )

                    AboutUpdatePagePhase.CHECK_FAILED -> AboutUpdateCheckFailedView(
                        appName = appName,
                        innerPadding = contentInsets,
                        onRefresh = onRefresh,
                        onOpenAdvancedOptions = onOpenAdvancedOptions,
                    )

                    AboutUpdatePagePhase.READY -> AboutUpdateReadyView(
                        innerPadding = contentInsets,
                        appName = appName,
                        result = result!!,
                        settings = settings,
                        onRefresh = onRefresh,
                        onOpenUrl = onOpenUrl,
                        onInAppDownload = onInAppDownload,
                        onSystemDownload = onSystemDownload,
                        onSystemDownloadUnavailable = onSystemDownloadUnavailable,
                    )
                }
            }

            if (download != null) {
                DownloadProgressDialog(download = download, onCancel = onCancelDownload)
            }
        }
    }
}

@Composable
private fun AboutUpdateCheckingView(appName: String, innerPadding: PaddingValues) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier = Modifier.fillMaxSize().padding(innerPadding),
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            UpdateBrandGlow(modifier = Modifier.matchParentSize())
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AboutAppIconBadge(size = 84.dp)
                if (appName.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = appName,
                        style = MiuixTheme.textStyles.title2.shiftWeight(QingyuWeightDelta.MEDIUM),
                        color = colors.onSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // 「检查中」保留发布版「图标 + 名称 + 文案、不画转圈」的口径（2026-11-10 拍板），
                // 只把背后的静态底换成与展示区一致的柔光。
                Spacer(Modifier.height(10.dp))
                Text(
                    text = AboutUpdatePageStrings.checkingForUpdate,
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun AboutUpdateCheckFailedView(
    appName: String,
    innerPadding: PaddingValues,
    onRefresh: () -> Unit,
    onOpenAdvancedOptions: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            UpdateBrandGlow(modifier = Modifier.matchParentSize())
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AboutAppIconBadge(size = 84.dp)
                if (appName.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = appName,
                        style = MiuixTheme.textStyles.title2.shiftWeight(QingyuWeightDelta.MEDIUM),
                        color = colors.onSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(20.dp))
                Text(
                    text = AboutUpdateStrings.checkFailedTitle,
                    style = MiuixTheme.textStyles.title3.shiftWeight(QingyuWeightDelta.MEDIUM),
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = QingyuPageCardMargin),
        ) {
            UpdatePillButton(
                text = AboutUpdateStrings.retryAction,
                onClick = onRefresh,
                primary = true,
            )
            Spacer(Modifier.height(10.dp))
            UpdatePillButton(
                text = AboutUpdatePageStrings.mirrorSectionTitle,
                onClick = onOpenAdvancedOptions,
                primary = false,
            )
        }
    }
}

/**
 * 精修 A 的就绪态：流光展示区（Logo + 软件名 + 当前版本 + 状态句）不包白卡，
 * 下面接药丸形主/次按钮组，最后一张 24dp 圆角的「更新说明」白卡收尾。
 */
@Composable
private fun AboutUpdateReadyView(
    innerPadding: PaddingValues,
    appName: String,
    result: AppUpdateCheckResult,
    settings: AppUpdateSettings,
    onRefresh: () -> Unit,
    onOpenUrl: (String?) -> Unit,
    onInAppDownload: (url: String, expectedApkSha256: String?, fallbackUrl: String?) -> Unit,
    onSystemDownload: (url: String, expectedApkSha256: String?) -> Unit,
    onSystemDownloadUnavailable: () -> Unit,
) {
    val release = result.latestRelease
    QingyuPageList(
        innerPadding = innerPadding,
        // 不传 `scrollBehavior`：本页没有折叠顶栏，列表保持不挂折叠行为（FoldBehaviorNeedsTopBarGuardTest）。
        horizontalPadding = 0.dp,
        contentPadding = PaddingValues(bottom = AboutPageListBottomPadding),
        verticalArrangement = AboutPageListSpacing,
    ) {
        item(key = "stage") {
            Box(modifier = Modifier.fillMaxWidth()) {
                UpdateBrandGlow(modifier = Modifier.matchParentSize())
                AboutUpdateStageContent(
                    appName = appName,
                    version = result.currentVersion,
                    hasUpdate = result.hasUpdate,
                    latestVersion = release?.version,
                )
            }
        }
        item(key = "actions") {
            AboutUpdateReadyActions(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = QingyuPageCardMargin),
                result = result,
                settings = settings,
                onRefresh = onRefresh,
                onOpenUrl = onOpenUrl,
                onInAppDownload = onInAppDownload,
                onSystemDownload = onSystemDownload,
                onSystemDownloadUnavailable = onSystemDownloadUnavailable,
            )
        }
        if (!release?.body.isNullOrBlank()) {
            // 标题与卡片放进同一个 item：列表 12dp 间距 + SmallTitle 自带上下 8dp 内边距，
            // 正好形成「距上组按钮 20dp、距下卡 8dp」的官方节奏；列表横向 0，标题默认 28dp
            // 与卡外 12 + 卡内 16 = 28dp 严格同轴。
            item(key = "notes") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    QingyuSectionTitle(text = AboutUpdatePageStrings.releaseNotesTitle)
                    NotesSection(
                        release = release,
                        modifier = Modifier.padding(horizontal = QingyuPageCardMargin),
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutUpdateStageContent(
    appName: String,
    version: String,
    hasUpdate: Boolean,
    latestVersion: String?,
) {
    val colors = MiuixTheme.colorScheme
    val dark = isSystemInDarkTheme()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AboutAppIconBadge(size = 84.dp)
        Spacer(Modifier.height(12.dp))
        if (appName.isNotEmpty()) {
            Text(
                text = appName,
                style = MiuixTheme.textStyles.title2.shiftWeight(QingyuWeightDelta.MEDIUM),
                color = colors.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = AboutInfoStrings.versionLabel(version),
            style = MiuixTheme.textStyles.footnote1,
            color = colors.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(22.dp))
        if (hasUpdate) {
            Text(
                text = AboutUpdatePageStrings.updateAvailableHeadline +
                    " " + (latestVersion ?: AboutUpdatePageStrings.unreleasedLabel),
                style = MiuixTheme.textStyles.title3.shiftWeight(QingyuWeightDelta.MEDIUM),
                color = colors.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(Color(QingyuTheme.success(dark))),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = AboutUpdateStrings.alreadyLatestHeadline,
                    style = MiuixTheme.textStyles.title3.shiftWeight(QingyuWeightDelta.MEDIUM),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * 药丸主/次按钮（内部直调官方 miuix `Button`）。
 *
 * 高度只传 `minHeight`、外层绝不套 `Modifier.height` 固定死高：官方 `Button` 自带
 * `insideMargin`（默认上下各 13dp）在 `Row` 里再减一次内边距——若外层写死 42dp，文字最多只剩
 * 16dp 高的测量框，16sp 字形下半截会被裁掉（用户 2026-12-29 真机实报「字只显示一半」）。
 * 这里用 `minHeight`（只设下限、上不封顶）并把 `insideMargin` 纵向收窄到 4dp，文字测量框充裕；
 * 用户开大字时按钮还能随文字自然长高，永不裁字。
 */
@Composable
private fun UpdatePillButton(
    text: String,
    onClick: () -> Unit,
    primary: Boolean,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        minHeight = if (primary) 50.dp else 42.dp,
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
        colors = if (primary) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors(),
        cornerRadius = if (primary) 25.dp else 21.dp,
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.body1.shiftWeight(QingyuWeightDelta.MEDIUM),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AboutUpdateReadyActions(
    modifier: Modifier = Modifier,
    result: AppUpdateCheckResult,
    settings: AppUpdateSettings,
    onRefresh: () -> Unit,
    onOpenUrl: (String?) -> Unit,
    onInAppDownload: (url: String, expectedApkSha256: String?, fallbackUrl: String?) -> Unit,
    onSystemDownload: (url: String, expectedApkSha256: String?) -> Unit,
    onSystemDownloadUnavailable: () -> Unit,
) {
    val release = result.latestRelease
    val channel = settings.downloadChannel
    val mirrorPrefix = resolveMirrorUrlPrefix(settings.mirrorPreset, settings.mirrorUrlPrefix)
    val effectiveUrl = getEffectiveDownloadUrl(release, channel, settings.downloadSource, mirrorPrefix)
    val primaryAction = resolveAboutUpdatePrimaryAction(
        isAndroid = true,
        downloadUrl = effectiveUrl,
        channel = channel,
    )
    val hasUpdate = result.hasUpdate
    val primaryLabel = when (primaryAction) {
        AboutUpdatePrimaryAction.OPEN_RELEASE_PAGE -> AboutUpdatePageStrings.viewReleaseAction
        AboutUpdatePrimaryAction.DOWNLOAD_IN_APP -> AboutUpdatePageStrings.downloadNowAction
        AboutUpdatePrimaryAction.OPEN_DOWNLOAD_LINK -> AboutUpdatePageStrings.openDownloadPageAction
    }
    val onPrimary: () -> Unit = {
        when (primaryAction) {
            AboutUpdatePrimaryAction.OPEN_RELEASE_PAGE -> onOpenUrl(release?.releaseUrl)
            AboutUpdatePrimaryAction.OPEN_DOWNLOAD_LINK -> onOpenUrl(effectiveUrl)
            AboutUpdatePrimaryAction.DOWNLOAD_IN_APP -> {
                if (settings.useSystemDownloader) {
                    val direct = getSystemDownloaderUrl(release, channel)
                    if (direct.isNullOrEmpty()) onSystemDownloadUnavailable() else onSystemDownload(direct, release?.expectedApkSha256)
                } else if (effectiveUrl != null) {
                    val fallback = if (channel == AppUpdateDownloadChannel.GITCODE) release?.downloadUrl else null
                    onInAppDownload(effectiveUrl, release?.expectedApkSha256, fallback)
                }
            }
        }
    }
    val openReleaseList: () -> Unit = { onOpenUrl(releaseListUrlFor(channel)) }
    val showReleaseSecondary = !hasUpdate || primaryAction != AboutUpdatePrimaryAction.OPEN_RELEASE_PAGE

    if (hasUpdate) {
        Column(modifier = modifier) {
            UpdatePillButton(
                text = primaryLabel,
                onClick = onPrimary,
                primary = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                UpdatePillButton(
                    text = AboutUpdateStrings.retryAction,
                    onClick = onRefresh,
                    primary = false,
                    modifier = Modifier.weight(1f),
                )
                if (showReleaseSecondary) {
                    UpdatePillButton(
                        text = AboutUpdatePageStrings.viewReleaseAction,
                        onClick = openReleaseList,
                        primary = false,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    } else {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            UpdatePillButton(
                text = AboutUpdateStrings.retryAction,
                onClick = onRefresh,
                primary = false,
                modifier = Modifier.weight(1f),
            )
            UpdatePillButton(
                text = AboutUpdatePageStrings.viewReleaseAction,
                onClick = openReleaseList,
                primary = false,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun NotesSection(release: AppReleaseInfo?, modifier: Modifier = Modifier) {
    val body = release?.body.orEmpty()
    val digest = remember(body) { buildReleaseNotesDigest(body) }
    QingyuCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = QingyuCardDefaults.SettingsGroupCorner,
        insideMargin = PaddingValues(0.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 14.dp),
        ) {
            NotesBodyContent(body = body, digest = digest)
        }
    }
}

/** Dart `_buildNotesDigest` / `_buildNotesBlock`：有可解析条目画摘要，否则退回原文分块纯文本。 */
@Composable
private fun NotesBodyContent(body: String, digest: ReleaseNotesDigest) {
    val colors = MiuixTheme.colorScheme
    val markdownBlocks = remember(body) {
        if (digest.isEmpty) buildReleaseNotesMarkdownBlocks(body, stripVersionHeading = true) else emptyList()
    }

    if (digest.isEmpty) {
        if (markdownBlocks.isEmpty()) {
            Text(
                text = AboutUpdatePageStrings.noUpdateHint,
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
                lineHeight = 20.sp,
            )
        } else {
            ReleaseNotesMarkdownView(markdownBlocks)
        }
    } else {
        ExpandedDigest(digest)
    }
}

/**
 * 更新说明直接全量展示完整分组列表（共享 [ReleaseNotesGroupedEntries]），不提供折叠/收起。
 *
 * 用户 2026-12-29 拍板：「更新说明下面也不会再显示任何其他东西了，收起来没有任何作用」，
 * 因此本页不再挂展开/收起器，也不再只显示几条重点摘要。
 */
@Composable
private fun ExpandedDigest(digest: ReleaseNotesDigest) {
    ReleaseNotesGroupedEntries(digest)
}

/**
 * 更新页品牌展示区的流光托底（精修 A）：局部光晕围绕 Logo 与状态区自然消隐，四边不留矩形硬边。
 *
 * 用官方 miuix `RuntimeShader` 实时着色器画缓慢流动的青蓝光点，色板取自应用图标色
 * [QingyuIconColors]（与 Logo 同色系），强度浅 36% / 深 22%，不铺满整页染色。
 * 不支持 RuntimeShader / 系统关动画 / 退到后台 / IDE 预览时自动退回静态径向渐变，安全不闪退。
 */
@Composable
private fun UpdateBrandGlow(modifier: Modifier = Modifier) {
    val dark = isSystemInDarkTheme()
    val teal = Color(QingyuIconColors.TEAL)
    val cyan = Color(QingyuIconColors.CYAN)
    val strength = if (dark) 0.22f else 0.36f
    val palette = remember(dark) {
        val surface = Color(QingyuTheme.scaffoldBackground(dark))
        // 本地光晕色板：teal / cyan 柔白 / cyan / teal 柔白（四边由 uFadeEdges 消隐）
        listOf(
            teal,
            lerp(cyan, Color.White, 0.35f),
            cyan,
            lerp(teal, Color.White, 0.45f),
        )
    }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val animated = lifecycle == Lifecycle.State.RESUMED &&
        !LocalInspectionMode.current &&
        ValueAnimator.areAnimatorsEnabled() &&
        isRuntimeShaderSupported()

    if (!animated) {
        Box(
            modifier = modifier.drawWithCache {
                val glow = Brush.radialGradient(
                    colors = listOf(
                        lerp(teal, cyan, 0.4f).copy(alpha = strength),
                        Color.Transparent,
                    ),
                    center = Offset(size.width / 2f, size.height * 0.42f),
                    radius = size.minDimension * 0.72f,
                )
                onDrawBehind { drawRect(glow) }
            },
        )
        return
    }

    val points = remember { floatArrayOf(0.31f, 0.56f, 0.38f, 0.58f, 0.64f, 0.40f, 0.68f, 0.45f, 0.36f, 0.44f, 0.42f, 0.38f) }
    val positions = remember { FloatArray(8) }
    val shader = remember(palette, strength) {
        RuntimeShader(UpdateGlowShader).apply {
            setFloatUniform("uBound", floatArrayOf(0f, 0f, 1f, 1f))
            setFloatUniform("uTranslateY", 0f)
            setFloatUniform("uAlphaMulti", strength)
            setFloatUniform("uFadeEdges", 1f)
            setFloatUniform("uNoiseScale", 1.5f)
            setFloatUniform("uPointRadiusMulti", 1f)
            setFloatUniform("uLightOffset", 0.06f)
            setFloatUniform("uSaturateOffset", 0.12f)
            setFloatUniform("uPoints", points)
            val colors = FloatArray(palette.size * 4)
            palette.forEachIndexed { index, color ->
                colors[index * 4] = color.red
                colors[index * 4 + 1] = color.green
                colors[index * 4 + 2] = color.blue
                colors[index * 4 + 3] = color.alpha
            }
            setFloatUniform("uColors", colors)
        }
    }
    val phase = rememberInfiniteTransition(label = "updateBrandGlow").animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(16000, easing = LinearEasing)),
        label = "phase",
    )
    Box(
        modifier = modifier.drawWithCache {
            shader.setFloatUniform("uResolution", size.width, size.height)
            val brush = shader.asBrush()
            onDrawBehind {
                val angle = phase.value
                for (i in 0 until 4) {
                    val offset = angle + i * 1.57f
                    positions[2 * i] = points[3 * i] + kotlin.math.sin(offset) * 0.11f
                    positions[2 * i + 1] = points[3 * i + 1] + kotlin.math.cos(offset) * 0.09f
                }
                shader.setFloatUniform("uPointsAnim", positions)
                shader.setFloatUniform("uAnimTime", kotlin.math.sin(angle))
                drawRect(brush)
            }
        },
    )
}

private val UpdateGlowShader = """
uniform vec2 uResolution;
    uniform float uAnimTime;
    uniform vec4 uBound;
    uniform float uTranslateY;
    uniform vec3 uPoints[4];
    uniform vec2 uPointsAnim[4];
    uniform vec4 uColors[4];
    uniform float uAlphaMulti;
    uniform float uFadeEdges;
    uniform float uNoiseScale;
    uniform float uPointRadiusMulti;
    uniform float uSaturateOffset;
    uniform float uLightOffset;

    vec3 rgb2hsv(vec3 c) {
        vec4 K = vec4(0.0, -1.0 / 3.0, 2.0 / 3.0, -1.0);
        vec4 p = mix(vec4(c.bg, K.wz), vec4(c.gb, K.xy), step(c.b, c.g));
        vec4 q = mix(vec4(p.xyw, c.r), vec4(c.r, p.yzx), step(p.x, c.r));
        float d = q.x - min(q.w, q.y);
        float e = 1.0e-10;
        return vec3(abs(q.z + (q.w - q.y) / (6.0 * d + e)), d / (q.x + e), q.x);
    }

    vec3 hsv2rgb(vec3 c) {
        vec4 K = vec4(1.0, 2.0 / 3.0, 1.0 / 3.0, 3.0);
        vec3 p = abs(fract(c.xxx + K.xyz) * 6.0 - K.www);
        return c.z * mix(K.xxx, clamp(p - K.xxx, 0.0, 1.0), c.y);
    }

    float hash(vec2 p) {
        vec3 p3 = fract(vec3(p.xyx) * 0.13);
        p3 += dot(p3, p3.yzx + 3.333);
        return fract((p3.x + p3.y) * p3.z);
    }

    float perlin(vec2 x) {
        vec2 i = floor(x); vec2 f = fract(x);

        float a = hash(i); float b = hash(i + vec2(1.0, 0.0));
        float c = hash(i + vec2(0.0, 1.0)); float d = hash(i + vec2(1.0, 1.0));

        vec2 u = f * f * (3.0 - 2.0 * f);
        return mix(a, b, u.x) + (c - a) * u.y * (1.0 - u.x) + (d - b) * u.x * u.y;
    }

    float gradientNoise(in vec2 uv) {
        return fract(52.9829189 * fract(dot(uv, vec2(0.06711056, 0.00583715))));
    }

    vec4 main(vec2 fragCoord){
        vec2 vUv = fragCoord/uResolution;
        vUv.y = 1.0-vUv.y;
        vec2 uv = vUv;
        uv -= vec2(0., uTranslateY);
        uv.xy -= uBound.xy;
        uv.xy /= uBound.zw;

        vec4 color = vec4(0.0);
        float noiseValue = perlin(vUv * uNoiseScale + vec2(-uAnimTime, -uAnimTime));

        for (int i = 0; i < 4; i++){
            vec4 pointColor = uColors[i];
            pointColor.rgb *= pointColor.a;
            vec2 point = uPointsAnim[i];
            float rad = uPoints[i].z * uPointRadiusMulti;

            float d = distance(uv, point);
            float pct = 1.0 - smoothstep(0., rad, d);
            color.rgb = mix(color.rgb, pointColor.rgb, pct);
            color.a = mix(color.a, pointColor.a, pct);
        }

        float oppositeNoise = smoothstep(0., 1., noiseValue);
        color.rgb /= max(color.a, 0.0001);
        vec3 hsv = rgb2hsv(color.rgb);
        hsv.y = mix(hsv.y, 0.0, oppositeNoise * uSaturateOffset);
        color.rgb = hsv2rgb(hsv);
        color.rgb += oppositeNoise * uLightOffset;

        color.a = clamp(color.a, 0., 1.);
        color.a *= uAlphaMulti;

        color += (10.0 / 255.0) * gradientNoise(fragCoord.xy) - (5.0 / 255.0);
        color.a = clamp(color.a, 0., 1.);
        if (uFadeEdges > 0.5) {
            color.a *= smoothstep(0., 0.18, vUv.y) * smoothstep(0., 0.18, 1. - vUv.y)
                * smoothstep(0., 0.13, vUv.x) * smoothstep(0., 0.13, 1. - vUv.x);
        }
        return vec4(color.rgb * color.a, color.a);
    }
"""

/** 下载进度弹窗：官方 `OverlayDialog` + D1 档 D 进度条（`QingyuLoadingProgressBar`）。
 *
 * 2026-11-08：原先是一条钉在页底的进度条，切页/滑一半都还挂在那里，不像系统行为；
 * 改成标准弹窗后：下载中弹、下完自动消失，不能点外面关（写盘还在继续），只能按“取消下载”。
 */
@Composable
private fun DownloadProgressDialog(download: AboutUpdateDownloadUi, onCancel: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val progress = resolveDownloadProgress(download.downloadedBytes, download.totalBytes)
    val fraction = progress.fraction?.toFloat()
    val title = when {
        download.cancelling -> AboutUpdatePageStrings.downloadCancelling
        progress.fraction != null ->
            AboutUpdatePageStrings.downloadingPercent(String.format(Locale.US, "%.1f", progress.fraction * 100))
        else -> AboutUpdatePageStrings.downloadingBytes(formatBytes(download.downloadedBytes))
    }

    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        show = true,
        // 16dp 口径见 ComposeSheetGuardTest S1D（官方默认 24dp 与本仓不一致）：
        insideMargin = DpSize(16.dp, 16.dp),
        title = title,
        onDismissRequest = {},
        // 本页不走页面骨架，没有根 Scaffold 可挂；直接投到自己的窗口里。
        renderInRootScaffold = false,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 档 D（D1 统一）：文案在上（本弹窗的标题就是百分比/字节数），条不传高度走官方默认 6dp；
            // 进行中/完成 primary、底槽 secondaryContainer（发布版 `home_update_prompt.dart:642-646`）。
            QingyuLoadingProgressBar(
                progress = fraction,
                modifier = Modifier.fillMaxWidth(),
            )
            if (fraction == null && download.downloadedBytes > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = AboutUpdatePageStrings.mirrorUnknownSizeHint,
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceVariantSummary,
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    text = if (download.cancelling) {
                        AboutUpdatePageStrings.downloadCancelling
                    } else {
                        AboutUpdatePageStrings.cancelDownloadAction
                    },
                    onClick = onCancel,
                    enabled = !download.cancelling,
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// IDE 预览（2026-11-08，照 ContributorsPage 样板铺）
//
// 只给实现阶段看效果，不进业务路径。本页主体由 `resolveAboutUpdatePagePhase` 分三屏，
// 就绪屏再按 hasUpdate 分「有更新 / 已是最新」，底部还有一条下载进度条，所以覆盖：
//
//   数据状态 5 档：有更新 / 已是最新 / 检查中 / 检查失败 / 下载中；
//   外观 3 档：亮色、暗色、大字号 1.3。
//
// 为什么是这几档：
//   · 检查中与检查失败是两张完全不同的整屏（居中转圈 vs 居中失败卡），最容易只改一张；
//   · 已是最新时状态卡只剩两行可点行，卡片高度和「有更新」差一截，改排版必看；
//   · 下载中会多出 bottomBar，进度条与内容区的分界只在真机/预览里看得见；
//   · 暗色档守「白字落在白卡片」，大字号档看行内文案折行。
//
// 固定写法同 ContributorsPage：主题一律包 QingyuPageTheme(isDark = …)、字号走 textScale、
// 宽度按 400dp。
// ─────────────────────────────────────────────────────────────────────────────

/** 预览用假数据：一版已发布的说明，格式与本仓 `docs/releases/v*.md` 一致（导语 + 分类分组）。 */
private fun previewUpdateRelease(): AppReleaseInfo = AppReleaseInfo(
    version = "2.1.5",
    title = "周视图可拖动调课",
    body = """
        # v2.1.5

        > 本次重点：周视图可拖动调课、导入自动识别表头、小组件刷新提速

        ## 新增 · 2

        - 周视图长按课表格子即可拖动换课，松手后按周次补到对应星期
        - 课程详情支持直接改上课地点，不必再回编辑页

        ## 优化 · 1

        - 桌面小组件刷新从约 800ms 降到约 480ms
    """.trimIndent(),
    releaseUrl = "https://github.com/Mutx163/mikcb/releases/tag/v2.1.5",
    downloadUrl = "https://github.com/Mutx163/mikcb/releases/download/v2.1.5/app-release.apk",
    updatedAtMillis = 1794096000000L,
)

/** 预览用假数据：当前版本 2.1.4.1，最新版本 2.1.5。 */
private fun previewUpdateResult(hasUpdate: Boolean): AppUpdateCheckResult = AppUpdateCheckResult(
    hasRelease = true,
    hasUpdate = hasUpdate,
    currentVersion = "2.1.4.1",
    latestRelease = previewUpdateRelease(),
    message = if (hasUpdate) "update_available" else "already_latest",
)

/**
 * 渲染层会收到的全部输入组合（`packageInfoAvailable` 固定 true：预览里拿不到包信息时才走检查中）。
 *
 * 这五档就是 `AboutUpdateHostPage` 能传给 [AboutUpdatePage] 的全部形态：
 * 有更新 / 已是最新 / 检查中 / 检查失败 / 下载中。
 */
private data class PreviewAboutUpdateState(
    /** 只用来给预览命名，不参与渲染。 */
    val name: String,
    val checking: Boolean,
    val result: AppUpdateCheckResult?,
    val download: AboutUpdateDownloadUi? = null,
)

private val previewAboutUpdateStates: List<PreviewAboutUpdateState> = listOf(
    PreviewAboutUpdateState(
        name = "有更新",
        checking = false,
        result = previewUpdateResult(hasUpdate = true),
    ),
    PreviewAboutUpdateState(
        name = "已是最新",
        checking = false,
        result = previewUpdateResult(hasUpdate = false),
    ),
    PreviewAboutUpdateState(
        name = "检查中",
        checking = true,
        result = null,
    ),
    PreviewAboutUpdateState(
        name = "检查失败",
        checking = false,
        result = null,
    ),
    PreviewAboutUpdateState(
        name = "下载中",
        checking = false,
        result = previewUpdateResult(hasUpdate = true),
        download = AboutUpdateDownloadUi(
            downloadedBytes = 18_000_000L,
            totalBytes = 42_000_000L,
        ),
    ),
)

private fun previewAboutUpdateState(name: String): PreviewAboutUpdateState =
    previewAboutUpdateStates.first { it.name == name }

/** 一档预览的公共身体：数据状态 + 外观档位。 */
@Composable
private fun PreviewAboutUpdatePage(
    state: PreviewAboutUpdateState,
    dark: Boolean = false,
    textScale: Float = 1f,
) {
    QingyuPageTheme(isDark = dark, textScale = textScale) {
        AboutUpdatePage(
            onBack = {},
            packageInfoAvailable = true,
            checking = state.checking,
            result = state.result,
            settings = AppUpdateSettings(),
            appName = "轻屿课表",
            download = state.download,
        )
    }
}

// ── 单档：五态 × 亮色 ──────────────────────────────────────────────────────

@Suppress("unused")
@Preview(name = "1 有更新", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun AboutUpdatePagePreviewUpdate() {
    PreviewAboutUpdatePage(previewAboutUpdateState("有更新"))
}

@Suppress("unused")
@Preview(name = "2 已是最新", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun AboutUpdatePagePreviewLatest() {
    PreviewAboutUpdatePage(previewAboutUpdateState("已是最新"))
}

@Suppress("unused")
@Preview(name = "3 检查中", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun AboutUpdatePagePreviewChecking() {
    PreviewAboutUpdatePage(previewAboutUpdateState("检查中"))
}

@Suppress("unused")
@Preview(name = "4 检查失败", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun AboutUpdatePagePreviewFailed() {
    PreviewAboutUpdatePage(previewAboutUpdateState("检查失败"))
}

@Suppress("unused")
@Preview(name = "5 下载中", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun AboutUpdatePagePreviewDownloading() {
    PreviewAboutUpdatePage(previewAboutUpdateState("下载中"))
}

// ── 单档：外观两档（以「有更新」为基准）───────────────────────────────────

@Suppress("unused")
@Preview(name = "6 暗色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun AboutUpdatePagePreviewDark() {
    PreviewAboutUpdatePage(previewAboutUpdateState("有更新"), dark = true)
}

@Suppress("unused")
@Preview(name = "7 大字号 1.3", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun AboutUpdatePagePreviewLargeText() {
    PreviewAboutUpdatePage(previewAboutUpdateState("有更新"), textScale = 1.3f)
}
