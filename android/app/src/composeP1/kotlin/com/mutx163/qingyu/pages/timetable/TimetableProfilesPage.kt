package com.mutx163.qingyu.pages.timetable

import top.yukonga.miuix.kmp.glass.GlassTextField
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState

import com.mutx163.qingyu.core.TimetableProfileDraft
import androidx.compose.animation.AnimatedVisibility
import com.mutx163.qingyu.components.LocalAppSnackbar
import top.yukonga.miuix.kmp.glass.GlassDialog
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import com.mutx163.qingyu.pages.settings.SettingsStringsExt2
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeManagementStrings
import com.mutx163.qingyu.components.QingyuSectionTitle
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuCardDefaults
import com.mutx163.qingyu.components.QingyuGlassIconButton
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.components.QingyuSheet
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.rememberShellShouldShowBackButton
import com.mutx163.qingyu.components.shiftWeight
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.theme.QingyuTheme
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.glass.GlassPopup
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Alarm
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.Clear
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.RadioButtonLocation
import top.yukonga.miuix.kmp.preference.RadioButtonPreferenceDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 领域模型转换为展示条目。
 *
 * `TimetableProfileItem` 由模型层（`main/…/pages/timetable/TimetableProfilesModel.kt`）定义，
 * 渲染层不再重复声明一份同名同包的数据类——那样模型层一旦被编进同一个变体就是重名冲突。
 */
fun TimetableProfile.toItem(isActive: Boolean): TimetableProfileItem =
    TimetableProfileItem(
        id = id,
        name = name,
        courseCount = courses.size,
        currentWeek = currentWeek,
        semesterStartDate = settings.semesterStartDate,
        firstSectionStartTime = settings.sections.firstOrNull()?.startTime,
        isPartnerImported = isPartnerImported,
        isActive = isActive,
    )

/**
 * 示例数据，供开发预览或壳使用。
 */
fun sampleProfileItems(): List<TimetableProfileItem> = listOf(
    TimetableProfileItem(
        id = "profile_1",
        name = "大二下学期",
        courseCount = 12,
        currentWeek = 8,
        isPartnerImported = false,
        isActive = true,
    ),
    TimetableProfileItem(
        id = "profile_2",
        name = "考研自习",
        courseCount = 4,
        currentWeek = 8,
        isPartnerImported = false,
        isActive = false,
    ),
    TimetableProfileItem(
        id = "profile_3",
        name = "小柒的课表",
        courseCount = 9,
        currentWeek = 8,
        isPartnerImported = true,
        isActive = false,
    ),
)

class TimetableProfileNavigation(
    val controller: TimetableProfilesController,
    val onImport: (TimetableProfileDraft) -> Unit,
    val onManual: (TimetableProfileDraft) -> Unit,
    val onView: () -> Unit,
)

private enum class ProfileMethod { Import, Manual, Later }

