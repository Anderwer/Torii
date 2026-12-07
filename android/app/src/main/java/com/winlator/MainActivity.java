package com.winlator;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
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
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.winlator.core.AppUtils;
import com.winlator.core.Callback;
import com.winlator.core.LocaleHelper;
import com.winlator.core.PreloaderDialog;
import com.winlator.core.RuntimePack;
import com.winlator.galbox.GalboxHomeFragment;
import com.winlator.galbox.setup.RuntimeSetupUi;
import com.winlator.galbox.update.ToriiUpdater;
import com.winlator.xenvironment.RootFSInstaller;

public class MainActivity extends AppCompatActivity {
    public static final boolean DEBUG_MODE = false;
    public static final @IntRange(from = 1, to = 19) byte CONTAINER_PATTERN_COMPRESSION_LEVEL = 3;
    public static final byte PERMISSION_WRITE_EXTERNAL_STORAGE_REQUEST_CODE = 1;
    public static final byte OPEN_FILE_REQUEST_CODE = 2;
    public static final byte EDIT_INPUT_CONTROLS_REQUEST_CODE = 3;
    public static final byte OPEN_DIRECTORY_REQUEST_CODE = 4;

    public final PreloaderDialog preloaderDialog = new PreloaderDialog(this);
    private boolean editInputControls;
    private int selectedProfileId;
    private Callback<Uri> openFileCallback;
    private Fragment currentFragment;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        AppUtils.setActivityTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.main_activity);
        setSupportActionBar(findViewById(R.id.Toolbar));

        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) actionBar.setDisplayHomeAsUpEnabled(true);

        Intent intent = getIntent();
        editInputControls = intent.getBooleanExtra("edit_input_controls", false);
        if (editInputControls) {
            selectedProfileId = intent.getIntExtra("selected_profile_id", 0);
            if (actionBar != null) actionBar.setHomeAsUpIndicator(R.drawable.icon_action_bar_back);
            showFragment(InputControlsFragment.newInstance(selectedProfileId));
        } else {
            if (actionBar != null) {
                actionBar.setHomeAsUpIndicator(R.drawable.icon_action_bar_menu);
                actionBar.setTitle("");
            }
            showFragment(new GalboxHomeFragment());
            if (!requestAppPermissions()) RootFSInstaller.installIfNeeded(this);

            int containerId = intent.getIntExtra("container_id", 0);
            String startPath = intent.getStringExtra("start_path");
            if (containerId > 0 && startPath != null) showFragment(new ContainerFileManagerFragment(containerId, startPath));
        }

        RuntimeSetupUi.attach(this);
        findViewById(android.R.id.content).postDelayed(this::offerRuntimeSetup, 1200L);
    }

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

    private boolean apkHasRuntimeAssets() {
        try (java.io.InputStream probe = getAssets().open("rootfs.tzst")) {
            return true;
        } catch (java.io.IOException e) {
            return false;
        }
    }

    private void startRuntimeSetup() {
        RuntimeSetupUi.show("首次配置", "正在检查运行环境…", this::cancelRuntimeSetup, this::startRuntimeSetup);
        ToriiUpdater.checkRuntimePack(this, (asset, extra) -> {
            if (asset == null) {
                RuntimeSetupUi.fail(String.valueOf(extra));
                return;
            }
            long megabytes = asset.getSizeBytes() / (1024L * 1024L);
            RuntimeSetupUi.stage("正在下载运行环境（" + megabytes + "MB，断点续传）");
            ToriiUpdater.downloadRuntimePack(this, asset, extra != null ? extra : "",
                percent -> RuntimeSetupUi.percent(percent),
                file -> new Thread(() -> {
                    boolean ok = RuntimePack.installFromZip(this, file,
                        percent -> RuntimeSetupUi.percent(percent, "正在安装运行环境"));
                    file.delete();
                    runOnUiThread(() -> {
                        if (ok) {
                            RuntimeSetupUi.close();
                            AppUtils.showToast(this, "运行环境已就绪，可以新建容器了");
                        } else RuntimeSetupUi.fail("安装失败：可能是存储空间不足");
                    });
                }, "torii-runtime-install").start(),
                message -> RuntimeSetupUi.fail(String.valueOf(message)));
        });
    }

    private void cancelRuntimeSetup() {
        RuntimeSetupUi.close();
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
            } else finish();
        }
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == OPEN_FILE_REQUEST_CODE && resultCode == Activity.RESULT_OK && openFileCallback != null) {
            openFileCallback.call(data != null ? data.getData() : null);
            openFileCallback = null;
        }
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
            || newConfig.orientation == Configuration.ORIENTATION_PORTRAIT) {
            if (currentFragment instanceof BaseFileManagerFragment) {
                ((BaseFileManagerFragment) currentFragment).onOrientationChanged();
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (editInputControls) {
            setResult(RESULT_OK);
            finish();
            return;
        }
        if (currentFragment instanceof BaseFileManagerFragment
            && ((BaseFileManagerFragment) currentFragment).onBackPressed()) return;
        super.onBackPressed();
    }

    public void setOpenFileCallback(Callback<Uri> openFileCallback) {
        this.openFileCallback = openFileCallback;
    }

    private boolean requestAppPermissions() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
            && ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        ActivityCompat.requestPermissions(this,
            new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE},
            PERMISSION_WRITE_EXTERNAL_STORAGE_REQUEST_CODE);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem menuItem) {
        if (menuItem.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        if (currentFragment instanceof BaseFileManagerFragment
            && ((BaseFileManagerFragment) currentFragment).onOptionsMenuClicked()) return true;
        return super.onOptionsItemSelected(menuItem);
    }

    public void showFragment(Fragment fragment) {
        FragmentManager fragmentManager = getSupportFragmentManager();
        fragmentManager.beginTransaction().replace(R.id.FLFragmentContainer, fragment).commit();
        currentFragment = fragment;
    }
}
