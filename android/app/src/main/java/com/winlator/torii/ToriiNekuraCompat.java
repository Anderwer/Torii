package com.winlator.torii;

import android.util.Log;

import com.winlator.core.FileUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.security.MessageDigest;

/**
 * 《根暗なクラスメイトが俺の胃袋を掴んで放してくれない》汉化补丁
 * {@code Nekura_CHS.dll} 的启动前修复。
 *
 * <p>该补丁同时 hook 了 gdi32 的 {@code CreateFontIndirectW} 与 {@code CreateFontW}；
 * Wine 内置的 {@code CreateFontW} 内部又转调 {@code CreateFontIndirectW}，于是
 * DllMain 初始化阶段无限递归，最终 {@code loader_init "Nekura_CHS.dll" failed to initialize}
 * 并以 STATUS_STACK_OVERFLOW (c00000fd) 退出。
 *
 * <p>在 RVA 0x9EFF（文件偏移 0x92FF）处原始指令是调用 CreateFontW 的 {@code E8 ...}，
 * 前面刚压了两个参数；改成 {@code add esp,8; nop; nop} 跳过这次递归调用即可。
 * 只对 SHA-256 与已知原版一致的 DLL 生效；先备份原文件、再原子写回，重复启动幂等。
 */
public final class ToriiNekuraCompat {
    private static final String TAG = "ToriiNekura";
    private static final String DLL_NAME = "Nekura_CHS.dll";
    private static final long ORIGINAL_SIZE = 272384L;
    private static final int PATCH_OFFSET = 0x92FF;
    private static final byte[] ORIGINAL_BYTES = {
        (byte) 0xE8, 0x7C, 0x46, 0x00, 0x00
    };
    private static final byte[] PATCHED_BYTES = {
        (byte) 0x83, (byte) 0xC4, 0x08, (byte) 0x90, (byte) 0x90
    };
    private static final String ORIGINAL_SHA256 =
        "fb474252ca5a0e0c33ba9146fb8d8b1ae3bdac8f75c39fd946b9c9b2e70a8d73";

    private ToriiNekuraCompat() {}

    /** @return 该目录里的补丁 DLL 已是修复版（本次打过或之前已打过）。 */
    public static boolean ensurePatched(File gameDir) {
        if (gameDir == null || !gameDir.isDirectory()) return false;
        try {
            File dll = ToriiCompatAssets.findFile(gameDir, DLL_NAME);
            if (dll == null || dll.length() != ORIGINAL_SIZE) return false;
            byte[] data = FileUtils.read(dll);
            if (data == null || data.length != (int) ORIGINAL_SIZE) return false;
            if (matches(data, PATCH_OFFSET, PATCHED_BYTES)) return true;
            if (!matches(data, PATCH_OFFSET, ORIGINAL_BYTES)) return false;
            if (!ORIGINAL_SHA256.equalsIgnoreCase(sha256(data))) {
                Log.w(TAG, "unexpected " + DLL_NAME + " hash; skip patch");
                return false;
            }
            byte[] patched = data.clone();
            System.arraycopy(PATCHED_BYTES, 0, patched, PATCH_OFFSET, PATCHED_BYTES.length);
            backupOriginal(gameDir, data);
            if (!writeAtomically(dll, patched)) {
                Log.w(TAG, "patch write failed: " + dll);
                return false;
            }
            Log.i(TAG, "patched " + DLL_NAME + " @0x" + Integer.toHexString(PATCH_OFFSET));
            return true;
        }
        catch (Throwable t) {
            Log.w(TAG, "patch failed: " + t);
            return false;
        }
    }

    private static boolean matches(byte[] data, int off, byte[] pattern) {
        if (off < 0 || off + pattern.length > data.length) return false;
        for (int i = 0; i < pattern.length; i++) {
            if (data[off + i] != pattern[i]) return false;
        }
        return true;
    }

    private static void backupOriginal(File gameDir, byte[] data) {
        try {
            File backup = new File(new File(gameDir, ".torii_backup"), DLL_NAME + ".orig");
            if (backup.isFile() && backup.length() == data.length) return;
            File parent = backup.getParentFile();
            if (parent != null && !parent.isDirectory()) parent.mkdirs();
            if (parent != null && parent.isDirectory()) FileUtils.write(backup, data);
        }
        catch (Throwable t) {
            Log.w(TAG, "backup failed: " + t);
        }
    }

    private static boolean writeAtomically(File target, byte[] data) {
        try {
            File parent = target.getParentFile();
            File tmp = new File(parent, target.getName() + ".torii.tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(data);
            }
            target.setWritable(true);
            if (tmp.renameTo(target)) return true;
            tmp.delete();
        }
        catch (Throwable t) {
            Log.w(TAG, "atomic write failed: " + t);
        }
        target.setWritable(true);
        return FileUtils.write(target, data);
    }

    private static String sha256(byte[] data) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] digest = md.digest(data);
        StringBuilder sb = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            sb.append(Character.forDigit((b >>> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
