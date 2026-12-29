package com.winlator.xserver;

import com.winlator.XServerDisplayActivity;
import com.winlator.contentdialog.DebugDialog;
import com.winlator.core.CursorLocker;
import com.winlator.renderer.GLRenderer;
import com.winlator.winhandler.WinHandler;
import com.winlator.xserver.extensions.BigReqExtension;
import com.winlator.xserver.extensions.DRI3Extension;
import com.winlator.xserver.extensions.Extension;
import com.winlator.xserver.extensions.GLXExtension;
import com.winlator.xserver.extensions.GenericEventExtension;
import com.winlator.xserver.extensions.MITSHMExtension;
import com.winlator.xserver.extensions.PresentExtension;
import com.winlator.xserver.extensions.SyncExtension;
import com.winlator.xserver.extensions.XComposite;
import com.winlator.xserver.extensions.XInputExtension;

import android.os.SystemClock;

import java.nio.charset.Charset;
import java.util.EnumMap;
import java.util.concurrent.locks.ReentrantLock;

public class XServer {
    public enum Lockable {WINDOW_MANAGER, PIXMAP_MANAGER, DRAWABLE_MANAGER, GRAPHIC_CONTEXT_MANAGER, INPUT_DEVICE, CURSOR_MANAGER, SHMSEGMENT_MANAGER}
    private static final boolean ENABLE_CURSOR_LOCKER = false;
    public static final short VERSION = 11;
    public static final String VENDOR_NAME = "Elbrus Technologies, LLC";
    public static final Charset LATIN1_CHARSET = Charset.forName("latin1");
    public final XServerDisplayActivity activity;
    private final Extension[] extensions;
    public final ScreenInfo screenInfo;
    public final PixmapManager pixmapManager;
    public final ResourceIDs resourceIDs = new ResourceIDs(128);
    public final GraphicsContextManager graphicsContextManager = new GraphicsContextManager();
    public final SelectionManager selectionManager;
    public final DrawableManager drawableManager;
    public final WindowManager windowManager;
    public final CursorManager cursorManager;
    public final Keyboard keyboard = Keyboard.createKeyboard(this);
    public final Pointer pointer = new Pointer(this);
    public final InputDeviceManager inputDeviceManager;
    public final GrabManager grabManager;
    public final CursorLocker cursorLocker;
    private SHMSegmentManager shmSegmentManager;
    private GLRenderer renderer;
    private WinHandler winHandler;
    private final EnumMap<Lockable, ReentrantLock> locks = new EnumMap<>(Lockable.class);
    private boolean relativeMouseMovement = false;
    /** 是否按 X11 协议正确处理 SetInputFocus（BGI/Ethornell 开启会字体初始化死锁，故由入口按引擎设置）。 */
    public boolean honorSetInputFocus = false;

    public XServer(XServerDisplayActivity activity, ScreenInfo screenInfo) {
        this.activity = activity;
        this.screenInfo = screenInfo;
        cursorLocker = ENABLE_CURSOR_LOCKER ? new CursorLocker(this) : null;
        for (Lockable lockable : Lockable.values()) locks.put(lockable, new ReentrantLock());

        pixmapManager = new PixmapManager();
        drawableManager = new DrawableManager(this);
        cursorManager = new CursorManager(drawableManager);
        windowManager = new WindowManager(screenInfo, drawableManager);
        selectionManager = new SelectionManager(windowManager);
        inputDeviceManager = new InputDeviceManager(this);
        grabManager = new GrabManager(this);

        DesktopHelper.attachTo(this);
        extensions = setupExtensions();
    }

    public boolean isRelativeMouseMovement() {
        return relativeMouseMovement;
    }

    public void setRelativeMouseMovement(boolean relativeMouseMovement) {
        if (cursorLocker != null) cursorLocker.setEnabled(!relativeMouseMovement);
        this.relativeMouseMovement = relativeMouseMovement;
    }

    public GLRenderer getRenderer() {
        return renderer;
    }

    public void setRenderer(GLRenderer renderer) {
        this.renderer = renderer;
    }

    public WinHandler getWinHandler() {
        return winHandler;
    }

