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

/** 书架主体：玻璃搁板与一排游戏盒。 */
@Composable
internal fun ShelfStage(
    games: List<ScanGame>,
    latestGamesState: State<List<ScanGame>>,
    pagerState: PagerState,
    hideTitleTag: Boolean,
    batchChangedAt: Long,
    coverTints: Map<String, Color>,
    catalog: ShelfCatalogStage?,
    isInteractive: () -> Boolean,
    onGameClick: (ScanGame) -> Unit,
    onGameLongClick: (ScanGame) -> Unit,
    onPlay: (ScanGame) -> Unit,
    onCenter: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 书架落在舞台底部、贴着下面的对话框：多出来的高度留在上方，让夜景的「天空」透出来（像 galgame 里立绘站在
    // 画面下方、上面是背景 CG），而不是在搁板和对话框之间空出一截
    BoxWithConstraints(modifier.shelfCatalogStageRecede(catalog, LocalDensity.current.density), contentAlignment = Alignment.BottomCenter) {
        if (maxWidth < 1.dp || maxHeight < 1.dp) return@BoxWithConstraints
        // 封面宽取「容器宽度一定比例」与「可用高度能容下的宽度」的较小值：横屏 / 平板时书脊更多、盒子不被裁切。
        // 游戏很少时盒子大一点，撑起画面。
        // 平板竖屏（又宽又高的舞台）：封面放大、整座书架抬高——原来按手机的比例放，封面只占舞台一半高，
        // 上面是一大片空，书架贴着下面的对话框，上下都显得空
        val tall = maxWidth >= TALL_STAGE_MIN_WIDTH && maxHeight >= maxWidth * TALL_STAGE_MIN_ASPECT
        val widthRatio = when {
            tall -> COVER_WIDTH_RATIO_TALL
            games.size <= FEW_GAMES -> COVER_WIDTH_RATIO_FEW
            else -> COVER_WIDTH_RATIO
        }
        val heightBudget = if (tall) maxHeight * TALL_STAGE_FILL else maxHeight
        val compactScale = shelfStageScale(heightBudget)
        val lift = LIFT * compactScale
        val belowBoard = SHELF_BELOW_BOARD.dp * compactScale
        val coverWidth = minOf(
            maxWidth * widthRatio,
            shelfCoverWidthForHeight(heightBudget),
        )
        val coverHeight = coverWidth / SHELF_COVER_ASPECT_RATIO
        val floorDepth = coverHeight * FLOOR_RATIO
        val topRoom = LIFT_ROOM * compactScale + coverHeight * LIFT_ROOM_RATIO
        // 多出来的高度按比例分给搁板下面（抬高底板）与书顶上面：不再整块堆在上面
        val raise = if (tall) {
            ((maxHeight - (topRoom + coverHeight + floorDepth + belowBoard)) * TALL_STAGE_RAISE).coerceAtLeast(0.dp)
        } else {
            0.dp
        }
        val spineDepth = (coverWidth * SPINE_RATIO).coerceIn(MIN_SPINE, MAX_SPINE)
        val density = LocalDensity.current
        val count = games.size
        val viewport = with(density) { maxWidth.toPx() }
        val endPad = with(density) { (BOOKEND_WIDTH.dp + BOOKEND_CLEARANCE.dp + ROW_END_MARGIN).toPx() }
        val geometry = remember(coverWidth, spineDepth, count, viewport, endPad, density) {
            with(density) {
                fittingShelfGeometry(count, viewport, endPad) { turn ->
                    ShelfGeometry(
                        coverWidth = coverWidth.toPx(),
                        coverHeight = coverHeight.toPx(),
                        spineDepth = spineDepth.toPx(),
                        gap = SPINE_GAP.toPx(),
                        restGap = REST_GAP.toPx(),
                        maxTurn = turn,
                    )
                }
            }
        }
        // 手指拖过「一本」的距离 = 正中那一盒移到相邻位置走过的距离：盒子与手指同速移动（跟手、不飘），
        // 也远大于书脊间距，轻碰不会滑到下一个游戏
        val dragPitch = geometry.dragPitch
        val dragPitchDp = with(density) { dragPitch.coerceAtLeast(1f).toDp() }
        val sidePadding = ((maxWidth - dragPitchDp) / 2).coerceAtLeast(0.dp)
        // 书架投影：已放平（不再倾斜），投影为恒等，当前那盒停在正中；接口保留，各处照常调用
        val rail = remember(viewport, geometry) { ShelfRail(viewport, geometry.coverHeight * RAIL_EYE) }
        val anchor = viewport * RAIL_ANCHOR
        // 整排平移：放得下就整排居中，放不下时当前那盒停在正中、翻到两端贴边（只在布局 / 绘制阶段读取翻页位置）
        val visibleStart = rail.railX(-viewport / 2f)
        val visibleEnd = rail.railX(viewport / 2f)
        val rowShift: () -> Float = remember(pagerState, geometry, count, viewport, endPad, anchor, visibleStart, visibleEnd) {
            { geometry.rowShift(pagerState.pagePosition(), count, viewport, endPad, anchor, visibleStart, visibleEnd) }
        }
        // Pager 按拖动间距决定组合哪些页，而屏幕上按更密的书脊间距排、整排平移还可能再挪进半屏：
        // 补足屏幕上看得到却不在 Pager 视口里的那几本，免得边上出现空位
        val maxShift = (viewport / 2f - geometry.coverWidth / 2f - endPad).coerceAtLeast(0f)
        val booksPerSide = kotlin.math.ceil((viewport / 2f + maxShift - geometry.coverWidth / 2f) / geometry.pitch).toInt() + 1
        val pagerPerSide = (viewport / 2f / dragPitch).toInt()
        val beyond = (booksPerSide - pagerPerSide + 1).coerceIn(1, MAX_BEYOND_BOOKS)
        // 抽出来的那一盒的封面解码档位：按它在屏幕上最多放大到的像素宽度
        val heroTier = remember(coverWidth, density) {
            CoverDecodeTier.forWidth(with(density) { (coverWidth * SHELF_HERO_MAX_ZOOM).roundToPx() })
        }
        val chamfer = remember(coverWidth) { shelfChamfer(coverWidth) }
        val dims = remember(coverWidth, coverHeight, spineDepth, floorDepth, topRoom, belowBoard, lift, heroTier, chamfer) {
            ShelfDims(coverWidth, coverHeight, spineDepth, floorDepth, topRoom, belowBoard, lift, heroTier, chamfer)
        }
        val sharedShapes = remember(chamfer) { ShelfBoxShapes(chamfer) }
        if (catalog != null) {
            val currentOriginProvider by rememberUpdatedState<(Offset, androidx.compose.ui.unit.IntSize, String?) -> List<ShelfCatalogBookOrigin>> { stageTopLeft, stageSize, uriFilter ->
                if (stageSize.width <= 0 || stageSize.height <= 0 || games.isEmpty()) {
                    return@rememberUpdatedState emptyList()
                }
                val raisePx = with(density) { raise.toPx() }
                val floorYScreen = stageTopLeft.y + stageSize.height - raisePx - with(density) { (dims.floorDepth + dims.belowBoard).toPx() }
                val desiredInnerHeightPx = with(density) { (dims.topRoom + dims.coverHeight + dims.floorDepth + dims.belowBoard).toPx() }
                val stageOverflowPx = (desiredInnerHeightPx - (stageSize.height.toFloat() - raisePx)).coerceAtLeast(0f)
                val pagerZeroCenterX = stageTopLeft.x + with(density) { sidePadding.toPx() } + dragPitch * 0.5f
                val liftPx = with(density) { dims.lift.toPx() }
                val position = pagerState.pagePosition()
                val shift = rowShift()
                if (uriFilter != null) {
                    val page = games.indexOfFirst { it.uri == uriFilter }
                    if (page < 0) return@rememberUpdatedState emptyList()
                    val game = games[page]
                    return@rememberUpdatedState listOf(
                        shelfCatalogBookOriginFromGeometry(
                            uri = game.uri,
                            pageIndex = page,
                            offset = page - position,
                            geometry = geometry,
                            rowShiftPx = shift,
                            rail = rail,
                            pagerZeroCenterX = pagerZeroCenterX,
                            floorYScreen = floorYScreen,
                            liftPx = liftPx,
                            trait = shelfBookTrait(game.uri),
                            tint = coverTints[game.coverUri] ?: game.engine.coverColor(),
                            stageOverflowPx = stageOverflowPx,
                        ),
                    )
                }
                val center = kotlin.math.round(position).toInt().coerceIn(0, games.lastIndex)
                val start = (center - MAX_BEYOND_BOOKS).coerceAtLeast(0)
                val end = (center + MAX_BEYOND_BOOKS).coerceAtMost(games.lastIndex)
                val list = ArrayList<ShelfCatalogBookOrigin>(end - start + 1)
                for (page in start..end) {
                    val game = games[page]
                    list += shelfCatalogBookOriginFromGeometry(
                        uri = game.uri,
                        pageIndex = page,
                        offset = page - position,
                        geometry = geometry,
                        rowShiftPx = shift,
                        rail = rail,
                        pagerZeroCenterX = pagerZeroCenterX,
                        floorYScreen = floorYScreen,
                        liftPx = liftPx,
                        trait = shelfBookTrait(game.uri),
                        tint = coverTints[game.coverUri] ?: game.engine.coverColor(),
                        stageOverflowPx = stageOverflowPx,
                    )
                }
                list
            }
            DisposableEffect(catalog, dims.heroTier) {
                val stableProvider: (Offset, androidx.compose.ui.unit.IntSize, String?) -> List<ShelfCatalogBookOrigin> = { tl, sz, uri ->
                    currentOriginProvider(tl, sz, uri)
                }
                catalog.bindStageGeometry(dims.heroTier, stableProvider)
                onDispose { catalog.unbindStageGeometry(stableProvider) }
            }
        }
        val velocity = rememberPagerVelocity(pagerState)
        val accent = MaterialTheme.colorScheme.primary
        val wallColor = ShelfWallSurface
        val wallShadeColor = ShelfDepthShade
        val boardColor = ShelfLedgeSurface
        val boardEdgeColor = ShelfBoardEdge
        val rimColor = ShelfLedgeRim
        val caseColors = remember(accent, wallColor, wallShadeColor, boardColor, boardEdgeColor, rimColor) {
            ShelfCaseColors(
                wall = wallColor,
                wallShade = wallShadeColor,
                board = boardColor,
                boardEdge = boardEdgeColor,
                rim = rimColor,
                glow = accent.copy(alpha = LEDGE_GLOW_ALPHA),
            )
        }
        // 正中那一盒脚下与身后的光：封面的主色（还没解出来时用引擎色），翻页途中在相邻两本之间实时过渡
        val glowAt: (Float) -> Color = remember(games, coverTints) {
            { position ->
                if (games.isEmpty()) {
                    caseColors.glow
                } else {
                    val base = kotlin.math.floor(position).toInt().coerceIn(0, games.lastIndex)
                    val next = (base + 1).coerceAtMost(games.lastIndex)
                    val fraction = (position - base).coerceIn(0f, 1f)
                    fun tintOf(page: Int): Color = games[page].let { coverTints[it.coverUri] ?: it.engine.coverColor() }
                    androidx.compose.ui.graphics.lerp(tintOf(base), tintOf(next), fraction).copy(alpha = LEDGE_GLOW_ALPHA)
                }
            }
        }
        val floorYPx = with(density) { (topRoom + coverHeight).toPx() }
        val floorDepthPx = with(density) { floorDepth.toPx() }
        val boardEdgePx = with(density) { (SHELF_BOARD_EDGE.dp * compactScale).toPx() }
        val bookHeightPx = with(density) { coverHeight.toPx() }
        val coverWidthPx = with(density) { coverWidth.toPx() }
        Box(
            modifier = Modifier
                .padding(bottom = raise)
                .fillMaxWidth()
                .height(topRoom + coverHeight + floorDepth + belowBoard),
        ) {
            // 搁板与书盒共用宿主全局入场节拍且互不嵌套，切回界面时搁板轻盈就位、书盒依次立起
            Spacer(
                modifier = Modifier
                    .matchParentSize()
                    // 搁板通栏铺到两缘：页面下沉时反向横向放大，板的两端不从屏幕边缘缩进去（见 sinkBleedX）
                    .sinkBleedX()
                    .staggeredEntrance(SHELF_CASE_ENTRANCE_INDEX, distance = 12.dp, stepMillis = 40L, replay = false)
                    .shelfCase(
                        positionProvider = { pagerState.pagePosition() },
                        shiftProvider = rowShift,
                        rail = rail,
                        viewport = viewport,
                        coverWidthPx = coverWidthPx,
                        floorY = floorYPx,
                        depth = floorDepthPx,
                        edge = boardEdgePx,
                        bookHeight = bookHeightPx,
                        colors = caseColors,
                        glowProvider = if (count > 0) glowAt else { _ -> caseColors.glow },
                    ),
            )
            HorizontalPager(
                state = pagerState,
                key = { shelfPageKey(latestGamesState.value, it) },
                userScrollEnabled = isInteractive(),
                modifier = Modifier.fillMaxSize(),
                pageSize = PageSize.Fixed(dragPitchDp),
                contentPadding = PaddingValues(horizontal = sidePadding),
                beyondViewportPageCount = beyond,
                // 甩动：按手指的力度一路滑行、减速停在某一本上，甩得够猛就滑到头、撞上橡皮筋弹回来
                flingBehavior = rememberShelfFling(pagerState),
                // 翻到两头还往外拉：整排书带着阻力跟出去，松手 Q 弹回来（增强档）
                overscrollEffect = rememberShelfOverscroll(),
            ) { page ->
                val game = games.getOrNull(page) ?: return@HorizontalPager
                ShelfBox(
                    game = game,
                    page = page,
                    pagerState = pagerState,
                    geometry = geometry,
                    slotPitch = dragPitch,
                    viewport = viewport,
                    rowShift = rowShift,
                    rail = rail,
                    dims = dims,
                    shapes = sharedShapes,
                    velocity = velocity,
                    batchChangedAt = batchChangedAt,
                    hideTitleTag = hideTitleTag,
                    catalog = catalog,
                    coverTints = coverTints,
                    onClick = click@{
                        if (!isInteractive()) return@click
                        if (page == pagerState.currentPage) {
                            onGameClick(game)
                        } else {
                            onCenter(page)
                        }
                    },
                    onLongClick = { if (isInteractive()) onGameLongClick(game) },
                    onPlay = {
                        if (page == pagerState.currentPage) onPlay(game) else onCenter(page)
                    },
                )
            }
        }
    }
}

