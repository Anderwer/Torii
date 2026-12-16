package com.winlator.torii.ui.game.shelf

import com.winlator.torii.ui.game.*
import com.winlator.torii.ui.common.motion.smoothStep01
import android.animation.ValueAnimator
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.core.FloatSpringSpec
import androidx.compose.animation.core.animateFloatAsState
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.shape.AbsoluteCutCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.foundation.MutatePriority
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.winlator.torii.ui.common.motion.MotionIntent
import com.winlator.torii.ui.common.motion.MotionMode
import com.winlator.torii.ui.common.motion.MotionSprings
import com.winlator.torii.ui.common.motion.MotionTokens
import com.winlator.torii.ui.common.motion.pagePosition
import com.winlator.torii.ui.common.motion.pagerBouncySnap
import com.winlator.torii.ui.common.motion.rememberPagerSnapFling
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@Stable
internal class ShelfGlideFling(
    private val state: PagerState,
    private val decay: DecayAnimationSpec<Float>,
    private val minVelocity: Float,
    private val density: Float,
) : TargetedFlingBehavior {
    /**
     * 上一次甩动要落到的那一本：落定（含 Q 弹）完成前被下一次手指打断时留着。紧接着的下一次甩动，只要书架离它不到
     * [GLIDE_LANDING_EPS] 本，就把它当成「现在就在这一本上」：Q 弹冲过停位那一点点时反方向甩，不会因为「离那一本只差
     * 零点几」而被当成只翻零点几本（甩了没动）。
     */
    private var landing: Int? = null

    override suspend fun ScrollScope.performFling(
        initialVelocity: Float,
        onRemainingDistanceUpdated: (Float) -> Unit,
    ): Float {
        val pageSize = (state.layoutInfo.pageSize + state.layoutInfo.pageSpacing).toFloat()
        val last = state.pageCount - 1
        if (pageSize <= 0f || last < 0) return initialVelocity
        val position = state.pagePosition()
        val anchor = landing?.takeIf { abs(position - it) < GLIDE_LANDING_EPS }?.toFloat() ?: position
        if (abs(initialVelocity) < minVelocity) {
            val nearest = position.roundToInt().coerceIn(0, last)
            landing = nearest
            snap(nearest, initialVelocity, pageSize, onRemainingDistanceUpdated)
            landing = null
            return 0f
        }
        val reach = decay.calculateTargetValue(0f, initialVelocity) * shelfGlideReach(abs(initialVelocity) / density)
        val target = shelfGlideTarget(anchor, reach / pageSize, last)
        if (target == null) {
            // 一路滑到头：照原惯性滑，撞到边界就停下，余速交给橡皮筋；若剩得太短直接收拢到边位，免得 glide(stopAt > reach)
            val edge = if (initialVelocity > 0f) last else 0
            val toEdge = (edge - position) * pageSize
            if (abs(toEdge) < 0.5f || sign(toEdge) != sign(initialVelocity)) return initialVelocity
            landing = edge
            if (abs(reach) < abs(toEdge)) {
                snap(edge, initialVelocity, pageSize, onRemainingDistanceUpdated)
                landing = null
                return 0f
            }
            return glide(reach, initialVelocity, toEdge, 0f, onRemainingDistanceUpdated).also { landing = null }
        }
        landing = target
        val distance = (target - position) * pageSize
        if (abs(distance) >= 0.5f) {
            // 到站速度：随甩动力度变化，再按「每秒多少本」封顶（Q 弹冲过停位的量 ≈ 到站速度的 4%，最多约 0.06 本）
            val arrival = min(abs(initialVelocity) * GLIDE_ARRIVAL_SHARE, pageSize * GLIDE_ARRIVAL_MAX_PAGES)
            val landing = glide(distance, initialVelocity, distance, arrival, onRemainingDistanceUpdated)
            settle(target, landing, pageSize, onRemainingDistanceUpdated)
        }
        // 收掉逐帧累加的亚像素误差，停在整本上
        val residue = (target - state.pagePosition()) * pageSize
        if (abs(residue) >= 0.5f) scrollBy(residue)
        onRemainingDistanceUpdated(0f)
        landing = null
        return 0f
    }

    /**
     * 按 [distance] 规划减速曲线（到站速度 [arrival]）、滑到 [stopAt]（同号，|stopAt| ≤ |distance|）为止，
     * 返回停下那一刻的速度：撞到头时是撞上去的速度，滑完全程时是到站速度。
     */
    private suspend fun ScrollScope.glide(
        distance: Float,
        velocity: Float,
        stopAt: Float,
        arrival: Float,
        onRemainingDistanceUpdated: (Float) -> Unit,
    ): Float {
        val curve = ShelfGlideCurve(abs(distance), abs(velocity), arrival)
        val direction = sign(distance)
        val limit = min(abs(stopAt), curve.distance)
        var traveled = 0f
        var previous = Long.MIN_VALUE
        var elapsed = 0L
        onRemainingDistanceUpdated(limit * direction)
        while (true) {
            val frame = withFrameNanos { it }
            // 松手后的第一帧就该往前走：起点往前挪半帧，不让画面在松手那一帧原地停一下；
            // 之后每帧最多推进 [GLIDE_MAX_STEP_NANOS]：书架一滑起来合成很重，偶尔掉一两帧，曲线按真实时间走就会一帧里
            // 蹿过好几本（看上去是跳页），限住步长，掉帧时只是慢一点点，位置始终连续
            elapsed += if (previous == Long.MIN_VALUE) GLIDE_LEAD_NANOS else min(frame - previous, GLIDE_MAX_STEP_NANOS)
            previous = frame
            val seconds = elapsed / 1e9f
            val next = min(curve.offsetAt(seconds), limit)
            if (next > traveled) scrollBy((next - traveled) * direction)
            traveled = next
            onRemainingDistanceUpdated((limit - traveled) * direction)
            if (traveled >= limit) return direction * curve.velocityAt(seconds)
        }
    }

    /**
     * 滑到站后的 Q 弹：已经停在 [target] 上、还带着到站速度 [velocity]，交给 Q 弹吸附弹簧冲过去一点再收回来。
     * 冲过的那点要是越过了第一本 / 最后一本，由两头的橡皮筋接住（和吸附弹簧冲过头一样）。
     */
    private suspend fun ScrollScope.settle(
        target: Int,
        velocity: Float,
        pageSize: Float,
        onRemainingDistanceUpdated: (Float) -> Unit,
    ) {
        if (abs(velocity) < 1f) return
        val start = (state.pagePosition() - target) * pageSize
        var previous = start
        animate(start, 0f, velocity, pagerBouncySnap(0.5f)) { value, _ ->
            scrollBy(value - previous)
            previous = value
            onRemainingDistanceUpdated(-value)
        }
    }

    /**
     * 点按进度轨道：从当前位置连续滑到 [target] 那一本。起步就是满速、越滑越慢，时长随距离缓缓增长（近的 0.3 秒多一点，
     * 一百本也只要约 0.9 秒），到站留一点速度交给 Q 弹吸附弹簧冲过去一点再收回；落在整本上。
     */
    suspend fun ScrollScope.glideTo(target: Int) {
        val pageSize = (state.layoutInfo.pageSize + state.layoutInfo.pageSpacing).toFloat()
        val last = state.pageCount - 1
        if (pageSize <= 0f || last < 0) return
        val goal = target.coerceIn(0, last)
        val distance = (goal - state.pagePosition()) * pageSize
        if (abs(distance) < 0.5f) return
        val pages = abs(distance) / pageSize
        val seconds = (SEEK_BASE_SECONDS + SEEK_LOG_SECONDS * kotlin.math.ln(1f + pages)).coerceAtMost(SEEK_MAX_SECONDS)
        // x(s) = D·(1 − (1 − s)^p) 的起步速度 = D·p / T
        val speed = abs(distance) * GLIDE_POWER / seconds
        val arrival = min(speed * SEEK_ARRIVAL_SHARE, pageSize * GLIDE_ARRIVAL_MAX_PAGES)
        val landing = glide(distance, sign(distance) * speed, distance, arrival) { }
        settle(goal, landing, pageSize) { }
        val residue = (goal - state.pagePosition()) * pageSize
        if (abs(residue) >= 0.5f) scrollBy(residue)
    }

    /** 算不上甩：按位置就近吸附到 [target]，Q 弹弹簧带着手指速度收过去。 */
    private suspend fun ScrollScope.snap(
        target: Int,
        velocity: Float,
        pageSize: Float,
        onRemainingDistanceUpdated: (Float) -> Unit,
    ) {
        val distance = (target - state.pagePosition()) * pageSize
        if (abs(distance) < 0.5f && abs(velocity) < 1f) return
        var previous = 0f
        animate(0f, distance, velocity, pagerBouncySnap(0.5f)) { value, _ ->
            scrollBy(value - previous)
            previous = value
            onRemainingDistanceUpdated(distance - value)
        }
    }
}

