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

/** 正面与书脊共用的那条棱在盒子内部坐标里的横坐标（内部宽 = 封面宽，盒子可见部分居中）。 */
internal fun sharedEdge(geometry: ShelfGeometry, yaw: Float, turn: Float): Float {
    val center = geometry.coverWidth / 2f
    val half = geometry.visibleWidth(turn) / 2f
    val spine = geometry.spineDepth * sin(turn)
    return if (yaw >= 0f) center - half + spine else center + half - spine
}

/**
 * 搁板上的倒影与接触阴影：在盒子下方镜像绘制一份内容并向下淡出；盒子抬起时倒影随之离开搁板。
 * 放在盒子姿态（抬起 / 缩放）之外，以搁板接触线 [floorY] 为镜面。
 *
 * 视口内（含部分可见）的每本书均绘制倒影，透明度按距视口中心横向距离平滑衰减但不消失，
 * 并裁剪在接触线与搁板前缘之间。
 */
internal fun Modifier.shelfReflection(
    state: PagerState,
    page: Int,
    geometry: ShelfGeometry,
    rowShift: () -> Float,
    rail: ShelfRail,
    viewport: Float,
    offsetProvider: () -> Float,
    floorY: Float,
    bookHeight: Float,
    liftPx: Float,
    reflectionHeight: Float,
    reflectionAlpha: Float,
    shadow: Color,
    bodyAlpha: () -> Float = { 1f },
    groundAlpha: () -> Float = { 1f },
): Modifier = drawWithCache {
    val width = size.width
    val height = size.height
    if (width <= 0f || height <= 0f) {
        return@drawWithCache onDrawWithContent { drawContent() }
    }
    val elevation = ElevationShadow()
    val bodyPaint = Paint()
    val reflectionPaint = Paint()
    val bodyBounds = Rect(0f, 0f, width, height)
    val sideMargin = maxOf(geometry.coverWidth * 0.35f, width * 0.5f)
    val bleed = REFLECTION_MASK_BLEED * density
    val maskStartY = floorY
    val maskEndY = floorY + reflectionHeight
    val maskTopLeft = Offset(-sideMargin - bleed, maskStartY - bleed)
    val maskSize = Size(width + (sideMargin + bleed) * 2f, reflectionHeight + bleed * 2f)
    val fullReflectionBounds = Rect(-sideMargin, floorY, width + sideMargin, maskEndY)
    val contactRadiusX = width * CONTACT_SPREAD / 2f
    val contactRadiusY = reflectionHeight * SHADOW_HEIGHT_RATIO / 2f
    val contactCenter = Offset(width / 2f, floorY)
    val contactScaleY = if (contactRadiusX > 0.5f) contactRadiusY / contactRadiusX else 1f
    val contactBrush = if (contactRadiusX > 0.5f && contactRadiusY > 0.5f && reflectionHeight > 0f) {
        Brush.radialGradient(
            0f to shadow,
            0.55f to shadow.copy(alpha = shadow.alpha * 0.6f),
            1f to Color.Transparent,
            center = contactCenter,
            radius = contactRadiusX,
        )
    } else {
        null
    }
    val maskBrush = if (reflectionHeight > 0f) {
        Brush.verticalGradient(
            0f to Color.Black,
            0.48f to Color.Black.copy(alpha = 0.56f),
            1f to Color.Transparent,
            startY = maskStartY,
            endY = maskEndY,
        )
    } else {
        null
    }
    val blurRadius = ELEVATION_BLUR * density
    val elevShift = ELEVATION_SHIFT * density
    val elevDrop = ELEVATION_DROP * density
    val elevBaseW = width * 0.84f
    val elevBaseH = bookHeight * (1f + HERO_SCALE)

    onDrawWithContent {
        val bAlpha = bodyAlpha().coerceIn(0f, 1f)
        val gAlpha = groundAlpha().coerceIn(0f, 1f)
        if (bAlpha <= 0.001f && gAlpha <= 0.001f) return@onDrawWithContent
        val localOffset = offsetProvider()
        val hero = shelfHeroness(localOffset)
        // 被抽出来的那一盒悬在背板前：身后一团向右下方散开的模糊投影，随书离开/落回平滑淡出渐显
        if (hero > 0.02f && gAlpha > 0.005f) {
            val h = bookHeight * (1f + HERO_SCALE * hero)
            val dx = elevShift * hero
            val shadowLeft = width * 0.08f + dx
            val shadowRight = width * 0.92f + dx
            if (shadowRight > shadowLeft && blurRadius > 0.5f) {
                elevation.draw(
                    this,
                    left = shadowLeft,
                    top = floorY - h - liftPx * hero + elevDrop,
                    right = shadowRight,
                    bottom = floorY - liftPx * hero * 0.4f,
                    radius = blurRadius,
                    color = shadow.copy(alpha = (shadow.alpha * ELEVATION_STRENGTH * hero * gAlpha).coerceAtMost(1f)),
                    baseW = elevBaseW,
                    baseH = elevBaseH,
                )
            }
        }
        // 接触阴影：书脚压在搁板线上的一道软影，渐变按椭圆压扁、边缘完全淡出，看不出轮廓。
        val contact = 1f - hero
        if (contactBrush != null && contact > 0.01f && gAlpha > 0.005f) {
            withTransform({ scale(1f, contactScaleY, pivot = contactCenter) }) {
                drawCircle(
                    brush = contactBrush,
                    radius = contactRadiusX,
                    center = contactCenter,
                    alpha = (contact * gAlpha).coerceIn(0f, 1f),
                )
            }
        }
        if (bAlpha >= 0.999f) {
            drawContent()
        } else if (bAlpha > 0.001f) {
            bodyPaint.alpha = bAlpha
            drawContext.canvas.saveLayer(bodyBounds, bodyPaint)
            drawContent()
            drawContext.canvas.restore()
        }
        if (maskBrush == null || gAlpha == 0f) return@onDrawWithContent
        val realOffset = state.shelfOffset(page)
        val railX = geometry.centerX(realOffset) + rowShift()
        val centerScreenX = viewport * 0.5f + rail.screenX(railX)
        val halfW = 0.5f * geometry.visibleWidth(abs(geometry.yaw(realOffset))) *
            shelfPoseScale(realOffset) * rail.scale(railX)
        val alpha = shelfViewportReflectionAlpha(
            centerScreenX = centerScreenX,
            minScreenX = centerScreenX - halfW,
            maxScreenX = centerScreenX + halfW,
            viewport = viewport,
            baseAlpha = reflectionAlpha,
            hero = hero,
            groundAlpha = gAlpha,
        )
        if (alpha <= 0.01f) return@onDrawWithContent
        clipRect(left = -sideMargin, top = floorY, right = width + sideMargin, bottom = maskEndY) {
            // 固定使用完整倒影离屏尺寸，避免每帧动态变更 Bounds 引发 Skia 反复创建与驱逐 Scratch RenderTarget
            drawContext.canvas.saveLayer(fullReflectionBounds, reflectionPaint)
            withTransform({
                val overflow = shelfReflectionOverflow(liftPx * hero, reflectionHeight)
                if (overflow > 0f) translate(top = -overflow)
                scale(1f, -1f, pivot = contactCenter)
            }) {
                this@onDrawWithContent.drawContent()
            }
            drawRect(
                brush = maskBrush,
                topLeft = maskTopLeft,
                size = maskSize,
                alpha = alpha,
                blendMode = BlendMode.DstIn,
            )
            drawContext.canvas.restore()
        }
    }
}

