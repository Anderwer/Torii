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

@Composable
internal fun ShelfCatalogFlightLayers(motion: ShelfCatalogMotion, hideTitleTag: Boolean, wallWidth: IntState) {
    val textBasis = with(LocalDensity.current) {
        shelfCatalogSpineTextBasis(shelfCatalogSpineHeight(wallWidth.intValue.toDp()))
    }
    ShelfCatalogMorphOverlay(motion = motion, hideTitleTag = hideTitleTag, textBasis = textBasis)
    ShelfCatalogTroupeOverlay(motion = motion, hideTitleTag = hideTitleTag, textBasis = textBasis)
}

/**
 * 「书脊 | 封面」逐本变形层：切换陈列时，两边都看得见的每一本书是一张卡片——从旧陈列里的位置与大小，一路变形到新陈列里的
 * 位置与大小，同时书脊的面渐渐换成封面的面（反之亦然）；位置 / 大小 / 进度由 [ShelfCatalogMotion.morphPoseOf] 给出，
 * 在图层块里读取，变形途中不重组。
 */
@Composable
internal fun ShelfCatalogMorphOverlay(motion: ShelfCatalogMotion, hideTitleTag: Boolean, textBasis: DpSize) {
    val flights = motion.activeMorph
    if (flights.isEmpty()) return
    val accent = MaterialTheme.colorScheme.primary
    val highlightStroke = shelfCatalogSelectedChipBorder(accent)
    val verticalSpineShape = remember {
        RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp, bottomStart = 1.dp, bottomEnd = 1.dp)
    }
    Box(
        Modifier
            .fillMaxSize()
            // 卡片只在书柜视口里画，顶缘一条细带渐隐；只有这条细带进离屏缓冲（见 drawWithTopFadeBand）
            .drawWithCache {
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
                    val viewport = motion.wallViewport
                    val origin = motion.overlayOrigin
                    if (viewport.width <= 0f || viewport.height <= 0f) {
                        // 视口还没量到：与原先整面离屏一样，只裁到覆盖层自身范围
                        clipRect { this@onDrawWithContent.drawContent() }
                    } else {
                        drawWithTopFadeBand(
                            fadePaint = fadePaint,
                            left = viewport.left - origin.x,
                            top = viewport.top - origin.y,
                            right = viewport.right - origin.x,
                            bottom = viewport.bottom - origin.y,
                            fadeHeight = fadeHeight,
                            fadeBrush = fadeBrush,
                        ) { this@onDrawWithContent.drawContent() }
                    }
                }
            }
            .graphicsLayer(),
    ) {
        for (flight in flights) {
            key(flight.game.uri) {
                ShelfCatalogMorphBook(flight, motion, hideTitleTag, accent, highlightStroke, verticalSpineShape, textBasis)
            }
        }
    }
}

@Composable
internal fun ShelfCatalogMorphBook(
    flight: ShelfCatalogMorphFlight,
    motion: ShelfCatalogMotion,
    hideTitleTag: Boolean,
    accent: Color,
    highlightStroke: Color,
    verticalSpineShape: androidx.compose.ui.graphics.Shape,
    textBasis: DpSize,
) {
    val game = flight.game
    val cover by rememberCoverBitmap(game.coverUri, CoverDecodeTier.GRID)
    val wash = rememberShelfSpineWash(cover)
    val engineColor = game.engine.coverColor()
    val title = remember(game.title, hideTitleTag) {
        if (hideTitleTag) GameTitleTags.stripAll(game.title) else game.title
    }
    val density = LocalDensity.current
    val toRect = flight.toRect
    val fromWidth = with(density) { flight.fromRect.width.toDp() }
    val fromHeight = with(density) { flight.fromRect.height.toDp() }

    @Composable
    fun Face(mode: ShelfCatalogLayoutMode, width: Dp, height: Dp, modifier: Modifier) {
        if (mode == ShelfCatalogLayoutMode.SPINES) {
            ShelfCatalogVerticalSpineFace(
                title = title,
                textBasis = textBasis,
                spineWidth = width,
                boxHeight = height,
                isCurrent = flight.isCurrent,
                lastPlayed = isShelfLastPlayed(game),
                engineColor = engineColor,
                wash = wash,
                spineShape = verticalSpineShape,
                recessShadeAlpha = if (flight.isCurrent) 0f else shelfCatalogSpineRecess(game.uri).shadeAlpha,
                modifier = modifier,
            )
        } else {
            val coverShapes = remember(width) { ShelfBoxShapes(shelfChamfer(width)) }
            ShelfCatalogCoverFace(
                game = game,
                globalIndex = flight.spineIndex,
                coverWidth = width,
                coverHeight = height,
                isCurrent = flight.isCurrent,
                accent = accent,
                highlightStroke = highlightStroke,
                engineColor = engineColor,
                cover = cover,
                revealModifier = Modifier.fillMaxSize(),
                chamfer = shelfChamfer(width),
                boxShape = coverShapes.frontWithSpineLeft,
                modifier = modifier,
            )
        }
    }

    // 旧陈列的面：起点大小，随进度换成新陈列的面（新陈列里看不见的书只淡出）
    Face(
        mode = flight.fromMode,
        width = fromWidth,
        height = fromHeight,
        modifier = Modifier.morphCard(motion, flight, natural = { flight.fromRect.size }, incoming = false),
    )
    if (toRect != null) {
        Face(
            mode = flight.toMode,
            width = with(density) { toRect.width.toDp() },
            height = with(density) { toRect.height.toDp() },
            modifier = Modifier.morphCard(motion, flight, natural = { toRect.size }, incoming = true),
        )
    }
}

