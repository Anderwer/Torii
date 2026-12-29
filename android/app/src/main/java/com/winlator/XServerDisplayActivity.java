package com.winlator;

import android.app.PictureInPictureParams;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.preference.PreferenceManager;

import com.google.android.material.navigation.NavigationView;
import com.winlator.alsaserver.ALSAClient;
import com.winlator.container.AudioDrivers;
import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.container.DXWrappers;
import com.winlator.container.GraphicsDrivers;
import com.winlator.container.LaunchArgs;
import com.winlator.container.Shortcut;
import com.winlator.contentdialog.ActiveWindowsDialog;
import com.winlator.contentdialog.AudioDriverConfigDialog;
import com.winlator.contentdialog.ContentDialog;
import com.winlator.contentdialog.DXVKConfigDialog;
import com.winlator.contentdialog.DebugDialog;
import com.winlator.contentdialog.ScreenEffectDialog;
import com.winlator.contentdialog.TurnipConfigDialog;
import com.winlator.contentdialog.VKD3DConfigDialog;
import com.ewt45.winlator.E02_KeyInput;
import com.winlator.contentdialog.VirGLConfigDialog;
import com.winlator.contentdialog.WineD3DConfigDialog;
import com.winlator.core.AppUtils;
import com.winlator.torii.ToriiCompat;
import com.winlator.torii.ToriiCompatFallback;
import com.winlator.torii.ToriiEngineDetector;
import com.winlator.torii.ToriiGameCompat;
import com.winlator.torii.ToriiGameDataCompat;
import com.winlator.torii.ToriiLaunchAlias;
import com.winlator.torii.ToriiMovieCompat;
import com.winlator.torii.ToriiScreenPolicy;
import com.winlator.torii.ToriiWinePeFixCompat;
import com.winlator.torii.core.engine.EngineType;
import com.winlator.torii.core.game.playtime.GamePlaytimeRepository;
import com.winlator.torii.overlay.GalgameSideBar;
import com.winlator.core.DefaultVersion;
import com.winlator.core.EnvVars;
import com.winlator.core.FileUtils;
import com.winlator.core.GeneralComponents;
import com.winlator.torii.core.game.screen.GameScreenSizeStore;
import com.winlator.core.GameWindowMaximizer;
import com.winlator.core.KeyValueSet;
import com.winlator.core.LocaleEmulatorCompat;
import com.winlator.core.LocaleHelper;
import com.winlator.core.PreloaderDialog;
import com.winlator.core.ProcessHelper;
import com.winlator.core.RuntimeDllInstaller;
import com.winlator.core.ScreenSize;
import com.winlator.core.ContainerWatchdog;
import com.winlator.core.StringUtils;
import com.winlator.core.TarCompressorUtils;
import com.winlator.core.Win32AppWorkarounds;
import com.winlator.core.WineInfo;
import com.winlator.core.WineInstaller;
import com.winlator.core.WineRegistryEditor;
import com.winlator.core.WineStartMenuCreator;
import com.winlator.core.WineThemeManager;
import com.winlator.core.WineUtils;
import com.winlator.math.Mathf;
import com.winlator.renderer.GLRenderer;
import com.winlator.services.ForegroundService;
import com.winlator.widget.FrameRating;
import com.winlator.widget.MagnifierView;
import com.winlator.widget.TouchpadView;
import com.winlator.widget.XServerView;
import com.winlator.win32.PEParser;
import com.winlator.winhandler.TaskManagerDialog;
import com.winlator.winhandler.WinHandler;
import com.winlator.xconnector.UnixSocketConfig;
import com.winlator.xenvironment.RootFS;
import com.winlator.xenvironment.XEnvironment;
import com.winlator.xenvironment.components.ALSAServerComponent;
import com.winlator.xenvironment.components.GuestProgramLauncherComponent;
import com.winlator.xenvironment.components.NetworkInfoUpdateComponent;
import com.winlator.xenvironment.components.PulseAudioComponent;
import com.winlator.xenvironment.components.SysVSharedMemoryComponent;
import com.winlator.xenvironment.components.VirGLRendererComponent;
import com.winlator.xenvironment.components.VortekRendererComponent;
import com.winlator.xenvironment.components.XServerComponent;
import com.winlator.xserver.Atom;
import com.winlator.xserver.Property;
import com.winlator.xserver.ScreenInfo;
import com.winlator.xserver.Window;
import com.winlator.xserver.XKeycode;
import com.winlator.xserver.WindowManager;
import com.winlator.xserver.XServer;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.concurrent.Executors;

public class XServerDisplayActivity extends AppCompatActivity implements NavigationView.OnNavigationItemSelectedListener {
    /**
     * rootfs 补丁包（rootfs_patches.tzst / pulseaudio.tzst / 注册表调整）的版本号。
     * 只有补丁内容真的变了才递增；与 APK 版本号解耦，避免每次升级都重解压一遍。
     */
    private static final String PATCH_VERSION = "1";
    /** assets/runtimes/syswow64/XINPUT9_1_0.DLL 的字节数，用来判断容器里装的是空桩还是 wine builtin。 */
    private static final long XINPUT_STUB_SIZE = 3072L;
    /** assets/runtimes/lib/libEGL.so.1 的字节数；每次启动核对，换了新桥就覆盖旧文件。 */
    private static final long LIB_EGL_SIZE = 87680L;
    /**
     * 原生 DirectShow（wincomponents/directshow.tzst）是否已装进当前 prefix。
     * "1" 表示已按 directshow=1 解压过，"0" 表示已切回 wine builtin；
     * 缺省/空表示还没按这套逻辑装过，需要强制补解压一次 directshow。
     */
    private static final String EXTRA_NATIVE_DIRECTSHOW = "torii_native_directshow";

    private XServerView xServerView;
    private TouchpadView touchpadView;
    private ContainerWatchdog containerWatchdog;
    private volatile boolean sessionVisible = false;
    private XEnvironment environment;
    private DrawerLayout drawerLayout;
    private Container container;
    private XServer xServer;
    private RootFS rootFS;
    private FrameRating frameRating;
    private Shortcut shortcut;
    private LaunchArgs launchArgs;
    private static Intent pendingLaunchIntent;
    private String[] graphicsDriver = {GraphicsDrivers.DEFAULT_VULKAN_DRIVER, GraphicsDrivers.DEFAULT_OPENGL_DRIVER};
    private String audioDriver = Container.DEFAULT_AUDIO_DRIVER;
    private String dxwrapper = Container.DEFAULT_DXWRAPPER;
    private ScreenInfo screenInfo = new ScreenInfo(Container.DEFAULT_SCREEN_SIZE);
    private String screenOrientation = Container.DEFAULT_SCREEN_ORIENTATION;
    private boolean swapResolution = Container.DEFAULT_SWAP_RESOLUTION;
    private KeyValueSet[] dxwrapperConfig;
    private KeyValueSet[] graphicsDriverConfig = {new KeyValueSet(), new KeyValueSet()};
    private KeyValueSet audioDriverConfig;
    private String wincomponents;
    private WineInfo wineInfo = WineInfo.MAIN_WINE_INFO;
    /** 本次启动的游戏引擎（P1 识别结果，P0 用它挑 wine）。 */
    private EngineType gameEngine;
    private final EnvVars envVars = new EnvVars();
    private EnvVars overrideEnvVars;
    private ClipboardManager clipboardManager;
    private SharedPreferences preferences;
    private final WinHandler winHandler = new WinHandler(this);
    private float globalCursorSpeed = 1.0f;
    private boolean capturePointerOnExternalMouse = true;
    private MagnifierView magnifierView;
    private GalgameSideBar galgameSideBar;
    /** 诊断开关：/sdcard/torii_wine_debug 存在时把 wine 日志写到 Download/torii-wine.log 并打开 WINEDEBUG */
    private boolean debugWine;
    /** 文件名追踪开关：/sdcard/torii_file_trace 存在时 WINEDEBUG=+file，用来确认引擎到底开了哪个文件 */
    private boolean fileTrace;
    /** 自定义通道开关：/sdcard/torii_winedebug 首行内容直接当 WINEDEBUG，排「启动即退」时按需开通道而不用改代码重装 */
    private String customWineDebug;
    /** 本次会话是否把汉化补丁的 LocaleEmulator 换成了空桩（换过就要把语言切成日文） */
    private boolean localeEmulatorPatched;
    /** 启动前游戏兼容处理结果（DLL 覆盖、Siglus 注入包装器等） */
    private ToriiGameCompat.Result gameCompat = new ToriiGameCompat.Result();
    /** 自动回退：guest 启动时刻（elapsedRealtime）与正常退出标记。 */
    private static final long EARLY_TERMINATION_MS = 20000L;
    private volatile long sessionStartElapsedRealtime;
    private volatile boolean exiting;
    /** 这次会话是否已经把「游戏窗口尺寸」学进容器配置（只学一次） */
    private boolean learnedGameScreenSize;
    private DebugDialog debugDialog;
    public int frameRatingWindowId = -1;

    /* ── 游玩时长记账 ──────────────────────────────────────────────────────
     * 统计页按快捷方式路径（shortcut_path）累计时长，所以这里也用同一个 key。
     * 每 60 秒把已经玩掉的时间写进 prefs：进程被杀、系统清理、断电最多只丢 1 分钟，
     * 而不是「一晚上全丢」—— 之前 GamePlaytimeRepository.record 根本没人调，统计永远是 0。
     */
    private static final long PLAYTIME_TICK_MS = 60000L;
    private static final long PLAYTIME_MIN_CHUNK_MS = 10000L;
    private String playtimeUri;
    private long playtimeLastTick;
    private final Handler playtimeHandler = new Handler(Looper.getMainLooper());
    private final Runnable playtimeTicker = new Runnable() {
        @Override
        public void run() {
            flushPlaytime();
            if (playtimeUri != null && playtimeLastTick > 0) playtimeHandler.postDelayed(this, PLAYTIME_TICK_MS);
        }
    };

    private Win32AppWorkarounds win32AppWorkarounds;
    private String screenEffectProfile;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        AppUtils.setActivityTheme(this);
        super.onCreate(savedInstanceState);

        // onNewIntent 确认重启时通过静态字段传入新 Intent；recreate() 会沿用旧 Intent，需在此替换
        Intent pendingIntent = pendingLaunchIntent;
        pendingLaunchIntent = null;
        if (pendingIntent != null) setIntent(pendingIntent);

        AppUtils.hideSystemUI(this);
        AppUtils.keepScreenOn(this);
        setContentView(R.layout.xserver_display_activity);
        ForegroundService.startSession(this);
        // 只抓容器运行期间的 logcat：此处清空重抓，退出时停止，文件保留。
        MainApplication.startLogcatSession(this);

        final PreloaderDialog preloaderDialog = new PreloaderDialog(this);
        preferences = PreferenceManager.getDefaultSharedPreferences(this);
        boolean useAndroidClipboardOnWine = preferences.getBoolean("use_android_clipboard_on_wine", false);
        clipboardManager = useAndroidClipboardOnWine ? (ClipboardManager)getSystemService(CLIPBOARD_SERVICE) : null;
        E02_KeyInput.setup(winHandler, preferences.getBoolean("chinese_input_paste_mode", true));

