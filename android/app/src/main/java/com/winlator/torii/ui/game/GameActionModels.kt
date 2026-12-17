package com.winlator.torii.ui.game

import androidx.compose.ui.graphics.Color

/** 一条游戏操作（操作抽屉使用）。 */
internal data class GameActionItem(
    val key: String,
    val title: String,
    val summary: String? = null,
    val icon: Int,
    val iconTint: Color? = null,
    val onClick: () -> Unit,
)

/** 一个游戏的全部操作，交给宿主去摆。 */
internal class GameActionsUi(
    val launchFile: GameActionItem?,
    val items: List<GameActionItem>,
    val launch: () -> Unit,
    val perform: (GameActionItem) -> Unit,
)
