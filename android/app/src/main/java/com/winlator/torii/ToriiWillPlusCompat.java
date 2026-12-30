package com.winlator.torii;

import android.util.Log;

import com.winlator.container.Container;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * WillPlus / ensemble AdvHD 启动前兼容：通用读取 Script.arc 内的 GameInfo，
 * 解析标题、判断脚本编码语言，并写入跳过「起動設定」/固定窗口的注册表预设。
 *
 * <p>汉化分两类：
 * <ul>
 *   <li>直接替换 Script.arc 为 GBK 中文脚本（如《有少女涂彩的爱之芬芳》）：脚本与标题
 *       都按 CP936 存储，必须使用 zh_CN.UTF-8；</li>
 *   <li>保留日文 CP932 Script.arc、由外部 Hook DLL 翻译显示（如 #96/#97、#109 之外的
 *       AdvHD 机翻，以及 MyHook.dll + dyChs.json 的《大小姐心情很糟糕》）：引擎资源路径
 *       与标题仍是 CP932，必须使用 ja_JP.UTF-8，不能被中文 exe 名误判。</li>
 * </ul>
 *
 * <p>标题、locale 全部从 Script.arc 的 GameInfo 解析，不再按 exe 名或固定游戏名硬编码；
 * 启动前以幂等方式写入 HKCU 与 Wow6432Node 两个视图的 26 项预设，并配合 skipMovie
 * 避免 DirectShow 开场视频在 Wine/box64 下崩溃。
 */
public final class ToriiWillPlusCompat {
    private static final String TAG = "ToriiWillPlus";
    private static final String SCRIPT_ARC = "Script.arc";
    private static final int SCRIPT_PREFIX_BYTES = 16384;

    /** Lua 字符串常量 {@code "ensemble"}（GameInfo 中 publisher 字段）。 */
    private static final byte[] ENSEMBLE_LUA = {
        0x04, 0x09, 0x00, 0x00, 0x00,
        'e', 'n', 's', 'e', 'm', 'b', 'l', 'e', 0x00
    };
    private static final byte[] ENSEMBLE_RAW = "ensemble\0".getBytes(StandardCharsets.US_ASCII);

    private static final String EXE_96 = "恋慕之心的交织方式.exe";
    private static final String EXE_97 = "恋慕之心的交织方式 ～愿交织的思念永恒～.exe";
    private static final String TITLE_96 = "恋する気持ちのかさねかた";
    private static final String TITLE_97 = "恋する気持ちのかさねかた～かさねた想いをずっと～";
    private static final String REG_ROOT = "Software\\WillPlus\\ensemble\\";
    private static final String WOW6432_REG_ROOT = "Software\\Wow6432Node\\WillPlus\\ensemble\\";

    /** 注册表值名，顺序与 BASE_VALUES 一一对应。 */
    private static final String[] DWORD_NAMES = {
        "Adapter",
        "BackBuffer.Width",
        "BackBuffer.Height",
        "BicubicFilter",
        "DisableAeroOff",
        "DisableDialog",
        "DisplayMode_Window",
        "ExDevice",
        "GamePad",
        "KeepAspectRatio",
        "MaxTextureSize.Width",
        "MaxTextureSize.Height",
        "NonPow2",
        "ResumeGame",
        "RTCount",
        "ScreenMode",
        "Size_Full.Width",
        "Size_Full.Height",
        "Size_Max.Width",
        "Size_Max.Height",
        "Size_Window.Width",
        "Size_Window.Height",
        "SoftwareBuffer",
        "VSync",
        "WindowsPos.x",
        "WindowsPos.y"
    };

    /** 通用 26 项预设；ExDevice 默认 0，只有 #96 需要 1。 */
    private static final int[] BASE_VALUES = {
        0,      // Adapter
        1280,   // BackBuffer.Width
        720,    // BackBuffer.Height
        0,      // BicubicFilter
        0,      // DisableAeroOff
        1,      // DisableDialog
        0,      // DisplayMode_Window
        0,      // ExDevice（#96 单独置 1）
        0,      // GamePad
        0,      // KeepAspectRatio
        16384,  // MaxTextureSize.Width
        16384,  // MaxTextureSize.Height
        0,      // NonPow2
        0,      // ResumeGame
        4,      // RTCount
        1,      // ScreenMode
        1920,   // Size_Full.Width
        1080,   // Size_Full.Height
        1856,   // Size_Max.Width
        1044,   // Size_Max.Height
        1280,   // Size_Window.Width
        720,    // Size_Window.Height
        1,      // SoftwareBuffer
        0,      // VSync
        -1,     // WindowsPos.x
        -1      // WindowsPos.y
    };
    private static final int EX_DEVICE_INDEX = 7;

