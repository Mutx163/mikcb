package com.mutx163.qingyu.pages.diagnostics

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassPopup
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.PopupLayout
import androidx.compose.foundation.background
import top.yukonga.miuix.kmp.glass.GlassDialog
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuCardDefaults
import com.mutx163.qingyu.components.QingyuEmptyState
import com.mutx163.qingyu.components.QingyuGlassIconButton
import com.mutx163.qingyu.components.QingyuLoadingCenter
import com.mutx163.qingyu.components.QingyuLoadingInline
import com.mutx163.qingyu.components.QingyuLoadingSlot
import com.mutx163.qingyu.components.QingyuPageCardMargin
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageScaffold
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.components.QingyuSheet
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.infra.DiagnosticsLogLevel
import com.mutx163.qingyu.theme.QingyuTheme
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.ExpandLess
import top.yukonga.miuix.kmp.icon.symbol.ExpandMore
import top.yukonga.miuix.kmp.icon.symbol.File
import top.yukonga.miuix.kmp.icon.symbol.Filter
import top.yukonga.miuix.kmp.icon.symbol.Help
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Report
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.squircle.squircleSurface

/** 应用日志的筛选、阅读与导出界面。 */
@Composable
fun LiveDiagnosticsLogPage(
    viewState: DiagnosticsLogViewState,
    onBack: () -> Unit,
    onSelectLevel: (DiagnosticsLogLevel) -> Unit,
    onToggleNetwork: () -> Unit = {},
    onLoadEarlier: () -> Unit,
    onToggleEntry: (String) -> Unit,
    onToggleDeviceInfo: () -> Unit,
    onViewModeChange: (DiagnosticsLogViewMode) -> Unit,
    onTimeSortChange: (DiagnosticsLogTimeSort) -> Unit,
    onCopy: () -> Unit,
    onExport: () -> Unit,
    onClear: () -> Unit,
    onRefresh: (() -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    onResetFilters: () -> Unit = {},
    onReturnToLatest: () -> Unit = {},
    onOpenSettings: () -> Unit = onBack,
    clearDescription: String = DiagnosticsStrings.diagnosticsClearMergedBody.text,
    exportRequest: DiagnosticsLogExportRequest? = null,
    onDismissExport: () -> Unit = {},
    onConfirmExport: (DiagnosticsLogExportScope) -> Unit = {},
) {
    val dark = isSystemInDarkTheme()
    var showFilters by remember { mutableStateOf(false) }
    var showOptions by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    val menuMounted = remember { mutableStateOf(false) }
    var menuBounds by remember { mutableStateOf(Rect.Zero) }
    var exportScope by remember(exportRequest) {
        mutableStateOf(if (exportRequest?.filteredCount == 0) DiagnosticsLogExportScope.ALL else DiagnosticsLogExportScope.FILTERED)
    }
    val showLogControls = !viewState.isLoading && (viewState.loadError == null || viewState.totalCount > 0)

    LaunchedEffect(showMore) {
        if (showMore) {
            menuMounted.value = true
            return@LaunchedEffect
        }
        delay(480)
        menuMounted.value = false
    }

    QingyuPageScaffold(
        title = viewState.title,
        onBack = onBack,
        smallTopBar = true,
        bottomContent = {
            if (showLogControls) {
                Column {
                    ArrowPreference(
                        title = viewState.filterSummary,
                        modifier = Modifier.semantics {
                            contentDescription = DiagnosticsStrings.diagnosticsFilterTitle.text
                        },
                        onClick = { showFilters = true },
                        endActions = {
                            if (!viewState.isParsing && !viewState.isClearing) {
                                Text(
                                    text = DiagnosticsStrings.diagnosticsMatchCount.filled("count", viewState.matchingCount.toString()),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            if (viewState.isParsing || viewState.isClearing) {
                                QingyuLoadingInline(slot = QingyuLoadingSlot.Badge)
                            }
                        },
                    )
                    if (viewState.loadError != null && viewState.totalCount > 0) {
                        BasicComponent(
                            onClick = onRefresh,
                            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            endActions = {
                                Text(DiagnosticsStrings.diagnosticsRetry.text, style = MiuixTheme.textStyles.footnote1)
                            },
                        ) {
                            Text(
                                DiagnosticsStrings.diagnosticsRefreshFailed.text,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.error,
                            )
                        }
                    }
                    if (viewState.showPausedHint && !viewState.isEmpty) {
                        BasicComponent(
                            onClick = onOpenSettings,
                            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            endActions = {
                                Text(DiagnosticsStrings.diagnosticsOpenSettings.text, style = MiuixTheme.textStyles.footnote1)
                            },
                        ) {
                            Text(
                                DiagnosticsStrings.diagnosticsRecordingOff.text,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            if (viewState.showReturnToLatest) {
                Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = QingyuPageCardMargin, vertical = 8.dp)) {
                    Button(onClick = onReturnToLatest, modifier = Modifier.fillMaxWidth()) {
                        Text(DiagnosticsStrings.diagnosticsReturnLatest.text)
                    }
                }
            }
        },
        actions = {
            QingyuGlassIconButton(
                onClick = onExport,
                contentDescription = DiagnosticsStrings.appLogsExportAction.text,
                icon = MiuixIcons.Symbol.Share.toImageVector(),
                enabled = viewState.canExport,
            ) {
                if (viewState.isExporting) {
                    QingyuLoadingInline(slot = QingyuLoadingSlot.IconSlot)
                }
                if (!viewState.isExporting) {
                    Icon(MiuixIcons.Symbol.Share.toImageVector(), contentDescription = null)
                }
            }
            QingyuGlassIconButton(
                onClick = { showMore = true },
                contentDescription = DiagnosticsStrings.diagnosticsMore.text,
                icon = MiuixIcons.Symbol.More.toImageVector(),
                enabled = !viewState.isLoading && !viewState.isClearing,
                modifier = Modifier.onGloballyPositioned {
                    if (!showMore) menuBounds = it.boundsInWindow()
                },
            )
        },
    ) {
        val pageBackdrop = LocalQingyuPageBackdrop.current
        val showsList = !viewState.isLoading && !viewState.isEmpty && !viewState.showNoMatching && viewState.totalCount > 0
        Column(
            modifier = Modifier.fillMaxSize().then(if (showsList) Modifier else Modifier.padding(innerPadding)),
        ) {
            when {
                viewState.loadError != null && viewState.totalCount == 0 -> DiagnosticsLoadErrorBody(
                    error = viewState.loadError,
                    onRefresh = onRefresh,
                    dark = dark,
                )
                viewState.isLoading -> QingyuLoadingCenter()
                viewState.isEmpty -> QingyuEmptyState(
                    icon = MiuixIcons.Symbol.File.toImageVector(),
                    title = if (viewState.showPausedHint) DiagnosticsStrings.diagnosticsRecordingOff.text else DiagnosticsStrings.diagnosticsEmptyTitle.text,
                    description = if (viewState.showPausedHint) DiagnosticsStrings.diagnosticsRecordingOffHint.text else DiagnosticsStrings.diagnosticsEmptyHint.text,
                    action = if (viewState.showPausedHint) {
                        { Button(onClick = onOpenSettings) { Text(DiagnosticsStrings.diagnosticsOpenSettings.text) } }
                    } else null,
                )
                viewState.showNoMatching -> QingyuEmptyState(
                    icon = MiuixIcons.Symbol.Filter.toImageVector(),
                    title = DiagnosticsStrings.diagnosticsNoMatchingTitle.text,
                    action = { Button(onClick = onResetFilters) { Text(DiagnosticsStrings.diagnosticsResetFilter.text) } },
                )
                else -> DiagnosticsLogList(
                    viewState = viewState,
                    innerPadding = innerPadding,
                    onLoadEarlier = onLoadEarlier,
                    onToggleEntry = onToggleEntry,
                    onToggleDeviceInfo = onToggleDeviceInfo,
                    dark = dark,
                    scrollBehavior = scrollBehavior,
                    listState = listState,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        QingyuSheet(
            show = showFilters,
            title = DiagnosticsStrings.diagnosticsFilterTitle.text,
            onDismissRequest = { showFilters = false },
            contentPadsHorizontally = true,
        ) {
            GlassDropdownPreference(
                title = DiagnosticsStrings.diagnosticsLevelLabel.text,
                backdrop = LocalQingyuPageBackdrop.current,
                items = viewState.levelChips.map { it.label },
                selectedIndex = viewState.selectedLevel.ordinal,
                onSelectedIndexChange = { onSelectLevel(viewState.levelChips[it].level) },
            )
            SwitchPreference(
                title = DiagnosticsStrings.diagnosticsNetworkOnly.text,
                checked = viewState.categoryChip.selected,
                onCheckedChange = { onToggleNetwork() },
            )
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onResetFilters, enabled = viewState.hasActiveFilters, modifier = Modifier.weight(1f)) {
                    Text(DiagnosticsStrings.diagnosticsResetFilter.text)
                }
                Button(onClick = { showFilters = false }, colors = ButtonDefaults.buttonColorsPrimary(), modifier = Modifier.weight(1f)) {
                    Text(DiagnosticsStrings.diagnosticsDone.text)
                }
            }
        }

        QingyuSheet(
            show = showOptions,
            title = DiagnosticsStrings.diagnosticsDisplayOptionsTitle.text,
            onDismissRequest = { showOptions = false },
            contentPadsHorizontally = true,
        ) {
            GlassDropdownPreference(
                title = DiagnosticsStrings.diagnosticsViewMode.text,
                backdrop = pageBackdrop,
                items = listOf(DiagnosticsStrings.diagnosticsStructuredTab.text, DiagnosticsStrings.diagnosticsRawTab.text),
                selectedIndex = viewState.viewMode.ordinal,
                onSelectedIndexChange = { onViewModeChange(DiagnosticsLogViewMode.entries[it]) },
            )
            GlassDropdownPreference(
                title = DiagnosticsStrings.diagnosticsTimeOrder.text,
                backdrop = pageBackdrop,
                items = listOf(DiagnosticsStrings.diagnosticsTimeSortAscending.text, DiagnosticsStrings.diagnosticsTimeSortDescending.text),
                selectedIndex = viewState.timeSort.ordinal,
                onSelectedIndexChange = { onTimeSortChange(DiagnosticsLogTimeSort.entries[it]) },
            )
            Button(
                onClick = { showOptions = false },
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 16.dp),
            ) { Text(DiagnosticsStrings.diagnosticsDone.text) }
        }

        QingyuSheet(
            show = exportRequest != null,
            title = DiagnosticsStrings.appLogsExportAction.text,
            onDismissRequest = onDismissExport,
            contentPadsHorizontally = true,
        ) {
            exportRequest?.let { request ->
                RadioButtonPreference(
                    title = DiagnosticsStrings.diagnosticsExportFiltered.text,
                    summary = DiagnosticsStrings.diagnosticsMatchCount.filled("count", request.filteredCount.toString()),
                    selected = exportScope == DiagnosticsLogExportScope.FILTERED,
                    enabled = request.filteredCount > 0,
                    onClick = { exportScope = DiagnosticsLogExportScope.FILTERED },
                )
                RadioButtonPreference(
                    title = DiagnosticsStrings.diagnosticsAllLogs.text,
                    summary = DiagnosticsStrings.diagnosticsMatchCount.filled("count", request.totalCount.toString()),
                    selected = exportScope == DiagnosticsLogExportScope.ALL,
                    onClick = { exportScope = DiagnosticsLogExportScope.ALL },
                )
                Button(
                    onClick = { onConfirmExport(exportScope) },
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                ) { Text(DiagnosticsStrings.diagnosticsExportConfirm.text) }
            }
        }

        GlassDialog(
            backdrop = LocalQingyuPageBackdrop.current,
            show = showClearConfirm,
            title = DiagnosticsStrings.diagnosticsClearTitle.text,
            onDismissRequest = { showClearConfirm = false },
        ) {
            Text(clearDescription, style = MiuixTheme.textStyles.body2)
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { showClearConfirm = false }, modifier = Modifier.weight(1f)) {
                    Text(DiagnosticsStrings.cancelAction.text)
                }
                Button(
                    onClick = {
                        showClearConfirm = false
                        onClear()
                    },
                    modifier = Modifier.weight(1f),
                    enabled = viewState.canClear,
                ) { Text(DiagnosticsStrings.diagnosticsClearConfirm.text, color = MiuixTheme.colorScheme.error) }
            }
        }

        PopupLayout(
            visible = menuMounted,
            enableWindowDim = false,
            enableBackHandler = false,
            enterTransition = EnterTransition.None,
            exitTransition = ExitTransition.None,
        ) {
            Box(Modifier.fillMaxSize()) {
                GlassPopup(
                    show = showMore,
                    anchorBounds = menuBounds,
                    backdrop = pageBackdrop,
                    onDismissRequest = { showMore = false },
                ) {
                    GlassPopupItem(
                        text = if (viewState.hasActiveFilters) DiagnosticsStrings.diagnosticsCopyFiltered.text else DiagnosticsStrings.diagnosticsCopyAll.text,
                        icon = MiuixIcons.Symbol.Copy.toImageVector(),
                        enabled = viewState.canCopy,
                        onClick = {
                            showMore = false
                            menuMounted.value = false
                            onCopy()
                        },
                    )
                    GlassPopupItem(
                        text = DiagnosticsStrings.diagnosticsDisplayOptionsTitle.text,
                        icon = MiuixIcons.Symbol.Tune.toImageVector(),
                        onClick = {
                            showMore = false
                            menuMounted.value = false
                            showOptions = true
                        },
                    )
                    GlassPopupItem(
                        text = DiagnosticsStrings.diagnosticsClearAll.text,
                        modifier = Modifier.padding(top = 8.dp),
                        icon = MiuixIcons.Symbol.Delete.toImageVector(),
                        contentColor = MiuixTheme.colorScheme.error,
                        enabled = viewState.canClear,
                        onClick = {
                            showMore = false
                            menuMounted.value = false
                            showClearConfirm = true
                        },
                    )
                }
            }
        }
    }
}

/** 日志列表：设备信息卡 + 加载更早入口 + 条目（原文模式直接铺原始块）。 */
@Composable
private fun DiagnosticsLogList(
    viewState: DiagnosticsLogViewState,
    innerPadding: PaddingValues,
    onLoadEarlier: () -> Unit,
    onToggleEntry: (String) -> Unit,
    onToggleDeviceInfo: () -> Unit,
    dark: Boolean,
    scrollBehavior: ScrollBehavior,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    // 官方页面骨架（`QingyuPageList` 内含三件套与右侧滚动条）。
    // 横向留白由每张卡自己带 QingyuPageCardMargin，不塞进 contentPadding。
    QingyuPageList(
        innerPadding = innerPadding,
        modifier = modifier,
        state = listState,
        scrollBehavior = scrollBehavior,
        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        if (viewState.headerRows.isNotEmpty()) {
            item(key = "device-info") {
                DiagnosticsDeviceInfoCard(
                    rows = viewState.headerRows,
                    expanded = viewState.isDeviceInfoExpanded,
                    onToggle = onToggleDeviceInfo,
                    dark = dark,
                )
            }
        }

        // 正序时更早日志在上方，入口行放在条目之前；倒序时挂在末尾。
        val loadEarlierLabel = viewState.loadEarlierLabel
        if (loadEarlierLabel != null && viewState.latestAtBottom) {
            item(key = "load-earlier-top") {
                DiagnosticsLoadEarlierRow(
                    label = loadEarlierLabel,
                    expandingUp = true,
                    onClick = onLoadEarlier,
                    dark = dark,
                )
            }
        }

        itemsIndexed(
            items = viewState.entries,
            key = { _, entry -> entry.id },
            contentType = { _, _ -> viewState.viewMode },
        ) { index, entry ->
            when (viewState.viewMode) {
                DiagnosticsLogViewMode.RAW -> DiagnosticsRawEntryCard(entry = entry, dark = dark)
                DiagnosticsLogViewMode.STRUCTURED -> DiagnosticsStructuredEntryCard(
                    entry = entry,
                    first = index == 0,
                    last = index == viewState.entries.lastIndex,
                    onToggleEntry = onToggleEntry,
                    dark = dark,
                )
            }
        }

        if (loadEarlierLabel != null && !viewState.latestAtBottom) {
            item(key = "load-earlier-bottom") {
                DiagnosticsLoadEarlierRow(
                    label = loadEarlierLabel,
                    expandingUp = false,
                    onClick = onLoadEarlier,
                    dark = dark,
                )
            }
        }
    }
}

/** 设备与导出信息（Dart `_DiagnosticsHeaderRow`）：点击展开成键值标签流。 */
@Composable
private fun DiagnosticsDeviceInfoCard(
    rows: List<DiagnosticsKeyValueRow>,
    expanded: Boolean,
    onToggle: () -> Unit,
    dark: Boolean,
) {
    QingyuCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = QingyuPageCardMargin)
            .padding(bottom = 8.dp),
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        // P6-2（2026-11-10 评审）：本页四张卡圆角统一 24，对齐同域内存统计页
        // （`MemoryStatsPage` 的卡走 SettingsGroupCorner）；默认 16 在同域里会显得薄一档。
        cornerRadius = QingyuCardDefaults.SettingsGroupCorner,
        onClick = onToggle,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = DiagnosticsStrings.diagnosticsDeviceInfoTitle.text,
                style = MiuixTheme.textStyles.body1.shiftWeight(QingyuWeightDelta.MEDIUM),
                color = Color(QingyuTheme.primaryText(dark)),
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = if (expanded) MiuixIcons.Symbol.ExpandLess.toImageVector() else MiuixIcons.Symbol.ExpandMore.toImageVector(),
                contentDescription = null,
                tint = Color(QingyuTheme.actionIcon(dark)),
            )
        }
        if (expanded) {
            // Dart 展开态是 `Wrap` 里一串 `键: 值` 小胶囊（`_DiagnosticsHeaderRow`
            // 1215-1244 行），不是「左标签右值」的两列行——键长短不一时后者会留大片空白。
            DiagnosticsInfoChipFlow(rows = rows, dark = dark)
        }
    }
}