/**
 * 滑行距离相对系统惯性（样条衰减）的倍数，随松手速度（dp/s）变化：轻滑、中等力度只走得比系统惯性近得多
 * （配合 [shelfGlideTarget] 的「一本」区间，这一大段力度都只翻一本），用力甩才放开到 [GLIDE_REACH]，滑得远、能一路到头。
 * 两段之间平滑过渡，总滑行距离随速度单调增加。
 * 曾经不分轻重一律按 1.25 倍：书架上一本要拖过约半个封面宽，系统惯性按像素算本来就滑得远，轻轻一滑就过去两三本；
 * 只收短轻滑那一端时，又只剩很窄的一段力度是「一本」：再轻一点翻不过去，稍用点力就过去两本。
 */
internal fun shelfGlideReach(speedDp: Float): Float {
    val t = ((speedDp - GLIDE_LIGHT_SPEED) / (GLIDE_STRONG_SPEED - GLIDE_LIGHT_SPEED)).coerceIn(0f, 1f)
    return GLIDE_LIGHT_REACH + (GLIDE_REACH - GLIDE_LIGHT_REACH) * t * t * (3f - 2f * t)
}

/**
 * 甩动该停在哪一本。只要算得上甩（松手速度过了 [GLIDE_MIN_VELOCITY]），至少往甩的方向翻一本；
 * 自然滑行 [travelPages] 本（带符号）不到 [GLIDE_ONE_BOOK_TRAVEL] 时就只翻这一本——不管松手前手指已经拖过了多少，
 * 轻滑、中等力度都稳稳落在下一本上。滑得更远才按滑行终点就近取整；终点到了或越过第一本 / 最后一本（[last]）时返回 null：
 * 一路滑到头，交给撞边的处理。
 */
