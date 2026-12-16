package com.winlator.torii.ui.game.shelf

import com.winlator.torii.ui.game.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.winlator.R
import com.winlator.torii.core.engine.EngineType
import com.winlator.torii.core.game.model.GameLibraryConditions
import com.winlator.torii.core.game.model.GameTitleTags
import com.winlator.torii.core.game.model.ScanGame
import com.winlator.torii.core.settings.AppSettingsStore
import com.winlator.torii.theme.AppComponentShape
import com.winlator.torii.theme.BookSerif
import com.winlator.torii.theme.BookSerifBold
import com.winlator.torii.theme.AppThemeColors
import com.winlator.torii.theme.GlassBorder
import com.winlator.torii.theme.MilkGlassPanelBackground
import com.winlator.torii.theme.PageSecondaryTextColor
import com.winlator.torii.theme.PageTextColor
import com.winlator.torii.theme.SecondaryTextColor
import com.winlator.torii.theme.ShelfBoardEdge
import com.winlator.torii.theme.ShelfCatalogAlcoveShadow
import com.winlator.torii.theme.ShelfCatalogBackdrop
import com.winlator.torii.theme.ShelfCatalogCabinetFrame
import com.winlator.torii.theme.ShelfCatalogChipBorder
import com.winlator.torii.theme.ShelfCatalogChipSurface
import com.winlator.torii.theme.ShelfCatalogHeaderRule
import com.winlator.torii.theme.ShelfCatalogHeaderSurface
import com.winlator.torii.theme.ShelfCatalogPlaqueSurface
import com.winlator.torii.theme.ShelfCatalogPlaqueText
import com.winlator.torii.theme.ShelfCatalogSectionRule
import com.winlator.torii.theme.ShelfChamferDim
import com.winlator.torii.theme.ShelfChamferLight
import com.winlator.torii.theme.ShelfContactShadow
import com.winlator.torii.theme.ShelfDepthShade
import com.winlator.torii.theme.ShelfFaceShade
import com.winlator.torii.theme.ShelfGloss
import com.winlator.torii.theme.ShelfLedgeRim
import com.winlator.torii.theme.ShelfLedgeSurface
import com.winlator.torii.theme.ShelfObiSurface
import com.winlator.torii.theme.ShelfSelectedGilt
import com.winlator.torii.theme.ShelfObiText
import com.winlator.torii.theme.TextColor
import com.winlator.torii.theme.glassEdgeStroke
import com.winlator.torii.theme.glassPageBackground
import com.winlator.torii.theme.shelfCatalogSelectedChipBorder
import com.winlator.torii.theme.shelfCatalogSelectedChipText
import com.winlator.torii.ui.common.AppSearchField
import com.winlator.torii.ui.common.LocalSlidingTabLightPanel
import com.winlator.torii.ui.common.NoIndication
import com.winlator.torii.ui.common.NoRippleButton
import com.winlator.torii.ui.common.collectSettingAsState
import com.winlator.torii.ui.common.motion.rotationMorphBlock
import com.winlator.torii.ui.common.motion.BlurCrossfade
import com.winlator.torii.ui.common.motion.BlurVisibility
import com.winlator.torii.ui.common.motion.CoverSurface
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import com.winlator.torii.ui.common.SlidingTabRow
import com.winlator.torii.ui.common.motion.ListItemPlacement
import com.winlator.torii.ui.common.motion.MotionHaptics
import com.winlator.torii.ui.common.motion.PressSquishDefaults
import com.winlator.torii.ui.common.motion.RollingNumberText
import com.winlator.torii.ui.common.motion.listItemMotion
import com.winlator.torii.ui.common.motion.pressSquish
import com.winlator.torii.ui.common.motion.rememberCoverReveal
import com.winlator.torii.ui.common.motion.rememberScrollJellyState
import com.winlator.torii.ui.common.motion.scrollJelly
import com.winlator.torii.ui.common.motion.scrollJellyHost
import com.winlator.torii.ui.common.privacy.DismissOnAppLockEffect
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

