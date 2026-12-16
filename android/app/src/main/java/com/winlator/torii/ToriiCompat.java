package com.winlator.torii;

import android.content.Context;
import android.util.Log;

import com.winlator.container.Container;
import com.winlator.core.FileUtils;
import com.winlator.core.WineInfo;
import com.winlator.win32.PEParser;
import com.winlator.torii.core.engine.EngineType;
import com.winlator.xenvironment.RootFS;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 每个引擎的兼容默认值。集中放在这里，不散落在启动 Activity 里。
 *
 * <p>策略参考 Tyranor Next 的「单引擎设置」思路：识别出引擎之后，启动前按引擎套用
 * 已知的默认项；单游戏覆盖写在 `.desktop` 的扩展字段里（{@code toriiWine} 等）。
 *
 * <p>目前落地的确定项：老引擎（2015 年前的 32 位游戏普遍加壳、用 DirectDraw/DirectSound）
 * 在只有 new wow64 的 wine 10 上容易在自解包阶段失败（学☆王/魔法王牌实测）。
 * 用户往 {@code opt/installed-wine} 装了带 i386-unix 的旧版本时，老引擎自动选它。
 */
public final class ToriiCompat {
    private static final String TAG = "ToriiCompat";
    private static final Pattern WINE_DIR =
        Pattern.compile("^(wine|proton)-(\\d+(?:\\.\\d+)*)(?:-(.+))?$");
    /** 主 wine 是 10.x；低于这个主版本的 installed-wine 视为「旧版」。 */
    private static final int LEGACY_MAJOR_LIMIT = 10;

    private ToriiCompat() {}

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

