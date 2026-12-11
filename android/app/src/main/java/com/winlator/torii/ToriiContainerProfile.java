package com.winlator.torii;

import com.winlator.container.Container;
import com.winlator.core.KeyValueSet;

import java.io.File;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Torii 默认容器的参数档。
 *
 * <p>这些取值来自真机实测：720p 分辨率下帧间隔中位数 16.7ms；
 * HUD 一律关闭（开着会掉到个位数帧率，单帧 250ms）；
 * 游戏放在容器私有存储而不是 /sdcard（FUSE 的 open() 慢 4.5 倍，场景切换会卡）。
 *
 * <p><b>图形驱动必须是 turnip,gladio。</b>用 winglator 默认的 vortek,zink 时
 * Vulkan 初始化不干净，会连锁导致 rpcss.exe / explorer.exe 起不来，
 * Windows 程序创建窗口失败后直接退出——表现为「点了没反应」。
 */
public final class ToriiContainerProfile {

    /** 配置档版本；改动下面的参数时递增，已有容器会自动升级。 */
    private static final String PROFILE_VERSION = "4";
    private static final String EXTRA_PROFILE = "toriiProfile";
    private static final String LEGACY_EXTRA_PROFILE = "galboxProfile";

    private static final String GRAPHICS_DRIVER = "turnip,gladio";
    private static final String CPU_LIST = "4,5,6,7";
    /**
     * DXVK 版本必须和用户原来的 Winlator 对齐。
     *
     * <p>2.x 跑 D3D9 的 GalGame 在 Turnip/Adreno 上会闪屏（每帧 presentation 的 swapchain
     * 申请方式不一样）；1.10.3 是老的默认值，实测不闪。版本写进 dxwrapperConfig，
     * 而不是只靠 DefaultVersion，避免以后换基线时又被悄悄改掉。
     */
    private static final String DXVK_VERSION = "1.10.3";

    private ToriiContainerProfile() {}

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
            data.put("dxwrapperConfig", "version="+DXVK_VERSION+",framerate=60,maxDeviceMemory=0");
            // 环境变量用 Container.DEFAULT_ENV_VARS（已逐字对齐手机上不闪屏的那台 Winlator）
            data.put("envVars", Container.DEFAULT_ENV_VARS);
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
        ensureNativeDirectShow(container);
        String profile = container.getExtra(EXTRA_PROFILE, "");
        if (profile.isEmpty()) profile = container.getExtra(LEGACY_EXTRA_PROFILE, "");
        if (PROFILE_VERSION.equals(profile)) {
            if (!PROFILE_VERSION.equals(container.getExtra(EXTRA_PROFILE, ""))) {
                container.putExtra(EXTRA_PROFILE, PROFILE_VERSION);
                container.saveData();
            }
            return;
        }

        String driver = container.getGraphicsDriver();
        if (driver == null || !driver.contains("turnip")) {
            container.setGraphicsDriver(GRAPHICS_DRIVER);
        }
        if (container.getCPUList() == null) container.setCPUList(CPU_LIST);
        if (container.getCPUListWoW64() == null) container.setCPUListWoW64(CPU_LIST);
        if (container.getHUDMode() != 0) container.setHUDMode((byte) 0);
        // 环境变量与 dxwrapperConfig 直接对齐手机上不闪屏的那台 Winlator：
        // 上游塞进去的 MESA_VK_WSI_DEBUG / DXVK_HUD / MESA_GL_VERSION_OVERRIDE 等全部去掉，
        // 补上 turnip 需要的 FD_DEV_FEATURES；dxwrapper 额外带 framerate=60。
        if (!Container.DEFAULT_ENV_VARS.equals(container.getEnvVars())) {
            container.setEnvVars(Container.DEFAULT_ENV_VARS);
        }
        String dxwrapperConfig = container.getDXWrapperConfig();
        if (dxwrapperConfig == null || dxwrapperConfig.isEmpty()
            || !dxwrapperConfig.contains("framerate")) {
            container.setDXWrapperConfig("version="+DXVK_VERSION+",framerate=60,maxDeviceMemory=0");
        }

