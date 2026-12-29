package com.mutx163.qingyu.pages.guide

import android.content.res.Configuration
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mutx163.qingyu.components.QingyuBackIconButton
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuCardDefaults
import com.mutx163.qingyu.components.QingyuGlassIconButton
import com.mutx163.qingyu.components.QingyuLoadingProgressBar
import com.mutx163.qingyu.components.QingyuPageCardMargin
import com.mutx163.qingyu.components.QingyuPageContentScope
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageScaffold
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.components.QingyuSectionGap
import com.mutx163.qingyu.components.QingyuSectionTitle
import com.mutx163.qingyu.components.QingyuSheet
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.pages.timetable.day.parseHexColorOrFallback
import com.mutx163.qingyu.theme.QingyuTheme
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun UserGuidePage(
    requirePrivacyConsent: Boolean = false,
    initialPrivacyChecked: Boolean = false,
    /**
     * 勾选态变化回传给宿主（首启门的同意标记必须按退出时的真实勾选落盘：
     * 用户可以先勾选、翻到后面又回来取消，宿主看不到内部 `privacyChecked`）。
     */
    onPrivacyConsentChanged: (Boolean) -> Unit = {},
    initialPage: Int = 0,
    permissionState: GuidePermissionState = GuidePermissionState(),
    settings: GuideSettingsSnapshot = GuideSettingsSnapshot(),
    seedOptions: List<GuideSeedOption> = emptyList(),
    onBack: () -> Unit,
    onImportCourses: () -> Unit = {},
    onRestoreBackup: () -> Unit = {},
    onFinishGuide: () -> Unit = {},
    onOpenCourseOverview: () -> Unit = {},
    onPermissionAction: (GuidePermissionAction) -> Unit = {},
    onRefreshPermissions: () -> Unit = {},
    onSettingsPatch: (GuideSettingsPatch) -> Unit = {},
) {
    val dark = when (settings.themeMode) {
        GuideThemeMode.LIGHT -> false
        GuideThemeMode.DARK -> true
        GuideThemeMode.SYSTEM -> {
            // 外层主题已覆盖 LocalConfiguration，切回跟随系统时读取设备配置。
            val mode = LocalContext.current.resources.configuration.uiMode
            val systemDark = (mode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            if (LocalInspectionMode.current) isSystemInDarkTheme() else systemDark
        }
    }
    val scope = rememberCoroutineScope()

    var privacyChecked by remember { mutableStateOf(initialPrivacyChecked) }
    val gatedToPrivacy = requirePrivacyConsent && !privacyChecked

    // 首启模式没勾选隐私就不能跳过第 2 页：预览用的 initialPage 也走同一道闸。
    val startPage = if (requirePrivacyConsent && !initialPrivacyChecked) {
        initialPage.coerceIn(0, 1)
    } else {
        initialPage
    }
    val pagerState = rememberPagerState(
        initialPage = startPage.coerceIn(0, TOTAL_GUIDE_PAGES - 1),
        pageCount = { TOTAL_GUIDE_PAGES },
    )

    val goToPage: (Int) -> Unit = { target ->
        scope.launch { pagerState.animateScrollToPage(target.coerceIn(0, TOTAL_GUIDE_PAGES - 1)) }
    }

    val runWelcomeAction: (() -> Unit) -> Unit = { action ->
        if (requirePrivacyConsent && !privacyChecked) goToPage(1) else action()
    }

    // 复看模式（从设置进入）才给关闭返回键；首启模式必须走完流程。
    val closeGuide: (() -> Unit)? = if (requirePrivacyConsent) null else onBack

    QingyuPageTheme(isDark = dark, seedColor = settings.seedHex) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = !gatedToPrivacy,
        ) { page ->
            if (page == 0) {
                Scaffold(
                    containerColor = Color(QingyuTheme.scaffoldBackground(dark)),
                    bottomBar = {
                        GuideBottomBar(
                            isPrivacyPage = false,
                            isLastPage = false,
                            consentChecked = privacyChecked,
                            onConsentChanged = onPrivacyConsentChanged,
                            requireConsent = requirePrivacyConsent,
                            onExit = onBack,
                            onNext = { goToPage(1) },
                        )
                    },
                ) { innerPadding ->
                    WelcomePage(
                        innerPadding = innerPadding,
                        title = GuideStrings.welcomeTitle.text,
                        pageIndex = 0,
                        onBack = closeGuide,
                        onStart = { goToPage(1) },
                        onImport = { runWelcomeAction(onImportCourses) },
                        onRestore = { runWelcomeAction(onRestoreBackup) },
                    )
                }
                return@HorizontalPager
            }

            QingyuPageScaffold(
                title = listOf(
                    GuideStrings.guidePrivacyPageTitle,
                    GuideStrings.guidePermissionsPageTitle,
                    GuideStrings.guidePersonalizePageTitle,
                    GuideStrings.guideTipsPageTitle,
                )[page - 1].text,
                onBack = { goToPage(page - 1) },
                actions = {
                    if (page == 2) {
                        QingyuGlassIconButton(
                            onClick = onRefreshPermissions,
                            icon = MiuixIcons.Symbol.Refresh.toImageVector(),
                            contentDescription = GuideStrings.refreshStatusTooltip.text,
                        )
                    }
                    Text(
                        text = "${page + 1} / $TOTAL_GUIDE_PAGES",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                },
                bottomBar = {
                    GuideBottomBar(
                        isPrivacyPage = requirePrivacyConsent && page == 1,
                        isLastPage = page == TOTAL_GUIDE_PAGES - 1,
                        consentChecked = privacyChecked,
                        onConsentChanged = {
                            privacyChecked = it
                            onPrivacyConsentChanged(it)
                        },
                        requireConsent = requirePrivacyConsent,
                        onExit = onBack,
                        onNext = {
                            when (page) {
                                1 -> goToPage(2)
                                TOTAL_GUIDE_PAGES - 1 -> onFinishGuide()
                                2, 3 -> goToPage(page + 1)
                            }
                        },
                    )
                },
            ) {
                when (page) {
                    1 -> PrivacyPage(requirePrivacyConsent)
                    2 -> PermissionsPage(permissionState, onPermissionAction)
                    3 -> PersonalizePage(settings, seedOptions, onSettingsPatch)
                    4 -> TipsPage(onOpenCourseOverview)
                }
            }
        }
    }
}

