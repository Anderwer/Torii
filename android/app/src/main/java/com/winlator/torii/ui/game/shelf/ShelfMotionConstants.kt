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

/** 书脊朝外时盒子转过的角度：留一条封面边，看得出是立体的盒子。 */
internal val SHELF_SPINE_TURN = Math.toRadians(86.0).toFloat()

/** 转角小于这个值时书脊几乎侧立成一条线，直接不画。 */
internal const val HIDDEN_SPINE_TURN = 0.02f

/** 水平搁板顶面后缘透视延深参数（与盒高、视口宽及封面宽联动）。 */
internal const val BOARD_EYE_HEIGHT_RATIO = 0.28f
internal const val BOARD_FOCAL_HEIGHT_RATIO = 3.8f
internal const val BOARD_FOCAL_VIEWPORT_RATIO = 1.45f
internal const val SHELF_BACK_DEPTH_RATIO = 1.18f

/** 透视相机距离（× density）：足够远，转动时盒子不夸张变形。 */
internal const val SHELF_FACE_CAMERA = 28f

/** 离开中心后盒子缩小的比例（往后退一点）。 */
internal const val SIDE_SHRINK = 0.1f

/** 被选中的那一盒：影响范围（本）、放大比例、顶部外倾角度（度）、姿态层的透视距离（× density）。 */
internal const val HERO_RANGE = 0.85f
internal const val HERO_SCALE = 0.07f
internal const val HERO_TILT_DEGREES = 5f
internal const val POSE_CAMERA_DISTANCE = 22f

/**
 * 斜轨：偏转角（越大越斜）、透视相机距离（× 书架宽）、视线高出搁板线（× 盒高）、近处 / 远处缩放上下限。
 * 按用户要求不再倾斜：偏转角为 0 时整套投影是恒等的（不缩放、不抬升、不平移），书排成一条水平直线；
 * 投影接口保留，各处照常调用。
 */
internal const val RAIL_YAW = 0f
internal const val RAIL_CAMERA = 1.4f
internal const val RAIL_EYE = 0.9f
internal const val RAIL_MIN_SCALE = 0.62f
internal const val RAIL_MAX_SCALE = 1.12f

/** 抽出来的那一盒在屏幕上最多放大到封面宽度的多少倍（抽出放大；书架放平后没有近处放大），用来选封面解码档位。 */
internal const val SHELF_HERO_MAX_ZOOM = 1f + HERO_SCALE

/** 空气透视：最远处的雾有多浓。 */
internal const val RAIL_FOG = 0.24f

/** 当前那盒的停靠位置（相对书架中心，× 书架宽；负 = 偏左）。书架放平后停在正中。 */
internal const val RAIL_ANCHOR = 0f

/** 正中那一盒侧转露出书脊的角度。 */
internal val HERO_YAW = Math.toRadians(16.0).toFloat()

/** 与 [HERO_YAW] 同值的角度表示（度）。 */
internal val HERO_YAW_DEGREES = Math.toDegrees(HERO_YAW.toDouble()).toFloat()

/** 藏书阁收起时书架上投影 / 倒影的回归：比翻开的书更早、更缓地回来（书落位前它们已经在了，不是落稳后才冒出来）。 */
internal fun shelfCatalogGroundAlpha(recede: Float): Float {
    val t = (recede / 0.78f).coerceIn(0f, 1f)
    return 1f - t * t * (3f - 2f * t)
}

/** 转得浅时右侧的书经过正对换边：在离正中这么多本以内转完（这一段封面几乎正对，宽度变化很小）。 */
internal const val RIGHT_FLIP_RANGE = 0.3f


/** 悬浮投影：模糊半径、向右偏移、向下错开（dp）与浓度倍数。 */
internal const val ELEVATION_BLUR = 16f
internal const val ELEVATION_SHIFT = 10f
internal const val ELEVATION_DROP = 14f
internal const val ELEVATION_STRENGTH = 1.6f

/** 书后柔光：半径（相对宽度）与纵向压扁比例；书脚暗带：半径（相对宽度）与纵向压扁比例。 */
internal const val WALL_GLOW_RADIUS = 0.75f
internal const val WALL_GLOW_SQUASH = 0.62f
internal const val AO_RADIUS = 0.62f
internal const val AO_SQUASH = 0.09f

/** 背板：高度（相对盒子高度）、底部暗角高度（dp）；搁板下软影高度（dp）。 */
internal const val BOARD_UNDER_SHADOW = 16f

/** 两侧盒子正面 / 书脊背光时最多压暗多少。 */
internal const val FRONT_SHADE = 0.42f
internal const val SPINE_SHADE = 0.5f

/** 反光带：正对时的位置、随转动滑过的距离、宽度与倾斜（均为封面宽 / 高的比例）。 */
internal const val GLOSS_REST = 0.18f
internal const val GLOSS_TRAVEL = 0.55f
internal const val GLOSS_WIDTH = 0.32f
internal const val GLOSS_SLANT = 0.55f

