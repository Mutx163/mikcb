package com.mutx163.qingyu.pages.guide

import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.platform.LocalFocusManager
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuPageCardMargin
import com.mutx163.qingyu.components.QingyuSectionTitle
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.app.CourseActionStrings
import com.mutx163.qingyu.theme.QingyuTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.SearchBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlinx.coroutines.flow.first

/** rc08 demo utils/SearchStatus 的四态接线，动画结束后才移除输入框。 */
internal data class MoreFeaturesSearchStatus(
    val query: String = "",
    val phase: Phase = Phase.Collapsed,
) {
    val shouldExpand get() = phase == Phase.Expanding || phase == Phase.Expanded
    fun onAnimationComplete() = when (phase) {
        Phase.Expanding -> copy(phase = Phase.Expanded)
        Phase.Collapsing -> copy(query = "", phase = Phase.Collapsed)
        else -> this
    }
    enum class Phase { Collapsed, Expanding, Expanded, Collapsing }
}

/**
 * 全部功能页全屏搜索浮层 · Compose 渲染层。
 * 对应 Flutter `lib/screens/more_features_search_overlay.dart`：
 * 1. 全屏沉浸式遮罩；
 * 2. 顶部实时搜索输入框与「取消」按钮；
 * 3. 搜索关键词高亮与空态提示。
 */
