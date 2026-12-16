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

// ---------------------------------------------------------------------------------------------
// 具名图层与坐标登记修饰符
// ---------------------------------------------------------------------------------------------

internal fun Modifier.shelfCatalogStageRecede(stage: ShelfCatalogStage?, density: Float): Modifier =
    if (stage == null) this else this
        .onPlaced { stage.placeStage(it, density) }
        .graphicsLayer {
            val r = stage.recedeProgress.coerceIn(0f, 1f)
            if (r <= 0.001f) return@graphicsLayer
            val scale = stageRecedeScale(r)
            transformOrigin = TransformOrigin(0.5f, STAGE_RECEDE_PIVOT_Y)
            scaleX = scale
            scaleY = scale
            translationY = STAGE_RECEDE_SHIFT_DP * density * r
            alpha = (1f - 0.94f * r).coerceIn(0f, 1f)
        }

internal fun Modifier.shelfCatalogChromeRecede(stage: ShelfCatalogStage?): Modifier =
    if (stage == null) this else graphicsLayer {
        val r = stage.recedeProgress.coerceIn(0f, 1f)
        if (r <= 0.001f) return@graphicsLayer
        val scale = 1f - 0.045f * r
        transformOrigin = TransformOrigin(0.5f, 0.5f)
        scaleX = scale
        scaleY = scale
        translationY = CHROME_RECEDE_SHIFT_DP * density * r
        alpha = (1f - r * 1.15f).coerceIn(0f, 1f)
    }

internal fun Modifier.shelfCatalogSpine(stage: ShelfCatalogStage?, uri: String): Modifier =
    if (stage == null) this else onPlaced { coords -> stage.placeSpine(uri, coords) }

internal fun Modifier.shelfCatalogFront(
    stage: ShelfCatalogStage?,
    uri: String,
    pageIndex: Int,
    yawRadiansProvider: () -> Float,
    tiltDegreesProvider: () -> Float,
    scaleProvider: () -> Float = { -1f },
    leanDegreesProvider: () -> Float = { 0f },
    frontShadeProvider: () -> Float = { 0f },
    spineShadeProvider: () -> Float = { 0f },
    heroFactorProvider: () -> Float = { 0f },
    tintProvider: () -> Color,
): Modifier = if (stage == null) this else onPlaced { coords ->
    stage.placeFront(
        uri = uri,
        pageIndex = pageIndex,
        coordinates = coords,
        yawRadiansProvider = yawRadiansProvider,
        tiltDegreesProvider = tiltDegreesProvider,
        scaleProvider = scaleProvider,
        leanDegreesProvider = leanDegreesProvider,
        frontShadeProvider = frontShadeProvider,
        spineShadeProvider = spineShadeProvider,
        heroFactorProvider = heroFactorProvider,
        tintProvider = tintProvider,
    )
}

internal fun Modifier.shelfCatalogBackdropAlpha(motion: ShelfCatalogMotion): Modifier = graphicsLayer {
    alpha = if (motion.enhanced) motion.progress.value.coerceIn(0f, 1f) else 1f
}

internal fun Modifier.shelfCatalogHeaderEntrance(motion: ShelfCatalogMotion): Modifier = graphicsLayer {
    if (!motion.enhanced) return@graphicsLayer
    val p = motion.progress.value.coerceIn(0f, 1f)
    val pull = motion.pullOffset.value
    if (p <= 0.0001f) {
        alpha = 0f
        return@graphicsLayer
    }
    val hProg = ((p - 0.08f) / 0.92f).coerceIn(0f, 1f)
    alpha = hProg
    translationY = -(1f - hProg) * HEADER_ENTRANCE_SHIFT_DP * density + pull * 0.55f
    val s = 0.96f + 0.04f * hProg
    scaleX = s
    scaleY = s
    transformOrigin = TransformOrigin(0.5f, 0f)
}

internal fun Modifier.shelfCatalogWallPull(motion: ShelfCatalogMotion): Modifier = graphicsLayer {
    val pull = motion.pullOffset.value
    if (pull > 0.5f) {
        translationY = pull
        val s = 1f - (pull / 2400f).coerceIn(0f, 0.04f)
        scaleX = s
        scaleY = s
        transformOrigin = TransformOrigin(0.5f, 0f)
    }
}

