package com.mutx163.qingyu.pages.statistics

import android.animation.ValueAnimator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.pages.settings.SheetContentBottomGap
import com.mutx163.qingyu.pages.statistics.charts.AchievementModel
import com.mutx163.qingyu.pages.statistics.charts.achievementAccentColor
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Replace
import top.yukonga.miuix.kmp.icon.symbol.RotateLeft
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.PopupLayout
import kotlin.math.round

@Composable
internal fun AchievementMedalViewer(
    achievement: AchievementView,
    origin: MedalPose,
    achievements: List<AchievementView>,
    onSelect: (AchievementView) -> Unit,
    onDismiss: () -> Unit,
) {
    val mounted = remember { mutableStateOf(true) }
    var closing by remember { mutableStateOf(false) }
    val close = { closing = true }
    BackHandler(onBack = close)
    PopupLayout(
        visible = mounted,
        enableWindowDim = false,
        enableBackHandler = false,
        enterTransition = EnterTransition.None,
        exitTransition = ExitTransition.None,
    ) {
        var host by remember { mutableStateOf<Offset?>(null) }
        BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { host = it.positionInWindow() }) {
            val offset = host ?: return@BoxWithConstraints
            val pickup = origin.copy(x = origin.x - offset.x, y = origin.y - offset.y)
            val scale = LocalDensity.current
            val diameter = minOf(maxWidth * 0.66f, maxHeight * 0.49f, 264.dp)
            val center = MedalPose(
                constraints.maxWidth / 2f, constraints.maxHeight / 2f,
                with(scale) { diameter.toPx() / 2f }, dim = 0.73f, height = 1f,
            )
            val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
            val active = lifecycle == Lifecycle.State.RESUMED
            val motion = ValueAnimator.areAnimatorsEnabled()
            var opening by remember { mutableStateOf(motion) }
            var pose by remember(achievement.id, center) { mutableStateOf(if (opening) pickup else center) }
            var spinning by remember(achievement.id, motion) { mutableStateOf(motion) }
            var target by remember(achievement.id) { mutableStateOf<Float?>(null) }
            var model by remember(achievement.id) { mutableStateOf<MedalMesh?>(null) }
            val loaded = model != null
            LaunchedEffect(closing, motion, center, pickup, loaded && !closing) {
                if (closing) {
                    val start = pose
                    if (motion) animateMedal(290) { pose = start.returnTo(pickup, it) }
                    mounted.value = false
                    onDismiss()
                    return@LaunchedEffect
                }
                if (opening && loaded) {
                    val lift = with(scale) { 54.dp.toPx() }
                    if (motion) animateMedal(760) { pose = pickup.launch(center, it, lift) }
                    if (!motion) pose = center
                    opening = false
                }
            }
            val ready = loaded && !opening && !closing
            LaunchedEffect(achievement.id, ready, active, spinning, target, motion) {
                if (!ready || !active) return@LaunchedEffect
                val end = target
                if (end != null) {
                    val start = pose
                    if (motion) animateMedal(455) { t ->
                        val remaining = (1f - t) * (1f - t) * (1f - t)
                        pose = start.copy(yaw = end + (start.yaw - end) * remaining, pitch = start.pitch * remaining)
                    }
                    pose = pose.copy(yaw = end % MedalTurn, pitch = 0f)
                    target = null
                    return@LaunchedEffect
                }
                if (!motion || !spinning) return@LaunchedEffect
                var previous = withFrameNanos { it }
                while (spinning) {
                    withFrameNanos { now ->
                        pose = pose.spin((now - previous).coerceAtMost(60_000_000L) / 1_000_000_000f)
                        previous = now
                    }
                }
            }
            val description = listOfNotNull(
                achievement.name, achievement.description, achievement.detail,
                achievement.statusLabel, achievement.progressLabel, StatisticsStrings.statisticsMedalDrag.text,
            ).joinToString(" ")
            StatisticsMedal(
                achievement = achievement,
                diameter = diameter,
                center = center,
                active = active,
                loaded = loaded,
                onLoaded = { model = it },
                pose = { pose },
                modifier = Modifier.fillMaxSize().semantics { contentDescription = description }
                    .pointerInput(achievement.id, closing) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            if (closing) return@awaitEachGesture
                            val profile = model ?: return@awaitEachGesture
                            val onMedal = pose.contains(down.position.x, down.position.y, profile)
                            if (onMedal) {
                                if (opening) return@awaitEachGesture
                                spinning = false
                                target = null
                            }
                            do {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (change.isConsumed) break
                                if (!onMedal) {
                                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                                    if (!change.pressed) close()
                                    continue
                                }
                                val delta = change.positionChange()
                                pose = pose.drag(delta.x / density, delta.y / density)
                                change.consume()
                            } while (change.pressed)
                        }
                    },
            )
            if (!ready) return@BoxWithConstraints
            val index = achievements.indexOfFirst { it.id == achievement.id }
            if (achievements.size > 1 && index >= 0) {
                MedalControl(
                    MiuixIcons.Symbol.ChevronBackward.toImageVector(), StatisticsStrings.statisticsMedalPrevious.text,
                    Modifier.align(Alignment.CenterStart).padding(start = 9.dp), navigation = true,
                ) { onSelect(achievements[(index + achievements.lastIndex) % achievements.size]) }
                MedalControl(
                    MiuixIcons.Symbol.ChevronForward.toImageVector(), StatisticsStrings.statisticsMedalNext.text,
                    Modifier.align(Alignment.CenterEnd).padding(end = 9.dp), navigation = true,
                ) { onSelect(achievements[(index + 1) % achievements.size]) }
            }
            val topInset = with(scale) { WindowInsets.statusBars.getTop(this).toDp() }
            val bottom = SheetContentBottomGap.bottomGapDp(
                imeVisible = false,
                navigationBarBottomDp = with(scale) { WindowInsets.navigationBars.getBottom(this).toDp().value },
            ).dp
            val accent = achievementAccentColor(AchievementModel.accentOf(achievement.id))
            val upperHeight = (maxHeight / 2 - diameter / 2 - topInset - 28.dp).coerceAtLeast(0.dp)
            Box(
                Modifier.align(Alignment.TopCenter).padding(top = topInset + 12.dp, start = 28.dp, end = 28.dp)
                    .height(upperHeight),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = achievement.name,
                        style = MiuixTheme.textStyles.title2.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )
                    if (achievement.statusLabel.isNotEmpty()) {
                        Text(
                            text = achievement.statusLabel,
                            style = MiuixTheme.textStyles.footnote1.shiftWeight(QingyuWeightDelta.MEDIUM),
                            color = if (achievement.isUnlocked) accent else Color.White.copy(alpha = 0.68f),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            Column(
                Modifier.align(Alignment.BottomCenter)
                    .padding(start = 28.dp, end = 28.dp, bottom = bottom + 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (motion) {
                        MedalControl(
                            if (spinning) MiuixIcons.Symbol.Pause.toImageVector() else MiuixIcons.Symbol.Play.toImageVector(),
                            if (spinning) StatisticsStrings.statisticsMedalPause.text else StatisticsStrings.statisticsMedalPlay.text,
                        ) {
                            target = null
                            spinning = !spinning
                        }
                    }
                    MedalControl(MiuixIcons.Symbol.Replace.toImageVector(), StatisticsStrings.statisticsMedalFlip.text) {
                        spinning = false
                        val halfTurn = MedalTurn / 2
                        target = (round(pose.yaw / halfTurn) + 1) * halfTurn
                    }
                    MedalControl(MiuixIcons.Symbol.RotateLeft.toImageVector(), StatisticsStrings.statisticsMedalReset.text) {
                        spinning = false
                        target = round(pose.yaw / MedalTurn) * MedalTurn
                    }
                    MedalControl(MiuixIcons.Symbol.Ok.toImageVector(), achievement.confirmLabel, onClick = close)
                }
                Column(
                    Modifier.widthIn(max = 320.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = achievement.description,
                        style = MiuixTheme.textStyles.body1,
                        color = Color.White.copy(alpha = 0.92f),
                        textAlign = TextAlign.Center,
                    )
                    if (achievement.detail.isNotEmpty()) {
                        Text(
                            text = achievement.detail,
                            style = MiuixTheme.textStyles.footnote1,
                            color = Color.White.copy(alpha = 0.72f),
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (achievement.hasProgress && !achievement.isUnlocked) {
                        val progressText = achievement.progressLabel
                        if (progressText != null) {
                            Text(
                                text = progressText,
                                style = MiuixTheme.textStyles.footnote1,
                                color = Color.White.copy(alpha = 0.72f),
                                textAlign = TextAlign.Center,
                            )
                        }
                        LinearProgressIndicator(
                            progress = { achievement.progressRatio },
                            modifier = Modifier.fillMaxWidth(0.72f).padding(top = 2.dp),
                            colors = ProgressIndicatorDefaults.progressIndicatorColors(
                                foregroundColor = accent,
                                backgroundColor = Color.White.copy(alpha = 0.18f),
                            ),
                            height = 5.dp,
                        )
                    }
                }
            }
        }
    }
}

private suspend fun animateMedal(durationMillis: Int, update: (Float) -> Unit) {
    val start = withFrameNanos { it }
    do {
        val progress = ((withFrameNanos { it } - start) / (durationMillis * 1_000_000f)).coerceAtMost(1f)
        update(progress)
    } while (progress < 1f)
}

@Composable
private fun MedalControl(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    navigation: Boolean = false,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(if (navigation) 40.dp else 47.dp),
        backgroundColor = Color.White.copy(alpha = if (navigation) 0.07f else 0.15f),
        cornerRadius = 24.dp,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White,
            modifier = Modifier.size(if (navigation) 18.dp else 22.dp),
        )
    }
}