internal fun shelfReflectionOverflow(lift: Float, depth: Float): Float = (lift - depth * 0.8f).coerceAtLeast(0f)

internal object ElevationShadowCache {
    private const val SCALE = 0.25f
    private const val MAX_ENTRIES = 4

    class Entry(
        val bitmap: android.graphics.Bitmap,
        val baseW: Float,
        val baseH: Float,
        val padPx: Float,
    )

    private data class Key(
        val opaqueRgb: Int,
        val baseWQuant: Int,
        val baseHQuant: Int,
        val blurQuant: Int,
    )

    private val cache = object : LinkedHashMap<Key, Entry>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Entry>?): Boolean = size > MAX_ENTRIES
    }

    fun get(opaqueRgb: Int, baseW: Float, baseH: Float, blurRadius: Float): Entry? {
        if (baseW <= 0.5f || baseH <= 0.5f || blurRadius <= 0.5f) return null
        val wPx = maxOf(1, (baseW * SCALE).roundToInt())
        val hPx = maxOf(1, (baseH * SCALE).roundToInt())
        val bQuant = (blurRadius * 2f).roundToInt().coerceAtLeast(1)
        val key = Key(opaqueRgb, wPx, hPx, bQuant)
        synchronized(cache) {
            cache[key]?.let { if (!it.bitmap.isRecycled) return it }
        }
        val scaledBlur = (blurRadius * SCALE).coerceAtLeast(0.5f)
        val pad = ceil(blurRadius * 2.5f * SCALE).toInt().coerceAtLeast(2)
        val bmp = android.graphics.Bitmap.createBitmap(wPx + pad * 2, hPx + pad * 2, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = opaqueRgb
            maskFilter = android.graphics.BlurMaskFilter(scaledBlur, android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
        val scaledCorner = (blurRadius * 0.6f) * SCALE
        canvas.drawRoundRect(
            pad.toFloat(),
            pad.toFloat(),
            (pad + wPx).toFloat(),
            (pad + hPx).toFloat(),
            scaledCorner,
            scaledCorner,
            p,
        )
        val entry = Entry(
            bitmap = bmp,
            baseW = wPx / SCALE,
            baseH = hPx / SCALE,
            padPx = pad / SCALE,
        )
        synchronized(cache) {
            val existing = cache[key]
            if (existing != null && !existing.bitmap.isRecycled) return existing
            cache[key] = entry
        }
        return entry
    }
}

/**
 * 悬浮投影的画笔：共享 1/4 分辨率预模糊高斯阴影位图并按目标框缩放直绘，
 * 彻底消除逐帧变化高度引起的 CPU BlurMaskFilter 重算与 SW Path Mask 纹理分配。
 */
internal class ElevationShadow {
    private val paint = android.graphics.Paint(
        android.graphics.Paint.ANTI_ALIAS_FLAG or
            android.graphics.Paint.FILTER_BITMAP_FLAG or
            android.graphics.Paint.DITHER_FLAG,
    )
    private val dstRect = android.graphics.RectF()
    private var cachedKeyRgb = 0
    private var cachedBaseW = -1f
    private var cachedBaseH = -1f
    private var cachedRadius = -1f
    private var cachedEntry: ElevationShadowCache.Entry? = null

    fun draw(
        scope: DrawScope,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        radius: Float,
        color: Color,
        baseW: Float,
        baseH: Float,
    ) {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P || bottom <= top || right <= left) return
        val a = (color.alpha.coerceIn(0f, 1f) * 255f).roundToInt()
        if (a <= 0) return
        val opaqueRgb = color.toArgb() or (0xFF shl 24)
        val current = cachedEntry
        val entry = if (
            current != null &&
            !current.bitmap.isRecycled &&
            cachedKeyRgb == opaqueRgb &&
            cachedBaseW == baseW &&
            cachedBaseH == baseH &&
            cachedRadius == radius
        ) {
            current
        } else {
            cachedKeyRgb = opaqueRgb
            cachedBaseW = baseW
            cachedBaseH = baseH
            cachedRadius = radius
            ElevationShadowCache.get(opaqueRgb, baseW, baseH, radius).also { cachedEntry = it }
        } ?: return
        val sx = (right - left) / entry.baseW
        val sy = (bottom - top) / entry.baseH
        dstRect.set(
            left - entry.padPx * sx,
            top - entry.padPx * sy,
            right + entry.padPx * sx,
            bottom + entry.padPx * sy,
        )
        paint.alpha = a
        scope.drawContext.canvas.nativeCanvas.drawBitmap(entry.bitmap, null, dstRect, paint)
    }
}