/** 计算书柜非编队背景墙的显隐进度：退场前半程利落淡出，让飞行书盒后半程纯净流畅。 */
internal fun catalogRevealDelayed(motion: ShelfCatalogMotion, rawProgress: Float): Float =
    if (motion.closing) {
        ((rawProgress - 0.42f) / 0.58f).coerceIn(0f, 1f)
    } else {
        ((rawProgress - EARLY_CASCADE_GATE) / (1f - EARLY_CASCADE_GATE)).coerceIn(0f, 1f)
    }

internal data class CatalogTierTransform(
    val alpha: Float,
    val scale: Float,
    val translationY: Float,
)

internal val TIER_VISIBLE = CatalogTierTransform(1f, 1f, 0f)
internal val TIER_HIDDEN = CatalogTierTransform(0f, 1f, 0f)

internal fun shelfCatalogTierTransform(
    motion: ShelfCatalogMotion,
    rowGridIndex: Int,
    density: Float,
): CatalogTierTransform {
    if (!motion.enhanced) return TIER_VISIBLE
    val p = motion.progress.value.coerceIn(0f, 1f)
    if (p <= 0.0001f) return TIER_HIDDEN
    if (!motion.closing && p >= 0.999f) return TIER_VISIBLE
    val delayed = catalogRevealDelayed(motion, p)
    if (motion.closing && delayed <= 0.001f) return TIER_HIDDEN
    val anchorRow = motion.anchorCoord?.first ?: rowGridIndex
    val dist = abs(rowGridIndex - anchorRow).toFloat() * 0.75f
    val t = shelfCatalogCascadeProgress(delayed, dist)
    return CatalogTierTransform(
        alpha = t,
        // 各层只在原位淡入、微微放大到位，不再朝锚点那一层挤拢再散开：挤拢时相邻两层的封面互相压在一起，像显示错乱
        scale = 0.97f + 0.03f * t,
        translationY = 0f,
    )
}

internal fun Modifier.shelfCatalogLedgeEntrance(
    motion: ShelfCatalogMotion,
    rowGridIndex: Int,
    layoutMode: ShelfCatalogLayoutMode = motion.layoutMode,
): Modifier = this
    .onPlaced { motion.placeTier(layoutMode, rowGridIndex, it) }
    .graphicsLayer {
        val tx = shelfCatalogTierTransform(motion, rowGridIndex, density)
        alpha = tx.alpha
        if (tx.scale != 1f) {
            scaleX = tx.scale
            scaleY = tx.scale
        }
        if (tx.translationY != 0f) {
            translationY = tx.translationY
        }
    }

internal fun Modifier.shelfCatalogSectionEntrance(
    motion: ShelfCatalogMotion,
    tierHint: Int,
): Modifier = graphicsLayer {
    if (!motion.enhanced) return@graphicsLayer
    val p = motion.progress.value.coerceIn(0f, 1f)
    if (p <= 0.0001f) {
        alpha = 0f
        return@graphicsLayer
    }
    if (!motion.closing && p >= 0.999f) return@graphicsLayer
    val delayed = catalogRevealDelayed(motion, p)
    if (motion.closing && delayed <= 0.001f) {
        alpha = 0f
        return@graphicsLayer
    }
    val t = shelfCatalogCascadeProgress(delayed, tierHint.toFloat() * 0.55f)
    alpha = t
    translationY = (1f - t) * 10.dp.toPx()
}

internal fun Modifier.shelfCatalogWallViewport(motion: ShelfCatalogMotion): Modifier = onPlaced { coords ->
    if (!coords.isAttached || coords.size.width <= 0 || coords.size.height <= 0) {
        motion.wallViewport = Rect.Zero
        return@onPlaced
    }
    val tl = coords.localToScreen(Offset.Zero)
    val br = coords.localToScreen(Offset(coords.size.width.toFloat(), coords.size.height.toFloat()))
    motion.wallViewport = Rect(
        min(tl.x, br.x),
        min(tl.y, br.y),
        maxOf(tl.x, br.x),
        maxOf(tl.y, br.y),
    )
}

