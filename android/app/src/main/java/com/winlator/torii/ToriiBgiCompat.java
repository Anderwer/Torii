package com.winlator.torii;

import android.system.Os;
import android.util.Log;

import com.winlator.torii.compat.ToriiCompatIo;
import com.winlator.torii.compat.ToriiRar5Reader;

import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.CRC32;

/**
 * #109《樱之诗》BGI 汉化正式 1.0 补丁自动落位。
 *
 * <p>发布目录的 {@code 补丁备份/} 里带有
 * {@code 【lukibluewell】樱之诗CHS_正式_1.0.rar}：RAR5、method 0 纯存储未加密，
 * 内含 {@code BGI.chs.exe}（149,906,944B）与 {@code data01098.arc} /
 * {@code data02098.arc}。用户导入整个游戏目录后不会手工解压；这里在启动前扫描
 * 游戏目录（最多 2 层）中的 .rar，只认同时含上述三个条目的 RAR5 存储包，
 * 按条目 CRC32 流式解到游戏根目录并原子覆盖（旧测试补丁会被替换）。
 *
 * <p>已有文件大小与 CRC32 都和条目一致则跳过，重复启动幂等；找不到正式包时
 * 保持现有文件不动，不影响其它 BGI 游戏或已经部署的 BGI.gdb。
 */
public final class ToriiBgiCompat {
    private static final String TAG = "ToriiBgi";
    private static final String[] TARGET_NAMES = ToriiRar5Reader.TARGET_NAMES;
    private static final long[] TARGET_SIZES = ToriiRar5Reader.TARGET_SIZES;
    private static final int[] TARGET_CRCS = ToriiRar5Reader.TARGET_CRCS;
    /**
     * 旧版/原版运行后留在游戏根目录的 {@code BGI.sdb} / {@code BGI.kdb} 是
     * BURIKO GDB 缓存，会把正式 1.0 中文版带到旧语言分支；部署正式文件后
     * 改名备份而不是删除。只在正式 1.0 场景执行一次，之后引擎自己生成的
     * {@code BGI.sdb} 必须保留，用 marker 区分。
     */
    private static final String[] STALE_DB_NAMES = {"BGI.sdb", "BGI.kdb"};
    private static final String BACKUP_SUFFIX = ".torii_orig";
    private static final String CLEAN_MARKER = ".torii_bgi_clean";
    private static final int MAX_SCAN_DEPTH = 2;
    private static final int BUFFER_SIZE = 65536;
    private static final String TEMP_SUFFIX = ".torii_tmp";

    private static final class ArchiveMatch {
        final File archive;
        final Map<String, ToriiRar5Reader.Entry> entries;

        ArchiveMatch(File archive, Map<String, ToriiRar5Reader.Entry> entries) {
            this.archive = archive;
            this.entries = entries;
        }
    }

    private ToriiBgiCompat() {}

    /**
     * 启动前自动提取正式 1.0 补丁。
     *
     * @return 已经就绪的 {@code gameDir/BGI.chs.exe}；未找到正式包或处理失败返回 null。
     */
    public static File prepare(File gameDir) {
        if (gameDir == null || !gameDir.isDirectory()) return null;
        try {
            ArchiveMatch match = findFormalArchive(gameDir);
            File exe = new File(gameDir, TARGET_NAMES[0]);
            if (match == null) {
                // 正式三文件已经落位（例如用户手工解压或此前已自动部署）时也确认清理旧缓存。
                if (!isFormalPatchInstalled(gameDir)) return null;
                cleanupStaleDatabases(gameDir);
                Log.i(TAG, "formal 1.0 files present without archive");
                return exe;
            }
            Log.i(TAG, "found " + match.archive.getName() + " entries=" + match.entries.size());
            long started = System.currentTimeMillis();
            int extracted = 0;
            int skipped = 0;
            try (RandomAccessFile raf = new RandomAccessFile(match.archive, "r")) {
                for (String name : TARGET_NAMES) {
                    ToriiRar5Reader.Entry entry = match.entries.get(name.toLowerCase(Locale.ROOT));
                    if (entry == null) return null;
                    File target = new File(gameDir, name);
                    if (isUpToDate(target, entry)) {
                        skipped++;
                        Log.i(TAG, "skipped " + name + " (up-to-date)");
                        continue;
                    }
                    extractEntry(raf, entry, gameDir, target);
                    extracted++;
                    Log.i(TAG, "extracted " + name + " (" + entry.size + "B crc="
                        + String.format(Locale.ROOT, "%08x", entry.crc32) + ")");
                }
            }
            if (!exe.isFile()) return null;
            Log.i(TAG, "done extracted=" + extracted + " skipped=" + skipped + " in "
                + (System.currentTimeMillis() - started) + "ms");
            cleanupStaleDatabases(gameDir);
            return exe;
        }
        catch (Throwable t) {
            Log.w(TAG, "prepare failed: " + t);
            return null;
        }
    }

