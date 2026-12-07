package com.winlator.xenvironment.components;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Process;

import androidx.preference.PreferenceManager;

import com.winlator.box64.Box64Preset;
import com.winlator.box64.Box64PresetManager;
import com.winlator.core.AppUtils;
import com.winlator.core.Callback;
import com.winlator.core.DefaultVersion;
import com.winlator.core.EnvVars;
import com.winlator.core.FileUtils;
import com.winlator.core.GeneralComponents;
import com.winlator.core.GuestProcessControl;
import com.winlator.core.LocaleHelper;
import com.winlator.core.PatchUtils;
import com.winlator.core.ProcessHelper;
import com.winlator.widget.LogView;
import com.winlator.xconnector.UnixSocketConfig;
import com.winlator.xenvironment.EnvironmentComponent;
import com.winlator.xenvironment.RootFS;

import java.io.File;
import java.util.List;

public class GuestProgramLauncherComponent extends EnvironmentComponent {
    private String guestExecutable;
    private static int pid = -1;
    private EnvVars envVars;
    private String box64Preset = Box64Preset.CONSERVATIVE;
    private String box64Version = DefaultVersion.BOX64;
    private Callback<Integer> terminationCallback;
    private static final Object lock = new Object();

    @Override
    public void start() {
        synchronized (lock) {
            stop();
            extractBox64File();
            copyDefaultBox64RCFile();
            pid = execGuestProgram();
        }
    }

    @Override
    public void stop() {
        synchronized (lock) {
            if (pid != -1) {
                Process.killProcess(pid);
                pid = -1;
            }
        }
    }

    public Callback<Integer> getTerminationCallback() {
        return terminationCallback;
    }

    public void setTerminationCallback(Callback<Integer> terminationCallback) {
        this.terminationCallback = terminationCallback;
    }

    public String getGuestExecutable() {
        return guestExecutable;
    }

    public void setGuestExecutable(String guestExecutable) {
        this.guestExecutable = guestExecutable;
    }

    public EnvVars getEnvVars() {
        return envVars;
    }

    public void setEnvVars(EnvVars envVars) {
        this.envVars = envVars;
    }

    public String getBox64Preset() {
        return box64Preset;
    }

    public void setBox64Preset(String box64Preset) {
        this.box64Preset = box64Preset;
    }

    public String getBox64Version() {
        return box64Version;
    }

    public void setBox64Version(String box64Version) {
        this.box64Version = box64Version;
    }

    private int execGuestProgram() {
        RootFS rootFS = environment.getRootFS();
        File rootDir = rootFS.getRootDir();
        
        String winePath = rootFS.getWinePath();
        boolean isArm64ec = winePath != null ? winePath.contains("arm64ec") : false;

        EnvVars envVars = new EnvVars();
        addBox64EnvVars(envVars);
        LocaleHelper.setEnvVars(envVars);

        envVars.put("HOME", rootDir+RootFS.HOME_PATH);
        envVars.put("USER", RootFS.USER);
        envVars.put("TMPDIR", rootDir+"/tmp");
        envVars.put("DISPLAY", ":0");
        envVars.put("PATH", rootDir+rootFS.getWinePath()+"/bin:"+rootDir+"/usr/local/bin:"+rootDir+"/usr/bin");
        if (isArm64ec) {
            envVars.put("LD_LIBRARY_PATH", rootDir + winePath + "/lib/wine/aarch64-unix:" + rootDir + "/usr/lib");
            envVars.put("HODLL", "libwow64fex.dll");
        } else {
            envVars.put("LD_LIBRARY_PATH", rootFS.getLibDir().getPath());
        }
        envVars.put("BOX64_LD_LIBRARY_PATH", rootDir+"/lib/x86_64-linux-gnu");
        envVars.put("ANDROID_SYSVSHM_SERVER", rootDir+UnixSocketConfig.SYSVSHM_SERVER_PATH);
        envVars.put("WINE_HOST_XDG_CURRENT_DESKTOP", "1");//新版wine桌面创建快捷方式需要这个

        if (this.envVars != null) envVars.putAll(this.envVars);

        File shmDir = new File(rootDir, "/tmp/shm");
        if (!shmDir.isDirectory()) shmDir.mkdirs();

        String command;
        if (isArm64ec) {
            command = rootDir + winePath + "/bin/" + guestExecutable;
        } else {
            command = rootDir + "/usr/local/bin/box64 " + rootDir + winePath + "/bin/" + guestExecutable;
        }
        
        ensureExecutable(new File(rootDir, "/usr/local/bin/box64"));
        ensureExecutable(new File(rootDir, winePath + "/bin/wine"));
        // rootfs 里内嵌的宿主路径（box64 的 PT_INTERP 等）必须指向本包名，否则 exec 直接 EACCES。
        PatchUtils.ensureAliasSymlink(environment.getContext().getDataDir());
        PatchUtils.repairRootfs(rootDir);
        return ProcessHelper.exec(command, envVars, rootDir, (status) -> {
            synchronized (lock) {
                pid = -1;
            }
            if (terminationCallback != null) terminationCallback.call(status);
        });
    }

