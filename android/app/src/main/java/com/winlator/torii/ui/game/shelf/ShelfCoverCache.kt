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

internal fun shelfCoverMipLevel(yaw: Float): Int {
    val squeeze = kotlin.math.cos(abs(yaw)).coerceIn(0.02f, 1f)
    return kotlin.math.floor(kotlin.math.log2(1f / squeeze)).toInt().coerceIn(0, SHELF_COVER_MIPS)
}

internal const val SHELF_COVER_MIPS = 3
internal const val SHELF_COVER_MIP_CACHE_SIZE = 48
internal const val SPINE_WASH_CACHE_SIZE = 160
internal const val BACKDROP_WASH_CACHE_SIZE = 64

/** 有界弱键 LRU 位图缓存：按 Bitmap 对象身份缓存并自动驱逐已回收/最久未用条目，同时去重同 key 并发后台计算。 */
internal class BoundedBitmapCache<V : Any>(private val maxEntries: Int) {
    private class Key(bitmap: Bitmap) {
        private val ref = WeakReference(bitmap)
        private val hash = System.identityHashCode(bitmap)

        val isDead: Boolean get() = ref.get()?.isRecycled != false

        override fun hashCode(): Int = hash

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Key) return false
            val mine = ref.get() ?: return false
            val theirs = other.ref.get() ?: return false
            return mine === theirs
        }
    }

    private val lock = Any()
    private val entries = object : LinkedHashMap<Key, V>(maxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, V>?): Boolean = size > maxEntries
    }
    private val inFlight = HashMap<Key, CompletableDeferred<V?>>()

    private fun pruneDeadLocked() {
        val it = entries.entries.iterator()
        while (it.hasNext()) {
            if (it.next().key.isDead) it.remove()
        }
    }

    fun getIfPresent(bitmap: Bitmap): V? {
        if (bitmap.isRecycled) return null
        val key = Key(bitmap)
        return synchronized(lock) {
            pruneDeadLocked()
            entries[key]
        }
    }

    suspend fun getOrCompute(bitmap: Bitmap, compute: () -> V?): V? {
        if (bitmap.isRecycled) return null
        val key = Key(bitmap)
        val existing: CompletableDeferred<V?>?
        val created: CompletableDeferred<V?>?
        synchronized(lock) {
            pruneDeadLocked()
            entries[key]?.let { return it }
            existing = inFlight[key]
            if (existing != null) {
                created = null
            } else {
                created = CompletableDeferred()
                inFlight[key] = created
            }
        }
        if (existing != null) return existing.await()
        val result = try {
            if (bitmap.isRecycled) null else compute()
        } catch (t: Throwable) {
            synchronized(lock) { inFlight.remove(key) }
            created!!.complete(null)
            throw t
        }
        synchronized(lock) {
            inFlight.remove(key)
            if (result != null && !bitmap.isRecycled) {
                entries[key] = result
            }
        }
        created!!.complete(result)
        return result
    }
}

internal val shelfCoverMipCache = BoundedBitmapCache<List<ImageBitmap>>(SHELF_COVER_MIP_CACHE_SIZE)

/** 这张封面的横向预缩链（后台生成并按位图缓存；还没好时为 null，先用原图）。 */
@Composable
internal fun rememberShelfCoverMips(cover: ImageBitmap): List<ImageBitmap>? {
    val source = cover.asAndroidBitmap()
    if (source.isRecycled) return null
    val cached = remember(source) { shelfCoverMipCache.getIfPresent(source) }
    if (cached != null) return cached
    val computed by key(source) {
        produceState<List<ImageBitmap>?>(initialValue = null) {
            value = withContext(Dispatchers.Default) {
                shelfCoverMipCache.getOrCompute(source) { buildShelfCoverMips(source) }
            }
        }
    }
    return computed
}

internal fun buildShelfCoverMips(source: Bitmap): List<ImageBitmap>? = runCatching {
    if (source.isRecycled) return@runCatching null
    val chain = ArrayList<ImageBitmap>(SHELF_COVER_MIPS)
    var previous = source
    repeat(SHELF_COVER_MIPS) {
        if (previous.isRecycled) return@repeat
        val width = previous.width / 2
        if (width < 8 || previous.height <= 0) return@repeat
        // 恰好缩一半的双线性 = 横向相邻两个像素取平均，没有漏采
        val next = Bitmap.createScaledBitmap(previous, width, previous.height, true)
        chain += next.asImageBitmap()
        previous = next
    }
    chain.takeIf { it.isNotEmpty() }
}.getOrNull()