private const val TOTAL_GUIDE_PAGES = 5

@Composable
private fun GuideHeader(
    title: String,
    pageIndex: Int,
    onBack: (() -> Unit)?,
    eyebrow: String? = null,
    action: (@Composable () -> Unit)? = null,
    largeTitle: Boolean = false,
) {
    val dark = isSystemInDarkTheme()
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                QingyuBackIconButton(onBack = onBack)
            } else {
                Spacer(Modifier.width(1.dp))
            }
            Spacer(Modifier.weight(1f))
            action?.invoke()
            if (action != null) Spacer(Modifier.width(4.dp))
            Text(
                text = "${pageIndex + 1} / $TOTAL_GUIDE_PAGES",
                style = MiuixTheme.textStyles.footnote1,
                color = Color(QingyuTheme.secondaryText(dark)),
            )
        }
        // 正文左缘落在 28dp 轴线（页面 12 + 卡内 16）：标题、眉标与卡片里的文字
        // 同一列，扫读时不会来回跳。页码和返回键仍贴 12dp 页边。
        Column(Modifier.padding(horizontal = 16.dp)) {
            if (eyebrow != null) {
                Spacer(Modifier.height(20.dp))
                Text(
                    text = eyebrow,
                    style = MiuixTheme.textStyles.footnote1
                        .shiftWeight(QingyuWeightDelta.MEDIUM)
                        .copy(letterSpacing = 0.6.sp),
                    color = Color(QingyuTheme.secondaryText(dark)),
                )
            }
            Spacer(Modifier.height(if (eyebrow != null) 10.dp else 8.dp))
            Text(
                text = title,
                style = (if (largeTitle) {
                    MiuixTheme.textStyles.title1
                } else {
                    MiuixTheme.textStyles.title2
                }).shiftWeight(QingyuWeightDelta.BOLD),
                color = Color(QingyuTheme.primaryText(dark)),
            )
        }
        // 标题与首张卡片之间多留 4dp：12dp 的分段间距读起来太挤，标题像贴在卡片上。
        Spacer(Modifier.height(4.dp))
    }
}

/**
 * 一行动作：文字（可带一句说明）+ 细箭头（无图标，靠排版。Dart 欢迎页三动作）。
 *
 * [subtitle] 对应发布版 `_GuideActionTile(subtitle:)`——挂在「导入课表」「从备份恢复」两行，
 * 「开始使用」行发布版就没有副标题（原副标题与实际行为不符，已被删掉）。
 *
 * 布局、56dp 最小行高、整行点击与按压反馈都由官方 [BasicComponent] 给：
 * 以前自己拼 `Row` + 裸 `.clickable`，按下没有反馈，截图里还会留下半截灰块。
 * 卡片外层已给 16dp 横向内边距，这里 `insideMargin` 传 0 免得叠成 32dp。
 */