    /**
     * 椎名里緒引擎（SORCERY JOKERS / 魔法王牌 等）启动时会反复 VirtualAlloc 填满
     * 地址空间再读 GlobalMemoryStatus 的 dwAvailVirtual；Wine 返回的是
     * totalVirtual - WorkingSetSize（不含已 reserve 未 touch 的页），于是循环永不停止
     * 直到把 32 位地址空间吃光（WineHQ bug 43119）。这里在游戏目录里放一个同名
     * dinput.dll（游戏只从它导入 DirectInputCreateA，转发给 dinput_real.dll），
     * 在我们 DLL 的 DllMain 里把主模块的 GlobalMemoryStatus IAT 换成用 VirtualQuery
     * 求和的版本。返回 true 表示可以安全加 WINEDLLOVERRIDES=dinput=n,b。
     */
    public static boolean ensureVirtualMemoryShim(Context context, RootFS rootFS, File gameDir) {
        if (context == null || rootFS == null || gameDir == null || !gameDir.isDirectory()) return false;
        try {
            diag("ensure dir=" + gameDir);
            File dbg = new File(gameDir, "torii_vmem.log");
            if (dbg.isFile()) {
                byte[] dbgData = FileUtils.read(dbg);
                if (dbgData != null) {
                    diag("raw len=" + dbgData.length);
                    try {
                        File raw = new File(com.winlator.core.AppUtils.DIRECTORY_DOWNLOADS, "torii_vmem_raw.log");
                        FileOutputStream rawOut = new FileOutputStream(raw);
                        rawOut.write(dbgData);
                        rawOut.close();
                    }
                    catch (Throwable ignored) {}
                    int shown = 0;
                    String[] vlines = new String(dbgData, java.nio.charset.StandardCharsets.UTF_8).split("\n");
                    // 先输出 GMS 记录（带返回地址），确保不被大量 VirtualAlloc 记录挤出上限。
                    for (int pass = 0; pass < 3 && shown < 400; pass++) {
                        for (String line : vlines) {
                            if (line.isEmpty() || shown >= 400) continue;
                            boolean keep;
                            if (pass == 0) {
                                keep = line.startsWith("ex ") || line.startsWith("TORII") || line.startsWith("real ")
                                    || line.startsWith("patched=") || line.startsWith("exhook=")
                                    || line.startsWith("blk ") || line.startsWith("allow ");
                            }
                            else if (pass == 1) keep = line.startsWith("va ");
                            else keep = false;
                            if (!keep) continue;
                            Log.i(TAG, "vmem: " + line);
                            shown++;
                        }
                    }
                }
                if (!dbg.delete()) Log.w(TAG, "vmemlog delete failed");
            }
            byte[] shim = FileUtils.read(context, "torii_vmem/dinput.dll");
            if (shim == null || shim.length == 0) { diag("no shim asset"); return false; }
            File dstShim = new File(gameDir, "dinput.dll");
            byte[] oldShim = dstShim.exists() ? FileUtils.read(dstShim) : null;
            if (oldShim != null && !Arrays.equals(oldShim, shim)
                && !containsMarker(oldShim) && !isLegacyShim(oldShim)) {
                diag("skip existing foreign dinput.dll");
                Log.i(TAG, "vmem shim skipped: existing dinput.dll is not ours");
                return false;
            }
            if (!Arrays.equals(oldShim, shim) && !FileUtils.write(dstShim, shim)) {
                diag("write failed " + dstShim);
                Log.w(TAG, "vmem shim write failed: " + dstShim);
                return false;
            }

            File wineDir = new File(rootFS.getRootDir().getPath() + rootFS.getWinePath());
            diag("wineDir=" + wineDir);
            File realSrc = new File(wineDir, "lib/wine/i386-windows/dinput.dll");
            if (!realSrc.isFile()) {
                diag("no real dinput at " + realSrc);
                Log.w(TAG, "vmem shim: no builtin dinput.dll in " + wineDir);
                return false;
            }
            byte[] realData = FileUtils.read(realSrc);
            File dstReal = new File(gameDir, "dinput_real.dll");
            boolean needCopy = true;
            if (dstReal.exists()) {
                byte[] oldReal = FileUtils.read(dstReal);
                if (oldReal != null && Arrays.equals(oldReal, realData)) needCopy = false;
            }
            if (needCopy && !FileUtils.write(dstReal, realData)) {
                diag("real copy failed");
                Log.w(TAG, "vmem shim: real dinput copy failed");
                return false;
            }
            // 实验参数：/sdcard/torii_vmem_cfg.txt 原样拷进游戏目录，shim 每次按它决定策略。
            try {
                File cfgSrc = new File(android.os.Environment.getExternalStorageDirectory(), "torii_vmem_cfg.txt");
                File cfgDst = new File(gameDir, "torii_vmem_cfg.txt");
                if (cfgSrc.isFile()) {
                    byte[] cfgData = FileUtils.read(cfgSrc);
                    if (cfgData != null && FileUtils.write(cfgDst, cfgData)) diag("cfg " + cfgData.length);
                }
                else if (cfgDst.exists()) cfgDst.delete();
            }
            catch (Throwable ignored) {}
            // 临时诊断：/sdcard/Download/sjs.pk2.new 存在时覆盖游戏目录的 sjs.pk2（pk2 补资源绕过）。
            try {
                File pk2Src = new File(com.winlator.core.AppUtils.DIRECTORY_DOWNLOADS, "sjs.pk2.new");
                File pk2Dst = new File(gameDir, "sjs.pk2");
                if (pk2Src.isFile() && pk2Src.length() > 0) {
                    byte[] pk2Data = FileUtils.read(pk2Src);
                    boolean same = false;
                    if (pk2Data != null && pk2Dst.isFile() && pk2Dst.length() == pk2Data.length) {
                        byte[] cur = FileUtils.read(pk2Dst);
                        if (cur != null && Arrays.equals(cur, pk2Data)) same = true;
                    }
                    if (!same && pk2Data != null && FileUtils.write(pk2Dst, pk2Data)) {
                        diag("pk2 patched " + pk2Data.length);
                        Log.i(TAG, "vmem shim: patched sjs.pk2 (" + pk2Data.length + " bytes)");
                    }
                }
            }
            catch (Throwable ignored) {}
            diag("shim ready");
            Log.i(TAG, "vmem shim ready: " + gameDir);
            return true;
        }
        catch (Throwable t) {
            diag("exception " + t);
            {
                java.io.StringWriter sw = new java.io.StringWriter();
                t.printStackTrace(new java.io.PrintWriter(sw));
                diag(sw.toString());
            }
            Log.w(TAG, "vmem shim failed: " + t);
            return false;
        }
    }

