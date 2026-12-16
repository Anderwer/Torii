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

/** 搁板前沿以下（前沿厚度 + 板下软影）占用的高度（dp）。 */
internal const val SHELF_BOARD_EDGE = 4f
internal const val SHELF_BELOW_BOARD = SHELF_BOARD_EDGE + 16f

/** 底部控制条两端橡皮筋视觉拉出位移（渐近阻力曲线，严格有界于 ±[maxPullPx] 内）。 */
internal fun shelfScrubberRubberPull(rawOffsetPx: Float, maxPullPx: Float): Float {
    val d = abs(rawOffsetPx)
    if (d == 0f || maxPullPx <= 0f) return 0f
    return (1f - 1f / (d * SCRUBBER_RUBBER_COEFF / maxPullPx + 1f)) * maxPullPx * sign(rawOffsetPx)
}

/** 进度轨道两端留白内，[position]（本）对应的横坐标（线性夹断，不越出 [inset, width - inset]）。 */
internal fun shelfRulerX(position: Float, count: Int, width: Float, inset: Float): Float {
    if (count <= 1) return width / 2f
    return inset + (width - 2f * inset) * (position / (count - 1)).coerceIn(0f, 1f)
}

/**
 * 进度轨道视觉横坐标：区间 [0, count - 1] 内与 [shelfRulerX] 一致，两端点靠低阻尼飞行过冲或边缘拉扯时
 * 叠加橡皮筋柔性缓震与 [rubberPx]，并严格限制在 `[inset - maxOverpullPx, width - inset + maxOverpullPx]` 内。
 */
internal fun shelfRulerVisualX(
    position: Float,
    count: Int,
    width: Float,
    inset: Float,
    rubberPx: Float = 0f,
    maxOverpullPx: Float = 0f,
): Float {
    if (count <= 1) return width / 2f
    val left = inset
    val right = width - inset
    val maxPull = maxOverpullPx.coerceAtLeast(0f)
    val rawX = left + (right - left) * (position / (count - 1))
    val baseX = when {
        rawX < left -> left + shelfScrubberRubberPull(rawX - left, maxPull)
        rawX > right -> right + shelfScrubberRubberPull(rawX - right, maxPull)
        else -> rawX
    }
    return (baseX + rubberPx).coerceIn(left - maxPull, right + maxPull)
}

/** 旋钮的缩放：只有按住时整体鼓起一点（正圆放大，不拉伸、不压扁），松手回到 1。 */
internal fun shelfKnobScale(lift: Float, liftScale: Float): Float =
    (1f + liftScale * lift).coerceIn(0.9f, 1.5f)

/** 进度轨道上横坐标 [x] 对应的连续位置（本）。 */
internal fun shelfRulerPosition(x: Float, count: Int, width: Float, inset: Float): Float {
    if (count <= 1) return 0f
    val usable = (width - 2f * inset).coerceAtLeast(1f)
    return ((x - inset) / usable).coerceIn(0f, 1f) * (count - 1)
}

/**
 * 进度轨道修饰符：基于 `drawWithCache` 缓存两端渐隐遮罩画刷与复用路径/点位数组，
 * 滑动期间每帧零 `Path` / `Brush` / `Stroke` 分配。
 */
