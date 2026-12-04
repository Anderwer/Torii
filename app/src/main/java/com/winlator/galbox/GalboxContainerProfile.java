package com.winlator.galbox;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Galbox 默认容器的参数档。
 *
 * <p>这些取值来自真机实测：720p 分辨率下帧间隔中位数 16.7ms；
 * HUD 一律关闭（开着会掉到个位数帧率，单帧 250ms）；
 * 游戏放在容器私有存储而不是 /sdcard（FUSE 的 open() 慢 4.5 倍，场景切换会卡）。
 */
public final class GalboxContainerProfile {

    private GalboxContainerProfile() {}

    /** 构造 createContainerAsync 需要的 JSON。 */
    public static JSONObject defaultConfig(String name) {
        JSONObject data = new JSONObject();
        try {
            data.put("name", name);
            data.put("screenSize", "1280x720");
            data.put("screenOrientation", "landscape");
            data.put("swapResolution", false);
            // graphicsDriver 必须用 turnip（Adreno 原生 Vulkan）+ gladio（OpenGL）。
            // 用 Container 默认的 vortek,zink 时 Vulkan 初始化不干净，会连锁导致
            // rpcss.exe / explorer.exe 起不来，Windows 程序创建窗口失败后直接退出。
            // 这条是在真机上逐项对比旧容器配置定位到的，不要改回默认值。
            data.put("graphicsDriver", "turnip,gladio");
            data.put("dxwrapper", "dxvk");
            // 大核优先，和实测能跑的那套一致
            data.put("cpuList", "4,5,6,7");
            data.put("cpuListWoW64", "4,5,6,7");
            data.put("hudMode", 0);                 // 关闭 HUD，实测开关影响巨大
            data.put("startupSelection", 1);        // essential
            data.put("box64Preset", "PERFORMANCE");
            data.put("audioDriver", "alsa");
            data.put("desktopTheme", "LIGHT,IMAGE,#0277bd");
        }
        catch (JSONException ignored) {}
        return data;
    }

    /** 首次进入时给用户看的说明。 */
    public static String onboardingHint() {
        return "首次使用会解压 Wine 运行环境（约 100MB），需要几分钟。之后导入游戏即可点开就玩。";
    }
}