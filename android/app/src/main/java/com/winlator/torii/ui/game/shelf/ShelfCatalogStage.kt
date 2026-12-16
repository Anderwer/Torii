package com.winlator.torii.ui.game.shelf

import com.winlator.torii.ui.game.*
import com.winlator.torii.ui.common.motion.lerpF
import com.winlator.torii.ui.common.motion.smoothStep01
import android.animation.ValueAnimator
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.layout.layout
import androidx.compose.runtime.key
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.winlator.torii.core.engine.EngineType
import com.winlator.torii.core.game.model.GameLibraryConditions
import com.winlator.torii.core.game.model.ScanGame
import com.winlator.torii.ui.common.motion.MotionHaptics
import com.winlator.torii.ui.common.motion.MotionIntent
import com.winlator.torii.ui.common.motion.MotionMode
import com.winlator.torii.ui.common.motion.MotionSprings
import com.winlator.torii.ui.common.motion.MotionTokens
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** 藏书阁单本书盒从单排书架测得的未沉降完整几何信息。 */
internal class ShelfCatalogBookOrigin(
    val uri: String,
    val pageIndex: Int,
    val frontRect: Rect,
    val spineRect: Rect,
    val spineThicknessPx: Float,
    val boxHeightPx: Float,
    val coverWidthPx: Float,
    val yawDegrees: Float,
    val tiltDegrees: Float,
    val tint: Color,
    val isHero: Boolean,
    val leanDegrees: Float = 0f,
    val frontShade: Float = 0f,
    val spineShade: Float = 0f,
    val heroFactor: Float = if (isHero) 1f else 0f,
    val shelfPoseScale: Float = 1f,
)

/**
 * 与单排书架 [ShelfBox] 完全同源的闭式几何投影，直接算出任意槽位书盒在未退缩舞台坐标系中的精确屏上位置、
 * 缩放尺寸、转角、斜倚角与明暗强度（彻底规避在 3D `graphicsLayer` 内侧采样 `localToScreen` 产生的透视漂移）。
 */
internal fun shelfCatalogBookOriginFromGeometry(
    uri: String,
    pageIndex: Int,
    offset: Float,
    geometry: ShelfGeometry,
    rowShiftPx: Float,
    rail: ShelfRail,
    pagerZeroCenterX: Float,
    floorYScreen: Float,
    liftPx: Float,
    trait: ShelfBookTrait,
    tint: Color,
    stageOverflowPx: Float = 0f,
): ShelfCatalogBookOrigin {
    val railX = geometry.centerX(offset) + rowShiftPx
    val railScale = rail.scale(railX)
    val railLift = rail.lift(railX)
    val t = shelfSideness(offset)
    val hero = shelfHeroness(offset)
    val poseScale = shelfPoseScale(offset) * (1f - (1f - trait.sizeScale) * t)
    val totalScale = poseScale * railScale

    val yawRad = geometry.yaw(offset)
    val yawDeg = Math.toDegrees(yawRad.toDouble()).toFloat()
    val turn = abs(yawRad)
    val facingSign = if (yawRad >= 0f) 1f else -1f

    val visibleW = geometry.visibleWidth(turn)
    val spineVisW = geometry.spineDepth * sin(turn)
    val boxCenterX = pagerZeroCenterX + rail.screenX(railX)
    val sCenterX = boxCenterX - facingSign * 0.5f * (visibleW - spineVisW) * totalScale
    val bookBottomY = floorYScreen + railLift - liftPx * hero * railScale + totalScale * (stageOverflowPx * 0.5f)

    val boxHeightPx = (geometry.coverHeight * totalScale).coerceAtLeast(1f)
    val coverWidthPx = (geometry.coverWidth * totalScale).coerceAtLeast(1f)
    val spineThicknessPx = (geometry.spineDepth * totalScale).coerceAtLeast(1f)
    val sCenterY = bookBottomY - 0.5f * boxHeightPx

    val spineVisScaled = (spineThicknessPx * sin(turn)).coerceAtLeast(1f)
    val spineRect = Rect(
        sCenterX - 0.5f * spineVisScaled,
        bookBottomY - boxHeightPx,
        sCenterX + 0.5f * spineVisScaled,
        bookBottomY,
    )
    val frontCenterX = sCenterX + facingSign * (0.5f * spineVisScaled + 0.5f * coverWidthPx * cos(turn))
    val frontRect = Rect(
        frontCenterX - 0.5f * coverWidthPx,
        bookBottomY - boxHeightPx,
        frontCenterX + 0.5f * coverWidthPx,
        bookBottomY,
    )
    return ShelfCatalogBookOrigin(
        uri = uri,
        pageIndex = pageIndex,
        frontRect = frontRect,
        spineRect = spineRect,
        spineThicknessPx = spineThicknessPx,
        boxHeightPx = boxHeightPx,
        coverWidthPx = coverWidthPx,
        yawDegrees = yawDeg,
        tiltDegrees = HERO_TILT_DEGREES * hero,
        tint = tint,
        isHero = abs(offset) < 0.35f,
        leanDegrees = trait.restLeanDegrees * t,
        frontShade = geometry.faceShade(offset, spine = false),
        spineShade = geometry.faceShade(offset, spine = true),
        heroFactor = hero,
        shelfPoseScale = totalScale,
    )
}

