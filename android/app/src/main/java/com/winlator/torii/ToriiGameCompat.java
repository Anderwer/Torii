package com.winlator.torii;

import android.content.Context;
import android.system.Os;
import android.util.Log;

import com.winlator.container.Container;
import com.winlator.core.FileUtils;
import com.winlator.torii.compat.ToriiPeFacts;
import com.winlator.torii.core.engine.EngineType;

import java.io.File;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * 启动前的游戏兼容处理入口（只在入口 Activity 调用）。
 *
 * <p>把 130 款游戏实测中确认有效的通用修复集中到一处：系统 CJK 字体、BGI.gdb、
 * minori genesis 序列号/补丁、Enigma 虚拟文件、Siglus 补丁合并与 DLL 注入、
 * WillPlus AdvHD 注册表预设、AheadLib winmm 代理绕过、破解 exe 自动落位。
 */
public final class ToriiGameCompat {
    private static final String TAG = "ToriiGameCompat";
    /** 已验证 CATSYSTEM2 汉化入口的内容 SHA-256（#111 / #113 样本）。 */
    private static final String[] CATSYSTEM2_DIRECTSHOW_BROKEN_SHA256 = {
        "8b579dfb7395702ba4eb20841c34502dd765035caad663303fbc30acb1961b4d",
        "b70a802a74c49a5d6f429114f81d878f83e25a4acbcb2778c6f4d5f68528de7b"
    };

    public static final class Result {
        public final List<String> dllOverrides = new ArrayList<>();
        public File preferredExeFile;
        public File wrapperFile;
        public String wrapperArgs = "";
        public boolean needsFullscreenToggle;
        /**
         * 禁用 DirectShow（WINEDLLOVERRIDES quartz=d;amstream=d;mciqtz32=d），让引擎走内部回退路径：
         * WillPlus AdvHD #96/#97 开场 OP.DAT 在 DirectShow 下崩溃；
         * CATSYSTEM2 #111/#113 的 movie.int 视频经 DirectShow/EVR/VMR9 播放会黑屏/白屏卡死，
         * 禁用后回退引擎内部 WMF/纹理路径。
         */
        public boolean skipMovie;
        /**
         * CATSYSTEM2 的 Themida 壳汉化补丁 exe（#112 灰色果实汉化补丁为例）在 box64 dynarec 下会卡在
         * RtlUnwindEx code=80000026 死循环空转；按「CATSYSTEM2 + Themida 节 + 简体中文特征」结构规则
         * 改用 box64 解释器（BOX64_DYNAREC=0），不影响其它游戏。
         */
        public boolean disableBox64Dynarec;
        /**
         * Themida 壳且游戏目录含 .NET SRL d3d9 代理（#110 添いカノ为例）：启动前把 rootfs tree
         * {@code opt/wine/lib/wine/i386-windows} 的 user32/xinput9_1_0/win32u 换成
         * assets/runtimes/wine_fix_rootfs 下的 fix 版本；非目标启动时恢复。
         */
        public boolean wineRootfsPeFix;
        /**
         * 正式 BGI 1.0 汉化 exe 在 box64 0.4.5 下会走英文/日文分支；命中 hook patcher 时
         * 临时使用随包提供的 box64 0.4.2。只影响本次启动，其它游戏按容器默认版本自动切回。
         */
        public String box64VersionOverride;
        /** 运行时自动回退级别（0..3），由 ToriiCompatFallback 按 exe 内容指纹读取。 */
        public int fallbackLevel;
        /** 本次回退使用的内容指纹 key（sha256 或 meta-...）。 */
        public String fallbackKey;

        public boolean hasWrapper() {
            return wrapperFile != null && wrapperFile.isFile() && wrapperArgs != null && !wrapperArgs.isEmpty();
        }
    }

    private ToriiGameCompat() {}