/** 按引擎分架时的书柜章节横梁铭牌。 */
@Composable
internal fun ShelfCatalogSectionBanner(
    engine: EngineType,
    count: Int,
    tierHint: Int,
    cabinetInset: Dp,
    stileWidth: Dp,
    motion: ShelfCatalogMotion,
    modifier: Modifier = Modifier,
) {
    val engineColor = engine.coverColor()
    val ruleColor = ShelfCatalogSectionRule
    val plaqueBg = ShelfCatalogPlaqueSurface
    val plaqueFg = ShelfCatalogPlaqueText
    val frameColor = ShelfCatalogCabinetFrame
    val rimColor = ShelfLedgeRim

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = cabinetInset)
            .shelfCatalogSectionEntrance(motion, tierHint)
            .drawBehind {
                val stPx = stileWidth.toPx()
                drawRect(frameColor, topLeft = Offset.Zero, size = Size(stPx, size.height))
                drawRect(frameColor, topLeft = Offset(size.width - stPx, 0f), size = Size(stPx, size.height))
                drawLine(rimColor.copy(alpha = 0.45f), Offset(stPx, 0f), Offset(stPx, size.height), strokeWidth = 0.8.dp.toPx())
                drawLine(rimColor.copy(alpha = 0.45f), Offset(size.width - stPx, 0f), Offset(size.width - stPx, size.height), strokeWidth = 0.8.dp.toPx())
            }
            .padding(start = stileWidth + 10.dp, end = stileWidth + 10.dp, top = 10.dp, bottom = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(AppComponentShape)
                    .background(plaqueBg, AppComponentShape)
                    .border(0.7.dp, ruleColor, AppComponentShape)
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.size(7.dp).background(engineColor, CircleShape))
                Text(
                    text = engine.displayName,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = BookSerifBold,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = plaqueFg,
                    maxLines = 1,
                )
            }
            Box(Modifier.weight(1f).height(1.dp).background(ruleColor))
            Text(
                text = stringResource(R.string.game_shelf_catalog_section_count, count),
                style = MaterialTheme.typography.bodyMedium,
                color = PageSecondaryTextColor,
                maxLines = 1,
            )
        }
    }
}

