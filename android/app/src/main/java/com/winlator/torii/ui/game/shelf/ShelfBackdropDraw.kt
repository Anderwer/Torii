package com.winlator.torii.ui.game.shelf

import com.winlator.torii.ui.game.*
import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.winlator.R
import com.winlator.torii.core.game.model.GameTitleTags
import com.winlator.torii.core.game.model.ScanGame
import com.winlator.torii.core.game.playtime.GamePlaytimeRepository
import com.winlator.torii.core.game.playtime.GamePlaytimeStats
import com.winlator.torii.core.settings.AppSettingsStore
import com.winlator.torii.theme.AppComponentCornerRadius
import com.winlator.torii.theme.BookSerif
import com.winlator.torii.theme.BookSerifBold
import com.winlator.torii.theme.AppComponentShape
import com.winlator.torii.theme.AppThemeColors
import com.winlator.torii.theme.GlassBorder
import com.winlator.torii.theme.NavWhite
import com.winlator.torii.theme.SecondaryTextColor
import com.winlator.torii.theme.ShelfBackdropAlpha
import com.winlator.torii.theme.ShelfCardSurface
import com.winlator.torii.theme.ShelfContactShadow
import com.winlator.torii.theme.ShelfFaceShade
import com.winlator.torii.theme.ShelfGlassBase
import com.winlator.torii.theme.ShelfGlassSheen
import com.winlator.torii.theme.ShelfGlassSpecular
import com.winlator.torii.theme.ShelfGloss
import com.winlator.torii.theme.ShelfChamferDim
import com.winlator.torii.theme.ShelfChamferLight
import com.winlator.torii.theme.ShelfLedgeRim
import com.winlator.torii.theme.ShelfLedgeSurface
import com.winlator.torii.theme.ShelfPlaySurface
import com.winlator.torii.theme.ShelfRibbonDeep
import com.winlator.torii.theme.ShelfRibbonShadow
import com.winlator.torii.theme.ShelfReflectionAlpha
import com.winlator.torii.theme.ShelfBoardEdge
import com.winlator.torii.theme.ShelfDepthShade
import com.winlator.torii.theme.ShelfFog
import com.winlator.torii.theme.ShelfKnobGlass
import com.winlator.torii.theme.ShelfKnobGlow
import com.winlator.torii.theme.ShelfTrackInk
import com.winlator.torii.theme.ShelfTrackOutline
import com.winlator.torii.theme.ShelfWallSurface
import com.winlator.torii.theme.ShelfSpineScrimBottom
import com.winlator.torii.theme.ShelfSpineScrimTop
import com.winlator.torii.theme.ShelfSpineRoundLight
import com.winlator.torii.theme.ShelfSpineRoundShade
import com.winlator.torii.theme.ShelfSpineTitle
import com.winlator.torii.theme.ShelfSpineTitleDark
import com.winlator.torii.theme.ShelfSpineText
import com.winlator.torii.theme.TextColor
import com.winlator.torii.theme.glassBorder
import com.winlator.torii.theme.glassEdgeStroke
import com.winlator.torii.theme.warmBookSerif
import com.winlator.torii.ui.common.boxBlurArgb
import com.winlator.torii.ui.common.collectSettingAsState
import com.winlator.torii.ui.common.glassNavBottomInset
import com.winlator.torii.ui.common.motion.rotationMorphBlock
import com.winlator.torii.ui.common.motion.sinkBleedX
import com.winlator.torii.ui.common.motion.BlurCrossfade
import com.winlator.torii.ui.common.motion.BlurVisibility
import com.winlator.torii.ui.common.motion.CoverReveal
import com.winlator.torii.ui.common.motion.CoverSurface
import com.winlator.torii.ui.common.motion.MotionHaptics
import com.winlator.torii.ui.common.motion.PagerTickHaptics
import com.winlator.torii.ui.common.motion.PressSquishDefaults
import com.winlator.torii.ui.common.motion.RollingNumberText
import com.winlator.torii.ui.common.motion.dissolveTint
import com.winlator.torii.ui.common.motion.dissolvingGames
import com.winlator.torii.ui.common.motion.pagePosition
import com.winlator.torii.ui.common.motion.pressSquish
import com.winlator.torii.ui.common.motion.rememberCoverReveal
import com.winlator.torii.ui.common.motion.rememberLastNonNull
import com.winlator.torii.ui.common.motion.rememberPagerVelocity
import com.winlator.torii.ui.common.motion.staggeredEntrance
import java.lang.ref.WeakReference
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import androidx.compose.ui.platform.LocalLocale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal data class BackdropWashResult(val wash: ImageBitmap, val tint: Color)