/** 书柜各部分的配色（中性光学色来自 Color.kt，强调色来自主题）。 */
@Immutable
internal class ShelfCaseColors(
    val wall: Color,
    val wallShade: Color,
    val board: Color,
    val boardEdge: Color,
    val rim: Color,
    val glow: Color,
)

/** 计算水平搁板上表面后缘纵坐标（位于书背之后，让书脚稳稳落在板面接触线上）。 */
internal fun shelfBoardBackY(
    floorY: Float,
    bookHeight: Float,
    coverWidth: Float,
    viewport: Float,
): Float {
    val safeHeight = bookHeight.coerceAtLeast(1f)
    val eyeHeight = (safeHeight * BOARD_EYE_HEIGHT_RATIO).coerceAtLeast(1f)
    val focalLength = maxOf(
        safeHeight * BOARD_FOCAL_HEIGHT_RATIO,
        viewport.coerceAtLeast(0f) * BOARD_FOCAL_VIEWPORT_RATIO,
    ).coerceAtLeast(1f)
    val backZ = focalLength + coverWidth.coerceAtLeast(0f) * SHELF_BACK_DEPTH_RATIO
    return floorY - eyeHeight * (1f - focalLength / backZ)
}

/**
 * 零 per-frame 分配的书柜搁板修饰符（静态路径与 4 枚背景渐变画刷随尺寸/主题预构建，
 * 搁板上表面从后缘（书背之后）延伸到前缘（接触线 [floorY] 之前），
 * 接触线处仅压一条柔和环境暗带而不画亮白边线，清晰呈现「书立于水平板面上」的空间关系）。
 */