/** 预缓存画刷后的单层立体书柜绘制背景（左右柜柱、凹槽暗影、预计算接触影/聚焦光晕与厚搁板），供「书脊」与「封面」双形态共用。 */
internal fun Modifier.shelfCatalogTierScaffold(
    rowBooksSpan: Dp,
    focusCenterOffset: Dp?,
    focusItemWidth: Dp,
    floorYDp: Dp,
    alcoveTopFractionHeight: Dp,
    stileWidth: Dp,
    interiorInset: Dp,
    glowRadiusScale: Float,
    frameColor: Color,
    alcoveShadow: Color,
    boardColor: Color,
    boardEdge: Color,
    rimColor: Color,
    contactColor: Color,
    depthShade: Color,
    accent: Color,
    peek: ShelfCatalogTierPeekState? = null,
    focusIndex: Int = -1,
): Modifier = drawWithCache {
    val stPx = stileWidth.toPx()
    val floorY = floorYDp.toPx()
    val depthPx = TIER_LEDGE_DEPTH.toPx()
    val edgePx = TIER_BOARD_EDGE.toPx()
    val underPx = TIER_UNDER_SHADOW.toPx()
    val booksStartX = stPx + interiorInset.toPx()
    val innerLeft = stPx
    val innerRight = (size.width - stPx).coerceAtLeast(innerLeft + 1f)
    val alcoveTopH = alcoveTopFractionHeight.toPx().coerceAtLeast(1f)
    val wallShadowW = 18.dp.toPx()

    val alcoveTopBrush = Brush.verticalGradient(
        0f to alcoveShadow,
        0.45f to alcoveShadow.copy(alpha = alcoveShadow.alpha * 0.45f),
        1f to Color.Transparent,
        startY = 0f,
        endY = alcoveTopH,
    )
    val leftWallBrush = Brush.horizontalGradient(
        0f to alcoveShadow.copy(alpha = alcoveShadow.alpha * 0.65f),
        1f to Color.Transparent,
        startX = innerLeft,
        endX = innerLeft + wallShadowW,
    )
    val rightWallBrush = Brush.horizontalGradient(
        0f to Color.Transparent,
        1f to alcoveShadow.copy(alpha = alcoveShadow.alpha * 0.65f),
        startX = innerRight - wallShadowW,
        endX = innerRight,
    )
    val topBrush = Brush.verticalGradient(
        0f to boardColor.copy(alpha = boardColor.alpha * 0.66f),
        1f to boardColor,
        startY = floorY,
        endY = floorY + depthPx,
    )
    val underBrush = Brush.verticalGradient(
        0f to depthShade,
        1f to Color.Transparent,
        startY = floorY + depthPx + edgePx,
        endY = floorY + depthPx + edgePx + underPx,
    )
    val rowSpanW = rowBooksSpan.toPx().coerceAtLeast(0f)
    val contactTopY = floorY - depthPx * 0.12f
    val contactEndY = floorY + depthPx * 0.85f
    val contactBrush = Brush.verticalGradient(
        0f to contactColor,
        0.55f to contactColor.copy(alpha = contactColor.alpha * 0.4f),
        1f to Color.Transparent,
        startY = contactTopY,
        endY = contactEndY,
    )
    val glowBrushAndTop = if (focusCenterOffset != null) {
        val cx = booksStartX + focusCenterOffset.toPx()
        val glowR = (focusItemWidth.toPx() * glowRadiusScale).coerceAtLeast(1f)
        val brush = Brush.radialGradient(
            0f to accent.copy(alpha = 0.38f),
            0.55f to accent.copy(alpha = 0.14f),
            1f to Color.Transparent,
            center = Offset(cx, floorY + depthPx * 0.46f),
            radius = glowR,
        )
        Triple(brush, Offset(cx - glowR, floorY - depthPx * 0.35f), Size(glowR * 2f, depthPx * 1.85f))
    } else {
        null
    }

    onDrawBehind {
        drawRect(alcoveTopBrush, topLeft = Offset(innerLeft, 0f), size = Size(innerRight - innerLeft, alcoveTopH))
        drawRect(leftWallBrush, topLeft = Offset(innerLeft, 0f), size = Size(wallShadowW, floorY))
        drawRect(rightWallBrush, topLeft = Offset(innerRight - wallShadowW, 0f), size = Size(wallShadowW, floorY))

        drawRect(frameColor, topLeft = Offset.Zero, size = Size(stPx, size.height))
        drawRect(frameColor, topLeft = Offset(innerRight, 0f), size = Size(stPx, size.height))
        drawLine(rimColor.copy(alpha = 0.55f), Offset(stPx, 0f), Offset(stPx, size.height), strokeWidth = 0.85.dp.toPx())
        drawLine(rimColor.copy(alpha = 0.55f), Offset(innerRight, 0f), Offset(innerRight, size.height), strokeWidth = 0.85.dp.toPx())

        drawRect(topBrush, topLeft = Offset(innerLeft, floorY), size = Size(innerRight - innerLeft, depthPx))
        clipRect(left = innerLeft, top = 0f, right = innerRight, bottom = size.height) {
            if (rowSpanW > 0f) {
                val startShift = peek?.bookShiftPx(0) ?: 0f
                val last = (peek?.bookCount ?: 0) - 1
                val endShift = if (peek != null && last >= 0) peek.bookShiftPx(last) + peek.extraWidthPx(last) else 0f
                drawRect(contactBrush, topLeft = Offset(booksStartX + startShift, contactTopY), size = Size(rowSpanW + endShift - startShift, contactEndY - contactTopY))
            }
            if (glowBrushAndTop != null) {
                val shift = peek?.bookShiftPx(focusIndex) ?: 0f
                val alpha = (1f - (peek?.progressOf(focusIndex) ?: 0f) * 2.5f).coerceIn(0f, 1f)
                withTransform({ translate(shift, 0f) }) {
                    drawOval(brush = glowBrushAndTop.first, topLeft = glowBrushAndTop.second, size = glowBrushAndTop.third, alpha = alpha)
                }
            }
        }

        drawRect(boardEdge, topLeft = Offset(0f, floorY + depthPx), size = Size(size.width, edgePx))
        drawLine(rimColor, Offset(innerLeft, floorY + depthPx), Offset(innerRight, floorY + depthPx), strokeWidth = 1.dp.toPx())
        drawLine(rimColor.copy(alpha = rimColor.alpha * 0.5f), Offset(innerLeft, floorY), Offset(innerRight, floorY), strokeWidth = 0.75.dp.toPx())
        drawRect(underBrush, topLeft = Offset(innerLeft, floorY + depthPx + edgePx), size = Size(innerRight - innerLeft, underPx))
    }
}

