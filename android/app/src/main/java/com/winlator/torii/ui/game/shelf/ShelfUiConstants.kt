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

/** 封面宽高比（宽 / 高 = 3 / 4）与宽度上限（容器宽度比例；游戏很少时更大）与下限。 */
internal const val SHELF_COVER_ASPECT_RATIO = 0.75f
internal const val COVER_WIDTH_RATIO = 0.5f
internal const val COVER_WIDTH_RATIO_FEW = 0.5f
internal val MIN_COVER_WIDTH = 96.dp
internal val MIN_INFO_HEIGHT = 150.dp
internal val SINGLE_GAME_SPACER = 16.dp

/**
 * 平板竖屏（舞台宽 ≥ [TALL_STAGE_MIN_WIDTH]、高宽比 ≥ [TALL_STAGE_MIN_ASPECT]）：封面占舞台宽的 [COVER_WIDTH_RATIO_TALL]，
 * 书架（含倒影）最多占舞台高的 [TALL_STAGE_FILL]，多出来的高度按 [TALL_STAGE_RAISE] 的比例垫在搁板下面（抬高底板），其余留在上面。
 */
internal val TALL_STAGE_MIN_WIDTH = 560.dp
internal const val TALL_STAGE_MIN_ASPECT = 1.15f
internal const val COVER_WIDTH_RATIO_TALL = 0.62f
internal const val TALL_STAGE_FILL = 0.88f
internal const val TALL_STAGE_RAISE = 0.5f

/** 占位字号的参照封面宽度：书架上正中那一盒手机竖屏时字号为 bodyMedium × 它与这个宽度之比。 */
internal val PLACEHOLDER_REFERENCE_WIDTH = 150.dp

/**
 * 「游戏很少」的上限（盒子略大）；书不多时自适应转角的搜索范围：最浅 / 标准书脊角度、步长（度），
 * 以及参与搜索的最多本数（再多肯定放不下，直接用书脊排列）。
 */
internal const val FEW_GAMES = 5
internal const val OPEN_TURN_DEGREES = 58.0
internal const val SPINE_TURN_DEGREES = 86.0
internal const val TURN_SEARCH_STEP = 2.0
internal const val FIT_SEARCH_MAX_BOOKS = 16

/** 书脊厚度（封面宽比例）及上下限。 */
internal const val SPINE_RATIO = 0.15f
internal val MIN_SPINE = 22.dp
internal val MAX_SPINE = 36.dp

/** 书脊间缝、停稳时居中盒子两侧的呼吸位。 */
internal val SPINE_GAP = 3.dp
internal val REST_GAP = 12.dp

/** 被选中的那一盒抬起的高度，以及为它（抬起 + 放大 + 外倾）预留的顶部空间。 */
internal val LIFT = 18.dp
internal val LIFT_ROOM = 34.dp

/** 封面越大，抽出放大时冒出去的越多：顶部额外按盒高的这个比例留空间。 */
internal const val LIFT_ROOM_RATIO = 0.1f
internal val STAGE_TOP_ROOM = 8.dp

/** 搁板（倒影区）深度占盒子高度的比例。 */
internal const val FLOOR_RATIO = 0.14f
internal val MIN_STAGE_HEIGHT = LIFT_ROOM + STAGE_TOP_ROOM + SHELF_BELOW_BOARD.dp +
    MIN_COVER_WIDTH * ((1f / SHELF_COVER_ASPECT_RATIO) * (1f + FLOOR_RATIO + LIFT_ROOM_RATIO))

/** 居中盒子脚下与身后那团光（封面主色）的透明度。 */
internal const val LEDGE_GLOW_ALPHA = 0.42f

/** 整排平移时额外组合的本数上限、两端书立外侧的边距。 */
internal const val MAX_BEYOND_BOOKS = 24
internal val ROW_END_MARGIN = 12.dp

/** 书脊：顶部封条高度、书脊最多排几个字（中日文竖排 / 西文侧转）、字体动态缩放上下限与提亮参数。 */
internal val SPINE_CAP = 3.dp

/** 书脊上最多排几个字：中日文逐字竖排时、西文整行侧转时。 */
internal const val SPINE_MAX_CHARS = 10
internal const val SPINE_MAX_LATIN_CHARS = 16

/** 拖动进度时气泡里书名最多几个字。 */
internal const val BUBBLE_MAX_CHARS = 12

/** 书架下方卡片里书名最多几个字：ADV 对话框的标题行、「我的书架」卡里的「继续」。 */
internal const val ADV_MAX_CHARS = 18
internal const val SUMMARY_MAX_CHARS = 12

