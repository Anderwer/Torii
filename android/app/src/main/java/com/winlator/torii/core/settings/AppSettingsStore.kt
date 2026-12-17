package com.winlator.torii.core.settings

import android.content.Context
import android.content.res.Configuration
import androidx.core.content.edit
import com.winlator.torii.core.game.model.GameFilterOptions
import com.winlator.torii.core.game.model.GameLibraryConditions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal data class GameCardColumnSettings(
    val narrow: Int = 3,
    val wide: Int = 6,
) {
    fun forScreen(wideScreen: Boolean): Int = if (wideScreen) wide else narrow

    companion object {
        fun range(wideScreen: Boolean): IntRange = if (wideScreen) 2..8 else 2..6
    }
}

/**
 * 应用设置存储层：与引擎无关的应用级偏好（主题、语言、封面刮削、游戏库排序筛选）。
 * 使用独立 prefs 文件 app_settings，避免混入引擎进程读取的 tyranor_prefs。
 */
object AppSettingsStore {

    // ---- 主题 / 外观 ----
    const val KEY_THEME_COLOR = "theme_color"
    const val KEY_APPEARANCE_STYLE = "appearance_style"
    const val KEY_APP_CORNER_RADIUS = "app_corner_radius"
    const val KEY_THEME_MODE = "theme_mode"

    /** 默认主题色：#307DEF，与 theme/Color.kt 的 Blue40 一致。 */
    const val DEFAULT_THEME_COLOR = "#307DEF"

    /** 外观模式：浅色 / 深色 / 跟随系统。 */
    const val THEME_MODE_LIGHT = "light"
    const val THEME_MODE_DARK = "dark"
    const val THEME_MODE_SYSTEM = "system"

    /** 应用统一圆角可选档位（dp）：5..50，步长 5，共十档。 */
    private val APP_CORNER_RADIUS_STEPS = listOf(5, 10, 15, 20, 25, 30, 35, 40, 45, 50)

    /** 应用统一圆角默认值（dp）：15dp 档。 */
    const val DEFAULT_APP_CORNER_RADIUS = 15

    // ---- 语言 ----
    const val KEY_LANGUAGE = "language"
    const val LANGUAGE_SYSTEM = "system"
    const val LANGUAGE_ZH = "zh"
    const val LANGUAGE_JA = "ja"
    const val LANGUAGE_EN = "en"

    // ---- 游戏页排序筛选 ----
    const val KEY_GAME_SORT = "game_sort"
    const val KEY_GAME_FILTER_PLAYED = "game_filter_played"

    const val GAME_SORT_ALPHA = GameFilterOptions.GAME_SORT_ALPHA
    const val GAME_SORT_BRACKET_TAG = GameFilterOptions.GAME_SORT_BRACKET_TAG
    const val GAME_SORT_RECENT = GameFilterOptions.GAME_SORT_RECENT
    const val GAME_FILTER_PLAYED_ALL = GameFilterOptions.GAME_FILTER_PLAYED_ALL
    const val GAME_FILTER_PLAYED_ONLY = GameFilterOptions.GAME_FILTER_PLAYED_ONLY
    const val GAME_FILTER_PLAYED_NONE = GameFilterOptions.GAME_FILTER_PLAYED_NONE

    private const val KEY_GAME_CARD_COLUMNS_NARROW = "game_card_columns_narrow"
    private const val KEY_GAME_CARD_COLUMNS_WIDE = "game_card_columns_wide"

    internal data class GameConditionSelection(val conditions: GameLibraryConditions, val revision: Long = 0)

    private val gameConditionsLock = Any()
    private val mutableGameConditions = MutableStateFlow(GameConditionSelection(GameLibraryConditions()))

    /** 游戏页抽屉共用的排序和筛选快照，重置时一次发布。 */
    internal val gameConditions = mutableGameConditions.asStateFlow()

    private val mutableGameCardColumns = MutableStateFlow(GameCardColumnSettings())
    internal val gameCardColumns = mutableGameCardColumns.asStateFlow()

    // ---- 封面来源 ----
    const val KEY_COVER_SCRAPER_ONLY_MISSING = "cover_scraper_only_missing"
    const val KEY_COVER_SCRAPER_SOURCE_ORDER = "cover_scraper_source_order"
    private const val KEY_COVER_SCRAPER_SOURCE_ENABLED_PREFIX = "cover_scraper_source_enabled_"