/** 设备信息展开后的胶囊流（Dart `Wrap(spacing: 8, runSpacing: 8)`）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiagnosticsInfoChipFlow(
    rows: List<DiagnosticsKeyValueRow>,
    dark: Boolean,
) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        rows.forEach { row ->
            Text(
                text = "${row.label}: ${row.value}",
                style = MiuixTheme.textStyles.footnote2,
                color = Color(QingyuTheme.secondaryText(dark)),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(QingyuTheme.rowHighlight(dark)))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

/** 「加载更早日志 剩余 N 条」（Dart `_buildLoadEarlierRow`）。 */
@Composable
private fun DiagnosticsLoadEarlierRow(
    label: String,
    expandingUp: Boolean,
    onClick: () -> Unit,
    dark: Boolean,
) {
    QingyuCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = QingyuPageCardMargin)
            .padding(bottom = 8.dp),
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        cornerRadius = QingyuCardDefaults.SettingsGroupCorner,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (expandingUp) MiuixIcons.Symbol.ExpandLess.toImageVector() else MiuixIcons.Symbol.ExpandMore.toImageVector(),
                contentDescription = null,
                tint = Color(QingyuTheme.secondaryText(dark)),
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MiuixTheme.textStyles.footnote1,
                color = Color(QingyuTheme.secondaryText(dark)),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
                contentDescription = null,
                tint = Color(QingyuTheme.actionIcon(dark)),
            )
        }
    }
}