    public void setWinHandler(WinHandler winHandler) {
        this.winHandler = winHandler;
    }

    public SHMSegmentManager getSHMSegmentManager() {
        return shmSegmentManager;
    }

    public void setSHMSegmentManager(SHMSegmentManager shmSegmentManager) {
        this.shmSegmentManager = shmSegmentManager;
    }

    private class SingleXLock implements XLock {
        private final ReentrantLock lock;

        private SingleXLock(Lockable lockable) {
            this.lock = locks.get(lockable);
            lock.lock();
        }

        @Override
        public void close() {
            lock.unlock();
        }
    }

    private class MultiXLock implements XLock {
        private final Lockable[] lockables;

        private MultiXLock(Lockable[] lockables) {
            this.lockables = lockables;
            for (Lockable lockable : lockables) locks.get(lockable).lock();
        }

        @Override
        public void close() {
            for (int i = lockables.length - 1; i >= 0; i--) {
                locks.get(lockables[i]).unlock();
            }
        }
    }

    public XLock lock(Lockable lockable) {
        return new SingleXLock(lockable);
    }

    public XLock lock(Lockable... lockables) {
        return new MultiXLock(lockables);
    }

    public XLock lockAll() {
        return new MultiXLock(Lockable.values());
    }

    public Extension getExtensionByName(String name) {
        for (Extension extension : extensions) if (extension.getName().equals(name)) return extension;
        return null;
    }

