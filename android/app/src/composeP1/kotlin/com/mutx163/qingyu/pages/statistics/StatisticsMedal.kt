package com.mutx163.qingyu.pages.statistics

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil3.compose.AsyncImage
import com.mutx163.qingyu.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun StatisticsMedalThumbnail(
    id: String,
    unlocked: Boolean,
    selected: Boolean,
    onPosition: (MedalPose) -> Unit,
) {
    Box(Modifier.fillMaxWidth(0.78f), contentAlignment = Alignment.Center) {
        Box(
            Modifier.widthIn(max = 86.dp).aspectRatio(1f).onGloballyPositioned {
                val corner = it.positionInWindow()
                val radius = it.size.width / 2f
                onPosition(MedalPose(corner.x + radius, corner.y + radius, radius))
            }.alpha(if (selected) 0f else 1f),
        ) {
            MedalPreview(id, unlocked, Modifier.fillMaxSize().graphicsLayer {
                rotationY = 8f
                rotationX = -3.4f
            })
            if (!unlocked) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Lock.toImageVector(),
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSurfaceContainer,
                    modifier = Modifier.align(Alignment.BottomEnd).size(22.dp)
                        .background(MiuixTheme.colorScheme.surfaceContainer, CircleShape).padding(4.dp),
                )
            }
        }
    }
}

private val silver = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

@Composable
private fun MedalPreview(id: String, unlocked: Boolean, modifier: Modifier) {
    AsyncImage(
        model = medalArt(id),
        contentDescription = null,
        colorFilter = if (unlocked) null else silver,
        alpha = if (unlocked) 1f else 0.65f,
        modifier = modifier,
    )
}

@Composable
internal fun StatisticsMedal(
    achievement: AchievementView,
    diameter: Dp,
    center: MedalPose,
    active: Boolean,
    loaded: Boolean,
    onLoaded: (MedalMesh) -> Unit,
    pose: () -> MedalPose,
    modifier: Modifier,
) {
    val dim by remember(pose) { derivedStateOf { pose().dim } }
    Box(modifier.drawBehind { drawRect(Color.Black.copy(alpha = dim)) }, contentAlignment = Alignment.Center) {
        val placement = Modifier.size(diameter).graphicsLayer {
            val frame = pose()
            translationX = frame.x - center.x
            translationY = frame.y - center.y
            scaleX = frame.radius * 2f / size.width
            scaleY = scaleX
        }
        AndroidView(
            factory = ::MedalTexture,
            modifier = placement,
            update = { view ->
                view.show(achievement.id, !achievement.isUnlocked, if (active) pose() else null, !loaded, onLoaded)
            },
        )
        if (!loaded) MedalPreview(achievement.id, achievement.isUnlocked, placement)
    }
}

private fun medalArt(id: String) = when (id) {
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
    else -> error("Unknown statistics medal: $id")
}
