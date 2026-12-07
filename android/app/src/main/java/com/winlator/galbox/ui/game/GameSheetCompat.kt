package com.winlator.galbox.ui.game

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.winlator.R
import com.winlator.galbox.ui.common.TopBarIcon
import com.winlator.galbox.ui.common.motion.staggeredEntrance

/** 顶栏的筛选按钮（带「已启用」小红点），移植自 Tyranor `ui/game/GameScreen.kt`。 */
@Composable
internal fun GameFilterActionIcon(
    isActive: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(contentAlignment = Alignment.TopEnd) {
        TopBarIcon(
            painterResource(R.drawable.ic_game_filter),
            stringResource(R.string.game_filter_content_description),
            MaterialTheme.colorScheme.primary,
            stateDescription = if (isActive) stringResource(R.string.game_filter_state_active) else null,
            enabled = enabled,
            onClick = onClick,
        )
        if (isActive) {
            Box(
                Modifier
                    .padding(top = 1.dp, end = 1.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .padding(3.dp),
            )
        }
    }
}

/** 操作抽屉条目的入场（移植自 Tyranor `ui/game/GameSheetNavigation.kt`）。 */
internal fun Modifier.gameSheetEntrance(order: Int): Modifier =
    staggeredEntrance(order, distance = 14.dp, stepMillis = 16L)
/** 封面文件是否已经落地（Tyranor 用 CoverAvailability 记账，Galbox 直接看文件在不在）。 */
internal fun isCoverKnown(coverUri: String?): Boolean {
    if (coverUri.isNullOrBlank()) return false
    // 0 字节的图标文件（下载/转换中途失败会留下）不能算「已有封面」，
    // 否则卡片会既解不出图、又被当作有封面而不显示占位文字，最后是一块空底色。
    return runCatching {
        val file = java.io.File(coverUri)
        file.isFile && file.length() > 0L
    }.getOrDefault(false)
}
