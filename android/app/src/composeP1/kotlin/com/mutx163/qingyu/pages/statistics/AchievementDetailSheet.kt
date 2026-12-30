package com.mutx163.qingyu.pages.statistics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuSheet
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.pages.statistics.charts.AchievementModel
import com.mutx163.qingyu.pages.statistics.charts.achievementAccentColor
import com.mutx163.qingyu.theme.QingyuTheme
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AchievementDetailSheet(
    achievement: AchievementView?,
    achievements: List<AchievementView>,
    dark: Boolean,
    onSelect: (AchievementView) -> Unit,
    onDismiss: () -> Unit,
) {
    val current = rememberLastNonNull(achievement)

    QingyuSheet(
        show = achievement != null,
        title = StatisticsStrings.statisticsMedals.text,
        onDismissRequest = onDismiss,
    ) {
        val view = current ?: return@QingyuSheet
        val accent = achievementAccentColor(AchievementModel.accentOf(view.id))
        val secondary = Color(QingyuTheme.secondaryText(dark))
        val index = achievements.indexOfFirst { it.id == view.id }
        Column(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            key(view.id) {
                StatisticsMedal(achievement = view, visible = achievement != null)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (achievements.size > 1 && index >= 0) {
                    IconButton(onClick = { onSelect(achievements[(index + achievements.lastIndex) % achievements.size]) }) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.ChevronBackward.toImageVector(),
                            contentDescription = StatisticsStrings.statisticsMedalPrevious.text,
                        )
                    }
                }
                Text(
                    text = view.name,
                    style = MiuixTheme.textStyles.title2.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                if (achievements.size > 1 && index >= 0) {
                    IconButton(onClick = { onSelect(achievements[(index + 1) % achievements.size]) }) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
                            contentDescription = StatisticsStrings.statisticsMedalNext.text,
                        )
                    }
                }
            }
            Text(
                text = view.description,
                style = MiuixTheme.textStyles.body1,
                textAlign = TextAlign.Center,
            )
            if (view.detail.isNotEmpty()) {
                Text(
                    text = view.detail,
                    style = MiuixTheme.textStyles.footnote1,
                    textAlign = TextAlign.Center,
                    color = secondary,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = view.statusLabel,
                    style = MiuixTheme.textStyles.footnote1.shiftWeight(QingyuWeightDelta.MEDIUM),
                    color = if (view.isUnlocked) accent else secondary,
                )
                if (view.hasProgress && view.progressLabel != null) {
                    Text(view.progressLabel, style = MiuixTheme.textStyles.footnote1, color = secondary)
                }
            }
            if (view.hasProgress) {
                LinearProgressIndicator(
                    progress = { if (view.isUnlocked) 1f else view.progressRatio },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ProgressIndicatorDefaults.progressIndicatorColors(foregroundColor = accent),
                    height = 6.dp,
                )
            }
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(view.confirmLabel)
            }
        }
    }
}

@Composable
private fun <T : Any> rememberLastNonNull(current: T?): T? {
    var shown by remember { mutableStateOf(current) }
    if (current != null) shown = current
    return shown
}
