package com.winlator.galbox;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.compose.ui.platform.ComposeView;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.winlator.R;
import com.winlator.XServerDisplayActivity;
import com.winlator.container.Container;
import com.winlator.galbox.core.game.GameDisplayNameStore;
import com.winlator.container.ContainerManager;
import com.winlator.core.AppUtils;
import com.winlator.galbox.ui.GalboxLibraryActions;
import com.winlator.galbox.ui.GalboxLibraryBinder;
import com.winlator.galbox.ui.GalboxLibraryHost;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 游戏库首页：卡片网格，点卡片直接进游戏。
 */
public class GalboxHomeFragment extends Fragment {

    private static final int REQ_IMPORT_DIR = 0x6A01;
    private static final int REQ_EXPORT_DIR = 0x6A02;
    private static final int REQ_COVER = 0x6A03;

    private ComposeView composeView;
    private ContainerManager manager;
    private final List<GalboxGame> games = new ArrayList<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final GalboxLibraryHost host = new GalboxLibraryHost();

    /** 正在进行的任务是否已被取消。 */
    private volatile boolean taskCancelled;
    private volatile boolean taskRunning;

    /** 导入过程中待确认的目标。 */
    private GalboxImporter.Scan pendingScan;
    private final List<Container> pendingContainers = new ArrayList<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        // 界面整体由 Compose 绘制（Tyranor Next 视觉体系），Fragment 只保留业务动作
        composeView = new ComposeView(requireContext());
        return composeView;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        manager = new ContainerManager(requireContext());
        enterEdgeToEdge();
        GalboxLibraryBinder.bind(composeView, host, libraryActions);
        reload();
    }

    /**
     * 游戏库整页由 Compose 绘制，Winlator 自带的 Toolbar 与系统栏底色都不要了：
     * 隐藏 ActionBar、关掉 decor 的 inset 分发、把状态栏 / 导航栏改成透明并换成深色图标，
     * 让 Tyranor 的粒子背景一直铺到屏幕边缘。
     */
    private void enterEdgeToEdge() {
        Activity activity = getActivity();
        if (activity == null) return;
        if (activity instanceof androidx.appcompat.app.AppCompatActivity) {
            androidx.appcompat.app.ActionBar bar = ((androidx.appcompat.app.AppCompatActivity) activity).getSupportActionBar();
            if (bar != null) bar.hide();
        }
        android.view.Window window = activity.getWindow();
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false);
        window.setStatusBarColor(android.graphics.Color.TRANSPARENT);
        window.setNavigationBarColor(android.graphics.Color.TRANSPARENT);
        androidx.core.view.WindowInsetsControllerCompat controller =
                androidx.core.view.WindowCompat.getInsetsController(window, window.getDecorView());
        controller.setAppearanceLightStatusBars(true);
        controller.setAppearanceLightNavigationBars(true);
    }

    private final GalboxLibraryActions libraryActions = new GalboxLibraryActions() {
        @Override public void launch(GalboxGame game) { launchGame(game); }
        @Override public void importGame() { pickImportDirectory(); }
        @Override public void pickLaunchExe(GalboxGame game) { GalboxHomeFragment.this.pickLaunchExe(game); }
        @Override public void exportGame(GalboxGame game) { pickExportDirectory(game); }
        @Override public void renameGame(GalboxGame game) { GalboxHomeFragment.this.renameGame(game); }
        @Override public void removeGame(GalboxGame game) { confirmRemove(game); }
        @Override public void reloadLibrary() { reload(); }
        @Override public void pickCover(GalboxGame game) { GalboxHomeFragment.this.pickCover(game); }
    };

    @Override
    public void onResume() {
        super.onResume();
        if (manager != null && !taskRunning) reload();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        executor.shutdownNow();
    }

    private int computeSpanCount() {
        int widthDp = getResources().getConfiguration().screenWidthDp;
        if (widthDp >= 900) return 4;
        if (widthDp >= 600) return 3;
        return 2;
    }

    // ------------------------------------------------------------------ 列表

    private void reload() {
        if (manager == null) return;
        // 顺手把旧容器的配置纠正到当前档位（驱动/CPU/HUD），
        // 让老用户升级后不需要进设置页手动改
        for (Container c : manager.getContainers()) GalboxContainerProfile.ensure(c);

        games.clear();
        games.addAll(GalboxLibrary.listAll(manager.getContainers()));
        host.getGames().setValue(new ArrayList<>(games));
    }

    private void launchGame(GalboxGame game) {
        android.util.Log.d("Torii", "launchGame: " + game);
        if (!game.isAvailable()) {
            android.util.Log.w("Torii", "game dir missing: " + game.dir());
            AppUtils.showToast(requireContext(), getString(R.string.galbox_game_missing));
            return;
        }
        GalboxLibrary.markPlayed(game.container, game.title);

        try {
            Intent intent = new Intent(requireActivity(), XServerDisplayActivity.class);
            intent.putExtra("container_id", game.container.id);
            intent.putExtra("shortcut_path", game.shortcutPath());
            android.util.Log.d("Torii", "startActivity container=" + game.container.id + " shortcut=" + game.shortcutPath());
            startActivity(intent);
        }
        catch (Throwable t) {
            android.util.Log.e("Torii", "launch failed", t);
            AppUtils.showToast(requireContext(), "启动失败: " + t);
        }
    }

    // ------------------------------------------------------------------ 选择启动 exe

    private void pickLaunchExe(GalboxGame game) {
        executor.execute(() -> {
            final List<GalboxLibrary.ExeCandidate> candidates = GalboxLibrary.findExeCandidates(game.dir(), game.title);
            Activity activity = getActivity();
            if (activity == null) return;
            activity.runOnUiThread(() -> {
                if (candidates.isEmpty()) {
                    AppUtils.showToast(requireContext(), getString(R.string.galbox_no_exe));
                    return;
                }
                showExePicker(getString(R.string.galbox_launch_exe), candidates, game.exeRel(), chosen -> {
                    if (GalboxLibrary.setLaunchExe(game.container, game, chosen)) {
                        AppUtils.showToast(requireContext(), getString(R.string.galbox_launch_exe_done));
                        reload();
                    }
                });
            });
        });
    }

    /** 弹出 exe 单选列表。 */
    interface ExeChosen { void onChosen(String relativePath); }

    private void showExePicker(CharSequence title, List<GalboxLibrary.ExeCandidate> candidates,
                               String currentRel, ExeChosen callback) {
        Context context = requireContext();
        int checked = 0;
        CharSequence[] labels = new CharSequence[candidates.size()];
        for (int i = 0; i < candidates.size(); i++) {
            GalboxLibrary.ExeCandidate c = candidates.get(i);
            labels[i] = c.relativePath + "   (" + formatSize(c.size) + ")";
            if (c.relativePath.equals(currentRel)) checked = i;
        }
        final int[] selected = {checked};
        new AlertDialog.Builder(context)
            .setTitle(title)
            .setSingleChoiceItems(labels, checked, (dialog, which) -> selected[0] = which)
            .setPositiveButton(R.string.galbox_ok, (dialog, which) -> {
                if (selected[0] >= 0 && selected[0] < candidates.size()) {
                    callback.onChosen(candidates.get(selected[0]).relativePath);
                }
            })
            .setNegativeButton(R.string.galbox_cancel, null)
            .show();
    }

    // ------------------------------------------------------------------ 导入

    private void pickImportDirectory() {
        if (taskRunning) {
            AppUtils.showToast(requireContext(), getString(R.string.galbox_busy));
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQ_IMPORT_DIR);
        }
        catch (Exception e) {
            AppUtils.showToast(requireContext(), getString(R.string.galbox_no_file_picker));
        }
    }

    private void pickExportDirectory(GalboxGame game) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(Intent.createChooser(intent, getString(R.string.galbox_export)), REQ_EXPORT_DIR);
            pendingExportGame = game;
        }
        catch (Exception e) {
            AppUtils.showToast(requireContext(), getString(R.string.galbox_no_file_picker));
        }
    }

    private GalboxGame pendingExportGame;
    private GalboxGame pendingCoverGame;

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();

        try {
            requireContext().getContentResolver().takePersistableUriPermission(uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        }
        catch (Exception ignored) {}

        if (requestCode == REQ_IMPORT_DIR) startImportScan(uri);
        else if (requestCode == REQ_EXPORT_DIR && pendingExportGame != null) startExport(pendingExportGame, uri);
        else if (requestCode == REQ_COVER && pendingCoverGame != null) applyCover(pendingCoverGame, uri);
    }

    // ------------------------------------------------------------------ 自定义封面

    /** 让用户从系统相册 / 文件里挑一张图作为该游戏的封面。 */
    private void pickCover(GalboxGame game) {
        pendingCoverGame = game;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        try {
            startActivityForResult(intent, REQ_COVER);
        }
        catch (Throwable t) {
            AppUtils.showToast(requireContext(), getString(R.string.galbox_no_file_picker));
        }
    }

    /** 把选中的图片居中裁成 3:4、缩放到 512×683，再写进容器图标目录并改写 .desktop。 */
    private void applyCover(GalboxGame game, Uri uri) {
        showProgress(getString(R.string.galbox_cover_applying));
        Context appContext = requireContext().getApplicationContext();
        executor.execute(() -> {
            boolean ok = false;
            try {
                File tmp = new File(appContext.getCacheDir(), "galbox_cover.png");
                android.graphics.Bitmap src = decodeBounded(appContext, uri, 2048);
                if (src != null) {
                    int w = src.getWidth(), h = src.getHeight();
                    float target = 3f / 4f;
                    int cropW, cropH;
                    if (w / (float) h > target) { cropH = h; cropW = Math.round(h * target); }
                    else { cropW = w; cropH = Math.round(w / target); }
                    android.graphics.Bitmap crop = android.graphics.Bitmap.createBitmap(
                            src, (w - cropW) / 2, (h - cropH) / 2, cropW, cropH);
                    android.graphics.Bitmap scaled = android.graphics.Bitmap.createScaledBitmap(crop, 512, 683, true);
                    try (java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) {
                        scaled.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
                    }
                    ok = GalboxLibrary.setCustomCover(game.container, game, tmp);
                }
            }
            catch (Throwable t) {
                android.util.Log.w("Torii", "applyCover failed", t);
            }
            final boolean success = ok;
            Activity activity = getActivity();
            if (activity == null) return;
            activity.runOnUiThread(() -> {
                hideProgress();
                AppUtils.showToast(requireContext(), getString(
                        success ? R.string.galbox_cover_done : R.string.galbox_cover_failed));
                if (success) reload();
            });
        });
    }

    /** 按最长边上限降采样解码，避免大图直接 OOM。 */
    private static android.graphics.Bitmap decodeBounded(Context context, Uri uri, int maxEdge) {
        try {
            android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (java.io.InputStream in = context.getContentResolver().openInputStream(uri)) {
                android.graphics.BitmapFactory.decodeStream(in, null, bounds);
            }
            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= maxEdge || bounds.outHeight / (sample * 2) >= maxEdge) sample *= 2;
            android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
            opts.inSampleSize = sample;
            try (java.io.InputStream in = context.getContentResolver().openInputStream(uri)) {
                return android.graphics.BitmapFactory.decodeStream(in, null, opts);
            }
        }
        catch (Throwable t) {
            return null;
        }
    }

    private void startImportScan(Uri treeUri) {
        showProgress(getString(R.string.galbox_scanning));
        Context appContext = requireContext().getApplicationContext();
        executor.execute(() -> {
            final GalboxImporter.Scan scan = GalboxImporter.scanTree(appContext, treeUri);
            Activity activity = getActivity();
            if (activity == null) return;
            activity.runOnUiThread(() -> {
                hideProgress();
                if (scan.isEmpty()) {
                    AppUtils.showToast(requireContext(), getString(R.string.galbox_no_exe));
                    return;
                }
                askExeThenImport(scan, treeUri);
            });
        });
    }

    /**
     * 直接按推荐顺序取第一个候选导入，不再弹选择框。
     *
     * <p>候选已经按「名字匹配目录名 → 体积大 → 浅层」排过序，第一个通常就是启动程序。
     * 选错了也不要紧：卡片菜单里的「启动文件」随时能换。
     */
    private void askExeThenImport(final GalboxImporter.Scan scan, final Uri treeUri) {
        if (scan.candidates.isEmpty()) {
            AppUtils.showToast(requireContext(), getString(R.string.galbox_no_exe));
            return;
        }
        GalboxLibrary.ExeCandidate chosen = scan.candidates.get(0);
        String title = scan.suggestedTitle == null || scan.suggestedTitle.isEmpty() ? "game" : scan.suggestedTitle;
        AppUtils.showToast(requireContext(), getString(R.string.galbox_auto_exe, chosen.relativePath));
        ensureContainerThenImport(scan, treeUri, title, chosen.relativePath);
    }

    private void ensureContainerThenImport(GalboxImporter.Scan scan, Uri treeUri, String title, String exeRel) {
        List<Container> containers = manager.getContainers();
        if (!containers.isEmpty()) {
            runImport(containers.get(0), scan, treeUri, title, exeRel);
            return;
        }
        // 还没有任何容器：建一个默认的
        showProgress(getString(R.string.galbox_creating_container));
        manager.createContainerAsync(GalboxContainerProfile.defaultConfig(getString(R.string.galbox_container_name)), created -> {
            hideProgress();
            if (created == null) {
                AppUtils.showToast(requireContext(), getString(R.string.galbox_container_failed));
                return;
            }
            runImport(created, scan, treeUri, title, exeRel);
        });
    }

    private void runImport(Container container, GalboxImporter.Scan scan, Uri treeUri, String title, String exeRel) {
        taskCancelled = false;
        taskRunning = true;
        showProgress(getString(R.string.galbox_importing, title));
        Context appContext = requireContext().getApplicationContext();

        executor.execute(() -> {
            GalboxImporter.Result result = GalboxImporter.install(appContext, container, scan.directory, treeUri,
                title, exeRel, (rel, done, total, bytesDone, bytesTotal) -> {
                    if (taskCancelled) return false;
                    Activity activity = getActivity();
                    if (activity != null) {
                        activity.runOnUiThread(() -> updateProgress(rel, done, total, bytesDone, bytesTotal, title));
                    }
                    return true;
                });

            Activity activity = getActivity();
            if (activity == null) return;
            taskRunning = false;
            activity.runOnUiThread(() -> {
                hideProgress();
                if (result.ok) {
                    AppUtils.showToast(requireContext(), getString(R.string.galbox_import_done, title));
                    reload();
                }
                else if (result.cancelled) {
                    AppUtils.showToast(requireContext(), getString(R.string.galbox_cancelled));
                }
                else {
                    AppUtils.showToast(requireContext(), getString(R.string.galbox_import_failed) + " " + result.message);
                }
            });
        });
    }

    // ------------------------------------------------------------------ 导出

    private void startExport(GalboxGame game, Uri treeUri) {
        final GalboxGame target = game;
        pendingExportGame = null;
        taskCancelled = false;
        taskRunning = true;
        showProgress(getString(R.string.galbox_exporting, target.title));
        Context appContext = requireContext().getApplicationContext();

        executor.execute(() -> {
            GalboxExporter.Result result = GalboxExporter.exportToTree(appContext, target.dir(), treeUri,
                target.title, (rel, done, total, bytesDone, bytesTotal) -> {
                    if (taskCancelled) return false;
                    Activity activity = getActivity();
                    if (activity != null) {
                        activity.runOnUiThread(() -> updateProgress(rel, done, total, bytesDone, bytesTotal, target.title));
                    }
                    return true;
                });

            Activity activity = getActivity();
            if (activity == null) return;
            taskRunning = false;
            activity.runOnUiThread(() -> {
                hideProgress();
                if (result.ok) AppUtils.showToast(requireContext(), getString(R.string.galbox_export_done, target.title));
                else if (result.cancelled) AppUtils.showToast(requireContext(), getString(R.string.galbox_cancelled));
                else AppUtils.showToast(requireContext(), getString(R.string.galbox_export_failed));
            });
        });
    }

    // ------------------------------------------------------------------ 改名 / 删除

    private void renameGame(GalboxGame game) {
        android.widget.EditText input = new android.widget.EditText(requireContext());
        input.setSingleLine(true);
        String custom = GameDisplayNameStore.get(requireContext(), game.shortcutPath());
        input.setText(custom != null ? custom : game.title);
        input.setSelection(input.getText().length());
        new AlertDialog.Builder(requireContext())
            .setTitle(R.string.galbox_rename)
            .setView(input)
            .setPositiveButton(R.string.galbox_ok, (d, w) -> {
                // 只改「显示名」：想写中文、符号都行，磁盘上的目录名和 .desktop 快捷方式不动，
                // 所以不会把容器里的路径搞歪，也不会因为中文目录名让游戏打不开。
                // 清空输入即恢复成原来的名字。
                GameDisplayNameStore.set(requireContext(), game.shortcutPath(), String.valueOf(input.getText()));
                reload();
            })
            .setNegativeButton(R.string.galbox_cancel, null)
            .show();
    }

    private void confirmRemove(GalboxGame game) {
        final boolean[] deleteFiles = {true};
        new AlertDialog.Builder(requireContext())
            .setTitle(game.title)
            .setMultiChoiceItems(new CharSequence[]{getString(R.string.galbox_remove_files)},
                new boolean[]{true}, (d, which, checked) -> deleteFiles[0] = checked)
            .setPositiveButton(R.string.galbox_remove, (d, w) -> {
                GalboxLibrary.remove(game.container, game, deleteFiles[0]);
                reload();
            })
            .setNegativeButton(R.string.galbox_cancel, null)
            .show();
    }

    // ------------------------------------------------------------------ 进度

    private void showProgress(String label) {
        host.getBusy().setValue(true);
        host.getBusyLabel().setValue(label);
        host.getBusyProgress().setValue(0f);
    }

    private void hideProgress() {
        host.getBusy().setValue(false);
        host.getBusyLabel().setValue(null);
    }

    private void updateProgress(String file, int done, int total, long bytesDone, long bytesTotal, String title) {
        if (!host.getBusy().getValue()) return;
        host.getBusyLabel().setValue(file);
        if (bytesTotal > 0) {
            host.getBusyProgress().setValue((float) bytesDone / (float) bytesTotal);
        }
        else if (total > 0) {
            host.getBusyProgress().setValue((float) done / (float) total);
        }
    }

    private String formatSize(long bytes) {
        if (bytes >= 1024L * 1024 * 1024) return String.format(java.util.Locale.ROOT, "%.1f GB", bytes / 1073741824.0);
        if (bytes >= 1024L * 1024) return String.format(java.util.Locale.ROOT, "%.0f MB", bytes / 1048576.0);
        if (bytes >= 1024) return String.format(java.util.Locale.ROOT, "%.0f KB", bytes / 1024.0);
        return bytes + " B";
    }
}
