package com.winlator.renderer;

import com.winlator.xserver.ScreenInfo;

public class FullscreenTransformation {
    public short x;
    public short y;
    public short width;
    public short height;

    /** 铺满整个 X 屏（不做等比留边），把标题栏/白边框藏掉，画面仍在 16:9 X 屏内。 */
    public void fill(ScreenInfo screenInfo) {
        this.x = 0;
        this.y = 0;
        this.width = screenInfo.width;
        this.height = screenInfo.height;
    }
}
