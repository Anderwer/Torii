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

/**
 * 游戏页「书架」卡片风格：游戏像一盒盒立在玻璃搁板上的游戏盒，整体气质照 galgame 标题画面来做。
 *
 * - 背景是当前游戏封面的大面积柔焦色晕（像 CG 背景），随滑动位置在相邻两本之间实时混合；
 * - 一排书立成一条水平直线、贴着下方对话框；居中的一盒正面朝外、被「抽出」（抬起、放大、外倾），封面底部浮着
 *   一枚单层的 ▶ 玻璃小球，点一下直接启动；其余侧转露出书脊（封面色调 + 书名——中日文逐字竖排、西文整行侧转——
 *   + 烟灰书腰与序号），每盒高矮略有不同、有的微微歪着；上次游玩的那一本封面上挂一根小书签丝带；
 * - 游戏很少时盒子转得浅一些，两侧也露出封面，不会只剩一排孤零零的书脊；
 * - 下方是 ADV 对话框：名牌写引擎，正文是游戏名与一句打字机台词（短短一句，没有说明与角标），再下面是累计时长 /
 *   上次游玩 / 最近一次三格数据；宽屏时左边另有「我的书架」卡；
 * - 最下面是一根似有似无的进度轨道（静止时很淡，滑动 / 拖动时浮现），拖动快速定位，气泡提示正在经过的游戏。
 *
 * 横向拖动 / 甩动书架翻找（甩一下能翻过一串）；点书脊先把那一盒转到正中，点正中的盒子打开底部操作抽屉，
 * 长按打开操作弹窗。打开时直接停在最近玩过的那一盒。
 */
