package com.winlator.core;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * 汉化补丁里的 Locale Emulator 兼容层。
 *
 * <p>一堆汉化启动器会带 {@code Plugin/LoaderDll.dll} + {@code Plugin/LocaleEmulator.dll}：前者是 LE 的
 * 注入器（导出 {@code LeCreateProcess}），后者是 LE 的转区核心。核心 DLL 只导出
 * {@code GetFileAttributesA}，内部靠 {@code NtOpenSection} 打开 LEProc 预先创建的共享节，还 import 了
 * wine 的 32 位 ntdll 里根本没有的 {@code RtlValidateUnicodeString / RtlKnownExceptionFilter} ——
 * 在容器里它必然失败返回 FALSE，于是 {@code LoadLibrary} 失败、整个启动器当场退出，游戏永远不出画面。
 *
 * <p>这里的做法：把真 LE 备份成 {@code LocaleEmulator.dll.orig}，换上一个只有 {@code DllMain} + 导出
 * {@code GetFileAttributesA}（转发到 kernel32）的空桩，让 {@code LoadLibrary} 成功；转区这件事交给
 * wine 自己 —— 把进程的 {@code LC_ALL} 设成 {@code ja_JP.UTF-8}，wine 的 {@code GetACP} 就会返回 932，
 * 效果和 LE 做的事一样，而且不碰 ntdll 内部。
 */
public final class LocaleEmulatorCompat {
    private static final String TAG = "ToriiLE";
    private static final String LE_NAME = "LocaleEmulator.dll";
    private static final String STUB_ASSET = "compat/LocaleEmulator_stub.dll";
    /** 真 LE 核心 63KB；我们生成的桩只有 1KB，用来区分“已经处理过”。 */
    private static final long REAL_LE_MIN_SIZE = 16 * 1024;
    private static final int MAX_DEPTH = 4;

    private LocaleEmulatorCompat() {}

    /**
     * 扫一遍游戏目录，把真正的 LocaleEmulator.dll 换成空桩。
     *
     * @return 是否动过文件（动过就说明这是个 LE 依赖的汉化版，调用方应把进程语言切成日文）
     */
    public static boolean patch(Context context, File gameDir) {
        if (gameDir == null || !gameDir.isDirectory()) return false;
        boolean patched = false;
        patched |= patchDir(context, gameDir, 0);
        if (patched) Log.i(TAG, "LocaleEmulator replaced by stub in " + gameDir);
        return patched;
    }

    private static boolean patchDir(Context context, File dir, int depth) {
        if (depth > MAX_DEPTH) return false;
        boolean patched = false;
        File[] children = dir.listFiles();
        if (children == null) return false;

        for (File child : children) {
            if (child.isDirectory()) {
                patched |= patchDir(context, child, depth + 1);
                continue;
            }
            if (!child.getName().equalsIgnoreCase(LE_NAME)) continue;

            // 已经是桩（远小于真 LE 的 63KB）：直接按当前资产刷新一遍，
            // 这样以后改桩的实现（比如修 PE 头）不需要用户重新导入游戏。
            if (child.length() < REAL_LE_MIN_SIZE) {
                if (child.length() != stubSize(context)) patched |= writeStub(context, child);
                else patched = true;
                continue;
            }

            File backup = new File(child.getPath() + ".orig");
            if (!backup.isFile()) {
                // 只在第一次备份，之后保留原始文件，方便还原
                if (!child.renameTo(backup)) {
                    Log.w(TAG, "backup failed: " + child.getPath());
                    continue;
                }
            }
            if (writeStub(context, child)) patched = true;
        }
        return patched;
    }

    private static long stubSize(Context context) {
        try (InputStream in = context.getAssets().open(STUB_ASSET)) {
            return in.available();
        }
        catch (IOException e) {
            return -1;
        }
    }

    private static boolean writeStub(Context context, File target) {
        File tmp = new File(target.getPath() + ".part");
        try (InputStream in = context.getAssets().open(STUB_ASSET);
             FileOutputStream out = new FileOutputStream(tmp)) {
            byte[] buffer = new byte[4096];
            int len;
            while ((len = in.read(buffer)) > 0) out.write(buffer, 0, len);
        }
        catch (IOException e) {
            FileUtils.delete(tmp);
            Log.w(TAG, "write stub failed: " + e);
            return false;
        }
        FileUtils.delete(target);
        return tmp.renameTo(target);
    }

    /** 还原：把 .orig 换回去（目前只在需要回滚时用）。 */
    public static void restore(File gameDir) {
        restoreDir(gameDir, 0);
    }

    private static void restoreDir(File dir, int depth) {
        if (dir == null || depth > MAX_DEPTH) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) {
                restoreDir(child, depth + 1);
                continue;
            }
            if (!child.getName().endsWith(".orig")) continue;
            File original = new File(child.getPath().substring(0, child.getPath().length() - 5));
            if (original.isFile()) FileUtils.delete(original);
            child.renameTo(original);
        }
    }
}