/** 甩动侧倾：速度达到这么多本 / 秒时倾斜满格。 */
internal const val SHELF_LEAN_FULL_SPEED = 8f
internal const val SHELF_LEAN_DEGREES = 3.5f

/** 层级只按最近的若干本区分；被抽出来的那一盒额外抬高的层级。 */
internal const val MAX_Z_DEPTH = 50f
internal const val HERO_Z = 200f

/** 正面保持倒角裁切的范围（离当前位置多少本以内）。 */
internal const val FRONT_CLIP_RANGE = 0.75f

/** 视口倒影：视口两端边缘衰减比例、抬起时的衰减比例与视口外平滑退场余量（× 视口宽）。 */
internal const val REFLECTION_EDGE_ATTENUATION = 0.45f
internal const val REFLECTION_LIFT_FADE = 0f
internal const val REFLECTION_VIEWPORT_MARGIN_RATIO = 0.15f

/** 倒影遮罩向离屏层外多盖出的宽度（dp）。 */
internal const val REFLECTION_MASK_BLEED = 2f

/** 接触阴影高度相对倒影高度的比例，宽度相对盒子宽度的比例。 */
internal const val SHADOW_HEIGHT_RATIO = 0.42f
internal const val CONTACT_SPREAD = 1.1f

/** 正中那一盒脚下那汪光：横向半径（× 书架宽）与浓度（× 光晕色本身的透明度）。 */
internal const val POOL_RADIUS = 0.4f
internal const val POOL_STRENGTH = 0.8f

/** 进度轨道上圆点之间的最小间距（dp），更密时改画刻度（点挨得太近会连成一串）。 */
internal const val TRACK_MIN_DOT_SPACING = 16f

/** 进度轨道：线宽、两端伸出旋钮行程外的长度、两端渐隐的长度（dp）。 */
internal const val TRACK_LINE_WIDTH = 2f
internal const val TRACK_OVERHANG = 14f
internal const val TRACK_END_FADE = 30f

/** 进度轨道各部分的浓度（再乘墨色本身的透明度与在场感）：未翻到 / 翻过的线，未翻到 / 翻过的刻度。 */
internal const val TRACK_REST_ALPHA = 0.14f
internal const val TRACK_PASSED_ALPHA = 0.26f
internal const val TRACK_REST_MARK_ALPHA = 0.24f
internal const val TRACK_PASSED_MARK_ALPHA = 0.44f

/** 刻度：小点半径、短 / 长刻度的半长、刻度线宽（dp），以及每多少本一道长刻度。 */
internal const val TRACK_DOT_RADIUS = 1.6f
internal const val TRACK_MINOR_TICK = 3f
internal const val TRACK_MAJOR_TICK = 5f
internal const val TRACK_TICK_WIDTH = 1f
internal const val TRACK_MAJOR_EVERY = 50

/** 书架静止时轨道的浓度、停下后多久开始淡回去；旋钮静止时的不透明度。 */
internal const val TRACK_IDLE_PRESENCE = 0.5f
internal const val TRACK_REST_DELAY_MILLIS = 900L
internal const val KNOB_IDLE_ALPHA = 0.82f

/** 点按轨道跳转：离当前超过这么多本就先瞬间跳近，最后用弹簧滑完的本数；飞行弹簧与果冻 Q 弹参数。 */
internal const val SEEK_BASE_SECONDS = 0.34f
internal const val SEEK_LOG_SECONDS = 0.12f
internal const val SEEK_MAX_SECONDS = 0.95f
internal const val SEEK_ARRIVAL_SHARE = 0.10f
internal const val SCRUBBER_RUBBER_COEFF = 0.55f
internal const val SCRUBBER_MAX_RUBBER_DP = 14f
internal const val SCRUBBER_TILT_FULL_SPEED = 1600f
internal const val SCRUBBER_BUBBLE_MAX_TILT = 6f
internal const val TRACK_BOUNCE_HEIGHT = 1f
internal const val TRACK_BOUNCE_REACH = 58f
internal const val TRACK_BOUNCE_STEP = 5f
internal const val RAIL_FULL_SPEED = 1.1f
internal const val RAIL_MAX_BOUNCE = 6f
internal const val RAIL_DRAG_MAX_BOUNCE = 4f
internal const val SCRUBBER_DRAG_IDLE_MILLIS = 50L

/**
 * 橡皮筋：画面上最多能拉出去多远（dp）；阻力曲线系数（与 iOS 相同的 0.55：原始距离 = 最大位移时画面只走出约三成）；
 * 松手弹回时带上的手指速度比例，以及甩到头时余速小于这个值（px/s）就不再弹。
 */
internal const val RUBBER_MAX_PULL = 140f
internal const val RUBBER_RECOVER_RESPONSE = 0.22f
internal const val RUBBER_COEFFICIENT = 0.55f
internal const val RUBBER_VELOCITY_SHARE = 0.3f

/** 反算原始距离时画面位移最多按最大位移的这个比例算（再往上原始距离趋于无穷）。 */
internal const val RUBBER_MAX_FRACTION = 0.98f
internal const val RUBBER_MIN_VELOCITY = 50f

