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

/*
 * 书架全景「藏书阁」的立体几何、双形态排架（书脊 / 封面）、全员同步入柜/出柜编队动效。
 *
 * - 长按单排书架任意游戏盒进入藏书阁：屏幕内全部可见游戏盒组成飞行编队——「书脊」模式下大封面沿
 *   3D 装订轴顺滑合拢转正书脊、两侧书脊同步脱离斜轨，分波次滑入立体藏书柜对应槽位；「封面」模式下
 *   大封面摆正落架，两侧立脊空中 3D 翻开封面陈列于书柜搁板；
 * - 飞行替身拆分「底壳伸缩」与「1:1 等比非重叠字形交接」（单排书脊比例先淡出后再淡入藏书阁书脊比例），
 *   彻底杜绝拉伸压扁圆点与中段重字双影，也消除落位刹那描边闪跳；
 * - 进场零首帧透出（所有背景/边框在首帧前均保持透明）、退场严格限定单排视口内（不越界遮挡左侧导航栏）、
 *   落稳后再触发全壁封面色带解码。
 */

/** 藏书阁两种陈列形态：书脊立排（默认）/ 封面陈列。 */
internal enum class ShelfCatalogLayoutMode {
    SPINES,
    COVERS,
}

/** 藏书阁书脊立排每层可容纳书本数（由柜内层宽 ÷ (基准书脊宽 + 基准缝) 决定，书本靠左自然排布、不拉宽铺满）。 */
internal fun shelfCatalogVerticalColumns(widthDp: Dp): Int {
    val cabinetInset = shelfCatalogCabinetInset(widthDp)
    val innerWidth = (widthDp - cabinetInset * 2 - (CABINET_STILE_WIDTH + CABINET_INTERIOR_INSET) * 2)
        .coerceAtLeast(0.dp)
    val spineHeight = shelfCatalogSpineHeight(widthDp)
    val baseWidth = shelfCatalogSpineBaseWidth(spineHeight)
    val pitch = baseWidth + VERTICAL_SPINE_NOMINAL_GAP
    return (innerWidth / pitch).toInt().coerceAtLeast(1)
}

internal fun shelfCatalogCabinetInset(widthDp: Dp): Dp = if (widthDp < 460.dp) 10.dp else 14.dp

internal fun shelfCatalogSpineHeight(widthDp: Dp): Dp {
    val cabinetWidth = (widthDp - shelfCatalogCabinetInset(widthDp) * 2).coerceAtLeast(0.dp)
    return (cabinetWidth * SPINE_HEIGHT_TO_CABINET_RATIO).coerceIn(SPINE_MIN_HEIGHT, SPINE_MAX_HEIGHT)
}

internal fun shelfCatalogSpineBaseWidth(spineHeight: Dp): Dp = spineHeight * SPINE_WIDTH_TO_HEIGHT_RATIO

/** 藏书阁封面陈列每层书本容量（窄屏 3 本 ~ 平板横屏 8 本）。 */
internal fun shelfCatalogCoverColumns(widthDp: Dp): Int = when {
    widthDp < 480.dp -> 3
    widthDp < 580.dp -> 4
    widthDp < 740.dp -> 5
    widthDp < 980.dp -> 6
    widthDp < 1200.dp -> 7
    else -> 8
}

/** 藏书阁列表行模型。 */
internal sealed interface ShelfCatalogRowItem {
    val key: String

    data class SectionHeader(
        override val key: String,
        val engine: EngineType,
        val count: Int,
    ) : ShelfCatalogRowItem

    data class VerticalTier(
        override val key: String,
        val tierIndex: Int,
        val games: List<ScanGame>,
        val startIndex: Int,
        val rowGridIndex: Int,
    ) : ShelfCatalogRowItem

    data class CoverTier(
        override val key: String,
        val tierIndex: Int,
        val games: List<ScanGame>,
        val startIndex: Int,
        val rowGridIndex: Int,
    ) : ShelfCatalogRowItem
}