internal fun Modifier.shelfCatalogSlotVisible(motion: ShelfCatalogMotion, uri: String): Modifier = graphicsLayer {
    if (uri in motion.hiddenSlotUris) alpha = 0f
}

internal fun Modifier.shelfCatalogSlotPlaced(
    motion: ShelfCatalogMotion,
    uri: String,
    rowGridIndex: Int,
    colIndex: Int,
    layoutMode: ShelfCatalogLayoutMode,
    leanDegrees: Float = 0f,
): Modifier = onPlaced { coords ->
    motion.placeSlot(uri, rowGridIndex, colIndex, layoutMode, coords, leanDegrees)
}

internal fun Modifier.shelfCatalogBookLean(leanDegrees: Float): Modifier =
    if (abs(leanDegrees) < 0.05f) this else graphicsLayer {
        transformOrigin = TransformOrigin(0f, 1f)
        rotationZ = leanDegrees
    }

@Composable
internal fun rememberShelfCatalogPullToDismiss(
    motion: ShelfCatalogMotion,
    anchorGame: ScanGame?,
): Modifier {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val thresholdPx = CATALOG_PULL_DISMISS_DP * density
    val maxPullPx = CATALOG_PULL_MAX_DP * density
    return remember(motion, anchorGame, thresholdPx, maxPullPx) {
        Modifier.pointerInput(motion, anchorGame) {
            var dragged = 0f
            detectVerticalDragGestures(
                onDragStart = { dragged = motion.pullOffset.value },
                onVerticalDrag = { _, dragAmount ->
                    if (!motion.closing) {
                        dragged = (dragged + dragAmount).coerceAtLeast(0f)
                        val resisted = (1f - 1f / (dragged * 0.55f / maxPullPx + 1f)) * maxPullPx
                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            motion.pullOffset.snapTo(resisted)
                        }
                    }
                },
                onDragEnd = {
                    if (dragged >= thresholdPx && !motion.closing) {
                        motion.close(anchorGame)
                    } else {
                        scope.launch {
                            motion.pullOffset.animateTo(0f, MotionTokens.release(0.5f))
                        }
                    }
                },
                onDragCancel = {
                    scope.launch {
                        motion.pullOffset.animateTo(0f, MotionTokens.releaseCalm(0.5f))
                    }
                },
            )
        }
    }
}

internal fun Modifier.shelfCatalogTroupePresence(motion: ShelfCatalogMotion): Modifier = graphicsLayer {
    alpha = motion.troupePresence.value.coerceIn(0f, 1f)
}

/** 从动态姿态度数平滑调制飞行子层透明度（`modulate = true` 时直接调制颜色透明度、不开离屏缓冲）。 */
internal fun Modifier.shelfCatalogTroupeAlpha(
    modulate: Boolean = false,
    alphaProvider: () -> Float,
): Modifier = graphicsLayer {
    alpha = alphaProvider().coerceIn(0f, 1f)
    if (modulate) compositingStrategy = CompositingStrategy.ModulateAlpha
}

/** 飞行单本书外层屏幕底边中心定位（以书底中心为基准，兼容高矮不一的书脊与封面形态，底边严丝合缝）。 */
internal fun Modifier.shelfCatalogTroupeOuter(
    poseProvider: () -> ShelfCatalogBookPose,
    originProvider: () -> Offset,
    containerWidthPx: Float,
    containerHeightPx: Float,
): Modifier = graphicsLayer {
    val pose = poseProvider()
    val origin = originProvider()
    transformOrigin = TransformOrigin(0.5f, 1f)
    translationX = (pose.spineCenterX - origin.x) - containerWidthPx * 0.5f
    translationY = (pose.spineCenterY + 0.5f * pose.spineHeight - origin.y) - containerHeightPx
}

