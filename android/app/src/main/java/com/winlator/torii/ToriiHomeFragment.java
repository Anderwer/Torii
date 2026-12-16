package com.winlator.torii;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.compose.ui.platform.ComposeView;
import androidx.fragment.app.Fragment;

import com.winlator.R;
import com.winlator.XServerDisplayActivity;
import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.container.Shortcut;
import com.winlator.core.AppUtils;
import com.winlator.torii.ui.ToriiLibraryActions;
import com.winlator.torii.ui.ToriiLibraryBinder;
import com.winlator.torii.ui.ToriiLibraryHost;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 游戏库首页：卡片网格，点卡片直接进游戏。
 */
public class ToriiHomeFragment extends Fragment {

    private static final int REQ_IMPORT_DIR = 0x6A01;
    private static final int REQ_EXPORT_DIR = 0x6A02;
    private static final int REQ_COVER = 0x6A03;
    private static final int REQ_IMPORT_ISO = 0x6A04;
    private static final int REQ_PATCH_TREE = 0x6A05;
    private static final int REQ_PATCH_ZIP = 0x6A06;

    private ComposeView composeView;
    private ContainerManager manager;
    private final List<ToriiGame> games = new ArrayList<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    /** 自动发现是否正在跑，防止 reload 频繁触发时排队重扫。只在工作线程读写。 */
    private boolean discoverRunning;
    private final ToriiLibraryHost host = new ToriiLibraryHost();

    /** 正在进行的任务是否已被取消。 */
    private volatile boolean taskCancelled;
    private volatile boolean taskRunning;

    /** 导入过程中待确认的目标。 */
    private ToriiImporter.Scan pendingScan;
    /** 正在等补丁来源的那个游戏。 */
    private ToriiGame pendingPatchGame;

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
        ToriiLibraryBinder.bind(composeView, host, libraryActions);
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

