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

/*
 * 游戏页「书架」卡片风格的滚动几何。
 *
 * 每个游戏是一只立在搁板上的盒子：正面是封面，侧面是书脊。离书架中心的偏移 d（单位：本，正 = 在右侧）
 * 决定盒子的宽度与朝向：d = 0 时正面朝外（侧转一点露出左侧书脊），|d| ≥ 1 时只露出书脊和一条封面边。
 * 排布先定「盒子在屏幕上该有多宽」，再反解出朝向，所以相邻两盒在转动途中不会互相穿插。
 * 所有读数都在布局 / 图层 / 绘制块里读取翻页位置，滚动途中不触发重组；停稳时外观只由位置决定，
 * 「普通」动效档下几何本身照常生效（这是排列方式，不是额外动效），只少了甩动侧倾。
 */

/**
 * 一次测量下的书架几何（全部为 px）。
 *
 * @param coverWidth 正面（封面）宽度
 * @param coverHeight 盒子高度
 * @param spineDepth 书脊（盒子厚度）
 * @param gap 相邻书脊之间的缝
 * @param restGap 停稳时居中盒子与两侧书脊之间额外留出的呼吸位
 */
@Immutable
internal class ShelfGeometry(
    val coverWidth: Float,
    val coverHeight: Float,
    val spineDepth: Float,
    val gap: Float,
    restGap: Float,
    /** 书脊朝外时盒子转过的角度（弧度）。游戏很少时转得浅一些，两侧也露出封面。 */
    val maxTurn: Float = SHELF_SPINE_TURN,
    /** 正中那一盒并不完全正对，而是侧转这么多（弧度）露出左侧书脊——一眼看得出是有厚度的盒子。 */
    val heroYaw: Float = HERO_YAW,
) {
    /** 书脊朝外时一只盒子占的可见宽度：书脊 + 一条斜着的封面边。 */
    val spineVisible: Float = visibleWidth(maxTurn)

    /** 远处书脊的排布间距。 */
    val pitch: Float = spineVisible + gap

    /** 停稳时正中那一盒与第一本书脊的中心距：书脊缝 + 呼吸位，与转动过程无关。 */
    private val restDistance: Float = coverWidth / 2f + spineVisible / 2f + gap + restGap

    /** 正中那一盒、远处书脊在屏幕上的真实宽度（含抽出放大 / 两侧缩小，不含每本书的高矮差异——那只会更窄）。 */
    private val heroWidth: Float = visibleWidth(heroYaw) * shelfPoseScale(0f)
    private val spineWidth: Float = spineVisible * shelfPoseScale(1f)

    /**
     * 盒子外缘（远离正中的那条边）离书架中心的距离沿一条直线随书脊行一起移动，[reachSlack] 是正中那一盒停稳时
     * 外缘比这条直线收进去的量；离开正中时按 (1 - u)² 收掉，|d| = 1 处与书脊行同速衔接。
     */
    private val reachSlack: Float = restDistance + spineWidth / 2f - pitch - heroWidth / 2f

    /** 正面 + 书脊的投影宽度写成 R·cos(θ - β)，用来由宽度反解朝向。 */
    private val faceRadius: Float = kotlin.math.hypot(coverWidth, spineDepth)
    private val bevel: Float = kotlin.math.atan2(spineDepth, coverWidth)

    /**
     * 右侧的书转到正中时书脊要从右侧换到左侧：书脊朝外的角度够深时，先转到书脊正对屏幕（封面侧立成一条线）的那一刻换边，
     * 再把封面从书脊右侧转出来，与左侧的书对称、宽度一路只收不胀；转得浅（书少、两侧也露封面）时直接经过正对换边更短。
     */
    private val rightTurnsViaSpine: Boolean = maxTurn > HALF_PI - heroYaw

    /** 转过 [turn] 时盒子在屏幕上的可见宽度（正面投影 + 书脊投影）。 */
    fun visibleWidth(turn: Float): Float = coverWidth * cos(turn) + spineDepth * sin(turn)

    /**
     * 偏移 [offset]（本）的盒子在屏幕上应有的宽度（排布用，含姿态缩放）：从正中那一盒到书脊按 smoothstep 收窄，
     * 两端变化率都为零。左右两侧对称，且 d 与 d - 1 两盒的宽度之和恒等于「正中一盒 + 一本书脊」，
     * 所以翻页途中相邻两盒之间的缝不会被挤没。
     */
    fun boxWidth(offset: Float): Float =
        heroWidth - (heroWidth - spineWidth) * smoothStep01(min(abs(offset), 1f))

    /** 偏移 [offset] 的盒子排布用的半宽：一本以内见 [boxWidth]，再远是书脊。 */
    fun halfWidth(offset: Float): Float =
        if (abs(offset) <= 1f) boxWidth(offset) / 2f else spineWidth / 2f

    /**
     * 盒子实际的朝向（弧度，带方向）：正 = 书脊在左、封面朝右，负 = 书脊在右、封面朝左。
     * 两侧的书封面均朝向画面中心（单点透视向中心收拢）：左侧由 [boxWidth] 反解，正中是 [heroYaw]（露出左侧书脊）、
     * 一本以外是 +[maxTurn]；右侧一本以外是 -[maxTurn]，换边见 [rightTurnsViaSpine]。换边都发生在两种画法
     * 看起来完全一样的那一刻（书脊正对或封面正对），看不到跳变。
     */
    fun yaw(offset: Float): Float {
        val u = min(abs(offset), 1f)
        val direct = directYaw(u)
        if (offset <= 0f) return direct
        if (rightTurnsViaSpine) {
            val progress = ((direct - heroYaw) / (maxTurn - heroYaw).coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
            val angle = heroYaw + (PI_F - maxTurn - heroYaw) * progress
            return if (angle <= HALF_PI) angle else angle - PI_F
        }
        return direct * (1f - 2f * smoothStep01(u / RIGHT_FLIP_RANGE))
    }

    private fun directYaw(u: Float): Float {
        val projected = boxWidth(u) / shelfPoseScale(u)
        val c = (projected / faceRadius.coerceAtLeast(1e-4f)).coerceIn(cos(maxTurn - bevel), cos(heroYaw - bevel))
        return (bevel + kotlin.math.acos(c)).coerceIn(heroYaw, maxTurn)
    }

    /** 偏移 [offset]（本）的盒子中心离书架中心的水平距离。 */
    fun centerX(offset: Float): Float {
        val distance = abs(offset)
        val x = if (distance <= 1f) {
            val inward = 1f - distance
            restDistance + spineWidth / 2f - pitch * inward - reachSlack * inward * inward - boxWidth(distance) / 2f
        } else {
            restDistance + (distance - 1f) * pitch
        }
        return if (offset < 0f) -x else x
    }

    /** 拖过一页的距离按正中到相邻盒的实际中心距（含呼吸位），且不小于远处书脊的间距。 */
    val dragPitch: Float get() = maxOf(pitch, centerX(1f))
}

internal val PI_F = kotlin.math.PI.toFloat()
internal val HALF_PI = PI_F / 2f

/**
 * 整排书的水平平移（px）：一排书（含两端书立）放得进 [viewport] 时整排居中；放不下时，翻到两端就让第一本 / 最后一本
 * 贴着边，而不是把当前那盒硬放在正中、另一侧空出半屏。各情形在交界处取值相同，滚动时连续变化。
 *
 * @param endPad 第一本 / 最后一本外侧留给书立和边距的宽度
 */
internal fun ShelfGeometry.rowShift(
    position: Float,
    count: Int,
    viewport: Float,
    endPad: Float,
    anchor: Float = 0f,
    visibleStart: Float = -viewport / 2f,
    visibleEnd: Float = viewport / 2f,
): Float {
    if (count <= 0 || viewport <= 0f || visibleEnd <= visibleStart) return 0f
    val first = -position
    val last = count - 1 - position
    val left = centerX(first) - halfWidth(first) - endPad
    val right = centerX(last) + halfWidth(last) + endPad
    if (right - left <= visibleEnd - visibleStart) return (visibleStart + visibleEnd) / 2f - (left + right) / 2f
    // 放不下：当前那盒停在 [anchor]（斜轨上偏左的「近处」），两端不留空。
    // 可见范围按斜轨透视反算（近处的书被放大、往外挪，按投影前的屏幕宽度贴边会把第一本推出画面）
    return when {
        left + anchor > visibleStart -> visibleStart - left
        right + anchor < visibleEnd -> visibleEnd - right
        else -> anchor
    }
}

/**
 * 斜轨：整排书立在一条斜着伸进画面深处的搁板上——左前方近、右后方远。
 * 把排布用的水平位置 X（相对书架中心，px）按真实透视投影：越往右越远，盒子越小、脚下的搁板线越高、彼此越挤；
 * 翻过去的书往左前方滑出画面。投影只改绘制与布局位置，书本身的转角 / 抽出姿态照旧。
 *
 * @param viewport 书架宽度
 * @param eyeHeight 视线高出搁板线多少（搁板线朝地平线收拢的幅度）
 */
@Immutable
internal class ShelfRail(viewport: Float, private val eyeHeight: Float) {
    private val cos = cos(RAIL_YAW)
    private val sin = sin(RAIL_YAW)
    private val safeViewport = viewport.coerceAtLeast(0f)
    private val camera = safeViewport * RAIL_CAMERA

    /** 斜轨已放平时恒为 true，可跳过全量 `shelfRailPose` / `shelfRailFog` 渲染层而保持 100% 等价。 */
    val isFlat: Boolean = abs(sin) < 1e-6f

    /** 位置 [x] 处的透视缩放（近大远小），夹在合理范围内，免得近处的书大到出画。 */
    fun scale(x: Float): Float {
        if (camera <= 0f) return 1f
        val denom = (camera + x * sin).coerceAtLeast(1f)
        return (camera / denom).coerceIn(RAIL_MIN_SCALE, RAIL_MAX_SCALE)
    }

    /** 位置 [x] 投影到屏幕上的横坐标（相对书架中心）。 */
    fun screenX(x: Float): Float = x * cos * scale(x)

    /** 位置 [x] 处搁板线相对原搁板线的竖直位移（远处上移、近处下移）。 */
    fun lift(x: Float): Float = eyeHeight * (scale(x) - 1f)

    /** [screenX] 的反算：屏幕上横坐标 [x]（相对书架中心）对应斜轨上的位置（未计缩放上下限）。 */
    fun railX(x: Float): Float {
        if (camera <= 0f) return x
        val denom = (cos * camera - x * sin).coerceAtLeast(1f)
        return x * camera / denom
    }
}

/**
 * 整排书（含两端外侧 [endPad]）停在各本时最宽的宽度（px），用来判断书不多时能不能整排放进屏幕。
 * 只看停稳位置：翻页途中两盒同时半转会短暂多占一点宽度，由 [rowShift] 的贴边平移兜住，不必为此把书转得更侧。
 */
internal fun ShelfGeometry.maxRowWidth(count: Int, endPad: Float): Float {
    if (count <= 0) return 0f
    var widest = 0f
    var position = 0f
    while (position <= count - 1f) {
        val first = -position
        val last = count - 1 - position
        val left = centerX(first) - halfWidth(first)
        val right = centerX(last) + halfWidth(last)
        widest = maxOf(widest, right - left + 2f * endPad)
        position += 1f
    }
    return widest
}

/** 第 [page] 本相对书架中心的偏移（本）：正 = 在右侧。 */
internal fun PagerState.shelfOffset(page: Int): Float = page - pagePosition()

/**
 * 书架上的一格：Pager 按 [slotPitch]（手指拖动的「一本」距离）等距排布，这里把盒子挪到书架几何给出的位置
 * （再加整排平移 [rowShift]），并按离当前位置远近排层级（当前那盒压在最上面）。子项按自己的可见宽度测量。
 *
 * 拖动距离与视觉间距分开：书脊只有几十 dp 宽，若拖过一本书脊就翻一本，轻轻一碰就滑到下一个游戏；
 * 拖动按 [slotPitch]（约半个封面宽）计，翻页需要更明确的手势，书架本身的排布不变。
 */
internal fun Modifier.shelfSlot(
    state: PagerState,
    page: Int,
    geometry: ShelfGeometry,
    slotPitch: Float,
    rowShift: () -> Float,
    rail: ShelfRail,
    viewport: Float = 0f,
): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
        val slotWidth = constraints.maxWidth
        layout(slotWidth, placeable.height) {
            val offset = state.shelfOffset(page)
            val railX = geometry.centerX(offset) + rowShift()
            val screenX = rail.screenX(railX)
            if (viewport > 0f && abs(screenX) > viewport * 0.5f + geometry.coverWidth * 0.85f) {
                return@layout
            }
            val shift = screenX - offset * slotPitch
            val x = (slotWidth - placeable.width) / 2f + shift
            val depth = if (rail.isFlat) {
                (-abs(offset)).coerceIn(-MAX_Z_DEPTH, 0f)
            } else {
                (-railX / geometry.pitch).coerceIn(-MAX_Z_DEPTH, MAX_Z_DEPTH)
            }
            placeable.place(x.roundToInt(), 0, zIndex = depth + HERO_Z * shelfHeroness(offset))
        }
    }