internal fun Modifier.shelfCase(
    positionProvider: () -> Float,
    shiftProvider: () -> Float,
    rail: ShelfRail,
    viewport: Float,
    coverWidthPx: Float,
    floorY: Float,
    depth: Float,
    edge: Float,
    bookHeight: Float,
    colors: ShelfCaseColors,
    glowProvider: (Float) -> Color,
): Modifier = drawWithCache {
    val width = size.width
    val height = size.height
    if (width <= 0f || height <= 0f || bookHeight <= 0f) {
        return@drawWithCache onDrawBehind { }
    }
    val farX = width * 1.6f
    val leftScale = rail.scale(-farX)
    val rightScale = rail.scale(farX)
    val leftX = width / 2f + rail.screenX(-farX)
    val rightX = width / 2f + rail.screenX(farX)
    val backY = shelfBoardBackY(floorY, bookHeight, coverWidthPx, viewport)
    val leftBack = backY + rail.lift(-farX)
    val rightBack = backY + rail.lift(farX)
    val leftContact = floorY + rail.lift(-farX)
    val rightContact = floorY + rail.lift(farX)
    val spanX = rightX - leftX
    val invSpan = if (abs(spanX) < 1e-4f) 0f else 1f / spanX

    val glowCenter = Offset(width / 2f, floorY - bookHeight * 0.45f)
    val glowRadius = width * WALL_GLOW_RADIUS
    val wallBrush = if (glowRadius > 0.5f) {
        Brush.radialGradient(
            0f to colors.wall,
            0.55f to colors.wall.copy(alpha = colors.wall.alpha * 0.5f),
            1f to colors.wall.copy(alpha = 0f),
            center = glowCenter,
            radius = glowRadius,
        )
    } else null

    val aoCenterX = width / 2f
    val aoContact = if (invSpan == 0f) leftContact else leftContact + (rightContact - leftContact) * ((aoCenterX - leftX) * invSpan)
    val aoCenter = Offset(aoCenterX, aoContact)
    val aoRadius = width * AO_RADIUS
    val slantDegrees = Math.toDegrees(kotlin.math.atan2((rightContact - leftContact).toDouble(), spanX.toDouble())).toFloat()
    val aoBrush = if (aoRadius > 0.5f) {
        Brush.radialGradient(
            0f to colors.wallShade,
            1f to colors.wallShade.copy(alpha = 0f),
            center = aoCenter,
            radius = aoRadius,
        )
    } else null

    val haloRadius = bookHeight * 0.75f
    val haloUnitBrush = if (haloRadius > 0.5f) {
        Brush.radialGradient(
            0f to Color.White,
            1f to Color.Transparent,
            center = Offset.Zero,
            radius = haloRadius,
        )
    } else null

    val leftFront = leftContact + depth * leftScale
    val rightFront = rightContact + depth * rightScale
    val topMinY = minOf(leftBack, rightBack)
    val topMaxY = maxOf(leftFront, rightFront)
    val contactStop = ((floorY - topMinY) / (topMaxY - topMinY).coerceAtLeast(1f)).coerceIn(0.05f, 0.9f)
    val boardTopPath = Path().apply {
        moveTo(leftX, leftBack)
        lineTo(rightX, rightBack)
        lineTo(rightX, rightFront)
        lineTo(leftX, leftFront)
        close()
    }
    // 水平板面纵深渐变：后缘（书背处）略暗，越往板前缘越受光，形成清晰的水平透视平面
    val boardRearColor = androidx.compose.ui.graphics.lerp(colors.board, colors.wallShade, 0.24f)
        .copy(alpha = (colors.board.alpha * 0.82f).coerceIn(0f, 1f))
    val boardContactColor = colors.board.copy(alpha = (colors.board.alpha * 0.92f).coerceIn(0f, 1f))
    val boardTopBrush = Brush.verticalGradient(
        0f to boardRearColor,
        contactStop to boardContactColor,
        1f to colors.board,
        startY = topMinY,
        endY = topMaxY,
    )

    // 接触线柔暗带：把一排书的脚稳稳压在水平板面上（中心沿 floorY，向上下自然淡出，没有生硬水平切线）
    val contactBandHalf = (bookHeight * 0.032f).coerceIn(6f * density, 18f * density)
    val contactBandPath = Path().apply {
        moveTo(leftX, leftContact - contactBandHalf)
        lineTo(rightX, rightContact - contactBandHalf)
        lineTo(rightX, rightContact + contactBandHalf)
        lineTo(leftX, leftContact + contactBandHalf)
        close()
    }
    val contactBandBrush = Brush.verticalGradient(
        0f to Color.Transparent,
        0.45f to colors.wallShade.copy(alpha = colors.wallShade.alpha * 0.55f),
        1f to Color.Transparent,
        startY = minOf(leftContact, rightContact) - contactBandHalf,
        endY = maxOf(leftContact, rightContact) + contactBandHalf,
    )

    val poolRadius = width * POOL_RADIUS
    val poolScaleY = if (poolRadius > 0.5f && depth > 0.5f) depth * 0.5f / poolRadius else 0f
    val poolUnitBrush = if (poolRadius > 0.5f && depth > 0.5f) {
        Brush.radialGradient(
            0f to Color.White,
            0.5f to Color.White.copy(alpha = 0.55f),
            1f to Color.Transparent,
            center = Offset.Zero,
            radius = poolRadius,
        )
    } else null

    val boardEdgePath = Path().apply {
        moveTo(leftX, leftFront)
        lineTo(rightX, rightFront)
        lineTo(rightX, rightFront + edge * rightScale)
        lineTo(leftX, leftFront + edge * leftScale)
        close()
    }
    val under = BOARD_UNDER_SHADOW * density
    val underPath = Path().apply {
        moveTo(leftX, leftFront + edge * leftScale)
        lineTo(rightX, rightFront + edge * rightScale)
        lineTo(rightX, rightFront + edge * rightScale + under * rightScale)
        lineTo(leftX, leftFront + edge * leftScale + under * leftScale)
        close()
    }
    val underBrush = Brush.verticalGradient(
        0f to colors.wallShade,
        1f to Color.Transparent,
        startY = minOf(leftFront, rightFront) + edge,
        endY = maxOf(leftFront, rightFront) + edge + under * leftScale,
    )
    val frontRimStroke = 1.2f * density
    val backRimColor = colors.rim.copy(alpha = colors.rim.alpha * 0.25f)
    val backRimStroke = 0.75f * density

    var lastGlowRgb = Int.MIN_VALUE
    var lastGlowFilter: ColorFilter? = null

    onDrawBehind {
        val position = positionProvider()
        val shift = shiftProvider()
        val glow = glowProvider(position)
        val glowRgb = glow.toArgb() or (0xFF shl 24)
        if (glowRgb != lastGlowRgb || lastGlowFilter == null) {
            lastGlowRgb = glowRgb
            lastGlowFilter = ColorFilter.tint(Color(glowRgb), BlendMode.Modulate)
        }
        val glowFilter = lastGlowFilter

        if (wallBrush != null) {
            withTransform({ scale(1f, WALL_GLOW_SQUASH, pivot = glowCenter) }) {
                drawCircle(wallBrush, radius = glowRadius, center = glowCenter)
            }
        }
        val settled = 1f - 2f * abs(position - position.roundToInt())
        val heroX = width / 2f + rail.screenX(shift)
        val heroFloor = if (invSpan == 0f) leftContact else leftContact + (rightContact - leftContact) * ((heroX - leftX) * invSpan)
        if (haloUnitBrush != null) {
            val haloAlpha = (glow.alpha * 0.55f * settled).coerceIn(0f, 1f)
            if (haloAlpha > 0.002f) {
                val hy = heroFloor - bookHeight * 0.5f
                withTransform({ translate(heroX, hy) }) {
                    drawCircle(haloUnitBrush, radius = haloRadius, center = Offset.Zero, alpha = haloAlpha, colorFilter = glowFilter)
                }
            }
        }
        drawPath(boardTopPath, boardTopBrush)
        drawPath(contactBandPath, contactBandBrush)
        if (aoBrush != null) {
            withTransform({
                rotate(slantDegrees, pivot = aoCenter)
                scale(1f, AO_SQUASH, pivot = aoCenter)
            }) {
                drawCircle(aoBrush, radius = aoRadius, center = aoCenter)
            }
        }
        if (poolUnitBrush != null) {
            val poolAlpha = (glow.alpha * POOL_STRENGTH * (0.45f + 0.55f * settled)).coerceIn(0f, 1f)
            if (poolAlpha > 0.002f) {
                val py = heroFloor + depth * 0.5f
                withTransform({
                    translate(heroX, py)
                    scale(1f, poolScaleY, pivot = Offset.Zero)
                }) {
                    drawCircle(poolUnitBrush, radius = poolRadius, center = Offset.Zero, alpha = poolAlpha, colorFilter = glowFilter)
                }
            }
        }
        drawPath(boardEdgePath, colors.boardEdge)
        drawLine(colors.rim, Offset(leftX, leftFront), Offset(rightX, rightFront), strokeWidth = frontRimStroke)
        drawPath(underPath, underBrush)
        drawLine(backRimColor, Offset(leftX, leftBack), Offset(rightX, rightBack), strokeWidth = backRimStroke)
    }
}

