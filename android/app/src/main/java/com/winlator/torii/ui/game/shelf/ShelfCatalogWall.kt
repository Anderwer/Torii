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

/** 藏书阁立体书柜墙：统一调度「书脊立排」与「封面陈列」双形态。 */
@Composable
internal fun ShelfCatalogWall(
    layoutMode: ShelfCatalogLayoutMode,
    games: List<ScanGame>,
    initialAnchorUri: String?,
    currentFocusUri: String?,
    conditions: GameLibraryConditions,
    hideTitleTag: Boolean,
    motion: ShelfCatalogMotion,
    onPickGame: (ScanGame) -> Unit,
) {
    val anchorY = motion.layoutAnchorY
    val anchorUri = motion.layoutAnchorUri.takeIf { anchorY != null }
    val isLeaving = LocalShelfCatalogLeavingWall.current
    val groupByEngine = conditions.sortMode == AppSettingsStore.GAME_SORT_ENGINE
    val accent = MaterialTheme.colorScheme.primary
    val highlightStroke = shelfCatalogSelectedChipBorder(accent)
    val sharedVerticalSpineShape = remember {
        RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp, bottomStart = 1.dp, bottomEnd = 1.dp)
    }
    val currentLabel = stringResource(R.string.game_shelf_catalog_current_badge)
    // 搜索 / 筛选换了一批书：新出现的书依次「立」起来，不是一下子冒出来（首次组合不算换批）
    val batchChangedAt = rememberCoverBatchChange(games)
    BoxWithConstraints(modifier = Modifier.fillMaxSize().shelfCatalogWallViewport(motion)) {
        val wallDensity = LocalDensity.current
        val cells = with(wallDensity) { shelfCatalogGridCells(maxWidth, layoutMode) }
        val cabinetOuterInset = cells.cabinetInset
        val stileWidth = CABINET_STILE_WIDTH
        val interiorInset = CABINET_INTERIOR_INSET
        val columns = cells.columns
        if (cells.cellWidth <= 0.dp) return@BoxWithConstraints
        val cabinetWidthPx = with(wallDensity) { (maxWidth.roundToPx() - 2 * cabinetOuterInset.roundToPx()).coerceAtLeast(0) }
        val innerWidthPx = with(wallDensity) {
            (cabinetWidthPx - 2 * (stileWidth + interiorInset).roundToPx()).coerceAtLeast(0)
        }

        if (layoutMode == ShelfCatalogLayoutMode.SPINES) {
            val rows = remember(games, columns, groupByEngine) {
                buildShelfCatalogVerticalRows(games, columns, groupByEngine)
            }
            val spineWidth = cells.cellWidth
            val spineHeight = shelfCatalogSpineHeight(maxWidth)
            val baseCellWidthPx = with(wallDensity) { spineWidth.toPx() }
            val maxBookHeightPx = with(wallDensity) { spineHeight.toPx() }
            val trailingLeanReservePx = shelfCatalogEndBookLeanShiftPx(
                leanDegrees = -6.5f,
                bookHeightPx = maxBookHeightPx,
                bookWidthPx = baseCellWidthPx * SPINE_MAX_THICKNESS_FACTOR,
            )
            val tierEstimate = VERTICAL_TIER_TOP_ROOM + spineHeight + TIER_LEDGE_DEPTH +
                TIER_BOARD_EDGE + TIER_UNDER_SHADOW + VERTICAL_TIER_PLAQUE_EXTRA
            val visibleTiersHint = (maxHeight / tierEstimate).toInt().coerceAtLeast(1)
            val initialRow = remember(rows, initialAnchorUri, visibleTiersHint) {
                shelfCatalogInitialRow(rows, initialAnchorUri, visibleTiersHint)
            }
            // 网格几何报给变形：看不见的书按它外推位置（含自然厚度、随机缝宽、内收微抬与每本高度）
            SideEffect {
                motion.reportGrid(
                    ShelfCatalogLayoutMode.SPINES,
                    ShelfCatalogGridMetrics(
                        columns = columns,
                        pitchX = cells.pitchPx.toFloat(),
                        pitchY = with(wallDensity) { tierEstimate.toPx() },
                        grouped = groupByEngine,
                        density = wallDensity.density,
                        baseCellWidthPx = baseCellWidthPx,
                        innerWidthPx = innerWidthPx,
                        maxBookHeightPx = maxBookHeightPx,
                        focusLiftPx = with(wallDensity) { SPINE_FOCUS_LIFT.roundToPx().toFloat() },
                        trailingLeanReservePx = trailingLeanReservePx,
                    ),
                )
            }
            // 从另一种陈列切过来：让锚点书落在旧陈列里的同一高度（能落的话），不整排上蹿下跳
            val aligned = remember(rows, anchorUri, anchorY, spineHeight, currentFocusUri, wallDensity) {
                val bookHeight = spineHeight * (anchorUri?.let(::shelfCatalogSpineHeightFactor) ?: 1f)
                val verticalOffset = when {
                    anchorUri == null -> 0.dp
                    anchorUri == currentFocusUri -> SPINE_FOCUS_LIFT
                    else -> (-shelfCatalogSpineRecess(anchorUri).liftDp).dp
                }
                with(wallDensity) {
                    shelfCatalogAlignedScroll(
                        rows = rows,
                        anchorUri = anchorUri,
                        anchorY = anchorY,
                        cellCenterPx = (VERTICAL_TIER_TOP_ROOM + (spineHeight - bookHeight)).roundToPx() +
                            bookHeight.roundToPx() / 2f + verticalOffset.roundToPx(),
                        topPaddingPx = WALL_TOP_FADE_START.roundToPx(),
                    )
                }
            }
            val listState = rememberLazyListState(aligned?.first ?: initialRow, aligned?.second ?: 0)
            StopLeavingWallScroll(listState, isLeaving)
            SettleEntryOnWallDrag(listState, motion)
            LaunchedEffect(listState, motion) {
                snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
                    if (scrolling) motion.resetSpinePeekImmediately()
                }
            }
            LaunchedEffect(rows, columns, motion) {
                motion.resetSpinePeekImmediately()
            }
            val keepAnchor = rememberCatalogAnchorOnReflow(listState, rows, columns, visibleTiersHint, conditions)
            val jelly = rememberScrollJellyState()

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .then(keepAnchor)
                    .shelfCatalogTopFade()
                    .scrollJellyHost(jelly),
                contentPadding = PaddingValues(top = WALL_TOP_FADE_START, bottom = 28.dp),
                userScrollEnabled = !motion.morphing && !motion.closing,
            ) {
                items(
                    items = rows,
                    key = { it.key },
                    contentType = { row ->
                        when (row) {
                            is ShelfCatalogRowItem.SectionHeader -> "section"
                            is ShelfCatalogRowItem.VerticalTier -> "vertical_tier"
                            is ShelfCatalogRowItem.CoverTier -> "cover_tier"
                        }
                    },
                ) { row ->
                    when (row) {
                        is ShelfCatalogRowItem.SectionHeader -> ShelfCatalogSectionBanner(
                            engine = row.engine,
                            count = row.count,
                            tierHint = 0,
                            cabinetInset = cabinetOuterInset,
                            stileWidth = stileWidth,
                            motion = motion,
                            modifier = Modifier
                                .then(listItemMotion(ListItemPlacement.Reflow))
                                .scrollJelly(jelly),
                        )
                        is ShelfCatalogRowItem.VerticalTier -> ShelfCatalogVerticalTierRow(
                            tier = row,
                            columns = columns,
                            cabinetInset = cabinetOuterInset,
                            stileWidth = stileWidth,
                            interiorInset = interiorInset,
                            baseCellWidthPx = baseCellWidthPx,
                            innerWidthPx = innerWidthPx,
                            trailingLeanReservePx = trailingLeanReservePx,
                            spineHeight = spineHeight,
                            currentFocusUri = currentFocusUri,
                            hideTitleTag = hideTitleTag,
                            accent = accent,
                            highlightStroke = highlightStroke,
                            verticalSpineShape = sharedVerticalSpineShape,
                            currentLabel = currentLabel,
                            motion = motion,
                            batchChangedAt = batchChangedAt,
                            onPickGame = onPickGame,
                            modifier = Modifier
                                .then(listItemMotion(ListItemPlacement.Layout))
                                .scrollJelly(jelly),
                        )
                        is ShelfCatalogRowItem.CoverTier -> Unit
                    }
                }
                item(key = "nav_spacer", contentType = "nav_spacer") {
                    Spacer(Modifier.navigationBarsPadding())
                }
            }
        } else {
            val rows = remember(games, columns, groupByEngine) {
                buildShelfCatalogCoverRows(games, columns, groupByEngine)
            }
            val coverGap = cells.gap
            val coverWidth = cells.cellWidth
            val coverHeight = (coverWidth / SHELF_COVER_ASPECT_RATIO).coerceIn(100.dp, 196.dp)
            val sharedCoverChamfer = remember(coverWidth) { shelfChamfer(coverWidth) }
            val sharedCoverBoxShape = remember(sharedCoverChamfer) {
                ShelfBoxShapes(sharedCoverChamfer).frontWithSpineLeft
            }
            val tierEstimate = COVER_TIER_TOP_ROOM + coverHeight + TIER_LEDGE_DEPTH +
                TIER_BOARD_EDGE + TIER_UNDER_SHADOW + COVER_TITLE_BAND_HEIGHT
            val visibleTiersHint = (maxHeight / tierEstimate).toInt().coerceAtLeast(1)
            val initialRow = remember(rows, initialAnchorUri, visibleTiersHint) {
                shelfCatalogInitialRow(rows, initialAnchorUri, visibleTiersHint)
            }
            SideEffect {
                motion.reportGrid(
                    ShelfCatalogLayoutMode.COVERS,
                    ShelfCatalogGridMetrics(
                        columns = columns,
                        pitchX = cells.pitchPx.toFloat(),
                        pitchY = with(wallDensity) { tierEstimate.toPx() },
                        grouped = groupByEngine,
                        maxBookHeightPx = with(wallDensity) { coverHeight.toPx() },
                        focusLiftPx = with(wallDensity) { COVER_FOCUS_LIFT.toPx() },
                    ),
                )
            }
            val aligned = remember(rows, anchorUri, anchorY, coverHeight, currentFocusUri, wallDensity) {
                val bookHeight = coverHeight * (anchorUri?.let(::shelfCatalogCoverHeightFactor) ?: 1f)
                with(wallDensity) {
                    shelfCatalogAlignedScroll(
                        rows = rows,
                        anchorUri = anchorUri,
                        anchorY = anchorY,
                        cellCenterPx = (COVER_TIER_TOP_ROOM + (coverHeight - bookHeight)).roundToPx() +
                            bookHeight.roundToPx() / 2f +
                            (if (anchorUri == currentFocusUri) COVER_FOCUS_LIFT else 0.dp).roundToPx(),
                        topPaddingPx = WALL_TOP_FADE_START.roundToPx(),
                    )
                }
            }
            val listState = rememberLazyListState(aligned?.first ?: initialRow, aligned?.second ?: 0)
            StopLeavingWallScroll(listState, isLeaving)
            SettleEntryOnWallDrag(listState, motion)
            val keepAnchor = rememberCatalogAnchorOnReflow(listState, rows, columns, visibleTiersHint, conditions)
            val jelly = rememberScrollJellyState()

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .then(keepAnchor)
                    .shelfCatalogTopFade()
                    .scrollJellyHost(jelly),
                contentPadding = PaddingValues(top = WALL_TOP_FADE_START, bottom = 28.dp),
                userScrollEnabled = !motion.morphing && !motion.closing,
            ) {
                items(
                    items = rows,
                    key = { it.key },
                    contentType = { row ->
                        when (row) {
                            is ShelfCatalogRowItem.SectionHeader -> "section"
                            is ShelfCatalogRowItem.VerticalTier -> "vertical_tier"
                            is ShelfCatalogRowItem.CoverTier -> "cover_tier"
                        }
                    },
                ) { row ->
                    when (row) {
                        is ShelfCatalogRowItem.SectionHeader -> ShelfCatalogSectionBanner(
                            engine = row.engine,
                            count = row.count,
                            tierHint = 0,
                            cabinetInset = cabinetOuterInset,
                            stileWidth = stileWidth,
                            motion = motion,
                            modifier = Modifier
                                .then(listItemMotion(ListItemPlacement.Reflow))
                                .scrollJelly(jelly),
                        )
                        is ShelfCatalogRowItem.CoverTier -> ShelfCatalogCoverTierRow(
                            tier = row,
                            columns = columns,
                            cabinetInset = cabinetOuterInset,
                            stileWidth = stileWidth,
                            interiorInset = interiorInset,
                            coverGap = coverGap,
                            coverWidth = coverWidth,
                            coverHeight = coverHeight,
                            chamfer = sharedCoverChamfer,
                            boxShape = sharedCoverBoxShape,
                            currentLabel = currentLabel,
                            currentFocusUri = currentFocusUri,
                            hideTitleTag = hideTitleTag,
                            accent = accent,
                            highlightStroke = highlightStroke,
                            motion = motion,
                            batchChangedAt = batchChangedAt,
                            onPickGame = onPickGame,
                            modifier = Modifier
                                .then(listItemMotion(ListItemPlacement.Layout))
                                .scrollJelly(jelly),
                        )
                        is ShelfCatalogRowItem.VerticalTier -> Unit
                    }
                }
                item(key = "nav_spacer", contentType = "nav_spacer") {
                    Spacer(Modifier.navigationBarsPadding())
                }
            }
        }
    }
}