/** 飞行单本书中层同轴仰倾与微侧斜倚（严格绕与单排书架 / 藏书阁末本相同的视觉底边支点旋转）。 */
internal fun Modifier.shelfCatalogTroupeTilt(
    poseProvider: () -> ShelfCatalogBookPose,
    containerWidthPx: Float,
    catalogMode: ShelfCatalogLayoutMode,
    catalogLeanDegrees: Float,
): Modifier = graphicsLayer {
    val pose = poseProvider()
    val turnRad = Math.toRadians(pose.absYawDeg.toDouble()).toFloat()
    val shelfCenterOffsetPx = pose.facingSign * 0.5f * pose.coverWidth * cos(turnRad)
    val spineLeanMix = if (catalogMode == ShelfCatalogLayoutMode.SPINES && abs(catalogLeanDegrees) > 0.05f) {
        smoothStep01(pose.catalogMix)
    } else {
        0f
    }
    val spineCornerOffsetPx = -0.5f * pose.spineWidth
    val pivotOffsetPx = shelfCenterOffsetPx * (1f - spineLeanMix) + spineCornerOffsetPx * spineLeanMix
    val pivotFractionX = if (containerWidthPx > 0f) {
        (0.5f + pivotOffsetPx / containerWidthPx).coerceIn(-1f, 2f)
    } else {
        0.5f
    }
    transformOrigin = TransformOrigin(pivotFractionX, 1f)
    rotationX = pose.tiltDegrees
    rotationZ = pose.leanDegrees
    cameraDistance = POSE_CAMERA_DISTANCE * density
}

/** 书脊渐变与棱边底壳：随书脊实时投影宽高自然延展（锚定底边），在圆角书脊完全接棒后平滑退出防止露角。 */
internal fun Modifier.shelfCatalogTroupeShell(
    poseProvider: () -> ShelfCatalogBookPose,
    baseSpineWidthPx: Float,
    baseHeightPx: Float,
    isSpinesCatalog: Boolean = false,
): Modifier = graphicsLayer {
    if (baseSpineWidthPx <= 0f || baseHeightPx <= 0f) return@graphicsLayer
    val pose = poseProvider()
    val sinTurn = sin(Math.toRadians(pose.absYawDeg.toDouble())).toFloat()
    val fade = if (isSpinesCatalog) {
        1f - smoothStep01((pose.catalogMix - 0.72f) / 0.22f)
    } else {
        1f
    }
    if (sinTurn < 0.015f || fade <= 0.005f) {
        alpha = 0f
        return@graphicsLayer
    }
    alpha = fade
    transformOrigin = TransformOrigin(0.5f, 1f)
    scaleX = (pose.spineWidth / baseSpineWidthPx) * sinTurn
    scaleY = pose.spineHeight / baseHeightPx
}

/**
 * 单排书架比例 1:1 书脊排版层：采用一致的纵横比缩放（仅沿横轴乘 `sinTurn` 随侧转自然收窄），字形与圆点永不压扁。
 * - `SPINES` 模式下在 `catalogMix ∈ [0.18, 0.52]` 内平滑淡出，与 `CatalogVertical` 交叠接力，杜绝中段空字断档；
 * - `COVERS` 模式下保持清晰跟随书脊翻转，直到 `absYaw -> 0°` 自然隐去。
 */
internal fun Modifier.shelfCatalogTroupeShelfText(
    poseProvider: () -> ShelfCatalogBookPose,
    baseHeightPx: Float,
    isCoverCatalog: Boolean,
): Modifier = graphicsLayer {
    if (baseHeightPx <= 0f) return@graphicsLayer
    val pose = poseProvider()
    val a = if (isCoverCatalog) {
        1f
    } else {
        1f - smoothStep01((pose.catalogMix - 0.18f) / 0.34f)
    }
    val sinTurn = sin(Math.toRadians(pose.absYawDeg.toDouble())).toFloat()
    if (a <= 0.005f || sinTurn < 0.015f) {
        alpha = 0f
        return@graphicsLayer
    }
    val uniformScale = pose.spineHeight / baseHeightPx
    alpha = a
    transformOrigin = TransformOrigin(0.5f, 1f)
    scaleX = uniformScale * sinTurn
    scaleY = uniformScale
}

