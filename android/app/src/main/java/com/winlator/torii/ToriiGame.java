package com.winlator.torii;

import android.graphics.Bitmap;

import com.winlator.container.Container;
import com.winlator.container.Shortcut;
import com.winlator.core.WineUtils;
import com.winlator.torii.core.engine.EngineType;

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
    /** 识别出的游戏引擎，见 {@link ToriiEngineDetector}；未标记时是 PC。 */
    public final EngineType engine;
    /** `.desktop` 里是否已经写入过 toriiEngine 标记（用于后台补全判断）。 */
    public final boolean engineTagged;

    private ToriiGame(Container container, String title, File shortcutFile, File iconFile,
                       Bitmap icon, long lastPlayed, String exeRel, String exeDosPath,
                       EngineType engine, boolean engineTagged) {
        this.container = container;
        this.title = title;
        this.shortcutFile = shortcutFile;
        this.iconFile = iconFile;
        this.icon = icon;
        this.lastPlayed = lastPlayed;
        this.exeRel = exeRel;
        this.exeDosPath = exeDosPath;
        this.engine = engine;
        this.engineTagged = engineTagged;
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

            String rawEngine = shortcut.getExtra("toriiEngine");
            EngineType engine = EngineType.PC;
            boolean tagged = false;
            if (rawEngine != null && !rawEngine.isEmpty()) {
                try {
                    engine = EngineType.valueOf(rawEngine);
                    tagged = true;
                }
                catch (IllegalArgumentException ignored) {}
            }
            return new ToriiGame(container, shortcut.name, shortcutFile, iconFile,
                    shortcut.icon, played, exeRel, shortcut.path, engine, tagged);
        }
        catch (Throwable t) {
            return null;
        }
    }

    public String exeRel() {
        return exeRel;
    }

    /**
     * 游戏在宿主文件系统上的目录。
     *
     * <p>优先按 `.desktop` 里记录的 DOS 路径反推。光盘版安装器会把游戏装到自己的默认路径
     * （实测 {@code C:\Lump of Sugar\…}），{@link ToriiLibrary#registerAt} 登记的正是这种目录；
     * 老条目记的是 {@code C:\Galgame\<title>\<exe>}，反推结果和以前完全一致。
     * 两条路都拿不到时回退到老约定，让 {@link #isAvailable()} 能正确报「目录没了」。
     */
    public File dir() {
        File recorded = recordedDir();
        return recorded != null ? recorded : ToriiLibrary.gameDir(container, title);
    }

    private File recordedDir() {
        if (exeDosPath == null || exeDosPath.isEmpty()) return null;
        String p = exeDosPath.replace('/', '\\');
        String galgamePrefix = "C:\\" + ToriiLibrary.GAMES_DIR_NAME + "\\";
        // Torii 导入的游戏可能把 exe 放在 launch/ 等子目录：游戏根目录应是
        // C:\Galgame\<title>，而不是取 exe 所在子目录，否则启动文件选择器只看到子目录里的 exe。
        if (p.length() > galgamePrefix.length() && p.regionMatches(true, 0, galgamePrefix, 0, galgamePrefix.length())) {
            String rest = p.substring(galgamePrefix.length());
            int slash = rest.indexOf('\\');
            if (slash > 0) {
                String gameRootDos = galgamePrefix + rest.substring(0, slash);
                String unix = WineUtils.dosToUnixPath(gameRootDos, container);
                if (unix != null && !unix.isEmpty()) return new File(unix);
            }
        }
        int slash = p.lastIndexOf('\\');
        // "C:\x" 至少要有盘符 + 一层目录，"C:" 这种残路径不算
        if (slash < 3) return null;
        String unix = WineUtils.dosToUnixPath(p.substring(0, slash), container);
        if (unix == null || unix.isEmpty()) return null;
        return new File(unix);
    }

    /** 是否还能找到游戏目录（用户可能手动删了）。 */
    public boolean isAvailable() {
        return dir().isDirectory();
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
