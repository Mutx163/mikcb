package com.mutx163.qingyu.pages.statistics

import android.animation.ValueAnimator
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.mutx163.qingyu.R
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Replace
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private val lockedMetal = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.16f) })

@Composable
internal fun StatisticsMedalThumbnail(id: String, unlocked: Boolean) {
    Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
        Image(
            painter = painterResource(medalFront(id)),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            colorFilter = if (unlocked) null else lockedMetal,
        )
        if (!unlocked) {
            Icon(
                imageVector = MiuixIcons.Symbol.Lock.toImageVector(),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceContainer,
                modifier = Modifier.align(Alignment.BottomEnd).size(16.dp)
                    .background(MiuixTheme.colorScheme.surfaceContainer, CircleShape),
            )
        }
    }
}

@Composable
internal fun StatisticsMedal(achievement: AchievementView, visible: Boolean) {
    var yaw by remember { mutableFloatStateOf(-24f) }
    var pitch by remember { mutableFloatStateOf(-7f) }
    val motionEnabled = ValueAnimator.areAnimatorsEnabled()
    var spinning by remember { mutableStateOf(motionEnabled) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val running = visible && spinning && motionEnabled && lifecycle == Lifecycle.State.RESUMED
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (spinning) {
            withFrameNanos { now ->
                val seconds = (now - previous).coerceAtMost(65_000_000L) / 1_000_000_000f
                val edge = sin(yaw * DegreesToRadians)
                yaw = (yaw + seconds * (18f + 18f * edge * edge)) % 360f
                previous = now
            }
        }
    }

    val backResource = if (!achievement.isUnlocked) R.drawable.stats_medal_back_silver else when (achievement.id) {
        "early_bird", "scholar", "full_day_king" -> R.drawable.stats_medal_back_gold
        "class_king", "explorer", "morning_person" -> R.drawable.stats_medal_back_bronze
        else -> R.drawable.stats_medal_back_silver
    }
    val front = painterResource(medalFront(achievement.id))
    val back = painterResource(backResource)
    val metal = if (achievement.isUnlocked) null else lockedMetal
    val rim = MiuixTheme.colorScheme.onSurfaceContainer

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier.size(178.dp).pointerInput(Unit) {
                val degreesPerPixel = 1f / density
                awaitEachGesture {
                    val down = awaitFirstDown()
                    spinning = false
                    down.consume()
                    do {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed || change.isConsumed) break
                        val delta = change.positionChange()
                        yaw = (yaw + delta.x * degreesPerPixel * 1.4f) % 360f
                        pitch = (pitch - delta.y * degreesPerPixel).coerceIn(-68f, 68f)
                        change.consume()
                    } while (true)
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            for (layer in -3..3) {
                val edgeColor = if (layer % 2 == 0) rim else rim.copy(alpha = 0.8f)
                Box(
                    Modifier.size(154.dp).graphicsLayer {
                        val horizontal = yaw * DegreesToRadians
                        val vertical = pitch * DegreesToRadians
                        val depth = layer.dp.toPx() * 1.6f
                        translationX = abs(sin(horizontal)) * depth
                        translationY = -sin(vertical) * cos(horizontal) * depth * if (sin(horizontal) < 0) -1f else 1f
                        rotationY = yaw
                        rotationX = pitch
                        cameraDistance = 540.dp.toPx()
                    }.clip(CircleShape).background(edgeColor),
                )
            }
            Box(
                Modifier.size(154.dp).graphicsLayer {
                    val horizontal = yaw * DegreesToRadians
                    val vertical = pitch * DegreesToRadians
                    val depth = 5.dp.toPx() * if (cos(horizontal) >= 0f) 1f else -1f
                    translationX = sin(horizontal) * depth
                    translationY = -sin(vertical) * cos(horizontal) * depth
                    rotationY = yaw
                    rotationX = pitch
                    cameraDistance = 540.dp.toPx()
                },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = front,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        alpha = if (cos(yaw * DegreesToRadians) >= 0f) 1f else 0f
                    },
                    colorFilter = metal,
                )
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        rotationY = 180f
                        cameraDistance = 540.dp.toPx()
                        alpha = if (cos(yaw * DegreesToRadians) < 0f) 1f else 0f
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(back, contentDescription = null, modifier = Modifier.fillMaxSize(), colorFilter = metal)
                    Text(
                        text = achievement.name,
                        modifier = Modifier.align(Alignment.BottomCenter).sizeIn(maxWidth = 104.dp)
                            .graphicsLayer { translationY = -35.dp.toPx() },
                        style = MiuixTheme.textStyles.footnote2.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                        color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.86f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        Text(
            text = StatisticsStrings.statisticsMedalDrag.text,
            style = MiuixTheme.textStyles.footnote2,
            color = MiuixTheme.colorScheme.onSurfaceContainer,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (motionEnabled) {
                IconButton(onClick = { spinning = !spinning }, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = if (spinning) MiuixIcons.Symbol.Pause.toImageVector() else MiuixIcons.Symbol.Play.toImageVector(),
                        contentDescription = if (spinning) StatisticsStrings.statisticsMedalPause.text else StatisticsStrings.statisticsMedalPlay.text,
                    )
                }
            }
            IconButton(
                onClick = {
                    spinning = false
                    yaw = if (cos(yaw * DegreesToRadians) >= 0f) 180f else 0f
                    pitch = 0f
                },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(MiuixIcons.Symbol.Replace.toImageVector(), StatisticsStrings.statisticsMedalFlip.text)
            }
            IconButton(
                onClick = {
                    spinning = false
                    yaw = 0f
                    pitch = 0f
                },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(MiuixIcons.Symbol.Refresh.toImageVector(), StatisticsStrings.statisticsMedalReset.text)
            }
        }
    }
}

private const val DegreesToRadians = 0.017453292f

private fun medalFront(id: String): Int = when (id) {
    "early_bird" -> R.drawable.stats_medal_early_bird
    "perfect_attendance" -> R.drawable.stats_medal_perfect_attendance
    "weekend_warrior" -> R.drawable.stats_medal_weekend_warrior
    "class_king" -> R.drawable.stats_medal_class_king
    "scholar" -> R.drawable.stats_medal_scholar
    "balanced" -> R.drawable.stats_medal_balanced
    "night_owl" -> R.drawable.stats_medal_night_owl
    "explorer" -> R.drawable.stats_medal_explorer
    "full_day_king" -> R.drawable.stats_medal_full_day_king
    "building_hopper" -> R.drawable.stats_medal_building_hopper
    "morning_person" -> R.drawable.stats_medal_morning_person
    "gap_master" -> R.drawable.stats_medal_gap_master
    else -> R.drawable.stats_medal_back_silver
}
