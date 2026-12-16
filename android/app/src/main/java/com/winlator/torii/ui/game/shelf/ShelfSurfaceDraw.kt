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

internal fun Modifier.shelfSpineFace(
    offsetProvider: () -> Float,
    geometry: ShelfGeometry,
): Modifier = graphicsLayer {
    val yaw = geometry.yaw(offsetProvider())
    val turn = abs(yaw)
    val edge = sharedEdge(geometry, yaw, turn)
    // 横向压缩到书脊投影宽度（仿射），不用透视旋转：书脊停稳时几乎正对屏幕，透视看不出来，
    // 而透视矩阵下的文字没法走字形缓存、要逐字按路径绘制，十几本书脊每帧会把 GPU 拖慢一大截。
    scaleX = sin(turn)
    if (yaw >= 0f) {
        translationX = edge - geometry.spineDepth
        transformOrigin = TransformOrigin(1f, 0.5f)
    } else {
        translationX = edge
        transformOrigin = TransformOrigin(0f, 0.5f)
    }
    alpha = if (turn < HIDDEN_SPINE_TURN) 0f else 1f
}

/**
 * 正面（封面）：绕与书脊共用的那条棱转开。同样只改图层属性；压暗与反光由覆盖层负责。
 * 倒角裁切只在接近正对时开启：转开后只露一条封面边，看不出倒角，而 3D 转动下的路径裁切在渲染线程上很贵。
 */
internal fun Modifier.shelfFrontFace(
    offsetProvider: () -> Float,
    geometry: ShelfGeometry,
    shapes: ShelfBoxShapes,
): Modifier = graphicsLayer {
    val offset = offsetProvider()
    val yaw = geometry.yaw(offset)
    val turn = abs(yaw)
    val edge = sharedEdge(geometry, yaw, turn)
    cameraDistance = SHELF_FACE_CAMERA * density
    // 与书脊相接的那条棱是直角，外侧两角是倒角：封面和书脊是同一个盒子的两个面
    shape = if (yaw >= 0f) shapes.frontWithSpineLeft else shapes.frontWithSpineRight
    clip = abs(offset) < FRONT_CLIP_RANGE
    val degrees = Math.toDegrees(turn.toDouble()).toFloat()
    if (yaw >= 0f) {
        translationX = edge
        transformOrigin = TransformOrigin(0f, 0.5f)
        rotationY = degrees
    } else {
        translationX = edge - geometry.coverWidth
        transformOrigin = TransformOrigin(1f, 0.5f)
        rotationY = -degrees
    }
}

/**
 * 封面的裁切形状：只有封面开口那一侧（离书脊最远的竖边）上下两个角斜切成倒角，像精装书 / 游戏盒的切角；
 * 与书脊相接那一侧是直角——书脊是同一本书的装订边。书脊在左 / 在右各一套，转向时随书脊换边切换
 * （换边时书脊正好侧立成一条线，看不出切换）。左右按屏幕绝对方向（几何本身就是按绝对坐标算的）。
 */
@Immutable
internal class ShelfBoxShapes(chamfer: Dp) {
    val frontWithSpineLeft: Shape = AbsoluteCutCornerShape(
        topLeft = 0.dp, topRight = chamfer, bottomRight = chamfer, bottomLeft = 0.dp,
    )
    val frontWithSpineRight: Shape = AbsoluteCutCornerShape(
        topLeft = chamfer, topRight = 0.dp, bottomRight = 0.dp, bottomLeft = chamfer,
    )
}

/**
 * 封面倒角高光覆盖层：静态录制的切角高光（见 `drawShelfChamferGlints`）画在右侧（书脊在左时的开口那一侧），
 * 书脊换到右边时整层水平镜像过去（只改图层属性，不重录）。封面离开正中、不再裁出倒角（[shelfFrontFace]）时
 * 高光一起隐去，免得在直角上浮着几道斜线。
 */
