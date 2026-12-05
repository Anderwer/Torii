package com.winlator.galbox.ui

import com.winlator.galbox.GalboxGame
import com.winlator.galbox.core.engine.EngineType
import com.winlator.galbox.core.game.model.ScanGame

/**
 * Galbox 的游戏条目 → 书架认的 [ScanGame]。
 *
 * Tyranor 的 ScanGame 带着引擎、封面 URI、在线绑定等字段；Galbox 的游戏是 Winlator 容器里的
 * PC exe，所以引擎固定 [EngineType.PC]，封面就是导入时落下的 `.ico`/PNG 图标文件。
 */
fun GalboxGame.toScanGame(): ScanGame = ScanGame(
    title = title,
    uri = shortcutPath(),
    engine = EngineType.PC,
    launchTarget = exeRel(),
    coverUri = iconFile?.absolutePath,
    metadataTitle = null,
    openTime = lastPlayed,
)