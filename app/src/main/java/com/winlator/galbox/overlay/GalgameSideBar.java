package com.winlator.galbox.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.winlator.renderer.ViewTransformation;
import com.winlator.xserver.Pointer;
import com.winlator.xserver.XKeycode;
import com.winlator.xserver.XServer;

import java.util.ArrayList;
import java.util.List;

/**
 * 两侧黑边上的 Galgame 快捷键条。
 *
 * <p>画面是 4:3 或 16:9 而手机屏更宽，两边必然留黑边。这里把黑边用起来，放常用的视觉小说快捷键：
 * 快进（按住 Ctrl）、自动、历史（滚轮）、右键（隐藏 UI/呼菜单）、系统（Esc）、存档/读档。
 *
 * <p>只占黑边，永远不盖住游戏画面；黑边太窄（竖屏或全屏拉伸）就自动隐藏。触摸只在自己画出来的
 * 按钮上消费，其它位置一律放行给下面的 {@code TouchpadViewV4}。
 */
public class GalgameSideBar extends View {

    private static final int ACT_KEY_HOLD = 0;   // 按住期间发送按键（快进用 Ctrl）
    private static final int ACT_KEY_TAP = 1;    // 点一下发一次按下+抬起
    private static final int ACT_RIGHT_CLICK = 2;
    private static final int ACT_WHEEL_UP = 3;
    private static final int ACT_WHEEL_DOWN = 4;

    private static class Button {
        final String label;
        final int action;
        final XKeycode keycode;
        final boolean right;
        RectF rect = new RectF();

        Button(String label, int action, XKeycode keycode) {
            this.label = label;
            this.action = action;
            this.keycode = keycode;
            this.right = false;
        }

        Button(String label, int action) {
            this(label, action, null);
        }
    }

    private final XServer xServer;
    private final List<Button> leftButtons = new ArrayList<>();
    private final List<Button> rightButtons = new ArrayList<>();
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private final ViewTransformation viewTransformation = new ViewTransformation();

    private int pressedIndex = -1;
    private boolean pressedInRight = false;
    private boolean holdingKey = false;

    public GalgameSideBar(Context context, XServer xServer) {
        super(context);
        this.xServer = xServer;
        this.density = context.getResources().getDisplayMetrics().density;

        setLayoutParams(new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        setWillNotDraw(false);

        fillPaint.setColor(0xCC15151C);
        strokePaint.setColor(0x33FFFFFF);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(density);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(13 * density);
        textPaint.setTypeface(Typeface.DEFAULT_BOLD);
        textPaint.setTextAlign(Paint.Align.CENTER);

        leftButtons.add(new Button("快进", ACT_KEY_HOLD, XKeycode.KEY_CTRL_L));
        leftButtons.add(new Button("自动", ACT_KEY_TAP, XKeycode.KEY_A));
        leftButtons.add(new Button("历史↑", ACT_WHEEL_UP));
        leftButtons.add(new Button("历史↓", ACT_WHEEL_DOWN));

        rightButtons.add(new Button("右键", ACT_RIGHT_CLICK));
        rightButtons.add(new Button("系统", ACT_KEY_TAP, XKeycode.KEY_ESC));
        rightButtons.add(new Button("存档", ACT_KEY_TAP, XKeycode.KEY_Q));
        rightButtons.add(new Button("读档", ACT_KEY_TAP, XKeycode.KEY_L));
    }

    /** 画面在屏幕上的实际区域；返回 null 表示铺满（没有黑边，不需要这层）。 */
    private RectF computeDisplayRect() {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0 || xServer == null || xServer.getRenderer() == null) return null;

        viewTransformation.update(w, h, xServer.screenInfo.width, xServer.screenInfo.height);
        if (xServer.getRenderer().isFullscreen()) return null;

        RectF rect = new RectF(
            viewTransformation.viewOffsetX,
            viewTransformation.viewOffsetY,
            viewTransformation.viewOffsetX + viewTransformation.viewWidth,
            viewTransformation.viewOffsetY + viewTransformation.viewHeight);
        return rect;
    }

