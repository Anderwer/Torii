package com.winlator.core;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Map;


/**
 * 按游戏记住「它自己开多大的窗口」。
 *
 * <p>Torii 的所有游戏共用同一个容器，所以不能把学到的分辨率写进容器配置 —— 那样
 * A 游戏学会 1920×1080、再开 B 游戏就会用错尺寸，两个游戏互相打架。
 * 这里改成以「游戏启动路径」为 key 存进 SharedPreferences，一个游戏一份。
 */
public final class GameScreenSizeStore {
    private static final String PREFS_NAME = "torii_game_screen_sizes";
    private static final String LEGACY_PREFS_NAME = "galbox_game_screen_sizes";

    private GameScreenSizeStore() {}

    private static SharedPreferences prefs(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (prefs.getAll().isEmpty()) {
            SharedPreferences legacy = context.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE);
            Map<String, ?> values = legacy.getAll();
            if (!values.isEmpty()) {
                SharedPreferences.Editor editor = prefs.edit();
                for (Map.Entry<String, ?> entry : values.entrySet()) {
                    if (entry.getValue() instanceof String) {
                        editor.putString(entry.getKey(), (String) entry.getValue());
                    }
                }
                editor.apply();
            }
        }
        return prefs;
    }

    /** 取这个游戏学到的尺寸（"1920x1080" 形式）；没学过返回 null。 */
    public static String get(Context context, String key) {
        if (key == null || key.isEmpty()) return null;
        String value = prefs(context).getString(key, null);
        return value != null && isSane(value) ? value : null;
    }

    public static void put(Context context, String key, int width, int height) {
        if (key == null || key.isEmpty()) return;
        if (width < 320 || height < 200) return;
        prefs(context).edit().putString(key, width + "x" + height).apply();
    }

    public static void clear(Context context, String key) {
        if (key == null || key.isEmpty()) return;
        prefs(context).edit().remove(key).apply();
    }

    private static boolean isSane(String value) {
        try {
            String[] parts = value.toLowerCase().split("x");
            int width = Integer.parseInt(parts[0].trim());
            int height = Integer.parseInt(parts[1].trim());
            return width >= 320 && height >= 200 && width <= 4096 && height <= 4096;
        }
        catch (Exception e) {
            return false;
        }
    }
}