internal fun formatShelfCatalogRangeText(startIndex: Int, count: Int): String {
    val first = startIndex + 1
    val last = startIndex + count
    return if (first == last) {
        String.format(Locale.ROOT, "%02d", first)
    } else {
        String.format(Locale.ROOT, "%02d — %02d", first, last)
    }
}

/** 区间铭牌胶囊（注意调用方将 `.shelfCatalogLedgeEntrance` 置於最前以防首帧空框透出）。 */
@Composable
internal fun ShelfCatalogRangePlaque(
    text: String,
    plaqueBg: Color,
    plaqueFg: Color,
    ruleColor: Color,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
        color = plaqueFg,
        maxLines = 1,
        modifier = modifier
            .clip(AppComponentShape)
            .background(plaqueBg.copy(alpha = 0.86f), AppComponentShape)
            .border(0.6.dp, ruleColor.copy(alpha = 0.65f), AppComponentShape)
            .padding(horizontal = 7.dp, vertical = 2.dp)
            .clearAndSetSemantics { },
    )
}

/**
 * 藏书阁一层竖排立脊书柜格（各本书脊按自然厚薄靠左依次排布、层末空位自然留白，相邻缝宽随 uri 轻微变化）。
 */
@Composable
internal fun ShelfCatalogVerticalTierRow(
    tier: ShelfCatalogRowItem.VerticalTier,
    columns: Int,
    cabinetInset: Dp,
    stileWidth: Dp,
    interiorInset: Dp,
    baseCellWidthPx: Float,
    innerWidthPx: Int,
    trailingLeanReservePx: Float,
    spineHeight: Dp,
    currentFocusUri: String?,
    hideTitleTag: Boolean,
    accent: Color,
    highlightStroke: Color,
    verticalSpineShape: androidx.compose.ui.graphics.Shape,
    currentLabel: String,
    motion: ShelfCatalogMotion,
    batchChangedAt: Long,
    onPickGame: (ScanGame) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val topRoom = VERTICAL_TIER_TOP_ROOM
    val shelfStackHeight = TIER_LEDGE_DEPTH + TIER_BOARD_EDGE + TIER_UNDER_SHADOW
    val tierGapsPx = remember(tier.games, density.density) {
        allocateShelfCatalogSpineGapsPx(tier.games.map { it.uri }, density.density)
    }
    val tierWidthsPx = remember(
        tier.games,
        columns,
        baseCellWidthPx,
        innerWidthPx,
        tierGapsPx,
        trailingLeanReservePx,
    ) {
        allocateShelfCatalogSpineWidths(
            uris = tier.games.map { it.uri },
            maxColumns = columns,
            baseCellWidthPx = baseCellWidthPx,
            innerWidthPx = innerWidthPx,
            gapsSumPx = tierGapsPx.sum(),
            trailingLeanReservePx = trailingLeanReservePx,
        )
    }
    val focusIndex = remember(tier.games, currentFocusUri) {
        if (currentFocusUri == null) -1 else tier.games.indexOfFirst { it.uri == currentFocusUri }
    }
    val rowBooksSpan = remember(tierWidthsPx, tierGapsPx, density) {
        val sumPx = tierWidthsPx.sum() + tierGapsPx.sum()
        with(density) { sumPx.toDp() }
    }
    val focusLayout = remember(tierWidthsPx, tierGapsPx, focusIndex, density) {
        if (focusIndex !in tierWidthsPx.indices) {
            null
        } else {
            var offsetPx = 0
            for (i in 0 until focusIndex) offsetPx += tierWidthsPx[i] + tierGapsPx[i]
            val centerDp = with(density) { (offsetPx + tierWidthsPx[focusIndex] * 0.5f).toDp() }
            val widthDp = with(density) { tierWidthsPx[focusIndex].toDp() }
            centerDp to widthDp
        }
    }
    val rangeText = remember(tier.startIndex, tier.games.size) {
        formatShelfCatalogRangeText(tier.startIndex, tier.games.size)
    }
    val isLeaving = LocalShelfCatalogLeavingWall.current
    val tierHeightsPx = remember(tier.games, spineHeight, density.density) {
        FloatArray(tier.games.size) { idx ->
            with(density) { (spineHeight * shelfCatalogSpineHeightFactor(tier.games[idx].uri)).toPx() }
        }
    }
    val bookBottomOffsetsPx = remember(tier.games, currentFocusUri, density.density) {
        IntArray(tier.games.size) { index ->
            val uri = tier.games[index].uri
            with(density) { (if (uri == currentFocusUri) SPINE_FOCUS_LIFT else (-shelfCatalogSpineRecess(uri).liftDp).dp).roundToPx() }
        }
    }
    val peekState = rememberShelfCatalogTierPeekState(
        motion = motion,
        widthsPx = tierWidthsPx,
        gapsPx = tierGapsPx,
        bookHeightsPx = tierHeightsPx,
        bookBottomOffsetsPx = bookBottomOffsetsPx,
        innerWidthPx = innerWidthPx,
    )
    val canStartPeek by rememberUpdatedState {
        !isLeaving &&
            motion.hasEntered &&
            !motion.morphing &&
            !motion.closing &&
            !motion.isSpinePeeking &&
            tier.games.isNotEmpty()
    }

    // 书柜书格局部固定为物理从左到右：保证 RTL 环境下书本排布、接触影、选中光晕、离屏外推与长按/横拖翻看命中共享同一坐标系。
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = cabinetInset)
            .shelfCatalogLedgeEntrance(motion, tier.rowGridIndex, ShelfCatalogLayoutMode.SPINES),
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(topRoom + spineHeight + shelfStackHeight + VERTICAL_TIER_PLAQUE_EXTRA)
                .shelfCatalogTierScaffold(
                    rowBooksSpan = rowBooksSpan,
                    focusCenterOffset = focusLayout?.first,
                    focusItemWidth = focusLayout?.second ?: 0.dp,
                    floorYDp = topRoom + spineHeight,
                    alcoveTopFractionHeight = topRoom + spineHeight * 0.28f,
                    stileWidth = stileWidth,
                    interiorInset = interiorInset,
                    glowRadiusScale = 1.4f,
                    peek = peekState,
                    focusIndex = focusIndex,
                    frameColor = ShelfCatalogCabinetFrame,
                    alcoveShadow = ShelfCatalogAlcoveShadow,
                    boardColor = ShelfLedgeSurface,
                    boardEdge = ShelfBoardEdge,
                    rimColor = ShelfLedgeRim,
                    contactColor = ShelfContactShadow,
                    depthShade = ShelfDepthShade,
                    accent = ShelfSelectedGilt,
                ),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = stileWidth + interiorInset, end = stileWidth + interiorInset)
                .drawWithCache {
                    val extraBottom = TIER_LEDGE_DEPTH.toPx()
                    onDrawWithContent {
                        clipRect(left = 0f, top = 0f, right = size.width, bottom = size.height + extraBottom) {
                            this@onDrawWithContent.drawContent()
                        }
                    }
                }
                .shelfCatalogVerticalTierPeekGesture(peekState) { canStartPeek() },
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.Bottom,
        ) {
            tier.games.forEachIndexed { col, game ->
                val bookWidth = with(density) { tierWidthsPx[col].toDp() }
                val isCurrent = game.uri == currentFocusUri
                val lean = shelfCatalogEndBookLeanDegrees(
                    colIndex = col,
                    tierCount = tier.games.size,
                    maxColumns = columns,
                    isCurrent = isCurrent,
                )
                // 按书身份分组合：搜索 / 筛选后这一格换了另一本，就是一本新书立起来（见 shelfBatchArrival），不是原地换了张脸
                key(game.uri) {
                    ShelfCatalogVerticalSpine(
                        game = game,
                        globalIndex = tier.startIndex + col,
                        rowGridIndex = tier.rowGridIndex,
                        colIndex = col,
                        spineWidth = bookWidth,
                        maxHeight = spineHeight,
                        topRoom = topRoom,
                        isCurrent = isCurrent,
                        leanDegrees = lean,
                        hideTitleTag = hideTitleTag,
                        accent = accent,
                        highlightStroke = highlightStroke,
                        spineShape = verticalSpineShape,
                        currentLabel = currentLabel,
                        motion = motion,
                        peekState = peekState,
                        batchChangedAt = batchChangedAt,
                        onClick = { onPickGame(game) },
                    )
                }
                if (col < tier.games.lastIndex) {
                    Spacer(Modifier.width(with(density) { tierGapsPx[col].toDp() }))
                }
            }
        }

        ShelfCatalogRangePlaque(
            text = rangeText,
            plaqueBg = ShelfCatalogPlaqueSurface,
            plaqueFg = ShelfCatalogPlaqueText,
            ruleColor = ShelfCatalogSectionRule,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = stileWidth + interiorInset, bottom = 2.dp),
        )
    }
    }
}

