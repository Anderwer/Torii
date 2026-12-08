package com.winlator.core;

import java.io.File;
import java.io.RandomAccessFile;

/**
 * 把 32 位 exe 的 {@code SizeOfStackReserve} 抬到 16MB。
 *
 * <p>汉化补丁普遍是「原 exe + 一个 hook DLL」的结构，hook DLL 在自己的 {@code DllMain} 里
 * 做 inline hook（{@code SuspendThread} + {@code GetThreadContext/SetThreadContext} 改线程上下文）。
 * 1MB 的默认栈在 wine 的 new-wow64 下不够用：{@code DllMain} 跑到一半就
 * {@code EXCEPTION_STACK_OVERFLOW}（c00000fd），loader 判定 DLL 初始化失败、拒绝启动 exe ——
 * 表现就是双击完全没反应，日志里只有一行
 * {@code loader_init "XXX.dll" failed to initialize, aborting}。
 *
 * <p>只改 PE32 头里的两个字段（{@code SizeOfStackReserve} / {@code SizeOfStackCommit}），
 * 不碰任何代码和数据。幂等：已经是 16MB 就直接返回 false。
 */
public final class StackFixHelper {
    private static final long TARGET_RESERVE = 0x1000000L;
    private static final long TARGET_COMMIT = 0x40000L;
    private static final int HEADER_SIZE = 0x200;

    private StackFixHelper() {}

    /** 返回是否真的改了文件。 */
    public static boolean ensureLargeStack(File exe) {
        if (exe == null || !exe.isFile() || !exe.getName().toLowerCase().endsWith(".exe")) return false;
        if (exe.length() < HEADER_SIZE) return false;

        try (RandomAccessFile file = new RandomAccessFile(exe, "rw")) {
            byte[] header = new byte[HEADER_SIZE];
            file.readFully(header, 0, HEADER_SIZE);

            if (header[0] != 'M' || header[1] != 'Z') return false;
            int peOffset = readInt(header, 0x3C);
            if (peOffset <= 0 || peOffset + 0x60 > HEADER_SIZE) return false;
            if (header[peOffset] != 'P' || header[peOffset + 1] != 'E') return false;

            int optional = peOffset + 24;
            if (optional + 0x50 > HEADER_SIZE) return false;
            if (readShort(header, optional) != 0x10B) return false;

            int reserveOffset = optional + 72;
            int commitOffset = optional + 76;
            long reserve = readInt(header, reserveOffset) & 0xFFFFFFFFL;
            if (reserve >= TARGET_RESERVE) return false;

            file.seek(reserveOffset);
            file.write(intBytes((int) TARGET_RESERVE));
            file.seek(commitOffset);
            file.write(intBytes((int) TARGET_COMMIT));
            return true;
        }
        catch (Exception e) {
            return false;
        }
    }

    private static int readShort(byte[] data, int offset) {
        return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8);
    }

    private static int readInt(byte[] data, int offset) {
        return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8) |
               ((data[offset + 2] & 0xFF) << 16) | ((data[offset + 3] & 0xFF) << 24);
    }

    private static byte[] intBytes(int value) {
        return new byte[]{(byte) value, (byte) (value >> 8), (byte) (value >> 16), (byte) (value >> 24)};
    }
}