internal fun shelfGlideTarget(position: Float, travelPages: Float, last: Int): Int? {
    val forward = travelPages > 0f
    val next = if (forward) kotlin.math.floor(position).toInt() + 1 else kotlin.math.ceil(position).toInt() - 1
    if (abs(travelPages) < GLIDE_ONE_BOOK_TRAVEL && next in 0..last) return next
    val end = position + travelPages
    if (if (forward) end >= last else end <= 0f) return null
    val nearest = end.roundToInt()
    return (if (forward) maxOf(nearest, next) else minOf(nearest, next)).coerceIn(0, last)
}

/**
 * 甩动的减速曲线：走完 [distance]（px，正数），起步速度等于松手速度 [speed]（px/s，正数），到站时剩下 [arrival]（px/s）。
 * x(s) = a·T·s + (D − a·T)·(1 − (1 − s)^p)，s = t / T，a 为到站速度：前一项是匀速走的那份，后一项是减速的那份。
 * 起步速度 = a + (D − a·T)·p / T。默认 p = 3、T = 3·D / (v + 2a)；T 被夹住时反算 p（不低于 [GLIDE_MIN_POWER]），
 * 再由 p 反推 T，保证起步速度始终等于手指速度。到站速度不超过起步速度的一半、也不超过「一半路程匀速走完」的速度。
 */