internal class ShelfCatalogSlotAnchor(
    var pageIndex: Int = 0,
    var frontCoords: LayoutCoordinates? = null,
    var spineCoords: LayoutCoordinates? = null,
    var yawRadiansProvider: () -> Float = { 0f },
    var tiltDegreesProvider: () -> Float = { 0f },
    var scaleProvider: () -> Float = { -1f },
    var leanDegreesProvider: () -> Float = { 0f },
    var frontShadeProvider: () -> Float = { 0f },
    var spineShadeProvider: () -> Float = { 0f },
    var heroFactorProvider: () -> Float = { 0f },
    var tintProvider: () -> Color = { Color.Unspecified },
)

/**
 * 单排书架与藏书阁全景之间的共享元素坐标台与交接舞台（由 `GameLibraryContent` 持有）。
 */
@Stable
internal class ShelfCatalogStage {
    private val anchors = HashMap<String, ShelfCatalogSlotAnchor>()
    private var stageCoords: LayoutCoordinates? = null

    var recedeProgress by mutableFloatStateOf(0f)
        internal set

    var lentUris by mutableStateOf<Set<String>>(emptySet())
        internal set

    var lentAlpha by mutableFloatStateOf(1f)
        internal set

    var pendingFocusUri by mutableStateOf<String?>(null)
        private set

    /** 藏书阁正在合上（退场）时，书架一被手指碰到就调它：立刻把退场收尾，不让手指等动画（由 [ShelfCatalogMotion] 登记）。 */
    internal var exitInterrupt: (() -> Unit)? = null

    fun interruptExit() {
        exitInterrupt?.invoke()
    }

    /** 书架上此刻有手指按着（书架根节点在初始阶段登记，只观察、不消费）。 */
    private var shelfTouching = false

    /** 书架上的长按已成立、在等旧覆盖层收尾后重开（见 `ShelfCatalogSession`）：这时收尾不必再等手指抬起。由宿主置位、重开后复位。 */
    var reopenRequested = false

    private var deferredDismiss: (() -> Unit)? = null

    /**
     * 覆盖层收场结束，要交付收尾（把它从组合里拿掉）。
     *
     * 退场期间触摸已经递给下面的书架，覆盖层节点也在这次触摸的命中路径里：此刻手指还按在书架上就把覆盖层拿掉，
     * Compose 会因为路径里有节点离开组合而取消整条路径——长按攒不到成立、横向拖动半路断掉。所以手指还按着就先挂起，
     * 抬手后再交付；长按已成立、正等着重开（[reopenRequested]）时不用等——这次手势的长按已经触发过了，取消无妨。
     */
    fun dismissWhenShelfReleased(dismiss: () -> Unit) {
        if (shelfTouching && !reopenRequested) deferredDismiss = dismiss else dismiss()
    }

    /** 书架根节点上报手指按下 / 抬起；抬起时交付被挂起的收尾。 */
    fun onShelfTouch(pressed: Boolean) {
        shelfTouching = pressed
        if (!pressed) flushDeferredDismiss()
    }

    /** 交付被挂起的收尾（没有挂起则什么也不做）。 */
    fun flushDeferredDismiss() {
        val dismiss = deferredDismiss ?: return
        deferredDismiss = null
        dismiss()
    }

    var focusRequestToken by mutableIntStateOf(0)
        private set

    var settledFocusToken by mutableIntStateOf(0)
        private set

    internal var stageDensity = 3f
    internal var heroDecodeTier: CoverDecodeTier = CoverDecodeTier.GRID
    private var stageGeometryOriginProvider: ((Offset, IntSize, String?) -> List<ShelfCatalogBookOrigin>)? = null

    internal fun bindStageGeometry(
        heroTier: CoverDecodeTier,
        provider: (Offset, IntSize, String?) -> List<ShelfCatalogBookOrigin>,
    ) {
        heroDecodeTier = heroTier
        stageGeometryOriginProvider = provider
    }

    internal fun unbindStageGeometry(
        provider: (Offset, IntSize, String?) -> List<ShelfCatalogBookOrigin>,
    ) {
        if (stageGeometryOriginProvider === provider) {
            stageGeometryOriginProvider = null
        }
    }