internal val backdropWashCache = BoundedBitmapCache<BackdropWashResult>(BACKDROP_WASH_CACHE_SIZE)

internal fun coverWash(cover: ImageBitmap, width: Int, height: Int, radius: Int): ImageBitmap? = runCatching {
    if (width <= 0 || height <= 0) return@runCatching null
    val source = cover.asAndroidBitmap()
    if (source.isRecycled || source.width <= 0 || source.height <= 0) return@runCatching null
    val scaled = Bitmap.createScaledBitmap(source, width, height, true)
    val pixels = IntArray(width * height)
    scaled.getPixels(pixels, 0, width, 0, 0, width, height)
    if (scaled !== source) scaled.recycle()
    boxBlurArgb(pixels, width, height, radius)
    Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
}.getOrNull()

/**
 * 背景色晕：当前游戏封面的柔焦大图铺满书架区，上下淡出到页面背景，像 galgame 标题画面后面的 CG。
 * 跟着手指实时变化：翻页途中按位置在相邻两本的色晕之间混合，不等停稳才切换。没有封面的书用对应引擎色的
 * 柔和氛围光场铺满（与封面柔焦图同样的不透明色场结构），快速滑过有封面与无封面书籍之间始终连续过渡、不闪烁。
 */
@Composable
internal fun rememberBackdropWashResult(
    game: ScanGame?,
    tints: MutableMap<String, Color>,
): BackdropWashResult? {
    val coverUri = game?.coverUri ?: return null
    val cover by key(coverUri) { rememberCoverBitmap(coverUri) }
    val coverSnapshot = cover ?: return null
    val source = coverSnapshot.asAndroidBitmap().takeUnless { it.isRecycled } ?: return null
    val cached = remember(source) { backdropWashCache.getIfPresent(source) }
    val resolved = cached ?: key(source) {
        val computed by produceState<BackdropWashResult?>(initialValue = null) {
            value = withContext(Dispatchers.Default) {
                backdropWashCache.getOrCompute(source) {
                    coverWash(coverSnapshot, BACKDROP_WASH_WIDTH, BACKDROP_WASH_HEIGHT, 2)?.let { wash ->
                        BackdropWashResult(wash, shelfCoverTint(wash))
                    }
                }
            }
        }
        computed
    }
    val valid = resolved?.takeUnless { it.wash.asAndroidBitmap().isRecycled }
    if (valid != null) {
        SideEffect { tints[coverUri] = valid.tint }
    }
    return valid
}

internal const val BACKDROP_STATIC_THRESHOLD = 0.002f

internal enum class ShelfBackdropDrawMode {
    BaseStatic,
    NextStatic,
    Blend,
}

internal data class ShelfBackdropBlendSample(
    val mode: ShelfBackdropDrawMode,
    val fraction: Float,
)

/** 计算背景色晕基准页索引，钳制在有效书籍范围内，避免负偏移落到 -1。 */
internal fun shelfBackdropBaseIndex(position: Float, gameCount: Int): Int {
    if (gameCount <= 0 || !position.isFinite()) return 0
    return kotlin.math.floor(position).toInt().coerceIn(0, gameCount - 1)
}

/** 根据「与本轮已解析色晕绑定的基准页 [composedBase]」计算混合比例，避免跨整页瞬间读写脱节。 */
internal fun shelfBackdropFraction(
    position: Float,
    composedBase: Int,
    hasNext: Boolean,
): Float {
    if (!hasNext || !position.isFinite()) return 0f
    return (position - composedBase).coerceIn(0f, 1f)
}

internal fun shelfBackdropBlendSample(
    position: Float,
    composedBase: Int,
    hasNext: Boolean,
): ShelfBackdropBlendSample {
    val fraction = shelfBackdropFraction(position, composedBase, hasNext)
    return ShelfBackdropBlendSample(mode = shelfBackdropDrawMode(fraction, hasNext), fraction = fraction)
}

