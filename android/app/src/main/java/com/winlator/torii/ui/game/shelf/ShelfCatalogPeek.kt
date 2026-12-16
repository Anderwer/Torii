package com.winlator.torii.ui.game.shelf

import com.winlator.torii.ui.game.*
import com.winlator.torii.ui.common.motion.lerpF
import com.winlator.torii.ui.common.motion.smoothStep01
import android.animation.ValueAnimator
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.layout.layout
import androidx.compose.runtime.key
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.winlator.torii.core.engine.EngineType
import com.winlator.torii.core.game.model.GameLibraryConditions
import com.winlator.torii.core.game.model.ScanGame
import com.winlator.torii.ui.common.motion.MotionHaptics
import com.winlator.torii.ui.common.motion.MotionIntent
import com.winlator.torii.ui.common.motion.MotionMode
import com.winlator.torii.ui.common.motion.MotionSprings
import com.winlator.torii.ui.common.motion.MotionTokens
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

// ---------------------------------------------------------------------------------------------
// 书脊模式「翻看」：长按或横向拖动翻开指下书盒，右侧邻书顺滑让位、整排左移不越界
// ---------------------------------------------------------------------------------------------

/** 藏书阁书脊翻看最终侧转角度（与主书架 hero 侧转角 [HERO_YAW_DEGREES] 一致）。 */
internal val SHELF_CATALOG_PEEK_YAW_DEGREES: Float = HERO_YAW_DEGREES

internal const val PEEK_HYSTERESIS_DP = 4f
internal const val PEEK_MIN_LATERAL_RATIO = 0.5f
internal val PEEK_LONG_PRESS_EDGE_PAD = 4.dp
internal const val PEEK_FRONT_FADE_START_DEG = 89.8f
internal const val PEEK_FRONT_FADE_SPAN_DEG = 3.5f

internal enum class ShelfCatalogPeekDirection { UNDECIDED, PEEK, SCROLL }

internal class ShelfCatalogPeekGestureTracker(private val slop: Float) {
    private var travel = Offset.Zero
    var canLongPress = true
        private set

    fun cancelLongPress() {
        canLongPress = false
    }

    fun move(delta: Offset, consumed: Boolean): ShelfCatalogPeekDirection {
        travel += delta
        if (consumed) cancelLongPress()
        if (travel.getDistance() <= slop) return ShelfCatalogPeekDirection.UNDECIDED
        cancelLongPress()
        val horizontal = abs(travel.x)
        val vertical = abs(travel.y)
        return when {
            horizontal >= slop * 0.75f && horizontal >= vertical * PEEK_MIN_LATERAL_RATIO -> ShelfCatalogPeekDirection.PEEK
            vertical >= slop * 2f && horizontal < vertical * PEEK_MIN_LATERAL_RATIO -> ShelfCatalogPeekDirection.SCROLL
            else -> ShelfCatalogPeekDirection.UNDECIDED
        }
    }
}

/** 按书高复用主书架封面宽高比（[SHELF_COVER_ASPECT_RATIO]）换算翻开后的封面宽度。 */
internal fun shelfCatalogPeekCoverWidthPx(bookHeightPx: Float): Float =
    (bookHeightPx * SHELF_COVER_ASPECT_RATIO).coerceAtLeast(1f)

/** 翻看开合进度 `openProgress`（0 = 书脊朝前，1 = 翻开至 [SHELF_CATALOG_PEEK_YAW_DEGREES]）对应的盒面转角（度）。 */
internal fun shelfCatalogPeekYawDegrees(openProgress: Float): Float =
    (90f + (SHELF_CATALOG_PEEK_YAW_DEGREES - 90f) * openProgress.coerceAtLeast(0f)).coerceIn(0f, 90f)

/** 翻看时单本书在当前进度下的总水平投影宽度（书脊投影 + 封面投影）。 */
internal fun shelfCatalogPeekProjectedWidthPx(
    spineWidthPx: Float,
    coverWidthPx: Float,
    openProgress: Float,
): Float {
    val safeSpine = spineWidthPx.coerceAtLeast(0f)
    if (openProgress <= 0f) return safeSpine
    val yawRad = Math.toRadians(shelfCatalogPeekYawDegrees(openProgress).toDouble()).toFloat()
    return (safeSpine * sin(yawRad) + coverWidthPx.coerceAtLeast(0f) * cos(yawRad)).coerceAtLeast(safeSpine)
}

