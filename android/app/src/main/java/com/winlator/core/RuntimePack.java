package com.winlator.core;

import android.content.Context;
import android.util.Log;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 运行环境包（runtime pack）。
 *
 * <p>安装包里那两百多 MB 的 {@code *.tzst} / {@code *.sf2} 在版本之间几乎不变，却因为住在 APK 里，
 * 每次更新都得整包重下 —— 而 APK 的 v2 签名覆盖整个文件，字节级差分在 Android 上根本走不通
 * （改一个字节签名就失效，重签需要私钥）。唯一的出路是把它们搬出安装包：
 *
 * <ol>
 *   <li>完整版安装包首次启动时，后台把这些资源复制到 App 私有目录（{@link #exportFromAssets}）；</li>
 *   <li>之后所有解压都优先读这份副本（{@link #open}），读不到再回落到 APK 里的 assets；</li>
 *   <li>下一次发布只带代码（gradle {@code -PtoriiCodeOnly}），安装包回到十几 MB。</li>
 * </ol>
 *
 * <p>所有方法都必须「拿不到就当作没有」：导出失败、副本残缺、目录被清空，都只能退回 assets，
 * 绝不能让启动路径抛异常。目录放在外部私有目录（{@code Android/data/<包名>/files/runtime}），
 * API 26+ 不需要任何权限。
 */
public final class RuntimePack {
    private static final String TAG = "ToriiRuntime";
    private static final String DIR_NAME = "runtime";
    private static final String MARKER_NAME = ".ready";
    /** 缺了它一定不能算就绪：rootfs 是所有容器的基础。 */
    private static final String CORE_ASSET = "rootfs.tzst";
    private static final String[] RUNTIME_EXTENSIONS = {".tzst", ".sf2"};

    private RuntimePack() {}

    public static File getDir(Context context) {
        File external = context.getExternalFilesDir(null);
        File base = external != null ? external : context.getFilesDir();
        return new File(base, DIR_NAME);
    }

    /** 运行环境包是否已经完整导出。 */
    public static boolean isReady(Context context) {
        File dir = getDir(context);
        return new File(dir, MARKER_NAME).isFile() && new File(dir, CORE_ASSET).isFile();
    }

    public static boolean has(Context context, String assetPath) {
        if (assetPath == null) return false;
        File file = new File(getDir(context), assetPath);
        return file.isFile() && file.length() > 0;
    }

    /**
     * 优先从运行环境包读；包里有就返回流，没有则返回 {@code null}，由调用方回落到 assets。
     * 只接管运行环境类资源（{@code .tzst} / {@code .sf2}），其它资源照旧走 assets。
     */
    public static InputStream open(Context context, String assetPath) {
        if (!isRuntimeAsset(assetPath)) return null;
        File file = new File(getDir(context), assetPath);
        if (!file.isFile() || file.length() == 0) return null;
        try {
            return new BufferedInputStream(new FileInputStream(file), StreamUtils.BUFFER_SIZE);
        }
        catch (IOException e) {
            return null;
        }
    }

    /**
     * 把安装包里的运行环境复制一份到私有目录。幂等：已经就绪直接返回 true，
     * 中途中断（进程被杀、存储满）下次启动会继续补，没复制完不写标记文件。
     *
     * @return true 表示运行环境已就绪
     */
    public static boolean exportFromAssets(Context context) {
        if (isReady(context)) return true;

        File dir = getDir(context);
        if (!dir.isDirectory() && !dir.mkdirs()) return false;

        int copied;
        try {
            copied = exportTree(context, dir);
        }
        catch (Throwable t) {
            Log.w(TAG, "导出运行环境失败", t);
            return false;
        }

        if (copied == 0 && !new File(dir, CORE_ASSET).isFile()) return false;
        if (!new File(dir, CORE_ASSET).isFile()) return false;

        FileUtils.write(new File(dir, MARKER_NAME), new byte[]{1});
        Log.i(TAG, "运行环境已导出（本次复制 " + copied + " 个文件）");
        return true;
    }

    /**
     * 安装下载下来的运行环境包（zip，条目名与 assets 内相对路径一致）。
     * 逐个 `.part` 写完再 rename，中途失败不会留下半个文件；全部就绪后才写标记。
     *
     * @param onProgress 可选进度回调（0~100），在调用线程上回调
     */
    public static boolean installFromZip(Context context, File zipFile, PercentCallback onProgress) {
        if (zipFile == null || !zipFile.isFile()) return false;

        File dir = getDir(context);
        if (!dir.isDirectory() && !dir.mkdirs()) return false;

        final long total = Math.max(1L, zipFile.length());
        long written = 0;
        int installed = 0;

        try (ZipInputStream inStream = new ZipInputStream(new BufferedInputStream(new FileInputStream(zipFile), StreamUtils.BUFFER_SIZE))) {
            ZipEntry entry;
            byte[] buffer = new byte[StreamUtils.BUFFER_SIZE];
            while ((entry = inStream.getNextEntry()) != null) {
                String name = entry.getName();
                if (entry.isDirectory() || !isRuntimeAsset(name)) continue;
                if (name.startsWith("/") || name.contains("..")) continue;

                File destination = new File(dir, name);
                File parent = destination.getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) continue;

                File temp = new File(parent, destination.getName() + ".part");
                try (FileOutputStream outStream = new FileOutputStream(temp)) {
                    int length;
                    while ((length = inStream.read(buffer)) > 0) outStream.write(buffer, 0, length);
                }
                if (!temp.renameTo(destination)) {
                    temp.delete();
                    continue;
                }
                installed++;
                written += Math.max(1, entry.getCompressedSize());
                if (onProgress != null) onProgress.onPercent((int)Math.min(99L, written * 100L / total));
            }
        }
        catch (IOException e) {
            Log.w(TAG, "安装运行环境失败", e);
            return false;
        }

        if (installed == 0 || !new File(dir, CORE_ASSET).isFile()) return false;
        FileUtils.write(new File(dir, MARKER_NAME), new byte[]{1});
        if (onProgress != null) onProgress.onPercent(100);
        Log.i(TAG, "运行环境已从下载包安装（" + installed + " 个文件）");
        return true;
    }

    public interface PercentCallback {
        void onPercent(int percent);
    }

    /** 打包内资源只有两级：{@code name} 与 {@code folder/name}。 */
    private static int exportTree(Context context, File dir) throws IOException {
        String[] rootChildren = context.getAssets().list("");
        if (rootChildren == null) return 0;

        int copied = 0;
        for (String child : rootChildren) {
            if (isRuntimeAsset(child)) {
                if (copyAsset(context, child, new File(dir, child))) copied++;
                continue;
            }

            String[] grandChildren = context.getAssets().list(child);
            if (grandChildren == null) continue;
            for (String grandChild : grandChildren) {
                String assetPath = child + "/" + grandChild;
                if (!isRuntimeAsset(assetPath)) continue;
                if (copyAsset(context, assetPath, new File(dir, assetPath))) copied++;
            }
        }
        return copied;
    }

    private static boolean copyAsset(Context context, String assetPath, File destination) {
        if (destination.isFile() && destination.length() > 0) return false;

        File parent = destination.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) return false;

        File temp = new File(parent, destination.getName() + ".part");
        try (InputStream inStream = context.getAssets().open(assetPath);
             FileOutputStream outStream = new FileOutputStream(temp)) {
            byte[] buffer = new byte[StreamUtils.BUFFER_SIZE];
            int length;
            while ((length = inStream.read(buffer)) > 0) outStream.write(buffer, 0, length);
            outStream.getFD().sync();
        }
        catch (IOException e) {
            // 单个文件失败（例如存储已满）不打断整体流程，下次启动继续
            temp.delete();
            return false;
        }

        if (!temp.renameTo(destination)) {
            temp.delete();
            return false;
        }
        return true;
    }

    private static boolean isRuntimeAsset(String assetPath) {
        if (assetPath == null || assetPath.isEmpty()) return false;
        for (String extension : RUNTIME_EXTENSIONS) {
            if (assetPath.endsWith(extension)) return true;
        }
        return false;
    }
}