internal class ShelfGlideCurve(val distance: Float, speed: Float, arrival: Float = 0f) {
    /** 到站速度（px/s）。 */
    val arrival: Float

    /** 总时长（秒）。 */
    val seconds: Float
    private val power: Float

    init {
        val d = distance.coerceAtLeast(1e-3f)
        val v = speed.coerceAtLeast(1f)
        var a = arrival.coerceIn(0f, v * 0.5f)
        val clamped = (GLIDE_POWER * d / (v + (GLIDE_POWER - 1f) * a)).coerceIn(GLIDE_MIN_SECONDS, GLIDE_MAX_SECONDS)
        a = min(a, 0.5f * d / clamped)
        val p = ((v - a) * clamped / (d - a * clamped)).coerceAtLeast(GLIDE_MIN_POWER)
        this.arrival = a
        power = p
        seconds = p * d / (v + (p - 1f) * a)
    }

    /** 第 [t] 秒走过的距离。 */
    fun offsetAt(t: Float): Float {
        val s = (t / seconds).coerceIn(0f, 1f)
        val cruise = arrival * seconds
        return cruise * s + (distance - cruise) * (1f - (1f - s).pow(power))
    }

    /** 第 [t] 秒的速度（px/s）。 */
    fun velocityAt(t: Float): Float {
        val s = (t / seconds).coerceIn(0f, 1f)
        return arrival + (distance - arrival * seconds) * power / seconds * (1f - s).pow(power - 1f)
    }
}

/** 书架的甩动：增强档按手指速度一路滑行（[ShelfGlideFling]），普通档沿用 Pager 默认吸附、不限本数。 */
@Composable
internal fun rememberShelfFling(state: PagerState): TargetedFlingBehavior {
    if (!MotionMode.enhanced || !ValueAnimator.areAnimatorsEnabled()) {
        return rememberPagerSnapFling(state, maxFlingPages = state.pageCount.coerceAtLeast(1))
    }
    val decay = rememberSplineBasedDecay<Float>()
    val density = LocalDensity.current
    return remember(state, decay, density) {
        ShelfGlideFling(state, decay, with(density) { GLIDE_MIN_VELOCITY.dp.toPx() }, density.density)
    }
}

/**
 * 搜索 / 筛选换了一批书：新出现的书不是一下子冒出来，而是从搁板上「立起来」——自下而上浮现（透明度 + 抬升 + 放大，带一点弹性），
 * 离正中（或离这一行行首）越远越晚一拍，一批书依次落座。书架与藏书阁共用。
 *
 * 只对「列表换批之后新组合出来的书」播放：[changedAt] 是列表换批的时刻（见 `rememberCoverBatchChange`，首次组合为 0），
 * 换批后 [SHELF_ARRIVAL_WINDOW_MILLIS] 内新组合的书才播；换批前就在、位置没变的书不重播，之后因滚动才组合的书直接显示。
 * [rank] 是这本书在这一批里的先后（0 = 最先）。「普通」档不播。
 */
