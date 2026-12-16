package com.winlator.widget;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Handler;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.winlator.math.Mathf;
import com.winlator.math.XForm;
import com.winlator.renderer.GLRenderer;
import com.winlator.renderer.ViewTransformation;
import com.winlator.xserver.Pointer;
import com.winlator.xserver.XServer;

/**
 * 直接触控（绝对坐标）：手指落在哪，鼠标指针就在哪。
 *
 * <p>V1/V2/V3 是「触控板」语义 —— 手指只管相对位移，指针靠灵敏度 + 加速挪过去，
 * 跟「在手机上点这个按钮」的直觉是反的。这一版把触点直接映射到容器坐标：
 *
 * <ul>
 *   <li>按下：指针立刻跳过去（先移动再判定，游戏不会点错位置）；</li>
 *   <li>拖动：移动超过 10px 就按住左键一路跟手，松手抬起 —— 滑块、拖拽都成立；</li>
 *   <li>轻点：原地补一次按下 / 抬起；</li>
 *   <li>按住 500ms 不动：右键；</li>
 *   <li>双指上下滑：滚轮；双指轻点：右键；四指轻点：打开侧边抽屉。</li>
 * </ul>
 *
 * <p>坐标换算走 {@link ViewTransformation}：有黑边或画面被缩放时，触点先换算成容器坐标再注入，
 * 不会出现「点上面、下面亮」。
 */
public class TouchpadViewV4 extends View implements View.OnCapturedPointerListener {
    private static final int TAP_TRAVEL_PX = 10;
    private static final int LONG_PRESS_MS = 500;
    private static final int TAP_MS = 220;
    /**
     * 轻点时鼠标键按下到松开的间隔。
     *
     * <p>不能按下就立刻松开：Artemis、吉里吉里这类引擎用 {@code GetDeviceState} 轮询鼠标状态，
     * 按下和松开落在同一次轮询里就整次点击都被吞掉 —— 表现是「点哪都没反应，按住不动才有用」。
     * 100ms 在 60Hz 下跨了 6 帧，轮询一定能读到按下的那一帧。
     */
    private static final int CLICK_HOLD_MS = 100;
    private static final float SCROLL_STEP_PX = 40.0f;
    private static final float CURSOR_ACCELERATION = 1.5f;
    private static final float CURSOR_ACCELERATION_THRESHOLD = 6;
    private static final int UPDATE_FORM_DELAYED_TIME = 300;

    private final XServer xServer;
    private final float[] xform = XForm.getInstance();
    private final Handler handler = new Handler();

private float displayOffsetX = 0;
private float displayOffsetY = 0;
private float displayWidth = 0;
private float displayHeight = 0;
// 屏幕点 → 未缩放时的输出坐标（X 屏幕空间）：output = (screen - baseOffset) * baseScale
private float baseOffsetX = 0;
private float baseOffsetY = 0;
private float baseScaleX = 1.0f;
private float baseScaleY = 1.0f;

    private float sensitivity = 1.0f;
    private boolean moveCursorToTouchpoint = true;
    private boolean twoFingersRightClick = true;
    private boolean longPressRightClick = true;
private boolean twoFingersScroll = true;
private boolean pinchZoomEnabled = true;
    private boolean shortDragEnabled = false;
    private boolean dragPressEnabled = true;
    private boolean pointerButtonLeftEnabled = true;
    private boolean pointerButtonRightEnabled = true;
    private boolean touchscreenMouseDisabled = false;
    private boolean swapMouseButtons = false;
    private Runnable fourFingersTapCallback;

