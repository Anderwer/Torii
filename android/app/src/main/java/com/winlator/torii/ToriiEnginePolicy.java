package com.winlator.torii;

import com.winlator.torii.core.engine.EngineType;
import com.winlator.win32.PEParser;

import java.io.File;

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
            PEParser.FileVersionInfo info = PEParser.getFileVersionInfo(exe);
            if (info == null) return false;
            String text = (info.ProductName == null ? "" : info.ProductName)
                + (info.FileDescription == null ? "" : info.FileDescription);
            for (int i = 0; i < SIMPLIFIED_MARKERS.length(); i++) {
                if (text.indexOf(SIMPLIFIED_MARKERS.charAt(i)) >= 0) return true;
            }
        }
        catch (Throwable ignored) {}
        return false;
    }

    /** 这个引擎是不是老式 32 位、容易在 new wow64 上出问题的类型。 */
    public static boolean preferLegacyWine(EngineType engine) {
        if (engine == null) return false;
        switch (engine) {
            case SHIINARIO:
            case ETHORNELL:
            case REALLIVE:
            case AVG32:
            case ARTEMIS:
            case FVP:
            case UK2:
            case SYSTEMNNN:
            case XSYS35:
            case XSYS4:
            case ONS:
            case KIRIKIRI:
            case YURIS:
            case CATSYSTEM2:
                return true;
            default:
                return false;
        }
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