@Composable
internal fun Modifier.shelfBatchArrival(changedAt: Long, rank: Int): Modifier {
    val enhanced = MotionMode.enhanced
    val arrives = enhanced && changedAt != 0L && SystemClock.uptimeMillis() - changedAt < SHELF_ARRIVAL_WINDOW_MILLIS
    val arrival = remember { Animatable(if (arrives) 0f else 1f) }
    LaunchedEffect(arrival) {
        if (arrival.value < 1f) {
            delay(rank.coerceIn(0, SHELF_ARRIVAL_MAX_RANK) * SHELF_ARRIVAL_STAGGER_MILLIS)
            arrival.animateTo(1f, SHELF_ARRIVAL)
        }
    }
    return if (!enhanced) this else graphicsLayer {
        val a = arrival.value
        if (a != 1f) {
            alpha = a.coerceIn(0f, 1f)
            val s = 0.86f + 0.14f * a
            scaleX = s
            scaleY = s
            translationY = (1f - a) * SHELF_ARRIVAL_RISE_DP * density
            // 以底边为轴放大：书是立在搁板上的，从板面上长起来
            transformOrigin = TransformOrigin(0.5f, 1f)
        }
    }
}

/** 一批书从换批起这么久之内新组合的才播到达动效。 */
internal const val SHELF_ARRIVAL_WINDOW_MILLIS = 600L
internal const val SHELF_ARRIVAL_MAX_RANK = 5
internal const val SHELF_ARRIVAL_STAGGER_MILLIS = 38L
internal const val SHELF_ARRIVAL_RISE_DP = 20f
internal val SHELF_ARRIVAL = MotionSprings.response<Float>(0.46f, 0.74f, 0.001f)

/**
 * 抽到正中的那一盒换高清封面：高清图解出来后叠在网格档那张上面淡入，不是一帧换掉（换图的那一下会闪、清晰度突变）；
 * [startOpaque]（下面没有网格档封面可叠）时直接不透明。[key] 变化（换了一张图）重新淡入。
 */
@Composable
internal fun Modifier.shelfHeroCoverFade(key: Any, startOpaque: Boolean): Modifier {
    val fade = remember(key) { Animatable(if (startOpaque) 1f else 0f) }
    LaunchedEffect(key) { fade.animateTo(1f, tween(HERO_COVER_FADE_MILLIS)) }
    return graphicsLayer { alpha = fade.value }
}

internal const val HERO_COVER_FADE_MILLIS = 140

/** 点按进度轨道要用的连续滑行（增强档）；普通档为 null，直接用 Pager 的翻页补间。 */
@Composable
internal fun rememberShelfGlide(state: PagerState): ShelfGlideFling? {
    if (!MotionMode.enhanced || !ValueAnimator.areAnimatorsEnabled()) return null
    val decay = rememberSplineBasedDecay<Float>()
    val density = LocalDensity.current
    return remember(state, decay, density) {
        ShelfGlideFling(state, decay, with(density) { GLIDE_MIN_VELOCITY.dp.toPx() }, density.density)
    }
}

/**
 * 书架两头的橡皮筋：翻到第一本 / 最后一本还往外拉时，整排书带着阻力跟出去一点（越拉越拉不动），松手后 Q 弹回原位；
 * 甩到头、或吸附弹簧冲过头被边界挡住的那一段，也化成同样的「冲出去一点再弹回来」，而不是硬生生停住。
 * 位移只写在图层里（不重组、不重新布局）。
 *
 * 记账必须对称：越界的那段按**原始距离**（手指 / 惯性实际多走的像素）累计在 [overshoot] 里，画面位移由它按阻力曲线
 * 换算；往回走时先按原始距离一比一还回去，剩下的才交给书架翻页。曾经按「乘过阻力的位移」累计、收回时却按原始距离
 * 抵消——收回到一半位移就归零了，剩下那截被当成真实滚动交给书架，书架停在两页之间，过一会儿自己滑到第二本 /
 * 倒数第二本（真机录屏复现：甩到第一本 → 弹回 → 自己翻到 02）。
 */
@Stable
internal class ShelfRubberBand(private val maxPull: Float, private val scope: CoroutineScope) : OverscrollEffect {
    /** 越界累计的原始距离（px，带符号）。 */
    private var overshoot by mutableFloatStateOf(0f)

    /** 越界正在自己弹回（撞头后的弹回被新的手指打断，或往里甩的那一刻）：这期间往里的位移直接交给书架，不再先「还」越界量。 */
    private var recoveryJob: Job? = null