@Composable
internal fun MoreFeaturesSearchOverlay(
    groups: List<MoreFeatureGroup> = MoreFeaturesModel.buildDefaultFeatureGroups(),
    onDismiss: () -> Unit,
    onSelectFeature: (featureId: String) -> Unit,
    searchState: MutableState<MoreFeaturesSearchStatus> = remember {
        mutableStateOf(MoreFeaturesSearchStatus(phase = MoreFeaturesSearchStatus.Phase.Expanded))
    },
    sourceTop: Dp = 0.dp,
) {
    var searchStatus by searchState
    val searchQuery = searchStatus.query
    val focusManager = LocalFocusManager.current
    val safeTop = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    // SuperSearchBar.SearchPager 的纵向展开配方；取消键和结果显隐交给发布库 SearchBar。
    val targetTop = if (searchStatus.shouldExpand) safeTop + 12.dp else sourceTop.coerceAtLeast(0.dp)
    val topPadding by animateDpAsState(
        targetValue = targetTop,
        animationSpec = tween(300, easing = LinearOutSlowInEasing),
        label = "MoreFeaturesSearchTop",
    )
    LaunchedEffect(searchStatus.phase, targetTop) {
        if (searchStatus.phase != MoreFeaturesSearchStatus.Phase.Expanding &&
            searchStatus.phase != MoreFeaturesSearchStatus.Phase.Collapsing
        ) return@LaunchedEffect
        // 首帧已在目标或两端位置相同时也要完成状态切换，不能只依赖 finishedListener。
        snapshotFlow { topPadding }.first { it == targetTop }
        searchStatus = searchStatus.onAnimationComplete()
        if (searchStatus.phase == MoreFeaturesSearchStatus.Phase.Collapsed) onDismiss()
    }
    val surfaceAlpha by animateFloatAsState(
        targetValue = if (searchStatus.shouldExpand) 1f else 0f,
        animationSpec = tween(200, easing = FastOutSlowInEasing),
        label = "MoreFeaturesSearchSurface",
    )
    val surfaceColor = MiuixTheme.colorScheme.surface
    val collapse = {
        focusManager.clearFocus()
        searchStatus = searchStatus.copy(query = "", phase = MoreFeaturesSearchStatus.Phase.Collapsing)
    }
    val dark = isSystemInDarkTheme()
    val primaryColor = Color(QingyuTheme.primary(dark = dark))
    val filteredGroups = remember(searchQuery, groups) {
        MoreFeaturesModel.filterGroups(groups, searchQuery)
    }
    val resultListState = rememberLazyListState()
    LaunchedEffect(searchQuery) { resultListState.scrollToItem(0) }

    // 全屏浮层带输入框：imePadding 把搜索栏与结果整体抬到键盘之上（壳是 edge-to-edge）。
    Box(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .drawBehind { drawRect(surfaceColor.copy(alpha = surfaceAlpha)) }
            .then(
                when (searchStatus.phase) {
                    MoreFeaturesSearchStatus.Phase.Collapsed -> Modifier
                    MoreFeaturesSearchStatus.Phase.Expanding,
                    MoreFeaturesSearchStatus.Phase.Expanded,
                    MoreFeaturesSearchStatus.Phase.Collapsing -> Modifier.pointerInput(Unit) { }
                },
            )
    ) {
        SearchBar(
            modifier = Modifier.fillMaxSize().padding(top = topPadding),
            insideMargin = DpSize(16.dp, 0.dp),
            expanded = searchStatus.shouldExpand,
            onExpandedChange = { if (!it) collapse() },
            inputField = {
                if (searchStatus.phase != MoreFeaturesSearchStatus.Phase.Collapsed) {
                    InputField(
                        query = searchQuery,
                        onQueryChange = { searchStatus = searchStatus.copy(query = it) },
                        onSearch = {},
                        expanded = searchStatus.shouldExpand,
                        enabled = searchStatus.shouldExpand,
                        onExpandedChange = {},
                        label = GuideStrings.homeMenuMoreSearchHint.text,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            outsideEndAction = {
                Text(
                    text = CourseActionStrings.cancelAction.text,
                    color = MiuixTheme.colorScheme.primary,
                    style = MiuixTheme.textStyles.body1.shiftWeight(QingyuWeightDelta.BOLD),
                    modifier = Modifier.padding(end = 16.dp).clickable(onClick = collapse),
                )
            },
        ) {
            // rc08 SearchPager：退出只绘制捕获帧，立即移除结果的触摸与无障碍节点。
            CapturedAnimatedVisibility(
                visible = searchStatus.shouldExpand,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                if (filteredGroups.isEmpty()) {
                    // 搜索空态提示
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(primaryColor.copy(alpha = 0.1f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Search.toImageVector(),
                                    contentDescription = null,
                                    tint = primaryColor,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = GuideStrings.homeMenuMoreSearchEmptyTitle.text,
                                style = MiuixTheme.textStyles.body1.shiftWeight(QingyuWeightDelta.BOLD),
                                color = Color(QingyuTheme.primaryText(dark))
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = GuideStrings.homeMenuMoreSearchEmptyHint.text,
                                style = MiuixTheme.textStyles.footnote1,
                                color = Color(QingyuTheme.secondaryText(dark))
                            )
                        }
                    }
                } else {
                    // 搜索结果列表
                    val canScrollResults = resultListState.canScrollBackward || resultListState.canScrollForward
                    LazyColumn(
                        state = resultListState,
                        userScrollEnabled = canScrollResults,
                        modifier = Modifier.fillMaxSize().scrollEndHaptic()
                            .overScrollVertical(isEnabled = { canScrollResults }),
                        contentPadding = PaddingValues(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(filteredGroups, key = { it.id }) { group ->
                            Column {
                                // 与主列表同一套：官方 SmallTitle（14sp/Bold、28dp 左缘）。
                                QingyuSectionTitle(text = group.title)

                                QingyuCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = QingyuPageCardMargin)
                                ) {
                                    Column {
                                        group.items.forEach { item ->
                                            SearchResultRow(
                                                item = item,
                                                query = searchQuery,
                                                // 只回调「选中了哪一条」，**不**顺带调 onDismiss：
                                                // 关浮层与跳页的先后由宿主决定（Dart `_openSearchResult`
                                                // 是先摘浮层再 open）。这里若再调一次 onDismiss，
                                                // 壳里那条「onDismiss = 退栈」会把刚推上去的目标页一起弹掉。
                                                onClick = {
                                                    focusManager.clearFocus()
                                                    onSelectFeature(item.id)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 带有高亮效果的搜索结果行。
 */
@Composable
private fun SearchResultRow(
    item: MoreFeatureItem,
    query: String,
    onClick: () -> Unit
) {
    val dark = isSystemInDarkTheme()
    val primaryColor = Color(QingyuTheme.primary(dark = dark))
    val highlightParts = remember(item.title, query) {
        MoreFeaturesModel.highlightText(item.title, query)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                highlightParts.forEach { part ->
                    Text(
                        text = part.text,
                        // 与官方列表行同字阶：标题 17sp（`textStyles.main`），高亮只加粗不改字号。
                        style = MiuixTheme.textStyles.main.shiftWeight(
                            if (part.isHighlight) QingyuWeightDelta.BOLD else 0,
                        ),
                        color = if (part.isHighlight) primaryColor else Color(QingyuTheme.primaryText(dark))
                    )
                }
            }

            if (!item.subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = item.subtitle,
                    // 官方行副文本 = `body2`(14sp)。
                    style = MiuixTheme.textStyles.body2,
                    color = Color(QingyuTheme.secondaryText(dark))
                )
            }
        }

        Icon(
            imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
            contentDescription = null,
            tint = Color(QingyuTheme.secondaryText(dark)),
            modifier = Modifier.size(16.dp)
        )
    }
}
