package com.winlator.torii;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.util.Locale;

/**
 * X'moe 汉化加载器兼容（#100《想要传达给你的爱恋（pc）》{@code Koikake_chs.exe}）。
 *
 * <p>这类 loader 很小（136KB，含 {@code .Xmoe} 节），启动后自己以挂起方式创建原版
 * {@code koikake.exe}，再通过 NtAllocateVirtualMemory / NtWriteVirtualMemory /
 * NtSetContextThread / NtResumeThread 远程加载同名的超大中文补丁 DLL
 * （{@code koikake_chs.dll}，90MB）。原生 Wine 下可以加载，但 box64 / 新 WoW64 下远程
 * 加载不生效，loader 静默继续运行原版日文。这里改为用 {@code torii_inject.exe} 直接
 * 启动原版 exe 并注入补丁 DLL，绕过 loader。
 */
public final class ToriiXmoeCompat {
    private static final String TAG = "ToriiXmoe";
    private static final long MAX_LOADER_BYTES = 1024L * 1024;
    private static final long MIN_PATCH_DLL_BYTES = 16L * 1024 * 1024;
    private static final String ALIAS_EXE = "torii_orig.exe";
    private static final String ALIAS_DLL = "torii_patch.dll";

    /** 识别到的 X'moe loader 三件套。 */
    static final class Match {
        final File loader;
        final File original;
        final File dll;

        Match(File loader, File original, File dll) {
            this.loader = loader;
            this.original = original;
            this.dll = dll;
        }
    }

    private ToriiXmoeCompat() {}

    /**
     * 命中 X'moe loader 时设置 wrapper：torii_inject.exe 启动原版 exe 并注入补丁 dll。
     *
     * @return 识别并设置成功返回 true；不是该 loader、缺少注入器或出错时返回 false，
     *         调用方保持原有启动逻辑不变。
     */
    public static boolean prepare(Context context, File gameDir, File launchExe,
                                  ToriiGameCompat.Result result) {
        if (context == null || gameDir == null || !gameDir.isDirectory() || result == null) {
            return false;
        }
        try {
            Match match = findMatch(gameDir, launchExe);
            if (match == null) return false;

            File injector = ToriiCompatAssets.ensureInjector(context, gameDir);
            if (injector == null) {
                Log.w(TAG, "injector unavailable for Xmoe loader " + match.loader.getName());
                return false;
            }
            File originalArg = ToriiGameCompat.ensureAsciiAlias(gameDir, match.original, ALIAS_EXE);
            File dllArg = ToriiGameCompat.ensureAsciiAlias(gameDir, match.dll, ALIAS_DLL);
            if (originalArg == null || dllArg == null) {
                Log.w(TAG, "ASCII alias failed for Xmoe loader " + match.loader.getName());
                return false;
            }

            result.preferredExeFile = match.original;
            result.wrapperFile = injector;
            result.wrapperArgs = "\"" + originalArg.getName() + "\" \"" + dllArg.getName() + "\"";
            Log.i(TAG, "Xmoe loader " + match.loader.getName() + " -> inject "
                + match.dll.getName() + " into " + match.original.getName());
            return true;
        }
        catch (Throwable t) {
            Log.w(TAG, "prepare failed: " + t);
            return false;
        }
    }

    /** 纯文件识别，方便离线用真实游戏目录验证。 */
    static Match findMatch(File gameDir, File launchExe) {
        if (gameDir == null || !gameDir.isDirectory()) return null;
        if (launchExe != null && launchExe.isFile()
            && sameDir(gameDir, launchExe)) {
            Match match = matchLoader(gameDir, launchExe);
            if (match != null) return match;
        }
        File[] files = gameDir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (!f.isFile()) continue;
            if (launchExe != null && f.getAbsolutePath().equals(launchExe.getAbsolutePath())) continue;
            Match match = matchLoader(gameDir, f);
            if (match != null) return match;
        }
        return null;
    }

    private static Match matchLoader(File gameDir, File exe) {
        if (!isXmoeLoader(exe)) return null;
        String name = exe.getName();
        int dot = name.lastIndexOf('.');
        if (dot <= 0) return null;
        String stem = name.substring(0, dot);
        String base = stripChineseSuffix(stem);
        if (base == null || base.isEmpty()) return null;

        File dll = ToriiCompatAssets.findFile(gameDir, stem + ".dll");
        if (dll == null || dll.length() < MIN_PATCH_DLL_BYTES) return null;

        File original = ToriiCompatAssets.findFile(gameDir, base + ".exe");
        if (original == null || original.getName().equalsIgnoreCase(name)) return null;
        return new Match(exe, original, dll);
    }

    /**
     * 小型 loader：>0 且 <1MB，含 ASCII {@code .Xmoe} 节名，或同时含
     * {@code NtSetContextThread} + {@code NtResumeThread} 远程加载特征。
     */
    private static boolean isXmoeLoader(File exe) {
        if (exe == null || !exe.isFile()) return false;
        if (!exe.getName().toLowerCase(Locale.ROOT).endsWith(".exe")) return false;
        long len = exe.length();
        if (len <= 0 || len >= MAX_LOADER_BYTES) return false;
        byte[] data = readSmallFile(exe, (int) len);
        if (data == null) return false;
        if (containsAscii(data, ".Xmoe")) return true;
        return containsAscii(data, "NtSetContextThread")
            && containsAscii(data, "NtResumeThread");
    }

    /** 只读小型 loader（<1MB）；超大补丁 dll 只看长度，绝不整份读入内存。 */
    private static byte[] readSmallFile(File file, int length) {
        byte[] data = new byte[length];
        try (FileInputStream in = new FileInputStream(file)) {
            int off = 0;
            while (off < length) {
                int n = in.read(data, off, length - off);
                if (n < 0) return null;
                off += n;
            }
            return data;
        }
        catch (Throwable t) {
            return null;
        }
    }

    /** 去掉尾部 {@code _chs} / {@code _cn}（大小写不敏感），没有后缀返回 null。 */
    private static String stripChineseSuffix(String stem) {
        String lower = stem.toLowerCase(Locale.ROOT);
        if (lower.endsWith("_chs")) return stem.substring(0, stem.length() - 4);
        if (lower.endsWith("_cn")) return stem.substring(0, stem.length() - 3);
        return null;
    }

    private static boolean containsAscii(byte[] data, String needle) {
        int n = needle.length();
        if (data == null || n == 0 || data.length < n) return false;
        byte first = (byte) needle.charAt(0);
        outer:
        for (int i = 0; i <= data.length - n; i++) {
            if (data[i] != first) continue;
            for (int j = 1; j < n; j++) {
                if (data[i + j] != (byte) needle.charAt(j)) continue outer;
            }
            return true;
        }
        return false;
    }

    private static boolean sameDir(File dir, File file) {
        File parent = file.getParentFile();
        return parent != null && parent.getAbsolutePath().equals(dir.getAbsolutePath());
    }
}
