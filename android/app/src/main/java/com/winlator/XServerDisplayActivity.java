package com.winlator;

import android.app.Activity;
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
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.Spinner;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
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
import com.winlator.torii.core.game.playtime.GamePlaytimeRepository;
import com.winlator.torii.overlay.GalgameSideBar;
import com.winlator.core.DefaultVersion;
import com.winlator.core.EnvVars;
import com.winlator.core.FileUtils;
import com.winlator.core.GeneralComponents;
import com.winlator.core.GameScreenSizeStore;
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
import com.winlator.inputcontrols.ControlsProfile;
import com.winlator.inputcontrols.ExternalController;
import com.winlator.inputcontrols.InputControlsManager;
import com.winlator.math.Mathf;
import com.winlator.renderer.GLRenderer;
import com.winlator.services.ForegroundService;
import com.winlator.widget.FrameRating;
import com.winlator.widget.InputControlsView;
import com.winlator.widget.MagnifierView;
import com.winlator.widget.TouchpadView;
import com.winlator.widget.XServerView;
import com.winlator.winhandler.GamepadHandler;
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

    private XServerView xServerView;
    private InputControlsView inputControlsView;
    private TouchpadView touchpadView;
    private ContainerWatchdog containerWatchdog;
    private volatile boolean sessionVisible = false;
    private XEnvironment environment;
    private DrawerLayout drawerLayout;
    private Container container;
    private XServer xServer;
    private InputControlsManager inputControlsManager;
    private RootFS rootFS;
    private FrameRating frameRating;
    private Runnable editInputControlsCallback;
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
    private WineInfo wineInfo;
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
    /** 本次会话是否把汉化补丁的 LocaleEmulator 换成了空桩（换过就要把语言切成日文） */
    private boolean localeEmulatorPatched;
    /** 这次会话是否已经把「游戏窗口尺寸」学进容器配置（只学一次） */
    private boolean learnedGameScreenSize;
    /** Torii 建容器时的默认分辨率；没学到过的游戏回到这里 */
    private static final String TORII_DEFAULT_SCREEN_SIZE = "1280x720";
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
        boolean enableLogs = debugWine || preferences.getBoolean("enable_wine_debug", false) || preferences.getInt("box64_logs", 0) >= 1;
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

            String wineVersion = container.getWineVersion();
            wineInfo = WineInfo.fromIdentifier(this, wineVersion);

            if (wineInfo != WineInfo.MAIN_WINE_INFO) rootFS.setWinePath(wineInfo.path);

            String shortcutPath = getIntent().getStringExtra("shortcut_path");
            if (shortcutPath != null && !shortcutPath.isEmpty()) {
                shortcut = new Shortcut(container, new File(shortcutPath));
                playtimeUri = shortcutPath;
            }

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
            screenInfo = learnedScreenSize != null
                ? new ScreenInfo(learnedScreenSize)
                : resolveScreenInfo(TORII_DEFAULT_SCREEN_SIZE);
            screenOrientation = container.getScreenOrientation();
            swapResolution = container.isSwapResolution();

            graphicsDriver = launchArgs.getExtra("graphicsDriver", graphicsDriver);
            audioDriver = launchArgs.getExtra("audioDriver", audioDriver);
            dxwrapper = launchArgs.getExtra("dxwrapper", dxwrapper);
            wincomponents = launchArgs.getExtra("wincomponents", wincomponents);
            dxwrapperConfig = launchArgs.getExtra("dxwrapperConfig", dxwrapperConfig);
            graphicsDriverConfig = launchArgs.getExtra("graphicsDriverConfig", graphicsDriverConfig);
            audioDriverConfig = new KeyValueSet(launchArgs.getExtra("audioDriverConfig", audioDriverConfig.toString()));
            screenInfo = resolveScreenInfo(launchArgs.getExtra("screenSize", container.getScreenSize()));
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

            String dinputMapperType = shortcut != null ? shortcut.getExtra("dinputMapperType", String.valueOf(GamepadHandler.DINPUT_MAPPER_TYPE_STANDARD)) : container.getExtra("dinputMapperType", String.valueOf(GamepadHandler.DINPUT_MAPPER_TYPE_STANDARD));
            dinputMapperType = launchArgs.getOverride("dinputMapperType", dinputMapperType);
            if (!dinputMapperType.isEmpty()) winHandler.gamepadHandler.setDInputMapperType(Byte.parseByte(dinputMapperType));

            this.graphicsDriver = GraphicsDrivers.parseIdentifiers(graphicsDriver);
            this.graphicsDriverConfig = GraphicsDrivers.parseConfigs(graphicsDriver, graphicsDriverConfig);
            this.dxwrapper = DXWrappers.parseIdentifier(dxwrapper);
            this.dxwrapperConfig = DXWrappers.parseConfigs(this.dxwrapper, dxwrapperConfig);
        }

        inputControlsManager = new InputControlsManager(this);
        xServer = new XServer(this, screenInfo);
        xServer.setWinHandler(winHandler);
        final boolean[] flags = {false, hasExecutable()};
        xServer.windowManager.addOnWindowModificationListener(new WindowManager.OnWindowModificationListener() {
            @Override
            public void onUpdateWindowContent(Window window) {
                if (window.id == frameRatingWindowId) frameRating.update();
            }

            @Override
            public void onMapWindow(Window window) {
                if (!flags[0] && window.isRenderable() && !window.getClassName().isEmpty()) {
                    updateCursorVisibility();
                    preloaderDialog.closeOnUiThread();
                    flags[0] = true;
                    learnGameScreenSize(window);
                    // 游戏窗口出现了：等它把第一帧画完，自动发一次 Alt+Enter 切全屏。
                    // 绝大多数 Galgame 引擎（包括这套 TamoSys）都把 Alt+Enter 当「切换全屏」，
                    // 不切的话窗口只有 1960×1102 这种尺寸，桌面里会空出一大圈黑。
                    if (preferences.getBoolean("auto_fullscreen", true)) {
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
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == MainActivity.EDIT_INPUT_CONTROLS_REQUEST_CODE && resultCode == Activity.RESULT_OK) {
            if (editInputControlsCallback != null) {
                editInputControlsCallback.run();
                editInputControlsCallback = null;
            }
        }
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
                View captureView = inputControlsView.getVisibility() == View.VISIBLE ? inputControlsView : touchpadView;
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
        if (inputControlsView != null) {
            inputControlsView.setOverlayOpacity(preferences.getFloat("overlay_opacity", InputControlsView.DEFAULT_OVERLAY_OPACITY));
            inputControlsView.invalidate();
        }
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
            case R.id.menu_item_input_controls:
                showInputControlsDialog();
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
     *   1. Alt+Enter   —— DirectX 时代最通用（多数引擎 / Unity / RPGMaker）
     *   2. F11         —— 分辨率或全屏切换（部分日系引擎、KiriKiri 系）
     *   3. Alt+F       —— System4 系（AliceSoft 一派）
     *   4. Ctrl+F      —— 少数引擎
     *   5. WM 最大化   —— 兜底，直接改窗口几何
     */
    private static final int FULLSCREEN_SWEEP_STEPS = 4;
    private static final long FULLSCREEN_SWEEP_INTERVAL_MS = 1800L;
    private boolean fullscreenSweepRunning;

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

    /** 兜底：直接替客户端做一次窗口最大化。 */
    private void maximizeGuestWindow() {
        try {
            GameWindowMaximizer.maximize(xServer);
        }
        catch (Throwable ignored) {}
        if (galgameSideBar != null) galgameSideBar.invalidate();
    }

    /** 侧栏「全屏」按钮：先试 Alt+Enter，不成就直接最大化。 */
    private void toggleGuestFullscreen() {
        sendKeyCombo(XKeycode.KEY_ALT_L, XKeycode.KEY_ENTER);
        AppUtils.runDelayed(() -> {
            if (!GameWindowMaximizer.isFullscreen(xServer)) maximizeGuestWindow();
        }, 1500);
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

        // 常用 Windows 运行库（VC++ 7.1 / 11.0 / 12.0 / 14.x、MFC42、MFC71、ATL）。
        // wine 只自带 2005/2010 两代，现在的 x86 小黄油大多是 VS2015+ 编的：缺 MSVCP140 /
        // VCRUNTIME140 时插件 DLL 进不去 DllMain，表现是「窗口建出来、画面永远是黑的」。
        // 装进 drive_c/windows/syswow64，wine 加载原生 DLL 优先，一次装好长期有效；幂等。
        File winDir = new File(rootFS.getRootDir(), RootFS.WINEPREFIX + "/drive_c/windows");
        if (!RuntimeDllInstaller.isReady(this, winDir)) {
            if (RuntimeDllInstaller.install(this, winDir)) containerDataChanged = true;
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

        if (!wincomponents.equals(container.getExtra("wincomponents"))) {
            extractWinComponentFiles();
            container.putExtra("wincomponents", wincomponents);
            containerDataChanged = true;
        }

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

        if (containerDataChanged) container.saveData();
    }

    private void setupXEnvironment() {
        String rootPath = rootFS.getRootDir().getPath();
        envVars.put("MESA_DEBUG", "silent");
        envVars.put("MESA_NO_ERROR", "1");
        envVars.put("WINEPREFIX", rootPath+RootFS.WINEPREFIX);
        envVars.put("WINE_DO_NOT_CREATE_DXGI_DEVICE_MANAGER", "1");

        boolean enableWineDebug = preferences.getBoolean("enable_wine_debug", false);
        String wineDebugChannels = preferences.getString("wine_debug_channels", SettingsPrefs.DEFAULT_WINE_DEBUG_CHANNELS);
        if (debugWine) {
            // 诊断模式：把模块加载/错误通道全开，配合 torii-wine.log 排「黑屏不出画面」这类问题
            envVars.put("WINEDEBUG", "+err,+warn,+fixme,+module,+loaddll,+seh");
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
            if (launchArgs != null) {
                envVars.putAll(launchArgs.getExtra("envVars"));
                // 语言环境/时区单独覆盖，不影响其它环境变量
                String lcAll = launchArgs.getOverride("lcAll", "");
                if (!lcAll.isEmpty()) envVars.put("LC_ALL", lcAll);
                String tz = launchArgs.getOverride("tz", "");
                if (!tz.isEmpty()) envVars.put("TZ", tz);
            }
            if (!envVars.has("WINEESYNC")) envVars.put("WINEESYNC", "1");

            // 把汉化补丁的 LocaleEmulator 换成空桩后，转区这件事交给 wine：
            // LC_ALL=ja_JP.UTF-8 会让 GetACP() 返回 932，游戏看到的代码页就是日文，
            // 和 LE 想达到的效果一样，但不用碰 ntdll 内部 / 不需要 LEProc 宿主。
            if (localeEmulatorPatched) {
                envVars.put("LC_ALL", "ja_JP.UTF-8");
                envVars.put("LANG", "ja_JP.UTF-8");
                envVars.put("TZ", "Asia/Tokyo");
            }

            guestProgramLauncherComponent.setBox64Preset(launchArgs != null ? launchArgs.getExtra("box64Preset", container.getBox64Preset()) : container.getBox64Preset());
            guestProgramLauncherComponent.setBox64Version(launchArgs != null ? launchArgs.getExtra("box64Version", container.getBox64Version()) : container.getBox64Version());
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
        guestProgramLauncherComponent.setTerminationCallback((status) -> exit());
        environment.addComponent(guestProgramLauncherComponent);

        if (isGenerateWineprefix()) {
            wineInfo = getIntent().getParcelableExtra("wine_info");
            if (wineInfo != null) WineInstaller.generateWineprefix(wineInfo, environment);
        }
        if (overrideEnvVars != null) {
            envVars.putAll(overrideEnvVars);
            overrideEnvVars = null;
        }
        environment.startEnvironmentComponents();

        winHandler.start();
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

        inputControlsView = new InputControlsView(this);
        inputControlsView.setOverlayOpacity(preferences.getFloat("overlay_opacity", InputControlsView.DEFAULT_OVERLAY_OPACITY));
        inputControlsView.setTouchHapticFeedbackEnabled(preferences.getBoolean("haptic_feedback", false));
        inputControlsView.setTouchpadView(touchpadView);
        if (capturePointerOnExternalMouse) {
            inputControlsView.setOnCapturedPointerListener((view, event) ->
                touchpadView.isEnabled() && touchpadView.onCapturedPointer(view, event));
        }
        inputControlsView.setXServer(xServer);
        inputControlsView.setVisibility(View.GONE);
        rootView.addView(inputControlsView);

        if (container != null && container.getHUDMode() != FrameRating.Mode.DISABLED.ordinal()) {
            frameRating = new FrameRating(this);
            frameRating.setMode(FrameRating.Mode.values()[container.getHUDMode()]);
            frameRating.setVisibility(View.GONE);
            rootView.addView(frameRating);
        }

        if (container != null) {
            String controlsProfile = launchArgs != null ? launchArgs.getExtra("controlsProfile", container.getExtra("controlsProfile", "")) : container.getExtra("controlsProfile", "");
            if (!controlsProfile.isEmpty()) {
                ControlsProfile profile = inputControlsManager.getProfile(Integer.parseInt(controlsProfile));
                if (profile != null) showInputControls(profile);
            }
        }

        if (MainActivity.DEBUG_MODE) rootView.addView(AppUtils.createDebugMsgTextView(this));
        AppUtils.observeSoftKeyboardVisibility(drawerLayout, renderer::setScreenOffsetYRelativeToCursor);
    }

    private void showInputControlsDialog() {
        final ContentDialog dialog = new ContentDialog(this, R.layout.input_controls_dialog);
        dialog.setTitle(R.string.input_controls);
        dialog.setIcon(R.drawable.icon_input_controls);

        final Spinner sProfile = dialog.findViewById(R.id.SProfile);
        Runnable loadProfileSpinner = () -> {
            ArrayList<ControlsProfile> profiles = inputControlsManager.getProfiles(true);
            ArrayList<String> profileItems = new ArrayList<>();
            int selectedPosition = 0;
            ControlsProfile currentProfile = inputControlsView.getProfile();
            profileItems.add("-- "+getString(R.string.disabled)+" --");
            for (int i = 0; i < profiles.size(); i++) {
                ControlsProfile profile = profiles.get(i);
                if (currentProfile != null && profile.id == currentProfile.id) selectedPosition = i + 1;
                profileItems.add(profile.getName());
            }

            sProfile.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, profileItems));
            sProfile.setSelection(selectedPosition);
        };
        loadProfileSpinner.run();

        final CheckBox cbRelativeMouseMovement = dialog.findViewById(R.id.CBRelativeMouseMovement);
        cbRelativeMouseMovement.setChecked(xServer.isRelativeMouseMovement());

        final CheckBox cbShowTouchscreenControls = dialog.findViewById(R.id.CBShowTouchscreenControls);
        cbShowTouchscreenControls.setChecked(inputControlsView.isShowTouchscreenControls());

        final CheckBox cbHapticFeedback = dialog.findViewById(R.id.CBHapticFeedback);
        cbHapticFeedback.setChecked(inputControlsView.isTouchHapticFeedbackEnabled());

        dialog.findViewById(R.id.BTSettings).setOnClickListener((v) -> {
            int position = sProfile.getSelectedItemPosition();
            int currentProfileId = position > 0 ? inputControlsManager.getProfiles().get(position - 1).id : 0;
            Intent intent = new Intent(this, MainActivity.class);
            intent.putExtra("edit_input_controls", true);
            intent.putExtra("selected_profile_id", currentProfileId);
            editInputControlsCallback = () -> {
                hideInputControls();
                inputControlsManager.loadProfiles(true);
                ArrayList<ControlsProfile> profiles = inputControlsManager.getProfiles(true);
                ArrayList<String> profileItems = new ArrayList<>();
                int selectedPosition = 0;
                profileItems.add("-- "+getString(R.string.disabled)+" --");
                for (int i = 0; i < profiles.size(); i++) {
                    ControlsProfile profile = profiles.get(i);
                    if (currentProfileId > 0 && profile.id == currentProfileId) selectedPosition = i + 1;
                    profileItems.add(profile.getName());
                }
                sProfile.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, profileItems));
                sProfile.setSelection(selectedPosition);
            };
            startActivityForResult(intent, MainActivity.EDIT_INPUT_CONTROLS_REQUEST_CODE);
        });

        dialog.setOnConfirmCallback(() -> {
            xServer.setRelativeMouseMovement(cbRelativeMouseMovement.isChecked());
            inputControlsView.setShowTouchscreenControls(cbShowTouchscreenControls.isChecked());
            inputControlsView.setTouchHapticFeedbackEnabled(cbHapticFeedback.isChecked());
            preferences.edit().putBoolean("haptic_feedback", cbHapticFeedback.isChecked()).apply();
            int position = sProfile.getSelectedItemPosition();
            if (position > 0) {
                showInputControls(inputControlsManager.getProfiles().get(position - 1));
            }
            else hideInputControls();
        });

        dialog.show();
    }

    private void showInputControls(ControlsProfile profile) {
        inputControlsView.setVisibility(View.VISIBLE);
        inputControlsView.requestFocus();
        inputControlsView.setProfile(profile);

        touchpadView.setSensitivity(profile.getCursorSpeed() * globalCursorSpeed);
        if (preferences.getBoolean("absolute_touch", true)) {
            // 直接触控优先于输入配置档里的触控板模式：手指点哪就是哪。
            touchpadView.setTouchpadMode(TouchpadView.TOUCHPAD_MODE_V4);
            touchpadView.setMoveCursorToTouchpoint(true);
        }
        else {
            touchpadView.setTouchpadMode(profile.getTouchpadMode());
            touchpadView.setMoveCursorToTouchpoint(profile.isMoveCursorToTouchpoint());
        }
        touchpadView.setTwoFingersDrag(profile.isTwoFingersDrag());
        touchpadView.setTwoFingersRightClick(profile.isTwoFingersRightClick());
        touchpadView.setLongPressRightClick(profile.isLongPressRightClick());
        touchpadView.setPinchZoomEnabled(profile.isPinchZoomEnabled());
        touchpadView.setShortDragEnabled(profile.isShortDragEnabled());
        touchpadView.setTwoFingersScroll(profile.isTwoFingersScroll());
        //可能为了防误触吧，影响以后触摸模式扩展
        //touchpadView.setPointerButtonRightEnabled(false);

        touchpadView.setEnabled(!profile.isDisableMouseInput());
        updateCursorVisibility();

        inputControlsView.invalidate();
    }

    private void hideInputControls() {
        inputControlsView.setShowTouchscreenControls(true);
        inputControlsView.setVisibility(View.GONE);
        inputControlsView.setProfile(null);

        touchpadView.setSensitivity(globalCursorSpeed);
        touchpadView.setPointerButtonLeftEnabled(true);
        touchpadView.setPointerButtonRightEnabled(true);

        touchpadView.setEnabled(true);
        updateCursorVisibility();

        inputControlsView.invalidate();
    }

    private void updateCursorVisibility() {
        ControlsProfile profile = inputControlsView.getProfile();
        // 直接触控模式（手指就是指针）不画鼠标箭头：再画一个箭头只会挡视线。
        boolean absoluteTouch = preferences.getBoolean("absolute_touch", true);
        xServerView.getRenderer().setCursorVisible(!absoluteTouch && (profile == null || profile.isCursorVisible()));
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
        return !inputControlsView.onGenericMotionEvent(event) && !winHandler.onGenericMotionEvent(event) && !touchpadView.onExternalMouseEvent(event) && super.dispatchGenericMotionEvent(event);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        return (!inputControlsView.onKeyEvent(event) && !winHandler.onKeyEvent(event) && xServer.keyboard.onKeyEvent(event)) ||
               (!ExternalController.isGameController(event.getDevice()) && super.dispatchKeyEvent(event));
    }

    public InputControlsView getInputControlsView() {
        return inputControlsView;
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
        boolean changed = !cacheId.equals(container.getExtra("dxwrapper"));
        VKD3DConfigDialog.setEnvVars(dxwrapperConfig[1], envVars);

        if (ddrawWrapper.equals(DXWrappers.CNC_DDRAW)) envVars.put("CNC_DDRAW_CONFIG_FILE", "C:\\ProgramData\\cnc-ddraw\\ddraw.ini");

        if (!changed) return false;
        container.putExtra("dxwrapper", cacheId);

        File rootDir = rootFS.getRootDir();
        File windowsDir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows");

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

    private void extractWinComponentFiles() {
        File rootDir = rootFS.getRootDir();
        File windowsDir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows");
        File systemRegFile = new File(rootDir, RootFS.WINEPREFIX+"/system.reg");

        try {
            JSONObject wincomponentsJSONObject = new JSONObject(FileUtils.readString(this, "wincomponents/wincomponents.json"));
            Iterator<String[]> oldWinComponentsIter = new KeyValueSet(container.getExtra("wincomponents", Container.FALLBACK_WINCOMPONENTS)).iterator();
            ArrayList<String> builtinDlls = new ArrayList<>();

            for (String[] wincomponent : new KeyValueSet(wincomponents)) {
                if (wincomponent[1].equals(oldWinComponentsIter.next()[1])) continue;
                String identifier = wincomponent[0];
                boolean useNative = wincomponent[1].equals("1");

                if (useNative) {
                    TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "wincomponents/"+identifier+".tzst", windowsDir);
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
            WineUtils.overrideWinComponentDlls(this, container, wincomponents);
        }
        catch (JSONException e) {}
    }

    private void restoreBuiltinDllFiles(final String... dlls) {
        File rootDir = rootFS.getRootDir();
        File wineDir = new File(rootDir, rootFS.getWinePath());
        File wineSystem32Dir = new File(wineDir, "/lib/wine/x86_64-windows");
        File wineSysWoW64Dir = new File(wineDir, "/lib/wine/i386-windows");
        File containerSystem32Dir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows/system32");
        File containerSysWoW64Dir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows/syswow64");;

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
            String execDir = FileUtils.getDirname(execPath);
            String filename = FileUtils.getName(execPath);
            int dotIndex, spaceIndex;
            if ((dotIndex = filename.lastIndexOf(".")) != -1 && (spaceIndex = filename.indexOf(" ", dotIndex)) != -1) {
                execArgs = filename.substring(spaceIndex+1)+execArgs;
                filename = filename.substring(0, spaceIndex);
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

    public RootFS getRootFs() {
        return rootFS;
    }

    public EnvVars getOverrideEnvVars() {
        if (overrideEnvVars == null) overrideEnvVars = new EnvVars();
        return overrideEnvVars;
    }

    public String getDXWrapper() {
        return dxwrapper;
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

    public String getWinComponents() {
        return wincomponents;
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
                registryEditor.removeKey("Software\\Wow6432Node\\Wine", true);
            }

            container.putExtra("userRegLastModified", lastModified);
            return true;
        }
        else return false;
    }
}