    /** 判断是否为已验证的正式 1.0 {@code BGI.chs.exe}（大小 + CRC32 3ed25132）。 */
    public static boolean isFormalChsExe(File exe) {
        if (exe == null || !exe.isFile()) return false;
        if (exe.length() != TARGET_SIZES[0]) return false;
        try {
            return crc32File(exe) == TARGET_CRCS[0];
        }
        catch (Throwable t) {
            return false;
        }
    }

    /** 判断根目录三文件是否都是已知的正式 1.0 版本（大小 + CRC32）。 */
    private static boolean isFormalPatchInstalled(File gameDir) {
        try {
            for (int i = 0; i < TARGET_NAMES.length; i++) {
                File file = ToriiCompatAssets.findFile(gameDir, TARGET_NAMES[i]);
                if (file == null || file.length() != TARGET_SIZES[i]) return false;
                if (crc32File(file) != TARGET_CRCS[i]) return false;
            }
            return true;
        }
        catch (Throwable t) {
            return false;
        }
    }

    /**
     * 正式 1.0 部署后的一次性清理：把旧 BGI.sdb / BGI.kdb 改名备份，
     * 并写 {@code .torii_bgi_clean} marker，之后引擎自己生成的缓存不再移动。
     */
    private static void cleanupStaleDatabases(File gameDir) {
        File marker = new File(gameDir, CLEAN_MARKER);
        if (marker.isFile()) {
            Log.i(TAG, "stale database cleanup already done (" + CLEAN_MARKER + ")");
            return;
        }
        boolean ok = true;
        for (String dbName : STALE_DB_NAMES) {
            File db = ToriiCompatAssets.findFile(gameDir, dbName);
            if (db == null || !db.isFile()) continue;
            File backup = ToriiCompatIo.uniqueBackupFile(db, BACKUP_SUFFIX, 99);
            if (backup == null) {
                Log.w(TAG, "no free backup name for " + db.getName());
                ok = false;
                continue;
            }
            long size = db.length();
            try {
                db.setWritable(true);
                if (rename(db, backup)) {
                    Log.i(TAG, "backed up " + db.getName() + " -> " + backup.getName()
                        + " (" + size + "B)");
                }
                else {
                    Log.w(TAG, "failed to back up " + db.getName());
                    ok = false;
                }
            }
            catch (Throwable t) {
                Log.w(TAG, "back up " + db.getName() + " failed: " + t);
                ok = false;
            }
        }
        if (!ok) return;
        try (FileOutputStream out = new FileOutputStream(marker)) {
            out.write("formal1.0\n".getBytes(StandardCharsets.UTF_8));
            out.flush();
            out.getFD().sync();
            Log.i(TAG, "wrote " + CLEAN_MARKER);
        }
        catch (Throwable t) {
            Log.w(TAG, "write " + CLEAN_MARKER + " failed: " + t);
        }
    }

    private static boolean rename(File source, File target) {
        try {
            Files.move(source.toPath(), target.toPath());
            return target.isFile() && !source.exists();
        }
        catch (Throwable t) {
            if (source.renameTo(target)) return target.isFile() && !source.exists();
            Log.w(TAG, "rename " + source.getName() + " -> " + target.getName() + " failed: " + t);
            return false;
        }
    }