    private int numFingers = 0;
    private float downX = 0;
    private float downY = 0;
    private long touchTime = 0;
    private boolean dragging = false;
    private boolean longPressFired = false;
    private boolean twoFingerGesture = false;
    private boolean scrollConsumed = false;
private float lastMidY = 0;
private float scrollAccum = 0;

// ── 双指捏合缩放 / 放大后双指平移（远程桌面式显示缩放，不动游戏本身） ──
private static final int TWO_FINGER_NONE = 0;
private static final int TWO_FINGER_PINCH = 2;
private static final int TWO_FINGER_PAN = 3;
/** 两指间距变化超过 6% 才算捏合，避免和双指滑动（滚轮/平移）抢手势。 */
private static final float PINCH_START_RATIO = 0.06f;
/** 放大后两指中点移动超过这么多像素才算平移。 */
private static final float PAN_START_PX = 8.0f;
private int twoFingerMode = TWO_FINGER_NONE;
private float gestureStartDist = 0;
private float gesturePrevDist = 0;
private float lastMidX = 0;

    // ── 按下/松开的唯一权威状态 ────────────────────────────────────────────
    // 这对字段替代了「靠全局引用计数兜底」的写法。多指、来电、下拉通知、切后台都可能让
    // 系统吞掉 ACTION_UP，只要有一次漏掉 release，guest 就会永久以为左键按着：
    // 画面还在动、键盘还能推进剧情，但点哪都没反应。现在按键的归属记在视图自己身上，
    // 任何一次收尾都会把按住的键全部放掉。
    private boolean leftHeld = false;
    private boolean rightHeld = false;
    private boolean touchDown = false;
    private int lastInjectedX = -1;
    private int lastInjectedY = -1;

    private final Runnable longPressRunnable = () -> {
        if (dragging || longPressFired || numFingers != 1) return;
        longPressFired = true;
        if (longPressRightClick) {
            if (swapMouseButtons) pressLeft();
            else pressRight();
        }
    };

    /** 轻点的收尾：延时松开，见 {@link #CLICK_HOLD_MS}。 */
    private final Runnable clickReleaseRunnable = this::releaseHeldButtons;

    public TouchpadViewV4(Context context, XServer xServer, boolean capturePointerOnExternalMouse) {
        super(context);
        this.xServer = xServer;
        setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setBackground(createTransparentBackground());
        setFocusableInTouchMode(capturePointerOnExternalMouse);
        if (capturePointerOnExternalMouse) {
            setOnCapturedPointerListener(this);
            setOnClickListener(view -> {
                if (requestFocus()) requestPointerCapture();
            });
        }
    }