    internal fun placeStage(coordinates: LayoutCoordinates, density: Float) {
        stageCoords = coordinates
        if (density > 0f) stageDensity = density
    }

    fun stageSize(): IntSize? = stageCoords?.takeIf { it.isAttached }?.size

    internal fun placeSpine(uri: String, coordinates: LayoutCoordinates) {
        val slot = anchors.getOrPut(uri) { ShelfCatalogSlotAnchor() }
        slot.spineCoords = coordinates
    }

    internal fun placeFront(
        uri: String,
        pageIndex: Int,
        coordinates: LayoutCoordinates,
        yawRadiansProvider: () -> Float,
        tiltDegreesProvider: () -> Float,
        scaleProvider: () -> Float,
        leanDegreesProvider: () -> Float,
        frontShadeProvider: () -> Float,
        spineShadeProvider: () -> Float,
        heroFactorProvider: () -> Float,
        tintProvider: () -> Color,
    ) {
        val slot = anchors.getOrPut(uri) { ShelfCatalogSlotAnchor() }
        slot.pageIndex = pageIndex
        slot.frontCoords = coordinates
        slot.yawRadiansProvider = yawRadiansProvider
        slot.tiltDegreesProvider = tiltDegreesProvider
        slot.scaleProvider = scaleProvider
        slot.leanDegreesProvider = leanDegreesProvider
        slot.frontShadeProvider = frontShadeProvider
        slot.spineShadeProvider = spineShadeProvider
        slot.heroFactorProvider = heroFactorProvider
        slot.tintProvider = tintProvider
    }

    internal fun forget(uri: String) {
        anchors.remove(uri)
    }

    fun requestFocus(uri: String): Int {
        pendingFocusUri = uri
        return ++focusRequestToken
    }

    fun markFocusAligned(token: Int, uri: String): Boolean {
        if (token != focusRequestToken || pendingFocusUri != uri) return false
        settledFocusToken = token
        pendingFocusUri = null
        return true
    }

    fun clearPendingFocus(token: Int = focusRequestToken) {
        if (token == focusRequestToken) pendingFocusUri = null
    }

    fun release() {
        lentUris = emptySet()
        lentAlpha = 1f
        recedeProgress = 0f
    }

    private fun unscaleScreenPoint(pt: Offset): Offset {
        val r = recedeProgress.coerceIn(0f, 1f)
        if (r <= 0.001f) return pt
        val stage = stageCoords?.takeIf { it.isAttached } ?: return pt
        if (stage.size.width <= 0 || stage.size.height <= 0) return pt
        val stageScale = stageRecedeScale(r)
        val pivotLocal = Offset(stage.size.width * 0.5f, stage.size.height * STAGE_RECEDE_PIVOT_Y)
        // onPlaced 挂在 graphicsLayer 之前，pivotScreen 即未平移未缩放前的真实锚点坐标
        val pivotScreen = stage.localToScreen(pivotLocal)
        val stageShiftY = STAGE_RECEDE_SHIFT_DP * stageDensity * r
        val realPivotX = pivotScreen.x
        val realPivotY = pivotScreen.y
        return Offset(
            x = realPivotX + (pt.x - realPivotX) / stageScale,
            y = realPivotY + (pt.y - stageShiftY - realPivotY) / stageScale,
        )
    }

