package com.winlator.torii;

import android.system.Os;
import android.util.Log;

import com.winlator.core.FileUtils;
import com.winlator.torii.compat.ToriiPeFacts;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 使用 {@code GameData/System/config.txt} 的老引擎的单文件重打包版兼容。
 *
 * <p>部分中文重打包版会在游戏目录里放一个 32MB+ 的 BoxedApp 包装 exe（尾部魔数
 * {@code CA FE BA BE}，内含中文补丁与原版 exe），同目录还有几 MB 的日文原版引擎 exe。
 * 真机实测：修正下面几个配置项并在 1920×1080 桌面下，包装 exe 可以正常启动并显示中文
 * 标题/剧情；直接跑日文原版 exe 只有日文。这里：
 * <ol>
 *   <li>按内容事实（{@code GameData/System/config.txt} + 32MB+ exe + BoxedApp 尾部魔数）
 *       发现包装 exe 时优先用它启动；旧精确文件名仅作兼容回退；</li>
 *   <li>把 {@code config.txt} 的启动设置改成 {@code BitBltMode=4}、
 *       {@code StartupBltDialog=0}、{@code StartupSizeCheckDialog=0}，避免 Wine 下
 *       弹出空白/无响应的「起動設定」对话框；</li>
 *   <li>非 ASCII 包装 exe 名幂等创建同目录 ASCII 硬链接别名（{@code game22.exe} /
 *       {@code torii_game22.exe}）；</li>
 *   <li>该组合需要 1920×1080 桌面才能完整放下游戏窗口（见 XServerDisplayActivity）。</li>
 * </ol>
 * 配置文件按原始 UTF-16LE BOM + CRLF 原样写回，仅改这几个键；改写前备份到
 * {@code .torii_backup/}，重复启动幂等。
 */
public final class ToriiGameDataCompat {
    private static final String TAG = "ToriiGameData";
    private static final String CONFIG_REL = "GameData/System/config.txt";
    private static final long WRAPPER_MIN_BYTES = 32L * 1024 * 1024;
    /** 旧版 #120 的精确文件名，仅作为无法识别 BoxedApp 尾部魔数时的兼容回退。 */
    private static final String LEGACY_WRAPPER_NAME = "近月少女的礼仪2.2_v1.0.exe";
    /**
     * 非 ASCII BoxedApp 包装 exe 的 ASCII 硬链接别名：内部虚拟文件名按 GBK 字节保存，
     * 只有进程 ACP=936（zh_CN）时才能匹配中文剧本，且 Windows ANSI 命令行需要 ASCII 名。
     */
    private static final String WRAPPER_ALIAS_PRIMARY = "game22.exe";
    private static final String WRAPPER_ALIAS_FALLBACK = "torii_game22.exe";
    private static final String[][] CONFIG_FIXES = {
        {"BitBltMode", "4"},
        {"StartupBltDialog", "0"},
        {"StartupSizeCheckDialog", "0"}
    };

    private ToriiGameDataCompat() {}

    /** 该游戏目录是「超大包装 exe + GameData 配置引擎」：按 1920×1080 桌面启动。 */
    public static boolean needsFullHdDesktop(File gameDir) {
        if (gameDir == null || !gameDir.isDirectory()) return false;
        File engineDir = locateEngineDir(gameDir, null, null);
        if (engineDir == null) return false;
        return findPackedWrapperExe(engineDir) != null;
    }

    /**
     * 启动前处理：识别重打包引擎、修正 config.txt、优先使用中文版包装 exe。
     *
     * @return 是否识别并处理了该引擎。
     */
    public static boolean prepare(File gameDir, File launchExe, ToriiGameCompat.Result result) {
        if (result == null || gameDir == null || !gameDir.isDirectory()) return false;
        try {
            File engineDir = locateEngineDir(gameDir, launchExe, result);
            if (engineDir == null) return false;
            String configText = readConfigText(new File(engineDir, CONFIG_REL));
            if (configText == null) return false;
            File wrapper = findPackedWrapperExe(engineDir);
            if (wrapper == null) return false;

            int patched = patchConfig(engineDir, configText);
            result.preferredExeFile = wrapper;
            String launchName = wrapper.getName();
            if (isBoxedAppWrapper(wrapper) && !isAsciiName(wrapper.getName())) {
                File alias = ensureWrapperAsciiAlias(engineDir, wrapper);
                if (alias != null) {
                    result.preferredExeFile = alias;
                    launchName = alias.getName();
                }
            }
            Log.i(TAG, "boxedapp wrapper=" + wrapper.getName() + " launch=" + launchName
                + " patched=" + patched + " dir=" + engineDir);
            return true;
        }
        catch (Throwable t) {
            Log.w(TAG, "prepare failed: " + t);
            return false;
        }
    }