    /**
     * 撞头后弹回的一段越界量是「虚」的（原始距离按阻力曲线换算，撞得越狠越大，可达两本多），不是手指拉出来的。
     * 弹回被新的手指打断时若把它冻在那儿，下一次往里的拖动与甩动就要先「还」完这一大段，书架一动不动、
     * 甩动的前几帧被吃掉、最后停在差几百像素的位置再猛地补上一截——快速来回甩书架时表现为反应迟钝、停得不对、跳一下。
     * 所以被打断或往里甩时，越界让它自己用一条很快的弹簧弹回，位移照常交给书架。
     */
    private fun startRecovery() {
        if (overshoot == 0f) return
        recoveryJob?.cancel()
        val start = pull()
        if (start == 0f) {
            overshoot = 0f
            return
        }
        recoveryJob = scope.launch {
            animate(
                initialValue = start,
                targetValue = 0f,
                animationSpec = MotionSprings.response(RUBBER_RECOVER_RESPONSE, 1f, 0.5f),
            ) { value, _ ->
                overshoot = if (sign(value) == sign(start)) unpull(value) else 0f
            }
            overshoot = 0f
        }
    }

    private fun stopRecovery() {
        recoveryJob?.cancel()
        recoveryJob = null
    }

    /** 画面上整排书的位移：原始距离越大越拉不动，渐近 [maxPull]。 */
    private fun pull(): Float {
        val d = abs(overshoot)
        if (d == 0f) return 0f
        return (1f - 1f / (d * RUBBER_COEFFICIENT / maxPull + 1f)) * maxPull * sign(overshoot)
    }

    override val isInProgress: Boolean
        get() = overshoot != 0f

    override fun applyToScroll(
        delta: Offset,
        source: NestedScrollSource,
        performScroll: (Offset) -> Offset,
    ): Offset {
        val dx = delta.x
        if (recoveryJob?.isActive == true && dx != 0f) {
            // 弹回途中：往里的位移直接交给书架（越界自己在弹回）；又往外拉就停下弹回，由手指接着拉
            if (sign(dx) != sign(overshoot)) return performScroll(delta)
            stopRecovery()
        }
        // 往回走：先把越界的那段按原始距离还回去，剩下的再交给书架
        if (overshoot != 0f && dx != 0f && sign(dx) != sign(overshoot)) {
            val back = if (abs(dx) >= abs(overshoot)) -overshoot else dx
            overshoot += back
            val rest = performScroll(Offset(dx - back, delta.y))
            return Offset(back + rest.x, rest.y)
        }
        val consumed = performScroll(delta)
        val left = dx - consumed.x
        if (abs(left) < 0.5f) return consumed
        overshoot += left
        return Offset(dx, consumed.y)
    }

