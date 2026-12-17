package com.winlator.torii.core.game.storage

import android.content.Context
import com.winlator.torii.ToriiGame
import com.winlator.torii.core.game.GameDisplayNameStore
import com.winlator.torii.core.game.model.ScanGame

/**
 * Torii 的游戏条目 → 游戏库认的 [ScanGame]。
 *
 * Tyranor 的 ScanGame 带着引擎、封面 URI、在线绑定等字段；Torii 的游戏是 Winlator 容器里的
 * PC exe，引擎由 ToriiEngineDetector 按目录特征识别并缓存在 `.desktop` 的 toriiEngine 里
 * （认不出来时回退 PC）；封面就是导入时落下的 `.ico`/PNG 图标文件。
 *
 * [context] 用来解析用户自定义的显示名（可写中文）：磁盘上的目录名保持原样，
 * 只有界面上的名字被覆盖。
 */
fun ToriiGame.toScanGame(context: Context? = null): ScanGame = ScanGame(
    title = context?.let { GameDisplayNameStore.get(it, shortcutPath()) } ?: title,
    uri = shortcutPath(),
    engine = engine,
    launchTarget = exeRel(),
    coverUri = iconFile?.absolutePath,
    metadataTitle = null,
    openTime = lastPlayed,
)
