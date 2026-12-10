package com.winlator.torii;

import android.content.Context;
import android.util.Log;

import com.winlator.container.Container;
import com.winlator.core.FileUtils;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 把一张 パッケージ版 的 ISO 直接「装」成能玩的游戏。
 *
 * <p>这类光盘的结构是给安装器用的，不是给直接运行用的：
 *
 * <pre>
 * setup.exe          ← .NET 安装器，Wine 里没 .NET 跑不起来
 * Input/             ← 主程序 + 数据（.pfs 之类）
 * system/ scenario/  ← 运行时脚本，必须和主程序同级
 * </pre>
 *
 * <p>安装器做的事其实就三件：把 {@code Input/} 里的东西平铺到安装目录、把 {@code system/} 等
 * 兄弟目录留在同一层、写注册表和快捷方式。前两件在 Torii 里完全可以自己做，第三件由
 * {@link ToriiLibrary#register} 负责。所以「一键安装」= 解 ISO + 平铺 + 登记。
 *
 * <p>平铺规则只看一件事：**挑出来的主程序在哪个子目录里，就把那个子目录的内容整体上提到根**。
 * 不写死 {@code Input} 这个名字 —— 同一个引擎的盘，有的叫 {@code Input}，有的叫 {@code data}。
 */
public final class ToriiIsoInstaller {
    private static final String TAG = "ToriiIsoInstall";

    public interface Progress {
        /** @return false 表示取消。 */
        boolean onProgress(String file, int filesDone, int filesTotal, long bytesDone, long bytesTotal);
    }

    public static final class Result {
        public final boolean ok;
        public final boolean cancelled;
        public final String error;
        public final String exeRel;

        private Result(boolean ok, boolean cancelled, String error, String exeRel) {
            this.ok = ok;
            this.cancelled = cancelled;
            this.error = error;
            this.exeRel = exeRel;
        }

        static Result ok(String exeRel) { return new Result(true, false, null, exeRel); }
        static Result cancelled() { return new Result(false, true, null, null); }
        static Result fail(String error) { return new Result(false, false, error, null); }
    }

    private ToriiIsoInstaller() {}

    /** 解包 → 平铺 → 登记成游戏。必须在后台线程调用。 */
    public static Result install(Context context, Container container, File iso, String name, Progress progress) {
        if (iso == null || !iso.isFile()) return Result.fail("no_image");
        String title = ToriiImporter.sanitize(name);
        if (title.isEmpty()) title = "game";

        File dstRoot = ToriiLibrary.gameDir(container, title);
        File gamesRoot = ToriiLibrary.gamesRoot(container);
        if (!gamesRoot.isDirectory() && !gamesRoot.mkdirs()) return Result.fail("mkdir_failed");
        if (dstRoot.exists() && !FileUtils.delete(dstRoot)) return Result.fail("target_busy");
        if (!dstRoot.mkdirs()) return Result.fail("mkdir_failed");

        List<ToriiIso.Entry> entries;
        try {
            entries = ToriiIso.open(iso).list();
        }
        catch (IOException e) {
            Log.w(TAG, "open failed: " + e);
            FileUtils.delete(dstRoot);
            return Result.fail("bad_image");
        }
        if (entries.isEmpty()) {
            FileUtils.delete(dstRoot);
            return Result.fail("empty_image");
        }

        ToriiIso image;
        try {
            image = ToriiIso.open(iso);
        }
        catch (IOException e) {
            FileUtils.delete(dstRoot);
            return Result.fail("bad_image");
        }

        List<ToriiIso.Entry> files = new ArrayList<>();
        long totalBytes = 0;
        for (ToriiIso.Entry entry : entries) {
            if (entry.directory) continue;
            files.add(entry);
            totalBytes += Math.max(0, entry.size);
        }
        if (files.isEmpty()) {
            FileUtils.delete(dstRoot);
            return Result.fail("empty_image");
        }

        long written = 0;
        int done = 0;
        for (ToriiIso.Entry entry : files) {
            if (progress != null && !progress.onProgress(entry.path, done, files.size(), written, totalBytes)) {
                FileUtils.delete(dstRoot);
                return Result.cancelled();
            }
            File target = new File(dstRoot, entry.path);
            try {
                image.extract(entry, target);
            }
            catch (IOException e) {
                Log.w(TAG, "extract failed: " + entry.path + " " + e);
                FileUtils.delete(dstRoot);
                return Result.fail("extract_failed:" + entry.path);
            }
            done++;
            written += Math.max(0, entry.size);
        }

        // 平铺：主程序在子目录里就把那一层提到根，和安装器装完的布局一致
        List<ToriiLibrary.ExeCandidate> candidates = ToriiLibrary.findExeCandidates(dstRoot, title);
        if (candidates.isEmpty()) {
            FileUtils.delete(dstRoot);
            return Result.fail("no_exe");
        }
        ToriiLibrary.ExeCandidate first = candidates.get(0);
        int slash = first.relativePath.indexOf('/');
        if (slash > 0) {
            String topDir = first.relativePath.substring(0, slash);
            File nested = new File(dstRoot, topDir);
            if (nested.isDirectory() && mergeInto(nested, dstRoot)) {
                FileUtils.delete(nested);
                candidates = ToriiLibrary.findExeCandidates(dstRoot, title);
                if (candidates.isEmpty()) {
                    FileUtils.delete(dstRoot);
                    return Result.fail("no_exe");
                }
                first = candidates.get(0);
            }
        }

        repairSplitArchives(dstRoot);

        File icon = ToriiImporter.resolveIcon(dstRoot, title);
        if (!ToriiLibrary.register(container, title, first.relativePath, icon)) {
            FileUtils.delete(dstRoot);
            return Result.fail("register_failed");
        }
        Log.i(TAG, "installed " + title + " exe=" + first.relativePath);
        return Result.ok(first.relativePath);
    }

    /** 分卷包常见的扩展名。 */
    private static final String[] SPLIT_ARCHIVE_EXTS = {"pfs", "pac", "pak", "arc", "dat", "bin", "mpk", "ypf"};
    private static final java.util.regex.Pattern SPLIT_PART =
        java.util.regex.Pattern.compile("^(.+)\\.(\\d{3})$");

    /**
     * 修复被 8.3 文件名毁掉的分卷包。
     *
     * <p>只带 ISO9660 主记录（没有 Joliet / Rock Ridge）的盘，文件名会被压成 8.3，
     * {@code WitchParade.pfs.000} 只能存成 {@code WITCHPAR.000}。引擎按
     * 「主包名 + .000」去找分卷，找不到就报 {@code main.iet} 缺失 —— 看起来像文件丢了，
     * 其实是分卷没认出来。
     *
     * <p>规则：{@code NAME.000} 这种三位数字结尾、且同目录存在 {@code NAME.<归档扩展名>} 的，
     * 改回 {@code NAME.<扩展名>.000}。只改名不动内容，匹配全部忽略大小写。
     */
    private static void repairSplitArchives(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return;

        java.util.Map<String, File> archives = new java.util.HashMap<>();
        for (File file : files) {
            if (!file.isFile()) continue;
            String lower = file.getName().toLowerCase(java.util.Locale.ROOT);
            for (String ext : SPLIT_ARCHIVE_EXTS) {
                if (lower.endsWith("." + ext)) {
                    archives.put(lower.substring(0, lower.length() - ext.length() - 1), file);
                    break;
                }
            }
        }
        if (archives.isEmpty()) return;

        for (File file : files) {
            if (!file.isFile()) continue;
            java.util.regex.Matcher m = SPLIT_PART.matcher(file.getName());
            if (!m.matches()) continue;
            File base = archives.get(m.group(1).toLowerCase(java.util.Locale.ROOT));
            if (base == null) continue;
            File target = new File(dir, base.getName() + "." + m.group(2));
            if (target.exists()) continue;
            if (file.renameTo(target)) Log.i(TAG, "split volume renamed: " + file.getName() + " -> " + target.getName());
        }
    }

    /** 把 {@code src} 下的内容递归并进 {@code dst}，同名文件以 src 为准。 */
    private static boolean mergeInto(File src, File dst) {
        File[] children = src.listFiles();
        if (children == null) return false;
        for (File child : children) {
            File target = new File(dst, child.getName());
            if (child.isDirectory()) {
                if (!target.isDirectory() && !target.mkdirs()) return false;
                if (!mergeInto(child, target)) return false;
            }
            else {
                File parent = target.getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) return false;
                //noinspection ResultOfMethodCallIgnored
                target.delete();
                if (!child.renameTo(target)) return false;
            }
        }
        return true;
    }

    /** ISO 文件名 → 游戏名：去掉扩展名，去掉外层方括号里的编号。 */
    public static String titleFromIsoName(String fileName) {
        if (fileName == null) return "game";
        String name = fileName;
        int dot = name.lastIndexOf('.');
        if (dot > 0) name = name.substring(0, dot);
        name = name.replaceAll("^\\[[^\\]]*\\]\\s*", "").trim();
        return name.isEmpty() ? "game" : name;
    }
}