/** 藏书阁沉浸全景背景。 */
@Composable
internal fun ShelfCatalogBackground(
    motion: ShelfCatalogMotion,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val backdrop = ShelfCatalogBackdrop
    val closing = motion.closing
    Box(
        modifier
            .shelfCatalogBackdropAlpha(motion)
            .then(
                // 退场期间不再吞触摸：没有触摸输入的节点不会被命中，手指穿过背景落到下面的页面
                if (closing) {
                    Modifier
                } else {
                    Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        }
                    }
                },
            ),
    ) {
        when {
            AppThemeColors.isMilkGlass -> MilkGlassPanelBackground(Modifier.fillMaxSize(), veilColor = backdrop)
            AppThemeColors.isGlass -> Box(
                Modifier
                    .fillMaxSize()
                    .glassPageBackground(accent)
                    .background(backdrop),
            )
            else -> Box(Modifier.fillMaxSize().background(backdrop))
        }
        Box(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val glow = Brush.radialGradient(
                        0f to accent.copy(alpha = 0.14f),
                        0.6f to accent.copy(alpha = 0.04f),
                        1f to Color.Transparent,
                        center = Offset(size.width * 0.5f, size.height * 0.14f),
                        radius = maxOf(size.width, size.height) * 0.72f,
                    )
                    onDrawBehind { drawRect(glow) }
                },
        )
    }
}

/**
 * 顶部典籍检索台：标题计数与「书脊 | 封面」分栏、搜索框 + 「筛选与排序」图标。
 * 引擎 / 排序方式 / 游玩状态不在检索台里：点图标打开与游戏页同一个全局「筛选与排序」抽屉（[GameFilterSheet]，由 GameScreen 承载）；
 * 「书脊 | 封面」分栏用全应用统一的 [SlidingTabRow]（不传 pager：不带长按拖选的透镜，文字也不会被拖着走）。
 */
@Composable
internal fun ShelfCatalogControlDeck(
    motion: ShelfCatalogMotion,
    anchorGame: ScanGame?,
    totalCount: Int,
    shownCount: Int,
    query: String,
    conditions: GameLibraryConditions,
    onLayoutSelect: (ShelfCatalogLayoutMode) -> Unit,
    onQueryChange: (String) -> Unit,
    onOpenFilter: () -> Unit,
    onClose: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val accent = MaterialTheme.colorScheme.primary
    val headerSurface = ShelfCatalogHeaderSurface
    val headerRuleColor = ShelfCatalogHeaderRule
    val pullGesture = rememberShelfCatalogPullToDismiss(motion, anchorGame)
    val emblemColor = shelfCatalogSelectedChipText(accent)

    val layoutLabels = listOf(
        stringResource(R.string.game_shelf_catalog_layout_spines),
        stringResource(R.string.game_shelf_catalog_layout_covers),
    )
    val filterActive = conditions.isActive

    val interactive = !motion.closing
    CompositionLocalProvider(LocalSlidingTabLightPanel provides true) {
        Column(
        modifier = Modifier
            .fillMaxWidth()
            .shelfCatalogHeaderEntrance(motion)
            .padding(horizontal = DECK_OUTER_H_PAD, vertical = DECK_OUTER_V_PAD)
            .then(if (interactive) pullGesture else Modifier)
            .clip(AppComponentShape)
            .background(headerSurface, AppComponentShape)
            .glassEdgeStroke(AppComponentShape, width = 0.85.dp)
            .padding(horizontal = DECK_INNER_H_PAD, vertical = DECK_INNER_V_PAD),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(bottom = 4.dp)
                .size(width = 36.dp, height = 3.5.dp)
                .clip(CircleShape)
                .background(headerRuleColor),
        )
        // 第一行：星芒标题 + 动态数量 + 「书脊 | 封面」分栏 + 关闭钮
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShelfCatalogEmblem(color = emblemColor, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.game_shelf_catalog_title),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = BookSerifBold,
                    fontWeight = FontWeight.Bold,
                ),
                color = TextColor,
                maxLines = 1,
            )
            Spacer(Modifier.width(6.dp))
            ShelfCatalogCountBadge(
                shown = shownCount,
                total = totalCount,
                color = SecondaryTextColor,
                // 极窄屏放不下整串「共 N 部」时整块不画，免得被挤成一字一行的竖排
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 4.dp)
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
                        val fits = placeable.width <= constraints.maxWidth
                        layout(constraints.maxWidth, if (fits) placeable.height else 0) {
                            if (fits) placeable.placeRelative(0, 0)
                        }
                    },
            )
            GameFilterTabTrack(Modifier.width(DECK_LAYOUT_TABS_WIDTH)) {
                SlidingTabRow(
                    tabs = layoutLabels,
                    selectedIndex = if (motion.requestedLayout == ShelfCatalogLayoutMode.SPINES) 0 else 1,
                    enabled = interactive,
                    onTabSelected = { index ->
                        // 退场期间触摸是递给下面书架的，这里不响应
                        if (!motion.closing) {
                            onLayoutSelect(if (index == 0) ShelfCatalogLayoutMode.SPINES else ShelfCatalogLayoutMode.COVERS)
                        }
                    },
                )
            }
            Spacer(Modifier.width(6.dp))
            ShelfCatalogCloseButton(
                enabled = interactive,
                onClick = {
                    if (motion.closing) return@ShelfCatalogCloseButton
                    MotionHaptics.perform(MotionHaptics.Kind.Tick)
                    onClose()
                },
            )
        }

        Spacer(Modifier.height(6.dp))

        // 第二行：统一搜索输入框 + 「筛选与排序」图标
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AppSearchField(
                query = query,
                onQueryChange = onQueryChange,
                enabled = interactive,
                // 搜索条自带左右各 12dp 的外边距：向两侧撑回去，让药丸左缘与标题星芒、右缘与图标 / 关闭钮对齐
                modifier = Modifier
                    .weight(1f)
                    .layout { measurable, constraints ->
                        val bleed = SEARCH_FIELD_SIDE_INSET.roundToPx()
                        val width = constraints.maxWidth + bleed * 2
                        val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                        layout(constraints.maxWidth, placeable.height) { placeable.place(-bleed, 0) }
                    },
            )
            // 与游戏页搜索栏右侧同款的「筛选与排序」图标：打开全局「筛选与排序」抽屉（引擎 / 排序方式 / 游玩状态都在抽屉里）
            GameFilterActionIcon(isActive = filterActive, enabled = interactive) {
                if (motion.closing) return@GameFilterActionIcon
                MotionHaptics.perform(MotionHaptics.Kind.Tick)
                focusManager.clearFocus(force = true)
                onOpenFilter()
            }
        }
        }
    }
}