internal fun Modifier.shelfTrack(
    count: Int,
    insetProvider: (Float) -> Float,
    ink: Color,
    presenceProvider: () -> Float,
    positionProvider: () -> Float,
    knobGapProvider: () -> Float,
    knobXProvider: (position: Float, width: Float, inset: Float) -> Float,
    lineScaleProvider: () -> Float,
    agitationProvider: () -> Float,
): Modifier = drawWithCache {
    if (count <= 1 || size.width <= 0f || size.height <= 0f) {
        return@drawWithCache onDrawBehind { }
    }
    val width = size.width
    val y = size.height / 2f
    val inset = insetProvider(width)
    val lineStart = inset - TRACK_OVERHANG * density
    val lineEnd = (width - inset) + TRACK_OVERHANG * density
    val fade = TRACK_END_FADE * density
    val span = (lineEnd - lineStart).coerceAtLeast(1f)
    val stop = (fade / span).coerceIn(0f, 0.5f)
    val passedMaskBrush = Brush.horizontalGradient(
        0f to Color.Transparent,
        stop to ink.copy(alpha = ink.alpha * TRACK_PASSED_ALPHA),
        1f - stop to ink.copy(alpha = ink.alpha * TRACK_PASSED_ALPHA),
        1f to Color.Transparent,
        startX = lineStart,
        endX = lineEnd,
    )
    val restMaskBrush = Brush.horizontalGradient(
        0f to Color.Transparent,
        stop to ink.copy(alpha = ink.alpha * TRACK_REST_ALPHA),
        1f - stop to ink.copy(alpha = ink.alpha * TRACK_REST_ALPHA),
        1f to Color.Transparent,
        startX = lineStart,
        endX = lineEnd,
    )

    val usableWidth = (width - 2f * inset).coerceAtLeast(1f)
    val spacing = usableWidth / (count - 1)
    val minSpacing = TRACK_MIN_DOT_SPACING * density
    val drawDots = spacing >= minSpacing
    val step = if (drawDots) 1 else if (spacing * 10f >= minSpacing) 10 else TRACK_MAJOR_EVERY
    val markStart = if (drawDots) 0 else step
    val markCount = if (drawDots) count else ((count - 1) / step).coerceAtLeast(0)
    val markXs = FloatArray(markCount)
    val markFades = FloatArray(markCount)
    val markHalfHeights = if (drawDots) FloatArray(0) else FloatArray(markCount)
    for (idx in 0 until markCount) {
        val i = markStart + idx * step
        val dx = inset + usableWidth * (i.toFloat() / (count - 1)).coerceIn(0f, 1f)
        markXs[idx] = dx
        markFades[idx] = (min(dx - lineStart, lineEnd - dx) / fade).coerceIn(0f, 1f)
        if (!drawDots) {
            markHalfHeights[idx] = (if (i % TRACK_MAJOR_EVERY == 0) TRACK_MAJOR_TICK else TRACK_MINOR_TICK) * density
        }
    }

    val path = Path()
    val dotRadius = TRACK_DOT_RADIUS * density
    val tickStroke = TRACK_TICK_WIDTH * density
    val bounceHeight = TRACK_BOUNCE_HEIGHT * density
    val bounceReach = TRACK_BOUNCE_REACH * density
    val bounceStep = TRACK_BOUNCE_STEP * density
    val basePassedMarkAlpha = ink.alpha * TRACK_PASSED_MARK_ALPHA
    val baseRestMarkAlpha = ink.alpha * TRACK_REST_MARK_ALPHA
    val baseLinePx = TRACK_LINE_WIDTH * density

    onDrawBehind {
        val presence = presenceProvider().coerceIn(0f, 1f)
        if (presence <= 0.002f) return@onDrawBehind
        val position = positionProvider()
        val knobGap = knobGapProvider()
        val knobX = knobXProvider(position, width, inset)
        val lineScale = lineScaleProvider().coerceIn(0.85f, 1.5f)
        val agitation = agitationProvider()
        val stroke = baseLinePx * lineScale
        val passedEnd = knobX - knobGap
        val restStart = knobX + knobGap
        val segmentStyle = if (agitation == 0f) null else
            Stroke(width = stroke, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)

        fun bump(x: Float): Float {
            if (agitation == 0f) return 0f
            val d = (x - knobX) / bounceReach
            return -agitation * bounceHeight * kotlin.math.exp(-d * d)
        }

        fun drawSegment(from: Float, to: Float, brush: Brush) {
            if (segmentStyle == null) {
                drawLine(brush, Offset(from, y), Offset(to, y), strokeWidth = stroke, cap = StrokeCap.Round, alpha = presence)
                return
            }
            path.rewind()
            var x = from
            path.moveTo(x, y + bump(x))
            while (x < to) {
                x = min(x + bounceStep, to)
                path.lineTo(x, y + bump(x))
            }
            drawPath(
                path = path,
                brush = brush,
                alpha = presence,
                style = segmentStyle,
            )
        }

        if (passedEnd > lineStart) drawSegment(lineStart, passedEnd, passedMaskBrush)
        if (restStart < lineEnd) drawSegment(restStart, lineEnd, restMaskBrush)

        for (idx in 0 until markCount) {
            val dx = markXs[idx]
            if (abs(dx - knobX) < knobGap) continue
            val i = markStart + idx * step
            val a = (if (i <= position) basePassedMarkAlpha else baseRestMarkAlpha) * presence * markFades[idx]
            if (a <= 0.002f) continue
            val color = ink.copy(alpha = a)
            val cy = y + bump(dx)
            if (drawDots) {
                drawCircle(color, radius = dotRadius, center = Offset(dx, cy))
            } else {
                val half = markHalfHeights[idx]
                drawLine(color, Offset(dx, cy - half), Offset(dx, cy + half), strokeWidth = tickStroke, cap = StrokeCap.Round)
            }
        }
    }
}

