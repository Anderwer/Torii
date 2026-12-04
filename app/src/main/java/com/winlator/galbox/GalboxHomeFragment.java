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
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.winlator.R;
import com.winlator.XServerDisplayActivity;
import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.core.AppUtils;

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

    private RecyclerView recyclerView;
    private View emptyView;
    private View progressPanel;
    private TextView progressLabel;
    private ProgressBar progressBar;
    private TextView cancelButton;

    private CardAdapter adapter;
    private ContainerManager manager;
    private final List<GalboxGame> games = new ArrayList<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    /** 正在进行的任务是否已被取消。 */
    private volatile boolean taskCancelled;
    private volatile boolean taskRunning;

    /** 导入过程中待确认的目标。 */
    private GalboxImporter.Scan pendingScan;
    private final List<Container> pendingContainers = new ArrayList<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.galbox_home_fragment, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Context context = requireContext();
        manager = new ContainerManager(context);

        recyclerView = view.findViewById(R.id.RVGames);
        emptyView = view.findViewById(R.id.LLEmpty);
        progressPanel = view.findViewById(R.id.LLProgress);
        progressLabel = view.findViewById(R.id.TVProgressLabel);
        progressBar = view.findViewById(R.id.PBProgress);
        cancelButton = view.findViewById(R.id.BTCancelTask);

        adapter = new CardAdapter();
        recyclerView.setLayoutManager(new GridLayoutManager(context, computeSpanCount()));
        recyclerView.setAdapter(adapter);

        View.OnClickListener importClick = v -> pickImportDirectory();
        view.findViewById(R.id.BTImport).setOnClickListener(importClick);
        view.findViewById(R.id.BTImportEmpty).setOnClickListener(importClick);
        cancelButton.setOnClickListener(v -> {
            taskCancelled = true;
            progressLabel.setText(R.string.galbox_cancelling);
        });

        reload();
    }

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
        games.clear();
        games.addAll(GalboxLibrary.listAll(manager.getContainers()));
        adapter.notifyDataSetChanged();
        emptyView.setVisibility(games.isEmpty() ? View.VISIBLE : View.GONE);
        recyclerView.setVisibility(games.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void launchGame(GalboxGame game) {
        android.util.Log.d("Galbox", "launchGame: " + game);
        if (!game.isAvailable()) {
            android.util.Log.w("Galbox", "game dir missing: " + game.dir());
            AppUtils.showToast(requireContext(), getString(R.string.galbox_game_missing));
            return;
        }
        GalboxLibrary.markPlayed(game.container, game.title);

        try {
            Intent intent = new Intent(requireActivity(), XServerDisplayActivity.class);
            intent.putExtra("container_id", game.container.id);
            intent.putExtra("shortcut_path", game.shortcutPath());
            android.util.Log.d("Galbox", "startActivity container=" + game.container.id + " shortcut=" + game.shortcutPath());
            startActivity(intent);
        }
        catch (Throwable t) {
            android.util.Log.e("Galbox", "launch failed", t);
            AppUtils.showToast(requireContext(), "启动失败: " + t);
        }
    }

    private void showGameMenu(View anchor, GalboxGame game) {
        PopupMenu menu = new PopupMenu(requireContext(), anchor);
        menu.getMenu().add(0, 1, 0, R.string.galbox_launch_exe);
        menu.getMenu().add(0, 2, 1, R.string.galbox_export);
        menu.getMenu().add(0, 3, 2, R.string.galbox_rename);
        menu.getMenu().add(0, 4, 3, R.string.galbox_remove);
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: pickLaunchExe(game); return true;
                case 2: pickExportDirectory(game); return true;
                case 3: renameGame(game); return true;
                case 4: confirmRemove(game); return true;
            }
            return false;
        });
        menu.show();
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

    private void askExeThenImport(final GalboxImporter.Scan scan, final Uri treeUri) {
        List<GalboxLibrary.ExeCandidate> candidates = scan.candidates;
        CharSequence[] labels = new CharSequence[candidates.size()];
        for (int i = 0; i < candidates.size(); i++) {
            GalboxLibrary.ExeCandidate c = candidates.get(i);
            labels[i] = c.relativePath + "   (" + formatSize(c.size) + ")";
        }
        final int[] selected = {0};
        String title = scan.suggestedTitle == null || scan.suggestedTitle.isEmpty() ? "game" : scan.suggestedTitle;

        new AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.galbox_pick_exe_title, title))
            .setSingleChoiceItems(labels, 0, (dialog, which) -> selected[0] = which)
            .setPositiveButton(R.string.galbox_import_start, (dialog, which) -> {
                GalboxLibrary.ExeCandidate chosen = candidates.get(selected[0]);
                ensureContainerThenImport(scan, treeUri, title, chosen.relativePath);
            })
            .setNegativeButton(R.string.galbox_cancel, null)
            .show();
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
        input.setText(game.title);
        new AlertDialog.Builder(requireContext())
            .setTitle(R.string.galbox_rename)
            .setView(input)
            .setPositiveButton(R.string.galbox_ok, (d, w) -> {
                if (GalboxLibrary.rename(game.container, game, input.getText().toString())) reload();
                else AppUtils.showToast(requireContext(), getString(R.string.galbox_rename_failed));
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
        progressPanel.setVisibility(View.VISIBLE);
        progressLabel.setText(label);
        progressBar.setProgress(0);
        cancelButton.setVisibility(View.VISIBLE);
    }

    private void hideProgress() {
        progressPanel.setVisibility(View.GONE);
    }

    private void updateProgress(String file, int done, int total, long bytesDone, long bytesTotal, String title) {
        if (progressPanel.getVisibility() != View.VISIBLE) return;
        progressLabel.setText(file);
        if (bytesTotal > 0) {
            progressBar.setProgress((int) (bytesDone * 1000 / bytesTotal));
        }
        else if (total > 0) {
            progressBar.setProgress(done * 1000 / total);
        }
    }

    private String formatSize(long bytes) {
        if (bytes >= 1024L * 1024 * 1024) return String.format(java.util.Locale.ROOT, "%.1f GB", bytes / 1073741824.0);
        if (bytes >= 1024L * 1024) return String.format(java.util.Locale.ROOT, "%.0f MB", bytes / 1048576.0);
        if (bytes >= 1024) return String.format(java.util.Locale.ROOT, "%.0f KB", bytes / 1024.0);
        return bytes + " B";
    }

    // ------------------------------------------------------------------ 适配器

    private class CardAdapter extends RecyclerView.Adapter<CardAdapter.Holder> {

        class Holder extends RecyclerView.ViewHolder {
            final ImageView cover;
            final TextView placeholder;
            final TextView title;
            final TextView sub;
            final ImageView menu;

            Holder(View view) {
                super(view);
                cover = view.findViewById(R.id.IVCover);
                placeholder = view.findViewById(R.id.TVCoverPlaceholder);
                title = view.findViewById(R.id.TVTitle);
                sub = view.findViewById(R.id.TVSub);
                menu = view.findViewById(R.id.BTMenu);
            }
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.galbox_game_card, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            final GalboxGame game = games.get(position);
            holder.title.setText(game.title);

            if (game.icon != null) {
                holder.cover.setImageBitmap(game.icon);
                holder.cover.setVisibility(View.VISIBLE);
                holder.placeholder.setVisibility(View.GONE);
            }
            else {
                holder.cover.setVisibility(View.GONE);
                holder.placeholder.setVisibility(View.VISIBLE);
                holder.placeholder.setText(game.title.isEmpty() ? "?" : game.title.substring(0, 1));
            }

            String exe = game.exeRel();
            holder.sub.setText(exe.isEmpty() ? game.container.getName() : exe);

            // FLCard 自己声明了 clickable，监听必须挂在它身上，否则事件被它吞掉
            View card = holder.itemView.findViewById(R.id.FLCard);
            View.OnClickListener launch = v -> launchGame(game);
            card.setOnClickListener(launch);
            holder.cover.setOnClickListener(launch);
            holder.placeholder.setOnClickListener(launch);
            holder.title.setOnClickListener(launch);
            holder.menu.setOnClickListener(v -> showGameMenu(v, game));
        }

        @Override
        public int getItemCount() {
            return games.size();
        }
    }
}