internal fun Modifier.catalogBookClick(closing: Boolean, onClick: () -> Unit): Modifier =
    if (closing) this else clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick)

@Composable
internal fun ShelfCatalogEmblem(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val r = size.minDimension * 0.48f
        val inner = r * 0.34f
        val path = Path().apply {
            moveTo(cx, cy - r)
            lineTo(cx + inner, cy - inner)
            lineTo(cx + r, cy)
            lineTo(cx + inner, cy + inner)
            lineTo(cx, cy + r)
            lineTo(cx - inner, cy + inner)
            lineTo(cx - r, cy)
            lineTo(cx - inner, cy - inner)
            close()
        }
        drawPath(path, color)
    }
}

@Composable
internal fun ShelfCatalogCountBadge(
    shown: Int,
    total: Int,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val label = if (shown == total) {
        stringResource(R.string.game_shelf_catalog_count_total, total)
    } else {
        stringResource(R.string.game_shelf_catalog_count_filtered, shown, total)
    }
    RollingNumberText(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = color,
        modifier = modifier,
    )
}

@Composable
internal fun ShelfCatalogCloseButton(
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val description = stringResource(R.string.game_shelf_catalog_close)
    val iconColor = TextColor
    val bg = ShelfCatalogChipSurface
    val stroke = ShelfCatalogChipBorder
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(bg, CircleShape)
            .border(0.8.dp, stroke, CircleShape)
            .then(
                if (enabled) {
                    Modifier
                        .pressSquish(scale = PressSquishDefaults.Scale, follow = 0.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClickLabel = description,
                            onClick = onClick,
                        )
                        .semantics { contentDescription = description }
                } else {
                    Modifier.clearAndSetSemantics { }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(12.dp)) {
            val s = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
            drawLine(iconColor, Offset(0f, 0f), Offset(size.width, size.height), strokeWidth = s.width, cap = s.cap)
            drawLine(iconColor, Offset(size.width, 0f), Offset(0f, size.height), strokeWidth = s.width, cap = s.cap)
        }
    }
}

@Composable
internal fun ShelfCatalogEmptyState(
    enabled: Boolean = true,
    onReset: () -> Unit,
) {
    BlurVisibility(visible = true) {
        Column(
            modifier = Modifier
                .padding(24.dp)
                .widthIn(max = 320.dp)
                .clip(AppComponentShape)
                .background(ShelfCatalogHeaderSurface, AppComponentShape)
                .glassEdgeStroke(AppComponentShape, width = 0.85.dp)
                .padding(horizontal = 24.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ShelfCatalogEmblem(
                color = shelfCatalogSelectedChipText(MaterialTheme.colorScheme.primary),
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.game_shelf_catalog_empty_title),
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = BookSerifBold),
                color = TextColor,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(14.dp))
            NoRippleButton(
                text = stringResource(R.string.game_shelf_catalog_empty_action),
                enabled = enabled,
                modifier = if (enabled) Modifier else Modifier.clearAndSetSemantics { },
                onClick = onReset,
            )
        }
    }
}
