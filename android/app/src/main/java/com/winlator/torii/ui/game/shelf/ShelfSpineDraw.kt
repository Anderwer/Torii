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

@Composable
internal fun BoxScope.ShelfCoverRibbon(
    coverWidth: Dp,
    color: Color,
    width: Dp = (coverWidth * RIBBON_WIDTH_RATIO).coerceIn(RIBBON_MIN_WIDTH, RIBBON_MAX_WIDTH),
    length: Dp = width * RIBBON_LENGTH_RATIO,
) {
    Spacer(
        Modifier
            .align(Alignment.TopEnd)
            .padding(end = coverWidth * 0.1f)
            .size(width, length)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val notch = w * 0.5f
                fun outline(dx: Float, dy: Float) = Path().apply {
                    moveTo(dx, dy)
                    lineTo(w + dx, dy)
                    lineTo(w + dx, h + dy)
                    lineTo(w / 2f + dx, h - notch + dy)
                    lineTo(dx, h + dy)
                    close()
                }
                val shadowPath = outline(0.6.dp.toPx(), 1.2.dp.toPx())
                val body = outline(0f, 0f)
                val silk = androidx.compose.ui.graphics.lerp(color, ShelfRibbonDeep, RIBBON_DEEPEN).copy(alpha = RIBBON_ALPHA)
                val hGloss = Brush.horizontalGradient(
                    0f to ShelfRibbonDeep.copy(alpha = 0.22f),
                    0.4f to ShelfSpineText.copy(alpha = 0.2f),
                    0.75f to Color.Transparent,
                    1f to ShelfRibbonDeep.copy(alpha = 0.3f),
                )
                val topCrease = Brush.verticalGradient(
                    0f to ShelfRibbonDeep.copy(alpha = 0.4f),
                    0.2f to Color.Transparent,
                    endY = h,
                )
                val seam = 1.2.dp.toPx()
                val seamEnd = h - notch * 0.4f
                val seamColor = ShelfSpineText.copy(alpha = 0.3f)
                val seamWidth = 0.5.dp.toPx()
                val shadowColor = ShelfRibbonShadow
                onDrawBehind {
                    drawPath(shadowPath, shadowColor)
                    drawPath(body, silk)
                    clipPath(body) {
                        drawRect(hGloss)
                        drawRect(topCrease)
                        drawLine(seamColor, Offset(seam, 0f), Offset(seam, seamEnd), strokeWidth = seamWidth)
                        drawLine(seamColor, Offset(w - seam, 0f), Offset(w - seam, seamEnd), strokeWidth = seamWidth)
                    }
                }
            },
    )
}

/**
 * 书脊正面内容（提亮封面柔焦底、自适应对比度衬底纱、动态缩放宋体书名、顶部封条与两道烫金细线、
 * 书脚烫金线与引擎/封面主色小菱饰、圆润明暗、四边棱光）：
 * 书架书脊、藏书阁立脊与翻开的书起飞书脊共用，保证交接逐像素一致。
 */
@Composable
internal fun BoxScope.ShelfSpineFaceContent(
    title: String,
    coverHeight: Dp,
    wash: ImageBitmap?,
    engineColor: Color,
    imageModifier: Modifier = Modifier.fillMaxSize(),
    /** 上次游玩的那一本：书脊右上挂一枚小书签（封面色）。 */
    lastPlayed: Boolean = false,
    /** 已知书脊宽度时直接传入，避免额外子组合；藏书阁/翻开的书未传时由约束自动读取。 */
    spineWidth: Dp = Dp.Unspecified,
    /**
     * 排字用的参照书脊宽 / 高（未指定时取这本书自己的宽高）：同一书柜里高矮厚薄不同的书传同一组基准值，
     * 字号与能排下的字数就都一样，书的外形差异不影响书名显示多长。
     */
    textBasis: DpSize = DpSize.Unspecified,
) {
    if (spineWidth != Dp.Unspecified) {
        ShelfSpineFaceContentBody(
            title = title,
            spineWidth = spineWidth,
            coverHeight = coverHeight,
            textBasis = textBasis,
            wash = wash,
            engineColor = engineColor,
            imageModifier = imageModifier,
            lastPlayed = lastPlayed,
        )
    } else {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            ShelfSpineFaceContentBody(
                title = title,
                spineWidth = maxWidth,
                coverHeight = coverHeight,
                textBasis = textBasis,
                wash = wash,
                engineColor = engineColor,
                imageModifier = imageModifier,
                lastPlayed = lastPlayed,
            )
        }
    }
}

