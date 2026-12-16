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

/**
 * 书架布局「藏书阁」全员合卷入柜全景模式：
 *
 * 长按单排书架任意游戏盒进入，当前视口内所有可见游戏盒组成编队，逐层滑入带有柜柱、纵深凹槽暗影、
 * 区间铭牌与厚搁板的立体藏书柜；支持**「书脊立排（默认）」**与**「封面陈列」**双形态切换及实时搜索、
 * 游玩状态、排序与引擎筛选。点选任一游戏后，所选书携可落地邻书同步抽出书柜并 3D 侧转翻开封面落回
 * 单排书架正中英雄位。
 */
@Composable
internal fun ShelfCatalogOverlay(
    allGames: List<ScanGame>,
    filteredGames: List<ScanGame>,
    anchorGame: ScanGame?,
    currentFocusGame: ScanGame?,
    /** 进入书架前显示的那一本（仍在筛选结果里时）：只有它带选定效果；筛选后其它本、翻页途中换的本都不带。 */
    selectedGame: ScanGame? = null,
    layoutMode: ShelfCatalogLayoutMode = ShelfCatalogLayoutMode.SPINES,
    onLayoutModeChange: (ShelfCatalogLayoutMode) -> Unit = {},
    stage: ShelfCatalogStage,
    query: String,
    conditions: GameLibraryConditions,
    onQueryChange: (String) -> Unit,
    onOpenFilter: () -> Unit,
    onResetAll: () -> Unit,
    onPickGame: (ScanGame) -> Int,
    onDismiss: () -> Unit,
) {
    val hideTitleTag by AppSettingsStore.gameCardTitleTagState.collectSettingAsState()
    val focusManager = LocalFocusManager.current
    val closeAnchor = currentFocusGame ?: anchorGame
    val motion = rememberShelfCatalogMotion(
        stage = stage,
        anchorGame = anchorGame ?: currentFocusGame,
        initialLayoutMode = layoutMode,
        onDismiss = onDismiss,
    )
    val filterBatch = remember(motion, conditions.engineFilter, conditions.playedFilter) { Any() }
    val openingBatch = remember(motion) { filterBatch }
    val openingUri = anchorGame?.uri ?: currentFocusGame?.uri
    val initialAnchorUri = remember(filteredGames, openingUri, filterBatch) {
        if (filterBatch === openingBatch) shelfCatalogFocusUri(filteredGames, openingUri) else null
    }
    LaunchedEffect(motion, motion.layoutMode) {
        if (layoutMode != motion.layoutMode) onLayoutModeChange(motion.layoutMode)
    }
    motion.currentFocusUri = selectedGame?.uri
    motion.syncCatalogGames(filteredGames, allGames)

    val lastPlayedUri = LocalShelfLastPlayedUri.current

    val wallWidth = remember { mutableIntStateOf(0) }
    CompositionLocalProvider(
        LocalShelfLastPlayedUri provides lastPlayedUri,
        LocalIndication provides NoIndication,
    ) {
        LaunchedEffect(motion) { motion.enter() }
        LaunchedEffect(motion.closing) {
            if (motion.closing) focusManager.clearFocus(force = true)
        }
        // 退场（合上 / 点选）期间不再挡触摸：手指直接落到下面的书架上，想切页、想点另一个游戏、想再长按进藏书阁都不用等动画放完
        // （书架被碰到时由 interruptExit 把退场收尾）。覆盖层里的控件在 closing 期间自己不响应（见下面各处的 enabled 判断）
        BackHandler(enabled = !motion.closing) {
            focusManager.clearFocus(force = true)
            motion.close(closeAnchor)
        }
        DismissOnAppLockEffect { motion.dismissImmediately() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onPlaced { motion.overlayOrigin = it.localToScreen(Offset.Zero) },
        ) {
            ShelfCatalogBackground(motion = motion, modifier = Modifier.fillMaxSize())
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .imePadding(),
            ) {
                ShelfCatalogControlDeck(
                    motion = motion,
                    anchorGame = closeAnchor,
                    totalCount = allGames.size,
                    shownCount = filteredGames.size,
                    query = query,
                    conditions = conditions,
                    onLayoutSelect = { target ->
                        if (motion.switchLayout(target)) MotionHaptics.perform(MotionHaptics.Kind.Tick)
                    },
                    onQueryChange = { if (!motion.closing) onQueryChange(it) },
                    onOpenFilter = onOpenFilter,
                    onClose = {
                        focusManager.clearFocus(force = true)
                        motion.close(closeAnchor)
                    },
                )
            BlurCrossfade(
                targetState = filteredGames.isEmpty(),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    // 旋转过渡：书柜不逐帧重排（每层放几本由最终宽度定），等比缩放贴进分给它的矩形（见 rotationMorphBlock）
                    .rotationMorphBlock()
                    .onSizeChanged { wallWidth.intValue = it.width }
                    .shelfCatalogWallPull(motion),
                contentAlignment = Alignment.Center,
            ) { empty ->
                if (empty) {
                    ShelfCatalogEmptyState(
                        enabled = !motion.closing,
                        onReset = {
                            if (motion.closing) return@ShelfCatalogEmptyState
                            MotionHaptics.perform(MotionHaptics.Kind.Tick)
                            onResetAll()
                        },
                    )
                } else {
                    val revision = motion.layoutRevision
                    ShelfCatalogModeSwitcher(
                        mode = motion.layoutMode,
                        revision = revision,
                        leavingMode = motion.activeMorph.firstOrNull()?.fromMode,
                        progress = { motion.morphProgressSeenBy(revision) },
                        blockTouches = motion.morphing,
                        modifier = Modifier.fillMaxSize(),
                    ) { mode ->
                        ShelfCatalogWall(
                            layoutMode = mode,
                            games = filteredGames,
                            initialAnchorUri = initialAnchorUri,
                            currentFocusUri = selectedGame?.uri,
                            conditions = conditions,
                            hideTitleTag = hideTitleTag,
                            motion = motion,
                            onPickGame = { picked ->
                                if (motion.interact()) {
                                    focusManager.clearFocus(force = true)
                                    MotionHaptics.perform(MotionHaptics.Kind.Tick)
                                    motion.pickAndClose(picked, onPickGame)
                                }
                            },
                        )
                    }
                }
            }
        }
        ShelfCatalogFlightLayers(motion, hideTitleTag, wallWidth)
        }
    }
}