/** 书柜视口上缘的柔化高度：书柜内容在这一段里由透明渐变到不透明，不在检索台下面被一刀切断。 */
internal val WALL_TOP_FADE = 12.dp

/** 渐隐从视口上缘往下这么远才开始：与第一层搁位顶上留的空隙（LazyColumn 的 contentPadding）一样，让搁位的顶边恰好从全透明起步。 */
internal val WALL_TOP_FADE_START = 6.dp

/**
 * 在当前图层上缘把内容渐隐掉：[WALL_TOP_FADE_START] 以内全透明，再用 [WALL_TOP_FADE] 的高度渐变到不透明。
 * 只有顶上这一条进离屏缓冲做 `DstIn`（见 [drawWithTopFadeBand]），下面整面书墙直接画，画面与整面离屏逐像素一致。
 */
internal fun Modifier.shelfCatalogTopFade(): Modifier =
    drawWithCache {
        val startPx = WALL_TOP_FADE_START.toPx()
        val fadeHeight = startPx + WALL_TOP_FADE.toPx()
        val fadeBrush = Brush.verticalGradient(
            0f to Color.Transparent,
            1f to Color.Black,
            startY = startPx,
            endY = fadeHeight,
        )
        val fadePaint = Paint()
        onDrawWithContent {
            drawWithTopFadeBand(
                fadePaint = fadePaint,
                left = 0f,
                top = 0f,
                right = size.width,
                bottom = size.height,
                fadeHeight = fadeHeight,
                fadeBrush = fadeBrush,
            ) { this@onDrawWithContent.drawContent() }
        }
    }.graphicsLayer()