@Composable
fun TimetableProfilesPage(
    profiles: List<TimetableProfileItem>,
    onBack: () -> Unit,
    onCreateProfile: (name: String) -> Unit,
    onSwitchProfile: (profileId: String) -> Unit,
    onRenameProfile: (profileId: String, newName: String) -> Unit,
    onDuplicateProfile: (profileId: String) -> Unit,
    onClearCourses: (profileId: String) -> Unit,
    onDeleteProfile: (profileId: String) -> Unit,
    modifier: Modifier = Modifier,
    toastMessage: String? = null,
    onDismissToast: (() -> Unit)? = null,
    navigation: TimetableProfileNavigation? = null,
) {
    val dark = isSystemInDarkTheme()

    // 弹窗状态
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var copyId by rememberSaveable { mutableStateOf<String?>(null) }
    var activeMenuProfile by remember { mutableStateOf<TimetableProfileItem?>(null) }
    var menuAnchorBounds by remember { mutableStateOf(Rect.Zero) }
    var renamingProfile by remember { mutableStateOf<TimetableProfileItem?>(null) }
    var clearingProfile by remember { mutableStateOf<TimetableProfileItem?>(null) }
    var deletingProfile by remember { mutableStateOf<TimetableProfileItem?>(null) }
    var localToast by remember { mutableStateOf<String?>(null) }
    val onViewProfile = navigation?.onView ?: onBack

    fun duplicate(profile: TimetableProfileItem) {
        if (navigation == null) return onDuplicateProfile(profile.id)
        copyId = profile.id
        showCreateDialog = true
    }

    fun openProfile(result: TimetableProfileActionResult) {
        if (result is TimetableProfileActionResult.Success) {
            showCreateDialog = false
            onViewProfile()
            return
        }
        localToast = result.toastOrNull()
    }

    fun selectProfile(profile: TimetableProfileItem) {
        if (profile.isActive) return onViewProfile()
        if (navigation == null) return onSwitchProfile(profile.id)
        openProfile(navigation.controller.switchProfile(profile.id))
    }

    val appSnackbar = LocalAppSnackbar.current
    val currentToast = toastMessage ?: localToast
    // ⚠️ key 必须是 [currentToast]（两条来源的合集），不能只写 `localToast`：
    // 宿主喂的是 `toastMessage`（控制器算好的「已创建 / 已切换 / 已删除」），
    // 只拿 localToast 当 key 时宿主文案变化不会重启本 effect ⇒ 提示**永远不走**。
    LaunchedEffect(currentToast) {
        if (currentToast != null) {
            // 宿主（壳里挂一次的官方 Snackbar）负责显示、超时与滑走；这里只负责把两条来源清干净。
            appSnackbar.show(currentToast)
            localToast = null
            onDismissToast?.invoke()
        }
    }

    // Dart timetable_profiles_screen.dart:27-29 的 HyperosSubpage 标题是纯 Text ⇒ 可折叠大标题。
    val scrollBehavior = MiuixScrollBehavior()
    val menuProfile = rememberLastNonNull(activeMenuProfile)

    Scaffold(
        modifier = modifier,
        containerColor = Color(QingyuTheme.scaffoldBackground(dark)),
        topBar = {
            TopAppBar(
                title = TimetableStrings.timetableProfilesTitle.text,
                largeTitle = TimetableStrings.timetableProfilesTitle.text,
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    if (rememberShellShouldShowBackButton()) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.ChevronBackward.toImageVector(),
                                contentDescription = TimetableStrings.cancelAction.text,
                                tint = Color(QingyuTheme.actionIcon(dark)),
                            )
                        }
                    }
                },
                // 右上动作键与左上返回键同一套外观：共享玻璃圆底 + 细边 + 小外浮影。
                actions = {
                    QingyuGlassIconButton(
                        onClick = {
                            copyId = null
                            showCreateDialog = true
                        },
                        contentDescription = TimetableStrings.createTimetableTooltip.text,
                        icon = MiuixIcons.Symbol.Add.toImageVector(),
                        tint = Color(QingyuTheme.actionIcon(dark)),
                    )
                },
            )
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            QingyuPageList(
                innerPadding = innerPadding,
                scrollBehavior = scrollBehavior,
                extraTopPadding = 8.dp,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    // 组件内部已算一次 innerPadding 底部；保持原先「再叠一次 + 8dp」的账。
                    bottom = innerPadding.calculateBottomPadding() + 8.dp,
                ),
            ) {
                items(profiles, key = { it.id }) { profile ->
                    val surface = MiuixTheme.colorScheme.surfaceContainer
                    val tint = when (profile.isActive) {
                        true -> lerp(surface, MiuixTheme.colorScheme.primary, 0.12f)
                        false -> surface
                    }
                    QingyuCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.defaultColors(color = tint),
                    ) {
                        TimetableProfileRow(
                            profile = profile,
                            dark = dark,
                            onSelect = { selectProfile(profile) },
                            onDuplicate = { duplicate(profile) },
                            onMoreClick = { bounds ->
                                menuAnchorBounds = bounds
                                activeMenuProfile = profile
                            },
                        )
                    }
                }
            }

            ProfileMoreActionsDialog(
                profileOrNull = activeMenuProfile,
                show = activeMenuProfile != null,
                canDelete = menuProfile?.let { profiles.size > 1 && !it.isPartnerImported } ?: false,
                anchorBounds = menuAnchorBounds,
                onDismiss = { activeMenuProfile = null },
                onSwitch = {
                    activeMenuProfile = null
                    menuProfile?.let { selectProfile(it) }
                },
                onRename = {
                    activeMenuProfile = null
                    renamingProfile = menuProfile
                },
                onDuplicate = {
                    activeMenuProfile = null
                    menuProfile?.let { duplicate(it) }
                },
                onClear = {
                    activeMenuProfile = null
                    clearingProfile = menuProfile
                },
                onDelete = {
                    activeMenuProfile = null
                    deletingProfile = menuProfile
                },
                onCannotDeleteWarning = {
                    activeMenuProfile = null
                    localToast = TimetableStrings.keepAtLeastOneProfile.text
                },
            )
        }
    }

    // ── 4. 弹窗与对话框 ──

    // 4.1 新建课表弹窗：**常驻组合**，显隐只由 `show` 驱动。
    // 条件挂载会让官方退场动画一次都播不出来（2026-11-02 弹层债口径）。
    val sourceId = copyId
    CreateProfileDialog(
        show = showCreateDialog,
        source = profiles.firstOrNull { it.id == sourceId || (sourceId == null && it.isActive) },
        copying = sourceId != null,
        canAddCourses = navigation != null,
        onDismiss = { showCreateDialog = false },
        onConfirm = { name, method ->
            if (navigation != null) {
                if (sourceId != null) {
                    openProfile(navigation.controller.duplicateProfile(sourceId, name))
                    return@CreateProfileDialog
                }
                val draft = navigation.controller.prepareProfile(name)
                when (method) {
                    ProfileMethod.Import -> {
                        showCreateDialog = false
                        navigation.onImport(draft)
                    }
                    ProfileMethod.Manual -> {
                        showCreateDialog = false
                        navigation.onManual(draft)
                    }
                    ProfileMethod.Later -> openProfile(navigation.controller.createProfile(draft))
                }
                return@CreateProfileDialog
            }
            showCreateDialog = false
            onCreateProfile(name)
        },
    )

    // 4.3 重命名弹窗
    val renameTarget = rememberLastNonNull(renamingProfile)
    RenameProfileDialog(
        profileOrNull = renamingProfile,
        show = renamingProfile != null,
        onDismiss = { renamingProfile = null },
        onConfirm = { newName ->
            renamingProfile = null
            renameTarget?.let { onRenameProfile(it.id, newName) }
        },
    )

    // 4.4 清空课程确认弹窗
    val clearTarget = rememberLastNonNull(clearingProfile)
    ClearCoursesConfirmDialog(
        profileOrNull = clearingProfile,
        show = clearingProfile != null,
        onDismiss = { clearingProfile = null },
        onConfirm = {
            clearingProfile = null
            clearTarget?.let { onClearCourses(it.id) }
        },
    )

    // 4.5 删除课表确认弹窗
    val deleteTarget = rememberLastNonNull(deletingProfile)
    DeleteProfileConfirmDialog(
        profileOrNull = deletingProfile,
        show = deletingProfile != null,
        onDismiss = { deletingProfile = null },
        onConfirm = {
            deletingProfile = null
            deleteTarget?.let { onDeleteProfile(it.id) }
        },
    )
}

