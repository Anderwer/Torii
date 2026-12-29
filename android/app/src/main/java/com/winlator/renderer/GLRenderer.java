package com.winlator.renderer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.opengl.EGL14;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;

import androidx.core.graphics.ColorUtils;

import com.winlator.R;
import com.winlator.core.Bitmask;
import com.winlator.core.Callback;
import com.winlator.core.GPUHelper;
import com.winlator.core.ImageUtils;
import com.winlator.math.Mathf;
import com.winlator.math.XForm;
import com.winlator.renderer.material.CursorMaterial;
import com.winlator.renderer.material.ScreenMaterial;
import com.winlator.renderer.material.WindowMaterial;
import com.winlator.widget.XServerView;
import com.winlator.xserver.Cursor;
import com.winlator.xserver.Drawable;
import com.winlator.xserver.Pointer;
import com.winlator.xserver.ScreenInfo;
import com.winlator.xserver.Window;
import com.winlator.xserver.WindowAttributes;
import com.winlator.xserver.WindowManager;
import com.winlator.xserver.XLock;
import com.winlator.xserver.XServer;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.ArrayList;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class GLRenderer implements GLSurfaceView.Renderer, WindowManager.OnWindowModificationListener, Pointer.OnPointerMotionListener {
    public final XServerView xServerView;
    private final XServer xServer;
    protected final VertexAttribute quadVertices = new VertexAttribute("position", 2);
    private final float[] tmpXForm1 = XForm.getInstance();
    private final float[] tmpXForm2 = XForm.getInstance();
    private final CursorMaterial cursorMaterial = new CursorMaterial();
    private final WindowMaterial windowMaterial = new WindowMaterial();
    public final ViewTransformation viewTransformation = new ViewTransformation();
    private final Drawable rootCursorDrawable;
    private final ArrayList<RenderableWindow> renderableWindows = new ArrayList<>();
    private volatile boolean forceWindowsFullscreen;
    /** 默认自动去掉窗口边框（只在验证过的引擎上开启，避免影响还在窗口里弹子窗的引擎）。 */
    private volatile boolean autoBorderless = false;
    private volatile boolean fullscreen = false;
    private boolean toggleFullscreen = false;
    protected volatile boolean viewportNeedsUpdate = true;
    private boolean cursorVisible = true;
    private float cursorScale = 1.0f;
    private int cursorBackColor = 0xffffff;
    private int cursorForeColor = 0x000000;
    private boolean screenOffsetYRelativeToCursor = false;
    private float magnifierZoom = 1.0f;
    protected short surfaceWidth;
    protected short surfaceHeight;
    public final EffectComposer effectComposer = new EffectComposer(this);

    /** 强制全屏时一个窗口的「显示坐标 <-> 原窗口坐标」映射（GL 线程构建，UI 线程读取快照）。 */
    private static final class FullscreenMapping {
        final float displayX, displayY, displayWidth, displayHeight;
        final float sourceX, sourceY, sourceWidth, sourceHeight;

        FullscreenMapping(float displayX, float displayY, float displayWidth, float displayHeight,
                          float sourceX, float sourceY, float sourceWidth, float sourceHeight) {
            this.displayX = displayX;
            this.displayY = displayY;
            this.displayWidth = displayWidth;
            this.displayHeight = displayHeight;
            this.sourceX = sourceX;
            this.sourceY = sourceY;
            this.sourceWidth = sourceWidth;
            this.sourceHeight = sourceHeight;
        }
    }
    private volatile FullscreenMapping[] fullscreenMappings = new FullscreenMapping[0];

    public GLRenderer(XServerView xServerView, XServer xServer) {
        this.xServerView = xServerView;
        this.xServer = xServer;
        rootCursorDrawable = createRootCursorDrawable();

        quadVertices.put(new float[]{
            0.0f, 0.0f,
            0.0f, 1.0f,
            1.0f, 0.0f,
            1.0f, 1.0f
        });

        xServer.windowManager.addOnWindowModificationListener(this);
        xServer.pointer.addOnPointerMotionListener(this);
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GPUHelper.setGlobalEGLContext();

        GLES20.glFrontFace(GLES20.GL_CCW);
        GLES20.glDisable(GLES20.GL_CULL_FACE);

        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDepthMask(false);

        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glClearColor(0.0f, 0.0f, 0.0f, 0.0f);

        // 每帧与 vsync 对齐：原来传 0（不限帧），X 窗口在 DXVK 换页的瞬间被合成，
        // 会抓到刚清空、画面内容还没写上的那一帧 —— 表现就是游戏时不时整屏黑一下。
        EGL14.eglSwapInterval(EGL14.eglGetCurrentDisplay(), 1);
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        surfaceWidth = (short)width;
        surfaceHeight = (short)height;
        viewTransformation.update(width, height, xServer.screenInfo.width, xServer.screenInfo.height);
        viewportNeedsUpdate = true;
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        if (toggleFullscreen) {
            fullscreen = !fullscreen;
            toggleFullscreen = false;
            viewportNeedsUpdate = true;
            if (forceWindowsFullscreen) updateScene();
        }

        if (effectComposer.hasEffects()) {
            effectComposer.render();
        }
        else drawFrame();
    }

    protected void drawFrame() {
        if (viewportNeedsUpdate) {
            if (fullscreen) {
                GLES20.glViewport(0, 0, surfaceWidth, surfaceHeight);
            }
            else GLES20.glViewport(viewTransformation.viewOffsetX, viewTransformation.viewOffsetY, viewTransformation.viewWidth, viewTransformation.viewHeight);
            viewportNeedsUpdate = false;
        }

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);

        float pointerX = 0;
        float pointerY = 0;
        float magnifierZoom = !screenOffsetYRelativeToCursor ? this.magnifierZoom : 1.0f;

        if (magnifierZoom != 1.0f) {
            pointerX = Mathf.clamp(xServer.pointer.getX() * magnifierZoom - xServer.screenInfo.width * 0.5f, 0, xServer.screenInfo.width * Math.abs(1.0f - magnifierZoom));
        }

        if (screenOffsetYRelativeToCursor || magnifierZoom != 1.0f) {
            float scaleY = magnifierZoom != 1.0f ? Math.abs(1.0f - magnifierZoom) : 0.5f;
            float offsetY = xServer.screenInfo.height * (screenOffsetYRelativeToCursor ? 0.25f : 0.5f);
            pointerY = Mathf.clamp(xServer.pointer.getY() * magnifierZoom - offsetY, 0, xServer.screenInfo.height * scaleY);
        }

        XForm.makeTransform(tmpXForm2, -pointerX, -pointerY, magnifierZoom, magnifierZoom, 0);

        renderWindows();
        if (cursorVisible) renderCursor();
    }

    @Override
    public void onMapWindow(Window window) {
        xServerView.queueEvent(this::updateScene);
        xServerView.requestRender();
    }

    @Override
    public void onUnmapWindow(Window window) {
        xServerView.queueEvent(this::updateScene);
        xServerView.requestRender();
    }

    @Override
    public void onChangeWindowZOrder(Window window) {
        xServerView.queueEvent(this::updateScene);
        xServerView.requestRender();
    }

    @Override
    public void onUpdateWindowContent(Window window) {
        xServerView.requestRender();
    }

    @Override
    public void onUpdateWindowGeometry(final Window window, boolean resized) {
        if (resized) {
            xServerView.queueEvent(this::updateScene);
        }
        else xServerView.queueEvent(() -> updateWindowPosition(window));
        xServerView.requestRender();
    }

    @Override
    public void onUpdateWindowAttributes(Window window, Bitmask mask) {
        if (mask.isSet(WindowAttributes.FLAG_CURSOR)) xServerView.requestRender();
    }

    @Override
    public void onPointerMove(short x, short y) {
        xServerView.requestRender();
    }

    private void renderCursorDrawable(Drawable drawable, int x, int y) {
        synchronized (drawable.renderLock) {
            Texture texture = drawable.getTexture();
            texture.updateFromDrawable();

            XForm.set(tmpXForm1, x, y, drawable.width * cursorScale, drawable.height * cursorScale);
            XForm.multiply(tmpXForm1, tmpXForm1, tmpXForm2);

            cursorMaterial.setUniformColor(cursorMaterial.uniforms.backColor, cursorBackColor);
            cursorMaterial.setUniformColor(cursorMaterial.uniforms.foreColor, cursorForeColor);

            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture.getTextureId());
            cursorMaterial.setUniformInt(cursorMaterial.uniforms.texture, 0);
            cursorMaterial.setUniformFloatArray(cursorMaterial.uniforms.xform, tmpXForm1);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, quadVertices.count());
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
        }
    }

    private void renderWindowDrawable(Drawable drawable, int x, int y, boolean transparent, FullscreenTransformation fullscreenTransformation) {
        synchronized (drawable.renderLock) {
            Texture texture = drawable.getTexture();
            texture.updateFromDrawable();

            if (fullscreenTransformation != null) {
                XForm.set(tmpXForm1, fullscreenTransformation.x, fullscreenTransformation.y, fullscreenTransformation.width, fullscreenTransformation.height);
            }
            else XForm.set(tmpXForm1, x, y, drawable.width, drawable.height);

            XForm.multiply(tmpXForm1, tmpXForm1, tmpXForm2);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture.getTextureId());
            windowMaterial.setUniformInt(windowMaterial.uniforms.texture, 0);
            windowMaterial.setUniformFloat(windowMaterial.uniforms.noAlpha, !transparent ? 1.0f : 0.0f);
            windowMaterial.setUniformFloatArray(windowMaterial.uniforms.xform, tmpXForm1);
            windowMaterial.setUniformBool(windowMaterial.uniforms.flipY, texture.isFlipY());
            float u0 = 0f, v0 = 0f, u1 = 1f, v1 = 1f;
            if (fullscreenTransformation != null && fullscreenTransformation.sourceWidth > 0 && drawable.width > 0 && drawable.height > 0) {
                u0 = (float)fullscreenTransformation.sourceX / drawable.width;
                v0 = (float)fullscreenTransformation.sourceY / drawable.height;
                u1 = (float)(fullscreenTransformation.sourceX + fullscreenTransformation.sourceWidth) / drawable.width;
                v1 = (float)(fullscreenTransformation.sourceY + fullscreenTransformation.sourceHeight) / drawable.height;
                if (texture.isFlipY()) {
                    float t = v0;
                    v0 = 1f - v1;
                    v1 = 1f - t;
                }
            }
            windowMaterial.setUniformVec4(windowMaterial.uniforms.uvRect, u0, v0, u1, v1);

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, quadVertices.count());
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
        }
    }

    private void renderWindows() {
        windowMaterial.use();
        windowMaterial.setUniformVec2(windowMaterial.uniforms.viewSize, xServer.screenInfo.width, xServer.screenInfo.height);
        quadVertices.bind(windowMaterial.programId);

        try (XLock lock = xServer.lock(XServer.Lockable.DRAWABLE_MANAGER)) {
            for (RenderableWindow window : renderableWindows) {
                if (!window.content.isOffscreenStorage()) {
                    renderWindowDrawable(window.content, window.rootX, window.rootY, window.transparent, window.fullscreenTransformation);
                }
            }
        }

        quadVertices.disable();
    }

    private void renderCursor() {
        cursorMaterial.use();
        cursorMaterial.setUniformVec2(cursorMaterial.uniforms.viewSize, xServer.screenInfo.width, xServer.screenInfo.height);
        quadVertices.bind(cursorMaterial.programId);

        try (XLock lock = xServer.lock(XServer.Lockable.DRAWABLE_MANAGER)) {
            Window pointWindow = xServer.inputDeviceManager.getPointWindow();
            Cursor cursor = pointWindow != null ? pointWindow.attributes.getCursor() : null;
            short x = xServer.pointer.getClampedX();
            short y = xServer.pointer.getClampedY();

            if (cursor != null) {
                if (cursor.isVisible()) renderCursorDrawable(cursor.cursorImage, x - cursor.hotSpotX, y - cursor.hotSpotY);
            }
            else renderCursorDrawable(rootCursorDrawable, x, y);
        }

        quadVertices.disable();
    }

    public void toggleFullscreen() {
        toggleFullscreen = true;
        xServerView.requestRender();
    }

    private Drawable createRootCursorDrawable() {
        Context context = xServerView.getContext();
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inScaled = false;
        Bitmap bitmap = BitmapFactory.decodeResource(context.getResources(), R.drawable.cursor, options);
        return Drawable.fromBitmap(bitmap);
    }

    private static final class LeafWindowInfo {
        final Window window;
        final int x, y, depth;
        final boolean offscreen;
        final long area;
        LeafWindowInfo(Window window, int x, int y, int depth, boolean offscreen) {
            this.window = window;
            this.x = x;
            this.y = y;
            this.depth = depth;
            this.offscreen = offscreen;
            this.area = (long)window.getWidth() * window.getHeight();
        }
    }

    private void updateScene() {
        try (XLock lock = xServer.lock(XServer.Lockable.WINDOW_MANAGER, XServer.Lockable.DRAWABLE_MANAGER)) {
            clearFullscreenTransformations(xServer.windowManager.rootWindow);
            renderableWindows.clear();
            if (!collectFullscreenFillWindow()) {
                collectRenderableWindows(xServer.windowManager.rootWindow, xServer.windowManager.rootWindow.getX(), xServer.windowManager.rootWindow.getY());
            }
            rebuildFullscreenMappings();
        }
    }

    private void clearFullscreenTransformations(Window window) {
        if (window.getFullscreenTransformation() != null) window.setFullscreenTransformation(null);
        for (Window child : window.getChildren()) clearFullscreenTransformations(child);
    }

    /**
     * 全屏/无边框模式：取游戏实际显示在屏幕上的叶子窗口（Wine 的客户区往往被 XComposite
     * 标成 offscreen，真正的画布是带标题栏的外框窗口；此时按客户区位置裁掉外框），
     * 等比居中到 X 屏，去掉标题栏和白边框，也不拉伸 4:3 画面。
     * 即使没点全屏按钮，只要窗口本身已经几乎铺满 X 屏（≥90%），也自动去掉外框。
     */
    private boolean collectFullscreenFillWindow() {
        ArrayList<LeafWindowInfo> leaves = new ArrayList<>();
        Window root = xServer.windowManager.rootWindow;
        collectLeafWindows(root, root.getX(), root.getY(), 0, leaves);

        LeafWindowInfo target = null;
        for (LeafWindowInfo leaf : leaves) {
            if (leaf.offscreen) continue;
            if (target == null || leaf.depth > target.depth
                    || (leaf.depth == target.depth && leaf.area >= target.area)) {
                target = leaf;
            }
        }
        if (target == null) return false;
        Window window = target.window;
        if (!forceWindowsFullscreen) {
            if (!autoBorderless) return false;
            int sw = xServer.screenInfo.width;
            int sh = xServer.screenInfo.height;
            if (window.getWidth() * 10 < sw * 9 || window.getHeight() * 10 < sh * 9) return false;
        }

        Drawable content = window.getContent();
        if (content == null) return false;
        int cropX = 0, cropY = 0, cropW = content.width, cropH = content.height;
        // 被 XComposite 重定向的客户区窗口给出真实客户区矩形；从外框画布里裁出它。
        LeafWindowInfo client = null;
        for (LeafWindowInfo leaf : leaves) {
            if (!leaf.offscreen || leaf == target) continue;
            if (leaf.x < target.x || leaf.y < target.y) continue;
            if (leaf.x + leaf.window.getWidth() > target.x + window.getWidth()) continue;
            if (leaf.y + leaf.window.getHeight() > target.y + window.getHeight()) continue;
            if (client == null || leaf.area > client.area) client = leaf;
        }
        if (client != null) {
            int cw = client.window.getWidth(), ch = client.window.getHeight();
            int cx = client.x - target.x, cy = client.y - target.y;
            if (cw > 0 && ch > 0 && cw * 100 >= window.getWidth() * 70 && ch * 100 >= window.getHeight() * 70) {
                cropX = Math.max(0, cx);
                cropY = Math.max(0, cy);
                cropW = Math.min(cw, content.width - cropX);
                cropH = Math.min(ch, content.height - cropY);
            }
        }
        FullscreenTransformation transformation = new FullscreenTransformation();
        transformation.fit(xServer.screenInfo, cropX, cropY, cropW, cropH);
        window.setFullscreenTransformation(transformation);
        boolean transparent = window.attributes.isTransparent() || window.isLayered();
        renderableWindows.add(new RenderableWindow(content, target.x, target.y, transparent, transformation));
        return true;
    }

    private void collectLeafWindows(Window window, int x, int y, int depth, ArrayList<LeafWindowInfo> out) {
        boolean candidate = window != xServer.windowManager.rootWindow
            && window.attributes.isViewable() && window.isRenderable() && !window.isDesktopWindow();
        if (candidate && !hasRenderableDescendant(window)) {
            Drawable content = window.getContent();
            if (content != null) out.add(new LeafWindowInfo(window, x, y, depth, content.isOffscreenStorage()));
        }
        for (Window child : window.getChildren()) {
            collectLeafWindows(child, child.getX() + x, child.getY() + y, depth + 1, out);
        }
    }

    private boolean hasRenderableDescendant(Window window) {
        for (Window child : window.getChildren()) {
            if (child.attributes.isViewable() && child.isRenderable() && !child.isDesktopWindow()) return true;
            if (hasRenderableDescendant(child)) return true;
        }
        return false;
    }

    private void rebuildFullscreenMappings() {
        ArrayList<FullscreenMapping> mappings = new ArrayList<>();
        for (RenderableWindow window : renderableWindows) {
            FullscreenTransformation transform = window.fullscreenTransformation;
            if (transform == null || transform.width <= 0 || transform.height <= 0) continue;
            if (window.content == null || window.content.width <= 0 || window.content.height <= 0) continue;
            mappings.add(new FullscreenMapping(transform.x, transform.y, transform.width, transform.height,
                window.rootX + transform.sourceX, window.rootY + transform.sourceY,
                transform.sourceWidth, transform.sourceHeight));
        }
        fullscreenMappings = mappings.toArray(new FullscreenMapping[0]);
    }

    /**
     * 强制全屏时把输入用的显示坐标（Torii 的 X 屏坐标）逆映射回游戏窗口原来的坐标，
     * 让 XServer/Wine/引擎看到的仍是正常的窗口坐标，不用各个引擎自己适配。
     */
    public int[] mapFullscreenPointer(int x, int y) {
        FullscreenMapping[] mappings = fullscreenMappings;
        for (int i = mappings.length - 1; i >= 0; i--) {
            FullscreenMapping m = mappings[i];
            if (x < m.displayX || y < m.displayY || x >= m.displayX + m.displayWidth || y >= m.displayY + m.displayHeight) continue;
            int sourceX = Math.round(m.sourceX + (x - m.displayX) * m.sourceWidth / m.displayWidth);
            int sourceY = Math.round(m.sourceY + (y - m.displayY) * m.sourceHeight / m.displayHeight);
            return new int[]{sourceX, sourceY};
        }
        return new int[]{x, y};
    }

    private void collectRenderableWindows(Window window, int x, int y) {
        if (!window.isRenderable()) return;
        if (window != xServer.windowManager.rootWindow && window.attributes.isViewable()) {
            Window parent = window.getParent();
            boolean transparent = window.attributes.isTransparent() || parent.attributes.isTransparent() || parent.isLayered() || window.isLayered();
            renderableWindows.add(new RenderableWindow(window.getContent(), x, y, transparent, null));
        }

        for (Window child : window.getChildren()) {
            collectRenderableWindows(child, child.getX() + x, child.getY() + y);
        }
    }

    private void updateWindowPosition(Window window) {
        for (RenderableWindow renderableWindow : renderableWindows) {
            if (renderableWindow.content == window.getContent()) {
                renderableWindow.rootX = window.getRootX();
                renderableWindow.rootY = window.getRootY();
                break;
            }
        }
        if (forceWindowsFullscreen) rebuildFullscreenMappings();
    }

    public void setCursorVisible(boolean cursorVisible) {
        this.cursorVisible = cursorVisible;
        xServerView.requestRender();
    }

    public boolean isCursorVisible() {
        return cursorVisible;
    }

    public float getCursorScale() {
        return cursorScale;
    }

    public void setCursorScale(float cursorScale) {
        this.cursorScale = cursorScale;
    }

    public int getCursorColor() {
        return cursorBackColor;
    }

    public void setCursorColor(int cursorColor) {
        this.cursorBackColor = cursorColor;
        this.cursorForeColor = ColorUtils.calculateLuminance(cursorColor) < 0.5f ? 0xffffff : 0x000000;
    }

    public boolean isScreenOffsetYRelativeToCursor() {
        return screenOffsetYRelativeToCursor;
    }

    public void setScreenOffsetYRelativeToCursor(boolean screenOffsetYRelativeToCursor) {
        this.screenOffsetYRelativeToCursor = screenOffsetYRelativeToCursor;
        xServerView.requestRender();
    }

    public boolean isForceWindowsFullscreen() {
        return forceWindowsFullscreen;
    }

    public void setForceWindowsFullscreen(boolean forceWindowsFullscreen) {
        if (this.forceWindowsFullscreen == forceWindowsFullscreen) return;
        this.forceWindowsFullscreen = forceWindowsFullscreen;
        xServerView.queueEvent(this::updateScene);
        xServerView.requestRender();
    }

    public void setAutoBorderless(boolean autoBorderless) {
        if (this.autoBorderless == autoBorderless) return;
        this.autoBorderless = autoBorderless;
        xServerView.queueEvent(this::updateScene);
        xServerView.requestRender();
    }

    public boolean isFullscreen() {
        return fullscreen;
    }

    public float getMagnifierZoom() {
        return magnifierZoom;
    }

    public void setMagnifierZoom(float magnifierZoom) {
        this.magnifierZoom = magnifierZoom;
        xServerView.requestRender();
    }

    public int[] getPixelsARGB(int x, int y, int width, int height, boolean flipY) {
        ByteBuffer pixelBuffer = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder());
        GLES20.glReadPixels(x, y, width, height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixelBuffer);

        IntBuffer colors = pixelBuffer.asIntBuffer();
        int[] result = new int[width * height];
        if (flipY) {
            for (int i = 0; i < height; i++) {
                colors.position((height - i - 1) * width);
                colors.get(result, i * width, width);
            }
        }
        else colors.get(result);

        for (int i = 0; i < result.length; i++) {
            result[i] = ((result[i] & 0xff00ff00)) | ((result[i] & 0x000000ff) << 16) | ((result[i] & 0x00ff0000) >> 16);
        }
        return result;
    }

    public void takeWindowScreenshot(final Drawable drawable, final Callback<Bitmap> callback) {
        xServerView.queueEvent(() -> {
            synchronized (drawable.renderLock) {
                Texture texture = drawable.getTexture();
                texture.updateFromDrawable();

                int[] framebufferSize = ImageUtils.getScaledSize(drawable.width, drawable.height, 0, 256);

                RenderTarget renderTarget = new RenderTarget();
                renderTarget.allocateFramebuffer(framebufferSize[0], framebufferSize[1]);

                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, renderTarget.getFramebuffer());
                GLES20.glViewport(0, 0, framebufferSize[0], framebufferSize[1]);
                viewportNeedsUpdate = true;
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);

                ScreenMaterial material = new ScreenMaterial();
                material.use();
                material.setUniformBool(material.uniforms.flipY, texture.isFlipY());
                quadVertices.bind(material.programId);

                GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture.getTextureId());
                material.setUniformInt(material.uniforms.screenTexture, 0);
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, quadVertices.count());
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
                quadVertices.disable();

                int[] colors = getPixelsARGB(0, 0, framebufferSize[0], framebufferSize[1], false);
                Bitmap bitmap = Bitmap.createBitmap(colors, framebufferSize[0], framebufferSize[1], Bitmap.Config.ARGB_8888);

                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
                renderTarget.destroy();
                material.destroy();

                callback.call(bitmap);
            }
        });
        xServerView.requestRender();
    }
}