    private static StateListDrawable createTransparentBackground() {
        StateListDrawable drawable = new StateListDrawable();
        drawable.addState(new int[]{android.R.attr.state_focused}, new ColorDrawable(Color.TRANSPARENT));
        drawable.addState(new int[0], new ColorDrawable(Color.TRANSPARENT));
        return drawable;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateXform(w, h, xServer.screenInfo.width, xServer.screenInfo.height);
    }

private void updateXform(int outerWidth, int outerHeight, int innerWidth, int innerHeight) {
    if (outerWidth <= 0 || outerHeight <= 0 || innerWidth <= 0 || innerHeight <= 0) return;
    ViewTransformation viewTransformation = new ViewTransformation();
    viewTransformation.update(outerWidth, outerHeight, innerWidth, innerHeight);
    float invAspect = 1.0f / viewTransformation.aspect;
    if (!xServer.getRenderer().isFullscreen()) {
        XForm.makeTranslation(xform, -viewTransformation.viewOffsetX, -viewTransformation.viewOffsetY);
        XForm.scale(xform, invAspect, invAspect);
        displayOffsetX = viewTransformation.viewOffsetX;
        displayOffsetY = viewTransformation.viewOffsetY;
        displayWidth = viewTransformation.viewWidth;
        displayHeight = viewTransformation.viewHeight;
        baseOffsetX = viewTransformation.viewOffsetX;
        baseOffsetY = viewTransformation.viewOffsetY;
        baseScaleX = invAspect;
        baseScaleY = invAspect;
    }
    else {
        XForm.makeScale(xform, (float)innerWidth / outerWidth, (float)innerHeight / outerHeight);
        displayOffsetX = 0;
        displayOffsetY = 0;
        displayWidth = outerWidth;
        displayHeight = outerHeight;
        baseOffsetX = 0;
        baseOffsetY = 0;
        baseScaleX = (float)innerWidth / outerWidth;
        baseScaleY = (float)innerHeight / outerHeight;
    }
    applyPinchZoomInverse(innerWidth, innerHeight);
}

/**
 * 显示缩放（双指捏合）的逆变换：触点先换算成「未缩放时的输出坐标」，
 * 再按 (u - 屏幕一半) / zoom + 焦点 换回 X 坐标，保证放大后点哪还是哪。
 */
private void applyPinchZoomInverse(int innerWidth, int innerHeight) {
    GLRenderer renderer = xServer.getRenderer();
    float zoom = renderer.getPinchZoom();
    if (zoom == 1.0f) return;
    XForm.translate(xform, -innerWidth * 0.5f, -innerHeight * 0.5f);
    XForm.scale(xform, 1.0f / zoom, 1.0f / zoom);
    XForm.translate(xform, renderer.getPinchFocusX(), renderer.getPinchFocusY());
}

private void refreshXform() {
    updateXform(getWidth(), getHeight(), xServer.screenInfo.width, xServer.screenInfo.height);
}

private float toBaseX(float screenX) {
    return (screenX - baseOffsetX) * baseScaleX;
}

private float toBaseY(float screenY) {
    return (screenY - baseOffsetY) * baseScaleY;
}

private float pointerDistance(MotionEvent event) {
    if (event.getPointerCount() < 2) return 0;
    float dx = event.getX(0) - event.getX(1);
    float dy = event.getY(0) - event.getY(1);
    return (float)Math.hypot(dx, dy);
}

private float midX(MotionEvent event) {
    float sum = 0;
    int count = Math.max(1, event.getPointerCount());
    for (int i = 0; i < count; i++) sum += event.getX(i);
    return sum / count;
}

/**
 * 双指捏合缩放画面；放大后双指拖动平移。返回 true 表示这次移动已经当成缩放/平移处理掉了
 * （不再走两指滚动）。没放大时双指上下滑仍然是滚轮。
 */
private boolean handlePinchPan(MotionEvent event) {
    if (!pinchZoomEnabled || event.getPointerCount() < 2) return false;
    GLRenderer renderer = xServer.getRenderer();
    float zoom = renderer.getPinchZoom();
    float dist = pointerDistance(event);
    float screenMidX = (event.getX(0) + event.getX(1)) * 0.5f;
    float screenMidY = (event.getY(0) + event.getY(1)) * 0.5f;
    float midOutX = toBaseX(screenMidX);
    float midOutY = toBaseY(screenMidY);
    float halfW = xServer.screenInfo.width * 0.5f;
    float halfH = xServer.screenInfo.height * 0.5f;

    if (twoFingerMode == TWO_FINGER_NONE) {
        if (gestureStartDist <= 0) {
            gestureStartDist = dist;
            gesturePrevDist = dist;
            lastMidX = screenMidX;
            lastMidY = screenMidY;
            return false;
        }
        if (dist > 0 && Math.abs(dist / gestureStartDist - 1.0f) >= PINCH_START_RATIO) {
            twoFingerMode = TWO_FINGER_PINCH;
            gesturePrevDist = dist;
        }
        else if (zoom > 1.001f && Math.hypot(screenMidX - lastMidX, screenMidY - lastMidY) >= PAN_START_PX) {
            twoFingerMode = TWO_FINGER_PAN;
            lastMidX = screenMidX;
            lastMidY = screenMidY;
        }
        else return false;
    }

    if (twoFingerMode == TWO_FINGER_PINCH) {
        float prevDist = gesturePrevDist;
        gesturePrevDist = dist;
        if (prevDist <= 0 || dist <= 0) return true;
        float newZoom = Mathf.clamp(zoom * (dist / prevDist), 1.0f, GLRenderer.MAX_PINCH_ZOOM);
        if (newZoom <= 1.001f) {
            renderer.resetPinchZoom();
            refreshXform();
            return true;
        }
        // 捏合中心下面那一点（缩放前）在缩放后仍留在同一屏幕位置
        float curFx = renderer.getPinchFocusX();
        float curFy = renderer.getPinchFocusY();
        float underX = curFx + (midOutX - halfW) / zoom;
        float underY = curFy + (midOutY - halfH) / zoom;
        float fx = underX - (midOutX - halfW) / newZoom;
        float fy = underY - (midOutY - halfH) / newZoom;
        renderer.setPinchZoom(newZoom, fx, fy);
        refreshXform();
        return true;
    }

    if (twoFingerMode == TWO_FINGER_PAN) {
        float prevOutX = toBaseX(lastMidX);
        float prevOutY = toBaseY(lastMidY);
        lastMidX = screenMidX;
        lastMidY = screenMidY;
        float fx = renderer.getPinchFocusX() - (midOutX - prevOutX) / zoom;
        float fy = renderer.getPinchFocusY() - (midOutY - prevOutY) / zoom;
        renderer.setPinchZoom(zoom, fx, fy);
        refreshXform();
        return true;
    }
    return false;
}