    private void layoutButtons() {
        RectF display = computeDisplayRect();
        for (Button button : leftButtons) button.rect.setEmpty();
        for (Button button : rightButtons) button.rect.setEmpty();
        if (display == null) return;

        float padding = 6 * density;
        float gap = 8 * density;
        float buttonHeight = 46 * density;
        float radius = 10 * density;

        layoutColumn(leftButtons, 0, display.left, padding, gap, buttonHeight, radius);
        layoutColumn(rightButtons, display.right, getWidth(), padding, gap, buttonHeight, radius);
    }

    private void layoutColumn(List<Button> buttons, float barStart, float barEnd,
                              float padding, float gap, float buttonHeight, float radius) {
        float barWidth = barEnd - barStart;
        if (barWidth < 44 * density) return;   // 黑边太窄，留给画面

        float left = barStart + padding;
        float right = barEnd - padding;
        float total = buttons.size() * buttonHeight + (buttons.size() - 1) * gap;
        float top = (getHeight() - total) / 2;
        for (Button button : buttons) {
            button.rect.set(left, top, right, top + buttonHeight);
            top += buttonHeight + gap;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        layoutButtons();
        drawColumn(canvas, leftButtons, false);
        drawColumn(canvas, rightButtons, true);
    }

    private void drawColumn(Canvas canvas, List<Button> buttons, boolean isRight) {
        for (int i = 0; i < buttons.size(); i++) {
            Button button = buttons.get(i);
            if (button.rect.isEmpty()) continue;
            boolean pressed = pressedIndex == i && pressedInRight == isRight;
            fillPaint.setColor(pressed ? 0xCC3B6EF6 : 0xCC15151C);
            canvas.drawRoundRect(button.rect, 10 * density, 10 * density, fillPaint);
            canvas.drawRoundRect(button.rect, 10 * density, 10 * density, strokePaint);
            float centerY = button.rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2;
            canvas.drawText(button.label, button.rect.centerX(), centerY, textPaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            layoutButtons();
            int hit = findButton(event.getX(), event.getY());
            if (hit == Integer.MIN_VALUE) return false;   // 不在按钮上：交给下面的触控板

            pressedInRight = hit >= 1000;
            pressedIndex = hit % 1000;
            List<Button> buttons = pressedInRight ? rightButtons : leftButtons;
            press(buttons.get(pressedIndex));
            invalidate();
            return true;
        }

        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (pressedIndex >= 0) {
                List<Button> buttons = pressedInRight ? rightButtons : leftButtons;
                release(buttons.get(pressedIndex));
                pressedIndex = -1;
                invalidate();
            }
            return true;
        }
        return pressedIndex >= 0;
    }

    /** 命中返回「下标」（右侧 +1000），未命中返回 {@link Integer#MIN_VALUE}。 */
    private int findButton(float x, float y) {
        for (int i = 0; i < leftButtons.size(); i++) {
            if (leftButtons.get(i).rect.contains(x, y)) return i;
        }
        for (int i = 0; i < rightButtons.size(); i++) {
            if (rightButtons.get(i).rect.contains(x, y)) return 1000 + i;
        }
        return Integer.MIN_VALUE;
    }

    private void press(Button button) {
        try {
            switch (button.action) {
                case ACT_KEY_HOLD:
                    xServer.injectKeyPress(button.keycode);
                    holdingKey = true;
                    break;
                case ACT_KEY_TAP:
                    xServer.injectKeyPress(button.keycode);
                    xServer.injectKeyRelease(button.keycode);
                    break;
                case ACT_RIGHT_CLICK:
                    xServer.injectPointerButtonPress(Pointer.Button.BUTTON_RIGHT);
                    xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_RIGHT);
                    break;
                case ACT_WHEEL_UP:
                    xServer.injectPointerButtonPress(Pointer.Button.BUTTON_SCROLL_UP);
                    xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_SCROLL_UP);
                    break;
                case ACT_WHEEL_DOWN:
                    xServer.injectPointerButtonPress(Pointer.Button.BUTTON_SCROLL_DOWN);
                    xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_SCROLL_DOWN);
                    break;
            }
        }
        catch (Throwable ignored) {}
    }

    private void release(Button button) {
        try {
            if (button.action == ACT_KEY_HOLD && holdingKey) {
                xServer.injectKeyRelease(button.keycode);
                holdingKey = false;
            }
        }
        catch (Throwable ignored) {}
    }
}