/**
 * 把 [content] 画进矩形 [left]..[right] × [top]..[bottom]（等同于原先整面 `CompositingStrategy.Offscreen` 图层的裁切范围），
 * 并让矩形顶上 [fadeHeight] 高的一条按 [fadeBrush]（以矩形上缘为 0 的竖向渐变）做 `DstIn` 渐隐。
 *
 * 原先整面离屏每帧要把整块书墙先画进一张离屏缓冲再合成（藏书阁滚动、书脊 ↔ 封面变形时渲染线程的大头，模拟器实测
 * 每帧约 6~10ms）。两段都引用内侧 Compose 图层维护的显示列表，
 * 只有渐隐带进入离屏缓冲。绘制遮罩不要求重新录制书墙或飞行卡片。
 */
internal inline fun DrawScope.drawWithTopFadeBand(
    fadePaint: Paint,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    fadeHeight: Float,
    fadeBrush: Brush,
    content: DrawScope.() -> Unit,
) {
    if (right <= left || bottom <= top) return
    val bandBottom = (top + fadeHeight).coerceAtMost(bottom)
    if (bandBottom < bottom) {
        clipRect(left = left, top = bandBottom, right = right, bottom = bottom) {
            content()
        }
    }
    if (bandBottom > top) {
        val band = Rect(left, top, right, bandBottom)
        drawContext.canvas.saveLayer(band, fadePaint)
        clipRect(left = band.left, top = band.top, right = band.right, bottom = band.bottom) {
            content()
        }
        withTransform({ translate(0f, top) }) {
            drawRect(
                brush = fadeBrush,
                topLeft = Offset(left, 0f),
                size = Size(right - left, bandBottom - top),
                blendMode = BlendMode.DstIn,
            )
        }
        drawContext.canvas.restore()
    }
}