/**
 * 书不多时，挑能让整排书（含书立）完整放进屏幕的最浅转角：平板上几本书大方地摊开、两侧也看得到封面，
 * 手机上转得深一些但一本不缺；无论如何都放不下（书多）时才收成标准的一排书脊。
 */
internal inline fun fittingShelfGeometry(
    count: Int,
    viewport: Float,
    endPad: Float,
    build: (Float) -> ShelfGeometry,
): ShelfGeometry {
    if (count in 2..FIT_SEARCH_MAX_BOOKS) {
        var degrees = OPEN_TURN_DEGREES
        while (degrees < SPINE_TURN_DEGREES) {
            val candidate = build(Math.toRadians(degrees).toFloat())
            if (candidate.maxRowWidth(count, endPad) <= viewport) return candidate
            degrees += TURN_SEARCH_STEP
        }
    }
    return build(SHELF_SPINE_TURN)
}

/** 一次测量下书架各部分的 dp 尺寸。 */
@Immutable
internal class ShelfDims(
    val coverWidth: Dp,
    val coverHeight: Dp,
    val spineDepth: Dp,
    val floorDepth: Dp,
    val topRoom: Dp,
    val belowBoard: Dp,
    val lift: Dp,
    val heroTier: CoverDecodeTier,
    /** 封面开口那一侧两个角的倒角边长。 */
    val chamfer: Dp,
)

