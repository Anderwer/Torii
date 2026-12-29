package com.winlator.torii;

import android.os.Environment;
import android.util.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.Locale;

/**
 * 游戏目录里 MOVIE 视频文件的兼容处理（跳过过场、8.3 文件名还原）。
 * 无状态静态方法，不依赖 Activity。
 */
public final class ToriiMovieCompat {
    private static final String TAG = "ToriiMovie";

    private ToriiMovieCompat() {}

    /** 是不是 MOVIE 目录里的视频后缀（ISO 里被压成 8.3 短名的那些）。 */
    private static boolean isMovieFile(String lowerName) {
        return lowerName.endsWith(".mpg") || lowerName.endsWith(".mpeg")
            || lowerName.endsWith(".wmv") || lowerName.endsWith(".avi");
    }

    /**
     * 「跳过过场动画」开关：/sdcard/torii_skip_movie 存在时，把 MOVIE 目录里的
     * 视频文件临时改名加 .off，引擎发现文件不在就不进 DirectShow。
     * 注意：本作引擎会先建 VMR 再问尺寸，所以这个开关对它无效（留着给别的游戏）。
     */
    public static void applyMovieSkipSwitch(File gameDir) {
        if (gameDir == null || !gameDir.isDirectory()) return;

        boolean skip = new File(Environment.getExternalStorageDirectory(), "torii_skip_movie").exists();
        File movieDir = null;
        File[] dirs = gameDir.listFiles();
        if (dirs != null) {
            for (File d : dirs) {
                if (d.isDirectory() && d.getName().equalsIgnoreCase("movie")) { movieDir = d; break; }
            }
        }
        if (movieDir == null) movieDir = gameDir;

        File[] files = movieDir.listFiles();
        if (files == null) return;

        int changed = 0;
        for (File file : files) {
            String name = file.getName();
            String lower = name.toLowerCase(Locale.ENGLISH);
            if (skip) {
                if (isMovieFile(lower)) {
                    if (file.renameTo(new File(movieDir, name + ".off"))) changed++;
                }
            }
            else if (lower.endsWith(".off")) {
                String base = name.substring(0, name.length() - 4).toLowerCase(Locale.ENGLISH);
                if (isMovieFile(base)) {
                    if (file.renameTo(new File(movieDir, name.substring(0, name.length() - 4)))) changed++;
                }
            }
        }
        if (changed > 0) {
            Log.i(TAG, (skip ? "skipped " : "restored ") + changed + " movie files in " + movieDir);
        }
    }

    /**
     * 把 ISO 里被压成 8.3 的动画文件名还原成游戏真正要找的名字。
     *
     * <p>真机日志实锤：引擎调用 <code>FilterGraph2_RenderFile("movie/WitchParade_OP.mpg")</code>，
     * 文件不存在（0x80070002）→ graph 里没有源 → VMR 输入引脚是空的 →
     * 引擎一问 <code>GetNativeVideoSize</code> 就在 quartz 里解引用崩掉。
     *
     * <p>setup.exe（Inno Setup）的清单里写的是
     * <code>{src}\Input\movie\WitchParade_OP.mpg</code>、<code>WitchParade_ED_1st_arisa.mpg</code>……
     * 但 ISO 的 9660 主记录只有 <code>WITCHPAR.MPG</code> / <code>WITCHPA2..9.MPG</code> 这种 8.3 名，
     * 我们用 ISO 直装没走过 setup.exe，名字就没被还原。
     *
     * <p>映射靠字节数定，不猜：最大的是 OP，两组各 4 个相同大小的分别是 ED_1st / ED_2nd
     * （同组内容完全相同，组内怎么对都行）。用软链接，1.8GB 不占第二份空间。
     */
    public static void fixMovieFileNames(File gameDir) {
        if (gameDir == null || !gameDir.isDirectory()) return;

        File srcDir = new File(gameDir, "MOVIE");
        if (!srcDir.isDirectory()) srcDir = gameDir;
        File dstDir = new File(gameDir, "movie");

        File op = new File(dstDir, "WitchParade_OP.mpg");
        if (op.isFile()) return;

        File[] all = srcDir.listFiles();
        if (all == null) return;

        ArrayList<File> vids = new ArrayList<>();
        for (File f : all) {
            if (!f.isFile()) continue;
            String n = f.getName().toLowerCase(Locale.ENGLISH);
            if (isMovieFile(n))
                vids.add(f);
        }
        if (vids.size() < 5) return;

        vids.sort((a, b) -> Long.compare(b.length(), a.length()));

        final String[] ed1 = {"WitchParade_ED_1st_arisa.mpg", "WitchParade_ED_1st_azuki.mpg",
                              "WitchParade_ED_1st_carol.mpg", "WitchParade_ED_1st_sasya.mpg"};
        final String[] ed2 = {"WitchParade_ED_2nd_arisa.mpg", "WitchParade_ED_2nd_azuki.mpg",
                              "WitchParade_ED_2nd_carol.mpg", "WitchParade_ED_2nd_sasya.mpg"};

        if (!dstDir.isDirectory() && !dstDir.mkdirs()) return;

        int made = 0;
        made += linkMovie(vids.get(0), new File(dstDir, "WitchParade_OP.mpg"));
        for (int i = 0; i < 4 && 1 + i < vids.size(); i++)
            made += linkMovie(vids.get(1 + i), new File(dstDir, ed1[i]));
        for (int i = 0; i < 4 && 5 + i < vids.size(); i++)
            made += linkMovie(vids.get(5 + i), new File(dstDir, ed2[i]));

        Log.i(TAG, "movie names restored: " + made + " links in " + dstDir
                + " (op=" + vids.get(0).getName() + ")");
    }

    /** 先试软链接（省 1.8GB），不支持就退回重命名。 */
    private static int linkMovie(File source, File target) {
        target.delete();
        try {
            android.system.Os.symlink(source.getAbsolutePath(), target.getAbsolutePath());
            return 1;
        }
        catch (Throwable ignored) {}
        return source.renameTo(target) ? 1 : 0;
    }
}
