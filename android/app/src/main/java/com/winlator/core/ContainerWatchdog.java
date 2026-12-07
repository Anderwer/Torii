package com.winlator.core;

import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import java.util.function.BooleanSupplier;

/**
 * 容器进程的守护线程：保证「容器被我们自己停住」这件事不可能持续存在。
 *
 * <p>「切到后台暂停容器」会给每个 wine 进程发 SIGSTOP，恢复路径一旦漏掉某个进程
 * （扫描失败、状态切换中、暂停期间新起的子进程），整个容器就会定格在最后一帧上：
 * 画面不动、点哪都没反应，而进度全在内存里醒不过来。
 *
 * <p>这层守护只做一件事：只要界面可见，任何 guest 进程只要处于 STOPPED，立刻补一条 SIGCONT。
 * 它不发信号之外的任何操作——不重启、不动进程，进度原样保留。
 */
public class ContainerWatchdog implements Runnable {
    private static final String TAG = "ToriiWatchdog";
    private static final long TICK_MS = 1000L;

    private final BooleanSupplier visible;
    private volatile Runnable inputHealthGuard;
    private HandlerThread thread;
    private Handler handler;
    private volatile boolean running;
    private int recovered;

    public ContainerWatchdog(BooleanSupplier visible) {
        this.visible = visible;
    }

    /** 每次 tick 顺带跑一次输入状态自愈（不允许阻塞，也不允许写文件）。 */
    public void setInputHealthGuard(Runnable inputHealthGuard) {
        this.inputHealthGuard = inputHealthGuard;
    }

    public void start() {
        if (running) return;
        running = true;
        thread = new HandlerThread("torii-watchdog");
        thread.start();
        handler = new Handler(thread.getLooper());
        handler.post(this);
        Log.i(TAG, "watchdog started");
    }

    public void stop() {
        running = false;
        if (handler != null) handler.removeCallbacksAndMessages(null);
        handler = null;
        if (thread != null) {
            thread.quitSafely();
            thread = null;
        }
    }

    @Override
    public void run() {
        if (!running) return;
        try {
            tick();
        }
        catch (Throwable t) {
            // 守护线程绝不能把异常抛出去，那会把整个应用带崩
            Log.w(TAG, "tick failed", t);
        }
        if (running && handler != null) handler.postDelayed(this, TICK_MS);
    }

    private void tick() {
        if (!isVisible()) return;

        if (inputHealthGuard != null) {
            try {
                inputHealthGuard.run();
            }
            catch (Throwable ignored) {}
        }

        int stopped = GuestProcessControl.stoppedCount();
        if (stopped <= 0) return;

        int signaled = GuestProcessControl.resumeAll();
        recovered += stopped;
        Log.w(TAG, "恢复 " + stopped + " 个被暂停的 guest 进程（SIGCONT " + signaled + "，累计 " + recovered + "）");
    }

    private boolean isVisible() {
        try {
            return visible.getAsBoolean();
        }
        catch (Throwable ignored) {
            return false;
        }
    }
}