/** 原文模式：一条日志的原始文本块（Dart `_buildRawView`）。 */
@Composable
private fun DiagnosticsRawEntryCard(entry: DiagnosticsLogEntryView, dark: Boolean) {
    QingyuCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = QingyuPageCardMargin)
            .padding(bottom = 8.dp),
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        cornerRadius = QingyuCardDefaults.SettingsGroupCorner,
    ) {
        Text(
            text = entry.rawText,
            // Dart 原文模式是 `copyWith(fontFamily: 'monospace', height: 1.45)`
            //（`_buildRawView` 854-859 行）：原文里 `key=value` 的对齐靠等宽字体。
            // 行高不自己算倍数（会绕过字阶），沿用主题字号。
            style = MiuixTheme.textStyles.footnote1.copy(fontFamily = FontFamily.Monospace),
            color = Color(QingyuTheme.primaryText(dark)),
        )
    }
}

/**
 * 每条日志独立加载，通过官方逐角 squircleSurface 接成连续分组，保留同批日志一张卡的观感。
 */
@Composable
private fun DiagnosticsStructuredEntryCard(
    entry: DiagnosticsLogEntryView,
    first: Boolean,
    last: Boolean,
    onToggleEntry: (String) -> Unit,
    dark: Boolean,
) {
    QingyuCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = QingyuPageCardMargin)
            .padding(bottom = if (last) 8.dp else 0.dp)
            .squircleSurface(
                color = MiuixTheme.colorScheme.surfaceContainer,
                topStart = if (first) QingyuCardDefaults.SettingsGroupCorner else 0.dp,
                topEnd = if (first) QingyuCardDefaults.SettingsGroupCorner else 0.dp,
                bottomEnd = if (last) QingyuCardDefaults.SettingsGroupCorner else 0.dp,
                bottomStart = if (last) QingyuCardDefaults.SettingsGroupCorner else 0.dp,
            ),
        insideMargin = PaddingValues(0.dp),
        cornerRadius = 0.dp,
        colors = CardDefaults.defaultColors(color = Color.Transparent),
    ) {
        if (!first) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 14.dp),
                color = MiuixTheme.colorScheme.dividerLine,
            )
        }
        DiagnosticsEntryRow(entry = entry, onToggle = { onToggleEntry(entry.id) }, dark = dark)
    }
}

