package com.winlator.galbox;

import android.content.Context;
import android.net.Uri;

import androidx.documentfile.provider.DocumentFile;

import com.winlator.core.FileUtils;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;

/**
 * 把容器 C 盘里的游戏目录导出到用户选的位置。
 */
public final class GalboxExporter {

    public interface Progress {
        boolean onProgress(String currentFile, int filesDone, int filesTotal, long bytesDone, long bytesTotal);
    }

    public static final class Result {
        public final boolean ok;
        public final boolean cancelled;
        public final String targetPath;

        Result(boolean ok, boolean cancelled, String targetPath) {
            this.ok = ok;
            this.cancelled = cancelled;
            this.targetPath = targetPath;
        }
    }

    private GalboxExporter() {}

    /** 导出到真实目录（如 /sdcard/Galbox/export/xxx）。后台线程调用。 */
    public static Result exportToDirectory(File gameDir, File dstDir, Progress progress) {
        if (gameDir == null || !gameDir.isDirectory()) return new Result(false, false, dstDir.getPath());
        if (dstDir.exists() && !FileUtils.delete(dstDir)) return new Result(false, false, dstDir.getPath());
        if (!dstDir.isDirectory() && !dstDir.mkdirs()) return new Result(false, false, dstDir.getPath());

        long[] total = GalboxLibrary.measure(gameDir);
        Counter counter = new Counter((int) total[0], total[1], progress);
        boolean ok = copyTree(gameDir, dstDir, "", counter);

        if (counter.cancelled) {
            FileUtils.delete(dstDir);
            return new Result(false, true, dstDir.getPath());
        }
        if (!ok) {
            FileUtils.delete(dstDir);
            return new Result(false, false, dstDir.getPath());
        }
        return new Result(true, false, dstDir.getPath());
    }

    /** 导出到 SAF 目录（用户选的 tree URI）。后台线程调用。 */
    public static Result exportToTree(Context context, File gameDir, Uri treeUri, String folderName, Progress progress) {
        DocumentFile root = DocumentFile.fromTreeUri(context, treeUri);
        if (root == null) return new Result(false, false, "");
        DocumentFile target = root.findFile(folderName);
        if (target == null) target = root.createDirectory(FileUtils.getBasename(folderName));
        if (target == null) return new Result(false, false, "");

        long[] total = GalboxLibrary.measure(gameDir);
        Counter counter = new Counter((int) total[0], total[1], progress);
        boolean ok = copyTreeSaf(context, gameDir, target, "", counter);

        if (counter.cancelled) {
            target.delete();
            return new Result(false, true, target.getUri().toString());
        }
        if (!ok) {
            target.delete();
            return new Result(false, false, target.getUri().toString());
        }
        return new Result(true, false, target.getUri().toString());
    }

    // ------------------------------------------------------------------

    private static boolean copyTree(File srcDir, File dstDir, String relPrefix, Counter counter) {
        if (!dstDir.isDirectory() && !dstDir.mkdirs()) return false;
        File[] files = srcDir.listFiles();
        if (files == null) return false;

        for (File file : files) {
            String rel = relPrefix.isEmpty() ? file.getName() : relPrefix + "/" + file.getName();
            File target = new File(dstDir, file.getName());
            if (file.isDirectory()) {
                if (!copyTree(file, target, rel, counter)) return false;
            }
            else {
                if (counter.stopped(rel)) return false;
                if (!FileUtils.copy(file, target)) return false;
                counter.add(rel, file.length());
            }
        }
        return true;
    }

    private static boolean copyTreeSaf(Context context, File srcDir, DocumentFile dstDir, String relPrefix, Counter counter) {
        File[] files = srcDir.listFiles();
        if (files == null) return false;

        for (File file : files) {
            String rel = relPrefix.isEmpty() ? file.getName() : relPrefix + "/" + file.getName();
            if (file.isDirectory()) {
                DocumentFile dir = dstDir.findFile(file.getName());
                if (dir == null) dir = dstDir.createDirectory(file.getName());
                if (dir == null) return false;
                if (!copyTreeSaf(context, file, dir, rel, counter)) return false;
            }
            else {
                if (counter.stopped(rel)) return false;
                DocumentFile target = dstDir.findFile(file.getName());
                if (target == null) {
                    String mime = file.getName().toLowerCase().endsWith(".exe") ? "application/octet-stream" : "application/octet-stream";
                    target = dstDir.createFile(mime, file.getName());
                }
                if (target == null) return false;
                if (!streamOut(context, file, target.getUri())) return false;
                counter.add(rel, file.length());
            }
        }
        return true;
    }

    private static boolean streamOut(Context context, File src, Uri dst) {
        try (FileInputStream in = new FileInputStream(src);
             OutputStream out = context.getContentResolver().openOutputStream(dst, "wt")) {
            if (out == null) return false;
            byte[] buf = new byte[128 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
            return true;
        }
        catch (Exception e) {
            return false;
        }
    }

    private static final class Counter {
        private final int filesTotal;
        private final long bytesTotal;
        private final Progress progress;
        private int filesDone;
        private long bytesDone;
        private boolean cancelled;

        Counter(int filesTotal, long bytesTotal, Progress progress) {
            this.filesTotal = filesTotal;
            this.bytesTotal = bytesTotal;
            this.progress = progress;
        }

        boolean stopped(String rel) {
            if (cancelled) return true;
            if (progress != null && !progress.onProgress(rel, filesDone, filesTotal, bytesDone, bytesTotal)) {
                cancelled = true;
                return true;
            }
            return false;
        }

        void add(String rel, long bytes) {
            filesDone++;
            bytesDone += bytes;
            if (progress != null) progress.onProgress(rel, filesDone, filesTotal, bytesDone, bytesTotal);
        }
    }
}