@Composable
internal fun BoxScope.ShelfSpineFaceContentBody(
    title: String,
    spineWidth: Dp,
    coverHeight: Dp,
    textBasis: DpSize,
    wash: ImageBitmap?,
    engineColor: Color,
    imageModifier: Modifier,
    lastPlayed: Boolean,
) {
    val density = LocalDensity.current
    // 烫印的线、菱饰与顶上的封条都取这本书封面的主色（没有封面时退回引擎色），不用主题色
    val ink = rememberShelfSpineInk(wash, engineColor)
    val tone = rememberShelfSpineTone(wash, engineColor)
    val appearance = remember(tone) { resolveShelfSpineTitleAppearance(tone) }
    val foil = remember(ink, appearance.isLightText) {
        if (appearance.isLightText) {
            androidx.compose.ui.graphics.lerp(ink, Color.White, SPINE_FOIL_LIGHTEN)
        } else {
            androidx.compose.ui.graphics.lerp(ink, ShelfSpineTitleDark, SPINE_FOIL_DARKEN)
        }
    }
    val typo = remember(spineWidth, coverHeight, textBasis) {
        shelfSpineTypography(spineWidth.value, coverHeight.value, textBasis)
    }
    val footHeight = coverHeight * SPINE_FOOT_RATIO
    val titleTop = typo.titleTopDp.dp
    val stacked = remember(title, typo.maxChars) { stackSpineTitle(title, typo.maxChars) }
    val latinTitle = remember(title) { isMostlyLatin(title) }

    ShelfSpineBase(wash, engineColor, imageModifier, appearance.veilColor, capColor = ink)

    val fontSize = with(density) { typo.fontSizeDp.dp.toSp() }
    val lineHeight = with(density) { typo.lineHeightDp.dp.toSp() }
    val shadowBlur = with(density) { (typo.fontSizeDp * 0.16f).coerceIn(1.5f, 4f).dp.toPx() }
    val shadowOffset = with(density) { 0.6.dp.toPx() }
    val strokeWidth = with(density) { (typo.fontSizeDp * 0.14f).coerceIn(1.4f, 3.2f).dp.toPx() }

    val baseStyle = MaterialTheme.typography.labelSmall.copy(
        fontFamily = BookSerifBold,
        fontWeight = FontWeight.SemiBold,
        fontSize = fontSize,
        lineHeight = lineHeight,
        textAlign = TextAlign.Center,
    )
    val fillStyle = baseStyle.copy(
        color = appearance.textColor,
        shadow = Shadow(
            color = appearance.haloColor,
            offset = Offset(0f, shadowOffset),
            blurRadius = shadowBlur,
        ),
    )
    val strokeStyle = if (appearance.needsStroke) {
        baseStyle.copy(
            color = appearance.haloColor,
            drawStyle = Stroke(width = strokeWidth, join = StrokeJoin.Round),
        )
    } else {
        null
    }

    if (latinTitle) {
        // 西文书名：像真实书脊那样整行侧转排印（从上往下读），最多 [SPINE_MAX_LATIN_CHARS] 个字符
        val shown = limitShelfTitle(title, SPINE_MAX_LATIN_CHARS)
        val textMod = Modifier
            .align(Alignment.TopCenter)
            .padding(top = titleTop)
            .heightIn(max = typo.latinLengthDp.dp)
            .spineSideways()
            .clearAndSetSemantics { }
        if (strokeStyle != null) {
            Text(text = shown, style = strokeStyle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = textMod)
        }
        Text(text = shown, style = fillStyle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = textMod)
    } else {
        val textMod = Modifier
            .align(Alignment.TopCenter)
            .padding(top = titleTop)
            .clearAndSetSemantics { }
        if (strokeStyle != null) {
            Text(text = stacked, style = strokeStyle, modifier = textMod)
        }
        Text(text = stacked, style = fillStyle, modifier = textMod)
    }
    // 烫金与明暗 + 四边棱边合并于单一 `drawWithCache`，绘制期零分配并省去冗余叠加节点
    val bevelLight = ShelfGloss
    val bevelDark = ShelfDepthShade
    val roundLight = ShelfSpineRoundLight
    val roundShade = ShelfSpineRoundShade
    val capDp = typo.capDp.dp
    Spacer(
        Modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width
                val h = size.height
                val roundBrush = Brush.horizontalGradient(
                    0f to roundLight,
                    0.34f to Color.Transparent,
                    0.68f to Color.Transparent,
                    1f to roundShade,
                )
                val edge = BEVEL_WIDTH.toPx()
                val leftBevel = Brush.horizontalGradient(0f to bevelLight, 1f to Color.Transparent, startX = 0f, endX = edge)
                val topBevel = Brush.verticalGradient(0f to bevelLight, 1f to Color.Transparent, startY = 0f, endY = edge)
                val rightBevel = Brush.horizontalGradient(0f to Color.Transparent, 1f to bevelDark, startX = w - edge, endX = w)
                val bottomBevel = Brush.verticalGradient(0f to Color.Transparent, 1f to bevelDark, startY = h - edge, endY = h)
                val inset = (w * 0.2f).coerceAtLeast(3.dp.toPx())
                val thick = 0.9.dp.toPx()
                val thin = 0.5.dp.toPx()
                val pair = 2.6.dp.toPx()
                val topRuleY = capDp.toPx() + 4.dp.toPx()
                val footPx = footHeight.toPx()
                val footTop = h - footPx
                val foilMain = foil.copy(alpha = 0.72f)
                val foilSub = foil.copy(alpha = 0.45f)
                val foilStrokeColor = foil.copy(alpha = 0.75f)
                val foilStroke = Stroke(width = 0.6.dp.toPx())
                val half = minOf(w * 0.17f, 3.6.dp.toPx())
                val cx = w / 2f
                val cy = footTop + pair + (footPx - pair) * 0.5f
                val diamond = Path().apply {
                    moveTo(cx, cy - half)
                    lineTo(cx + half, cy)
                    lineTo(cx, cy + half)
                    lineTo(cx - half, cy)
                    close()
                }
                onDrawBehind {
                    drawRect(roundBrush)
                    drawLine(foilMain, Offset(inset, topRuleY), Offset(w - inset, topRuleY), strokeWidth = thick)
                    drawLine(foilSub, Offset(inset, topRuleY + pair), Offset(w - inset, topRuleY + pair), strokeWidth = thin)
                    drawLine(foilMain, Offset(inset, footTop), Offset(w - inset, footTop), strokeWidth = thick)
                    drawLine(foilSub, Offset(inset, footTop + pair), Offset(w - inset, footTop + pair), strokeWidth = thin)
                    drawPath(diamond, ink)
                    drawPath(diamond, foilStrokeColor, style = foilStroke)
                    drawRect(leftBevel, size = androidx.compose.ui.geometry.Size(edge, h))
                    drawRect(topBevel, size = androidx.compose.ui.geometry.Size(w, edge))
                    drawRect(rightBevel, topLeft = Offset(w - edge, 0f), size = androidx.compose.ui.geometry.Size(edge, h))
                    drawRect(bottomBevel, topLeft = Offset(0f, h - edge), size = androidx.compose.ui.geometry.Size(w, edge))
                }
            },
    )
    if (lastPlayed) {
        // 上次游玩：书脊右上挂一枚小书签（封面色，燕尾）
        Spacer(
            Modifier
                .align(Alignment.TopEnd)
                .padding(end = 3.dp, top = capDp)
                .size(SPINE_TAG_WIDTH, SPINE_TAG_LENGTH)
                .drawWithCache {
                    val notch = size.width * 0.5f
                    val path = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(size.width, 0f)
                        lineTo(size.width, size.height)
                        lineTo(size.width / 2f, size.height - notch)
                        lineTo(0f, size.height)
                        close()
                    }
                    onDrawBehind { drawPath(path, foil) }
                },
        )
    }
}

