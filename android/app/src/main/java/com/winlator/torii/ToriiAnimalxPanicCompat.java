package com.winlator.torii;

import android.content.Context;
import android.system.Os;
import android.util.Log;

import com.winlator.core.FileUtils;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * #47《AnimalxPanic》V2.0 汉化补丁兼容。
 *
 * <p>补丁把 7 个汉化脚本虚拟文件嵌在 {@code anipani.chs.dat} 的虚拟文件层里，运行期用
 * ntdll 内联 hook 暴露给引擎；真机 box64/实验 WoW64 下这些 hook 不生效，引擎回退读取
 * {@code data01100.arc} 的日文脚本。把 7 个松散文件放到游戏根目录后，引擎会直接优先
 * 打开它们，无需注入 helper 或改代码页常量。
 */
public final class ToriiAnimalxPanicCompat {
    private static final String TAG = "ToriiAnimalxPanic";
    private static final String DAT_NAME = "anipani.chs.dat";
    private static final String VFS_ASSET = "compat/anipani_vfs.zip";
    private static final String TEMP_SUFFIX = ".torii_tmp";
    private static final String BACKUP_SUFFIX = ".torii_bak";

    /** zip 内顶层文件名 -> 原始字节数（合计 9,548,780）。 */
    private static final Map<String, Long> VFS_FILES = new LinkedHashMap<>();
    static {
        VFS_FILES.put("ipl._bp", 7664L);
        VFS_FILES.put("scrmsg._bp", 30304L);
        VFS_FILES.put("ap00_common", 1482808L);
        VFS_FILES.put("ap10_yuna", 1919820L);
        VFS_FILES.put("ap20_hinata", 2225624L);
        VFS_FILES.put("ap30_shiori", 1842616L);
        VFS_FILES.put("ap40_rune", 2039944L);
    }

    private ToriiAnimalxPanicCompat() {}

    /** 仅认游戏根目录的 anipani.chs.dat（大小写不敏感），不递归、不影响其他游戏。 */
    public static boolean isGame(File gameDir) {
        if (gameDir == null || !gameDir.isDirectory()) return false;
        return ToriiCompatAssets.findFile(gameDir, DAT_NAME) != null;
    }

    /**
     * 把 7 个松散虚拟文件部署到游戏根目录。已存在且大小一致则跳过；缺失/大小不符时
     * 先写临时文件再原子 rename，原有大小不符的文件先做备份。重复调用幂等。
     */
    public static boolean ensureVfs(Context context, File gameDir) {
        if (context == null || !isGame(gameDir)) return false;
        if (allDeployed(gameDir)) return true;
        long started = System.currentTimeMillis();
        int written = 0;
        try (ZipInputStream zip = new ZipInputStream(
                new BufferedInputStream(context.getAssets().open(VFS_ASSET)))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                String name = entry.getName();
                Long expected = VFS_FILES.get(name);
                if (expected == null) {
                    Log.w(TAG, "skip unexpected vfs entry: " + name);
                    continue;
                }
                File target = new File(gameDir, name);
                if (target.isFile() && target.length() == expected) continue;
                if (!deploy(zip, gameDir, target, name, expected)) return false;
                written++;
            }
        }
        catch (Throwable t) {
            Log.w(TAG, "deploy vfs failed: " + t);
            return false;
        }
        if (!allDeployed(gameDir)) {
            Log.w(TAG, "vfs incomplete after deploy");
            return false;
        }
        Log.i(TAG, "deployed " + written + " vfs file(s) to " + gameDir
            + " in " + (System.currentTimeMillis() - started) + "ms");
        return true;
    }

    private static boolean allDeployed(File gameDir) {
        for (Map.Entry<String, Long> e : VFS_FILES.entrySet()) {
            File target = new File(gameDir, e.getKey());
            if (!target.isFile() || target.length() != e.getValue()) return false;
        }
        return true;
    }

    private static boolean deploy(ZipInputStream zip, File gameDir, File target,
                                  String name, long expected) {
        File temp = new File(gameDir, name + TEMP_SUFFIX);
        long total = 0;
        try {
            temp.setWritable(true);
            temp.delete();
            byte[] buf = new byte[65536];
            try (FileOutputStream out = new FileOutputStream(temp)) {
                int n;
                while ((n = zip.read(buf)) > 0) {
                    total += n;
                    if (total > expected) throw new IOException("size overflow");
                    out.write(buf, 0, n);
                }
                out.flush();
                out.getFD().sync();
            }
            if (total != expected) {
                throw new IOException("size " + total + " != " + expected);
            }
            if (target.exists()) {
                if (!target.isFile()) throw new IOException("target is not a regular file");
                backupExisting(gameDir, target, name);
            }
            target.setWritable(true);
            if (!temp.renameTo(target)) throw new IOException("rename failed");
            return target.isFile() && target.length() == expected;
        }
        catch (Throwable t) {
            Log.w(TAG, "deploy " + name + " failed: " + t);
            temp.delete();
            return false;
        }
    }

    /** 目标存在且大小不符时保留一份原始内容，避免覆盖用户数据。 */
    private static void backupExisting(File gameDir, File target, String name) throws IOException {
        File backup = new File(gameDir, name + BACKUP_SUFFIX);
        if (backup.exists()) return;
        try {
            Os.link(target.getAbsolutePath(), backup.getAbsolutePath());
            return;
        }
        catch (Throwable ignored) {
            // sdcard FUSE 等不支持硬链接时退回复制。
        }
        if (!FileUtils.copy(target, backup)) {
            backup.delete();
            throw new IOException("backup failed");
        }
    }
}