internal fun Modifier.shelfChamferGlint(offsetProvider: () -> Float, geometry: ShelfGeometry): Modifier =
    graphicsLayer {
        val offset = offsetProvider()
        scaleX = if (geometry.yaw(offset) >= 0f) 1f else -1f
        alpha = if (abs(offset) >= FRONT_CLIP_RANGE) 0f else 1f
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }

/**
 * 空气透视：离得越远（斜轨上越小）的书蒙上越厚一层与背景同色的雾，近处清晰、远处淡开。
 * 覆盖层只改透明度（直接调制，不开离屏缓冲）。
 */
internal fun Modifier.shelfRailFog(
    state: PagerState,
    page: Int,
    geometry: ShelfGeometry,
    rowShift: () -> Float,
    rail: ShelfRail,
): Modifier = if (rail.isFlat) {
    this
} else {
    graphicsLayer {
        val scale = rail.scale(geometry.centerX(state.shelfOffset(page)) + rowShift())
        alpha = (RAIL_FOG * ((1f - scale) / (1f - RAIL_MIN_SCALE))).coerceIn(0f, RAIL_FOG)
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
}

/**
 * 面的背光压暗覆盖层（铺满所在的面，自身底色为压暗色）：正面转得越侧越暗，书脊越朝外越亮。
 * 进度只写进本层的透明度，滚动时不重录任何内容。
 */
internal fun Modifier.shelfFaceShade(
    offsetProvider: () -> Float,
    geometry: ShelfGeometry,
    spine: Boolean,
): Modifier = graphicsLayer {
    alpha = geometry.faceShade(offsetProvider(), spine)
    // 覆盖层只有一块纯色，直接按透明度调制即可；默认策略在半透明时会为每一层开离屏缓冲
    compositingStrategy = CompositingStrategy.ModulateAlpha
}

/**
 * 偏移 [offset] 的盒子正面 / 书脊背光压暗的浓度：正面转得越侧越暗，书脊越朝外越亮。
 * 右侧的书换边时会转过书脊朝外的角度、直到书脊正对，按书脊朝外算。翻开的书起飞时照着它画。
 */
internal fun ShelfGeometry.faceShade(offset: Float, spine: Boolean): Float {
    val t = (abs(yaw(offset)) / maxTurn).coerceAtMost(1f)
    return if (spine) SPINE_SHADE * (1f - t) else FRONT_SHADE * t
}

/**
 * 封面反光覆盖层：一道静止录制的斜向高光带，正对时停在左上，转开时整层顺着转动方向滑过封面
 * （位移写在图层属性里）。反光自己裁在封面这块矩形里：离正中远的面为了省开销不裁切（见 shelfFrontFace），
 * 平移出去的那截高光会从侧转的书旁边漏出来，像一块半透明的板子。
 */
internal fun Modifier.shelfFrontGloss(offsetProvider: () -> Float, gloss: Color): Modifier =
    clipToBounds().graphicsLayer {
        translationX = size.width * GLOSS_TRAVEL * offsetProvider().coerceIn(-1f, 1f)
    }.shelfGlossOverlay(gloss)

/** 缓存封面斜向高光画刷，避免绘制阶段重复分配线性渐变。 */
internal fun Modifier.shelfGlossOverlay(gloss: Color): Modifier = drawWithCache {
    val center = size.width * GLOSS_REST
    val band = size.width * GLOSS_WIDTH
    val brush = Brush.linearGradient(
        0f to Color.Transparent,
        0.5f to gloss,
        1f to Color.Transparent,
        start = Offset(center - band, 0f),
        end = Offset(center + band, size.height * GLOSS_SLANT),
    )
    onDrawBehind { drawRect(brush) }
}

/** 封面反光带停在正对位置时的样子（书架正中那一盒、翻开的书起飞时的封面共用）。 */
internal fun DrawScope.drawShelfGloss(gloss: Color) {
    val center = size.width * GLOSS_REST
    val band = size.width * GLOSS_WIDTH
    drawRect(
        Brush.linearGradient(
            0f to Color.Transparent,
            0.5f to gloss,
            1f to Color.Transparent,
            start = Offset(center - band, 0f),
            end = Offset(center + band, size.height * GLOSS_SLANT),
        ),
    )
}