internal data class SpineWashResult(
    val wash: ImageBitmap,
    val ink: Color,
    val tone: SpineToneMetrics,
)

@Immutable
internal data class ShelfSpineTypography(
    val fontSizeDp: Float,
    val lineHeightDp: Float,
    val titleTopDp: Float,
    val capDp: Float,
    val maxChars: Int,
    val latinLengthDp: Float,
)

internal fun shelfSpineTypography(
    spineWidthDp: Float,
    coverHeightDp: Float,
    textBasis: DpSize = DpSize.Unspecified,
): ShelfSpineTypography {
    // 字号、行高、书名起点、封条都沿用原来手机书架上的尺寸（11 / 13 / 12 / 3），只按书脊宽度相对手机书架书脊等比缩放：
    // 书变大字跟着变大，书和手机书架一样大时与原来完全一致；书名放不下时照旧截断（不为了排下整条书名另调字号）
    val width = if (textBasis == DpSize.Unspecified) spineWidthDp else textBasis.width.value
    val height = if (textBasis == DpSize.Unspecified) coverHeightDp else textBasis.height.value
    val scale = (width / SPINE_TEXT_REF_WIDTH_DP).coerceIn(SPINE_TEXT_MIN_SCALE, SPINE_TEXT_MAX_SCALE)
    val safeH = height.coerceAtLeast(48f)
    val fontSizeDp = SPINE_TEXT_BASE_FONT_DP * scale
    val lineHeightDp = SPINE_TEXT_BASE_LINE_DP * scale
    val titleTopDp = SPINE_TEXT_BASE_TOP_DP * scale
    val capDp = SPINE_TEXT_BASE_CAP_DP * scale
    val footDp = safeH * SPINE_FOOT_RATIO
    val usableLen = (safeH - titleTopDp - footDp - 6f).coerceAtLeast(lineHeightDp)
    val maxChars = (usableLen / lineHeightDp).toInt().coerceIn(1, SPINE_MAX_CHARS)
    return ShelfSpineTypography(
        fontSizeDp = fontSizeDp,
        lineHeightDp = lineHeightDp,
        titleTopDp = titleTopDp,
        capDp = capDp,
        maxChars = maxChars,
        latinLengthDp = (height - titleTopDp - height * SPINE_FOOT_RATIO - 6f).coerceAtLeast(16f),
    )
}