    private fun measureSlotOrigin(uri: String, slot: ShelfCatalogSlotAnchor): ShelfCatalogBookOrigin? {
        val front = slot.frontCoords?.takeIf { it.isAttached } ?: return null
        val spine = slot.spineCoords?.takeIf { it.isAttached } ?: return null
        if (front.size.width <= 0 || front.size.height <= 0 || spine.size.width <= 0 || spine.size.height <= 0) {
            return null
        }
        val yawDeg = Math.toDegrees(slot.yawRadiansProvider().toDouble()).toFloat()
        val yawRad = Math.toRadians(yawDeg.toDouble()).toFloat()
        val tiltDeg = slot.tiltDegreesProvider()
        val leanDeg = slot.leanDegreesProvider()
        val frontShade = slot.frontShadeProvider()
        val spineShade = slot.spineShadeProvider()
        val heroFactor = slot.heroFactorProvider()
        val facingSign = if (yawDeg >= 0f) 1f else -1f
        val providedScale = slot.scaleProvider()

        val coverWidthPx: Float
        val boxHeightPx: Float
        val spineThicknessPx: Float
        val sCenterX: Float
        val sCenterY: Float

        if (providedScale > 0f) {
            // 直接锚定正面与书脊共用的底缘转轴交点（落在 rotationX / rotationY 交线上，零透视畸变）
            val hingeLocalX = if (facingSign >= 0f) 0f else front.size.width.toFloat()
            val hingeBottom = unscaleScreenPoint(front.localToScreen(Offset(hingeLocalX, front.size.height.toFloat())))
            boxHeightPx = (front.size.height.toFloat() * providedScale).coerceAtLeast(1f)
            coverWidthPx = (front.size.width.toFloat() * providedScale).coerceAtLeast(1f)
            spineThicknessPx = (spine.size.width.toFloat() * providedScale).coerceAtLeast(1f)
            val spineVisHalf = 0.5f * spineThicknessPx * abs(sin(yawRad))
            sCenterX = hingeBottom.x - facingSign * spineVisHalf
            sCenterY = hingeBottom.y - 0.5f * boxHeightPx
        } else {
            val r = recedeProgress.coerceIn(0f, 1f)
            val stageScale = stageRecedeScale(r)
            val fTopL = front.localToScreen(Offset.Zero)
            val fBotL = front.localToScreen(Offset(0f, front.size.height.toFloat()))
            val fTopR = front.localToScreen(Offset(front.size.width.toFloat(), 0f))
            val fBotR = front.localToScreen(Offset(front.size.width.toFloat(), front.size.height.toFloat()))
            val fHeight = ((((fBotL.y - fTopL.y) + (fBotR.y - fTopR.y)) * 0.5f).coerceAtLeast(1f)) / stageScale
            coverWidthPx = fHeight * (front.size.width.toFloat() / front.size.height.toFloat())
            val sTopM = unscaleScreenPoint(spine.localToScreen(Offset(spine.size.width * 0.5f, 0f)))
            val sBotM = unscaleScreenPoint(spine.localToScreen(Offset(spine.size.width * 0.5f, spine.size.height.toFloat())))
            val sCenter = unscaleScreenPoint(spine.localToScreen(Offset(spine.size.width * 0.5f, spine.size.height * 0.5f)))
            boxHeightPx = (sBotM.y - sTopM.y).coerceAtLeast(1f)
            spineThicknessPx = boxHeightPx * (spine.size.width.toFloat() / spine.size.height.toFloat())
            sCenterX = sCenter.x
            sCenterY = sCenter.y
        }
        val rawSpineVisW = (spineThicknessPx * abs(sin(yawRad))).coerceAtLeast(1f)
        val spineRect = Rect(
            sCenterX - rawSpineVisW * 0.5f,
            sCenterY - boxHeightPx * 0.5f,
            sCenterX + rawSpineVisW * 0.5f,
            sCenterY + boxHeightPx * 0.5f,
        )
        val fCenterX = sCenterX + facingSign * (0.5f * rawSpineVisW + 0.5f * coverWidthPx * cos(yawRad))
        val frontRect = Rect(
            fCenterX - coverWidthPx * 0.5f,
            sCenterY - boxHeightPx * 0.5f,
            fCenterX + coverWidthPx * 0.5f,
            sCenterY + boxHeightPx * 0.5f,
        )
        val isHero = abs(yawDeg - HERO_YAW_DEGREES) < 8f
        return ShelfCatalogBookOrigin(
            uri = uri,
            pageIndex = slot.pageIndex,
            frontRect = frontRect,
            spineRect = spineRect,
            spineThicknessPx = spineThicknessPx,
            boxHeightPx = boxHeightPx,
            coverWidthPx = coverWidthPx,
            yawDegrees = yawDeg,
            tiltDegrees = tiltDeg,
            tint = slot.tintProvider(),
            isHero = isHero,
            leanDegrees = leanDeg,
            frontShade = frontShade,
            spineShade = spineShade,
            heroFactor = heroFactor,
            shelfPoseScale = providedScale.takeIf { it > 0f } ?: 1f,
        )
    }

    fun origin(uri: String): ShelfCatalogBookOrigin? {
        val stage = stageCoords?.takeIf { it.isAttached }
        val provider = stageGeometryOriginProvider
        if (stage != null && provider != null && stage.size.width > 0 && stage.size.height > 0) {
            val topLeft = stage.localToScreen(Offset.Zero)
            provider(topLeft, stage.size, uri).firstOrNull()?.let { return it }
        }
        return anchors[uri]?.let { measureSlotOrigin(uri, it) }
    }

