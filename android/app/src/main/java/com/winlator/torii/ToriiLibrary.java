package com.winlator.torii;

import com.winlator.container.Container;
import com.winlator.container.Shortcut;
import com.winlator.core.FileUtils;
import com.winlator.core.StringUtils;
import com.winlator.core.WineUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Torii 游戏库。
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
public final class ToriiLibrary {

    /** 游戏根目录，位于容器 C 盘下。 */
    public static final String GAMES_DIR_NAME = "Galgame";

    /** exe 候选里要排除的安装/维护类程序（小写前缀匹配）。 */
    private static final String[] EXE_BLACKLIST = {
        "unins", "uninst", "setup", "install", "update", "updater", "patch",
        "crack", "keygen", "config", "setting", "option", "dxsetup", "dxwebsetup",
        "vcredist", "vc_redist", "dotnet", "redist", "delete", "remove",
        "register", "activator", "readme", "manual",
        "autoupdate", "filechk", "authtool", "delfile", "torii_"
    };

    /** C 盘根下不可能是「游戏安装目录」的名字（小写，等值或前缀匹配）。 */
    private static final String[] ROOT_DIR_SKIP = {
        "windows", "program files", "programdata", "users", "$recycle.bin",
        "system volume information", "temp", "tmp", "recycler", "recovery",
        "perflogs", "intel", "amd", "nvidia", "drivers", "msocache", "config.msi",
        "documents and settings", "boot", "efi"
    };

    /** 自动发现时主程序至少这么大才算游戏，用来挡掉配置工具和小编号启动器。 */
    private static final long AUTO_MIN_EXE_BYTES = 200L * 1024L;

    /** 「启动文件」选择器最多往下钻几层，防深层循环目录。 */
    private static final int ALL_EXE_MAX_DEPTH = 4;

    private ToriiLibrary() {}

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
    public static List<ToriiGame> listAll(List<Container> containers) {
        List<ToriiGame> out = new ArrayList<>();
        for (Container container : containers) {
            for (ToriiGame game : list(container)) out.add(game);
        }
        return out;
    }

    /** 列出单个容器里的游戏，按最近打开时间倒序。 */
    public static List<ToriiGame> list(Container container) {
        List<ToriiGame> out = new ArrayList<>();
        File desktop = desktopDir(container);
        if (!desktop.isDirectory()) return out;

        File[] files = desktop.listFiles();
        if (files == null) return out;

        for (File file : files) {
            if (!file.isFile() || !file.getName().toLowerCase(Locale.ROOT).endsWith(".desktop")) continue;
            ToriiGame game = ToriiGame.of(container, file);
            if (game != null) out.add(game);
        }

        Collections.sort(out, new Comparator<ToriiGame>() {
            @Override
            public int compare(ToriiGame a, ToriiGame b) {
                long diff = b.lastPlayed - a.lastPlayed;
                if (diff != 0) return diff > 0 ? 1 : -1;
                return a.title.compareToIgnoreCase(b.title);
            }
        });
        return out;
    }

    /**
     * 自动发现 C 盘根下「像游戏」但还没登记的目录，并登记进游戏库。
     *
     * <p>动机：パッケージ版安装器只认自己的默认路径。实测「学☆王」的 {@code Setup.exe}
     * 把游戏装进 {@code C:\Lump of Sugar\学☆王 - THE ROYAL SEVEN STARS}，不在
     * {@link #GAMES_DIR_NAME} 下，游戏库按约定扫不到，用户会以为「装完了却没了」。
     *
     * <p>只在刷新时扫 C 盘一层：排除系统目录、要求主程序够大、已经登记过的跳过。
     * 误判的代价也只是一个可删的快捷方式，不会动用户文件。
     *
     * @return 本次新登记的数量
     */
    public static int autoDiscover(Container container) {
        File driveC = new File(container.getRootDir(), ".wine/drive_c");
        File[] dirs = driveC.listFiles();
        if (dirs == null) return 0;

        int added = 0;
        for (File dir : dirs) {
            if (!dir.isDirectory()) continue;
            if (isRootDirSkipped(dir.getName().toLowerCase(Locale.ROOT))) continue;
            added += discoverUnder(container, dir);
        }
        return added;
    }