@Composable
internal fun GameShelf(
    games: List<ScanGame>,
    isInteractive: () -> Boolean,
    onGameClick: (ScanGame) -> Unit,
    onGameLongClick: (ScanGame) -> Unit,
    catalog: ShelfCatalogStage? = null,
    initialUri: () -> String? = { null },
    onCurrentGameChanged: ((ScanGame) -> Unit)? = null,
    onSettledGameChanged: ((String) -> Unit)? = null,
) {
    val hideTitleTag by AppSettingsStore.gameCardTitleTagState.collectSettingAsState()
    val latestGamesState = rememberUpdatedState(games)
    val latestGames by latestGamesState
    val pagerState = remember { PagerState(currentPage = shelfFocusPage(games, initialUri()), pageCount = { latestGames.size }) }
    val scope = rememberCoroutineScope()
    val knobSeek = rememberShelfKnobSeek()
    val scrubbing = remember(pagerState) { mutableStateOf(false) }

    val notifyCurrentGame by rememberUpdatedState(onCurrentGameChanged)
    val notifySettledGame by rememberUpdatedState(onSettledGameChanged)
    val latestInteractive by rememberUpdatedState(isInteractive)
    val pendingUri = catalog?.pendingFocusUri
    val focusToken = catalog?.focusRequestToken
    val interactive = isInteractive()
    val adjustmentGuard = remember(pagerState, games) {
        val adjustment = Snapshot.withoutReadObservation {
            val uri = pagerState.currentShelfPageKey()
            val page = shelfPageAdjustment(games, pagerState.currentPage, uri) ?: return@withoutReadObservation null
            page to if (uri != null && games.getOrNull(page)?.uri == uri) pagerState.currentPageOffsetFraction else 0f
        }
        ShelfPageAdjustmentGuard(adjustment)
    }
    LaunchedEffect(pagerState, games, catalog, interactive, pendingUri, focusToken) {
        val target = adjustmentGuard.consumeIfReady(
            interactive = latestInteractive(),
            hasPendingFocus = catalog?.pendingFocusUri != null,
        )
        if (target != null) {
            pagerState.requestScrollToPage(target.first, target.second)
        }
    }
    LaunchedEffect(pagerState, games, catalog, focusToken, pendingUri, interactive) {
        if (!latestInteractive() || games.isEmpty()) return@LaunchedEffect
        if (catalog != null && focusToken != null && pendingUri != null) {
            val requestPage = games.indexOfFirst { it.uri == pendingUri }
            if (requestPage < 0) {
                if (latestGames.none { it.uri == pendingUri }) catalog.clearPendingFocus(focusToken)
                return@LaunchedEffect
            }
            fun requestIsPending() = catalog.focusRequestToken == focusToken && catalog.pendingFocusUri == pendingUri &&
                latestGames.getOrNull(requestPage)?.uri == pendingUri && latestInteractive()
            if (!requestIsPending()) return@LaunchedEffect
            if (!pagerState.isShelfPageCentered(requestPage, pendingUri)) {
                with(pagerState) {
                    scroll(MutatePriority.PreventUserInput) {
                        if (requestIsPending()) updateCurrentPage(requestPage)
                    }
                }
            }
            snapshotFlow { !requestIsPending() || pagerState.isShelfPageCentered(requestPage, pendingUri) }.first { it }
            if (requestIsPending() && pagerState.isShelfPageCentered(requestPage, pendingUri)) {
                catalog.markFocusAligned(focusToken, pendingUri)
            }
        }
    }
    LaunchedEffect(pagerState, catalog) {
        snapshotFlow {
            val page = pagerState.currentPage
            val uri = latestGames.getOrNull(page)?.uri
            uri?.takeIf { latestInteractive() && catalog?.pendingFocusUri == null && pagerState.currentShelfPageKey() == it }
        }.collect { uri ->
            if (uri != null && latestInteractive()) {
                latestGames.getOrNull(pagerState.currentPage)?.takeIf { it.uri == uri }?.let { notifyCurrentGame?.invoke(it) }
            }
        }
    }
    LaunchedEffect(pagerState, catalog) {
        snapshotFlow {
            if (pagerState.isScrollInProgress || scrubbing.value || knobSeek.active ||
                !latestInteractive() || catalog?.pendingFocusUri != null
            ) {
                null
            } else {
                val page = pagerState.settledPage
                latestGames.getOrNull(page)?.uri?.takeIf { pagerState.isShelfPageCentered(page, it) }
            }
        }.collect { uri -> if (uri != null) notifySettledGame?.invoke(uri) }
    }

    // 书架上的宋体：一出现就在后台把系统字体读好，避免首帧同步加载
    val locale = LocalLocale.current.platformLocale
    LaunchedEffect(locale) { withContext(Dispatchers.IO) { warmBookSerif(locale) } }
    val listChangedAt = rememberCoverBatchChange(games)
    // 点按进度轨道跳转时旋钮自己飞过去；跳转途中翻页触觉静音（只在点按那一下震）
    // 手指翻过一本书脊轻点一下（程序化滚动、刻度尺定位不重复震）
    PagerTickHaptics(pagerState, muted = { knobSeek.active })
    // 每本封面的主色（背景色晕解出来时顺手算一次）：正中那一盒脚下与身后的光用它
    val coverTints = remember { mutableStateMapOf<String, Color>() }
    LaunchedEffect(games) {
        val active = games.mapNotNullTo(HashSet(games.size)) { it.coverUri }
        coverTints.keys.retainAll(active)
    }
    // 直接启动：不经操作抽屉，走与桌面快捷方式相同的启动蹦床（Artemis 补丁确认、存档格式确认、SystemNNN、
    // 错误提示都在里面），书架只负责发起
    val launchContext = LocalContext.current
    val launchGame: (ScanGame) -> Unit = { game ->
        // Torii 不做桌面快捷方式
    }
    val centerGame: (Int) -> Unit = { page ->
        if (isInteractive()) scope.launch { if (isInteractive()) pagerState.centerCover(page) }
    }


    // 手指是否按在书架上告诉藏书阁舞台：退场收尾要等手指抬起再交付，否则覆盖层离开组合会取消这次触摸（见 dismissWhenShelfReleased）
    DisposableEffect(catalog) { onDispose { catalog?.onShelfTouch(false) } }
    Box(
        Modifier.fillMaxSize().shelfTouchIntent(
            onTouchDown = { if (isInteractive()) catalog?.interruptExit() },
            onTouchingChanged = { touching -> catalog?.onShelfTouch(touching) },
        ),
    ) {
        ShelfBackdrop(pagerState, games, coverTints, Modifier.fillMaxSize())
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = glassNavBottomInset()),
        ) {
            val chrome = shelfChromeForHeight(maxHeight, LocalDensity.current.fontScale, games.size > 1)
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                ShelfStage(
                    games = games,
                    latestGamesState = latestGamesState,
                    pagerState = pagerState,
                    hideTitleTag = hideTitleTag,
                    batchChangedAt = listChangedAt,
                    coverTints = coverTints,
                    catalog = catalog,
                    isInteractive = isInteractive,
                    onGameClick = onGameClick,
                    onGameLongClick = onGameLongClick,
                    onPlay = launchGame,
                    onCenter = centerGame,
                    // 旋转过渡：书架的书不逐帧重排，第一帧按最终尺寸排好后等比缩放贴进分给它的矩形（见 rotationMorphBlock）
                    modifier = Modifier.fillMaxWidth().weight(1f).rotationMorphBlock(),
                )
                if (chrome.infoHeight > 0.dp) {
                    ShelfInfoRow(
                        pagerState = pagerState,
                        knobSeek = knobSeek,
                        scrubbing = scrubbing,
                        games = games,
                        hideTitleTag = hideTitleTag,
                        onContinue = centerGame,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = chrome.infoHeight)
                            .shelfCatalogChromeRecede(catalog)
                            .staggeredEntrance(SHELF_INFO_ENTRANCE_INDEX, distance = 20.dp, stepMillis = 40L)
                            .padding(start = 20.dp, end = 20.dp, top = 6.dp),
                    )
                }
                if (chrome.showScrubber) {
                    ShelfScrubber(
                        pagerState = pagerState,
                        knobSeek = knobSeek,
                        scrubbingState = scrubbing,
                        games = games,
                        hideTitleTag = hideTitleTag,
                        isInteractive = isInteractive,
                        modifier = Modifier
                            .fillMaxWidth()
                            .shelfCatalogChromeRecede(catalog)
                            .staggeredEntrance(SHELF_SCRUBBER_ENTRANCE_INDEX, distance = 16.dp, stepMillis = 40L)
                            .padding(top = SCRUBBER_TOP_SPACE, bottom = SCRUBBER_BOTTOM_SPACE),
                    )
                } else if (chrome.singleGameSpacer) {
                    Spacer(Modifier.height(SINGLE_GAME_SPACER))
                }
            }
        }
    }
}