/** 翻看时单本书相对静止书脊宽度多占出的水平空间（供右侧邻书右移）。 */
internal fun shelfCatalogPeekExtraWidthPx(
    spineWidthPx: Float,
    coverWidthPx: Float,
    openProgress: Float,
): Float = (shelfCatalogPeekProjectedWidthPx(spineWidthPx, coverWidthPx, openProgress) - spineWidthPx).coerceAtLeast(0f)

/** 翻看时封面正面随转角渐退的背光压暗透明度。 */
internal fun shelfCatalogPeekFrontShade(openProgress: Float): Float {
    val p = openProgress.coerceIn(0f, 1f)
    if (p <= 0f) return 0f
    return FRONT_SHADE * (shelfCatalogPeekYawDegrees(p) / 90f).coerceIn(0f, 1f)
}

/** 翻看时书脊随侧转away渐增的背光压暗透明度。 */
internal fun shelfCatalogPeekSpineShade(openProgress: Float): Float {
    val p = openProgress.coerceIn(0f, 1f)
    if (p <= 0f) return 0f
    return SPINE_SHADE * (1f - (shelfCatalogPeekYawDegrees(p) / 90f).coerceIn(0f, 1f))
}

internal class ShelfCatalogPeekLayout(
    val bookShiftsPx: FloatArray,
    val rowShiftPx: Float,
)

/**
 * 计算一层书脊翻看时各本书的横向位移与整排左移量：
 * - 右侧邻书整体右移左侧展开书多占出的「投影宽度 − 书脊宽度」；
 * - 整排整体左移，保证展开后的封面右缘不超过柜内右边界 [innerWidthPx]。
 */
internal fun computeShelfCatalogPeekLayout(
    widthsPx: List<Int>,
    gapsPx: List<Int>,
    bookHeightsPx: FloatArray,
    openProgresses: FloatArray,
    innerWidthPx: Int,
): ShelfCatalogPeekLayout {
    val n = widthsPx.size
    if (n == 0) return ShelfCatalogPeekLayout(FloatArray(0), 0f)
    val staticRight = FloatArray(n)
    val fullExtras = FloatArray(n)
    val extras = FloatArray(n)
    val cumExtraBefore = FloatArray(n)
    var cursor = 0f
    var runningExtra = 0f
    for (i in 0 until n) {
        val w = widthsPx[i].toFloat().coerceAtLeast(0f)
        staticRight[i] = cursor + w
        val h = bookHeightsPx.getOrElse(i) { 0f }
        val coverW = shelfCatalogPeekCoverWidthPx(h)
        val full = shelfCatalogPeekExtraWidthPx(w, coverW, 1f)
        val p = openProgresses.getOrElse(i) { 0f }
        val extra = if (p > 0f) shelfCatalogPeekExtraWidthPx(w, coverW, p) else 0f
        fullExtras[i] = full
        extras[i] = extra
        cumExtraBefore[i] = runningExtra
        runningExtra += extra
        cursor += w + if (i < gapsPx.size) gapsPx[i].toFloat().coerceAtLeast(0f) else 0f
    }
    var fSum = 0f
    var weightedOverflow = 0f
    val budget = innerWidthPx.toFloat().coerceAtLeast(0f)
    for (i in 0 until n) {
        val full = fullExtras[i]
        val extra = extras[i]
        if (full <= 0f || extra <= 0f) continue
        val f = (extra / full).coerceIn(0f, 1f)
        val needed = (staticRight[i] + cumExtraBefore[i] + full - budget).coerceAtLeast(0f)
        fSum += f
        weightedOverflow += f * needed
    }
    val rowShiftPx = if (fSum > 0f) -(weightedOverflow / maxOf(1f, fSum)) else 0f
    val shifts = FloatArray(n) { i -> rowShiftPx + cumExtraBefore[i] }
    return ShelfCatalogPeekLayout(bookShiftsPx = shifts, rowShiftPx = rowShiftPx)
}