        drawerLayout = findViewById(R.id.DrawerLayout);
        drawerLayout.setOnApplyWindowInsetsListener((view, windowInsets) -> windowInsets.replaceSystemWindowInsets(0, 0, 0, 0));
        drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED);

        NavigationView navigationView = findViewById(R.id.NavigationView);
        ProcessHelper.removeAllDebugCallbacks();
        File debugFlag = new File(android.os.Environment.getExternalStorageDirectory(), "torii_wine_debug");
        File legacyDebugFlag = new File(android.os.Environment.getExternalStorageDirectory(), "galbox_wine_debug");
        debugWine = debugFlag.exists() || legacyDebugFlag.exists();
        fileTrace = new File(android.os.Environment.getExternalStorageDirectory(), "torii_file_trace").exists();
        customWineDebug = readFirstLine(new File(android.os.Environment.getExternalStorageDirectory(), "torii_winedebug"));
        boolean enableLogs = customWineDebug != null || debugWine || fileTrace || preferences.getBoolean("enable_wine_debug", false) || preferences.getInt("box64_logs", 0) >= 1;
        ProcessHelper.logToFile = enableLogs;
        if (enableLogs) ProcessHelper.addDebugCallback(debugDialog = new DebugDialog(this));
        Menu menu = navigationView.getMenu();
        menu.findItem(R.id.menu_item_logs).setVisible(enableLogs);
        navigationView.setNavigationItemSelectedListener(this);

        rootFS = RootFS.find(this);

        if (!isGenerateWineprefix()) {
            ContainerManager containerManager = new ContainerManager(this);
            container = containerManager.getContainerById(getIntent().getIntExtra("container_id", 0));
            containerManager.activateContainer(container);

            boolean wineprefixNeedsUpdate = container.getExtra("wineprefixNeedsUpdate").equals("t");
            if (wineprefixNeedsUpdate) {
                preloaderDialog.show(R.string.updating_system_files);
                WineUtils.updateWineprefix(this, (status) -> {
                    if (status == 0) {
                        container.putExtra("wineprefixNeedsUpdate", null);
                        container.putExtra("wincomponents", null);
                        container.saveData();
                        AppUtils.restartActivity(this);
                    }
                    else finish();
                });
                return;
            }

            win32AppWorkarounds = new Win32AppWorkarounds(this);

            String shortcutPath = getIntent().getStringExtra("shortcut_path");
            if (shortcutPath != null && !shortcutPath.isEmpty()) {
                shortcut = new Shortcut(container, new File(shortcutPath));
                playtimeUri = shortcutPath;
            }

            // 统一使用内置 Wine 10；不再区分 Wine 9/10 或读取单游戏 wine 覆盖。
            File engineDir = resolveGameDir();
            gameEngine = ToriiEngineDetector.ensure(shortcut, engineDir);
            wineInfo = WineInfo.MAIN_WINE_INFO;
            android.util.Log.i("ToriiCompat", "engine=" + gameEngine + " wine=" + wineInfo.identifier());
            ToriiCompat.note("engine=" + gameEngine + " wine=" + wineInfo.identifier()
                + " shortcut=" + (shortcut != null ? shortcut.path : "null")
                + " exec=" + getIntent().getStringExtra("exec_path")
                + " dir=" + engineDir);

            launchArgs = new LaunchArgs(parseLaunchOverrides(), shortcut, getIntent().hasExtra("exec_path"));

            // drives 覆盖只影响本次会话（save=true 时由 ExternalLaunchActivity 落盘）
            String launchDrives = launchArgs.getOverride("drives", "");
            if (!launchDrives.isEmpty()) container.setTransientDrives(launchDrives);

            String graphicsDriver = container.getGraphicsDriver();
            audioDriver = container.getAudioDriver();
            String dxwrapper = container.getDXWrapper();
            wincomponents = container.getWinComponents();
            String dxwrapperConfig = container.getDXWrapperConfig();
            String graphicsDriverConfig = container.getGraphicsDriverConfig();
            audioDriverConfig = new KeyValueSet(container.getAudioDriverConfig());
            // 分辨率按游戏记：Torii 所有游戏共用一个容器，写进容器会互相打架。
            // 学过就用学到的，没学过回到 Torii 的默认值，绝不用容器里可能被别的游戏改过的值。
            String learnedScreenSize = GameScreenSizeStore.get(this, gameKey());
            screenOrientation = container.getScreenOrientation();
            swapResolution = container.isSwapResolution();

            graphicsDriver = launchArgs.getExtra("graphicsDriver", graphicsDriver);
            audioDriver = launchArgs.getExtra("audioDriver", audioDriver);
            dxwrapper = launchArgs.getExtra("dxwrapper", dxwrapper);
            wincomponents = launchArgs.getExtra("wincomponents", wincomponents);
            dxwrapperConfig = launchArgs.getExtra("dxwrapperConfig", dxwrapperConfig);
            graphicsDriverConfig = launchArgs.getExtra("graphicsDriverConfig", graphicsDriverConfig);
            audioDriverConfig = new KeyValueSet(launchArgs.getExtra("audioDriverConfig", audioDriverConfig.toString()));
            // 显式单游戏覆盖 > 已学到的窗口尺寸 > 引擎原生窗口尺寸（椎名里緒 RIO.INI）> 默认 1280x720。
            // 容器里的 screenSize 是所有游戏共享的旧值，不能覆盖这里按游戏决定的尺寸。
            String explicitScreenSize = launchArgs.getExtra("screenSize", "");
            if (!explicitScreenSize.isEmpty()) {
                screenInfo = resolveScreenInfo(explicitScreenSize);
            }
            else if (learnedScreenSize != null && !ToriiScreenPolicy.usesFixedDesktop(gameEngine, engineDir)) {
                screenInfo = new ScreenInfo(learnedScreenSize);
            }
            else {
                screenInfo = resolveScreenInfo(ToriiScreenPolicy.resolveDefaultScreenSize(
                        gameEngine, engineDir, AppUtils.getScreenWidth(), AppUtils.getScreenHeight()));
            }
            String debugScreenSize = readFirstLine(new File(android.os.Environment.getExternalStorageDirectory(), "torii_screensize"));
            if (debugScreenSize != null && !debugScreenSize.isEmpty()) {
                screenInfo = resolveScreenInfo(debugScreenSize);
                android.util.Log.i("ToriiCompat", "debug screenSize override=" + debugScreenSize);
            }
            screenOrientation = launchArgs.getExtra("screenOrientation", screenOrientation);
            swapResolution = launchArgs.getExtra("swapResolution", String.valueOf(swapResolution)).equals("true");

            applyScreenOrientation();

            if (swapResolution) {
                screenInfo = new ScreenInfo(screenInfo.height, screenInfo.width);
            }

            if (shortcut != null) {
                win32AppWorkarounds.applyStartupWorkarounds(!shortcut.wmClass.isEmpty() ? shortcut.wmClass : shortcut.path);
            }
            else {
                Intent intent = getIntent();
                if (intent.hasExtra("exec_path")) win32AppWorkarounds.applyStartupWorkarounds(FileUtils.getName(intent.getStringExtra("exec_path")));
            }

            this.graphicsDriver = GraphicsDrivers.parseIdentifiers(graphicsDriver);
            this.graphicsDriverConfig = GraphicsDrivers.parseConfigs(graphicsDriver, graphicsDriverConfig);
            this.dxwrapper = DXWrappers.parseIdentifier(dxwrapper);
            this.dxwrapperConfig = DXWrappers.parseConfigs(this.dxwrapper, dxwrapperConfig);
        }

        xServer = new XServer(this, screenInfo);
        xServer.honorSetInputFocus = gameEngine != EngineType.ETHORNELL;
        xServer.setWinHandler(winHandler);
        final boolean[] flags = {false, hasExecutable()};
        xServer.windowManager.addOnWindowModificationListener(new WindowManager.OnWindowModificationListener() {
            @Override
            public void onUpdateWindowContent(Window window) {
                if (window.id == frameRatingWindowId) frameRating.update();
            }

            @Override
            public void onUpdateWindowGeometry(Window window, boolean resized) {
                // 有些引擎先 map 再挪窗口（例如 NUKITASHI2 映射后才移到 450,235），
                // 只在 onMapWindow 挪一次会漏掉；每次几何变化都把越界窗口拉回屏幕内。
                GameWindowMaximizer.moveIntoView(xServer, window);
            }

            @Override
            public void onMapWindow(Window window) {
                GameWindowMaximizer.moveIntoView(xServer, window);
                if (gameCompat != null && gameCompat.needsFullscreenToggle) scheduleForcedFullscreenToggle();
                if (!flags[0] && window.isRenderable() && !window.getClassName().isEmpty()) {
                    xServerView.getRenderer().setCursorVisible(!preferences.getBoolean("absolute_touch", true));
                    preloaderDialog.closeOnUiThread();
                    flags[0] = true;
                    learnGameScreenSize(window);
                    // 启动时不再自动发全屏快捷键：有些引擎（椎名里緒 / 電脳戦線）收到 Alt+Enter
                    // 会切进自己的全屏模式，那套老 DirectDraw 全屏在 Wine 上会黑屏/卡住。
                    // 想要全屏就点侧栏「全屏」按钮（走同一串尝试按键）。
                    // 开关保留：auto_fullscreen=true 时才在启动时自动试。
                    if (preferences.getBoolean("auto_fullscreen", false)) {
                        // 先按常见快捷键挨个试（Alt+Enter / F11 / Alt+F / Ctrl+F），都不行就替它做
                        // 一次 WM 层面的最大化。三次机会覆盖「刚开始加载」「进标题画面」「进游戏」三个阶段。
                        AppUtils.runDelayed(XServerDisplayActivity.this::startFullscreenSweep, 2500);
                        AppUtils.runDelayed(XServerDisplayActivity.this::startFullscreenSweep, 12000);
                        AppUtils.runDelayed(XServerDisplayActivity.this::startFullscreenSweep, 22000);
                    }
                }

                if (flags[1] && window.attributes.isViewable() && window.isDesktopWindow()) {
                    window.attributes.setViewable(false);
                    if (window.attributes.isEnabled()) window.disableAllDescendants();
                }

                if (win32AppWorkarounds != null) win32AppWorkarounds.applyWindowWorkarounds(window);
                changeFrameRatingVisibility(window, true);
            }

            @Override
            public void onUnmapWindow(Window window) {
                changeFrameRatingVisibility(window, false);
            }
        });

        setupUI();

        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                if (!isGenerateWineprefix()) {
                    setupWineSystemFiles();
                    extractGraphicsDriverFiles();
                    changeWineAudioDriver();
                    forceWined3dSoftwareRenderer();
                }
                setupXEnvironment();
            }
            catch (Throwable t) {
                // 后台线程里的异常以前会被吞掉，界面永远停在启动画面上；现在直接报出来。
                onStartupFailure(preloaderDialog, t);
            }
        });
    }

    private void onStartupFailure(final PreloaderDialog dialog, final Throwable t) {
        try {
            ToriiCompatFallback.recordFailure(this, resolveLaunchExe(), String.valueOf(t));
        }
        catch (Throwable ignored) {
        }
        runOnUiThread(() -> {
            if (dialog != null) dialog.close();
            new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("容器启动失败")
                .setMessage(String.valueOf(t))
                .setCancelable(false)
                .setPositiveButton("退出", (d, w) -> exit())
                .show();
        });
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.setSystemLocale(newBase));
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent == null || !intent.getBooleanExtra(LaunchArgs.EXTRA_EXTERNAL_LAUNCH, false) || isFinishing()) return;

        String launchId = intent.getStringExtra(LaunchArgs.EXTRA_LAUNCH_ID);
        if (launchId != null && launchId.equals(getIntent().getStringExtra(LaunchArgs.EXTRA_LAUNCH_ID))) return;

        // 外置启动不弹任何确认框，直接替换当前会话
        // 先摘掉终止回调：停环境会 kill guest 进程，否则会触发 exit() 再次重启应用
        if (environment != null) {
            GuestProgramLauncherComponent launcher = environment.getComponent(GuestProgramLauncherComponent.class);
            if (launcher != null) launcher.setTerminationCallback(null);
        }
        // 只杀 box64 主进程会残留 wineserver/explorer 等子进程，逐个结束 guest 进程树
        for (ProcessHelper.PStat process : ProcessHelper.getChildProcesses()) {
            if (process.guestProcess) ProcessHelper.killProcess(process.pid);
        }
        pendingLaunchIntent = intent;
        recreate();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);

        if (hasFocus) {
            if (capturePointerOnExternalMouse) {
                // Captured events are delivered to the focused view.
                View captureView = touchpadView;
                if (captureView.requestFocus()) captureView.requestPointerCapture();
            }

            if (winHandler != null && clipboardManager != null && clipboardManager.hasPrimaryClip()) {
                ClipData primaryClip = clipboardManager.getPrimaryClip();
                if (primaryClip != null && primaryClip.getItemCount() > 0) {
                    winHandler.setClipboardData(primaryClip.getItemAt(0).getText().toString());
                }
            }
        }
    }


    /** 会话开始（回到前台）：起计时器。只统计「真的在前台玩」的时间，切后台不累加。 */
    private void startPlaytimeSession() {
        if (playtimeUri == null) return;
        playtimeLastTick = SystemClock.elapsedRealtime();
        playtimeHandler.removeCallbacks(playtimeTicker);
        playtimeHandler.postDelayed(playtimeTicker, PLAYTIME_TICK_MS);
    }

    /** 把这次 tick 里玩掉的时间入账；[playtimeLastTick] 随之前移，可重复调用。 */
    private void flushPlaytime() {
        if (playtimeUri == null || playtimeLastTick <= 0) return;
        long now = SystemClock.elapsedRealtime();
        long elapsed = now - playtimeLastTick;
        playtimeLastTick = now;
        if (elapsed < PLAYTIME_MIN_CHUNK_MS) return;
        try {
            GamePlaytimeRepository.record(this, playtimeUri, elapsed);
        }
        catch (Throwable ignored) {}
    }

    /** 会话结束（切后台 / 退出 / 销毁）：结算最后一段并停表。 */
    private void stopPlaytimeSession() {
        playtimeHandler.removeCallbacks(playtimeTicker);
        flushPlaytime();
        playtimeLastTick = 0;
    }

    @Override
    public void onResume() {
        super.onResume();
        sessionVisible = true;
        startPlaytimeSession();
        if (environment != null) {
            xServerView.onResume();
            environment.onResume();
            // 回到前台立刻要一帧：渲染管线是 RENDERMODE_WHEN_DIRTY，没有 damage 就不会重绘，
            // 上一次停在屏幕上的那帧会让「进程其实已经活了」的容器看起来像还卡着。
            xServerView.requestRender();
        }
        // 设置里改了触控方式，回到游戏时立刻生效
        applyTouchMode();
        if (galgameSideBar != null) galgameSideBar.invalidate();
        ForegroundService.onResumeSession(this);
    }

    @Override
    public void onPause() {
        ForegroundService.onPauseSession(this);
        // 先结算游玩时长，再让容器进后台：切后台不累计，但已经玩掉的那段必须落盘。
        stopPlaytimeSession();
        // 切后台前把指针按键状态清零：容器被 SIGSTOP 之后系统仍可能吞掉 UP，
        // 回到前台时那个「按住的左键」会让游戏一直处在拖拽状态，点哪都没反应。
        if (xServer != null) xServer.forceReleasePointerButtons();
        super.onPause();
        sessionVisible = isInPictureInPictureMode() || isInMultiWindowMode();
        if (environment != null && !isInPictureInPictureMode() && !isInMultiWindowMode()) {
            environment.onPause();
            xServerView.onPause();
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode, Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        sessionVisible = isInPictureInPictureMode();
        ForegroundService.setPipMode(isInPictureInPictureMode);
    }

    @Override
    protected void onDestroy() {
        stopPlaytimeSession();
        if (containerWatchdog != null) {
            containerWatchdog.stop();
            containerWatchdog = null;
        }
        winHandler.stop();
        if (environment != null) environment.stopEnvironmentComponents();
        // 兜底：Activity 未经 exit() 而销毁时也要停掉 logcat，避免进程泄漏。
        // 幂等，且此时文件已写好，不影响保留。
        MainApplication.stopLogcatSession();
        ForegroundService.stopSession(this);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        // 返回键不再弹 Winlator 那套侧边抽屉（那里全是旧版菜单，进游戏后误触弹出来很突兀）。
        // 只有抽屉恰好是开着的（四指轻点打开）时才用它来关闭。
        if (drawerLayout != null && drawerLayout.isDrawerOpen(GravityCompat.START)) {
            drawerLayout.closeDrawers();
        }
    }

    @Override
    public boolean onNavigationItemSelected(@NonNull MenuItem item) {
        final GLRenderer renderer = xServerView.getRenderer();
        switch (item.getItemId()) {
            case R.id.menu_item_keyboard:
                AppUtils.showKeyboard(this);
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_toggle_fullscreen:
                renderer.toggleFullscreen();
                drawerLayout.closeDrawers();
                touchpadView.toggleFullscreen();
                if (galgameSideBar != null) galgameSideBar.invalidate();   // 全屏没有黑边，条要跟着消失/重现
                break;
            case R.id.menu_item_move_cursor_to_touchpoint:
                touchpadView.setMoveCursorToTouchpoint(!touchpadView.isMoveCursorToTouchpoint());
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_task_manager:
                (new TaskManagerDialog(this)).show();
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_active_windows:
                (new ActiveWindowsDialog(this)).show();
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_magnifier:
                if (magnifierView == null) {
                    final FrameLayout container = findViewById(R.id.FLXServerDisplay);
                    magnifierView = new MagnifierView(this);
                    magnifierView.setZoomButtonCallback((value) -> {
                        renderer.setMagnifierZoom(Mathf.clamp(renderer.getMagnifierZoom() + value, 1.0f, 3.0f));
                        magnifierView.setZoomValue(renderer.getMagnifierZoom());
                    });
                    magnifierView.setZoomValue(renderer.getMagnifierZoom());
                    magnifierView.setHideButtonCallback(() -> {
                        container.removeView(magnifierView);
                        magnifierView = null;
                    });
                    container.addView(magnifierView);
                }
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_screen_effect:
                (new ScreenEffectDialog(this)).show();
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_pip_mode:
                PictureInPictureParams pipParams = (new PictureInPictureParams.Builder())
                    .setAspectRatio(screenInfo.aspectRatio())
                    .build();
                enterPictureInPictureMode(pipParams);
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_logs:
                debugDialog.show();
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_fix_perms:
                Executors.newSingleThreadExecutor().execute(() -> {
                    try {
                        Runtime.getRuntime().exec(new String[]{"chmod", "-R", "777", rootFS.getRootDir().getAbsolutePath()});
                    } catch (Exception e) {}
                    AppUtils.showToast(this, R.string.fix_perms_done);
                });
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_touchpad_help:
                showTouchpadHelpDialog();
                break;
            case R.id.menu_item_exit:
                exit();
                break;
        }
        return true;
    }

    public SharedPreferences getPreferences() {
        return preferences;
    }

    private void applyScreenOrientation() {
        switch (screenOrientation) {
            case "landscape":
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                break;
            case "portrait":
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
                break;
            case "auto":
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR);
                break;
            default:
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                break;
        }
    }

    /* ── 自动全屏 ────────────────────────────────────────────────────────
     * 各种 Galgame 引擎切全屏的键不统一，按最常见到最少见的顺序挨个试，
     * 每试一个等 1.8 秒看窗口铺满了没有；都不行就替客户端做一次 WM 层面的最大化。
     *   1. Alt+Enter    —— DirectX 时代最通用（多数引擎 / Unity / RPGMaker）；
     *                       椎名里緒系（ぬきたし / 死神のテスタメント）的攻略也是这个键
     *   2. F11          —— 分辨率或全屏切换（部分日系引擎、KiriKiri 系）
     *   3. Alt+F        —— System4 系（AliceSoft 一派）
     *   4. Ctrl+F       —— 少数引擎
     *   5. Ctrl+Enter   —— 部分老引擎
     *   6. F12          —— 少数引擎
     *   7. Alt+Space → X —— Win32 系统菜单的「最大化」（Steam 上 ぬきたし 玩家的做法）
     */
    private static final int FULLSCREEN_SWEEP_STEPS = 8;
    private static final long FULLSCREEN_SWEEP_INTERVAL_MS = 1800L;
    private boolean fullscreenSweepRunning;
    private boolean forcedFullscreenScheduled;

    /**
     * 某些 D3D11 引擎（新版 Artemis）窗口模式下画面全白，按 Alt+Enter 切到全屏后才正常渲染。
     * 这类游戏启动加载慢（大 pfs 要几十秒），所以在多个时间点重试，直到窗口真正铺满桌面为止。
     */
    private void scheduleForcedFullscreenToggle() {
        if (forcedFullscreenScheduled) return;
        forcedFullscreenScheduled = true;
        final long[] delays = {20000L, 30000L, 40000L, 50000L, 60000L, 70000L, 80000L, 95000L, 110000L};
        for (long delay : delays) {
            AppUtils.runDelayed(() -> {
                if (isFinishing() || xServer == null) return;
                Window main = GameWindowMaximizer.findMainWindow(xServer);
                if (main == null) return;
                int sw = xServer.screenInfo.width, sh = xServer.screenInfo.height;
                // 这个引擎启动时开的是「桌面+12px 窗口边框」的 1932×1092 窗口（比桌面大一圈），
                // 画面全白；Alt+Enter 切到真正的 1920×1080 全屏后才正常渲染。
                boolean oversized = main.getWidth() > sw + 2 || main.getHeight() > sh + 2;
                if (!oversized && GameWindowMaximizer.isFullscreen(xServer)) return;
                android.util.Log.i("ToriiCompat", "forced fullscreen Alt+Enter win=" + main.getWidth() + "x" + main.getHeight());
                sendKeyCombo(XKeycode.KEY_ALT_L, XKeycode.KEY_ENTER);
            }, delay);
        }
    }

    private void startFullscreenSweep() {
        if (fullscreenSweepRunning || GameWindowMaximizer.isFullscreen(xServer)) return;
        fullscreenSweepRunning = true;
        runFullscreenStep(0);
    }

    private void runFullscreenStep(final int step) {
        if (isFinishing()) {
            fullscreenSweepRunning = false;
            return;
        }
        if (step >= FULLSCREEN_SWEEP_STEPS || GameWindowMaximizer.isFullscreen(xServer)) {
            fullscreenSweepRunning = false;
            if (galgameSideBar != null) galgameSideBar.invalidate();
            return;
        }

        try {
            switch (step) {
                case 0:
                    sendKeyCombo(XKeycode.KEY_ALT_L, XKeycode.KEY_ENTER);
                    break;
                case 1:
                    tapKey(XKeycode.KEY_F11);
                    break;
                case 2:
                    sendKeyCombo(XKeycode.KEY_ALT_L, XKeycode.KEY_F);
                    break;
                case 3:
                    sendKeyCombo(XKeycode.KEY_CTRL_L, XKeycode.KEY_F);
                    break;
                case 4:
                    sendKeyCombo(XKeycode.KEY_CTRL_L, XKeycode.KEY_ENTER);
                    break;
                case 5:
                    tapKey(XKeycode.KEY_F12);
                    break;
                case 6:
                    // Win32 系统菜单：Alt+Space 弹出，再按 X 选「最大化(Ma&ximize)」
                    sendKeyCombo(XKeycode.KEY_ALT_L, XKeycode.KEY_SPACE);
                    AppUtils.runDelayed(() -> {
                        try {
                            tapKey(XKeycode.KEY_X);
                        }
                        catch (Throwable ignored) {}
                    }, 350);
                    break;
                default:
                    // 不再强制改窗口几何：引擎不会按新尺寸重排，画面会被裁歪
                    break;
            }
        }
        catch (Throwable ignored) {}

        AppUtils.runDelayed(() -> runFullscreenStep(step + 1), FULLSCREEN_SWEEP_INTERVAL_MS);
    }

    private void sendKeyCombo(XKeycode modifier, XKeycode key) {
        xServer.injectKeyPress(modifier);
        xServer.injectKeyPress(key);
        xServer.injectKeyRelease(key);
        xServer.injectKeyRelease(modifier);
    }

    private void tapKey(XKeycode key) {
        xServer.injectKeyPress(key);
        xServer.injectKeyRelease(key);
    }

    /**
     * 侧栏「全屏」按钮：走 Torii 自己合成层的全屏放大（类似 Magpie：不依赖引擎）。
     * 取游戏客户区窗口（必要时从 Wine 外框画布里裁掉标题栏/白边框），等比居中到 X 屏；
     * 16:9 游戏铺满，4:3 等游戏两侧留黑不拉伸；快捷键条保持左右两侧布局。
     * 只进全屏，不提供还原。
     */
    private void toggleGuestFullscreen() {
        if (xServerView == null) return;
        GLRenderer renderer = xServerView.getRenderer();
        if (renderer == null || renderer.isForceWindowsFullscreen()) return;
        renderer.setForceWindowsFullscreen(true);
        if (galgameSideBar != null) galgameSideBar.invalidate();
    }

    /** 黑边快捷键条的「退出」：先弹一次确认，确认了才真的关掉容器回游戏库。 */
    private void confirmExitContainer() {
        if (isFinishing()) return;
        new androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("退出容器")
            .setMessage("容器会关闭，没存档的进度会丢。确定退出？")
            .setPositiveButton("退出", (dialog, which) -> exit())
            .setNegativeButton("取消", null)
            .show();
    }

    private void exit() {
        exiting = true;
        winHandler.stop();
        if (environment != null) environment.stopEnvironmentComponents();
        // 容器会话结束：停止抓取，文件保留供查看
        MainApplication.stopLogcatSession();

        Intent intent = getIntent();
        if (intent.hasExtra("exec_path")) {
            AppUtils.RestartApplicationOptions options = new AppUtils.RestartApplicationOptions();
            options.containerId = container.id;
            options.startPath = FileUtils.getDirname(intent.getStringExtra("exec_path"));
            AppUtils.restartApplication(this, options);
        }
        else AppUtils.restartApplication(this);
        ForegroundService.stopSession(this);
    }

    /** 这次要启动的游戏目录（dosToUnix 后的父目录）；拿不到就返回 null。 */
    private File resolveGameDir() {
        try {
            String dosPath = null;
            if (shortcut != null && shortcut.path != null) dosPath = shortcut.path;
            else {
                String execPath = getIntent().getStringExtra("exec_path");
                if (execPath != null) dosPath = WineUtils.unixToDOSPath(execPath, container);
            }
            if (dosPath == null) return null;
            return new File(FileUtils.getDirname(WineUtils.dosToUnixPath(dosPath, container)));
        }
        catch (Throwable t) {
            return null;
        }
    }

    /**
     * 把这次窗口的尺寸记成容器的屏幕尺寸。
     *
     * <p>Torii 建容器时固定写 1280×720，但很多 Galgame 自己开 1600×900 / 1960×1102 的窗口 ——
     * 窗口比桌面大，wine 只会把它摆得乱七八糟还裁掉一截，看起来就像「没全屏、还不在中间」。
     * 这里学到游戏真正想要的尺寸后写进容器，下一次启动桌面就等于窗口，画面自然铺满。
     */
    /**
     * 这个游戏的稳定标识（用来记「它自己开多大窗口」）。
     *
     * <p>优先用启动文件的 DOS 路径：Torii 里一个游戏一个快捷方式，路径唯一且重命名游戏不会变。
     */
    private String gameKey() {
        try {
            if (shortcut != null && shortcut.path != null && !shortcut.path.isEmpty()) return shortcut.path;
            String execPath = getIntent().getStringExtra("exec_path");
            if (execPath != null && !execPath.isEmpty()) return execPath;
            if (container != null) return "container:" + container.id;
        }
        catch (Throwable ignored) {}
        return null;
    }

    private void learnGameScreenSize(Window window) {
        if (learnedGameScreenSize) return;
        learnedGameScreenSize = true;
        // 固定桌面引擎（Artemis / Ethornell / Yu-Ris 等）的窗口尺寸随桌面变化，学了反而会互相打架。
        if (ToriiScreenPolicy.usesFixedDesktop(gameEngine, resolveGameDir())) return;

        int width = window.getWidth();
        int height = window.getHeight();
        if (width < 320 || height < 200) return;

        ScreenInfo current = screenInfo;
        if (Math.abs(width - current.width) <= 8 && Math.abs(height - current.height) <= 8) return;

        int maxWidth = AppUtils.getScreenWidth();
        int maxHeight = AppUtils.getScreenHeight();
        width = Math.min(width, maxWidth);
        height = Math.min(height, maxHeight);
        if ((width & 1) != 0) width--;
        if ((height & 1) != 0) height--;

        GameScreenSizeStore.put(this, gameKey(), width, height);
    }
    private void setupWineSystemFiles() {

        String appVersion = String.valueOf(AppUtils.getVersionCode(this));
        String rfsVersion = String.valueOf(rootFS.getVersion());
        boolean containerDataChanged = false;

        // 汉化补丁自带的 Locale Emulator 在 wine 里加载必失败（它的核心 DLL 依赖 LEProc 的共享节 +
        // wine 没有的 ntdll 导出），失败会让整个启动器退出 → 全黑。这里把它换成空桩，
        // 真正的“转区”改由 LC_ALL=ja_JP.UTF-8 交给 wine 自己（效果等价，且不碰 ntdll 内部）。
        File gameDir = resolveGameDir();
        if (gameDir != null) localeEmulatorPatched = LocaleEmulatorCompat.patch(this, gameDir);
        gameCompat = ToriiGameCompat.prepare(this, container, gameDir, resolveLaunchExe(), gameEngine);
        ToriiMovieCompat.applyMovieSkipSwitch(resolveGameDir());
        if (ToriiCompat.needsBgiMovieNames(gameEngine)) ToriiMovieCompat.fixMovieFileNames(resolveGameDir());

        // 常用 Windows 运行库（VC++ 7.1 / 11.0 / 12.0 / 14.x、MFC42、MFC71、ATL）。
        // wine 只自带 2005/2010 两代，现在的 x86 小黄油大多是 VS2015+ 编的：缺 MSVCP140 /
        // VCRUNTIME140 时插件 DLL 进不去 DllMain，表现是「窗口建出来、画面永远是黑的」。
        // 装进 drive_c/windows/syswow64，wine 加载原生 DLL 优先，一次装好长期有效；幂等。
        File winDir = new File(rootFS.getRootDir(), RootFS.WINEPREFIX + "/drive_c/windows");

        if (!RuntimeDllInstaller.isReady(this, winDir)) {
            if (RuntimeDllInstaller.install(this, winDir)) containerDataChanged = true;
        }

        // XInput9_1_0 的 wine builtin 在 wow64 下有个坑：游戏 FreeLibrary 之后仍会调用它的函数指针，
        // 模块此时已经真被卸载 → 执行已释放页 → c0000005（info[0]=8，DEP 违例），进程直接没了。
        // 空桩把自己 PIN 住，FreeLibrary 也卸不掉，指针永远有效；导出统一返回
        // ERROR_DEVICE_NOT_CONNECTED，游戏看到的和 wine builtin 一模一样。
        // 每次启动都核对：wineboot 更新 prefix 时会把 syswow64 里的 builtin 复原，只装一次会被抹掉。
        File xinputStub = new File(winDir, "syswow64/XINPUT9_1_0.DLL");
        if (!xinputStub.isFile() || xinputStub.length() != XINPUT_STUB_SIZE) {
            // FileOutputStream 打不开只读文件，FileUtils.copy 又是静默 catch，所以先清掉再写。
            xinputStub.setWritable(true);
            xinputStub.delete();
            FileUtils.copy(this, "runtimes/syswow64/XINPUT9_1_0.DLL", xinputStub);
            containerDataChanged = true;
        }

        // ---- usr/lib/libEGL.so.1：给 wine 的 wgl 补一个 EGL ----
        // wine 10 的 wgl 只认 EGL：win32u.so 里有 egl_init / describe_egl_config，
        // 整个库里没有一个 glX 符号。可运行时只有 gladio 的 libGL.so.1（纯 GLX），
        // 于是每次 GL 初始化都死在「Failed to load libEGL.so.1」。
        // D3D9 的 GalGame 平时由 DXVK/Vulkan 出画面，看不出问题；一旦 quartz 播过场动画
        // （Video Renderer -> ddraw -> wined3d -> wgl）拿不到 GL 上下文就永久黑屏。
        // 这个 EGL 桥把 EGL 调译成 gladio 的 GLX（源码 daemon 在 cpp/eglbridge/libEGL.c）。
        // 后路：/sdcard/torii_no_egl 存在时不安装（万一某台设备上它反而更糟）。
        File eglBridge = new File(rootFS.getRootDir(), "usr/lib/libEGL.so.1");
        boolean eglDisabled = new File(android.os.Environment.getExternalStorageDirectory(), "torii_no_egl").exists();
        if (eglDisabled) {
            if (eglBridge.exists()) {
                eglBridge.setWritable(true);
                eglBridge.delete();
                containerDataChanged = true;
            }
        }
        else {
            if (!eglBridge.isFile() || eglBridge.length() != LIB_EGL_SIZE) {
                File libDir = eglBridge.getParentFile();
                if (libDir != null && !libDir.isDirectory()) libDir.mkdirs();
                eglBridge.setWritable(true);
                eglBridge.delete();
                FileUtils.copy(this, "runtimes/lib/libEGL.so.1", eglBridge);
                containerDataChanged = true;
            }
            if (eglBridge.isFile()) eglBridge.setExecutable(true);
            // 排查用：确认设备上到底是哪一版桥（长度对不上 = 还是旧的）。
            android.util.Log.i("ToriiEgl", "libEGL installed=" + eglBridge.isFile()
                    + " len=" + eglBridge.length() + " want=" + LIB_EGL_SIZE);
        }

        boolean wineprefixWasUpdated = WineUtils.isWineprefixWasUpdated(container);
        boolean rootfsChanged = !container.getExtra("rfsVersion").equals(rfsVersion);
        boolean patchesApplied = PATCH_VERSION.equals(container.getExtra("patchesVersion"));
        boolean appVersionChanged = !container.getExtra("appVersion").equals(appVersion);
        // 老容器（0.1.x / 0.2.x）没有 patchesVersion 记录，但 appVersion 有值说明补丁至少跑过一次，
        // 直接认账。以前只要有任何一个 APK 版本号变化就重解压几百 MB 的 rootfs_patches，
        // 表现就是「一直停在正在启动容器」——这正是要避免的。
        boolean legacyPatchesApplied = !patchesApplied && !container.getExtra("appVersion").isEmpty();

        if (!patchesApplied && !legacyPatchesApplied || rootfsChanged || wineprefixWasUpdated) {
            applyGeneralPatches(container);
            container.putExtra("patchesVersion", PATCH_VERSION);
            container.putExtra("rfsVersion", rfsVersion);
            containerDataChanged = true;
        }
        else if (!patchesApplied) {
            container.putExtra("patchesVersion", PATCH_VERSION);
            containerDataChanged = true;
        }
        if (appVersionChanged) {
            container.putExtra("appVersion", appVersion);
            containerDataChanged = true;
        }

        if (verifyUserRegistry()) containerDataChanged = true;
        if (extractDXWrapperFiles()) containerDataChanged = true;

        boolean nativeQuartzMode = "1".equals(new KeyValueSet(wincomponents).get("directshow"));
        boolean wincomponentsChanged = !wincomponents.equals(container.getExtra("wincomponents"));
        // 原生 quartz.dll 的真实大小（syswow64/system32）用来校验上次解压是否真的落地；
        // 旧容器可能 marker 缺失，也可能 prefix 里 quartz 被 wineboot 还原成 builtin。
        File quartzWow64 = new File(winDir, "syswow64/quartz.dll");
        File quartz64 = new File(winDir, "system32/quartz.dll");
        boolean nativeQuartzFilesOk = quartzWow64.isFile() && quartzWow64.length() == NATIVE_QUARTZ_SIZE
                && quartz64.isFile() && quartz64.length() == NATIVE_QUARTZ_SIZE_64;
        // ToriiContainerProfile.ensureNativeDirectShow() 在首页就把容器 wincomponents 的
        // directshow 改成 1 并保存；进入这里时 wincomponents 与 extra 已经相等，原来只按
        // wincomponents 变化触发提取，已有容器会永远跳过 directshow.tzst 的解压，prefix 里
        // 仍是 wine builtin quartz（绕到 winegstreamer 后 box64 缺 gstreamer/gtk 死锁）。
        // 用独立 marker + quartz 文件大小双校验：缺 marker 或大小不符时强制补解压一次；
        // 切换 directshow=0/1 时 wincomponentsChanged 仍会照常提取并更新 marker。
        boolean forceNativeDirectShow = nativeQuartzMode
                && (!"1".equals(container.getExtra(EXTRA_NATIVE_DIRECTSHOW, "")) || !nativeQuartzFilesOk);

        if (wincomponentsChanged || forceNativeDirectShow) {
            boolean directShowOk = extractWinComponentFiles(forceNativeDirectShow);
            if (wincomponentsChanged) {
                container.putExtra("wincomponents", wincomponents);
                containerDataChanged = true;
            }
            // directshow=1 只有解压成功才记 "1"，失败下次启动继续重试；directshow=0 记 "0"，
            // 这样之后切回 1 仍会重新提取原生 quartz。
            if (!nativeQuartzMode || directShowOk) {
                String marker = nativeQuartzMode ? "1" : "0";
                if (!marker.equals(container.getExtra(EXTRA_NATIVE_DIRECTSHOW, ""))) {
                    container.putExtra(EXTRA_NATIVE_DIRECTSHOW, marker);
                    containerDataChanged = true;
                }
            }
        }

        // 两套 DirectShow 方案互斥：
        //   directshow=0（wine builtin quartz）→ wine 没有 MPEG-1 解码器，注入原生解码类；
        //   directshow=1（原生 quartz）→ 图和 VMR 都是原生的，必须跑 regsvr32 注册它全部 CLSID，
        //                                否则 CoCreateInstance(CLSID_FilterGraph) 返回 NULL，
        //                                游戏直接崩在 0x515112（已反汇编确认：eax=[this+0xc]==0，
        //                                紧接着 mov ecx,[eax] 读空指针）。
        android.util.Log.i("ToriiDS", "wincomponents="+wincomponents
                +" nativeQuartzMode="+nativeQuartzMode
                +" forceNativeDirectShow="+forceNativeDirectShow
                +" nativeDirectShowMarker="+container.getExtra(EXTRA_NATIVE_DIRECTSHOW, "")
                +" quartzFilesBefore="+nativeQuartzFilesOk
                +" quartzLen="+quartzWow64.length()+","+quartz64.length()
                +" containerPrefix="+container.getRootDir().getAbsolutePath());
        // 整包原生时不需要单独注入解码器（会造 pitch 不一致 → 拷贝越界崩溃）
        if (!nativeQuartzMode && installNativeMpegDecoder()) containerDataChanged = true;
        if (nativeQuartzMode && registerNativeVmrClasses()) containerDataChanged = true;
        if (ToriiCompat.needsShiinaRioRegistry(gameEngine)) registerShiinaRioInstall();
        dumpRegistryForDiagnosis();

        String desktopTheme = container.getDesktopTheme();
        if (!(desktopTheme+","+xServer.screenInfo).equals(container.getExtra("desktopTheme"))) {
            WineThemeManager.apply(this, new WineThemeManager.ThemeInfo(desktopTheme), xServer.screenInfo);
            container.putExtra("desktopTheme", desktopTheme+","+xServer.screenInfo);
            containerDataChanged = true;
        }

        WineStartMenuCreator.create(this, container);
        WineUtils.createDosdevicesSymlinks(container, true);

        String startupSelection = String.valueOf(container.getStartupSelection());
        if (!startupSelection.equals(container.getExtra("startupSelection")) || wineprefixWasUpdated) {
            WineUtils.changeServicesStatus(container, container.getStartupSelection());
            container.putExtra("startupSelection", startupSelection);
            containerDataChanged = true;
        }

        boolean openAndroidBrowserFromWine = preferences.getBoolean("open_android_browser_from_wine", true);
        String openAndroidBrowserFromWineStr = openAndroidBrowserFromWine ? "t" : "f";
        if (!openAndroidBrowserFromWineStr.equals(container.getExtra("openAndroidBrowserFromWine")) || wineprefixWasUpdated) {
            WineUtils.changeBrowsersRegistryKey(container, openAndroidBrowserFromWine);
            container.putExtra("openAndroidBrowserFromWine", openAndroidBrowserFromWineStr);
            containerDataChanged = true;
        }

        // #110 等精确目标的 rootfs tree 32 位 PE builtins 临时替换 / 非目标恢复。
        // rootfs 已就绪、Wine 尚未启动（setupXEnvironment 在此之后调用）。
        ToriiWinePeFixCompat.sync(this, rootFS.getRootDir(),
            gameCompat != null && gameCompat.wineRootfsPeFix);

        if (containerDataChanged) container.saveData();
    }

    /** 读诊断文件首行；文件不存在或内容为空时返回 null。 */
    private static String readFirstLine(File file) {
        if (!file.isFile()) return null;
        String text = FileUtils.readString(file);
        if (text == null) return null;
        int newline = text.indexOf('\n');
        String line = (newline >= 0 ? text.substring(0, newline) : text).trim();
        return line.isEmpty() ? null : line;
    }

    private void setupXEnvironment() {
        String rootPath = rootFS.getRootDir().getPath();
        envVars.put("MESA_DEBUG", "silent");
        envVars.put("MESA_NO_ERROR", "1");
        envVars.put("WINEPREFIX", rootPath+RootFS.WINEPREFIX);
        envVars.put("WINE_DO_NOT_CREATE_DXGI_DEVICE_MANAGER", "1");

        boolean enableWineDebug = preferences.getBoolean("enable_wine_debug", false);
        String wineDebugChannels = preferences.getString("wine_debug_channels", SettingsPrefs.DEFAULT_WINE_DEBUG_CHANNELS);
        if (customWineDebug != null) {
            // 自定义通道优先：文件首行写什么就用什么（如 "+d3d,+win,+relay"），排「启动即退」时不用改代码。
            // 同时放行 winedbg，崩溃时日志里有带符号的回溯。
            envVars.put("WINEDEBUG", customWineDebug);
            envVars.put("BOX64_WINEDBG", "1");
        }
        else if (fileTrace) {
            // 只开文件名通道：确认引擎到底打开了哪个文件（补丁文件到底有没有被读）。
            // 单独一个开关，避免和 +module 之类混在一起把日志撑爆。
            envVars.put("WINEDEBUG", "+file");
        }
        else if (debugWine) {
            // 诊断模式：模块加载/错误通道全开，配合 torii-wine.log 排「黑屏/闪退」这类问题。
            // +quartz/+strmbase 看 filter graph，+wined3d/+ddraw 看呈现，+seh 看崩溃。
            envVars.put("WINEDEBUG", "+err,+warn,+fixme,+module,+loaddll,+seh,+quartz,+strmbase,+wined3d,+ddraw");
            // box64 默认拒绝拉起 winedbg，崩溃时只剩一句「Couldn't start debugger」。
            // 打开这个开关后 winedbg 会真的跑起来，日志里就有带符号的回溯（函数名 + 偏移），
            // 定位「哪个函数在越界读写」靠它。
            envVars.put("BOX64_WINEDBG", "1");
        }
        else envVars.put("WINEDEBUG", enableWineDebug && !wineDebugChannels.isEmpty() ? "+"+wineDebugChannels.replace(",", ",+") : "-all");

        FileUtils.clear(rootFS.getTmpDir());

        GuestProgramLauncherComponent guestProgramLauncherComponent = new GuestProgramLauncherComponent();

        if (container != null) {
            if (container.getHUDMode() == FrameRating.Mode.FULL.ordinal()) envVars.put("X11_WND_GPU_INFO", "1");

            String desktopName = hasExecutable() ? "nogui" : "shell";
            String guestExecutable = "wine explorer /desktop="+desktopName+","+xServer.screenInfo+" "+getWineStartCommand();
            guestProgramLauncherComponent.setGuestExecutable(guestExecutable);

            envVars.putAll(container.getEnvVars());
            // box64 默认 PERFORMANCE 预设关掉 BOX64_DYNAREC_X87DOUBLE，x87 寄存器缓存会按
            // float32 精度保存，老 32 位游戏把指针/整数经 x87 转换（>2^24）会丢低位，表现为
            // 脚本算错、随机/密钥错位或崩溃（椎名里緒实测）。这里对所有引擎统一强制 x87
            // double 缓存；代价仅 x87 密集代码略慢，兼容性收益远大于开销。
            envVars.put("BOX64_DYNAREC_X87DOUBLE", "1");
            boolean vmemShim = false;
            if (gameEngine == EngineType.SHIINARIO) {
                File shimDir = resolveGameDir();
                ToriiCompat.note("shimDir=" + shimDir);
                ToriiCompat.applyLargeAddressAware(shimDir);
                if (shimDir != null && ToriiCompat.ensureVirtualMemoryShim(this, rootFS, shimDir)) {
                    vmemShim = true;
                    android.util.Log.i("ToriiCompat", "vmem shim enabled for " + shimDir);
                }
            }
            else ToriiCompat.note("engine not shiina: " + gameEngine);
            String lcOverride = "";
            if (launchArgs != null) {
                envVars.putAll(launchArgs.getExtra("envVars"));
                // 语言环境/时区单独覆盖，不影响其它环境变量
                lcOverride = launchArgs.getOverride("lcAll", "");
                if (!lcOverride.isEmpty()) envVars.put("LC_ALL", lcOverride);
                String tz = launchArgs.getOverride("tz", "");
                if (!tz.isEmpty()) envVars.put("TZ", tz);
            }
            if (gameCompat != null && (gameCompat.disableBox64Dynarec
                || gameCompat.wineRootfsPeFix)) {
                // #112 汉化补丁（Themida 壳 cs2.exe）在 box64 dynarec 下启动即死循环，
                // 本次启动改用 box64 解释器（较慢）。放在 container/launchArgs 之后覆盖默认 BOX64_DYNAREC=1。
                envVars.put("BOX64_DYNAREC", "0");
                File launchExe = resolveLaunchExe();
                android.util.Log.i("ToriiCompat", "BOX64_DYNAREC=0 for "
                    + (launchExe != null ? launchExe.getName() : "?"));
            }

            // 日系 Galgame 默认按日文区域跑。
            //
            // 这些游戏的资源目录是 CP932 命名的（scenario/01共通 之类），运行时要把窄字符路径
            // 转成宽字符，用的是 GetACP()。容器跟随手机语言时 GetACP() 是 936(GBK)：
            // CP932 的「共通」(8B A4 92 CA) 会被当成 GBK 解成「嫟捠」，于是
            // C:\Galgame\X\scenario\01嫟捠\MP_01.txt 找不到 —— 松散剧本读不到就回退读 .pfs
            // 归档，表现就是「补丁明明打进去了，正文还是日文」，而 system/、font/ 因为全是
            // ASCII 名字照常生效（标题水印、字体都对，就更难看出来）。
            if (lcOverride.isEmpty()) {
                // 汉化补丁（简体 ProductName）按 GBK 查注册表/开文件，需要 zh_CN 才能让 GetACP()=936；
                // 其余仍按日文跑，保证 CP932 路径可读。
                String forcedLocale = readDebugLocale();
                lcOverride = forcedLocale != null ? forcedLocale : ToriiCompat.localeForGame(gameEngine, resolveLaunchExe());
                envVars.put("LC_ALL", lcOverride);
                envVars.put("LANG", lcOverride);
                android.util.Log.i("ToriiCompat", "locale="+lcOverride+" engine="+gameEngine);
            }
            // XInput9_1_0 空桩（见 setupWineSystemFiles 的说明）。注册表 DllOverrides 在部分 prefix
            // 里读不到（日志里一直是 "got hardcoded default" → builtin），这里再用 WINEDLLOVERRIDES
            // 兜一层：环境变量优先级最高。n,b = 原生优先、加载失败再回退 builtin，不会把游戏卡死。
            String xinputOverride = envVars.get("WINEDLLOVERRIDES");
            envVars.put("WINEDLLOVERRIDES", xinputOverride.isEmpty() ? "xinput9_1_0=n,b" : xinputOverride+";xinput9_1_0=n,b");
            // user.reg 里的 DllOverrides 在部分容器里读不到，Wine 会退回内置 d3d9 → wined3d/OpenGL，
            // BGI 等 D3D9 游戏容易在 wined3d 路径上黑屏死锁。选了 DXVK 时用环境变量强制原生 DXVK。
            if (dxwrapper.equals(DXWrappers.DXVK)) {
                String cur = envVars.get("WINEDLLOVERRIDES");
                if (cur == null) cur = "";
                for (String d3d : new String[]{"d3d8", "d3d9", "d3d10core", "d3d11", "dxgi"}) {
                    String entry = d3d + "=n,b";
                    if (!cur.contains(d3d + "=")) cur = cur.isEmpty() ? entry : cur + ";" + entry;
                }
                envVars.put("WINEDLLOVERRIDES", cur);
            }
            // 原生 version.dll 提供 GetFileVersionInfoByHandle；不少游戏自带 Version.dll 代理会调用它，
            // Wine 内置版没有这个导出（#22/#45/#46）。RuntimeDllInstaller 已把它放进 syswow64。
            String versionOv = envVars.get("WINEDLLOVERRIDES");
            if (versionOv == null || !versionOv.contains("version=")) {
                envVars.put("WINEDLLOVERRIDES", (versionOv == null || versionOv.isEmpty() ? "" : versionOv + ";") + "version=n,b");
            }
            if (vmemShim) {
                String ov = envVars.get("WINEDLLOVERRIDES");
                envVars.put("WINEDLLOVERRIDES", ov + ";dinput=n,b");
            }
            if (gameCompat != null) {
                for (String extra : gameCompat.dllOverrides) {
                    String cur = envVars.get("WINEDLLOVERRIDES");
                    if (cur == null) cur = "";
                    if (!cur.contains(extra)) {
                        envVars.put("WINEDLLOVERRIDES", cur.isEmpty() ? extra : cur + ";" + extra);
                    }
                }
            }

            // 实验开关：/sdcard/torii_nomovie 存在时禁掉 DirectShow；
            // WillPlus AdvHD #96/#97 开场 OP.DAT 播放崩溃、CATSYSTEM2 #111/#113 movie.int
            // 经 DirectShow/EVR/VMR9 播放黑屏/白屏卡死，由 ToriiGameCompat 自动设置 skipMovie。
            //
            // 有些 Galgame 在剧情里插 OP/过场动画，走 quartz → DirectShow → 视频渲染器；
            // 禁掉 quartz 之后 CoCreateInstance 失败，引擎通常回退到内部 WMF/纹理或按
            // 「没有动画」处理，不再卡在全黑/纯白。
            boolean nomovieFlag = new File(android.os.Environment.getExternalStorageDirectory(), "torii_nomovie").exists();
            boolean skipMovie = gameCompat != null && gameCompat.skipMovie;
            boolean disableDirectShow = nomovieFlag || skipMovie;
            if (disableDirectShow) {
                android.util.Log.i("ToriiCompat", "DirectShow disabled nomovie=" + nomovieFlag
                    + " skipMovie=" + skipMovie);
            }
            // 原生 quartz 整包模式：prefix 的 DllOverrides 在部分 32 位视图/容器里读不到，
            // 实测 WSL 原生 quartz + 这组 WINEDLLOVERRIDES 才能让启动视频正常、不再加载
            // winegstreamer（box64 缺 libgstreamer/libgtk 会死锁）。放在 nomovie 的 d 覆盖之前，
            // nomovie/skipMovie 开启时由下面的 quartz=d... 接管，不覆盖 d。
            boolean nativeQuartzEnv = "1".equals(new KeyValueSet(
                    wincomponents != null ? wincomponents : container.getWinComponents()).get("directshow"));
            if (nativeQuartzEnv && !disableDirectShow) {
                String cur = envVars.get("WINEDLLOVERRIDES");
                if (cur == null) cur = "";
                for (String dll : new String[]{"amstream", "qasf", "qcap", "qdvd", "qedit", "quartz"}) {
                    if (cur.contains(dll + "=")) continue;
                    String entry = dll + "=n,b";
                    cur = cur.isEmpty() ? entry : cur + ";" + entry;
                }
                envVars.put("WINEDLLOVERRIDES", cur);
            }
            if (disableDirectShow) {
                String cur = envVars.get("WINEDLLOVERRIDES");
                if (cur == null) cur = "";
                if (!cur.contains("quartz=d;amstream=d;mciqtz32=d")) {
                    envVars.put("WINEDLLOVERRIDES", (cur.isEmpty() ? "" : cur + ";")
                        + "quartz=d;amstream=d;mciqtz32=d");
                }
            }

            if (!envVars.has("WINEESYNC")) envVars.put("WINEESYNC", "1");

            // 把汉化补丁的 LocaleEmulator 换成空桩后，转区这件事交给 wine：
            // LC_ALL=ja_JP.UTF-8 会让 GetACP() 返回 932，游戏看到的代码页就是日文，
            // 和 LE 想达到的效果一样，但不用碰 ntdll 内部 / 不需要 LEProc 宿主。
            if (localeEmulatorPatched && readDebugLocale() == null) {
                envVars.put("LC_ALL", "ja_JP.UTF-8");
                envVars.put("LANG", "ja_JP.UTF-8");
                envVars.put("TZ", "Asia/Tokyo");
            }

            guestProgramLauncherComponent.setBox64Preset(launchArgs != null ? launchArgs.getExtra("box64Preset", container.getBox64Preset()) : container.getBox64Preset());
            String box64Version = launchArgs != null ? launchArgs.getExtra("box64Version", container.getBox64Version()) : container.getBox64Version();
            if (gameCompat != null && gameCompat.box64VersionOverride != null) {
                box64Version = gameCompat.box64VersionOverride;
                android.util.Log.i("ToriiCompat", "box64=" + box64Version + " for formal BGI 1.0 hook");
            }
            guestProgramLauncherComponent.setBox64Version(box64Version);
        }

        environment = new XEnvironment(this, rootFS);
        environment.addComponent(new SysVSharedMemoryComponent(xServer, UnixSocketConfig.create(rootPath, UnixSocketConfig.SYSVSHM_SERVER_PATH)));
        environment.addComponent(new XServerComponent(xServer, UnixSocketConfig.create(rootPath, UnixSocketConfig.XSERVER_PATH)));
        environment.addComponent(new NetworkInfoUpdateComponent());

        if (audioDriver.equals(AudioDrivers.ALSA)) {
            envVars.put("ANDROID_ALSA_SERVER", rootPath+UnixSocketConfig.ALSA_SERVER_PATH);
            envVars.put("ANDROID_ASERVER_USE_SHM", ALSAClient.USE_SHARED_MEMORY ? "true" : "false");

            ALSAClient.Options options = ALSAClient.Options.fromKeyValueSet(audioDriverConfig);
            environment.addComponent(new ALSAServerComponent(UnixSocketConfig.create(rootPath, UnixSocketConfig.ALSA_SERVER_PATH), options));
        }
        else if (audioDriver.equals(AudioDrivers.PULSEAUDIO)) {
            PulseAudioComponent pulseAudioComponent = new PulseAudioComponent(UnixSocketConfig.create(rootPath, UnixSocketConfig.PULSE_SERVER_PATH));
            envVars.put("PULSE_SERVER", rootPath+UnixSocketConfig.PULSE_SERVER_PATH);

            if (!audioDriverConfig.isEmpty()) {
                envVars.put("PULSE_LATENCY_MSEC", audioDriverConfig.getInt("latencyMillis", AudioDriverConfigDialog.DEFAULT_LATENCY_MILLIS));
                pulseAudioComponent.setVolume(audioDriverConfig.getFloat("volume", AudioDriverConfigDialog.DEFAULT_VOLUME));
                pulseAudioComponent.setPerformanceMode(audioDriverConfig.getInt("performanceMode", AudioDriverConfigDialog.DEFAULT_PERFORMANCE_MODE));
            }
            else envVars.put("PULSE_LATENCY_MSEC", AudioDriverConfigDialog.DEFAULT_LATENCY_MILLIS);
            environment.addComponent(pulseAudioComponent);
        }

        if (graphicsDriver[0].equals(GraphicsDrivers.VORTEK)) {
            VortekRendererComponent.Options options = VortekRendererComponent.Options.fromKeyValueSet(this, graphicsDriverConfig[0]);
            VortekRendererComponent vortekRendererComponent = new VortekRendererComponent(xServer, UnixSocketConfig.create(rootPath, UnixSocketConfig.VORTEK_SERVER_PATH), options);
            environment.addComponent(vortekRendererComponent);
        }
        if (graphicsDriver[1].equals(GraphicsDrivers.VIRGL)) {
            environment.addComponent(new VirGLRendererComponent(xServer, UnixSocketConfig.create(rootPath, UnixSocketConfig.VIRGL_SERVER_PATH)));
        }

        guestProgramLauncherComponent.setEnvVars(envVars);
        guestProgramLauncherComponent.setTerminationCallback((status) -> {
            try {
                long start = sessionStartElapsedRealtime;
                if (start > 0 && status != 0 && !exiting
                    && SystemClock.elapsedRealtime() - start < EARLY_TERMINATION_MS) {
                    ToriiCompatFallback.recordFailure(this, resolveLaunchExe(),
                        "guest status=" + status);
                }
            }
            catch (Throwable t) {
                android.util.Log.w("ToriiFallback", "termination record failed: " + t);
            }
            exit();
        });
        environment.addComponent(guestProgramLauncherComponent);

        if (isGenerateWineprefix()) {
            wineInfo = WineInfo.MAIN_WINE_INFO;
            WineInstaller.generateWineprefix(wineInfo, environment);
        }
        if (overrideEnvVars != null) {
            envVars.putAll(overrideEnvVars);
            overrideEnvVars = null;
        }
        sessionStartElapsedRealtime = SystemClock.elapsedRealtime();
        environment.startEnvironmentComponents();

        winHandler.start();

        // 原生 quartz 必须自己注册 CLSID。
        // winlator 的组件安装只做「解压 dll + 写 DllOverrides」，从不跑 regsvr32；
        // 而 wine 自带那套 CLSID（FilterGraph / VMR / MPEG 解码）都是给 builtin quartz 注册的。
        // 换成原生 quartz 后 DllGetClassObject 拿不到类 → CoCreateInstance 返回 NULL →
        // 游戏在 0x515112 读空指针崩掉（0.5.27 之前一直误判成 VMR/解码问题）。
        // 游戏是 32 位进程，注册的必须是 syswow64 视图，所以调 32 位 regsvr32。
        if ("1".equals(new KeyValueSet(wincomponents != null ? wincomponents : container.getWinComponents()).get("directshow"))) {
            for (int delay : new int[]{6000, 25000}) {
                AppUtils.runDelayed(() -> {
                    try {
                        winHandler.exec("C:\\windows\\syswow64\\regsvr32.exe",
                                "/s C:\\windows\\syswow64\\quartz.dll");
                        android.util.Log.i("ToriiDS", "regsvr32 native quartz sent");
                    }
                    catch (Throwable t) {
                        android.util.Log.w("ToriiDS", "regsvr32 native quartz failed: "+t);
                    }
                }, delay);
            }
        }

        envVars.clear();
        graphicsDriver = null;
        dxwrapperConfig = null;
        graphicsDriverConfig = null;
        audioDriver = null;
        audioDriverConfig = null;
        wincomponents = null;
    }

    /**
     * 触控方式。默认「直接触控」：手指落在哪，容器里的指针就在哪（绝对坐标）。
     * 关掉就回到触控板语义（相对位移 + 灵敏度），由输入配置档决定。
     */
    private void applyTouchMode() {
        if (touchpadView == null || preferences == null) return;
        if (preferences.getBoolean("absolute_touch", true)) {
            touchpadView.setTouchpadMode(TouchpadView.TOUCHPAD_MODE_V4);
            touchpadView.setMoveCursorToTouchpoint(true);
        }
    }

    /** 手指离开屏幕后，按住状态最多再保留这么久；超时就是「漏了 release」，强制松开。 */
    private static final long POINTER_GUARD_IDLE_MS = 15000;

    private void guardPointerState() {
        final XServer server = xServer;
        if (server == null || !server.hasPressedPointerButtons()) return;

        final TouchpadView view = touchpadView;
        if (view != null && view.isTouchDown()) return;

        if (server.millisSinceLastInput() < POINTER_GUARD_IDLE_MS) return;

        // 走到这里说明真的漏了一次 release。平时不会触发，日志只留这一行（不写文件）。
        android.util.Log.w("ToriiInput", "指针按键状态不自洽，强制松开");
        server.forceReleasePointerButtons();
    }

    private void setupUI() {
        FrameLayout rootView = findViewById(R.id.FLXServerDisplay);
        xServerView = new XServerView(this, xServer);
        containerWatchdog = new ContainerWatchdog(() -> sessionVisible);
        containerWatchdog.start();
        final GLRenderer renderer = xServerView.getRenderer();
        renderer.setCursorVisible(false);
        renderer.setCursorColor(preferences.getInt("cursor_color", 0xffffff));
        renderer.setCursorScale(preferences.getFloat("cursor_scale", 1.0f));
        renderer.setForceWindowsFullscreen(launchArgs != null && launchArgs.getExtra("forceFullscreen", "0").equals("1"));
        renderer.setAutoBorderless(gameEngine == EngineType.SHIINARIO);
        final boolean startFullscreen = launchArgs != null && launchArgs.getExtra("toggleFullscreen", "0").equals("1");

        xServer.setRenderer(renderer);
        rootView.addView(xServerView);

        globalCursorSpeed = preferences.getFloat("cursor_speed", 1.0f);
        capturePointerOnExternalMouse = preferences.getBoolean("capture_pointer_on_external_mouse", false);
        touchpadView = new TouchpadView(this, xServer, capturePointerOnExternalMouse);
        touchpadView.setSensitivity(globalCursorSpeed);
        applyTouchMode();
        if (galgameSideBar != null) galgameSideBar.invalidate();
        touchpadView.setFourFingersTapCallback(() -> {
            if (!drawerLayout.isDrawerOpen(GravityCompat.START)) drawerLayout.openDrawer(GravityCompat.START);
        });
        rootView.addView(touchpadView);

        // 两侧黑边上的 Galgame 快捷键条（只占黑边，不挡画面；黑边太窄或全屏时自动隐藏）
        galgameSideBar = new GalgameSideBar(this, xServer);
        galgameSideBar.setOnExitRequested(this::confirmExitContainer);
        galgameSideBar.setOnFullscreenRequested(this::toggleGuestFullscreen);
        rootView.addView(galgameSideBar);

        // 输入状态自愈：手指不在屏上、也没有任何输入，却还挂着「鼠标键按下」，
        // 只可能是某次触控序列的 release 被系统吞掉了。不清理的话 guest 会一直以为
        // 左键按着 —— 画面还在动、键盘还能推进剧情，但点哪都没反应。
        if (containerWatchdog != null) containerWatchdog.setInputHealthGuard(this::guardPointerState);

        if (startFullscreen) {
            renderer.toggleFullscreen();
            touchpadView.toggleFullscreen();
        }

        if (container != null && container.getHUDMode() != FrameRating.Mode.DISABLED.ordinal()) {
            frameRating = new FrameRating(this);
            frameRating.setMode(FrameRating.Mode.values()[container.getHUDMode()]);
            frameRating.setVisibility(View.GONE);
            rootView.addView(frameRating);
        }

        if (MainActivity.DEBUG_MODE) rootView.addView(AppUtils.createDebugMsgTextView(this));
        AppUtils.observeSoftKeyboardVisibility(drawerLayout, renderer::setScreenOffsetYRelativeToCursor);
    }

    private void extractGraphicsDriverFiles() {
        envVars.put("vblank_mode", "0");

        String cacheId = "";
        if (graphicsDriver[0].equals(GraphicsDrivers.TURNIP)) {
            cacheId += graphicsDriver[0]+"-"+graphicsDriverConfig[0].get("version", DefaultVersion.TURNIP);
        }
        else cacheId += graphicsDriver[0]+"-"+DefaultVersion.valueOf(graphicsDriver[0]);
        cacheId += "-"+graphicsDriver[1]+"-"+DefaultVersion.valueOf(graphicsDriver[1]);

        String currentGraphicsDriver = preferences.getString("current_graphics_driver", "");
        boolean changed = !cacheId.equals(currentGraphicsDriver);
        File rootDir = rootFS.getRootDir();
        File libDir = rootFS.getLibDir();

        if (changed) {
            FileUtils.delete(new File(libDir, "libvulkan_freedreno.so"));
            FileUtils.delete(new File(libDir, "libvulkan_vortek.so"));
            FileUtils.delete(new File(libDir, "libGL.so.1.7.0"));

            File vulkanICDDir = new File(rootDir, "/usr/share/vulkan/icd.d");
            FileUtils.delete(vulkanICDDir);
            vulkanICDDir.mkdirs();

            preferences.edit().putString("current_graphics_driver", cacheId).apply();
        }

        if (graphicsDriver[0].equals(GraphicsDrivers.TURNIP)) {
            TurnipConfigDialog.setEnvVars(this, graphicsDriverConfig[0], envVars);

            if (changed) {
                String version = graphicsDriverConfig[0].get("version", DefaultVersion.TURNIP);
                GeneralComponents.extractFile(GeneralComponents.Type.TURNIP, this, version, DefaultVersion.TURNIP);
            }
        }
        else if (graphicsDriver[0].equals(GraphicsDrivers.VORTEK) && (changed || MainActivity.DEBUG_MODE)) {
            TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "graphics_driver/vortek-" + DefaultVersion.VORTEK + ".tzst", rootDir);
        }

        switch (graphicsDriver[1]) {
            case GraphicsDrivers.ZINK:
                envVars.put("GALLIUM_DRIVER", "zink");
                envVars.put("ZINK_CONTEXT_THREADED", "1");
                if (graphicsDriver[0].equals(GraphicsDrivers.VORTEK)) envVars.put("MESA_GL_VERSION_OVERRIDE", "3.3");

                if (changed) TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "graphics_driver/zink-"+DefaultVersion.ZINK+".tzst", rootDir);
                break;
            case GraphicsDrivers.VIRGL:
                envVars.put("GALLIUM_DRIVER", "virpipe");
                envVars.put("VIRGL_NO_READBACK", "true");
                envVars.put("VIRGL_SERVER_PATH", rootDir+UnixSocketConfig.VIRGL_SERVER_PATH);
                VirGLConfigDialog.setEnvVars(graphicsDriverConfig[1], envVars);

                if (changed) TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "graphics_driver/virgl-"+DefaultVersion.VIRGL+".tzst", rootDir);
                break;
            case GraphicsDrivers.GLADIO:
                envVars.put("GLADIO_NO_ERROR", "1");

                if (changed || MainActivity.DEBUG_MODE) TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "graphics_driver/gladio-"+DefaultVersion.GLADIO+".tzst", rootDir);
                break;
        }
    }

    private void showTouchpadHelpDialog() {
        ContentDialog dialog = new ContentDialog(this, R.layout.touchpad_help_dialog);
        dialog.setTitle(R.string.touchpad_help);
        dialog.setIcon(R.drawable.icon_help);
        dialog.findViewById(R.id.BTCancel).setVisibility(View.GONE);
        dialog.show();
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        return !touchpadView.onExternalMouseEvent(event) && super.dispatchGenericMotionEvent(event);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        return xServer.keyboard.onKeyEvent(event) || super.dispatchKeyEvent(event);
    }

    private boolean extractDXWrapperFiles() {
        String cacheId = "";
        if (dxwrapper.equals(DXWrappers.DXVK)) {
            DXVKConfigDialog.setEnvVars(this, dxwrapperConfig[0], envVars);
            cacheId += dxwrapper+"-"+dxwrapperConfig[0].get("version", DefaultVersion.DXVK(graphicsDriver[0]));
        }
        else if (dxwrapper.equals(DXWrappers.WINED3D)) {
            WineD3DConfigDialog.setEnvVars(dxwrapperConfig[0], envVars);
            cacheId += dxwrapper+"-"+dxwrapperConfig[0].get("version", DefaultVersion.WINED3D);
        }

        String ddrawWrapper = dxwrapperConfig[0].get("ddrawWrapper", DXWrappers.WINED3D);
        cacheId += "-"+DXWrappers.VKD3D+"-"+dxwrapperConfig[1].get("version", DefaultVersion.VKD3D)+"-"+ddrawWrapper;
        File rootDir = rootFS.getRootDir();
        File windowsDir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows");
        File dxvkD3D9 = new File(windowsDir, "syswow64/d3d9.dll");
        // DXVK 的 d3d9.dll 约 3.5MB，Wine 内置版 < 2MB。容器 extra 记录过 cacheId 但文件实际丢失/被还原成
        // 内置 DLL 时也必须重装 DXVK，否则 D3D9 游戏会走 WineD3D/OpenGL 的路径。
        boolean dxvkFilesOk = !dxwrapper.equals(DXWrappers.DXVK)
            || (dxvkD3D9.isFile() && dxvkD3D9.length() > 2000000L);
        boolean changed = !cacheId.equals(container.getExtra("dxwrapper")) || !dxvkFilesOk;
        android.util.Log.i("ToriiDX", "dxwrapper="+dxwrapper+" cached="+container.getExtra("dxwrapper")
            +" changed="+changed+" d3d9Len="+dxvkD3D9.length());
        VKD3DConfigDialog.setEnvVars(dxwrapperConfig[1], envVars);

        if (ddrawWrapper.equals(DXWrappers.CNC_DDRAW)) envVars.put("CNC_DDRAW_CONFIG_FILE", "C:\\ProgramData\\cnc-ddraw\\ddraw.ini");

        if (!changed) return false;
        container.putExtra("dxwrapper", cacheId);


        if (dxwrapper.equals(DXWrappers.WINED3D)) {
            String version = dxwrapperConfig[0].get("version", DefaultVersion.WINED3D);
            if (version.equals(WineInfo.MAIN_WINE_VERSION)) {
                final String[] dlls = {"d3d8.dll", "d3d9.dll", "d3d10.dll", "d3d10_1.dll", "d3d10core.dll", "d3d11.dll", "d3d12.dll", "d3d12core.dll", "dxgi.dll", "ddraw.dll", "wined3d.dll"};
                restoreBuiltinDllFiles(dlls);
            }
            else GeneralComponents.extractFile(GeneralComponents.Type.WINED3D, this, version, DefaultVersion.WINED3D);
        }
        else if (dxwrapper.equals(DXWrappers.DXVK)) {
            final boolean[] hasD3D8DllFile = {false};
            final boolean[] hasD3D10DllFile = {false};

            GeneralComponents.extractFile(GeneralComponents.Type.DXVK, this, dxwrapperConfig[0].get("version"), DefaultVersion.DXVK(graphicsDriver[0]), (destination, size) -> {
                String name = destination.getName();
                if (name.equals("d3d10.dll")) {
                    hasD3D10DllFile[0] = true;
                }
                else if (name.equals("d3d8.dll")) {
                    hasD3D8DllFile[0] = true;
                }
                return destination;
            });

            if (!hasD3D8DllFile[0]) {
                TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "dxwrapper/d8vk-"+DefaultVersion.D8VK+".tzst", windowsDir);
            }
            if (!hasD3D10DllFile[0]) restoreBuiltinDllFiles("d3d10.dll", "d3d10_1.dll");
        }

        GeneralComponents.extractFile(GeneralComponents.Type.VKD3D, this, dxwrapperConfig[1].get("version"), DefaultVersion.VKD3D);

        File containerSysWoW64Dir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows/syswow64");
        FileUtils.delete(new File(containerSysWoW64Dir, "ddraw_.dll"));

        switch (ddrawWrapper) {
            case DXWrappers.CNC_DDRAW:
                final String assetDir = "dxwrapper/cnc-ddraw-"+DefaultVersion.CNC_DDRAW;
                File configFile = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/ProgramData/cnc-ddraw/ddraw.ini");
                if (!configFile.isFile()) FileUtils.copy(this, assetDir+"/ddraw.ini", configFile);
                File shadersDir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/ProgramData/cnc-ddraw/Shaders");
                FileUtils.delete(shadersDir);
                FileUtils.copy(this, assetDir+"/Shaders", shadersDir);
                TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, assetDir+"/ddraw.tzst", windowsDir);
                break;
            case DXWrappers.D7VK:
                restoreBuiltinDllFiles("ddraw.dll");
                (new File(containerSysWoW64Dir, "ddraw.dll")).renameTo(new File(containerSysWoW64Dir, "ddraw_.dll"));
                TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "dxwrapper/d7vk-"+DefaultVersion.D7VK+".tzst", windowsDir);
                break;
            default:
                restoreBuiltinDllFiles("ddraw.dll");
                break;
        }
        return true;
    }

    /**
     * 按 wincomponents 变化解压/恢复组件文件。
     *
     * @param forceNativeDirectShow true 时即使 directshow 新旧值相同，也强制把 directshow=1
     *                              的原生 quartz 重新解压一遍（补装旧容器）
     * @return directshow 对应的解压是否成功；未涉及 directshow 时返回 true
     */
    private boolean extractWinComponentFiles(boolean forceNativeDirectShow) {
        File rootDir = rootFS.getRootDir();
        File windowsDir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows");
        File systemRegFile = new File(rootDir, RootFS.WINEPREFIX+"/system.reg");
        boolean directShowOk = true;

        try {
            JSONObject wincomponentsJSONObject = new JSONObject(FileUtils.readString(this, "wincomponents/wincomponents.json"));
            Iterator<String[]> oldWinComponentsIter = new KeyValueSet(container.getExtra("wincomponents", Container.FALLBACK_WINCOMPONENTS)).iterator();
            ArrayList<String> builtinDlls = new ArrayList<>();

            for (String[] wincomponent : new KeyValueSet(wincomponents)) {
                String oldValue = oldWinComponentsIter.next()[1];
                String identifier = wincomponent[0];
                boolean changed = !wincomponent[1].equals(oldValue);
                boolean forceDirectShow = forceNativeDirectShow
                        && "directshow".equals(identifier) && wincomponent[1].equals("1");
                if (!changed && !forceDirectShow) continue;
                boolean useNative = wincomponent[1].equals("1");

                if (useNative) {
                    boolean extracted = TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "wincomponents/"+identifier+".tzst", windowsDir);
                    if ("directshow".equals(identifier)) directShowOk = extracted;
                }
                else {
                    JSONObject wincomponentJSONObject = wincomponentsJSONObject.getJSONObject(identifier);
                    if (wincomponentJSONObject.getBoolean("restoreBuiltinDlls")) {
                        JSONArray dlnames = wincomponentJSONObject.getJSONArray("dlnames");
                        for (int i = 0; i < dlnames.length(); i++) {
                            String dlname = dlnames.getString(i);
                            builtinDlls.add(!dlname.endsWith(".exe") ? dlname+".dll" : dlname);
                        }
                    }
                    else {
                        TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "wincomponents/"+identifier+".tzst", windowsDir, (destination, size) -> {
                            String name = destination.getName();
                            if (name.endsWith(".dll") || name.endsWith(".manifest") || name.endsWith("_deadbeef")) FileUtils.delete(destination);
                            return null;
                        });
                    }
                }

                WineUtils.setWinComponentRegistryKeys(systemRegFile, identifier, useNative);
            }

            if (!builtinDlls.isEmpty()) restoreBuiltinDllFiles(builtinDlls.toArray(new String[0]));
            WineUtils.overrideWinComponentDlls(this, container, wincomponents,
                    forceNativeDirectShow ? "directshow" : null);
        }
        catch (JSONException e) {
            directShowOk = false;
        }
        return directShowOk;
    }

    private void restoreBuiltinDllFiles(final String... dlls) {
        File rootDir = rootFS.getRootDir();
        File wineDir = new File(rootDir, rootFS.getWinePath());
        File wineSystem32Dir = new File(wineDir, "/lib/wine/x86_64-windows");
        File wineSysWoW64Dir = new File(wineDir, "/lib/wine/i386-windows");
        File containerSystem32Dir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows/system32");
        File containerSysWoW64Dir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows/syswow64");

        for (String dll : dlls) {
            FileUtils.copy(new File(wineSysWoW64Dir, dll), new File(containerSysWoW64Dir, dll));
            FileUtils.copy(new File(wineSystem32Dir, dll), new File(containerSystem32Dir, dll));
        }
    }

    private boolean isGenerateWineprefix() {
        return getIntent().getBooleanExtra("generate_wineprefix", false);
    }

    private boolean hasExecutable() {
        return launchArgs != null ? launchArgs.hasExecutable() : shortcut != null || getIntent().hasExtra("exec_path");
    }

    private JSONObject parseLaunchOverrides() {
        String json = getIntent().getStringExtra(LaunchArgs.EXTRA_LAUNCH_OVERRIDES);
        if (json == null || json.isEmpty()) return null;
        try {
            return new JSONObject(json);
        }
        catch (JSONException e) {
            return null;
        }
    }

    /** 调试用的 locale 强制开关：/sdcard/torii_locale.txt 首行（如 ja_JP.UTF-8 / zh_CN.UTF-8）。 */
    private String readDebugLocale() {
        File file = new File(android.os.Environment.getExternalStorageDirectory(), "torii_locale.txt");
        return file.isFile() ? readFirstLine(file) : null;
    }

    /** 本次启动实际使用的 locale（显式覆盖 > 调试开关 > 引擎/补丁检测；LocaleEmulator 空桩强制日文）。 */
    private String resolveLaunchLocale() {
        String lc = launchArgs != null ? launchArgs.getOverride("lcAll", "") : "";
        if (lc == null) lc = "";
        boolean debugOverride = false;
        if (lc.isEmpty()) {
            String debugLocale = readDebugLocale();
            if (debugLocale != null) {
                lc = debugLocale;
                debugOverride = true;
            }
        }
        if (lc.isEmpty() || (localeEmulatorPatched && !debugOverride)) {
            lc = ToriiCompat.localeForGame(gameEngine, resolveLaunchExe());
        }
        if (localeEmulatorPatched && !debugOverride) lc = "ja_JP.UTF-8";
        return lc == null ? "" : lc;
    }

    private String getWineStartCommand() {
        String cmdArgs = "";
        String execPath = null;
        String execArgs = launchArgs != null ? launchArgs.getExtra("execArgs") : "";
        execArgs = !execArgs.isEmpty() ? " "+execArgs : "";

        if (shortcut != null) {
            if (shortcut.isLinkPath()) {
                cmdArgs = "\""+shortcut.path+"\""+execArgs;
            }
            else execPath = shortcut.path;
        }
        else {
            Intent intent = getIntent();
            if (intent.hasExtra("exec_path")) {
                String unixPath = intent.getStringExtra("exec_path");
                execPath = WineUtils.unixToDOSPath(unixPath, container);

                if ((new File(unixPath)).isDirectory()) {
                    // 目录启动：wfm.exe 取首个参数作为起始目录（参数原样传递，仅处理结尾反斜杠）
                    String dosDir = execPath.endsWith("\\") ? execPath+"\\" : execPath;
                    cmdArgs = "/dir C:\\windows \"wfm.exe\" \""+dosDir+"\"";
                    execPath = null;
                }
                else if (execPath.endsWith(".lnk")) {
                    cmdArgs = "\""+execPath+"\""+execArgs;
                    execPath = null;
                }
            }
        }

        if (execPath != null) {
            if (gameCompat != null && gameCompat.preferredExeFile != null
                && gameCompat.preferredExeFile.isFile() && container != null) {
                String preferredDos = WineUtils.unixToDOSPath(gameCompat.preferredExeFile.getAbsolutePath(), container);
                if (preferredDos != null && !preferredDos.isEmpty()) execPath = preferredDos;
            }
            if (gameCompat != null && gameCompat.hasWrapper()) {
                String wrapperDos = WineUtils.unixToDOSPath(gameCompat.wrapperFile.getAbsolutePath(), container);
                if (wrapperDos != null && !wrapperDos.isEmpty()) {
                    execPath = wrapperDos;
                    execArgs = " " + gameCompat.wrapperArgs + execArgs;
                }
            }
            String execDir = FileUtils.getDirname(execPath);
            String filename = FileUtils.getName(execPath);
            int dotIndex, spaceIndex;
            if ((dotIndex = filename.lastIndexOf(".")) != -1 && (spaceIndex = filename.indexOf(" ", dotIndex)) != -1) {
                execArgs = filename.substring(spaceIndex+1)+execArgs;
                filename = filename.substring(0, spaceIndex);
            }
            // 路径/exe 名超出当前 locale 代码页时，用 ASCII 符号链接兜底，避免 WinHandler 把
            // 简体字等转成 '?' 导致 ShellExecute 找不到 exe。
            if (container != null) {
                // #120 的 BoxedApp 包装 exe 在 ACP=936 下仍会把非 ASCII 目录名按错误代码页
                // 转成宽字符（C:\Galgame\近月 -> ﾝ・ﾂ），导致打开 Boxfile/缺文件；强制走
                // ASCII 目录别名，配合 ToriiGameDataCompat 的 game22.exe 别名启动。
                boolean forceAsciiDir = localeEmulatorPatched
                    || ToriiGameDataCompat.isNearMoonWrapper(resolveLaunchExe());
                String[] alias = ToriiLaunchAlias.prepare(container, execPath, resolveLaunchLocale(),
                    forceAsciiDir);
                if (alias != null) {
                    execDir = alias[0];
                    filename = alias[1];
                }
            }
            cmdArgs = "/dir "+StringUtils.escapeDOSPath(execDir)+" \""+filename+"\""+execArgs;
        }

        if (cmdArgs.isEmpty()) cmdArgs = "/dir C:\\windows \"wfm.exe\"";

        if (overrideEnvVars != null && overrideEnvVars.has("EXTRA_EXEC_ARGS")) {
            cmdArgs += " "+overrideEnvVars.get("EXTRA_EXEC_ARGS");
            overrideEnvVars.remove("EXTRA_EXEC_ARGS");
        }
        return "C:\\windows\\winhandler.exe "+cmdArgs;
    }

    public XServer getXServer() {
        return xServer;
    }

    public WinHandler getWinHandler() {
        return winHandler;
    }

    public XServerView getXServerView() {
        return xServerView;
    }

    public Container getContainer() {
        return container;
    }

    public EnvVars getOverrideEnvVars() {
        if (overrideEnvVars == null) overrideEnvVars = new EnvVars();
        return overrideEnvVars;
    }

    public void setDXWrapper(String dxwrapper) {
        this.dxwrapper = dxwrapper;
    }

    public ScreenInfo getScreenInfo() {
        return screenInfo;
    }

    public void setScreenInfo(ScreenInfo screenInfo) {
        this.screenInfo = screenInfo;
    }

    private ScreenInfo resolveScreenInfo(String value) {
        if (!ScreenSize.normalize(this, value).equals(ScreenSize.NATIVE)) return new ScreenInfo(value);

        int width = AppUtils.getScreenWidth();
        int height = AppUtils.getScreenHeight();
        return new ScreenInfo(width - (width % 2), height - (height % 2));
    }

    public void setWinComponents(String wincomponents) {
        this.wincomponents = wincomponents;
    }

    public DebugDialog getDebugDialog() {
        return debugDialog;
    }

    public String getScreenEffectProfile() {
        return screenEffectProfile;
    }

    public void setScreenEffectProfile(String screenEffectProfile) {
        this.screenEffectProfile = screenEffectProfile;
    }

    private void changeWineAudioDriver() {
        if (!audioDriver.equals(container.getExtra("audioDriver"))) {
            File rootDir = rootFS.getRootDir();
            File userRegFile = new File(rootDir, RootFS.WINEPREFIX+"/user.reg");
            try (WineRegistryEditor registryEditor = new WineRegistryEditor(userRegFile)) {
                if (audioDriver.equals(AudioDrivers.ALSA)) {
                    registryEditor.setStringValue("Software\\Wine\\Drivers", "Audio", "alsa");
                }
                else if (audioDriver.equals(AudioDrivers.PULSEAUDIO)) {
                    registryEditor.setStringValue("Software\\Wine\\Drivers", "Audio", "pulse");
                }
            }
            container.putExtra("audioDriver", audioDriver);
            container.saveData();
        }
    }

    /**
     * wined3d 的后端选择。过场动画走的是 DirectDraw（quartz 的 VMR），
     * 而 VMR 会给解码器申请一块 FOURCC YV12 的 DDraw 离屏表面再 Lock 写帧。
     *
     * <p>真机日志实测三种后端：
     * <ul>
     *   <li><b>默认（gl）</b>：VMR 建窗口表面时报
     *       <code>Failed to find a suitable pixel format.</code> → 永久黑屏。</li>
     *   <li><b>no3d（纯软件）</b>：能建表面，但 <code>Lock</code> 返回的 YV12 表面
     *       在 memcpy 时越过缓冲区尾部（<code>read access 0x0EF00000</code> 落在
     *       msvcrt 的 memcpy 里）→ 解码线程崩。</li>
     *   <li><b>vulkan</b>：wined3d 自带 adapter_vk，YV12 当普通纹理处理，
     *       窗口表面走 Vulkan WSI（turnip），两条路都不碰 GL pixel format 表。</li>
     * </ul>
     *
     * <p>所以默认用 vulkan。后路：
     * <code>/sdcard/torii_ddraw_no3d</code> → no3d，<code>/sdcard/torii_ddraw_gl</code> → gl。
     */
    private void forceWined3dSoftwareRenderer() {
        File sd = android.os.Environment.getExternalStorageDirectory();
        // 默认 vulkan：真机验证过「过场动画不再闪退、剧情能继续推进」。
        // no3d 也能跑但会报 “Video memory surfaces not supported without 3D support”，
        // 只作为诊断后路：/sdcard/torii_ddraw_no3d；gl 同理由 torii_ddraw_gl 开启。
        String wanted = "vulkan";
        if (new File(sd, "torii_ddraw_no3d").exists()) wanted = "no3d";
        else if (new File(sd, "torii_ddraw_gl").exists()) wanted = "gl";

        File userRegFile = new File(rootFS.getRootDir(), RootFS.WINEPREFIX+"/user.reg");
        try (WineRegistryEditor registryEditor = new WineRegistryEditor(userRegFile)) {
            // 32 位进程的 HKCU\Software 会走 WOW64 重定向；只写 64 位视图时
            // syswow64 的 wined3d 读不到 renderer，退回 GL 并卡在 GL 上下文创建。
            String[] keys = {"Software\\Wine\\Direct3D", "Software\\Wow6432Node\\Wine\\Direct3D"};
            for (String key : keys) {
                String current = registryEditor.getStringValue(key, "renderer", "");
                if (wanted.equals(current)) continue;
                registryEditor.setStringValue(key, "renderer", wanted);
                android.util.Log.i("ToriiDS", "wined3d renderer " + key + " " + current + " -> " + wanted);
            }
        }
    }

    /** 原生 quartz.dll（Win7）在 syswow64 / system32 里的字节数。 */
    private static final long NATIVE_QUARTZ_SIZE = 1328128L;
    private static final long NATIVE_QUARTZ_SIZE_64 = 1572352L;

    /**
     * 只把 MPEG-1 的三个 DirectShow 类换成原生实现，图和渲染器仍是 wine 的。
     *
     * <p>Wine 的 DirectShow 里没有任何 MPEG-1 视频解码器，filter graph 到 VMR 时
     * 输入引脚是空的，引擎一问尺寸就在 quartz 里崩。做法：把 wincomponents 里那份
     * 原生 quartz.dll 复制成 <code>syswow64\quartz_dshow.dll</code>（换名字，
     * 不影响 quartz.dll 本身），然后把 CLSID 只改这三项指向它。
     *
     * <p>后路：/sdcard/torii_no_native_decoder 存在时什么都不做。
     */
    private boolean installNativeMpegDecoder() {
        File sd = android.os.Environment.getExternalStorageDirectory();
        if (new File(sd, "torii_no_native_decoder").exists()) return false;

        File rootDir = rootFS.getRootDir();
        File windowsDir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows");
        File target = new File(windowsDir, "syswow64/quartz_dshow.dll");

        final String[] prefixes = {
                "Software\\Classes\\CLSID\\",
                "Software\\Classes\\Wow6432Node\\CLSID\\"
        };
        final String[] clsids = {
                "{336475D0-942A-11CE-A870-00AA002FEAB5}",  // MPEG-I Stream Splitter
                "{FEB50740-7BEF-11CE-9BD9-0000E202599C}",  // MPEG Video Decoder
                "{4A2286E0-7BEF-11CE-9BD9-0000E202599C}"   // MPEG Audio Decoder
        };
        final String builtinDll = "C:\\windows\\system32\\quartz.dll";

        // 默认走 wine 自带那条链。真机回溯栈已经证实：
        //   0 msvcrt!memcpy
        //   1 quartz!+0x29316      ← 逐行 memcpy 的拷贝循环
        //   2 quartz!+0x3f134
        //   3 quartz!+0x4907
        //   4 quartz!+0x1986f
        //   5 winegstreamer!+0x388c3
        // 也就是 **winegstreamer 本来就在解 MPEG-1**，把原生 MS 解码器塞进 wine 的 VMR
        // 反而让两边的缓冲区/pitch 约定对不上，拷贝循环越界读（page fault）。
        // 所以默认不注入；要试原生解码器就建 /sdcard/torii_native_decoder。
        boolean wantNative = new File(sd, "torii_native_decoder").exists();

        File systemRegFile = new File(rootDir, RootFS.WINEPREFIX+"/system.reg");
        if (!systemRegFile.isFile()) return false;

        boolean changed = false;
        try (WineRegistryEditor registryEditor = new WineRegistryEditor(systemRegFile)) {
            for (String prefix : prefixes) {
                for (String clsid : clsids) {
                    String key = prefix+clsid+"\\InprocServer32";
                    String current = registryEditor.getStringValue(key, "@", "");
                    String want = wantNative
                            ? "C:\\windows\\syswow64\\quartz_dshow.dll"
                            : builtinDll;
                    if (current.equalsIgnoreCase(want)) continue;
                    registryEditor.setStringValue(key, "@", want);
                    registryEditor.setStringValue(key, "ThreadingModel", "Both");
                    changed = true;
                }
            }
        }
        catch (Throwable t) {
            android.util.Log.w("ToriiDS", "adjust mpeg decoder CLSIDs failed: "+t);
            return false;
        }

        if (wantNative && (!target.isFile() || target.length() != NATIVE_QUARTZ_SIZE)) {
            File tempDir = new File(rootFS.getTmpDir(), "dshow_extract");
            FileUtils.delete(tempDir);
            tempDir.mkdirs();
            TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "wincomponents/directshow.tzst", tempDir);
            File src = new File(tempDir, "syswow64/quartz.dll");
            if (src.isFile()) {
                File parent = target.getParentFile();
                if (parent != null && !parent.isDirectory()) parent.mkdirs();
                target.setWritable(true);
                target.delete();
                FileUtils.copy(src, target);
            }
            FileUtils.delete(tempDir);
        }

        // 同样的默认值格式问题：WineRegistryEditor 写成 "\"@\"=..."，wine 只认裸 @=...
        // 不修正的话这几个 CLSID 等于没注册（之前一直因此回落到 winegstreamer，然后 Unhandled caps 崩）。
        for (String clsid : clsids) {
            fixDefaultValueMarkers(systemRegFile, clsid);
        }

        if (changed) android.util.Log.i("ToriiDS", "mpeg decoder CLSIDs -> "
                + (wantNative ? "native quartz_dshow.dll" : "builtin wine quartz"));
        return changed;
    }

    /**
     * 原生 quartz 模式下，补注册 VMR 内部私有类。
     *
     * <p>真机 `+ole` 日志（0.5.35）：
     * <pre>
     * warn:ole:apartment_get_inproc_class_object class {7d8aa343-6e63-4663-be90-6b80f66540a3} not registered inproc
     * wine: Unhandled page fault on read access to 00000000 at address 00515112
     * </pre>
     * 这个 GUID 只存在于 quartz.dll 内部（VMR-7 创建自己的子对象时用），
     * 正常 Windows 上是 quartz 自己 regsvr32 时注册的；winlator 的组件安装从不跑 regsvr32，
     * 于是 CoCreateInstance 返回 NULL，游戏不判空 → 一进过场动画就崩。
     *
     * <p>把它（以及同族的几个）在两个注册表视图里都指回 quartz.dll 就够了：
     * native quartz 的 DllGetClassObject 认得自己的类，注册表只是让 COM 找到入口。
     */
    /** 把某个 GUID 那几个块里的 "\\"@\\"=" 改成裸 @=" （wine 的默认值格式）。 */
    private void fixDefaultValueMarkers(File regFile, String guid) {
        if (regFile == null || !regFile.isFile()) return;
        try {
            java.util.ArrayList<String> lines = new java.util.ArrayList<>(
                    java.util.Arrays.asList(FileUtils.readString(regFile).split("\n", -1)));
            boolean inside = false;
            boolean touched = false;
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (line.startsWith("[")) {
                    inside = line.toLowerCase(java.util.Locale.ENGLISH).contains(guid.toLowerCase(java.util.Locale.ENGLISH));
                    continue;
                }
                if (inside && line.startsWith("\"@\"=")) {
                    lines.set(i, "@" + line.substring(3));
                    touched = true;
                }
            }
            if (touched) {
                StringBuilder sb = new StringBuilder();
                for (String line : lines) sb.append(line).append('\n');
                FileUtils.writeString(regFile, sb.toString());
                android.util.Log.i("ToriiDS", "default value markers fixed in "+regFile.getName());
            }
        }
        catch (Throwable t) {
            android.util.Log.w("ToriiDS", "fixDefaultValueMarkers failed: "+t);
        }
    }

    /**
     * 椎名里緒（電脳戦線 v2.5x）引擎的免安装登记。
     *
     * <p>这类游戏的 exe 启动时去 HKCU 找安装记录，找不到就弹
     * 「インストールが正しく行われていません」直接退出。整份目录从别人机器上拷过来、
     * 或从光盘解压出来时注册表不会跟着走，表现出来的就是「exe 明明在，点开却说过安装不完整」。
     *
     * <p>键名不能照 RIO.INI 抄：汉化 loader 会用自己的 PE ProductName 另建一条键
     * （存档目录也跟着变成 {@code savedata_cn}），引擎真正查的是它。
     * 实测能跑的那台 PC 上 HKCU 里只有 {@code 【未来視汉化组】魔法王牌} 一条，
     * RIO.INI 里的日文标题那条根本不存在。
     *
     * <p>三条值的形状也照 PC 实测：{@code InstMode} 是 1 字节二进制 0，
     * {@code InstPath} 不带结尾反斜杠，{@code DataPath} 带。
     * 已有 InstPath 的键原样跳过，不覆盖真实安装位置；读不到 RIO.INI 直接返回。
     */
    private void registerShiinaRioInstall() {
        File gameDir = resolveLaunchDir();
        if (gameDir == null) return;

        File ini = new File(gameDir, "RIO.INI");
        if (!ini.isFile()) return;

        // RIO.INI 是 Shift-JIS 的，按 UTF-8 读会把日文标题解成乱码。
        byte[] raw = FileUtils.read(ini);
        if (raw == null) return;
        String text;
        try {
            text = new String(raw, java.nio.charset.Charset.forName("Shift_JIS"));
        }
        catch (Exception e) {
            text = new String(raw, java.nio.charset.StandardCharsets.UTF_8);
        }

        String reg = null;
        for (String line : text.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.length() > 4 && trimmed.regionMatches(true, 0, "Reg=", 0, 4)) {
                reg = trimmed.substring(4).trim();
            }
        }
        if (reg == null || reg.isEmpty()) return;

        String dirDos = WineUtils.unixToDOSPath(gameDir.getAbsolutePath(), container);
        if (dirDos == null || dirDos.isEmpty()) return;
        String dirNoSlash = dirDos.endsWith("\\") ? dirDos.substring(0, dirDos.length() - 1) : dirDos;

        String product = readProductName(resolveLaunchExe());
        String key = product != null ? parentOf(reg) + "\\" + product : reg;
        String saveDir = product != null ? "savedata_cn" : "savedata";

        File userReg = new File(rootFS.getRootDir(), RootFS.WINEPREFIX+"/user.reg");
        try (WineRegistryEditor editor = new WineRegistryEditor(userReg)) {
            editor.setCreateKeyIfNotExist(true);
            // 不能“已有 InstPath 就跳过”：用户把游戏搬过位置、或者之前用别的盘符启动过，
            // 旧值会指向 W:\ 这类已经失效的路径，游戏照样报「安装不正确」。
            // 每次都按本次实际目录校正。
            String existing = editor.getStringValue(key, "InstPath", "");
            String existingNorm = existing == null ? "" : existing.trim();
            if (existingNorm.endsWith("\\")) existingNorm = existingNorm.substring(0, existingNorm.length() - 1);
            if (!existingNorm.equalsIgnoreCase(dirNoSlash)) {
                android.util.Log.i("ToriiDS", "shiina-rio InstPath fix: [" + existingNorm + "] -> [" + dirNoSlash + "]");
            }
                editor.setHexValues(key, "InstMode", new byte[]{0});
                editor.setStringValue(key, "InstPath", dirNoSlash);
                editor.setStringValue(key, "DataPath", dirNoSlash + "\\" + saveDir + "\\");
                // 椎名里緒（電脳戦線）の全画面は RIO.INI ではなくレジストリの
                // ...\3rdEye\<タイトル>\System\gbFullScreenFlag（DWORD）で決まる。
                // 1 にすると古い DirectDraw 全画面経路に入り、この Wine では描画サーフェスが
                // 848x477 のまま左上に固定されてしまう。ウィンドウ表示のまま起動し、
                // 起動スクリプトが要求する小さい同一比率ウィンドウは dinput shim 側で
                // X 画面いっぱいの解像度へ差し替える（全屏客户区原生分辨率渲染）。
                byte[] flag0 = new byte[]{0, 0, 0, 0};
                editor.setHexValues(key + "\\System", "gbFullScreenFlag", flag0);
                editor.setHexValues(reg + "\\System", "gbFullScreenFlag", flag0);
                editor.setHexValues(key + "\\System", "gbFullWindow", flag0);
                editor.setHexValues(reg + "\\System", "gbFullWindow", flag0);
                int fw = screenInfo.width, fh = screenInfo.height;
                if (fw > 0 && fh > 0) {
                    byte[] bw = new byte[]{(byte) fw, (byte) (fw >> 8), (byte) (fw >> 16), (byte) (fw >> 24)};
                    byte[] bh = new byte[]{(byte) fh, (byte) (fh >> 8), (byte) (fh >> 16), (byte) (fh >> 24)};
                    editor.setHexValues(key + "\\System", "gdwWindowWidth", bw);
                    editor.setHexValues(key + "\\System", "gdwWindowHeight", bh);
                    editor.setHexValues(reg + "\\System", "gdwWindowWidth", bw);
                    editor.setHexValues(reg + "\\System", "gdwWindowHeight", bh);
                }
            }
        catch (Exception e) {
            android.util.Log.w("Torii", "shiina-rio register failed: "+e);
        }
    }

    /** 注册表父键：{@code software\\3rdEye\\<标题>} 取到 {@code software\\3rdEye}。 */
    private static String parentOf(String regKey) {
        int slash = regKey.lastIndexOf('\\');
        return slash > 0 ? regKey.substring(0, slash) : regKey;
    }

    /** exe 的 PE ProductName；读不到返回 null。汉化 loader 用它当注册表标题。 */
    private static String readProductName(File exe) {
        if (exe == null || !exe.isFile()) return null;
        try {
            PEParser.FileVersionInfo info = PEParser.getFileVersionInfo(exe);
            if (info != null && info.ProductName != null) {
                String name = info.ProductName.trim();
                return name.isEmpty() ? null : name;
            }
        }
        catch (Throwable ignored) {
        }
        return null;
    }

    /** 这次要跑的 exe 文件；快捷方式与 exec_path 两条路都认。 */
    private File resolveLaunchExe() {
        if (gameCompat != null && gameCompat.preferredExeFile != null && gameCompat.preferredExeFile.isFile()) {
            return gameCompat.preferredExeFile;
        }
        Intent intent = getIntent();
        String execPath = intent != null ? intent.getStringExtra("exec_path") : null;
        if (execPath != null && !execPath.isEmpty()) return new File(execPath);
        if (shortcut != null && shortcut.path != null && !shortcut.path.isEmpty()) {
            String unix = WineUtils.dosToUnixPath(shortcut.path, container);
            if (unix != null && !unix.isEmpty()) return new File(unix);
        }
        return null;
    }

    /** 这次要跑的 exe 所在目录。 */
    private File resolveLaunchDir() {
        File exe = resolveLaunchExe();
        return exe != null ? exe.getParentFile() : null;
    }

    /** 诊断：把容器 prefix 的 system.reg/user.reg 复制到 /sdcard/Download，方便直接看写没写进去。 */
    private void dumpRegistryForDiagnosis() {
        if (!debugWine) return;
        try {
            File prefix = new File(container.getRootDir(), ".wine");
            File outDir = android.os.Environment.getExternalStoragePublicDirectory(
                    android.os.Environment.DIRECTORY_DOWNLOADS);
            for (String name : new String[]{"system.reg", "user.reg"}) {
                File src = new File(prefix, name);
                if (!src.isFile()) continue;
                File dst = new File(outDir, "torii_"+name);
                dst.delete();
                FileUtils.copy(src, dst);
            }
            android.util.Log.i("ToriiDS", "registry dumped from "+prefix.getAbsolutePath());
        }
        catch (Throwable t) {
            android.util.Log.w("ToriiDS", "dump registry failed: "+t);
        }
    }

    private boolean registerNativeVmrClasses() {
        // 注意：容器真正的 prefix 是 container.getRootDir()+"/.wine"，
        // 不是 rootFS.getRootDir()+"/home/xuser/.wine"（那是模板/软链，容易写空）。
        File prefix = new File(container.getRootDir(), ".wine");
        File systemRegFile = new File(prefix, "system.reg");
        File userRegFile = new File(prefix, "user.reg");

        final String dll = "C:\\windows\\system32\\quartz.dll";
        final String[] prefixes = {
                "Software\\Classes\\CLSID\\",
                "Software\\Classes\\Wow6432Node\\CLSID\\"
        };
        final String guid = "{7d8aa343-6e63-4663-be90-6b80f66540a3}";

        int written = 0;
        for (File regFile : new File[]{systemRegFile, userRegFile}) {
            if (regFile == null || !regFile.isFile()) {
                android.util.Log.w("ToriiDS", "reg missing: " + (regFile != null ? regFile.getAbsolutePath() : "null"));
                continue;
            }
            try (WineRegistryEditor registryEditor = new WineRegistryEditor(regFile)) {
                for (String prefixKey : prefixes) {
                    String key = prefixKey+guid;
                    registryEditor.setStringValue(key, "@", "VMR Allocator Presenter");
                    registryEditor.setStringValue(key+"\\InprocServer32", "@", dll);
                    registryEditor.setStringValue(key+"\\InprocServer32", "ThreadingModel", "Both");
                    written++;
                }
            }
            catch (Throwable t) {
                android.util.Log.w("ToriiDS", "write "+regFile.getName()+" failed: "+t);
            }
        }

        // WineRegistryEditor.setStringValue(key, "@", v) 写出的是 "\"@\"=..."，
        // 而 wine 的默认值必须写成裸 @="..." —— 加引号的 "@" 会被当成「名为 @ 的普通值」，
        // 于是 ole32 查 InprocServer32 的默认值永远查不到（日志：not registered inproc）。
        // 这里把刚才写出来的那几行逐个修正成裸 @。
        fixDefaultValueMarkers(systemRegFile, guid);
        fixDefaultValueMarkers(userRegFile, guid);

        // 落盘后重新打开确认（同一个 editor 的读可能是缓冲区内答，不算数）
        String verify = "n/a";
        try (WineRegistryEditor check = new WineRegistryEditor(systemRegFile)) {
            verify = check.getStringValue(prefixes[0]+guid+"\\InprocServer32", "@", "<missing>");
        }
        catch (Throwable t) {
            verify = "err:"+t;
        }
        int rawHits = 0;
        try {
            String text = FileUtils.readString(systemRegFile);
            int idx = 0;
            while ((idx = text.indexOf("7d8aa343", idx)) >= 0) { rawHits++; idx += 4; }
        }
        catch (Throwable ignored) {}

        android.util.Log.i("ToriiDS", "vmr clsid written="+written
                +" verify="+verify+" rawHits="+rawHits+" prefix="+prefix.getAbsolutePath());
        return written > 0;
    }

    private void applyGeneralPatches(Container container) {
        File rootDir = rootFS.getRootDir();
        FileUtils.delete(new File(rootDir, "/opt/apps"));
        TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "rootfs_patches.tzst", rootDir);
        TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "pulseaudio.tzst", new File(getFilesDir(), "pulseaudio"));
        WineUtils.applySystemTweaks(this, wineInfo);
        container.putExtra("dxwrapper", null);
        container.putExtra("desktopTheme", null);
        SettingsPrefs.resetPreferenceVersions(this);
    }

    public void changeFrameRatingVisibility(Window window, boolean visible) {
        if (frameRating == null) return;
        if (visible) {
            if (window.id == frameRatingWindowId) return;
            Window child = window.getChildAt(0);
            boolean viewable = window.attributes.isMapped() && window.getWidth() >= ScreenInfo.MIN_WIDTH && window.getHeight() >= ScreenInfo.MIN_HEIGHT;
            Window frameRatingWindow = null;
            if (viewable && (window.isSurface() || (child != null && child.isSurface()))) {
                frameRatingWindow = window.isSurface() ? window : child;
            }
            else if (window.isSurface() && !window.isApplicationWindow()) {
                Window parent = window.getParent();
                if (parent != null && parent.isApplicationWindow() && !parent.isSurface()) frameRatingWindow = window;
            }

            if (frameRatingWindow != null) {
                if (frameRating.getMode() == FrameRating.Mode.FULL) {
                    Property gpuInfo = frameRatingWindow.getProperty(Atom._NET_WM_GPU_INFO);
                    frameRating.setGPUInfo(gpuInfo != null ? new String(gpuInfo.data.array()) : "N/A");
                }
                frameRatingWindowId = frameRatingWindow.id;
                frameRating.reset();
            }
        }
        else if (window.id == frameRatingWindowId) {
            frameRatingWindowId = -1;
            runOnUiThread(() -> frameRating.setVisibility(View.GONE));
        }
    }

    public boolean verifyUserRegistry() {
        File userRegFile = new File(rootFS.getRootDir(), RootFS.WINEPREFIX+"/user.reg");
        String lastModified = String.valueOf(userRegFile.lastModified());

        if (!lastModified.equals(container.getExtra("userRegLastModified"))) {
            try (WineRegistryEditor registryEditor = new WineRegistryEditor(userRegFile)) {
                // 以前整棵删 Software\Wow6432Node\Wine，会把刚写入的 32 位 DllOverrides
                // （原生 DirectShow 的 native,builtin）一起清掉，导致 32 位游戏退回 builtin
                // quartz/winegstreamer。保留 DllOverrides，只清旧的 Direct3D 子键
                // （每次启动 forceWined3dSoftwareRenderer 会重新写入）。
                registryEditor.removeKey("Software\\Wow6432Node\\Wine\\Direct3D", true);
            }

            container.putExtra("userRegLastModified", lastModified);
            return true;
        }
        else return false;
    }
}