/**
 * 书架单排活跃局部区范围（单位：本，须严格大于 [HERO_RANGE]、[FRONT_CLIP_RANGE] 与 `1f`）。
 * 远离该范围的远处书脊共用夹断后的偏移量，避免每帧触发无效的宽度重测与图层/姿态重录。
 */
internal const val SHELF_ACTIVE_ZONE = 2.0f
internal const val SHELF_ACTIVE_ZONE_CLAMP = 2.5f

/**
 * 斜轨上的透视：整格（盒子、倒影、接触阴影）以搁板线为基准按近大远小缩放，并随搁板线上下移动。
 * 放在 [shelfSlot] 之后、倒影之前；[floorY] 是本格内的搁板线高度。
 */
internal fun Modifier.shelfRailPose(
    state: PagerState,
    page: Int,
    geometry: ShelfGeometry,
    rowShift: () -> Float,
    rail: ShelfRail,
    floorY: Float,
): Modifier = if (rail.isFlat) {
    this
} else {
    graphicsLayer {
        val x = geometry.centerX(state.shelfOffset(page)) + rowShift()
        val scale = rail.scale(x)
        transformOrigin = TransformOrigin(0.5f, (floorY / size.height).coerceIn(0f, 1f))
        scaleX = scale
        scaleY = scale
        translationY = rail.lift(x)
    }
}

