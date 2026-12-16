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

/** 藏书阁一层封面陈列书柜格：沿用立柱、凹槽暗影与厚搁板，每盒呈精装切角封面配板下书名。 */
@Composable
internal fun ShelfCatalogCoverTierRow(
    tier: ShelfCatalogRowItem.CoverTier,
    columns: Int,
    cabinetInset: Dp,
    stileWidth: Dp,
    interiorInset: Dp,
    coverGap: Dp,
    coverWidth: Dp,
    coverHeight: Dp,
    chamfer: Dp,
    boxShape: androidx.compose.ui.graphics.Shape,
    currentLabel: String,
    currentFocusUri: String?,
    hideTitleTag: Boolean,
    accent: Color,
    highlightStroke: Color,
    motion: ShelfCatalogMotion,
    batchChangedAt: Long,
    onPickGame: (ScanGame) -> Unit,
    modifier: Modifier = Modifier,
) {
    val topRoom = COVER_TIER_TOP_ROOM
    val shelfStackHeight = TIER_LEDGE_DEPTH + TIER_BOARD_EDGE + TIER_UNDER_SHADOW
    val titleBandHeight = COVER_TITLE_BAND_HEIGHT
    val totalHeight = topRoom + coverHeight + shelfStackHeight + titleBandHeight
    val focusIndex = remember(tier.games, currentFocusUri) {
        if (currentFocusUri == null) -1 else tier.games.indexOfFirst { it.uri == currentFocusUri }
    }
    val rowBooksSpan = remember(tier.games.size, coverWidth, coverGap) {
        if (tier.games.isEmpty()) 0.dp else coverWidth * tier.games.size + coverGap * (tier.games.size - 1)
    }
    val focusCenterOffset = remember(focusIndex, tier.games.size, coverWidth, coverGap) {
        if (focusIndex in tier.games.indices) {
            (coverWidth + coverGap) * focusIndex + coverWidth * 0.5f
        } else {
            null
        }
    }
    val rangeText = remember(tier.startIndex, tier.games.size) {
        formatShelfCatalogRangeText(tier.startIndex, tier.games.size)
    }

    // 封面陈列书格与书脊立排保持相同的物理从左到右坐标系，确保 RTL 下光晕、接触影与离屏外推坐标一致。
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = cabinetInset)
            .shelfCatalogLedgeEntrance(motion, tier.rowGridIndex, ShelfCatalogLayoutMode.COVERS),
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(totalHeight)
                .shelfCatalogTierScaffold(
                    rowBooksSpan = rowBooksSpan,
                    focusCenterOffset = focusCenterOffset,
                    focusItemWidth = coverWidth,
                    floorYDp = topRoom + coverHeight,
                    alcoveTopFractionHeight = topRoom + coverHeight * 0.24f,
                    stileWidth = stileWidth,
                    interiorInset = interiorInset,
                    glowRadiusScale = 0.72f,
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

        ShelfCatalogRangePlaque(
            text = rangeText,
            plaqueBg = ShelfCatalogPlaqueSurface,
            plaqueFg = ShelfCatalogPlaqueText,
            ruleColor = ShelfCatalogSectionRule,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = stileWidth + interiorInset, top = 4.dp),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = stileWidth + interiorInset, end = stileWidth + interiorInset),
        ) {
            Spacer(Modifier.height(topRoom))
            Row(
                modifier = Modifier.fillMaxWidth().height(coverHeight),
                horizontalArrangement = Arrangement.spacedBy(coverGap),
                verticalAlignment = Alignment.Bottom,
            ) {
                for (col in 0 until columns) {
                    val game = tier.games.getOrNull(col)
                    if (game != null) {
                        key(game.uri) {
                            ShelfCatalogCoverBook(
                                game = game,
                                globalIndex = tier.startIndex + col,
                                rowGridIndex = tier.rowGridIndex,
                                colIndex = col,
                                coverWidth = coverWidth,
                                coverHeight = coverHeight,
                                chamfer = chamfer,
                                boxShape = boxShape,
                                currentLabel = currentLabel,
                                isCurrent = game.uri == currentFocusUri,
                                hideTitleTag = hideTitleTag,
                                accent = accent,
                                highlightStroke = highlightStroke,
                                motion = motion,
                                batchChangedAt = batchChangedAt,
                                onClick = { onPickGame(game) },
                            )
                        }
                    } else {
                        Spacer(Modifier.width(coverWidth))
                    }
                }
            }
            Spacer(Modifier.height(shelfStackHeight))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(titleBandHeight)
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(coverGap),
                verticalAlignment = Alignment.Top,
            ) {
                for (col in 0 until columns) {
                    val game = tier.games.getOrNull(col)
                    if (game != null) key(game.uri) {
                        val isCurrent = game.uri == currentFocusUri
                        val title = remember(game.title, hideTitleTag) {
                            if (hideTitleTag) GameTitleTags.stripAll(game.title) else game.title
                        }
                        Column(
                            modifier = Modifier
                                .width(coverWidth)
                                .shelfCatalogLeavingText(motion)
                                .shelfBatchArrival(batchChangedAt, col),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = if (isCurrent) BookSerifBold else BookSerif,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = PageTextColor,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clearAndSetSemantics { },
                            )
                            if (isCurrent) {
                                // 选定：书名下垫一小段暖金线
                                Box(
                                    Modifier
                                        .padding(top = 2.dp)
                                        .size(20.dp, 2.dp)
                                        .background(ShelfSelectedGilt, CircleShape),
                                )
                            }
                        }
                    } else {
                        Spacer(Modifier.width(coverWidth))
                    }
                }
            }
        }
    }
    }
}

