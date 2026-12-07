package com.winlator.widget;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.winlator.xserver.XServer;

/** 触摸板外壳：Torii 只保留直接触控 V4。 */
public class TouchpadView extends FrameLayout {
    public static final byte TOUCHPAD_MODE_V4 = 3;

    private final TouchpadViewV4 impl;

    public TouchpadView(Context context, XServer xServer, boolean capturePointerOnExternalMouse) {
        super(context);
        setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        impl = new TouchpadViewV4(context, xServer, capturePointerOnExternalMouse);
        addView(impl);
    }

    public void setTouchpadMode(byte mode) {
        // 现在只有 V4；保留入口兼容旧调用。
    }

    public void setSensitivity(float value) { impl.setSensitivity(value); }
    public float getSensitivity() { return impl.getSensitivity(); }
    public void setPointerButtonLeftEnabled(boolean value) { impl.setPointerButtonLeftEnabled(value); }
    public boolean isPointerButtonLeftEnabled() { return impl.isPointerButtonLeftEnabled(); }
    public void setPointerButtonRightEnabled(boolean value) { impl.setPointerButtonRightEnabled(value); }
    public boolean isPointerButtonRightEnabled() { return impl.isPointerButtonRightEnabled(); }
    public void setMoveCursorToTouchpoint(boolean value) { impl.setMoveCursorToTouchpoint(value); }
    public boolean isMoveCursorToTouchpoint() { return impl.isMoveCursorToTouchpoint(); }
    public void setTwoFingersDrag(boolean value) { impl.setTwoFingersDrag(value); }
    public boolean isTwoFingersDrag() { return impl.isTwoFingersDrag(); }
    public void setTwoFingersRightClick(boolean value) { impl.setTwoFingersRightClick(value); }
    public boolean isTwoFingersRightClick() { return impl.isTwoFingersRightClick(); }
    public void setLongPressRightClick(boolean value) { impl.setLongPressRightClick(value); }
    public boolean isLongPressRightClick() { return impl.isLongPressRightClick(); }
    public void setTwoFingersScroll(boolean value) { impl.setTwoFingersScroll(value); }
    public boolean isTwoFingersScroll() { return impl.isTwoFingersScroll(); }
    public void setPinchZoomEnabled(boolean value) { impl.setPinchZoomEnabled(value); }
    public boolean isPinchZoomEnabled() { return impl.isPinchZoomEnabled(); }
    public void setShortDragEnabled(boolean value) { impl.setShortDragEnabled(value); }
    public boolean isShortDragEnabled() { return impl.isShortDragEnabled(); }
    public void setTouchscreenMouseDisabled(boolean value) { impl.setTouchscreenMouseDisabled(value); }
    public void setFourFingersTapCallback(Runnable callback) { impl.setFourFingersTapCallback(callback); }
    public void setSwapMouseButtons() { impl.setSwapMouseButtons(); }
    public void setSwapMouseButtons(boolean value) { impl.setSwapMouseButtons(value); }
    public boolean isSwapMouseButtons() { return impl.isSwapMouseButtons(); }
    public boolean isTouchDown() { return impl.isTouchDown(); }
    public boolean onExternalMouseEvent(MotionEvent event) { return impl.onExternalMouseEvent(event); }
    public boolean onCapturedPointer(View view, MotionEvent event) { return impl.onCapturedPointer(view, event); }
    public float[] computeDeltaPoint(float lastX, float lastY, float x, float y) { return impl.computeDeltaPoint(lastX, lastY, x, y); }
    public void mouseMove(float x, float y, int action) { impl.mouseMove(x, y, action); }
    public void toggleFullscreen() { impl.toggleFullscreen(); }

    @Override
    public boolean onTouchEvent(MotionEvent event) { return impl.onTouchEvent(event); }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        impl.setEnabled(enabled);
    }

    @Override
    public boolean isEnabled() { return impl.isEnabled(); }

    @Override
    public void requestPointerCapture() { impl.requestPointerCapture(); }
}
