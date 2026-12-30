package com.winlator.torii;

import android.content.Context;
import android.util.Log;

import com.winlator.core.FileUtils;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * 通用 ASF 视频 {@code .dat} 替换 tiny AVI 兼容。
 *
 * <p>设备 GStreamer 1.25.1 解析 {@code video/x-ms-asf} 会崩溃（Unhandled caps → 进程页故障），
 * 而部分 ARTEMIS/其他引擎把 ASF 视频命名为 {@code movie/*.dat}。这里扫描游戏目录及启动 exe
 * 所在目录的 {@code movie/}（大小写不敏感），只处理文件头前 4 字节为 ASF magic
 * {@code 30 26 B2 75} 的 {@code *.dat}：首次启动把原文件改名保留为 {@code *.torii_orig}
 * （重名时追加序号，不复制大文件），再原子写入 1,692B 的 tiny AVI 资源；已是 tiny AVI 时
 * 跳过，文件缺失不报错。普通非 ASF 且非 MPEG-PS 的 {@code .dat} 不会被当作视频替换。失败只记日志，不影响启动。
 */
public final class ToriiArtemisMovieCompat {
    private static final String TAG = "ToriiArtemisMovie";
    private static final String ASSET = "compat/tiny_movie.avi";
    private static final long ASSET_SIZE = 1692L;
    private static final String ASSET_SHA256 =
        "ec894e1586ff5a20a700ba396270e68d4666ef84a31e0fd3e88ba230014e5f2a";
    private static final String BACKUP_SUFFIX = ".torii_orig";
    private static final String TEMP_SUFFIX = ".torii_tmp";
    private static final byte[] ASF_MAGIC = {0x30, 0x26, (byte) 0xB2, 0x75};
    private static final byte[] MPEG_PS_MAGIC = {0x00, 0x00, 0x01, (byte) 0xBA};
    private static final long MIN_MPEG_DAT_BYTES = 128L * 1024;
    private static final String MOVIE_DIR_NAME = "movie";

    private ToriiArtemisMovieCompat() {}

    private static final class Candidate {
        final File file;
        final File movieDir;

        Candidate(File file, File movieDir) {
            this.file = file;
            this.movieDir = movieDir;
        }
    }

    /** 通用扫描 ASF .dat，幂等部署 tiny AVI 并保留原文件备份。 */
    public static void prepare(Context context, File gameDir, File launchExe) {
        if (context == null || gameDir == null || !gameDir.isDirectory()) return;
        try {
            byte[] tiny = FileUtils.read(context, ASSET);
            if (tiny == null || tiny.length != ASSET_SIZE || !ASSET_SHA256.equalsIgnoreCase(sha256(tiny))) {
                Log.w(TAG, "tiny movie asset missing/corrupt: " + ASSET);
                return;
            }

            List<Candidate> candidates = new ArrayList<>();
            LinkedHashSet<String> candidatePaths = new LinkedHashSet<>();
            LinkedHashMap<String, File> dirObjects = new LinkedHashMap<>();
            LinkedHashMap<String, int[]> counts = new LinkedHashMap<>();

            List<File> movieDirs = collectMovieDirs(gameDir, launchExe);
            for (File movieDir : movieDirs) {
                File[] files = movieDir.listFiles();
                if (files == null) continue;
                Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                for (File f : files) {
                    if (f == null || !f.isFile()) continue;
                    String lower = f.getName().toLowerCase(Locale.ROOT);
                    if (!lower.endsWith(".dat")) continue;
                    boolean alreadyTiny = isSameFile(f, tiny);
                    if (!alreadyTiny && !hasAsfMagic(f) && !isMpegPsVideoDat(f)) continue;
                    String key = pathKey(f);
                    if (!candidatePaths.add(key)) continue;
                    candidates.add(new Candidate(f, movieDir));
                    ensureDir(dirObjects, counts, movieDir);
                }
            }
            // 根目录 MPEG-PS 视频数据（如 AdvHD 的 OP.dat / END_SHORT*.dat）同样换成
            // tiny AVI：设备/box64 下原生 DirectShow 播放会崩溃或返回空对象，快进到
            // 影片事件时触发空指针；保留 *.torii_orig 备份。
            List<File> rootDirs = new ArrayList<>();
            LinkedHashSet<String> rootSeen = new LinkedHashSet<>();
            addRootDir(gameDir, rootDirs, rootSeen);
            if (launchExe != null && launchExe.getParentFile() != null) {
                addRootDir(launchExe.getParentFile(), rootDirs, rootSeen);
            }
            for (File rootDir : rootDirs) {
                File[] files = rootDir.listFiles();
                if (files == null) continue;
                Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                for (File f : files) {
                    if (f == null || !f.isFile()) continue;
                    String lower = f.getName().toLowerCase(Locale.ROOT);
                    if (!lower.endsWith(".dat")) continue;
                    boolean alreadyTiny = isSameFile(f, tiny);
                    if (!alreadyTiny && !hasAsfMagic(f) && !isMpegPsVideoDat(f)) continue;
                    String key = pathKey(f);
                    if (!candidatePaths.add(key)) continue;
                    candidates.add(new Candidate(f, rootDir));
                    ensureDir(dirObjects, counts, rootDir);
                }
            }

            for (Candidate candidate : candidates) {
                File target = candidate.file;
                String targetKey = pathKey(candidate.movieDir);
                int[] count = counts.get(targetKey);
                if (count == null) continue;
                if (isSameFile(target, tiny)) {
                    count[1]++;
                    continue;
                }
                File backup = uniqueBackup(target);
                target.setWritable(true);
                if (!target.renameTo(backup) || !backup.isFile()) {
                    Log.w(TAG, "backup rename failed for " + target.getName());
                    continue;
                }
                Log.i(TAG, "backup " + target.getName() + " (" + backup.length() + "B) -> "
                    + backup.getName());
                if (writeBytesAtomically(target, tiny)) {
                    count[0]++;
                    Log.i(TAG, "deployed tiny movie " + target.getName() + " (" + tiny.length + "B)");
                }
                else {
                    Log.w(TAG, "deploy tiny movie failed: " + target.getName());
                    if (target.exists()) target.delete();
                    if (!backup.renameTo(target)) {
                        Log.w(TAG, "restore original failed: " + backup.getName());
                    }
                }
            }

            for (java.util.Map.Entry<String, int[]> entry : counts.entrySet()) {
                File dir = dirObjects.get(entry.getKey());
                int[] count = entry.getValue();
                Log.i(TAG, "prepare " + dir + " deployed=" + count[0] + " already=" + count[1]);
            }
        }
        catch (Throwable t) {
            Log.w(TAG, "prepare failed: " + t);
        }
    }

    private static void ensureDir(LinkedHashMap<String, File> dirObjects,
                                  LinkedHashMap<String, int[]> counts, File dir) {
        String key = pathKey(dir);
        if (!counts.containsKey(key)) {
            counts.put(key, new int[2]);
            dirObjects.put(key, dir);
        }
    }

    private static String pathKey(File file) {
        try {
            return file.getCanonicalPath();
        }
        catch (Throwable t) {
            return file.getAbsolutePath();
        }
    }

    /** 游戏根目录与启动 exe 所在目录下的 movie/ 子目录（大小写不敏感，去重）。 */
    private static List<File> collectMovieDirs(File gameDir, File launchExe) {
        List<File> dirs = new ArrayList<>();
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        addMovieDirUnder(gameDir, dirs, seen);
        if (launchExe != null && launchExe.getParentFile() != null) {
            addMovieDirUnder(launchExe.getParentFile(), dirs, seen);
        }
        return dirs;
    }

    private static void addMovieDirUnder(File base, List<File> dirs, LinkedHashSet<String> seen) {
        if (base == null || !base.isDirectory()) return;
        File[] files = base.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f == null || !f.isDirectory()) continue;
            if (!f.getName().equalsIgnoreCase(MOVIE_DIR_NAME)) continue;
            String key = pathKey(f);
            if (seen.add(key)) dirs.add(f);
        }
    }

    private static void addRootDir(File base, List<File> dirs, LinkedHashSet<String> seen) {
        if (base == null || !base.isDirectory()) return;
        String key = pathKey(base);
        if (seen.add(key)) dirs.add(base);
    }

    private static boolean isMpegPsVideoDat(File file) {
        if (file == null || !file.isFile() || file.length() < MIN_MPEG_DAT_BYTES) return false;
        byte[] head = new byte[MPEG_PS_MAGIC.length];
        try (FileInputStream in = new FileInputStream(file)) {
            int read = 0;
            while (read < head.length) {
                int n = in.read(head, read, head.length - read);
                if (n < 0) return false;
                read += n;
            }
            return head[0] == MPEG_PS_MAGIC[0] && head[1] == MPEG_PS_MAGIC[1]
                && head[2] == MPEG_PS_MAGIC[2] && head[3] == MPEG_PS_MAGIC[3];
        }
        catch (Throwable t) {
            return false;
        }
    }

    private static boolean hasAsfMagic(File file) {
        if (file == null || !file.isFile() || file.length() < ASF_MAGIC.length) return false;
        byte[] head = new byte[ASF_MAGIC.length];
        try (FileInputStream in = new FileInputStream(file)) {
            int read = 0;
            while (read < head.length) {
                int n = in.read(head, read, head.length - read);
                if (n < 0) return false;
                read += n;
            }
            return head[0] == ASF_MAGIC[0] && head[1] == ASF_MAGIC[1]
                && head[2] == ASF_MAGIC[2] && head[3] == ASF_MAGIC[3];
        }
        catch (Throwable t) {
            return false;
        }
    }

    private static boolean isSameFile(File target, byte[] tiny) {
        if (target == null || !target.isFile() || target.length() != tiny.length) return false;
        byte[] cur = FileUtils.read(target);
        return cur != null && Arrays.equals(cur, tiny);
    }

    private static File uniqueBackup(File target) {
        File dir = target.getParentFile();
        String base = target.getName() + BACKUP_SUFFIX;
        File backup = new File(dir, base);
        if (!backup.exists()) return backup;
        for (int i = 1; i < 1000; i++) {
            backup = new File(dir, base + "." + i);
            if (!backup.exists()) return backup;
        }
        return new File(dir, base + "." + System.currentTimeMillis());
    }

    private static boolean writeBytesAtomically(File target, byte[] data) {
        if (target == null || data == null) return false;
        File parent = target.getParentFile();
        if (parent == null) return false;
        if (!parent.isDirectory() && !parent.mkdirs()) return false;
        File tmp = new File(parent, target.getName() + TEMP_SUFFIX);
        try {
            FileUtils.delete(tmp);
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(data);
                out.getFD().sync();
            }
            target.setWritable(true);
            try {
                Files.move(tmp.toPath(), target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            }
            catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        }
        catch (Throwable t) {
            Log.w(TAG, "atomic write failed " + target.getName() + ": " + t);
            FileUtils.delete(tmp);
            return false;
        }
    }

    private static String sha256(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(data);
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >>> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        }
        catch (Throwable t) {
            return null;
        }
    }
}
