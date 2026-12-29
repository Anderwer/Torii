package com.winlator.torii;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.winlator.torii.compat.ToriiPeFacts;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 运行时自动回退层：按启动 exe 的内容指纹记录失败次数，下次启动自动叠加更保守的兼容配置。
 *
 * <p>key 使用 {@link ToriiPeFacts#sha256(File)}；读不到哈希（超大文件/IO 异常）时退化为
 * size + lastModified 的 SHA-256 摘要，不依赖游戏名、目录名或用户已有的偏好键。
 * 只写独立 SharedPreferences {@code torii_compat_fallback} 的整数级别：
 * <ul>
 *   <li>0：正常；</li>
 *   <li>1：禁用 DirectShow（skipMovie）；</li>
 *   <li>2：追加 box64 解释器（disableBox64Dynarec）；</li>
 *   <li>3：追加 rootfs PE 三文件修复（wineRootfsPeFix，并保留解释器）。</li>
 * </ul>
 * 级别只升不降，达到 3 后保持最高级别并记录日志；所有公开方法异常安全、幂等。
 */
public final class ToriiCompatFallback {
    private static final String TAG = "ToriiFallback";
    private static final String PLAN_TAG = "ToriiCompatPlan";
    private static final String PREFS_NAME = "torii_compat_fallback";
    private static final String KEY_PREFIX = "level_";
    public static final int MAX_LEVEL = 3;

    private ToriiCompatFallback() {}

    /**
     * 启动 exe 的内容指纹 key：正常为 SHA-256 小写十六进制；
     * sha256 不可用时退化为 {@code meta-<size+mtime 的 SHA-256>}。
     * 文件不存在/无法读取返回 null。
     */
    public static String fingerprintKey(File exe) {
        if (exe == null || !exe.isFile()) return null;
        try {
            String hash = ToriiPeFacts.sha256(exe);
            if (hash != null && !hash.isEmpty()) return hash;
            long size = exe.length();
            long modified = exe.lastModified();
            String raw = "size=" + size + ";mtime=" + modified;
            try {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                byte[] bytes = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder(bytes.length * 2);
                for (byte b : bytes) {
                    sb.append(Character.forDigit((b >>> 4) & 0xF, 16));
                    sb.append(Character.forDigit(b & 0xF, 16));
                }
                return "meta-" + sb;
            }
            catch (Throwable t) {
                return "meta-" + Long.toHexString(size) + "-" + Long.toHexString(modified);
            }
        }
        catch (Throwable t) {
            return null;
        }
    }

    /** 读取该 exe 当前的自动回退级别（0..{@link #MAX_LEVEL}）；异常返回 0。 */
    public static int getLevel(Context context, File exe) {
        if (context == null || exe == null || !exe.isFile()) return 0;
        return getLevelForKey(context, fingerprintKey(exe));
    }

    /** 读取已计算指纹 key 对应的级别；供同包调用避免重复哈希。 */
    static int getLevelForKey(Context context, String key) {
        if (context == null || key == null || key.isEmpty()) return 0;
        try {
            SharedPreferences prefs = prefs(context);
            int level = prefs.getInt(KEY_PREFIX + key, 0);
            if (level <= 0) return 0;
            return Math.min(level, MAX_LEVEL);
        }
        catch (Throwable t) {
            return 0;
        }
    }

    /**
     * 记录一次失败：该指纹的级别 +1 并持久化（最多到 {@link #MAX_LEVEL}）。
     * 达到上限后保持最高级别，仅记录日志；重复调用不会继续增加。
     */
    public static void recordFailure(Context context, File exe, String reason) {
        if (context == null || exe == null) return;
        try {
            String key = fingerprintKey(exe);
            if (key == null) {
                Log.w(TAG, "failure without fingerprint, ignored; reason=" + reason);
                return;
            }
            SharedPreferences prefs = prefs(context);
            String prefKey = KEY_PREFIX + key;
            int current = Math.max(0, prefs.getInt(prefKey, 0));
            if (current >= MAX_LEVEL) {
                Log.w(TAG, "failure key=" + key + " level=" + current
                    + " already at max, keeping conservative config; reason=" + reason);
                return;
            }
            int next = current + 1;
            // 失败后马上 exit/重启进程，用 commit 保证下次启动读到新级别。
            prefs.edit().putInt(prefKey, next).commit();
            Log.w(TAG, "failure key=" + key + " level " + current + "->" + next
                + " reason=" + reason);
        }
        catch (Throwable t) {
            Log.w(TAG, "recordFailure failed: " + t);
        }
    }

    /**
     * 把指纹级别叠加到启动兼容结果上（与已有精确规则取或，不覆盖/不削弱）：
     * level>=1 skipMovie；level>=2 disableBox64Dynarec；
     * level>=3 wineRootfsPeFix 且 disableBox64Dynarec。
     */
    public static void applyToResult(Context context, File exe, ToriiGameCompat.Result result) {
        if (result == null) return;
        try {
            String key = fingerprintKey(exe);
            int level = getLevelForKey(context, key);
            result.fallbackKey = key;
            result.fallbackLevel = level;
            if (level >= 1) result.skipMovie = true;
            if (level >= 2) result.disableBox64Dynarec = true;
            if (level >= MAX_LEVEL) {
                result.wineRootfsPeFix = true;
                result.disableBox64Dynarec = true;
            }
            logPlan(key, level, result);
        }
        catch (Throwable t) {
            Log.w(TAG, "applyToResult failed: " + t);
        }
    }

    /** 输出本次启动最终生效的兼容计划（回退级别 + 叠加后的动作）。 */
    public static void logPlan(String key, int level, ToriiGameCompat.Result result) {
        try {
            boolean skipMovie = result != null && result.skipMovie;
            boolean disableDynarec = result != null && result.disableBox64Dynarec;
            boolean rootfsPeFix = result != null && result.wineRootfsPeFix;
            Log.i(PLAN_TAG, "ToriiFallback: level=" + level
                + " key=" + (key != null ? key : "?")
                + " skipMovie=" + skipMovie
                + " disableBox64Dynarec=" + disableDynarec
                + " wineRootfsPeFix=" + rootfsPeFix
                + (level >= MAX_LEVEL ? " (max level; keeping conservative config)" : ""));
        }
        catch (Throwable ignored) {
        }
    }

    private static SharedPreferences prefs(Context context) {
        Context app = context.getApplicationContext();
        if (app == null) app = context;
        return app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
}
