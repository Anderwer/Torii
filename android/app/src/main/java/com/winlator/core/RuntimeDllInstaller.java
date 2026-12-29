package com.winlator.core;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 把常见的 Windows 运行库（VC++ 7.1 / 11.0 / 12.0 / 14.x、MFC42、MFC71、ATL）装进容器。
 *
 * <p>wine 只自带 2005/2010 那两代（对应 wincomponent 里的 vcrun2005/vcrun2010），而现代小黄油
 * 大多是 VS2015+ 编的：缺 {@code MSVCP140.dll} / {@code VCRUNTIME140.dll} 时插件 DllMain 都进不去，
 * 表现就是"窗口建出来但永远不画第一帧，全黑"。这套 DLL 直接放进
 * {@code drive_c/windows/syswow64}，wine 的加载顺序里原生 DLL 优先，装一次就长期有效。
 *
 * <p>幂等：已经存在且大小与 asset 一致的文件跳过；整批都齐了就直接返回，不再碰文件系统。
 */
public final class RuntimeDllInstaller {
    private static final String TAG = "ToriiRuntimes";
    private static final String ASSET_ROOT = "runtimes";

    /** 32 位 DLL 放 syswow64，64 位放 system32（wine 的 wow64 前缀就是这么分工的）。 */
    private static final String[] TARGETS = {"syswow64", "system32"};

    private RuntimeDllInstaller() {}

    public static boolean isReady(Context context, File windowsDir) {
        for (String dir : TARGETS) {
            String[] names = listAssets(context, dir);
            if (names == null) continue;
            for (String name : names) {
                File target = new File(new File(windowsDir, dir), name);
                long assetSize = assetLength(context, ASSET_ROOT + "/" + dir + "/" + name);
                if (assetSize <= 0 || !target.isFile() || target.length() != assetSize) return false;
            }
        }
        return true;
    }

    /** 返回是否真的写了文件（用来决定容器配置要不要落盘）。 */
    public static boolean install(Context context, File windowsDir) {
        boolean wrote = false;
        for (String dir : TARGETS) {
            String[] names = listAssets(context, dir);
            if (names == null) continue;

            File targetDir = new File(windowsDir, dir);
            if (!targetDir.isDirectory() && !targetDir.mkdirs()) continue;

            for (String name : names) {
                File target = new File(targetDir, name);
                String assetPath = ASSET_ROOT + "/" + dir + "/" + name;
                long assetSize = assetLength(context, assetPath);
                if (target.isFile() && assetSize > 0 && target.length() == assetSize) continue;
                if (!copyAsset(context, assetPath, target)) {
                    Log.w(TAG, "copy failed: " + assetPath);
                    continue;
                }
                wrote = true;
            }
        }
        if (wrote) Log.i(TAG, "runtime dlls installed into " + windowsDir);
        return wrote;
    }

    private static String[] listAssets(Context context, String dir) {
        try {
            AssetManager assets = context.getAssets();
            List<String> names = new ArrayList<>();
            for (String name : assets.list(ASSET_ROOT + "/" + dir)) {
                if (name.endsWith(".dll")) names.add(name);
            }
            return names.isEmpty() ? null : names.toArray(new String[0]);
        }
        catch (IOException e) {
            return null;
        }
    }

    private static long assetLength(Context context, String path) {
        AssetManager assets = context.getAssets();
        try (AssetFileDescriptor fd = assets.openFd(path)) {
            long length = fd.getLength();
            if (length >= 0) return length;
        }
        catch (IOException ignored) {
            // 压缩 asset 不能以 fd 打开，退回读流计数。
        }
        try (InputStream in = assets.open(path)) {
            long total = 0;
            byte[] buffer = new byte[8192];
            int len;
            while ((len = in.read(buffer)) > 0) total += len;
            return total;
        }
        catch (IOException e) {
            return -1;
        }
    }

    private static boolean copyAsset(Context context, String path, File target) {
        File tmp = new File(target.getPath() + ".torii_part");
        FileUtils.delete(tmp);
        try (InputStream in = context.getAssets().open(path);
             FileOutputStream out = new FileOutputStream(tmp)) {
            byte[] buffer = new byte[8192];
            int len;
            while ((len = in.read(buffer)) > 0) out.write(buffer, 0, len);
        }
        catch (Throwable e) {
            Log.w(TAG, "copy asset failed " + path + ": " + e);
            FileUtils.delete(tmp);
            return false;
        }
        target.setWritable(true);
        if (!FileUtils.delete(target)) Log.w(TAG, "delete old failed: " + target);
        boolean ok = tmp.renameTo(target);
        if (!ok) Log.w(TAG, "rename failed: " + tmp.getName() + " -> " + target + " exists=" + target.exists());
        return ok;
    }
}
