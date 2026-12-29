package com.winlator.torii;

import android.content.Context;
import android.util.Log;

import com.winlator.core.FileUtils;
import com.winlator.torii.compat.ToriiPeFacts;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;

/**
 * Themida 保护壳 + .NET SRL d3d9 代理（#110 添いカノ为例）兼容：结构规则命中时，
 * 在 Wine 启动前临时替换 rootfs tree 的 32 位 PE builtins
 * （{@code opt/wine/lib/wine/i386-windows}）。
 *
 * <p>Torii rootfs 自带的 Wine 10.10 只有 32 位 PE builtins 里是 SSE2 编译的定制版
 * {@code user32.dll}/{@code xinput9_1_0.dll}，且 {@code win32u.dll} 的
 * {@code NtUserRegisterWindowMessage} stub 会破坏 Themida 壳；WSL 实测把非 SSE 的
 * WineHQ 10.10 {@code user32.dll}/{@code xinput9_1_0.dll}（strip 后）和仅 patch 13 字节的
 * rootfs 原 {@code win32u.dll} 放进 rootfs tree 即可让目标通过启动早期并进入标题/正文。
 * 上次实验只改了容器 prefix 的 {@code drive_c/windows/syswow64}，但 Wine 实际优先从
 * rootfs tree 加载内置 PE DLL，因此这里改 tree。
 *
 * <p>首次对目标启动时把原三文件备份到 rootfs 父目录的 {@code .torii_winefix_orig/} 并写
 * marker，再原子写入 asset 三文件；之后启动非目标游戏时若 marker 存在则恢复原三文件。
 * 目标判定不依赖游戏名：启动 exe 的 PE 节表含 Themida 特征节，且游戏目录/启动 exe
 * 所在目录存在 .NET SRL d3d9 代理（或已禁用的 {@code *.torii_srl_off} 备份）。
 * 备份/恢复前都会校验当前 tree 文件的 SHA-256 是否等于 fix 版本，避免把 fix 当成原版
 * 备份或恢复错。
 */
public final class ToriiWinePeFixCompat {
    private static final String TAG = "ToriiWinePeFix";
    private static final String ASSET_DIR = "runtimes/wine_fix_rootfs";
    private static final String TREE_REL_PATH = "opt/wine/lib/wine/i386-windows";
    private static final String BACKUP_DIR_NAME = ".torii_winefix_orig";
    private static final String MARKER_NAME = "applied";
    private static final String TEMP_SUFFIX = ".torii_tmp";

    private static final String[] NAMES = {
        "user32.dll", "xinput9_1_0.dll", "win32u.dll"
    };
    private static final long[] FIX_SIZES = {
        2513116L, 80384L, 225280L
    };
    private static final String[] FIX_SHA256 = {
        "45526df7fa28a1f03b51257472689063e20b51f567a64ba3e986f239b917f081",
        "f790ab52f7b12026488f64a450ccecabf2a3d2ea6459f622a661b56ab134e810",
        "a326ce3018d0e6cb8f8cd9af0d27d746c1e336e53a5e18da4abe5fe5b2139f5f"
    };

    private ToriiWinePeFixCompat() {}

    /** 结构规则：Themida 节 + 启动 exe 所在目录存在 .NET SRL d3d9 代理/禁用备份。 */
    public static boolean isTargetExe(File exe) {
        return isTargetExe(exe != null ? exe.getParentFile() : null, exe);
    }

    /**
     * 结构规则：Themida 节 + 游戏目录或启动 exe 所在目录存在 .NET SRL d3d9 代理
     * （{@link ToriiSrlCompat#isNetSrlProxy(File)} 为 true 或已有 {@code *.torii_srl_off}
     * 备份）。不按游戏名匹配。
     */
    public static boolean isTargetExe(File gameDir, File exe) {
        if (exe == null || !exe.isFile()) return false;
        if (!ToriiPeFacts.isThemidaProtected(exe)) return false;
        if (ToriiSrlCompat.hasSrlProxy(gameDir)) return true;
        File parent = exe.getParentFile();
        return parent != null && !parent.equals(gameDir) && ToriiSrlCompat.hasSrlProxy(parent);
    }

