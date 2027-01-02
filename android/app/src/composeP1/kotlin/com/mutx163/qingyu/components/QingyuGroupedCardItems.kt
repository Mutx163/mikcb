// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package com.mutx163.qingyu.components

import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * miuix v0.9.5-rc08 example/component/GroupedCardItems.kt 的直接配方。
 * 来源：14a5fe7c8f897f65f3041bc3348b19a1b7fc89cd；仅接入项目圆角与外边距。
 */
internal class QingyuCardItem(
    val key: String,
    val visible: Boolean? = null,
    val content: @Composable ColumnScope.() -> Unit,
)

private val CardItemEnter = fadeIn() + expandVertically()
private val CardItemExit = fadeOut() + shrinkVertically()

@Composable
internal fun QingyuGroupedCardItems(
    items: List<QingyuCardItem>,
    horizontalPadding: Dp = QingyuPageCardMargin,
) {
    val segment: @Composable () -> Unit = {
        val colors = MiuixTheme.colorScheme
        CompositionLocalProvider(LocalContentColor provides colors.onSurfaceContainer) {
            Column(
                modifier = Modifier
                    .semantics { isTraversalGroup = true }
                    .cardSegmentSurface(
                        isFirst = true,
                        isLast = true,
                        color = colors.surfaceContainer,
                        horizontalPadding = horizontalPadding,
                    ),
            ) {
                items.forEach { item ->
                    key(item.key) {
                        val visible = item.visible
                        when (visible) {
                            null -> item.content(this)
                            else -> CapturedAnimatedVisibility(
                                visible = visible,
                                enter = CardItemEnter,
                                exit = CardItemExit,
                            ) {
                                Column(content = item.content)
                            }
                        }
                    }
                }
            }
        }
    }
    when {
        items.all { it.visible != null } -> CapturedAnimatedVisibility(
            visible = items.any { it.visible == true },
            enter = CardItemEnter,
            exit = CardItemExit,
            content = segment,
        )
        else -> segment()
    }
}

/** 官方固定行惰性分段：调用方把 modifier 应用到每行根布局，列表行间距须为 0。 */
internal fun LazyListScope.qingyuGroupedCardItems(
    count: Int,
    key: (Int) -> Any,
    outerBottomPadding: Dp = 0.dp,
    content: @Composable (index: Int, modifier: Modifier) -> Unit,
) {
    items(count = count, key = key, contentType = { "card_segment" }) { index ->
        val isLast = index == count - 1
        val colors = MiuixTheme.colorScheme
        CompositionLocalProvider(LocalContentColor provides colors.onSurfaceContainer) {
            content(
                index,
                Modifier.cardSegmentSurface(
                    isFirst = index == 0,
                    isLast = isLast,
                    color = colors.surfaceContainer,
                    outerBottomPadding = if (isLast) outerBottomPadding else 0.dp,
                ),
            )
        }
    }
}

@Composable
private fun Modifier.cardSegmentSurface(
    isFirst: Boolean,
    isLast: Boolean,
    color: Color,
    horizontalPadding: Dp = QingyuPageCardMargin,
    outerBottomPadding: Dp = 0.dp,
): Modifier {
    val surface = fillMaxWidth()
        .padding(start = horizontalPadding, end = horizontalPadding, bottom = outerBottomPadding)
        .cardSegmentSeam(color, overlapBottom = !isLast)
    if (!isFirst && !isLast) return surface.background(color)
    val topRadius = if (isFirst) QingyuCardDefaults.SettingsGroupCorner else 0.dp
    val bottomRadius = if (isLast) QingyuCardDefaults.SettingsGroupCorner else 0.dp
    return surface.squircleSurface(color, topRadius, topRadius, bottomRadius, bottomRadius)
}

private fun Modifier.cardSegmentSeam(color: Color, overlapBottom: Boolean): Modifier {
    if (!overlapBottom || color.alpha != 1f) return this
    return drawBehind {
        if (size.height == 0f) return@drawBehind
        // 官方配方以 2px 补足缩放 RenderNode 的接缝，避免抗锯齿露底。
        val bleedTop = (size.height - 2f).coerceAtLeast(0f)
        drawRect(
            color = color,
            topLeft = Offset(0f, bleedTop),
            size = Size(size.width, size.height - bleedTop + 2f),
        )
    }
}