/**
 * 结构化模式：一条日志一行（官方 [BasicComponent] 行：自带按护反馈 / 点击指示 / 读屏按钮语义）。
 *
 * 折叠态 = 两行主次结构：第一行消息（最多两行），第二行小字「时间 · 等级 · 类别」。
 * 另写法把「时间 + 消息」拼成一行，400dp 屏上一半宽度被时间吃掉，消息只剩十几个字就省略。
 * 展开态在同一行里补来源 / 推断等级标签与详情键值，不再重复画一遍时间。
 */
@Composable
private fun DiagnosticsEntryRow(
    entry: DiagnosticsLogEntryView,
    onToggle: () -> Unit,
    dark: Boolean,
) {
    val levelColor = levelColor(entry.level, dark)

    BasicComponent(
        // 等级色点：折叠态只保留「一眼分辨级别」的语义。
        startAction = {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(levelColor),
            )
        },
        endActions = {
            Icon(
                imageVector = if (entry.isExpanded) MiuixIcons.Symbol.ExpandLess.toImageVector() else MiuixIcons.Symbol.ChevronForward.toImageVector(),
                contentDescription = null,
                tint = Color(QingyuTheme.actionIcon(dark)),
                modifier = Modifier.size(20.dp),
            )
        },
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        onClick = onToggle,
        role = Role.Button,
    ) {
        Text(
            text = entry.message.ifEmpty { entry.rawText },
            style = MiuixTheme.textStyles.footnote1,
            color = Color(QingyuTheme.primaryText(dark)),
            // 折叠态给两行：消息是主信息，不再和时间抢同一行的宽度。
            maxLines = if (entry.isExpanded) Int.MAX_VALUE else 2,
            overflow = TextOverflow.Ellipsis,
        )
        DiagnosticsEntryMetaLine(
            entry = entry,
            dark = dark,
            modifier = Modifier.padding(top = 2.dp),
        )
        if (entry.isExpanded) {
            DiagnosticsEntryBadgeRow(entry = entry, dark = dark)
            if (entry.detailRows.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    entry.detailRows.forEach { row ->
                        DiagnosticsDetailBlock(label = row.label, value = row.value, dark = dark)
                    }
                }
            }
        }
    }
}

