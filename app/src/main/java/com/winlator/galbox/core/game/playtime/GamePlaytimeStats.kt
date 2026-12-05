package com.winlator.galbox.core.game.playtime

/** 某个游戏累计的游玩时长（毫秒）。 */
data class GamePlaytimeStats(
    val totalMillis: Long = 0,
    val lastSessionMillis: Long = 0,
)