/**
 * 进度轨道（似有似无）：一根很细的半透明发丝线，两端渐隐进背景，旋钮两侧断开一小段；翻过的那段略深一点。
 * 书不多时每本一颗小点；多了改成每 10 本一道竖直短刻度、每 50 本一道稍长的（太密时只留长刻度）。
 * 刻度同样两端渐隐，被旋钮盖住的不画。[ink] 是中性墨色（浅色底上压淡的黑、深色底上白），
 * [presence] 是整体浓度：书架静止时很淡，滑动 / 拖动时浮现（见 [rememberTrackPresence]）。
 * 旋钮由页面另画在轨道之上，[knobGap] 是旋钮中心到两侧断口的距离。
 */
internal fun DrawScope.drawShelfTrack(
    position: Float,
    count: Int,
    inset: Float,
    ink: Color,
    presence: Float,
    knobGap: Float,
    knobXOverride: Float? = null,
    lineScale: Float = 1f,
    agitation: Float = 0f,
) {
    if (count <= 1) return
    val y = size.height / 2f
    val left = inset
    val right = size.width - inset
    val knobX = knobXOverride ?: shelfRulerX(position, count, size.width, inset)
    val lineStart = left - TRACK_OVERHANG * density
    val lineEnd = right + TRACK_OVERHANG * density
    val fade = TRACK_END_FADE * density
    fun tint(alpha: Float) = ink.copy(alpha = ink.alpha * alpha * presence)
    // 两端渐隐：按到线头的距离算浓度（线和刻度用同一条曲线，接得上）
    fun endFade(x: Float) = (min(x - lineStart, lineEnd - x) / fade).coerceIn(0f, 1f)
    val stop = (fade / (lineEnd - lineStart)).coerceIn(0f, 0.5f)
    fun lineBrush(color: Color) = Brush.horizontalGradient(
        0f to color.copy(alpha = 0f),
        stop to color,
        1f - stop to color,
        1f to color.copy(alpha = 0f),
        startX = lineStart,
        endX = lineEnd,
    )
    val stroke = TRACK_LINE_WIDTH * lineScale.coerceIn(0.85f, 1.5f) * density
    val passedEnd = knobX - knobGap
    val restStart = knobX + knobGap
    // Q 弹：旋钮一动，它附近的线与刻度跟着弹起一个缓缓扩散的小丘（高度随 [agitation] 弹簧摆动，松手后还会反向晃一两下）；
    // 旋钮自己也随同一个量上下浮一点（见 ShelfTrackKnob），所以线头始终接在旋钮上
    val bounceHeight = TRACK_BOUNCE_HEIGHT * density
    val bounceReach = TRACK_BOUNCE_REACH * density
    fun bump(x: Float): Float {
        if (agitation == 0f) return 0f
        val d = (x - knobX) / bounceReach
        return -agitation * bounceHeight * kotlin.math.exp(-d * d)
    }
    fun strokeLine(from: Float, to: Float, brush: Brush) {
        if (agitation == 0f) {
            drawLine(brush, Offset(from, y), Offset(to, y), strokeWidth = stroke, cap = StrokeCap.Round)
            return
        }
        val path = Path()
        val step = TRACK_BOUNCE_STEP * density
        var x = from
        path.moveTo(x, y + bump(x))
        while (x < to) {
            x = min(x + step, to)
            path.lineTo(x, y + bump(x))
        }
        drawPath(
            path,
            brush,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round),
        )
    }
    if (passedEnd > lineStart) strokeLine(lineStart, passedEnd, lineBrush(tint(TRACK_PASSED_ALPHA)))
    if (restStart < lineEnd) strokeLine(restStart, lineEnd, lineBrush(tint(TRACK_REST_ALPHA)))
    val passedMark = tint(TRACK_PASSED_MARK_ALPHA)
    val restMark = tint(TRACK_REST_MARK_ALPHA)
    // 第 [i] 本处刻度的颜色；被旋钮盖住时返回 null（不画）
    fun markColor(i: Int, x: Float): Color? {
        if (abs(x - knobX) < knobGap) return null
        val base = if (i <= position) passedMark else restMark
        return base.copy(alpha = base.alpha * endFade(x))
    }
    val spacing = (right - left) / (count - 1)
    val minSpacing = TRACK_MIN_DOT_SPACING * density
    if (spacing >= minSpacing) {
        // 书不多：每本一颗小点
        val dot = TRACK_DOT_RADIUS * density
        for (i in 0 until count) {
            val dx = shelfRulerX(i.toFloat(), count, size.width, inset)
            val color = markColor(i, dx) ?: continue
            drawCircle(color, radius = dot, center = Offset(dx, y + bump(dx)))
        }
        return
    }
    // 书很多：每本一颗点挤成一条线，改成每 10 本一道竖直短刻度、每 50 本一道稍长的（太密时只留长刻度）
    val step = if (spacing * 10f >= minSpacing) 10 else TRACK_MAJOR_EVERY
    var i = step
    while (i < count) {
        val dx = shelfRulerX(i.toFloat(), count, size.width, inset)
        val color = markColor(i, dx)
        if (color != null) {
            val half = (if (i % TRACK_MAJOR_EVERY == 0) TRACK_MAJOR_TICK else TRACK_MINOR_TICK) * density
            val lifted = y + bump(dx)
            drawLine(
                color,
                Offset(dx, lifted - half),
                Offset(dx, lifted + half),
                strokeWidth = TRACK_TICK_WIDTH * density,
                cap = StrokeCap.Round,
            )
        }
        i += step
    }
}