/**
 * 书柜：书后面一块浅色背板（顶部压一道上层隔板投下的阴影），书脚下是有厚度的玻璃搁板——
 * 板面承接倒影、前沿一道深色边、板下一层软影；正中那一盒身后的背板上亮起一圈柔光，脚下一汪光，
 * 颜色是 [glow]（页面传入当前封面的主色，翻页途中在相邻两本之间过渡），越接近停稳越亮。全部按翻页位置在绘制阶段计算。
 *
 * @param floorY 搁板线（板面后缘）
 * @param depth 板面深度（倒影区）
 * @param edge 板前沿厚度
 * @param bookHeight 盒子高度（用来放背板上的光晕）
 */
internal fun DrawScope.drawShelfCase(
    position: Float,
    shift: Float,
    rail: ShelfRail,
    floorY: Float,
    depth: Float,
    edge: Float,
    bookHeight: Float,
    colors: ShelfCaseColors,
    glow: Color = colors.glow,
) {
    val width = size.width
    if (width <= 0f || size.height <= 0f || bookHeight <= 0f) return
    // 斜轨：搁板两端（画面外）投影后的端点；透视下直线仍是直线，按两端连线画出斜着的板面 / 板沿
    val farX = width * 1.6f
    val leftScale = rail.scale(-farX)
    val rightScale = rail.scale(farX)
    val leftX = width / 2f + rail.screenX(-farX)
    val rightX = width / 2f + rail.screenX(farX)
    val leftFloor = floorY + rail.lift(-farX)
    val rightFloor = floorY + rail.lift(farX)
    val spanX = rightX - leftX
    fun floorAt(x: Float): Float = if (abs(spanX) < 1e-4f) leftFloor else leftFloor + (rightFloor - leftFloor) * ((x - leftX) / spanX)
    fun scaleAt(x: Float): Float = if (abs(spanX) < 1e-4f) leftScale else leftScale + (rightScale - leftScale) * ((x - leftX) / spanX)
    // 背后一团椭圆柔光：书排在一片微微发亮的空间前，四周自然淡出，没有任何直边
    val glowCenter = Offset(width / 2f, floorY - bookHeight * 0.45f)
    val glowRadius = width * WALL_GLOW_RADIUS
    if (glowRadius > 0.5f) {
        withTransform({ scale(1f, WALL_GLOW_SQUASH, pivot = glowCenter) }) {
            drawCircle(
                Brush.radialGradient(
                    0f to colors.wall,
                    0.55f to colors.wall.copy(alpha = colors.wall.alpha * 0.5f),
                    1f to colors.wall.copy(alpha = 0f),
                    center = glowCenter,
                    radius = glowRadius,
                ),
                radius = glowRadius,
                center = glowCenter,
            )
        }
    }
    // 书脚与搁板相接处一条两头淡出的暗带（环境光遮蔽）：书是「立在」板上，不是贴在背景上
    val aoCenter = Offset(width / 2f, floorAt(width / 2f))
    val aoRadius = width * AO_RADIUS
    val slantDegrees = Math.toDegrees(kotlin.math.atan2((rightFloor - leftFloor).toDouble(), (rightX - leftX).toDouble())).toFloat()
    if (aoRadius > 0.5f) {
        withTransform({
            rotate(slantDegrees, pivot = aoCenter)
            scale(1f, AO_SQUASH, pivot = aoCenter)
        }) {
            drawCircle(
                Brush.radialGradient(
                    0f to colors.wallShade,
                    1f to colors.wallShade.copy(alpha = 0f),
                    center = aoCenter,
                    radius = aoRadius,
                ),
                radius = aoRadius,
                center = aoCenter,
            )
        }
    }
    // 正中那一盒身后的光晕
    val settled = 1f - 2f * abs(position - position.roundToInt())
    val heroX = width / 2f + rail.screenX(shift)
    val haloRadius = bookHeight * 0.75f
    if (haloRadius > 0.5f) {
        drawCircle(
            Brush.radialGradient(
                0f to glow.copy(alpha = glow.alpha * 0.55f * settled),
                1f to glow.copy(alpha = 0f),
                center = Offset(heroX, floorAt(heroX) - bookHeight * 0.5f),
                radius = haloRadius,
            ),
            radius = haloRadius,
            center = Offset(heroX, floorAt(heroX) - bookHeight * 0.5f),
        )
    }
    // 板面：斜着的玻璃板顶面（后缘 = 搁板线，前沿按各处透视缩放的深度往下），从后往前逐渐受光
    val boardTop = Path().apply {
        moveTo(leftX, leftFloor)
        lineTo(rightX, rightFloor)
        lineTo(rightX, rightFloor + depth * rightScale)
        lineTo(leftX, leftFloor + depth * leftScale)
        close()
    }
    drawPath(
        boardTop,
        Brush.verticalGradient(
            0f to colors.board.copy(alpha = colors.board.alpha * 0.7f),
            1f to colors.board,
            startY = minOf(leftFloor, rightFloor),
            endY = maxOf(leftFloor + depth * leftScale, rightFloor + depth * rightScale),
        ),
    )
    // 脚下一汪光（封面的主色）：只铺在板面上、横向拉长，渐变按椭圆压扁、边缘完全淡出——
    // 不越过搁板线，也没有上下两道硬边，不会在书脚下圈出一块圆盘
    val glowAlpha = glow.alpha * POOL_STRENGTH * (0.45f + 0.55f * settled)
    val poolCenter = Offset(heroX, floorAt(heroX) + depth * 0.5f)
    val poolRadius = width * POOL_RADIUS
    if (poolRadius > 0.5f && depth > 0.5f) {
        withTransform({ scale(1f, depth * 0.5f / poolRadius, pivot = poolCenter) }) {
            drawCircle(
                Brush.radialGradient(
                    0f to glow.copy(alpha = glowAlpha),
                    0.5f to glow.copy(alpha = glowAlpha * 0.55f),
                    1f to glow.copy(alpha = 0f),
                    center = poolCenter,
                    radius = poolRadius,
                ),
                radius = poolRadius,
                center = poolCenter,
            )
        }
    }
    // 板前沿：一道有厚度的深色边（同样斜着、近厚远薄），上缘一线高光
    val leftFront = leftFloor + depth * leftScale
    val rightFront = rightFloor + depth * rightScale
    drawPath(
        Path().apply {
            moveTo(leftX, leftFront)
            lineTo(rightX, rightFront)
            lineTo(rightX, rightFront + edge * rightScale)
            lineTo(leftX, leftFront + edge * leftScale)
            close()
        },
        colors.boardEdge,
    )
    drawLine(colors.rim, Offset(leftX, leftFront), Offset(rightX, rightFront), strokeWidth = 1.2f * density)
    // 板下软影
    val under = BOARD_UNDER_SHADOW * density
    drawPath(
        Path().apply {
            moveTo(leftX, leftFront + edge * leftScale)
            lineTo(rightX, rightFront + edge * rightScale)
            lineTo(rightX, rightFront + edge * rightScale + under * rightScale)
            lineTo(leftX, leftFront + edge * leftScale + under * leftScale)
            close()
        },
        Brush.verticalGradient(
            0f to colors.wallShade,
            1f to Color.Transparent,
            startY = minOf(leftFront, rightFront) + edge,
            endY = maxOf(leftFront, rightFront) + edge + under * leftScale,
        ),
    )
    // 后缘发丝线
    drawLine(colors.rim.copy(alpha = colors.rim.alpha * 0.6f), Offset(leftX, leftFloor), Offset(rightX, rightFloor), strokeWidth = 1f * density)
}