/** CJK 字符区的起点（之前的都算西文）；西文字符占到这个比例的书名整行侧转。 */
internal const val CJK_START = 0x2E80
internal const val LATIN_SHARE = 0.7f
/** 书脊文字的基准：原来手机书架书脊（约 32dp 宽）上的字号 11、行高 13、书名起点 12、顶上封条 3（dp）。 */
internal const val SPINE_TEXT_REF_WIDTH_DP = 32f
internal const val SPINE_TEXT_BASE_FONT_DP = 11f
internal const val SPINE_TEXT_BASE_LINE_DP = 13f
internal const val SPINE_TEXT_BASE_TOP_DP = 12f
internal const val SPINE_TEXT_BASE_CAP_DP = 3f
/** 缩放下限 / 上限：再窄的书脊字也不小于原字号的 0.85 倍，再宽的书脊（平板、藏书阁）最多放大到 1.9 倍。 */
internal const val SPINE_TEXT_MIN_SCALE = 0.85f
internal const val SPINE_TEXT_MAX_SCALE = 1.9f
internal const val SPINE_BASE_LIGHTEN = 0.22f
internal const val SPINE_WASH_LIFT_ALPHA = 0.18f
internal const val SPINE_FOOT_RATIO = 0.12f
internal const val SPINE_FOIL_LIGHTEN = 0.62f
internal const val SPINE_FOIL_DARKEN = 0.45f
internal val SPINE_TAG_WIDTH = 4.dp
internal val SPINE_TAG_LENGTH = 11.dp
internal const val SPINE_WASH_WIDTH = 4
internal const val SPINE_WASH_HEIGHT = 32

/** 背景色晕的采样尺寸（像素）。 */
internal const val BACKDROP_WASH_WIDTH = 18
internal const val BACKDROP_WASH_HEIGHT = 24

/** 封面主色：每个像素的基础权重（再加上饱和度² × 亮度）、饱和度放大倍数与上限、亮度范围。 */
internal const val TINT_BASE_WEIGHT = 0.05f
internal const val TINT_SATURATION_BOOST = 1.3f
internal const val TINT_MAX_SATURATION = 0.85f
internal const val TINT_MIN_VALUE = 0.6f
internal const val TINT_MAX_VALUE = 0.95f

/** 玻璃光学：上缘高光向下铺到多高、底部压深从多高开始（占卡片高度的比例）。 */
internal const val GLASS_SHEEN_REACH = 0.45f
internal const val GLASS_BASE_REACH = 0.3f

/** 书签丝带尺寸。 */
internal const val RIBBON_WIDTH_RATIO = 0.05f
internal val RIBBON_MIN_WIDTH = 6.dp
internal val RIBBON_MAX_WIDTH = 9.dp
internal const val RIBBON_LENGTH_RATIO = 2.7f
internal const val RIBBON_DEEPEN = 0.3f
internal const val RIBBON_ALPHA = 0.94f

/** 对话框：最大宽度（平板 / 横屏不拉满）、名牌压在对话框上沿的高度。 */
internal val ADV_MAX_WIDTH = 560.dp

/** 显示「我的书架」卡所需的最小宽度，以及卡片宽度。 */
internal val WIDE_INFO_MIN_WIDTH = 760.dp
internal val SUMMARY_WIDTH = 240.dp
internal val SHELF_INFO_GAP = 16.dp
internal val NAME_TAG_OVERLAP = 13.dp

/** 进度轨道：区域高度、两端最小留白、游戏少时每本的最大间距；旋钮尺寸、两侧断口、触摸半径、按住放大；气泡间距。 */
internal val RULER_HEIGHT = 38.dp
internal val SCRUBBER_TOP_SPACE = 10.dp
internal val SCRUBBER_BOTTOM_SPACE = 6.dp
internal val RULER_INSET = 34.dp
internal val RULER_MAX_SPACING = 48.dp
internal val KNOB_SIZE = 26.dp
internal val KNOB_GAP = 5.dp
internal val KNOB_RING = 3.dp
internal val KNOB_TOUCH_RADIUS = 26.dp
internal const val KNOB_LIFT_SCALE = 0.22f
internal const val KNOB_BOUNCE_RATIO = 0.8f

/** 书多于这么多本时，拖动气泡提示可以上滑放慢。 */
internal const val FINE_SCRUB_HINT_BOOKS = 30

/** 封面上的启动：离封面底边的距离、跟手位移上限（收在底边距内避免撞边）、▶ 圆片的直径；封面窄于这个宽度时只留 ▶。 */
internal val PLAY_BADGE_INSET = 12.dp
internal val PLAY_BADGE_FOLLOW = 4.dp
internal val PLAY_BALL_SIZE = 38.dp

/** ▶ 的高度（占圆片直径的比例）与圆角描边粗细（同上）。 */
internal const val PLAY_GLYPH_RATIO = 0.4f
internal const val PLAY_BALL_GLYPH_RATIO = 0.36f
internal const val PLAY_GLYPH_ROUND = 0.09f

/** 盒面棱边的宽度。 */
internal val BEVEL_WIDTH = 3.dp

/** 封面倒角：边长占封面宽的比例与上下限。倒角高光：亮线宽、斜面那层淡光的宽度与浓度（相对亮线）。 */
internal const val CHAMFER_RATIO = 0.04f
internal val MIN_CHAMFER = 4.dp
internal val MAX_CHAMFER = 8.dp
internal val CHAMFER_GLINT_WIDTH = 0.9.dp
internal val CHAMFER_FACET_WIDTH = 2.6.dp
internal const val CHAMFER_FACET_SHARE = 0.28f
internal const val SQRT_2 = 1.4142135f
internal val BUBBLE_GAP = 8.dp