internal fun shelfBackdropDrawMode(fraction: Float, hasNext: Boolean): ShelfBackdropDrawMode = when {
    !hasNext || fraction <= BACKDROP_STATIC_THRESHOLD -> ShelfBackdropDrawMode.BaseStatic
    fraction >= 1f - BACKDROP_STATIC_THRESHOLD -> ShelfBackdropDrawMode.NextStatic
    else -> ShelfBackdropDrawMode.Blend
}

/**
 * 背景色晕：当前游戏封面的柔焦大图铺满书架区，上下淡出到页面背景。
 *
 * - 双页封面柔焦色带均已就绪时（常态 99%+ 帧）：在 CPU 预烘培垂直淡出遮罩的 18×96 4 槽位 Ring Buffer 中混合后
 *   通过单次 `drawBitmap` 直绘至主画布，消除每帧 `ComposeShader`/`BitmapShader` 重建、单图写冲突与全屏离屏 FBO；
 * - 任一页尚在异步解码或无封面时：自动降级为原双页叠层融合路径，视觉 100% 连续无闪烁。
 */
@Composable
internal fun ShelfBackdrop(
    pagerState: PagerState,
    games: List<ScanGame>,
    tints: MutableMap<String, Color>,
    modifier: Modifier = Modifier,
) {
    val alpha = ShelfBackdropAlpha
    val gameCount = games.size
    // 只在跨过整本时重组（换一对相邻的色晕）；混合比例在绘制/图层阶段读取，滑动途中不重组
    val baseState = remember(pagerState, gameCount) {
        derivedStateOf(structuralEqualityPolicy()) { shelfBackdropBaseIndex(pagerState.pagePosition(), gameCount) }
    }
    // 必须按值快照到本次组合的 Int，不能把 State 委托直接捕获进 draw/layer 闭包：
    // 否则布局阶段跨过整页但尚未重组的那一帧，base 会先跳 +1 而 baseBmp/nextBmp 还是旧一对，
    // 算出的 fraction 骤降到 0，从而单帧闪回上一本封面色晕。
    val base = baseState.value
    val baseGame = games.getOrNull(base)
    val nextGame = games.getOrNull(base + 1)
    val baseResolved = rememberBackdropWashResult(baseGame, tints)
    val nextResolved = rememberBackdropWashResult(nextGame, tints)
    val baseWash = baseResolved?.wash
    val nextWash = nextResolved?.wash
    val ring = remember { BackdropRingBuffer(BACKDROP_WASH_WIDTH, BACKDROP_MASK_HEIGHT) }
    val maskAlpha = remember {
        IntArray(BACKDROP_MASK_HEIGHT) { y ->
            val t = (y + 0.5f) / BACKDROP_MASK_HEIGHT
            val a = when {
                t <= 0.22f -> t / 0.22f
                t <= 0.62f -> 1f
                else -> (1f - t) / (1f - 0.62f)
            }
            (a.coerceIn(0f, 1f) * 255f).roundToInt()
        }
    }
    if (baseWash != null && (nextGame == null || nextWash != null)) {
        val baseBmp = baseWash.asAndroidBitmap()
        val nextBmp = nextWash?.asAndroidBitmap()
        Spacer(
            modifier
                .sinkBleedX()
                .drawWithCache {
                    val width = size.width
                    val height = size.height
                    if (width <= 0f || height <= 0f) {
                        return@drawWithCache onDrawBehind { }
                    }
                    val dstRect = RectF(0f, 0f, width, height)
                    val paint = android.graphics.Paint(
                        android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.DITHER_FLAG,
                    ).apply {
                        this.alpha = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
                    }
                    onDrawBehind {
                        if (baseBmp.isRecycled) return@onDrawBehind
                        val validNext = nextBmp?.takeUnless { it.isRecycled }
                        val fraction = shelfBackdropFraction(
                            position = pagerState.pagePosition(),
                            composedBase = base,
                            hasNext = validNext != null,
                        )
                        val drawBmp = when (shelfBackdropDrawMode(fraction, validNext != null)) {
                            ShelfBackdropDrawMode.BaseStatic -> ring.staticBitmap(baseBmp, maskAlpha, width, height)
                            ShelfBackdropDrawMode.NextStatic -> ring.staticBitmap(validNext ?: baseBmp, maskAlpha, width, height)
                            ShelfBackdropDrawMode.Blend -> ring.blendedBitmap(baseBmp, validNext ?: baseBmp, fraction, maskAlpha, width, height)
                        }
                        drawContext.canvas.nativeCanvas.drawBitmap(drawBmp, null, dstRect, paint)
                    }
                },
        )
        return
    }

    Box(
        modifier
            // 浮层升起、页面下沉时反向横向放大，背景色晕始终铺到屏幕两缘（不露出两边的空隙，见 sinkBleedX）
            .sinkBleedX()
            .graphicsLayer {
                this.alpha = alpha
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithCache {
                val mask = Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.22f to Color.Black,
                    0.62f to Color.Black,
                    1f to Color.Transparent,
                )
                onDrawWithContent {
                    drawContent()
                    drawRect(mask, blendMode = BlendMode.DstIn)
                }
            },
    ) {
        if (baseGame != null) {
            key(baseGame.uri) {
                ShelfBackdropWashFallback(
                    engineColor = baseGame.engine.coverColor(),
                    wash = baseWash,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (nextGame != null) {
            key(nextGame.uri) {
                ShelfBackdropWashFallback(
                    engineColor = nextGame.engine.coverColor(),
                    wash = nextWash,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            this.alpha = shelfBackdropFraction(
                                position = pagerState.pagePosition(),
                                composedBase = base,
                                hasNext = true,
                            )
                        },
                )
            }
        }
    }
}

internal const val BACKDROP_MASK_HEIGHT = 96

internal class BackdropRingBuffer(private val w: Int, private val h: Int) {
    private val count = w * h
    private val bitmaps = Array(4) { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }
    private var slotIdx = 0
    private val srcPixels = IntArray(BACKDROP_WASH_WIDTH * BACKDROP_WASH_HEIGHT)
    private val bufA = IntArray(count)
    private val bufB = IntArray(count)
    private val out = IntArray(count)
    private var cachedA: Bitmap? = null
    private var cachedAW = -1f
    private var cachedAH = -1f
    private var cachedB: Bitmap? = null
    private var cachedBW = -1f
    private var cachedBH = -1f
    private var lastBlendWeight = -1
    private var lastStaticBmp: Bitmap? = null
    private var lastStaticW = -1f
    private var lastStaticH = -1f

    private fun sampleCrop(src: Bitmap, dst: IntArray, dstW: Float, dstH: Float) {
        val srcW = src.width.coerceAtLeast(1)
        val srcH = src.height.coerceAtLeast(1)
        val px = if (srcW * srcH == srcPixels.size) srcPixels else IntArray(srcW * srcH)
        src.getPixels(px, 0, srcW, 0, 0, srcW, srcH)
        val scale = maxOf(dstW / srcW, dstH / srcH).coerceAtLeast(1e-4f)
        val dx = (dstW - srcW * scale) * 0.5f
        val dy = (dstH - srcH * scale) * 0.5f
        val maxX = (srcW - 1).coerceAtLeast(0)
        val maxY = (srcH - 1).coerceAtLeast(0)
        for (y in 0 until h) {
            val py = ((y + 0.5f) / h) * dstH
            val sy = ((py - dy) / scale - 0.5f).coerceIn(0f, maxY.toFloat())
            val y0 = sy.toInt()
            val y1 = (y0 + 1).coerceAtMost(maxY)
            val fy = ((sy - y0) * 256f).roundToInt().coerceIn(0, 256)
            val iy = 256 - fy
            val row0 = y0 * srcW
            val row1 = y1 * srcW
            val dstRow = y * w
            for (x in 0 until w) {
                val pxCoord = ((x + 0.5f) / w) * dstW
                val sx = ((pxCoord - dx) / scale - 0.5f).coerceIn(0f, maxX.toFloat())
                val x0 = sx.toInt()
                val x1 = (x0 + 1).coerceAtMost(maxX)
                val fx = ((sx - x0) * 256f).roundToInt().coerceIn(0, 256)
                val ix = 256 - fx
                val c00 = px[row0 + x0]
                val c10 = px[row0 + x1]
                val c01 = px[row1 + x0]
                val c11 = px[row1 + x1]
                val w00 = ix * iy
                val w10 = fx * iy
                val w01 = ix * fy
                val w11 = fx * fy
                val r = (((c00 ushr 16) and 0xFF) * w00 + ((c10 ushr 16) and 0xFF) * w10 +
                    ((c01 ushr 16) and 0xFF) * w01 + ((c11 ushr 16) and 0xFF) * w11) ushr 16
                val g = (((c00 ushr 8) and 0xFF) * w00 + ((c10 ushr 8) and 0xFF) * w10 +
                    ((c01 ushr 8) and 0xFF) * w01 + ((c11 ushr 8) and 0xFF) * w11) ushr 16
                val b = ((c00 and 0xFF) * w00 + (c10 and 0xFF) * w10 +
                    (c01 and 0xFF) * w01 + (c11 and 0xFF) * w11) ushr 16
                dst[dstRow + x] = (r shl 16) or (g shl 8) or b
            }
        }
    }

    fun staticBitmap(src: Bitmap, maskAlpha: IntArray, dstW: Float, dstH: Float): Bitmap {
        lastBlendWeight = -1
        if (lastStaticBmp === src && lastStaticW == dstW && lastStaticH == dstH) {
            return bitmaps[slotIdx]
        }
        val srcBuf = if (cachedB === src && cachedBW == dstW && cachedBH == dstH) {
            bufB
        } else {
            if (cachedA !== src || cachedAW != dstW || cachedAH != dstH) {
                sampleCrop(src, bufA, dstW, dstH)
                cachedA = src
                cachedAW = dstW
                cachedAH = dstH
            }
            bufA
        }
        for (y in 0 until h) {
            val aShift = maskAlpha[y] shl 24
            val rowStart = y * w
            for (x in 0 until w) {
                val idx = rowStart + x
                out[idx] = aShift or (srcBuf[idx] and 0x00FFFFFF)
            }
        }
        slotIdx = (slotIdx + 1) and 3
        val bmp = bitmaps[slotIdx]
        bmp.setPixels(out, 0, w, 0, 0, w, h)
        lastStaticBmp = src
        lastStaticW = dstW
        lastStaticH = dstH
        return bmp
    }

    fun blendedBitmap(a: Bitmap, b: Bitmap, fraction: Float, maskAlpha: IntArray, dstW: Float, dstH: Float): Bitmap {
        lastStaticBmp = null
        val sameA = cachedA === a && cachedAW == dstW && cachedAH == dstH
        val sameB = cachedB === b && cachedBW == dstW && cachedBH == dstH
        val weight = (fraction * 256f).roundToInt().coerceIn(0, 256)
        if (sameA && sameB && weight == lastBlendWeight) return bitmaps[slotIdx]
        lastBlendWeight = weight
        if (!sameA) {
            sampleCrop(a, bufA, dstW, dstH)
            cachedA = a
            cachedAW = dstW
            cachedAH = dstH
        }
        if (!sameB) {
            sampleCrop(b, bufB, dstW, dstH)
            cachedB = b
            cachedBW = dstW
            cachedBH = dstH
        }
        val inv = 256 - weight
        for (y in 0 until h) {
            val aShift = maskAlpha[y] shl 24
            val rowStart = y * w
            for (x in 0 until w) {
                val idx = rowStart + x
                val c0 = bufA[idx]
                val c1 = bufB[idx]
                val r = ((((c0 ushr 16) and 0xFF) * inv) + (((c1 ushr 16) and 0xFF) * weight)) shr 8
                val g = ((((c0 ushr 8) and 0xFF) * inv) + (((c1 ushr 8) and 0xFF) * weight)) shr 8
                val bl = (((c0 and 0xFF) * inv) + ((c1 and 0xFF) * weight)) shr 8
                out[idx] = aShift or (r shl 16) or (g shl 8) or bl
            }
        }
        slotIdx = (slotIdx + 1) and 3
        val bmp = bitmaps[slotIdx]
        bmp.setPixels(out, 0, w, 0, 0, w, h)
        return bmp
    }
}

@Composable
internal fun ShelfBackdropWashFallback(
    engineColor: Color,
    wash: ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    if (wash != null) {
        Image(bitmap = wash, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
    } else {
        ShelfEngineBackdrop(engineColor, modifier)
    }
}

/**
 * 无封面（及封面尚未解码好）时的背景氛围光场：按引擎色生成不透明的柔焦明暗层次，
 * 中上部书架身后亮起一团柔和主光、四周自然沉暗，与有封面时的 [coverWash] 色场亮度与空间感对齐。
 */
@Composable
internal fun ShelfEngineBackdrop(engineColor: Color, modifier: Modifier = Modifier) {
    val palette = remember(engineColor) { shelfEngineBackdropColors(engineColor) }
    Box(
        modifier.drawWithCache {
            val base = Brush.verticalGradient(
                0f to palette.top,
                0.48f to palette.mid,
                1f to palette.bottom,
            )
            val heroGlow = Brush.radialGradient(
                0f to palette.glow,
                0.52f to palette.glow.copy(alpha = 0.42f),
                1f to Color.Transparent,
                center = Offset(size.width * 0.5f, size.height * 0.38f),
                radius = maxOf(size.width, size.height) * 0.62f,
            )
            val sideGlow = Brush.radialGradient(
                0f to palette.accentGlow,
                1f to Color.Transparent,
                center = Offset(size.width * 0.18f, size.height * 0.28f),
                radius = size.width * 0.72f,
            )
            onDrawBehind {
                drawRect(base)
                drawRect(heroGlow)
                drawRect(sideGlow)
            }
        },
    )
}

internal class EngineBackdropPalette(
    val top: Color,
    val mid: Color,
    val bottom: Color,
    val glow: Color,
    val accentGlow: Color,
)

internal fun shelfEngineBackdropColors(engineColor: Color): EngineBackdropPalette {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(engineColor.toArgb(), hsv)
    val hue = hsv[0]
    val sat = hsv[1].coerceIn(0.18f, 0.78f)
    val value = hsv[2].coerceIn(0.45f, 0.82f)
    fun hsvColor(h: Float, s: Float, v: Float, alpha: Float = 1f): Color {
        val wrapped = ((h % 360f) + 360f) % 360f
        return Color(android.graphics.Color.HSVToColor(floatArrayOf(wrapped, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f)))).copy(alpha = alpha)
    }
    return EngineBackdropPalette(
        top = hsvColor(hue - 8f, sat * 0.82f, value * 0.78f),
        mid = hsvColor(hue, sat * 0.92f, value * 0.88f),
        bottom = hsvColor(hue + 10f, sat * 0.78f, value * 0.54f),
        glow = hsvColor(hue - 6f, (sat * 1.05f).coerceAtMost(0.86f), (value * 1.18f).coerceAtMost(0.95f), alpha = 0.85f),
        accentGlow = hsvColor(hue + 16f, sat * 0.85f, (value * 1.06f).coerceAtMost(0.9f), alpha = 0.35f),
    )
}

/**
 * 封面的主色：柔焦色带里按饱和度加权平均（鲜艳的部分说了算，灰白的背景不把颜色拉灰），再把饱和度略提、亮度拉到
 * 适合当光的范围；本来就是黑白灰的封面仍然是中性的光。
 */
internal fun shelfCoverTint(wash: ImageBitmap): Color {
    val bitmap = wash.asAndroidBitmap()
    if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return Color.White
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    val hsv = FloatArray(3)
    var red = 0.0
    var green = 0.0
    var blue = 0.0
    var total = 0.0
    for (pixel in pixels) {
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        android.graphics.Color.RGBToHSV(r, g, b, hsv)
        val weight = TINT_BASE_WEIGHT + hsv[1] * hsv[1] * hsv[2]
        red += r * weight
        green += g * weight
        blue += b * weight
        total += weight
    }
    if (total <= 0.0) return Color.White
    android.graphics.Color.RGBToHSV((red / total).toInt(), (green / total).toInt(), (blue / total).toInt(), hsv)
    hsv[1] = (hsv[1] * TINT_SATURATION_BOOST).coerceAtMost(TINT_MAX_SATURATION)
    hsv[2] = hsv[2].coerceIn(TINT_MIN_VALUE, TINT_MAX_VALUE)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/**
 * 书架下方的信息行：ADV 对话框，宽屏（≥ [WIDE_INFO_MIN_WIDTH]）时左边再放一张「我的书架」卡填上两侧空白。
 * 这一行只订阅允许显示的页，不直接跟随滚动途中的每一页。
 */