/**
 * 点按进度轨道跳转：书架从当前位置**连续**滑到目标那一本（一条减速曲线，到站带一下 Q 弹，见 [ShelfGlideFling.glideTo]），
 * 近处利落、远处也一口气滑到，不再「先瞬间跳到目标前几本、再播最后一小段」；旋钮始终跟着书架的位置走（[position]），
 * 所以旋钮与书架同步滑过，不另飞一遍。[active] 期间翻页触觉静音（这一下只在点按时震一次），信息行直接锁向目标（[targetPage]），
 * 途中掠过的中间页不闪。连点时后一次接管前一次，从当前所在处接着滑；手指一碰书架或轨道就中止。
 * 「普通」档书架直接用默认的翻页补间。
 */
@Stable
internal class ShelfKnobSeek {
    private var generation = 0
    private var job: Job? = null
    var active by mutableStateOf(false)
        private set
    var targetPage by mutableStateOf<Int?>(null)
        private set

    /** 旋钮现在该画在哪一本：就是书架的连续位置 [pager]。 */
    fun position(pager: Float): Float = pager

    /** 立刻中止当前点按跳转（例如用户直接上手拖动进度轨道或书架），交回实时跟随。 */
    fun cancel() {
        generation++
        job?.cancel()
        job = null
        active = false
        targetPage = null
    }

    suspend fun seek(state: PagerState, fling: ShelfGlideFling?, target: Int) {
        val last = state.pageCount - 1
        if (last < 0) return
        val clamped = target.coerceIn(0, last)
        val gen = ++generation
        val previous = job
        job = currentCoroutineContext()[Job]
        targetPage = clamped
        previous?.cancel()
        active = true
        try {
            if (fling != null && MotionMode.enhanced) {
                state.scroll(MutatePriority.UserInput) { with(fling) { glideTo(clamped) } }
            } else {
                state.animateScrollToPage(clamped)
            }
        } finally {
            if (gen == generation) {
                job = null
                active = false
                targetPage = null
            }
        }
    }
}

internal enum class ShelfInfoUpdateMode {
    Seek,
    Dragging,
    /** 惯性滑行 / Q 弹回位途中：手已经松开，书还在动，信息行照样跟着当前正中的那一本走。 */
    Gliding,
    Settled,
}

