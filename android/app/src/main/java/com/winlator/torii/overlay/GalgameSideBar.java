package com.winlator.torii.overlay;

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
 * <p>画面是 4:3 或 16:9 而手机屏更宽，两边必然留黑边。这里把黑边用起来，只放最常用的几个：
 * 快进（按住 Ctrl）、历史上下（滚轮）、系统（Esc）、右键（隐藏 UI / 呼菜单）、退出容器。
 *
 * <p>优先放在左右黑边里；3:2 平板等左右没有黑边的场景，贴屏幕左右边缘半透明覆盖，
 * 保持和手机一致的左右两侧布局。触摸只在自己画出来的按钮上消费，其它位置一律放行给下面的
 * {@code TouchpadViewV4}。
 */
public class GalgameSideBar extends View {

    private static final int ACT_KEY_HOLD = 0;   // 按住期间一直发着按键（快进用 Ctrl）
    private static final int ACT_KEY_TAP = 1;    // 点一下发一次按下+抬起
    private static final int ACT_RIGHT_CLICK = 2;
    private static final int ACT_WHEEL_UP = 3;
    private static final int ACT_WHEEL_DOWN = 4;
    private static final int ACT_EXIT = 5;       // 交给 Activity 弹确认框，确认后才退出
    private static final int ACT_FULLSCREEN = 6; // 交给 Activity：Torii 合成层无边框全屏放大

    private static class Button {
        final String label;
        final int action;
        final XKeycode keycode;
        final RectF rect = new RectF();

        Button(String label, int action, XKeycode keycode) {
            this.label = label;
            this.action = action;
            this.keycode = keycode;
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

    private Runnable onExitRequested;
    private Runnable onFullscreenRequested;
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
        leftButtons.add(new Button("历史↑", ACT_WHEEL_UP));
        leftButtons.add(new Button("历史↓", ACT_WHEEL_DOWN));

        rightButtons.add(new Button("全屏", ACT_FULLSCREEN));
        rightButtons.add(new Button("系统", ACT_KEY_TAP, XKeycode.KEY_ESC));
        rightButtons.add(new Button("右键", ACT_RIGHT_CLICK));
        rightButtons.add(new Button("退出", ACT_EXIT));
    }

    /** 点「全屏」时回到 Activity：先试常见快捷键，不成就直接最大化。 */
    public void setOnFullscreenRequested(Runnable callback) {
        this.onFullscreenRequested = callback;
    }

    /** 点「退出」时回到 Activity，由它弹确认框；确认了才真的退出容器。 */
    public void setOnExitRequested(Runnable callback) {
        this.onExitRequested = callback;
    }

    /** 画面在屏幕上的实际区域；返回 null 表示铺满（没有黑边，不需要这层）。 */
    private RectF computeDisplayRect() {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0 || xServer == null || xServer.getRenderer() == null) return null;

        viewTransformation.update(w, h, xServer.screenInfo.width, xServer.screenInfo.height);
        if (xServer.getRenderer().isFullscreen()) return null;

        return new RectF(
            viewTransformation.viewOffsetX,
            viewTransformation.viewOffsetY,
            viewTransformation.viewOffsetX + viewTransformation.viewWidth,
            viewTransformation.viewOffsetY + viewTransformation.viewHeight);
    }

    private void layoutButtons() {
        for (Button button : leftButtons) button.rect.setEmpty();
        for (Button button : rightButtons) button.rect.setEmpty();
        RectF display = computeDisplayRect();
        if (display == null) return;

        float padding = 6 * density;
        float gap = 8 * density;
        float buttonHeight = 46 * density;
        float sideWidth = 56 * density;

        // 保持和手机一致的左右两侧布局：有黑边就放在黑边里；3:2 平板上下黑边、
        // 左右没有黑边时，贴着屏幕左右边缘半透明覆盖，避免整条快捷栏在平板上消失。
        float leftBar = display.left;
        float rightBar = getWidth() - display.right;
        float leftEnd = leftBar >= 44 * density ? display.left : Math.max(sideWidth, display.left);
        float rightStart = rightBar >= 44 * density ? display.right : Math.min(getWidth() - sideWidth, display.right);
        layoutColumn(leftButtons, 0, leftEnd, padding, gap, buttonHeight);
        layoutColumn(rightButtons, rightStart, getWidth(), padding, gap, buttonHeight);
    }

    private void layoutColumn(List<Button> buttons, float barStart, float barEnd,
                              float padding, float gap, float buttonHeight) {
        if (barEnd - barStart < 44 * density) return;   // 黑边太窄，留给画面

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
            float radius = 10 * density;
            canvas.drawRoundRect(button.rect, radius, radius, fillPaint);
            canvas.drawRoundRect(button.rect, radius, radius, strokePaint);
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
            press((pressedInRight ? rightButtons : leftButtons).get(pressedIndex));
            invalidate();
            return true;
        }

        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (pressedIndex >= 0) {
                release((pressedInRight ? rightButtons : leftButtons).get(pressedIndex));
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
                case ACT_FULLSCREEN:
                    if (onFullscreenRequested != null) post(onFullscreenRequested);
                    break;
                case ACT_EXIT:
                    if (onExitRequested != null) post(onExitRequested);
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
