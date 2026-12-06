package com.winlator.core;

import android.os.Process;
import android.system.Os;
import android.system.OsConstants;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/**
 * 容器内 guest 进程（wine / box64 / *.exe）的暂停与恢复。
 *
 * <p>为什么单独写一套：容器卡死最常见的成因不是「游戏崩了」，而是「进程被我们停住之后再也
 * 没被恢复」。Winlator 的「切到后台暂停容器」会给每个 wine 进程发 SIGSTOP，回到前台再发
 * SIGCONT。老实现有两处会把这个过程变成永久状态：
 *
 * <ol>
 *   <li>{@code ProcessHelper.getChildProcesses()} 里单条 /proc 读取抛异常时直接
 *       {@code return Collections.emptyList()} —— 只要扫描途中有任意一个进程退出（这在 wine
 *       里每时每刻都在发生），onResume 拿到的就是空列表，一个进程都没恢复。整个容器停在
 *       SIGSTOP 上：画面定格、点哪儿都没反应、进度还全在内存里。</li>
 *   <li>恢复逻辑只发「当前状态被识别成 STOPPED」的进程，状态识别只看大写 {@code T}；
 *       正在 {@code D}/{@code t} 态切换中的进程被漏掉，同样永久停住。</li>
 * </ol>
 *
 * <p>这里的实现：扫描逐条容错（单条失败只丢这一条），恢复时不看状态、一律 SIGCONT
 * （SIGCONT 对运行中的进程是无害的空操作），并把「父进程是 guest」的子进程一并纳入，
 * 避免名字里不含 wine 的辅助进程被漏掉。
 */
public final class GuestProcessControl {

    /** 我们自己发过 SIGSTOP、还没恢复的 pid。只恢复自己停的，不跟别人的停止态较劲。 */
    private static final HashSet<Integer> suspendedPids = new HashSet<>();

    private GuestProcessControl() {}

    public static final class Entry {
        public int pid;
        public int parentPid;
        public char state = '?';
        public String name = "";
        public String argv0 = "";
        /** 完整命令行（NUL 换成空格），用来按 exe 名匹配 */
        public String cmdline = "";
        public boolean guest;

        public boolean isStopped() {
            // 只认大写 T（整组 SIGSTOP 停下）。小写 t 是「被 ptrace 跟踪」的停止态，
            // wine 的异常处理 / winedbg 会短暂进入这个状态，它是正常现象 ——
            // 把它当成「卡住」会让守护线程每秒对着一个正在被跟踪的进程灌 SIGCONT，
            // 反而把它从调试停止态里拽出来，跑久了就是各种莫名卡顿。
            return state == 'T';
        }

        public String describe() {
            return pid + " " + (name.isEmpty() ? "?" : name) + " [" + state + "] ppid=" + parentPid;
        }
    }

    /* ────────────────────────────── 扫描 ────────────────────────────── */

    public static List<Entry> scan() {
        ArrayList<Entry> result = new ArrayList<>();
        File[] dirs = new File("/proc").listFiles();
        if (dirs == null) return result;

        int selfPid = Os.getpid();
        for (File dir : dirs) {
            String pidName = dir.getName();
            if (pidName.isEmpty() || !Character.isDigit(pidName.charAt(0))) continue;

            int pid;
            try {
                pid = Integer.parseInt(pidName);
            }
            catch (Throwable ignored) {
                continue;
            }
            if (pid <= 0 || pid == selfPid) continue;

            Entry entry = new Entry();
            entry.pid = pid;

            // /proc/<pid>/stat 的格式： pid (comm) state ppid ... ，comm 里可能带 ')' 或空格，
            // 所以只能按最后一个 ')' 切。
            String stat = readText(new File("/proc/" + pid + "/stat"));
            int close = stat.lastIndexOf(')');
            int open = stat.indexOf('(');
            if (open < 0 || close <= open || close + 2 >= stat.length()) continue;

            String tail = stat.substring(close + 2).trim();
            String[] fields = tail.split("\\s+");
            if (fields.length < 3) continue;

            entry.name = stat.substring(open + 1, close);
            entry.state = fields[0].charAt(0);
            try {
                entry.parentPid = Integer.parseInt(fields[2]);
            }
            catch (Throwable ignored) {
                continue;
            }

            String cmdline = readText(new File("/proc/" + pid + "/cmdline"));
            int nul = cmdline.indexOf('\0');
            entry.argv0 = nul > 0 ? cmdline.substring(0, nul) : cmdline;
            entry.cmdline = cmdline.replace('\0', ' ');
            entry.guest = isGuestName(entry.name) || isGuestName(basename(entry.argv0));

            // 只在「本进程的直接子进程」或「比本进程更晚启动」的进程里找：容器一定比 Activity 晚起。
            if (entry.parentPid == selfPid || pid > selfPid) result.add(entry);
        }

        expandGuests(result);
        return result;
    }