internal fun resolveCatalogCenterUri(
    info: androidx.compose.foundation.lazy.LazyListLayoutInfo,
    rows: List<ShelfCatalogRowItem>,
): String? {
    if (info.totalItemsCount != rows.size + 1) return null
    val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
    val item = info.visibleItemsInfo.filter { item ->
        val row = rows.getOrNull(item.index)
        row != null && row.key == item.key && row !is ShelfCatalogRowItem.SectionHeader
    }.minByOrNull { kotlin.math.abs(it.offset + it.size / 2 - center) } ?: return null
    val tier = rows.getOrNull(item.index)?.takeIf { it.key == item.key } ?: return null
    val games = when (tier) {
        is ShelfCatalogRowItem.VerticalTier -> tier.games
        is ShelfCatalogRowItem.CoverTier -> tier.games
        else -> null
    }
    return games?.getOrNull(games.size / 2)?.uri
}

@Composable
internal fun StopLeavingWallScroll(listState: LazyListState, isLeaving: Boolean) {
    LaunchedEffect(listState, isLeaving) {
        if (isLeaving && listState.isScrollInProgress) listState.stopScroll(MutatePriority.PreventUserInput)
    }
}

/**
 * 入场还没放完就用手指拖动书墙：飞行编队的落点是进场那一刻量好的屏幕位置，书墙一滚动，被藏起的真书就不在那里了，
 * 编队封面会落在旧位置、与滚动中的书叠在一起（「封面位置异常」）。所以第一次手指拖动就把入场收敛到终态，不再等动画。
 * 只看手指拖动（[DragInteraction.Start]）：程序化的滚动（筛选回顶等）不算。
 */
