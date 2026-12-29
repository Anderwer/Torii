package com.winlator.renderer;

import com.winlator.xserver.ScreenInfo;

public class FullscreenTransformation {
    public short x;
    public short y;
    public short width;
    public short height;
    public int sourceX;
    public int sourceY;
    public int sourceWidth;
    public int sourceHeight;

    /** 等比缩放并居中到 X 屏：16:9 游戏铺满，4:3 等游戏两侧留黑，不拉伸画面。 */
    public void fit(ScreenInfo screenInfo, int sx, int sy, int sw, int sh) {
        this.sourceX = Math.max(0, sx);
        this.sourceY = Math.max(0, sy);
        this.sourceWidth = Math.max(1, sw);
        this.sourceHeight = Math.max(1, sh);
        float scale = Math.min((float)screenInfo.width / sourceWidth, (float)screenInfo.height / sourceHeight);
        int w = Math.max(1, Math.round(sourceWidth * scale));
        int h = Math.max(1, Math.round(sourceHeight * scale));
        this.width = (short)Math.min(w, screenInfo.width);
        this.height = (short)Math.min(h, screenInfo.height);
        this.x = (short)((screenInfo.width - this.width) / 2);
        this.y = (short)((screenInfo.height - this.height) / 2);
    }
}
