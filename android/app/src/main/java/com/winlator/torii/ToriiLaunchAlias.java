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
 * 需要时再给 exe 建一个 ASCII 文件名符号链接，让 WinHandler 看到的路径永远是 ASCII。
 * 编码得下的普通游戏（绝大多数）完全不走这里，行为不变。
 */
public final class ToriiLaunchAlias {
    private ToriiLaunchAlias() {}

    /**
     * @return 需要别名时返回 {ASCII 工作目录 DOS 路径, ASCII exe 文件名}；否则返回 null。
     */
    public static String[] prepare(Container container, String execDosPath, String locale) {
        if (container == null || execDosPath == null || execDosPath.isEmpty()) return null;
        try {
            String filename = FileUtils.getName(execDosPath);
            String execDir = FileUtils.getDirname(execDosPath);
            if (filename.isEmpty() || execDir.isEmpty()) return null;

            Charset charset = charsetForLocale(locale);
            boolean dirOk = canEncode(charset, execDir);
            boolean fileOk = canEncode(charset, filename);
            if (dirOk && fileOk) return null;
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

            // 目录或 exe 名有任意一项超出当前代码页时，exe 也统一用 ASCII 别名，
            // 这样 WinHandler 整条命令行的路径都能被任何区域设置正确解码。
            String aliasName = "__torii_launch_" + Integer.toHexString(filename.hashCode()) + ".exe";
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

            String aliasDirDos = WineUtils.unixToDOSPath(aliasDir.getAbsolutePath(), container);
            if (aliasDirDos == null || aliasDirDos.isEmpty()) { ToriiCompat.note("alias fail dos=" + aliasDir); return null; }
            if (!isAscii(aliasDirDos) || !isAscii(aliasName)) { ToriiCompat.note("alias fail ascii " + aliasDirDos + " " + aliasName); return null; }

            ToriiCompat.note("launch alias " + aliasDirDos + "\\" + aliasName + " -> " + execDosPath);
            return new String[]{aliasDirDos, aliasName};
        }
        catch (Throwable t) {
            return null;
        }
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