    /**
     * 读取当前严格落在单排书架内容区视口内的全部可见书盒，绝不囊括越出左边界压住侧边导航栏的书页，按页码升序返回。
     */
    fun visibleOrigins(): List<ShelfCatalogBookOrigin> {
        val stage = stageCoords?.takeIf { it.isAttached } ?: return emptyList()
        if (stage.size.width <= 0 || stage.size.height <= 0) return emptyList()
        val stageTopLeft = stage.localToScreen(Offset.Zero)
        val stageLeftScreen = stageTopLeft.x
        val stageRightScreen = stageTopLeft.x + stage.size.width.toFloat()
        val provider = stageGeometryOriginProvider
        val candidates = if (provider != null) {
            provider(stageTopLeft, stage.size, null)
        } else {
            val measuredList = ArrayList<ShelfCatalogBookOrigin>(anchors.size)
            for ((uri, slot) in anchors) {
                measureSlotOrigin(uri, slot)?.let { measuredList += it }
            }
            measuredList
        }
        val list = ArrayList<ShelfCatalogBookOrigin>(12)
        for (measured in candidates) {
            // 仅收集书脊实体完全在书架左右净边界之内的书（主角除外），避免飞出侧栏外越界绘在导航轨上方
            val spineInside = measured.spineRect.left >= stageLeftScreen - 4f &&
                measured.spineRect.right <= stageRightScreen + 4f
            if (spineInside || measured.isHero) {
                list += measured
            }
        }
        list.sortBy { it.pageIndex }
        return list
    }

}

/** 飞行编队中单本书盒的起止契约（含目标书格陈列模式、末书斜倚角、当前高亮态及绘制层级优先级）。 */
internal class ShelfCatalogBookFlight(
    val game: ScanGame,
    val spineIndex: Int,
    val shelfOrigin: ShelfCatalogBookOrigin,
    val catalogRect: Rect,
    val catalogMode: ShelfCatalogLayoutMode,
    val delayFraction: Float,
    val arcLiftPx: Float,
    val returningToShelf: Boolean,
    val isCurrentInCatalog: Boolean,
    val zPriority: Float,
    val catalogLeanDegrees: Float = 0f,
    val takeoffPose: ShelfCatalogBookPose? = null,
    val useHeroCover: Boolean = shelfOrigin.isHero,
    val fadeInPlace: Boolean = false,
) {
    /** 同帧 `troupeFlight` 下跨 6 个修饰符复用姿态计算，避免重复三角计算与对象分配。 */
    internal var cachedRawProgress: Float = Float.NaN
    internal var cachedPose: ShelfCatalogBookPose? = null
    internal val landingPose: ShelfCatalogBookPose? =
        if (takeoffPose != null && !fadeInPlace) shelfCatalogPathPose(1f, this) else null

    fun fadeFrom(rawProgress: Float): ShelfCatalogBookFlight = ShelfCatalogBookFlight(
        game = game,
        spineIndex = spineIndex,
        shelfOrigin = shelfOrigin,
        catalogRect = catalogRect,
        catalogMode = catalogMode,
        delayFraction = 0f,
        arcLiftPx = 0f,
        returningToShelf = true,
        isCurrentInCatalog = isCurrentInCatalog,
        zPriority = zPriority,
        catalogLeanDegrees = catalogLeanDegrees,
        takeoffPose = shelfCatalogBookPose(rawProgress, this),
        useHeroCover = useHeroCover,
        fadeInPlace = true,
    )
}

/** 编队中单本书在任意进度帧的精确三维投影姿态（包含光学阴影、倾角、启动徽章与文字/装饰交接比例）。 */
internal data class ShelfCatalogBookPose(
    val spineCenterX: Float,
    val spineCenterY: Float,
    val spineWidth: Float,
    val spineHeight: Float,
    val coverWidth: Float,
    val absYawDeg: Float,
    val facingSign: Float,
    val tiltDegrees: Float,
    val frontAlpha: Float,
    /** `SPINES` 模式表示单排→书架槽位书脊字形切换；`COVERS` 模式表示左装订边、序号角标与当前框淡入比例。 */
    val catalogMix: Float,
    val leanDegrees: Float = 0f,
    val frontShade: Float = 0f,
    val spineShade: Float = 0f,
    val playBadgeAlpha: Float = 0f,
)

/**
 * 纯函数插值单本飞行书盒的三维状态、光学明暗与视觉交接比例：
 * - `SPINES`：主角合书转正成竖排立脊、邻书顺滑滑入书脊槽位（含末本斜倚角平滑过渡），返回时 3D 翻开封面；
 * - `COVERS`：主角封面摆正归架、邻书先略微抬出后再 3D 翻开封面落至搁板（左侧邻书经 90° 正对换边，
 *   确保封面均为左装订右倒角零跳变），点选返回时选中者转露侧脊、邻书封面空中合卷收为立脊并恢复背光压暗。
 */