    public static Result prepare(Context context, Container container, File gameDir,
                                 File launchExe, EngineType engine) {
        Result result = new Result();
        File effectiveExe = launchExe;
        try {
            if (container != null) {
                ToriiRegistryFile.repairKnownCorruption(new File(container.getRootDir(), ".wine/user.reg"));
                ToriiFontSetup.ensureSystemFonts(context, container);
                ToriiFontSetup.ensureGameFonts(context, container, gameDir);
            }
            if (engine == EngineType.ETHORNELL && gameDir != null) {
                ToriiCompatAssets.ensureBgiDatabase(context, gameDir);
            }
            if (gameDir == null || !gameDir.isDirectory()) {
                ToriiCompatFallback.applyToResult(context, launchExe, result);
                return result;
            }
            deployBackupUpdatePacks(gameDir);
            ToriiAnimalxPanicCompat.ensureVfs(context, gameDir);
            ToriiDc4Compat.prepare(gameDir);
            ToriiArtemisMovieCompat.prepare(context, gameDir, launchExe);
            ToriiSrlCompat.prepare(gameDir, result);
            File bgiExe = ToriiBgiCompat.prepare(gameDir);
            if (bgiExe != null) {
                // #109 正式 1.0 汉化包解压到游戏根后优先启动 BGI.chs.exe
                // （即使导入时登记的启动文件还是原版 BGI.exe，也走中文版并据此判定 zh_CN locale）。
                File hookPatcher = ToriiBgiCompat.isFormalChsExe(bgiExe)
                    ? ToriiCompatAssets.ensureBgiHook(context, gameDir) : null;
                if (hookPatcher != null) {
                    result.preferredExeFile = hookPatcher;
                    result.box64VersionOverride = "0.4.2";
                    Log.i(TAG, "BGI formal 1.0 hook patcher -> " + bgiExe.getName()
                        + " (box64 0.4.2)");
                } else {
                    result.preferredExeFile = bgiExe;
                    Log.i(TAG, "prefer BGI formal chs exe " + bgiExe.getName());
                }
            }
            ToriiWindowConfig.sanitize(container, gameDir);
            ToriiKiriKiriSaveCompat.prepare(gameDir);
            ToriiMajiroCompat.prepare(gameDir, launchExe);
            boolean willPlus = ToriiWillPlusCompat.prepare(container, gameDir, launchExe)
                || ToriiWillPlusCompat.isWillPlusGame(gameDir, launchExe);
            if (willPlus) {
                boolean hookTranslated = ToriiCompatAssets.findFile(gameDir, "MyHook.dll") != null
                    || ToriiCompatAssets.findFile(gameDir, "dyChs.json") != null;
                result.skipMovie = !hookTranslated;
                Log.i(TAG, "WillPlus AdvHD detected -> skipMovie=" + result.skipMovie);
            }
            ToriiNekuraCompat.ensurePatched(gameDir);
            prepareArtemisMovie(gameDir, engine, result);
            // BGI/Ethornell 窗口固定约 1286×745：1920×1080 桌面上完整放下后还需要 Alt+Enter 切全屏，
            // 否则窗口只占桌面一角。
            if (engine == EngineType.ETHORNELL) result.needsFullscreenToggle = true;

            boolean minori = ToriiMinoriCompat.prepare(container, gameDir, launchExe);
            if (minori) {
                File cnExe = ToriiCompatAssets.findFile(gameDir, "genesis_cn.exe");
                if (cnExe != null && (launchExe == null
                    || !launchExe.getName().equalsIgnoreCase("genesis_cn.exe"))) {
                    result.preferredExeFile = cnExe;
                }
            }
            File enigmaExe = null;
            if (launchExe != null && launchExe.isFile()) {
                if (ToriiEnigmaCompat.hasEnigma1(launchExe)) enigmaExe = launchExe;
                int extracted = ToriiEnigmaCompat.extractMissingFiles(launchExe, gameDir);
                if (extracted > 0) Log.i(TAG, "extracted " + extracted + " Enigma virtual file(s)");
            }
            if (enigmaExe == null) {
                enigmaExe = findLargestEnigmaExe(gameDir);
                if (enigmaExe != null) {
                    int extracted = ToriiEnigmaCompat.extractMissingFiles(enigmaExe, gameDir);
                    if (extracted > 0) Log.i(TAG, "extracted " + extracted + " Enigma virtual file(s)");
                    result.preferredExeFile = enigmaExe;
                }
            }
            if (enigmaExe != null) {
                // #123 等根目录带独立 EVB update.pck 的游戏：先解包覆盖磁盘并把 pck 改名，
                // 避免 Torii WoW64 下 EVB 运行时拦截虚拟文件异常遮蔽 Project/default.tjs。
                int packFiles = ToriiEnigmaCompat.extractExternalPacks(gameDir);
                if (packFiles > 0) Log.i(TAG, "extracted " + packFiles + " external EVB pack file(s)");
                prepareEnigmaInjectShell(context, gameDir, enigmaExe, result);
            }
            ToriiSiglusCompat.resetChineseModeConfig(gameDir, launchExe);
            ToriiSiglusCompat.prepare(context, gameDir, result);
            ToriiGameDataCompat.prepare(gameDir, launchExe, result);
            if (ToriiCompatAssets.hasAheadLibWinmm(gameDir)) {
                result.dllOverrides.add("winmm=b");
            }
            if (ToriiCompatAssets.findFile(gameDir, "version.dll") != null) {
                // KiriKiri 汉化版常带 version.dll 代理；关闭 winegstreamer 避免 GLib 分配崩溃（#22/#45/#46），
                // 视频交给 Torii 默认的原生 DirectShow quartz。
                result.dllOverrides.add("winegstreamer=d");
            }
            adoptCrackExecutable(gameDir, result);
            ToriiXmoeCompat.prepare(context, gameDir, launchExe, result);
            effectiveExe = result.preferredExeFile != null && result.preferredExeFile.isFile()
                ? result.preferredExeFile : launchExe;
            effectiveExe = preferCkrExecutable(gameDir, result, effectiveExe);
            if (isCatSystem2DirectShowBrokenExe(effectiveExe)) {
                // CATSYSTEM2 汉化入口的 movie.int 经原生 DirectShow 播放时会 EVR 构建失败
                // 或 VMR9 纯黑/纯白卡死；按启动 exe 内容 SHA-256 命中后禁用 DirectShow，
                // 让引擎回退内部 WMF/纹理路径。
                result.skipMovie = true;
            }
            if (isCatSystem2ThemidaChineseExe(effectiveExe, engine)) {
                // CATSYSTEM2 + Themida 节 + 简体中文特征（#112 为例）：box64 dynarec 下在
                // RtlUnwindEx code=80000026 处死循环空转，改用解释器绕过；UPDATE 备份部署已在上面通用执行。
                result.disableBox64Dynarec = true;
                Log.i(TAG, "BOX64_DYNAREC=0 for " + effectiveExe.getName());
            }
            if (isOldTvp2DdrawExe(effectiveExe)) {
                // 旧 Borland KiriKiri2（#1/#31/#65/#73/#68）默认走 DirectDraw/D3D7，在 Torii 上黑屏；
                // 本次启动用 WINEDLLOVERRIDES 让 ddraw.dll 加载失败，引擎回退 GDI 渲染。
                // 仅影响 ddraw，不改命令行参数；不能做全局 override（D3D9/DirectShow 游戏仍需要 ddraw）。
                result.dllOverrides.add("ddraw=d");
                Log.i(TAG, "old TVP2 detected -> ddraw=d");
            }
            if (willPlus && result.wrapperFile == null && effectiveExe != null
                && ToriiGdiCodePageCompat.prepare(context, gameDir, effectiveExe, result)) {
                // 通用 GDI 代码页归一化：修复 Wine DC/font charset 与进程 ACP 不一致导致的正文乱码。
            }
            if (ToriiWinePeFixCompat.isTargetExe(gameDir, effectiveExe)) {
                // Themida 壳 + 游戏目录存在 .NET SRL d3d9 代理（或已禁用备份）：启动前临时替换
                // rootfs tree 的 32 位 PE builtins，非目标启动时恢复原文件。.NET SRL 代理的检测/
                // 禁用与 mscoree=d 已由上方通用 ToriiSrlCompat.prepare 处理。
                result.wineRootfsPeFix = true;
                Log.i(TAG, "rootfs wine PE fix enabled for " + effectiveExe.getName());
            }
        }
        catch (Throwable t) {
            Log.w(TAG, "prepare failed: " + t);
        }
        ToriiCompatFallback.applyToResult(context, effectiveExe, result);
        return result;
    }

