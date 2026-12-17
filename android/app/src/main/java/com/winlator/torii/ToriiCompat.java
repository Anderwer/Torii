package com.winlator.torii;

import android.content.Context;

import com.winlator.torii.core.engine.EngineType;
import com.winlator.xenvironment.RootFS;

import java.io.File;

/**
 * Torii 引擎兼容入口（外观类）。
 *
 * <p>纯策略见 {@link ToriiEnginePolicy}，兼容文件部署与诊断日志见 {@link ToriiVmemShim}；
 * 本类只保留原有调用口径。
 */
public final class ToriiCompat {
    private ToriiCompat() {}

    public static String localeForGame(EngineType engine, File exe) {
        return ToriiEnginePolicy.localeForGame(engine, exe);
    }

    public static boolean needsShiinaRioRegistry(EngineType engine) {
        return ToriiEnginePolicy.needsShiinaRioRegistry(engine);
    }

    public static boolean needsBgiMovieNames(EngineType engine) {
        return ToriiEnginePolicy.needsBgiMovieNames(engine);
    }

    public static boolean ensureVirtualMemoryShim(Context context, RootFS rootFS, File gameDir) {
        return ToriiVmemShim.ensureVirtualMemoryShim(context, rootFS, gameDir);
    }

    public static void note(String msg) {
        ToriiVmemShim.note(msg);
    }

    public static void applyLargeAddressAware(File gameDir) {
        ToriiVmemShim.applyLargeAddressAware(gameDir);
    }
}
