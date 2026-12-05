package com.winlator.galbox.ui.game

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed as staggeredGridItemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.BoxWithConstraints
import com.winlator.galbox.core.engine.EngineType
import com.winlator.galbox.core.game.model.GameTitleTags
import com.winlator.galbox.core.game.model.ScanGame
import com.winlator.galbox.core.settings.AppSettingsStore
import com.winlator.galbox.theme.AppComponentShape
import com.winlator.galbox.theme.CoverBadgeBackground
import com.winlator.galbox.theme.CoverBadgeText
import com.winlator.galbox.theme.PageTextColor
import com.winlator.galbox.theme.glassBorder
import com.winlator.galbox.ui.common.collectSettingAsState
import com.winlator.galbox.ui.common.motion.BlurVisibility
import com.winlator.galbox.ui.common.motion.CoverReveal
import com.winlator.galbox.ui.common.motion.CoverSurface
import com.winlator.galbox.ui.common.motion.ListItemPlacement
import com.winlator.galbox.ui.common.motion.bounceOnChange
import com.winlator.galbox.ui.common.motion.dissolveTint
import com.winlator.galbox.ui.common.motion.dissolvingGames
import com.winlator.galbox.ui.common.motion.listItemMotion
import com.winlator.galbox.ui.common.motion.pressSquish
import com.winlator.galbox.ui.common.motion.PressSquishDefaults
import com.winlator.galbox.ui.common.motion.rememberCoverReveal
import com.winlator.galbox.ui.common.motion.rememberLastNonNull
import com.winlator.galbox.ui.common.motion.staggeredEntrance
import com.winlator.galbox.ui.game.gameRemovalDust
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 游戏页的封面网格（移植自 Tyranor `ui/game/GameScreen.kt` 的 `GameGrid` / `UniformGameGrid`）。
 *
 * 两种排布：
 * - [UniformGameGrid]：等高网格，3:4 封面 + 封面下方一行标题（默认风格，最像「游戏库」）；
 * - [GameGrid]：瀑布流，卡片带白色信息区，高度按 uri 错落。
 */

private val GameGridSideInset = 12.dp
private val GameGridColumnGap = 10.dp

internal fun gameCardItemKey(game: ScanGame): String =
    "${game.uri}\u0000${game.coverUri.orEmpty()}\u0000${game.coverSource.orEmpty()}"

/** 卡片没有封面时压在底色上的引擎名（两种卡片共用）。 */
internal fun gameCardEngineName(game: ScanGame): String = when (game.engine) {
    // 无封面占位卡用短名，避免「Nintendo Switch」过长
    EngineType.NINTENDO_SWITCH -> "Switch"
    EngineType.RUNTIME_MODULE -> "Plugin"
    else -> game.engine.displayName
}

/** 无封面占位（Tyranor + 引擎名）。 */
@Composable
internal fun GameCoverPlaceholder() {
    Column(
        modifier = Modifier.padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Torii",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 先合并两侧留白再取整；等高网格对两侧留白分别取整。 */
@Composable
private fun GameGridCoverWidth(columns: Int, staggered: Boolean, content: @Composable (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val coverWidthPx = with(density) {
            val horizontalPadding = GameGridSideInset.roundToPx() * 2
            gameGridCoverWidthPx(constraints.maxWidth, columns, horizontalPadding, GameGridColumnGap.roundToPx())
        }
        content(coverWidthPx)
    }
}

/**
 * 等高网格：3:4 封面卡片 + 封面下方单行标题（标题在卡片外，贴着页面背景）。
 */
@Composable
internal fun UniformGameGrid(
    games: List<ScanGame>,
    columns: Int,
    gridState: LazyGridState,
    onGameClick: (ScanGame) -> Unit,
    onGameLongClick: (ScanGame) -> Unit,
    cardShape: Shape = AppComponentShape,
) = GameGridCoverWidth(columns, staggered = false) { coverWidthPx ->
    val hideTitleTag by AppSettingsStore.gameCardTitleTagState.collectSettingAsState()
    val showEngineBadge by AppSettingsStore.gameCardBadgeState.collectSettingAsState()
    val coverTier = CoverDecodeTier.forWidth(coverWidthPx)
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = GameGridSideInset, end = GameGridSideInset, top = 12.dp, bottom = 24.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(GameGridColumnGap),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        gridItemsIndexed(
            items = games,
            key = { _, game -> gameCardItemKey(game) },
            contentType = { _, _ -> "game_card" },
        ) { index, game ->
            UniformGameCard(
                modifier = listItemMotion(ListItemPlacement.Reflow).staggeredEntrance(index),
                game = game,
                cardShape = cardShape,
                coverTier = coverTier,
                onClick = { onGameClick(game) },
                onLongClick = { onGameLongClick(game) },
                hideTitleTag = hideTitleTag,
                showEngineBadge = showEngineBadge,
            )
        }
    }
}

/** 瀑布流：卡片自带白色信息区，高度按 uri 稳定散列在 0.60–0.80 之间。 */
@Composable
internal fun GameGrid(
    games: List<ScanGame>,
    columns: Int,
    gridState: LazyStaggeredGridState,
    onGameClick: (ScanGame) -> Unit,
    onGameLongClick: (ScanGame) -> Unit,
    cardShape: Shape = AppComponentShape,
) = GameGridCoverWidth(columns, staggered = true) { coverWidthPx ->
    val hideTitleTag by AppSettingsStore.gameCardTitleTagState.collectSettingAsState()
    val showEngineBadge by AppSettingsStore.gameCardBadgeState.collectSettingAsState()
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(columns),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = GameGridSideInset, end = GameGridSideInset, top = 12.dp, bottom = 24.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(GameGridColumnGap),
        verticalItemSpacing = 12.dp,
    ) {
        staggeredGridItemsIndexed(
            items = games,
            key = { _, game -> gameCardItemKey(game) },
            contentType = { _, _ -> "game_card" },
        ) { index, game ->
            GameCard(
                modifier = listItemMotion(ListItemPlacement.Reflow).staggeredEntrance(index),
                game = game,
                cardShape = cardShape,
                coverWidthPx = coverWidthPx,
                onClick = { onGameClick(game) },
                onLongClick = { onGameLongClick(game) },
                hideTitleTag = hideTitleTag,
                showEngineBadge = showEngineBadge,
            )
        }
    }
}

