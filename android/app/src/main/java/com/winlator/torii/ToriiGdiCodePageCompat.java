package com.winlator.torii;

import android.content.Context;
import android.util.Log;

import java.io.File;

/** 通过 torii_inject.exe 给目标进程注入通用 GDI 代码页归一化 DLL。 */
public final class ToriiGdiCodePageCompat {
    private static final String TAG = "ToriiGdiCp";
    private ToriiGdiCodePageCompat() {}

    public static boolean prepare(Context context, File gameDir, File targetExe,
                                  ToriiGameCompat.Result result) {
        if (context == null || gameDir == null || targetExe == null || !targetExe.isFile()
            || result == null) return false;
        File injector = ToriiCompatAssets.ensureInjector(context, gameDir);
        if (injector == null) return false;
        File helper = ToriiCompatAssets.ensureGdiCodePageHelper(context, gameDir);
        if (helper == null) return false;
        result.wrapperFile = injector;
        result.wrapperArgs = "\"" + targetExe.getName() + "\" \"" + helper.getName() + "\"";
        Log.i(TAG, "GDI codepage helper -> " + targetExe.getName());
        return true;
    }
}
