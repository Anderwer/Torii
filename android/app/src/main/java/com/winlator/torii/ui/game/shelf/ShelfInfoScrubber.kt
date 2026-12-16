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
internal fun ShelfInfoRow(
    pagerState: PagerState,
    knobSeek: ShelfKnobSeek,
    scrubbing: State<Boolean>,
    games: List<ScanGame>,
    hideTitleTag: Boolean,
    onContinue: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val wide = maxWidth >= WIDE_INFO_MIN_WIDTH
        val reveal = rememberShelfSummaryReveal(wide)
        val showSummary by remember(reveal) { derivedStateOf(structuralEqualityPolicy()) { reveal.value > 0.001f } }
        ShelfInfoLayout(reveal = { reveal.value }) {
            if (showSummary) {
                ShelfSummaryCard(
                    games = games,
                    hideTitleTag = hideTitleTag,
                    onContinue = onContinue,
                    modifier = Modifier.layoutId(ShelfInfoSlot.Summary),
                )
            }
            val index = rememberShelfInfoPage(pagerState, knobSeek, scrubbing)
            ShelfAdvWindow(
                game = games.getOrNull(index),
                index = index,
                count = games.size,
                hideTitleTag = hideTitleTag,
                modifier = Modifier.layoutId(ShelfInfoSlot.Adv),
            )
        }
    }
}

internal enum class ShelfInfoSlot { Summary, Adv }

/**
 * 信息行的排布：「我的书架」卡与 ADV 对话框并排，**两张卡的上沿与下沿都对齐**（名牌压在对话框上沿之外，不算卡高）。
 * 左边卡的高度跟着对话框走（对话框里的字行数不同时，两张卡一起变高变矮），内容自己放不下时才比对话框高。
 * Row 做不到：它先量左边再量右边，左边没法按右边的高度定尺寸。
 */
@Composable
internal fun ShelfInfoLayout(reveal: () -> Float, content: @Composable () -> Unit) {
    Layout(content = content) { measurables, constraints ->
        val gap = SHELF_INFO_GAP.roundToPx()
        val overlap = NAME_TAG_OVERLAP.roundToPx()
        val summary = measurables.firstOrNull { it.layoutId == ShelfInfoSlot.Summary }
        val adv = measurables.firstOrNull { it.layoutId == ShelfInfoSlot.Adv }
        // 卡片按出现进度让出宽度（0..1）：宽度连续变化，对话框随之连续让出 / 收回
        val f = if (summary != null) reveal().coerceIn(0f, 1f) else 0f
        val summaryWidth = if (summary != null) SUMMARY_WIDTH.roundToPx().coerceAtMost(constraints.maxWidth) else 0
        val used = if (summary != null) ((summaryWidth + gap) * f).roundToInt() else 0
        val advWidth = (constraints.maxWidth - used).coerceIn(0, ADV_MAX_WIDTH.roundToPx())
        val advPlaceable = adv?.measure(Constraints(advWidth, advWidth, 0, constraints.maxHeight))
        val advHeight = advPlaceable?.height ?: 0
        // 卡片本体 = 对话框去掉上面的名牌悬出的那一截
        val body = (advHeight - overlap).coerceAtLeast(0)
        val summaryHeight = summary?.let { maxOf(body, it.minIntrinsicHeight(summaryWidth)).coerceAtMost(constraints.maxHeight) } ?: 0
        val summaryPlaceable = summary?.measure(Constraints.fixed(summaryWidth, summaryHeight))
        val height = maxOf(advHeight, summaryHeight + overlap).coerceAtMost(constraints.maxHeight)
        val width = used + (advPlaceable?.width ?: 0)
        layout(width, height) {
            // 卡片整张（内容排版不变）从左侧滑进来并淡入，不被挤窄
            summaryPlaceable?.placeWithLayer(0, height - summaryHeight) {
                alpha = f
                translationX = -(1f - f) * (summaryWidth + gap)
            }
            advPlaceable?.place(used, height - advHeight)
        }
    }
}