/**
 * 书架上的一盒：书脊与正面两个面拼成立体盒子；位置、转角、抬起、倒影全部由翻页位置在布局 / 图层 / 绘制阶段算出。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ShelfBox(
    game: ScanGame,
    page: Int,
    pagerState: PagerState,
    geometry: ShelfGeometry,
    slotPitch: Float,
    viewport: Float,
    rowShift: () -> Float,
    rail: ShelfRail,
    dims: ShelfDims,
    shapes: ShelfBoxShapes,
    velocity: State<Float>,
    batchChangedAt: Long,
    hideTitleTag: Boolean,
    catalog: ShelfCatalogStage?,
    coverTints: Map<String, Color>,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onPlay: () -> Unit,
) {
    val cover by key(game.coverUri) { rememberCoverBitmap(game.coverUri) }
    if (catalog != null) {
        DisposableEffect(catalog, game.uri) { onDispose { catalog.forget(game.uri) } }
    }
    // 当前那一盒按它在屏幕上的实际像素换高清档（书脊和远处的盒子用网格档就够了）：同一时间只有当前那一盒多解一张
    val isHero by remember(pagerState, page) { derivedStateOf(structuralEqualityPolicy()) { pagerState.currentPage == page } }
    val heroCover by key(game.coverUri) { rememberCoverBitmap(game.coverUri.takeIf { isHero }, dims.heroTier) }
    val faceCover = cover ?: heroCover
    // 删除消散：与其他卡片风格一致，期间触摸由 dissolve 吞掉
    val dissolve = rememberLastNonNull(dissolvingGames[game.uri])
    val reveal = rememberCoverReveal(faceCover != null, CoverSurface.Flow)
    // 仅在入场 / 换批瞬间读取 settledPage，避免翻页停稳后触发全部 20~49 个 ShelfBox 全员重组
    val anchorPage = remember(batchChangedAt) { pagerState.settledPage }
    val density = LocalDensity.current
    val floorY = with(density) { (dims.topRoom + dims.coverHeight).toPx() }
    val floorDepth = with(density) { dims.floorDepth.toPx() }
    val lift = with(density) { dims.lift.toPx() }
    val engineColor = game.engine.coverColor()
    val reflectionAlpha = ShelfReflectionAlpha
    val trait = remember(game.uri) { shelfBookTrait(game.uri) }
    val errorColor = MaterialTheme.colorScheme.error
    val chamferLight = ShelfChamferLight
    val chamferDim = ShelfChamferDim
    val fog = ShelfFog
    // 活跃局部区隔离：离开正中 > 2.0 本的书脊共用夹断偏移，滑动途中不触发宽度重测与倒影/姿态重录
    val localOffset = remember(pagerState, page) {
        derivedStateOf(structuralEqualityPolicy()) {
            val o = page - pagerState.pagePosition()
            when {
                o > SHELF_ACTIVE_ZONE -> SHELF_ACTIVE_ZONE_CLAMP
                o < -SHELF_ACTIVE_ZONE -> -SHELF_ACTIVE_ZONE_CLAMP
                else -> o
            }
        }
    }
    val visibleWidthPx = remember(pagerState, page, geometry) {
        derivedStateOf(structuralEqualityPolicy()) {
            val off = localOffset.value
            val turn = if (abs(off) >= 1f) geometry.maxTurn else abs(geometry.yaw(off))
            geometry.visibleWidth(turn).roundToInt().coerceAtLeast(1)
        }
    }
    // 正面此刻转得多侧：只在换档时才让封面重画（见 shelfCoverMipLevel）
    val mipLevel = remember(pagerState, page, geometry) {
        derivedStateOf(structuralEqualityPolicy()) { shelfCoverMipLevel(geometry.yaw(localOffset.value)) }
    }
    val flatRail = rail.isFlat
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .shelfSlot(pagerState, page, geometry, slotPitch, rowShift, rail, viewport)
            .shelfRailPose(pagerState, page, geometry, rowShift, rail, floorY)
            // 首屏入场：离停稳位置越近越先立起来
            .staggeredEntrance(shelfBookEntranceIndex(page, anchorPage), stepMillis = 40L, replay = false)
            .shelfReflection(
                state = pagerState,
                page = page,
                geometry = geometry,
                rowShift = rowShift,
                rail = rail,
                viewport = viewport,
                offsetProvider = { localOffset.value },
                floorY = floorY,
                bookHeight = geometry.coverHeight,
                liftPx = lift,
                reflectionHeight = floorDepth,
                reflectionAlpha = reflectionAlpha,
                shadow = ShelfContactShadow,
                // 藏书阁起飞时隐藏书体；背后的悬浮影与玻璃倒影随起落连续渐隐/渐显
                bodyAlpha = {
                    val ca = if (catalog != null && game.uri in catalog.lentUris) catalog.lentAlpha else 1f
                    ca.coerceIn(0f, 1f)
                },
                groundAlpha = {
                    val cs = if (catalog != null && game.uri in catalog.lentUris) {
                        shelfCatalogGroundAlpha(catalog.recedeProgress)
                    } else {
                        1f
                    }
                    cs.coerceIn(0f, 1f)
                },
            )
            .padding(top = dims.topRoom, bottom = dims.floorDepth + dims.belowBoard)
            .shelfBoxPose(pagerState, { localOffset.value }, lift, velocity, trait)
            .gameRemovalDust(dissolve)
            .shelfBatchArrival(batchChangedAt, kotlin.math.abs(page - anchorPage))
            .pressSquish(scale = PressSquishDefaults.CardScale, charge = true)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .semantics { contentDescription = game.title }
            .shelfVisibleWidth(geometry) { visibleWidthPx.value },
    ) {
        ShelfSpine(
            game = game,
            shadeOverlay = { Modifier.shelfFaceShade({ localOffset.value }, geometry, spine = true) },
            fogOverlay = if (flatRail) null else {
                { Modifier.shelfRailFog(pagerState, page, geometry, rowShift, rail).background(fog) }
            },
            cover = cover ?: heroCover,
            reveal = reveal,
            hideTitleTag = hideTitleTag,
            engineColor = engineColor,
            dims = dims,
            modifier = Modifier
                .size(dims.spineDepth, dims.coverHeight)
                .shelfSpineFace({ localOffset.value }, geometry)
                .shelfCatalogSpine(catalog, game.uri)
                .dissolveTint(dissolve, errorColor),
        )
        ShelfFront(
            game = game,
            overlays = {
                Box(
                    Modifier
                        .fillMaxSize()
                        .shelfBevelOverlay(ShelfGloss, ShelfDepthShade),
                )
                Box(Modifier.fillMaxSize().shelfFrontGloss({ localOffset.value }, ShelfGloss))
                // 倒角高光：书脊在左时封面的倒角在右侧（开口那一侧）
                Box(
                    Modifier
                        .fillMaxSize()
                        .shelfChamferGlint({ localOffset.value }, geometry)
                        .shelfChamferGlintsOverlay(dims.chamfer, { false }, chamferLight, chamferDim),
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .shelfFaceShade({ localOffset.value }, geometry, spine = false)
                        .background(ShelfFaceShade),
                )
                if (!flatRail) {
                    Box(Modifier.fillMaxSize().shelfRailFog(pagerState, page, geometry, rowShift, rail).background(fog))
                }
                // 启动：印在被抽出来的那一盒封面底部，转到正中时浮现、离开时收起
                ShelfPlayBadge(
                    visibility = { shelfHeroness(localOffset.value) },
                    onClick = if (isHero) onPlay else null,
                )
            },
            cover = faceCover,
            heroCover = heroCover,
            reveal = reveal,
            engineColor = engineColor,
            coverWidth = dims.coverWidth,
            mipLevel = mipLevel,
            borderShapes = shapes,
            spineOnRight = { geometry.yaw(localOffset.value) < 0f },
            modifier = Modifier
                .size(dims.coverWidth, dims.coverHeight)
                .shelfFrontFace({ localOffset.value }, geometry, shapes)
                .shelfCatalogFront(
                    stage = catalog,
                    uri = game.uri,
                    pageIndex = page,
                    yawRadiansProvider = { geometry.yaw(page - pagerState.pagePosition()) },
                    tiltDegreesProvider = { HERO_TILT_DEGREES * shelfHeroness(page - pagerState.pagePosition()) },
                    scaleProvider = {
                        val off = page - pagerState.pagePosition()
                        val t = shelfSideness(off)
                        val rx = geometry.centerX(off) + rowShift()
                        shelfPoseScale(off) * (1f - (1f - trait.sizeScale) * t) * rail.scale(rx)
                    },
                    leanDegreesProvider = {
                        val off = page - pagerState.pagePosition()
                        trait.restLeanDegrees * shelfSideness(off)
                    },
                    frontShadeProvider = { geometry.faceShade(page - pagerState.pagePosition(), spine = false) },
                    spineShadeProvider = { geometry.faceShade(page - pagerState.pagePosition(), spine = true) },
                    heroFactorProvider = { shelfHeroness(page - pagerState.pagePosition()) },
                    tintProvider = { coverTints[game.coverUri] ?: engineColor },
                )
                .dissolveTint(dissolve, errorColor),
        )
    }
}

/**
 * 封面上的启动：一枚单层的小玻璃球，材质与页面卡片同源（默认白卡 / 深色卡、复古玻璃、白雾玻璃，比卡片更透、不挡封面），
 * 球心一个 ▶（用卡片正文色，不用主题色）；不再套圈、不再带文字，任何封面宽度下都是同一枚球，
 * 书架、翻开的书起飞与藏书阁里的封面上完全一致。读屏文案是「启动游戏」。
 * 随「被抽出」程度淡入（在图层里读位置，滑动中不重组）；离开正中后几乎透明，误触时也只会把那一盒转到正中。
 */