/** 选定的那一本的细金线双框：外一道 1dp、内缩 2.5dp 再一道 0.6dp 的淡金线，合并为单层 `drawWithCache` 绘制。 */
@Composable
internal fun ShelfCatalogSelectedFrame(shape: androidx.compose.ui.graphics.Shape) {
    val outerColor = ShelfSelectedGilt.copy(alpha = 0.95f)
    val innerColor = ShelfSelectedGilt.copy(alpha = 0.5f)
    Spacer(
        Modifier
            .fillMaxSize()
            .drawWithCache {
                val outerWidth = 1.dp.toPx()
                val inset = 2.5.dp.toPx()
                val innerWidth = 0.6.dp.toPx()
                val outerOutline = shape.createOutline(size, layoutDirection, this)
                val innerSize = Size((size.width - inset * 2f).coerceAtLeast(0f), (size.height - inset * 2f).coerceAtLeast(0f))
                val innerOutline = shape.createOutline(innerSize, layoutDirection, this)
                val outerStroke = Stroke(width = outerWidth)
                val innerStroke = Stroke(width = innerWidth)
                onDrawBehind {
                    drawOutline(outerOutline, outerColor, style = outerStroke)
                    if (innerSize.width > 0f && innerSize.height > 0f) {
                        withTransform({ translate(inset, inset) }) {
                            drawOutline(innerOutline, innerColor, style = innerStroke)
                        }
                    }
                }
            },
    )
}

/** 封面陈列单本切角精装游戏盒（`onPlaced` 精准测在封面体本身，不含板下标题文字）。 */
@Composable
internal fun ShelfCatalogCoverBook(
    game: ScanGame,
    globalIndex: Int,
    rowGridIndex: Int,
    colIndex: Int,
    coverWidth: Dp,
    coverHeight: Dp,
    chamfer: Dp,
    boxShape: androidx.compose.ui.graphics.Shape,
    currentLabel: String,
    isCurrent: Boolean,
    hideTitleTag: Boolean,
    accent: Color,
    highlightStroke: Color,
    motion: ShelfCatalogMotion,
    batchChangedAt: Long,
    onClick: () -> Unit,
) {
    DisposableEffect(motion, game.uri) {
        onDispose { motion.forgetSlot(game.uri, ShelfCatalogLayoutMode.COVERS) }
    }
    val cover by rememberCoverBitmap(game.coverUri, CoverDecodeTier.GRID)
    val reveal = rememberCoverReveal(cover != null, CoverSurface.Flow)
    val engineColor = game.engine.coverColor()
    val actualHeight = remember(game.uri, coverHeight) {
        coverHeight * shelfCatalogCoverHeightFactor(game.uri)
    }
    val title = remember(game.title, hideTitleTag) {
        if (hideTitleTag) GameTitleTags.stripAll(game.title) else game.title
    }

    ShelfCatalogCoverFace(
        game = game,
        globalIndex = globalIndex,
        coverWidth = coverWidth,
        coverHeight = actualHeight,
        isCurrent = isCurrent,
        accent = accent,
        highlightStroke = highlightStroke,
        engineColor = engineColor,
        cover = cover,
        revealModifier = reveal.image(Modifier.fillMaxSize()),
        chamfer = chamfer,
        boxShape = boxShape,
        modifier = Modifier
            .shelfBatchArrival(batchChangedAt, colIndex)
            .then(if (isCurrent) Modifier.offset(y = COVER_FOCUS_LIFT) else Modifier)
            .shelfCatalogSlotVisible(motion, game.uri)
            .shelfCatalogSlotPlaced(motion, game.uri, rowGridIndex, colIndex, ShelfCatalogLayoutMode.COVERS)
            // 退场期间触摸是递给下面书架的，书不再按压反馈、也不再响应点选
            .pressSquish(enabled = !motion.closing, scale = PressSquishDefaults.CardScale)
            .catalogBookClick(motion.closing, onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = if (isCurrent) "$title ($currentLabel)" else title
            },
    )
}