/** 行内副信息：时间 · 等级 · 类别（三段分开画，不在渲染层拼字符串）。 */
@Composable
private fun DiagnosticsEntryMetaLine(
    entry: DiagnosticsLogEntryView,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        entry.formattedTime?.let { time ->
            Text(
                text = time,
                style = MiuixTheme.textStyles.footnote2,
                color = Color(QingyuTheme.secondaryText(dark)),
                maxLines = 1,
            )
            DiagnosticsMetaDot(dark = dark)
        }
        Text(
            text = entry.levelLabel,
            style = MiuixTheme.textStyles.footnote2,
            color = Color(QingyuTheme.secondaryText(dark)),
            maxLines = 1,
        )
        if (entry.categoryLabel.isNotEmpty()) {
            DiagnosticsMetaDot(dark = dark)
            Text(
                text = entry.categoryLabel,
                style = MiuixTheme.textStyles.footnote2,
                color = Color(QingyuTheme.secondaryText(dark)),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

@Composable
private fun DiagnosticsMetaDot(dark: Boolean) {
    Text(
        text = "·",
        style = MiuixTheme.textStyles.footnote2,
        color = Color(QingyuTheme.secondaryText(dark)),
    )
}

/** 展开态补充标签：来源（原生 / 应用）与「推断等级」。等级、类别已在上面的副信息行。 */
@Composable
private fun DiagnosticsEntryBadgeRow(entry: DiagnosticsLogEntryView, dark: Boolean) {
    Row(
        modifier = Modifier.padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DiagnosticsTag(label = entry.sourceLabel, outlined = true, dark = dark)
        if (entry.isLevelInferred) {
            DiagnosticsTag(
                label = DiagnosticsStrings.diagnosticsLevelInferred.text,
                outlined = true,
                dark = dark,
            )
        }
    }
}

/**
 * 详情键值块（Dart `_DiagnosticsDetailRow`，1404-1450 行）：**标签在上、值在下**，
 * 整块底色，值里含换行时切等宽字体。
 *
 * 之前这里画成「左标签 96dp + 右值」的两列行，与 Dart 的上下结构不一致；
 * 栈/异常这类长值在两列布局里会缩成很窄的一条。
 */
@Composable
private fun DiagnosticsDetailBlock(label: String, value: String, dark: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(QingyuTheme.rowHighlight(dark)))
            .padding(8.dp),
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2.shiftWeight(QingyuWeightDelta.SEMIBOLD),
            color = Color(QingyuTheme.secondaryText(dark)),
        )
        Text(
            text = value,
            style = MiuixTheme.textStyles.footnote2,
            color = Color(QingyuTheme.primaryText(dark)),
            fontFamily = if (value.contains('\n')) FontFamily.Monospace else null,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** 一枚标签样式的文字（Dart `HyperosTag`；Miuix 0.9.4 无对应组件，按页内样式画）。 */
@Composable
private fun DiagnosticsTag(label: String, outlined: Boolean, dark: Boolean) {
    val background = if (outlined) {
        Color.Transparent
    } else {
        Color(QingyuTheme.rowHighlight(dark))
    }
    val textColor = Color(QingyuTheme.secondaryText(dark))
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(background)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = MiuixTheme.textStyles.footnote2, color = textColor)
    }
}

/** 加载失败态（Dart `_buildLoadError`）：错误态不复用空态标题。 */
@Composable
private fun DiagnosticsLoadErrorBody(
    error: String,
    onRefresh: (() -> Unit)?,
    dark: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = MiuixIcons.Symbol.Report.toImageVector(),
            contentDescription = null,
            tint = Color(QingyuTheme.error(dark)),
            modifier = Modifier.size(40.dp),
        )
        Text(
            text = DiagnosticsStrings.diagnosticsLoadFailedTitle.text,
            style = MiuixTheme.textStyles.body1.shiftWeight(QingyuWeightDelta.MEDIUM),
            color = Color(QingyuTheme.primaryText(dark)),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp),
        )
        Text(
            text = error,
            style = MiuixTheme.textStyles.footnote1,
            color = Color(QingyuTheme.secondaryText(dark)),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        // 刷新会重置已消费的文件指纹，文件未变化也能重读。
        if (onRefresh != null) {
            Button(
                onClick = onRefresh,
                modifier = Modifier.padding(top = 16.dp),
            ) {
                Text(text = DiagnosticsStrings.diagnosticsRetry.text)
            }
        }
    }
}

