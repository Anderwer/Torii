package com.winlator.torii;

import android.content.Context;
import android.os.Environment;
import android.util.Log;

import com.winlator.core.FileUtils;
import com.winlator.core.TarCompressorUtils;
import com.winlator.core.WineInfo;
import com.winlator.xenvironment.RootFS;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 多 wine 版本管理（P0）。
 *
 * <p>把「一份 wine 用到死」改成「按需装几套、按游戏挑一套」。用户把 wine 包放进
 * {@code /sdcard/Torii/wine/}（{@code wine-8.0.tzst} 这种命名，解出来里面是
 * {@code bin/wine} 与 {@code lib/wine/...}，也兼容 {@code opt/wine/...} 的整包布局），
 * App 在后台导入到容器的 {@code opt/installed-wine/<标识>/}，之后就能在「启动环境」里选。
 */
public final class ToriiWineManager {
    private static final String TAG = "ToriiWine";
    private static final Pattern IDENTIFIER =
        Pattern.compile("^(wine|proton)-[0-9][0-9A-Za-z._-]*$");
    /** 包大小标记：同名包内容变了（大小不同）时重装。 */
    private static final String PACK_SIZE_MARK = ".torii-pack-size";

    private ToriiWineManager() {}

    /** 用户投放 wine 包的目录：/sdcard/Torii/wine。 */
    public static File packsDir() {
        return new File(Environment.getExternalStorageDirectory(), "Torii/wine");
    }

    /** 已安装的 wine（含内置主 wine），用于「启动环境」选择器。 */
    public static List<String> listInstalledWines(Context context) {
        List<String> out = new ArrayList<>();
        out.add(WineInfo.MAIN_WINE_INFO.identifier());
        File installedDir = RootFS.find(context).getInstalledWineDir();
        if (installedDir.isDirectory()) {
            File[] children = installedDir.listFiles();
            if (children != null) {
                for (File child : children) {
                    if (!child.isDirectory()) continue;
                    String name = child.getName();
                    if (IDENTIFIER.matcher(name).matches() && !out.contains(name)) out.add(name);
                }
            }
        }
        Collections.sort(out.subList(1, out.size()));
        return out;
    }

    /** 显示用名字：内置 wine 不暴露内部标识符。 */
    public static String displayName(String identifier) {
        if (WineInfo.isMainWineVersion(identifier)) return "内置 Wine " + WineInfo.MAIN_WINE_VERSION;
        return identifier;
    }

    /**
     * 扫描投放目录，把还没装过的 wine 包解到 {@code opt/installed-wine/<id>/}。
     * 必须在后台线程调用。
     *
     * @return 本次成功导入的包数量
     */
    public static int importDroppedPacks(Context context) {
        File dir = packsDir();
        if (!dir.isDirectory()) return 0;
        File[] packs = dir.listFiles();
        if (packs == null) return 0;

        File installedDir = RootFS.find(context).getInstalledWineDir();
        if (!installedDir.isDirectory() && !installedDir.mkdirs()) return 0;

        int imported = 0;
        for (File pack : packs) {
            if (!pack.isFile()) continue;
            String identifier = identifierOf(pack.getName());
            if (identifier == null) continue;
            File target = new File(installedDir, identifier);
            if (target.isDirectory()) {
                // 同名的包换了内容（比如把 Winlator 7 的 wine-9.2 换成 10.1 的）就重装。
                File sizeMark = new File(target, PACK_SIZE_MARK);
                String stored = sizeMark.isFile() ? FileUtils.readString(sizeMark) : null;
                if (stored != null && stored.trim().equals(String.valueOf(pack.length()))) {
                    ensureWineBinary(target);
                    continue;
                }
                Log.i(TAG, "pack changed, reinstalling " + identifier);
                FileUtils.delete(target);
            }

            if (installPack(pack, target)) {
                ensureWineBinary(target);
                try {
                    FileUtils.writeString(new File(target, PACK_SIZE_MARK), String.valueOf(pack.length()));
                }
                catch (Throwable ignored) {
                }
                imported++;
                Log.i(TAG, "imported wine pack " + pack.getName() + " -> " + identifier);
            }
        }
        return imported;
    }

    private static String identifierOf(String fileName) {
        String name = fileName;
        if (name.endsWith(".tar.zst")) name = name.substring(0, name.length() - 8);
        else if (name.endsWith(".tzst")) name = name.substring(0, name.length() - 5);
        else return null;
        return IDENTIFIER.matcher(name).matches() ? name : null;
    }

    private static boolean installPack(File pack, File target) {
        File parent = target.getParentFile();
        File tmp = new File(parent, "." + target.getName() + ".installing");
        FileUtils.delete(tmp);
        if (!tmp.mkdirs()) return false;

        try {
            if (!TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, pack, tmp)) {
                Log.w(TAG, "extract failed: " + pack.getName());
                FileUtils.delete(tmp);
                return false;
            }
            File root = findWineRoot(tmp, 0);
            if (root == null) {
                Log.w(TAG, "no bin/wine or lib/wine in " + pack.getName());
                FileUtils.delete(tmp);
                return false;
            }
            boolean moved = root.renameTo(target);
            if (!moved) {
                moved = FileUtils.copy(root, target);
            }
            if (!moved) {
                FileUtils.delete(target);
                Log.w(TAG, "move failed: " + pack.getName());
            }
            FileUtils.delete(tmp);
            return moved;
        }
        catch (Throwable t) {
            Log.w(TAG, "install failed: " + pack.getName(), t);
            FileUtils.delete(tmp);
            FileUtils.delete(target);
            return false;
        }
    }

    /**
     * 老的分离式 wine 只有 bin/wine64 与 bin/wine32，没有 bin/wine；Torii 的启动器固定执行
     * {@code <wine>/bin/wine}。这里补一个指向 wine64 的软链接（旧 wine 的 64 位入口），
     * 让启动器能找到它。
     */
    private static void ensureWineBinary(File wineRoot) {
        File wine = new File(wineRoot, "bin/wine");
        if (wine.exists()) return;
        File wine64 = new File(wineRoot, "bin/wine64");
        if (!wine64.isFile()) return;
        try {
            FileUtils.symlink("wine64", wine.getAbsolutePath());
            Log.i(TAG, "linked bin/wine -> wine64 in " + wineRoot.getName());
        }
        catch (Throwable t) {
            Log.w(TAG, "link bin/wine failed: " + t);
        }
    }

    /** 在解压结果里找 wine 根目录（含 bin/wine 或 lib/wine 的那一层）。 */
    private static File findWineRoot(File dir, int depth) {
        if (dir == null || !dir.isDirectory() || depth > 4) return null;
        if (new File(dir, "bin/wine").exists() || new File(dir, "lib/wine").isDirectory()) return dir;
        File[] children = dir.listFiles();
        if (children == null) return null;
        for (File child : children) {
            if (!child.isDirectory()) continue;
            File found = findWineRoot(child, depth + 1);
            if (found != null) return found;
        }
        return null;
    }
}