internal data class ShelfChrome(val infoHeight: Dp, val showScrubber: Boolean, val singleGameSpacer: Boolean)

internal fun shelfChromeForHeight(height: Dp, fontScale: Float, multipleGames: Boolean): ShelfChrome {
    val spare = height - MIN_STAGE_HEIGHT
    val bottomSpace = if (multipleGames) RULER_HEIGHT + SCRUBBER_TOP_SPACE + SCRUBBER_BOTTOM_SPACE else SINGLE_GAME_SPACER
    val showBottomSpace = spare >= bottomSpace
    val infoHeight = (spare - if (showBottomSpace) bottomSpace else 0.dp)
        .takeIf { it >= MIN_INFO_HEIGHT * fontScale.coerceAtLeast(1f) } ?: 0.dp
    return ShelfChrome(infoHeight, multipleGames && showBottomSpace, !multipleGames && showBottomSpace)
}

internal fun shelfStageScale(heightBudget: Dp): Float = (heightBudget / MIN_STAGE_HEIGHT).coerceIn(0f, 1f)

internal fun shelfCoverWidthForHeight(heightBudget: Dp): Dp =
    MIN_COVER_WIDTH * shelfStageScale(heightBudget) +
        ((heightBudget - MIN_STAGE_HEIGHT) * (SHELF_COVER_ASPECT_RATIO / (1f + FLOOR_RATIO + LIFT_ROOM_RATIO))).coerceAtLeast(0.dp)

internal fun shelfFocusPage(games: List<ScanGame>, uri: String?): Int =
    games.indexOfFirst { it.uri == uri }.takeIf { it >= 0 }
        ?: games.indices.maxByOrNull { games[it].openTime }?.takeIf { games[it].openTime > 0L }
        ?: 0

internal fun shelfPageKey(games: List<ScanGame>, page: Int): Any =
    games.getOrNull(page)?.uri ?: page

internal fun shelfPageAdjustment(games: List<ScanGame>, page: Int, measuredUri: String?): Int? {
    if (games.isEmpty()) return null
    if (measuredUri != null) {
        return if (games.getOrNull(page)?.uri == measuredUri) null else shelfFocusPage(games, measuredUri)
    }
    return if (page in games.indices) null else page.coerceIn(0, games.lastIndex)
}

/**
 * 单份 `games` 列表对应的书架页调整一次性守卫：
 * 在 `games` 变化的那次组合中基于当时的测量键算好目标页与偏移，仅允许应用一次；
 * 仅因不可交互延后时在恢复交互后补应用一次，若曾被藏书阁聚焦请求延后则在聚焦结束后作废，
 * 不再应用；已应用后即使再次经历 `interactive` 的 `false -> true` 也不会重放，避免覆盖用户之后的翻页。
 */
internal class ShelfPageAdjustmentGuard(
    val adjustment: Pair<Int, Float>?,
) {
    var applied: Boolean = false
        private set
    var deferredByFocus: Boolean = false
        private set
    var dropped: Boolean = false
        private set

    fun consumeIfReady(
        interactive: Boolean,
        hasPendingFocus: Boolean,
    ): Pair<Int, Float>? {
        if (applied || dropped || adjustment == null) return null
        if (hasPendingFocus) {
            deferredByFocus = true
            return null
        }
        if (deferredByFocus) {
            dropped = true
            return null
        }
        if (!interactive) return null
        applied = true
        return adjustment
    }
}

internal fun PagerState.currentShelfPageKey(): String? {
    val page = currentPage
    val visible = layoutInfo.visiblePagesInfo
    for (index in visible.indices) {
        val info = visible[index]
        if (info.index == page) return info.key as? String
    }
    return null
}

internal fun PagerState.isShelfPageCentered(page: Int, uri: String): Boolean =
    currentPage == page && currentPageOffsetFraction == 0f && !isScrollInProgress &&
        layoutInfo.visiblePagesInfo.any { it.index == page && it.key == uri && it.offset == 0 }