    /**
     * 内容指纹规则：启动 exe 的流式 SHA-256 命中已验证 CATSYSTEM2 汉化入口样本（#111/#113）
     * 时禁用 DirectShow；不按文件名或游戏名匹配。
     */
    private static boolean isCatSystem2DirectShowBrokenExe(File exe) {
        if (exe == null || !exe.isFile()) return false;
        String fingerprint = ToriiPeFacts.sha256(exe);
        if (fingerprint == null) return false;
        for (String broken : CATSYSTEM2_DIRECTSHOW_BROKEN_SHA256) {
            if (broken.equalsIgnoreCase(fingerprint)) {
                Log.i(TAG, "CATSYSTEM2 DirectShow broken fingerprint=" + fingerprint
                    + " -> skipMovie");
                return true;
            }
        }
        return false;
    }

    /** 结构规则：CATSYSTEM2 + Themida 保护壳节 + 简体中文汉化特征。 */
    static boolean isCatSystem2ThemidaChineseExe(File exe, EngineType engine) {
        return engine == EngineType.CATSYSTEM2
            && ToriiPeFacts.isThemidaProtected(exe)
            && ToriiEnginePolicy.looksChinesePatched(exe);
    }

    /**
     * 汉化补丁常把原始 UPDATE*.INT 放在游戏根下「*备份/」子目录，根目录缺少或为 0 字节时
     * 幂等硬链接/复制回根目录，保留备份不删；对所有游戏安全调用，失败不影响启动。
     */
    private static void deployBackupUpdatePacks(File gameDir) {
        if (gameDir == null || !gameDir.isDirectory()) return;
        try {
            File[] dirs = gameDir.listFiles();
            if (dirs == null) return;
            for (File dir : dirs) {
                if (dir == null || !dir.isDirectory()) continue;
                String dirName = dir.getName();
                if (!dirName.contains("备份")) continue;
                File[] files = dir.listFiles();
                if (files == null) continue;
                for (File backup : files) {
                    if (backup == null || !backup.isFile() || backup.length() <= 0) continue;
                    String name = backup.getName();
                    String upper = name.toUpperCase(Locale.ROOT);
                    if (!upper.startsWith("UPDATE") || !upper.endsWith(".INT")) continue;
                    File target = new File(gameDir, name);
                    if (target.isFile() && target.length() > 0) continue;
                    if (target.exists() || FileUtils.isSymlink(target)) {
                        if (target.isDirectory() && !FileUtils.isSymlink(target)) continue;
                        target.setWritable(true);
                        if (!target.delete() && target.exists()) continue;
                    }
                    try {
                        Os.link(backup.getAbsolutePath(), target.getAbsolutePath());
                    }
                    catch (Throwable t) {
                        FileUtils.copy(backup, target);
                    }
                    if (target.isFile() && target.length() == backup.length()) {
                        Log.i(TAG, "deployed " + name + " from " + dirName);
                    }
                }
            }
        }
        catch (Throwable t) {
            Log.w(TAG, "deploy backup update packs failed: " + t);
        }
    }