@Immutable
internal data class SpineToneMetrics(
    val avgLuminance: Float,
    val minLuminance: Float,
    val maxLuminance: Float,
    val darkestColor: Color? = null,
)

@Immutable
internal data class ShelfSpineTitleAppearance(
    val textColor: Color,
    val haloColor: Color,
    val veilColor: Color,
    val needsStroke: Boolean,
    val isLightText: Boolean,
    val effectiveContrast: Float,
)

internal fun wcagContrastRatio(lumA: Float, lumB: Float): Float {
    val l1 = maxOf(lumA, lumB)
    val l2 = minOf(lumA, lumB)
    return (l1 + 0.05f) / (l2 + 0.05f)
}

/** 将线性相对亮度转换为等价的 sRGB 编码灰阶分量（IEC 61966-2-1）。 */
internal fun linearLuminanceToSrgbGray(luminance: Float): Color {
    val clamped = luminance.coerceIn(0f, 1f)
    val encoded = if (clamped <= 0.0031308f) {
        clamped * 12.92f
    } else {
        (1.055 * Math.pow(clamped.toDouble(), 1.0 / 2.4) - 0.055).toFloat().coerceIn(0f, 1f)
    }
    return Color(encoded, encoded, encoded, 1f)
}

internal fun brightenSpineColor(color: Color, whiteShare: Float = SPINE_BASE_LIGHTEN): Color =
    androidx.compose.ui.graphics.lerp(color, Color.White, whiteShare)

internal fun shelfSpineToneFromColor(baseColor: Color): SpineToneMetrics {
    val lifted = brightenSpineColor(baseColor)
    val top = androidx.compose.ui.graphics.lerp(lifted, Color.White, ShelfSpineScrimTop.alpha)
    val bottom = androidx.compose.ui.graphics.lerp(lifted, Color.Black, ShelfSpineScrimBottom.alpha)
    val lTop = top.luminance()
    val lMid = lifted.luminance()
    val lBot = bottom.luminance()
    val darkest = when (minOf(lTop, lMid, lBot)) {
        lBot -> bottom
        lMid -> lifted
        else -> top
    }
    return SpineToneMetrics(
        avgLuminance = (lTop + lMid * 2f + lBot) * 0.25f,
        minLuminance = minOf(lTop, lMid, lBot),
        maxLuminance = maxOf(lTop, lMid, lBot),
        darkestColor = darkest,
    )
}

internal fun computeSpineWashTone(wash: ImageBitmap): SpineToneMetrics {
    val bmp = wash.asAndroidBitmap()
    if (bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) {
        return SpineToneMetrics(0.18f, 0.12f, 0.25f)
    }
    val w = bmp.width
    val h = bmp.height
    val pixels = IntArray(w * h)
    bmp.getPixels(pixels, 0, w, 0, 0, w, h)
    val startY = (h * 0.10f).toInt().coerceIn(0, h - 1)
    val endY = (h * 0.86f).toInt().coerceIn(startY, h - 1)
    var sum = 0f
    var count = 0
    var minL = 1f
    var maxL = 0f
    var darkest: Color? = null
    for (y in startY..endY) {
        val t = y.toFloat() / (h - 1).coerceAtLeast(1)
        for (x in 0 until w) {
            val raw = Color(pixels[y * w + x])
            val lifted = androidx.compose.ui.graphics.lerp(raw, Color.White, SPINE_WASH_LIFT_ALPHA)
            val afterScrim = androidx.compose.ui.graphics.lerp(
                androidx.compose.ui.graphics.lerp(lifted, Color.White, ShelfSpineScrimTop.alpha * (1f - t)),
                Color.Black,
                ShelfSpineScrimBottom.alpha * t,
            )
            val lum = afterScrim.luminance()
            sum += lum
            count++
            if (lum < minL) {
                minL = lum
                darkest = afterScrim
            }
            if (lum > maxL) maxL = lum
        }
    }
    val avg = if (count > 0) sum / count else 0.18f
    return SpineToneMetrics(avgLuminance = avg, minLuminance = minL, maxLuminance = maxL, darkestColor = darkest)
}

