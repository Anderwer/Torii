package com.winlator.torii.core.game.playtime

import android.content.Context
import com.winlator.torii.core.engine.EngineType
import com.winlator.torii.core.settings.LegacyPrefsMigrator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 游玩时长仓库。
 *
 * Tyranor 用 Room + 引擎宿主进程回写的 checkpoint 表；Torii 的游戏是 Winlator 容器里的
 * exe，时长由自己记账即可，所以这里用一份 SharedPreferences + 内存 StateFlow 实现同样的接口：
 * 界面用 [observe] 订阅，启动结束时调 [record]。
 */
object GamePlaytimeRepository {
    private const val PREFS = "torii_playtime"
    private const val LEGACY_PREFS = "galbox_playtime"
    private const val KEY_TOTAL_PREFIX = "total_"
    private const val KEY_LAST_PREFIX = "last_"

    private val flows = HashMap<String, MutableStateFlow<GamePlaytimeStats>>()

    /** Torii 里所有条目都按 PC 游戏启动，统一支持计时。 */
    fun supports(@Suppress("UNUSED_PARAMETER") engine: EngineType): Boolean = true

    @Synchronized
    private fun flowFor(context: Context, gameUri: String): MutableStateFlow<GamePlaytimeStats> {
        flows[gameUri]?.let { return it }
        val prefs = prefs(context)
        val stats = GamePlaytimeStats(
            totalMillis = prefs.getLong(KEY_TOTAL_PREFIX + gameUri, 0L),
            lastSessionMillis = prefs.getLong(KEY_LAST_PREFIX + gameUri, 0L),
        )
        return MutableStateFlow(stats).also { flows[gameUri] = it }
    }

    private fun prefs(context: Context): android.content.SharedPreferences {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val legacy = context.applicationContext.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        LegacyPrefsMigrator.mergeLongPreferences(prefs, legacy)
        return prefs
    }

    fun observe(context: Context, gameUri: String): Flow<GamePlaytimeStats> {
        if (gameUri.isBlank()) return MutableStateFlow(GamePlaytimeStats()).asStateFlow()
        return flowFor(context, gameUri).asStateFlow()
    }

    /** 同步读一次累计时长（统计页用；界面订阅走 [observe]）。 */
    fun totalMillis(context: Context, gameUri: String): Long =
        if (gameUri.isBlank()) 0L else flowFor(context, gameUri).value.totalMillis

    /** 记录一次游玩；[sessionMillis] 由调用方用计时器算好。 */
    @JvmStatic
    @Synchronized
    fun record(context: Context, gameUri: String, sessionMillis: Long) {
        if (gameUri.isBlank() || sessionMillis <= 0L) return
        val flow = flowFor(context, gameUri)
        val updated = flow.value.copy(
            totalMillis = flow.value.totalMillis + sessionMillis,
            lastSessionMillis = sessionMillis,
        )
        flow.value = updated
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_TOTAL_PREFIX + gameUri, updated.totalMillis)
            .putLong(KEY_LAST_PREFIX + gameUri, updated.lastSessionMillis)
            .apply()
    }

    /**
     * 彻底删除某个游戏的游玩时长记录。
     *
     * 同时清理旧品牌表，避免下一次读取时被 [LegacyPrefsMigrator] 回填。
     */
    @JvmStatic
    @Synchronized
    fun remove(context: Context, gameUri: String) {
        if (gameUri.isBlank()) return
        val app = context.applicationContext
        val totalKey = KEY_TOTAL_PREFIX + gameUri
        val lastKey = KEY_LAST_PREFIX + gameUri
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(totalKey)
            .remove(lastKey)
            .apply()
        app.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(totalKey)
            .remove(lastKey)
            .apply()
        flows.remove(gameUri)?.value = GamePlaytimeStats()
    }
}