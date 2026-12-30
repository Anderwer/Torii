package com.winlator.torii;

import com.winlator.torii.compat.ToriiPeFacts;
import com.winlator.torii.core.engine.EngineType;
import com.winlator.win32.PEParser;

import java.io.File;
import java.util.Locale;

/** 按引擎与文件内容决定的纯兼容策略（不写运行时容器）。 */
public final class ToriiEnginePolicy {
    private ToriiEnginePolicy() {}

    /**
     * 汉化补丁的 exe（PE 版本信息里是简体字）内部 ANSI 字符串多半是 GBK，
     * 需要 LC_ALL=zh_CN.UTF-8 让 GetACP() 返回 936；否则像椎名里緒这种用
     * RegOpenKeyExA 查安装键的游戏会把 GBK 键名按 CP932 解成乱码，直接判「安装不正确」。
     * 只收不会出现在日文里的简体字，避免把日文游戏误判。
     */
    private static final String SIMPLIFIED_MARKERS =
        "汉们这说为过还进发觉现实际从对开团体网组视书长门问题风飞让认识计划电话请谢谁语读听讲买爱鸟马东车乐经样么"
        + "牵绊闪吕纸术华龙图线战云愿织仪补简译复运关应单双击删库导归护链变边选换录视频绘错败绩备软盘载权"
        + "费发布转载说明反馈检测验证签驱动网络连接设备设置选项价格免费错误";

    /** 这次启动用哪个 locale；目前只有「中文汉化」和默认日文两种。 */
    public static String localeForGame(EngineType engine, File exe) {
        // BoxedApp 中文重打包 exe（及同目录 ASCII 别名）：虚拟文件路径按 GBK 保存，
        // 必须 ACP=936（zh_CN）才能加载中文剧本，否则回退磁盘日文资源。
        if (ToriiGameDataCompat.isBoxedAppWrapper(exe)
            && (looksChinesePatched(exe)
                || looksChinesePatched(ToriiGameDataCompat.resolveBoxedAppWrapperSource(exe)))) {
            return "zh_CN.UTF-8";
        }
        // CATSYSTEM2：Themida 壳的汉化补丁（内部 ANSI 字符串为 GBK）需要 zh_CN；
        // 普通日文版及 .detour/.enigma1 等其它壳仍按引擎要求走 ja_JP。
        if (engine == EngineType.CATSYSTEM2) {
            if (ToriiPeFacts.isThemidaProtected(exe) && looksChinesePatched(exe)) {
                return "zh_CN.UTF-8";
            }
            return "ja_JP.UTF-8";
        }
        // WillPlus AdvHD：Script.arc 是 CP932 日文时（含 hook.dll/MyHook 机翻）必须
        // ja_JP 保证资源路径；Script.arc 已替换成 GBK 中文脚本时反而需要 zh_CN。
        // 由 Script.arc GameInfo 的标题编码统一判断，不能只看中文 exe 名。
        String willPlusLocale = ToriiWillPlusCompat.localeForGame(
            exe != null ? exe.getParentFile() : null, exe);
        if (willPlusLocale != null) return willPlusLocale;
        return looksChinesePatched(exe) ? "zh_CN.UTF-8" : "ja_JP.UTF-8";
    }

