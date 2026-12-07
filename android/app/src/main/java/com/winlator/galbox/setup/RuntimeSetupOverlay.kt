package com.winlator.galbox.setup

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import com.winlator.galbox.theme.TyranorNextTheme
import com.winlator.galbox.ui.common.AppAlertDialog
import com.winlator.galbox.ui.common.DialogTextButton
import com.winlator.galbox.ui.common.MotionLinearProgressIndicator
import kotlinx.coroutines.flow.MutableStateFlow

/** 首次配置进度界面的状态。 */
internal data class SetupState(
    val visible: Boolean = false,
    val title: String = "",
    val stage: String = "",
    val percent: Int = 0,
    val error: String? = null,
)

/**
 * 首次配置的进度界面。
 *
 * <p>原来用 `PreloaderDialog`（系统主题 + 一个转圈的大圆环），在浅色界面上很突兀，
 * 文字一长还会被截成「…」。这里换成应用自己的 Miuix 风格弹窗：标题居中、细进度条、百分比单独一行，
 * 阶段文字可以换行不溢出。
 *
 * <p>状态放在 `MutableStateFlow` 里，Java 侧只调用 [show] / [stage] / [percent] / [fail] / [close]。
 */
object RuntimeSetupUi {
    private val state = MutableStateFlow(SetupState())
    private var onCancel: Runnable? = null
    private var onRetry: Runnable? = null

    /** 把进度层挂到 Activity 的内容根上；重复调用不会叠加。 */
    @JvmStatic
    fun attach(activity: Activity) {
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        if (root.findViewWithTag<View>("torii-runtime-setup") != null) return

        val view = ComposeView(activity).apply {
            tag = "torii-runtime-setup"
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setContent {
                val current by state.collectAsState()
                if (current.visible) {
                    TyranorNextTheme {
                        SetupDialog(
                            state = current,
                            onCancel = { onCancel?.run() },
                            onRetry = { onRetry?.run() },
                        )
                    }
                }
            }
        }
        root.addView(view)
    }

    @JvmStatic
    fun show(title: String, stage: String, cancel: Runnable, retry: Runnable) {
        onCancel = cancel
        onRetry = retry
        state.value = SetupState(visible = true, title = title, stage = stage)
    }

    @JvmStatic
    fun stage(text: String) {
        val current = state.value
        if (!current.visible) return
        state.value = current.copy(stage = text)
    }

    @JvmStatic
    @JvmOverloads
    fun percent(value: Int, stage: String? = null) {
        val current = state.value
        if (!current.visible) return
        state.value = current.copy(percent = value.coerceIn(0, 100), stage = stage ?: current.stage)
    }

    @JvmStatic
    fun fail(message: String) {
        val current = state.value
        if (!current.visible) return
        state.value = current.copy(error = message)
    }

    @JvmStatic
    fun close() {
        state.value = SetupState()
        onCancel = null
        onRetry = null
    }
}

@Composable
private fun SetupDialog(
    state: SetupState,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
) {
    AppAlertDialog(
        onDismissRequest = { if (state.error != null) onCancel() },
        dismissEnabled = state.error != null,
        title = {
            Text(
                text = state.title,
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    text = state.error ?: state.stage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.error != null) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.error == null) {
                    Spacer(Modifier.height(16.dp))
                    MotionLinearProgressIndicator(
                        progress = state.percent / 100f,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "${state.percent}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 2.dp),
                    )
                }
            }
        },
        confirmButton = {
            DialogTextButton(onClick = onCancel, text = "取消")
        },
        dismissButton = if (state.error != null) {
            {
                DialogTextButton(onClick = onRetry, text = "重试")
            }
        } else null,
    )
}
