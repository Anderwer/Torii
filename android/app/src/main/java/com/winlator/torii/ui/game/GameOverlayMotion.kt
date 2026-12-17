package com.winlator.torii.ui.game

import android.util.Log
import android.view.Window
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.winlator.torii.theme.AppComponentShape
import com.winlator.torii.ui.common.motion.MotionMode
import com.winlator.torii.ui.common.motion.MotionTokens
import com.winlator.torii.ui.common.motion.dialogScrimAlpha
import com.winlator.torii.ui.common.motion.nestedPanelDim
import com.winlator.torii.ui.common.motion.passThroughTouches
import com.winlator.torii.ui.common.motion.releaseDialogDim
import com.winlator.torii.ui.common.motion.syncDialogWindow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class GameOverlayTracks(enhanced: Boolean) {
    val panel = Animatable(if (enhanced) 0f else 1f)
    val dim = Animatable(if (enhanced) 0f else 1f)
    var window: Window? = null
    var closing by mutableStateOf(false)
    var actionDelivered = false
    var pendingDismissAction: (() -> Unit)? = null

    /** 弹窗窗口自己的焦点管理器：Dialog 内容是独立的 Compose 根，页面层的 LocalFocusManager 管不到它里面的输入框。 */
    var focusManager: FocusManager? = null
}

internal class GameOverlayMotion(
    private val scope: CoroutineScope,
    private val enhanced: Boolean,
    private val tracks: GameOverlayTracks,
) {
    private val panel get() = tracks.panel
    private val dim get() = tracks.dim
    val isClosing: Boolean get() = tracks.closing

    @Composable
    fun BindWindow() {
        tracks.focusManager = LocalFocusManager.current
        val current = syncDialogWindow(
            preserveWindowAnimations = !enhanced,
            scrimAlpha = 0.5f,
        ) { if (enhanced) dim.value else 1f }
        tracks.window = current
        DisposableEffect(current) {
            onDispose {
                current.passThroughTouches()
                current.releaseDialogDim()
            }
        }
        LaunchedEffect(Unit) {
            if (enhanced) {
                launch { dim.animateTo(1f, MotionTokens.fadeIn(0.001f)) }
                panel.animateTo(1f, MotionTokens.surfaceEnter(0.0001f))
            }
        }
    }

    fun releaseWindow() {
        tracks.window.passThroughTouches()
        tracks.window.releaseDialogDim()
    }

    internal fun deliverPendingDismissIfClosing() {
        if (!tracks.closing || tracks.actionDelivered) return
        tracks.actionDelivered = true
        val pending = tracks.pendingDismissAction
        tracks.pendingDismissAction = null
        releaseWindow()
        pending?.invoke()
    }

    /** 输入框的光标水滴柄是独立的 Popup 窗口，不随面板的缩放 / 位移 / 淡出一起走。 */
    private fun releaseInputFocus() = tracks.focusManager?.clearFocus(force = true) ?: Unit

    fun dismiss(action: () -> Unit) {
        if (tracks.closing) return
        tracks.closing = true
        tracks.actionDelivered = false
        tracks.pendingDismissAction = action
        releaseInputFocus()
        if (!enhanced) {
            deliverPendingDismissIfClosing()
            return
        }
        tracks.window.passThroughTouches()
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                launch { dim.animateTo(0f, MotionTokens.fadeOut(0.001f)) }
                panel.animateTo(0f, MotionTokens.surfaceExit(0.001f))
            } finally {
                withContext(NonCancellable) {
                    deliverPendingDismissIfClosing()
                }
            }
        }
    }

    fun panel(modifier: Modifier): Modifier {
        val motion = if (!enhanced) modifier else modifier.graphicsLayer {
            val p = panel.value
            val s = 0.9f + 0.1f * p
            scaleX = s
            scaleY = s
            translationY = (1f - p) * 28.dp.toPx()
            alpha = dim.value.coerceIn(0f, 1f)
        }
        return panelDim(motion)
    }

    fun panelDim(modifier: Modifier): Modifier = modifier.nestedPanelDim(
        window = { tracks.window },
        shape = AppComponentShape,
    )

    fun searchScrim(modifier: Modifier): Modifier = modifier.drawBehind {
        val alpha = tracks.window.dialogScrimAlpha()
        if (alpha > 0f) drawRect(Color.Black.copy(alpha = alpha))
    }
}

@Composable
internal fun rememberGameOverlayMotion(): GameOverlayMotion {
    val enhanced = MotionMode.enhanced
    val scope = rememberCoroutineScope()
    val tracks = remember(enhanced) { GameOverlayTracks(enhanced) }
    return remember(scope, enhanced, tracks) { GameOverlayMotion(scope, enhanced, tracks) }.also { motion ->
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner, motion) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_PAUSE) {
                    try {
                        motion.deliverPendingDismissIfClosing()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        Log.w("GameOverlayMotion", "Overlay dismiss callback failed on pause", failure)
                    }
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
    }
}
