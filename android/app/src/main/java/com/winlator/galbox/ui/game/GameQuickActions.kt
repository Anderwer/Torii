package com.winlator.galbox.ui.game

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.winlator.R
import com.winlator.galbox.core.game.model.ScanGame
import com.winlator.galbox.theme.SecondaryTextColor
import com.winlator.galbox.theme.ShelfCardSurface
import com.winlator.galbox.theme.TextColor

/**
 * 卡片/书本里的快捷操作控制器。保留 Tyranor 的对外形状，
 * 内部只实现 Galbox 真有的三件事：重命名、移出游戏库、（占位的）封面与快捷方式。
 *
 * 抖动反馈复用 `GameDialogMotion.kt` 里移植过来的 [QuickActionFeedback]。
 */
internal class GameQuickActionsController(
    val feedback: QuickActionFeedback,
    val shownQuickLaunched: Boolean,
    val shortcutRequestInFlight: Boolean,
    private val pickCoverAction: () -> Unit,
    private val toggleQuickLaunchAction: () -> Unit,
    private val addDesktopShortcutAction: () -> Unit,
    private val openRenameAction: () -> Unit,
    private val openDeleteAction: () -> Unit,
    private val hostDialogs: @Composable () -> Unit,
) {
    fun pickCover() = pickCoverAction()
    fun toggleQuickLaunch() = toggleQuickLaunchAction()
    fun addDesktopShortcut() = addDesktopShortcutAction()
    fun openRename() = openRenameAction()
    fun openDelete() = openDeleteAction()

    @Composable
    fun HostDialogs() = hostDialogs()
}

@Composable
internal fun rememberGameQuickActionsController(
    game: ScanGame,
    quickLaunched: Boolean,
    closeOnQuickAction: Boolean,
    onDismiss: () -> Unit,
    onGameUpdated: (ScanGame) -> Unit,
    onGameCoverUpdated: (ScanGame) -> Unit = onGameUpdated,
    onGameRenamed: ((String, String) -> Unit)? = null,
    onDeleteGame: () -> Unit,
    onQuickLaunchToggle: () -> Boolean,
    canInteract: () -> Boolean = { true },
    onShortcutCropOpened: () -> Unit = {},
): GameQuickActionsController {
    val feedback = remember(game.uri) { QuickActionFeedback() }
    var showRename by remember(game.uri) { mutableStateOf(false) }
    var showDelete by remember(game.uri) { mutableStateOf(false) }
    var renameText by remember(game.uri) { mutableStateOf(game.title) }

    fun finish() {
        if (closeOnQuickAction) onDismiss()
    }

    return remember(game.uri) {
        GameQuickActionsController(
            feedback = feedback,
            shownQuickLaunched = quickLaunched,
            shortcutRequestInFlight = false,
            pickCoverAction = { },
            toggleQuickLaunchAction = { onQuickLaunchToggle() },
            addDesktopShortcutAction = { onShortcutCropOpened() },
            openRenameAction = { if (canInteract()) showRename = true },
            openDeleteAction = { if (canInteract()) showDelete = true },
            hostDialogs = {
                if (showRename) {
                    AlertDialog(
                        onDismissRequest = { showRename = false },
                        title = { Text(stringResource(R.string.galbox_rename), color = TextColor) },
                        text = {
                            Column {
                                OutlinedTextField(
                                    value = renameText,
                                    onValueChange = { renameText = it },
                                    singleLine = true,
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                showRename = false
                                onGameRenamed?.invoke(game.uri, renameText)
                                finish()
                            }) { Text(stringResource(R.string.galbox_ok), color = TextColor) }
                        },
                        dismissButton = {
                            TextButton(onClick = { showRename = false }) {
                                Text(stringResource(R.string.galbox_cancel), color = SecondaryTextColor)
                            }
                        },
                        containerColor = ShelfCardSurface,
                        shape = RoundedCornerShape(20.dp),
                    )
                }
                if (showDelete) {
                    AlertDialog(
                        onDismissRequest = { showDelete = false },
                        title = { Text(stringResource(R.string.galbox_remove), color = TextColor) },
                        text = { Text(game.title, color = SecondaryTextColor) },
                        confirmButton = {
                            TextButton(onClick = {
                                showDelete = false
                                onDeleteGame()
                                finish()
                            }) { Text(stringResource(R.string.galbox_remove), color = TextColor) }
                        },
                        dismissButton = {
                            TextButton(onClick = { showDelete = false }) {
                                Text(stringResource(R.string.galbox_cancel), color = SecondaryTextColor)
                            }
                        },
                        containerColor = ShelfCardSurface,
                        shape = RoundedCornerShape(20.dp),
                    )
                }
            },
        )
    }
}