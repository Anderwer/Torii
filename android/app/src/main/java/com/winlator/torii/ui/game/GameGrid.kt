package com.winlator.torii.ui.game

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.winlator.torii.core.game.model.GameTitleTags
import com.winlator.torii.core.game.model.ScanGame
import com.winlator.torii.theme.AppComponentShape
import com.winlator.torii.theme.PageTextColor
import com.winlator.torii.theme.glassBorder
import com.winlator.torii.ui.common.motion.CoverSurface
import com.winlator.torii.ui.common.motion.ListItemPlacement
import com.winlator.torii.ui.common.motion.bounceOnChange
import com.winlator.torii.ui.common.motion.dissolveTint
import com.winlator.torii.ui.common.motion.dissolvingGames
import com.winlator.torii.ui.common.motion.listItemMotion
import com.winlator.torii.ui.common.motion.pressSquish
import com.winlator.torii.ui.common.motion.PressSquishDefaults
import com.winlator.torii.ui.common.motion.rememberCoverReveal
import com.winlator.torii.ui.common.motion.rememberLastNonNull
import com.winlator.torii.ui.common.motion.staggeredEntrance
import com.winlator.torii.ui.game.gameRemovalDust

/**
 * 游戏页的等高封面网格：3:4 封面 + 封面下方单行标题。
 */

private val GameGridSideInset = 12.dp
private val GameGridColumnGap = 10.dp

internal fun gameCardItemKey(game: ScanGame): String =
    "${game.uri}\u0000${game.coverUri.orEmpty()}\u0000${game.coverSource.orEmpty()}"

/** 无封面占位（Tyranor）。 */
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
private fun GameGridCoverWidth(columns: Int, content: @Composable (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val coverWidthPx = with(density) {
            val horizontalPadding = GameGridSideInset.roundToPx() * 2
            gameGridCoverWidthPx(constraints.maxWidth, columns, horizontalPadding, GameGridColumnGap.roundToPx())
        }
        content(coverWidthPx)
    }
}

/** 等高网格：3:4 封面卡片 + 封面下方单行标题（标题在卡片外，贴着页面背景）。 */
@Composable
internal fun GameGrid(
    games: List<ScanGame>,
    columns: Int,
    gridState: LazyGridState,
    onGameClick: (ScanGame) -> Unit,
    onGameLongClick: (ScanGame) -> Unit,
    cardShape: Shape = AppComponentShape,
) = GameGridCoverWidth(columns) { coverWidthPx ->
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
            GameCard(
                modifier = listItemMotion(ListItemPlacement.Reflow).staggeredEntrance(index),
                game = game,
                cardShape = cardShape,
                coverTier = coverTier,
                onClick = { onGameClick(game) },
                onLongClick = { onGameLongClick(game) },
            )
        }
    }
}

/** 网格卡片：3:4 封面 + 封面下方单行标题。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GameCard(
    game: ScanGame,
    cardShape: Shape,
    coverTier: CoverDecodeTier,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val coverBitmap by rememberCoverBitmap(game.coverUri, tier = coverTier)
    val dissolve = rememberLastNonNull(dissolvingGames[game.uri])
    val pressModifier = if (onLongClick != null) {
        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    } else {
        Modifier.clickable(onClick = onClick)
    }
    val bmp = coverBitmap
    val reveal = rememberCoverReveal(bmp != null, CoverSurface.Grid)
    val displayTitle = GameTitleTags.stripAll(game.title)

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