/** 画封面：与 `ContentScale.Crop` 一样铺满裁切；[level] 为 k（≥ 1）时用第 k 档横向预缩的图，没有预缩链或 [level] 为 0 时用原图。 */
internal fun Modifier.shelfCoverMipped(base: ImageBitmap, mips: List<ImageBitmap>?, level: State<Int>?): Modifier =
    drawWithCache {
        val bw = base.width
        val bh = base.height
        if (bw <= 0 || bh <= 0 || size.width <= 0f || size.height <= 0f) {
            return@drawWithCache onDrawBehind { }
        }
        val rect = shelfCoverCropRect(bw, bh, size.width, size.height)
        val dstOffset = androidx.compose.ui.unit.IntOffset(rect.left.roundToInt(), rect.top.roundToInt())
        val dstSize = androidx.compose.ui.unit.IntSize(rect.width.roundToInt(), rect.height.roundToInt())
        onDrawBehind {
            if (base.asAndroidBitmap().isRecycled) return@onDrawBehind
            val k = if (mips == null || level == null) 0 else level.value.coerceIn(0, mips.size)
            val chosen = if (k == 0 || mips == null) base else mips[k - 1]
            val bitmap = if (chosen.asAndroidBitmap().isRecycled) base else chosen
            if (bitmap.asAndroidBitmap().isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
                return@onDrawBehind
            }
            // 铺满裁切的尺寸与偏移一律按**原图**的宽高比算：预缩图只是横向更窄的同一张图，画进同一个目标矩形里自然被横向拉回原样；
            // 若按预缩图自己的宽高比算，铺满裁切会多裁掉一大块并把剩下的竖向放大——侧转的封面就成了一条条竖向拉长的条纹
            clipRect {
                drawImage(
                    image = bitmap,
                    dstOffset = dstOffset,
                    dstSize = dstSize,
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.Low,
                )
            }
        }
    }

/** 一张 [srcWidth]×[srcHeight] 的封面铺满 [dstWidth]×[dstHeight] 并居中裁切（等同 `ContentScale.Crop`）时，图片落在目标里的矩形。 */
internal fun shelfCoverCropRect(srcWidth: Int, srcHeight: Int, dstWidth: Float, dstHeight: Float): androidx.compose.ui.geometry.Rect {
    val scale = maxOf(dstWidth / srcWidth, dstHeight / srcHeight)
    val w = srcWidth * scale
    val h = srcHeight * scale
    val left = (dstWidth - w) / 2f
    val top = (dstHeight - h) / 2f
    return androidx.compose.ui.geometry.Rect(left, top, left + w, top + h)
}

/**
 * 上次游玩的那一本：书签只挂在它身上（封面、翻开的书页、藏书阁的书脊都一样），不再给每部玩过的游戏都挂一根。
 * 由游戏页按全部游戏（不受筛选影响）算出后经 [LocalShelfLastPlayedUri] 提供；一部都没玩过时为 null。
 */
internal fun shelfLastPlayedUri(games: List<ScanGame>): String? =
    games.maxByOrNull { it.openTime }?.takeIf { it.openTime > 0L }?.uri

internal val LocalShelfLastPlayedUri = androidx.compose.runtime.compositionLocalOf<String?> { null }

/** 这部游戏是不是上次游玩的那一本。 */
@Composable
internal fun isShelfLastPlayed(game: ScanGame): Boolean = LocalShelfLastPlayedUri.current == game.uri

/**
 * 封面上的书签丝带（上次游玩的那一本）：一条细细的小丝带从封面上缘垂下，宽 [width]、长约 2.7 倍宽，燕尾收口，
 * 离右缘一成左右；绸面横向一抹微光、顶端压一道折痕、两侧各一线锁边，下面垂一点贴身软影，色取 [color] 压暗一些——
 * 小而静，不抢封面，也不遮封面上的画面和字。
 */
