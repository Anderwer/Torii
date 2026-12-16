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

internal val DECK_OUTER_H_PAD = 14.dp
internal val DECK_OUTER_V_PAD = 6.dp
internal val DECK_INNER_H_PAD = 14.dp
internal val DECK_INNER_V_PAD = 8.dp
/** `AppSearchField`（Miuix SearchBar）自带的左右外边距。 */
internal val SEARCH_FIELD_SIDE_INSET = 12.dp
internal val DECK_LAYOUT_TABS_WIDTH = 138.dp
internal val VERTICAL_TIER_TOP_ROOM = 10.dp
internal val VERTICAL_TIER_PLAQUE_EXTRA = 12.dp
internal val SPINE_FOCUS_LIFT = (-3).dp
internal val COVER_FOCUS_LIFT = (-4).dp
internal val COVER_TIER_TOP_ROOM = 24.dp
internal val COVER_TIER_GAP_COMPACT = 8.dp
internal val COVER_TIER_GAP_WIDE = 10.dp
internal val COVER_TITLE_BAND_HEIGHT = 42.dp
internal val TIER_LEDGE_DEPTH = 6.dp
internal val TIER_BOARD_EDGE = 3.dp
internal val TIER_UNDER_SHADOW = 10.dp

internal data class ShelfCatalogGridCells(
    val columns: Int,
    val cabinetInset: Dp,
    val cellWidth: Dp,
    val gap: Dp,
    val pitchPx: Int,
)

internal fun Density.shelfCatalogGridCells(width: Dp, mode: ShelfCatalogLayoutMode): ShelfCatalogGridCells {
    val compact = width < 460.dp
    val cabinetInset = shelfCatalogCabinetInset(width)
    val cabinetWidth = (width.roundToPx() - 2 * cabinetInset.roundToPx()).coerceAtLeast(0)
    val innerWidth = (cabinetWidth - 2 * (CABINET_STILE_WIDTH + CABINET_INTERIOR_INSET).roundToPx())
        .coerceAtLeast(0)
    if (mode == ShelfCatalogLayoutMode.SPINES) {
        val spineHeight = shelfCatalogSpineHeight(width)
        val baseWidth = shelfCatalogSpineBaseWidth(spineHeight)
        val gap = VERTICAL_SPINE_NOMINAL_GAP
        val columns = shelfCatalogVerticalColumns(width)
        return ShelfCatalogGridCells(
            columns = columns,
            cabinetInset = cabinetInset,
            cellWidth = baseWidth,
            gap = gap,
            pitchPx = (baseWidth.toPx() + gap.toPx()).roundToInt(),
        )
    }
    val gap = if (compact) COVER_TIER_GAP_COMPACT else COVER_TIER_GAP_WIDE
    val gapPx = gap.roundToPx()
    val minWidth = 74.dp
    val maxWidth = 146.dp
    val preferredColumns = shelfCatalogCoverColumns(cabinetWidth.toDp())
    val columns = ((innerWidth + gapPx) / (minWidth.roundToPx().coerceAtLeast(1) + gapPx))
        .coerceIn(1, preferredColumns)
    val cellWidth = ((innerWidth - gapPx * (columns - 1)) / columns).toDp().coerceAtMost(maxWidth)
    return ShelfCatalogGridCells(columns, cabinetInset, cellWidth, gap, cellWidth.roundToPx() + gapPx)
}
