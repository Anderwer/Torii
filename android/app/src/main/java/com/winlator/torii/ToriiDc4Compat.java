package com.winlator.torii;

import android.system.Os;
import android.util.Log;

import com.winlator.core.FileUtils;
import com.winlator.torii.compat.ToriiCompatIo;
import com.winlator.torii.compat.ToriiXp3Transformer;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.List;
import java.util.Locale;

/**
 * #49《D.C.4 Sweet Harmony》兼容。
 *
 * <p>游戏目录自带 {@code VERSION.dll}（KirikiriUnencryptedArchive 代理）：代理第一阶段 guard page
 * 正常，但依赖 DR0 硬件读断点的第二阶段在 box64/WoW64 下不触发 single-step，导致
 * {@code tTVPXP3Archive::CreateStream} 的 vtable hook 没装上。游戏运行期从自身数据加载的
 * {@code cxdec.tpm.dll} 仍会给 {@code patch.xp3}（{@code adlr == 0}）套 XOR 过滤器
 * （默认 {@code ^= 0x95}，位置 36365 额外 {@code ^= 0xBD}，位置 48532 额外 {@code ^= 0x0D}），
 * 于是原本明文的 PSB 被破坏，点书后报 {@code invalid psb file}。
 *
 * <p>这里在启动前把游戏目录里的 {@code patch.xp3} 预先按同一掩码变换，再让游戏自己的
 * cxdec 过滤器把它还原成明文；同时把 {@code version.dll} 改名为非加载后缀，避免代理在
 * 能触发 DR 的环境下绕过过滤器。只在 staged gameDir 上操作、首次备份原文件，重复调用幂等。
 */
public final class ToriiDc4Compat {
    private static final String TAG = "ToriiDc4";
    private static final String PATCH_NAME = "patch.xp3";
    private static final String[] EXE_NAMES = {"DC4_SH.exe", "DC4_SH-GPT4o.exe"};
    private static final String BACKUP_SUFFIX = ".torii_orig";
    private static final String TEMP_SUFFIX = ".torii_tmp";
    private static final String PROXY_NAME = "version.dll";
    private static final int XP3_HEADER_SIZE = 19;

    private ToriiDc4Compat() {}

    /** 窄匹配：根目录有 patch.xp3，且启动 exe 精确为 DC4_SH.exe / DC4_SH-GPT4o.exe。 */
    public static boolean isGame(File gameDir) {
        if (gameDir == null || !gameDir.isDirectory()) return false;
        if (ToriiCompatAssets.findFile(gameDir, PATCH_NAME) == null) return false;
        for (String name : EXE_NAMES) {
            if (ToriiCompatAssets.findFile(gameDir, name) != null) return true;
        }
        return false;
    }

    /**
     * 启动前兼容处理：变换 patch.xp3、禁用 version.dll 代理。重复调用幂等。
     *
     * @return 本次是否改动了游戏目录。
     */
    public static boolean prepare(File gameDir) {
        if (!isGame(gameDir)) return false;
        boolean changed = false;
        try {
            changed |= transformPatch(gameDir);
        }
        catch (Throwable t) {
            Log.w(TAG, "patch transform failed: " + t);
        }
        try {
            changed |= disableVersionProxy(gameDir);
        }
        catch (Throwable t) {
            Log.w(TAG, "disable version.dll failed: " + t);
        }
        return changed;
    }