/**
 * 根据「静止排布」中的书格位置把层内横坐标 [fingerX]（相对首本左缘）映射为翻看的书序号；
 * 已经选中 [currentIndex] 时在相邻书格交界处应用 [hysteresisPx] 滞回，滑出左右两端时停在端点那本。
 */
internal fun resolveShelfCatalogPeekBookIndex(
    fingerX: Float,
    widthsPx: List<Int>,
    gapsPx: List<Int>,
    currentIndex: Int,
    hysteresisPx: Float,
): Int {
    val n = widthsPx.size
    if (n <= 0) return -1
    if (n == 1) return 0
    val lefts = FloatArray(n)
    val rights = FloatArray(n)
    var x = 0f
    for (i in 0 until n) {
        lefts[i] = x
        val w = widthsPx[i].toFloat().coerceAtLeast(0f)
        rights[i] = x + w
        x = rights[i] + if (i < gapsPx.size) gapsPx[i].toFloat().coerceAtLeast(0f) else 0f
    }
    fun boundary(i: Int): Float = 0.5f * (rights[i] + lefts[i + 1])
    fun margin(i: Int): Float {
        val minW = minOf(widthsPx[i].toFloat(), widthsPx[i + 1].toFloat()).coerceAtLeast(0f)
        return hysteresisPx.coerceIn(0f, minW * 0.35f)
    }
    if (currentIndex !in 0 until n) {
        for (i in 0 until n - 1) {
            if (fingerX <= boundary(i)) return i
        }
        return n - 1
    }
    if (fingerX <= lefts[0]) return 0
    if (fingerX >= rights[n - 1]) return n - 1
    var idx = currentIndex
    while (idx < n - 1 && fingerX > boundary(idx) + margin(idx)) {
        idx++
    }
    while (idx > 0 && fingerX < boundary(idx - 1) - margin(idx - 1)) {
        idx--
    }
    return idx
}

/** 长按命中判定：只有按在书排范围（不含未满层右侧大块留白）内才触发长按翻看。 */
internal fun hitShelfCatalogSpineIndex(
    fingerX: Float,
    fingerY: Float,
    widthsPx: List<Int>,
    gapsPx: List<Int>,
    bookHeightsPx: FloatArray,
    bookBottomOffsetsPx: IntArray,
    tierBookBottomPx: Float,
    edgePadPx: Float = 0f,
): Int {
    val n = widthsPx.size
    if (n <= 0 || fingerY < 0f || fingerY > tierBookBottomPx) return -1
    var totalWidth = 0f
    for (i in 0 until n) {
        totalWidth += widthsPx[i].toFloat().coerceAtLeast(0f)
        if (i < n - 1 && i < gapsPx.size) totalWidth += gapsPx[i].toFloat().coerceAtLeast(0f)
    }
    if (fingerX < -edgePadPx || fingerX > totalWidth + edgePadPx) return -1
    val index = resolveShelfCatalogPeekBookIndex(
        fingerX = fingerX,
        widthsPx = widthsPx,
        gapsPx = gapsPx,
        currentIndex = -1,
        hysteresisPx = 0f,
    )
    val bottom = tierBookBottomPx + bookBottomOffsetsPx[index]
    val top = bottom - bookHeightsPx[index].roundToInt()
    return if (fingerY in top..bottom) index else -1
}

