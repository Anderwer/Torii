package com.winlator.galbox.core.game.storage

import android.content.Context
import com.winlator.container.ContainerManager
import com.winlator.galbox.GalboxGame
import com.winlator.galbox.GalboxLibrary
import com.winlator.galbox.core.game.model.ScanGame
import com.winlator.galbox.ui.toScanGame
import java.io.File

/**
 * 游戏库门面（Galbox 版）。
 *
 * Tyranor 这里是 Room 数据库：`loadGames` 查表、`updateGameCoverMetadata` 单行原子更新、
 * `bindingRevision` 维护逐源绑定版本以便并发刮削时判断「这条是否已被别人改过」。
 *
 * Galbox 的库是文件系统（`C:\Galgame\<名字>` 目录 + Desktop 下的 `.desktop`），所以：
 * - [loadGames] 扫容器读快捷方式；
 * - [updateGameCoverMetadata] 把新封面写成图标文件并改写 `.desktop`，再回读一次；
 * - 绑定版本（VNDB/Bangumi/…）在 Galbox 没有持久化位置，恒为 0，
 *   并发冲突判断因此永远「未变化」——单机单人场景下没有实际影响。
 */
object GameLibraryFacade {

    data class BindingRevisionSnapshot(
        val vndb: Long = 0L,
        val bangumi: Long = 0L,
        val hikarinagi: Long = 0L,
        val nextmoe: Long = 0L,
    )

    fun loadGames(context: Context): List<ScanGame> = runCatching {
        val manager = ContainerManager(context.applicationContext)
        GalboxLibrary.listAll(manager.getContainers()).mapNotNull {
            runCatching { it.toScanGame() }.getOrNull()
        }
    }.getOrDefault(emptyList())

    fun loadGamesWithBindingRevisions(
        context: Context,
        games: List<ScanGame>?,
    ): Pair<List<ScanGame>, Map<String, BindingRevisionSnapshot>> {
        val resolved = games ?: loadGames(context)
        return resolved to resolved.associate { it.uri to bindingRevision(it.uri) }
    }

    fun bindingRevision(@Suppress("UNUSED_PARAMETER") uri: String): BindingRevisionSnapshot =
        BindingRevisionSnapshot()

    fun notifyGamesChanged() = Unit

    /** 对单个游戏做一次「读-改-写」，成功后返回落库后的最新行。 */
    fun updateGameCoverMetadata(
        context: Context,
        uri: String,
        transform: (ScanGame) -> ScanGame?,
    ): ScanGame? = runCatching {
        val galboxGame = findGame(context, uri)
        if (galboxGame == null) {
            null
        } else {
            val current = galboxGame.toScanGame()
            val updated = transform(current)
            when {
                updated == null -> null
                updated.coverUri == current.coverUri -> current
                installCover(context, galboxGame, updated.coverUri) ->
                    findGame(context, uri)?.toScanGame()
                else -> null
            }
        }
    }.getOrNull()

    fun updateGameCoverMetadataWithRevisions(
        context: Context,
        uri: String,
        transform: (ScanGame) -> ScanGame?,
    ): Pair<ScanGame?, BindingRevisionSnapshot> {
        val persisted = updateGameCoverMetadata(context, uri, transform)
        return persisted to bindingRevision(uri)
    }

    // ------------------------------------------------------------------ 内部

    private fun findGame(context: Context, uri: String): GalboxGame? = runCatching {
        val manager = ContainerManager(context.applicationContext)
        GalboxLibrary.listAll(manager.getContainers()).firstOrNull { it.shortcutPath() == uri }
    }.getOrNull()

    /**
     * 把任意图片装成这个游戏的封面：解码 → 居中裁 3:4 → 512×683 → PNG，
     * 再交给 [GalboxLibrary.setCustomCover] 写图标目录并改写 `.desktop`。
     */
    private fun installCover(context: Context, game: GalboxGame, coverUri: String?): Boolean {
        if (coverUri.isNullOrBlank()) return false
        val png = decodeSquareCover(context, coverUri) ?: return false
        return runCatching {
            GalboxLibrary.setCustomCover(game.container, game, png)
        }.getOrDefault(false)
    }

    private fun decodeSquareCover(context: Context, coverUri: String): File? = runCatching {
        val stream = {
            if (coverUri.startsWith("content://")) {
                context.contentResolver.openInputStream(android.net.Uri.parse(coverUri))
            } else {
                File(android.net.Uri.parse(coverUri).path ?: coverUri).inputStream()
            }
        }

        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        stream()?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 2048 || bounds.outHeight / (sample * 2) >= 2048) {
            sample *= 2
        }
        val source = stream()?.use {
            android.graphics.BitmapFactory.decodeStream(
                it,
                null,
                android.graphics.BitmapFactory.Options().apply { inSampleSize = sample },
            )
        } ?: return null

        val w = source.width
        val h = source.height
        val target = 3f / 4f
        val cropW: Int
        val cropH: Int
        if (w / h.toFloat() > target) {
            cropH = h
            cropW = Math.round(h * target)
        } else {
            cropW = w
            cropH = Math.round(w / target)
        }
        val cropped = android.graphics.Bitmap.createBitmap(
            source, (w - cropW) / 2, (h - cropH) / 2, cropW, cropH,
        )
        val scaled = android.graphics.Bitmap.createScaledBitmap(cropped, 512, 683, true)
        val out = File(context.cacheDir, "galbox_cover_import.png")
        java.io.FileOutputStream(out).use {
            scaled.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        // 空文件绝不能当成封面用：宁可失败让上层保留原封面
        out.takeIf { it.length() > 0L }
    }.getOrNull()
}