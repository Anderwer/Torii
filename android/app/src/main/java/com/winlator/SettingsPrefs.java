package com.winlator;

import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;

/** 旧版设置页保留下来的偏好常量与版本重置入口。 */
public final class SettingsPrefs {
    public static final String DEFAULT_WINE_DEBUG_CHANNELS = "warn,err,fixme";
    public static final byte APP_THEME_LIGHT = 0;
    public static final byte APP_THEME_DARK = 1;

    private SettingsPrefs() {}

    public static void resetPreferenceVersions(AppCompatActivity activity) {
        SharedPreferences.Editor editor = PreferenceManager.getDefaultSharedPreferences(activity).edit();
        editor.remove("current_box64_version");
        editor.remove("current_graphics_driver");
        editor.apply();
    }
}
