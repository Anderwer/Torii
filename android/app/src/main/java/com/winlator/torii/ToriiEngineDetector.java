package com.winlator.torii;

import android.util.Log;

import com.winlator.container.Container;
import com.winlator.container.Shortcut;
import com.winlator.torii.core.engine.EngineType;

import java.io.File;
import java.io.FileInputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Galgame 引擎识别 —— 按游戏目录特征判定引擎，方法借鉴 Tyranor Next 的目录特征表。
 *
 * <p>只读目录顶层条目和少数几个固定子目录，不做全树遍历；识别结果写进 `.desktop` 的
 * {@code toriiEngine} 扩展字段，之后读取走缓存。
 *
 * <p>识别到引擎不等于兼容性已验收：它只决定启动前套哪份兼容配置（{@link ToriiCompat}）
 * 以及界面上的引擎名牌。
 */
public final class ToriiEngineDetector {
    private static final String TAG = "ToriiEngine";
    private static final String EXTRA_ENGINE = "toriiEngine";
    /** 在 system.arc 里找 BGI 启动脚本名的最大读取量。 */
    private static final int ARC_SNIFF_BYTES = 64 * 1024;

    private ToriiEngineDetector() {}

    private static final class Scan {
        final Map<String, File> files = new HashMap<>();
        final File dir;

        Scan(File dir) {
            this.dir = dir;
            File[] entries = dir.listFiles();
            if (entries == null) return;
            for (File f : entries) {
                if (f.isFile()) files.put(f.getName().toLowerCase(Locale.ROOT), f);
            }
        }

        boolean has(String lowerName) { return files.containsKey(lowerName); }

        boolean hasExt(String ext) {
            for (String name : files.keySet()) if (name.endsWith(ext)) return true;
            return false;
        }

        boolean hasPrefix(String prefix, String suffix) {
            for (String name : files.keySet()) {
                if (name.startsWith(prefix) && name.endsWith(suffix)) return true;
            }
            return false;
        }

        File subdir(String path) {
            File d = new File(dir, path);
            return d.isDirectory() ? d : null;
        }

        boolean hasFileIn(String subdirPath, String lowerFile) {
            File d = subdir(subdirPath);
            if (d == null) return false;
            File[] list = d.listFiles();
            if (list == null) return false;
            for (File f : list) if (f.getName().equalsIgnoreCase(lowerFile)) return true;
            return false;
        }
    }

    /** 引擎识别主入口；认不出来时返回 {@link EngineType#PC}。 */
    public static EngineType detect(File dir) {
        if (dir == null || !dir.isDirectory()) return EngineType.PC;
        try {
            return detectInner(dir);
        }
        catch (Throwable t) {
            Log.w(TAG, "detect failed: " + t);
            return EngineType.PC;
        }
    }

    private static EngineType detectInner(File dir) {
        Scan s = new Scan(dir);

        // —— 有独占特征的引擎优先，避免被通用特征抢走 ——
        // ShiinaRio：RIO.INI + WARC 头的 .war
        if (s.has("rio.ini") && hasWarHeader(s)) return EngineType.SHIINARIO;

        // Ethornell / BGI：根目录 system*.arc 里有启动脚本 ipl._bp，或直接有 BGI.hvl
        if (s.has("bgi.hvl")) return EngineType.ETHORNELL;
        for (Map.Entry<String, File> e : s.files.entrySet()) {
            String name = e.getKey();
            if (name.startsWith("system") && name.endsWith(".arc") && containsAscii(e.getValue(), "ipl._bp")) {
                return EngineType.ETHORNELL;
            }
        }

        // Siglus：Gameexe.dat/ini + Scene.pck（根或 Data/）
        if ((s.has("gameexe.dat") || s.has("gameexe.ini"))
            && (s.has("scene.pck") || s.hasFileIn("Data", "scene.pck"))) {
            return EngineType.SIGLUS;
        }

        // RealLive / AVG32：都看 SEEN.TXT，靠文件头区分
        if (s.has("seen.txt")) {
            File seen = s.files.get("seen.txt");
            return startsWith(seen, "PACL") ? EngineType.AVG32 : EngineType.REALLIVE;
        }
        if (s.has("gameexe.ini") && s.hasPrefix("seen", ".txt")) return EngineType.REALLIVE;

        // AliceSoft System 35 / 4 / NNN
        if (s.hasExt(".ald") || s.has("system39.ini") || s.has("system39.ain")
            || s.hasExt(".wai") || s.hasExt(".alk")) {
            return EngineType.XSYS35;
        }
        if (s.has("system40.ini") || s.has("alicestart.ini")) return EngineType.XSYS4;
        if (s.hasFileIn("spt", "sys.spt")) return EngineType.SYSTEMNNN;

        // FVP / CMVS / UK2 / Artemis
        if (s.hasExt(".hcb") || s.hasExt(".bch")) return EngineType.FVP;
        if (s.hasFileIn("data/pack", "script.cpz")) return EngineType.CMVS;
        if (s.has("uk2.cfg")) return EngineType.UK2;
        if (s.hasExt(".pfs")) return EngineType.ARTEMIS;

        // CatSystem2 / YU-RIS
        if (s.hasFileIn("config", "startup.xml") || s.hasExt(".cst") || s.hasExt(".hg3")) {
            return EngineType.CATSYSTEM2;
        }
        if (s.has("yscfg.dat") || s.hasExt(".ypf") || s.hasExt(".ymv")) return EngineType.YURIS;

        // Kirikiri / ONScripter
        if (s.hasExt(".xp3") || s.has("startup.tjs")) return EngineType.KIRIKIRI;
        if (s.has("nscript.dat") || s.hasExt(".nsa") || s.hasExt(".ns2")) return EngineType.ONS;

        // Tyrano / Ren'Py / Web
        if (s.has("index.html") && s.subdir("tyrano") != null) return EngineType.TYRANO;
        if (s.hasExt(".rpa") || s.hasFileIn("game", "script.rpy") || s.subdir("renpy") != null) {
            return EngineType.RENPY;
        }
        if (s.has("globaldata.vndata")) return EngineType.VN;

        // RPG Maker 系列
        if (s.hasExt(".rgssad") || s.hasExt(".rgss2a") || s.hasExt(".rgss3a")) return EngineType.RPGMAKER;
        if (s.hasFileIn("www/js", "rmmz_core.js") || s.hasFileIn("js", "rmmz_core.js")) return EngineType.RPG_MZ;
        if (s.hasFileIn("www/js", "rpg_core.js") || s.hasFileIn("js", "rpg_core.js")) return EngineType.RPG_MV;

        // Godot（.pck 包）与 Flash
        if (s.hasExt(".pck")) return EngineType.GODOT4;
        if (s.hasExt(".swf")) return EngineType.RUFFLE;

        return EngineType.PC;
    }

