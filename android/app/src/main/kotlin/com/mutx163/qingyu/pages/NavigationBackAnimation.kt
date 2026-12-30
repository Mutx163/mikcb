package com.mutx163.qingyu.pages

import android.os.SystemClock
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.nav.runtime.NavProgrammaticEasing
import top.yukonga.miuix.kmp.nav.transition.NavGesture
import top.yukonga.miuix.kmp.nav.transition.NavMotion
import top.yukonga.miuix.kmp.nav.transition.NavSettleSpec
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.nav.transition.NavSwipeEdge
import top.yukonga.miuix.kmp.nav.transition.NavTransition
import top.yukonga.miuix.kmp.nav.transition.NavTransitionScope
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.nav.transition.navDirectionalTransition
import top.yukonga.miuix.kmp.nav.transition.navGraphicsTransition

/**
 * 返回动画档位（对齐 XMillet `BackAnimationMode`）。
 */
enum class BackAnimationMode(val preferenceIndex: Int) {
    /** Miuix 默认层级视差（被覆盖页 0.25 宽视差 + 渐隐）。 */
    Miuix(0),

    /** 无位移/缩放，松手后 1ms 直接切换（仍保留横移返回手势）。 */
    None(1),

    /** 参考 InstallerX / XMillet 的 Scale 缩放退场。 */
    Scale(2),
    ;

    companion object {
        fun fromPreferenceIndex(index: Int): BackAnimationMode =
            entries.getOrElse(index) { Miuix }
    }
}

/**
 * Scale 档退出方向（对齐 XMillet `BackExitDirection`）。
 */
enum class BackExitDirection(val preferenceIndex: Int) {
    FollowGesture(0),
    AlwaysRight(1),
    AlwaysLeft(2),
    ;

    companion object {
        fun fromPreferenceIndex(index: Int): BackExitDirection =
            entries.getOrElse(index) { FollowGesture }
    }
}

/**
 * 导航跳转防连点锁（对齐 XMillet `CardClickLock`）：
 * 入栈转场期间丢弃重复点击，避免连点压出额外页面。
 */
@Stable
class CardClickLock {
    private var locked = false
    private var lockedUntilMillis = 0L

    fun tryAcquire(windowMillis: Long = NAVIGATION_WINDOW_MILLIS): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (locked && now < lockedUntilMillis) return false
        locked = true
        lockedUntilMillis = now + windowMillis
        return true
    }

    companion object {
        const val NAVIGATION_WINDOW_MILLIS: Long = 520L
    }
}

/**
 * 按档位构造 NavDisplay 的转场（对齐 XMillet `milletNavTransition`，并保留速度倍率缩放）：
 * `push` 始终走 Miuix 默认预设（叠加用户转场速度倍率），`pop` / `predictivePop` 按档位切换。
 */
fun qingyuNavTransition(
    mode: BackAnimationMode,
    exitDirection: BackExitDirection,
    speed: Double,
): NavTransition {
    val push = NavTransitions.MiuixDefault.scaledToUserSpeed(speed)
    return when (mode) {
        BackAnimationMode.Miuix -> push
        BackAnimationMode.None -> instantNavTransition(push)
        BackAnimationMode.Scale -> scaleNavTransition(push, exitDirection)
    }
}

internal fun NavTransition.scaledToUserSpeed(speed: Double): NavTransition {
    val clamped = speed.coerceIn(MIN_PAGE_TRANSITION_SPEED, MAX_PAGE_TRANSITION_SPEED)
    val durationMillis = (OFFICIAL_PROGRAMMATIC_DURATION_MILLIS / clamped).roundToInt().coerceAtLeast(1)
    val scaledMotion = NavMotion(
        programmatic = NavSettleSpec.Tween(durationMillis, NavProgrammaticEasing),
    )
    val delegate = this
    return object : NavTransition {
        override fun Modifier.transformEntry(scope: NavTransitionScope): Modifier =
            with(delegate) { this@transformEntry.transformEntry(scope) }

        override val opaqueDepth: Float get() = delegate.opaqueDepth

        override val dismissDirection: NavSwipeDirection get() = delegate.dismissDirection

        override val motion: NavMotion get() = scaledMotion

        override fun scrimFraction(scope: NavTransitionScope): Float = delegate.scrimFraction(scope)
    }
}

private fun instantNavTransition(push: NavTransition): NavTransition {
    // 程序化返回（返回箭头 / 返回键）也必须 1ms 完成：沿用 push 的 500ms 会让页面纹丝不动地多挡半秒再闪切。
    val instantSpec = NavSettleSpec.Tween(durationMillis = 1, easing = NavProgrammaticEasing)
    val instantMotion = NavMotion(
        commit = instantSpec,
        cancel = instantSpec,
        programmatic = instantSpec,
    )
    val pop = navGraphicsTransition(
        opaqueDepth = 1f,
        motion = instantMotion,
    ) {
        // 恒等变换：返回时不跟随手势位移，1ms 完成切换。
    }
    return navDirectionalTransition(
        push = push,
        pop = pop,
        predictivePop = pop,
    )
}