internal data class ShelfInfoResolution(
    val page: Int,
    val mode: ShelfInfoUpdateMode,
)

/**
 * 信息行（ADV）的候选页：点轨道预览目标页；其余时候（手指拖动、惯性滑行、Q 弹、停稳）都跟着当前正中的那一本走，
 * 不再等到停稳才换——书在眼前翻过去、下面的卡片却停在旧的一本上，是「不跟手」。换页的节奏由 [ShelfInfoPage.follow] 限速。
 */
internal fun resolveShelfInfoPage(
    currentPage: Int,
    seekTarget: Int?,
    pageCount: Int,
    isScrollInProgress: Boolean,
    isDragged: Boolean,
): ShelfInfoResolution? {
    val last = (pageCount - 1).coerceAtLeast(0)
    return when {
        seekTarget != null -> ShelfInfoResolution(seekTarget.coerceIn(0, last), ShelfInfoUpdateMode.Seek)
        isDragged -> ShelfInfoResolution(currentPage.coerceIn(0, last), ShelfInfoUpdateMode.Dragging)
        isScrollInProgress -> ShelfInfoResolution(currentPage.coerceIn(0, last), ShelfInfoUpdateMode.Gliding)
        else -> ShelfInfoResolution(currentPage.coerceIn(0, last), ShelfInfoUpdateMode.Settled)
    }
}

/** 两次换页的最短间隔：快速翻过很多本时信息行最多每秒换十来次，显式跳转（点轨道）不受限。 */
internal const val INFO_MIN_UPDATE_INTERVAL_MILLIS = 80L

/** 信息行里书名 / 台词的模糊替换：比通用的更短，书翻得快时不拖在上一本上。 */
internal const val SHELF_INFO_SWAP_IN_MILLIS = 140
internal const val SHELF_INFO_SWAP_OUT_MILLIS = 90

/**
 * 信息行当前显示哪一页：跟着候选页走，但两次换页至少隔 [INFO_MIN_UPDATE_INTERVAL_MILLIS]，显式跳转（点轨道）立即预览。
 * 等待时长按「距上一次换页还差多久」算（不是每次候选页变化都重新等一整段），所以候选页每几十毫秒就变一次
 * （快速滑行）时，到点照样换到最新的一本，不会因为一直在变而永远换不了。
 */
internal class ShelfInfoPage(initialPage: Int) {
    var shown by mutableIntStateOf(initialPage)
        private set

    suspend fun follow(
        nowMillis: () -> Long = SystemClock::uptimeMillis,
        candidate: () -> ShelfInfoResolution?,
    ) {
        var lastUpdateAt: Long? = null
        snapshotFlow(candidate).collectLatest { next ->
            if (next == null || next.page == shown) return@collectLatest
            if (next.mode != ShelfInfoUpdateMode.Seek) {
                val remaining = lastUpdateAt?.let { INFO_MIN_UPDATE_INTERVAL_MILLIS - (nowMillis() - it) } ?: 0L
                if (remaining > 0L) delay(remaining)
            }
            if (candidate() != next) return@collectLatest
            shown = next.page
            lastUpdateAt = nowMillis()
        }
    }
}

@Composable
internal fun rememberShelfInfoPage(pagerState: PagerState, knobSeek: ShelfKnobSeek, scrubbing: State<Boolean>): Int {
    val info = remember(pagerState) { ShelfInfoPage(pagerState.currentPage) }
    val dragged = pagerState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged, knobSeek) {
        snapshotFlow { dragged.value }.collect { if (it && knobSeek.active) knobSeek.cancel() }
    }
    LaunchedEffect(pagerState, knobSeek, dragged, scrubbing) {
        info.follow {
            resolveShelfInfoPage(
                currentPage = pagerState.currentPage,
                seekTarget = knobSeek.targetPage,
                pageCount = pagerState.pageCount,
                isScrollInProgress = pagerState.isScrollInProgress,
                isDragged = dragged.value || scrubbing.value,
            )
        }
    }
    val last = (pagerState.pageCount - 1).coerceAtLeast(0)
    return (knobSeek.targetPage ?: info.shown).coerceIn(0, last)
}

