package com.winlator.galbox;

import com.winlator.container.Container;
import com.winlator.container.Shortcut;
import com.winlator.core.Callback;
import com.winlator.core.FileUtils;
import com.winlator.core.StringUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Galbox 游戏库。
 *
 * <p>核心约定：<b>不引入独立数据库</b>。一个游戏就是
 * <ul>
 *   <li>容器 C 盘下 {@code C:\Galgame\<名字>} 的一个目录，</li>
 *   <li>加上容器 Desktop 目录下同名的一个 {@code .desktop} 快捷方式。</li>
 * </ul>
 * 数据源就是文件系统本身，因此与 Winlator 原生机制完全兼容：在这里导入的游戏，
 * 从 Winlator 自己的快捷方式页也能看到并运行；反之亦然。
 *
 * <p>{@link Shortcut#name} 取的是 .desktop 的<b>文件名</b>（去扩展名），不是 {@code Name=} 字段，
 * 所以改名一律通过重命名文件完成。
 */
public final class GalboxLibrary {

    /** 游戏根目录，位于容器 C 盘下。 */
    public static final String GAMES_DIR_NAME = "Galgame";

    /** exe 候选里要排除的安装/维护类程序（小写前缀匹配）。 */
    private static final String[] EXE_BLACKLIST = {
        "unins", "uninst", "setup", "install", "update", "updater", "patch",
        "crack", "keygen", "config", "setting", "option", "dxsetup", "dxwebsetup",
        "vcredist", "vc_redist", "dotnet", "redist", "delete", "remove",
        "register", "activator", "readme", "manual"
    };

    private GalboxLibrary() {}

    // ------------------------------------------------------------------ 路径

    /** {@code C:\Galgame} 在宿主上的实际路径。 */
    public static File gamesRoot(Container container) {
        return new File(new File(container.getRootDir(), ".wine/drive_c"), GAMES_DIR_NAME);
    }

    /** 某个游戏在宿主上的目录。 */
    public static File gameDir(Container container, String name) {
        return new File(gamesRoot(container), name);
    }

    /** 容器 Desktop 目录（.desktop 快捷方式存放处）。 */
    public static File desktopDir(Container container) {
        return new File(container.getUserDir(), "Desktop");
    }

    /** 游戏对应的 .desktop 文件。 */
    public static File shortcutFile(Container container, String name) {
        return new File(desktopDir(container), name + ".desktop");
    }

    // ------------------------------------------------------------------ 查询

    /** 列出所有容器里的所有游戏（跨容器合并）。 */
    public static List<GalboxGame> listAll(List<Container> containers) {
        List<GalboxGame> out = new ArrayList<>();
        for (Container container : containers) {
            for (GalboxGame game : list(container)) out.add(game);
        }
        return out;
    }

    /** 列出单个容器里的游戏，按最近打开时间倒序。 */
    public static List<GalboxGame> list(Container container) {
        List<GalboxGame> out = new ArrayList<>();
        File desktop = desktopDir(container);
        if (!desktop.isDirectory()) return out;

        File[] files = desktop.listFiles();
        if (files == null) return out;

        for (File file : files) {
            if (!file.isFile() || !file.getName().toLowerCase(Locale.ROOT).endsWith(".desktop")) continue;
            GalboxGame game = GalboxGame.of(container, file);
            if (game != null) out.add(game);
        }

        Collections.sort(out, new Comparator<GalboxGame>() {
            @Override
            public int compare(GalboxGame a, GalboxGame b) {
                long diff = b.lastPlayed - a.lastPlayed;
                if (diff != 0) return diff > 0 ? 1 : -1;
                return a.title.compareToIgnoreCase(b.title);
            }
        });
        return out;
    }

    /** 某个目录里可作启动项的 exe 候选，已排序。 */
    public static List<ExeCandidate> findExeCandidates(File dir, String hintName) {
        List<ExeCandidate> out = new ArrayList<>();
        collectExe(dir, "", out, 0, 2);
        if (out.isEmpty()) return out;

        final String hint = hintName == null ? "" : normalize(hintName);
        Collections.sort(out, new Comparator<ExeCandidate>() {
            @Override
            public int compare(ExeCandidate a, ExeCandidate b) {
                // 0) startup.exe：大量日系 Galgame 的标准启动器，优先于一切。
                //    这类游戏的主程序（如 tenmao.exe）直接跑会走 DRM 校验并退出，
                //    必须由 startup.exe 拉起才正常，所以这条规则很关键。
                boolean sa = isStartupLauncher(a);
                boolean sb = isStartupLauncher(b);
                if (sa != sb) return sa ? -1 : 1;
                // 1) 名字与游戏名相关的优先
                boolean ma = !hint.isEmpty() && normalize(a.baseName).contains(hint);
                boolean mb = !hint.isEmpty() && normalize(b.baseName).contains(hint);
                if (ma != mb) return ma ? -1 : 1;
                // 2) 体积大的优先（主程序通常比配置工具大）
                if (a.size != b.size) return a.size > b.size ? -1 : 1;
                // 3) 浅层优先
                if (a.depth != b.depth) return a.depth < b.depth ? -1 : 1;
                return a.relativePath.compareToIgnoreCase(b.relativePath);
            }
        });
        return out;
    }

    /** 是否是 Galgame 惯用的 startup 启动器。 */
    private static boolean isStartupLauncher(ExeCandidate c) {
        String base = stripExtension(c.baseName).toLowerCase(Locale.ROOT);
        return base.equals("startup") || base.equals("start") || base.equals("launch");
    }

    private static void collectExe(File dir, String prefix, List<ExeCandidate> out, int depth, int maxDepth) {
        if (dir == null || !dir.isDirectory() || depth > maxDepth) return;
        File[] files = dir.listFiles();
        if (files == null) return;

        for (File file : files) {
            String name = file.getName();
            if (file.isDirectory()) {
                // 只递归一层子目录（游戏主程序常在 bin/ 之类下面），跳过明显的资源目录
                if (depth + 1 > 1 || isResourceDir(name)) continue;
                collectExe(file, prefix + name + "/", out, depth + 1, maxDepth);
                continue;
            }
            if (!name.toLowerCase(Locale.ROOT).endsWith(".exe")) continue;
            if (isBlacklisted(name)) continue;
            out.add(new ExeCandidate(file, prefix + name, file.length(), depth));
        }
    }

    private static boolean isResourceDir(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.equals("save") || n.equals("savedata") || n.equals("data") || n.equals("movie")
            || n.equals("sound") || n.equals("bgm") || n.equals("voice") || n.equals("se")
            || n.equals("graphic") || n.equals("image") || n.equals("system") || n.equals("font")
            || n.equals("patch") || n.startsWith(".") || n.contains("backup") || n.contains("bak");
    }

    private static boolean isBlacklisted(String fileName) {
        String n = fileName.toLowerCase(Locale.ROOT);
        for (String bad : EXE_BLACKLIST) if (n.startsWith(bad)) return true;
        return false;
    }

    private static String normalize(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\\u4e00-\\u9fa5]", "");
    }

    // ------------------------------------------------------------------ 变更

    /**
     * 把一个已存在于 C 盘的目录登记为游戏：写 .desktop 快捷方式。
     *
     * @param container 目标容器
     * @param name      游戏名（同时作为目录名与快捷方式名）
     * @param exeRel    exe 相对 {@code C:\Galgame\<name>} 的路径，允许 {@code bin/game.exe} 形式
     * @param iconFile  已生成的图标 PNG，可为 null
     */
    public static boolean register(Container container, String name, String exeRel, File iconFile) {
        cleanupName(name);
        File desktop = desktopDir(container);
        if (!desktop.isDirectory() && !desktop.mkdirs()) return false;

        String exeDos = "C:\\" + GAMES_DIR_NAME + "\\" + name + "\\" + exeRel.replace('/', '\\');
        // .desktop 的 Exec 走两层转义：规范本身转义一次，StringUtils.unescapeDOSPath 再Eating两次。
        // 实测在 Exec 里写 4 个反斜杠，Shortcut.path 才能还原成 C:\Galgame\<name>\<exe>。
        String exeDosEscaped = exeDos.replace("\\", "\\\\\\\\");
        String iconName = iconFile != null ? stripExtension(iconFile.getName()) : "";

        StringBuilder sb = new StringBuilder();
        sb.append("[Desktop Entry]\n");
        sb.append("Name=").append(name).append('\n');
        // Shortcut 解析器取 "wine " 之后的整段并去引号，再反转义成 DOS 路径
        sb.append("Exec=wine \"").append(exeDosEscaped).append("\"\n");
        if (!iconName.isEmpty()) sb.append("Icon=").append(iconName).append('\n');
        sb.append("Type=Application\n");
        sb.append("StartupWMClass=").append(stripExtension(baseName(exeRel))).append('\n');
        sb.append("\n[Extra Data]\n");
        sb.append("galbox=1\n");
        sb.append("galboxExe=").append(exeRel.replace('\\', '/')).append('\n');
        sb.append("galboxDos=").append(exeDos).append('\n');
        sb.append("galboxAdded=").append(System.currentTimeMillis()).append('\n');

        File target = shortcutFile(container, name);
        boolean ok = FileUtils.writeString(target, sb.toString());
        if (ok) FileUtils.chmod(target, 0644);

        if (iconFile != null && iconFile.isFile()) {
            File iconDir = container.getIconsDir(64);
            if (iconDir.isDirectory() || iconDir.mkdirs()) {
                FileUtils.copy(iconFile, new File(iconDir, iconName + ".png"));
            }
        }
        return ok;
    }

    /** 切换某个游戏的启动 exe（不移动文件，只重写 .desktop）。 */
    public static boolean setLaunchExe(Container container, GalboxGame game, String exeRel) {
        return register(container, game.title, exeRel, game.iconFile);
    }

    /**
     * 用手选的一张图片替换游戏封面。
     *
     * 图标名带上时间戳：`.desktop` 里的 `Icon=` 会变，界面按 uri 缓存的封面位图自然失效，
     * 不需要额外去清缓存。图片由调用方先裁成 3:4 并写成 PNG。
     */
    public static boolean setCustomCover(Container container, GalboxGame game, File pngFile) {
        if (pngFile == null || !pngFile.isFile() || pngFile.length() == 0L) return false;
        String safe = game.title.replaceAll("[^A-Za-z0-9_-]", "_");
        File stamped = new File(pngFile.getParentFile(),
                safe + "_c" + (System.currentTimeMillis() / 1000L) + ".png");
        if (!pngFile.renameTo(stamped)) return false;
        boolean ok = register(container, game.title, game.exeRel(), stamped);
        // register 已把图片复制进容器 icons 目录，临时文件可以删掉
        stamped.delete();
        return ok;
    }
    /** 记录一次启动时间，用于首页排序。 */
    public static void markPlayed(Container container, String name) {
        File file = shortcutFile(container, name);
        if (!file.isFile()) return;
        Shortcut shortcut = new Shortcut(container, file);
        shortcut.putExtra("galboxPlayed", String.valueOf(System.currentTimeMillis()));
        shortcut.saveData();
    }

    /** 从库中移除（可选择同时删掉 C 盘里的游戏目录）。 */
    public static void remove(Container container, GalboxGame game, boolean deleteFiles) {
        if (game.shortcutFile.isFile()) game.shortcutFile.delete();
        if (game.iconFile != null && game.iconFile.isFile()) game.iconFile.delete();
        if (deleteFiles) {
            File dir = gameDir(container, game.title);
            FileUtils.delete(dir);
        }
    }

    /** 改名：目录、.desktop、图标一起改。 */
    public static boolean rename(Container container, GalboxGame game, String newName) {
        newName = cleanupName(newName);
        if (newName.isEmpty() || newName.equals(game.title)) return false;

        File oldDir = gameDir(container, game.title);
        File newDir = gameDir(container, newName);
        if (newDir.exists()) return false;

        if (oldDir.isDirectory() && !oldDir.renameTo(newDir)) return false;
        if (game.shortcutFile.isFile() && !game.shortcutFile.renameTo(shortcutFile(container, newName))) {
            if (oldDir.isDirectory()) newDir.renameTo(oldDir);
            return false;
        }
        // 目录名变了，.desktop 里的路径要跟着改
        register(container, newName, game.exeRel(), game.iconFile);
        return true;
    }

    private static String cleanupName(String name) {
        return StringUtils.clearReservedChars(name == null ? "" : name).trim();
    }

    static String baseName(String path) {
        int i = path.lastIndexOf('/');
        int j = path.lastIndexOf('\\');
        return path.substring(Math.max(i, j) + 1);
    }

    static String stripExtension(String name) {
        int i = name.lastIndexOf('.');
        return i > 0 ? name.substring(0, i) : name;
    }

    // ------------------------------------------------------------------ 度量

    /** 统计目录内文件数与总字节数。 */
    public static long[] measure(File dir) {
        long[] out = new long[]{0, 0};
        measureInto(dir, out);
        return out;
    }

    private static void measureInto(File dir, long[] out) {
        if (dir == null) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File file : files) {
            if (file.isDirectory()) measureInto(file, out);
            else {
                out[0]++;
                out[1] += file.length();
            }
        }
    }

    // ------------------------------------------------------------------ DTO

    /** 一个可作启动项的 exe。 */
    public static final class ExeCandidate {
        public final File file;
        public final String relativePath;
        public final String baseName;
        public final long size;
        public final int depth;

        ExeCandidate(File file, String relativePath, long size, int depth) {
            this.file = file;
            this.relativePath = relativePath;
            this.baseName = baseName(relativePath);
            this.size = size;
            this.depth = depth;
        }

        /** SAF 目录下的候选：没有真实 File，只用相对路径和大小。 */
        public static ExeCandidate fromDocumentFile(Object documentFile, String relativePath, long size) {
            return new ExeCandidate(null, relativePath, size, 0);
        }
    }
}