    private static boolean transformPatch(File gameDir) {
        File patch = ToriiCompatAssets.findFile(gameDir, PATCH_NAME);
        if (patch == null || !patch.isFile()) return false;
        long sourceLength = patch.length();
        if (sourceLength < XP3_HEADER_SIZE) {
            Log.w(TAG, "patch.xp3 too small: " + sourceLength);
            return false;
        }

        List<ToriiXp3Transformer.Entry> entries;
        byte[] firstPlain;
        RandomAccessFile in = null;
        try {
            in = new RandomAccessFile(patch, "r");
            entries = ToriiXp3Transformer.readIndex(in);
            if (entries.isEmpty()) {
                Log.w(TAG, "patch.xp3 has no File entries, skipped");
                return false;
            }
            firstPlain = ToriiXp3Transformer.readEntryPlain(in, entries.get(0));

            if (ToriiXp3Transformer.startsWithTransformedPrefix(firstPlain)) {
                Log.i(TAG, "patch.xp3 skipped already transformed");
                return false;
            }
            if (!ToriiXp3Transformer.isPsb(firstPlain)) {
                Log.w(TAG, "patch.xp3 first entry is not PSB, skipped");
                return false;
            }

            File tmp = new File(gameDir, patch.getName() + TEMP_SUFFIX);
            tmp.delete();
            long written;
            try {
                written = ToriiXp3Transformer.writeTransformed(in, entries, firstPlain, tmp);
            }
            catch (Throwable t) {
                tmp.delete();
                throw t;
            }
            finally {
                in.close();
                in = null;
            }

            File backup = new File(gameDir, patch.getName() + BACKUP_SUFFIX);
            if (!backup.exists()) {
                if (!backupFile(patch, backup)) {
                    Log.w(TAG, "patch.xp3 backup failed, skipped");
                    tmp.delete();
                    return false;
                }
            }
            else if (!backup.isFile()) {
                Log.w(TAG, "patch.xp3 backup path is not a file, skipped: " + backup);
                tmp.delete();
                return false;
            }

            if (tmp.length() != written || written <= XP3_HEADER_SIZE) {
                Log.w(TAG, "patch.xp3 temp size mismatch: " + tmp.length() + " != " + written);
                tmp.delete();
                return false;
            }
            try {
                ToriiCompatIo.moveReplaceOrThrow(tmp, patch);
            }
            catch (Throwable t) {
                Log.w(TAG, "patch.xp3 replace failed: " + t);
                tmp.delete();
                return false;
            }
            Log.i(TAG, "transformed " + entries.size() + " entries ("
                + sourceLength + " -> " + written + "B)");
            return true;
        }
        catch (Throwable t) {
            Log.w(TAG, "patch.xp3 parse/transform failed: " + t);
            return false;
        }
        finally {
            if (in != null) {
                try {
                    in.close();
                }
                catch (IOException ignored) {
                    // 无需处理关闭异常。
                }
            }
        }
    }

    private static boolean backupFile(File source, File backup) {
        try {
            Os.link(source.getAbsolutePath(), backup.getAbsolutePath());
            return backup.isFile();
        }
        catch (Throwable ignored) {
            // SD 卡 FUSE 等不支持硬链接时退回复制。
        }
        if (!FileUtils.copy(source, backup)) {
            backup.delete();
            return false;
        }
        if (backup.length() != source.length()) {
            backup.delete();
            return false;
        }
        return true;
    }

    private static boolean disableVersionProxy(File gameDir) {
        File proxy = ToriiCompatAssets.findFile(gameDir, PROXY_NAME);
        if (proxy == null) {
            if (findDisabledProxy(gameDir) != null) {
                Log.i(TAG, "version.dll skipped already disabled");
            }
            else {
                Log.i(TAG, "version.dll not present");
            }
            return false;
        }
        File target = ToriiCompatIo.uniqueBackupFile(
            new File(gameDir, PROXY_NAME), BACKUP_SUFFIX, Integer.MAX_VALUE);
        if (target == null) {
            Log.w(TAG, "rename version.dll failed: " + proxy.getName());
            return false;
        }
        if (!proxy.renameTo(target)) {
            Log.w(TAG, "rename version.dll failed: " + proxy.getName());
            return false;
        }
        Log.i(TAG, "disabled " + proxy.getName() + " -> " + target.getName());
        return true;
    }

    private static File findDisabledProxy(File gameDir) {
        File[] files = gameDir.listFiles();
        if (files == null) return null;
        String prefix = (PROXY_NAME + BACKUP_SUFFIX).toLowerCase(Locale.ROOT);
        for (File f : files) {
            if (f != null && f.isFile()
                && f.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                return f;
            }
        }
        return null;
    }
}