/** 中间空态（`viewState.isEmpty`）与「筛选后无匹配」共用 [QingyuEmptyState]（C 区统一，2026-11-10）。 */

/**
 * 警告档的固定琥珀色（0xFFFF9F0A）。
 *
 * Dart 侧 `_levelColor`（`live_diagnostics_log_viewer_screen.dart:1484`）对 warn 档**也是写死的**
 * `const Color(0xFFFF9F0A)`，不走主题 token——这是「与主题无关的固定语义色」：
 * 它表达的是日志级别，亮暗两种主题下都应当是同一档琥珀色。
 * 官方彩豆里没有同值 token（`QingyuIconColors.ORANGE` 是 0xFFFF6B00，改了就是改行为），
 * 而 Dart 是行为真相，所以这里逐通道构造保留原值，并集中成命名常量。
 */
private val LogWarnAmber = Color(red = 0xFF, green = 0x9F, blue = 0x0A)

/** 等级语义色（Dart `_levelColor` 1480-1489 行）。 */
private fun levelColor(level: DiagnosticsLogLevel, dark: Boolean): Color = when (level) {
    DiagnosticsLogLevel.ALL -> Color(QingyuTheme.primary(dark = dark))
    DiagnosticsLogLevel.ERROR -> Color(QingyuTheme.error(dark))
    DiagnosticsLogLevel.WARN -> LogWarnAmber
    DiagnosticsLogLevel.INFO -> Color(QingyuTheme.primary(dark = dark))
    DiagnosticsLogLevel.DEBUG -> Color(QingyuTheme.actionIcon(dark))
    DiagnosticsLogLevel.VERBOSE -> Color(QingyuTheme.secondaryText(dark))
}