    /** 文件名/目录/PE 版本信息/补丁标记是否表明这是简体中文汉化版。 */
    public static boolean looksChinesePatched(File exe) {
        if (exe == null || !exe.isFile()) return false;
        try {
            // 汉化版文件名常带 -chs/_chs，目录常带 patch.chs；这种 exe 的 PE 版本信息可能还是
            // TVP(KIRIKIRI) 英文，单靠 PE 文本识别不到。若误判成 ja_JP(CP932)，路径里的简体字
            // （如“蓝”）会被 Wine ANSI 转换弄成 '?'，直接「ファイルが見つかりません」启动失败。
            String lower = exe.getName().toLowerCase(Locale.ROOT);
            int dot = lower.lastIndexOf('.');
            String base = dot > 0 ? lower.substring(0, dot) : lower;
            if (base.endsWith("chs") || base.contains("-chs") || base.contains("_chs")
                || base.contains(".chs")
                || base.endsWith("_cn") || base.endsWith("-cn") || base.endsWith("_zh")
                || base.endsWith("-zh") || base.contains("zh_cn") || base.contains("zh-cn")
                || base.contains("zhcn") || base.contains("_gbk") || base.contains("gb2312")
                || base.contains("simplified") || base.contains("简体") || base.contains("简中")
                || base.contains("官中") || base.contains("汉化") || base.contains("中文")
                // AI 机翻补丁常用 gpt/sonnet/deepseek/_ai 命名，文本是中文。
                || base.endsWith("_ai") || base.contains("_gpt") || base.contains("gpt4o")
                || base.contains("claude") || base.contains("sonnet") || base.contains("deepseek")) {
                return true;
            }
            // 汉化补丁把 exe 改名成简体中文游戏名（如「牵绊闪耀的恋之伊吕波.exe」）时，
            // 文件名里的简体专用字也能说明它走中文 codepage。
            for (int i = 0; i < base.length(); i++) {
                char c = base.charAt(i);
                if (c != '体' && SIMPLIFIED_MARKERS.indexOf(c) >= 0) return true;
            }
            File dir = exe.getParentFile();
            if (dir != null) {
                if (dirHasChinesePatchFiles(dir, base)) return true;
                String dirName = dir.getName();
                if (dirName.contains("汉化") || dirName.contains("中文")
                    || dirName.contains("简体") || dirName.contains("简中")
                    || dirName.contains("官中") || dirName.contains("机翻")
                    || dirName.contains("翻译")) return true;
            }
        }
        catch (Throwable ignored) {}
        try {
            PEParser.FileVersionInfo info = PEParser.getFileVersionInfo(exe);
            if (info != null) {
                if (info.hasSimplifiedChineseTable) return true;
                String text = nz(info.Comments) + nz(info.CompanyName) + nz(info.FileDescription)
                    + nz(info.FileVersion) + nz(info.InternalName) + nz(info.LegalCopyright)
                    + nz(info.LegalTrademarks) + nz(info.OriginalFilename) + nz(info.PrivateBuild)
                    + nz(info.ProductName) + nz(info.ProductVersion) + nz(info.SpecialBuildprivate);
                for (int i = 0; i < SIMPLIFIED_MARKERS.length(); i++) {
                    char c = SIMPLIFIED_MARKERS.charAt(i);
                    // 「体」也是日文常用字（本体/体験版），不能单独作为简体判据。
                    if (c != '体' && text.indexOf(c) >= 0) return true;
                }
            }
        }
        catch (Throwable ignored) {}
        return false;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    /**
     * 扫描游戏根目录的补丁标记（大小写不敏感，兼容 Linux 的大小写敏感文件系统）：
     * patch.chs / patch_cn / _StartGameZH.bat / 同名 _chs.dll/_cn.dll/_zh.dll 等。
     */
    private static boolean dirHasChinesePatchFiles(File dir, String base) {
        String[] names = dir.list();
        if (names == null) return false;
        String baseLower = base == null ? "" : base.toLowerCase(Locale.ROOT);
        for (String name : names) {
            if (name == null) continue;
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.equals("patch.chs") || lower.equals("patch_cn")
                || lower.equals("patch_zh") || lower.equals("patch_gbk")
                || lower.equals("_startgamezh.bat")) {
                return true;
            }
            if (!lower.endsWith(".dll")) continue;
            if (!baseLower.isEmpty()
                && (lower.equals(baseLower + "_cn.dll")
                    || lower.equals(baseLower + "_chs.dll")
                    || lower.equals(baseLower + "_zh.dll")
                    || lower.equals(baseLower + "_gbk.dll"))) {
                return true;
            }
            if (lower.endsWith("_chs.dll") || lower.endsWith("-chs.dll")
                || lower.endsWith("_cn.dll") || lower.endsWith("-cn.dll")
                || lower.endsWith("_zh.dll") || lower.endsWith("-zh.dll")
                || lower.contains("汉化")) {
                return true;
            }
        }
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