@Stable
internal class ShelfCatalogTierPeekState(
    private val scope: CoroutineScope,
    private val motion: ShelfCatalogMotion,
    private val widthsPx: List<Int>,
    private val gapsPx: List<Int>,
    private val bookHeightsPx: FloatArray,
    private val bookBottomOffsetsPx: IntArray,
    private val innerWidthPx: Int,
    private val hysteresisPx: Float,
) {
    val bookCount: Int get() = widthsPx.size

    private val openAnims = mutableStateMapOf<Int, Animatable<Float, AnimationVector1D>>()
    private val animJobs = HashMap<Int, Job>()

    var activeIndex by mutableIntStateOf(-1)
        private set

    var isPeeking by mutableStateOf(false)
        private set

    private var sessionId by mutableIntStateOf(0)

    private val progressScratch = FloatArray(widthsPx.size)
    private val lastProgresses = FloatArray(widthsPx.size) { Float.NaN }
    private var cachedLayout: ShelfCatalogPeekLayout? = null

    fun isSessionActive(session: Int): Boolean = isPeeking && session == sessionId

    fun isBookMounted(col: Int): Boolean = col in openAnims

    fun progressOf(col: Int): Float = openAnims[col]?.value ?: 0f

    fun bookShiftPx(col: Int): Float {
        if (openAnims.isEmpty() || col !in widthsPx.indices) return 0f
        return currentLayout().bookShiftsPx[col]
    }

    fun extraWidthPx(col: Int): Float {
        val progress = progressOf(col)
        if (progress <= 0f) return 0f
        return shelfCatalogPeekExtraWidthPx(widthsPx[col].toFloat(), shelfCatalogPeekCoverWidthPx(bookHeightsPx[col]), progress)
    }

    private fun currentLayout(): ShelfCatalogPeekLayout {
        val n = widthsPx.size
        var dirty = cachedLayout == null
        for (i in 0 until n) {
            val v = openAnims[i]?.value ?: 0f
            progressScratch[i] = v
            if (v != lastProgresses[i]) dirty = true
        }
        if (!dirty) return cachedLayout!!
        for (i in 0 until n) lastProgresses[i] = progressScratch[i]
        return computeShelfCatalogPeekLayout(
            widthsPx = widthsPx,
            gapsPx = gapsPx,
            bookHeightsPx = bookHeightsPx,
            openProgresses = progressScratch,
            innerWidthPx = innerWidthPx,
        ).also { cachedLayout = it }
    }

    fun resolveInitialIndex(fingerX: Float): Int = resolveShelfCatalogPeekBookIndex(
        fingerX = fingerX,
        widthsPx = widthsPx,
        gapsPx = gapsPx,
        currentIndex = -1,
        hysteresisPx = hysteresisPx,
    )

    fun hitSpineIndex(fingerX: Float, fingerY: Float, tierBookBottomPx: Float, edgePadPx: Float): Int =
        hitShelfCatalogSpineIndex(
            fingerX = fingerX,
            fingerY = fingerY,
            widthsPx = widthsPx,
            gapsPx = gapsPx,
            bookHeightsPx = bookHeightsPx,
            bookBottomOffsetsPx = bookBottomOffsetsPx,
            tierBookBottomPx = tierBookBottomPx,
            edgePadPx = edgePadPx,
        )

    fun beginPeek(index: Int): Int {
        if (index !in widthsPx.indices) return -1
        sessionId++
        isPeeking = true
        motion.notifyTierPeekActive(this, true)
        switchTarget(index, haptic = false)
        return sessionId
    }

    fun updateFingerX(fingerX: Float, session: Int) {
        if (!isSessionActive(session)) return
        val next = resolveShelfCatalogPeekBookIndex(
            fingerX = fingerX,
            widthsPx = widthsPx,
            gapsPx = gapsPx,
            currentIndex = activeIndex,
            hysteresisPx = hysteresisPx,
        )
        if (next in widthsPx.indices && next != activeIndex) {
            switchTarget(next, haptic = true)
        }
    }

    fun endPeek(session: Int) {
        if (session != sessionId || !isPeeking) return
        isPeeking = false
        motion.notifyTierPeekActive(this, false)
        activeIndex = -1
        val instant = !motion.enhanced || !ValueAnimator.areAnimatorsEnabled()
        for (idx in openAnims.keys.toList()) {
            animateBookTo(idx, 0f, instant)
        }
    }

    fun resetImmediately() {
        sessionId++
        isPeeking = false
        activeIndex = -1
        motion.notifyTierPeekActive(this, false)
        for (job in animJobs.values) job.cancel()
        animJobs.clear()
        openAnims.clear()
        cachedLayout = null
        for (i in lastProgresses.indices) lastProgresses[i] = Float.NaN
    }

    private fun switchTarget(target: Int, haptic: Boolean) {
        val prev = activeIndex
        if (target == prev) return
        activeIndex = target
        if (haptic) MotionHaptics.perform(MotionHaptics.Kind.Tick)
        val instant = !motion.enhanced || !ValueAnimator.areAnimatorsEnabled()
        if (prev in widthsPx.indices) {
            animateBookTo(prev, 0f, instant)
        }
        for (existing in openAnims.keys.toList()) {
            if (existing != target && existing != prev) {
                animateBookTo(existing, 0f, instant)
            }
        }
        if (target in widthsPx.indices) {
            animateBookTo(target, 1f, instant)
        }
    }

    private fun animateBookTo(index: Int, target: Float, instant: Boolean) {
        animJobs.remove(index)?.cancel()
        val existing = openAnims[index]
        if (target == 0f && existing == null) return
        val anim = existing ?: Animatable(0f).also { openAnims[index] = it }
        if (instant) {
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                anim.snapTo(target)
                if (target == 0f && activeIndex != index) {
                    openAnims.remove(index)
                }
            }
            return
        }
        val spec = if (target > 0.5f) {
            MotionTokens.content(0.0005f)
        } else {
            MotionTokens.contentExit(0.0005f)
        }
        animJobs[index] = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            anim.animateTo(target, spec)
            animJobs.remove(index)
            if (target == 0f && activeIndex != index) {
                openAnims.remove(index)
            }
        }
    }
}

