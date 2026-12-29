package com.winlator.torii;

import android.util.Log;

import com.winlator.torii.compat.ToriiPeFacts;

import java.io.File;
import java.util.Locale;

/**
 * 通用 .NET SRLWrapper {@code d3d9.dll} 代理禁用。
 *
 * <p>部分游戏的 {@code d3d9.dll} 是 .NET Framework 4.5 SRLWrapper 代理（PE 导入
 * {@code mscoree.dll!_CorDllMain}），Torii rootfs 无 wine-mono，加载会弹出 Wine Mono 安装器。
 * 这里对所有游戏通用检测：仅当 {@code d3d9.dll} 的 PE 导入表（或导入名字节）含
 * {@code mscoree} 时（见 {@link ToriiPeFacts#hasNetSrlProxy(File)}），才幂等改名为
 * {@code d3d9.dll.torii_srl_off}（保留原文件；重名时追加序号），并给本次启动追加
 * {@code mscoree=d} 兜底禁用 .NET loader。普通 native {@code d3d9.dll} 不导入
 * {@code mscoree}，不会被改名，也不会加 override。
 */
public final class ToriiSrlCompat {
    // 保持与既有日志 TAG/语义一致。
    private static final String TAG = "ToriiWinePeFix";
    private static final String D3D9_NAME = "d3d9.dll";
    private static final String OFF_SUFFIX = ".torii_srl_off";
    private static final String OVERRIDE = "mscoree=d";

    private ToriiSrlCompat() {}

    /**
     * 检测游戏根目录的 .NET d3d9 代理；命中时禁用代理并向 result 追加 {@code mscoree=d}。
     * 已禁用过（仅剩 {@code *.torii_srl_off} 备份）时继续追加 override，保证重复启动行为一致。
     *
     * @return 是否检测到（或此前已禁用）SRL .NET 代理
     */
    public static boolean prepare(File gameDir, ToriiGameCompat.Result result) {
        if (gameDir == null || !gameDir.isDirectory()) return false;
        try {
            File d3d9 = findRootFile(gameDir, D3D9_NAME);
            if (d3d9 == null) {
                if (hasDisabledBackup(gameDir)) {
                    Log.i(TAG, "SRL d3d9 proxy not present (already disabled): " + gameDir);
                    addOverride(result);
                    return true;
                }
                return false;
            }
            if (!isNetSrlProxy(d3d9)) return false;
            disableProxyFile(d3d9);
            addOverride(result);
            return true;
        }
        catch (Throwable t) {
            Log.w(TAG, "prepare SRL compat failed: " + t);
            return false;
        }
    }

    /**
     * 旧 #110 入口保留：无条件禁用根目录同名 {@code d3d9.dll}（不做 PE 检测）。
     * 新代码统一走 {@link #prepare(File, ToriiGameCompat.Result)}。
     */
    public static void disableSrlProxy(File gameDir) {
        if (gameDir == null || !gameDir.isDirectory()) return;
        try {
            File d3d9 = findRootFile(gameDir, D3D9_NAME);
            if (d3d9 == null) {
                Log.i(TAG, "SRL d3d9 proxy not present (already disabled): " + gameDir);
                return;
            }
            disableProxyFile(d3d9);
        }
        catch (Throwable t) {
            Log.w(TAG, "disableSrlProxy failed: " + t);
        }
    }

    /** 目录内是否存在 .NET SRL d3d9 代理，或已有本兼容禁用留下的 *.torii_srl_off 备份。 */
    public static boolean hasSrlProxy(File dir) {
        if (dir == null || !dir.isDirectory()) return false;
        File d3d9 = findRootFile(dir, D3D9_NAME);
        if (d3d9 != null && isNetSrlProxy(d3d9)) return true;
        return hasDisabledBackup(dir);
    }

    /** 仅当 PE 导入 mscoree.dll（或文件中显式带 mscoree 导入名字节）才视为 .NET SRL 代理。 */
    public static boolean isNetSrlProxy(File dll) {
        return ToriiPeFacts.hasNetSrlProxy(dll);
    }

    private static void addOverride(ToriiGameCompat.Result result) {
        if (result != null && !result.dllOverrides.contains(OVERRIDE)) {
            result.dllOverrides.add(OVERRIDE);
        }
    }

    private static File findRootFile(File gameDir, String name) {
        File[] files = gameDir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (f != null && f.isFile() && f.getName().equalsIgnoreCase(name)) return f;
        }
        return null;
    }

    private static boolean hasDisabledBackup(File gameDir) {
        File[] files = gameDir.listFiles();
        if (files == null) return false;
        String base = D3D9_NAME.toLowerCase(Locale.ROOT) + OFF_SUFFIX;
        for (File f : files) {
            if (f == null || !f.isFile()) continue;
            String lower = f.getName().toLowerCase(Locale.ROOT);
            if (lower.equals(base) || lower.startsWith(base + ".")) return true;
        }
        return false;
    }

    private static boolean disableProxyFile(File d3d9) {
        File dir = d3d9.getParentFile();
        if (dir == null) return false;
        File off = uniqueOffFile(d3d9);
        if (d3d9.renameTo(off)) {
            Log.i(TAG, "disabled SRL d3d9 proxy -> " + off.getName());
            return true;
        }
        Log.w(TAG, "disable SRL d3d9 proxy failed: " + d3d9);
        return false;
    }

    private static File uniqueOffFile(File d3d9) {
        File dir = d3d9.getParentFile();
        String base = d3d9.getName() + OFF_SUFFIX;
        File off = new File(dir, base);
        if (!off.exists()) return off;
        for (int i = 1; i < 1000; i++) {
            off = new File(dir, base + "." + i);
            if (!off.exists()) return off;
        }
        return new File(dir, base + "." + System.currentTimeMillis());
    }
}