    private static boolean isOldTvp2DdrawExe(File exe) {
        if (exe == null || !exe.isFile() || exe.length() > 64L * 1024 * 1024) return false;
        try {
            byte[] data = FileUtils.read(exe);
            if (data == null) return false;
            return indexOfAscii(data, "PassThroughDrawDevice") >= 0
                && indexOfAscii(data, "DirectDrawCreate") >= 0
                && indexOfAscii(data, "Direct3DCreate9") < 0;
        }
        catch (Throwable t) {
            return false;
        }
    }

    private static int indexOfAscii(byte[] data, String s) {
        int n = s.length();
        outer:
        for (int i = 0; i + n <= data.length; i++) {
            for (int j = 0; j < n; j++) {
                if (data[i + j] != (byte) s.charAt(j)) continue outer;
            }
            return i;
        }
        return -1;
    }

    /** 部分汉化/破解包把免 DVD 破解 exe 放在备份子目录；自动硬链接到根目录并优先启动。 */
    private static void adoptCrackExecutable(File gameDir, Result result) {
        File[] dirs = gameDir.listFiles();
        if (dirs == null) return;
        for (File dir : dirs) {
            if (!dir.isDirectory()) continue;
            String name = dir.getName().toLowerCase(Locale.ROOT);
            if (!name.contains("免dvd") && !name.contains("免cd") && !name.contains("crack")
                && !name.contains("nocd") && !name.contains("破解")) continue;
            File[] files = dir.listFiles();
            if (files == null) continue;
            for (File f : files) {
                if (!f.isFile()) continue;
                String lower = f.getName().toLowerCase(Locale.ROOT);
                if (!lower.endsWith(".exe")) continue;
                if (!lower.contains("_ckr") && !lower.contains("_crack") && !lower.contains("cracked")
                    && !lower.contains("nodvd") && !lower.contains("免dvd") && !lower.contains("免cd")) {
                    continue;
                }
                File target = new File(gameDir, f.getName());
                if (!target.exists()) {
                    try {
                        Os.link(f.getAbsolutePath(), target.getAbsolutePath());
                    }
                    catch (Throwable t) {
                        FileUtils.copy(f, target);
                    }
                }
                if (target.isFile()) {
                    result.preferredExeFile = target;
                    Log.i(TAG, "adopted crack exe " + f.getName());
                }
            }
        }
    }