@Composable
internal fun BoxScope.ShelfPlayBadge(visibility: () -> Float, onClick: (() -> Unit)?) {
    val label = stringResource(R.string.game_launch_action)
    val surface = ShelfPlaySurface
    val content = TextColor
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = PLAY_BADGE_INSET)
            // 按压位移必须在外层：若放在带透明度的图层内侧，拖动略微偏离正中（alpha < 1）时
            // 外层自动离屏缓冲会按原布局框把偏移出的下半截裁切掉；跟手上限也收在底边距之内
            .pressSquish(enabled = onClick != null, follow = PLAY_BADGE_FOLLOW)
            .graphicsLayer {
                val raw = visibility()
                val v = when {
                    raw <= 0.002f -> 0f
                    raw >= 0.999f -> 1f
                    else -> raw
                }
                alpha = v
                val scale = 0.86f + 0.14f * v
                scaleX = scale
                scaleY = scale
                translationY = (1f - v) * 10.dp.toPx()
            }
            .size(PLAY_BALL_SIZE)
            .background(surface, CircleShape)
            .glassEdgeStroke(CircleShape, width = 1.dp, color = ShelfTrackOutline)
            .shelfGlassFinish(shape = CircleShape, corner = PLAY_BALL_SIZE / 2)
            .then(
                if (onClick != null) {
                    Modifier
                        .clickable(interactionSource = null, indication = null, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
                        .semantics(mergeDescendants = true) { contentDescription = label }
                } else {
                    Modifier
                },
            )
            .drawWithCache {
                val glyph = playTrianglePath(size, PLAY_BALL_GLYPH_RATIO)
                val round = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = size.minDimension * PLAY_GLYPH_ROUND,
                    join = androidx.compose.ui.graphics.StrokeJoin.Round,
                )
                onDrawBehind {
                    drawPath(glyph, content)
                    drawPath(glyph, content, style = round)
                }
            },
    ) { }
}

