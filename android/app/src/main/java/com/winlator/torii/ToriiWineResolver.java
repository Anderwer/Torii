package com.winlator.torii;

import android.util.Log;

import com.winlator.container.Container;
import com.winlator.core.WineInfo;
import com.winlator.torii.core.engine.EngineType;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 决定单个游戏这次启动使用哪个 Wine（不负责部署/兼容文件）。 */
public final class ToriiWineResolver {
    private static final String TAG = "ToriiCompat";
    private static final Pattern WINE_DIR =
        Pattern.compile("^(wine|proton)-(\\d+(?:\\.\\d+)*)(?:-(.+))?$");
    /** 主 wine 是 10.x；低于这个主版本的 installed-wine 视为「旧版」。 */
    private static final int LEGACY_MAJOR_LIMIT = 10;

    private ToriiWineResolver() {}

    /**
     * 决定这次用哪个 wine。
     *
     * @param container        游戏所在容器（兜底用 container.getWineVersion()）
     * @param installedWineDir {@code opt/installed-wine}，可空
     * @param engine           识别出的引擎，可空
     * @param perGameOverride  单游戏指定的 wine 标识（来自 `.desktop` 的 toriiWine），可空
     */
    public static String resolveWineVersion(Container container, File installedWineDir,
                                            EngineType engine, String perGameOverride) {
        String containerWine = container.getWineVersion();

        if (perGameOverride != null && !perGameOverride.isEmpty()
            && isInstalled(installedWineDir, perGameOverride)) {
            return perGameOverride;
        }
        if (!ToriiEnginePolicy.preferLegacyWine(engine)) return containerWine;

        String legacy = findBestLegacy(installedWineDir);
        if (legacy != null) {
            Log.i(TAG, "engine " + engine + " prefers legacy wine " + legacy);
            return legacy;
        }
        return containerWine;
    }

    private static boolean isInstalled(File installedWineDir, String identifier) {
        if (WineInfo.isMainWineVersion(identifier)) return true;
        if (installedWineDir == null) return false;
        return new File(installedWineDir, identifier).isDirectory();
    }

    /** 已安装的旧版 wine 里挑版本号最高的那个；没有返回 null。 */
    private static String findBestLegacy(File installedWineDir) {
        if (installedWineDir == null || !installedWineDir.isDirectory()) return null;
        File[] children = installedWineDir.listFiles();
        if (children == null) return null;

        List<WineDir> legacy = new ArrayList<>();
        for (File child : children) {
            if (!child.isDirectory()) continue;
            String name = child.getName();
            if (WineInfo.isMainWineVersion(name)) continue;
            Matcher m = WINE_DIR.matcher(name);
            if (!m.matches()) continue;
            int major;
            try {
                major = Integer.parseInt(m.group(2).split("\\.")[0]);
            }
            catch (NumberFormatException e) {
                continue;
            }
            if (major >= LEGACY_MAJOR_LIMIT) continue;
            legacy.add(new WineDir(name, major, parseVersion(m.group(2))));
        }
        if (legacy.isEmpty()) return null;
        Collections.sort(legacy, new Comparator<WineDir>() {
            @Override
            public int compare(WineDir a, WineDir b) {
                if (a.version != b.version) return a.version > b.version ? -1 : 1;
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        return legacy.get(0).name;
    }

    private static double parseVersion(String text) {
        try {
            return Double.parseDouble(text);
        }
        catch (NumberFormatException e) {
            return 0;
        }
    }

    private static final class WineDir {
        final String name;
        final int major;
        final double version;

        WineDir(String name, int major, double version) {
            this.name = name;
            this.major = major;
            this.version = version;
        }
    }
}