    /**
     * 旧 #110 入口保留，转发到通用 {@link ToriiSrlCompat#disableSrlProxy(File)}；
     * 新启动路径统一由 {@link ToriiSrlCompat#prepare(File, ToriiGameCompat.Result)}
     * 按 PE 导入 {@code mscoree.dll} 检测后调用。
     */
    public static void disableSrlProxy(File gameDir) {
        ToriiSrlCompat.disableSrlProxy(gameDir);
    }

    /**
     * 在 Wine 进程启动前同步 rootfs tree：
     * 目标游戏确保三文件为 fix 版并备份原版；非目标游戏若之前应用过则恢复原版。
     * 失败只记录日志，不影响启动。
     */
    public static synchronized void sync(Context context, File rootFsRoot, boolean needFix) {
        if (rootFsRoot == null) return;
        File treeDir = new File(rootFsRoot, TREE_REL_PATH);
        if (!treeDir.isDirectory()) {
            if (needFix) Log.w(TAG, "rootfs tree missing: " + treeDir);
            return;
        }
        File backupDir = new File(rootFsRoot.getParentFile(), BACKUP_DIR_NAME);
        File marker = new File(backupDir, MARKER_NAME);
        try {
            if (needFix) {
                if (context == null) {
                    Log.w(TAG, "context is null, skip apply");
                    return;
                }
                apply(context, rootFsRoot, treeDir, backupDir, marker);
            }
            else if (marker.isFile()) {
                restore(treeDir, backupDir, marker);
            }
        }
        catch (Throwable t) {
            Log.w(TAG, "sync failed: " + t);
        }
    }

    private static synchronized void apply(Context context, File rootFsRoot, File treeDir,
                              File backupDir, File marker) {
        if (!backupDir.isDirectory() && !backupDir.mkdirs()) {
            Log.w(TAG, "cannot create backup dir: " + backupDir);
            return;
        }
        int backedUp = 0;
        int deployed = 0;
        int already = 0;
        int failed = 0;
        boolean markerPrepared = marker.isFile();
        for (int i = 0; i < NAMES.length; i++) {
            String name = NAMES[i];
            String fixSha = FIX_SHA256[i];
            File treeFile = new File(treeDir, name);
            File backupFile = new File(backupDir, name);
            byte[] original = treeFile.isFile() ? FileUtils.read(treeFile) : null;
            String treeSha = original != null ? sha256(original) : null;
            if (fixSha.equalsIgnoreCase(treeSha) && treeFile.length() == FIX_SIZES[i]) {
                already++;
                String backupSha = sha256(backupFile);
                if (backupSha == null || fixSha.equalsIgnoreCase(backupSha)) {
                    // fix 版本不能当原版备份；保留已有 marker 以便其它文件可恢复。
                    Log.w(TAG, "tree already fix but original backup missing/invalid: " + name);
                }
                continue;
            }
            if (treeSha == null) {
                // 原文件缺失或无法读取，无法建立有效原版备份，不能覆盖。
                Log.w(TAG, "tree file missing/unreadable, skip deploy: " + name);
                failed++;
                continue;
            }

            // 当前 tree 文件不是 fix 版：先确保有对应的原版备份；已有且内容一致/有效时不覆盖。
            String backupSha = sha256(backupFile);
            boolean backupValid = backupSha != null && !fixSha.equalsIgnoreCase(backupSha);
            if (!backupValid || !backupSha.equalsIgnoreCase(treeSha)) {
                // treeSha != fixSha（上面已排除 fix 版），可安全作为原版备份。
                if (writeBytesAtomically(backupFile, original)) {
                    backedUp++;
                    Log.i(TAG, "backup " + name + " (" + original.length + "B)");
                }
                else {
                    Log.w(TAG, "backup failed for " + name);
                    failed++;
                    continue;
                }
            }

            byte[] asset = FileUtils.read(context, ASSET_DIR + "/" + name);
            if (asset == null || asset.length != FIX_SIZES[i]
                || !fixSha.equalsIgnoreCase(sha256(asset))) {
                Log.w(TAG, "fix asset missing/corrupt: " + ASSET_DIR + "/" + name);
                failed++;
                continue;
            }
            if (!markerPrepared) {
                // 首个覆盖前写 marker，确保中途失败时 restore 也能据此恢复。
                writeMarker(marker, rootFsRoot, backupDir);
                if (!marker.isFile()) {
                    Log.w(TAG, "marker write failed, skip deploy: " + marker);
                    failed++;
                    continue;
                }
                markerPrepared = true;
            }
            if (writeBytesAtomically(treeFile, asset)) {
                deployed++;
                Log.i(TAG, "deployed " + name + " (" + treeFile.length() + "B)");
            }
            else {
                Log.w(TAG, "deploy failed for " + name);
                failed++;
            }
        }

        boolean anyFix = hasAnyFix(treeDir);
        if (anyFix) writeMarker(marker, rootFsRoot, backupDir);
        else if (marker.isFile()) {
            // tree 没有被成功改成 fix 版；不留下误导性的 marker。
            FileUtils.delete(marker);
        }
        Log.i(TAG, "applied rootfs tree " + treeDir + " backedUp=" + backedUp
            + " deployed=" + deployed + " already=" + already + " failed=" + failed);
    }

