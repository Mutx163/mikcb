package com.mutx163.qingyu.pages.about

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.QingyuSectionTitle
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.theme.QingyuIconColors
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 发布说明正文的 Markdown 渲染（对应 Dart `ReleaseNotesMarkdown`，`release_notes_markdown.dart`）。
 *
 * 「版本更新」按原顺序展开标题、段落和列表，保留行内粗体、斜体和代码样式。
 *
 * 发布说明保留链接样式；助手正文通过官方 LinkAnnotation 打开网页链接。
 */
@Composable
fun ReleaseNotesMarkdownView(blocks: List<MdBlock>, moduleColumn: Boolean = false, releaseNotesStyle: Boolean = true) {
    val colors = MiuixTheme.colorScheme
    val base = when (releaseNotesStyle) {
        true -> MiuixTheme.textStyles.body2.copy(lineHeight = 22.sp)
        false -> MiuixTheme.textStyles.body1
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        var first = true
        var previousModule: ReleaseNotesModule? = null
        for (block in blocks) {
            if (!first) {
                val heading = block.kind in MdBlockKind.HEADING1..MdBlockKind.HEADING4
                Spacer(Modifier.height(if (heading) 16.dp else 8.dp))
            }
            first = false
            when (block.kind) {
                MdBlockKind.RULE -> HorizontalDivider(Modifier.padding(vertical = 4.dp))

                MdBlockKind.HEADING1, MdBlockKind.HEADING2, MdBlockKind.HEADING3, MdBlockKind.HEADING4 -> {
                    if (moduleColumn) {
                        val label = block.spans.joinToString("") { it.text }
                        val kind = kindFromHeading(label)?.first
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (kind != null) {
                                val accent = when (kind) {
                                    ReleaseChangeKind.ADDED -> Color(QingyuIconColors.BLUE)
                                    ReleaseChangeKind.IMPROVED -> Color(QingyuIconColors.GREEN)
                                    ReleaseChangeKind.FIXED -> Color(QingyuIconColors.ORANGE)
                                    ReleaseChangeKind.REMOVED -> Color(QingyuIconColors.RED)
                                    ReleaseChangeKind.OTHER -> Color.Gray
                                }
                                Text(
                                    text = "•",
                                    modifier = Modifier.width(16.dp),
                                    style = MiuixTheme.textStyles.body1,
                                    color = accent,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            QingyuSectionTitle(text = label, insideMargin = PaddingValues(vertical = 4.dp))
                        }
                        previousModule = null
                        continue
                    }
                    val headingStyle = when {
                        releaseNotesStyle -> base
                        block.kind == MdBlockKind.HEADING1 -> MiuixTheme.textStyles.title3
                        block.kind == MdBlockKind.HEADING2 -> MiuixTheme.textStyles.title4
                        else -> base
                    }
                    Text(
                        text = annotated(block.spans, colors, linksEnabled = !releaseNotesStyle),
                        style = headingStyle.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                        color = colors.onSurface,
                    )
                }

                MdBlockKind.BULLET -> {
                    val entry = when (releaseNotesStyle) {
                        true -> splitReleaseNotesModuleEntry(block.spans.joinToString("") { it.text })
                        false -> null
                    }
                    if (entry != null) {
                        if (moduleColumn && previousModule != null) {
                            HorizontalDivider(
                                modifier = Modifier.padding(
                                    start = if (entry.module == previousModule) {
                                        ReleaseNotesModuleColumnWidth + ReleaseNotesModuleColumnGap
                                    } else 0.dp,
                                ),
                                thickness = 0.5.dp,
                                color = Color.Gray.copy(alpha = 0.25f),
                            )
                        }
                        ReleaseNotesModuleRow(
                            entry,
                            showModule = entry.module != previousModule,
                            moduleColumn = moduleColumn,
                        )
                        previousModule = entry.module
                        continue
                    }
                    BulletLine(prefix = "•", spans = block.spans, base = base, colors = colors, linksEnabled = !releaseNotesStyle)
                }

                MdBlockKind.NUMBERED -> BulletLine(
                    prefix = "${block.marker ?: "•"}.",
                    spans = block.spans,
                    base = base,
                    colors = colors,
                    linksEnabled = !releaseNotesStyle,
                )

                MdBlockKind.PARAGRAPH ->
                    Text(
                        text = annotated(block.spans, colors, linksEnabled = !releaseNotesStyle),
                        style = base,
                        color = colors.onSurface,
                    )
            }
            previousModule = null
        }
    }
}

@Composable
private fun BulletLine(
    prefix: String,
    spans: List<MdSpan>,
    base: TextStyle,
    colors: Colors,
    linksEnabled: Boolean,
) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(text = prefix, style = base, color = colors.onSurfaceSecondary)
        Spacer(Modifier.width(6.dp))
        Text(
            text = annotated(spans, colors, linksEnabled),
            modifier = Modifier.weight(1f),
            style = base,
            color = colors.onSurface,
        )
    }
}

private fun annotated(
    spans: List<MdSpan>,
    colors: Colors,
    linksEnabled: Boolean,
): AnnotatedString = buildAnnotatedString {
    for (span in spans) {
        val url = span.linkUrl?.takeIf { linksEnabled && (it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)) }
        val linkStyled = span.linkUrl != null && (!linksEnabled || url != null)
        val style = SpanStyle(
            fontStyle = if (span.italic) FontStyle.Italic else null,
            fontFamily = if (span.code) FontFamily.Monospace else null,
            color = if (linkStyled) colors.primary else Color.Unspecified,
            textDecoration = if (linkStyled) TextDecoration.Underline else null,
        )
        val boldStyle = if (span.bold) style.shiftWeight(QingyuWeightDelta.SEMIBOLD) else style
        withStyle(boldStyle) {
            if (url != null) {
                withLink(LinkAnnotation.Url(url)) { append(span.text) }
                return@withStyle
            }
            append(span.text)
        }
    }
}
