package com.winlator.torii;

import android.graphics.Bitmap;

import com.winlator.container.Container;
import com.winlator.container.Shortcut;

import java.io.File;

/**
 * 一个已入库的游戏。由容器 Desktop 下的 .desktop 快捷方式派生，不可变。
 */
public final class ToriiGame {

    public final Container container;
    /** 显示名，等于 .desktop 文件名（不含扩展名），也是 C 盘里的目录名。 */
    public final String title;
    public final File shortcutFile;
    public final File iconFile;
    public final Bitmap icon;
    /** 最近一次启动时间（毫秒），0 表示从未启动。 */
    public final long lastPlayed;
    /** 启动 exe 相对 {@code C:\Galgame\<title>} 的路径，如 {@code game.exe} 或 {@code bin/main.exe}。 */
    private final String exeRel;
    /** 快捷方式里记录的完整 DOS 路径，可能为空。 */
    public final String exeDosPath;

    private ToriiGame(Container container, String title, File shortcutFile, File iconFile,
                       Bitmap icon, long lastPlayed, String exeRel, String exeDosPath) {
        this.container = container;
        this.title = title;
        this.shortcutFile = shortcutFile;
        this.iconFile = iconFile;
        this.icon = icon;
        this.lastPlayed = lastPlayed;
        this.exeRel = exeRel;
        this.exeDosPath = exeDosPath;
    }

    public static String exeRelative(String dosPath) {
        if (dosPath == null) return "";
        String p = dosPath.replace('/', '\\');
        String prefix = "C:\\" + ToriiLibrary.GAMES_DIR_NAME + "\\";
        if (p.toLowerCase().startsWith(prefix.toLowerCase())) {
            String rest = p.substring(prefix.length());
            int slash = rest.indexOf('\\');
            return slash >= 0 ? rest.substring(slash + 1) : "";
        }
        // 不在 Torii 目录下的也给个兜底：取文件名
        int i = p.lastIndexOf('\\');
        return i >= 0 ? p.substring(i + 1) : p;
    }

    /** 解析 .desktop；不是 Torii 管理或解析失败时返回 null。 */
    public static ToriiGame of(Container container, File shortcutFile) {
        try {
            Shortcut shortcut = new Shortcut(container, shortcutFile);
            if (shortcut.path == null || shortcut.path.isEmpty()) return null;

            long played = 0;
            String rawPlayed = shortcut.getExtra("toriiPlayed");
            if (rawPlayed.isEmpty()) rawPlayed = shortcut.getExtra("galboxPlayed");
            if (!rawPlayed.isEmpty()) {
                try { played = Long.parseLong(rawPlayed); } catch (NumberFormatException ignored) {}
            }

            File iconFile = shortcut.iconFile;
            // 优先用写入时记录的相对路径；老条目回退到 galboxExe，再回退到 DOS 路径推算
            String exeRel = shortcut.getExtra("toriiExe");
            if (exeRel == null || exeRel.isEmpty()) exeRel = shortcut.getExtra("galboxExe");
            if (exeRel == null || exeRel.isEmpty()) exeRel = exeRelative(shortcut.path);
            return new ToriiGame(container, shortcut.name, shortcutFile, iconFile,
                    shortcut.icon, played, exeRel, shortcut.path);
        }
        catch (Throwable t) {
            return null;
        }
    }

    public String exeRel() {
        return exeRel;
    }

    /** 游戏在宿主文件系统上的目录。 */
    public File dir() {
        return ToriiLibrary.gameDir(container, title);
    }

    /** 是否还能找到游戏目录（用户可能手动删了）。 */
    public boolean isAvailable() {
        return dir().isDirectory();
    }

    /** 缓存过的字节数；尚未统计时为 -1。 */
    private long cachedSize = -1;

    public long size() {
        return cachedSize;
    }

    public void setSize(long size) {
        this.cachedSize = size;
    }

    /** 发给 XServerDisplayActivity 的快捷方式路径。 */
    public String shortcutPath() {
        return shortcutFile.getAbsolutePath();
    }

    /** 用于日志和调试的短描述。 */
    @Override
    public String toString() {
        return "ToriiGame{" + title + ", exe=" + exeRel + ", container=" + container.id + "}";
    }
}