@Composable
internal fun SettleEntryOnWallDrag(listState: LazyListState, motion: ShelfCatalogMotion) {
    if (motion.hasEntered || motion.closing) return
    LaunchedEffect(listState, motion) {
        listState.interactionSource.interactions.first { it is DragInteraction.Start }
        motion.settleEntryForScroll()
    }
}

/** 筛选回顶；排序或列数变化时仍让原来视口正中那一本所在的层留在视口内。 */
@Composable
internal fun rememberCatalogAnchorOnReflow(
    listState: LazyListState,
    rows: List<ShelfCatalogRowItem>,
    columns: Int,
    visibleTiersHint: Int,
    conditions: GameLibraryConditions,
): Modifier {
    val holder = remember(listState) { CatalogAnchorHolder() }
    SideEffect {
        when (shelfCatalogReflow(holder.conditions, conditions, holder.columns != columns)) {
            ShelfCatalogReflow.RESET_TOP -> {
                holder.centerUri = null
                listState.requestScrollToItem(0)
            }
            ShelfCatalogReflow.KEEP_CENTER -> {
                val uri = resolveCatalogCenterUri(listState.layoutInfo, holder.laidOutRows) ?: holder.centerUri
                if (uri != null && findShelfCatalogAnchorRow(rows, uri) >= 0) {
                    listState.requestScrollToItem(shelfCatalogInitialRow(rows, uri, visibleTiersHint))
                }
            }
            ShelfCatalogReflow.NONE -> Unit
        }
        holder.columns = columns
        holder.conditions = conditions
    }
    LaunchedEffect(listState, rows) {
        androidx.compose.runtime.snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (!scrolling) {
                resolveCatalogCenterUri(listState.layoutInfo, holder.laidOutRows)?.let { holder.centerUri = it }
            }
        }
    }
    return Modifier.layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        holder.laidOutRows = rows
        layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
    }
}

internal class CatalogAnchorHolder {
    var columns = 0
    var conditions: GameLibraryConditions? = null
    var centerUri: String? = null
    var laidOutRows: List<ShelfCatalogRowItem> = emptyList()
}