    private final ToriiLibraryActions libraryActions = new ToriiLibraryActions() {
        @Override public void launch(ToriiGame game) { launchGame(game); }
        @Override public void importGame() { askImportSource(); }
        @Override public void pickLaunchExe(ToriiGame game) { ToriiHomeFragment.this.pickLaunchExe(game); }
        @Override public void pickWineVersion(ToriiGame game) { ToriiHomeFragment.this.pickWineVersion(game); }
        @Override public void exportGame(ToriiGame game) { pickExportDirectory(game); }
        @Override public void removeGame(ToriiGame game) { confirmRemove(game); }
        @Override public void reloadLibrary() { reload(); }
        @Override public void pickCover(ToriiGame game) { ToriiHomeFragment.this.pickCover(game); }
        @Override public void applyPatch(ToriiGame game) { ToriiHomeFragment.this.pickPatch(game); }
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

    // ------------------------------------------------------------------ 列表

    private void reload() {
        if (manager == null) return;
        // 顺手把旧容器的配置纠正到当前档位（驱动/CPU/HUD），
        // 让老用户升级后不需要进设置页手动改
        for (Container c : manager.getContainers()) ToriiContainerProfile.ensure(c);
        applyGames();

        // パッケージ版安装器只认自己的默认路径（实测「学☆王」装进 C:\Lump of Sugar\…），
        // 这类目录不在 C:\Galgame 下，书架按约定扫不到。后台扫一遍 C 盘补登记，
        // 有新增才重建列表，避免每次刷新都重绘。
        if (discoverRunning) return;
        discoverRunning = true;
        final Context appContext = requireContext().getApplicationContext();
        executor.execute(() -> {
            int added = 0;
            int wineAdded = 0;
            boolean engines = false;
            try {
                for (Container c : manager.getContainers()) added += ToriiLibrary.autoDiscover(c);
                wineAdded = ToriiWineManager.importDroppedPacks(appContext);
                engines = ToriiEngineDetector.backfill(manager.getContainers());
            }
            catch (Throwable ignored) {
            }
            finally {
                discoverRunning = false;
            }
            if (added <= 0 && wineAdded <= 0 && !engines) return;

            final int found = added;
            final int wines = wineAdded;
            Activity activity = getActivity();
            if (activity == null) return;
            activity.runOnUiThread(() -> {
                if (getActivity() == null || manager == null) return;
                applyGames();
                if (found > 0) AppUtils.showToast(requireContext(), getString(R.string.torii_discover_added, found));
                if (wines > 0) AppUtils.showToast(requireContext(), getString(R.string.torii_wine_imported, wines));
            });
        });
    }

    /** 把当前容器里的游戏灌进界面状态。 */
    private void applyGames() {
        games.clear();
        games.addAll(ToriiLibrary.listAll(manager.getContainers()));
        host.getGames().setValue(new ArrayList<>(games));
    }

    private void launchGame(ToriiGame game) {
        android.util.Log.d("Torii", "launchGame: " + game);
        if (!game.isAvailable()) {
            android.util.Log.w("Torii", "game dir missing: " + game.dir());
            AppUtils.showToast(requireContext(), getString(R.string.torii_game_missing));
            return;
        }
        ToriiLibrary.markPlayed(game.container, game.title);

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

    private void pickLaunchExe(ToriiGame game) {
        executor.execute(() -> {
            // 手动挑启动文件：目录树里所有 exe 都列出来，不做任何过滤。
            // 光盘版要从 Setup.exe 起，工具和主程序也可能埋在 data/ system/ 这类目录里。
            final List<ToriiLibrary.ExeCandidate> candidates = ToriiLibrary.findAllExe(game.dir());
            Activity activity = getActivity();
            if (activity == null) return;
            activity.runOnUiThread(() -> {
                if (candidates.isEmpty()) {
                    AppUtils.showToast(requireContext(), getString(R.string.torii_no_exe));
                    return;
                }
                showExePicker(getString(R.string.torii_launch_exe), candidates, game.exeRel(), chosen -> {
                    if (ToriiLibrary.setLaunchExe(game.container, game, chosen)) {
                        AppUtils.showToast(requireContext(), getString(R.string.torii_launch_exe_done));
                        reload();
                    }
                });
            });
        });
    }

    /** 弹出 exe 单选列表。 */
    interface ExeChosen { void onChosen(String relativePath); }

    /** P0：给单个游戏选 wine；空串表示自动（引擎推荐 > 容器默认）。 */
    private void pickWineVersion(ToriiGame game) {
        Context context = requireContext();
        List<String> values = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        values.add("");
        labels.add(getString(R.string.torii_wine_auto));
        for (String id : ToriiWineManager.listInstalledWines(context)) {
            values.add(id);
            labels.add(ToriiWineManager.displayName(id));
        }
        int checked = 0;
        if (game.wineOverride != null && !game.wineOverride.isEmpty()) {
            int idx = values.indexOf(game.wineOverride);
            if (idx >= 0) checked = idx;
        }
        final int[] selected = {checked};
        new AlertDialog.Builder(context)
            .setTitle(getString(R.string.torii_wine_title))
            .setSingleChoiceItems(labels.toArray(new CharSequence[0]), checked, (dialog, which) -> selected[0] = which)
            .setPositiveButton(R.string.torii_ok, (dialog, which) -> {
                String chosen = values.get(selected[0]);
                try {
                    Shortcut shortcut = new Shortcut(game.container, game.shortcutFile);
                    shortcut.putExtra("toriiWine", chosen.isEmpty() ? null : chosen);
                    shortcut.saveData();
                }
                catch (Throwable e) {
                    android.util.Log.w("Torii", "write toriiWine failed: " + e);
                }
                AppUtils.showToast(context, getString(R.string.torii_wine_done));
                reload();
            })
            .setNegativeButton(R.string.torii_cancel, null)
            .show();
    }

    private void showExePicker(CharSequence title, List<ToriiLibrary.ExeCandidate> candidates,
                               String currentRel, ExeChosen callback) {
        Context context = requireContext();
        int checked = 0;
        CharSequence[] labels = new CharSequence[candidates.size()];
        for (int i = 0; i < candidates.size(); i++) {
            ToriiLibrary.ExeCandidate c = candidates.get(i);
            labels[i] = c.relativePath + "   (" + formatSize(c.size) + ")";
            if (c.relativePath.equals(currentRel)) checked = i;
        }
        final int[] selected = {checked};
        new AlertDialog.Builder(context)
            .setTitle(title)
            .setSingleChoiceItems(labels, checked, (dialog, which) -> selected[0] = which)
            .setPositiveButton(R.string.torii_ok, (dialog, which) -> {
                if (selected[0] >= 0 && selected[0] < candidates.size()) {
                    callback.onChosen(candidates.get(selected[0]).relativePath);
                }
            })
            .setNegativeButton(R.string.torii_cancel, null)
            .show();
    }

    // ------------------------------------------------------------------ 导入

    /** 导入入口：已有解压好的目录就选文件夹，手里是光盘镜像就选 ISO。 */
    private void askImportSource() {
        if (taskRunning) {
            AppUtils.showToast(requireContext(), getString(R.string.torii_busy));
            return;
        }
        new AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.torii_import))
            .setMessage(getString(R.string.torii_import_hint))
            .setPositiveButton(getString(R.string.torii_import_folder), (d, w) -> pickImportDirectory())
            .setNegativeButton(getString(R.string.torii_import_iso), (d, w) -> pickImportIso())
            .setNeutralButton(R.string.torii_cancel, null)
            .show();
    }

