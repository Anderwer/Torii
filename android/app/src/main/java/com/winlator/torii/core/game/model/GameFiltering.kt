package com.winlator.torii.core.game.model

/** 游戏库排序与筛选条件的持久化取值。 */
internal object GameFilterOptions {
    const val GAME_SORT_ALPHA = "alpha"
    const val GAME_SORT_BRACKET_TAG = "bracket_tag"
    const val GAME_SORT_RECENT = "recent"
    const val GAME_FILTER_PLAYED_ALL = "all"
    const val GAME_FILTER_PLAYED_ONLY = "played"
    const val GAME_FILTER_PLAYED_NONE = "unplayed"
}

/** 游戏库的排序与筛选条件；搜索词由游戏页单独持有。 */
internal data class GameLibraryConditions(
    val sortMode: String = GameFilterOptions.GAME_SORT_ALPHA,
    val playedFilter: String = GameFilterOptions.GAME_FILTER_PLAYED_ALL,
) {
    val isActive: Boolean
        get() = sortMode != GameFilterOptions.GAME_SORT_ALPHA ||
            playedFilter != GameFilterOptions.GAME_FILTER_PLAYED_ALL
}

/** 按游戏标题、括号标签、引擎枚举顺序或最近打开时间排序。 */
internal fun sortGames(games: List<ScanGame>, sortMode: String): List<ScanGame> = when (sortMode) {
    GameFilterOptions.GAME_SORT_BRACKET_TAG -> games.sortedWith(
        compareBy<ScanGame> { GameSortKeys.bracketTag(it.title).isBlank() }
            .thenBy { GameSortKeys.tagKey(it.title) }
            .thenBy { GameSortKeys.titleKey(it.title) },
    )
    GameFilterOptions.GAME_SORT_RECENT -> games.sortedWith(
        compareByDescending<ScanGame> { it.openTime }
            .thenBy { GameSortKeys.titleKey(it.title) },
    )
    else -> games.sortedBy { GameSortKeys.titleKey(it.title) }
}

/** 按游玩状态筛选，保留输入顺序；已游玩指最近打开时间大于 0。 */
internal fun filterGames(games: List<ScanGame>, playedFilter: String): List<ScanGame> {
    if (playedFilter == GameFilterOptions.GAME_FILTER_PLAYED_ALL) return games
    return games.filter { game ->
        when (playedFilter) {
            GameFilterOptions.GAME_FILTER_PLAYED_ONLY -> game.openTime > 0
            GameFilterOptions.GAME_FILTER_PLAYED_NONE -> game.openTime <= 0
            else -> true
        }
    }
}
