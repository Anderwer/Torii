package com.winlator.galbox;

import com.winlator.container.Container;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Galbox 默认容器的参数档。
 *
 * <p>这些取值来自真机实测：720p 分辨率下帧间隔中位数 16.7ms；
 * HUD 一律关闭（开着会掉到个位数帧率，单帧 250ms）；
 * 游戏放在容器私有存储而不是 /sdcard（FUSE 的 open() 慢 4.5 倍，场景切换会卡）。
 *
 * <p><b>图形驱动必须是 turnip,gladio。</b>用 winglator 默认的 vortek,zink 时
 * Vulkan 初始化不干净，会连锁导致 rpcss.exe / explorer.exe 起不来，
 * Windows 程序创建窗口失败后直接退出——表现为「点了没反应」。
 */
public final class GalboxContainerProfile {

    /** 配置档版本；改动下面的参数时递增，已有容器会自动升级。 */
    private static final String PROFILE_VERSION = "1";
    private static final String EXTRA_PROFILE = "galboxProfile";

    private static final String GRAPHICS_DRIVER = "turnip,gladio";
    private static final String CPU_LIST = "4,5,6,7";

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

            JSONObject extra = new JSONObject();
            extra.put(EXTRA_PROFILE, PROFILE_VERSION);
            data.put("extraData", extra);
        }
        catch (JSONException ignored) {}
        return data;
    }

    /**
     * 就地把一个已存在的容器修正成可用配置。
     *
     * <p>用户升级 APK 后，旧容器里可能还是错误驱动；这里按版本标记自动纠正，
     * 让「导入 → 点开就能玩」不依赖用户去设置页手动改。
     */
    public static void ensure(Container container) {
        if (container == null) return;
        if (PROFILE_VERSION.equals(container.getExtra(EXTRA_PROFILE, ""))) return;

        String driver = container.getGraphicsDriver();
        if (driver == null || !driver.contains("turnip")) {
            container.setGraphicsDriver(GRAPHICS_DRIVER);
        }
        if (container.getCPUList() == null) container.setCPUList(CPU_LIST);
        if (container.getCPUListWoW64() == null) container.setCPUListWoW64(CPU_LIST);
        if (container.getHUDMode() != 0) container.setHUDMode((byte) 0);

        container.putExtra(EXTRA_PROFILE, PROFILE_VERSION);
        container.saveData();
    }

    /** 首次进入时给用户看的说明。 */
    public static String onboardingHint() {
        return "首次使用会解压 Wine 运行环境（约 100MB），需要几分钟。之后导入游戏即可点开就玩。";
    }
}