    private static synchronized void restore(File treeDir, File backupDir, File marker) {
        int restored = 0;
        int skipped = 0;
        int missing = 0;
        for (int i = 0; i < NAMES.length; i++) {
            String name = NAMES[i];
            File treeFile = new File(treeDir, name);
            File backupFile = new File(backupDir, name);
            String fixSha = FIX_SHA256[i];
            String treeSha = sha256(treeFile);
            if (!fixSha.equalsIgnoreCase(treeSha) || treeFile.length() != FIX_SIZES[i]) {
                // 当前 tree 不是 fix 版（已是原版或 rootfs 已更新），不要拿旧备份覆盖。
                skipped++;
                continue;
            }
            byte[] backup = FileUtils.read(backupFile);
            String backupSha = backup != null ? sha256(backup) : null;
            if (backupSha == null || fixSha.equalsIgnoreCase(backupSha)) {
                missing++;
                Log.w(TAG, "original backup missing/invalid for " + name);
                continue;
            }
            if (writeBytesAtomically(treeFile, backup)) {
                restored++;
                Log.i(TAG, "restored " + name + " (" + treeFile.length() + "B)");
            }
            else {
                missing++;
                Log.w(TAG, "restore failed for " + name);
            }
        }
        Log.i(TAG, "restored rootfs tree " + treeDir + " restored=" + restored
            + " skipped=" + skipped + " missing=" + missing);
        if (!hasAnyFix(treeDir)) {
            // 备份目录保留；marker 表示“当前 tree 仍是 fix、待恢复”。
            FileUtils.delete(marker);
        }
    }

    private static boolean hasAnyFix(File treeDir) {
        for (int i = 0; i < NAMES.length; i++) {
            File f = new File(treeDir, NAMES[i]);
            if (f.length() == FIX_SIZES[i] && FIX_SHA256[i].equalsIgnoreCase(sha256(f))) {
                return true;
            }
        }
        return false;
    }

    private static void writeMarker(File marker, File rootFsRoot, File backupDir) {
        StringBuilder sb = new StringBuilder();
        sb.append("ToriiWinePeFix v1\n");
        sb.append("rootfs=").append(rootFsRoot.getAbsolutePath()).append('\n');
        for (String name : NAMES) {
            File backup = new File(backupDir, name);
            sb.append(name).append('=').append(backup.isFile() ? sha256(backup) : "missing").append('\n');
        }
        File parent = marker.getParentFile();
        if (parent != null && !parent.isDirectory()) parent.mkdirs();
        if (!writeBytesAtomically(marker, sb.toString().getBytes(StandardCharsets.UTF_8))) {
            Log.w(TAG, "marker write failed: " + marker);
        }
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

    private static String sha256(File file) {
        if (file == null || !file.isFile()) return null;
        try (java.io.FileInputStream in = new java.io.FileInputStream(file)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[65536];
            int len;
            while ((len = in.read(buffer)) > 0) md.update(buffer, 0, len);
            return hex(md.digest());
        }
        catch (Throwable t) {
            return null;
        }
    }

    private static String sha256(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return hex(md.digest(data));
        }
        catch (Throwable t) {
            return null;
        }
    }

    private static String hex(byte[] digest) {
        StringBuilder sb = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            sb.append(Character.forDigit((b >>> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