/**
 * 兼容接收领域模型 [TimetableProfile] 列表的重载。
 */
@Composable
fun TimetableProfilesPage(
    profiles: List<TimetableProfile>,
    activeProfileId: String,
    onBack: () -> Unit,
    onCreateProfile: (name: String) -> Unit,
    onSwitchProfile: (profileId: String) -> Unit,
    onRenameProfile: (profileId: String, newName: String) -> Unit,
    onDuplicateProfile: (profileId: String) -> Unit,
    onClearCourses: (profileId: String) -> Unit,
    onDeleteProfile: (profileId: String) -> Unit,
    modifier: Modifier = Modifier,
    toastMessage: String? = null,
    onDismissToast: (() -> Unit)? = null,
) {
    val items = remember(profiles, activeProfileId) {
        profiles.map { it.toItem(isActive = it.id == activeProfileId) }
    }
    TimetableProfilesPage(
        profiles = items,
        onBack = onBack,
        onCreateProfile = onCreateProfile,
        onSwitchProfile = onSwitchProfile,
        onRenameProfile = onRenameProfile,
        onDuplicateProfile = onDuplicateProfile,
        onClearCourses = onClearCourses,
        onDeleteProfile = onDeleteProfile,
        modifier = modifier,
        toastMessage = toastMessage,
        onDismissToast = onDismissToast,
    )
}

/**
 * 单个课表条目行展示。
 */