@Composable
internal fun rememberShelfKnobSeek(): ShelfKnobSeek = remember { ShelfKnobSeek() }

/** 进度轨道拖动松手后，书架吸附至最近整数页（增强档沿用 Q 弹吸附弹簧）。 */
internal suspend fun PagerState.settleScrub(page: Int) {
    if (MotionMode.enhanced) animateScrollToPage(page, animationSpec = pagerBouncySnap(0.5f))
    else animateScrollToPage(page)
}

/**
 * 底部滚动控制条的 Q 弹控制器：
 * - 拖动轨道或点按轨道跳转时，轨道上的线与刻度在旋钮附近弹起一个小丘，高度由一根欠阻尼弹簧
 *   （[railBounce]）驱动：越快越高，停下后还会反向晃一两下再落定；旋钮自己随同一个量上下浮一点，线头始终接在旋钮上；
 * - 两端橡皮筋拉出与松手 Q 弹回位；
 * - 拖动气泡随水平速度柔和微倾。
 * 旋钮本身不再形变（始终是正圆，按住时只整体鼓起一点）。普通档零额外弹簧，零重组
 * （所有动画仅驱动各自 [Animatable]，在布局 / 图层 / 绘制阶段直接读取）。
 */
@Stable
internal class ShelfScrubberMotion(private val scope: CoroutineScope) {
    private val railBounceState = mutableFloatStateOf(0f)
    private val rubberState = mutableFloatStateOf(0f)
    private val bubbleTiltState = mutableFloatStateOf(0f)

    private val railWakeSignal = Channel<Unit>(Channel.CONFLATED)
    private var lastRailMoveNanos = 0L
    private var railTarget = 0f
    private var railAnimating = false

    private var rubberJob: Job? = null
    private var tiltJob: Job? = null
    private var dragIdleJob: Job? = null

    /** 轨道的弹起量：0 为静止，正数向上弹、越过 0 就是反向晃。 */
    val railBounce: Float get() = if (MotionMode.enhanced) railBounceState.floatValue else 0f
    val rubberPx: Float get() = if (MotionMode.enhanced) rubberState.floatValue else 0f
    val bubbleTiltDegrees: Float get() = if (MotionMode.enhanced) bubbleTiltState.floatValue else 0f

    /**
     * 单协程驱动旋钮移动引起的轨道 Q 弹（零每帧协程取消与重建，闲置时零功耗挂起）：
     * 与旧 `Animatable(RAIL_SPRING)` + `delay(70ms)` 回零行为数值同源。
     */
    suspend fun animateRail(pagerState: PagerState, knobSeek: ShelfKnobSeek, count: Int) {
        try {
            if (!MotionMode.enhanced || !ValueAnimator.areAnimatorsEnabled()) return
            runRailSpring(pagerState, knobSeek, count)
        } finally {
            railBounceState.floatValue = 0f
            railAnimating = false
            railWakeSignal.tryReceive()
        }
    }

