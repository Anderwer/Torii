package com.winlator.torii;

import android.content.Context;
import android.system.Os;
import android.util.Log;

import com.winlator.core.FileUtils;

import java.io.File;

/**
 * Siglus 汉化/补丁包（{@code SiglusUniversalPatch.dll}）的自动接入。
 *
 * <p>这类补丁常放在 {@code 补丁/xxx Patch/} 子目录里，直接运行里面的
 * {@code SiglusEngine_Patch.exe} 在 Wine 下加载失败；需要把补丁目录的
 * {@code Gameexe.dat / Scene.pck / g00 / mov} 合并到游戏根目录，并向原版
 * {@code SiglusEngine.exe} 注入 {@code SiglusUniversalPatch.dll}。
 *
 * <p>合并用硬链接优先（同一文件系统不占第二份空间，733MB 的 mov 补丁也不会复制），
 * 注入由随包携带的 {@code torii_inject.exe} 完成。
 */
public final class ToriiSiglusCompat {
    private static final String TAG = "ToriiSiglus";
    private static final String PATCH_DLL = "SiglusUniversalPatch.dll";
    private static final String ENGINE_EXE = "SiglusEngine.exe";
    private static final String MERGE_MARKER = ".torii_siglus_patch";
    private static final String CN_CONFIG_MARKER = ".torii_backup/siglus_cn_config_reset.done";

    private ToriiSiglusCompat() {}