    /**
     * #75《オトメ世界の歩き方》：同目录同时有加壳原版 {@code X.exe} 与破解启动器
     * {@code X_ckr.exe} 时，库/快捷方式仍可能选中原版。这里只认同目录直接同级的
     * {@code <stem>_ckr.exe}（大小写不敏感，不递归备份目录），优先使用破解启动器。
     * 只匹配 {@code _ckr} 后缀，不处理 {@code _Crack}/{@code _crack} 命名。
     */
    private static File preferCkrExecutable(File gameDir, Result result, File effectiveExe) {
        if (effectiveExe == null || !effectiveExe.isFile()) return effectiveExe;
        String name = effectiveExe.getName();
        if (!name.toLowerCase(Locale.ROOT).endsWith(".exe")) return effectiveExe;
        String stem = name.substring(0, name.length() - 4);
        if (stem.isEmpty() || stem.toLowerCase(Locale.ROOT).endsWith("_ckr")) return effectiveExe;
        File dir = effectiveExe.getParentFile();
        if (dir == null) dir = gameDir;
        if (dir == null || !dir.isDirectory()) return effectiveExe;
        File sibling = findCkrSibling(dir, stem);
        if (sibling == null) return effectiveExe;
        result.preferredExeFile = sibling;
        Log.i(TAG, "prefer cracked exe " + sibling.getName() + " over " + name);
        return sibling;
    }

