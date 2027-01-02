package com.mutx163.qingyu.pages.guide

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.mutx163.qingyu.app.AiDomainPageSessions
import com.mutx163.qingyu.pages.ai.AiOperationResult
import com.mutx163.qingyu.core.MiniJson
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuBackIconButton
import com.mutx163.qingyu.components.QingyuBrandGlow
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuCardDefaults
import com.mutx163.qingyu.components.QingyuGlassIconButton
import com.mutx163.qingyu.components.QingyuLoadingCenter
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
import com.mutx163.qingyu.pages.about.AboutAppIconBadge
import com.mutx163.qingyu.pages.timetable.TimetableStrings
import com.mutx163.qingyu.pages.timetable.day.parseHexColorOrFallback
import com.mutx163.qingyu.theme.QingyuTheme
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private object GuideWelcomeEntry : NavKey
private object GuidePermissionsEntry : NavKey

@Composable
fun UserGuidePage(
    requirePrivacyConsent: Boolean = false,
    initialPrivacyChecked: Boolean = false,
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
    onFirstRunChoice: ((FirstRunChoice, Boolean) -> GuideTarget)? = null,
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

    var privacyChecked by rememberSaveable { mutableStateOf(initialPrivacyChecked) }
    val gatedToPrivacy = requirePrivacyConsent && !privacyChecked

    // 首启模式没勾选隐私就不能跳过第 2 页：预览用的 initialPage 也走同一道闸。
    val startPage = if (requirePrivacyConsent && !initialPrivacyChecked) {
        initialPage.coerceIn(0, 1)
    } else {
        initialPage
    }
    val pageCount = when {
        onFirstRunChoice == null -> TOTAL_GUIDE_PAGES
        requirePrivacyConsent -> 2
        else -> 1
    }
    val pagerState = rememberPagerState(
        initialPage = startPage.coerceIn(0, pageCount - 1),
        pageCount = { pageCount },
    )
    val currentPage = pagerState.currentPage

    var welcomeChoice by rememberSaveable { mutableStateOf(WelcomeChoice.Start) }
    var firstRunChoice by rememberSaveable { mutableStateOf(FirstRunChoice.Import) }
    val guideBackStack = remember { navBackStackOf(GuideWelcomeEntry) }
    val closePermissions: () -> Unit = {
        if (guideBackStack.last() == GuidePermissionsEntry) guideBackStack.removeLastOrNull()
    }

    val goToPage: (Int) -> Unit = { target ->
        scope.launch { pagerState.animateScrollToPage(target.coerceIn(0, pageCount - 1)) }
    }

    fun proceed(choice: FirstRunChoice, checked: Boolean) {
        val target = onFirstRunChoice?.invoke(choice, checked)
        if (target == GuideTarget.Privacy) goToPage(1)
        if (target == GuideTarget.Restore) {
            goToPage(0)
            onRestoreBackup()
        }
    }

    fun selectFirstRunChoice(choice: FirstRunChoice) {
        firstRunChoice = choice
        proceed(choice, false)
    }

    fun openWelcomeTarget(choice: WelcomeChoice) {
        when (choice.target(needsConsent = gatedToPrivacy)) {
            WelcomeTarget.Privacy -> goToPage(1)
            WelcomeTarget.Permissions -> goToPage(2)
            WelcomeTarget.Import -> onImportCourses()
            WelcomeTarget.Restore -> onRestoreBackup()
        }
    }

    val guideAction by rememberUpdatedState<suspend (Map<*, *>) -> AiOperationResult>({ args ->
        when (val action = args["action"] as String) {
            "page", "next", "back" -> {
                val target = when (action) {
                    "next" -> currentPage + 1
                    "back" -> currentPage - 1
                    else -> (args["page"] as Number).toInt()
                }
                require(target in 0 until pageCount) { "ai_invalid_request" }
                if (gatedToPrivacy && target > 1) AiOperationResult.Failed("privacy_consent_required", "privacy_consent_required")
                else {
                    pagerState.animateScrollToPage(target)
                    AiOperationResult.Completed(MiniJson.encode(mapOf("page" to pagerState.currentPage, "pageCount" to pageCount)))
                }
            }
            "permission" -> {
                val permission = GuidePermissionAction.valueOf(args["permission"] as String)
                onPermissionAction(permission)
                AiOperationResult.Completed(MiniJson.encode(mapOf("status" to "permission_flow_started", "permission" to permission.name, "granted" to null)))
            }
            "refresh" -> {
                onRefreshPermissions()
                AiOperationResult.Completed("{\"refreshRequested\":true}")
            }
            "state" -> AiOperationResult.Completed(MiniJson.encode(mapOf(
                "page" to currentPage, "pageCount" to pageCount, "privacyConsentRequired" to gatedToPrivacy,
                "permissions" to UserGuideModel.permissionItems(permissionState).map { mapOf("id" to it.id, "title" to it.title, "enabled" to it.enabled) },
                "settings" to mapOf("homeMenuGrid" to settings.homeMenuGrid, "materialSolid" to settings.materialSolid,
                    "themeMode" to settings.themeMode.name, "seedHex" to settings.seedHex))))
            else -> AiOperationResult.Failed("ai_invalid_request", "ai_invalid_request")
        }
    })
    val guideSession: suspend (Map<*, *>) -> AiOperationResult = remember { { args -> guideAction(args) } }
    DisposableEffect(guideSession) {
        AiDomainPageSessions.guide = guideSession
        onDispose { if (AiDomainPageSessions.guide === guideSession) AiDomainPageSessions.guide = null }
    }

    val back: () -> Unit = back@{
        if (currentPage == 0) return@back onBack()
        goToPage(currentPage - 1)
    }
    BackHandler(enabled = currentPage > 0, onBack = back)

    QingyuPageTheme(isDark = dark, seedColor = settings.seedHex) {
        NavDisplay(
            backStack = guideBackStack,
            modifier = Modifier.fillMaxSize(),
            onBack = closePermissions,
            transition = NavTransitions.MiuixDefault,
            effects = NavDisplayEffects.Default,
        ) {
            entry<GuideWelcomeEntry> {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    userScrollEnabled = false,
                ) { page ->
                    if (page == 0) {
                        val colors = MiuixTheme.colorScheme
                        Scaffold(
                            containerColor = onFirstRunChoice?.let {
                                lerp(colors.surfaceContainer, colors.primary, 0.06f)
                            } ?: colors.background,
                            topBar = {
                                Row(
                                    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (!requirePrivacyConsent) QingyuBackIconButton(onBack = back)
                                    if (!requirePrivacyConsent) {
                                        Spacer(Modifier.weight(1f))
                                        Button(
                                            onClick = {
                                                if (guideBackStack.last() != GuideWelcomeEntry) return@Button
                                                onRefreshPermissions()
                                                guideBackStack.add(GuidePermissionsEntry)
                                            },
                                            colors = ButtonDefaults.buttonColors(color = Color.Transparent),
                                        ) {
                                            Text(
                                                text = GuideStrings.guidePermissionsPageTitle.text,
                                                style = MiuixTheme.textStyles.body2,
                                                color = colors.onSurface,
                                            )
                                        }
                                    }
                                }
                            },
                            bottomBar = actions@{
                                if (onFirstRunChoice != null) {
                                    Box(
                                        Modifier.fillMaxWidth().navigationBarsPadding(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Column(
                                            Modifier.widthIn(max = 480.dp).fillMaxWidth()
                                                .padding(horizontal = 24.dp, vertical = 12.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            FirstRunActions(::selectFirstRunChoice)
                                            Button(
                                                onClick = { selectFirstRunChoice(FirstRunChoice.Later) },
                                                modifier = Modifier.fillMaxWidth(),
                                                minHeight = 48.dp,
                                                colors = ButtonDefaults.buttonColors(color = Color.Transparent),
                                            ) {
                                                Text(
                                                    text = TimetableStrings.timetableLater.text,
                                                    style = MiuixTheme.textStyles.body2,
                                                    color = colors.onSurfaceVariantSummary,
                                                    textAlign = TextAlign.Center,
                                                )
                                            }
                                        }
                                    }
                                    return@actions
                                }
                                WelcomeActions { choice ->
                                    welcomeChoice = choice
                                    if (choice == WelcomeChoice.Start) {
                                        goToPage(1)
                                        return@WelcomeActions
                                    }
                                    openWelcomeTarget(choice)
                                }
                            },
                        ) { innerPadding ->
                            Box(Modifier.fillMaxSize()) {
                                QingyuBrandGlow(
                                    modifier = Modifier.matchParentSize(),
                                    visible = currentPage == 0 || pagerState.isScrollInProgress,
                                    fullPage = true,
                                )
                                Box(Modifier.fillMaxSize().padding(innerPadding)) welcome@{
                                    if (onFirstRunChoice != null) {
                                        FirstRunWelcome()
                                        return@welcome
                                    }
                                    WelcomePage()
                                }
                            }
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
                        onBack = back,
                        actions = {
                            if (page == 2) {
                                QingyuGlassIconButton(
                                    onClick = onRefreshPermissions,
                                    icon = MiuixIcons.Symbol.Refresh.toImageVector(),
                                    contentDescription = GuideStrings.refreshStatusTooltip.text,
                                )
                            }
                            if (onFirstRunChoice == null) {
                                Text(
                                    text = "${page + 1} / $pageCount",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                )
                            }
                        },
                        bottomBar = {
                            GuideBottomBar(
                                isPrivacyPage = requirePrivacyConsent && page == 1,
                                isLastPage = page == pageCount - 1,
                                consentChecked = privacyChecked,
                                onConsentChanged = {
                                    privacyChecked = it
                                    onPrivacyConsentChanged(it)
                                },
                                requireConsent = requirePrivacyConsent,
                                onExit = onBack,
                                onNext = next@{
                                    if (onFirstRunChoice != null) {
                                        proceed(firstRunChoice, privacyChecked)
                                        return@next
                                    }
                                    when (page) {
                                        1 -> openWelcomeTarget(welcomeChoice)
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
            entry<GuidePermissionsEntry> {
                QingyuPageScaffold(
                    title = GuideStrings.guidePermissionsPageTitle.text,
                    onBack = closePermissions,
                    actions = {
                        QingyuGlassIconButton(
                            onClick = onRefreshPermissions,
                            icon = MiuixIcons.Symbol.Refresh.toImageVector(),
                            contentDescription = GuideStrings.refreshStatusTooltip.text,
                        )
                    },
                ) {
                    PermissionsPage(permissionState, onPermissionAction)
                }
            }
        }
    }
}

private const val TOTAL_GUIDE_PAGES = 5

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
private fun FirstRunWelcome() {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        BoxWithConstraints(Modifier.weight(1f, fill = false).padding(bottom = 24.dp)) {
            AboutAppIconBadge(size = maxHeight.coerceAtMost(100.dp))
        }
        Text(
            text = GuideStrings.welcomeAppName.text,
            style = MiuixTheme.textStyles.title1.shiftWeight(QingyuWeightDelta.MEDIUM),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = GuideStrings.welcomeSubtitle.text,
            style = MiuixTheme.textStyles.body1,
            color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.76f),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun WelcomePage() {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        val artHeight = (maxHeight * 0.4f).coerceAtMost(164.dp)
        val iconSize = (artHeight * 0.54f).coerceAtMost(88.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(artHeight), contentAlignment = Alignment.Center) {
                AboutAppIconBadge(size = iconSize)
            }
            Text(GuideStrings.welcomeAppName.text, style = MiuixTheme.textStyles.title1)
            Spacer(Modifier.height(8.dp))
            Text(
                text = GuideStrings.welcomeSubtitle.text,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.82f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun FirstRunActions(onChoice: (FirstRunChoice) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Button(
            onClick = { onChoice(FirstRunChoice.Import) },
            modifier = Modifier.fillMaxWidth(),
            minHeight = 56.dp,
            colors = ButtonDefaults.buttonColorsPrimary(),
        ) {
            Text(
                text = GuideStrings.importTimetableTitle.text,
                style = MiuixTheme.textStyles.body1.shiftWeight(QingyuWeightDelta.MEDIUM),
                color = MiuixTheme.colorScheme.onPrimary,
                textAlign = TextAlign.Center,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button(
                onClick = { onChoice(FirstRunChoice.Manual) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
                minHeight = 56.dp,
                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 16.dp),
            ) {
                Text(
                    text = TimetableStrings.timetableManual.text,
                    style = MiuixTheme.textStyles.body2,
                    textAlign = TextAlign.Center,
                )
            }
            Button(
                onClick = { onChoice(FirstRunChoice.Restore) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
                minHeight = 56.dp,
                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 16.dp),
            ) {
                Text(
                    text = GuideStrings.restoreBackupTitle.text,
                    style = MiuixTheme.textStyles.body2,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun WelcomeActions(onChoice: (WelcomeChoice) -> Unit) {
    Column(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Button(
            onClick = { onChoice(WelcomeChoice.Start) },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColorsPrimary(),
        ) {
            Text(GuideStrings.startUsingTitle.text, color = MiuixTheme.colorScheme.onPrimary)
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.Center) {
            val colors = ButtonDefaults.buttonColors(color = Color.Transparent)
            Button(onClick = { onChoice(WelcomeChoice.Import) }, colors = colors, modifier = Modifier.weight(1f)) {
                Text(GuideStrings.importTimetableTitle.text, textAlign = TextAlign.Center)
            }
            Button(onClick = { onChoice(WelcomeChoice.Restore) }, colors = colors, modifier = Modifier.weight(1f)) {
                Text(GuideStrings.restoreBackupTitle.text, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun QingyuPageContentScope.PrivacyPage(requireConsent: Boolean) {
    val uriHandler = LocalUriHandler.current
    var policyAddress by rememberSaveable { mutableStateOf<String?>(null) }
    QingyuPageList(
        innerPadding = innerPadding,
        scrollBehavior = scrollBehavior,
        scrollOnlyOnOverflow = true,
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
        scrollOnlyOnOverflow = true,
        horizontalPadding = QingyuPageCardMargin,
        extraTopPadding = 8.dp,
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(QingyuSectionGap),
    ) {
        if (state.isLoading) {
            item(key = "loading") {
                QingyuLoadingCenter(fillPage = false)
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
        scrollOnlyOnOverflow = true,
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
        scrollOnlyOnOverflow = true,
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
        val previewChoice: (FirstRunChoice, Boolean) -> GuideTarget = { _, _ -> GuideTarget.Privacy }
        UserGuidePage(
            onFirstRunChoice = previewChoice.takeIf { requirePrivacyConsent && initialPage <= 1 },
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