/** 启动球里的 ▶：外接框略偏右（三角形的重心偏左，这样看起来才居中）。 */
internal fun playTrianglePath(size: androidx.compose.ui.geometry.Size, ratio: Float = PLAY_GLYPH_RATIO): Path {
    val h = size.minDimension * ratio
    val w = h * 0.88f
    val cx = size.width / 2f + w * 0.1f
    val cy = size.height / 2f
    return Path().apply {
        moveTo(cx - w / 2f, cy - h / 2f)
        lineTo(cx + w / 2f, cy)
        lineTo(cx - w / 2f, cy + h / 2f)
        close()
    }
}

/**
 * 没有封面时正面的占位字（「Tyranor」+ 引擎名）：书架上那一盒、翻开的书起飞时的封面与藏书阁里的封面共用。
 * 字号按所在封面的宽度 [coverWidth] 等比（参照宽度 [PLACEHOLDER_REFERENCE_WIDTH]，大封面上的字不再显得小）：封面在书架、飞行途中、书柜里
 * 大小不同，字相对封面的大小始终不变，交接的那一刻不会突然放大缩小。
 */
@Composable
internal fun ShelfCoverPlaceholder(engineName: String, coverWidth: Dp, modifier: Modifier = Modifier) {
    val base = MaterialTheme.typography.bodyMedium
    val ratio = (coverWidth / PLACEHOLDER_REFERENCE_WIDTH).coerceIn(0.4f, 3.2f)
    val style = base.copy(
        fontSize = (base.fontSize.value * ratio).sp,
        lineHeight = if (base.lineHeight.isSp) (base.lineHeight.value * ratio).sp else base.lineHeight,
    )
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Tyranor", style = style, color = ShelfSpineText.copy(alpha = 0.7f), maxLines = 1)
        Text(
            engineName,
            style = style,
            color = ShelfSpineText,
            maxLines = 1,
            modifier = Modifier.padding(top = 4.dp * ratio),
        )
    }
}