/**
 * 每盒游戏自己的「个性」：由 uri 稳定推出。盒子高矮略有不同，约四分之一的书在架上微微歪着（转到正中时扶正），
 * 让一排书像是被人一本本放上去的，而不是复制出来的。
 */
@Immutable
internal class ShelfBookTrait(val sizeScale: Float, val restLeanDegrees: Float)

internal fun shelfBookTrait(uri: String): ShelfBookTrait {
    // 混洗 hashCode：只差末尾几个字符的路径也能得到分散的值
    var h = uri.hashCode()
    h = h xor (h ushr 16)
    h *= 0x45d9f3b
    h = h xor (h ushr 16)
    val size = 1f - SIZE_VARIANCE * ((h and 0xff) / 255f)
    val lean = when ((h ushr 8) and 0x7) {
        0 -> REST_LEAN_DEGREES
        1 -> -REST_LEAN_DEGREES
        else -> 0f
    }
    return ShelfBookTrait(size, lean)
}

/**
 * 盒子在书架上的整体姿态（只做二维变换，命中测试随之一起移动）：
 * 居中的盒子从搁板上微微抬起、扶正；离开中心后落回、略缩小（远一点），并恢复自己的高矮与歪角；
 * 甩动时整排书顺势向后歪一下，停下回正。
 */
