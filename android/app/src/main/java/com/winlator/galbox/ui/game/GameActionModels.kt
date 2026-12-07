package com.winlator.galbox.ui.game

import androidx.compose.ui.graphics.Color

/**
 * 游戏操作条目的展开方式（移植自 Tyranor `ui/game/GameScreen.kt`）。
 * - [Dialog]：点了弹对话框；
 * - [Detail]：二级详情页；
 * - [Inline]：就地执行。
 */
internal enum class GameActionKind {
    Dialog,
    Detail,
    Inline,
}

/** 一条游戏操作（操作抽屉与翻开的书共用）。 */
internal data class GameActionItem(
    val key: String,
    val title: String,
    val summary: String? = null,
    val icon: Int,
    val kind: GameActionKind = GameActionKind.Inline,
    val iconTint: Color? = null,
    val trailingText: String? = null,
    val abandonsLaunch: Boolean = true,
    val onClick: () -> Unit,
) {
    fun showArrow(detailsInLeaf: Boolean): Boolean =
        kind == GameActionKind.Detail && !detailsInLeaf

    fun opensBookLeaf(detailsInLeaf: Boolean): Boolean =
        kind == GameActionKind.Dialog || (kind == GameActionKind.Detail && detailsInLeaf)
}

/** 一个游戏的全部操作，交给宿主去摆。 */
internal class GameActionsUi(
    val launchFile: GameActionItem?,
    val items: List<GameActionItem>,
    val presentsDetailsInLeaf: Boolean,
    val launch: () -> Unit,
    val perform: (GameActionItem) -> Unit,
)

/** 二级详情页。Galbox 只保留「启动文件」这类就地操作，这里保留枚举以兼容书架的结构。 */
internal enum class GameDetailDestination {
    SaveManagement,
    OnlinePatch,
    EngineSettings,
}