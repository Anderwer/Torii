package com.winlator.torii;

import android.content.Context;
import android.system.Os;
import android.util.Log;

import com.winlator.container.Container;
import com.winlator.core.FileUtils;

import java.io.File;
import java.util.Locale;

/**
 * 给 Wine 前缀补 CJK 字体。
 *
 * <p>真机/WSL 验证里 BGI 等引擎在字体目录只有西文字体时会报
 * {@code msgwndctrl._bp} 并拒绝启动；把系统里的 TTF/TTC/OTF 放进
 * {@code drive_c/windows/Fonts} 后恢复正常。Android 没有 Windows 字体目录，
 * 这里把系统自带字体（Noto CJK / DroidSansFallback 等）用符号链接接进前缀，
 * 不复制大文件、不额外占空间；重复启动幂等。
 */
public final class ToriiFontSetup {
    private static final String TAG = "ToriiFont";
    /** 部分 BGI 游戏（如 #92）按 Windows 字体族名「微软雅黑」精确匹配字体；
     *  Noto CJK 的 family 名不是它，FontSubstitutes 也不会反映到 GDI 枚举里。
     *  这里放一份 OFL 许可的 Sarasa Gothic SC 子集（GB2312）改名为「微软雅黑」的 TTF，
     *  由 ensureSystemFonts 装进 Wine Fonts，让 GDI 枚举能命中这个字体名。
     *  #115 等 Siglus 汉化同样按字体族名「新宋体」查找，缺该 family 会弹字体告警，
     *  另放一份改名为「新宋体」的子集 TTF，装法与「微软雅黑」别名相同。
     *  #54《Magical_Charming》官方中文版从 system.arc 加载内嵌 SourceHanSansSC-Bold.otf，
     *  但脚本按 PostScript 名「SourceHanSansSC-Bold」选字体；Wine 只按 family 匹配，
     *  该 OTF 的 family 是 Source Han Sans SC，缺这个别名会在 msgwndctrl._bp 报 0x328。
     *  这里再放一份来自 SourceHanSansSC-Bold 的子集，family 改为「SourceHanSansSC-Bold」。
     *  #77《シークレットラブ（仮）》汉化版在 zh_CN 下用 charset 134（GB2312）按字体族名
     *  「ＭＳ ゴシック」（全角）枚举字体，缺该 family 会让 Ethornell ipl._bp 报
     *  「指定されたフォント [ ＭＳ ゴシック ] の拡張情報は登録されていません」并黑屏；
     *  #47《AnimalxPanic》V2.0 汉化脚本同样请求「ＭＳ ゴシック」且含中文字形，
     *  这里另放一份 Sarasa SC 子集改名为全角「ＭＳ ゴシック」的 TTF，仅对带
     *  secretlove_chs.dll（#77）或 anipani.chs.dat（#47）的游戏安装，避免污染真实
     *  MS Gothic 与 #92 等 BGI 游戏。 */
    private static final String ALIAS_FONT_ASSET = "runtimes/fonts/msyh_alias.ttf";
    private static final String ALIAS_FONT_NAME = "torii_msyh_alias.ttf";
    private static final long ALIAS_FONT_SIZE = 2167640L;
    private static final String XINSONG_FONT_ASSET = "runtimes/fonts/xinsong_alias.ttf";
    private static final String XINSONG_FONT_NAME = "torii_xinsong_alias.ttf";
    private static final long XINSONG_FONT_SIZE = 2167624L;
    private static final String SOURCEHAN_FONT_ASSET = "runtimes/fonts/sourcehan_alias.ttf";
    private static final String SOURCEHAN_FONT_NAME = "torii_sourcehan_alias.ttf";
    private static final long SOURCEHAN_FONT_SIZE = 1612788L;
    private static final String MSGOTHIC_FONT_ASSET = "runtimes/fonts/msgothic_alias.ttf";
    private static final String MSGOTHIC_FONT_NAME = "torii_msgothic_alias.ttf";
    private static final long MSGOTHIC_FONT_SIZE = 2167636L;
    private static final String[] FONT_DIRS = {
        "/system/fonts",
        "/system/product/fonts",
        "/system_ext/fonts",
        "/vendor/fonts",
        "/data/fonts"
    };

