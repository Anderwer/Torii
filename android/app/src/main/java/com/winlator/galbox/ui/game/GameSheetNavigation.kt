package com.winlator.galbox.ui.game

import android.content.Context
import androidx.lifecycle.LifecycleOwner
import com.winlator.galbox.core.game.model.ScanGame
import com.winlator.galbox.ui.common.motion.MotionSheetController

/**
 * 底部操作抽屉作为「游戏操作宿主」的口径（移植自 Tyranor `ui/game/GameSheetNavigation.kt`）。
 *
 * Tyranor 的详情项（存档管理 / 在线补丁 / 引擎设置）在 Galbox 里只有「启动文件」这一项有意义，
 * 所以 [openDetail] 直接收掉抽屉；其余交互口径与 Tyranor 一致。
 */
internal class GameSheetNavigation(
    private val motion: MotionSheetController,
    @Suppress("UNUSED_PARAMETER") private val owner: LifecycleOwner,
    @Suppress("UNUSED_PARAMETER") private val context: Context,
    @Suppress("UNUSED_PARAMETER") private val game: ScanGame,
    private val onDismiss: () -> Unit,
    private val onEngineSettings: () -> Unit,
) : GameActionsHost {

    override fun interact(): Boolean = !motion.leaving

    override val leaving: Boolean get() = motion.leaving

    override val presentsDetailsInLeaf: Boolean = false

    override fun openDetail(destination: GameDetailDestination) {
        onEngineSettings()
    }

    override fun onGameLaunched() = onDismiss()

    override fun close() = onDismiss()
}