@Composable
private fun TimetableProfileRow(
    profile: TimetableProfileItem,
    dark: Boolean,
    onSelect: () -> Unit,
    onDuplicate: () -> Unit,
    onMoreClick: (Rect) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = profile.name,
                    style = MiuixTheme.textStyles.main.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val week = TimetableStrings.formatWeekLabel(profile.currentWeek.toInt())
                Text(
                    text = when (profile.isActive) {
                        true -> "${TimetableStrings.timetableProfileActiveBadge.text} · $week"
                        false -> week
                    },
                    color = when (profile.isActive) {
                        true -> MiuixTheme.colorScheme.primary
                        false -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                    style = MiuixTheme.textStyles.footnote1.shiftWeight(QingyuWeightDelta.MEDIUM),
                )
            }
            if (!profile.isPartnerImported) {
                var moreBounds by remember { mutableStateOf(Rect.Zero) }
                IconButton(
                    onClick = { onMoreClick(moreBounds) },
                    modifier = Modifier.size(48.dp).onGloballyPositioned { moreBounds = it.boundsInWindow() },
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.More.toImageVector(),
                        contentDescription = TimetableStrings.moreActionsTooltip.text,
                        tint = Color(QingyuTheme.actionIcon(dark)),
                    )
                }
            }
        }
        ProfileStatistics(profile)
        if (profile.isPartnerImported) {
            PartnerBadge(dark)
            Text(text = TimetableStrings.coupleTimetablePartnerReadOnlyBadge.text)
            return@Column
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(modifier = Modifier.weight(1f), onClick = onDuplicate) {
                Text(text = TimetableStrings.duplicateAction.text, textAlign = TextAlign.Center)
            }
            Button(
                modifier = Modifier.weight(1.6f),
                onClick = onSelect,
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                val action = when (profile.isActive) {
                    true -> TimetableStrings.timetableView
                    false -> TimetableStrings.switchToThisTimetable
                }
                Text(text = action.text, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun ProfileStatistics(profile: TimetableProfileItem) {
    val date = profile.semesterStartDate?.toLocalDate()?.toString() ?: "—"
    val stats = listOf(
        TimeSchemeManagementStrings.courseCountLabel.text to profile.courseCount.toString(),
        SettingsStringsExt2.semesterStartDateLabel.text to date,
        TimetableStrings.formatSection(1) to (profile.firstSectionStartTime ?: "—"),
    )
    val muted = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val labelStyle = MiuixTheme.textStyles.footnote1
    val valueStyle = MiuixTheme.textStyles.body2.shiftWeight(QingyuWeightDelta.SEMIBOLD)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        if (maxWidth < 300.dp * LocalDensity.current.fontScale) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                stats.forEach { (label, value) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, modifier = Modifier.weight(1f), style = labelStyle, color = muted)
                        Text(value, style = valueStyle)
                    }
                }
            }
            return@BoxWithConstraints
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            stats.forEachIndexed { index, (label, value) ->
                val weight = when (index == 1) {
                    true -> 1.6f
                    false -> 1f
                }
                Column(Modifier.weight(weight), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(label, style = labelStyle, color = muted)
                    Text(value, style = valueStyle)
                }
            }
        }
    }
}

private fun TimetableProfileItem.calendarSummary(): String {
    val date = semesterStartDate?.toLocalDate()?.toString() ?: "—"
    return TimetableStrings.timetableCalendarSummary.filled("date" to date, "time" to (firstSectionStartTime ?: "—"))
}

/**
 * 结伴 / 情侣课表徽标。
 */
@Composable
private fun PartnerBadge(dark: Boolean) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color(QingyuTheme.primary(dark = dark)).copy(alpha = 0.12f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = TimetableStrings.coupleTimetableTitle.text,
            style = MiuixTheme.textStyles.footnote2.shiftWeight(QingyuWeightDelta.MEDIUM),
            color = Color(QingyuTheme.primary(dark = dark)),
        )
    }
}

/**
 * 新建课表对话框。
 */