/** 共用的按引擎分架/平铺切分构建器，避免竖排书脊与封面陈列重复维护分段逻辑。 */
internal inline fun buildTieredCatalogRows(
    games: List<ScanGame>,
    columns: Int,
    groupByEngine: Boolean,
    sectionPrefix: String,
    tierPrefix: String,
    crossinline createTier: (key: String, tierIndex: Int, slice: List<ScanGame>, startIndex: Int, rowGridIndex: Int) -> ShelfCatalogRowItem,
): List<ShelfCatalogRowItem> {
    if (games.isEmpty()) return emptyList()
    val cols = columns.coerceAtLeast(1)
    val rows = ArrayList<ShelfCatalogRowItem>(games.size / cols + 4)
    val multipleEngines = groupByEngine && games.mapTo(HashSet()) { it.engine }.size >= 2
    if (!multipleEngines) {
        var idx = 0
        var tier = 0
        while (idx < games.size) {
            val end = (idx + cols).coerceAtMost(games.size)
            val slice = games.subList(idx, end)
            rows += createTier("${tierPrefix}_${tier}_${slice.first().uri}", tier, slice, idx, tier)
            tier++
            idx = end
        }
        return rows
    }
    var globalIndex = 0
    var tier = 0
    var sectionStart = 0
    while (sectionStart < games.size) {
        val engine = games[sectionStart].engine
        var sectionEnd = sectionStart + 1
        while (sectionEnd < games.size && games[sectionEnd].engine == engine) {
            sectionEnd++
        }
        rows += ShelfCatalogRowItem.SectionHeader(
            key = "${sectionPrefix}_${engine.name}_$sectionStart",
            engine = engine,
            count = sectionEnd - sectionStart,
        )
        var cursor = sectionStart
        while (cursor < sectionEnd) {
            val end = (cursor + cols).coerceAtMost(sectionEnd)
            val slice = games.subList(cursor, end)
            rows += createTier(
                "${tierPrefix}_${engine.name}_${tier}_${slice.first().uri}",
                tier,
                slice,
                globalIndex,
                tier,
            )
            globalIndex += slice.size
            tier++
            cursor = end
        }
        sectionStart = sectionEnd
    }
    return rows
}

/** 按竖排书脊方式切分藏书阁层级。 */
internal fun buildShelfCatalogVerticalRows(
    games: List<ScanGame>,
    columns: Int,
    groupByEngine: Boolean,
): List<ShelfCatalogRowItem> = buildTieredCatalogRows(
    games = games,
    columns = columns,
    groupByEngine = groupByEngine,
    sectionPrefix = "vsec",
    tierPrefix = "vtier",
) { key, tierIndex, slice, startIndex, rowGridIndex ->
    ShelfCatalogRowItem.VerticalTier(key, tierIndex, slice, startIndex, rowGridIndex)
}

/** 按封面陈列方式切分藏书阁搁板层级。 */
internal fun buildShelfCatalogCoverRows(
    games: List<ScanGame>,
    columns: Int,
    groupByEngine: Boolean,
): List<ShelfCatalogRowItem> = buildTieredCatalogRows(
    games = games,
    columns = columns,
    groupByEngine = groupByEngine,
    sectionPrefix = "csec",
    tierPrefix = "ctier",
) { key, tierIndex, slice, startIndex, rowGridIndex ->
    ShelfCatalogRowItem.CoverTier(key, tierIndex, slice, startIndex, rowGridIndex)
}

/**
 * 藏书阁首屏 / 换批后要对准的那一本：[uri] 仍在结果里就用它，否则取最近玩过的一本，再否则第一本
 * （与书架的 [shelfFocusPage] 同一口径）。结果为空返回 null。
 */
internal fun shelfCatalogFocusUri(games: List<ScanGame>, uri: String?): String? =
    games.getOrNull(shelfFocusPage(games, uri))?.uri

/** 定位包含 [uri] 的搁板行下标（若无匹配则返回 -1）。 */
internal fun findShelfCatalogAnchorRow(rows: List<ShelfCatalogRowItem>, uri: String?): Int {
    if (uri.isNullOrBlank()) return -1
    return rows.indexOfFirst { row ->
        when (row) {
            is ShelfCatalogRowItem.VerticalTier -> row.games.any { it.uri == uri }
            is ShelfCatalogRowItem.CoverTier -> row.games.any { it.uri == uri }
            is ShelfCatalogRowItem.SectionHeader -> false
        }
    }
}