    /** 把日文/中文常见 Windows 字体名映射到 Android 自带 Noto CJK，避免游戏按名字挑字体失败。
     *  MS Gothic/MS Mincho 系列不在此表：RuntimePack 的 /usr/share/fonts 自带真实 msgothic.ttc，
     *  用 Noto 替换反而会让 BGI 引擎找不到「ＭＳ ゴシック」的字体扩展信息。 */
    private static final String[][] FONT_SUBSTITUTES = {
        {"Meiryo", "Noto Sans CJK JP"},
        {"Yu Gothic", "Noto Sans CJK JP"},
        {"Yu Mincho", "Noto Serif CJK JP"},
        {"SimSun", "Noto Sans CJK SC"},
        {"NSimSun", "Noto Sans CJK SC"},
        {"SimHei", "Noto Sans CJK SC"},
        {"Microsoft YaHei", "Noto Sans CJK SC"},
        {"Microsoft YaHei UI", "Noto Sans CJK SC"},
        {"新宋体", "Noto Sans CJK SC"},
        {"宋体", "Noto Sans CJK SC"},
        {"黑体", "Noto Sans CJK SC"},
        {"微软雅黑", "Noto Sans CJK SC"},
        {"楷体", "Noto Sans CJK SC"},
        {"Source Han Sans SC", "Noto Sans CJK SC"},
        {"Source Han Serif SC", "Noto Serif CJK SC"},
        {"思源黑体", "Noto Sans CJK SC"},
        {"思源宋体", "Noto Serif CJK SC"},
        {"Sarasa Gothic", "Noto Sans CJK SC"},
        {"Sarasa Gothic SC", "Noto Sans CJK SC"},
        {"Sarasa Gothic TC", "Noto Sans CJK SC"},
        {"Sarasa Gothic HC", "Noto Sans CJK SC"},
        {"更纱黑体", "Noto Sans CJK SC"}
    };

    private ToriiFontSetup() {}

    /** 返回本次新链接的字体数量；目录不存在/无权限时静默返回 0。 */
    public static int ensureSystemFonts(Context context, Container container) {
        if (container == null) return 0;
        try {
            File fontsDir = new File(container.getRootDir(), ".wine/drive_c/windows/Fonts");
            if (!fontsDir.isDirectory() && !fontsDir.mkdirs()) return 0;

            int linked = 0;
            // 恢复 Wine 自带字体（容器模板里原本是指向 rootfs 的符号链接；历史上曾被调试开关误删）。
            File rootfsDir = container.getRootDir().getParentFile() != null
                ? container.getRootDir().getParentFile().getParentFile() : null;
            if (rootfsDir != null) {
                linked += linkFontsDir(new File(rootfsDir, "opt/wine/share/wine/fonts"), fontsDir);
            }
            removeOldSystemFontLinks(fontsDir);
            if (context != null) {
                linked += installAliasFont(context, container, fontsDir,
                    ALIAS_FONT_NAME, ALIAS_FONT_ASSET, ALIAS_FONT_SIZE, "微软雅黑");
                linked += installAliasFont(context, container, fontsDir,
                    XINSONG_FONT_NAME, XINSONG_FONT_ASSET, XINSONG_FONT_SIZE, "新宋体");
                linked += installAliasFont(context, container, fontsDir,
                    SOURCEHAN_FONT_NAME, SOURCEHAN_FONT_ASSET, SOURCEHAN_FONT_SIZE,
                    "SourceHanSansSC-Bold");
            }
            boolean hasNoto = false;
            File cjkSource = null;
            for (String dirPath : FONT_DIRS) {
                File dir = new File(dirPath);
                if (!dir.isDirectory()) continue;
                File[] files = dir.listFiles();
                if (files == null) continue;
                for (File font : files) {
                    if (!font.isFile()) continue;
                    String lower = font.getName().toLowerCase(Locale.ROOT);
                    boolean noto = lower.equals("notosanscjk-regular.ttc") || lower.equals("notoserifcjk-regular.ttc");
                    if (!noto) continue;
                    hasNoto = true;
                    if (cjkSource == null && lower.equals("notosanscjk-regular.ttc")) cjkSource = font;
                    linked += linkFont(font, fontsDir);
                }
            }
            // 没有 Noto CJK 的 ROM 退回到 DroidSansFallback（只接一个，避免 300+ 字体耗尽 32 位地址空间）。
            if (!hasNoto) {
                for (String dirPath : FONT_DIRS) {
                    File dir = new File(dirPath);
                    if (!dir.isDirectory()) continue;
                    File[] files = dir.listFiles();
                    if (files == null) continue;
                    for (File font : files) {
                        if (!font.isFile()) continue;
                        String lower = font.getName().toLowerCase(Locale.ROOT);
                        if (!lower.startsWith("droidsansfallback")) continue;
                        linked += linkFont(font, fontsDir);
                        if (cjkSource == null) cjkSource = font;
                        break;
                    }
                    if (linked > 0) break;
                }
            }
            if (cjkSource != null) removeCjkAliasLinks(fontsDir);
            removeAliasFontRegistrations(container);
            if (rootfsDir != null) registerRootfsFonts(container, rootfsDir);
            ensureFontSubstitutes(container);
            if (linked > 0) {
                Log.i(TAG, "linked " + linked + " system font(s) into " + fontsDir);
            }
            return linked;
        }
        catch (Throwable t) {
            Log.w(TAG, "font setup failed: " + t);
            return 0;
        }
    }