    /** 引擎目录通常是所选 exe 的父目录；兼容调用方传入游戏根目录的情况。 */
    private static File locateEngineDir(File gameDir, File launchExe, ToriiGameCompat.Result result) {
        if (hasConfig(gameDir)) return gameDir;
        File parent = launchExe != null ? launchExe.getParentFile() : null;
        if (hasConfig(parent)) return parent;
        if (result != null && result.preferredExeFile != null) {
            parent = result.preferredExeFile.getParentFile();
            if (hasConfig(parent)) return parent;
        }
        return null;
    }

    private static boolean hasConfig(File dir) {
        return dir != null && dir.isDirectory() && new File(dir, CONFIG_REL).isFile();
    }

    private static String readConfigText(File config) {
        if (config == null || !config.isFile()) return null;
        byte[] data = FileUtils.read(config);
        if (data == null || data.length < 4) return null;
        if ((data[0] & 0xFF) != 0xFF || (data[1] & 0xFF) != 0xFE) return null;
        String text = new String(data, 2, data.length - 2, StandardCharsets.UTF_16LE);
        if (!text.contains("BitBltMode=") || !text.contains("StartupBltDialog=")
            || !text.contains("StartupSizeCheckDialog=")) {
            return null;
        }
        return text;
    }

    private static int patchConfig(File engineDir, String text) {
        int changed = 0;
        String out = text;
        for (String[] fix : CONFIG_FIXES) {
            int[] count = {0};
            out = setConfigValue(out, fix[0], fix[1], count);
            changed += count[0];
        }
        if (changed == 0) return 0;
        File config = new File(engineDir, CONFIG_REL);
        byte[] source = FileUtils.read(config);
        if (source == null) return 0;
        backupConfig(engineDir, source);
        byte[] body = out.getBytes(StandardCharsets.UTF_16LE);
        byte[] encoded = new byte[2 + body.length];
        encoded[0] = (byte) 0xFF;
        encoded[1] = (byte) 0xFE;
        System.arraycopy(body, 0, encoded, 2, body.length);
        if (!writeAtomically(config, encoded)) {
            Log.w(TAG, "config write failed: " + config);
            return 0;
        }
        return changed;
    }

    private static String setConfigValue(String text, String key, String value, int[] changed) {
        Pattern pattern = Pattern.compile(
            "(?m)^([ \\t]*" + Pattern.quote(key) + "[ \\t]*=[ \\t]*)([^\\r\\n]*)");
        Matcher m = pattern.matcher(text);
        if (!m.find()) return text;
        if (value.equals(m.group(2).trim())) return text;
        changed[0]++;
        return m.replaceFirst(Matcher.quoteReplacement(m.group(1) + value));
    }

    private static void backupConfig(File engineDir, byte[] data) {
        try {
            File backup = new File(new File(engineDir, ".torii_backup"), "GameData/System/config.txt");
            if (backup.isFile() && backup.length() == data.length) return;
            File parent = backup.getParentFile();
            if (parent != null && !parent.isDirectory()) parent.mkdirs();
            if (parent != null && parent.isDirectory()) FileUtils.write(backup, data);
        }
        catch (Throwable t) {
            Log.w(TAG, "config backup failed: " + t);
        }
    }

    private static boolean writeAtomically(File target, byte[] data) {
        try {
            File parent = target.getParentFile();
            File tmp = new File(parent, target.getName() + ".torii.tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(data);
            }
            target.setWritable(true);
            if (tmp.renameTo(target)) return true;
            tmp.delete();
        }
        catch (Throwable t) {
            Log.w(TAG, "atomic write failed: " + t);
        }
        target.setWritable(true);
        return FileUtils.write(target, data);
    }

    /**
     * 查找 GameData 引擎目录里的重打包包装 exe：优先 BoxedApp 尾标且体积最大的 exe，
     * 其次旧精确文件名回退，最后保持原有的最大候选 exe 行为。
     */
    private static File findPackedWrapperExe(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return null;
        File footerBest = null;
        File legacy = null;
        File largest = null;
        for (File f : files) {
            if (!isPackedWrapperCandidate(f)) continue;
            // 跳过自己生成的 ASCII 硬链接别名，避免把别名当成原始包装 exe。
            if (isWrapperAliasName(f.getName())) continue;
            if (LEGACY_WRAPPER_NAME.equals(f.getName())) legacy = f;
            if (ToriiPeFacts.hasBoxedAppFooter(f)) {
                if (footerBest == null || f.length() > footerBest.length()) footerBest = f;
            }
            else if (largest == null || f.length() > largest.length()) {
                largest = f;
            }
        }
        if (footerBest != null) return footerBest;
        if (legacy != null) return legacy;
        return largest;
    }