/** 等级图标（Dart `_levelIcon` 1469-1478 行的 Miuix 近似物）。 */
private fun levelIcon(level: DiagnosticsLogLevel) = when (level) {
    DiagnosticsLogLevel.ALL -> MiuixIcons.Symbol.ListView.toImageVector()
    DiagnosticsLogLevel.ERROR -> MiuixIcons.Symbol.Report.toImageVector()
    DiagnosticsLogLevel.WARN -> MiuixIcons.Symbol.Help.toImageVector()
    DiagnosticsLogLevel.INFO -> MiuixIcons.Symbol.Info.toImageVector()
    DiagnosticsLogLevel.DEBUG -> MiuixIcons.Symbol.Notes.toImageVector()
    DiagnosticsLogLevel.VERBOSE -> MiuixIcons.Symbol.File.toImageVector()
}

// ── 预览 ──────────────────────────────────────────────────────────────────────
//
// 预览只做两件事：把「真实导出格式的原始日志」喂给真解析函数 `parseDiagnosticsLog`，
// 再交给真装配函数 `buildDiagnosticsLogViewState`。等级推断、等级芯片计数、时间格式化
// 全部由模型层算出来，预览里**不手写**一份假的计数或假的时间文本。
//
// 这两支函数在 `com.mutx163.qingyu.infra` / 同包模型文件里，本文件的 import 块按
// 预览约定只允许动三行（`Preview` / `QingyuPageTheme` / 总览的布局件），因此这里用
// 全限定名调用，避免为了预览而扩大 import 面。

/** 预览用的原始日志文本：首行标题 → `----` 分隔 → 键值条目，空行分条（与导出文件同格式）。 */
private val previewDiagnosticsRawLog: String = """
应用日志
----
time=1762574400000
category=live_update
level=info
message=超级岛已展开：高等数学 · 第 8 周 · 示例大学 A101

time=1762574460000
category=timetable
level=warn
message=课表快照缺少教室字段，已按空教室降级展示

time=1762574520000
category=live_update
level=error
message=超级岛通知投递失败：NoSuchElementException

time=1762574580000
category=diagnostics_log
level=debug
message=日志窗口重建：可见 4 条 / 总计 4 条
""".trimIndent()