        container.putExtra(EXTRA_PROFILE, PROFILE_VERSION);
        container.saveData();
    }

    /** 首次进入时给用户看的说明。 */
    public static String onboardingHint() {
        return "首次使用会解压 Wine 运行环境（约 100MB），需要几分钟。之后导入游戏即可点开就玩。";
    }

    /**
     * DirectShow 一律换用原生 quartz。
     *
     * <p>wine 自带的 DirectShow 只有 MPEG-PS 的 splitter 和音频解码，
     * <b>没有 MPEG-1 视频解码器</b>，而且这条链要靠 winegstreamer + gst 才能补上，
     * 真机上 winegstreamer 从来没被加载过（日志里一次都没有）。结果是：
     * 剧情一到 OP/过场动画，filter graph 建不起来 → 播放器窗口永远全黑 → 卡死。
     *
     * <p>原生 quartz.dll（wincomponents/directshow.tzst，Win7 的）自带
     * MPEG-1 splitter + MPEG-1 video/audio 解码器 + Video Renderer，
     * 解码在 CPU 里做，出帧交给 ddraw → wined3d → gladio，这条 GL 链已经实测能出画面。
     *
     * <p>后路：/sdcard/torii_dshow_builtin 存在时不动它（万一某台设备上原生 quartz 更糟）。
     */
    private static void ensureNativeDirectShow(Container container) {
        // 真机日志实证（+ole / BOX64_WINEDBG 回溯栈）：
        //  - wine 自带 quartz + winegstreamer：wg_format_from_caps 对
        //    "video/mpeg, mpegversion=(int)1" 直接回 "Unhandled caps"，
        //    媒体类型缺失 → VMR 拷贝循环按错误 pitch 越界读 → 过场动画必崩。
        //    也就是说 wine 这条路根本解不了 MPEG-1，换 ddraw 后端也没用。
        //  - 原生 quartz（Win7）：自带 MPEG-1 分离器 + 视频/音频解码器 + VMR，
        //    只要把 CLSID 注册齐（尤其 VMR 私有的 {7d8aa343}）就能整条跑通。
        // 所以默认用原生；
        // 后路 /sdcard/torii_dshow_builtin 回到 wine 自带实现。
        // 图（FilterGraph）和渲染器（VMR）交给 wine 自带实现 —— 它能把窗口化的视频画到游戏窗口上；
        // MPEG-1 解码器则由原生 quartz 提供（wine 的 winegstreamer 不支持 MPEG-1 caps）。
        // 只有原生 quartz 整包替换时 VMR 会走 Windows 那套，在 wine 的 ddraw 上画不出来（黑屏）。
        // 结论（真机 + 反汇编实证）：
        //  1) wine 自带 quartz/winegstreamer 不支持 MPEG-1 caps（wg_format "Unhandled caps"），必崩；
        //  2) 原生解码器 + wine VMR 混搭会 pitch 不一致，拷贝循环越界，也必崩；
        //  3) 整包原生 quartz 不崩（剧情能推进），只剩 VMR 画面不显示。
        // 所以默认整包原生；要回 wine 自带实现建 /sdcard/torii_dshow_builtin。
        boolean wantBuiltin = new File(android.os.Environment.getExternalStorageDirectory(),
                "torii_dshow_builtin").exists();
        String desired = wantBuiltin ? "0" : "1";

        String current = container.getWinComponents();
        if (current == null || current.isEmpty()) current = Container.DEFAULT_WINCOMPONENTS;

        KeyValueSet wincomponents = new KeyValueSet(current);
        if (desired.equals(wincomponents.get("directshow"))) return;

        wincomponents.put("directshow", desired);
        container.setWinComponents(wincomponents.toString());
        container.saveData();
    }
}