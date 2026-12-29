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

    /**
     * 某些引擎（如 BGI/Ethornell）会把窗口摆到桌面外或偏离屏幕，导致画面被裁、
     * 点击落不到按钮上。窗口映射时把它挪回屏幕内，不改大小。
     */
    public static void moveIntoView(XServer xServer, Window window) {
        if (xServer == null || window == null) return;
        try {
            if (window.isDesktopWindow() || !window.isRenderable() || window.getClassName().isEmpty()) return;
            Window parent = window.getParent();
            if (parent == null) return;
            if (parent != xServer.windowManager.rootWindow && !parent.isDesktopWindow()) return;
            int sw = xServer.screenInfo.width, sh = xServer.screenInfo.height;
            int w = window.getWidth(), h = window.getHeight();
            if (sw <= 0 || sh <= 0 || w <= 0 || h <= 0) return;
            int rx = window.getRootX(), ry = window.getRootY();
            if (rx >= 0 && ry >= 0 && rx + w <= sw && ry + h <= sh) return;
            int nx = w >= sw ? 0 : Math.max(0, Math.min(rx, sw - w));
            int ny = h >= sh ? 0 : Math.max(0, Math.min(ry, sh - h));
            if (nx == rx && ny == ry) return;
            int px = parent.getRootX(), py = parent.getRootY();
            int dx = nx - rx, dy = ny - ry;
            xServer.windowManager.moveWindow(window, nx - px, ny - py);
            // Wine 的 XComposite 客户区放在另一个顶层包装窗口里（外框和客户区是兄弟），
            // 只移动外框会让输入仍落在旧位置的客户区窗口上；一起平移包含在其中的兄弟窗口。
            for (Window sibling : parent.getChildren()) {
                if (sibling == window || sibling.isDesktopWindow()) continue;
                int sx = sibling.getRootX(), sy = sibling.getRootY();
                int sw2 = sibling.getWidth(), sh2 = sibling.getHeight();
                if (sx < rx - 24 || sy < ry - 24 || sx + sw2 > rx + w + 24 || sy + sh2 > ry + h + 24) continue;
                xServer.windowManager.moveWindow(sibling, sibling.getX() + dx, sibling.getY() + dy);
            }
        }
        catch (Throwable ignored) {}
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
}
