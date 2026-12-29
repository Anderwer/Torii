package com.winlator.torii;

import android.system.Os;

import com.winlator.container.Container;
import com.winlator.core.FileUtils;
import com.winlator.core.WineUtils;

import java.io.File;
import java.nio.charset.Charset;
import java.util.Locale;

/**
 * 启动路径的 ASCII 兜底。
 *
 * <p>Wine 里的 winhandler.exe 通过 ANSI 命令行走 ShellExecute，路径里只要出现当前代码页
 * 表示不了的字（例如 ja_JP/CP932 下的简体「蓝」），就会被转换成 '?'，导致
 * 「ファイルが見つかりません」。这里在路径/文件名超出当前 locale 代码页时，在
 * {@code C:\Galgame\.torii_run\<hash>} 建一个指向真实游戏目录的 ASCII 符号链接，
 * 需要时再给 exe 建一个 ASCII 文件名符号链接：WinHandler 看到的目录永远是 ASCII，
 * exe 名只需当前代码页可编码。编码得下的普通游戏（绝大多数）完全不走这里，行为不变。
 */
public final class ToriiLaunchAlias {
    private ToriiLaunchAlias() {}

    /**
     * @return 需要别名时返回 {ASCII 工作目录 DOS 路径, ASCII exe 文件名}；否则返回 null。
     * @param forceAsciiDir Locale Emulator 启动器会按 ANSI 路径加载同目录 DLL，目录含非 ASCII
     *                      时即使代码页“能编码”也可能被 UTF-8/CP932 混淆，强制走 ASCII 别名。
     */
    public static String[] prepare(Container container, String execDosPath, String locale, boolean forceAsciiDir) {
        if (container == null || execDosPath == null || execDosPath.isEmpty()) return null;
        try {
            cleanupStaleAliases(container, execDosPath);
            String filename = FileUtils.getName(execDosPath);
            String execDir = FileUtils.getDirname(execDosPath);
            if (filename.isEmpty() || execDir.isEmpty()) return null;

            Charset charset = charsetForLocale(locale);
            boolean dirOk = canEncode(charset, execDir);
            boolean fileOk = canEncode(charset, filename);
            if (dirOk && fileOk && !(forceAsciiDir && (!isAscii(execDir) || !isAscii(filename)))) {
                return null;
            }
            ToriiCompat.note("alias need locale=" + locale + " dirOk=" + dirOk + " fileOk=" + fileOk
                + " path=" + execDosPath);

            String exeUnix = WineUtils.dosToUnixPath(execDosPath, container);
            if (exeUnix == null || exeUnix.isEmpty()) { ToriiCompat.note("alias fail unix=" + exeUnix); return null; }
            File actualExe = new File(exeUnix);
            File actualDir = actualExe.getParentFile();
            if (actualDir == null || !actualDir.isDirectory()) { ToriiCompat.note("alias fail dir=" + actualDir); return null; }

            File cDrive = new File(container.getRootDir(), ".wine/drive_c");
            File runRoot = new File(new File(cDrive, ToriiLibrary.GAMES_DIR_NAME), ".torii_run");
            if (!runRoot.isDirectory() && !runRoot.mkdirs()) { ToriiCompat.note("alias fail mkdir=" + runRoot); return null; }

            String id = Integer.toHexString(actualDir.getAbsolutePath().hashCode())
                + "_" + Integer.toHexString(filename.hashCode());
            File aliasDir = new File(runRoot, id);
            if (aliasDir.exists() || FileUtils.isSymlink(aliasDir)) {
                if (!FileUtils.isSymlink(aliasDir)) return null;
                try { Os.remove(aliasDir.getAbsolutePath()); }
                catch (Throwable ignored) {}
            }
            try {
                Os.symlink(actualDir.getAbsolutePath(), aliasDir.getAbsolutePath());
            }
            catch (Throwable t) {
                ToriiCompat.note("alias fail symlink " + t);
                return null;
            }

            // 只有 exe 文件名本身超出当前代码页时才改 ASCII 别名；文件名本来就可用时保留原名，
            // 避免游戏按自身 exe 名做校验（如 Kirikiri 的 "Malformed exe/dll detected"）。
            String aliasName;
            if (!fileOk) {
                aliasName = "__torii_launch_" + Integer.toHexString(filename.hashCode()) + ".exe";
                File aliasExe = new File(actualDir, aliasName);
                try {
                    if (FileUtils.isSymlink(aliasExe)) Os.remove(aliasExe.getAbsolutePath());
                    if (!aliasExe.exists()) Os.symlink(filename, aliasExe.getAbsolutePath());
                }
                catch (Throwable t) {
                    ToriiCompat.note("alias fail exelink " + t);
                    return null;
                }
                if (!aliasExe.exists()) return null;
            }
            else {
                aliasName = filename;
            }

            String aliasDirDos = WineUtils.unixToDOSPath(aliasDir.getAbsolutePath(), container);
            if (aliasDirDos == null || aliasDirDos.isEmpty()) { ToriiCompat.note("alias fail dos=" + aliasDir); return null; }
            if (!isAscii(aliasDirDos) || !canEncode(charset, aliasName)) { ToriiCompat.note("alias fail ascii " + aliasDirDos + " " + aliasName); return null; }

            ToriiCompat.note("launch alias " + aliasDirDos + "\\" + aliasName + " -> " + execDosPath);
            return new String[]{aliasDirDos, aliasName};
        }
        catch (Throwable t) {
            return null;
        }
    }

    /** 删除以前留下的 __torii_launch_*.exe 符号链接：部分引擎（Kirikiri 等）会扫描目录，把符号链接判成 Malformed exe/dll。 */
    private static void cleanupStaleAliases(Container container, String execDosPath) {
        try {
            String exeUnix = WineUtils.dosToUnixPath(execDosPath, container);
            if (exeUnix == null || exeUnix.isEmpty()) return;
            File dir = new File(exeUnix).getParentFile();
            if (dir == null || !dir.isDirectory()) return;
            File[] files = dir.listFiles();
            if (files == null) return;
            for (File f : files) {
                if (!f.getName().startsWith("__torii_launch_") || !FileUtils.isSymlink(f)) continue;
                try { Os.remove(f.getAbsolutePath()); }
                catch (Throwable ignored) {}
            }
        }
        catch (Throwable ignored) {}
    }

    private static Charset charsetForLocale(String locale) {
        try {
            if (locale == null) return null;
            String lower = locale.toLowerCase(Locale.ROOT);
            if (lower.startsWith("zh")) return Charset.forName("GBK");
            if (lower.startsWith("ja")) {
                try { return Charset.forName("windows-31j"); }
                catch (Throwable ignored) { return Charset.forName("Shift_JIS"); }
            }
            if (lower.startsWith("en") || lower.startsWith("c.utf") || lower.equals("c")) {
                return Charset.forName("windows-1252");
            }
        }
        catch (Throwable ignored) {}
        return null;
    }

    private static boolean canEncode(Charset charset, String value) {
        if (charset == null) return isAscii(value);
        try {
            return charset.newEncoder().canEncode(value);
        }
        catch (Throwable t) {
            return false;
        }
    }

    private static boolean isAscii(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) > 127) return false;
        }
        return true;
    }
}
