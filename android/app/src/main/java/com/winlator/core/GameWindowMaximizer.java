package com.winlator.core;

import com.winlator.xserver.Window;
import com.winlator.xserver.XServer;

import java.util.List;

/**
 * 让容器里的游戏窗口「自动铺满虚拟桌面」。
 *
 * <p>很多 Galgame 引擎不认 {@code Alt+Enter}（这套 TamoSys 就是一例），打开时只给一个
 * 1960×1102 之类的窗口，桌面里剩一大圈黑，而且窗口位置还可能不在正中。
 * 这个应用自带 X server，所以可以直接按 X11 的规矩替客户端做一次「最大化」：
 * 改窗口几何 + 发 STRUCTURE_NOTIFY，引擎会当成用户按了最大化按钮。
 */
public final class GameWindowMaximizer {
    private GameWindowMaximizer() {}

    /**
     * 取「最大的那个可渲染窗口」当主窗口。
     *
     * <p>不能按“有没有窗口装饰”筛：wine 在虚拟桌面模式下自己画标题栏，X 层面这些窗口往往
     * 一个 decoration 都没有 —— 早期版本就是这么筛了个空，导致自动全屏完全不生效。
     */
    public static Window findMainWindow(XServer xServer) {
        try {
            Window best = null;
            long bestArea = 0;
            for (Window candidate : collect(xServer.windowManager.rootWindow, true)) {
                long area = (long) candidate.getWidth() * candidate.getHeight();
                if (area > bestArea) {
                    bestArea = area;
                    best = candidate;
                }
            }
            return best;
        }
        catch (Throwable t) {
            return null;
        }
    }

    private static List<Window> collect(Window window, boolean isRoot) {
        java.util.ArrayList<Window> out = new java.util.ArrayList<>();
        if (window == null) return out;
        if (!isRoot && window.isRenderable() && !window.isDesktopWindow()
                && !window.getClassName().isEmpty()) {
            out.add(window);
        }
        for (Window child : window.getChildren()) out.addAll(collect(child, false));
        return out;
    }

    /** 游戏窗口是否已经铺满桌面（宽高都 >= 屏幕的 92% 就算）。 */
    public static boolean isFullscreen(XServer xServer) {
        Window window = findMainWindow(xServer);
        if (window == null) return false;
        try {
            int screenW = xServer.screenInfo.width;
            int screenH = xServer.screenInfo.height;
            return window.getWidth() >= screenW * 0.92 && window.getHeight() >= screenH * 0.92;
        }
        catch (Throwable t) {
            return false;
        }
    }

    /** 把游戏窗口铺满整个桌面。返回是否真的改了窗口。 */
    public static boolean maximize(XServer xServer) {
        if (xServer == null) return false;
        Window window = findMainWindow(xServer);
        if (window == null) return false;
        try {
            xServer.windowManager.maximizeWindow(window);
            return true;
        }
        catch (Throwable t) {
            return false;
        }
    }
}