    private boolean isInDisplayArea(float x, float y) {
        if (displayWidth <= 0 || displayHeight <= 0) return true;
        return x >= displayOffsetX && x <= displayOffsetX + displayWidth &&
               y >= displayOffsetY && y <= displayOffsetY + displayHeight;
    }

    /** 屏幕点 → 容器坐标 → 指针绝对移动。像素没变就不发，避免一次拖动灌进几千条无用事件。 */
    private void movePointerTo(float x, float y) {
        if (!isInDisplayArea(x, y)) return;
        float[] tp = XForm.transformPoint(xform, x, y);
        int px = (int)tp[0];
        int py = (int)tp[1];
        px = Math.max(0, Math.min(px, xServer.screenInfo.width - 1));
        py = Math.max(0, Math.min(py, xServer.screenInfo.height - 1));
        if (px == lastInjectedX && py == lastInjectedY) return;
        lastInjectedX = px;
        lastInjectedY = py;
        xServer.injectPointerMove(px, py);
    }

    private void pressLeft() {
        if (!pointerButtonLeftEnabled || leftHeld) return;
        leftHeld = true;
        xServer.injectPointerButtonPress(Pointer.Button.BUTTON_LEFT);
    }

    /** 只松开「本视图按下的」键：多按一次会把别的输入元素的按住状态一起清掉。 */
    private void releaseLeft() {
        if (!leftHeld) return;
        leftHeld = false;
        xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_LEFT);
    }

    private void pressRight() {
        if (!pointerButtonRightEnabled || rightHeld) return;
        rightHeld = true;
        xServer.injectPointerButtonPress(Pointer.Button.BUTTON_RIGHT);
    }

    private void releaseRight() {
        if (!rightHeld) return;
        rightHeld = false;
        xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_RIGHT);
    }

    /** 一次手势收尾时无条件调用：不管走的是哪条分支，离开时都不能带着按下的键。 */
    private void releaseHeldButtons() {
        releaseLeft();
        releaseRight();
    }

    public boolean isTouchDown() {
        return touchDown;
    }

    /** 轻点：按下 → 保持 {@link #CLICK_HOLD_MS} → 松开。见 CLICK_HOLD_MS 的说明。 */
    private void tapButton(boolean right) {
        handler.removeCallbacks(clickReleaseRunnable);
        if (right) pressRight();
        else pressLeft();
        handler.postDelayed(clickReleaseRunnable, CLICK_HOLD_MS);
    }

    private void clickAt(float x, float y) {
        movePointerTo(x, y);
        tapButton(swapMouseButtons);
    }

    private float midY(MotionEvent event) {
        float sum = 0;
        int count = Math.max(1, event.getPointerCount());
        for (int i = 0; i < count; i++) sum += event.getY(i);
        return sum / count;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int toolType = event.getToolType(0);
        if (touchscreenMouseDisabled && toolType != MotionEvent.TOOL_TYPE_STYLUS && !event.isFromSource(InputDevice.SOURCE_MOUSE)) {
            return true;
        }
        if (!isEnabled()) return false;

        int action = event.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                // 新的一次触控序列。上一轮如果因为系统吞掉 UP（来电、下拉通知、切后台、
                // 手势导航抢触摸）而残留了按住的键，这里一次清干净 —— 否则 guest 会一直
                // 以为左键还按着，表现就是「点哪都没反应，但键盘还能推进剧情」。
                handler.removeCallbacks(clickReleaseRunnable);
                if (leftHeld || rightHeld) {
                    leftHeld = false;
                    rightHeld = false;
                    xServer.forceReleasePointerButtons();
                }
                lastInjectedX = -1;
                lastInjectedY = -1;
                touchDown = true;
                numFingers = 1;
                twoFingerGesture = false;
                scrollConsumed = false;
                scrollAccum = 0;
                dragging = false;
                longPressFired = false;
                downX = event.getX();
                downY = event.getY();
                touchTime = System.currentTimeMillis();
                movePointerTo(downX, downY);
                handler.postDelayed(longPressRunnable, LONG_PRESS_MS);
                break;
            }
            case MotionEvent.ACTION_POINTER_DOWN: {
                // 单指 → 多指：单指阶段按住的键必须在此刻放开。多指手势的收尾走 ACTION_UP
                // 的双指分支，那条路径不再负责单指阶段的键，漏在这里就是永久卡住。
                releaseHeldButtons();
                dragging = false;
                longPressFired = false;
                numFingers = event.getPointerCount();
                twoFingerGesture = true;
                handler.removeCallbacks(longPressRunnable);
                lastMidY = midY(event);
                lastMidX = midX(event);
                scrollConsumed = false;
                scrollAccum = 0;
                gestureStartDist = pointerDistance(event);
                gesturePrevDist = gestureStartDist;
                twoFingerMode = TWO_FINGER_NONE;
                break;
            }
            case MotionEvent.ACTION_POINTER_UP: {
                // 多指 → 单指：双指手势到此为止，剩下的手指按新的一段手势处理。
                if (event.getPointerCount() - 1 <= 1) {
                    releaseHeldButtons();
                    twoFingerGesture = false;
                    numFingers = 1;
                    scrollAccum = 0;
                    twoFingerMode = TWO_FINGER_NONE;
                    gestureStartDist = 0;
                    gesturePrevDist = 0;
                }
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                int count = event.getPointerCount();
                if (count >= 2) {
                    numFingers = count;
                    twoFingerGesture = true;
                    if (handlePinchPan(event)) break;
                    if (twoFingersScroll && xServer.getRenderer().getPinchZoom() == 1.0f) {
                        float currentMidY = midY(event);
                        scrollAccum += currentMidY - lastMidY;
                        lastMidY = currentMidY;
                        while (scrollAccum <= -SCROLL_STEP_PX) {
                            scrollAccum += SCROLL_STEP_PX;
                            scrollConsumed = true;
                            xServer.injectPointerButtonPress(Pointer.Button.BUTTON_SCROLL_DOWN);
                            xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_SCROLL_DOWN);
                        }
                        while (scrollAccum >= SCROLL_STEP_PX) {
                            scrollAccum -= SCROLL_STEP_PX;
                            scrollConsumed = true;
                            xServer.injectPointerButtonPress(Pointer.Button.BUTTON_SCROLL_UP);
                            xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_SCROLL_UP);
                        }
                    }
                    break;
                }

                float x = event.getX();
                float y = event.getY();
                movePointerTo(x, y);
                if (Math.hypot(x - downX, y - downY) > TAP_TRAVEL_PX) {
                    handler.removeCallbacks(longPressRunnable);
                    if (!dragging && !longPressFired && dragPressEnabled) {
                        dragging = true;
                        if (swapMouseButtons) pressRight();
                        else pressLeft();
                    }
                }
                break;
            }
            case MotionEvent.ACTION_UP: {
                handler.removeCallbacks(longPressRunnable);
                touchDown = false;
                long duration = System.currentTimeMillis() - touchTime;
                if (twoFingerGesture) {
                    boolean tap = !scrollConsumed && duration < TAP_MS && twoFingersRightClick
                        && !leftHeld && !rightHeld && twoFingerMode == TWO_FINGER_NONE;
                    if (tap) {
                        movePointerTo(event.getX(), event.getY());
                        // 双指轻点 = 右键（交换过按键就是左键）。同样要走「按下保持一会儿」，
                        // 否则轮询型引擎感知不到这次点击。
                        tapButton(!swapMouseButtons);
                    }
                    else releaseHeldButtons();
                    twoFingerGesture = false;
                    numFingers = 0;
                    dragging = false;
                    longPressFired = false;
                    twoFingerMode = TWO_FINGER_NONE;
                    gestureStartDist = 0;
                    gesturePrevDist = 0;
                    break;
                }
                if (dragging || longPressFired || leftHeld || rightHeld) {
                    releaseHeldButtons();
                }
                else if (duration < TAP_MS + 300) {
                    clickAt(event.getX(), event.getY());
                }
                dragging = false;
                longPressFired = false;
                numFingers = 0;
                break;
            }
            case MotionEvent.ACTION_CANCEL: {
                handler.removeCallbacks(longPressRunnable);
                handler.removeCallbacks(clickReleaseRunnable);
                touchDown = false;
                releaseHeldButtons();
                dragging = false;
                longPressFired = false;
                twoFingerGesture = false;
                numFingers = 0;
                twoFingerMode = TWO_FINGER_NONE;
                gestureStartDist = 0;
                gesturePrevDist = 0;
                break;
            }
        }
        return true;
    }

    @Override
    public void setEnabled(boolean enabled) {
        if (!enabled) {
            handler.removeCallbacks(clickReleaseRunnable);
            releaseHeldButtons();
            touchDown = false;
        }
        super.setEnabled(enabled);
    }


    /* ───────────────────────── 外部鼠标 ───────────────────────── */

    public boolean onExternalMouseEvent(MotionEvent event) {
        if (!isEnabled() || !event.isFromSource(InputDevice.SOURCE_MOUSE)) return false;
        int btn = event.getActionButton();
        switch (event.getAction()) {
            case MotionEvent.ACTION_BUTTON_PRESS:
                if (btn == MotionEvent.BUTTON_PRIMARY) pressLeft();
                else if (btn == MotionEvent.BUTTON_SECONDARY) pressRight();
                return true;
            case MotionEvent.ACTION_BUTTON_RELEASE:
                if (btn == MotionEvent.BUTTON_PRIMARY) releaseLeft();
                else if (btn == MotionEvent.BUTTON_SECONDARY) releaseRight();
                return true;
            case MotionEvent.ACTION_HOVER_MOVE: {
                float[] tp = XForm.transformPoint(xform, event.getX(), event.getY());
                xServer.injectPointerMove((int)tp[0], (int)tp[1]);
                return true;
            }
            case MotionEvent.ACTION_SCROLL: {
                float sy = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
                if (sy <= -1) {
                    xServer.injectPointerButtonPress(Pointer.Button.BUTTON_SCROLL_DOWN);
                    xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_SCROLL_DOWN);
                }
                else if (sy >= 1) {
                    xServer.injectPointerButtonPress(Pointer.Button.BUTTON_SCROLL_UP);
                    xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_SCROLL_UP);
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean onCapturedPointer(View view, MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_MOVE) {
            float dx = event.getX() * sensitivity;
            if (Math.abs(dx) > CURSOR_ACCELERATION_THRESHOLD) dx *= CURSOR_ACCELERATION;
            float dy = event.getY() * sensitivity;
            if (Math.abs(dy) > CURSOR_ACCELERATION_THRESHOLD) dy *= CURSOR_ACCELERATION;
            xServer.injectPointerMoveDelta(Mathf.roundPoint(dx), Mathf.roundPoint(dy));
            return true;
        }
        event.setSource(event.getSource() | InputDevice.SOURCE_MOUSE);
        return onExternalMouseEvent(event);
    }

    public void toggleFullscreen() {
        handler.postDelayed(this::refreshXform, UPDATE_FORM_DELAYED_TIME);
    }

    /** 把「屏幕点」当作一次按下/移动/抬起。 */
    public void mouseMove(float x, float y, int action) {
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                downX = x;
                downY = y;
                touchTime = System.currentTimeMillis();
                movePointerTo(x, y);
                break;
            case MotionEvent.ACTION_MOVE:
                movePointerTo(x, y);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                clickAt(x, y);
                break;
        }
    }

    public float[] computeDeltaPoint(float lastX, float lastY, float x, float y) {
        float[] res = new float[2];
        XForm.transformPoint(xform, lastX, lastY, res);
        lastX = res[0];
        lastY = res[1];
        XForm.transformPoint(xform, x, y, res);
        res[0] = res[0] - lastX;
        res[1] = res[1] - lastY;
        return res;
    }

    /* ───────────────────────── setter（与 V1/V2/V3 对齐） ───────────────────────── */

    public void setSensitivity(float value) { sensitivity = value; }
    public float getSensitivity() { return sensitivity; }
    public void setPointerButtonLeftEnabled(boolean b) { pointerButtonLeftEnabled = b; }
    public boolean isPointerButtonLeftEnabled() { return pointerButtonLeftEnabled; }
    public void setPointerButtonRightEnabled(boolean b) { pointerButtonRightEnabled = b; }
    public boolean isPointerButtonRightEnabled() { return pointerButtonRightEnabled; }
    public void setMoveCursorToTouchpoint(boolean b) { moveCursorToTouchpoint = b; }
    public boolean isMoveCursorToTouchpoint() { return moveCursorToTouchpoint; }
    public void setTwoFingersDrag(boolean b) { dragPressEnabled = b; }
    public boolean isTwoFingersDrag() { return dragPressEnabled; }
    public void setTwoFingersRightClick(boolean b) { twoFingersRightClick = b; }
    public boolean isTwoFingersRightClick() { return twoFingersRightClick; }
    public void setLongPressRightClick(boolean b) { longPressRightClick = b; }
    public boolean isLongPressRightClick() { return longPressRightClick; }
    public void setTwoFingersScroll(boolean b) { twoFingersScroll = b; }
    public boolean isTwoFingersScroll() { return twoFingersScroll; }
    public void setPinchZoomEnabled(boolean b) { pinchZoomEnabled = b; }
    public boolean isPinchZoomEnabled() { return pinchZoomEnabled; }
    public void setShortDragEnabled(boolean b) { shortDragEnabled = b; }
    public boolean isShortDragEnabled() { return shortDragEnabled; }
    public void setTouchscreenMouseDisabled(boolean b) { touchscreenMouseDisabled = b; }
    public void setFourFingersTapCallback(Runnable callback) { fourFingersTapCallback = callback; }
    public void setSwapMouseButtons() { swapMouseButtons = !swapMouseButtons; }
    public void setSwapMouseButtons(boolean b) { swapMouseButtons = b; }
    public boolean isSwapMouseButtons() { return swapMouseButtons; }
}
