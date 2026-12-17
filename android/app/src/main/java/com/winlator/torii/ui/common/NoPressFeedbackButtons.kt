package com.winlator.torii.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.winlator.torii.theme.AppComponentShape
import com.winlator.torii.ui.common.motion.pressSquish
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.draw.drawBehind
import com.winlator.torii.ui.common.motion.MotionMode
import com.winlator.torii.ui.common.motion.MotionTokens

/**
 * 页内无按压反馈按钮（配合 AGENTS.md「弹窗点击反馈统一规范」的同一意图）。
 *
 * `AppScreenScaffold` 的 `WithoutPressIndication` 只影响走 `LocalIndication` 的组件；
 * Material3 的 `Button` / `TextButton` 内部显式使用 `ripple()`，不经过 `LocalIndication`，
 * 因此页内需要「无按压反馈」的按钮必须使用本文件组件（`indication = null`）。
 */

/** 页内与弹窗文本按钮共用文字过渡、按压反馈与点击区域；各自决定颜色、留白和点击动作。 */
@Composable
internal fun NoRippleActionText(
    text: String,
    modifier: Modifier,
    enabled: Boolean,
    targetColor: Color,
    verticalPadding: Dp,
    colorLabel: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val textStyle = MaterialTheme.typography.bodyMedium
    val animatedColor = if (MotionMode.enhanced) {
        animateColorAsState(targetColor, MotionTokens.fadeIn(), label = colorLabel)
    } else null
    BasicText(
        text = text,
        style = textStyle.copy(textAlign = TextAlign.Center),
        // 可用 ↔ 不可用：「增强」档文字颜色弹簧淡变，「普通」档直接切换
        color = { animatedColor?.value ?: targetColor },
        modifier = modifier
            .pressSquish(enabled = enabled, refuse = true)
            .clip(AppComponentShape)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = verticalPadding),
    )
}

/**
 * 页内填充按钮：无涟漪/按压效果。
 * [tonal] = true 时为浅色底（[fillColor] 的 14%）+ 同色文字。
 */
@Composable
fun NoRippleButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tonal: Boolean = false,
    leadingIcon: Painter? = null,
    iconContentDescription: String? = null,
    fillColor: Color = MaterialTheme.colorScheme.primary,
    maxLines: Int = 1,
    onClick: () -> Unit,
) {
    val container = when {
        tonal && enabled -> fillColor.copy(alpha = 0.14f)
        tonal -> fillColor.copy(alpha = 0.07f)
        enabled -> fillColor
        else -> fillColor.copy(alpha = 0.38f)
    }
    val targetContentColor = when {
        tonal && enabled -> fillColor
        tonal -> fillColor.copy(alpha = 0.38f)
        else -> Color.White
    }
    val enhanced = MotionMode.enhanced
    // 可用 ↔ 不可用、实底 ↔ 浅底：「增强」档底色弹簧淡变（在绘制阶段读取，不逐帧重组），「普通」档直接切换
    val animatedContainer = if (enhanced) {
        animateColorAsState(container, MotionTokens.fadeIn(), label = "noRippleButtonContainer")
    } else {
        null
    }
    val animatedContent = if (enhanced) {
        animateColorAsState(targetContentColor, MotionTokens.fadeIn(), label = "noRippleButtonContent")
    } else null
    Row(
        modifier = modifier
            .pressSquish(enabled = enabled, refuse = true)
            .clip(AppComponentShape)
            .then(
                if (animatedContainer != null) {
                    Modifier.drawBehind { drawRect(animatedContainer.value) }
                } else {
                    Modifier.background(container)
                },
            )
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leadingIcon?.let { painter ->
            val tinted = if (animatedContent == null) painter else remember(painter, animatedContent) {
                object : Painter() {
                    override val intrinsicSize: Size get() = painter.intrinsicSize

                    override fun DrawScope.onDraw() {
                        with(painter) { draw(size, colorFilter = ColorFilter.tint(animatedContent.value)) }
                    }
                }
            }
            Icon(
                painter = tinted,
                contentDescription = iconContentDescription,
                tint = if (animatedContent == null) targetContentColor else Color.Unspecified,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        BasicText(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = { animatedContent?.value ?: targetContentColor },
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
