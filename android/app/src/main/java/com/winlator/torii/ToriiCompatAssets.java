package com.winlator.torii;

import android.content.Context;
import android.util.Log;

import com.winlator.core.FileUtils;
import com.winlator.torii.compat.ToriiCompatIo;

import java.io.File;
import java.util.Arrays;

/** 通用兼容资源部署与小特征检测。 */
public final class ToriiCompatAssets {
    private static final String TAG = "ToriiCompat";
    private static final String BGI_GDB_ASSET = "compat/BGI.gdb";
    private static final String INJECTOR_ASSET = "compat/torii_inject.exe";
    private static final String INJECTOR_NAME = "torii_inject.exe";
    private static final String BGI_HOOK_PATCHER_ASSET = "compat/bgi_chs_patcher.exe";
    private static final String BGI_HOOK_PATCHER_NAME = "bgi_chs_patcher.exe";
    private static final String BGI_HOOK_HELPER_ASSET = "compat/bgi_chs_helper.dll";
    private static final String BGI_HOOK_HELPER_NAME = "bgi_chs_helper.dll";
    private static final String GDI_CP_HELPER_ASSET = "compat/torii_gdi_cp.dll";
    private static final String GDI_CP_HELPER_NAME = "torii_gdi_cp.dll";

    private ToriiCompatAssets() {}

    /**
     * BGI/Ethornell 引擎缺 {@code BGI.gdb} 时启动会直接退出（#109 实测）。
     * 补一份通用引擎数据库；已有则不动，重复调用幂等。
     */
    public static boolean ensureBgiDatabase(Context context, File gameDir) {
        if (context == null || gameDir == null || !gameDir.isDirectory()) return false;
        File[] files = gameDir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isFile() && f.getName().equalsIgnoreCase("BGI.gdb")) return false;
            }
        }
        byte[] data = FileUtils.read(context, BGI_GDB_ASSET);
        if (data == null || data.length == 0) return false;
        File target = new File(gameDir, "BGI.gdb");
        if (ToriiCompatIo.writeBytesAtomically(target, data)) {
            Log.i(TAG, "deployed BGI.gdb to " + gameDir);
            return true;
        }
        return false;
    }

    /** 把 DLL 注入启动器放进游戏目录（已存在且内容一致则跳过）。 */
    public static File ensureInjector(Context context, File gameDir) {
        if (context == null || gameDir == null || !gameDir.isDirectory()) return null;
        byte[] data = FileUtils.read(context, INJECTOR_ASSET);
        if (data == null || data.length == 0) return null;
        File target = new File(gameDir, INJECTOR_NAME);
        if (target.isFile() && target.length() == data.length) {
            byte[] cur = FileUtils.read(target);
            if (cur != null && Arrays.equals(cur, data)) return target;
        }
        target.setWritable(true);
        if (FileUtils.write(target, data)) return target;
        return null;
    }

    /**
     * 正式 1.0 BGI 汉化 exe 在部分 Wine/WoW64 设备上 GDI DC 代码页为 932，
     * 剧情 GBK 文本会被按 CP932 解码成半角假名。按内容指纹命中后部署
     * patcher（写 p1/p2 并注入 helper）+ helper（IAT hook gdi32 的
     * MultiByteToWideChar，把 cp=932 映射为 936，并做进程内补丁）+ flush。
     * 文件内容一致则跳过，重复调用幂等；失败返回 null，调用方回退直接启动 BGI.chs.exe。
     */
    public static File ensureBgiHook(Context context, File gameDir) {
        if (context == null || gameDir == null || !gameDir.isDirectory()) return null;
        File patcher = new File(gameDir, BGI_HOOK_PATCHER_NAME);
        File helper = new File(gameDir, BGI_HOOK_HELPER_NAME);
        if (!deployAsset(context, BGI_HOOK_PATCHER_ASSET, patcher)) return null;
        if (!deployAsset(context, BGI_HOOK_HELPER_ASSET, helper)) return null;
        return patcher;
    }

    /** 部署通用 GDI/ANSI 代码页归一化 DLL（配合 torii_inject.exe 注入游戏进程）。 */
    public static File ensureGdiCodePageHelper(Context context, File gameDir) {
        if (context == null || gameDir == null || !gameDir.isDirectory()) return null;
        File target = new File(gameDir, GDI_CP_HELPER_NAME);
        return deployAsset(context, GDI_CP_HELPER_ASSET, target) ? target : null;
    }

    private static boolean deployAsset(Context context, String assetPath, File target) {
        byte[] data = FileUtils.read(context, assetPath);
        if (data == null || data.length == 0) return false;
        if (target.isFile() && target.length() == data.length) {
            byte[] cur = FileUtils.read(target);
            if (cur != null && Arrays.equals(cur, data)) return true;
        }
        target.setWritable(true);
        if (ToriiCompatIo.writeBytesAtomically(target, data)) {
            Log.i(TAG, "deployed " + target.getName() + " (" + data.length + "B)");
            return true;
        }
        Log.w(TAG, "deploy " + target.getName() + " failed");
        return false;
    }

    /**
     * 一些汉化/破解版带 AheadLib 生成的 {@code winmm.dll} 代理，在 Wine 下会打印
     * NotifyCallbackData 错误并卡住；识别出这种代理后改用 Wine 内置 winmm。
     */
    public static boolean hasAheadLibWinmm(File gameDir) {
        if (gameDir == null) return false;
        File dll = new File(gameDir, "winmm.dll");
        if (!dll.isFile() || dll.length() > 4 * 1024 * 1024) return false;
        byte[] data = FileUtils.read(dll);
        if (data == null) return false;
        return containsAscii(data, "NotifyCallbackData")
            || containsAscii(data, "proxy\\winmm")
            || containsAscii(data, "AheadLib");
    }

    private static boolean containsAscii(byte[] data, String needle) {
        byte[] n = needle.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        if (n.length == 0 || data.length < n.length) return false;
        outer:
        for (int i = 0; i <= data.length - n.length; i++) {
            for (int j = 0; j < n.length; j++) {
                if (data[i + j] != n[j]) continue outer;
            }
            return true;
        }
        return false;
    }

    /** 在游戏目录里按大小写不敏感找文件。 */
    static File findFile(File dir, String name) {
        if (dir == null) return null;
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (f.isFile() && f.getName().equalsIgnoreCase(name)) return f;
        }
        return null;
    }
}
