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

internal fun Modifier.noHitWhile(disabled: Boolean): Modifier = if (!disabled) this else layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(0, 0) { placeable.place(0, 0) }
}

/**
 * 「书脊 | 封面」两种陈列方式之间的切换里**书柜本体**（搁板 / 立柱 / 铭牌 / 板下书名）的交接。书不在这里：
 * 每一本书由逐本变形的卡片接管（见 [ShelfCatalogMotion.switchLayout]），卡片与书柜本体共用 [progress] 这一个时钟——
 * 旧书柜的「底」（搁板 / 立柱 / 铭牌）与新书柜交叠着慢慢换（一边淡去一边浮现，底色不断档；以前旧的先整块没了、新的再整块冒出来，
 * 中间露出光秃秃的页面底色，像背景闪了一下），跟着书走的板下书名则在变形一开始就淡去（见 [shelfCatalogLeavingText]）。
 *
 * [leavingMode] 非空期间新旧两面叠着、旧面不接触摸；变形结束（或根本没有变形：「普通」档、藏书阁还没入场完）就只剩新的一面。
 * 单一形态时没有任何额外开销。
 */
@Composable
internal fun ShelfCatalogModeSwitcher(
    mode: ShelfCatalogLayoutMode,
    revision: Int,
    /** 变形途中正在退场的旧形态；不在变形中为 null（直接换：只留新的一面）。 */
    leavingMode: ShelfCatalogLayoutMode?,
    progress: () -> Float,
    blockTouches: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable (ShelfCatalogLayoutMode) -> Unit,
) {
    val leaving = leavingMode?.takeIf { it != mode }
    Box(modifier) {
        listOfNotNull(leaving, mode).forEach { wallMode ->
            val isLeaving = wallMode == leaving
            key(if (isLeaving) revision - 1 else revision) {
                Box(
                    Modifier
                        // noHitWhile 必须在 fillMaxSize 之前：它把布局大小报成 0，放在铺满约束的里面，
                        // 约束会把 0 抬回满尺寸、内容反被居中偏移半个屏幕（旧书柜整个错位到右下角）
                        .noHitWhile(isLeaving)
                        .fillMaxSize()
                        .graphicsLayer {
                            // 搁板 / 立柱 / 铭牌是书柜的「底」：与新书柜交叠着慢慢换（交叠处两边都在，底色不断档），
                            // 不是旧的先整块没了、新的再整块冒出来——中间露出一整片光秃秃的页面底色，看起来像背景闪了一下
                            alpha = when {
                                isLeaving -> 1f - smoothStep01((progress() - MODE_BODY_OUT_START) / MODE_BODY_OUT_SPAN)
                                leaving != null -> smoothStep01((progress() - MODE_BODY_FADE_IN_START) / MODE_BODY_FADE_IN_SPAN)
                                else -> 1f
                            }
                        }
                        .then(
                            if (!isLeaving && blockTouches) {
                                // 变形途中不接触摸：卡片的终点是按当时书柜位置算好的
                                Modifier.pointerInput(Unit) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                                        }
                                    }
                                }
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    CompositionLocalProvider(LocalShelfCatalogLeavingWall provides isLeaving) { content(wallMode) }
                }
            }
        }
    }
}

/** 旧书柜的底从进度 [MODE_BODY_OUT_START] 起、用 [MODE_BODY_OUT_SPAN] 淡去；新书柜的底从 [MODE_BODY_FADE_IN_START] 起、用 [MODE_BODY_FADE_IN_SPAN] 浮现（两段交叠）。 */
internal const val MODE_BODY_OUT_START = 0.2f
internal const val MODE_BODY_OUT_SPAN = 0.5f
internal const val MODE_BODY_FADE_IN_START = 0.1f
internal const val MODE_BODY_FADE_IN_SPAN = 0.5f

/** 旧书柜里「跟着书走」的字（封面陈列板下的书名）淡去的进度长度。 */
internal const val MODE_TEXT_FADE_OUT = 0.26f

/** 当前这面书柜是不是正在退场的旧面（切换陈列的变形途中）。 */
internal val LocalShelfCatalogLeavingWall = androidx.compose.runtime.compositionLocalOf { false }

/** 退场中的旧书柜里跟着书走的字（板下书名）：变形一开始就快速淡去；不在退场中不改任何东西。 */
@Composable
internal fun Modifier.shelfCatalogLeavingText(motion: ShelfCatalogMotion): Modifier {
    if (!LocalShelfCatalogLeavingWall.current) return this
    return graphicsLayer { alpha = (1f - motion.morphProgress.value / MODE_TEXT_FADE_OUT).coerceIn(0f, 1f) }
}

/**
 * 旧组合读到的变形进度：[seenKey] 是这份组合（或这张卡片）所属的那一轮变形，[currentKey] 是当前最新一轮。
 * 两者不同说明新一轮已经开始、进度已被归零，而这份组合还没被重组掉——它仍按上一轮「已放完」(1) 画，而不是跳回上一轮的起点。
 */
internal fun shelfCatalogMorphProgressSeen(seenKey: Int, currentKey: Int, progress: Float): Float =
    if (seenKey != currentKey) 1f else progress