/**
 * 玻璃外观风格（复古玻璃 / 白雾玻璃）下给书架上的卡片、气泡与启动胶囊加一层玻璃光学：上缘一抹高光、
 * 顶边一线镜面反光（两端随圆角淡出）、底部压一点深，读起来是一块有厚度的玻璃；默认外观（浅色 / 深色）原样返回，
 * 仍是平的卡片——两类外观的材质分得出来。挂在背景之后、内边距之前。
 */
internal fun Modifier.shelfGlassFinish(
    shape: androidx.compose.ui.graphics.Shape = AppComponentShape,
    corner: Dp = AppComponentCornerRadius,
    sheen: Color = ShelfGlassSheen,
    specular: Color = ShelfGlassSpecular,
    base: Color = ShelfGlassBase,
): Modifier {
    if (!AppThemeColors.isGlass && !AppThemeColors.isMilkGlass) return this
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val body = Brush.verticalGradient(
            0f to sheen,
            GLASS_SHEEN_REACH to Color.Transparent,
            1f - GLASS_BASE_REACH to Color.Transparent,
            1f to base,
        )
        val inset = minOf(corner.toPx(), size.height / 2f, size.width / 2f)
        val line = 1.dp.toPx()
        val edge = Brush.horizontalGradient(
            0f to Color.Transparent,
            0.25f to specular,
            0.75f to specular,
            1f to Color.Transparent,
            startX = inset,
            endX = size.width - inset,
        )
        onDrawWithContent {
            drawOutline(outline, body)
            drawContent()
            if (size.width - 2f * inset > line) {
                drawLine(edge, Offset(inset, line), Offset(size.width - inset, line), strokeWidth = line)
            }
        }
    }
}

/**
 * ADV 对话框：左上角名牌写引擎名，正文是游戏名（模糊替换）与序号（滚动数字），下面一句打字机短句，
 * 最下面是档案卡式的三格数据。
 */