    /**
     * 登记一个「含主程序的目录」。
     *
     * <p>优先看直接子目录：安装器常把作品放在厂商或分类目录下面
     * （{@code C:\Lump of Sugar\学☆王 - …}），要登记的是作品目录，不是厂商目录 ——
     * 否则游戏库会多出一条指向父目录的条目，点进去也是同一部作品，纯属干扰。
     * 只有子目录里一个合格主程序都没有时，才把 dir 自己当游戏目录。
     *
     * <p>判断「子目录里有没有游戏」和「要不要新登记」分开计数：子目录已经登记过
     * 不代表父目录可以顶上，那种情况应该什么都不做。
     */
    private static int discoverUnder(Container container, File dir) {
        int foundInChildren = 0;
        int added = 0;

        File[] children = dir.listFiles();
        if (children != null) {
            for (File child : children) {
                if (!child.isDirectory()) continue;
                ExeCandidate main = pickMainExe(child);
                if (main == null) continue;
                foundInChildren++;
                if (registerIfNew(container, child, main)) added++;
            }
        }
        if (foundInChildren > 0) return added;

        ExeCandidate main = pickMainExe(dir);
        return (main != null && registerIfNew(container, dir, main)) ? 1 : 0;
    }

    /** 目录里最大的那个合格主程序（已排除安装/维护类），没有则 null。 */
    private static ExeCandidate pickMainExe(File dir) {
        List<ExeCandidate> candidates = findExeCandidates(dir, dir.getName());
        if (candidates.isEmpty()) return null;
        ExeCandidate first = candidates.get(0);
        return first.size >= AUTO_MIN_EXE_BYTES ? first : null;
    }

    private static boolean registerIfNew(Container container, File dir, ExeCandidate main) {
        String name = dir.getName();
        if (shortcutFile(container, name).isFile()) return false;
        return registerAt(container, dir, name, main.relativePath, null);
    }

    private static boolean isRootDirSkipped(String lowerName) {
        if (lowerName.equals(GAMES_DIR_NAME.toLowerCase(Locale.ROOT))) return true;
        for (String skip : ROOT_DIR_SKIP) if (lowerName.equals(skip) || lowerName.startsWith(skip)) return true;
        return false;
    }

    /** 某个目录里可作启动项的 exe 候选，已排序。安装/维护类程序会被排除。 */
    public static List<ExeCandidate> findExeCandidates(File dir, String hintName) {
        List<ExeCandidate> out = new ArrayList<>();
        collectExe(dir, "", out, 0, 2);
        if (out.isEmpty()) return out;

        final String hint = hintName == null ? "" : normalize(hintName);
        Collections.sort(out, new Comparator<ExeCandidate>() {
            @Override
            public int compare(ExeCandidate a, ExeCandidate b) {
                // 0) 汉化版主程序（-chs/_chs/_cn/中文 等后缀）优先于同目录的日文原版
                boolean ca = isChinesePatchedExe(a);
                boolean cb = isChinesePatchedExe(b);
                if (ca != cb) return ca ? -1 : 1;
                // 1) 名字与游戏名相关的优先（例如「華は短し…_claude.exe」应压过 startup.exe）
                boolean ma = !hint.isEmpty() && normalize(a.baseName).contains(hint);
                boolean mb = !hint.isEmpty() && normalize(b.baseName).contains(hint);
                if (ma != mb) return ma ? -1 : 1;
                // 2) 根目录的 startup.exe / start.exe / launch.exe：部分日系 Galgame 的标准启动器。
                //    注意 KiriKiri 等游戏的 launch/launch.exe 只是子目录里的配置工具，不能抢主程序。
                boolean sa = isStartupLauncher(a);
                boolean sb = isStartupLauncher(b);
                if (sa != sb) return sa ? -1 : 1;
                // 3) 免 DVD/破解版主程序优先于原版（汉化包常同时放两份）
                boolean ka = isCrackedExe(a);
                boolean kb = isCrackedExe(b);
                if (ka != kb) return ka ? -1 : 1;
                // 4) Launcher/BootStrap/StartUpTool 等外壳程序排后（但不能直接删掉：有的游戏只有它）
                boolean la = isAuxiliaryLauncher(a);
                boolean lb = isAuxiliaryLauncher(b);
                if (la != lb) return la ? 1 : -1;
                // 5) 体积大的优先（主程序通常比配置工具大）
                if (a.size != b.size) return a.size > b.size ? -1 : 1;
                // 5) 浅层优先
                if (a.depth != b.depth) return a.depth < b.depth ? -1 : 1;
                return a.relativePath.compareToIgnoreCase(b.relativePath);
            }
        });
        return out;
    }

