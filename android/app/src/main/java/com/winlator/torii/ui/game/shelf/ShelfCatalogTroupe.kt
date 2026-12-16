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
internal fun ShelfCatalogTroupeOverlay(
    motion: ShelfCatalogMotion,
    hideTitleTag: Boolean,
    textBasis: DpSize,
) {
    val troupe = motion.activeTroupe
    if (troupe.isEmpty()) return
    val originProvider: () -> Offset = remember(motion) { { motion.overlayOrigin } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .shelfCatalogTroupePresence(motion),
    ) {
        for (flight in troupe) {
            key(flight.game.uri) {
                ShelfCatalogTroupeBook(
                    flight = flight,
                    motion = motion,
                    originProvider = originProvider,
                    hideTitleTag = hideTitleTag,
                    textBasis = textBasis,
                )
            }
        }
    }
}

/** 飞行编队封面的 3D 倒角玻璃描边（绘制期按实时朝向选左右倒角轮廓，不触发重组）。 */
internal fun Modifier.shelfTroupeFrontGlassBorder(
    shapes: ShelfBoxShapes,
    spineOnRight: () -> Boolean,
): Modifier = if (!AppThemeColors.isGlass) {
    this
} else {
    drawWithContent {
        drawContent()
        val borderShape = if (spineOnRight()) shapes.frontWithSpineRight else shapes.frontWithSpineLeft
        drawOutline(
            outline = borderShape.createOutline(size, layoutDirection, this),
            color = GlassBorder,
            style = Stroke(width = 0.5.dp.toPx()),
        )
    }
}