    private static ArchiveMatch findFormalArchive(File gameDir) {
        List<File> candidates = new ArrayList<>();
        collectRars(gameDir, 0, candidates);
        if (candidates.isEmpty()) return null;
        Collections.sort(candidates, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                int pa = archivePriority(a);
                int pb = archivePriority(b);
                if (pa != pb) return pa > pb ? -1 : 1;
                long sa = a.length();
                long sb = b.length();
                if (sa != sb) return sa > sb ? -1 : 1;
                long ma = a.lastModified();
                long mb = b.lastModified();
                if (ma != mb) return ma > mb ? -1 : 1;
                return a.getAbsolutePath().compareToIgnoreCase(b.getAbsolutePath());
            }
        });
        for (File rar : candidates) {
            try {
                Map<String, ToriiRar5Reader.Entry> entries = ToriiRar5Reader.scanArchive(rar);
                if (entries != null) return new ArchiveMatch(rar, entries);
            }
            catch (Throwable t) {
                Log.w(TAG, "scan " + rar.getName() + " failed: " + t);
            }
        }
        return null;
    }

    /** 只扫描游戏根目录及以下两层子目录里的 .rar，避免遍历整个大目录。 */
    private static void collectRars(File dir, int depth, List<File> out) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File file : files) {
            if (file == null) continue;
            if (file.isFile()) {
                if (file.getName().toLowerCase(Locale.ROOT).endsWith(".rar")) out.add(file);
            }
            else if (file.isDirectory() && depth < MAX_SCAN_DEPTH
                && !file.getName().startsWith(".")) {
                collectRars(file, depth + 1, out);
            }
        }
    }

    /**
     * 优先尝试补丁/备份目录里的正式包；只是通用路径关键词排序，不靠游戏名做硬匹配，
     * 最终是否采用仍由 {@link ToriiRar5Reader#scanArchive(File)} 的三条目录大小/CRC 校验决定。
     */
    private static int archivePriority(File file) {
        int score = 0;
        String path = file.getAbsolutePath().toLowerCase(Locale.ROOT);
        if (path.contains("补丁") || path.contains("备份")) score += 2;
        String name = file.getName().toLowerCase(Locale.ROOT);
        if (name.contains("正式")) score += 1;
        return score;
    }

    private static boolean isUpToDate(File target, ToriiRar5Reader.Entry entry) {
        if (!target.isFile() || target.length() != entry.size) return false;
        try {
            return crc32File(target) == entry.crc32;
        }
        catch (Throwable t) {
            return false;
        }
    }

    private static void extractEntry(RandomAccessFile raf, ToriiRar5Reader.Entry entry,
                                     File gameDir, File target) throws IOException {
        if (target.exists() && !target.isFile()) {
            throw new IOException("target is not a regular file: " + target);
        }
        File temp = new File(gameDir, target.getName() + TEMP_SUFFIX);
        temp.setWritable(true);
        if (temp.exists() && !temp.delete()) throw new IOException("cannot remove stale temp: " + temp);
        try {
            raf.seek(entry.dataOffset);
            CRC32 crc = new CRC32();
            byte[] buf = new byte[BUFFER_SIZE];
            long remaining = entry.size;
            try (FileOutputStream out = new FileOutputStream(temp)) {
                while (remaining > 0) {
                    int want = (int) Math.min(buf.length, remaining);
                    int n = raf.read(buf, 0, want);
                    if (n <= 0) throw new EOFException("unexpected end of archive");
                    out.write(buf, 0, n);
                    crc.update(buf, 0, n);
                    remaining -= n;
                }
                out.flush();
                out.getFD().sync();
            }
            if ((int) crc.getValue() != entry.crc32) {
                throw new IOException("crc mismatch for " + entry.name);
            }
            if (temp.length() != entry.size) {
                throw new IOException("size mismatch for " + entry.name);
            }
            chmod(temp, 0771);
            replace(temp, target);
            chmod(target, 0771);
        }
        catch (Throwable t) {
            temp.setWritable(true);
            temp.delete();
            if (t instanceof IOException) throw (IOException) t;
            throw new IOException(t);
        }
    }

    private static void replace(File temp, File target) throws IOException {
        target.setWritable(true);
        try {
            try {
                Files.move(temp.toPath(), target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            }
            catch (AtomicMoveNotSupportedException e) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        }
        catch (IOException e) {
            if (target.exists() && !target.delete()) throw e;
            if (!temp.renameTo(target)) throw e;
        }
        if (!target.isFile() || target.length() <= 0) {
            throw new IOException("replace failed for " + target);
        }
    }

    private static int crc32File(File file) throws IOException {
        CRC32 crc = new CRC32();
        try (InputStream in = new BufferedInputStream(new FileInputStream(file), BUFFER_SIZE)) {
            byte[] buf = new byte[BUFFER_SIZE];
            int n;
            while ((n = in.read(buf)) > 0) crc.update(buf, 0, n);
        }
        return (int) crc.getValue();
    }

    private static void chmod(File file, int mode) {
        try {
            Os.chmod(file.getAbsolutePath(), mode);
        }
        catch (Throwable ignored) {
        }
    }
}