@Composable
internal fun ShelfAdvWindow(
    game: ScanGame?,
    index: Int,
    count: Int,
    hideTitleTag: Boolean,
    modifier: Modifier = Modifier,
) {
    if (game == null) return
    // 对话框里的书名最多 [ADV_MAX_CHARS] 个字（比书脊、气泡宽松得多），超出用「…」收尾；再按宽度省略兜底，不压到右边的序号
    val title = limitShelfTitle(if (hideTitleTag) GameTitleTags.stripAll(game.title) else game.title, ADV_MAX_CHARS)
    val position = stringResource(R.string.game_shelf_position, index + 1, count)
    val accent = MaterialTheme.colorScheme.primary
    val context = LocalContext.current.applicationContext
    val statsFlow = remember(context, game.uri) { GamePlaytimeRepository.observe(context, game.uri) }
    val stats: GamePlaytimeStats? by statsFlow.collectAsStateWithLifecycle(initialValue = null)
    Box(modifier) {
        Column(
            modifier = Modifier
                .padding(top = NAME_TAG_OVERLAP)
                .fillMaxWidth()
                .background(ShelfCardSurface, AppComponentShape)
                .glassBorder()
                .shelfGlassFinish()
                .padding(start = 18.dp, end = 16.dp, top = 20.dp, bottom = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BlurCrossfade(
                    title,
                    modifier = Modifier.weight(1f),
                    swapInMillis = SHELF_INFO_SWAP_IN_MILLIS,
                    swapOutMillis = SHELF_INFO_SWAP_OUT_MILLIS,
                ) { text ->
                    Text(
                        text,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = TextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(start = 10.dp)
                        .clearAndSetSemantics { contentDescription = position },
                ) {
                    RollingNumberText(
                        text = String.format(Locale.ROOT, "%02d", index + 1),
                        color = accent,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    )
                    Text(
                        text = String.format(Locale.ROOT, " / %02d", count),
                        color = SecondaryTextColor,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            ShelfLine(game, stats, Modifier.padding(top = 6.dp).fillMaxWidth())
            ShelfStatsStrip(game, stats, Modifier.padding(top = 10.dp))
        }
        // 名牌：像 ADV 里说话人的名字框，压在对话框左上沿
        BlurCrossfade(
            game.engine.displayName,
            modifier = Modifier.padding(start = 14.dp),
            blur = 0.dp,
        ) { engineName ->
            Text(
                engineName,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = ShelfSpineText,
                maxLines = 1,
                modifier = Modifier
                    .background(accent, AppComponentShape)
                    .padding(horizontal = 12.dp, vertical = 3.dp),
            )
        }
    }
}

/** 对话框台词：玩过 → 一起度过的时长；打开过但没记到时长 → 一句续上故事的短句；没玩过 → 一句初见的招呼（短短一行，不带说明与角标）。逐字打出。 */
@Composable
internal fun ShelfLine(game: ScanGame, stats: GamePlaytimeStats?, modifier: Modifier = Modifier) {
    val totalMillis = stats?.totalMillis?.takeIf { GamePlaytimeRepository.supports(game.engine) && it > 0L }
    val line = when {
        totalMillis != null -> stringResource(R.string.game_shelf_playtime, formatShelfDuration(totalMillis))
        game.openTime > 0L -> stringResource(R.string.game_shelf_continue)
        else -> stringResource(R.string.game_shelf_unplayed)
    }
    BlurCrossfade(
        line,
        modifier = modifier.clearAndSetSemantics { contentDescription = line },
        swapInMillis = SHELF_INFO_SWAP_IN_MILLIS,
        swapOutMillis = SHELF_INFO_SWAP_OUT_MILLIS,
    ) { text ->
        val shown = rememberTypewriterLength(text)
        Text(
            text = text.take(shown),
            style = MaterialTheme.typography.bodyMedium,
            color = SecondaryTextColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 「我的书架」卡（仅宽屏）：收藏几部、翻开过几部（滚动数字），以及「继续：最近玩的那一本」——
 * 点一下书架就转到那一盒；一部都没翻开过时换成一句邀请。
 */
@Composable
internal fun ShelfSummaryCard(
    games: List<ScanGame>,
    hideTitleTag: Boolean,
    onContinue: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val opened = remember(games) { games.count { it.openTime > 0L } }
    val latest = remember(games) {
        games.indices.filter { games[it].openTime > 0L }.maxByOrNull { games[it].openTime }
    }
    Column(
        modifier = modifier
            .background(ShelfCardSurface, AppComponentShape)
            .glassBorder()
            .shelfGlassFinish()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        // 卡高由 ShelfInfoLayout 定成与 ADV 对话框一样高：多出来的空隙匀给三块内容之间，不堆在最底下
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "✦",
                style = MaterialTheme.typography.bodyMedium,
                color = accent,
                modifier = Modifier.clearAndSetSemantics { },
            )
            Text(
                stringResource(R.string.game_shelf_summary_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = TextColor,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
        Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            ShelfSummaryNumber(games.size, stringResource(R.string.game_shelf_summary_count))
            ShelfSummaryNumber(opened, stringResource(R.string.game_shelf_summary_opened))
        }
        if (latest != null) {
            val latestTitle = limitShelfTitle(games[latest].title.let { if (hideTitleTag) GameTitleTags.stripAll(it) else it }, SUMMARY_MAX_CHARS)
            Text(
                stringResource(R.string.game_shelf_summary_continue, latestTitle),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(top = 10.dp)
                    .fillMaxWidth()
                    .pressSquish()
                    .background(accent.copy(alpha = 0.12f), AppComponentShape)
                    .clickable(interactionSource = null, indication = null) { onContinue(latest) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        } else {
            Text(
                stringResource(R.string.game_shelf_summary_fresh),
                style = MaterialTheme.typography.bodyMedium,
                color = SecondaryTextColor,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

@Composable
internal fun ShelfSummaryNumber(value: Int, label: String) {
    Column(Modifier.semantics(mergeDescendants = true) { }) {
        RollingNumberText(
            text = value.toString(),
            color = TextColor,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        )
        Text(label, style = MaterialTheme.typography.bodyMedium, color = SecondaryTextColor)
    }
}

internal suspend fun AwaitPointerEventScope.awaitShelfTrackTapOrDrag(down: PointerInputChange): PointerInputChange? {
    val slop = viewConfiguration.touchSlop
    var withinTapSlop = true
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.singleOrNull() ?: return null
        if (change.id != down.id || change.isConsumed) return null
        if (change.isOutOfBounds(size, extendedTouchPadding)) return null
        val travel = change.position - down.position
        withinTapSlop = withinTapSlop && travel.getDistance() < slop
        if (change.changedToUp()) {
            if (!withinTapSlop || change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) {
                return null
            }
            change.consume()
            return change
        }
        if (abs(travel.x) >= slop) {
            change.consume()
            return change
        }
        val finalChange = awaitPointerEvent(PointerEventPass.Final).changes.singleOrNull() ?: return null
        if (finalChange.isConsumed) return null
    }
}

/**
 * 进度轨道（似有似无）：一根两端渐隐的发丝线，翻过的那段略深，每本一颗小点（多了改成竖直短刻度）；
 * 书架静止时淡到几乎看不出，一滑动、一拖动就浮现。轨道上的旋钮是当前那一盒的封面小头像。按住旋钮直接拖（旋钮 Q 弹放大、上方气泡显示正在经过的游戏，书架实时跟手转动，
 * 每越过一本轻点一下），松手吸附到最近的一盒；点轨道其它位置：震一下，旋钮飞到手指下、书架翻到那一盒；在别处横向拖动同样能定位。
 * 游戏少时轨道按本数收短、居中。
 */
@Composable
internal fun ShelfScrubber(
    pagerState: PagerState,
    knobSeek: ShelfKnobSeek,
    scrubbingState: androidx.compose.runtime.MutableState<Boolean>,
    games: List<ScanGame>,
    hideTitleTag: Boolean,
    isInteractive: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val count = games.size
    val scope = rememberCoroutineScope()
    var scrubbing by scrubbingState
    var scrubSpeed by remember { mutableFloatStateOf(1f) }
    val knobLift = rememberTrackKnobLift(scrubbing)
    val scrubberMotion = rememberShelfScrubberMotion()
    val glide = rememberShelfGlide(pagerState)
    val interactive = isInteractive()
    val canSeek by rememberUpdatedState(isInteractive)
    LaunchedEffect(pagerState, knobSeek, scrubberMotion, count) {
        scrubberMotion.animateRail(pagerState, knobSeek, count)
    }
    val scrubChannel = remember(pagerState) { Channel<Float>(Channel.CONFLATED) }
    LaunchedEffect(pagerState, scrubChannel) {
        for (targetPos in scrubChannel) {
            if (!canSeek()) continue
            val nearest = targetPos.roundToInt()
            val fraction = targetPos - nearest
            coroutineScope {
                val scroll = async { pagerState.scrollToPage(nearest, fraction) }
                try {
                    scroll.await()
                } catch (_: CancellationException) {
                    // Pager 的互斥滚动可抢占这次寻址；真正取消消费协程时仍向外传播。
                    currentCoroutineContext().ensureActive()
                }
            }
        }
    }
    val localDensity = LocalDensity.current
    val bubbleActive by rememberShelfScrubberBubbleActive(scrubbing)
    // 似有似无：书架静止时轨道很淡，一滑动、一拖动就浮现；中性墨色，不用主题色
    val presence = rememberTrackPresence(scrubbing || pagerState.isScrollInProgress)
    val ink = ShelfTrackInk
    val description = stringResource(R.string.game_shelf_scrubber_description)
    fun maxOverpull(inset: Float, density: Density): Float = with(density) {
        minOf(SCRUBBER_MAX_RUBBER_DP.dp.toPx(), (inset - KNOB_SIZE.toPx() * 0.78f).coerceAtLeast(0f))
    }
    Box(modifier.height(RULER_HEIGHT)) {
        Spacer(
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = description }
                .pointerInput(count, glide, interactive) {
                    if (!interactive) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        if (!canSeek()) return@awaitEachGesture
                        val width = size.width.toFloat()
                        val inset = rulerInset(width, count, this)
                        val overpullLimit = maxOverpull(inset, this)
                        val knobX = shelfRulerVisualX(
                            position = knobSeek.position(pagerState.pagePosition()),
                            count = count,
                            width = width,
                            inset = inset,
                            rubberPx = scrubberMotion.rubberPx,
                            maxOverpullPx = overpullLimit,
                        )
                        val booksPerPx = (count - 1) / (width - 2f * inset).coerceAtLeast(1f)
                        var last = pagerState.pagePosition().roundToInt()
                        var target = pagerState.pagePosition()
                        fun seekTo(rawPosition: Float, dtSeconds: Float) {
                            val lastIndex = (count - 1).toFloat().coerceAtLeast(0f)
                            val previous = target
                            target = rawPosition.coerceIn(0f, lastIndex)
                            scrubberMotion.onRailDrag(target - previous, count, dtSeconds)
                            val overPx = (rawPosition - target) / booksPerPx.coerceAtLeast(1e-6f)
                            scrubberMotion.onEdgeOverpull(overPx, overpullLimit)
                            val nearest = target.roundToInt()
                            scrubChannel.trySend(target)
                            if (nearest != last) {
                                last = nearest
                                MotionHaptics.perform(MotionHaptics.Kind.Tick)
                            }
                        }
                        // 相对拖动：从抓住的位置起算；手指往上移就放慢（换档时重新起算，不跳）
                        var anchorX: Float
                        var anchorPosition: Float
                        var lastX: Float
                        var lastTimeMs: Long
                        var speed = 1f
                        val pointer = if (abs(down.position.x - knobX) <= KNOB_TOUCH_RADIUS.toPx()) {
                            // 按在旋钮上：立刻抓住，旋钮不跳到手指下
                            down.consume()
                            knobSeek.cancel()
                            scrubberMotion.onDragStart()
                            anchorX = down.position.x
                            anchorPosition = target
                            lastX = down.position.x
                            lastTimeMs = down.uptimeMillis
                            scrubbing = true
                            down.id
                        } else {
                            val drag = awaitShelfTrackTapOrDrag(down) ?: return@awaitEachGesture
                            if (!canSeek()) return@awaitEachGesture
                            if (!drag.pressed) {
                                // 轻点轨道：只在这一下震一次，旋钮随书架连续滑到目标
                                val tapped = shelfRulerPosition(down.position.x, count, width, inset).roundToInt()
                                scrubberMotion.onTapSeek()
                                MotionHaptics.perform(MotionHaptics.Kind.Tick)
                                scope.launch { if (canSeek()) knobSeek.seek(pagerState, glide, tapped) }
                                return@awaitEachGesture
                            }
                            knobSeek.cancel()
                            scrubberMotion.onDragStart()
                            scrubbing = true
                            seekTo(
                                shelfRulerPosition(drag.position.x, count, width, inset),
                                (drag.uptimeMillis - down.uptimeMillis) / 1000f,
                            )
                            anchorX = drag.position.x
                            anchorPosition = target
                            lastX = drag.position.x
                            lastTimeMs = drag.uptimeMillis
                            drag.id
                        }
                        try {
                            drag(pointer) dragMotion@{ change ->
                                if (!canSeek()) return@dragMotion
                                val dt = (change.uptimeMillis - lastTimeMs) / 1000f
                                val dx = change.position.x - lastX
                                lastX = change.position.x
                                lastTimeMs = change.uptimeMillis
                                val nextSpeed = shelfScrubSpeed(down.position.y - change.position.y, density)
                                if (nextSpeed != speed) {
                                    speed = nextSpeed
                                    scrubSpeed = nextSpeed
                                    anchorX = change.position.x
                                    anchorPosition = target
                                }
                                seekTo(anchorPosition + (change.position.x - anchorX) * booksPerPx * speed, dt)
                                scrubberMotion.onDragMotion(dx, dt, density)
                                change.consume()
                            }
                        } finally {
                            scrubbing = false
                            scrubSpeed = 1f
                            scrubberMotion.onDragEnd()
                        }
                        if (canSeek()) {
                            scope.launch { if (canSeek()) pagerState.settleScrub(last) }
                        }
                    }
                }
                .shelfTrack(
                    count = count,
                    insetProvider = { w -> rulerInset(w, count, localDensity) },
                    ink = ink,
                    presenceProvider = { presence.value },
                    positionProvider = { knobSeek.position(pagerState.pagePosition()) },
                    knobGapProvider = {
                        val scale = shelfKnobScale(knobLift.value, KNOB_LIFT_SCALE)
                        with(localDensity) { (KNOB_SIZE.toPx() / 2f * scale + KNOB_GAP.toPx()).coerceAtLeast(0f) }
                    },
                    knobXProvider = { position, width, inset ->
                        shelfRulerVisualX(
                            position = position,
                            count = count,
                            width = width,
                            inset = inset,
                            rubberPx = scrubberMotion.rubberPx,
                            maxOverpullPx = maxOverpull(inset, localDensity),
                        )
                    },
                    lineScaleProvider = { 1f + 0.35f * knobLift.value.coerceAtLeast(0f) },
                    agitationProvider = { scrubberMotion.railBounce },
                ),
        )
        // 旋钮：跟着翻页位置连续移动（布局阶段读位置，滑动中不重组）
        ShelfTrackKnob(
            pagerState = pagerState,
            games = games,
            lift = knobLift,
            scrubberMotion = scrubberMotion,
            presence = presence,
            modifier = Modifier.layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                val width = constraints.maxWidth.toFloat()
                val inset = rulerInset(width, count, this)
                layout(constraints.maxWidth, constraints.maxHeight) {
                    val center = shelfRulerVisualX(
                        position = knobSeek.position(pagerState.pagePosition()),
                        count = count,
                        width = width,
                        inset = inset,
                        rubberPx = scrubberMotion.rubberPx,
                        maxOverpullPx = maxOverpull(inset, localDensity),
                    )
                    placeable.place(
                        (center - placeable.width / 2f).roundToInt(),
                        ((constraints.maxHeight - placeable.height) / 2f).roundToInt(),
                    )
                }
            },
        )
        // 拖动时的气泡：平时完全静止时不订阅书架偏移，拖动期间才挂载渲染
        if (bubbleActive) {
            Box(
                Modifier.layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                    val width = constraints.maxWidth.toFloat()
                    val inset = rulerInset(width, count, this)
                    layout(constraints.maxWidth, 0) {
                        val center = shelfRulerVisualX(
                            position = knobSeek.position(pagerState.pagePosition()),
                            count = count,
                            width = width,
                            inset = inset,
                            rubberPx = scrubberMotion.rubberPx,
                            maxOverpullPx = maxOverpull(inset, localDensity),
                        )
                        val x = (center - placeable.width / 2f)
                            .coerceIn(0f, (constraints.maxWidth - placeable.width).coerceAtLeast(0).toFloat())
                        placeable.place(x.roundToInt(), -placeable.height - BUBBLE_GAP.roundToPx())
                    }
                },
            ) {
                BlurVisibility(scrubbing) {
                    ShelfScrubBubble(
                        pagerState = pagerState,
                        games = games,
                        hideTitleTag = hideTitleTag,
                        speed = scrubSpeed,
                        modifier = Modifier.graphicsLayer {
                            transformOrigin = TransformOrigin(0.5f, 1f)
                            rotationZ = scrubberMotion.bubbleTiltDegrees
                        },
                    )
                }
            }
        }
    }
}

/**
 * 进度轨道的旋钮：当前那一盒的封面小头像，套一圈半透明玻璃环；书架静止时略淡，按住 / 拖动 / 点按时带有
 * 随轨道上下浮动，按住时等比例放大并亮起中性柔光。翻到另一盒时头像淡入替换（不加模糊：拖动时每越过一本都会换一次）。
 */
@Composable
internal fun ShelfTrackKnob(
    pagerState: PagerState,
    games: List<ScanGame>,
    lift: State<Float>,
    scrubberMotion: ShelfScrubberMotion,
    presence: State<Float>,
    modifier: Modifier = Modifier,
) {
    val game = games.getOrNull(pagerState.currentPage) ?: return
    val glow = ShelfKnobGlow
    val ring = ShelfKnobGlass
    val outline = ShelfTrackOutline
    Box(
        modifier
            .size(KNOB_SIZE)
            // 中性柔光只在按住时亮起：渐变着色器在 drawWithCache 中按最大缩放缓存一次，每帧仅随按住缩放绘制
            .drawWithCache {
                val baseRadius = size.minDimension
                val maxRadius = baseRadius * 1.5f
                val centerOffset = Offset(size.width / 2f, size.height / 2f)
                val haloBrush = Brush.radialGradient(
                    0f to glow,
                    1f to glow.copy(alpha = 0f),
                    center = centerOffset,
                    radius = maxRadius,
                )
                onDrawBehind {
                    val pressed = lift.value.coerceAtLeast(0f)
                    if (pressed > 0.01f) {
                        val scale = shelfKnobScale(lift.value, KNOB_LIFT_SCALE)
                        val drawAlpha = (0.6f * pressed * trackKnobAlpha(presence.value)).coerceIn(0f, 1f)
                        val r = baseRadius * scale
                        val s = r / maxRadius
                        withTransform({
                            scale(s, s, pivot = center)
                        }) {
                            drawCircle(haloBrush, radius = maxRadius, center = center, alpha = drawAlpha)
                        }
                    }
                }
            }
            .graphicsLayer {
                val scale = shelfKnobScale(lift.value, KNOB_LIFT_SCALE)
                scaleX = scale
                scaleY = scale
                // 随轨道一起弹：上下浮一点，线头始终接在旋钮上（只平移，旋钮始终是正圆）
                translationY = -scrubberMotion.railBounce * KNOB_BOUNCE_RATIO.dp.toPx()
                alpha = trackKnobAlpha(presence.value)
            }
            // 玻璃环：半透明白面 + 一圈发丝轮廓，透出底下的画面
            .background(ring, CircleShape)
            .glassEdgeStroke(CircleShape, width = 1.dp, color = outline)
            .padding(KNOB_RING)
            .clip(CircleShape)
            .background(game.engine.coverColor())
            .clearAndSetSemantics { },
    ) {
        BlurCrossfade(game, modifier = Modifier.fillMaxSize(), blur = 0.dp, contentKey = { it.uri }) { shown ->
            val cover by rememberCoverBitmap(shown.coverUri)
            cover?.let { bitmap ->
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/** 进度轨道两端留白：游戏少时按每本最多 [RULER_MAX_SPACING] 收短轨道并居中。 */
internal fun rulerInset(width: Float, count: Int, density: Density): Float = with(density) {
    val minInset = RULER_INSET.toPx()
    if (count <= 1) return minInset
    val natural = (count - 1) * RULER_MAX_SPACING.toPx()
    maxOf(minInset, (width - natural) / 2f)
}

/**
 * 拖动气泡：正在经过的游戏名（不带序号，序号在下方对话框里）；放慢时显示当前速度，书很多时提示可以上滑放慢。
 */
@Composable
internal fun ShelfScrubBubble(
    pagerState: PagerState,
    games: List<ScanGame>,
    hideTitleTag: Boolean,
    speed: Float,
    modifier: Modifier = Modifier,
) {
    val game = games.getOrNull(pagerState.currentPage) ?: return
    // 气泡里的书名最多 [BUBBLE_MAX_CHARS] 个字：拖动时一眼认出是哪一本就够了，全名在对话框里
    val title = limitShelfTitle(if (hideTitleTag) GameTitleTags.stripAll(game.title) else game.title, BUBBLE_MAX_CHARS)
    val hint = when {
        speed < 1f -> stringResource(R.string.game_shelf_scrub_speed, shelfSpeedLabel(speed))
        games.size > FINE_SCRUB_HINT_BOOKS -> stringResource(R.string.game_shelf_scrub_slow)
        else -> null
    }
    Column(
        modifier = modifier
            .background(NavWhite, AppComponentShape)
            .glassEdgeStroke(AppComponentShape, width = 1.dp, color = ShelfTrackOutline)
            .shelfGlassFinish()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
    Text(
        title,
        style = MaterialTheme.typography.bodyMedium,
        color = TextColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = 200.dp),
    )
    if (hint != null) {
        BlurCrossfade(hint, modifier = Modifier.padding(top = 2.dp)) { text ->
            Text(text, style = MaterialTheme.typography.bodyMedium, color = SecondaryTextColor, maxLines = 1)
        }
    }
    }
}

/** 精细拖动速度的显示：½、¼、1/10。 */
internal fun shelfSpeedLabel(speed: Float): String = when {
    speed >= 0.5f -> "1/2"
    speed >= 0.25f -> "1/4"
    else -> "1/10"
}
