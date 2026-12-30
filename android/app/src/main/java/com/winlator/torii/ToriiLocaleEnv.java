package com.winlator.torii;

import com.winlator.core.EnvVars;

/** 统一 Wine 进程的 locale 环境变量，避免只设 LC_ALL/LANG 时 CRT/UI 语义不一致。 */
public final class ToriiLocaleEnv {
    private ToriiLocaleEnv() {}

    public static void apply(EnvVars env, String locale) {
        if (env == null || locale == null || locale.isEmpty()) return;
        env.put("LC_ALL", locale);
        env.put("LANG", locale);
        env.put("LC_CTYPE", locale);
        env.put("LANGUAGE", languageTag(locale));
    }

    private static String languageTag(String locale) {
        int dot = locale.indexOf('.');
        return dot > 0 ? locale.substring(0, dot) : locale;
    }
}