internal fun resolveShelfSpineTitleAppearance(tone: SpineToneMetrics): ShelfSpineTitleAppearance {
    val lightLum = ShelfSpineTitle.luminance()
    val darkLum = ShelfSpineTitleDark.luminance()
    val lightOnAvg = wcagContrastRatio(lightLum, tone.avgLuminance)
    val darkOnAvg = wcagContrastRatio(darkLum, tone.avgLuminance)
    val useLight = lightOnAvg >= darkOnAvg
    val textColor = if (useLight) ShelfSpineTitle else ShelfSpineTitleDark
    val textLum = if (useLight) lightLum else darkLum
    val worstBg = if (useLight) tone.maxLuminance else tone.minLuminance
    val rawWorst = wcagContrastRatio(textLum, worstBg)
    if (rawWorst >= 4.5f) {
        val halo = if (useLight) Color(0x520B0D12) else Color(0x66FFFDF7)
        return ShelfSpineTitleAppearance(
            textColor = textColor,
            haloColor = halo,
            veilColor = Color.Transparent,
            needsStroke = rawWorst < 5.0f,
            isLightText = useLight,
            effectiveContrast = rawWorst,
        )
    }
    val veilColor: Color
    val effectiveWorstLum: Float
    if (useLight) {
        // 保证最亮区域经暗纱压低后对白字对比度 ≥ 4.5:1（目标 L ≤ 0.165）
        val ratio = (0.165f / worstBg.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
        val targetAlpha = (1f - kotlin.math.sqrt(ratio)).coerceAtLeast(0.14f)
        val cappedAlpha = targetAlpha.coerceAtMost(0.52f)
        val cappedLum = worstBg * (1f - cappedAlpha) * (1f - cappedAlpha)
        val alpha = if (wcagContrastRatio(textLum, cappedLum) >= 4.5f) cappedAlpha else targetAlpha
        veilColor = Color.Black.copy(alpha = alpha)
        effectiveWorstLum = worstBg * (1f - alpha) * (1f - alpha)
    } else {
        // 按绘制链相同的编码 sRGB SrcOver（Color.compositeOver）求亮纱最小 alpha，
        // 确保最暗区域叠亮纱后对深色书名的真实 WCAG 对比度 ≥ 4.5:1。
        val darkestBg = tone.darkestColor ?: linearLuminanceToSrgbGray(worstBg)
        var lo = 0.14f
        var hi = 1f
        if (wcagContrastRatio(textLum, Color.White.copy(alpha = lo).compositeOver(darkestBg).luminance()) < 4.5f) {
            repeat(18) {
                val mid = (lo + hi) * 0.5f
                val lum = Color.White.copy(alpha = mid).compositeOver(darkestBg).luminance()
                if (wcagContrastRatio(textLum, lum) >= 4.52f) {
                    hi = mid
                } else {
                    lo = mid
                }
            }
            lo = hi
        }
        val alpha = lo.coerceIn(0.14f, 1f)
        veilColor = Color.White.copy(alpha = alpha)
        effectiveWorstLum = veilColor.compositeOver(darkestBg).luminance()
    }
    val halo = if (useLight) Color(0xD90C0E13) else Color(0xD9FFFDF7)
    return ShelfSpineTitleAppearance(
        textColor = textColor,
        haloColor = halo,
        veilColor = veilColor,
        needsStroke = true,
        isLightText = useLight,
        effectiveContrast = wcagContrastRatio(textLum, effectiveWorstLum),
    )
}

internal val spineResultByWash = java.util.WeakHashMap<Bitmap, Color>()
internal val spineToneByWash = java.util.WeakHashMap<Bitmap, SpineToneMetrics>()

/** 书脊烫印用的封面主色：优先复用后台色带计算结果，避免主线程 `getPixels` 阻塞。 */
@Composable
internal fun rememberShelfSpineInk(wash: ImageBitmap?, engineColor: Color): Color {
    val bmp = wash?.asAndroidBitmap()
    return remember(bmp, engineColor) {
        if (bmp == null || bmp.isRecycled) {
            brightenSpineColor(engineColor)
        } else {
            synchronized(spineResultByWash) { spineResultByWash[bmp] } ?: shelfCoverTint(wash)
        }
    }
}

/** 书脊标题区的亮度指标（后台计算随色带一起缓存；无封面时直接由引擎色算出）。 */
@Composable
internal fun rememberShelfSpineTone(wash: ImageBitmap?, engineColor: Color): SpineToneMetrics {
    val bmp = wash?.asAndroidBitmap()
    return remember(bmp, engineColor) {
        if (bmp == null || bmp.isRecycled) {
            shelfSpineToneFromColor(engineColor)
        } else {
            synchronized(spineToneByWash) { spineToneByWash[bmp] } ?: computeSpineWashTone(wash)
        }
    }
}

/** 书脊：封面色调的柔光底、同色封条与菱饰、烫金线和竖排宋体书名。 */
@Composable
internal fun ShelfSpine(
    game: ScanGame,
    shadeOverlay: () -> Modifier,
    fogOverlay: (() -> Modifier)?,
    cover: ImageBitmap?,
    reveal: CoverReveal,
    hideTitleTag: Boolean,
    engineColor: Color,
    dims: ShelfDims,
    modifier: Modifier = Modifier,
) {
    val title = if (hideTitleTag) GameTitleTags.stripAll(game.title) else game.title
    // 书脊不直接切封面（会切到封面上的标题字）：缩成一条极小的柔焦色带再拉伸，只保留封面的配色与上下渐变
    val wash = rememberShelfSpineWash(cover)
    Box(modifier.background(brightenSpineColor(engineColor))) {
        ShelfSpineFaceContent(
            title = title,
            coverHeight = dims.coverHeight,
            wash = wash,
            engineColor = engineColor,
            imageModifier = reveal.image(Modifier.fillMaxSize()),
            lastPlayed = isShelfLastPlayed(game),
            spineWidth = dims.spineDepth,
        )
        // 背光压暗：独立覆盖层，滚动时只改它的透明度
        Box(Modifier.fillMaxSize().then(shadeOverlay()).background(ShelfFaceShade))
        // 空气透视：仅在斜轨倾斜时组合雾效层
        if (fogOverlay != null) {
            Box(Modifier.fillMaxSize().then(fogOverlay()))
        }
    }
}

internal val spineWashCache = BoundedBitmapCache<SpineWashResult>(SPINE_WASH_CACHE_SIZE)

/** 书脊底色用的封面柔焦色带：缓存命中即刻同步返回，未命中于后台一并生成色带、烫印主色与亮度指标。 */
@Composable
internal fun rememberShelfSpineWash(cover: ImageBitmap?): ImageBitmap? {
    val source = cover?.asAndroidBitmap()
    if (cover == null || source == null || source.isRecycled) return null
    val cached = remember(source) { spineWashCache.getIfPresent(source)?.wash }
    if (cached != null) return cached
    val computed by key(source) {
        produceState<ImageBitmap?>(initialValue = null) {
            value = withContext(Dispatchers.Default) {
                spineWashCache.getOrCompute(source) {
                    coverWash(cover, SPINE_WASH_WIDTH, SPINE_WASH_HEIGHT, 1)?.let { wash ->
                        val ink = shelfCoverTint(wash)
                        val tone = computeSpineWashTone(wash)
                        val washBmp = wash.asAndroidBitmap()
                        synchronized(spineResultByWash) {
                            spineResultByWash[washBmp] = ink
                        }
                        synchronized(spineToneByWash) {
                            spineToneByWash[washBmp] = tone
                        }
                        SpineWashResult(wash, ink, tone)
                    }
                }?.wash
            }
        }
    }
    return computed
}

/** 书脊的底：提亮后的封面柔焦色带 / 引擎色 + 轻透上下柔光 + 对比度适配纱 + 顶部封条。 */
@Composable
internal fun BoxScope.ShelfSpineBase(
    wash: ImageBitmap?,
    engineColor: Color,
    imageModifier: Modifier = Modifier.fillMaxSize(),
    adaptiveVeil: Color = Color.Transparent,
    capColor: Color = engineColor,
) {
    val scrimTop = ShelfSpineScrimTop
    val scrimBottom = ShelfSpineScrimBottom
    val brightEngine = remember(engineColor) { brightenSpineColor(engineColor) }
    val hasWash = wash?.takeUnless { it.asAndroidBitmap().isRecycled } != null
    wash?.takeUnless { it.asAndroidBitmap().isRecycled }?.let { bitmap ->
        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = imageModifier,
        )
    }
    Spacer(
        Modifier
            .fillMaxSize()
            .drawWithCache {
                val washLift = Color.White.copy(alpha = SPINE_WASH_LIFT_ALPHA)
                val scrimBrush = Brush.verticalGradient(listOf(scrimTop, scrimBottom))
                val capSize = androidx.compose.ui.geometry.Size(size.width, SPINE_CAP.toPx())
                onDrawBehind {
                    if (hasWash) {
                        drawRect(washLift)
                    } else {
                        drawRect(brightEngine)
                    }
                    drawRect(scrimBrush)
                    if (adaptiveVeil.alpha > 0.002f) {
                        drawRect(adaptiveVeil)
                    }
                    drawRect(if (hasWash) capColor else brightEngine, topLeft = Offset.Zero, size = capSize)
                }
            },
    )
}