    private suspend fun runRailSpring(pagerState: PagerState, knobSeek: ShelfKnobSeek, count: Int) {
        val spec = FloatSpringSpec(dampingRatio = 0.34f, stiffness = 380f)
        coroutineScope {
            launch {
                var lastPos: Float? = null
                var lastSampleNanos = 0L
                // 只在轨道点按跳转时采样 Pager；拖动轨道的位移由手势直接提交。
                snapshotFlow {
                    if (knobSeek.active) knobSeek.position(pagerState.pagePosition()) else null
                }.collect { position ->
                    val now = System.nanoTime()
                    val previous = lastPos
                    if (position != null && previous != null) {
                        onRailMove(position - previous, count, (now - lastSampleNanos) / 1e9f, RAIL_MAX_BOUNCE)
                    }
                    lastPos = position
                    lastSampleNanos = now
                }
            }

            while (true) {
                railWakeSignal.receive()
                var animVal = railBounceState.floatValue
                var animVel = 0f
                var segTarget = railTarget
                var segInitVal = animVal
                var segInitVel = animVel
                var segStartNanos = withFrameNanos { it }
                var segDurationNanos = if (segTarget == 0f) spec.getDurationNanos(segInitVal, 0f, segInitVel) else Long.MAX_VALUE
                var resting = false
                while (true) {
                    val frameNanos = withFrameNanos { it }
                    val wallNow = System.nanoTime()
                    val idleNanos = wallNow - lastRailMoveNanos
                    val wantTarget = if (idleNanos >= RAIL_REST_MILLIS * 1_000_000L) {
                        resting = true
                        0f
                    } else {
                        resting = false
                        railTarget
                    }
                    val playNanos = (frameNanos - segStartNanos).coerceAtLeast(0L)
                    animVal = spec.getValueFromNanos(playNanos, segInitVal, segTarget, segInitVel)
                    animVel = spec.getVelocityFromNanos(playNanos, segInitVal, segTarget, segInitVel)
                    val needRetarget = (wantTarget == 0f && segTarget != 0f) || abs(wantTarget - segTarget) > 0.15f
                    if (needRetarget) {
                        segInitVal = animVal
                        segInitVel = animVel
                        segTarget = wantTarget
                        segStartNanos = frameNanos
                        segDurationNanos = if (wantTarget == 0f) spec.getDurationNanos(segInitVal, 0f, segInitVel) else Long.MAX_VALUE
                    } else if (resting && segTarget == 0f && playNanos >= segDurationNanos) {
                        railBounceState.floatValue = 0f
                        railAnimating = false
                        break
                    }
                    railBounceState.floatValue = animVal
                }
            }
        }
    }

    fun onRailDrag(pageDelta: Float, count: Int, dtSeconds: Float) {
        onRailMove(pageDelta, count, dtSeconds, RAIL_DRAG_MAX_BOUNCE)
    }

    private fun onRailMove(pageDelta: Float, count: Int, dtSeconds: Float, maxBounce: Float) {
        if (pageDelta == 0f || count <= 1 || !ValueAnimator.areAnimatorsEnabled()) return
        val speed = abs(pageDelta) / (count - 1) / dtSeconds.coerceIn(0.004f, 0.12f)
        railTarget = (speed / RAIL_FULL_SPEED).coerceIn(0f, 1f) * maxBounce
        lastRailMoveNanos = System.nanoTime()
        if (!railAnimating) {
            railAnimating = true
            railWakeSignal.trySend(Unit)
        }
    }

    fun onDragStart() {
        if (!MotionMode.enhanced) return
        dragIdleJob?.cancel()
        if (rubberState.floatValue != 0f) {
            rubberJob?.cancel()
            val start = rubberState.floatValue
            rubberJob = scope.launch {
                animate(start, 0f, animationSpec = MotionSprings.response(0.30f, 0.72f, 0.1f)) { value, _ ->
                    rubberState.floatValue = value
                }
                rubberState.floatValue = 0f
            }
        }
    }

    fun onDragMotion(dxPx: Float, dtSeconds: Float, density: Float) {
        if (!MotionMode.enhanced) return
        val dt = dtSeconds.coerceIn(0.004f, 0.08f)
        val velocity = dxPx / dt
        val speedDp = (velocity / density.coerceAtLeast(0.1f)) / SCRUBBER_TILT_FULL_SPEED
        val targetTilt = speedDp.coerceIn(-1f, 1f) * SCRUBBER_BUBBLE_MAX_TILT
        tiltJob?.cancel()
        bubbleTiltState.floatValue += (targetTilt - bubbleTiltState.floatValue) * 0.35f
        dragIdleJob?.cancel()
        dragIdleJob = scope.launch {
            delay(SCRUBBER_DRAG_IDLE_MILLIS)
            tiltJob?.cancel()
            val start = bubbleTiltState.floatValue
            tiltJob = scope.launch {
                animate(start, 0f, animationSpec = MotionSprings.response(0.38f, 0.46f, 0.05f)) { value, _ ->
                    bubbleTiltState.floatValue = value
                }
                bubbleTiltState.floatValue = 0f
            }
        }
    }

