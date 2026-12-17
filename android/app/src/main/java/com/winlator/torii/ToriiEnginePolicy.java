package com.winlator.torii;

import com.winlator.torii.core.engine.EngineType;
import com.winlator.win32.PEParser;

import java.io.File;
import java.util.Locale;

/** 按引擎决定的纯兼容策略（不读写文件系统/运行时容器）。 */
public final class ToriiEnginePolicy {
    private ToriiEnginePolicy() {}

    /**
     * 汉化补丁的 exe（PE 版本信息里是简体字）内部 ANSI 字符串多半是 GBK，
     * 需要 LC_ALL=zh_CN.UTF-8 让 GetACP() 返回 936；否则像椎名里緒这种用
     * RegOpenKeyExA 查安装键的游戏会把 GBK 键名按 CP932 解成乱码，直接判「安装不正确」。
     * 只收不会出现在日文里的简体字，避免把日文游戏误判。
     */
    private static final String SIMPLIFIED_MARKERS =
        "汉们这说为过还进发觉现实际从对开团体网组视书长门问题风飞让认识计划电话请谢谁语读听讲买爱鸟马东车乐经样么";

    /** 这次启动用哪个 locale；目前只有「中文汉化」和默认日文两种。 */
    public static String localeForGame(EngineType engine, File exe) {
        return looksChinesePatched(exe) ? "zh_CN.UTF-8" : "ja_JP.UTF-8";
    }

    private static boolean looksChinesePatched(File exe) {
        if (exe == null || !exe.isFile()) return false;
        try {
            // 汉化版文件名常带 -chs/_chs，目录常带 patch.chs；这种 exe 的 PE 版本信息可能还是
            // TVP(KIRIKIRI) 英文，单靠 PE 文本识别不到。若误判成 ja_JP(CP932)，路径里的简体字
            // （如“蓝”）会被 Wine ANSI 转换弄成 '?'，直接「ファイルが見つかりません」启动失败。
            String lower = exe.getName().toLowerCase(Locale.ROOT);
            int dot = lower.lastIndexOf('.');
            String base = dot > 0 ? lower.substring(0, dot) : lower;
            if (base.endsWith("chs") || base.contains("-chs") || base.contains("_chs")
                || base.contains("汉化") || base.contains("中文")) {
                return true;
            }
            File dir = exe.getParentFile();
            if (dir != null) {
                if (new File(dir, "patch.chs").isFile()) return true;
                String dirName = dir.getName();
                if (dirName.contains("汉化") || dirName.contains("中文")) return true;
            }
        }
        catch (Throwable ignored) {}
        try {
            PEParser.FileVersionInfo info = PEParser.getFileVersionInfo(exe);
            if (info != null) {
                String text = (info.ProductName == null ? "" : info.ProductName)
                    + (info.FileDescription == null ? "" : info.FileDescription);
                for (int i = 0; i < SIMPLIFIED_MARKERS.length(); i++) {
                    if (text.indexOf(SIMPLIFIED_MARKERS.charAt(i)) >= 0) return true;
                }
            }
        }
        catch (Throwable ignored) {}
        return false;
    }

    /** 需要按 RIO.INI 自动补安装登记的引擎（椎名里緒）。 */
    public static boolean needsShiinaRioRegistry(EngineType engine) {
        return engine == EngineType.SHIINARIO;
    }

    /** BGI/Ethornell 需要把光盘 8.3 短名补回引擎要找的长文件名。 */
    public static boolean needsBgiMovieNames(EngineType engine) {
        return engine == EngineType.ETHORNELL;
    }
}