    /**
     * 把游戏目录自带的字体（如 FAVORITE 汉化补丁的 Sarasa Gothic）链接进 Wine 字体目录。
     * DirectWrite 不认 FontSubstitutes，只有字体文件真正在 Fonts 目录里才能按字体族名找到。
     */
    public static int ensureGameFonts(Context context, Container container, File gameDir) {
        if (container == null || gameDir == null || !gameDir.isDirectory()) return 0;
        try {
            File fontsDir = new File(container.getRootDir(), ".wine/drive_c/windows/Fonts");
            if (!fontsDir.isDirectory() && !fontsDir.mkdirs()) return 0;
            int linked = 0;
            int scanned = 0;
            Log.i(TAG, "scan game fonts in " + gameDir.getAbsolutePath() + " fontDir=" + new File(gameDir, "font").isDirectory());
            java.util.List<File> dirs = new java.util.ArrayList<>();
            dirs.add(gameDir);
            for (String name : new String[]{"font", "Fonts", "fonts", "Font", "字体"}) {
                File dir = new File(gameDir, name);
                if (dir.isDirectory()) dirs.add(dir);
            }
            java.util.List<File> gameFonts = new java.util.ArrayList<>();
            java.util.Set<String> gameFontNames = new java.util.HashSet<>();
            for (File dir : dirs) {
                File[] files = dir.listFiles();
                if (files == null) continue;
                for (File font : files) {
                    if (!font.isFile()) continue;
                    String lower = font.getName().toLowerCase(Locale.ROOT);
                    if (!lower.endsWith(".ttf") && !lower.endsWith(".ttc") && !lower.endsWith(".otf")) continue;
                    // 根目录可能有上百 MB 的字体/资源文件，跳过明显过大的字体包
                    if (font.length() > 40L * 1024 * 1024) continue;
                    gameFonts.add(font);
                    gameFontNames.add(lower);
                }
            }
            // Torii 所有游戏共用同一个 prefix：之前某款游戏复制进来的字体（如 #41 的
            // MSGothic_SimHei_cnjp.ttf，family 也叫 MS Gothic/ＭＳ ゴシック）会一直残留在
            // Fonts 目录和注册表里，污染后面 BGI 等游戏的字体匹配。rootfs/系统字体都是符号链接，
            // 这里只清理普通文件里不属于当前游戏的那些。
            java.util.Set<String> removed = new java.util.HashSet<>();
            File[] existing = fontsDir.listFiles();
            if (existing != null) {
                for (File f : existing) {
                    if (!f.isFile() || FileUtils.isSymlink(f)) continue;
                    String lower = f.getName().toLowerCase(Locale.ROOT);
                    if (!lower.endsWith(".ttf") && !lower.endsWith(".ttc") && !lower.endsWith(".otf")) continue;
                    if (gameFontNames.contains(lower) || lower.equals(ALIAS_FONT_NAME)
                        || lower.equals(XINSONG_FONT_NAME)
                        || lower.equals(SOURCEHAN_FONT_NAME)
                        || lower.equals(MSGOTHIC_FONT_NAME)) {
                        continue;
                    }
                    if (f.delete()) removed.add(f.getName());
                }
            }
            if (!removed.isEmpty()) {
                String fontsKey = "Software\\Microsoft\\Windows NT\\CurrentVersion\\Fonts";
                ToriiRegistryFile.removeStringValuesByData(new File(container.getRootDir(), ".wine/system.reg"), fontsKey, removed);
                ToriiRegistryFile.removeStringValuesByData(new File(container.getRootDir(), ".wine/user.reg"), fontsKey, removed);
                Log.i(TAG, "removed stale game font(s): " + removed);
                ensureSystemFonts(context, container);
            }
            if (context != null && (ToriiCompatAssets.findFile(gameDir, "secretlove_chs.dll") != null
                || ToriiAnimalxPanicCompat.isGame(gameDir))) {
                linked += installAliasFont(context, container, fontsDir,
                    MSGOTHIC_FONT_NAME, MSGOTHIC_FONT_ASSET, MSGOTHIC_FONT_SIZE,
                    "ＭＳ ゴシック");
            }
            for (File font : gameFonts) {
                scanned++;
                linked += copyFont(font, fontsDir);
                registerFont(new File(container.getRootDir(), ".wine/system.reg"), font);
            }
            if (linked > 0 || scanned > 0) Log.i(TAG, "linked " + linked + "/" + scanned + " game font(s) from " + gameDir.getName());
            return linked;
        }
        catch (Throwable t) {
            Log.w(TAG, "game font setup failed: " + t);
            return 0;
        }
    }