/** 缓存四边棱边画刷，避免每次重绘新建 Gradient Shader。 */
internal fun Modifier.shelfBevelOverlay(light: Color, dark: Color): Modifier = drawWithCache {
    val edge = BEVEL_WIDTH.toPx()
    val leftBrush = Brush.horizontalGradient(0f to light, 1f to Color.Transparent, startX = 0f, endX = edge)
    val topBrush = Brush.verticalGradient(0f to light, 1f to Color.Transparent, startY = 0f, endY = edge)
    val rightBrush = Brush.horizontalGradient(0f to Color.Transparent, 1f to dark, startX = size.width - edge, endX = size.width)
    val bottomBrush = Brush.verticalGradient(0f to Color.Transparent, 1f to dark, startY = size.height - edge, endY = size.height)
    onDrawBehind {
        drawRect(leftBrush, size = androidx.compose.ui.geometry.Size(edge, size.height))
        drawRect(topBrush, size = androidx.compose.ui.geometry.Size(size.width, edge))
        drawRect(rightBrush, topLeft = Offset(size.width - edge, 0f), size = androidx.compose.ui.geometry.Size(edge, size.height))
        drawRect(bottomBrush, topLeft = Offset(0f, size.height - edge), size = androidx.compose.ui.geometry.Size(size.width, edge))
    }
}

