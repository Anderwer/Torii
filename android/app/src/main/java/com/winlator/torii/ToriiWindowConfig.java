package com.winlator.torii;

import android.util.Log;

import com.winlator.container.Container;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 修正游戏自己保存的窗口位置。
 *
 * <p>部分引擎（Escu:de 的 config_cn.cfg 等）会把上一次在 PC 大桌面上的窗口坐标写进配置。
 * 到了 1280×720 的容器桌面里，窗口一开局就超出屏幕，Wine 会把客户区裁到屏幕内并按裁剪后的
 * 尺寸钳制鼠标坐标，表现为「标题画面能看到、菜单点不到」。启动前把越界的 WindowLeft/Top
 * 拉回屏幕内即可，窗口尺寸保持不变。
 */
public final class ToriiWindowConfig {
    private static final String TAG = "ToriiCompat";
    private static final int MAX_FILE_BYTES = 64 * 1024;
    private static final Pattern LEFT = Pattern.compile("(?im)^([ \\t]*WindowLeft[ \\t]*=[ \\t]*)(-?\\d+)");
    private static final Pattern TOP = Pattern.compile("(?im)^([ \\t]*WindowTop[ \\t]*=[ \\t]*)(-?\\d+)");
    private static final Pattern WIDTH = Pattern.compile("(?im)^([ \\t]*WindowWidth[ \\t]*=[ \\t]*)(-?\\d+)");
    private static final Pattern HEIGHT = Pattern.compile("(?im)^([ \\t]*WindowHeight[ \\t]*=[ \\t]*)(-?\\d+)");

    private ToriiWindowConfig() {}

    public static void sanitize(Container container, File gameDir) {
        if (container == null || gameDir == null || !gameDir.isDirectory()) return;
        int[] screen = parseScreenSize(container.getScreenSize());
        if (screen == null) return;
        sanitizeDir(gameDir, screen[0], screen[1], 0);
    }

    private static void sanitizeDir(File dir, int screenW, int screenH, int depth) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File file : files) {
            if (file.isDirectory()) {
                if (depth < 1) sanitizeDir(file, screenW, screenH, depth + 1);
                continue;
            }
            String name = file.getName().toLowerCase(Locale.ROOT);
            if (!(name.endsWith(".cfg") || name.endsWith(".ini") || name.endsWith(".conf"))) continue;
            if (file.length() <= 0 || file.length() > MAX_FILE_BYTES) continue;
            sanitizeFile(file, screenW, screenH);
        }
    }

    private static void sanitizeFile(File file, int screenW, int screenH) {
        try {
            byte[] data = readAll(file);
            String text = new String(data, StandardCharsets.ISO_8859_1);
            Matcher ml = LEFT.matcher(text);
            Matcher mt = TOP.matcher(text);
            Matcher mw = WIDTH.matcher(text);
            Matcher mh = HEIGHT.matcher(text);
            if (!ml.find() || !mt.find() || !mw.find() || !mh.find()) return;
            int left = parseInt(ml.group(2));
            int top = parseInt(mt.group(2));
            int width = parseInt(mw.group(2));
            int height = parseInt(mh.group(2));
            if (width <= 0 || height <= 0) return;
            if (left >= 0 && top >= 0 && left + width <= screenW && top + height <= screenH) return;

            int newLeft = width >= screenW ? 0 : Math.max(0, Math.min(left, screenW - width));
            int newTop = height >= screenH ? 0 : Math.max(0, Math.min(top, screenH - height));
            if (newLeft == left && newTop == top) return;

            String out = LEFT.matcher(text).replaceFirst("$1" + newLeft);
            out = TOP.matcher(out).replaceFirst("$1" + newTop);
            writeAll(file, out.getBytes(StandardCharsets.ISO_8859_1));
            Log.i(TAG, "window config " + file.getName() + " " + left + "," + top + " -> " + newLeft + "," + newTop
                    + " (screen " + screenW + "x" + screenH + ")");
        }
        catch (Throwable t) {
            Log.w(TAG, "window config sanitize failed: " + file.getName(), t);
        }
    }

    private static int[] parseScreenSize(String value) {
        if (value == null) return null;
        int sep = value.indexOf('x');
        if (sep < 0) return null;
        try {
            int w = Integer.parseInt(value.substring(0, sep).trim());
            int h = Integer.parseInt(value.substring(sep + 1).trim());
            return w > 0 && h > 0 ? new int[]{w, h} : null;
        }
        catch (NumberFormatException e) {
            return null;
        }
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value);
        }
        catch (NumberFormatException e) {
            return 0;
        }
    }

    private static byte[] readAll(File file) throws Exception {
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] data = new byte[(int) file.length()];
            int off = 0;
            while (off < data.length) {
                int n = in.read(data, off, data.length - off);
                if (n < 0) break;
                off += n;
            }
            return data;
        }
    }

    private static void writeAll(File file, byte[] data) throws Exception {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(data);
        }
    }
}
