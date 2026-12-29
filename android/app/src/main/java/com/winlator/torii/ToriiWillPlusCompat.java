package com.winlator.torii;

import android.util.Log;

import com.winlator.container.Container;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * WillPlus / ensemble AdvHD《恋慕之心的交织方式》（#96）与
 * 《恋慕之心的交织方式 ～愿交织的思念永恒～》（#97）的启动前注册表预设。
 *
 * <p>两作启动时会读取 HKCU {@code Software\WillPlus\ensemble\<title>} 下的显示设置；
 * 没有预设时弹出「起動設定」对话框，在 Wine 上该对话框可能空白/无响应，或进入后
 * D3D 初始化失败（错误 4）。这里按实测有效的 26 项 REG_DWORD 直接写入容器
 * {@code .wine/user.reg}，跳过对话框并固定 1280×720 窗口/软件缓冲配置。
 *
 * <p>识别优先读 {@code Script.arc} 前 2KB 的 ASCII 标记（{@code ensemble\0} +
 * {@code koisuru\0}/{@code koisuru_fd\0}）；读不到时再按 exe 名精确匹配，并要求同目录
 * 存在 {@code hook.dll} 或 {@code cnpack} 以避免误伤。每次启动幂等覆盖，不改 exe、
 * 不注入 DLL，也不强制桌面分辨率。
 */