/**
 * 一路滑到头撞上时：带上余速的比例、弹回弹簧的响应时间（秒，临界阻尼，比松手弹回软一点），
 * 冲出去的最远距离（占最大位移的比例）。
 */
internal const val RUBBER_IMPACT_SHARE = 0.8f
internal const val RUBBER_IMPACT_RESPONSE = 0.42f
internal const val RUBBER_IMPACT_MAX_FRACTION = 0.4f

/**
 * 甩动惯性：用力甩时滑行距离相对系统惯性（样条衰减）的倍数，轻滑时的倍数，以及从轻到重过渡的松手速度区间（dp/s）；
 * 自然滑行不到这么多本时只翻一本；减速曲线的幂（3 = 时长与系统惯性接近）与时长上下限（秒）；时长被夹住后幂次的下限；
 * 起点前移量（纳秒，约半帧）。按这台 3.5x 的手机算：约 2000dp/s 以下都只翻一本，2400dp/s 三本，3000dp/s 约八本，
 * 4000dp/s 二十来本。
 */
internal const val GLIDE_REACH = 1.25f
internal const val GLIDE_LIGHT_REACH = 0.25f
internal const val GLIDE_LIGHT_SPEED = 2000f
internal const val GLIDE_STRONG_SPEED = 4000f
internal const val GLIDE_ONE_BOOK_TRAVEL = 1.5f
internal const val GLIDE_POWER = 3f
internal const val GLIDE_MIN_SECONDS = 0.16f
internal const val GLIDE_MAX_SECONDS = 2.4f
internal const val GLIDE_MIN_POWER = 1.5f

/**
 * 甩动落定的 Q 弹：到站速度占松手速度的比例、到站速度上限（本 / 秒）。吸附弹簧（阻尼比 0.7）从停位带着速度 a 出发，
 * 冲过的最远距离约 0.04·a 秒：上限 1.5 本 / 秒 ≈ 冲过 0.06 本，与慢慢松手时的 Q 弹吸附同一个量级。
 */
internal const val GLIDE_ARRIVAL_SHARE = 0.25f
internal const val GLIDE_ARRIVAL_MAX_PAGES = 1.5f
internal const val GLIDE_LEAD_NANOS = 8_000_000L
internal const val GLIDE_MAX_STEP_NANOS = 34_000_000L
internal const val GLIDE_LANDING_EPS = 0.14f

/**
 * 松手速度（dp/s）过了这个值就算「甩」，至少翻一本；更慢的松手按位置就近吸附（拖过半本才翻）。
 * 比 Pager 默认的 400dp/s 低：书架上一本要拖过约半个封面宽，很轻的一滑既拖不过半本、也到不了 400，会被吸回原位。
 */
internal const val GLIDE_MIN_VELOCITY = 200f

/** 精细拖动：手指上移超过这些距离（dp）时依次降到 1/2、1/4、1/10 速。 */
internal const val SCRUB_SLOW_1 = 48f
internal const val SCRUB_SLOW_2 = 110f
internal const val SCRUB_SLOW_3 = 180f

/** 一排书两端留出的余量（dp）：整排平移贴边时让第一本 / 最后一本不顶着屏幕边。 */
internal const val BOOKEND_WIDTH = 9f
internal const val BOOKEND_CLEARANCE = 8f

/** 每盒书的个性：高矮差异上限、歪着的书的角度。 */
internal const val SIZE_VARIANCE = 0.045f
internal const val REST_LEAN_DEGREES = 1.3f

/** 打字机：每字时长与整句上限（毫秒）。 */
internal const val TYPE_MILLIS_PER_CHAR = 22
internal const val TYPE_MAX_MILLIS = 450
internal const val RAIL_REST_MILLIS = 70L

/**
 * 书架各层的全局入场次序（复用宿主 Tab 的入场节拍）：
 * 搁板与正中主书盒同步升起，两侧书脊按距正中距离逐本跟上，随后是下方 ADV 信息卡片与底部进度轨道。
 */
internal const val SHELF_CASE_ENTRANCE_INDEX = 1
internal const val SHELF_INFO_ENTRANCE_INDEX = 4
internal const val SHELF_SCRUBBER_ENTRANCE_INDEX = 5

internal fun shelfBookEntranceIndex(page: Int, settledPage: Int): Int =
    SHELF_CASE_ENTRANCE_INDEX + abs(page - settledPage)

/**
 * 「我的书架」卡的出现进度（0 = 没有，1 = 完整出现）：窗口宽度越过「放得下两张卡」的阈值时（平板旋转、分屏）卡片滑出 / 淡出，
 * 对话框同步让出 / 收回宽度，不是一下子冒出来、对话框一下子变窄。「普通」档直接到位。
 */
@Composable
internal fun rememberShelfSummaryReveal(wide: Boolean): State<Float> {
    if (!MotionMode.enhanced) return rememberUpdatedState(if (wide) 1f else 0f)
    return animateFloatAsState(
        targetValue = if (wide) 1f else 0f,
        animationSpec = MotionSprings.response(0.36f, 0.92f, 0.001f),
        label = "shelfSummaryReveal",
    )
}