    /**
     * 执行前确认二进制带 x 位。
     *
     * <p>解压器写文件后都会 chmod 0771，但 rootfs 也可能由升级、恢复容器或手工拷贝铺进来：
     * 权限一丢，ProcessBuilder 只会抛一句 "error=13, Permission denied"，容器就永远停在
     * 「正在启动容器」。这里缺 x 位就补上再执行。
     */
    private static void ensureExecutable(File file) {
        try {
            android.system.StructStat stat = android.system.Os.stat(file.getAbsolutePath());
            boolean executable = (stat.st_mode & android.system.OsConstants.S_IXUSR) != 0;
            if (!executable || !file.canExecute()) FileUtils.chmod(file, 0771);
        }
        catch (Throwable ignored) {
            FileUtils.chmod(file, 0771);
        }
    }

    private void extractBox64File() {
        Context context = environment.getContext();
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(context);
        String currentBox64Version = preferences.getString("current_box64_version", "");

        if (!box64Version.equals(currentBox64Version)) {
            GeneralComponents.extractFile(GeneralComponents.Type.BOX64, context, box64Version, DefaultVersion.BOX64);
            preferences.edit().putString("current_box64_version", box64Version).apply();
        }
    }

    private void copyDefaultBox64RCFile() {
        Context context = environment.getContext();
        RootFS rootFS = environment.getRootFS();
        FileUtils.copy(context, "box64/default.box64rc", new File(rootFS.getRootDir(), "/etc/config.box64rc"));
    }

    private void addBox64EnvVars(EnvVars envVars) {
        Context context = environment.getContext();
        RootFS rootFS = environment.getRootFS();
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(context);
        int box64Logs = preferences.getInt("box64_logs", 0);
        boolean saveToFile = preferences.getBoolean("save_logs_to_file", false);

        envVars.put("BOX64_NOBANNER", box64Logs >= 1 ? "0" : "1");
        envVars.put("BOX64_DYNAREC", "1");
        envVars.put("BOX64_DYNACACHE", "0");

        if (box64Logs >= 1) {
            envVars.put("BOX64_LOG", "1");
            envVars.put("BOX64_DYNAREC_MISSING", "1");

            if (box64Logs == 2) {
                envVars.put("BOX64_SHOWSEGV", "1");
                envVars.put("BOX64_DLSYM_ERROR", "1");
                envVars.put("BOX64_TRACE_FILE", "stderr");

                if (saveToFile) {
                    File parent = (new File(preferences.getString("log_file", LogView.getLogFile().getPath()))).getParentFile();
                    if (parent != null && parent.isDirectory()) {
                        File traceDir = new File(parent, "trace");
                        if (!traceDir.isDirectory()) traceDir.mkdirs();
                        FileUtils.clear(traceDir);

                        envVars.put("BOX64_TRACE_FILE", traceDir+"/box64-%pid.txt");
                    }
                }
            }
        }

        envVars.putAll(Box64PresetManager.getEnvVars(context, box64Preset));

        File box64RCFile = new File(rootFS.getRootDir(), "/etc/config.box64rc");
        envVars.put("BOX64_RCFILE", box64RCFile.getPath());
    }

    @Override
    public void onPause() {
        Context context = environment.getContext();
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(context);
        // 默认不暂停。GalGame 的进度只在内存里、绝大多数没有自动存档，任何一次「停住之后
        // 没被拉回来」都是整段剧情白玩。只有用户显式打开「切到后台暂停容器」才走 SIGSTOP。
        if (!preferences.getBoolean("pause_on_background", false)) return;

        synchronized (lock) {
            if (pid == -1) return;
            GuestProcessControl.suspendAll();
        }
    }

    @Override
    public void onResume() {
        synchronized (lock) {
            if (pid == -1) return;
            // 恢复时不看进程状态：SIGCONT 对运行中的进程是无害空操作，
            // 而漏掉任何一个被 SIGSTOP 的进程，容器就会永久停在那一帧上。
            GuestProcessControl.resumeAll();
        }
        // 补两轮：暂停期间新起的子进程、正在状态切换中的进程，第一轮扫不到。
        AppUtils.runDelayed(GuestProcessControl::resumeAll, 800);
        AppUtils.runDelayed(GuestProcessControl::resumeAll, 2500);
    }
}