package com.winlator;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.view.MenuItem;

import androidx.annotation.IntRange;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.preference.PreferenceManager;

import com.google.android.material.navigation.NavigationView;
import com.winlator.contentdialog.AboutDialog;
import com.winlator.contents.ContentsFragment;
import com.winlator.core.AppUtils;
import com.winlator.core.Callback;
import com.winlator.core.LocaleHelper;
import com.winlator.core.PreloaderDialog;
import com.winlator.core.RuntimePack;
import com.winlator.galbox.update.ToriiUpdater;
import com.winlator.xenvironment.RootFSInstaller;

public class MainActivity extends AppCompatActivity implements NavigationView.OnNavigationItemSelectedListener {
    public static final boolean DEBUG_MODE = false; // FIXME change to false
    public static final @IntRange(from = 1, to = 19) byte CONTAINER_PATTERN_COMPRESSION_LEVEL = 3;
    public static final byte PERMISSION_WRITE_EXTERNAL_STORAGE_REQUEST_CODE = 1;
    public static final byte OPEN_FILE_REQUEST_CODE = 2;
    public static final byte EDIT_INPUT_CONTROLS_REQUEST_CODE = 3;
    public static final byte OPEN_DIRECTORY_REQUEST_CODE = 4;
    private DrawerLayout drawerLayout;
    public final PreloaderDialog preloaderDialog = new PreloaderDialog(this);
    private boolean editInputControls = false;
    private int selectedProfileId;
    private Callback<Uri> openFileCallback;
    private SharedPreferences preferences;
    private Fragment currentFragment;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        AppUtils.setActivityTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.main_activity);

        drawerLayout = findViewById(R.id.DrawerLayout);
        NavigationView navigationView = findViewById(R.id.NavigationView);
        navigationView.setNavigationItemSelectedListener(this);
        // Galbox 只保留游戏库一个入口：抽屉菜单（快捷键/容器管理/虚拟按键/附加内容/高级设置）
        // 全部对用户隐藏，并且锁死侧滑手势，防止从屏幕左缘划出来。
        navigationView.setVisibility(android.view.View.GONE);
        drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED);

        setSupportActionBar(findViewById(R.id.Toolbar));
        ActionBar actionBar = getSupportActionBar();
        actionBar.setDisplayHomeAsUpEnabled(true);

        preferences = PreferenceManager.getDefaultSharedPreferences(this);

        Intent intent = getIntent();
        editInputControls = intent.getBooleanExtra("edit_input_controls", false);
        if (editInputControls) {
            selectedProfileId = intent.getIntExtra("selected_profile_id", 0);
            actionBar.setHomeAsUpIndicator(R.drawable.icon_action_bar_back);
            onNavigationItemSelected(navigationView.getMenu().findItem(R.id.menu_item_input_controls));
            navigationView.setCheckedItem(R.id.menu_item_input_controls);
        }
        else {
            int selectedMenuItemId = intent.getIntExtra("selected_menu_item_id", 0);

            actionBar.setHomeAsUpIndicator(R.drawable.icon_action_bar_menu);
            if (selectedMenuItemId > 0) {
                onNavigationItemSelected(navigationView.getMenu().findItem(selectedMenuItemId));
                navigationView.setCheckedItem(selectedMenuItemId);
            }
            else {
                // Galbox：启动后直接进入游戏库，而不是容器列表
                showFragment(new com.winlator.galbox.GalboxHomeFragment());
                navigationView.setCheckedItem(R.id.menu_item_library);
                actionBar.setTitle("");
            }
            if (!requestAppPermissions()) RootFSInstaller.installIfNeeded(this);

            int containerId = intent.getIntExtra("container_id", 0);
            String startPath = intent.getStringExtra("start_path");
            if (containerId > 0 && startPath != null) {
                showFragment(new ContainerFileManagerFragment(containerId, startPath));
            }
        }

        drawerLayout.postDelayed(this::offerRuntimeSetup, 1200L);
    }

    /**
     * 首次配置：精简安装包（约 12.5MB）里没有运行环境（rootfs / 驱动 / DXVK / box64 的 tzst），
     * 一旦是新用户直接从代码包装起，就必须补一份 ~208MB 的运行环境才能新建容器。
     * 所以这里给一个「一键配置」：查 Release 里的 {@code torii-runtime-*.zip} → 下载 → 解到私有目录，
     * 全程一个按钮，不需要用户去弄清楚装哪个包。
     *
     * <p>不阻断：已经装好的游戏照常能启动（补丁早就解压进容器了），只有新建容器 / 切驱动才用到这些资源。
     */
    private void offerRuntimeSetup() {
        if (RuntimePack.isReady(this) || apkHasRuntimeAssets() || isFinishing()) return;

        new androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("首次配置")
            .setMessage("还差一份运行环境（约 208MB，只需下载一次），装好就能新建容器、导入游戏。\n\n"
                + "已经有装好的游戏的话，也可以先点「稍后」，等要加新游戏时再回来配置。")
            .setPositiveButton("一键配置", (d, w) -> startRuntimeSetup())
            .setNegativeButton("稍后", null)
            .show();
    }

    /** 安装包里还带着运行环境（完整版）时不需要下载，`MainApplication` 的后台导出会自己搬一份出来。 */
    private boolean apkHasRuntimeAssets() {
        try (java.io.InputStream probe = getAssets().open("rootfs.tzst")) {
            return true;
        }
        catch (java.io.IOException e) {
            return false;
        }
    }

    private void startRuntimeSetup() {
        preloaderDialog.show(R.string.loading);
        preloaderDialog.setText("正在检查运行环境…");

        ToriiUpdater.checkRuntimePack(this, (asset, extra) -> {
            if (asset == null) {
                preloaderDialog.close();
                showRuntimeSetupError(extra);
                return;
            }
            long megabytes = asset.getSizeBytes() / (1024L * 1024L);
            preloaderDialog.setText("正在下载运行环境（" + megabytes + "MB）…");

            ToriiUpdater.downloadRuntimePack(this, asset, extra != null ? extra : "",
                percent -> preloaderDialog.setText("正在下载运行环境 " + percent + "%"),
                file -> new Thread(() -> {
                    boolean ok = RuntimePack.installFromZip(this, file, percent ->
                        preloaderDialog.setTextOnUiThread("正在安装运行环境 " + percent + "%"));
                    file.delete();
                    runOnUiThread(() -> {
                        preloaderDialog.close();
                        if (ok) AppUtils.showToast(this, "运行环境已就绪，可以新建容器了");
                        else showRuntimeSetupError("安装失败：可能是存储空间不足");
                    });
                }, "torii-runtime-install").start(),
                message -> {
                    preloaderDialog.close();
                    showRuntimeSetupError(message);
                });
        });
    }

    private void showRuntimeSetupError(String message) {
        if (isFinishing()) return;
        new androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("配置失败")
            .setMessage(String.valueOf(message))
            .setPositiveButton("重试", (d, w) -> startRuntimeSetup())
            .setNegativeButton("取消", null)
            .show();
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.setSystemLocale(newBase));
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_WRITE_EXTERNAL_STORAGE_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                RootFSInstaller.installIfNeeded(this);
            }
            else finish();
        }
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == MainActivity.OPEN_FILE_REQUEST_CODE && resultCode == Activity.RESULT_OK) {
            if (openFileCallback != null) {
                openFileCallback.call(data.getData());
                openFileCallback = null;
            }
        }
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if ((newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE ||
            newConfig.orientation == Configuration.ORIENTATION_PORTRAIT) && currentFragment instanceof BaseFileManagerFragment) {
            ((BaseFileManagerFragment)currentFragment).onOrientationChanged();
        }
    }

    @Override
    public void onBackPressed() {
        if (editInputControls) {
            setResult(RESULT_OK);
            finish();
            return;
        }

        if (currentFragment != null && currentFragment.isVisible()) {
            if (currentFragment instanceof BaseFileManagerFragment) {
                BaseFileManagerFragment fileManagerFragment = (BaseFileManagerFragment)currentFragment;
                if (fileManagerFragment.onBackPressed()) return;
            }
            else if (currentFragment instanceof ContainersFragment) {
                finish();
            }
            else if (currentFragment instanceof com.winlator.galbox.GalboxHomeFragment) {
                finish();
                return;
            }
        }

        showFragment(new ContainersFragment());
    }

    public void setOpenFileCallback(Callback<Uri> openFileCallback) {
        this.openFileCallback = openFileCallback;
    }

    private boolean requestAppPermissions() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) return false;

        String[] permissions = new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE};
        ActivityCompat.requestPermissions(this, permissions, PERMISSION_WRITE_EXTERNAL_STORAGE_REQUEST_CODE);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem menuItem) {
        int itemId = menuItem.getItemId();
        if (itemId == R.id.menu_item_add ||
            itemId == R.id.icon_action_bar_re ||
            itemId == R.id.menu_item_home ||
            itemId == R.id.menu_item_view_style ||
            itemId == R.id.menu_item_new_folder) {
            return super.onOptionsItemSelected(menuItem);
        }
        else {
            if (editInputControls) {
                setResult(RESULT_OK);
                finish();
            }
            else {
                if (currentFragment instanceof BaseFileManagerFragment) {
                    BaseFileManagerFragment fileManagerFragment = (BaseFileManagerFragment)currentFragment;
                    if (fileManagerFragment.onOptionsMenuClicked()) return true;
                }
                drawerLayout.openDrawer(GravityCompat.START);
            }
            return true;
        }
    }

    @Override
    public boolean onNavigationItemSelected(@NonNull MenuItem item) {
        FragmentManager fragmentManager = getSupportFragmentManager();
        if (fragmentManager.getBackStackEntryCount() > 0) {
            fragmentManager.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        }

        switch (item.getItemId()) {
            case R.id.menu_item_library:
                showFragment(new com.winlator.galbox.GalboxHomeFragment());
                break;
            case R.id.menu_item_shortcuts:
                preferences.edit().putBoolean("show_shortcuts_first", true).apply();
                showFragment(new ShortcutsFragment());
                break;
            case R.id.menu_item_containers:
                preferences.edit().putBoolean("show_shortcuts_first", false).apply();
                showFragment(new ContainersFragment());
                break;
            case R.id.menu_item_input_controls:
                showFragment(InputControlsFragment.newInstance(selectedProfileId));
                break;
            case R.id.menu_item_contents:
                showFragment(new ContentsFragment());
                break;
            case R.id.menu_item_settings:
                showFragment(new SettingsFragment());
                break;
            case R.id.menu_item_about:
                (new AboutDialog(this)).show();
                break;
        }
        return true;
    }

    public void showFragment(Fragment fragment) {
        FragmentManager fragmentManager = getSupportFragmentManager();
        fragmentManager.beginTransaction()
            .replace(R.id.FLFragmentContainer, fragment)
            .commit();

        drawerLayout.closeDrawer(GravityCompat.START);
        currentFragment = fragment;
    }
}