internal enum class ShelfCatalogReflow { NONE, RESET_TOP, KEEP_CENTER }

internal fun shelfCatalogReflow(
    previous: GameLibraryConditions?,
    current: GameLibraryConditions,
    columnsChanged: Boolean,
): ShelfCatalogReflow = when {
    previous == null -> ShelfCatalogReflow.NONE
    previous.engineFilter != current.engineFilter || previous.playedFilter != current.playedFilter ->
        ShelfCatalogReflow.RESET_TOP
    previous.sortMode != current.sortMode || columnsChanged -> ShelfCatalogReflow.KEEP_CENTER
    else -> ShelfCatalogReflow.NONE
}

/**
 * 计算书架打开时的首屏滚动起始行：
 * - 若锚点行紧跟在引擎章节横梁之后，从该横梁起始，保证章节标题与锚点行完整置于顶部视野；
 * - 若视口可舒适容纳 3 层及以上，向上多露 1 层让锚点居中、上下邻书皆可参与飞入编队；
 * - 矮视口（≤ 2 层）直接从锚点行起始，绝不把被长按的主角挤出视口下沿。
 */
internal fun shelfCatalogInitialRow(
    rows: List<ShelfCatalogRowItem>,
    anchorUri: String?,
    visibleTiersHint: Int,
): Int {
    val anchor = findShelfCatalogAnchorRow(rows, anchorUri)
    if (anchor <= 0) return 0
    if (rows[anchor - 1] is ShelfCatalogRowItem.SectionHeader) return anchor - 1
    return if (visibleTiersHint >= 3) (anchor - 1).coerceAtLeast(0) else anchor
}

/** 定位包含 [uri] 的书格在网格中的逻辑行列坐标 `(rowGridIndex, colIndex)`。 */
internal fun findShelfCatalogGridCoord(rows: List<ShelfCatalogRowItem>, uri: String?): Pair<Int, Int>? {
    if (uri.isNullOrBlank()) return null
    for (row in rows) {
        when (row) {
            is ShelfCatalogRowItem.VerticalTier -> {
                val col = row.games.indexOfFirst { it.uri == uri }
                if (col >= 0) return row.rowGridIndex to col
            }
            is ShelfCatalogRowItem.CoverTier -> {
                val col = row.games.indexOfFirst { it.uri == uri }
                if (col >= 0) return row.rowGridIndex to col
            }
            is ShelfCatalogRowItem.SectionHeader -> Unit
        }
    }
    return null
}