/** 书架立排槽位比例层：在 `catalogMix ∈ [0.38, 0.72]` 内柔和接力淡入，与单排书脊交叠无缝衔接、与静态列表槽 1:1 像素对齐。 */
internal fun Modifier.shelfCatalogTroupeCatalogVertical(
    poseProvider: () -> ShelfCatalogBookPose,
    catWidthPx: Float,
    catHeightPx: Float,
): Modifier = graphicsLayer {
    if (catWidthPx <= 0f || catHeightPx <= 0f) return@graphicsLayer
    val pose = poseProvider()
    val a = smoothStep01((pose.catalogMix - 0.38f) / 0.34f)
    val sinTurn = sin(Math.toRadians(pose.absYawDeg.toDouble())).toFloat()
    if (a <= 0.005f || sinTurn < 0.015f) {
        alpha = 0f
        return@graphicsLayer
    }
    alpha = a
    transformOrigin = TransformOrigin(0.5f, 1f)
    scaleX = (pose.spineWidth / catWidthPx) * sinTurn
    scaleY = pose.spineHeight / catHeightPx
}

/** 封面陈列模式 1:1 完整封面层（绕与封面相同的装订棱做 3D 翻合，与静态封面槽 1:1 逐像素对齐）。 */
internal fun Modifier.shelfCatalogTroupeCoverFaceTransform(
    poseProvider: () -> ShelfCatalogBookPose,
    catCoverWidthPx: Float,
    catHeightPx: Float,
    shapes: ShelfBoxShapes,
): Modifier = graphicsLayer {
    if (catCoverWidthPx <= 0f || catHeightPx <= 0f) return@graphicsLayer
    val pose = poseProvider()
    val coverMix = smoothStep01((pose.catalogMix - 0.25f) / 0.45f)
    val a = (pose.frontAlpha * coverMix).coerceIn(0f, 1f)
    if (a <= 0.005f) {
        alpha = 0f
        return@graphicsLayer
    }
    val turnRad = Math.toRadians(pose.absYawDeg.toDouble()).toFloat()
    val sinTurn = sin(turnRad)
    alpha = a
    cameraDistance = SHELF_FACE_CAMERA * density
    scaleY = pose.spineHeight / catHeightPx
    scaleX = pose.coverWidth / catCoverWidthPx
    translationY = 0.5f * (catHeightPx - pose.spineHeight)
    if (pose.facingSign >= 0f) {
        shape = shapes.frontWithSpineLeft
        clip = true
        val seamLocalX = catCoverWidthPx * 0.5f + 0.5f * pose.spineWidth * sinTurn
        transformOrigin = TransformOrigin(0f, 0.5f)
        translationX = seamLocalX
        rotationY = pose.absYawDeg
    } else {
        shape = shapes.frontWithSpineRight
        clip = true
        val seamLocalX = catCoverWidthPx * 0.5f - 0.5f * pose.spineWidth * sinTurn
        transformOrigin = TransformOrigin(1f, 0.5f)
        translationX = seamLocalX - catCoverWidthPx
        rotationY = -pose.absYawDeg
    }
}

/** 飞行单本书 3D 封面层：紧贴共用装订棱随 `absYawDeg` 开合（以垂直中线为 3D 灭点并严格锚定底边）。 */
internal fun Modifier.shelfCatalogTroupeFront(
    poseProvider: () -> ShelfCatalogBookPose,
    shapes: ShelfBoxShapes,
    baseCoverWidthPx: Float,
    baseHeightPx: Float,
): Modifier = graphicsLayer {
    if (baseCoverWidthPx <= 0f || baseHeightPx <= 0f) return@graphicsLayer
    val pose = poseProvider()
    if (pose.frontAlpha <= 0.005f) {
        alpha = 0f
        return@graphicsLayer
    }
    val turnRad = Math.toRadians(pose.absYawDeg.toDouble()).toFloat()
    val sinTurn = sin(turnRad)
    alpha = pose.frontAlpha
    cameraDistance = SHELF_FACE_CAMERA * density
    scaleY = pose.spineHeight / baseHeightPx
    scaleX = pose.coverWidth / baseCoverWidthPx
    translationY = 0.5f * (baseHeightPx - pose.spineHeight)
    if (pose.facingSign >= 0f) {
        shape = shapes.frontWithSpineLeft
        clip = true
        val seamLocalX = baseCoverWidthPx * 0.5f + 0.5f * pose.spineWidth * sinTurn
        transformOrigin = TransformOrigin(0f, 0.5f)
        translationX = seamLocalX
        rotationY = pose.absYawDeg
    } else {
        shape = shapes.frontWithSpineRight
        clip = true
        val seamLocalX = baseCoverWidthPx * 0.5f - 0.5f * pose.spineWidth * sinTurn
        transformOrigin = TransformOrigin(1f, 0.5f)
        translationX = seamLocalX - baseCoverWidthPx
        rotationY = -pose.absYawDeg
    }
}