    /** 是否是 Galgame 惯用的 startup 启动器（只认根目录的，避免 launch/launch.exe 这类配置工具）。 */
    private static boolean isStartupLauncher(ExeCandidate c) {
        if (c.depth != 0) return false;
        String base = stripExtension(c.baseName).toLowerCase(Locale.ROOT);
        return base.equals("startup") || base.equals("start") || base.equals("launch");
    }

    /** 汉化版可执行文件优先（如 game-chs.exe / game_chs.exe / game_cn.exe / 带“汉化/中文”字样）。 */
    private static boolean isChinesePatchedExe(ExeCandidate c) {
        String base = stripExtension(c.baseName).toLowerCase(Locale.ROOT);
        if (base.contains("汉化") || base.contains("中文")) return true;
        String compact = base.replaceAll("[-_.\\s]", "");
        return compact.endsWith("chs") || compact.endsWith("zhcn") || compact.endsWith("cn");
    }

    /** 免 DVD / 破解版主程序优先。 */
    private static boolean isCrackedExe(ExeCandidate c) {
        String base = stripExtension(c.baseName).toLowerCase(Locale.ROOT);
        return base.contains("_ckr") || base.contains("_crack") || base.contains("cracked")
            || base.contains("免dvd") || base.contains("nodvd") || base.contains("免cd");
    }