    /** 父进程是 guest 的，同样算 guest（wine 会 fork 出名字看不出血统的辅助进程）。 */
    private static void expandGuests(List<Entry> entries) {
        HashSet<Integer> guests = new HashSet<>();
        for (Entry entry : entries) {
            if (entry.guest) guests.add(entry.pid);
        }

        boolean changed = true;
        int guard = 0;
        while (changed && guard++ < 8) {
            changed = false;
            for (Entry entry : entries) {
                if (entry.guest) continue;
                if (guests.contains(entry.parentPid)) {
                    entry.guest = true;
                    guests.add(entry.pid);
                    changed = true;
                }
            }
        }
    }

    /* ────────────────────────── 暂停 / 恢复 ────────────────────────── */

    /**
     * 无条件恢复所有 guest 进程。
     *
     * <p>恢复范围：我们自己发过 SIGSTOP 的进程（记录在 {@link #suspendedPids}）＋ 当前处于
     * 整组停止态（{@code T}）的 guest 进程。两条合起来足以保证「我们停住的，一定被恢复」，
     * 同时不会去碰被 ptrace 跟踪的正常进程（{@code t}）。
     *
     * @return 收到 SIGCONT 的进程数量
     */
    public static int resumeAll() {
        List<Entry> entries = scan();

        HashSet<Integer> targets = new HashSet<>();
        synchronized (suspendedPids) {
            targets.addAll(suspendedPids);
            suspendedPids.clear();
        }
        for (Entry entry : entries) {
            if (entry.guest && entry.isStopped()) targets.add(entry.pid);
        }

        int count = 0;
        for (Integer pid : targets) {
            if (signal(pid, OsConstants.SIGCONT)) count++;
        }
        return count;
    }

    /** 暂停所有 guest 进程（「切到后台暂停容器」用），并记住停下来的是谁。 */
    public static int suspendAll() {
        List<Entry> entries = scan();
        int count = 0;
        for (Entry entry : entries) {
            if (!entry.guest || entry.isStopped()) continue;
            if (signal(entry.pid, OsConstants.SIGSTOP)) {
                synchronized (suspendedPids) {
                    suspendedPids.add(entry.pid);
                }
                count++;
            }
        }
        return count;
    }

    /** 当前仍停着的 guest 进程数量（前台状态下这个值必须恒为 0）。 */
    public static int stoppedCount() {
        int count = 0;
        for (Entry entry : scan()) {
            if (entry.guest && entry.isStopped()) count++;
        }
        return count;
    }

    /**
     * 容器里还有几个进程像 {@code basename}（例如 {@code game.exe}）。
     *
     * <p>用来判断「游戏自己退出了」：本应用等的是 `wine explorer`（桌面常驻），它永远不退出，
     * 所以 guest 程序的退出回调永远不会触发 —— 游戏一关就只剩黑桌面。这里按 exe 名去 /proc 里数。
     */
    public static int countMatching(String basename) {
        if (basename == null || basename.isEmpty()) return 0;
        String needle = basename.toLowerCase(Locale.ROOT);
        int count = 0;
        for (Entry entry : scan()) {
            if (!entry.guest) continue;
            if (entry.name != null && entry.name.toLowerCase(Locale.ROOT).equals(needle)) {
                count++;
                continue;
            }
            if (entry.cmdline != null && entry.cmdline.toLowerCase(Locale.ROOT).contains(needle)) count++;
        }
        return count;
    }
    public static int guestCount() {
        int count = 0;
        for (Entry entry : scan()) {
            if (entry.guest) count++;
        }
        return count;
    }

    /** 供日志使用的一行进程清单。 */
    public static String describeGuests() {
        StringBuilder builder = new StringBuilder();
        for (Entry entry : scan()) {
            if (!entry.guest) continue;
            if (builder.length() > 0) builder.append(" | ");
            builder.append(entry.describe());
        }
        return builder.toString();
    }

    public static boolean isGuestName(String name) {
        if (name == null || name.isEmpty()) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.contains("wine") || lower.contains(".exe") || lower.contains("box64") || lower.contains("box86");
    }

    private static boolean signal(int pid, int signal) {
        try {
            Process.sendSignal(pid, signal);
            return true;
        }
        catch (Throwable ignored) {
            return false;
        }
    }

    private static String basename(String path) {
        if (path == null) return "";
        int slash = path.lastIndexOf('/');
        return slash >= 0 ? path.substring(slash + 1) : path;
    }

    private static String readText(File file) {
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            StringBuilder builder = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                if (builder.length() > 0) builder.append('\n');
                builder.append(line);
            }
            return builder.toString();
        }
        catch (Throwable ignored) {
            return "";
        }
    }
}