/** 退场飞行走到 [flight]（0..1，弹簧可能略超过 1）时，书架上真正的书该有多显现。 */
internal fun shelfCatalogHandoffAlpha(flight: Float, start: Float = CATALOG_HANDOFF_START): Float {
    val x = ((flight - start) / (1f - start).coerceAtLeast(0.001f)).coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

/**
 * 书架上真正的书开始浮现的飞行进度。固定从 92% 起浮现时，飞得远 / 形变大的书（书脊变封面，宽度要长几百 px）此刻离落点还差一截，
 * 浮现的真书与还在飞的那张封面是两张错开的图，叠出重影，要等弹簧收完才重合。改成按「飞行还剩的像素」定：
 * 剩余距离降到 [residualPx] 以内才开始浮现，最早仍是 92%（近距离的书不变），最晚留 [HANDOFF_MIN_REMAINING] 的行程。
 */
internal fun shelfCatalogHandoffStartFor(travelPx: Float, residualPx: Float): Float {
    if (!(travelPx > 0f)) return CATALOG_HANDOFF_START
    val remaining = (residualPx / travelPx).coerceIn(HANDOFF_MIN_REMAINING, 1f - CATALOG_HANDOFF_START)
    return 1f - remaining
}

/** 这一队飞行里最「远」的一本（位置、高、封面宽的最大变化量，含错峰延迟拉长的部分）决定交接的起点。 */
internal fun shelfCatalogHandoffStart(troupe: List<ShelfCatalogBookFlight>, density: Float): Float {
    var worst = 0f
    for (flight in troupe) {
        if (flight.fadeInPlace) continue
        val from = shelfCatalogBookPose(0f, flight)
        val to = shelfCatalogBookPose(1f, flight)
        // 位置：端点间的直线距离，再加上飞行弧线在终点附近的残余——弧线是 arcLift * sin(π t)，t 接近 1 时约为 arcLift * π * (1 - t)，
        // 与直线剩余同比例收敛，端点很近但弧线较高的飞行（普通关闭的 arcLiftPx）不能当成短行程
        val travel = maxOf(
            hypot(
                from.spineCenterX - to.spineCenterX,
                abs(from.spineCenterY - to.spineCenterY) + PI.toFloat() * flight.arcLiftPx,
            ),
            abs(from.spineHeight - to.spineHeight),
            abs(from.coverWidth - to.coverWidth),
        )
        val span = (1f - flight.delayFraction.coerceIn(0f, 0.4f)).coerceAtLeast(0.1f)
        worst = maxOf(worst, travel / span)
    }
    return shelfCatalogHandoffStartFor(worst, HANDOFF_RESIDUAL_DP * density)
}

internal fun stageRecedeScale(progress: Float): Float = 1f - STAGE_RECEDE_SCALE_DROP * progress

internal const val STAGE_RECEDE_SCALE_DROP = 0.07f
internal const val STAGE_RECEDE_PIVOT_Y = 0.55f
internal const val STAGE_RECEDE_SHIFT_DP = 18f
internal const val CHROME_RECEDE_SHIFT_DP = 24f
internal const val HEADER_ENTRANCE_SHIFT_DP = 20f
internal const val EARLY_CASCADE_GATE = 0.08f
internal const val CATALOG_CASCADE_STEP = 0.036f
internal const val CATALOG_CASCADE_MAX_DELAY = 0.24f
internal const val CATALOG_FLIGHT_STAGGER = 0.024f
internal const val CATALOG_PICK_STAGGER = 0.028f
internal const val CATALOG_FLIGHT_MAX_DELAY = 0.18f
internal const val CATALOG_PULL_DISMISS_DP = 110f
internal const val CATALOG_PULL_MAX_DP = 130f

internal const val ENTER_WAIT_SLOT_MS = 140L
internal const val EXIT_WAIT_ALIGN_MS = 180L
internal const val EXIT_WAIT_ORIGIN_MS = 120L
/** 飞行的书走到全程的这一比例之后，书架上真正的书开始浮现（到 1 时完全显现）。 */
internal const val CATALOG_HANDOFF_START = 0.92f
internal const val CATALOG_HANDOFF_MS = 80
/** 真书浮现时飞行的书离落点最多还差多少（dp），再多就是两张错开的图叠在一起。 */
internal const val HANDOFF_RESIDUAL_DP = 1.5f
internal const val HANDOFF_MIN_REMAINING = 0.003f
internal const val CATALOG_EXIT_FADE_MS = 140

internal val CATALOG_ENTER_SPRING = MotionSprings.response<Float>(0.68f, 0.88f, 0.0005f)
internal val CATALOG_FLIGHT_ENTER_SPRING = MotionSprings.response<Float>(0.72f, 0.88f, 0.0005f)
internal val CATALOG_PICK_SPRING = MotionSprings.response<Float>(0.64f, 0.90f, 0.0005f)
internal val CATALOG_EXIT_SPRING = MotionSprings.response<Float>(0.58f, 0.90f, 0.0005f)
internal const val MORPH_STAGGER = 0.012f
internal const val MORPH_MAX_DELAY = 0.2f
internal const val MORPH_ARC = 0.05f
internal const val MORPH_WAIT_FRAMES = 12
internal const val MORPH_WARMUP_FRAMES = 3
internal val MORPH_SPRING = MotionSprings.response<Float>(0.72f, 0.92f, 0.0005f)
internal val CATALOG_INTERRUPT_SPRING = MotionSprings.response<Float>(0.16f, 1f, 0.0005f)
internal const val CATALOG_INTERRUPT_HANDOFF_MS = 40

/** 与 `GameShelfMotion.SIZE_VARIANCE` 同步，保持书架主视图与藏书阁同一本书的高矮倾向一致。 */
internal const val MAIN_SHELF_SIZE_VARIANCE = 0.045f
internal const val SPINE_HEIGHT_VARIANCE = 0.12f
internal const val COVER_HEIGHT_VARIANCE = 0.055f
internal const val SPINE_MIN_THICKNESS_FACTOR = 0.88f
internal const val SPINE_MAX_THICKNESS_FACTOR = 1.12f
internal const val SPINE_WIDTH_TO_HEIGHT_RATIO = 0.177f
internal const val SPINE_MIN_GAP_DP = 1.0f
internal const val SPINE_MAX_GAP_DP = 4.0f
internal val VERTICAL_SPINE_NOMINAL_GAP = 2.5.dp
internal val CABINET_STILE_WIDTH = 3.dp
internal val CABINET_INTERIOR_INSET = 10.dp
internal val SPINE_MIN_HEIGHT = 156.dp
internal val SPINE_MAX_HEIGHT = 192.dp
internal const val SPINE_HEIGHT_TO_CABINET_RATIO = 0.48f
internal const val SPINE_RECESS_SHARE = 0.20f
internal const val SPINE_RECESS_MIN_LIFT_DP = 1.2f
internal const val SPINE_RECESS_MAX_LIFT_DP = 2.4f
internal const val SPINE_RECESS_MIN_SHADE = 0.06f
internal const val SPINE_RECESS_MAX_SHADE = 0.10f
internal const val SPINE_GAP_SALT = 0x51a7b319
internal const val SPINE_RECESS_SALT = 0x2c9e4d7b
internal const val FNV1A_OFFSET_BASIS = -2128831035
internal const val FNV1A_PRIME = 16777619
internal const val MURMUR_C1 = -2048144789
internal const val MURMUR_C2 = -1028477387

/**
 * [disabled] 时把这一层的布局大小报成 0（内容照常按原约束测量、摆在原位、照常绘制）。
 *
 * 只改布局尺寸，**不能**让触摸穿透：命中测试只按「带触摸输入的节点」自己的范围判断，零尺寸的父节点拦不住（也放不过）子孙节点，
 * 里面的可点 / 可滚动控件照样被命中；要让下层页面收到触摸，这一层里的控件需要自己停止响应。
 */