    private static final class GameInfo {
        final String title;
        final boolean chineseScript;
        final boolean known96;
        final boolean known97;

        GameInfo(String title, boolean chineseScript, boolean known96, boolean known97) {
            this.title = title;
            this.chineseScript = chineseScript;
            this.known96 = known96;
            this.known97 = known97;
        }
    }

    private ToriiWillPlusCompat() {}

    /**
     * 是否为 WillPlus/ensemble AdvHD（Script.arc 内含 GameInfo ensemble 标记，或兼容旧
     * #96/#97 exe 识别）。null 安全、异常安全，只读 Script.arc 前 16KB。
     */
    public static boolean isWillPlusGame(File gameDir, File launchExe) {
        try {
            return detect(gameDir, launchExe) != null;
        }
        catch (Throwable t) {
            return false;
        }
    }

    /**
     * 按 Script.arc 的标题编码/脚本语言决定启动 locale；无法识别时返回 null 交给上层策略。
     * 中文 GBK 脚本 → zh_CN.UTF-8；日文 CP932 脚本（含外部 Hook 机翻）→ ja_JP.UTF-8。
     */
    public static String localeForGame(File gameDir, File launchExe) {
        try {
            GameInfo info = detect(gameDir, launchExe);
            if (info == null) return null;
            return info.chineseScript ? "zh_CN.UTF-8" : "ja_JP.UTF-8";
        }
        catch (Throwable t) {
            return null;
        }
    }

    /** 启动前写入注册表预设；识别到 WillPlus 并写入成功返回 true。 */
    public static boolean prepare(Container container, File gameDir, File launchExe) {
        if (container == null || gameDir == null || !gameDir.isDirectory()) return false;
        try {
            GameInfo info = detect(gameDir, launchExe);
            if (info == null || info.title == null || info.title.isEmpty()) return false;
            File userReg = new File(container.getRootDir(), ".wine/user.reg");
            if (!userReg.isFile()) {
                Log.w(TAG, "user.reg not found: " + userReg);
                return false;
            }
            String title = info.title;
            String key = REG_ROOT + title;
            String wowKey = WOW6432_REG_ROOT + title;
            int[] values = BASE_VALUES.clone();
            values[EX_DEVICE_INDEX] = info.known96 ? 1 : 0;
            boolean changed = ToriiRegistryFile.setDwordValues(userReg, key, DWORD_NAMES, values);
            boolean changedWow = ToriiRegistryFile.setDwordValues(userReg, wowKey, DWORD_NAMES, values);
            String gameTag = info.known96 ? "#96" : (info.known97 ? "#97" : (info.chineseScript ? "zh_CN" : "ja_JP"));
            Log.i(TAG, "WillPlus AdvHD " + gameTag + " registry "
                + (changed || changedWow ? "written" : "up-to-date")
                + " key=" + key + " wowKey=" + wowKey
                + " ExDevice=" + values[EX_DEVICE_INDEX]);
            return true;
        }
        catch (Throwable t) {
            Log.w(TAG, "prepare failed: " + t);
            return false;
        }
    }