/** 「网格」卡片：3:4 封面 + 封面下方单行标题。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun UniformGameCard(
    game: ScanGame,
    cardShape: Shape,
    coverTier: CoverDecodeTier,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    hideTitleTag: Boolean = false,
    showEngineBadge: Boolean = false,
) {
    val engineName = gameCardEngineName(game)
    val coverBitmap by rememberCoverBitmap(game.coverUri, tier = coverTier)
    val dissolve = rememberLastNonNull(dissolvingGames[game.uri])
    val pressModifier = if (onLongClick != null) {
        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    } else {
        Modifier.clickable(onClick = onClick)
    }
    val bmp = coverBitmap
    val reveal = rememberCoverReveal(bmp != null, CoverSurface.Grid)
    val displayTitle = if (hideTitleTag) GameTitleTags.stripAll(game.title) else game.title

    Column(
        modifier = modifier
            .gameRemovalDust(dissolve)
            .pressSquish(scale = PressSquishDefaults.CardScale, charge = onLongClick != null)
            .then(pressModifier),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .clip(cardShape)
                .dissolveTint(dissolve, MaterialTheme.colorScheme.error)
                .background(game.engine.coverColor())
                .glassBorder(shape = cardShape),
            contentAlignment = Alignment.Center,
        ) {
            if (bmp == null && !isCoverKnown(game.coverUri)) GameCoverPlaceholder()
            if (bmp != null) {
                Image(
                    bitmap = bmp!!,
                    contentDescription = game.title,
                    contentScale = ContentScale.Crop,
                    modifier = reveal.image(Modifier.fillMaxSize()),
                )

            }
        }
        Text(
            text = displayTitle,
            style = MaterialTheme.typography.bodyMedium,
            color = PageTextColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .bounceOnChange(displayTitle, depth = 0.06f)
                .fillMaxWidth()
                .padding(top = 4.dp),
        )
    }
}

/** 「瀑布流」卡片：高度错落的封面 + 卡片内白色信息区。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GameCard(
    game: ScanGame,
    cardShape: Shape,
    coverWidthPx: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    hideTitleTag: Boolean = false,
    showEngineBadge: Boolean = false,
) {
    val engineName = gameCardEngineName(game)
    val coverAspect = remember(game.uri) {
        val hash = game.uri.hashCode().let { if (it == Int.MIN_VALUE) 0 else abs(it) }
        0.60f + (hash % 21) / 100f
    }
    val coverTier = remember(coverWidthPx, coverAspect) { CoverDecodeTier.forCoverBox(coverWidthPx, coverAspect) }
    val coverBitmap by rememberCoverBitmap(
        coverUri = game.coverUri,
        tier = coverTier,
        targetAspect = coverAspect,
    )
    val dissolve = rememberLastNonNull(dissolvingGames[game.uri])
    val pressModifier = if (onLongClick != null) {
        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    } else {
        Modifier.clickable(onClick = onClick)
    }
    val bmp = coverBitmap
    val reveal = rememberCoverReveal(bmp != null, CoverSurface.Waterfall)
    val displayTitle = if (hideTitleTag) GameTitleTags.stripAll(game.title) else game.title

    Column(
        modifier = modifier
            .gameRemovalDust(dissolve)
            .pressSquish(scale = PressSquishDefaults.CardScale, charge = onLongClick != null)
            .clip(cardShape)
            .dissolveTint(dissolve, MaterialTheme.colorScheme.error)
            .background(com.winlator.galbox.theme.NavWhite)
            .glassBorder(shape = cardShape)
            .then(pressModifier),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(coverAspect)
                .background(game.engine.coverColor()),
            contentAlignment = Alignment.Center,
        ) {
            if (bmp == null && !isCoverKnown(game.coverUri)) GameCoverPlaceholder()
            if (bmp != null) {
                Image(
                    bitmap = bmp!!,
                    contentDescription = game.title,
                    contentScale = ContentScale.Crop,
                    modifier = reveal.image(Modifier.fillMaxSize()),
                )

            }
        }
        Text(
            text = displayTitle,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, lineHeight = 15.sp),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .bounceOnChange(displayTitle, depth = 0.06f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}