/** 书脊 ↔ 封面变形里的一本书：旧陈列里的屏幕矩形、新陈列里的屏幕矩形（摆好后补上；新陈列里看不见的 [vanish] 淡出）与错峰延迟。 */
@Stable
internal class ShelfCatalogMorphFlight(
    /** 所属的那一轮变形（[ShelfCatalogMotion] 的 morphGeneration）：新一轮开始后，上一轮的卡片只会在「还没被重组掉」的那一帧里出现。 */
    val generation: Int,
    val game: ScanGame,
    val spineIndex: Int,
    val fromRect: Rect,
    val fromMode: ShelfCatalogLayoutMode,
    val toMode: ShelfCatalogLayoutMode,
    val isCurrent: Boolean,
    val delay: Float,
    /** 旧陈列里没有它的位置（也外推不出来）：不从旧面变过来，在自己的落点上浮现。 */
    val appear: Boolean = false,
    /** 旧陈列里的斜倚角度（书脊立排未满一层的末本向左靠，见 [shelfCatalogEndBookLeanDegrees]）。 */
    val fromLean: Float = 0f,
) {
    /** 新陈列里的斜倚角度；与 [toRect] 一起写入（先写它）。 */
    var toLean: Float = 0f
    var toRect by mutableStateOf<Rect?>(null)
    var vanish by mutableStateOf(false)
    /** 同帧新旧双面共用 `morphPoseOf` 计算结果。 */
    internal var cachedProgress: Float = Float.NaN
    internal var cachedOrigin: Offset = Offset.Unspecified
    internal var cachedTarget: Rect? = null
    internal val cachedPose = ShelfCatalogMorphPose()
}

/**
 * 一种陈列的网格几何（px）：每行的列数、相邻两格的水平基准间距（格宽 + 缝）与相邻两行的垂直间距（一层的高度），
 * 以及「书脊立排」逐层宽度归一化所需参数，供离屏外推与实际书格位置严丝合缝对齐。
 * [grouped] 为真（按引擎分架，章节横梁让行高不规则）时不能按规则外推。
 */
internal class ShelfCatalogGridMetrics(
    val columns: Int,
    val pitchX: Float,
    val pitchY: Float,
    val grouped: Boolean,
    val density: Float = 1f,
    val baseCellWidthPx: Float = 0f,
    val innerWidthPx: Int = 0,
    val maxBookHeightPx: Float = 0f,
    val focusLiftPx: Float = 0f,
    val trailingLeanReservePx: Float = 0f,
)

/**
 * 切换陈列后首屏的滚动位置：让锚点书的中心落在视口里 [anchorY]（距视口顶，px）那么高。
 * 返回（锚点所在的搁板行，带符号的滚动偏移），不是预估的首个可见行。负偏移由 LazyColumn 按前面各行
 * 的实际高度向前测量（含随字体大小变化的章节横梁）；超出列表两端时由列表收回到有效范围。
 */
internal fun shelfCatalogAlignedScroll(
    rows: List<ShelfCatalogRowItem>,
    anchorUri: String?,
    anchorY: Float?,
    cellCenterPx: Float,
    topPaddingPx: Int,
): Pair<Int, Int>? {
    if (anchorUri == null || anchorY == null || !anchorY.isFinite()) return null
    val rowIndex = findShelfCatalogAnchorRow(rows, anchorUri)
    if (rowIndex < 0) return null
    val offset = (topPaddingPx + cellCenterPx - anchorY).roundToInt()
    return rowIndex to if (rowIndex == 0) offset.coerceAtLeast(0) else offset
}

/** 变形卡片此刻的位置与大小（相对覆盖层）和这一本自己的进度 [t]。 */
internal class ShelfCatalogMorphPose(
    var left: Float = 0f,
    var top: Float = 0f,
    var width: Float = 0f,
    var height: Float = 0f,
    var t: Float = 0f,
    /** 此刻的斜倚角度：绕卡片左下角转。 */
    var lean: Float = 0f,
)

/**
 * 变形卡片的一个面：按这一本此刻的位置与大小把面（以它自己的自然大小 [natural] 排版）平移 + 缩放过去；
 * 旧陈列的面（[incoming] = false）随进度淡出、新陈列的面淡入，两面在中段交叠；新陈列里看不见的书（vanish）只淡出。
 */
internal fun Modifier.morphCard(
    motion: ShelfCatalogMotion,
    flight: ShelfCatalogMorphFlight,
    natural: () -> androidx.compose.ui.geometry.Size,
    incoming: Boolean,
): Modifier = this.graphicsLayer {
    val pose = motion.morphPoseOf(flight)
    val size = natural()
    // 支点放在左下角：缩放后左下角落在 (left, top + height)，斜倚也绕这一点转（与真书一致）
    transformOrigin = TransformOrigin(0f, 1f)
    translationX = pose.left
    translationY = pose.top + pose.height - size.height
    scaleX = if (size.width > 0f) pose.width / size.width else 1f
    scaleY = if (size.height > 0f) pose.height / size.height else 1f
    rotationZ = if (abs(pose.lean) >= 0.05f) pose.lean else 0f
    val mix = ((pose.t - MORPH_MIX_START) / MORPH_MIX_SPAN).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
    alpha = when {
        flight.vanish -> if (incoming) 0f else (1f - ((pose.t) / MORPH_VANISH_SPAN).coerceIn(0f, 1f))
        // 旧陈列里没有它的位置：只有新面，在落点上渐渐浮现
        flight.appear -> if (incoming) ((pose.t) / MORPH_VANISH_SPAN).coerceIn(0f, 1f) else 0f
        incoming -> mix
        else -> 1f - mix
    }
}

internal const val MORPH_MIX_START = 0.22f
internal const val MORPH_MIX_SPAN = 0.5f
internal const val MORPH_VANISH_SPAN = 0.45f