@Composable
internal fun rememberShelfCatalogTierPeekState(
    motion: ShelfCatalogMotion,
    widthsPx: List<Int>,
    gapsPx: List<Int>,
    bookHeightsPx: FloatArray,
    bookBottomOffsetsPx: IntArray,
    innerWidthPx: Int,
): ShelfCatalogTierPeekState {
    val scope = rememberCoroutineScope()
    val hysteresisPx = with(LocalDensity.current) { PEEK_HYSTERESIS_DP.dp.toPx() }
    val state = remember(motion, widthsPx, gapsPx, bookHeightsPx, bookBottomOffsetsPx, innerWidthPx, hysteresisPx) {
        ShelfCatalogTierPeekState(
            scope = scope,
            motion = motion,
            widthsPx = widthsPx,
            gapsPx = gapsPx,
            bookHeightsPx = bookHeightsPx,
            bookBottomOffsetsPx = bookBottomOffsetsPx,
            innerWidthPx = innerWidthPx,
            hysteresisPx = hysteresisPx,
        )
    }
    DisposableEffect(motion, state) {
        motion.registerTierPeek(state)
        onDispose {
            state.resetImmediately()
            motion.unregisterTierPeek(state)
        }
    }
    return state
}

/**
 * 藏书阁竖排书脊层的翻看手势：
 * - 长按某本书脊成立后立即翻开并消费后续所有触摸（不松手竖向滑动也不再滚动列表）；
 * - 整层横拖或有明显横移的斜拖均可翻看；近竖直拖动仍交由 LazyColumn 滚动；
 * - 松手或取消时立刻全部合回且不触发点选。
 */
internal fun Modifier.shelfCatalogVerticalTierPeekGesture(
    peekState: ShelfCatalogTierPeekState,
    canStart: () -> Boolean,
): Modifier = pointerInput(peekState) {
    val edgePadPx = PEEK_LONG_PRESS_EDGE_PAD.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        MotionIntent.noteTouch()
        if (!canStart()) return@awaitEachGesture
        val tracker = ShelfCatalogPeekGestureTracker(viewConfiguration.touchSlop)
        val pressedIndex = peekState.hitSpineIndex(down.position.x, down.position.y, size.height.toFloat(), edgePadPx)
        if (pressedIndex < 0 || down.isConsumed) tracker.cancelLongPress()
        val longPressTimeout = viewConfiguration.longPressTimeoutMillis
        var remaining = longPressTimeout
        var lastPos = down.position
        var lockedByDrag = false
        while (true) {
            val event = if (tracker.canLongPress) {
                withTimeoutOrNull(remaining) { awaitPointerEvent(PointerEventPass.Initial) } ?: break
            } else {
                awaitPointerEvent(PointerEventPass.Initial)
            }
            val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
            if (!change.pressed || event.changes.count { it.pressed } > 1) return@awaitEachGesture
            lastPos = change.position
            when (tracker.move(change.position - change.previousPosition, change.isConsumed)) {
                ShelfCatalogPeekDirection.PEEK -> {
                    change.consume()
                    lockedByDrag = true
                    break
                }
                ShelfCatalogPeekDirection.SCROLL -> return@awaitEachGesture
                ShelfCatalogPeekDirection.UNDECIDED -> Unit
            }
            if (tracker.canLongPress) {
                val finalEvent = awaitPointerEvent(PointerEventPass.Final)
                if (finalEvent.changes.firstOrNull { it.id == down.id }?.isConsumed == true) tracker.cancelLongPress()
                remaining = longPressTimeout - (change.uptimeMillis - down.uptimeMillis)
            }
        }

        if (!canStart()) return@awaitEachGesture
        val initialIndex = if (lockedByDrag) {
            peekState.resolveInitialIndex(lastPos.x)
        } else {
            pressedIndex
        }
        if (initialIndex < 0) return@awaitEachGesture

        MotionIntent.noteTouch()
        if (!lockedByDrag) {
            MotionHaptics.perform(MotionHaptics.Kind.LongPress)
        }
        val session = peekState.beginPeek(initialIndex)
        if (session < 0) return@awaitEachGesture

        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                change.consume()
                if (!change.pressed) break
                if (peekState.isSessionActive(session)) {
                    MotionIntent.noteTouch()
                    peekState.updateFingerX(change.position.x, session)
                }
            }
        } finally {
            peekState.endPeek(session)
        }
    }
}