    public void injectPointerMove(int x, int y) {
        GLRenderer renderer = this.renderer;
        if (renderer != null) {
            int[] mapped = renderer.mapFullscreenPointer(x, y);
            x = mapped[0];
            y = mapped[1];
        }
        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            pointer.setPosition(x, y);
        }
        markInput();
    }

    public void injectPointerMoveDelta(int dx, int dy) {
        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            pointer.setPosition(pointer.getX() + dx, pointer.getY() + dy);
            if (cursorLocker == null) pointer.clampPosition();

            XInputExtension xInputExtension = getExtension(XInputExtension.class);
            if (xInputExtension != null) xInputExtension.sendRawMotion(dx, dy);
        }
        markInput();
    }

    // 鼠标键引用计数：多个元素按住同一键时，只有最后一个释放才真正松开，
    // 避免单独的鼠标键按钮点击静默打断点击触摸板的按住状态。
    // 注意：计数只用于「延迟」松开，绝不用来「丢弃」松开 —— 见 injectPointerButtonRelease。
    private int lbtn;
    private int rbtn;
    private volatile long lastInputUptime = SystemClock.uptimeMillis();

    /** 记录一次「人真的在操作」的时间点，供输入状态自愈判断用。 */
    private void markInput() {
        lastInputUptime = SystemClock.uptimeMillis();
    }

    /** 距离最后一次任何输入（指针移动、按键、键盘）过去了多少毫秒。 */
    public long millisSinceLastInput() {
        return SystemClock.uptimeMillis() - lastInputUptime;
    }

    /** 还有鼠标键处于「按下」状态吗（自愈判断入口）。 */
    public boolean hasPressedPointerButtons() {
        return !pointer.getButtonMask().isEmpty();
    }

    /**
     * 把指针按键状态强制清空（并解除按下时产生的隐式抓取）。
     *
     * <p>存在的意义：触控序列的 release 可能被系统吞掉（来电、下拉通知、切后台、多指中断），
     * 一旦漏掉，guest 会一直以为左键按着 —— 表现就是「点哪都没反应，但键盘还能推进剧情」。
     * 只要有任何一处发现状态不自洽，调这个函数就能把指针救回来，不需要重启容器。
     */
    public void forceReleasePointerButtons() {
        lbtn = 0;
        rbtn = 0;

        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            for (Pointer.Button button : Pointer.Button.values()) {
                if (pointer.isButtonPressed(button)) pointer.setButton(button, false);
            }

            XInputExtension xInputExtension = getExtension(XInputExtension.class);
            if (xInputExtension != null) {
                xInputExtension.sendRawButtonState(Pointer.Button.BUTTON_LEFT.code(), false);
                xInputExtension.sendRawButtonState(Pointer.Button.BUTTON_RIGHT.code(), false);
                xInputExtension.sendRawButtonState(Pointer.Button.BUTTON_MIDDLE.code(), false);
            }

            // 隐式抓取是「按下时抓、松开全部键时放」配对的，漏掉 release 就会永久占着抓取，
            // 之后所有指针事件都被投递给那个旧窗口，同样表现为「鼠标失灵」。
            if (grabManager.isReleaseWithButtons()) grabManager.deactivatePointerGrab();
        }

        markInput();
    }

    public void injectPointerButtonPress(Pointer.Button buttonCode) {
        if (buttonCode == Pointer.Button.BUTTON_LEFT) lbtn++;
        else if (buttonCode == Pointer.Button.BUTTON_RIGHT) rbtn++;
        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            pointer.setButton(buttonCode, true);

            XInputExtension xInputExtension = getExtension(XInputExtension.class);
            if (xInputExtension != null) xInputExtension.sendRawButtonState(buttonCode.code(), true);
        }
        markInput();
    }

    public void injectPointerButtonRelease(Pointer.Button buttonCode) {
        // 左/右键走引用计数：只有最后一个持有者释放时才真正松开；中键/滚轮不计数，直接释放。
        //
        // 这里故意没有「计数为 0 就直接 return」：那种写法把一次漏掉的按压变成了永久状态。
        // 计数天然会漂移（多指、元素被禁用、触控被系统取消），而 pointer.setButton(false)
        // 本身是幂等的 —— 松开一个本来就没按的键什么都不做，所以宁可多松一次。
        if (buttonCode == Pointer.Button.BUTTON_LEFT) {
            if (lbtn > 1) {
                lbtn--;
                return;
            }
            lbtn = 0;
        }
        else if (buttonCode == Pointer.Button.BUTTON_RIGHT) {
            if (rbtn > 1) {
                rbtn--;
                return;
            }
            rbtn = 0;
        }
        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            pointer.setButton(buttonCode, false);

            XInputExtension xInputExtension = getExtension(XInputExtension.class);
            if (xInputExtension != null) xInputExtension.sendRawButtonState(buttonCode.code(), false);
        }
        markInput();
    }

    public void injectKeyPress(XKeycode xKeycode) {
        injectKeyPress(xKeycode, 0);
    }

    public void injectKeyPress(XKeycode xKeycode, int keysym) {
        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            keyboard.setKeyPress(xKeycode.id, keysym);
        }
        markInput();
    }

    public void injectKeyRelease(XKeycode xKeycode) {
        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            keyboard.setKeyRelease(xKeycode.id);
        }
        markInput();
    }

    private Extension[] setupExtensions() {
        byte opcode = Extension.START_MAJOR_OPCODE;
        Extension[] extensions = new Extension[]{
            new BigReqExtension(this, opcode--),
            new MITSHMExtension(this, opcode--),
            new DRI3Extension(this, opcode--),
            new PresentExtension(this, opcode--),
            new SyncExtension(this, opcode--),
            new XComposite(this, opcode--),
            new GLXExtension(this, opcode--),
            new GenericEventExtension(this, opcode--),
            new XInputExtension(this, opcode--)
        };

        short nextEventId = 64;
        short nextErrorId = 128;
        for (Extension extension : extensions) {
            byte eventCount = extension.getEventCount();
            byte errorCount = extension.getErrorCount();
            if (eventCount > 0) {
                extension.setFirstEventId((byte)nextEventId);
                nextEventId += eventCount;
            }
            if (errorCount > 0) {
                extension.setFirstErrorId((byte)nextErrorId);
                nextErrorId += errorCount;
            }
        }
        return extensions;
    }

    public <T extends Extension> T getExtension(byte opcode) {
        int index = Extension.START_MAJOR_OPCODE - opcode;
        return (T)extensions[index];
    }

    public <T extends Extension> T getExtension(Class<T> extensionClass) {
        for (Extension extension : extensions) {
            if (extension.getClass() == extensionClass) return (T)extension;
        }
        return null;
    }

    public void debugPrint(String line) {
        DebugDialog debugDialog = activity.getDebugDialog();
        if (debugDialog != null) debugDialog.call("xserver:"+line);
    }
}