internal fun shelfCatalogBookPose(
    rawProgress: Float,
    flight: ShelfCatalogBookFlight,
): ShelfCatalogBookPose {
    if (flight.fadeInPlace) return checkNotNull(flight.takeoffPose)
    val delay = flight.delayFraction.coerceIn(0f, 0.4f)
    val span = (1f - delay).coerceAtLeast(0.1f)
    val t = ((rawProgress.coerceIn(0f, 1f) - delay) / span).coerceIn(0f, 1f)
    val start = flight.takeoffPose
    val end = flight.landingPose
    if (start != null && end != null) return shelfCatalogRetargetPose(t, flight, start, end)
    return shelfCatalogPathPose(t, flight)
}

internal fun shelfCatalogPathPose(t: Float, flight: ShelfCatalogBookFlight): ShelfCatalogBookPose {
    val origin = flight.shelfOrigin
    val coverAspect = (origin.coverWidthPx / origin.boxHeightPx.coerceAtLeast(1f)).coerceIn(0.55f, 0.9f)
    val startAbsYaw = abs(origin.yawDegrees).coerceIn(0f, 90f)
    val originFacing = if (origin.yawDegrees >= 0f) 1f else -1f

    if (flight.catalogMode == ShelfCatalogLayoutMode.SPINES) {
        val catSpineW = flight.catalogRect.width.coerceAtLeast(1f)
        val catSpineH = flight.catalogRect.height.coerceAtLeast(1f)
        val arc = sin(PI.toFloat() * t)
        if (!flight.returningToShelf) {
            val cx = origin.spineRect.center.x + (flight.catalogRect.center.x - origin.spineRect.center.x) * t
            val cy = origin.spineRect.center.y + (flight.catalogRect.center.y - origin.spineRect.center.y) * t - flight.arcLiftPx * arc
            val sw = (origin.spineThicknessPx + (catSpineW - origin.spineThicknessPx) * t).coerceAtLeast(1f)
            val sh = (origin.boxHeightPx + (catSpineH - origin.boxHeightPx) * t).coerceAtLeast(1f)
            val foldPhase = (t / 0.72f).coerceIn(0f, 1f)
            val smoothFold = foldPhase * foldPhase * (3f - 2f * foldPhase)
            val absYaw = startAbsYaw + (90f - startAbsYaw) * smoothFold
            val tilt = origin.tiltDegrees * (1f - smoothFold)
            val lean = origin.leanDegrees + (flight.catalogLeanDegrees - origin.leanDegrees) * smoothFold
            val fShade = origin.frontShade * (1f - smoothFold)
            val sShade = origin.spineShade * (1f - smoothFold)
            val badgeAlpha = origin.heroFactor * (1f - smoothStep01(t / 0.25f))
            val frontAlpha = ((89.8f - absYaw) / 3.5f).coerceIn(0f, 1f)
            val catalogMix = ((t - 0.20f) / 0.60f).coerceIn(0f, 1f)
            return ShelfCatalogBookPose(
                spineCenterX = cx,
                spineCenterY = cy,
                spineWidth = sw,
                spineHeight = sh,
                coverWidth = sh * coverAspect,
                absYawDeg = absYaw,
                facingSign = originFacing,
                tiltDegrees = tilt,
                frontAlpha = frontAlpha,
                catalogMix = catalogMix,
                leanDegrees = lean,
                frontShade = fShade,
                spineShade = sShade,
                playBadgeAlpha = badgeAlpha,
            )
        } else {
            val cx = flight.catalogRect.center.x + (origin.spineRect.center.x - flight.catalogRect.center.x) * t
            val cy = flight.catalogRect.center.y + (origin.spineRect.center.y - flight.catalogRect.center.y) * t - flight.arcLiftPx * arc
            val sw = (catSpineW + (origin.spineThicknessPx - catSpineW) * t).coerceAtLeast(1f)
            val sh = (catSpineH + (origin.boxHeightPx - catSpineH) * t).coerceAtLeast(1f)
            val unfoldPhase = ((t - 0.08f) / 0.88f).coerceIn(0f, 1f)
            val smoothUnfold = unfoldPhase * unfoldPhase * (3f - 2f * unfoldPhase)
            val absYaw = 90f + (startAbsYaw - 90f) * smoothUnfold
            val tilt = origin.tiltDegrees * smoothUnfold
            val lean = flight.catalogLeanDegrees + (origin.leanDegrees - flight.catalogLeanDegrees) * smoothUnfold
            val fShade = origin.frontShade * smoothUnfold
            val sShade = origin.spineShade * smoothUnfold
            val badgeAlpha = origin.heroFactor * smoothStep01((t - 0.72f) / 0.28f)
            val frontAlpha = ((89.8f - absYaw) / 3.5f).coerceIn(0f, 1f)
            val catalogMix = 1f - ((t - 0.14f) / 0.60f).coerceIn(0f, 1f)
            return ShelfCatalogBookPose(
                spineCenterX = cx,
                spineCenterY = cy,
                spineWidth = sw,
                spineHeight = sh,
                coverWidth = sh * coverAspect,
                absYawDeg = absYaw,
                facingSign = originFacing,
                tiltDegrees = tilt,
                frontAlpha = frontAlpha,
                catalogMix = catalogMix,
                leanDegrees = lean,
                frontShade = fShade,
                spineShade = sShade,
                playBadgeAlpha = badgeAlpha,
            )
        }
    }

    // COVERS 模式：封面陈列槽位始终为正对 `0°`、左书脊右倒角，因此 `facingSign == +1f` 时封面中心即 `spineCenterX + 0.5 * coverW`
    val catCoverW = flight.catalogRect.width.coerceAtLeast(1f)
    val catCoverH = flight.catalogRect.height.coerceAtLeast(1f)
    val catSpineThick = (catCoverW * 0.14f).coerceAtLeast(1f)
    val coverAnchorSpineX = flight.catalogRect.center.x - 0.5f * catCoverW
    val coverAnchorSpineY = flight.catalogRect.center.y
    val arc = sin(PI.toFloat() * t)

    // 计算 `u ∈ [0, 1]`（0 = 单排斜轨姿态，1 = 书柜封面正立姿态）下的连续无跳变 `absYaw` 与 `facingSign`
    fun coverUnfoldYawAndSign(u: Float): Pair<Float, Float> {
        if (originFacing >= 0f) {
            return (startAbsYaw * (1f - u)) to 1f
        }
        val preTurn = (90f - startAbsYaw).coerceAtLeast(0f)
        val totalSpan = preTurn + 90f
        val theta = u * totalSpan
        return if (theta <= preTurn) {
            (startAbsYaw + theta) to -1f
        } else {
            (90f - (theta - preTurn)).coerceAtLeast(0f) to 1f
        }
    }

    if (!flight.returningToShelf) {
        val sizeT = smoothStep01(t)
        val cx = origin.spineRect.center.x + (coverAnchorSpineX - origin.spineRect.center.x) * t
        val cy = origin.spineRect.center.y + (coverAnchorSpineY - origin.spineRect.center.y) * t - flight.arcLiftPx * arc
        val sw = (origin.spineThicknessPx + (catSpineThick - origin.spineThicknessPx) * sizeT).coerceAtLeast(1f)
        val sh = (origin.boxHeightPx + (catCoverH - origin.boxHeightPx) * sizeT).coerceAtLeast(1f)
        val coverW = (origin.coverWidthPx + (catCoverW - origin.coverWidthPx) * sizeT).coerceAtLeast(1f)
        val unfoldPhase = if (origin.isHero) {
            (t / 0.72f).coerceIn(0f, 1f)
        } else {
            ((t - 0.16f) / 0.74f).coerceIn(0f, 1f)
        }
        val smoothUnfold = unfoldPhase * unfoldPhase * (3f - 2f * unfoldPhase)
        val (absYaw, facingSign) = coverUnfoldYawAndSign(smoothUnfold)
        val tilt = origin.tiltDegrees * (1f - smoothUnfold)
        val lean = origin.leanDegrees * (1f - smoothUnfold)
        val fShade = origin.frontShade * (1f - smoothUnfold)
        val sShade = origin.spineShade * (1f - smoothUnfold)
        val badgeAlpha = origin.heroFactor * (1f - smoothStep01(t / 0.25f))
        val frontAlpha = ((89.8f - absYaw) / 3.5f).coerceIn(0f, 1f)
        val catalogMix = ((t - 0.30f) / 0.62f).coerceIn(0f, 1f)
        return ShelfCatalogBookPose(
            spineCenterX = cx,
            spineCenterY = cy,
            spineWidth = sw,
            spineHeight = sh,
            coverWidth = coverW,
            absYawDeg = absYaw,
            facingSign = facingSign,
            tiltDegrees = tilt,
            frontAlpha = frontAlpha,
            catalogMix = catalogMix,
            leanDegrees = lean,
            frontShade = fShade,
            spineShade = sShade,
            playBadgeAlpha = badgeAlpha,
        )
    } else {
        val sizeT = smoothStep01(((t - 0.08f) / 0.92f).coerceIn(0f, 1f))
        val cx = coverAnchorSpineX + (origin.spineRect.center.x - coverAnchorSpineX) * t
        val cy = coverAnchorSpineY + (origin.spineRect.center.y - coverAnchorSpineY) * t - flight.arcLiftPx * arc
        val sw = (catSpineThick + (origin.spineThicknessPx - catSpineThick) * sizeT).coerceAtLeast(1f)
        val sh = (catCoverH + (origin.boxHeightPx - catCoverH) * sizeT).coerceAtLeast(1f)
        val coverW = (catCoverW + (origin.coverWidthPx - catCoverW) * sizeT).coerceAtLeast(1f)
        val foldPhase = (t / 0.72f).coerceIn(0f, 1f)
        val smoothFold = foldPhase * foldPhase * (3f - 2f * foldPhase)
        val (absYaw, facingSign) = coverUnfoldYawAndSign(1f - smoothFold)
        val tilt = origin.tiltDegrees * smoothFold
        val lean = origin.leanDegrees * smoothFold
        val fShade = origin.frontShade * smoothFold
        val sShade = origin.spineShade * smoothFold
        val badgeAlpha = origin.heroFactor * smoothStep01((t - 0.72f) / 0.28f)
        val frontAlpha = ((89.8f - absYaw) / 3.5f).coerceIn(0f, 1f)
        val catalogMix = 1f - ((t - 0.10f) / 0.48f).coerceIn(0f, 1f)
        return ShelfCatalogBookPose(
            spineCenterX = cx,
            spineCenterY = cy,
            spineWidth = sw,
            spineHeight = sh,
            coverWidth = coverW,
            absYawDeg = absYaw,
            facingSign = facingSign,
            tiltDegrees = tilt,
            frontAlpha = frontAlpha,
            catalogMix = catalogMix,
            leanDegrees = lean,
            frontShade = fShade,
            spineShade = sShade,
            playBadgeAlpha = badgeAlpha,
        )
    }
}