    private void pickImportIso() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try {
            startActivityForResult(Intent.createChooser(intent, getString(R.string.torii_import_iso)), REQ_IMPORT_ISO);
        }
        catch (Exception e) {
            AppUtils.showToast(requireContext(), getString(R.string.torii_no_file_picker));
        }
    }

    private void pickImportDirectory() {
        if (taskRunning) {
            AppUtils.showToast(requireContext(), getString(R.string.torii_busy));
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQ_IMPORT_DIR);
        }
        catch (Exception e) {
            AppUtils.showToast(requireContext(), getString(R.string.torii_no_file_picker));
        }
    }

    private void pickExportDirectory(ToriiGame game) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(Intent.createChooser(intent, getString(R.string.torii_export)), REQ_EXPORT_DIR);
            pendingExportGame = game;
        }
        catch (Exception e) {
            AppUtils.showToast(requireContext(), getString(R.string.torii_no_file_picker));
        }
    }

    private ToriiGame pendingExportGame;
    private ToriiGame pendingCoverGame;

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
        else if (requestCode == REQ_IMPORT_ISO) startIsoInstall(uri);
        else if (requestCode == REQ_PATCH_TREE && pendingPatchGame != null) startPatchFromTree(pendingPatchGame, uri);
        else if (requestCode == REQ_PATCH_ZIP && pendingPatchGame != null) startPatchFromZip(pendingPatchGame, uri);
    }

    // ------------------------------------------------------------------ 打补丁

    /** 补丁就是「把文件夹里的东西覆盖到游戏根目录」，选文件夹或 zip 都支持。 */
    private void pickPatch(ToriiGame game) {
        if (taskRunning) {
            AppUtils.showToast(requireContext(), getString(R.string.torii_busy));
            return;
        }
        pendingPatchGame = game;
        new AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.torii_patch))
            .setMessage(getString(R.string.torii_patch_hint))
            .setPositiveButton(getString(R.string.torii_import_folder), (d, w) -> pickPatchTree(game))
            .setNegativeButton("zip", (d, w) -> pickPatchZip(game))
            .setNeutralButton(R.string.torii_cancel, null)
            .show();
    }

    private void pickPatchTree(ToriiGame game) {
        pendingPatchGame = game;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQ_PATCH_TREE);
        }
        catch (Throwable t) {
            AppUtils.showToast(requireContext(), getString(R.string.torii_no_file_picker));
        }
    }

    private void pickPatchZip(ToriiGame game) {
        pendingPatchGame = game;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try {
            startActivityForResult(Intent.createChooser(intent, getString(R.string.torii_patch)), REQ_PATCH_ZIP);
        }
        catch (Throwable t) {
            AppUtils.showToast(requireContext(), getString(R.string.torii_no_file_picker));
        }
    }

    private void startPatchFromTree(ToriiGame game, Uri treeUri) {
        final File target = game.dir();
        if (!target.isDirectory()) {
            AppUtils.showToast(requireContext(), getString(R.string.torii_patch_failed, "no target"));
            return;
        }
        final Context appContext = requireContext().getApplicationContext();
        runPatch(game, target, progress -> {
            String path = com.winlator.core.FileUtils.getFilePathFromUri(treeUri);
            File real = path != null && !path.isEmpty() ? new File(path) : null;
            if (real != null && real.isDirectory()) return ToriiPatcher.applyDirectory(real, target, progress);
            return ToriiPatcher.applyTree(appContext, treeUri, target, progress);
        });
    }

    private void startPatchFromZip(ToriiGame game, Uri zipUri) {
        final File target = game.dir();
        if (!target.isDirectory()) {
            AppUtils.showToast(requireContext(), getString(R.string.torii_patch_failed, "no target"));
            return;
        }
        final Context appContext = requireContext().getApplicationContext();
        runPatch(game, target, progress -> {
            File tmp = new File(appContext.getCacheDir(), "torii_patch.zip");
            if (!copyUriToFile(appContext, zipUri, tmp)) return ToriiPatcher.Result.fail("read_failed");
            try {
                return ToriiPatcher.applyZip(tmp, target, progress);
            }
            finally {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        });
    }

    private interface PatchTask {
        ToriiPatcher.Result run(ToriiPatcher.Progress progress);
    }

    private void runPatch(ToriiGame game, File target, PatchTask task) {
        taskCancelled = false;
        taskRunning = true;
        showProgress(getString(R.string.torii_patch_applying, game.title));
        executor.execute(() -> {
            ToriiPatcher.Result result = task.run((rel, done, total, bytesDone, bytesTotal) -> {
                if (taskCancelled) return false;
                Activity activity = getActivity();
                if (activity != null) {
                    activity.runOnUiThread(() -> updateProgress(rel, done, total, bytesDone, bytesTotal, game.title));
                }
                return true;
            });

            Activity activity = getActivity();
            if (activity == null) return;
            taskRunning = false;
            activity.runOnUiThread(() -> {
                hideProgress();
                if (result.cancelled) {
                    AppUtils.showToast(requireContext(), getString(R.string.torii_cancel));
                }
                else if (result.error == null) {
                    AppUtils.showToast(requireContext(), getString(R.string.torii_patch_done, result.copied));
                }
                else if ("empty".equals(result.error)) {
                    AppUtils.showToast(requireContext(), getString(R.string.torii_patch_empty));
                }
                else {
                    AppUtils.showToast(requireContext(), getString(R.string.torii_patch_failed, result.error));
                }
            });
        });
    }

    private static boolean copyUriToFile(Context context, Uri uri, File dst) {
        try (java.io.InputStream in = context.getContentResolver().openInputStream(uri);
             java.io.FileOutputStream out = new java.io.FileOutputStream(dst)) {
            if (in == null) return false;
            byte[] buffer = new byte[8192];
            int len;
            while ((len = in.read(buffer)) > 0) out.write(buffer, 0, len);
            return true;
        }
        catch (Exception e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ ISO 一键安装

    /**
     * 把 .iso 解包成能直接玩的目录并登记。
     *
     * <p>ISO 必须能从真实路径读到：解包要随机访问（按扇区跳着读目录项、按偏移取文件），
     * SAF 的流式 Uri 做不到。{@code /sdcard} 下的文件一般都能还原成路径。
     */
    private void startIsoInstall(Uri isoUri) {
        String path = com.winlator.core.FileUtils.getFilePathFromUri(isoUri);
        if (path == null || path.isEmpty()) {
            AppUtils.showToast(requireContext(), getString(R.string.torii_iso_need_path));
            return;
        }
        final File iso = new File(path);
        if (!iso.isFile()) {
            AppUtils.showToast(requireContext(), getString(R.string.torii_iso_need_path));
            return;
        }
        final String title = ToriiIsoInstaller.titleFromIsoName(iso.getName());

        List<Container> containers = manager.getContainers();
        if (!containers.isEmpty()) {
            runIsoInstall(containers.get(0), iso, title);
            return;
        }
        showProgress(getString(R.string.torii_creating_container));
        manager.createContainerAsync(ToriiContainerProfile.defaultConfig(getString(R.string.torii_container_name)), created -> {
            hideProgress();
            if (created == null) {
                AppUtils.showToast(requireContext(), getString(R.string.torii_container_failed));
                return;
            }
            runIsoInstall(created, iso, title);
        });
    }

    private void runIsoInstall(Container container, File iso, String title) {
        taskCancelled = false;
        taskRunning = true;
        showProgress(getString(R.string.torii_iso_installing, title));
        Context appContext = requireContext().getApplicationContext();

        executor.execute(() -> {
            ToriiIsoInstaller.Result result = ToriiIsoInstaller.install(appContext, container, iso, title,
                (file, done, total, bytesDone, bytesTotal) -> {
                    if (taskCancelled) return false;
                    Activity activity = getActivity();
                    if (activity != null) {
                        activity.runOnUiThread(() -> updateProgress(file, done, total, bytesDone, bytesTotal, title));
                    }
                    return true;
                });

            Activity activity = getActivity();
            if (activity == null) return;
            taskRunning = false;
            activity.runOnUiThread(() -> {
                hideProgress();
                if (result.cancelled) {
                    AppUtils.showToast(requireContext(), getString(R.string.torii_cancel));
                }
                else if (result.ok) {
                    AppUtils.showToast(requireContext(), getString(R.string.torii_iso_done, title, result.exeRel));
                    reload();
                }
                else if ("bad_image".equals(result.error) || "empty_image".equals(result.error)) {
                    AppUtils.showToast(requireContext(), getString(R.string.torii_iso_not_found));
                }
                else if ("no_exe".equals(result.error)) {
                    AppUtils.showToast(requireContext(), getString(R.string.torii_no_exe));
                }
                else {
                    AppUtils.showToast(requireContext(), getString(R.string.torii_iso_failed, String.valueOf(result.error)));
                }
            });
        });
    }

    // ------------------------------------------------------------------ 自定义封面

    /** 让用户从系统相册 / 文件里挑一张图作为该游戏的封面。 */
    private void pickCover(ToriiGame game) {
        pendingCoverGame = game;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        try {
            startActivityForResult(intent, REQ_COVER);
        }
        catch (Throwable t) {
            AppUtils.showToast(requireContext(), getString(R.string.torii_no_file_picker));
        }
    }

    /** 把选中的图片居中裁成 3:4、缩放到 512×683，再写进容器图标目录并改写 .desktop。 */
    private void applyCover(ToriiGame game, Uri uri) {
        showProgress(getString(R.string.torii_cover_applying));
        Context appContext = requireContext().getApplicationContext();
        executor.execute(() -> {
            boolean ok = false;
            try {
                File tmp = new File(appContext.getCacheDir(), "torii_cover.png");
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
                    ok = ToriiLibrary.setCustomCover(game.container, game, tmp);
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
                        success ? R.string.torii_cover_done : R.string.torii_cover_failed));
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
        showProgress(getString(R.string.torii_scanning));
        Context appContext = requireContext().getApplicationContext();
        executor.execute(() -> {
            final ToriiImporter.Scan scan = ToriiImporter.scanTree(appContext, treeUri);
            Activity activity = getActivity();
            if (activity == null) return;
            activity.runOnUiThread(() -> {
                hideProgress();
                if (scan.isEmpty()) {
                    AppUtils.showToast(requireContext(), getString(R.string.torii_no_exe));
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
    private void askExeThenImport(final ToriiImporter.Scan scan, final Uri treeUri) {
        if (scan.candidates.isEmpty()) {
            AppUtils.showToast(requireContext(), getString(R.string.torii_no_exe));
            return;
        }
        ToriiLibrary.ExeCandidate chosen = scan.candidates.get(0);
        String title = scan.suggestedTitle == null || scan.suggestedTitle.isEmpty() ? "game" : scan.suggestedTitle;
        AppUtils.showToast(requireContext(), getString(R.string.torii_auto_exe, chosen.relativePath));
        ensureContainerThenImport(scan, treeUri, title, chosen.relativePath);
    }

    private void ensureContainerThenImport(ToriiImporter.Scan scan, Uri treeUri, String title, String exeRel) {
        List<Container> containers = manager.getContainers();
        if (!containers.isEmpty()) {
            runImport(containers.get(0), scan, treeUri, title, exeRel);
            return;
        }
        // 还没有任何容器：建一个默认的
        showProgress(getString(R.string.torii_creating_container));
        manager.createContainerAsync(ToriiContainerProfile.defaultConfig(getString(R.string.torii_container_name)), created -> {
            hideProgress();
            if (created == null) {
                AppUtils.showToast(requireContext(), getString(R.string.torii_container_failed));
                return;
            }
            runImport(created, scan, treeUri, title, exeRel);
        });
    }

    private void runImport(Container container, ToriiImporter.Scan scan, Uri treeUri, String title, String exeRel) {
        taskCancelled = false;
        taskRunning = true;
        showProgress(getString(R.string.torii_importing, title));
        Context appContext = requireContext().getApplicationContext();

        executor.execute(() -> {
            ToriiImporter.Result result = ToriiImporter.install(appContext, container, scan.directory, treeUri,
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
                    AppUtils.showToast(requireContext(), getString(R.string.torii_import_done, title));
                    reload();
                }
                else if (result.cancelled) {
                    AppUtils.showToast(requireContext(), getString(R.string.torii_cancelled));
                }
                else {
                    AppUtils.showToast(requireContext(), getString(R.string.torii_import_failed) + " " + result.message);
                }
            });
        });
    }

    // ------------------------------------------------------------------ 导出

    private void startExport(ToriiGame game, Uri treeUri) {
        final ToriiGame target = game;
        pendingExportGame = null;
        taskCancelled = false;
        taskRunning = true;
        showProgress(getString(R.string.torii_exporting, target.title));
        Context appContext = requireContext().getApplicationContext();

        executor.execute(() -> {
            ToriiExporter.Result result = ToriiExporter.exportToTree(appContext, target.dir(), treeUri,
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
                if (result.ok) AppUtils.showToast(requireContext(), getString(R.string.torii_export_done, target.title));
                else if (result.cancelled) AppUtils.showToast(requireContext(), getString(R.string.torii_cancelled));
                else AppUtils.showToast(requireContext(), getString(R.string.torii_export_failed));
            });
        });
    }

    // ------------------------------------------------------------------ 改名 / 删除

    private void confirmRemove(ToriiGame game) {
        final boolean[] deleteFiles = {true};
        new AlertDialog.Builder(requireContext())
            .setTitle(game.title)
            .setMultiChoiceItems(new CharSequence[]{getString(R.string.torii_remove_files)},
                new boolean[]{true}, (d, which, checked) -> deleteFiles[0] = checked)
            .setPositiveButton(R.string.torii_remove, (d, w) -> {
                ToriiLibrary.remove(game.container, game, deleteFiles[0]);
                reload();
            })
            .setNegativeButton(R.string.torii_cancel, null)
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