    private static int installAliasFont(Context context, Container container, File fontsDir,
                                        String aliasName, String asset, long expectedSize,
                                        String family) {
        File aliasTarget = new File(fontsDir, aliasName);
        if (aliasTarget.isFile() && aliasTarget.length() == expectedSize) return 0;
        aliasTarget.delete();
        FileUtils.copy(context, asset, aliasTarget);
        if (!aliasTarget.isFile()) return 0;
        registerFont(new File(container.getRootDir(), ".wine/system.reg"), aliasTarget);
        Log.i(TAG, "installed font alias " + aliasName + " -> " + family);
        return 1;
    }

    /** 旧版本用 Noto CJK 的符号链接冒充 msgothic.ttc/MS Gothic.ttf 等 Windows 字体名；
     *  真机 rootfs 的 /usr/share/fonts 已带真实 msgothic.ttc/simhei.ttf，这些同名链接会抢走
     *  「ＭＳ ゴシック」字体匹配，导致 BGI 引擎报 msgwndctrl._bp/卡死，这里清掉残留别名。 */
    private static final String[] CJK_FONT_ALIASES = {
        "msgothic.ttc", "msgothic.ttf", "MS Gothic.ttf",
        "msmincho.ttc", "msmincho.ttf",
        "simsun.ttc", "simsun.ttf", "simhei.ttf",
        "msyh.ttc", "msyh.ttf", "msyhbd.ttc",
        "mingliu.ttc", "mingliu.ttf"
    };

    private static void removeCjkAliasLinks(File fontsDir) {
        for (String alias : CJK_FONT_ALIASES) {
            File target = new File(fontsDir, alias);
            if (!target.exists() && !FileUtils.isSymlink(target)) continue;
            try {
                target.delete();
            }
            catch (Throwable ignored) {}
        }
    }