/** 一档预览的视图状态；`name` 只用来给预览命名，不参与渲染。 */
private data class PreviewLogState(
    val name: String,
    val viewState: DiagnosticsLogViewState,
)

private fun previewLogStates(): List<PreviewLogState> = listOf(
    PreviewLogState(
        name = "有数据",
        viewState = com.mutx163.qingyu.infra.parseDiagnosticsLog(previewDiagnosticsRawLog).let { parsed ->
            buildDiagnosticsLogViewState(
                title = "应用日志",
                parsed = parsed,
                viewport = DiagnosticsLogViewport(),
            )
        },
    ),
    PreviewLogState(
        name = "空日志",
        viewState = buildDiagnosticsLogViewState(
            title = "应用日志",
            parsed = com.mutx163.qingyu.infra.parseDiagnosticsLog(""),
            viewport = DiagnosticsLogViewport(),
        ),
    ),
    PreviewLogState(
        name = "加载中",
        viewState = buildDiagnosticsLogViewState(
            title = "应用日志",
            parsed = com.mutx163.qingyu.infra.parseDiagnosticsLog(""),
            viewport = DiagnosticsLogViewport(),
            isInitializing = true,
        ),
    ),
    PreviewLogState(
        name = "失败",
        viewState = buildDiagnosticsLogViewState(
            title = "应用日志",
            parsed = com.mutx163.qingyu.infra.parseDiagnosticsLog(""),
            viewport = DiagnosticsLogViewport(),
            loadError = "读取日志失败：文件已被系统清理",
        ),
    ),
)

private fun previewLogState(name: String): PreviewLogState =
    previewLogStates().first { it.name == name }

/** 一档预览的公共身体：视图状态 + 外观档位。 */
@Composable
private fun PreviewDiagnosticsLogBody(
    state: PreviewLogState,
    dark: Boolean = false,
    textScale: Float = 1f,
) {
    QingyuPageTheme(isDark = dark, textScale = textScale) {
        LiveDiagnosticsLogPage(
            viewState = state.viewState,
            onBack = {},
            onSelectLevel = {},
            onLoadEarlier = {},
            onToggleEntry = {},
            onToggleDeviceInfo = {},
            onViewModeChange = {},
            onTimeSortChange = {},
            onCopy = {},
            onExport = {},
            onClear = {},
        )
    }
}

// ── 单档：四态 × 亮色 ─────────────────────────────────────────────────────────

@Suppress("unused")
@Preview(name = "1 有数据", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewDiagnosticsLogData() {
    PreviewDiagnosticsLogBody(previewLogState("有数据"))
}

@Suppress("unused")
@Preview(name = "2 空日志", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewDiagnosticsLogEmpty() {
    PreviewDiagnosticsLogBody(previewLogState("空日志"))
}

@Suppress("unused")
@Preview(name = "3 加载中", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewDiagnosticsLogLoading() {
    PreviewDiagnosticsLogBody(previewLogState("加载中"))
}

@Suppress("unused")
@Preview(name = "4 失败", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewDiagnosticsLogError() {
    PreviewDiagnosticsLogBody(previewLogState("失败"))
}

// ── 单档：外观两档（以「有数据」为基准）──────────────────────────────────────

@Suppress("unused")
@Preview(name = "5 暗色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewDiagnosticsLogDark() {
    PreviewDiagnosticsLogBody(previewLogState("有数据"), dark = true)
}

@Suppress("unused")
@Preview(name = "6 大字号 1.3", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewDiagnosticsLogLargeText() {
    PreviewDiagnosticsLogBody(previewLogState("有数据"), textScale = 1.3f)
}

// ── 整页档：一屏（900）放不下，验日志正文条目与各块不被裁 ─────────────────────

@Suppress("unused")
@Preview(name = "7 整页 1400", showBackground = true, widthDp = 400, heightDp = 1400)
@Composable
private fun PreviewDiagnosticsLogFullPage() {
    PreviewDiagnosticsLogBody(previewLogState("有数据"))
}

// ── 总览：四态并排，一屏比结构差异 ───────────────────────────────────────────

/**
 * 一屏总览：四种状态横向并排，用来一眼比结构差异（谁多了 / 少了哪一块）。
 *
 * 4 × 400dp = 1600dp，画布给 1600dp；Studio 等比缩小显示，**缩放后字看不清是正常的**
 * ——要看细节点上面 1~6 的单档标签。
 */
@Suppress("unused")
@Preview(name = "0 总览·四态并排", showBackground = true, widthDp = 1600, heightDp = 900)
@Composable
private fun PreviewDiagnosticsLogOverview() {
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        for (state in previewLogStates()) {
            Box(Modifier.width(400.dp).fillMaxHeight()) {
                PreviewDiagnosticsLogBody(state)
            }
        }
    }
}