/** 翻看中单本立脊容器的水平让位、消除斜倚与消除内收抬升（在放置锚点内侧生效，绝不污染 [shelfCatalogSlotPlaced]）。 */
internal fun Modifier.shelfCatalogPeekBookTransform(
    peekState: ShelfCatalogTierPeekState,
    colIndex: Int,
    leanDegrees: Float,
    leanShiftPx: Float,
    recessLiftPx: Float,
): Modifier = graphicsLayer {
    val p = peekState.progressOf(colIndex)
    val pClamped = p.coerceIn(0f, 1f)
    val shiftX = peekState.bookShiftPx(colIndex) - leanShiftPx * pClamped
    if (shiftX != 0f) translationX = shiftX
    if (recessLiftPx != 0f && pClamped > 0f) translationY = recessLiftPx * pClamped
    val currentLean = leanDegrees * (1f - pClamped)
    if (abs(currentLean) >= 0.05f) {
        transformOrigin = TransformOrigin(0f, 1f)
        rotationZ = currentLean
    }
}

/** 翻看中书脊面绕左缘转开时的水平压窄（`sin(yaw)` 仿射投影，保持文字清晰）。 */
internal fun Modifier.shelfCatalogPeekSpineTurn(
    peekState: ShelfCatalogTierPeekState,
    colIndex: Int,
): Modifier = graphicsLayer {
    val p = peekState.progressOf(colIndex)
    if (p <= 0f) return@graphicsLayer
    val sinTurn = sin(Math.toRadians(shelfCatalogPeekYawDegrees(p).toDouble())).toFloat()
    transformOrigin = TransformOrigin(0f, 0.5f)
    scaleX = sinTurn
}

/** 翻看中封面正面绕书脊右缘转出（与书脊同源拼盒 + [SHELF_FACE_CAMERA] 透视）。 */
internal fun Modifier.shelfCatalogPeekFrontTurn(
    peekState: ShelfCatalogTierPeekState,
    colIndex: Int,
    spineWidthPx: Float,
    frontShape: Shape,
): Modifier = graphicsLayer {
    val p = peekState.progressOf(colIndex)
    if (p <= 0.001f) {
        alpha = 0f
        return@graphicsLayer
    }
    val yawDeg = shelfCatalogPeekYawDegrees(p)
    val frontAlpha = ((PEEK_FRONT_FADE_START_DEG - yawDeg) / PEEK_FRONT_FADE_SPAN_DEG).coerceIn(0f, 1f)
    if (frontAlpha <= 0.005f) {
        alpha = 0f
        return@graphicsLayer
    }
    val sinTurn = sin(Math.toRadians(yawDeg.toDouble())).toFloat()
    alpha = frontAlpha
    cameraDistance = SHELF_FACE_CAMERA * density
    shape = frontShape
    clip = true
    transformOrigin = TransformOrigin(0f, 0.5f)
    translationX = spineWidthPx * sinTurn
    rotationY = yawDeg
}