    /** 清理历史上 ensureGameFonts 给别名文件写下的 Fonts 注册（如 "MS Gothic (TrueType)"="msgothic.ttf"），
     *  避免别名符号链接被 Wine 当成同名真实字体加载，破坏 BGI 字体枚举。当前游戏自带字体随后会重新注册。 */
    private static void removeAliasFontRegistrations(Container container) {
        try {
            File regFile = new File(container.getRootDir(), ".wine/system.reg");
            if (!regFile.isFile()) return;
            java.util.Set<String> aliases = new java.util.HashSet<>();
            for (String alias : CJK_FONT_ALIASES) aliases.add(alias);
            ToriiRegistryFile.removeStringValuesByData(regFile,
                "Software\\Microsoft\\Windows NT\\CurrentVersion\\Fonts", aliases);
        }
        catch (Throwable ignored) {}
    }

    private static void removeOldSystemFontLinks(File fontsDir) {
        File[] files = fontsDir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (!FileUtils.isSymlink(f)) continue;
            try {
                String target = Os.readlink(f.getAbsolutePath());
                if (target.startsWith("/system/") || target.startsWith("/system_ext/")
                    || target.startsWith("/vendor/") || target.startsWith("/data/fonts")) {
                    f.delete();
                }
            }
            catch (Throwable ignored) {}
        }
    }

    private static int linkFont(File font, File fontsDir) {
        File target = new File(fontsDir, font.getName());
        if (target.exists() || FileUtils.isSymlink(target)) return 0;
        try {
            Os.symlink(font.getAbsolutePath(), target.getAbsolutePath());
            return 1;
        }
        catch (Throwable t) {
            return 0;
        }
    }

    /** 游戏自带字体复制进 Fonts（symlink 在 proot 里可能解析失败，游戏字体文件通常很小/共用容器只占一份）。 */
    private static int copyFont(File font, File fontsDir) {
        File target = new File(fontsDir, font.getName());
        try {
            if (FileUtils.isSymlink(target)) {
                target.delete();
            }
            if (target.isFile() && target.length() == font.length()) return 0;
            FileUtils.copy(font, target);
            return target.isFile() ? 1 : 0;
        }
        catch (Throwable t) {
            Log.w(TAG, "copy game font failed: " + t);
            return 0;
        }
    }

    private static int linkFontsDir(File dir, File fontsDir) {
        if (dir == null || !dir.isDirectory()) return 0;
        File[] files = dir.listFiles();
        if (files == null) return 0;
        int linked = 0;
        for (File font : files) {
            if (!font.isFile()) continue;
            String name = font.getName();
            String lower = name.toLowerCase(Locale.ROOT);
            if (!lower.endsWith(".ttf") && !lower.endsWith(".ttc") && !lower.endsWith(".otf")) continue;
            File target = new File(fontsDir, name);
            if (target.exists() || FileUtils.isSymlink(target)) continue;
            try {
                Os.symlink(font.getAbsolutePath(), target.getAbsolutePath());
                linked++;
            }
            catch (Throwable ignored) {}
        }
        return linked;
    }

    /** 把字体文件注册进 HKLM Fonts，并写入 FontSubstitutes（GDI 字体替换实际读的是 HKLM）。 */
    private static void registerFont(File regFile, File font) {
        if (regFile == null || !regFile.isFile()) return;
        try {
            String fileName = font.getName();
            java.util.Set<String> names = readFontFamilyNames(font);
            Log.i(TAG, "font names " + fileName + " -> " + names);
            for (String name : names) {
                boolean ok = ToriiRegistryFile.setStringValue(regFile,
                    "Software\\Microsoft\\Windows NT\\CurrentVersion\\Fonts",
                    name + " (TrueType)", fileName);
                Log.i(TAG, "register font '" + name + "' -> " + ok);
            }
        }
        catch (Throwable ignored) {}
    }

    /**
     * 把 rootfs /usr/share/fonts 里的真实 Windows famliy 字体（simhei/simsun/msyh/
     * mingliu/msgothic 等）用 Wine Z: 路径显式注册进 HKLM Fonts。之前只依赖 Wine 的
     * fontconfig 扫描，不同 Android ROM/调试环境选中的 family 和 charset 不稳定；
     * 显式注册后，汉化补丁按「黑体/微软雅黑/新宋体/ＭＳ ゴシック」取字体时能稳定命中
     * 对应的中/日文字体文件，GDI DC 的 font_code_page 也更可预测。
     */
    private static void registerRootfsFonts(Container container, File rootfsDir) {
        if (container == null || rootfsDir == null) return;
        File regFile = new File(container.getRootDir(), ".wine/system.reg");
        File dir = new File(rootfsDir, "usr/share/fonts");
        if (!regFile.isFile() || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        java.util.ArrayList<String> names = new java.util.ArrayList<>();
        java.util.ArrayList<String> values = new java.util.ArrayList<>();
        for (File font : files) {
            if (font == null || !font.isFile()) continue;
            String lower = font.getName().toLowerCase(Locale.ROOT);
            if (!lower.endsWith(".ttf") && !lower.endsWith(".ttc") && !lower.endsWith(".otf")) continue;
            if (font.length() > 40L * 1024 * 1024) continue;
            String winPath = "Z:\\usr\\share\\fonts\\" + font.getName();
            for (String name : readFontFamilyNames(font)) {
                names.add(name + " (TrueType)");
                values.add(winPath);
            }
        }
        if (names.isEmpty()) return;
        boolean ok = ToriiRegistryFile.setStringValues(regFile,
            "Software\\Microsoft\\Windows NT\\CurrentVersion\\Fonts",
            names.toArray(new String[0]), values.toArray(new String[0]));
        if (ok) Log.i(TAG, "registered " + names.size() + " rootfs font family name(s)");
    }

    /**
     * 读取 TTF/OTF/TTC（首个 face）name 表的 family / full name，保留英文和本地化名称
     * （如 Microsoft YaHei + 微软雅黑 / SimHei + 黑体），便于按 Windows 原字体名或中文名命中。
     */
    private static java.util.Set<String> readFontFamilyNames(File font) {
        java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
        try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(font, "r")) {
            if (raf.length() < 12) return names;
            raf.seek(0);
            byte[] lead = new byte[16];
            int leadLen = raf.read(lead);
            long fontStart = 0;
            if (leadLen >= 16 && lead[0] == 't' && lead[1] == 't' && lead[2] == 'c' && lead[3] == 'f') {
                long firstOffset = ((lead[12] & 0xffL) << 24) | ((lead[13] & 0xffL) << 16)
                    | ((lead[14] & 0xffL) << 8) | (lead[15] & 0xffL);
                if (firstOffset < raf.length()) fontStart = firstOffset;
            }
            raf.seek(fontStart);
            byte[] head = new byte[12];
            raf.readFully(head);
            int numTables = ((head[4] & 0xff) << 8) | (head[5] & 0xff);
            long nameOffset = -1;
            long nameLength = 0;
            for (int i = 0; i < numTables; i++) {
                byte[] rec = new byte[16];
                raf.readFully(rec);
                if (rec[0] == 'n' && rec[1] == 'a' && rec[2] == 'm' && rec[3] == 'e') {
                    nameOffset = ((rec[8] & 0xffL) << 24) | ((rec[9] & 0xffL) << 16)
                        | ((rec[10] & 0xffL) << 8) | (rec[11] & 0xffL);
                    nameLength = ((rec[12] & 0xffL) << 24) | ((rec[13] & 0xffL) << 16)
                        | ((rec[14] & 0xffL) << 8) | (rec[15] & 0xffL);
                    break;
                }
            }
            if (nameOffset < 0 || nameLength <= 0 || nameLength > 2 * 1024 * 1024) return names;
            raf.seek(nameOffset);
            byte[] table = new byte[(int) nameLength];
            raf.readFully(table);
            int count = ((table[2] & 0xff) << 8) | (table[3] & 0xff);
            int stringOffset = ((table[4] & 0xff) << 8) | (table[5] & 0xff);
            for (int i = 0; i < count; i++) {
                int p = 6 + i * 12;
                if (p + 12 > table.length) break;
                int platform = ((table[p] & 0xff) << 8) | (table[p + 1] & 0xff);
                int nameId = ((table[p + 6] & 0xff) << 8) | (table[p + 7] & 0xff);
                int length = ((table[p + 8] & 0xff) << 8) | (table[p + 9] & 0xff);
                int offset = ((table[p + 10] & 0xff) << 8) | (table[p + 11] & 0xff);
                if (nameId != 1 && nameId != 4 && nameId != 16) continue;
                int start = stringOffset + offset;
                if (start < 0 || start + length > table.length) continue;
                String s;
                if (platform == 0 || platform == 3) {
                    s = new String(table, start, length, java.nio.charset.StandardCharsets.UTF_16BE);
                }
                else {
                    s = new String(table, start, length, java.nio.charset.StandardCharsets.ISO_8859_1);
                }
                s = s.trim();
                if (s.isEmpty() || s.length() > 80) continue;
                names.add(s);
                if (names.size() >= 24) break;
            }
        }
        catch (Throwable ignored) {}
        return names;
    }

    private static void ensureFontSubstitutes(Container container) {
        try {
            String[] names = new String[FONT_SUBSTITUTES.length];
            String[] values = new String[FONT_SUBSTITUTES.length];
            for (int i = 0; i < FONT_SUBSTITUTES.length; i++) {
                names[i] = FONT_SUBSTITUTES[i][0];
                values[i] = resolveFontSubstitute(container, names[i], FONT_SUBSTITUTES[i][1]);
            }
            for (String regName : new String[]{"user.reg", "system.reg"}) {
                File regFile = new File(container.getRootDir(), ".wine/" + regName);
                if (!regFile.isFile()) continue;
                for (String key : new String[]{
                    "Software\\Microsoft\\Windows NT\\CurrentVersion\\FontSubstitutes",
                    "Software\\Microsoft\\Windows\\CurrentVersion\\FontSubstitutes"
                }) {
                    java.util.Set<String> stale = new java.util.HashSet<>(java.util.Arrays.asList(
                        "MS Gothic", "MS UI Gothic", "MS Mincho", "ＭＳ ゴシック", "ＭＳ 明朝"));
                    ToriiRegistryFile.removeStringValuesByName(regFile, key, stale);
                    ToriiRegistryFile.setStringValues(regFile, key, names, values);
                }
            }
        }
        catch (Throwable ignored) {}
    }

    /** 有真实 Windows family 字体时优先映射到它，避免 Android Noto CJK 的 charset/字面差异。 */
    private static String resolveFontSubstitute(Container container, String name, String fallback) {
        if (container == null || name == null) return fallback;
        if (name.equals("SimSun") || name.equals("NSimSun")
            || name.equals("宋体") || name.equals("新宋体")) {
            if (hasRootfsFont(container, "simsun.ttc")) return "SimSun";
        }
        else if (name.equals("SimHei") || name.equals("黑体")) {
            if (hasRootfsFont(container, "simhei.ttf")) return "SimHei";
        }
        else if (name.equals("Microsoft YaHei") || name.equals("Microsoft YaHei UI")
            || name.equals("微软雅黑")) {
            if (hasRootfsFont(container, "msyh.ttc")) return "Microsoft YaHei";
        }
        return fallback;
    }

    private static boolean hasRootfsFont(Container container, String name) {
        try {
            File rootDir = container.getRootDir();
            File rootfsDir = rootDir.getParentFile() != null
                ? rootDir.getParentFile().getParentFile() : null;
            return rootfsDir != null && new File(new File(rootfsDir, "usr/share/fonts"), name).isFile();
        }
        catch (Throwable t) {
            return false;
        }
    }
}
