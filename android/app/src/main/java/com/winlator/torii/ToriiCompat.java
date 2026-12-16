package com.winlator.torii;

import android.content.Context;

import com.winlator.container.Container;
import com.winlator.torii.core.engine.EngineType;
import com.winlator.xenvironment.RootFS;

import java.io.File;

/**
 * Torii 引擎兼容入口（外观类）。
 *
 * <p>纯策略见 {@link ToriiEnginePolicy}，Wine 选择见 {@link ToriiWineResolver}，
 * 兼容文件部署与诊断日志见 {@link ToriiVmemShim}；本类只保留原有调用口径。
 */
public final class ToriiCompat {
    private ToriiCompat() {}

    public static String localeForGame(EngineType engine, File exe) {
        return ToriiEnginePolicy.localeForGame(engine, exe);
    }

    public static boolean preferLegacyWine(EngineType engine) {
        return ToriiEnginePolicy.preferLegacyWine(engine);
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

    public static String resolveWineVersion(Container container, File installedWineDir,
                                            EngineType engine, String perGameOverride) {
        return ToriiWineResolver.resolveWineVersion(container, installedWineDir, engine, perGameOverride);
    }
}
