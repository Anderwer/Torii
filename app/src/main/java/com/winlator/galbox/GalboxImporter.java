package com.winlator.galbox;

import android.content.Context;
import android.net.Uri;

import androidx.documentfile.provider.DocumentFile;

import com.winlator.container.Container;
import com.winlator.core.FileUtils;
import com.winlator.win32.PEParser;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 把外部目录里的 PC 游戏导入到容器 C 盘。
 *
 * <p>流程：扫描 exe 候选 → 用户选定 → 复制整棵目录树到
 * {@code C:\Galgame\<名字>} → 写 .desktop 登记。
 *
 * <p>复制优先走真实文件路径（{@link File#renameTo} 不可用时的同分区拷贝），
 * 拿不到真实路径时才退回 SAF 流式读取。
 */
public final class GalboxImporter {

    /** 进度回调，全部在后台线程触发，UI 层自行切主线程。 */
    public interface Progress {
        /**
         * @param currentFile 当前正在复制的文件（相对路径）
         * @param filesDone   已复制文件数
         * @param filesTotal  总文件数
         * @param bytesDone   已复制字节
         * @param bytesTotal  总字节
         * @return 返回 false 表示用户取消
         */
        boolean onProgress(String currentFile, int filesDone, int filesTotal, long bytesDone, long bytesTotal);
    }

    public static final class Result {
        public final boolean ok;
        public final boolean cancelled;
        public final String message;

        Result(boolean ok, boolean cancelled, String message) {
            this.ok = ok;
            this.cancelled = cancelled;
            this.message = message;
        }

        static Result ok() { return new Result(true, false, ""); }
        static Result fail(String msg) { return new Result(false, false, msg); }
        static Result cancelled() { return new Result(false, true, "cancelled"); }
    }

    /** 扫描结果。 */
    public static final class Scan {
        public final File directory;
        public final Uri treeUri;
        public final List<GalboxLibrary.ExeCandidate> candidates;
        public final String suggestedTitle;
        public final String productName;

        Scan(File directory, Uri treeUri, List<GalboxLibrary.ExeCandidate> candidates,
             String suggestedTitle, String productName) {
            this.directory = directory;
            this.treeUri = treeUri;
            this.candidates = candidates;
            this.suggestedTitle = suggestedTitle;
            this.productName = productName;
        }

        public boolean isEmpty() {
            return candidates == null || candidates.isEmpty();
        }
    }

    private GalboxImporter() {}

    // ------------------------------------------------------------------ 扫描

    /** 扫描一个真实路径目录。 */
    public static Scan scanDirectory(File dir) {
        if (dir == null || !dir.isDirectory()) {
            return new Scan(dir, null, new ArrayList<GalboxLibrary.ExeCandidate>(), "", "");
        }
        String title = dir.getName();
        List<GalboxLibrary.ExeCandidate> candidates = GalboxLibrary.findExeCandidates(dir, title);
        String product = "";
        if (!candidates.isEmpty()) {
            try {
                PEParser.FileVersionInfo info = PEParser.getFileVersionInfo(candidates.get(0).file);
                if (info != null) {
                    if (info.ProductName != null && !info.ProductName.trim().isEmpty()) product = info.ProductName.trim();
                    else if (info.FileDescription != null && !info.FileDescription.trim().isEmpty()) product = info.FileDescription.trim();
                }
            }
            catch (Throwable ignored) {}
        }
        return new Scan(dir, null, candidates, title, product);
    }

    /**
     * 把 SAF tree URI 尽量转成真实路径；转不了就返回一个基于 DocumentFile 的伪扫描。
     */
    public static Scan scanTree(Context context, Uri treeUri) {
        File real = safeResolvePath(context, treeUri);
        if (real != null && real.isDirectory()) {
            Scan scan = scanDirectory(real);
            return new Scan(scan.directory, treeUri, scan.candidates, scan.suggestedTitle, scan.productName);
        }

        // 退回 SAF：只列根层 exe
        List<GalboxLibrary.ExeCandidate> candidates = new ArrayList<>();
        String title = "";
        DocumentFile root = DocumentFile.fromTreeUri(context, treeUri);
        if (root != null) {
            title = root.getName() == null ? "" : root.getName();
            DocumentFile[] children = root.listFiles();
            List<DocumentFile> exes = new ArrayList<>();
            for (DocumentFile child : children) {
                String n = child.getName();
                if (n != null && n.toLowerCase(Locale.ROOT).endsWith(".exe")) exes.add(child);
            }
            for (DocumentFile exe : exes) {
                candidates.add(GalboxLibrary.ExeCandidate.fromDocumentFile(exe, exe.getName(), exe.length()));
            }
        }
        return new Scan(null, treeUri, candidates, title, "");
    }

    // ------------------------------------------------------------------ 安装

    /**
     * 正式导入。必须在后台线程调用。
     *
     * @param srcDir  源目录（真实路径，可为 null 表示走 treeUri）
     * @param treeUri 源目录的 SAF URI（srcDir 为 null 时使用）
     * @param name    游戏名，同时是 C 盘目录名
     * @param exeRel  exe 相对源目录的路径
     */
    public static Result install(Context context, Container container, File srcDir, Uri treeUri,
                                 String name, String exeRel, Progress progress) {
        name = sanitize(name);
        if (name.isEmpty()) return Result.fail("empty_name");

        File dstRoot = GalboxLibrary.gameDir(container, name);
        File gamesRoot = GalboxLibrary.gamesRoot(container);
        if (!gamesRoot.isDirectory() && !gamesRoot.mkdirs()) return Result.fail("mkdir_failed");
        if (dstRoot.exists() && !FileUtils.delete(dstRoot)) return Result.fail("target_busy");

        long[] total = srcDir != null ? GalboxLibrary.measure(srcDir) : measureTree(context, treeUri);
        CopyCounter counter = new CopyCounter(total[0], total[1], progress);

        boolean ok;
        if (srcDir != null) {
            ok = copyTree(srcDir, dstRoot, "", counter);
        }
        else {
            ok = copyTreeSaf(context, treeUri, dstRoot, "", counter);
        }

        if (counter.cancelled) {
            FileUtils.delete(dstRoot);
            return Result.cancelled();
        }
        if (!ok) {
            FileUtils.delete(dstRoot);
            return Result.fail("copy_failed");
        }

        File iconFile = resolveIcon(dstRoot, name);
        if (!GalboxLibrary.register(container, name, exeRel, iconFile)) {
            FileUtils.delete(dstRoot);
            return Result.fail("register_failed");
        }
        return Result.ok();
    }

    /** 删除已导入的游戏目录（导出完成后清理用）。 */
    public static void deleteGameFiles(Container container, String name) {
        FileUtils.delete(GalboxLibrary.gameDir(container, name));
    }

    // ------------------------------------------------------------------ 复制

    private static boolean copyTree(File srcDir, File dstDir, String relPrefix, CopyCounter counter) {
        if (!dstDir.isDirectory() && !dstDir.mkdirs()) return false;
        File[] files = srcDir.listFiles();
        if (files == null) return false;

        for (int i = 0; i < files.length; i++) {
            File file = files[i];
            String rel = relPrefix.isEmpty() ? file.getName() : relPrefix + "/" + file.getName();
            File target = new File(dstDir, file.getName());

            if (file.isDirectory()) {
                if (!copyTree(file, target, rel, counter)) return false;
            }
            else {
                if (counter.stopped(rel)) return false;
                // 权限必须跟 ContainerManager.duplicateContainer 保持一致（0771）：
                // 从 SAF/外部路径复制过来的文件默认是 0600，Wine 里部分程序
                // （例如自带自解压 loader 的启动器）会因不可执行而直接退出。
                if (!FileUtils.copy(file, target, f -> FileUtils.chmod(f, 0771))) return false;
                counter.add(rel, file.length());
            }
        }
        return true;
    }

    private static boolean copyTreeSaf(Context context, Uri treeUri, File dstDir, String relPrefix, CopyCounter counter) {
        if (!dstDir.isDirectory() && !dstDir.mkdirs()) return false;
        DocumentFile dir = relPrefix.isEmpty()
                ? DocumentFile.fromTreeUri(context, treeUri)
                : resolveChild(context, treeUri, relPrefix);
        if (dir == null) return false;

        DocumentFile[] files = dir.listFiles();
        for (DocumentFile file : files) {
            String n = file.getName();
            if (n == null) continue;
            String rel = relPrefix.isEmpty() ? n : relPrefix + "/" + n;
            File target = new File(dstDir, n);

            if (file.isDirectory()) {
                if (!copyTreeSaf(context, treeUri, target, rel, counter)) return false;
            }
            else {
                if (counter.stopped(rel)) return false;
                if (!streamCopy(context, file.getUri(), target)) return false;
                FileUtils.chmod(target, 0771);
                counter.add(rel, file.length());
            }
        }
        return true;
    }

    /** 按相对路径把 SAF tree 逐段解析成子目录。 */
    private static DocumentFile resolveChild(Context context, Uri treeUri, String relPath) {
        DocumentFile current = DocumentFile.fromTreeUri(context, treeUri);
        String[] parts = relPath.split("/");
        for (String part : parts) {
            if (current == null) return null;
            current = current.findFile(part);
        }
        return current;
    }

    private static boolean streamCopy(Context context, Uri uri, File target) {
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) return false;
        try (InputStream in = context.getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(target)) {
            if (in == null) return false;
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

    private static long[] measureTree(Context context, Uri treeUri) {
        long[] out = new long[]{0, 0};
        DocumentFile root = DocumentFile.fromTreeUri(context, treeUri);
        if (root != null) measureDocument(root, out);
        return out;
    }

    private static void measureDocument(DocumentFile dir, long[] out) {
        DocumentFile[] files = dir.listFiles();
        for (DocumentFile file : files) {
            if (file.isDirectory()) measureDocument(file, out);
            else {
                out[0]++;
                out[1] += file.length();
            }
        }
    }

    // ------------------------------------------------------------------ 杂项

    /** 找一个能作封面的图片：优先同目录 .ico / logo.* / package.*，否则 null。 */
    private static File resolveIcon(File gameDir, String name) {
        String[] preferred = {"icon.ico", "logo.ico", "icon.png", "logo.png", "package.jpg", "package.png", "cover.jpg", "cover.png"};
        for (String p : preferred) {
            File f = new File(gameDir, p);
            if (f.isFile() && f.length() > 0 && f.length() < 4 * 1024 * 1024) return f;
        }
        File[] files = gameDir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (!f.isFile()) continue;
                String n = f.getName().toLowerCase(Locale.ROOT);
                if ((n.endsWith(".ico") || n.endsWith(".png") || n.endsWith(".jpg"))
                        && f.length() > 0 && f.length() < 4 * 1024 * 1024) {
                    return f;
                }
            }
        }
        return null;
    }

    private static File safeResolvePath(Context context, Uri uri) {
        try {
            String path = FileUtils.getFilePathFromUri(uri);
            if (path == null || path.isEmpty()) return null;
            File file = new File(path);
            return file.isDirectory() ? file : null;
        }
        catch (Throwable t) {
            return null;
        }
    }

    static String sanitize(String name) {
        if (name == null) return "";
        return name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
    }

    /** 累计进度与取消标记。 */
    private static final class CopyCounter {
        private final int filesTotal;
        private final long bytesTotal;
        private final Progress progress;
        private int filesDone;
        private long bytesDone;
        private boolean cancelled;

        CopyCounter(long filesTotal, long bytesTotal, Progress progress) {
            this.filesTotal = (int) filesTotal;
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