/** 缓存左右两组倒角高光路径，绘制阶段零分配按 [leftProvider] 切换绘制侧。 */
internal fun Modifier.shelfChamferGlintsOverlay(
    chamfer: Dp,
    leftProvider: () -> Boolean,
    light: Color,
    dim: Color,
): Modifier = drawWithCache {
    val chamferPx = chamfer.toPx()
    if (chamferPx <= 0f) {
        onDrawBehind { }
    } else {
        val line = CHAMFER_GLINT_WIDTH.toPx()
        val facet = CHAMFER_FACET_WIDTH.toPx()
        fun buildCorner(left: Boolean, top: Boolean, width: Float): Path {
            val grow = width * SQRT_2
            val x0 = if (left) 0f else size.width
            val inward = if (left) 1f else -1f
            val y0 = if (top) 0f else size.height
            val down = if (top) 1f else -1f
            return Path().apply {
                moveTo(x0 + inward * chamferPx, y0)
                lineTo(x0 + inward * (chamferPx + grow), y0)
                lineTo(x0, y0 + down * (chamferPx + grow))
                lineTo(x0, y0 + down * chamferPx)
                close()
            }
        }
        val facetLight = light.copy(alpha = light.alpha * CHAMFER_FACET_SHARE)
        val facetDim = dim.copy(alpha = dim.alpha * CHAMFER_FACET_SHARE)
        val leftPaths = arrayOf(
            buildCorner(left = true, top = true, width = facet) to facetLight,
            buildCorner(left = true, top = false, width = facet) to facetDim,
            buildCorner(left = true, top = true, width = line) to light,
            buildCorner(left = true, top = false, width = line) to dim,
        )
        val rightPaths = arrayOf(
            buildCorner(left = false, top = true, width = facet) to facetLight,
            buildCorner(left = false, top = false, width = facet) to facetDim,
            buildCorner(left = false, top = true, width = line) to light,
            buildCorner(left = false, top = false, width = line) to dim,
        )
        onDrawBehind {
            val group = if (leftProvider()) leftPaths else rightPaths
            for ((path, color) in group) {
                drawPath(path, color)
            }
        }
    }
}

/** 盒面棱边（静态录制一次）：左、上缘一线受光，右、下缘一线背光。 */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawShelfBevel(light: Color, dark: Color) {
    val edge = BEVEL_WIDTH.toPx()
    drawRect(
        Brush.horizontalGradient(0f to light, 1f to Color.Transparent, startX = 0f, endX = edge),
        size = androidx.compose.ui.geometry.Size(edge, size.height),
    )
    drawRect(
        Brush.verticalGradient(0f to light, 1f to Color.Transparent, startY = 0f, endY = edge),
        size = androidx.compose.ui.geometry.Size(size.width, edge),
    )
    drawRect(
        Brush.horizontalGradient(0f to Color.Transparent, 1f to dark, startX = size.width - edge, endX = size.width),
        topLeft = androidx.compose.ui.geometry.Offset(size.width - edge, 0f),
        size = androidx.compose.ui.geometry.Size(edge, size.height),
    )
    drawRect(
        Brush.verticalGradient(0f to Color.Transparent, 1f to dark, startY = size.height - edge, endY = size.height),
        topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - edge),
        size = androidx.compose.ui.geometry.Size(size.width, edge),
    )
}