    private static boolean isAuxiliaryLauncher(ExeCandidate c) {
        String base = stripExtension(c.baseName).toLowerCase(Locale.ROOT);
        return base.equals("launcher") || base.equals("bootstrap") || base.equals("startuptool")
            || base.equals("autoupdate") || base.equals("filechk") || base.equals("authtool");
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

    /**
     * 目录树里的<b>全部</b> exe，不做任何过滤 —— 只给「启动文件」选择器用。
     *
     * <p>{@link #findExeCandidates} 是「自动推荐主程序」的口径：跳过安装维护程序、
     * 跳过 {@code data}/{@code system} 这类资源目录、只递归一层。用户手动挑启动文件时
     * 这些假设都不成立 —— 光盘版要从 {@code Setup.exe} 起，工具和主程序也可能埋在深层
     * 目录里。所以这里全列出来，只排除隐藏目录和符号链接，并限制深度防环。
     * 安装/维护类仍然排在最后，但不再隐藏。
     */
    public static List<ExeCandidate> findAllExe(File root) {
        List<ExeCandidate> out = new ArrayList<>();
        collectAllExe(root, "", out, 0);
        if (out.isEmpty()) return out;

        Collections.sort(out, new Comparator<ExeCandidate>() {
            @Override
            public int compare(ExeCandidate a, ExeCandidate b) {
                boolean ia = isBlacklisted(a.baseName);
                boolean ib = isBlacklisted(b.baseName);
                if (ia != ib) return ia ? 1 : -1;
                if (a.depth != b.depth) return a.depth < b.depth ? -1 : 1;
                return a.relativePath.compareToIgnoreCase(b.relativePath);
            }
        });
        return out;
    }

    private static void collectAllExe(File dir, String prefix, List<ExeCandidate> out, int depth) {
        if (dir == null || !dir.isDirectory() || depth > ALL_EXE_MAX_DEPTH) return;
        File[] files = dir.listFiles();
        if (files == null) return;

        for (File file : files) {
            String name = file.getName();
            if (file.isDirectory()) {
                if (name.startsWith(".") || FileUtils.isSymlink(file)) continue;
                collectAllExe(file, prefix + name + "/", out, depth + 1);
                continue;
            }
            if (name.toLowerCase(Locale.ROOT).endsWith(".exe")) {
                out.add(new ExeCandidate(file, prefix + name, file.length(), depth));
            }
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
        String exeDos = "C:\\" + GAMES_DIR_NAME + "\\" + name + "\\" + exeRel.replace('/', '\\');
        boolean ok = writeShortcut(container, name, exeRel, exeDos, iconFile);
        if (ok) {
            String cleaned = cleanupName(name);
            ToriiEngineDetector.ensure(container, shortcutFile(container, cleaned), gameDir(container, cleaned));
        }
        return ok;
    }

    /**
     * 把容器里<b>任意位置</b>的目录登记为游戏，不要求它在 {@code C:\Galgame} 下。
     *
     * <p>パッケージ版的 {@code Setup.exe} 会按自己的默认路径安装，实测「学☆王」装进
     * {@code C:\Lump of Sugar\学☆王 - THE ROYAL SEVEN STARS}。这类目录不在游戏库里，
     * 游戏库按 {@code C:\Galgame} 扫根本看不到，用户只能再复制一份进游戏库（3.6 GB）。
     * 有了这个方法就能就地登记。
     */
    public static boolean registerAt(Container container, File dir, String name, String exeRel, File iconFile) {
        if (dir == null || !dir.isDirectory()) return false;
        if (exeRel == null || exeRel.isEmpty()) return false;
        String dirDos = WineUtils.unixToDOSPath(dir.getAbsolutePath(), container);
        if (dirDos == null || dirDos.isEmpty()) return false;
        String exeDos = (dirDos.endsWith("\\") ? dirDos : dirDos+"\\")+exeRel.replace('/', '\\');
        boolean ok = writeShortcut(container, name, exeRel, exeDos, iconFile);
        if (ok) ToriiEngineDetector.ensure(container, shortcutFile(container, cleanupName(name)), dir);
        return ok;
    }

    private static boolean writeShortcut(Container container, String name, String exeRel, String exeDos, File iconFile) {
        name = cleanupName(name);
        File desktop = desktopDir(container);
        if (!desktop.isDirectory() && !desktop.mkdirs()) return false;

        // .desktop 的 Exec 走两层转义：规范本身转义一次，StringUtils.unescapeDOSPath 再Eating两次。
        // 实测在 Exec 里写 4 个反斜杠，Shortcut.path 才能还原成 C:\Galgame\<name>\<exe>。
        String exeDosEscaped = exeDos.replace("\\", "\\\\\\\\");
        String iconName = iconFile != null ? stripExtension(iconFile.getName()) : "";

        // 重写快捷方式时保留已有扩展字段（toriiPlayed、toriiEngine 等），
        // 不能因为换了启动文件 / 封面就把它们清掉。
        File target = shortcutFile(container, name);
        Map<String, String> extras = readExtraData(target);
        extras.put("torii", "1");
        extras.put("toriiExe", exeRel.replace('\\', '/'));
        extras.put("toriiDos", exeDos);
        extras.put("toriiAdded", String.valueOf(System.currentTimeMillis()));

        StringBuilder sb = new StringBuilder();
        sb.append("[Desktop Entry]\n");
        sb.append("Name=").append(name).append('\n');
        // Shortcut 解析器取 "wine " 之后的整段并去引号，再反转义成 DOS 路径
        sb.append("Exec=wine \"").append(exeDosEscaped).append("\"\n");
        if (!iconName.isEmpty()) sb.append("Icon=").append(iconName).append('\n');
        sb.append("Type=Application\n");
        sb.append("StartupWMClass=").append(stripExtension(baseName(exeRel))).append('\n');
        sb.append("\n[Extra Data]\n");
        for (Map.Entry<String, String> entry : extras.entrySet()) {
            sb.append(entry.getKey()).append('=').append(entry.getValue()).append('\n');
        }

        boolean ok = FileUtils.writeString(target, sb.toString());
        if (ok) FileUtils.chmod(target, 0644);

        if (iconFile != null && iconFile.isFile()) {
            File iconDir = container.getIconsDir(64);
            File dest = new File(iconDir, iconName + ".png");
            // 图标本来就在 icons 目录里时必须跳过：换启动 exe / 改封面都会把 game.iconFile
            // 传进来，而 FileUtils.copy 会先截断目标，源和目标同一个文件时读到的是 0 字节，
            // 表现出来就是「换一次启动文件封面就没了」。
            if (!dest.getAbsoluteFile().equals(iconFile.getAbsoluteFile())
                && (iconDir.isDirectory() || iconDir.mkdirs())) {
                FileUtils.copy(iconFile, dest);
            }
        }
        return ok;
    }

    /** 读 .desktop 的 [Extra Data] 段。重写快捷方式时用它保留已有扩展字段。 */
    private static Map<String, String> readExtraData(File file) {
        Map<String, String> out = new LinkedHashMap<>();
        if (file == null || !file.isFile()) return out;
        String text = FileUtils.readString(file);
        if (text == null) return out;
        boolean inExtra = false;
        for (String line : text.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("[")) {
                inExtra = trimmed.equals("[Extra Data]");
                continue;
            }
            if (!inExtra) continue;
            int eq = trimmed.indexOf('=');
            if (eq > 0) out.put(trimmed.substring(0, eq), trimmed.substring(eq + 1));
        }
        return out;
    }

    /** 切换某个游戏的启动 exe（不移动文件，只重写 .desktop）。 */
    public static boolean setLaunchExe(Container container, ToriiGame game, String exeRel) {
        // 走 registerAt：游戏可能装在 C:\Galgame 之外（光盘版安装器），
        // 用 register 会把 Exec 改写成 C:\Galgame\<title>\… 从而指丢。
        return registerAt(container, game.dir(), game.title, exeRel, game.iconFile);
    }

    /**
     * 用手选的一张图片替换游戏封面。
     *
     * 图标名带上时间戳：`.desktop` 里的 `Icon=` 会变，界面按 uri 缓存的封面位图自然失效，
     * 不需要额外去清缓存。图片由调用方先裁成 3:4 并写成 PNG。
     */
    public static boolean setCustomCover(Container container, ToriiGame game, File pngFile) {
        if (pngFile == null || !pngFile.isFile() || pngFile.length() == 0L) return false;
        String safe = game.title.replaceAll("[^A-Za-z0-9_-]", "_");
        File stamped = new File(pngFile.getParentFile(),
                safe + "_c" + (System.currentTimeMillis() / 1000L) + ".png");
        if (!pngFile.renameTo(stamped)) return false;
        boolean ok = registerAt(container, game.dir(), game.title, game.exeRel(), stamped);
        // register 已把图片复制进容器 icons 目录，临时文件可以删掉
        stamped.delete();
        return ok;
    }
    /** 记录一次启动时间，用于首页排序。 */
    public static void markPlayed(Container container, String name) {
        File file = shortcutFile(container, name);
        if (!file.isFile()) return;
        Shortcut shortcut = new Shortcut(container, file);
        shortcut.putExtra("toriiPlayed", String.valueOf(System.currentTimeMillis()));
        shortcut.saveData();
    }

    /** 从库中移除（可选择同时删掉游戏目录）。 */
    public static void remove(Container container, ToriiGame game, boolean deleteFiles) {
        if (game.shortcutFile.isFile()) game.shortcutFile.delete();
        if (game.iconFile != null && game.iconFile.isFile()) game.iconFile.delete();
        // 用 game.dir()：游戏可能装在 C:\Galgame 之外，按 title 拼会删不到东西
        if (deleteFiles) FileUtils.delete(game.dir());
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