    private static GameInfo detect(File gameDir, File launchExe) {
        File scriptRoot = gameDir;
        if (scriptRoot == null && launchExe != null) scriptRoot = launchExe.getParentFile();
        if (scriptRoot != null) {
            GameInfo info = parseScriptArc(new File(scriptRoot, SCRIPT_ARC));
            if (info != null) return info;
        }

        File launchDir = launchExe != null ? launchExe.getParentFile() : null;
        if (launchDir != null && (scriptRoot == null
            || !new File(launchDir, SCRIPT_ARC).equals(new File(scriptRoot, SCRIPT_ARC)))) {
            GameInfo info = parseScriptArc(new File(launchDir, SCRIPT_ARC));
            if (info != null) return info;
        }

        GameInfo byExe = detectByExe(launchExe);
        if (byExe != null) return byExe;
        if (gameDir != null) {
            File[] files = gameDir.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (f == null || !f.isFile()) continue;
                    byExe = detectByExe(f);
                    if (byExe != null) return byExe;
                }
            }
        }
        return null;
    }

    private static GameInfo parseScriptArc(File scriptArc) {
        if (scriptArc == null || !scriptArc.isFile()) return null;
        byte[] data = readPrefix(scriptArc, SCRIPT_PREFIX_BYTES);
        if (data == null || data.length == 0) return null;

        int idx = indexOf(data, ENSEMBLE_LUA);
        if (idx < 0) {
            // 旧格式/未压缩脚本兜底：只要能识别到 ensemble 标记就按 WillPlus 处理。
            if (indexOf(data, ENSEMBLE_RAW) < 0) return null;
            return new GameInfo(null, false, false, false);
        }
        int p = idx + ENSEMBLE_LUA.length;
        if (p + 5 > data.length || (data[p] & 0xff) != 0x04) {
            return new GameInfo(null, false, false, false);
        }
        long titleLen = le32(data, p + 1);
        if (titleLen <= 0 || titleLen > 256 || p + 5 + titleLen > data.length) {
            return new GameInfo(null, false, false, false);
        }
        byte[] raw = Arrays.copyOfRange(data, p + 5, p + 5 + (int) titleLen);
        int end = raw.length;
        while (end > 0 && raw[end - 1] == 0) end--;
        if (end <= 0) return new GameInfo(null, false, false, false);
        byte[] titleBytes = Arrays.copyOf(raw, end);
        boolean chinese = looksChineseTitleBytes(titleBytes);
        String title;
        if (chinese) {
            title = new String(titleBytes, Charset.forName("GBK")).trim();
        }
        else {
            Charset cp932 = cp932();
            title = new String(titleBytes, cp932).trim();
        }
        if (title.isEmpty()) return new GameInfo(null, chinese, false, false);
        return new GameInfo(title, chinese,
            TITLE_96.equals(title), TITLE_97.equals(title));
    }

    /**
     * 判断标题字节是 GBK 中文还是 CP932 日文：GBK 字节按 CP932 解码通常会大量出现
     * 半角片假名（0xA1..0xDF 单字节）或替换符，而正常日文 CP932 标题不会。
     */
    private static boolean looksChineseTitleBytes(byte[] raw) {
        try {
            String jp = new String(raw, cp932());
            int halfKana = 0;
            int replacement = 0;
            for (int i = 0; i < jp.length(); i++) {
                char c = jp.charAt(i);
                if (c == '\uFFFD') replacement++;
                else if (c >= 0xFF61 && c <= 0xFF9F) halfKana++;
            }
            return replacement > 0 || halfKana * 3 >= Math.max(1, jp.length());
        }
        catch (Throwable t) {
            return true;
        }
    }

    private static Charset cp932() {
        try {
            return Charset.forName("windows-31j");
        }
        catch (Throwable t) {
            return Charset.forName("Shift_JIS");
        }
    }

    private static GameInfo detectByExe(File exe) {
        if (exe == null || !exe.isFile()) return null;
        String name = exe.getName();
        boolean g96 = name.equalsIgnoreCase(EXE_96);
        boolean g97 = name.equalsIgnoreCase(EXE_97);
        if (!g96 && !g97) return null;
        File dir = exe.getParentFile();
        if (dir == null) return null;
        if (ToriiCompatAssets.findFile(dir, "hook.dll") == null
            && ToriiCompatAssets.findFile(dir, "cnpack") == null) {
            return null;
        }
        return new GameInfo(g96 ? TITLE_96 : TITLE_97, false, g96, g97);
    }

    private static byte[] readPrefix(File file, int maxBytes) {
        if (file == null || !file.isFile() || maxBytes <= 0) return null;
        long length = file.length();
        if (length <= 0) return null;
        int size = (int) Math.min(length, maxBytes);
        byte[] data = new byte[size];
        try (FileInputStream in = new FileInputStream(file)) {
            int off = 0;
            while (off < size) {
                int n = in.read(data, off, size - off);
                if (n < 0) break;
                off += n;
            }
            return off == size ? data : Arrays.copyOf(data, off);
        }
        catch (Throwable t) {
            return null;
        }
    }

    private static int indexOf(byte[] data, byte[] needle) {
        if (data == null || needle == null || needle.length == 0 || data.length < needle.length) return -1;
        outer:
        for (int i = 0; i <= data.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (data[i + j] != needle[j]) continue outer;
            }
            return i;
        }
        return -1;
    }

    private static long le32(byte[] data, int off) {
        return (data[off] & 0xffL) | ((data[off + 1] & 0xffL) << 8)
            | ((data[off + 2] & 0xffL) << 16) | ((data[off + 3] & 0xffL) << 24);
    }
}