public final class ToriiWillPlusCompat {
    private static final String TAG = "ToriiWillPlus";
    private static final String SCRIPT_ARC = "Script.arc";
    private static final int SCRIPT_PREFIX_BYTES = 2048;
    private static final byte[] MARKER_ENSEMBLE = "ensemble\0".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] APPID_96 = "koisuru\0".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] APPID_97 = "koisuru_fd\0".getBytes(StandardCharsets.US_ASCII);
    private static final String EXE_96 = "恋慕之心的交织方式.exe";
    private static final String EXE_97 = "恋慕之心的交织方式 ～愿交织的思念永恒～.exe";
    private static final String TITLE_96 = "恋する気持ちのかさねかた";
    private static final String TITLE_97 = "恋する気持ちのかさねかた～かさねた想いをずっと～";
    private static final String REG_ROOT = "Software\\WillPlus\\ensemble\\";
    private static final String WOW6432_REG_ROOT = "Software\\Wow6432Node\\WillPlus\\ensemble\\";
    private static final int GAME_96 = 96;
    private static final int GAME_97 = 97;

    /** 注册表值名，顺序与 BASE_VALUES 一一对应。 */
    private static final String[] DWORD_NAMES = {
        "Adapter",
        "BackBuffer.Width",
        "BackBuffer.Height",
        "BicubicFilter",
        "DisableAeroOff",
        "DisableDialog",
        "DisplayMode_Window",
        "ExDevice",
        "GamePad",
        "KeepAspectRatio",
        "MaxTextureSize.Width",
        "MaxTextureSize.Height",
        "NonPow2",
        "ResumeGame",
        "RTCount",
        "ScreenMode",
        "Size_Full.Width",
        "Size_Full.Height",
        "Size_Max.Width",
        "Size_Max.Height",
        "Size_Window.Width",
        "Size_Window.Height",
        "SoftwareBuffer",
        "VSync",
        "WindowsPos.x",
        "WindowsPos.y"
    };

    /** #96 的 26 项预设；#97 只把 ExDevice 改成 0。 */
    private static final int[] BASE_VALUES = {
        0,      // Adapter
        1280,   // BackBuffer.Width
        720,    // BackBuffer.Height
        0,      // BicubicFilter
        0,      // DisableAeroOff
        1,      // DisableDialog
        0,      // DisplayMode_Window
        1,      // ExDevice
        0,      // GamePad
        0,      // KeepAspectRatio
        16384,  // MaxTextureSize.Width
        16384,  // MaxTextureSize.Height
        0,      // NonPow2
        0,      // ResumeGame
        4,      // RTCount
        1,      // ScreenMode
        1920,   // Size_Full.Width
        1080,   // Size_Full.Height
        1856,   // Size_Max.Width
        1044,   // Size_Max.Height
        1280,   // Size_Window.Width
        720,    // Size_Window.Height
        1,      // SoftwareBuffer
        0,      // VSync
        -1,     // WindowsPos.x
        -1      // WindowsPos.y
    };
    private static final int EX_DEVICE_INDEX = 7;

    private ToriiWillPlusCompat() {}

    /**
     * 是否为 WillPlus AdvHD #96/#97（{@code Script.arc} 标记优先，其次带 hook.dll/cnpack
     * 的特定 exe 名）。null 安全、异常安全；读取量很小（仅 Script.arc 前 2KB 或目录项），
     * 可供 locale 策略与启动前兼容处理复用。
     */
    public static boolean isWillPlusGame(File gameDir, File launchExe) {
        try {
            return detectGame(gameDir, launchExe) != 0;
        }
        catch (Throwable t) {
            return false;
        }
    }

    /** 启动前写入注册表预设；识别到 #96/#97 并写入成功返回 true。 */
    public static boolean prepare(Container container, File gameDir, File launchExe) {
        if (container == null || gameDir == null || !gameDir.isDirectory()) return false;
        try {
            int gameId = detectGame(gameDir, launchExe);
            if (gameId == 0) return false;
            File userReg = new File(container.getRootDir(), ".wine/user.reg");
            if (!userReg.isFile()) {
                Log.w(TAG, "user.reg not found: " + userReg);
                return false;
            }
            String title = gameId == GAME_96 ? TITLE_96 : TITLE_97;
            String key = REG_ROOT + title;
            // AdvHD 是 32 位程序，Wine 的 WOW64 重定向会把它对 HKCU\Software\... 的访问
            // 落到 Software\Wow6432Node\...；只写 64 位视图时 DisableDialog 等值读不到，
            // 仍会弹「起動設定」并在对话框初始化里卡在 wined3d/GL。两个视图都幂等写入。
            String wowKey = WOW6432_REG_ROOT + title;
            int[] values = BASE_VALUES.clone();
            values[EX_DEVICE_INDEX] = gameId == GAME_96 ? 1 : 0;
            boolean changed = ToriiRegistryFile.setDwordValues(userReg, key, DWORD_NAMES, values);
            boolean changedWow = ToriiRegistryFile.setDwordValues(userReg, wowKey, DWORD_NAMES, values);
            Log.i(TAG, "WillPlus AdvHD #" + gameId + " registry " + (changed || changedWow ? "written" : "up-to-date")
                + " key=" + key + " wowKey=" + wowKey + " ExDevice=" + values[EX_DEVICE_INDEX]);
            return true;
        }
        catch (Throwable t) {
            Log.w(TAG, "prepare failed: " + t);
            return false;
        }
    }

    private static int detectGame(File gameDir, File launchExe) {
        File scriptRoot = gameDir;
        if (scriptRoot == null && launchExe != null) scriptRoot = launchExe.getParentFile();
        if (scriptRoot != null) {
            int id = detectByScriptArc(new File(scriptRoot, SCRIPT_ARC));
            if (id != 0) return id;
        }

        File launchDir = launchExe != null ? launchExe.getParentFile() : null;
        if (launchDir != null
            && (scriptRoot == null || !new File(launchDir, SCRIPT_ARC).equals(new File(scriptRoot, SCRIPT_ARC)))) {
            int id = detectByScriptArc(new File(launchDir, SCRIPT_ARC));
            if (id != 0) return id;
        }

        int id = detectByExe(launchExe);
        if (id != 0) return id;
        if (gameDir != null) {
            File[] files = gameDir.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (f == null || !f.isFile()) continue;
                    id = detectByExe(f);
                    if (id != 0) return id;
                }
            }
        }
        return 0;
    }

    private static int detectByScriptArc(File scriptArc) {
        if (scriptArc == null || !scriptArc.isFile()) return 0;
        byte[] data = readPrefix(scriptArc, SCRIPT_PREFIX_BYTES);
        if (data == null || data.length == 0) return 0;
        if (indexOf(data, MARKER_ENSEMBLE) < 0) return 0;
        if (indexOf(data, APPID_97) >= 0) return GAME_97;
        if (indexOf(data, APPID_96) >= 0) return GAME_96;
        return 0;
    }

    private static int detectByExe(File exe) {
        if (exe == null || !exe.isFile()) return 0;
        String name = exe.getName();
        int id;
        if (name.equalsIgnoreCase(EXE_96)) id = GAME_96;
        else if (name.equalsIgnoreCase(EXE_97)) id = GAME_97;
        else return 0;
        File dir = exe.getParentFile();
        if (dir == null) return 0;
        if (ToriiCompatAssets.findFile(dir, "hook.dll") == null
            && ToriiCompatAssets.findFile(dir, "cnpack") == null) {
            return 0;
        }
        return id;
    }

    private static byte[] readPrefix(File file, int maxBytes) {
        if (file == null || !file.isFile() || maxBytes <= 0) return null;
        long length = file.length();
        if (length <= 0) return null;
        int size = (int) Math.min(length, maxBytes);
        byte[] data = new byte[size];
        try (FileInputStream in = new FileInputStream(file)) {
            int off = 0;
            while (off < size) {
                int n = in.read(data, off, size - off);
                if (n < 0) break;
                off += n;
            }
            return off == size ? data : Arrays.copyOf(data, off);
        }
        catch (Throwable t) {
            return null;
        }
    }

    private static int indexOf(byte[] data, byte[] needle) {
        if (data == null || needle == null || needle.length == 0 || data.length < needle.length) return -1;
        outer:
        for (int i = 0; i <= data.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (data[i + j] != needle[j]) continue outer;
            }
            return i;
        }
        return -1;
    }
}