    /** VNDB 封面是否下载原图大图（关闭时用缩略图）。 */
    const val KEY_VNDB_LARGE_COVER = "vndb_large_cover"
    const val DEFAULT_VNDB_LARGE_COVER = true

    const val COVER_SOURCE_HIKARINAGI = "hikarinagi"
    const val COVER_SOURCE_BANGUMI = "bangumi"
    const val COVER_SOURCE_STEAM = "steam"
    const val COVER_SOURCE_VNDB = "vndb"
    const val COVER_SOURCE_NEXTMOE = "nextmoe"
    const val COVER_SOURCE_LOCAL = "local"
    const val COVER_SOURCE_CUSTOM = "custom"

    val DEFAULT_COVER_SCRAPER_SOURCES = listOf(
        COVER_SOURCE_VNDB,
        COVER_SOURCE_NEXTMOE,
        COVER_SOURCE_HIKARINAGI,
        COVER_SOURCE_BANGUMI,
        COVER_SOURCE_STEAM,
    )

    /** 封面刮削设置内存态：设置页修改后游戏页可即时读取。 */
    val coverScraperSettingsVersion: MutableStateFlow<Int> = MutableStateFlow(0)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(AppStorageNames.APP_SETTINGS_PREFS, Context.MODE_PRIVATE)

    // ---- 语言 ----

    fun getLanguage(c: Context): String =
        normalizeLanguage(prefs(c).getString(KEY_LANGUAGE, LANGUAGE_ZH))

    private fun normalizeLanguage(language: String?): String = when (language) {
        LANGUAGE_SYSTEM -> LANGUAGE_SYSTEM
        LANGUAGE_JA -> LANGUAGE_JA
        LANGUAGE_EN -> LANGUAGE_EN
        else -> LANGUAGE_ZH
    }

    // ---- 主题 / 外观 ----

    fun getThemeColorHex(c: Context): String =
        prefs(c).getString(KEY_THEME_COLOR, DEFAULT_THEME_COLOR) ?: DEFAULT_THEME_COLOR

    fun setThemeColorHex(c: Context, hex: String) =
        prefs(c).edit().putString(KEY_THEME_COLOR, hex).apply()

    fun getAppearanceStyle(c: Context): AppearanceStyle =
        AppearanceStyle.fromStorage(prefs(c).getString(KEY_APPEARANCE_STYLE, null))

    fun setAppearanceStyle(c: Context, style: AppearanceStyle) =
        prefs(c).edit().putString(KEY_APPEARANCE_STYLE, style.storageValue).apply()

    fun normalizeAppCornerRadius(value: Int): Int =
        APP_CORNER_RADIUS_STEPS.minByOrNull { kotlin.math.abs(it.toLong() - value) }
            ?: DEFAULT_APP_CORNER_RADIUS

    fun getAppCornerRadius(c: Context): Int =
        normalizeAppCornerRadius(prefs(c).getInt(KEY_APP_CORNER_RADIUS, DEFAULT_APP_CORNER_RADIUS))

    fun setAppCornerRadius(c: Context, radius: Int) {
        prefs(c).edit().putInt(KEY_APP_CORNER_RADIUS, normalizeAppCornerRadius(radius)).apply()
    }

    fun getThemeMode(c: Context): String =
        prefs(c).getString(KEY_THEME_MODE, THEME_MODE_LIGHT) ?: THEME_MODE_LIGHT

    fun setThemeMode(c: Context, mode: String) =
        prefs(c).edit().putString(KEY_THEME_MODE, mode).apply()