internal fun Modifier.shelfBoxPose(
    state: PagerState,
    offsetProvider: () -> Float,
    liftPx: Float,
    velocity: State<Float>,
    trait: ShelfBookTrait,
): Modifier = graphicsLayer {
    val offset = offsetProvider()
    val t = shelfSideness(offset)
    val hero = shelfHeroness(offset)
    transformOrigin = TransformOrigin(0.5f, 1f)
    cameraDistance = POSE_CAMERA_DISTANCE * density
    // 越接近正中越像被从书架上抽出来：抬起、略放大、顶部朝外微倾；离开时原路放回
    val scale = shelfPoseScale(offset) * (1f - (1f - trait.sizeScale) * t)
    scaleX = scale
    scaleY = scale
    translationY = -liftPx * hero
    rotationX = HERO_TILT_DEGREES * hero
    // 甩到头（第一本 / 最后一本）时 Pager 已经停住，速度估计还要衰减一阵：那时不再侧倾，免得书歪着停半秒才回正
    val v = velocity.value
    val lean = if (abs(v) > 0.05f && state.isScrollInProgress &&
        (if (v > 0f) state.canScrollForward else state.canScrollBackward)
    ) {
        (v / SHELF_LEAN_FULL_SPEED).coerceIn(-1f, 1f)
    } else {
        0f
    }
    rotationZ = lean * SHELF_LEAN_DEGREES + trait.restLeanDegrees * t
}