    fun onEdgeOverpull(rawOverPx: Float, maxPullPx: Float) {
        if (!MotionMode.enhanced) return
        if (abs(rawOverPx) > 0.5f && maxPullPx > 0f) {
            rubberJob?.cancel()
            rubberState.floatValue = shelfScrubberRubberPull(rawOverPx, maxPullPx)
        } else if (rubberState.floatValue != 0f) {
            rubberJob?.cancel()
            val start = rubberState.floatValue
            rubberJob = scope.launch {
                animate(start, 0f, animationSpec = MotionSprings.response(0.38f, 0.46f, 0.1f)) { value, _ ->
                    rubberState.floatValue = value
                }
                rubberState.floatValue = 0f
            }
        }
    }

    fun onDragEnd() {
        if (!MotionMode.enhanced) return
        dragIdleJob?.cancel()
        tiltJob?.cancel()
        val startTilt = bubbleTiltState.floatValue
        if (abs(startTilt) > 0.01f) {
            tiltJob = scope.launch {
                animate(startTilt, 0f, animationSpec = MotionSprings.response(0.42f, 0.46f, 0.05f)) { value, _ ->
                    bubbleTiltState.floatValue = value
                }
                bubbleTiltState.floatValue = 0f
            }
        } else {
            bubbleTiltState.floatValue = 0f
        }
        val startRubber = rubberState.floatValue
        if (startRubber != 0f) {
            rubberJob?.cancel()
            rubberJob = scope.launch {
                animate(startRubber, 0f, animationSpec = MotionSprings.response(0.42f, 0.42f, 0.1f)) { value, _ ->
                    rubberState.floatValue = value
                }
                rubberState.floatValue = 0f
            }
        }
    }

    /** 点按轨道：把拉出去的橡皮筋先收回来（轨道的弹起跟着旋钮的移动走，不另起）。 */
    fun onTapSeek() {
        if (!MotionMode.enhanced) return
        dragIdleJob?.cancel()
        val startRubber = rubberState.floatValue
        if (startRubber != 0f) {
            rubberJob?.cancel()
            rubberJob = scope.launch {
                animate(startRubber, 0f, animationSpec = MotionSprings.response(0.36f, 0.48f, 0.1f)) { value, _ ->
                    rubberState.floatValue = value
                }
                rubberState.floatValue = 0f
            }
        }
    }
}

/** 延迟卸载拖动气泡（与退场动效对齐），平时不订阅书架滚动。 */
@Composable
internal fun rememberShelfScrubberBubbleActive(scrubbing: Boolean): State<Boolean> {
    val active = remember { mutableStateOf(scrubbing) }
    LaunchedEffect(scrubbing) {
        if (scrubbing) {
            active.value = true
        } else {
            delay(SCRUBBER_BUBBLE_UNMOUNT_MS)
            active.value = false
        }
    }
    return active
}

internal const val SCRUBBER_BUBBLE_UNMOUNT_MS = 320L

@Composable
internal fun rememberShelfScrubberMotion(): ShelfScrubberMotion {
    val scope = rememberCoroutineScope()
    return remember(scope) { ShelfScrubberMotion(scope) }
}

/**
 * 书架的甩动惯性（增强档）：按松手速度算出自然滑行能走多远，就近落到某一本上，再用一条「起步正好是手指速度、
 * 越滑越慢」的减速曲线一口气滑过去——不限本数，甩得越猛滑得越远。到站时还留着一点速度，交给 Q 弹吸附弹簧
 * （[pagerBouncySnap]）从停位冲过去一点再收回来：落定时也有一下 Q 弹，冲过的量随甩动力度变化、有上限，
 * 交接时速度连续、不会先停住再被拽一下。
 * 曾经用 Pager 默认的吸附甩动并限 6 本：猛甩时惯性在第 6 本被硬掐掉；惯性停在两本之间时还要先停住、
 * 再被弹簧拽到下一本，手感一顿一顿的。
 *
 * 滑行终点越过第一本 / 最后一本时照原来的惯性滑过去，撞到头的那一刻把剩下的速度交给两头的橡皮筋
 * （[ShelfRubberBand]），整排书冲出去一点再弹回来。松手速度太小（算不上甩）时按位置就近吸附，沿用 Q 弹吸附弹簧。
 *
 * 曲线 x(s) = D·(1 − (1 − s)^p)，s = t / T：起步速度 = D·p / T。默认 p = 3、T = 3·D / v（与系统列表惯性的时长接近）；
 * T 被夹住时改 p（p = v·T / D），起步速度始终等于手指速度。
 */