    override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity) {
        // 注意 performFling 返回的是「被书架用掉的」速度，剩下的 = 总速度 − 用掉的。曾经把返回值当成剩余速度：
        // 每次甩动停稳后都会再拿整个甩动速度推一次橡皮筋，书架在中间也会猛冲出去一截再弹回，像跳页、像抽搐。
        // 拉出去时松手、且没有朝书架里甩：书架本身就停在第一本 / 最后一本上，先让它不带速度地吸附，再带着手指的速度弹回。
        // 拉出去后又朝书架里甩：照常把速度交给书架——甩动的头几帧会先把拉出去的那段收回来（见 applyToScroll），
        // 再接着翻，最后的吸附按书架实际位置算，这一甩不会被吞掉，也不会停在两页之间。
        val outward = overshoot != 0f &&
            (abs(velocity.x) < RUBBER_MIN_VELOCITY || sign(velocity.x) == sign(overshoot))
        // 往里甩：越界让它自己弹回，书架一开始就往里走（不再用甩动的头几帧去「还」越界量）
        if (overshoot != 0f && !outward) startRecovery()
        val left = if (outward) {
            performFling(Velocity.Zero)
            velocity
        } else {
            velocity - performFling(velocity)
        }
        recoveryJob?.join()
        val start = pull()
        if (start == 0f && abs(left.x) < RUBBER_MIN_VELOCITY) return
        // 一路滑到头撞上的（之前没拉出去）：余速多带一些、弹簧软一点，像撞上书立被轻轻推回来；
        // 冲出去的最远距离按临界阻尼弹簧的峰值（v / (e·ω)）封顶，再猛也不会拉满卡住
        val impact = !outward && start == 0f
        val initialVelocity = if (impact) {
            val omega = 2f * PI_F / (RUBBER_IMPACT_RESPONSE * MotionSprings.SPEED)
            val cap = maxPull * RUBBER_IMPACT_MAX_FRACTION * kotlin.math.E.toFloat() * omega
            (left.x * RUBBER_IMPACT_SHARE).coerceIn(-cap, cap)
        } else {
            left.x * RUBBER_VELOCITY_SHARE
        }
        // 弹回在「画面位移」上做：越界原始距离可能很大（甩到头时惯性全压进来），直接对它做弹簧，画面会拉满卡一阵
        // 再猛地弹回；这里从当前看到的位移起弹，每帧再换算回原始距离（甩动已结束，没有书架的滚动需要它还回去）。
        // 弹回不越过原位（临界阻尼）：越过去就成了「往另一头拉出去」，被下一次手指打断时会留下一段方向相反的越界量，
        // 整排书歪在一边、后面的拖动先被它吃掉——快速连续甩动时偶发的「跳页 / 没停正」就是它。
        try {
            animate(
                initialValue = start,
                targetValue = 0f,
                initialVelocity = initialVelocity,
                animationSpec = if (impact) {
                    MotionSprings.response(RUBBER_IMPACT_RESPONSE, 1f, 0.5f)
                } else {
                    MotionTokens.releaseCalm(0.5f)
                },
            ) { value, _ ->
                overshoot = if (start == 0f || sign(value) == sign(start)) unpull(value) else 0f
            }
        } finally {
            // 正常结束时精确归零；被新的手指打断时让剩下的越界自己弹回（见 [startRecovery]），不冻在那儿
            if (abs(pull()) < 0.5f) overshoot = 0f else startRecovery()
        }
    }

    /** [pull] 的反算：画面位移 [display] 对应的原始越界距离。 */
    private fun unpull(display: Float): Float {
        val fraction = (abs(display) / maxPull).coerceAtMost(RUBBER_MAX_FRACTION)
        if (fraction == 0f) return 0f
        return (1f / (1f - fraction) - 1f) * maxPull / RUBBER_COEFFICIENT * sign(display)
    }

    override val node: DelegatableNode = object : Modifier.Node(), LayoutModifierNode {
        override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
            val placeable = measurable.measure(constraints)
            return layout(placeable.width, placeable.height) {
                placeable.placeWithLayer(0, 0) { translationX = pull() }
            }
        }
    }
}

/**
 * 书架上手指一直按着，就一直算「手指引起的」：触觉门面只认最近 1.5 秒内的触摸，而全局宿主只在按下的那一刻记一次，
 * 按住进度轨道（或在书架上慢慢拖）超过 1.5 秒后，越过每一本的轻点都会被当成「不是手指引起的」而丢掉。
 * 这里在按住期间的每个指针事件上续一次（只观察、不消费）。
 */
internal fun Modifier.shelfTouchIntent(
    onTouchDown: () -> Unit = {},
    /** 书架上有没有手指按着变了（任一指针按下 / 全部抬起或被取消）。 */
    onTouchingChanged: (touching: Boolean) -> Unit = {},
): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        var touching = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.any { it.changedToDown() }) onTouchDown()
            val pressed = event.changes.any { it.pressed }
            if (pressed) MotionIntent.noteTouch()
            if (pressed != touching) {
                touching = pressed
                onTouchingChanged(pressed)
            }
        }
    }
}