/**
 * 「被选中」程度：正中为 1，离开 [HERO_RANGE] 本后为 0，中间用 smoothstep 缓入缓出——
 * 抽出 / 放回的过程完全跟着手指位置走，不在停稳后另起一段动画。
 */
internal fun shelfHeroness(offset: Float): Float {
    val x = (1f - abs(offset) / HERO_RANGE).coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

/** 离开正中的程度：正中 0，一本以外 1，用 smoothstep 过渡（到书脊行时变化率归零，与书脊行的姿态平滑衔接）。 */
internal fun shelfSideness(offset: Float): Float = smoothStep01(min(abs(offset), 1f))

/**
 * 盒子的姿态缩放（不含每本书的高矮差异）：离开正中略缩小（往后退一点），被抽出时略放大。
 * [ShelfGeometry] 按它算盒子在屏幕上的真实宽度，[shelfBoxPose] 按它画，两边必须是同一个函数。
 */
internal fun shelfPoseScale(offset: Float): Float =
    (1f - SIDE_SHRINK * shelfSideness(offset)) * (1f + HERO_SCALE * shelfHeroness(offset))

/**
 * 盒子的可见宽度：内部按完整封面尺寸测量正面与书脊，对外只报告当前转角下的投影宽度，
 * 让点击区域与看到的盒子一致（不会点到被遮住的邻居）。远离正中超过 1 本时可见宽度恒定，零重复重测。
 */
internal fun Modifier.shelfVisibleWidth(
    geometry: ShelfGeometry,
    visibleWidthPx: () -> Int,
): Modifier = layout { measurable, _ ->
    val width = geometry.coverWidth.roundToInt()
    val height = geometry.coverHeight.roundToInt()
    val placeable = measurable.measure(Constraints.fixed(width, height))
    val visible = visibleWidthPx()
    layout(visible, height) {
        placeable.place(((visible - width) / 2f).roundToInt(), 0)
    }
}

/**
 * 视口内倒影透明度：覆盖视口内所有看得见与部分可见的书，边缘随横向距离自然轻衰减但不消失；
 * 选中（正中）那本始终保持最清楚，完全移出视口外缘后返回 0 跳过离屏层。
 */
internal fun shelfViewportReflectionAlpha(
    centerScreenX: Float,
    minScreenX: Float,
    maxScreenX: Float,
    viewport: Float,
    baseAlpha: Float,
    hero: Float,
    groundAlpha: Float,
): Float {
    if (viewport <= 0f || baseAlpha <= 0f || groundAlpha <= 0f) return 0f
    val margin = viewport * REFLECTION_VIEWPORT_MARGIN_RATIO
    if (maxScreenX < -margin || minScreenX > viewport + margin) return 0f
    val half = viewport * 0.5f
    val distFrac = (abs(centerScreenX - half) / half.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val rawEdgeFade = 1f - REFLECTION_EDGE_ATTENUATION * distFrac * distFrac
    val heroWeight = hero.coerceIn(0f, 1f)
    val edgeFade = rawEdgeFade + (1f - rawEdgeFade) * heroWeight
    val outFade = when {
        centerScreenX < 0f -> (1f + centerScreenX / margin.coerceAtLeast(1f)).coerceIn(0f, 1f)
        centerScreenX > viewport -> (1f - (centerScreenX - viewport) / margin.coerceAtLeast(1f)).coerceIn(0f, 1f)
        else -> 1f
    }
    val liftFade = 1f - REFLECTION_LIFT_FADE * heroWeight
    return (baseAlpha * edgeFade * outFade * liftFade * groundAlpha).coerceIn(0f, 1f)
}

/**
 * 书脊面：宽 [ShelfGeometry.spineDepth]，与正面共用一条棱。盒子在左侧时书脊在左、封面朝向书架中心，在右侧时书脊在右、
 * 封面朝向书架中心；正对时书脊侧立成一条线，直接不画。
 *
 * 只改图层属性（位移 / 转角 / 透明度），书脊内容只录制一次；背光压暗另用 [shelfFaceShade] 覆盖层。
 * 书脊是直角、不裁切：它是这本书的装订边，和封面是一体的，切了角就像两块拼起来的（倒角只在封面开口那一侧）；
 * 书脊内容也恰好铺满自身，用不着裁切。
 */
