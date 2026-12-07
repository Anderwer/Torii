package com.winlator.galbox.core.game.scan

import android.content.Context
import android.net.Uri
import com.winlator.container.Container
import com.winlator.container.ContainerManager
import com.winlator.galbox.GalboxLibrary
import com.winlator.galbox.core.game.model.ScanGame
import java.io.File

/**
 * 扫描器的替身：只保留封面管线需要的那一条「本地封面发现」。
 *
 * Tyranor 在游戏根的**直接子文件**里按固定优先级找现成封面图；Galbox 的游戏目录是
 * `C:\Galgame\<名字>`，规则完全一样，所以直接照抄那张表。
 */
object EngineScanner {
    private val LOCAL_COVER_NAMES = listOf(
        "cover.jpg",
        "cover.png",
        "cover.webp",
        "cover.jpeg",
        "cover.bmp",
        "icon.png",
    )

    fun applyLocalCover(context: Context, game: ScanGame): ScanGame {
        if (!game.coverUri.isNullOrBlank()) return game
        val dir = resolveGameDir(context, game.uri) ?: return game
        val cover = LOCAL_COVER_NAMES.firstNotNullOfOrNull { expected ->
            dir.listFiles()
                ?.firstOrNull { it.isFile && it.name.equals(expected, ignoreCase = true) }
                ?.let { Uri.fromFile(it).toString() }
        } ?: return game
        return game.copy(coverUri = cover, coverSource = "local")
    }

    /** 从 `.desktop` 路径反查 `C:\Galgame\<名字>` 目录。 */
    private fun resolveGameDir(context: Context, gameUri: String): File? {
        val shortcut = runCatching { File(Uri.parse(gameUri).path ?: return null) }.getOrNull()
            ?: return null
        if (shortcut.extension != "desktop") return null
        val name = shortcut.nameWithoutExtension
        val manager = ContainerManager(context)
        val container: Container = manager.getContainers().firstOrNull { candidate ->
            runCatching { shortcut.canonicalPath.startsWith(candidate.getRootDir().canonicalPath) }
                .getOrDefault(false)
        } ?: return null
        return GalboxLibrary.gameDir(container, name)
    }
}