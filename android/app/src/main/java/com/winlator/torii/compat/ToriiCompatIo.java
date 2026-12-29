package com.winlator.torii.compat;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** 兼容层公共文件 I/O：原子替换、临时文件写入、路径安全与备份命名。 */
public final class ToriiCompatIo {
    private static final String TMP_SUFFIX = ".torii_tmp";

    private ToriiCompatIo() {}

    /** 原子/尽力替换目标文件，失败返回 false。 */
    public static boolean moveReplace(File from, File to) {
        try {
            moveReplaceOrThrow(from, to);
            return to.isFile();
        }
        catch (Throwable t) {
            return false;
        }
    }

    /** 优先 ATOMIC_MOVE + REPLACE_EXISTING，不支持原子移动时退回复制替换。 */
    public static void moveReplaceOrThrow(File from, File to) throws IOException {
        try {
            Files.move(from.toPath(), to.toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        }
        catch (AtomicMoveNotSupportedException e) {
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** 写临时文件、校验大小并原子替换目标；失败清理临时文件。 */
    public static boolean writeBytesAtomically(File target, byte[] content) {
        if (target == null || content == null) return false;
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) return false;
        File tmp = new File(target.getPath() + TMP_SUFFIX);
        deleteQuietly(tmp);
        try {
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(content);
                out.flush();
                out.getFD().sync();
            }
            if (tmp.length() != content.length) throw new IOException("temp size mismatch");
            if (!moveReplace(tmp, target)) throw new IOException("replace failed");
            return target.isFile();
        }
        catch (Throwable t) {
            deleteQuietly(tmp);
            return false;
        }
    }

    /** 读取文件开头最多 {@code length} 字节；读取失败返回 null。 */
    public static byte[] readPrefix(File file, int length) {
        if (file == null || length < 0) return null;
        try (InputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[length];
            int read = 0;
            while (read < length) {
                int n = in.read(buf, read, length - read);
                if (n <= 0) break;
                read += n;
            }
            if (read == length) return buf;
            byte[] partial = new byte[read];
            System.arraycopy(buf, 0, partial, 0, read);
            return partial;
        }
        catch (Throwable t) {
            return null;
        }
    }

    /**
     * 为 {@code source} 找一个不存在的备份名：{@code name+suffix}，再尝试
     * {@code name+suffix.1 ... .maxIndex}。全部占用返回 null。
     */
    public static File uniqueBackupFile(File source, String suffix, int maxIndex) {
        File parent = source.getParentFile();
        File base = new File(parent, source.getName() + suffix);
        if (!base.exists()) return base;
        for (long i = 1; i <= maxIndex; i++) {
            File candidate = new File(parent, source.getName() + suffix + "." + i);
            if (!candidate.exists()) return candidate;
        }
        return null;
    }

    /** 解析 {@code dir} 内的相对路径，拒绝绝对路径与 {@code ..} 逃逸。 */
    public static File resolveInside(File dir, String relPath) {
        if (dir == null || relPath == null || relPath.isEmpty()) return null;
        try {
            File root = dir.getCanonicalFile();
            File target = new File(dir, relPath).getCanonicalFile();
            if (!target.getPath().startsWith(root.getPath() + File.separator)) return null;
            return target;
        }
        catch (Throwable t) {
            return null;
        }
    }

    public static void deleteQuietly(File file) {
        if (file == null) return;
        try {
            if (file.exists()) file.delete();
        }
        catch (Throwable ignored) {
        }
    }
}