/** 书架的越界效果：增强档是两头的橡皮筋，普通档保持系统默认。 */
@Composable
internal fun rememberShelfOverscroll(): OverscrollEffect? {
    if (!MotionMode.enhanced) return rememberOverscrollEffect()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    return remember(density, scope) { ShelfRubberBand(with(density) { RUBBER_MAX_PULL.dp.toPx() }, scope) }
}

/**
 * 精细拖动：手指从按下处往上移得越远，拖动越慢（1、1/2、1/4、1/10），一百多本的书架上也能停准。
 * 返回速度倍率。
 */
internal fun shelfScrubSpeed(upDistancePx: Float, density: Float): Float {
    val dp = upDistancePx / density
    return when {
        dp < SCRUB_SLOW_1 -> 1f
        dp < SCRUB_SLOW_2 -> 0.5f
        dp < SCRUB_SLOW_3 -> 0.25f
        else -> 0.1f
    }
}

/**
 * 进度轨道的浓度（[TRACK_IDLE_PRESENCE]..1）：书架静止时淡到似有似无；一滑动、一拖动就浮现，
 * 停下后再等一会儿才慢慢淡回去（连着翻几下时不会一闪一闪）。「普通」档恒为 1。
 */
@Composable
internal fun rememberTrackPresence(active: Boolean): State<Float> {
    // 「普通」档不做浮现动画：轨道始终是完整浓度
    if (!MotionMode.enhanced) return remember { mutableFloatStateOf(1f) }
    var awake by remember { mutableStateOf(false) }
    LaunchedEffect(active) {
        if (active) {
            awake = true
        } else {
            delay(TRACK_REST_DELAY_MILLIS)
            awake = false
        }
    }
    return androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (awake) 1f else TRACK_IDLE_PRESENCE,
        animationSpec = if (awake) MotionTokens.fadeIn(0.001f) else MotionTokens.value(0.001f),
        label = "shelfTrackPresence",
    )
}

/** 旋钮的不透明度：跟着轨道浓度走，但下限高得多（它是当前那一盒的封面，静止时也要认得出来）。 */
internal fun trackKnobAlpha(presence: Float): Float {
    val awake = ((presence - TRACK_IDLE_PRESENCE) / (1f - TRACK_IDLE_PRESENCE)).coerceIn(0f, 1f)
    return KNOB_IDLE_ALPHA + (1f - KNOB_IDLE_ALPHA) * awake
}

/**
 * 进度轨道旋钮被按住时的放大量（0 = 松开，1 = 按住）：按下 Q 弹地鼓起，松手轻弹回落。「普通」档不放大。
 */
@Composable
internal fun rememberTrackKnobLift(pressed: Boolean): State<Float> =
    androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed && MotionMode.enhanced) 1f else 0f,
        animationSpec = if (pressed) {
            MotionSprings.response(0.34f, 0.46f, 0.001f)
        } else {
            MotionSprings.response(0.42f, 0.42f, 0.001f)
        },
        label = "shelfKnobLift",
    )

/**
 * 打字机：ADV 对话框的台词一个字一个字地出来（约 35ms 一字，整句最长 0.9 秒）；换一句从头再打。
 * 「普通」档直接显示整句。返回当前应显示的前缀长度，只在字数变化时触发重组。
 */
@Composable
internal fun rememberTypewriterLength(text: String): Int {
    if (!MotionMode.enhanced) return text.length
    val shown = remember(text) { Animatable(0f) }
    LaunchedEffect(text) {
        val millis = (text.length * TYPE_MILLIS_PER_CHAR).coerceAtMost(TYPE_MAX_MILLIS)
        shown.animateTo(text.length.toFloat(), tween(millis, easing = LinearEasing))
    }
    val length by remember(shown) { derivedStateOf { shown.value.toInt() } }
    return length.coerceIn(0, text.length)
}