@Composable
private fun GuideActionRow(
    title: String,
    onClick: () -> Unit,
    subtitle: String? = null,
    emphasized: Boolean = false,
) {
    val dark = isSystemInDarkTheme()
    val accent = Color(QingyuTheme.primary(dark = dark))
    BasicComponent(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(0.dp),
        endActions = {
            Icon(
                imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
                contentDescription = null,
                tint = if (emphasized) {
                    accent.copy(alpha = 0.85f)
                } else {
                    Color(QingyuTheme.secondaryText(dark)).copy(alpha = 0.42f)
                },
                modifier = Modifier.size(if (emphasized) 18.dp else 16.dp),
            )
        },
        onClick = onClick,
    ) {
        Text(
            text = title,
            style = MiuixTheme.textStyles.body1.shiftWeight(
                if (emphasized) QingyuWeightDelta.BOLD else QingyuWeightDelta.MEDIUM,
            ),
            // 主行动靠「浅色卡 + 加粗 + 主色箭头」分层，不用主色字：
            // 蓝字压在浅蓝底上对比度只有 3 出头，而且会和底栏那颗实心蓝按钮抢眼神。
            color = Color(QingyuTheme.primaryText(dark)),
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MiuixTheme.textStyles.footnote1,
                color = Color(QingyuTheme.secondaryText(dark)),
            )
        }
    }
}

// ───────────────────────────── 欢迎页 ─────────────────────────────

@Composable
private fun WelcomePage(
    innerPadding: PaddingValues,
    title: String,
    pageIndex: Int,
    onBack: (() -> Unit)?,
    onStart: () -> Unit,
    onImport: () -> Unit,
    onRestore: () -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val accent = Color(QingyuTheme.primary(dark = dark))
    QingyuPageList(
        innerPadding = innerPadding,
        horizontalPadding = QingyuPageCardMargin,
        contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp),
        // 欢迎页只有两块内容：留白靠 24dp 的分段间距和页头内部节奏撑开，
        // 不用魔法数字把卡片硬推到屏幕中间。
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        item(key = "hero") {
            Column(Modifier.fillMaxWidth()) {
                GuideHeader(
                    title = title,
                    pageIndex = pageIndex,
                    onBack = onBack,
                    eyebrow = GuideStrings.welcomeAppName.text,
                    largeTitle = true,
                )
                // GuideHeader 末尾自带 4dp（标题到卡片的默认呼吸），这里再补 12dp，
                // 标题与说明之间留 16dp，说明和第一张卡之间才是 24dp 的分段间距。
                Spacer(Modifier.height(12.dp))
                Text(
                    text = GuideStrings.welcomeSubtitle.text,
                    style = MiuixTheme.textStyles.body2,
                    color = Color(QingyuTheme.secondaryText(dark)),
                    lineHeight = 21.sp,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
        item(key = "actions") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(QingyuSectionGap),
            ) {
                // 主路径单独一张浅色主题卡：和下面两项「已有课表」不是同一档，
                // 不靠图标也能一眼看出先点哪个。
                QingyuCard(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    colors = CardDefaults.defaultColors(
                        color = accent.copy(alpha = if (dark) 0.20f else 0.10f),
                    ),
                ) {
                    GuideActionRow(
                        title = GuideStrings.startUsingTitle.text,
                        onClick = onStart,
                        emphasized = true,
                    )
                }
                QingyuCard(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Column {
                        GuideActionRow(
                            title = GuideStrings.importTimetableTitle.text,
                            onClick = onImport,
                            subtitle = GuideStrings.importTimetableSubtitle.text,
                        )
                        // 行间不画横线：官方 demo 同卡多行之间一处都没有，行距由
                        // BasicComponent 自带内边距承担（RowDividerGuardTest 也会拦）。
                        GuideActionRow(
                            title = GuideStrings.restoreBackupTitle.text,
                            onClick = onRestore,
                            subtitle = GuideStrings.restoreBackupSubtitle.text,
                        )
                    }
                }
            }
        }
    }
}

private val GuideSectionMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp)

@Composable
private fun GuideGroupTitle(text: String) {
    QingyuSectionTitle(text = text, insideMargin = GuideSectionMargin)
}

@Composable
private fun GuideParagraph(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurface,
        modifier = modifier,
    )
}

@Composable
private fun GuideHint(text: String) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

