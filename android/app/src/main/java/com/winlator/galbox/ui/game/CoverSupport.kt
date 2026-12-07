package com.winlator.galbox.ui.game

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.winlator.galbox.core.engine.EngineType
import com.winlator.galbox.theme.EthornellCoverColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 引擎 → 封面主色（没有封面时书脊/占位块用的底色）。
 * 逐条照抄 Tyranor `ui/game/GameScreen.kt` 的 `EngineType.coverColor()`。
 */
internal fun EngineType.coverColor(): Color = when (this) {
    EngineType.KIRIKIRI -> Color(0xFF3B5998)
    EngineType.ONS -> Color(0xFF43A047)
    EngineType.TYRANO -> Color(0xFFC6443C)
    EngineType.RPGMAKER -> Color(0xFF8D6E63)
    EngineType.RPG_MV -> Color(0xFF2E7D6E)
    EngineType.RPG_MZ -> Color(0xFF1976D2)
    EngineType.VN -> Color(0xFF8E5A9E)
    EngineType.WEB_OTHER -> Color(0xFF546E7A)
    EngineType.ARTEMIS -> Color(0xFF7E57C2)
    EngineType.SIGLUS -> Color(0xFF00838F)
    EngineType.REALLIVE -> Color(0xFF00695C)
    EngineType.AVG32 -> Color(0xFF8E7CC3)
    EngineType.XSYS35 -> Color(0xFF8B3A5E)
    EngineType.XSYS4 -> Color(0xFF00A176)
    EngineType.UK2 -> Color(0xFF4E6E81)
    EngineType.FVP -> Color(0xFFB05A2A)
    EngineType.CMVS -> Color(0xFF5B4B8A)
    EngineType.ETHORNELL -> EthornellCoverColor
    EngineType.YURIS -> Color(0xFF558B2F)
    EngineType.CATSYSTEM2 -> Color(0xFF6D4C41)
    EngineType.PC -> Color(0xFF455A64)
    EngineType.ANDROID_APP -> Color(0xFF2E7D32)
    EngineType.RENPY -> Color(0xFFE35B84)
    EngineType.RUFFLE -> Color(0xFFC62828)
    EngineType.GODOT3, EngineType.GODOT4 -> Color(0xFF478CBF)
    EngineType.IMPACTO -> Color(0xFFB3123A)
    EngineType.EASYRPG -> Color(0xFF1B7A43)
    EngineType.SHIINARIO -> Color(0xFF5E477E)
    EngineType.RUNTIME_MODULE -> Color(0xFF5C6BC0)
    EngineType.PSP -> Color(0xFF6D4C9F)
    EngineType.NINTENDO_SWITCH -> Color(0xFFD32F2F)
    else -> Color(0xFF546E7A)
}

/** 封面位图的小 LRU，按「档位 + 宽高比 + uri」做 key，与 Tyranor 的缓存语义一致。 */
private object GalboxCoverCache {
    private const val MAX = 128
    private val map = object : LinkedHashMap<String, Bitmap>(MAX, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean = size > MAX
    }

    @Synchronized
    fun get(key: String): Bitmap? = map[key]

    @Synchronized
    fun put(key: String, bitmap: Bitmap) {
        map[key] = bitmap
    }
}

/**
 * 读游戏封面。Galbox 的封面就是快捷方式里的 `.ico`（导入时已转成 PNG 落在 `iconFile`），
 * 所以这里直接按路径解码，未命中时在后台读盘并按档位降采样。
 */
@Composable
internal fun rememberCoverBitmap(
    coverUri: String?,
    tier: CoverDecodeTier = CoverDecodeTier.GRID,
    targetAspect: Float? = null,
): State<ImageBitmap?> {
    val context = LocalContext.current
    val aspect = quantizedCoverAspect(targetAspect ?: tier.defaultAspect)
    val cacheKey = coverUri?.let { tier.cacheKey(it, aspect) }
    val cached = cacheKey?.let(GalboxCoverCache::get)
    val cachedImage = remember(cached) { cached?.asImageBitmap() }

    return produceState<ImageBitmap?>(initialValue = cachedImage, coverUri, tier, aspect) {
        val uri = coverUri
        if (uri.isNullOrBlank()) {
            value = null
            return@produceState
        }
        if (cachedImage != null) {
            value = cachedImage
            return@produceState
        }
        val key = cacheKey ?: return@produceState
        val bitmap = withContext(Dispatchers.IO) {
            runCatching { decodeCover(context, uri, tier) }.getOrNull()
        }
        if (bitmap == null) {
            value = null
            return@produceState
        }
        GalboxCoverCache.put(key, bitmap)
        value = bitmap.asImageBitmap()
    }
}

private fun decodeCover(context: android.content.Context, uri: String, tier: CoverDecodeTier): Bitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    openStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    if (options.outWidth <= 0 || options.outHeight <= 0) return null

    var sample = 1
    while (options.outWidth / (sample * 2) >= tier.maxWidthPx &&
        options.outHeight / (sample * 2) >= tier.maxHeightPx
    ) {
        sample *= 2
    }
    val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sample }
    return openStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, decodeOptions) }
}

private fun openStream(context: android.content.Context, uri: String) = runCatching {
    if (uri.startsWith("content://")) context.contentResolver.openInputStream(Uri.parse(uri))
    else File(uri).takeIf { it.isFile }?.inputStream()
}.getOrNull()