    private static void diag(String msg) {
        try {
            File out = new File(com.winlator.core.AppUtils.DIRECTORY_DOWNLOADS, "torii_vmem_diag.txt");
            FileOutputStream os = new FileOutputStream(out, true);
            os.write((msg + "\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            os.close();
        }
        catch (Throwable ignored) {}
    }

    /** 临时诊断：把一行状态追加到 Download/torii_vmem_diag.txt。 */
    public static void note(String msg) {
        diag(msg);
    }

    /**
     * 临时实验：/sdcard/torii_laa 存在时给游戏的 32 位 exe 打上
     * IMAGE_FILE_LARGE_ADDRESS_AWARE，让新 wow64 给它 4GB 地址空间。
     */
    public static void applyLargeAddressAware(File gameDir) {
        if (gameDir == null) return;
        boolean on = new File(android.os.Environment.getExternalStorageDirectory(), "torii_laa").exists();
        boolean off = new File(android.os.Environment.getExternalStorageDirectory(), "torii_laa_off").exists();
        if (!on && !off) return;
        patchLaaFile(new File(gameDir, "SJS.EXE"), on);
        patchLaaFile(new File(gameDir, "魔法王牌.exe"), on);
    }

    private static void patchLaaFile(File f, boolean on) {
        try {
            if (!f.isFile()) return;
            byte[] b = FileUtils.read(f);
            if (b == null || b.length < 0x100 || b[0] != 'M' || b[1] != 'Z') return;
            int pe = (b[0x3c] & 0xff) | ((b[0x3d] & 0xff) << 8) | ((b[0x3e] & 0xff) << 16) | ((b[0x3f] & 0xff) << 24);
            if (pe <= 0 || pe + 0x40 >= b.length) return;
            if (b[pe] != 'P' || b[pe + 1] != 'E') return;
            int off = pe + 0x16;
            int ch = (b[off] & 0xff) | ((b[off + 1] & 0xff) << 8);
            int want = on ? (ch | 0x20) : (ch & ~0x20);
            if (want == ch) { diag("laa already " + (on ? "on " : "off ") + f.getName()); return; }
            ch = want;
            b[off] = (byte) (ch & 0xff);
            b[off + 1] = (byte) ((ch >> 8) & 0xff);
            if (FileUtils.write(f, b)) diag("laa " + (on ? "on " : "off ") + f.getName());
        }
        catch (Throwable t) {
            diag("laa fail " + f.getName() + " " + t);
        }
    }


    private static final byte[] SHIM_MARKER =
        "TORII_VMEM_SHIM".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

    /** 粗判一个 dinput.dll 是不是我们之前部署的旧版本（DLL 里带 TORII_VMEM_SHIM 字符串）。 */
    private static boolean containsMarker(byte[] data) {
        if (data == null || data.length < SHIM_MARKER.length) return false;
        outer:
        for (int i = 0; i <= data.length - SHIM_MARKER.length; i++) {
            for (int j = 0; j < SHIM_MARKER.length; j++) {
                if (data[i + j] != SHIM_MARKER[j]) continue outer;
            }
            return true;
        }
        return false;
    }

    /** 早期版本没有 marker；这两个长度是之前部署过的旧 shim，允许覆盖升级。 */
    private static boolean isLegacyShim(byte[] data) {
        return data != null && (data.length == 195584 || data.length == 197120);
    }

    /** BGI/Ethornell 需要把光盘 8.3 短名补回引擎要找的长文件名。 */
    public static boolean needsBgiMovieNames(EngineType engine) {
        return engine == EngineType.ETHORNELL;
    }

    /**
     * 决定这次用哪个 wine。
     *
     * @param container        游戏所在容器（兜底用 container.getWineVersion()）
     * @param installedWineDir {@code opt/installed-wine}，可空
     * @param engine           识别出的引擎，可空
     * @param perGameOverride  单游戏指定的 wine 标识（来自 `.desktop` 的 toriiWine），可空
     */
    public static String resolveWineVersion(Container container, File installedWineDir,
                                            EngineType engine, String perGameOverride) {
        String containerWine = container.getWineVersion();

        if (perGameOverride != null && !perGameOverride.isEmpty()
            && isInstalled(installedWineDir, perGameOverride)) {
            return perGameOverride;
        }
        if (!preferLegacyWine(engine)) return containerWine;

        String legacy = findBestLegacy(installedWineDir);
        if (legacy != null) {
            Log.i(TAG, "engine " + engine + " prefers legacy wine " + legacy);
            return legacy;
        }
        return containerWine;
    }

    private static boolean isInstalled(File installedWineDir, String identifier) {
        if (WineInfo.isMainWineVersion(identifier)) return true;
        if (installedWineDir == null) return false;
        return new File(installedWineDir, identifier).isDirectory();
    }

    /** 已安装的旧版 wine 里挑版本号最高的那个；没有返回 null。 */
    private static String findBestLegacy(File installedWineDir) {
        if (installedWineDir == null || !installedWineDir.isDirectory()) return null;
        File[] children = installedWineDir.listFiles();
        if (children == null) return null;

        List<WineDir> legacy = new ArrayList<>();
        for (File child : children) {
            if (!child.isDirectory()) continue;
            String name = child.getName();
            if (WineInfo.isMainWineVersion(name)) continue;
            Matcher m = WINE_DIR.matcher(name);
            if (!m.matches()) continue;
            int major;
            try {
                major = Integer.parseInt(m.group(2).split("\\.")[0]);
            }
            catch (NumberFormatException e) {
                continue;
            }
            if (major >= LEGACY_MAJOR_LIMIT) continue;
            legacy.add(new WineDir(name, major, parseVersion(m.group(2))));
        }
        if (legacy.isEmpty()) return null;
        Collections.sort(legacy, new Comparator<WineDir>() {
            @Override
            public int compare(WineDir a, WineDir b) {
                if (a.version != b.version) return a.version > b.version ? -1 : 1;
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        return legacy.get(0).name;
    }

    private static double parseVersion(String text) {
        try {
            return Double.parseDouble(text);
        }
        catch (NumberFormatException e) {
            return 0;
        }
    }

    private static final class WineDir {
        final String name;
        final int major;
        final double version;

        WineDir(String name, int major, double version) {
            this.name = name;
            this.major = major;
            this.version = version;
        }
    }
}
