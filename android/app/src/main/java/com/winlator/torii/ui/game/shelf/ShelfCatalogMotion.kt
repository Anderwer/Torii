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

@Stable
internal class ShelfCatalogMotion(
    private val scope: CoroutineScope,
    val enhanced: Boolean,
    private val stage: ShelfCatalogStage,
    private val initialAnchorUri: String?,
    initialLayoutMode: ShelfCatalogLayoutMode = ShelfCatalogLayoutMode.SPINES,
) {
    val progress = Animatable(if (enhanced) 0f else 1f)
    private val troupeFlight = Animatable(0f)
    private val returnFlight = Animatable(0f)
    val troupePresence = Animatable(1f)
    val pullOffset = Animatable(0f)

    internal val heroDecodeTier: CoverDecodeTier get() = stage.heroDecodeTier

    var layoutMode by mutableStateOf(initialLayoutMode)
        private set

    var layoutRevision by mutableIntStateOf(0)
        private set

    var hasEntered by mutableStateOf(!enhanced)
        private set

    var activeTroupe by mutableStateOf<List<ShelfCatalogBookFlight>>(emptyList())
        private set

    private val initialShelfOrigins: List<ShelfCatalogBookOrigin> = if (enhanced) stage.visibleOrigins() else emptyList()
    private val initialShelfSize = stage.stageSize()

    var hiddenSlotUris by mutableStateOf(
        if (enhanced) {
            (listOfNotNull(initialAnchorUri) + initialShelfOrigins.map { it.uri }).toSet()
        } else {
            emptySet()
        },
    )
        private set

    var anchorCoord by mutableStateOf<Pair<Int, Int>?>(null)
        internal set

    var overlayOrigin by mutableStateOf(Offset.Zero)

    var wallViewport by mutableStateOf(Rect.Zero)

    var closing by mutableStateOf(false)
        private set

    internal var dismissAction: (() -> Unit)? = null
    internal var currentAnchorGame: ScanGame? = null
    internal var currentFocusUri: String? = initialAnchorUri
    internal var allGamesSnapshot: List<ScanGame> = emptyList()
    internal var filteredGamesSnapshot: List<ScanGame> = emptyList()

    private var delivered = false
    private var interrupting = false
    private var transitionJob: Job? = null
    private var exitFocusToken: Int? = null
    private var reversingEntry = false
    /** 书格登记按（书、陈列方式）分开记：切换陈列时新旧两面书柜同时在组合，同一本书在两面里各有自己的位置，互不覆盖。 */
    private data class SlotKey(val uri: String, val mode: ShelfCatalogLayoutMode)

    private val slotPlacements = HashMap<SlotKey, CatalogSlotPlacement>()
    private var slotPlacementVersion by mutableIntStateOf(0)
    private val tierPlacements = HashMap<Pair<ShelfCatalogLayoutMode, Int>, LayoutCoordinates>()
    private val indexLookup = HashMap<String, Int>()
    private val registeredTierPeeks = HashSet<ShelfCatalogTierPeekState>()
    private var activePeekingTier: ShelfCatalogTierPeekState? = null

    internal val isSpinePeeking: Boolean
        get() = activePeekingTier != null

    internal fun registerTierPeek(state: ShelfCatalogTierPeekState) {
        registeredTierPeeks.add(state)
    }

    internal fun unregisterTierPeek(state: ShelfCatalogTierPeekState) {
        registeredTierPeeks.remove(state)
        if (activePeekingTier === state) activePeekingTier = null
    }

    internal fun notifyTierPeekActive(state: ShelfCatalogTierPeekState, active: Boolean) {
        if (active) {
            val previous = activePeekingTier
            if (previous != null && previous !== state) {
                previous.resetImmediately()
            }
            activePeekingTier = state
        } else if (activePeekingTier === state) {
            activePeekingTier = null
        }
    }

    /** 立即无动画复位所有层上的书脊翻看状态（关藏书阁 / 切换陈列 / 列表滚动 / 筛选变化前调用）。 */
    internal fun resetSpinePeekImmediately() {
        activePeekingTier = null
        if (registeredTierPeeks.isEmpty()) return
        for (state in registeredTierPeeks.toList()) {
            state.resetImmediately()
        }
    }

    fun interact(): Boolean {
        if (closing) {
            MotionHaptics.perform(MotionHaptics.Kind.Reject)
            return false
        }
        return true
    }

    fun syncCatalogGames(filtered: List<ScanGame>, all: List<ScanGame>) {
        val batchChanged = filteredGamesSnapshot.isNotEmpty() && (
            filtered.size != filteredGamesSnapshot.size ||
                filtered.indices.any { filtered[it].uri != filteredGamesSnapshot[it].uri }
            )
        if (filteredGamesSnapshot.isNotEmpty() && filtered != filteredGamesSnapshot) {
            resetSpinePeekImmediately()
        }
        if (batchChanged && morphing) {
            finishMorphNow()
        }
        filteredGamesSnapshot = filtered
        allGamesSnapshot = all
        indexLookup.clear()
        for (i in filtered.indices) {
            indexLookup[filtered[i].uri] = i
        }
    }

    private fun gameByUri(uri: String): ScanGame? =
        filteredGamesSnapshot.firstOrNull { it.uri == uri } ?: allGamesSnapshot.firstOrNull { it.uri == uri }

    private fun spineIndexOf(uri: String): Int =
        indexLookup[uri] ?: allGamesSnapshot.indexOfFirst { it.uri == uri }.coerceAtLeast(0)

    fun placeTier(layoutMode: ShelfCatalogLayoutMode, rowGridIndex: Int, coords: LayoutCoordinates) {
        tierPlacements[layoutMode to rowGridIndex] = coords
    }

    fun placeSlot(
        uri: String,
        rowGridIndex: Int,
        colIndex: Int,
        layoutMode: ShelfCatalogLayoutMode,
        coords: LayoutCoordinates,
        leanDegrees: Float = 0f,
    ) {
        val previous = slotPlacements.put(
            SlotKey(uri, layoutMode),
            CatalogSlotPlacement(rowGridIndex, colIndex, layoutMode, coords, leanDegrees),
        )
        if (previous?.coords !== coords) slotPlacementVersion++
        if (uri == initialAnchorUri && anchorCoord == null) {
            anchorCoord = rowGridIndex to colIndex
        }
    }

    fun forgetSlot(uri: String, layoutMode: ShelfCatalogLayoutMode) {
        if (slotPlacements.remove(SlotKey(uri, layoutMode)) != null) slotPlacementVersion++
    }

    private fun snapshotVisibleSlots(
        allowPartialUri: String? = null,
        mode: ShelfCatalogLayoutMode = layoutMode,
        /** 只露出一部分的书也算（陈列切换的变形要带上它们，不然它们要等变形放完才冒出来）。 */
        includePartial: Boolean = false,
        viewport: Rect = wallViewport,
    ): Map<String, CatalogSlotSnapshot> {
        val map = HashMap<String, CatalogSlotSnapshot>(slotPlacements.size)
        val density = stage.stageDensity
        for ((key, p) in slotPlacements) {
            if (key.mode != mode) continue
            val uri = key.uri
            val coords = p.coords.takeIf { it.isAttached } ?: continue
            if (coords.size.width <= 0 || coords.size.height <= 0) continue
            var tl = coords.localToScreen(Offset.Zero)
            var br = coords.localToScreen(Offset(coords.size.width.toFloat(), coords.size.height.toFloat()))
            // 剥除所在书架层入场缩放（0.95 -> 1）与纵向位移，始终得到 progress = 1f 时的精确静态槽位矩形
            val tierCoords = tierPlacements[p.layoutMode to p.rowGridIndex]?.takeIf { it.isAttached }
            if (tierCoords != null && tierCoords.size.width > 0 && tierCoords.size.height > 0) {
                val tx = shelfCatalogTierTransform(this, p.rowGridIndex, density)
                if (tx.scale > 0.01f && (tx.scale != 1f || tx.translationY != 0f)) {
                    val center = tierCoords.localToScreen(
                        Offset(tierCoords.size.width * 0.5f, tierCoords.size.height * 0.5f),
                    )
                    tl = Offset(
                        x = center.x + (tl.x - center.x) / tx.scale,
                        y = center.y + (tl.y - tx.translationY - center.y) / tx.scale,
                    )
                    br = Offset(
                        x = center.x + (br.x - center.x) / tx.scale,
                        y = center.y + (br.y - tx.translationY - center.y) / tx.scale,
                    )
                }
            }
            val rect = Rect(
                min(tl.x, br.x),
                min(tl.y, br.y),
                maxOf(tl.x, br.x).coerceAtLeast(min(tl.x, br.x) + 1f),
                maxOf(tl.y, br.y).coerceAtLeast(min(tl.y, br.y) + 1f),
            )
            val visible = if (includePartial) {
                // 与视口有交叠就算（露出一小条也带上），变形卡片在视口里裁切
                viewport.width <= 0f || viewport.height <= 0f || rect.overlaps(viewport)
            } else {
                isShelfCatalogSlotInViewport(rect, viewport, allowPartial = (uri == allowPartialUri))
            }
            if (!visible) continue
            map[uri] = CatalogSlotSnapshot(rect, p.layoutMode, p.rowGridIndex, p.colIndex, p.leanDegrees)
        }
        return map
    }

    /** 书脊 ↔ 封面逐本变形的总进度（0 → 1）；每本书按自己的错峰延迟换算成各自的进度，见 [morphPoseOf]。 */
    val morphProgress = Animatable(0f)

    /** 正在变形的书：每本带着旧陈列里的屏幕矩形，新陈列摆好后补上终点矩形。 */
    var activeMorph by mutableStateOf<List<ShelfCatalogMorphFlight>>(emptyList())
        private set

    /** 变形进行中：书柜不接触摸（终点已按当时的位置算好，这时滚动会让卡片与书柜错位）。 */
    var morphing by mutableStateOf(false)
        private set

    /** 切换后新书柜首屏对准的那一本：取旧书柜视口正中最近的一本，让两种陈列里能看见的书尽量重合。 */
    var layoutAnchorUri by mutableStateOf<String?>(null)
        private set

    /**
     * 锚点那一本在旧书柜里的中心距视口顶的纵向位置（px）：新书柜首屏让锚点书落在同一高度（能落的话），
     * 切换时它几乎不用挪，周围的书围着它展开 / 收拢，不会整排上蹿下跳。
     */
    var layoutAnchorY by mutableStateOf<Float?>(null)
        private set

    private val gridMetrics = HashMap<ShelfCatalogLayoutMode, ShelfCatalogGridMetrics>()

    /** 书柜报告自己这一种陈列的网格几何（组合时更新）：变形里给「看不见的书」按规则外推位置用。 */
    fun reportGrid(mode: ShelfCatalogLayoutMode, metrics: ShelfCatalogGridMetrics) {
        gridMetrics[mode] = metrics
    }

    private var morphGeneration = 0

    /**
     * 组合在 [revision]（陈列的第几次切换）时看到的变形总进度。接力切换（变形途中点了另一边、上一轮放完后接着开下一轮）时，
     * [morphProgress] 在 [beginSwitch] 里同步归零，而界面要下一帧才重组成新一轮：那一帧里还在画的旧组合带着「退场的旧书柜」，
     * 按进度 0 画就是旧面不透明、新面透明——上一轮刚被换下去的封面书柜整块闪出来。陈列已换到更新的一轮时，旧组合就按「已放完」(1) 画，
     * 与它上一帧的样子一致；新组合（revision 相同）读真实进度。
     */
    internal fun morphProgressSeenBy(revision: Int): Float =
        shelfCatalogMorphProgressSeen(revision, layoutRevision, morphProgress.value)

    /** 变形途中又点了另一边：先记下最后选的这一边，等当前这一轮落位后再开新的一轮。 */
    private var pendingLayout by mutableStateOf<ShelfCatalogLayoutMode?>(null)

    /** 分栏上选中的形态：途中点了另一边时立刻跟着手走，不等这一轮放完。 */
    val requestedLayout: ShelfCatalogLayoutMode get() = pendingLayout ?: layoutMode

    private fun finishMorphNow() {
        pendingLayout = null
        morphGeneration++
        activeMorph = emptyList()
        hiddenSlotUris = emptySet()
        layoutAnchorY = null
        morphing = false
    }

    /**
     * 看不见的书在 [mode] 陈列里的位置：按网格规则（第 i 本在第 i / 列数 行、第 i % 列数 列），从最近一行里测得的一本推导出来
     * （书脊立排会还原该层的归一化宽度分配与每本高度、末本斜倚，确保与实际书格位置零偏差）。
     * 按引擎分架（有章节横梁，行高不规则）或没有参照时给不出来，返回 null。
     */
    internal fun extrapolateRect(
        measured: Map<String, CatalogSlotSnapshot>,
        mode: ShelfCatalogLayoutMode,
        index: Int,
        indexMap: Map<String, Int> = indexLookup,
        games: List<ScanGame> = filteredGamesSnapshot,
    ): Rect? {
        val grid = gridMetrics[mode] ?: return null
        if (grid.grouped || grid.columns <= 0 || index < 0) return null
        val row = index / grid.columns
        val col = index % grid.columns
        var ref: CatalogSlotSnapshot? = null
        var refUri = ""
        var refIndex = 0
        var best = Int.MAX_VALUE
        for ((uri, slot) in measured) {
            val i = indexMap[uri] ?: continue
            val distance = abs(i / grid.columns - row)
            if (distance < best) {
                best = distance
                ref = slot
                refUri = uri
                refIndex = i
            }
        }
        val anchor = ref ?: return null
        if (grid.maxBookHeightPx <= 0f || index >= games.size || refIndex >= games.size || games[refIndex].uri != refUri) {
            return anchor.rect.translate(
                (col - refIndex % grid.columns) * grid.pitchX,
                (row - refIndex / grid.columns) * grid.pitchY,
            )
        }
        val refRow = refIndex / grid.columns
        val refCol = refIndex % grid.columns
        fun verticalOffsetPx(uri: String): Float = when {
            uri == currentFocusUri -> grid.focusLiftPx
            mode == ShelfCatalogLayoutMode.SPINES ->
                (-shelfCatalogSpineRecess(uri).liftDp * grid.density).roundToInt().toFloat()
            else -> 0f
        }
        val refBottomFloor = anchor.rect.bottom - verticalOffsetPx(refUri)
        val targetUri = games[index].uri
        val targetBottom = refBottomFloor + (row - refRow) * grid.pitchY + verticalOffsetPx(targetUri)
        if (mode == ShelfCatalogLayoutMode.COVERS) {
            val targetH = (grid.maxBookHeightPx * shelfCatalogCoverHeightFactor(targetUri)).coerceAtLeast(1f)
            val left = anchor.rect.left + (col - refCol) * grid.pitchX
            return Rect(left, targetBottom - targetH, left + anchor.rect.width, targetBottom)
        }
        if (grid.innerWidthPx <= 0 || grid.baseCellWidthPx <= 0f) {
            return anchor.rect.translate(
                (col - refCol) * grid.pitchX,
                (row - refRow) * grid.pitchY,
            )
        }
        val refStart = refRow * grid.columns
        val refEnd = (refStart + grid.columns).coerceAtMost(games.size)
        val refUris = games.subList(refStart, refEnd).map { it.uri }
        val refGaps = allocateShelfCatalogSpineGapsPx(refUris, grid.density)
        val refWidths = allocateShelfCatalogSpineWidths(
            uris = refUris,
            maxColumns = grid.columns,
            baseCellWidthPx = grid.baseCellWidthPx,
            innerWidthPx = grid.innerWidthPx,
            gapsSumPx = refGaps.sum(),
            trailingLeanReservePx = grid.trailingLeanReservePx,
        )
        var refOffsetX = 0f
        for (c in 0 until refCol) {
            refOffsetX += refWidths[c] + refGaps[c]
        }
        val refLeanShift = shelfCatalogEndBookLeanShiftPx(
            leanDegrees = anchor.leanDegrees,
            bookHeightPx = anchor.rect.height,
            bookWidthPx = anchor.rect.width,
        )
        val booksStartX = anchor.rect.left - refLeanShift - refOffsetX

        val targetStart = row * grid.columns
        val targetEnd = (targetStart + grid.columns).coerceAtMost(games.size)
        val targetUris = games.subList(targetStart, targetEnd).map { it.uri }
        val targetGaps = allocateShelfCatalogSpineGapsPx(targetUris, grid.density)
        val targetWidths = allocateShelfCatalogSpineWidths(
            uris = targetUris,
            maxColumns = grid.columns,
            baseCellWidthPx = grid.baseCellWidthPx,
            innerWidthPx = grid.innerWidthPx,
            gapsSumPx = targetGaps.sum(),
            trailingLeanReservePx = grid.trailingLeanReservePx,
        )
        var targetOffsetX = 0f
        for (c in 0 until col) {
            targetOffsetX += targetWidths[c] + targetGaps[c]
        }
        val targetW = targetWidths[col].toFloat().coerceAtLeast(1f)
        val targetH = (grid.maxBookHeightPx * shelfCatalogSpineHeightFactor(targetUri)).coerceAtLeast(1f)
        val targetLean = shelfCatalogEndBookLeanDegrees(
            colIndex = col,
            tierCount = targetUris.size,
            maxColumns = grid.columns,
            isCurrent = targetUri == currentFocusUri,
        )
        val targetLeanShift = shelfCatalogEndBookLeanShiftPx(targetLean, targetH, targetW)
        val targetLeft = booksStartX + targetOffsetX + targetLeanShift
        return Rect(targetLeft, targetBottom - targetH, targetLeft + targetW, targetBottom)
    }

    /**
     * 看不见的书在 [mode] 陈列里的斜倚角度：与 [extrapolateRect] 同一套网格规则——书脊立排未满一层的末本向左靠，其余立直。
     * 按引擎分架或没有网格参照时返回 0。
     */
    internal fun extrapolateLean(
        mode: ShelfCatalogLayoutMode,
        index: Int,
        games: List<ScanGame> = filteredGamesSnapshot,
    ): Float {
        if (mode != ShelfCatalogLayoutMode.SPINES || index < 0 || index >= games.size) return 0f
        val grid = gridMetrics[mode] ?: return 0f
        if (grid.grouped || grid.columns <= 0) return 0f
        val rowStart = index / grid.columns * grid.columns
        return shelfCatalogEndBookLeanDegrees(
            colIndex = index - rowStart,
            tierCount = (games.size - rowStart).coerceAtMost(grid.columns),
            maxColumns = grid.columns,
            isCurrent = games[index].uri == currentFocusUri,
        )
    }

    /**
     * 切换「书脊 | 封面」陈列：每一本书不是淡入淡出，而是从它在旧陈列里的位置与大小，一路变形到它在新陈列里的位置与大小
     * （书脊的面渐渐换成封面的面，反之亦然）；离视口正中近的书先动、远的晚一点跟上，一条弹簧管全程。
     *
     * - 两边**只要露出一点**的书都参与（露一半、只露一条的也算）；看不见的书按网格规则外推出位置，从视口外飞进来 / 飞出去，
     *   不再「等变形放完才冒出来」；
     * - 新书柜首屏让旧视口正中那一本落在同一高度（[layoutAnchorY]），它几乎不动，周围的书围着它展开 / 收拢；
     * - 搁板、立柱这些「书柜本体」不参与变形：旧的一面在变形一开始就快速淡去，新的一面在书快落位时才浮现，
     *   中间只有书在空中变形，不会书还没到、搁板先摆好了。
     *
     * 切换途中再点另一边：当前这一轮照常飞完落位，再接着开最后选的那一边（卡片不会从半空消失）。藏书阁还没入场完时先收敛入场态直接切换到目标形态；正在退场或「普通」档时直接换。
     */
    fun switchLayout(target: ShelfCatalogLayoutMode): Boolean {
        if (target == requestedLayout) return false
        resetSpinePeekImmediately()
        if (morphing) {
            pendingLayout = target.takeIf { it != layoutMode }
            return true
        }
        beginSwitch(target)
        return true
    }

    private fun beginSwitch(target: ShelfCatalogLayoutMode) {
        if (!enhanced || !hasEntered || closing || !ValueAnimator.areAnimatorsEnabled()) {
            settleEntryNow()
            changeLayout(target)
            return
        }
        val fromMode = layoutMode
        val from = snapshotVisibleSlots(mode = fromMode, includePartial = true)
        if (from.isEmpty()) {
            changeLayout(target)
            return
        }
        val viewport = wallViewport
        val cx = (viewport.left + viewport.right) / 2f
        val cy = (viewport.top + viewport.bottom) / 2f
        fun distanceToCenter(rect: Rect): Double =
            kotlin.math.hypot((rect.center.x - cx).toDouble(), (rect.center.y - cy).toDouble())

        // 锚点：旧视口里离正中最近的一本（优先完整看得见的）
        val anchor = from.entries.minByOrNull { (_, slot) ->
            distanceToCenter(slot.rect) + if (slot.rect.top >= viewport.top && slot.rect.bottom <= viewport.bottom) 0.0 else 1.0e6
        } ?: return
        val games = filteredGamesSnapshot.toList()
        val indexByUri = HashMap<String, Int>(games.size).apply {
            games.forEachIndexed { idx, g -> put(g.uri, idx) }
        }
        // 旧陈列里每本书的起点：测得的位置，没组合出来的按网格外推；只留与视口有交叠的
        val sources = HashMap<String, Rect>()
        val sourceLeans = HashMap<String, Float>()
        for ((i, game) in games.withIndex()) {
            val measured = from[game.uri]
            val rect = measured?.rect ?: extrapolateRect(from, fromMode, i, indexByUri, games) ?: continue
            if (viewport.width <= 0f || rect.overlaps(viewport)) {
                sources[game.uri] = rect
                sourceLeans[game.uri] = measured?.leanDegrees ?: extrapolateLean(fromMode, i, games)
            }
        }
        if (sources.isEmpty()) {
            changeLayout(target)
            return
        }
        val generation = ++morphGeneration
        val byUri = games.associateBy { it.uri }
        val flights = ArrayList<ShelfCatalogMorphFlight>(sources.size)
        sources.entries.sortedBy { (_, rect) -> distanceToCenter(rect) }.forEachIndexed { rank, (uri, rect) ->
            val game = byUri[uri] ?: return@forEachIndexed
            flights += ShelfCatalogMorphFlight(
                generation = generation,
                game = game,
                spineIndex = indexByUri[uri] ?: spineIndexOf(uri),
                fromRect = rect,
                fromMode = fromMode,
                toMode = target,
                isCurrent = uri == currentFocusUri,
                delay = (rank * MORPH_STAGGER).coerceAtMost(MORPH_MAX_DELAY),
                fromLean = sourceLeans[uri] ?: 0f,
            )
        }
        // 同一帧里：新陈列上场、旧书从原位换成变形卡片（卡片此刻与旧书完全重合），真正的书槽藏起来
        activeMorph = flights
        hiddenSlotUris = flights.mapTo(HashSet()) { it.game.uri }
        layoutAnchorUri = anchor.key
        layoutAnchorY = anchor.value.rect.center.y - viewport.top
        morphing = true
        changeLayout(target)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var landed = false
            try {
                morphProgress.snapTo(0f)
                // 等新陈列把可见的书摆好（最多约 12 帧），再多等两帧让位置稳住
                var waited = 0
                while (waited < MORPH_WAIT_FRAMES &&
                    slotPlacements.none { (key, p) -> key.mode == target && p.coords.isAttached }
                ) {
                    withFrameNanos { }
                    waited++
                }
                repeat(2) { withFrameNanos { } }
                if (generation != morphGeneration) return@launch
                val targetViewport = wallViewport
                val to = snapshotVisibleSlots(mode = target, includePartial = true, viewport = targetViewport)
                for (flight in flights) {
                    val index = indexByUri[flight.game.uri] ?: -1
                    val measured = to[flight.game.uri]
                    val dst = measured?.rect ?: extrapolateRect(to, target, index, indexByUri, games)
                    if (dst != null) {
                        // 倾角先于终点写入：图层块读到终点时，倾角已是落位时真书的样子
                        flight.toLean = measured?.leanDegrees ?: extrapolateLean(target, index, games)
                        flight.toRect = dst
                    } else {
                        flight.vanish = true
                    }
                }
                // 旧陈列里看不见、新陈列里看得见的书：从旧陈列外推的位置飞进来；外推不出来的就在自己的落点上浮现
                val arrivals = ArrayList<ShelfCatalogMorphFlight>()
                val arrivalRects = HashMap<String, Rect>()
                val arrivalLeans = HashMap<String, Float>()
                for ((i, game) in games.withIndex()) {
                    if (game.uri in sources) continue
                    val measured = to[game.uri]
                    val dst = measured?.rect ?: extrapolateRect(to, target, i, indexByUri, games) ?: continue
                    if (targetViewport.width > 0f && !dst.overlaps(targetViewport)) continue
                    arrivalRects[game.uri] = dst
                    arrivalLeans[game.uri] = measured?.leanDegrees ?: extrapolateLean(target, i, games)
                }
                arrivalRects.entries.sortedBy { (_, rect) -> distanceToCenter(rect) }.forEachIndexed { rank, (uri, dst) ->
                    val game = byUri[uri] ?: return@forEachIndexed
                    val srcIndex = indexByUri[uri] ?: -1
                    val src = extrapolateRect(from, fromMode, srcIndex, indexByUri, games)
                    val landingLean = arrivalLeans[uri] ?: 0f
                    arrivals += ShelfCatalogMorphFlight(
                        generation = generation,
                        game = game,
                        spineIndex = indexByUri[uri] ?: spineIndexOf(uri),
                        fromRect = src ?: dst,
                        fromMode = fromMode,
                        toMode = target,
                        isCurrent = uri == currentFocusUri,
                        delay = (rank * MORPH_STAGGER).coerceAtMost(MORPH_MAX_DELAY),
                        appear = src == null,
                        fromLean = if (src == null) landingLean else extrapolateLean(fromMode, srcIndex, games),
                    ).also {
                        it.toLean = landingLean
                        it.toRect = dst
                    }
                }
                if (arrivals.isNotEmpty()) {
                    hiddenSlotUris = hiddenSlotUris + arrivals.map { it.game.uri }
                    activeMorph = flights + arrivals
                }
                // 新加的卡片先组合、摆好再起步：组合落在起步之后，那一帧会拖得很长，弹簧按真实时间走，头一段就被吃掉
                // （表现为卡片「一闪就到位」，看不到变形的过程）
                repeat(MORPH_WARMUP_FRAMES) { withFrameNanos { } }
                if (generation != morphGeneration) return@launch
                morphProgress.animateTo(1f, MORPH_SPRING)
                landed = true
            } finally {
                withContext(NonCancellable) {
                    if (generation == morphGeneration) {
                        activeMorph = emptyList()
                        hiddenSlotUris = emptySet()
                        morphing = false
                        layoutAnchorY = null
                        val next = pendingLayout
                        pendingLayout = null
                        if (landed && next != null && next != layoutMode && !closing) beginSwitch(next)
                    }
                }
            }
        }
    }

    private fun changeLayout(target: ShelfCatalogLayoutMode) {
        layoutRevision++
        layoutMode = target
    }

    /**
     * 入场还没放完（书还在空中飞、或交接淡出还没完）就被别的操作打断：不再等动画，立刻收敛到入场完成的样子
     * （飞行编队撤掉、书柜各层显现、书架退到位），之后的操作都在稳定的书柜上进行。
     * 切换陈列和开始滑动书墙都走这里；已经入场完、或正在退场时什么也不做。
     */
    private fun settleEntryNow() {
        if (closing || hasEntered) return
        transitionJob?.cancel()
        transitionJob = null
        activeTroupe = emptyList()
        hiddenSlotUris = emptySet()
        stage.lentUris = emptySet()
        stage.lentAlpha = 1f
        hasEntered = true
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            progress.snapTo(1f)
            stage.recedeProgress = 1f
            troupePresence.snapTo(0f)
        }
    }

    /**
     * 入场途中用户开始拖动书墙。飞行编队的落点是进场那一刻量好的屏幕位置，书墙一滚动，真正的书就不在那里了：
     * 编队落在旧位置、被藏起的真书却已滚走，封面会悬在错位的地方、与滚动中的书叠在一起。
     * 所以不等动画，直接收敛入场（与入场未完成时切换陈列同一做法）。
     */
    internal fun settleEntryForScroll() = settleEntryNow()

    /** 某一本变形卡片此刻的位置、大小与自己的进度 t（相对覆盖层左上角；终点还没摆好时停在起点）。 */
    internal fun morphPoseOf(flight: ShelfCatalogMorphFlight): ShelfCatalogMorphPose {
        // 接力切换时 morphProgress 在新一轮开头同步归零，但组合要下一帧才跟上：这一帧里上一轮的卡片还在画，
        // 此时不能按「进度 0」回到上一轮的起点（封面卡片闪一下），它们仍是放完时的样子
        val progress = shelfCatalogMorphProgressSeen(flight.generation, morphGeneration, morphProgress.value)
        val origin = overlayOrigin
        val target = flight.toRect
        val cached = flight.cachedPose
        if (flight.cachedProgress == progress && flight.cachedOrigin == origin && flight.cachedTarget === target) {
            return cached
        }
        val t = ((progress - flight.delay) / (1f - flight.delay)).coerceAtLeast(0f)
        val from = flight.fromRect
        val to = target ?: from
        val k = if (target != null) t else 0f
        val arc = -kotlin.math.min(from.height, to.height) * MORPH_ARC * kotlin.math.sin(Math.PI * t.coerceIn(0f, 1f)).toFloat()
        cached.left = from.left + (to.left - from.left) * k - origin.x
        cached.top = from.top + (to.top - from.top) * k + arc - origin.y
        cached.width = from.width + (to.width - from.width) * k
        cached.height = from.height + (to.height - from.height) * k
        cached.t = t
        // 斜倚与位置同一条进度，落位时保持真书的角度。
        cached.lean = flight.fromLean + ((if (target != null) flight.toLean else flight.fromLean) - flight.fromLean) * k
        flight.cachedProgress = progress
        flight.cachedOrigin = origin
        flight.cachedTarget = target
        return cached
    }

    private fun enteringTroupe(): List<ShelfCatalogBookFlight> =
        if (!hasEntered && hiddenSlotUris.isNotEmpty()) activeTroupe else emptyList()

    /**
     * 退场（合上 / 点选）途中被手指打断：书架上的书立刻快速落到位，覆盖层随即收走，不再等整段动画放完——
     * 手指碰到的就是下面的书架（退场期间覆盖层不挡触摸）。收尾用一条很快的弹簧接着当前位置走完，书不会闪现或跳位。
     */
    internal fun interruptExit() {
        if (!closing || delivered || interrupting || !enhanced) return
        interrupting = true
        exitFocusToken?.let(stage::clearPendingFocus)
        val running = transitionJob
        transitionJob = scope.launch {
            try {
                running?.cancelAndJoin()
                coroutineScope {
                    launch {
                        progress.animateTo(0f, CATALOG_INTERRUPT_SPRING) { stage.recedeProgress = value }
                    }
                    if (activeTroupe.isNotEmpty()) {
                        val entryInterrupted = activeTroupe.any { !it.returningToShelf }
                        launch {
                            if (entryInterrupted && !reversingEntry) {
                                troupePresence.animateTo(0f, tween(CATALOG_INTERRUPT_HANDOFF_MS))
                            } else if (reversingEntry) {
                                troupeFlight.animateTo(0f, CATALOG_INTERRUPT_SPRING)
                            } else {
                                returnFlight.animateTo(1f, CATALOG_INTERRUPT_SPRING)
                            }
                        }
                    }
                }
                if (activeTroupe.isNotEmpty()) {
                    Animatable(stage.lentAlpha).animateTo(1f, tween(CATALOG_INTERRUPT_HANDOFF_MS, easing = FastOutSlowInEasing)) {
                        stage.lentAlpha = value
                    }
                    stage.lentUris = emptySet()
                    hiddenSlotUris = emptySet()
                    troupePresence.snapTo(0f)
                    activeTroupe = emptyList()
                }
            } finally {
                withContext(NonCancellable) { deliver() }
            }
        }
    }

    internal suspend fun enter() {
        stage.exitInterrupt = { interruptExit() }
        if (!enhanced || !ValueAnimator.areAnimatorsEnabled()) {
            hiddenSlotUris = emptySet()
            hasEntered = true
            progress.snapTo(1f)
            stage.recedeProgress = 1f
            return
        }
        val origins = initialShelfOrigins.ifEmpty { stage.visibleOrigins() }
        val heroUri = initialAnchorUri ?: origins.firstOrNull { it.isHero }?.uri ?: origins.firstOrNull()?.uri
        val heroOrigin = heroUri?.let { u -> origins.firstOrNull { it.uri == u } }
        withTimeoutOrNull(ENTER_WAIT_SLOT_MS) {
            snapshotFlow { isEnterSlotReady(heroUri) }.first { it }
        }
        // 等书格就位的这段里已经被收敛过（用户一进来就拖动书墙、或切换陈列）：不再起飞行编队
        if (closing || hasEntered) return

        val visibleSlots = snapshotVisibleSlots()
        val heroSlot = heroUri?.let { visibleSlots[it] }
        val anchorPageIdx = heroOrigin?.pageIndex ?: 0
        val catalogFocusUri = currentFocusUri ?: initialAnchorUri

        val troupe = ArrayList<ShelfCatalogBookFlight>(origins.size)
        for (o in origins) {
            val slot = visibleSlots[o.uri] ?: continue
            val game = gameByUri(o.uri) ?: continue
            val distPages = abs(o.pageIndex - anchorPageIdx)
            val delay = if (o.uri == heroUri) 0f else (distPages * CATALOG_FLIGHT_STAGGER).coerceAtMost(CATALOG_FLIGHT_MAX_DELAY)
            val sameRow = heroSlot != null && slot.rowGridIndex == heroSlot.rowGridIndex
            val lift = when {
                o.uri == heroUri -> (o.boxHeightPx * 0.06f).coerceAtLeast(16f)
                sameRow -> (o.boxHeightPx * 0.025f).coerceAtLeast(6f)
                else -> (o.boxHeightPx * 0.05f).coerceAtLeast(12f)
            }
            val zPrio = 100f - distPages.toFloat() + if (o.uri == heroUri) 50f else 0f
            troupe += ShelfCatalogBookFlight(
                game = game,
                spineIndex = spineIndexOf(o.uri),
                shelfOrigin = o,
                catalogRect = slot.rect,
                catalogMode = slot.layoutMode,
                delayFraction = delay,
                arcLiftPx = lift,
                returningToShelf = false,
                isCurrentInCatalog = o.uri == catalogFocusUri,
                zPriority = zPrio,
                catalogLeanDegrees = slot.leanDegrees,
            )
        }
        // 按优先级升序排序：最远的后绘、靠近者居中、主角压轴顶层绘制
        troupe.sortBy { it.zPriority }

        val troupeUris = troupe.map { it.game.uri }.toSet()
        transitionJob?.cancel()
        transitionJob = scope.launch {
            if (troupe.isNotEmpty()) {
                hiddenSlotUris = troupeUris
                activeTroupe = troupe
                troupePresence.snapTo(1f)
                troupeFlight.snapTo(0f)
                // 等待 2 帧完成组合提交与首帧 t=0 光栅化上传并盖住单排书盒，再隐藏原槽位并开跑弹簧，彻底杜绝首帧卡顿吃掉动画
                withFrameNanos { }
                if (closing) return@launch
                stage.lentAlpha = 0f
                stage.lentUris = troupeUris
                withFrameNanos { }
                if (closing) return@launch
            } else {
                hiddenSlotUris = emptySet()
            }
            coroutineScope {
                launch {
                    progress.animateTo(1f, CATALOG_ENTER_SPRING) {
                        stage.recedeProgress = value
                    }
                }
                if (activeTroupe.isNotEmpty()) {
                    launch {
                        troupeFlight.animateTo(1f, CATALOG_FLIGHT_ENTER_SPRING)
                    }
                }
            }
            if (!closing && activeTroupe.isNotEmpty()) {
                hiddenSlotUris = emptySet()
                troupePresence.animateTo(0f, tween(CATALOG_HANDOFF_MS, easing = FastOutSlowInEasing))
                if (!closing) activeTroupe = emptyList()
            }
            if (!closing) {
                hasEntered = true
            }
        }
    }

    private fun isEnterSlotReady(heroUri: String?): Boolean {
        if (wallViewport.height <= 0f) return false
        slotPlacementVersion
        val mode = layoutMode
        return if (heroUri != null) {
            slotPlacements[SlotKey(heroUri, mode)]?.coords?.isAttached == true
        } else {
            slotPlacements.any { (key, placement) -> key.mode == mode && placement.coords.isAttached }
        }
    }

    fun pickAndClose(game: ScanGame, onFocusGame: (ScanGame) -> Int) {
        if (closing) return
        resetSpinePeekImmediately()
        if (morphing) finishMorphNow()
        closing = true
        if (game.uri !in indexLookup) {
            dismissImmediately()
            return
        }
        if (!enhanced || !ValueAnimator.areAnimatorsEnabled()) {
            onFocusGame(game)
            deliver()
            return
        }
        val prePickFocusUri = currentFocusUri
        val takeoffs = enteringTroupe().associateBy { it.game.uri }
        val takeoffProgress = troupeFlight.value
        val visibleSlots = snapshotVisibleSlots(allowPartialUri = game.uri)
        val pickedSlot = visibleSlots[game.uri]
        if (pickedSlot != null) anchorCoord = pickedSlot.rowGridIndex to pickedSlot.colIndex
        val focusToken = onFocusGame(game)
        exitFocusToken = focusToken.takeIf { it > 0 }

        transitionJob?.cancel()
        transitionJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                stage.lentAlpha = 0f
                stage.lentUris = stage.lentUris + takeoffs.keys + game.uri
                val aligned = focusToken > 0 && (
                    withTimeoutOrNull(EXIT_WAIT_ALIGN_MS) {
                        snapshotFlow { stage.pendingFocusUri != game.uri || stage.focusRequestToken != focusToken }
                            .first { it }
                        stage.focusRequestToken == focusToken && stage.settledFocusToken == focusToken
                    } == true
                )
                stage.clearPendingFocus(focusToken)
                val heroTargetOrigin = if (aligned) {
                    withTimeoutOrNull(EXIT_WAIT_ORIGIN_MS) {
                        snapshotFlow { stage.origin(game.uri)?.takeIf { it.uri == game.uri && it.isHero } }
                            .first { it != null }
                    }
                } else {
                    null
                }
                val troupe = ArrayList<ShelfCatalogBookFlight>()
                val pickedTakeoff = takeoffs[game.uri]
                if ((pickedSlot != null || pickedTakeoff != null) && heroTargetOrigin != null) {
                    val heroPageIdx = heroTargetOrigin.pageIndex
                    val targets = stage.visibleOrigins().filter { it.uri != game.uri } + heroTargetOrigin
                    for (targetOrigin in targets) {
                        val uri = targetOrigin.uri
                        val picked = uri == game.uri
                        val takeoff = takeoffs[uri]
                        val srcSlot = visibleSlots[uri]
                        val catalogRect = takeoff?.catalogRect ?: srcSlot?.rect ?: continue
                        val catalogMode = takeoff?.catalogMode ?: srcSlot?.layoutMode ?: continue
                        val catalogLean = takeoff?.catalogLeanDegrees ?: srcSlot?.leanDegrees ?: 0f
                        val flightGame = if (picked) game else gameByUri(uri) ?: takeoff?.game ?: continue
                        val distPages = abs(targetOrigin.pageIndex - heroPageIdx)
                        val crossTier = srcSlot != null && pickedSlot != null && srcSlot.rowGridIndex != pickedSlot.rowGridIndex
                        val delay = if (picked || crossTier) 0f else (distPages * CATALOG_PICK_STAGGER).coerceAtMost(CATALOG_FLIGHT_MAX_DELAY)
                        val arcLift = when {
                            picked -> (targetOrigin.boxHeightPx * 0.08f).coerceAtLeast(18f)
                            crossTier -> (targetOrigin.boxHeightPx * 0.11f).coerceAtLeast(22f)
                            else -> (targetOrigin.boxHeightPx * 0.03f).coerceAtLeast(6f)
                        }
                        troupe += ShelfCatalogBookFlight(
                            game = flightGame,
                            spineIndex = takeoff?.spineIndex ?: spineIndexOf(uri),
                            shelfOrigin = targetOrigin,
                            catalogRect = catalogRect,
                            catalogMode = catalogMode,
                            delayFraction = delay,
                            arcLiftPx = arcLift,
                            returningToShelf = true,
                            isCurrentInCatalog = takeoff?.isCurrentInCatalog ?: (uri == prePickFocusUri),
                            zPriority = if (picked) 200f else 100f - distPages,
                            catalogLeanDegrees = catalogLean,
                            takeoffPose = takeoff?.let { shelfCatalogBookPose(takeoffProgress, it) },
                            useHeroCover = targetOrigin.isHero || takeoff?.useHeroCover == true,
                        )
                    }
                }
                val landingUris = troupe.mapTo(HashSet()) { it.game.uri }
                for ((uri, takeoff) in takeoffs) {
                    if (uri !in landingUris) troupe += takeoff.fadeFrom(takeoffProgress)
                }
                troupe.sortBy { it.zPriority }
                val handoffStart = shelfCatalogHandoffStart(troupe, stage.stageDensity)

                if (troupe.isNotEmpty()) {
                    troupePresence.snapTo(1f)
                    activeTroupe = troupe
                    if (takeoffs.isNotEmpty()) hiddenSlotUris = landingUris + takeoffs.keys
                    // 等待 2 帧完成组合与首帧光栅化纹理上传，再隐去书架静态槽并同步启动弹簧
                    withFrameNanos { }
                    hiddenSlotUris = landingUris + takeoffs.keys
                    stage.lentAlpha = 0f
                    stage.lentUris = landingUris
                    withFrameNanos { }
                } else {
                    activeTroupe = emptyList()
                    hiddenSlotUris = emptySet()
                    stage.lentUris = emptySet()
                    stage.lentAlpha = 1f
                }

                coroutineScope {
                    launch {
                        progress.animateTo(0f, CATALOG_PICK_SPRING) {
                            stage.recedeProgress = value
                        }
                    }
                    if (activeTroupe.isNotEmpty()) {
                        launch {
                            // 书落位的最后一小段里，书架上真正的书（连同投影、倒影、书脊上的烫线与菱饰）就开始浮现，
                            // 与飞行的书交叠着交接，不是飞完了才一下子冒出来
                            returnFlight.animateTo(1f, CATALOG_PICK_SPRING) { stage.lentAlpha = shelfCatalogHandoffAlpha(value, handoffStart) }
                        }
                    }
                }
                if (activeTroupe.isNotEmpty()) {
                    Animatable(stage.lentAlpha).animateTo(1f, tween(CATALOG_HANDOFF_MS, easing = FastOutSlowInEasing)) {
                        stage.lentAlpha = value
                    }
                    stage.lentUris = emptySet()
                    troupePresence.animateTo(0f, tween(CATALOG_EXIT_FADE_MS, easing = LinearEasing))
                    activeTroupe = emptyList()
                }
            } finally {
                if (!interrupting) withContext(NonCancellable) { deliver() }
            }
        }
    }

    fun close(anchorGame: ScanGame?) {
        if (closing) return
        resetSpinePeekImmediately()
        if (morphing) finishMorphNow()
        closing = true
        if (!enhanced || !ValueAnimator.areAnimatorsEnabled()) {
            deliver()
            return
        }
        val incoming = enteringTroupe()
        reversingEntry = incoming.isNotEmpty() && initialShelfSize != null && initialShelfSize == stage.stageSize()
        val reverseFrom = troupeFlight.value.coerceIn(0f, 1f)
        val visibleSlots = snapshotVisibleSlots()
        val anchorUri = anchorGame?.uri
        anchorUri?.let { visibleSlots[it] }?.let { anchorCoord = it.rowGridIndex to it.colIndex }
        val visibleTargets = stage.visibleOrigins()
        val troupe = ArrayList<ShelfCatalogBookFlight>(visibleTargets.size)
        val anchorPageIdx = visibleTargets.firstOrNull { it.uri == anchorUri }?.pageIndex
            ?: visibleTargets.firstOrNull { it.isHero }?.pageIndex ?: 0

        val anchorSlot = anchorUri?.let { visibleSlots[it] }
        for (targetOrigin in if (incoming.isNotEmpty()) emptyList() else visibleTargets) {
            val srcSlot = visibleSlots[targetOrigin.uri] ?: continue
            val g = gameByUri(targetOrigin.uri) ?: continue
            val dist = abs(targetOrigin.pageIndex - anchorPageIdx)
            val crossTier = anchorSlot != null && srcSlot.rowGridIndex != anchorSlot.rowGridIndex
            val delay = when {
                targetOrigin.uri == anchorUri || crossTier -> 0f
                else -> (dist * CATALOG_PICK_STAGGER).coerceAtMost(CATALOG_FLIGHT_MAX_DELAY)
            }
            val arcLift = if (crossTier) {
                (targetOrigin.boxHeightPx * 0.11f).coerceAtLeast(22f)
            } else {
                (targetOrigin.boxHeightPx * 0.05f).coerceAtLeast(10f)
            }
            val zPrio = 100f - dist.toFloat() + if (targetOrigin.uri == anchorUri) 50f else 0f
            troupe += ShelfCatalogBookFlight(
                game = g,
                spineIndex = spineIndexOf(targetOrigin.uri),
                shelfOrigin = targetOrigin,
                catalogRect = srcSlot.rect,
                catalogMode = srcSlot.layoutMode,
                delayFraction = delay,
                arcLiftPx = arcLift,
                returningToShelf = true,
                isCurrentInCatalog = targetOrigin.uri == anchorUri,
                zPriority = zPrio,
                catalogLeanDegrees = srcSlot.leanDegrees,
            )
        }
        if (reversingEntry) {
            troupe.addAll(incoming)
        } else if (incoming.isNotEmpty()) {
            val targets = visibleTargets.associateBy { it.uri }
            for (flight in incoming) {
                val target = targets[flight.game.uri]
                troupe += if (target == null) flight.fadeFrom(reverseFrom) else ShelfCatalogBookFlight(
                    game = flight.game,
                    spineIndex = flight.spineIndex,
                    shelfOrigin = target,
                    catalogRect = flight.catalogRect,
                    catalogMode = flight.catalogMode,
                    delayFraction = 0f,
                    arcLiftPx = flight.arcLiftPx,
                    returningToShelf = true,
                    isCurrentInCatalog = flight.isCurrentInCatalog,
                    zPriority = flight.zPriority,
                    catalogLeanDegrees = flight.catalogLeanDegrees,
                    takeoffPose = shelfCatalogBookPose(reverseFrom, flight),
                    useHeroCover = target.isHero || flight.useHeroCover,
                )
            }
        }
        troupe.sortBy { it.zPriority }
        val handoffStart = shelfCatalogHandoffStart(troupe, stage.stageDensity)

        transitionJob?.cancel()
        transitionJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                if (troupe.isNotEmpty()) {
                    val troupeUris = troupe.map { it.game.uri }.toSet()
                    activeTroupe = troupe
                    troupePresence.snapTo(1f)
                    // 等待 2 帧完成组合与首帧光栅化纹理上传，再隐去书架静态槽并同步启动退场弹簧
                    withFrameNanos { }
                    stage.lentAlpha = 0f
                    stage.lentUris = troupe.filterNot { it.fadeInPlace }.mapTo(HashSet()) { it.game.uri }
                    hiddenSlotUris = troupeUris
                    withFrameNanos { }
                } else {
                    activeTroupe = emptyList()
                    hiddenSlotUris = emptySet()
                    stage.lentUris = emptySet()
                    stage.lentAlpha = 1f
                }
                coroutineScope {
                    launch {
                        progress.animateTo(0f, CATALOG_EXIT_SPRING) {
                            stage.recedeProgress = value
                        }
                    }
                    if (activeTroupe.isNotEmpty()) {
                        launch {
                            if (reversingEntry) {
                                troupeFlight.animateTo(0f, CATALOG_EXIT_SPRING) {
                                    val handoff = if (reverseFrom > 0f) 1f - value / reverseFrom else 1f
                                    stage.lentAlpha = shelfCatalogHandoffAlpha(handoff, handoffStart)
                                }
                            } else {
                                returnFlight.animateTo(1f, CATALOG_EXIT_SPRING) { stage.lentAlpha = shelfCatalogHandoffAlpha(value, handoffStart) }
                            }
                        }
                    }
                }
                if (activeTroupe.isNotEmpty()) {
                    Animatable(stage.lentAlpha).animateTo(1f, tween(CATALOG_HANDOFF_MS, easing = FastOutSlowInEasing)) {
                        stage.lentAlpha = value
                    }
                    stage.lentUris = emptySet()
                    troupePresence.animateTo(0f, tween(CATALOG_EXIT_FADE_MS, easing = LinearEasing))
                    activeTroupe = emptyList()
                }
            } finally {
                if (!interrupting) withContext(NonCancellable) { deliver() }
            }
        }
    }

    fun dismissImmediately() {
        resetSpinePeekImmediately()
        closing = true
        transitionJob?.cancel()
        deliver(immediate = true)
    }

    internal fun releaseIfLeaving(event: Lifecycle.Event) {
        if ((event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) && closing) {
            deliver(immediate = true)
        }
    }

    /**
     * 退场收尾：清掉舞台上的借出状态，并把覆盖层交还给宿主拿掉。
     *
     * 默认等书架上的手指抬起再交付（见 [ShelfCatalogStage.dismissWhenShelfReleased]）；应用锁、进后台这类强制关闭
     * 传 [immediate]，不等手指（连已经挂起的收尾也立刻交付）。
     */
    private fun deliver(immediate: Boolean = false) {
        if (delivered) {
            if (immediate) stage.flushDeferredDismiss()
            return
        }
        delivered = true
        exitFocusToken?.let(stage::clearPendingFocus)
        stage.exitInterrupt = null
        stage.release()
        if (immediate) {
            dismissAction?.invoke()
        } else {
            stage.dismissWhenShelfReleased { dismissAction?.invoke() }
        }
    }

    internal fun currentBookPose(flight: ShelfCatalogBookFlight): ShelfCatalogBookPose {
        val raw = if (flight.returningToShelf) returnFlight.value else troupeFlight.value
        val cached = flight.cachedPose
        if (cached != null && flight.cachedRawProgress == raw) return cached
        return shelfCatalogBookPose(rawProgress = raw, flight = flight).also {
            flight.cachedRawProgress = raw
            flight.cachedPose = it
        }
    }

    internal fun fadeInPlaceAlpha(): Float = 1f - smoothStep01(returnFlight.value)
}

@Composable
internal fun rememberShelfCatalogMotion(
    stage: ShelfCatalogStage,
    anchorGame: ScanGame?,
    initialLayoutMode: ShelfCatalogLayoutMode,
    onDismiss: () -> Unit,
): ShelfCatalogMotion {
    val enhanced = MotionMode.enhanced
    val scope = rememberCoroutineScope()
    val motion = remember(stage, enhanced) {
        ShelfCatalogMotion(scope, enhanced, stage, anchorGame?.uri, initialLayoutMode).apply {
            currentAnchorGame = anchorGame
        }
    }
    motion.currentAnchorGame = anchorGame
    motion.dismissAction = onDismiss
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner, motion) {
        val observer = LifecycleEventObserver { _, event ->
            try {
                motion.releaseIfLeaving(event)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w("ShelfCatalogMotion", "Catalog dismiss callback failed on $event", failure)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            stage.release()
        }
    }
    return motion
}