    /**
     * Siglus 中文补丁版（{@code SiglusEngine_cn*.exe} + {@code Gameexe.cpk} + 中文 dat 字体）
     * 首次启动的配置重置。
     *
     * <p>#116 这类补丁包原目录的 {@code savedata/config.sav} 里可能保存旧日文字体
     * （如 {@code モトヤLマルベリ3等幅}）；中文模式字体列表只含 GB2312 字体，找不到会弹
     * 「フォントが見つかりません」且正文不显示。这里仅在首次命中时把原始
     * {@code savedata/config.sav} 备份到 {@code .torii_backup/savedata/config.sav}
     * 后删除，让引擎按 {@code Gameexe.cpk} 默认中文字体重建；写一次性 marker，
     * 之后不再清用户设置，也绝不触碰剧情 {@code .sav} 存档。
     */
    public static boolean resetChineseModeConfig(File gameDir, File launchExe) {
        if (gameDir == null || !gameDir.isDirectory()) return false;
        try {
            File marker = new File(gameDir, CN_CONFIG_MARKER);
            if (marker.exists()) return false;
            if (!isSiglusChineseModeDir(gameDir, launchExe)) return false;

            File savedata = findDirIgnoreCase(gameDir, "savedata");
            File config = savedata != null ? ToriiCompatAssets.findFile(savedata, "config.sav") : null;
            if (config != null && config.isFile()) {
                File backup = new File(gameDir, ".torii_backup/savedata/config.sav");
                if (!backup.exists()) {
                    File parent = backup.getParentFile();
                    if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                        Log.w(TAG, "cn config backup dir failed: " + parent);
                        return false;
                    }
                    if (!FileUtils.copy(config, backup) || !backup.isFile()) {
                        Log.w(TAG, "cn config backup failed: " + config);
                        return false;
                    }
                }
                if (!removeConfig(config)) {
                    Log.w(TAG, "cn config remove failed: " + config);
                    return false;
                }
                Log.i(TAG, "reset savedata/config.sav for Siglus cn mode, backup="
                    + backup.getAbsolutePath());
            }

            File markerParent = marker.getParentFile();
            if (markerParent != null && !markerParent.isDirectory() && !markerParent.mkdirs()) {
                Log.w(TAG, "cn config marker dir failed: " + markerParent);
                return false;
            }
            if (!FileUtils.writeString(marker, "done")) {
                Log.w(TAG, "cn config marker write failed: " + marker);
                return false;
            }
            return true;
        }
        catch (Throwable t) {
            Log.w(TAG, "cn config reset failed: " + t);
            return false;
        }
    }

    private static boolean isSiglusChineseModeDir(File gameDir, File launchExe) {
        if (!hasSiglusCnExe(gameDir, launchExe)) return false;
        if (ToriiCompatAssets.findFile(gameDir, "Gameexe.cpk") == null) return false;
        File dat = findDirIgnoreCase(gameDir, "dat");
        if (dat == null) return false;
        return ToriiCompatAssets.findFile(dat, "KaiGenSP.ttf") != null
            || ToriiCompatAssets.findFile(dat, "QingYuanSP.ttf") != null;
    }

    private static boolean hasSiglusCnExe(File gameDir, File launchExe) {
        if (isSiglusCnExe(launchExe)) return true;
        File[] files = gameDir.listFiles();
        if (files == null) return false;
        for (File f : files) {
            if (f.isFile() && isSiglusCnExe(f)) return true;
        }
        return false;
    }

    private static boolean isSiglusCnExe(File file) {
        if (file == null || !file.isFile()) return false;
        String lower = file.getName().toLowerCase(java.util.Locale.ROOT);
        return lower.startsWith("siglusengine_cn") && lower.endsWith(".exe");
    }

    private static File findDirIgnoreCase(File parent, String name) {
        if (parent == null || !parent.isDirectory()) return null;
        File exact = new File(parent, name);
        if (exact.isDirectory()) return exact;
        File[] files = parent.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (f.isDirectory() && f.getName().equalsIgnoreCase(name)) return f;
        }
        return null;
    }

    private static boolean removeConfig(File config) {
        if (config.delete()) return true;
        config.setWritable(true);
        if (config.delete()) return true;
        File renamed = new File(config.getParentFile(), config.getName() + ".torii_old");
        if (renamed.exists()) renamed.delete();
        if (config.renameTo(renamed)) {
            Log.i(TAG, "moved savedata/config.sav -> " + renamed.getName());
            return true;
        }
        return false;
    }

    public static boolean prepare(Context context, File gameDir, ToriiGameCompat.Result result) {
        if (context == null || gameDir == null || !gameDir.isDirectory() || result == null) return false;
        try {
            File engine = ToriiCompatAssets.findFile(gameDir, ENGINE_EXE);
            if (engine == null) return false;

            File patchDir = findPatchDir(gameDir, 0);
            File rootDll = ToriiCompatAssets.findFile(gameDir, PATCH_DLL);
            if (patchDir != null) {
                boolean merged = false;
                String marker = readMarker(gameDir);
                if (!patchDir.getAbsolutePath().equals(marker) || rootDll == null) {
                    mergePatchDir(patchDir, gameDir);
                    writeMarker(gameDir, patchDir.getAbsolutePath());
                    merged = true;
                }
                if (merged) Log.i(TAG, "merged Siglus patch from " + patchDir);
            }
            if (rootDll == null) rootDll = ToriiCompatAssets.findFile(gameDir, PATCH_DLL);
            if (rootDll == null) return false;

            File injector = ToriiCompatAssets.ensureInjector(context, gameDir);
            if (injector == null) return false;

            result.wrapperFile = injector;
            result.wrapperArgs = "\"" + engine.getName() + "\" \"" + rootDll.getName() + "\"";
            Log.i(TAG, "Siglus patch ready: " + injector.getName() + " -> " + engine.getName());
            return true;
        }
        catch (Throwable t) {
            Log.w(TAG, "prepare failed: " + t);
            return false;
        }
    }

    /** 在游戏根目录的子目录里找包含 SiglusUniversalPatch.dll 的补丁目录。 */
    private static File findPatchDir(File dir, int depth) {
        if (dir == null || !dir.isDirectory() || depth > 4) return null;
        File[] children = dir.listFiles();
        if (children == null) return null;
        for (File child : children) {
            if (!child.isDirectory()) continue;
            String lower = child.getName().toLowerCase(java.util.Locale.ROOT);
            if (lower.equals("savedata") || lower.equals("save") || lower.startsWith(".")) continue;
            if (ToriiCompatAssets.findFile(child, PATCH_DLL) != null) return child;
            File nested = findPatchDir(child, depth + 1);
            if (nested != null) return nested;
        }
        return null;
    }

    /** 把补丁目录内容覆盖合并到游戏根目录；跳过存档和 exe。 */
    private static void mergePatchDir(File srcDir, File dstDir) {
        File[] children = srcDir.listFiles();
        if (children == null) return;
        for (File child : children) {
            String name = child.getName();
            String lower = name.toLowerCase(java.util.Locale.ROOT);
            if (lower.equals("savedata") || lower.equals("save") || lower.endsWith(".exe")) continue;
            File target = new File(dstDir, name);
            if (child.isDirectory()) {
                if (!target.isDirectory() && !target.mkdirs()) continue;
                mergePatchDir(child, target);
            }
            else if (child.isFile()) {
                linkOrCopy(child, target);
            }
        }
    }

    private static void linkOrCopy(File src, File dst) {
        try {
            File parent = dst.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) return;
            if (dst.exists() || FileUtils.isSymlink(dst)) {
                // 硬链接替换是瞬时的，避免 733MB 的 mov 每次启动重新复制。
                if (!dst.delete()) {
                    dst.setWritable(true);
                    if (!dst.delete()) return;
                }
            }
            try {
                Os.link(src.getAbsolutePath(), dst.getAbsolutePath());
                return;
            }
            catch (Throwable ignored) {}
            FileUtils.copy(src, dst);
        }
        catch (Throwable t) {
            Log.w(TAG, "merge failed " + src.getName() + ": " + t);
        }
    }

    private static String readMarker(File gameDir) {
        File marker = new File(gameDir, MERGE_MARKER);
        if (!marker.isFile()) return "";
        String text = FileUtils.readString(marker);
        return text == null ? "" : text.trim();
    }

    private static void writeMarker(File gameDir, String patchPath) {
        try {
            FileUtils.writeString(new File(gameDir, MERGE_MARKER), patchPath);
        }
        catch (Throwable ignored) {}
    }
}