    private fun isSystemDark(c: Context): Boolean =
        (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    /** 实际生效的深色状态：dark 恒深色，system 跟随系统，其余为浅色。 */
    fun isDarkEffective(c: Context): Boolean = when (getThemeMode(c)) {
        THEME_MODE_DARK -> true
        THEME_MODE_SYSTEM -> isSystemDark(c)
        else -> false
    }

    // ---- 游戏页排序筛选 / 列数 ----

    @Synchronized
    internal fun setGameCardColumns(context: Context, wideScreen: Boolean, columns: Int) {
        val normalized = columns.coerceIn(GameCardColumnSettings.range(wideScreen))
        val current = mutableGameCardColumns.value
        if (current.forScreen(wideScreen) == normalized) return
        val key = if (wideScreen) KEY_GAME_CARD_COLUMNS_WIDE else KEY_GAME_CARD_COLUMNS_NARROW
        prefs(context).edit { putInt(key, normalized) }
        mutableGameCardColumns.value = if (wideScreen) current.copy(wide = normalized) else current.copy(narrow = normalized)
    }

    fun setGameSort(c: Context, sort: String) {
        updateGameConditions(c) { it.copy(sortMode = normalizeGameSort(sort)) }
    }

    fun setGameFilterPlayed(c: Context, played: String) {
        updateGameConditions(c) { it.copy(playedFilter = normalizeGameFilterPlayed(played)) }
    }

    fun resetGameConditions(c: Context) {
        updateGameConditions(c) { GameLibraryConditions() }
    }

    private fun updateGameConditions(c: Context, transform: (GameLibraryConditions) -> GameLibraryConditions) {
        synchronized(gameConditionsLock) {
            val previous = mutableGameConditions.value
            val next = transform(previous.conditions)
            val changed = next != previous.conditions
            prefs(c).edit()
                .putString(KEY_GAME_SORT, next.sortMode)
                .putString(KEY_GAME_FILTER_PLAYED, next.playedFilter)
                .apply()
            if (changed) mutableGameConditions.value = GameConditionSelection(next, previous.revision + 1)
        }
    }

    private fun normalizeGameSort(sort: String?): String = when (val value = sort.orEmpty()) {
        GAME_SORT_BRACKET_TAG, GAME_SORT_RECENT -> value
        else -> GAME_SORT_ALPHA
    }

    private fun normalizeGameFilterPlayed(played: String?): String = when (val value = played.orEmpty()) {
        GAME_FILTER_PLAYED_ONLY, GAME_FILTER_PLAYED_NONE -> value
        else -> GAME_FILTER_PLAYED_ALL
    }

    // ---- 封面来源设置 ----

    fun isCoverScraperOnlyMissing(c: Context): Boolean =
        prefs(c).getBoolean(KEY_COVER_SCRAPER_ONLY_MISSING, true)

    fun setCoverScraperOnlyMissing(c: Context, onlyMissing: Boolean) {
        prefs(c).edit().putBoolean(KEY_COVER_SCRAPER_ONLY_MISSING, onlyMissing).apply()
        bumpCoverScraperSettingsVersion()
    }

    fun isVndbLargeCover(c: Context): Boolean =
        prefs(c).getBoolean(KEY_VNDB_LARGE_COVER, DEFAULT_VNDB_LARGE_COVER)

    fun setVndbLargeCover(c: Context, enabled: Boolean) {
        prefs(c).edit().putBoolean(KEY_VNDB_LARGE_COVER, enabled).apply()
        bumpCoverScraperSettingsVersion()
    }

    fun getCoverScraperSourceOrder(c: Context): List<String> {
        val stored = prefs(c).getString(KEY_COVER_SCRAPER_SOURCE_ORDER, null)
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it in DEFAULT_COVER_SCRAPER_SOURCES }
            .orEmpty()
        return (stored + DEFAULT_COVER_SCRAPER_SOURCES).distinct()
    }

    fun setCoverScraperSourceOrder(c: Context, sources: List<String>) {
        val normalized = (sources.filter { it in DEFAULT_COVER_SCRAPER_SOURCES } + DEFAULT_COVER_SCRAPER_SOURCES)
            .distinct()
        prefs(c).edit().putString(KEY_COVER_SCRAPER_SOURCE_ORDER, normalized.joinToString(",")).apply()
        bumpCoverScraperSettingsVersion()
    }

    fun isCoverScraperSourceEnabled(c: Context, source: String): Boolean {
        if (source !in DEFAULT_COVER_SCRAPER_SOURCES) return false
        return prefs(c).getBoolean(KEY_COVER_SCRAPER_SOURCE_ENABLED_PREFIX + source, true)
    }

    fun setCoverScraperSourceEnabled(c: Context, source: String, enabled: Boolean) {
        if (source !in DEFAULT_COVER_SCRAPER_SOURCES) return
        prefs(c).edit().putBoolean(KEY_COVER_SCRAPER_SOURCE_ENABLED_PREFIX + source, enabled).apply()
        bumpCoverScraperSettingsVersion()
    }

    private fun bumpCoverScraperSettingsVersion() {
        coverScraperSettingsVersion.update { it + 1 }
    }
}