internal fun shelfCatalogRetargetPose(
    progress: Float,
    flight: ShelfCatalogBookFlight,
    start: ShelfCatalogBookPose,
    end: ShelfCatalogBookPose,
): ShelfCatalogBookPose {
    if (progress <= 0f) return start
    if (progress >= 1f) return end
    val spines = flight.catalogMode == ShelfCatalogLayoutMode.SPINES
    val turn = smoothStep01(if (spines) (progress - 0.08f) / 0.88f else progress / 0.72f)
    val size = if (spines) progress else smoothStep01((progress - 0.08f) / 0.92f)
    val startYaw = if (start.facingSign >= 0f) start.absYawDeg else 180f - start.absYawDeg
    val endYaw = if (end.facingSign >= 0f) end.absYawDeg else 180f - end.absYawDeg
    val yaw = lerpF(startYaw, endYaw, turn)
    val absYaw = if (yaw <= 90f) yaw else 180f - yaw
    val catalogMix = (if (spines) (progress - 0.14f) / 0.60f else (progress - 0.10f) / 0.48f).coerceIn(0f, 1f)
    val badgeMix = if (start.playBadgeAlpha > end.playBadgeAlpha) {
        smoothStep01(progress / 0.25f)
    } else {
        smoothStep01((progress - 0.72f) / 0.28f)
    }
    return ShelfCatalogBookPose(
        spineCenterX = lerpF(start.spineCenterX, end.spineCenterX, progress),
        spineCenterY = lerpF(start.spineCenterY, end.spineCenterY, progress) - flight.arcLiftPx * sin(PI.toFloat() * progress),
        spineWidth = lerpF(start.spineWidth, end.spineWidth, size),
        spineHeight = lerpF(start.spineHeight, end.spineHeight, size),
        coverWidth = lerpF(start.coverWidth, end.coverWidth, size),
        absYawDeg = absYaw,
        facingSign = if (yaw == 90f) start.facingSign else if (yaw < 90f) 1f else -1f,
        tiltDegrees = lerpF(start.tiltDegrees, end.tiltDegrees, turn),
        frontAlpha = ((89.8f - absYaw) / 3.5f).coerceIn(0f, 1f),
        catalogMix = lerpF(start.catalogMix, end.catalogMix, catalogMix),
        leanDegrees = lerpF(start.leanDegrees, end.leanDegrees, turn),
        frontShade = lerpF(start.frontShade, end.frontShade, turn),
        spineShade = lerpF(start.spineShade, end.spineShade, turn),
        playBadgeAlpha = lerpF(start.playBadgeAlpha, end.playBadgeAlpha, badgeMix),
    )
}

internal class CatalogSlotPlacement(
    val rowGridIndex: Int,
    val colIndex: Int,
    val layoutMode: ShelfCatalogLayoutMode,
    val coords: LayoutCoordinates,
    val leanDegrees: Float,
)

internal class CatalogSlotSnapshot(
    val rect: Rect,
    val layoutMode: ShelfCatalogLayoutMode,
    val rowGridIndex: Int,
    val colIndex: Int,
    val leanDegrees: Float,
)

/**
 * 藏书阁全景状态机与镜头运动控制器。
 */