    private static boolean isPackedWrapperCandidate(File f) {
        return f != null && f.isFile()
            && f.getName().toLowerCase(Locale.ROOT).endsWith(".exe")
            && f.length() >= WRAPPER_MIN_BYTES;
    }

    private static boolean isWrapperAliasName(String name) {
        return WRAPPER_ALIAS_PRIMARY.equalsIgnoreCase(name)
            || WRAPPER_ALIAS_FALLBACK.equalsIgnoreCase(name);
    }

    /**
     * BoxedApp 包装 exe 或其同目录 ASCII 别名：通用识别为
     * 32MB+ exe + BoxedApp 尾部魔数 + 同目录 {@code GameData/System/config.txt}；
     * 旧精确文件名作为兼容回退。
     */
    public static boolean isBoxedAppWrapper(File exe) {
        if (exe == null || !exe.isFile()) return false;
        String name = exe.getName();
        if (isWrapperAliasName(name)) {
            File dir = exe.getParentFile();
            if (dir == null || !hasConfig(dir)) return false;
            File wrapper = findPackedWrapperExe(dir);
            return wrapper != null && wrapper.length() == exe.length()
                && isBoxedAppWrapperSource(wrapper);
        }
        if (LEGACY_WRAPPER_NAME.equals(name)) return true;
        if (exe.length() < WRAPPER_MIN_BYTES) return false;
        if (!ToriiPeFacts.hasBoxedAppFooter(exe)) return false;
        return hasConfig(exe.getParentFile());
    }

    private static boolean isBoxedAppWrapperSource(File wrapper) {
        if (wrapper == null || !wrapper.isFile()) return false;
        return LEGACY_WRAPPER_NAME.equals(wrapper.getName())
            || (wrapper.length() >= WRAPPER_MIN_BYTES && ToriiPeFacts.hasBoxedAppFooter(wrapper));
    }

    /**
     * 返回 BoxedApp 包装/别名对应的原始包装 exe；用于语言策略检查原始文件名特征。
     * 非包装或无法对应时返回 null。
     */
    public static File resolveBoxedAppWrapperSource(File exe) {
        if (exe == null || !exe.isFile()) return null;
        if (!isWrapperAliasName(exe.getName())) {
            return isBoxedAppWrapper(exe) ? exe : null;
        }
        File dir = exe.getParentFile();
        if (dir == null || !hasConfig(dir)) return null;
        File wrapper = findPackedWrapperExe(dir);
        if (wrapper == null || wrapper.length() != exe.length()) return null;
        return isBoxedAppWrapperSource(wrapper) ? wrapper : null;
    }

    /** 兼容旧调用名；等价于 {@link #isBoxedAppWrapper(File)}。 */
    public static boolean isNearMoonWrapper(File exe) {
        return isBoxedAppWrapper(exe);
    }

    /** 给非 ASCII 文件名的 BoxedApp 包装 exe 建同目录 ASCII 硬链接别名（幂等）。 */
    private static File ensureWrapperAsciiAlias(File dir, File wrapper) {
        if (dir == null || wrapper == null || !wrapper.isFile()) return null;
        try {
            for (String aliasName : new String[]{WRAPPER_ALIAS_PRIMARY, WRAPPER_ALIAS_FALLBACK}) {
                File alias = new File(dir, aliasName);
                if (alias.isFile() && alias.length() == wrapper.length()) return alias;
                if (alias.exists() || FileUtils.isSymlink(alias)) {
                    if (alias.isFile() && alias.length() != wrapper.length()) continue;
                    alias.setWritable(true);
                    if (!alias.delete()) continue;
                }
                try {
                    Os.link(wrapper.getAbsolutePath(), alias.getAbsolutePath());
                }
                catch (Throwable t) {
                    FileUtils.copy(wrapper, alias);
                }
                if (alias.isFile() && alias.length() == wrapper.length()) {
                    Log.i(TAG, "boxedapp ascii alias " + alias.getName() + " -> " + wrapper.getName());
                    return alias;
                }
            }
        }
        catch (Throwable t) {
            Log.w(TAG, "boxedapp alias failed: " + t);
        }
        return null;
    }

    private static boolean isAsciiName(String name) {
        if (name == null) return true;
        for (int i = 0; i < name.length(); i++) {
            if (name.charAt(i) > 127) return false;
        }
        return true;
    }
}