@Composable
internal fun ShelfCatalogTroupeBook(
    flight: ShelfCatalogBookFlight,
    motion: ShelfCatalogMotion,
    originProvider: () -> Offset,
    hideTitleTag: Boolean,
    textBasis: DpSize,
) {
    val game = flight.game
    val density = LocalDensity.current
    val baseHeightPx = flight.shelfOrigin.boxHeightPx.coerceAtLeast(60f)
    val baseCoverWidthPx = flight.shelfOrigin.coverWidthPx.coerceAtLeast(45f)
    val baseSpineWidthPx = flight.shelfOrigin.spineThicknessPx.coerceAtLeast(12f)
    val originScale = flight.shelfOrigin.shelfPoseScale.coerceIn(0.5f, 1.5f)
    val layoutHeightPx = (baseHeightPx / originScale).coerceAtLeast(60f)
    val layoutCoverWidthPx = (baseCoverWidthPx / originScale).coerceAtLeast(45f)
    val layoutSpineWidthPx = (baseSpineWidthPx / originScale).coerceAtLeast(12f)
    val catRectW = flight.catalogRect.width.coerceAtLeast(12f)
    val catRectH = flight.catalogRect.height.coerceAtLeast(12f)
    val containerWidthPx = maxOf(baseCoverWidthPx, layoutCoverWidthPx, catRectW)
    val containerHeightPx = maxOf(baseHeightPx, layoutHeightPx, catRectH)

    val containerW = with(density) { containerWidthPx.toDp() }
    val containerH = with(density) { containerHeightPx.toDp() }
    val layoutCoverW = with(density) { layoutCoverWidthPx.toDp() }
    val layoutSpineW = with(density) { layoutSpineWidthPx.toDp() }
    val layoutH = with(density) { layoutHeightPx.toDp() }
    val catW = with(density) { catRectW.toDp() }
    val catH = with(density) { catRectH.toDp() }

    val chamfer = remember(layoutCoverW) { shelfChamfer(layoutCoverW) }
    val shapes = remember(chamfer) { ShelfBoxShapes(chamfer) }
    val catChamfer = remember(catW) { shelfChamfer(catW) }
    val catShapes = remember(catChamfer) { ShelfBoxShapes(catChamfer) }
    val verticalSpineShape = remember {
        RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp, bottomStart = 1.dp, bottomEnd = 1.dp)
    }
    val engineColor = game.engine.coverColor()
    val accent = MaterialTheme.colorScheme.primary
    val highlightStroke = shelfCatalogSelectedChipBorder(accent)
    val gridCover by rememberCoverBitmap(game.coverUri, CoverDecodeTier.GRID)
    val heroCover by rememberCoverBitmap(
        game.coverUri.takeIf { flight.useHeroCover },
        motion.heroDecodeTier,
    )
    val cover = heroCover ?: gridCover
    val wash = rememberShelfSpineWash(gridCover ?: heroCover)
    val spineTitle = remember(game.title, hideTitleTag) {
        if (hideTitleTag) GameTitleTags.stripAll(game.title) else game.title
    }
    val poseProvider: () -> ShelfCatalogBookPose = remember(motion, flight) {
        { motion.currentBookPose(flight) }
    }

    // 外层控制屏幕底边中心定位；内部 BottomCenter 对齐保证横竖高矮变化及 tilt/lean 严格绕书底中心旋转
    Box(
        modifier = Modifier
            .size(containerW, containerH)
            .shelfCatalogTroupeOuter(
                poseProvider = poseProvider,
                originProvider = originProvider,
                containerWidthPx = containerWidthPx,
                containerHeightPx = containerHeightPx,
            )
            .then(if (flight.fadeInPlace) Modifier.shelfCatalogTroupeAlpha { motion.fadeInPlaceAlpha() } else Modifier),
        contentAlignment = Alignment.BottomCenter,
    ) {
        // 中层控制单排 Hero 仰角 tilt 与微侧斜倚 lean，旋转中心与单排 / 书脊斜靠支点严格同源
        Box(
            modifier = Modifier
                .fillMaxSize()
                .shelfCatalogTroupeTilt(
                    poseProvider = poseProvider,
                    containerWidthPx = containerWidthPx,
                    catalogMode = flight.catalogMode,
                    catalogLeanDegrees = flight.catalogLeanDegrees,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            // 0. 底壳材质层（封面柔焦底色 + 顶缘引擎色条 + 棱边 + 同步背光压暗）：自由延展宽高不拉伸字形，并在圆角立脊接棒后退场
            Box(
                modifier = Modifier
                    .size(layoutSpineW, layoutH)
                    .shelfCatalogTroupeShell(
                        poseProvider = poseProvider,
                        baseSpineWidthPx = layoutSpineWidthPx,
                        baseHeightPx = layoutHeightPx,
                        isSpinesCatalog = flight.catalogMode == ShelfCatalogLayoutMode.SPINES,
                    )
                    .background(engineColor),
            ) {
                ShelfSpineBase(wash, rememberShelfSpineInk(wash, engineColor))
                Box(Modifier.fillMaxSize().shelfBevelOverlay(ShelfGloss, ShelfDepthShade))
                Box(
                    Modifier
                        .fillMaxSize()
                        .shelfCatalogTroupeAlpha(modulate = true) { poseProvider().spineShade }
                        .background(ShelfFaceShade),
                )
            }

            // 1. 单排比例 1:1 书脊字面（严格等比缩放；SPINES 模式平稳接力淡出，与 CatalogVertical 连续交叠、绝无空档闪白）
            Box(
                modifier = Modifier
                    .size(layoutSpineW, layoutH)
                    .shelfCatalogTroupeShelfText(
                        poseProvider = poseProvider,
                        baseHeightPx = layoutHeightPx,
                        isCoverCatalog = flight.catalogMode == ShelfCatalogLayoutMode.COVERS,
                    ),
            ) {
                ShelfSpineFaceContent(
                    title = spineTitle,
                    coverHeight = layoutH,
                    wash = wash,
                    engineColor = engineColor,
                    lastPlayed = isShelfLastPlayed(game),
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .shelfCatalogTroupeAlpha(modulate = true) { poseProvider().spineShade }
                        .background(ShelfFaceShade),
                )
            }

            // 2. 书架立排槽位 1:1 精装立脊（SPINES 模式后段柔和接力淡入，与静态列表槽 1:1 像素对齐）
            if (flight.catalogMode == ShelfCatalogLayoutMode.SPINES) {
                ShelfCatalogVerticalSpineFace(
                    title = spineTitle,
                    textBasis = textBasis,
                    spineWidth = catW,
                    boxHeight = catH,
                    isCurrent = flight.isCurrentInCatalog,
                    lastPlayed = isShelfLastPlayed(game),
                    engineColor = engineColor,
                    wash = wash,
                    spineShape = verticalSpineShape,
                    recessShadeAlpha = if (flight.isCurrentInCatalog) 0f else shelfCatalogSpineRecess(game.uri).shadeAlpha,
                    modifier = Modifier.shelfCatalogTroupeCatalogVertical(
                        poseProvider = poseProvider,
                        catWidthPx = catRectW,
                        catHeightPx = catRectH,
                    ),
                )
            }

            // 3. 3D 封面正面：绕共用装订棱旋转开合（含单排丝带、背光压暗与启动徽章）
            Box(
                modifier = Modifier
                    .size(layoutCoverW, layoutH)
                    .shelfCatalogTroupeFront(
                        poseProvider = poseProvider,
                        shapes = shapes,
                        baseCoverWidthPx = layoutCoverWidthPx,
                        baseHeightPx = layoutHeightPx,
                    )
                    .background(engineColor)
                    .shelfTroupeFrontGlassBorder(shapes) { poseProvider().facingSign < 0f },
                contentAlignment = Alignment.Center,
            ) {
                if (cover == null) {
                    // 占位字一直保持不透明，由盖在上面的封面陈列层（它自带同一份占位字，大小按封面宽度等比）淡入时自然接棒：
                    // 原来这里的字先淡掉、上面那层的字还没淡进来，字在途中先暗一下再亮起，看起来是突然变了一次
                    ShelfCoverPlaceholder(game.engine.displayName, coverWidth = layoutCoverW)
                }
                cover?.let { bitmap ->
                    Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                if (isShelfLastPlayed(game)) {
                    ShelfCoverRibbon(layoutCoverW, accent)
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .shelfBevelOverlay(ShelfGloss, ShelfDepthShade)
                        .shelfGlossOverlay(ShelfGloss),
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .shelfCatalogTroupeAlpha(modulate = true) {
                            ((76f - poseProvider().absYawDeg) / 16f).coerceIn(0f, 1f)
                        }
                        .shelfChamferGlintsOverlay(
                            chamfer = chamfer,
                            leftProvider = { poseProvider().facingSign < 0f },
                            light = ShelfChamferLight,
                            dim = ShelfChamferDim,
                        ),
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .shelfCatalogTroupeAlpha(modulate = true) { poseProvider().frontShade }
                        .background(ShelfFaceShade),
                )
                if (flight.shelfOrigin.heroFactor > 0.05f || (flight.takeoffPose?.playBadgeAlpha ?: 0f) > 0f) {
                    Box(Modifier.fillMaxSize()) {
                        ShelfPlayBadge(
                            visibility = { poseProvider().playBadgeAlpha },
                            onClick = null,
                        )
                    }
                }
            }

            // 4. COVERS 模式 1:1 完整封面层（与静态封面槽共享 ShelfCatalogCoverFace，丝带/文字/切角/描边零误差逐像素交接）
            if (flight.catalogMode == ShelfCatalogLayoutMode.COVERS) {
                ShelfCatalogCoverFace(
                    game = game,
                    globalIndex = flight.spineIndex,
                    coverWidth = catW,
                    coverHeight = catH,
                    isCurrent = flight.isCurrentInCatalog,
                    accent = accent,
                    highlightStroke = highlightStroke,
                    engineColor = engineColor,
                    cover = gridCover ?: heroCover,
                    revealModifier = Modifier.fillMaxSize(),
                    chamfer = catChamfer,
                    boxShape = catShapes.frontWithSpineLeft,
                    modifier = Modifier.shelfCatalogTroupeCoverFaceTransform(
                        poseProvider = poseProvider,
                        catCoverWidthPx = catRectW,
                        catHeightPx = catRectH,
                        shapes = catShapes,
                    ),
                )
            }
        }
    }
}