@Composable
private fun QingyuPageContentScope.PrivacyPage(requireConsent: Boolean) {
    val uriHandler = LocalUriHandler.current
    var policyAddress by rememberSaveable { mutableStateOf<String?>(null) }
    QingyuPageList(
        innerPadding = innerPadding,
        scrollBehavior = scrollBehavior,
        horizontalPadding = QingyuPageCardMargin,
        extraTopPadding = 8.dp,
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(QingyuSectionGap),
    ) {
        if (!requireConsent) {
            item(key = "viewOnlyNote") {
                GuideGroupTitle(GuideStrings.guidePrivacyViewOnly.text)
                GuideParagraph(GuideStrings.guidePrivacyHelperViewOnly.text, Modifier.padding(horizontal = 16.dp))
            }
        }
        item(key = "privacy") {
            QingyuCard(modifier = Modifier.fillMaxWidth(), insideMargin = QingyuCardDefaults.ContentInsideMargin) {
                GuideParagraph(GuideStrings.guidePrivacyParagraph1.text)
                Spacer(Modifier.height(12.dp))
                GuideParagraph(GuideStrings.guidePrivacyParagraph2.text)
            }
        }
        item(key = "umeng") {
            GuideGroupTitle(GuideStrings.guideUmengTitle.text)
            QingyuCard {
                Column(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GuideParagraph(GuideStrings.guidePrivacyParagraph3.text)
                    GuideParagraph(GuideStrings.guidePrivacyParagraph4.text)
                }
                ArrowPreference(
                    title = GuideStrings.guideUmengPrivacyLink.text,
                    summary = policyAddress,
                    onClick = {
                        val policyUrl = "https://www.umeng.com/page/policy"
                        try {
                            uriHandler.openUri(policyUrl)
                        } catch (_: IllegalArgumentException) {
                            policyAddress = policyUrl
                        }
                    },
                )
            }
        }
        item(key = "risk") {
            GuideGroupTitle(GuideStrings.guideRiskTitle.text)
            QingyuCard(modifier = Modifier.fillMaxWidth(), insideMargin = QingyuCardDefaults.ContentInsideMargin) {
                GuideParagraph(GuideStrings.guideRiskParagraph1.text)
                Spacer(Modifier.height(12.dp))
                GuideParagraph(GuideStrings.guideRiskParagraph2.text)
                Spacer(Modifier.height(12.dp))
                GuideParagraph(GuideStrings.guideRiskParagraph3.text)
            }
        }
    }
}

@Composable
private fun QingyuPageContentScope.PermissionsPage(
    state: GuidePermissionState,
    onPermissionAction: (GuidePermissionAction) -> Unit,
) {
    QingyuPageList(
        innerPadding = innerPadding,
        scrollBehavior = scrollBehavior,
        horizontalPadding = QingyuPageCardMargin,
        extraTopPadding = 8.dp,
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(QingyuSectionGap),
    ) {
        if (state.isLoading) {
            item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            return@QingyuPageList
        }
        val items = UserGuideModel.permissionItems(state)
        val progress = PermissionProgress.calculate(items)
        val (reminders, background) = items.partition {
            it.id == GuidePermissionAction.Notification.name ||
                it.id == GuidePermissionAction.PromotedIsland.name ||
                it.id == GuidePermissionAction.DoNotDisturbAccess.name
        }
        item(key = "progress") {
            GuideHint(GuideStrings.guidePermissionsSubtitle.text)
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(
                    text = GuideStrings.guidePermissionsProgressLabel.filled(
                        "ready" to progress.readyCount.toString(),
                        "total" to progress.totalCount.toString(),
                    ),
                    style = MiuixTheme.textStyles.body1,
                )
                Spacer(Modifier.height(8.dp))
                QingyuLoadingProgressBar(progress = progress.ratio, modifier = Modifier.fillMaxWidth())
            }
        }
        item(key = "reminders") {
            GuideGroupTitle(GuideStrings.guideReminderPermissions.text)
            PermissionRows(reminders, onPermissionAction)
        }
        item(key = "background") {
            GuideGroupTitle(GuideStrings.guideBackgroundPermissions.text)
            PermissionRows(background, onPermissionAction)
        }
        item(key = "footerHint") { GuideHint(GuideStrings.guidePermissionsFooterHint.text) }
    }
}