private fun scaleNavTransition(
    push: NavTransition,
    exitDirection: BackExitDirection,
): NavTransition {
    val scaleExitSpec = NavSettleSpec.Tween(durationMillis = SCALE_COMMIT_MILLIS_INT, easing = FastOutSlowInEasing)
    val scaleExitMotion = NavMotion(
        commit = scaleExitSpec,
        cancel = NavSettleSpec.Spring(stiffness = 1500f),
        programmatic = scaleExitSpec,
    )
    val pop = navGraphicsTransition(
        opaqueDepth = 1f,
        motion = scaleExitMotion,
    ) { scope ->
        val depth = scope.relativeDepth
        val widthPx = scope.layoutSize.width.toFloat()
        val heightPx = scope.layoutSize.height.toFloat()
        if (depth > 0f) {
            // 底层页用与 MiuixDefault 一致的视差曲线（push 与 pop 两端在 d=1 / d=0 处连续，不横跳）；
            // 圆角裁切由 effects 的 NavCornerClipMode.All 与 backdropColor 共同完成。
            val cover = depth.coerceIn(0f, 1f)
            val dir = if (scope.layoutDirection == LayoutDirection.Rtl) 1f else -1f
            translationX = dir * cover * widthPx * 0.25f
            alpha = 1f - 0.1f * cover
            return@navGraphicsTransition
        }
        val gesture = scope.gesture
        // exitProgress 从 0（稳态顶层）连续走到 1（完全退场）；松手时手势上下文会冻结到 settle 结束，位移与缩放全程连续。
        val exitProgress = (-depth).coerceIn(0f, 1f)
        val sign = exitDirectionSign(exitDirection, scope)
        val pageScale = 1f - (1f - SCALE_EXIT_MIN_SCALE) * exitProgress
        val pivotX = if (sign >= 0f) 0.2f else 0.8f
        val pivotY = gesturePivotY(gesture, heightPx)
        scaleX = snapScaleToPixelExtent(pageScale, widthPx)
        scaleY = scaleX
        transformOrigin = TransformOrigin(pivotFractionX = pivotX, pivotFractionY = pivotY)
        // 手势期间始终跟手位移（非跟随档也一样跟手），松手后按设定退出方向沿同一进度走完。
        val translation = sign * exitProgress * widthPx
        translationX = snapTranslationToPixelEdge(
            translation = translation,
            scale = scaleX,
            extent = widthPx,
            pivotFraction = pivotX,
        )
        translationY = snapTranslationToPixelEdge(
            translation = 0f,
            scale = scaleY,
            extent = heightPx,
            pivotFraction = pivotY,
        )
    }
    return navDirectionalTransition(
        push = push,
        pop = pop,
        predictivePop = pop,
    )
}

private fun exitDirectionSign(direction: BackExitDirection, scope: NavTransitionScope): Float =
    when (direction) {
        // 跟手与松手共用同一方向：右边缘起势对应左向滑出（与 miuix 水平方向镜像规则一致），其余默认向右侧滑出。
        BackExitDirection.FollowGesture ->
            if (scope.gesture?.swipeEdge == NavSwipeEdge.Right) -1f else 1f
        BackExitDirection.AlwaysRight -> 1f
        BackExitDirection.AlwaysLeft -> -1f
    }

private fun gesturePivotY(gesture: NavGesture?, height: Float): Float =
    if (gesture != null && height > 0f) {
        (gesture.touchY / height).coerceIn(0.1f, 0.9f)
    } else {
        0.5f
    }

private fun snapScaleToPixelExtent(scale: Float, extent: Float): Float =
    if (extent > 0f) (scale * extent).roundToInt() / extent else scale

private fun snapTranslationToPixelEdge(
    translation: Float,
    scale: Float,
    extent: Float,
    pivotFraction: Float = 0.5f,
): Float {
    if (extent <= 0f) return translation
    val scaledEdgeOffset = extent * pivotFraction * (1f - scale)
    return (translation + scaledEdgeOffset).roundToInt() - scaledEdgeOffset
}

private const val SCALE_COMMIT_MILLIS_INT = 200
private const val SCALE_EXIT_MIN_SCALE = 0.85f
private const val MIN_PAGE_TRANSITION_SPEED = 0.5
private const val MAX_PAGE_TRANSITION_SPEED = 2.5
private const val OFFICIAL_PROGRAMMATIC_DURATION_MILLIS = 500
