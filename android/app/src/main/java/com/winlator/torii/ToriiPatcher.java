package com.winlator.torii;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import androidx.documentfile.provider.DocumentFile;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 把汉化补丁（一堆要覆盖进游戏目录的文件）打进已经导入的游戏里。
 *
 * <p>导入会把整个游戏目录复制进容器的 {@code C:\Galgame\<名字>}，那边的路径在 Android 侧
 * 摸不到，用户没有「把补丁文件夹拖进去」的通道。这里补上：选一个文件夹或一个 zip，按目录结构
 * 覆盖进游戏目录，同名文件替换、新文件新增。
 *
 * <p>两种输入都先过一遍 {@link #unwrap}：补丁包外面常套一层「游戏名 + 汉化补丁」之类的目录，
 * 不剥掉的话文件会被塞进游戏目录下的一个子目录里，引擎根本读不到。
 */
public final class ToriiPatcher {
    private static final String TAG = "ToriiPatch";
    private static final int MAX_UNWRAP = 4;

    public interface Progress {
        /** @return false 表示取消。 */
        boolean onProgress(String rel, int filesDone, int filesTotal, long bytesDone, long bytesTotal);
    }

    public static final class Result {
        public final int copied;
        public final int skipped;
        public final boolean cancelled;
        public final String error;

        private Result(int copied, int skipped, boolean cancelled, String error) {
            this.copied = copied;
            this.skipped = skipped;
            this.cancelled = cancelled;
            this.error = error;
        }

        static Result ok(int copied, int skipped) { return new Result(copied, skipped, false, null); }
        static Result cancelled(int copied) { return new Result(copied, 0, true, null); }
        static Result fail(String error) { return new Result(0, 0, false, error); }
    }

    private ToriiPatcher() {}

    // ------------------------------------------------------------------ 目录

    /** 真实路径目录 → 游戏目录。 */
    public static Result applyDirectory(File srcDir, File gameDir, Progress progress) {
        if (srcDir == null || !srcDir.isDirectory()) return Result.fail("no_source");
        if (gameDir == null) return Result.fail("no_target");

        File root = unwrap(srcDir);
        List<File> files = new ArrayList<>();
        long[] bytes = new long[1];
        collectFiles(root, files, bytes);
        if (files.isEmpty()) return Result.fail("empty");

        int done = 0;
        long wrote = 0;
        List<String> written = new ArrayList<>();
        for (File file : files) {
            String rel = relative(root, file);
            if (progress != null && !progress.onProgress(rel, done, files.size(), wrote, bytes[0])) {
                return Result.cancelled(done);
            }
            File target = new File(gameDir, rel);
            if (!copyFile(file, target)) return Result.fail("copy_failed:" + rel);
            written.add(rel);
            done++;
            wrote += file.length();
        }
        Log.i(TAG, "patched " + done + " file(s) from " + root);
        writeReport(gameDir, written);
        flattenWrappers(gameDir);
        return Result.ok(done, 0);
    }

    /** 把这次写入的路径记到 /sdcard/torii_patch_last.txt，出问题时能直接看落点对不对。 */
    private static void writeReport(File gameDir, List<String> rels) {
        try {
            File report = new File(android.os.Environment.getExternalStorageDirectory(), "torii_patch_last.txt");
            StringBuilder sb = new StringBuilder();
            sb.append("target: ").append(gameDir).append('\n');
            sb.append("files: ").append(rels.size()).append('\n');
            int limit = Math.min(rels.size(), 400);
            for (int i = 0; i < limit; i++) sb.append(rels.get(i)).append('\n');
            if (rels.size() > limit) sb.append("... (").append(rels.size() - limit).append(" more)\n");
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(report)) {
                out.write(sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        }
        catch (Exception e) {
            Log.w(TAG, "report failed: " + e);
        }
    }

    /**
     * 补救「补丁外面还套了一层」的情况。
     *
     * <p>用户选到补丁的上层目录时，文件会落进 {@code <游戏>/<壳名>/system/...}，
     * 引擎按相对路径找不到，等于白打 —— 表现就是「补丁打完了还是日文」。
     *
     * <p>判定一个子目录是壳：它下面有 {@code system} / {@code scenario} / {@code font}
     * 其中之一，且自己不含任何 exe（真游戏目录一定有 exe，壳不会有）。命中就把它的内容
     * 整体提到游戏根，然后删掉空壳。
     */
    private static void flattenWrappers(File gameDir) {
        File[] children = gameDir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (!child.isDirectory() || !looksLikePatchRoot(child)) continue;
            if (!mergeInto(child, gameDir)) continue;
            deleteTree(child);
            Log.i(TAG, "patch wrapper flattened: " + child.getName());
        }
    }

    private static boolean looksLikePatchRoot(File dir) {
        boolean hasKnownDir = false;
        File[] children = dir.listFiles();
        if (children == null) return false;
        for (File child : children) {
            String name = child.getName().toLowerCase(java.util.Locale.ROOT);
            if (child.isDirectory()) {
                if (name.equals("system") || name.equals("scenario") || name.equals("font")) hasKnownDir = true;
            }
            else if (name.endsWith(".exe")) return false;
        }
        return hasKnownDir;
    }

    /** 把 {@code src} 下的内容递归并进 {@code dst}，同名以 src 为准。 */
    private static boolean mergeInto(File src, File dst) {
        File[] children = src.listFiles();
        if (children == null) return false;
        for (File child : children) {
            File target = new File(dst, child.getName());
            if (child.isDirectory()) {
                if (!target.isDirectory() && !target.mkdirs()) return false;
                if (!mergeInto(child, target)) return false;
            }
            else if (!copyFile(child, target)) return false;
        }
        return true;
    }

    private static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    /** SAF 目录树 → 游戏目录。 */
    public static Result applyTree(Context context, Uri treeUri, File gameDir, Progress progress) {
        DocumentFile root = DocumentFile.fromTreeUri(context, treeUri);
        if (root == null || !root.isDirectory()) return Result.fail("no_source");
        if (gameDir == null) return Result.fail("no_target");

        int guard = 0;
        while (guard++ < MAX_UNWRAP) {
            DocumentFile only = onlyChildDirectory(root);
            if (only == null) break;
            root = only;
        }

        List<DocumentFile> files = new ArrayList<>();
        List<String> rels = new ArrayList<>();
        long[] bytes = new long[1];
        collectDocuments(root, "", files, rels, bytes);
        if (files.isEmpty()) return Result.fail("empty");

        int done = 0;
        long wrote = 0;
        for (int i = 0; i < files.size(); i++) {
            if (progress != null && !progress.onProgress(rels.get(i), done, files.size(), wrote, bytes[0])) {
                return Result.cancelled(done);
            }
            File target = new File(gameDir, rels.get(i));
            if (!copyDocument(context, files.get(i), target)) return Result.fail("copy_failed:" + rels.get(i));
            done++;
            wrote += files.get(i).length();
        }
        Log.i(TAG, "patched " + done + " file(s) via SAF");
        writeReport(gameDir, rels);
        flattenWrappers(gameDir);
        return Result.ok(done, 0);
    }

    // ------------------------------------------------------------------ zip

    /** zip 文件 → 游戏目录。zip 目录结构里的外层壳同样会剥掉。 */
    public static Result applyZip(File zipFile, File gameDir, Progress progress) {
        if (zipFile == null || !zipFile.isFile()) return Result.fail("no_source");
        if (gameDir == null) return Result.fail("no_target");

        try (ZipFile zip = new ZipFile(zipFile)) {
            List<ZipEntry> entries = new ArrayList<>();
            long[] bytes = new long[1];
            String prefix = commonTopDirectory(zip);
            Enumeration<? extends ZipEntry> it = zip.entries();
            while (it.hasMoreElements()) {
                ZipEntry entry = it.nextElement();
                if (entry.isDirectory()) continue;
                String name = stripPrefix(entry.getName(), prefix);
                if (name.isEmpty() || name.contains("../")) continue;
                entries.add(entry);
                bytes[0] += Math.max(0, entry.getSize());
            }
            if (entries.isEmpty()) return Result.fail("empty");

            int done = 0;
            long wrote = 0;
            List<String> written = new ArrayList<>();
            for (ZipEntry entry : entries) {
                String rel = stripPrefix(entry.getName(), prefix);
                if (progress != null && !progress.onProgress(rel, done, entries.size(), wrote, bytes[0])) {
                    return Result.cancelled(done);
                }
                if (!extractEntry(zip, entry, new File(gameDir, rel))) return Result.fail("copy_failed:" + rel);
                written.add(rel);
                done++;
                wrote += Math.max(0, entry.getSize());
            }
            Log.i(TAG, "patched " + done + " file(s) from " + zipFile.getName());
            writeReport(gameDir, written);
            flattenWrappers(gameDir);
            return Result.ok(done, 0);
        }
        catch (IOException e) {
            Log.w(TAG, "zip failed: " + e);
            return Result.fail("zip_error");
        }
    }

    private static boolean extractEntry(ZipFile zip, ZipEntry entry, File target) {
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) return false;
        File tmp = new File(target.getPath() + ".part");
        try (InputStream in = new BufferedInputStream(zip.getInputStream(entry));
             BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(tmp))) {
            copyStream(in, out);
        }
        catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return false;
        }
        //noinspection ResultOfMethodCallIgnored
        target.delete();
        return tmp.renameTo(target);
    }

    /** 所有条目共用同一个顶层目录时返回它（带结尾斜杠），否则返回空串。 */
    private static String commonTopDirectory(ZipFile zip) {
        String common = null;
        Enumeration<? extends ZipEntry> it = zip.entries();
        while (it.hasMoreElements()) {
            ZipEntry entry = it.nextElement();
            if (entry.isDirectory()) continue;
            String name = entry.getName().replace('\\', '/');
            int slash = name.indexOf('/');
            String top = slash > 0 ? name.substring(0, slash + 1) : "";
            if (top.isEmpty()) return "";
            if (common == null) common = top;
            else if (!common.equals(top)) return "";
        }
        return common == null ? "" : common;
    }

    private static String stripPrefix(String name, String prefix) {
        String normalized = name.replace('\\', '/');
        if (!prefix.isEmpty() && normalized.startsWith(prefix)) return normalized.substring(prefix.length());
        return normalized;
    }

    // ------------------------------------------------------------------ 杂项

    private static File unwrap(File srcDir) {
        File current = srcDir;
        for (int i = 0; i < MAX_UNWRAP; i++) {
            File[] children = current.listFiles();
            if (children == null) break;
            File onlyDir = null;
            boolean hasFile = false;
            for (File child : children) {
                if (child.isDirectory()) {
                    if (onlyDir != null) { onlyDir = null; hasFile = true; break; }
                    onlyDir = child;
                }
                else hasFile = true;
            }
            if (onlyDir == null || hasFile) break;
            current = onlyDir;
        }
        return current;
    }

    private static DocumentFile onlyChildDirectory(DocumentFile dir) {
        DocumentFile onlyDir = null;
        for (DocumentFile child : dir.listFiles()) {
            if (child.isDirectory()) {
                if (onlyDir != null) return null;
                onlyDir = child;
            }
            else return null;
        }
        return onlyDir;
    }

    private static void collectFiles(File dir, List<File> out, long[] bytes) {
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) collectFiles(child, out, bytes);
            else if (child.isFile()) {
                out.add(child);
                bytes[0] += child.length();
            }
        }
    }

    private static void collectDocuments(DocumentFile dir, String prefix, List<DocumentFile> out,
                                         List<String> rels, long[] bytes) {
        for (DocumentFile child : dir.listFiles()) {
            String name = child.getName();
            if (name == null) continue;
            if (child.isDirectory()) collectDocuments(child, prefix + name + "/", out, rels, bytes);
            else if (child.isFile()) {
                out.add(child);
                rels.add(prefix + name);
                bytes[0] += child.length();
            }
        }
    }

    private static String relative(File root, File file) {
        String base = root.getPath();
        String path = file.getPath();
        if (path.startsWith(base)) {
            String rel = path.substring(base.length());
            while (rel.startsWith("/") || rel.startsWith("\\")) rel = rel.substring(1);
            return rel;
        }
        return file.getName();
    }

    private static boolean copyFile(File src, File target) {
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) return false;
        File tmp = new File(target.getPath() + ".part");
        try (InputStream in = new BufferedInputStream(new java.io.FileInputStream(src));
             BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(tmp))) {
            copyStream(in, out);
        }
        catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return false;
        }
        //noinspection ResultOfMethodCallIgnored
        target.delete();
        return tmp.renameTo(target);
    }

    private static boolean copyDocument(Context context, DocumentFile src, File target) {
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) return false;
        File tmp = new File(target.getPath() + ".part");
        try (InputStream in = context.getContentResolver().openInputStream(src.getUri());
             BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(tmp))) {
            if (in == null) throw new IOException("no stream");
            copyStream(in, out);
        }
        catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return false;
        }
        //noinspection ResultOfMethodCallIgnored
        target.delete();
        return tmp.renameTo(target);
    }

    private static void copyStream(InputStream in, BufferedOutputStream out) throws IOException {
        byte[] buffer = new byte[8192];
        int len;
        while ((len = in.read(buffer)) > 0) out.write(buffer, 0, len);
    }
}