/** 竖排单本立脊：复用 [ShelfCatalogVerticalSpineFace] 精装立体外观并接入编队测量、翻看与整层波纹进场。 */
@Composable
internal fun ShelfCatalogVerticalSpine(
    game: ScanGame,
    globalIndex: Int,
    rowGridIndex: Int,
    colIndex: Int,
    spineWidth: Dp,
    maxHeight: Dp,
    topRoom: Dp,
    isCurrent: Boolean,
    leanDegrees: Float,
    hideTitleTag: Boolean,
    accent: Color,
    highlightStroke: Color,
    spineShape: androidx.compose.ui.graphics.Shape,
    currentLabel: String,
    motion: ShelfCatalogMotion,
    peekState: ShelfCatalogTierPeekState,
    batchChangedAt: Long,
    onClick: () -> Unit,
) {
    DisposableEffect(motion, game.uri) {
        onDispose { motion.forgetSlot(game.uri, ShelfCatalogLayoutMode.SPINES) }
    }
    val density = LocalDensity.current
    val cover by rememberCoverBitmap(game.coverUri, CoverDecodeTier.GRID)
    val wash = rememberShelfSpineWash(cover)
    val engineColor = game.engine.coverColor()
    val heightFactor = remember(game.uri) { shelfCatalogSpineHeightFactor(game.uri) }
    val recess = if (isCurrent) {
        ShelfCatalogSpineRecess.None
    } else {
        remember(game.uri) { shelfCatalogSpineRecess(game.uri) }
    }
    val verticalOffsetDp = if (isCurrent) SPINE_FOCUS_LIFT else (-recess.liftDp).dp
    val boxHeight = maxHeight * heightFactor
    val leanShiftX = remember(leanDegrees, boxHeight, spineWidth, density) {
        with(density) {
            shelfCatalogEndBookLeanShiftPx(
                leanDegrees = leanDegrees,
                bookHeightPx = boxHeight.toPx(),
                bookWidthPx = spineWidth.toPx(),
            ).toDp()
        }
    }
    val spineWidthPx = with(density) { spineWidth.toPx() }
    val coverWidth = (boxHeight * SHELF_COVER_ASPECT_RATIO).coerceAtLeast(1.dp)
    val coverWidthPx = with(density) { coverWidth.roundToPx().coerceAtLeast(1) }
    val coverHeightPx = with(density) { boxHeight.roundToPx().coerceAtLeast(1) }
    val chamfer = remember(coverWidth) { shelfChamfer(coverWidth) }
    val coverShapes = remember(chamfer) { ShelfBoxShapes(chamfer) }
    val leanShiftPx = with(density) { leanShiftX.toPx() }
    val recessLiftPx = if (isCurrent) 0f else with(density) { recess.liftDp.dp.toPx() }
    val isFrontMounted by remember(peekState, colIndex) {
        derivedStateOf { peekState.isBookMounted(colIndex) }
    }
    val title = remember(game.title, hideTitleTag) {
        if (hideTitleTag) GameTitleTags.stripAll(game.title) else game.title
    }

    Column(
        modifier = Modifier
            .width(spineWidth)
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    val z = if (peekState.isBookMounted(colIndex)) 10f + peekState.progressOf(colIndex) else 0f
                    placeable.place(0, 0, zIndex = z)
                }
            }
            .shelfBatchArrival(batchChangedAt, colIndex),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(topRoom + (maxHeight - boxHeight)))
        Box(
            modifier = Modifier
                .size(spineWidth, boxHeight)
                .then(if (verticalOffsetDp != 0.dp) Modifier.offset(y = verticalOffsetDp) else Modifier)
                .then(if (leanShiftX > 0.dp) Modifier.offset(x = leanShiftX) else Modifier)
                .shelfCatalogSlotPlaced(motion, game.uri, rowGridIndex, colIndex, ShelfCatalogLayoutMode.SPINES, leanDegrees)
                .shelfCatalogSlotVisible(motion, game.uri)
                .shelfCatalogPeekBookTransform(
                    peekState = peekState,
                    colIndex = colIndex,
                    leanDegrees = leanDegrees,
                    leanShiftPx = leanShiftPx,
                    recessLiftPx = recessLiftPx,
                ),
        ) {
            ShelfCatalogVerticalSpineFace(
                title = title,
                textBasis = shelfCatalogSpineTextBasis(maxHeight),
                spineWidth = spineWidth,
                boxHeight = boxHeight,
                isCurrent = isCurrent,
                lastPlayed = isShelfLastPlayed(game),
                engineColor = engineColor,
                wash = wash,
                spineShape = spineShape,
                recessShadeAlpha = recess.shadeAlpha,
                recessFadeProvider = { 1f - peekState.progressOf(colIndex).coerceIn(0f, 1f) },
                giltAlphaProvider = { (1f - peekState.progressOf(colIndex).coerceIn(0f, 1f) * 2.5f).coerceIn(0f, 1f) },
                turnShadeProvider = { shelfCatalogPeekSpineShade(peekState.progressOf(colIndex)) },
                modifier = Modifier
                    .shelfCatalogPeekSpineTurn(peekState, colIndex)
                    // 退场期间触摸是递给下面书架的，书不再按压反馈、也不再响应点选
                    .pressSquish(enabled = !motion.closing && !isFrontMounted, scale = PressSquishDefaults.CardScale, charge = true)
                    .catalogBookClick(motion.closing, onClick)
                    .semantics(mergeDescendants = true) {
                        contentDescription = if (isCurrent) "$title ($currentLabel)" else title
                    },
            )
            if (isFrontMounted) {
                Box(
                    modifier = Modifier
                        .layout { measurable, _ ->
                            val placeable = measurable.measure(Constraints.fixed(coverWidthPx, coverHeightPx))
                            layout(0, 0) { placeable.place(0, 0) }
                        }
                        .shelfCatalogPeekFrontTurn(
                            peekState = peekState,
                            colIndex = colIndex,
                            spineWidthPx = spineWidthPx,
                            frontShape = coverShapes.frontWithSpineLeft,
                        ),
                ) {
                    ShelfFront(
                        game = game,
                        overlays = {
                            Box(Modifier.fillMaxSize().shelfBevelOverlay(ShelfGloss, ShelfDepthShade))
                            Box(Modifier.fillMaxSize().shelfGlossOverlay(ShelfGloss))
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .shelfChamferGlintsOverlay(chamfer, { false }, ShelfChamferLight, ShelfChamferDim),
                            )
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        alpha = shelfCatalogPeekFrontShade(peekState.progressOf(colIndex))
                                        compositingStrategy = CompositingStrategy.ModulateAlpha
                                    }
                                    .background(ShelfFaceShade),
                            )
                        },
                        cover = cover,
                        heroCover = null,
                        reveal = null,
                        engineColor = engineColor,
                        coverWidth = coverWidth,
                        borderShapes = coverShapes,
                        spineOnRight = { false },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

/**
 * 藏书阁里的立脊：与书架上、翻开的书起飞时的书脊是同一个烫金书脊（[ShelfSpineFaceContent]：封面柔焦底、宋体书名、
 * 烫线与书脚小菱饰取这本书的封面主色），只是顶上两角略带圆；选定的那一本多一道暖金双框与顶上一抹暖光。
 */
@Composable
internal fun ShelfCatalogVerticalSpineFace(
    title: String,
    textBasis: DpSize,
    spineWidth: Dp,
    boxHeight: Dp,
    isCurrent: Boolean,
    lastPlayed: Boolean,
    engineColor: Color,
    wash: ImageBitmap?,
    spineShape: androidx.compose.ui.graphics.Shape,
    recessShadeAlpha: Float = 0f,
    recessFadeProvider: (() -> Float)? = null,
    giltAlphaProvider: (() -> Float)? = null,
    turnShadeProvider: (() -> Float)? = null,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .size(spineWidth, boxHeight)
            .clip(spineShape)
            .background(engineColor),
    ) {
        ShelfSpineFaceContent(
            title = title,
            coverHeight = boxHeight,
            wash = wash,
            engineColor = engineColor,
            lastPlayed = lastPlayed,
            spineWidth = spineWidth,
            textBasis = textBasis,
        )
        if (!isCurrent && recessShadeAlpha > 0f) {
            Spacer(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val fade = recessFadeProvider?.invoke() ?: 1f
                        alpha = (recessShadeAlpha * fade).coerceIn(0f, 1f)
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }
                    .background(ShelfFaceShade),
            )
        }
        if (turnShadeProvider != null) {
            Spacer(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = turnShadeProvider().coerceIn(0f, 1f)
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }
                    .background(ShelfFaceShade),
            )
        }
        if (isCurrent) {
            val gilt = ShelfSelectedGilt
            Box(
                Modifier
                    .fillMaxSize()
                    .then(
                        if (giltAlphaProvider != null) {
                            Modifier.graphicsLayer {
                                alpha = giltAlphaProvider().coerceIn(0f, 1f)
                                compositingStrategy = CompositingStrategy.ModulateAlpha
                            }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                Spacer(
                    Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            val brush = Brush.verticalGradient(
                                0f to gilt.copy(alpha = 0.2f),
                                0.32f to Color.Transparent,
                                endY = size.height * 0.45f,
                            )
                            onDrawBehind { drawRect(brush) }
                        },
                )
                ShelfCatalogSelectedFrame(spineShape)
            }
        }
    }
}

internal fun shelfCatalogSpineTextBasis(tierHeight: Dp): DpSize =
    DpSize(shelfCatalogSpineBaseWidth(tierHeight), tierHeight * SHELF_CATALOG_MIN_SPINE_HEIGHT_FACTOR)