/**
 * 倒角高光（静态录制一次）：沿 [left] 一侧上下两个切角各画一道很细的亮线，像切角的斜面迎着光；
 * 线贴着切边往里画，整条都落在裁切轮廓里。上面两个角用 [light]，下面两个角用更淡的 [dim]。
 * 斜面再铺一层很淡的宽一点的光，亮线不显得是描上去的。
 */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawShelfChamferGlints(
    chamfer: Float,
    left: Boolean,
    light: Color,
    dim: Color,
) {
    if (chamfer <= 0f) return
    val line = CHAMFER_GLINT_WIDTH.toPx()
    val facet = CHAMFER_FACET_WIDTH.toPx()
    fun corner(top: Boolean, width: Float, color: Color) {
        // 切边从横边上的点 a 到竖边上的点 b；往盒子里平移 width（沿 45° 法线，在两条边上各多出 width·√2）
        val grow = width * SQRT_2
        val x0 = if (left) 0f else size.width
        val inward = if (left) 1f else -1f
        val y0 = if (top) 0f else size.height
        val down = if (top) 1f else -1f
        val path = Path().apply {
            moveTo(x0 + inward * chamfer, y0)
            lineTo(x0 + inward * (chamfer + grow), y0)
            lineTo(x0, y0 + down * (chamfer + grow))
            lineTo(x0, y0 + down * chamfer)
            close()
        }
        drawPath(path, color)
    }
    corner(top = true, width = facet, color = light.copy(alpha = light.alpha * CHAMFER_FACET_SHARE))
    corner(top = false, width = facet, color = dim.copy(alpha = dim.alpha * CHAMFER_FACET_SHARE))
    corner(top = true, width = line, color = light)
    corner(top = false, width = line, color = dim)
}

/** 游戏盒倒角的边长：随封面宽度变化，夹在一个看得出切角、又不至于削掉封面的范围里。 */
internal fun shelfChamfer(coverWidth: Dp): Dp = (coverWidth * CHAMFER_RATIO).coerceIn(MIN_CHAMFER, MAX_CHAMFER)

/** 书名主要由西文字符组成（拉丁字母、数字、常见符号）时返回 true：这类书名在书脊上整行侧转排印。 */
internal fun isMostlyLatin(title: String): Boolean {
    val chars = title.filterNot { it.isWhitespace() }
    if (chars.isEmpty()) return false
    val latin = chars.count { it.code < CJK_START }
    return latin >= chars.length * LATIN_SHARE
}

/** 把一行文字顺时针转 90° 竖着放：按「长 = 可用高度、宽 = 行高」测量，绕中心旋转后摆进去。 */
internal fun Modifier.spineSideways(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(
        androidx.compose.ui.unit.Constraints(maxWidth = constraints.maxHeight, maxHeight = constraints.maxWidth),
    )
    layout(placeable.height, placeable.width) {
        placeable.placeWithLayer(
            x = -(placeable.width - placeable.height) / 2,
            y = (placeable.width - placeable.height) / 2,
        ) { rotationZ = 90f }
    }
}

/** 按字数截断书名（按字符数而不是按宽度）：超过 [max] 个字时保留前 max - 1 个字再加「…」。 */
internal fun limitShelfTitle(title: String, max: Int): String {
    val points = title.trim().codePoints().toArray()
    if (points.size <= max) return title.trim()
    return String(points, 0, (max - 1).coerceAtLeast(0)).trimEnd() + "…"
}

/** 书脊竖排文字：空白折叠成一格，超出 [maxChars] 时末格换成竖向省略号。 */
internal fun stackSpineTitle(title: String, maxChars: Int): String {
    val chars = title.trim().replace(Regex("\\s+"), " ").codePoints().toArray()
        .map { String(Character.toChars(it)) }
    val shown = if (chars.size <= maxChars) {
        chars
    } else {
        chars.take((maxChars - 1).coerceAtLeast(0)).dropLastWhile { it.isBlank() } + "⋮"
    }
    return shown.joinToString("\n")
}

/**
 * 封面柔焦色带：缩到 [width]×[height] 像素再做盒式模糊，拉伸后就是一片只保留配色与明暗走向的柔光
 * （书脊底色、书架背景）。只在封面就绪时算一次，滚动途中零开销；API 版本无关，不依赖 RenderEffect。
 */