@Composable
private fun CreateProfileDialog(
    show: Boolean,
    source: TimetableProfileItem?,
    copying: Boolean,
    canAddCourses: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, ProfileMethod) -> Unit,
) {
    val nameInputState = rememberSaveable(show, copying, saver = TextFieldState.Saver) {
        val initial = when (copying) {
            true -> TimetableStrings.themeDuplicateCopyName.filled("name", source?.name.orEmpty())
            false -> ""
        }
        TextFieldState(initial)
    }
    val chooseMethod = canAddCourses && !copying
    var method by rememberSaveable(show, chooseMethod) {
        mutableStateOf(ProfileMethod.Import.takeIf { chooseMethod } ?: ProfileMethod.Later)
    }
    val title = when (copying) {
        true -> TimetableStrings.timetableCopyTitle
        false -> TimetableStrings.createTimetableTitle
    }
    val confirm = when (copying) {
        true -> TimetableStrings.timetableCreateCopy
        false -> when (method) {
            ProfileMethod.Import -> TimetableStrings.timetableContinueImport
            ProfileMethod.Manual -> TimetableStrings.timetableStartAdding
            ProfileMethod.Later -> TimetableStrings.timetableCreateEmpty
        }
    }
    QingyuSheet(
        show = show,
        title = title.text,
        onDismissRequest = onDismiss,
        contentScrolls = true,
    ) {
        val formScroll = rememberScrollState()
        val canScrollForm = formScroll.canScrollBackward || formScroll.canScrollForward
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // 官方弹层已避让键盘；正文按剩余空间收缩，给顶部留出余量。
            Column(Modifier.fillMaxWidth().heightIn(max = maxHeight * 0.8f)) {
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .scrollEndHaptic()
                        .overScrollVertical(isEnabled = { canScrollForm })
                        .verticalScroll(formScroll, enabled = canScrollForm),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Column {
                        QingyuSectionTitle(
                            text = TimetableStrings.timetableNameLabel.text,
                            insideMargin = PaddingValues(start = 16.dp, end = 16.dp, bottom = 8.dp),
                        )
                        GlassTextField(
                            lineLimits = TextFieldLineLimits.SingleLine,
                            state = nameInputState,
                            label = TimetableStrings.timetableNameHint.text,
                            colors = TextFieldDefaults.textFieldColors(
                                backgroundColor = Color(QingyuTheme.textFieldContainer(isSystemInDarkTheme())),
                            ),
                            useLabelAsPlaceholder = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (source != null) {
                            Column(
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (copying) {
                                    Text(
                                        text = TimetableStrings.timetableCopySource.filled("name", source.name),
                                        style = MiuixTheme.textStyles.body2.shiftWeight(QingyuWeightDelta.MEDIUM),
                                    )
                                    Text(
                                        text = TimetableStrings.formatCoursesAndWeekSummary(source.courseCount, source.currentWeek.toInt()),
                                        style = MiuixTheme.textStyles.footnote1,
                                    )
                                    Text(text = source.calendarSummary(), style = MiuixTheme.textStyles.footnote1)
                                }
                                if (!copying) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = MiuixIcons.Symbol.Alarm.toImageVector(),
                                            contentDescription = null,
                                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = TimetableStrings.timetableCarryTime.filled(
                                                "name" to source.name,
                                                "time" to (source.firstSectionStartTime ?: "—"),
                                            ),
                                            style = MiuixTheme.textStyles.footnote1,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (chooseMethod) {
                        Column(
                            modifier = Modifier.padding(top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            QingyuSectionTitle(
                                text = TimetableStrings.addCourseTitle.text,
                                insideMargin = PaddingValues(horizontal = 16.dp),
                            )
                            QingyuCard(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = QingyuCardDefaults.SettingsGroupCorner,
                            ) {
                                ProfileMethod.entries.forEach { option ->
                                    RadioButtonPreference(
                                        title = when (option) {
                                            ProfileMethod.Import -> TimetableStrings.importTimetableTitle.text
                                            ProfileMethod.Manual -> TimetableStrings.timetableManual.text
                                            ProfileMethod.Later -> TimetableStrings.timetableLater.text
                                        },
                                        selected = method == option,
                                        onClick = { method = option },
                                        radioButtonLocation = RadioButtonLocation.End,
                                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                                        colors = RadioButtonPreferenceDefaults.radioButtonPreferenceColors(
                                            selectedTitleColor = BasicComponentDefaults.titleColor(),
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = when (copying) {
                            true -> TimetableStrings.timetableCopyNote.text
                            false -> TimetableStrings.timetableNewProfileNote.text
                        },
                        modifier = Modifier.padding(horizontal = 16.dp),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = bottomInset),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(),
                    ) {
                        Text(text = TimetableStrings.cancelAction.text)
                    }
                    Button(
                        enabled = nameInputState.text.toString().isNotBlank(),
                        onClick = { onConfirm(nameInputState.text.toString().trim(), method) },
                        modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                        colors = ButtonDefaults.buttonColorsPrimary(),
                    ) {
                        Text(text = confirm.text, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

/**
 * 重命名课表对话框。
 */
@Composable
private fun RenameProfileDialog(
    profileOrNull: TimetableProfileItem?,
    show: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    // 常驻组合：退场动画期间入参已被宿主置空，用最后一份非空快照继续渲染。
    val current = rememberLastNonNull(profileOrNull)
    val nameInputState = remember { TextFieldState("") }
    // 拍板 #1：全仓统一「不加自动聚焦」；打开时回填名称（Dart 每次弹窗都是新控制器）。
    LaunchedEffect(show) {
        if (show && current != null) nameInputState.setTextAndPlaceCursorAtEnd(current.name)
    }

    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        show = show,
        title = TimetableStrings.renameTimetableTitle.text,
        onDismissRequest = onDismiss,
        insideMargin = DpSize(16.dp, 16.dp),
    ) {
        val profile = current ?: return@GlassDialog
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            GlassTextField(
                lineLimits = TextFieldLineLimits.SingleLine,
                state = nameInputState,
                label = TimetableStrings.timetableNameHint.text,
                // 发布版这两个弹窗传的是 `hint:`（`hyperos_text_field.dart:47-48`：
                // 只有 hint 时 `useLabelAsPlaceholder = true`）⇒ 文案在框里当占位、输入后消失。
                // miuix 默认是浮动标签（`TextField.kt:89` 默认 false），会让「例如：大二下」
                // 变成常驻的小标题浮在行上方——与本页其余文案的占位口径也不同。
                useLabelAsPlaceholder = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 取消键用 miuix 官方 secondary 实心按钮（`buttonColors()` = secondaryVariant 底 +
                // onSecondaryVariant 字），与确认键同一形制、同 12dp 间距：发布版这两颗都是
                // `HyperosButton`（`hyperos_dialog.dart:127-177` 的两动作分支），不是文字链。
                // 原来用透明 `TextButton`，与右侧实心确认键一轻一重，读起来像「取消」是链接。
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(),
                ) {
                    Text(text = TimetableStrings.cancelAction.text)
                }
                Button(
                    enabled = nameInputState.text.toString().isNotBlank() && nameInputState.text.toString().trim() != profile.name,
                    onClick = {
                        val trimmed = nameInputState.text.toString().trim()
                        if (trimmed.isNotEmpty() && trimmed != profile.name) {
                            onConfirm(trimmed)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(text = TimetableStrings.renameAction.text)
                }
            }
        }
    }
}

/**
 * 清空课程二次确认对话框。
 */
@Composable
private fun ClearCoursesConfirmDialog(
    profileOrNull: TimetableProfileItem?,
    show: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    // 常驻组合：退场动画期间仍用最后一份非空快照渲染正文。
    val current = rememberLastNonNull(profileOrNull)
    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        show = show,
        title = TimetableStrings.clearCurrentTimetableTitle.text,
        summary = current?.let { TimetableStrings.formatClearCurrentTimetableMessage(it.name) },
        onDismissRequest = onDismiss,
        insideMargin = DpSize(16.dp, 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 取消键：官方 secondary 实心按钮（发布版两颗动作都是 HyperosButton，
            // 见清空/删除确认的两处调用 `showHyperosConfirmDialog`）。
            Button(
                modifier = Modifier.weight(1f),
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(),
            ) {
                Text(text = TimetableStrings.cancelAction.text)
            }
            // 清空确认键是**主色实心**：发布版 `_clearActiveProfileCourses`（`timetable_profiles_screen.dart:236-242`）
            // 调 `showHyperosConfirmDialog` 时**没有**传 `destructive` ⇒ 确认键走 primary 变体。
            // 危险色只留给「删除课表」那一条（同一文件 `:288-293` 明确 `destructive: true`）。
            Button(
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(text = TimetableStrings.clearAction.text)
            }
        }
    }
}

/**
 * 删除课表二次确认对话框。
 */
@Composable
private fun DeleteProfileConfirmDialog(
    profileOrNull: TimetableProfileItem?,
    show: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    // 常驻组合：退场动画期间仍用最后一份非空快照渲染正文。
    val current = rememberLastNonNull(profileOrNull)
    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        show = show,
        title = TimetableStrings.deleteTimetableTitle.text,
        summary = current?.let { TimetableStrings.formatDeleteTimetableMessage(it.name) },
        onDismissRequest = onDismiss,
        insideMargin = DpSize(16.dp, 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 取消键：官方 secondary 实心按钮，与右侧危险色确认键同一形制（发布版 HyperosButton 两动作）。
            Button(
                modifier = Modifier.weight(1f),
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(),
            ) {
                Text(text = TimetableStrings.cancelAction.text)
            }
            // 删除是危险动作：红底 + onError 字。
            Button(
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    color = MiuixTheme.colorScheme.error,
                    contentColor = MiuixTheme.colorScheme.onError,
                ),
            ) {
                Text(text = TimetableStrings.deleteAction.text)
            }
        }
    }
}

/**
 * 更多操作弹层菜单。
 */
@Composable
private fun BoxScope.ProfileMoreActionsDialog(
    profileOrNull: TimetableProfileItem?,
    show: Boolean,
    canDelete: Boolean,
    anchorBounds: Rect,
    onDismiss: () -> Unit,
    onSwitch: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onClear: () -> Unit,
    onDelete: () -> Unit,
    onCannotDeleteWarning: () -> Unit,
) {
    val current = rememberLastNonNull(profileOrNull)
    GlassPopup(
        show = show,
        anchorBounds = anchorBounds,
        backdrop = LocalQingyuPageBackdrop.current,
        onDismissRequest = onDismiss,
    ) {
        val profile = current ?: return@GlassPopup
        if (!profile.isActive) {
            GlassPopupItem(
                text = TimetableStrings.switchToThisTimetable.text,
                icon = MiuixIcons.Symbol.Ok.toImageVector(),
                enabled = show,
                onClick = onSwitch,
            )
        }
        GlassPopupItem(
            text = TimetableStrings.renameAction.text,
            icon = MiuixIcons.Symbol.Edit.toImageVector(),
            enabled = show,
            onClick = onRename,
        )
        GlassPopupItem(
            text = TimetableStrings.duplicateAction.text,
            icon = MiuixIcons.Symbol.Copy.toImageVector(),
            enabled = show,
            onClick = onDuplicate,
        )
        if (profile.isActive) {
            GlassPopupItem(
                text = TimetableStrings.clearCoursesAction.text,
                icon = MiuixIcons.Symbol.Clear.toImageVector(),
                contentColor = MiuixTheme.colorScheme.error,
                enabled = show && profile.courseCount > 0,
                onClick = onClear,
            )
        }
        GlassPopupItem(
            text = TimetableStrings.deleteAction.text,
            icon = MiuixIcons.Symbol.Delete.toImageVector(),
            contentColor = MiuixTheme.colorScheme.error,
            enabled = show,
            onClick = {
                if (canDelete) {
                    onDelete()
                    return@GlassPopupItem
                }
                onCannotDeleteWarning()
            },
        )
    }
}

/**
 * 钉住最后一份非空入参（弹层常驻组合：关闭时宿主置空，退场动画期间仍要原对象渲染）。
 */
@Composable
private fun <T : Any> rememberLastNonNull(current: T?): T? {
    var shown by remember { mutableStateOf(current) }
    if (current != null) shown = current
    return shown
}

// ─────────────────────────────────────────────────────────────────────────────
// IDE 预览（2026-11-08，照 about/ContributorsPage.kt 样板铺）
//
// 只给实现阶段看效果，不进业务路径。覆盖两个维度：
//
//   数据状态 3 档：有数据 / 空列表 / 底部操作提示；
//   外观 3 档：亮色、暗色、大字号 1.3。
//
// 为什么偏偏是这几档：
//   · 暗色 —— 历史上出现过「白字落在白卡片上」（壳用无参 MiuixTheme，页面取色却走
//     isSystemInDarkTheme()）；这一档就是防它复发；
//   · 大字号 —— 「12 门课程 · 第 8 周」与「情侣课表」徽标是最先被挤掉的一行；
//   · 空列表 —— 只剩最后一条课表时的空态文案与按钮是另一条分支；
//   · 操作提示 —— 底部 Toast 是绝对定位，容易压住最后一行。
//
// 固定写法：主题一律包 QingyuPageTheme(isDark = …)，不要直接 MiuixTheme { }；
// 字号用 QingyuPageTheme(textScale = …)，不要用 @Preview(fontScale = …)；
// 宽度按 400dp（本仓折行实测口径），高度给一屏多。
// ─────────────────────────────────────────────────────────────────────────────

/** 预览用假数据：三条课表，覆盖激活 / 普通 / 情侣导入三种行形态。 */
private fun previewProfileItems(): List<TimetableProfileItem> = listOf(
    TimetableProfileItem(
        id = "profile_preview_1",
        name = "大二下学期 · Spring semester · Campus A",
        semesterStartDate = java.time.LocalDateTime.of(2027, 3, 1, 0, 0),
        firstSectionStartTime = "08:30",
        courseCount = 12,
        currentWeek = 8,
        isPartnerImported = false,
        isActive = true,
    ),
    TimetableProfileItem(
        id = "profile_preview_2",
        name = "考研自习",
        courseCount = 4,
        currentWeek = 8,
        isPartnerImported = false,
        isActive = false,
    ),
    TimetableProfileItem(
        id = "profile_preview_3",
        name = "小柒的课表",
        courseCount = 9,
        currentWeek = 8,
        isPartnerImported = true,
        isActive = false,
    ),
)

/** 一档预览的公共身体：数据状态 + 外观档位。 */
@Composable
private fun PreviewTimetableProfilesPage(
    profiles: List<TimetableProfileItem>,
    dark: Boolean = false,
    textScale: Float = 1f,
    toastMessage: String? = null,
) {
    QingyuPageTheme(isDark = dark, textScale = textScale) {
        TimetableProfilesPage(
            profiles = profiles,
            onBack = {},
            onCreateProfile = {},
            onSwitchProfile = {},
            onRenameProfile = { _, _ -> },
            onDuplicateProfile = {},
            onClearCourses = {},
            onDeleteProfile = {},
            toastMessage = toastMessage,
        )
    }
}

// ── 单档：数据三态 × 亮色 ──────────────────────────────────────────────────

@Suppress("unused")
@Preview(name = "1 有数据", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun TimetableProfilesPagePreviewData() {
    PreviewTimetableProfilesPage(previewProfileItems())
}

@Suppress("unused")
@Preview(name = "2 空列表", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun TimetableProfilesPagePreviewEmpty() {
    PreviewTimetableProfilesPage(profiles = emptyList())
}

@Suppress("unused")
@Preview(name = "3 操作提示", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun TimetableProfilesPagePreviewToast() {
    PreviewTimetableProfilesPage(
        profiles = previewProfileItems(),
        toastMessage = "已新建课表「考研自习」",
    )
}

// ── 单档：外观两档（以「有数据」为基准，其余状态换外观直接加参数）───────────

@Suppress("unused")
@Preview(name = "4 暗色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun TimetableProfilesPagePreviewDark() {
    PreviewTimetableProfilesPage(profiles = previewProfileItems(), dark = true)
}

@Suppress("unused")
@Preview(name = "5 大字号 1.3", showBackground = true, widthDp = 320, heightDp = 900)
@Composable
private fun TimetableProfilesPagePreviewLargeText() {
    PreviewTimetableProfilesPage(profiles = previewProfileItems(), textScale = 1.3f)
}

/**
 * 「整页」档（2026-11-10 评审：全仓预览一律 900 高，整页被接口截断）。
 *
 * 纯注释、不动页面代码：高度 1200，档案多/暗色下也能一屏看完；上面 1~5 档保留。
 */
@Suppress("unused")
@Preview(name = "6 整页", showBackground = true, widthDp = 400, heightDp = 1200)
@Composable
private fun TimetableProfilesPagePreviewFullPage() {
    PreviewTimetableProfilesPage(profiles = previewProfileItems())
}

// ── 总览：三态并排，一屏看完 ─────────────────────────────────────────────────

/**
 * 一屏总览：有数据 / 空列表 / 暗色 横向并排，用来一眼比结构差异。
 *
 * 3 × 400dp + 2 × 16dp 间距 = 1232dp，所以画布给 1280dp。Studio 会等比缩小显示，
 * **缩放后字看不清是正常的**——要看细节点上面 1~5 的单档标签。
 */
@Suppress("unused")
@Preview(name = "0 总览·三态并排", showBackground = true, widthDp = 1280, heightDp = 900)
@Composable
private fun TimetableProfilesPagePreviewOverview() {
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.width(400.dp).fillMaxHeight()) {
            PreviewTimetableProfilesPage(previewProfileItems())
        }
        Box(Modifier.width(400.dp).fillMaxHeight()) {
            PreviewTimetableProfilesPage(profiles = emptyList())
        }
        Box(Modifier.width(400.dp).fillMaxHeight()) {
            PreviewTimetableProfilesPage(profiles = previewProfileItems(), dark = true)
        }
    }
}