    private static boolean hasWarHeader(Scan s) {
        for (Map.Entry<String, File> e : s.files.entrySet()) {
            if (!e.getKey().endsWith(".war")) continue;
            if (startsWith(e.getValue(), "WARC")) return true;
        }
        return false;
    }

    private static boolean containsAscii(File file, String needle) {
        byte[] data = readHead(file, ARC_SNIFF_BYTES);
        if (data == null) return false;
        byte[] needleBytes = needle.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        outer:
        for (int i = 0; i <= data.length - needleBytes.length; i++) {
            for (int j = 0; j < needleBytes.length; j++) {
                if (data[i + j] != needleBytes[j]) continue outer;
            }
            return true;
        }
        return false;
    }

    private static boolean startsWith(File file, String magic) {
        byte[] data = readHead(file, magic.length());
        if (data == null || data.length < magic.length()) return false;
        byte[] m = magic.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        for (int i = 0; i < m.length; i++) if (data[i] != m[i]) return false;
        return true;
    }

    private static byte[] readHead(File file, int max) {
        if (file == null || !file.isFile()) return null;
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[(int) Math.min(max, file.length())];
            int read = 0;
            while (read < buf.length) {
                int n = in.read(buf, read, buf.length - read);
                if (n < 0) break;
                read += n;
            }
            if (read == buf.length) return buf;
            byte[] trimmed = new byte[read];
            System.arraycopy(buf, 0, trimmed, 0, read);
            return trimmed;
        }
        catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ 缓存与补全

    /** 读 `.desktop` 里缓存的引擎；没有就检测并写回。 */
    public static EngineType ensure(Container container, File shortcutFile, File gameDir) {
        Shortcut shortcut = null;
        try {
            if (shortcutFile != null && shortcutFile.isFile()) shortcut = new Shortcut(container, shortcutFile);
        }
        catch (Throwable ignored) {}
        return ensure(shortcut, gameDir);
    }

    public static EngineType ensure(Shortcut shortcut, File gameDir) {
        EngineType stored = parse(shortcut != null ? shortcut.getExtra(EXTRA_ENGINE) : null);
        // PC 是「没认出来」的兜底值：识别规则补充后要能自愈，不能一直沿用旧缓存。
        if (stored != null && stored != EngineType.PC) return stored;

        EngineType detected = detect(gameDir);
        if (shortcut != null && detected != stored) {
            shortcut.putExtra(EXTRA_ENGINE, detected.name());
            shortcut.saveData();
        }
        if (detected != stored) Log.i(TAG, "detected " + detected.name() + " for " + (gameDir != null ? gameDir.getName() : "?"));
        return detected;
    }

    /** 给库里所有还没写引擎标记的老条目补一遍检测。返回是否改动过任何条目。 */
    public static boolean backfill(List<Container> containers) {
        boolean changed = false;
        if (containers == null) return false;
        for (Container container : containers) {
            List<ToriiGame> games = ToriiLibrary.list(container);
            for (ToriiGame game : games) {
                if (game.engineTagged) continue;
                ensure(container, game.shortcutFile, game.dir());
                changed = true;
            }
        }
        return changed;
    }

    private static EngineType parse(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        try {
            return EngineType.valueOf(raw);
        }
        catch (IllegalArgumentException e) {
            return null;
        }
    }
}
