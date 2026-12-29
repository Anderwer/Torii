package com.winlator.torii;

import android.system.Os;
import android.util.Log;

import com.winlator.core.FileUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Majiro 汉化补丁（#86《喜欢我的话就要说出来！》）启动前补全 {@code suki_cn} 数据目录。
 *
 * <p>汉化入口 {@code suki_cn.dll} 的 DllMain 会无条件检查相对路径
 * {@code suki_cn\filters\{VSFilter.dll,LAVVideo.ax,LAVAudio.ax,LAVSplitter.ax}}，
 * 并从 {@code suki_cn\data.pk2} 读取字体/资源；活动 {@code suki_cn} 缺文件时弹出
 * 「DirectShow解码器组件加载失败」并无法进入中文。汉化补丁分发常把完整文件留在备份目录
 * （如 {@code 汉化补丁备份\suki_cn}），活动目录只剩部分字幕文件。
 *
 * <p>做法：识别游戏目录或启动 exe 旁的 {@code suki_cn.dll}，浅层寻找同时含
 * {@code data.pk2} 与 {@code filters} 的备份 {@code suki_cn} 目录，把其中文件逐层补到活动
 * {@code suki_cn}：只填目标不存在或长度为 0 的文件，不覆盖已有非空文件，绝不删除文件；
 * 优先同文件系统硬链接，失败回退复制；重复启动幂等。
 */
public final class ToriiMajiroCompat {
    private static final String TAG = "ToriiMajiro";
    private static final String SUKI_DLL = "suki_cn.dll";
    private static final String SUKI_DIR = "suki_cn";
    private static final String DATA_PK2 = "data.pk2";
    private static final String FILTERS_DIR = "filters";
    private static final int MAX_SCAN_DEPTH = 3;

    private ToriiMajiroCompat() {}

    /**
     * 启动前补全缺失的 {@code suki_cn} 文件。
     *
     * @return 本次补齐的文件数（未识别、已齐全或失败时返回 0）。
     */
    public static int prepare(File gameDir, File launchExe) {
        if (gameDir == null || !gameDir.isDirectory()) return 0;
        try {
            if (!hasSukiDll(gameDir, launchExe)) return 0;
            File activeDir = findChildDir(gameDir, SUKI_DIR);
            File targetDir = activeDir != null ? activeDir : new File(gameDir, SUKI_DIR);
            List<File> backups = new ArrayList<>();
            collectBackupDirs(gameDir, targetDir.getAbsolutePath(), 0, backups);
            if (backups.isEmpty()) return 0;
            int restored = 0;
            for (File backup : backups) {
                int count = restoreTree(backup, targetDir, "");
                if (count > 0) {
                    restored += count;
                    Log.i(TAG, "restored " + count + " file(s) from "
                        + relativePath(gameDir, backup));
                }
            }
            return restored;
        }
        catch (Throwable t) {
            Log.w(TAG, "prepare failed: " + t);
            return 0;
        }
    }

    private static boolean hasSukiDll(File gameDir, File launchExe) {
        if (ToriiCompatAssets.findFile(gameDir, SUKI_DLL) != null) return true;
        if (launchExe == null) return false;
        File parent = launchExe.getParentFile();
        if (parent == null || parent.equals(gameDir)) return false;
        return ToriiCompatAssets.findFile(parent, SUKI_DLL) != null;
    }

    private static File findChildDir(File dir, String name) {
        File[] files = dir.listFiles();
        if (files == null) return null;
        File caseInsensitive = null;
        for (File f : files) {
            if (!f.isDirectory()) continue;
            if (f.getName().equals(name)) return f;
            if (caseInsensitive == null && f.getName().equalsIgnoreCase(name)) {
                caseInsensitive = f;
            }
        }
        return caseInsensitive;
    }

    /** 浅层扫描 gameDir（最多 3 层）下名为 suki_cn 且含 data.pk2 与 filters 的备份目录。 */
    private static void collectBackupDirs(File dir, String activePath, int depth, List<File> out) {
        if (depth >= MAX_SCAN_DEPTH) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (!child.isDirectory()) continue;
            int childDepth = depth + 1;
            if (child.getName().equalsIgnoreCase(SUKI_DIR)) {
                if (childDepth <= MAX_SCAN_DEPTH
                    && !child.getAbsolutePath().equals(activePath)
                    && isBackupSukiDir(child)) {
                    out.add(child);
                }
                // 不进入任何 suki_cn 目录内部，避免把活动目录当备份或扫描大资源树。
                continue;
            }
            if (childDepth < MAX_SCAN_DEPTH) {
                collectBackupDirs(child, activePath, childDepth, out);
            }
        }
    }

    private static boolean isBackupSukiDir(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return false;
        boolean hasData = false;
        boolean hasFilters = false;
        for (File f : files) {
            String name = f.getName();
            if (f.isFile() && f.length() > 0 && name.equalsIgnoreCase(DATA_PK2)) {
                hasData = true;
            }
            else if (f.isDirectory() && name.equalsIgnoreCase(FILTERS_DIR)) {
                hasFilters = true;
            }
        }
        return hasData && hasFilters;
    }

    private static int restoreTree(File srcDir, File targetRoot, String relPrefix) {
        File[] files = srcDir.listFiles();
        if (files == null) return 0;
        int count = 0;
        for (File src : files) {
            String rel = relPrefix.isEmpty() ? src.getName() : relPrefix + "/" + src.getName();
            if (src.isDirectory()) {
                count += restoreTree(src, targetRoot, rel);
                continue;
            }
            if (!src.isFile() || src.length() <= 0) continue;
            File target = new File(targetRoot, rel);
            if (target.isDirectory()) continue;
            if (target.exists() && target.length() > 0) continue;
            if (restoreFile(src, target)) count++;
        }
        return count;
    }

    private static boolean restoreFile(File src, File target) {
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory()) {
            return false;
        }
        boolean ok;
        if (target.exists()) {
            // 长度为 0 的占位文件直接用源内容覆盖，不删除目标。
            ok = FileUtils.copy(src, target);
        }
        else {
            try {
                Os.link(src.getAbsolutePath(), target.getAbsolutePath());
                ok = true;
            }
            catch (Throwable t) {
                ok = FileUtils.copy(src, target);
            }
        }
        return ok && target.isFile() && target.length() > 0;
    }

    private static String relativePath(File base, File file) {
        String basePath = base.getAbsolutePath();
        String path = file.getAbsolutePath();
        if (path.startsWith(basePath)) {
            int start = basePath.length();
            if (start < path.length()
                && (path.charAt(start) == '/' || path.charAt(start) == File.separatorChar)) {
                start++;
            }
            if (start <= path.length()) {
                return path.substring(start).replace(File.separatorChar, '/');
            }
        }
        return file.getName();
    }
}