/** 封面陈列实体封面与 3D 飞行替身正面细节（确保入柜/出柜切角与左下角标 1:1 交接）。 */
@Composable
internal fun ShelfCatalogCoverFace(
    game: ScanGame,
    globalIndex: Int,
    coverWidth: Dp,
    coverHeight: Dp,
    isCurrent: Boolean,
    accent: Color,
    highlightStroke: Color,
    engineColor: Color,
    cover: ImageBitmap?,
    revealModifier: Modifier,
    chamfer: Dp,
    boxShape: androidx.compose.ui.graphics.Shape,
    modifier: Modifier = Modifier,
) {
    val ribColor = engineColor.copy(alpha = 0.72f)
    val ribHighlight = ShelfChamferLight.copy(alpha = 0.45f)
    val currentOuterGilt = ShelfSelectedGilt.copy(alpha = 0.95f)
    val currentInnerGilt = ShelfSelectedGilt.copy(alpha = 0.5f)
    Box(
        modifier = modifier
            .width(coverWidth)
            .height(coverHeight)
            .clip(boxShape)
            .background(engineColor),
        contentAlignment = Alignment.Center,
    ) {
        if (cover == null) ShelfCoverPlaceholder(game.engine.displayName, coverWidth)
        cover?.let { bitmap ->
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = revealModifier,
            )
        }
        if (isShelfLastPlayed(game)) {
            ShelfCoverRibbon(coverWidth, accent)
        }
        // 将高光/倒角光/左侧装订棱/当前金框合并为一处 drawWithCache，每本立省 5+ 个 LayoutNode
        Spacer(
            Modifier
                .fillMaxSize()
                .shelfBevelOverlay(ShelfGloss, ShelfDepthShade)
                .shelfGlossOverlay(ShelfGloss)
                .shelfChamferGlintsOverlay(chamfer, { false }, ShelfChamferLight, ShelfChamferDim)
                .drawWithCache {
                    val ribW = 3.5.dp.toPx()
                    val creaseW = 0.8.dp.toPx()
                    val outerStroke = Stroke(width = 1.dp.toPx())
                    val inset = 2.5.dp.toPx()
                    val innerStroke = Stroke(width = 0.6.dp.toPx())
                    val outerOutline = if (isCurrent) boxShape.createOutline(size, layoutDirection, this) else null
                    val innerSize = Size((size.width - inset * 2f).coerceAtLeast(0f), (size.height - inset * 2f).coerceAtLeast(0f))
                    val innerOutline = if (isCurrent && innerSize.width > 0f && innerSize.height > 0f) {
                        boxShape.createOutline(innerSize, layoutDirection, this)
                    } else null
                    onDrawBehind {
                        drawRect(ribColor, topLeft = Offset.Zero, size = Size(ribW, size.height))
                        drawRect(ribHighlight, topLeft = Offset(ribW, 0f), size = Size(creaseW, size.height))
                        if (outerOutline != null) {
                            drawOutline(outerOutline, currentOuterGilt, style = outerStroke)
                            if (innerOutline != null) {
                                withTransform({ translate(inset, inset) }) {
                                    drawOutline(innerOutline, currentInnerGilt, style = innerStroke)
                                }
                            }
                        }
                    }
                },
        )
        // 左下角精致序号标
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 6.dp, bottom = 5.dp)
                .clip(AppComponentShape)
                .background(ShelfObiSurface, AppComponentShape)
                .padding(horizontal = 5.dp, vertical = 2.dp)
                .clearAndSetSemantics { },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Box(Modifier.size(4.5.dp).background(engineColor, CircleShape))
            Text(
                text = String.format(Locale.ROOT, "%02d", globalIndex + 1),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = ShelfObiText,
                maxLines = 1,
            )
        }
    }
}

/**
 * 全员 3D 飞行编队浮层：
 * 按距锚点距离由远及近绘制，锚点/主角永远在最前端，绝不被交叉邻书遮挡。
 */
