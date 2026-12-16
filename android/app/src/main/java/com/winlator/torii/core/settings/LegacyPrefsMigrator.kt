package com.winlator.torii.core.settings

import android.content.SharedPreferences

/**
 * 旧品牌 SharedPreferences 表迁移到新表的统一实现。
 *
 * 规则（AGENTS §6）：逐 key 合并；新表已有 key 优先；旧表只补空缺；可重复调用（幂等）。
 */
object LegacyPrefsMigrator {
    @JvmStatic
    fun mergeStringPreferences(current: SharedPreferences, legacy: SharedPreferences) {
        val editor = current.edit()
        var changed = false
        legacy.all.forEach { (key, value) ->
            if (!current.contains(key) && value is String) {
                editor.putString(key, value)
                changed = true
            }
        }
        if (changed) editor.apply()
    }

    @JvmStatic
    fun mergeLongPreferences(current: SharedPreferences, legacy: SharedPreferences) {
        val editor = current.edit()
        var changed = false
        legacy.all.forEach { (key, value) ->
            if (!current.contains(key) && value is Long) {
                editor.putLong(key, value)
                changed = true
            }
        }
        if (changed) editor.apply()
    }
}