/** 正面：封面（无封面时引擎色 + 引擎名占位）；玩过的游戏封面上挂一根主题色书签丝带。 */
@Composable
internal fun ShelfFront(
    game: ScanGame,
    overlays: @Composable () -> Unit,
    cover: ImageBitmap?,
    heroCover: ImageBitmap?,
    reveal: CoverReveal?,
    engineColor: Color,
    coverWidth: Dp,
    modifier: Modifier = Modifier,
    /** 书架上的这一盒正面转得有多侧（见 [shelfCoverMipLevel]）：给了就按它换水平预缩的封面，不给就一直用原图。 */
    mipLevel: State<Int>? = null,
    borderShapes: ShelfBoxShapes? = null,
    spineOnRight: (() -> Boolean)? = null,
) {
    val ribbon = MaterialTheme.colorScheme.primary
    val safeCover = cover?.takeUnless { it.asAndroidBitmap().isRecycled }
    val safeHero = heroCover?.takeUnless { it.asAndroidBitmap().isRecycled }
    Box(
        modifier
            .background(engineColor)
            .then(
                if (borderShapes != null && spineOnRight != null) {
                    Modifier.drawShelfFrontGlassBorder(borderShapes, spineOnRight)
                } else {
                    Modifier.glassBorder(androidx.compose.ui.graphics.RectangleShape)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        // 占位文字只在没有封面时组合：被封面盖住也照样会画，而且在透视下要逐字按路径绘制
        if (safeCover == null && safeHero == null) {
            ShelfCoverPlaceholder(game.engine.displayName, coverWidth, Modifier.clearAndSetSemantics { })
        }
        safeCover?.let { bitmap ->
            val mips = if (mipLevel != null) rememberShelfCoverMips(bitmap) else null
            Spacer(
                Modifier
                    .then(reveal?.image(Modifier.fillMaxSize()) ?: Modifier.fillMaxSize())
                    .shelfCoverMipped(bitmap, mips, mipLevel),
            )
        }
        // 抽到正中的那一盒换高清封面：高清图解出来后叠在网格档那张上面淡入，不是一帧换掉（换图的那一下会闪、清晰度突变）
        if (safeHero != null && safeHero.asAndroidBitmap() !== safeCover?.asAndroidBitmap()) {
            Image(
                bitmap = safeHero,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().shelfHeroCoverFade(safeHero, startOpaque = safeCover == null),
            )
        }
        if (isShelfLastPlayed(game)) ShelfCoverRibbon(coverWidth, ribbon)
        overlays()
    }
}

internal fun Modifier.drawShelfFrontGlassBorder(
    shapes: ShelfBoxShapes,
    spineOnRight: () -> Boolean,
): Modifier =
    if (!AppThemeColors.isGlass) {
        this
    } else {
        drawWithCache {
            val leftOutline = shapes.frontWithSpineLeft.createOutline(size, layoutDirection, this)
            val rightOutline = shapes.frontWithSpineRight.createOutline(size, layoutDirection, this)
            val stroke = Stroke(width = 0.5.dp.toPx())
            val color = GlassBorder
            onDrawWithContent {
                drawContent()
                drawOutline(
                    outline = if (spineOnRight()) rightOutline else leftOutline,
                    color = color,
                    style = stroke,
                )
            }
        }
    }

/**
 * 封面正面转得越侧，水平方向被压得越窄（转到九十度附近一整张封面挤进几个像素）。系统的 mipmap 是各向同性的：
 * 竖向没缩小、横向缩小五六倍时它选不出合适的一档，细密的线稿 / 网点直接被稀疏采样，转动途中满是闪烁的噪点。
 * 所以自己做一条「只缩宽度」的预缩链（宽度 ½ / ¼ / ⅛，每一级都是上一级横向取平均），再按正面此刻被压窄的程度
 * 选一档：落在所选一档上的横向缩小始终不到 2 倍，双线性采样就不会漏采。0 = 原图。
 */
