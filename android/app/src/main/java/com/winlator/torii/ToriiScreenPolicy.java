package com.winlator.torii;

import com.winlator.core.FileUtils;
import com.winlator.torii.core.engine.EngineType;
import com.winlator.xserver.ScreenInfo;

import java.io.File;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * 按游戏引擎决定默认 X 桌面尺寸与窗口学习策略。
 * 无状态静态方法，不依赖 Activity；设备屏幕尺寸由调用方传入。
 */
public final class ToriiScreenPolicy {
    /** Torii 建容器时的默认分辨率；没学到过的游戏回到这里。 */
    private static final String DEFAULT_SCREEN_SIZE = "1280x720";

    private ToriiScreenPolicy() {}

    /** 桌面尺寸不随窗口学习变化的引擎/重打包游戏（固定 1920×1080）。 */
    public static boolean usesFixedDesktop(EngineType engine, File gameDir) {
        return engine == EngineType.ARTEMIS || engine == EngineType.ETHORNELL
            || engine == EngineType.YURIS
            || ToriiGameDataCompat.needsFullHdDesktop(gameDir);
    }

    /**
     * 未指定分辨率时的默认 X 屏尺寸；椎名里緒按 RIO.INI 的原生窗口尺寸（通常是 1920x1080）。
     *
     * <p>Artemis 引擎会按桌面尺寸开窗口，在 1280×720 桌面上窗口（约 1292×732）比桌面还大，
     * Wine 会把客户区裁到桌面范围、鼠标坐标被钳制，标题菜单怎么点都没反应；给 1920×1080
     * 桌面后窗口完整落在桌面内，点击才正常。
     *
     * <p>BGI/Ethornell 游戏窗口固定约 1286×745（1280×720 客户区 + 边框），在 1280×720 桌面上
     * 也会超出被 Wine 裁剪/挪窗后点不到按钮；给 1920×1080 桌面并在窗口出现后自动 Alt+Enter
     * 切全屏（见 XServerDisplayActivity#scheduleForcedFullscreenToggle），画面铺满且点击正常。
     *
     * <p>Yu-Ris 引擎窗口固定约 1245×730，在 1280×720 桌面上窗口高于桌面，标题底部菜单落出
     * 可见区导致点击全无反应；给 1920×1080 桌面后窗口完整显示、菜单可点。
     */
    public static String resolveDefaultScreenSize(EngineType engine, File gameDir,
                                                  int deviceWidth, int deviceHeight) {
        if (engine == EngineType.ARTEMIS) return "1920x1080";
        if (engine == EngineType.ETHORNELL) return "1920x1080";
        if (engine == EngineType.YURIS) return "1920x1080";
        if (ToriiGameDataCompat.needsFullHdDesktop(gameDir)) return "1920x1080";
        if (engine == EngineType.SHIINARIO && gameDir != null) {
            String nativeSize = readRioWindowSize(gameDir, deviceWidth, deviceHeight);
            if (nativeSize != null) return nativeSize;
        }
        return DEFAULT_SCREEN_SIZE;
    }

    /** 读取椎名里緒 RIO.INI 的 WindowWidth/WindowHeight，按设备长短边缩放并取偶数。 */
    public static String readRioWindowSize(File gameDir, int deviceWidth, int deviceHeight) {
        try {
            File ini = new File(gameDir, "RIO.INI");
            if (!ini.isFile()) return null;
            byte[] raw = FileUtils.read(ini);
            if (raw == null) return null;
            String text;
            try {
                text = new String(raw, Charset.forName("Shift_JIS"));
            }
            catch (Exception e) {
                text = new String(raw, StandardCharsets.UTF_8);
            }
            int w = 0, h = 0;
            for (String line : text.split("\n")) {
                String trimmed = line.trim();
                if (trimmed.length() > 12 && trimmed.regionMatches(true, 0, "WindowWidth=", 0, 12)) {
                    try { w = Integer.parseInt(trimmed.substring(12).trim()); } catch (Exception ignored) {}
                }
                else if (trimmed.length() > 13 && trimmed.regionMatches(true, 0, "WindowHeight=", 0, 13)) {
                    try { h = Integer.parseInt(trimmed.substring(13).trim()); } catch (Exception ignored) {}
                }
            }
            if (w < ScreenInfo.MIN_WIDTH || h < ScreenInfo.MIN_HEIGHT) return null;
            int longSide = Math.max(deviceWidth, deviceHeight);
            int shortSide = Math.min(deviceWidth, deviceHeight);
            if (longSide > 0 && shortSide > 0 && (w > longSide || h > shortSide)) {
                float scale = Math.min((float)longSide / w, (float)shortSide / h);
                w = Math.max(ScreenInfo.MIN_WIDTH, (int)Math.floor(w * scale));
                h = Math.max(ScreenInfo.MIN_HEIGHT, (int)Math.floor(h * scale));
            }
            if ((w & 1) != 0) w--;
            if ((h & 1) != 0) h--;
            return w + "x" + h;
        }
        catch (Throwable ignored) {
            return null;
        }
    }
}