    /** 仅当前目录直接同级查找，不递归子目录；优先大小写精确的 _ckr.exe / _ckr.EXE。 */
    private static File findCkrSibling(File dir, String stem) {
        if (dir == null || stem == null) return null;
        File exact = new File(dir, stem + "_ckr.exe");
        if (isUsableCkrExe(exact)) return exact;
        File exactUpper = new File(dir, stem + "_ckr.EXE");
        if (isUsableCkrExe(exactUpper)) return exactUpper;
        File[] files = dir.listFiles();
        if (files == null) return null;
        String target = (stem + "_ckr.exe").toLowerCase(Locale.ROOT);
        for (File f : files) {
            if (f != null && f.getName().toLowerCase(Locale.ROOT).equals(target)
                && isUsableCkrExe(f)) {
                return f;
            }
        }
        return null;
    }

    private static boolean isUsableCkrExe(File file) {
        return file != null && file.isFile() && file.length() > 1024L && file.canExecute();
    }

    /**
     * 新版 Artemis（如 #114《灵感满溢的甜蜜创想凸》）用 DirectShow EVR 播 movie/*.wmv：
     * Wine 的 EVR 会无限循环卡在灰/白屏；窗口模式下 D3D11 也渲染不出画面（纯白）。
     * 把 movie 目录改名让引擎按「没有动画」跳过，并标记需要 Alt+Enter 切到全屏渲染。
     */
    private static void prepareArtemisMovie(File gameDir, EngineType engine, Result result) {
        if (engine != EngineType.ARTEMIS) return;
        File[] dirs = gameDir.listFiles();
        if (dirs == null) return;
        boolean hasWmv = false;
        for (File dir : dirs) {
            if (!dir.isDirectory()) continue;
            String name = dir.getName().toLowerCase(Locale.ROOT);
            if (!name.startsWith("movie") || !hasWmvIn(dir)) continue;
            hasWmv = true;
            if (name.equals("movie")) {
                File bak = new File(gameDir, "movie_torii_disabled");
                if (!bak.exists() && dir.renameTo(bak)) Log.i(TAG, "disabled wmv movie dir for Artemis");
            }
        }
        if (hasWmv) result.needsFullscreenToggle = true;
    }

