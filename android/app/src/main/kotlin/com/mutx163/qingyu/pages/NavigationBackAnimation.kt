package com.mutx163.qingyu.pages

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.nav.core.NavBackStack
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.runtime.NavChange
import top.yukonga.miuix.kmp.nav.runtime.NavProgrammaticEasing
import top.yukonga.miuix.kmp.nav.transition.NavGesture
import top.yukonga.miuix.kmp.nav.transition.NavMotion
import top.yukonga.miuix.kmp.nav.transition.NavSettleSpec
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

    /** 从已绑定的来源卡片展开，返回时收回来源。 */
    Expansion(3),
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
    private var entering: NavKey? = null

    fun tryAcquire(currentTop: NavKey, destination: NavKey): Boolean {
        // 入场被返回打断时，已弹出的页面不能继续锁住上一页。
        if (entering == currentTop) return false
        entering = destination
        return true
    }

    fun release(route: NavKey) {
        if (entering == route) entering = null
    }
}

/** 分方向的转场只分开了画面，miuix-nav 的入场和返回仍从同一个 motion 取时长。 */
internal class PageNavTransition(
    private val visuals: NavTransition,
    private val push: NavMotion,
    private val pop: NavMotion,
    private val gesture: NavMotion,
) : NavTransition by visuals {
    private var scope by mutableStateOf<NavTransitionScope?>(null)
    private var entering by mutableStateOf(false)
    val returning by derivedStateOf {
        val current = scope
        !entering && current != null && current.isRunning &&
            (current.gesture != null || current.change is NavChange.Pop || current.change is NavChange.MultiPop)
    }

    // 同一个 NavDisplay 的各层共享实时 change 和 gesture，嵌套导航须单独绑定。
    fun forNestedDisplay() = PageNavTransition(visuals, push, pop, gesture)

    @Composable
    fun BindTop(backStack: NavBackStack, lock: CardClickLock? = null) {
        val current = LocalNavTransitionScope.current
        val top = backStack.last()
        if (current.entryKey != top) return
        SideEffect { scope = current }
        LaunchedEffect(this, current, top) {
            // 未到顶就返回时，保留入场轨迹，直到重新露出的页面到位。取消手势也等回到原位。
            if (current.relativeDepth < 0f && (current.change is NavChange.Push || current.change is NavChange.MultiPush)) {
                entering = true
            }
            snapshotFlow { !current.isRunning && current.relativeDepth == 0f }.first { it }
            entering = false
            lock?.release(top)
        }
    }

    override fun Modifier.transformEntry(scope: NavTransitionScope): Modifier =
        with(if (entering) NavTransitions.MiuixDefault else visuals) { transformEntry(scope) }

    override val motion: NavMotion
        get() = when {
            scope?.gesture != null -> gesture
            scope?.change is NavChange.Pop || scope?.change is NavChange.MultiPop -> pop
            else -> push
        }
}

internal fun qingyuNavTransition(
    mode: BackAnimationMode,
    exitDirection: BackExitDirection,
    speed: Double,
): PageNavTransition {
    val push = NavTransitions.MiuixDefault
    val transition = when (mode) {
        BackAnimationMode.Miuix, BackAnimationMode.Expansion -> push
        BackAnimationMode.None -> instantNavTransition(push)
        BackAnimationMode.Scale -> scaleNavTransition(push, exitDirection)
    }
    val clamped = speed.coerceIn(MIN_PAGE_TRANSITION_SPEED, MAX_PAGE_TRANSITION_SPEED)
    val entering = push.motion.scaledToUserSpeed(clamped)
    val returning = when (mode) {
        BackAnimationMode.Miuix, BackAnimationMode.Expansion -> entering
        BackAnimationMode.None -> transition.motion
        BackAnimationMode.Scale -> transition.motion.scaledToUserSpeed(clamped)
    }
    // 只有中途按键返回依赖 commit 弹簧。手势松手时缩放和无动画沿用各自的定时曲线。
    val gesture = when (mode) {
        BackAnimationMode.Miuix, BackAnimationMode.Expansion -> returning
        BackAnimationMode.Scale, BackAnimationMode.None -> NavMotion(
            commit = returning.programmatic,
            cancel = returning.cancel,
            programmatic = returning.programmatic,
        )
    }
    return PageNavTransition(transition, entering, returning, gesture)
}

private fun NavMotion.scaledToUserSpeed(speed: Double) = NavMotion(
    commit = commit.scaledToUserSpeed(speed),
    cancel = cancel.scaledToUserSpeed(speed),
    programmatic = programmatic.scaledToUserSpeed(speed),
)

private fun NavSettleSpec.scaledToUserSpeed(speed: Double): NavSettleSpec = when (this) {
    is NavSettleSpec.Tween -> copy(durationMillis = (durationMillis / speed).roundToInt())
    // 弹簧频率与刚度的平方根成正比，保留原阻尼和松手速度。
    is NavSettleSpec.Spring -> copy(stiffness = (stiffness * speed * speed).toFloat())
}

private fun instantNavTransition(push: NavTransition): NavTransition {
    // 程序化返回（返回箭头 / 返回键）也必须 1ms 完成：沿用 push 的 500ms 会让页面纹丝不动地多挡半秒再闪切。
    val instantSpec = NavSettleSpec.Tween(durationMillis = 1, easing = NavProgrammaticEasing)
    // 入场中途返回时 miuix-nav 只接受 commit 弹簧，否则会改用默认的慢弹簧。
    val instantMotion = NavMotion(
        commit = NavSettleSpec.Spring(stiffness = INSTANT_COMMIT_STIFFNESS),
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
    val scaleExitMotion = NavMotion(
        commit = NavSettleSpec.Spring(stiffness = SCALE_COMMIT_STIFFNESS),
        cancel = NavSettleSpec.Spring(stiffness = 1500f),
        programmatic = NavSettleSpec.Tween(durationMillis = SCALE_COMMIT_MILLIS_INT, easing = FastOutSlowInEasing),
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
// 按 miuix-nav 0.9.5-rc06 的 0.0025 可见阈值，临界阻尼从静止走一页分别约 200ms 和 1ms。
private const val SCALE_COMMIT_STIFFNESS = 1680f
private const val INSTANT_COMMIT_STIFFNESS = 36_000_000f
private const val SCALE_EXIT_MIN_SCALE = 0.85f
private const val MIN_PAGE_TRANSITION_SPEED = 0.5
private const val MAX_PAGE_TRANSITION_SPEED = 2.5
