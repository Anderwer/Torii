package com.winlator.core;

import com.winlator.xserver.Window;
import com.winlator.xserver.XServer;

import java.util.List;

/**
 * 让容器里的游戏窗口「自动铺满虚拟桌面」的兜底手段。
 *
 * <p>很多 Galgame 引擎不认 {@code Alt+Enter}（这套 TamoSys 就是一例），打开时只给一个 1960×1102
 * 之类的窗口，桌面里剩一大圈黑。酒（wine）自带的窗口管理器支持标准的标题栏双击最大化，
 * 所以这里直接在游戏窗口标题栏中间双击两下 —— 效果等于用户在 Windows 上双击标题栏。
 */
public final class GameWindowMaximizer {
    private GameWindowMaximizer() {}

    /** 找到游戏主窗口（可渲染、非桌面、带标题栏）。 */
    public static Window findMainWindow(XServer xServer) {
        try {
            return findMainWindow(xServer.windowManager.rootWindow, true);
        }
        catch (Throwable t) {
            return null;
        }
    }

    private static Window findMainWindow(Window window, boolean isRoot) {
        if (window == null) return null;
        if (!isRoot && window.isRenderable() && !window.isDesktopWindow()
                && !window.hasNoDecorations()
                && !window.getClassName().isEmpty()) {
            return window;
        }
        List<Window> children = window.getChildren();
        for (Window child : children) {
            Window found = findMainWindow(child, false);
            if (found != null) return found;
        }
        return null;
    }

    /** 在标题栏中间双击，触发 wine WM 的最大化。返回是否发出了点击。 */
    public static boolean doubleClickTitleBar(XServer xServer) {
        Window window = findMainWindow(xServer);
        if (window == null) return false;

        int clickX = window.getRootX() + window.getWidth() / 2;
        // 标题栏在窗口内容上方；wine 的装饰高度大约 18-24px，往下留一点余量取 -8
        int clickY = Math.max(2, window.getRootY() - (int) (8 * 1.0f));

        xServer.injectPointerMove(clickX, clickY);
        for (int i = 0; i < 2; i++) {
            xServer.injectPointerButtonPress(com.winlator.xserver.Pointer.Button.BUTTON_LEFT);
            xServer.injectPointerButtonRelease(com.winlator.xserver.Pointer.Button.BUTTON_LEFT);
        }
        return true;
    }
}