/** 周围书格径向波纹进度。 */
internal fun shelfCatalogCascadeProgress(master: Float, gridDistance: Float): Float {
    val m = master.coerceIn(0f, 1f)
    if (m <= 0f) return 0f
    if (m >= 1f) return 1f
    val delay = (gridDistance.coerceAtLeast(0f) * CATALOG_CASCADE_STEP).coerceAtMost(CATALOG_CASCADE_MAX_DELAY)
    val span = (1f - delay).coerceAtLeast(0.32f)
    val t = ((m - delay) / span).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** 按 uri（可选混入相邻 uri 与盐值）确定性生成 `[0f, 1f]` 浮点值。 */
internal fun uriUnitFloat(primary: String, secondary: String = "", salt: Int = 0): Float {
    var h = FNV1A_OFFSET_BASIS xor salt
    for (i in 0 until primary.length) {
        h = (h xor primary[i].code) * FNV1A_PRIME
    }
    if (secondary.isNotEmpty()) {
        h = (h xor 0xff) * FNV1A_PRIME
        for (i in 0 until secondary.length) {
            h = (h xor secondary[i].code) * FNV1A_PRIME
        }
    }
    h = h xor (h ushr 16)
    h *= MURMUR_C1
    h = h xor (h ushr 13)
    h *= MURMUR_C2
    h = h xor (h ushr 16)
    return ((h ushr 16) and 0xffff) / 65535f
}

/** 竖排每本书高矮起伏比例：与书架主视图 [shelfBookTrait] 同源派生，高矮倾向一致、幅度克制（0.88~1.0）。 */
/** 书脊立排里最矮的书相对最高的书的高度比例（排字按它留空间，见 ShelfCatalogVerticalSpineFace）。 */
internal val SHELF_CATALOG_MIN_SPINE_HEIGHT_FACTOR: Float get() = 1f - SPINE_HEIGHT_VARIANCE

internal fun shelfCatalogSpineHeightFactor(uri: String): Float {
    val trait = shelfBookTrait(uri)
    val t = ((1f - trait.sizeScale) / MAIN_SHELF_SIZE_VARIANCE).coerceIn(0f, 1f)
    return 1f - t * SPINE_HEIGHT_VARIANCE
}

/** 竖排每本书书脊厚薄系数（0.88~1.12，按 uri 确定性派生，与高度独立混洗）。 */
internal fun shelfCatalogSpineThicknessFactor(uri: String): Float {
    val u = uriUnitFloat(uri)
    return SPINE_MIN_THICKNESS_FACTOR + u * (SPINE_MAX_THICKNESS_FACTOR - SPINE_MIN_THICKNESS_FACTOR)
}

/** 竖排相邻两本书之间的缝宽（dp，1.0~4.0dp 按 uri 确定性变化）。 */
internal fun shelfCatalogSpineGapDp(leftUri: String, rightUri: String = ""): Float {
    val u = uriUnitFloat(leftUri, rightUri, SPINE_GAP_SALT)
    return SPINE_MIN_GAP_DP + u * (SPINE_MAX_GAP_DP - SPINE_MIN_GAP_DP)
}

/** 竖排少数书（约 1/5）向内略收一点的绘制微调：书底略抬、整本略暗，让一排书不显得过度整齐划一。 */
internal data class ShelfCatalogSpineRecess(
    val liftDp: Float,
    val shadeAlpha: Float,
) {
    companion object {
        val None = ShelfCatalogSpineRecess(0f, 0f)
    }
}

internal fun shelfCatalogSpineRecess(uri: String): ShelfCatalogSpineRecess {
    val u = uriUnitFloat(uri, salt = SPINE_RECESS_SALT)
    if (u >= SPINE_RECESS_SHARE) return ShelfCatalogSpineRecess.None
    val t = ((SPINE_RECESS_SHARE - u) / SPINE_RECESS_SHARE).coerceIn(0f, 1f)
    return ShelfCatalogSpineRecess(
        liftDp = SPINE_RECESS_MIN_LIFT_DP + t * (SPINE_RECESS_MAX_LIFT_DP - SPINE_RECESS_MIN_LIFT_DP),
        shadeAlpha = SPINE_RECESS_MIN_SHADE + t * (SPINE_RECESS_MAX_SHADE - SPINE_RECESS_MIN_SHADE),
    )
}

/** 封面陈列轻微的高矮差异（与书架主视图同一高矮倾向，幅度克制以保持网格整齐）。 */
internal fun shelfCatalogCoverHeightFactor(uri: String): Float {
    val trait = shelfBookTrait(uri)
    val t = ((1f - trait.sizeScale) / MAIN_SHELF_SIZE_VARIANCE).coerceIn(0f, 1f)
    return 1f - t * COVER_HEIGHT_VARIANCE
}

/** 为藏书阁「书脊立排」单层计算各相邻书本之间的像素缝宽（长度为 `(uris.size - 1).coerceAtLeast(0)`）。 */
internal fun allocateShelfCatalogSpineGapsPx(
    uris: List<String>,
    density: Float,
): List<Int> {
    if (uris.size <= 1 || density <= 0f) return emptyList()
    return List(uris.size - 1) { i ->
        (shelfCatalogSpineGapDp(uris[i], uris[i + 1]) * density).roundToInt().coerceAtLeast(1)
    }
}

/**
 * 为藏书阁「书脊立排」单层分配各本的像素宽度：
 * 每本书保留自然厚度（`baseCellWidthPx * factor`）靠左排布、不为了铺满整层而拉宽，层末空位自然留白；
 * 仅当整层自然宽加缝宽（及未满层末本斜倚余量）超出柜内可用宽度 [innerWidthPx] 时才按比例微收，防止越出柜柱。
 */
internal fun allocateShelfCatalogSpineWidths(
    uris: List<String>,
    maxColumns: Int,
    baseCellWidthPx: Float,
    innerWidthPx: Int,
    gapsSumPx: Int,
    trailingLeanReservePx: Float = 0f,
): List<Int> {
    val n = uris.size
    if (n == 0) return emptyList()
    if (maxColumns <= 0 || innerWidthPx <= 0 || baseCellWidthPx <= 0f) {
        return List(n) { 0 }
    }
    val rawWidths = FloatArray(n) { baseCellWidthPx * shelfCatalogSpineThicknessFactor(uris[it]) }
    val reserve = if (n in 2 until maxColumns) trailingLeanReservePx.coerceAtLeast(0f).roundToInt() else 0
    val budgetPx = (innerWidthPx - gapsSumPx - reserve).coerceAtLeast(n)
    val naturalRounded = IntArray(n) { rawWidths[it].roundToInt().coerceAtLeast(1) }
    if (naturalRounded.sum() <= budgetPx) {
        return naturalRounded.toList()
    }
    val rawSum = rawWidths.sum()
    val scale = if (rawSum > 0f) budgetPx.toFloat() / rawSum else 1f
    val scaled = FloatArray(n) { rawWidths[it] * scale }
    val minPerItem = if (budgetPx >= n) 1 else 0
    val out = IntArray(n)
    var cumFloat = 0f
    var cumInt = 0
    for (i in 0 until n) {
        cumFloat += scaled[i]
        val desiredCum = if (i == n - 1) {
            budgetPx
        } else {
            cumFloat.roundToInt().coerceAtMost(budgetPx - minPerItem * (n - 1 - i))
        }
        val w = (desiredCum - cumInt).coerceAtLeast(minPerItem)
        out[i] = w
        cumInt += w
    }
    return out.toList()
}

/** 竖排未满层末尾那本书自然向左靠在前一本肩上的斜倚角度（度），右下角微抬不刺穿搁板。 */
internal fun shelfCatalogEndBookLeanDegrees(
    colIndex: Int,
    tierCount: Int,
    maxColumns: Int,
    isCurrent: Boolean,
): Float {
    if (isCurrent || tierCount <= 1 || tierCount >= maxColumns || colIndex != tierCount - 1) return 0f
    return -6.5f
}

/** 竖排末本斜倚时底部中心向右微移的像素量，使书脊顶部刚好轻靠在前一本肩上而底角不插进邻书。 */
internal fun shelfCatalogEndBookLeanShiftPx(
    leanDegrees: Float,
    bookHeightPx: Float,
    bookWidthPx: Float,
): Float {
    if (leanDegrees >= -0.05f || bookHeightPx <= 0f || bookWidthPx <= 0f) return 0f
    val rad = Math.toRadians(abs(leanDegrees).toDouble())
    return (bookHeightPx * sin(rad).toFloat() * 0.72f).coerceAtMost(bookWidthPx * 0.42f)
}

/**
 * 校验藏书阁列表中的书格是否处于 [ShelfCatalogWall] 可视视口之内，防止在列表滚动或靠后锚点处
 * 仅底部文字露出一丝、本体已被裁切在顶部检索台下方的书进入全屏飞行编队而浮现于检索栏上方。
 */
internal fun isShelfCatalogSlotInViewport(
    slotRect: Rect,
    viewport: Rect,
    allowPartial: Boolean = false,
    tolerancePx: Float = 6f,
): Boolean {
    if (viewport.width <= 0f || viewport.height <= 0f) return true
    if (slotRect.width <= 0f || slotRect.height <= 0f) return false
    if (!allowPartial) {
        return slotRect.top >= viewport.top - tolerancePx &&
            slotRect.bottom <= viewport.bottom + tolerancePx &&
            slotRect.left >= viewport.left - tolerancePx &&
            slotRect.right <= viewport.right + tolerancePx
    }
    val overlapY = (min(slotRect.bottom, viewport.bottom) - maxOf(slotRect.top, viewport.top)).coerceAtLeast(0f)
    return overlapY >= slotRect.height * 0.35f &&
        slotRect.top >= viewport.top - slotRect.height * 0.45f
}
