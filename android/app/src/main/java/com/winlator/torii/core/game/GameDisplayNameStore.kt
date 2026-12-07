package com.winlator.torii.core.game

import android.content.Context

/**
 * 游戏的「显示名」覆盖层。
 *
 * 为什么不是直接改磁盘上的目录名：Torii 的 `title` 同时是 `.desktop` 快捷方式文件名和
 * `C:\Galgame\<title>` 目录名，改它等于把容器里的路径也一起搬走 —— 慢、有风险，而且中文目录名
 * 万一被 wine 的某个环节处理出错就变成「游戏打不开」。这里只覆盖界面显示的名字：
 * 中文、符号随便写，立即生效，清掉就回到文件名，磁盘上一个字节都不动。
 */
object GameDisplayNameStore {
    private const val PREFS = "torii_display_names"
    private const val LEGACY_PREFS = "galbox_display_names"

    private fun prefs(context: Context): android.content.SharedPreferences {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val legacy = context.applicationContext.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        var changed = false
        legacy.all.forEach { (key, value) ->
            if (!prefs.contains(key) && value is String) {
                editor.putString(key, value)
                changed = true
            }
        }
        if (changed) editor.apply()
        return prefs
    }

    /** 取自定义显示名；没有或为空时返回 null，由调用方回落到文件名。 */
    @JvmStatic
    fun get(context: Context, gameUri: String): String? {
        if (gameUri.isEmpty()) return null
        val value = prefs(context).getString(gameUri, null)?.trim()
        return value?.takeIf { it.isNotEmpty() }
    }

    /** 写入自定义显示名；传 null 或空白表示恢复默认。 */
    @JvmStatic
    fun set(context: Context, gameUri: String, name: String?) {
        if (gameUri.isEmpty()) return
        val editor = prefs(context).edit()
        val trimmed = name?.trim()
        if (trimmed.isNullOrEmpty()) editor.remove(gameUri) else editor.putString(gameUri, trimmed)
        editor.apply()
    }
}
