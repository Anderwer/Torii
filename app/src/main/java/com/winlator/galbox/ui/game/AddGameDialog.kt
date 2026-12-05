package com.winlator.galbox.ui.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.winlator.R
import com.winlator.galbox.theme.DialogItemSurface
import com.winlator.galbox.ui.common.AppAlertDialog
import com.winlator.galbox.ui.common.AppNavItem
import com.winlator.galbox.ui.common.DialogTextButton
import com.winlator.galbox.ui.common.motion.ProvideEntrance
import com.winlator.galbox.ui.common.motion.skipEntranceOnDrag
import com.winlator.galbox.ui.common.motion.staggeredEntrance

/**
 * 「添加游戏」弹窗（游戏页顶栏 ＋ 入口）。移植自 Tyranor `ui/game/AddGameDialog.kt`。
 *
 * 原版分「添加电脑游戏 / 添加安卓游戏」两支；Galbox 只能跑 Windows exe，
 * 安卓那一支（从已安装应用里挑）在这里没有任何落点，已删除，只留电脑游戏。
 */
@Composable
internal fun AddGameDialog(
    onDismiss: () -> Unit,
    onAddPc: () -> Unit,
) {
    // 点分支入口后本弹窗先沉下退场，再挂载选择目录（一出一进，不瞬间替换）
    val exitHandle = rememberGameDialogExitHandle()
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(R.string.game_add_dialog_title),
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            ProvideEntrance {
                Column(
                    modifier = Modifier.fillMaxWidth().skipEntranceOnDrag(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AppNavItem(
                        modifier = Modifier.staggeredEntrance(0),
                        title = stringResource(R.string.game_add_pc),
                        summary = stringResource(R.string.game_add_pc_summary),
                        leadingIcon = R.drawable.ic_sheet_pc,
                        containerColor = DialogItemSurface,
                        indication = null,
                        onClick = { exitHandle.closeThen(onAddPc) },
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            exitHandle.capture()
            DialogTextButton(
                text = stringResource(R.string.common_cancel),
                onClick = onDismiss,
            )
        },
    )
}