@Composable
private fun PermissionRows(items: List<PermissionItemData>, onPermissionAction: (GuidePermissionAction) -> Unit) {
    QingyuCard {
        items.forEach { item ->
            ArrowPreference(
                title = item.title,
                summary = item.subtitle,
                endActions = {
                    val enabled = item.enabled == true
                    Text(
                        text = if (enabled) item.enabledLabel else item.disabledLabel,
                        style = MiuixTheme.textStyles.body2,
                        color = if (enabled) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                },
                onClick = { onPermissionAction(GuidePermissionAction.valueOf(item.id)) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QingyuPageContentScope.PersonalizePage(
    settings: GuideSettingsSnapshot,
    seedOptions: List<GuideSeedOption>,
    onSettingsPatch: (GuideSettingsPatch) -> Unit,
) {
    var showMenu by rememberSaveable { mutableStateOf(false) }
    var showMaterial by rememberSaveable { mutableStateOf(false) }
    val dark = isSystemInDarkTheme()
    val menu = if (settings.homeMenuGrid) GuideStrings.homeMenuStyleGrid else GuideStrings.homeMenuStyleList
    val solid = GuideStrings.guidePersonalizeVisualEffectSolid
    val material = if (settings.materialSolid) solid else GuideStrings.frostedGlassModeLiquid
    val selectedSeed = seedOptions.firstOrNull { it.hex.equals(settings.seedHex, ignoreCase = true) }
    QingyuPageList(
        innerPadding = innerPadding,
        scrollBehavior = scrollBehavior,
        horizontalPadding = QingyuPageCardMargin,
        extraTopPadding = 8.dp,
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(QingyuSectionGap),
    ) {
        item(key = "subtitle") { GuideHint(GuideStrings.guidePersonalizeSubtitle.text) }
        item(key = "themeMode") {
            GuideGroupTitle(GuideStrings.guidePersonalizeThemeModeTitle.text)
            QingyuCard(insideMargin = QingyuCardDefaults.ContentInsideMargin) {
                TabRowWithContour(
                    tabs = listOf(
                        GuideStrings.themeModeSystem.text,
                        GuideStrings.themeModeLight.text,
                        GuideStrings.themeModeDark.text,
                    ),
                    selectedTabIndex = settings.themeMode.ordinal,
                    onTabSelected = { index ->
                        onSettingsPatch(GuideSettingsPatch.ThemeMode(GuideThemeMode.entries[index]))
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        item(key = "seedColor") {
            QingyuCard(insideMargin = QingyuCardDefaults.ContentInsideMargin) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = GuideStrings.guidePersonalizeSeedColorTitle.text,
                        style = MiuixTheme.textStyles.body1,
                        modifier = Modifier.weight(1f),
                    )
                    selectedSeed?.let {
                        Text(
                            text = it.label,
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    seedOptions.forEach { option ->
                        ThemeSwatch(
                            hex = option.hex,
                            label = option.label,
                            selected = option == selectedSeed,
                            dark = dark,
                            onClick = { onSettingsPatch(GuideSettingsPatch.SeedColor(option.hex)) },
                        )
                    }
                }
            }
        }
        item(key = "appearance") {
            QingyuCard {
                ArrowPreference(
                    title = GuideStrings.guidePersonalizeMenuStyleTitle.text,
                    endActions = {
                        Text(
                            text = menu.text,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            style = MiuixTheme.textStyles.body2,
                        )
                    },
                    onClick = { showMenu = true },
                )
                ArrowPreference(
                    title = GuideStrings.frostedGlassModeLabel.text,
                    endActions = {
                        Text(
                            text = material.text,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            style = MiuixTheme.textStyles.body2,
                        )
                    },
                    onClick = { showMaterial = true },
                )
            }
        }
        if (!settings.materialSolid) {
            item(key = "wallpaperHint") { GuideHint(GuideStrings.guideVisualEffectWallpaperHint.text) }
        }
    }
    QingyuSheet(
        show = showMenu,
        title = GuideStrings.guidePersonalizeMenuStyleTitle.text,
        contentPadsHorizontally = true,
        onDismissRequest = { showMenu = false },
    ) {
        RadioButtonPreference(
            title = GuideStrings.homeMenuStyleList.text,
            summary = GuideStrings.homeMenuStyleListSubtitle.text,
            selected = !settings.homeMenuGrid,
            onClick = {
                showMenu = false
                onSettingsPatch(GuideSettingsPatch.HomeMenuGrid(false))
            },
        )
        RadioButtonPreference(
            title = GuideStrings.homeMenuStyleGrid.text,
            summary = GuideStrings.homeMenuStyleGridSubtitle.text,
            selected = settings.homeMenuGrid,
            onClick = {
                showMenu = false
                onSettingsPatch(GuideSettingsPatch.HomeMenuGrid(true))
            },
        )
    }
    QingyuSheet(
        show = showMaterial,
        title = GuideStrings.frostedGlassModeLabel.text,
        contentPadsHorizontally = true,
        onDismissRequest = { showMaterial = false },
    ) {
        RadioButtonPreference(
            title = GuideStrings.frostedGlassModeLiquid.text,
            summary = GuideStrings.guideVisualEffectLiquidDesc.text,
            selected = !settings.materialSolid,
            onClick = {
                showMaterial = false
                onSettingsPatch(GuideSettingsPatch.MaterialSolid(false))
            },
        )
        RadioButtonPreference(
            title = solid.text,
            summary = GuideStrings.guideVisualEffectSolidDesc.text,
            selected = settings.materialSolid,
            onClick = {
                showMaterial = false
                onSettingsPatch(GuideSettingsPatch.MaterialSolid(true))
            },
        )
    }
}

@Composable
private fun ThemeSwatch(
    hex: String,
    label: String,
    selected: Boolean,
    dark: Boolean,
    onClick: () -> Unit,
) {
    val color = parseHexColorOrFallback(hex)
    val ring = if (selected) MiuixTheme.colorScheme.primary else Color(QingyuTheme.dividerLine(dark))
    // 可点区撑到 48dp，色块视觉本体仍是 32dp；只放大命中面，不改视觉尺寸。
    Box(
        modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(onClick = onClick)
            // 色块只有颜色、没有文字，读屏默认只会念「按钮」；补上名字与单选语义。
            .semantics {
                contentDescription = label
                role = Role.RadioButton
                this.selected = selected
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(if (selected) 40.dp else 32.dp)
                .border(width = if (selected) 2.dp else 1.dp, color = ring, shape = CircleShape)
                .padding(if (selected) 4.dp else 0.dp)
                .clip(CircleShape)
                .background(color),
        )
    }
}

@Composable
private fun QingyuPageContentScope.TipsPage(onOpenCourseOverview: () -> Unit) {
    var showImport by rememberSaveable { mutableStateOf(false) }
    var showReminders by rememberSaveable { mutableStateOf(false) }
    QingyuPageList(
        innerPadding = innerPadding,
        scrollBehavior = scrollBehavior,
        horizontalPadding = QingyuPageCardMargin,
        extraTopPadding = 8.dp,
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(QingyuSectionGap),
    ) {
        item(key = "importMethods") {
            QingyuCard {
                ArrowPreference(
                    title = GuideStrings.guideImportMethodsTitle.text,
                    summary = GuideStrings.guideImportMethodsSubtitle.text,
                    onClick = { showImport = true },
                )
            }
        }
        item(key = "shortName") {
            QingyuCard {
                Column(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(GuideStrings.guideShortNameAdviceTitle.text, style = MiuixTheme.textStyles.body1)
                    Text(
                        text = GuideStrings.guideShortNameRecommendedExample.text,
                        style = MiuixTheme.textStyles.title2,
                        color = MiuixTheme.colorScheme.primary,
                    )
                    GuideParagraph(GuideStrings.guideShortNameAdviceSubtitle.text)
                }
                ArrowPreference(
                    title = GuideStrings.guideSetCourseShortNameAction.text,
                    onClick = onOpenCourseOverview,
                )
            }
        }
        item(key = "finalTips") {
            QingyuCard {
                ArrowPreference(
                    title = GuideStrings.guideFinalTipsTitle.text,
                    summary = GuideStrings.guideFinalTipsSummary.text,
                    onClick = { showReminders = true },
                )
            }
        }
    }
    QingyuSheet(
        show = showImport,
        title = GuideStrings.guideImportMethodsTitle.text,
        onDismissRequest = { showImport = false },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            GuideParagraph(GuideStrings.guideImportMethodStep1.text)
            GuideParagraph(GuideStrings.guideImportMethodStep2.text)
            GuideParagraph(GuideStrings.guideImportMethodStep3.text)
            Text(
                text = GuideStrings.guideImportMethodExtra.text,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
    QingyuSheet(
        show = showReminders,
        title = GuideStrings.guideFinalTipsTitle.text,
        onDismissRequest = { showReminders = false },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            GuideParagraph(GuideStrings.guideFinalTip1.text)
            GuideParagraph(GuideStrings.guideFinalTip2.text)
            GuideParagraph(GuideStrings.guideFinalTip3.text)
        }
    }
}

@Composable
private fun GuideBottomBar(
    isPrivacyPage: Boolean,
    isLastPage: Boolean,
    consentChecked: Boolean,
    onConsentChanged: (Boolean) -> Unit,
    requireConsent: Boolean,
    onExit: () -> Unit,
    onNext: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth()
            .background(Color(QingyuTheme.scaffoldBackground(isSystemInDarkTheme())))
            .navigationBarsPadding()
            .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 12.dp),
    ) {
        if (isPrivacyPage) {
            CheckboxPreference(
                title = GuideStrings.guidePrivacyConsentLabel.text,
                checked = consentChecked,
                onCheckedChange = onConsentChanged,
                insideMargin = PaddingValues(vertical = 8.dp),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (isPrivacyPage) {
                Button(onClick = onExit, modifier = Modifier.weight(1f)) {
                    Text(GuideStrings.exitAppAction.text)
                }
            }
            Button(
                onClick = onNext,
                enabled = !isPrivacyPage || consentChecked,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                val finish = if (requireConsent) GuideStrings.agreeAndStartAction else GuideStrings.gotItAction
                Text(if (isLastPage) finish.text else GuideStrings.guideNextButton.text, color = MiuixTheme.colorScheme.onPrimary)
            }
        }
    }
}

// ── 预览：Android Studio 里免装机看效果（2026-11-08 加，2026-11-09 补全状态）────────
//
// 一条预览 = 一个真实状态，覆盖「五页 × 首启 / 复看 × 明暗 × 大字号」以及页内分支：
//   · 欢迎页：首启（无返回）/ 复看（可返回）/ 暗色；
//   · 隐私页：待勾选（「下一步」禁用、次按钮变「退出」）/ 已勾选 / 复看（不显示勾选卡）/ 大字号；
//   · 权限页：探测中（转圈）/ 3 of 6（含「已开启待生效」）/ 0 of 6（含「建议检查」）/ 全开 / 暗色；
//   · 个性化页：默认档（宫格 + 液态玻璃 + 跟随系统 + 湖水蓝）/ 实体 + 暗色 + 竹林绿 / 大字号；
//   · 技巧页：首启末页（同意并开始）/ 复看末页（知道了）。
//
// 静态预览能落到指定页，靠 `UserGuidePage(initialPage = …)`——它只给 `rememberPagerState`
// 一个初值；首启未勾选隐私时仍被收在第 2 页，绕不过同意流程。
//
// 预览名用中文，和 WeatherCityPickerPage 等页一致。它们会计入 `CjkLiteralGateTest`
// 的文件计数：这是**预览样例**，不是屏上文案，基线里按文件登记，别当成 i18n 回归。

/** 权限页要看的六项真实状态：全开（对齐「权限都给够了」的正常形态）。 */
private val previewGuidePermissions = GuidePermissionState(
    notification = true,
    promotedIsland = true,
    promotedDeclared = true,
    autoStart = true,
    batteryUnrestricted = true,
    keepAliveAccessibility = true,
    doNotDisturbAccess = true,
)

/** 权限页 3 / 6：超级岛未开、清单已声明，未开文案走「已开启待生效」。 */
private val previewGuidePermissionsPartial = GuidePermissionState(
    notification = true,
    promotedIsland = false,
    promotedDeclared = true,
    autoStart = true,
    batteryUnrestricted = false,
    keepAliveAccessibility = true,
    doNotDisturbAccess = false,
)

/** 权限页 0 / 6：六项都探测过且都没开，清单未声明超级岛，未开文案走「建议检查」。 */
private val previewGuidePermissionsNone = GuidePermissionState(
    notification = false,
    promotedIsland = false,
    promotedDeclared = false,
    autoStart = false,
    batteryUnrestricted = false,
    keepAliveAccessibility = false,
    doNotDisturbAccess = false,
)

/** 个性化页默认档：宫格菜单 + 液态玻璃 + 跟随系统 + 湖水蓝。 */
private val previewGuideSettings = GuideSettingsSnapshot(
    homeMenuGrid = true,
    materialSolid = false,
    themeMode = GuideThemeMode.SYSTEM,
    seedHex = "#3B82F6",
)

/** 个性化页另一档：列表菜单 + 实体材质 + 暗色档 + 竹林绿（壁纸提示随实体材质隐藏）。 */
private val previewGuideSettingsSolid = GuideSettingsSnapshot(
    homeMenuGrid = false,
    materialSolid = true,
    themeMode = GuideThemeMode.DARK,
    seedHex = "#22C55E",
)

/** 个性化页的主题色豆（中文名 + 十六进制），与设置页同一批色语义。 */
private val previewGuideSeedOptions = listOf(
    GuideSeedOption(hex = "#3B82F6", label = "湖水蓝"),
    GuideSeedOption(hex = "#22C55E", label = "竹林绿"),
    GuideSeedOption(hex = "#F59E0B", label = "暖阳橙"),
    GuideSeedOption(hex = "#8B5CF6", label = "藤萝紫"),
    GuideSeedOption(hex = "#EF4444", label = "朱砂红"),
)

/** 一档预览的公共身体：起始页 + 模式 + 页内数据 + 外观档位。 */
@Composable
private fun PreviewUserGuidePage(
    initialPage: Int = 0,
    requirePrivacyConsent: Boolean = true,
    privacyChecked: Boolean = false,
    permissionState: GuidePermissionState = previewGuidePermissions,
    settings: GuideSettingsSnapshot = previewGuideSettings,
    dark: Boolean = false,
    textScale: Float = 1f,
) {
    QingyuPageTheme(isDark = dark, textScale = textScale) {
        UserGuidePage(
            requirePrivacyConsent = requirePrivacyConsent,
            initialPrivacyChecked = privacyChecked,
            initialPage = initialPage,
            permissionState = permissionState,
            settings = settings,
            seedOptions = previewGuideSeedOptions,
            onBack = {},
        )
    }
}

// ── 第 1 页 · 欢迎 ──

@Suppress("unused")
@Preview(name = "1/5 欢迎·首启", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun UserGuidePagePreviewWelcomeFirstRun() {
    PreviewUserGuidePage(initialPage = 0)
}

@Suppress("unused")
@Preview(name = "1/5 欢迎·复看", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun UserGuidePagePreviewWelcomeRevisit() {
    PreviewUserGuidePage(initialPage = 0, requirePrivacyConsent = false)
}

@Suppress("unused")
@Preview(name = "1/5 欢迎·暗色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun UserGuidePagePreviewWelcomeDark() {
    PreviewUserGuidePage(initialPage = 0, dark = true)
}

// ── 第 2 页 · 隐私 ──

@Suppress("unused")
@Preview(name = "2/5 隐私·待勾选", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun UserGuidePagePreviewPrivacyPending() {
    PreviewUserGuidePage(initialPage = 1)
}

@Suppress("unused")
@Preview(name = "2/5 隐私·已勾选", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun UserGuidePagePreviewPrivacyChecked() {
    PreviewUserGuidePage(initialPage = 1, privacyChecked = true)
}

@Suppress("unused")
@Preview(name = "2/5 隐私·复看", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun UserGuidePagePreviewPrivacyRevisit() {
    PreviewUserGuidePage(initialPage = 1, requirePrivacyConsent = false)
}

@Suppress("unused")
@Preview(name = "2/5 隐私·大字号 1.3", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun UserGuidePagePreviewPrivacyLargeText() {
    PreviewUserGuidePage(initialPage = 1, textScale = 1.3f)
}

// ── 第 3 页 · 系统权限 ──

@Suppress("unused")
@Preview(name = "3/5 权限·探测中", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun UserGuidePagePreviewPermissionsLoading() {
    PreviewUserGuidePage(
        initialPage = 2,
        privacyChecked = true,
        permissionState = GuidePermissionState(),
    )
}

@Suppress("unused")
@Preview(name = "3/5 权限·3/6", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun UserGuidePagePreviewPermissionsPartial() {
    PreviewUserGuidePage(
        initialPage = 2,
        privacyChecked = true,
        permissionState = previewGuidePermissionsPartial,
    )
}

@Suppress("unused")
@Preview(name = "3/5 权限·0/6", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun UserGuidePagePreviewPermissionsNone() {
    PreviewUserGuidePage(
        initialPage = 2,
        privacyChecked = true,
        permissionState = previewGuidePermissionsNone,
    )
}

@Suppress("unused")
@Preview(name = "3/5 权限·6/6", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun UserGuidePagePreviewPermissionsAllGranted() {
    PreviewUserGuidePage(initialPage = 2, privacyChecked = true)
}

@Suppress("unused")
@Preview(name = "3/5 权限·暗色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun UserGuidePagePreviewPermissionsDark() {
    PreviewUserGuidePage(initialPage = 2, privacyChecked = true, dark = true)
}

// ── 第 4 页 · 个性化 ──

@Suppress("unused")
@Preview(name = "4/5 个性化·默认", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun UserGuidePagePreviewPersonalizeDefault() {
    PreviewUserGuidePage(initialPage = 3, privacyChecked = true)
}

@Suppress("unused")
@Preview(name = "4/5 个性化·实体+暗色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun UserGuidePagePreviewPersonalizeSolidDark() {
    PreviewUserGuidePage(
        initialPage = 3,
        privacyChecked = true,
        settings = previewGuideSettingsSolid,
        dark = true,
    )
}

@Suppress("unused")
@Preview(name = "4/5 个性化·大字号 1.3", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun UserGuidePagePreviewPersonalizeLargeText() {
    PreviewUserGuidePage(initialPage = 3, privacyChecked = true, textScale = 1.3f)
}

// ── 第 5 页 · 使用技巧 ──

@Suppress("unused")
@Preview(name = "5/5 技巧·首启末页", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun UserGuidePagePreviewTipsFirstRun() {
    PreviewUserGuidePage(initialPage = 4, privacyChecked = true)
}

@Suppress("unused")
@Preview(name = "5/5 技巧·复看末页", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun UserGuidePagePreviewTipsRevisit() {
    PreviewUserGuidePage(initialPage = 4, requirePrivacyConsent = false)
}