    private static boolean hasWmvIn(File dir) {
        if (dir == null || !dir.isDirectory()) return false;
        File[] files = dir.listFiles();
        if (files == null) return false;
        for (File f : files) {
            if (f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".wmv")) return true;
        }
        return false;
    }

    /**
     * 有些汉化 EVB 壳（#90 shogun_fd_cn.exe）把警告与存储重定向 DLL 放在同名 dll 里，
     * VFS 只装数据文件。Wine 下直接跑大体积 EVB 壳会在加载 data.xp3 时内存暴涨；
     * 改成原版 exe + torii_inject 注入同名 dll，VFS 文件已解到对应目录，效果等价。
     */
    private static void prepareEnigmaInjectShell(Context context, File gameDir, File enigmaExe,
                                                 Result result) {
        if (context == null || gameDir == null || enigmaExe == null || result == null) return;
        String name = enigmaExe.getName();
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        File dll = ToriiCompatAssets.findFile(gameDir, base + ".dll");
        if (dll == null || dll.length() < 4096 || dll.length() > 16L * 1024 * 1024) return;
        File original = findOriginalForEnigmaExe(gameDir, enigmaExe);
        if (original == null) {
            Log.i(TAG, "EVB shell " + name + " has " + dll.getName() + " but no original exe");
            return;
        }
        // 只有把整份游戏数据打进壳里的大型 EVB（如 #90：170MB 壳 vs 4MB 原版）才需要
        // 拆成「原版 exe + 注入同名 dll」。#113 Grisaia2_cn.exe（4.3MB）虽与原版
        // Grisaia2.exe（3.9MB）PE 头后字节一致，但它是加载 Grisaia2_cn.cpk 的汉化入口，
        // 必须直接启动，不能改跑原版 exe。
        if (enigmaExe.length() < 16L * 1024 * 1024
            || enigmaExe.length() < original.length() * 2L) {
            Log.i(TAG, "EVB shell " + name + " too small for inject (" + enigmaExe.length()
                + " vs original " + original.length() + "), direct launch");
            result.preferredExeFile = enigmaExe;
            return;
        }
        File alias = ensureAsciiExeAlias(gameDir, original);
        if (alias == null) return;
        File injector = ToriiCompatAssets.ensureInjector(context, gameDir);
        if (injector == null) return;
        result.wrapperFile = injector;
        result.wrapperArgs = "\"" + alias.getName() + "\" \"" + dll.getName() + "\"";
        Log.i(TAG, "EVB shell " + name + " -> inject " + dll.getName() + " into " + original.getName());
    }

    /** EVB 只改了 PE 头，0x400 之后与原版 exe 字节一致；据此在同目录找原版 exe。 */
    private static File findOriginalForEnigmaExe(File gameDir, File enigmaExe) {
        File[] files = gameDir.listFiles();
        if (files == null) return null;
        byte[] sig = readPrefix(enigmaExe, 0x400, 4096);
        if (sig == null) return null;
        for (File f : files) {
            if (!f.isFile() || !f.getName().toLowerCase(Locale.ROOT).endsWith(".exe")) continue;
            if (f.getAbsolutePath().equals(enigmaExe.getAbsolutePath())) continue;
            long len = f.length();
            if (len < 0x400 + sig.length || len >= enigmaExe.length()) continue;
            if (ToriiEnigmaCompat.hasEnigma1(f)) continue;
            byte[] cur = readPrefix(f, 0x400, sig.length);
            if (cur != null && Arrays.equals(sig, cur)) return f;
        }
        return null;
    }

    /** winhandler 走 ANSI 命令行，非 ASCII 文件名用同目录硬链接别名传给 torii_inject。 */
    static File ensureAsciiAlias(File gameDir, File source, String aliasName) {
        if (source == null || gameDir == null || aliasName == null || aliasName.isEmpty()) return null;
        if (isAscii(source.getName())) return source;
        File alias = new File(gameDir, aliasName);
        if (alias.isFile() && !FileUtils.isSymlink(alias) && alias.length() == source.length()) return alias;
        try {
            if (alias.exists() || FileUtils.isSymlink(alias)) {
                alias.setWritable(true);
                if (!alias.delete()) return null;
            }
            try {
                Os.link(source.getAbsolutePath(), alias.getAbsolutePath());
            }
            catch (Throwable t) {
                FileUtils.copy(source, alias);
            }
            return alias.isFile() ? alias : null;
        }
        catch (Throwable t) {
            return null;
        }
    }

    private static File ensureAsciiExeAlias(File gameDir, File original) {
        return ensureAsciiAlias(gameDir, original, "torii_orig.exe");
    }

    private static boolean isAscii(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) > 127) return false;
        }
        return true;
    }

    private static byte[] readPrefix(File file, long offset, int length) {
        if (file == null || length <= 0 || file.length() < offset + length) return null;
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            raf.seek(offset);
            byte[] buf = new byte[length];
            raf.readFully(buf);
            return buf;
        }
        catch (Throwable t) {
            return null;
        }
    }

    /** 根目录里最大的 EVB 打包 exe（多个汉化版时优先用较大的那份）。 */
    private static File findLargestEnigmaExe(File gameDir) {
        File[] files = gameDir.listFiles();
        if (files == null) return null;
        File best = null;
        for (File f : files) {
            if (!f.isFile() || !f.getName().toLowerCase(Locale.ROOT).endsWith(".exe")) continue;
            if (!ToriiEnigmaCompat.hasEnigma1(f)) continue;
            if (best == null || f.length() > best.length()) best = f;
        }
        return best;
    }
}
