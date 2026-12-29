package com.winlator.torii;

import android.util.Log;

import com.winlator.container.Container;
import com.winlator.core.FileUtils;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;

/**
 * minori《トリノライン：ジェネシス》启动兼容。
 *
 * <p>该作把序列号认证和 .paz 归档解密绑在一起：归档头 XOR 密钥取注册表
 * {@code Software\minori\genesis\SerialCode} 的 CRC32 高字节。原版安装器会在注册表里写真实
 * 序列号，直接拷贝游戏目录后注册表丢失，归档头解出来是乱码，报「程序所需部分尚未正确安装」。
 *
 * <p>做法：从 {@code scr.paz} 头反推正确密钥字节（明文头固定以 {@code genesis\0} 开头），
 * 找一个 CRC32 高字节相同的序列号写进 HKLM/HKCU 两套视图；再把 exe 里认证通过后的状态位
 * 检查补丁成恒真。全部幂等，只对识别到该作特征的文件生效。
 */
public final class ToriiMinoriCompat {
    private static final String TAG = "ToriiMinori";
    private static final byte[] HEADER_MAGIC = "genesis\0".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    /** 校验序列号状态位的指令位置（RVA）与原始/补丁字节。 */
    private static final int AUTH_FLAG_RVA = 0x86873;
    private static final byte[] AUTH_FLAG_ORIG = {
        (byte) 0x80, 0x7F, 0x31, 0x00, 0x74, 0x60
    };
    private static final byte[] AUTH_FLAG_PATCHED = {
        (byte) 0xC6, 0x47, 0x31, 0x01, (byte) 0x90, (byte) 0x90
    };
    private static final String[] REG_KEYS = {
        "Software\\minori\\genesis",
        "Software\\Wow6432Node\\minori\\genesis"
    };
    private static final String[] REG_VALUES = {"SerialCode", "InstallKeyCode"};

    private ToriiMinoriCompat() {}

    /** @return 是否识别为 minori genesis 并完成处理。 */
    public static boolean prepare(Container container, File gameDir, File launchExe) {
        if (container == null || gameDir == null || !gameDir.isDirectory()) return false;
        try {
            File scr = ToriiCompatAssets.findFile(gameDir, "scr.paz");
            if (scr == null) return false;
            int key = detectPazKey(scr);
            if (key < 0) return false;

            String serial = findSerialForKey(key);
            if (serial == null) return false;

            boolean changed = writeRegistry(container, serial);
            ensureSaveDirs(container);
            int patched = patchExecutables(gameDir, launchExe);
            Log.i(TAG, "genesis compat key=0x" + Integer.toHexString(key)
                + " serial=" + serial + " registry=" + changed + " patched=" + patched);
            return true;
        }
        catch (Throwable t) {
            Log.w(TAG, "prepare failed: " + t);
            return false;
        }
    }

    /** 从 scr.paz 前 8 字节反推 XOR 密钥；不是该作归档返回 -1。 */
    private static int detectPazKey(File scr) {
        byte[] head = new byte[8];
        try (FileInputStream in = new FileInputStream(scr)) {
            int read = 0;
            while (read < head.length) {
                int n = in.read(head, read, head.length - read);
                if (n < 0) return -1;
                read += n;
            }
        }
        catch (Exception e) {
            return -1;
        }
        int key = (head[0] & 0xff) ^ 'g';
        for (int i = 0; i < head.length; i++) {
            if (((head[i] & 0xff) ^ key) != (HEADER_MAGIC[i] & 0xff)) return -1;
        }
        return key;
    }

    /** 找一个十进制序列号，使其 CRC32 高字节等于 key。 */
    private static String findSerialForKey(int key) {
        CRC32 crc = new CRC32();
        for (int i = 0; i < 1_000_000; i++) {
            String s = String.valueOf(1_000_000_000L + i);
            byte[] bytes = s.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
            crc.reset();
            crc.update(bytes, 0, bytes.length);
            if (((int) ((crc.getValue() >>> 24) & 0xff)) == key) return s;
        }
        return null;
    }

    /** minori 引擎按 Documents\\minori\\<标题> 找存档目录，父目录不存在时可能直接卡住。 */
    private static void ensureSaveDirs(Container container) {
        try {
            File base = new File(container.getRootDir(),
                ".wine/drive_c/users/xuser/Documents/minori/トリノライン：ジェネシス");
            if (!base.isDirectory()) base.mkdirs();
        }
        catch (Throwable ignored) {}
    }

    private static boolean writeRegistry(Container container, String serial) {
        boolean changed = false;
        File prefix = new File(container.getRootDir(), ".wine");
        for (String regName : new String[]{"system.reg", "user.reg"}) {
            File regFile = new File(prefix, regName);
            if (!regFile.isFile()) continue;
            for (String key : REG_KEYS) {
                for (String value : REG_VALUES) {
                    if (ToriiRegistryFile.setStringValue(regFile, key, value, serial)) changed = true;
                }
            }
        }
        return changed;
    }

    private static int patchExecutables(File gameDir, File launchExe) {
        List<File> targets = new ArrayList<>();
        if (launchExe != null && launchExe.isFile()) targets.add(launchExe);
        File[] files = gameDir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (!f.isFile()) continue;
                String lower = f.getName().toLowerCase(java.util.Locale.ROOT);
                if (lower.startsWith("genesis") && lower.endsWith(".exe")) targets.add(f);
            }
        }
        int count = 0;
        for (File exe : targets) {
            if (patchExe(exe)) count++;
        }
        return count;
    }

    private static boolean patchExe(File exe) {
        try {
            byte[] data = FileUtils.read(exe);
            if (data == null || data.length < 0x100 || data[0] != 'M' || data[1] != 'Z') return false;
            int off = rvaToOffset(data, AUTH_FLAG_RVA);
            if (off < 0 || off + AUTH_FLAG_ORIG.length > data.length) return false;
            if (matches(data, off, AUTH_FLAG_PATCHED)) return false;
            if (!matches(data, off, AUTH_FLAG_ORIG)) return false;
            System.arraycopy(AUTH_FLAG_PATCHED, 0, data, off, AUTH_FLAG_PATCHED.length);
            exe.setWritable(true);
            if (FileUtils.write(exe, data)) {
                Log.i(TAG, "patched " + exe.getName());
                return true;
            }
        }
        catch (Throwable t) {
            Log.w(TAG, "patch " + exe.getName() + " failed: " + t);
        }
        return false;
    }

    private static boolean matches(byte[] data, int off, byte[] pattern) {
        for (int i = 0; i < pattern.length; i++) {
            if (data[off + i] != pattern[i]) return false;
        }
        return true;
    }

    /** PE 头里 RVA → 文件偏移；不依赖固定节偏移。 */
    private static int rvaToOffset(byte[] pe, int rva) {
        if (pe.length < 0x40) return -1;
        int peOff = le32(pe, 0x3c);
        if (peOff < 0 || peOff + 24 > pe.length) return -1;
        if (pe[peOff] != 'P' || pe[peOff + 1] != 'E') return -1;
        int sectionCount = le16(pe, peOff + 6);
        int optSize = le16(pe, peOff + 20);
        int sectionTable = peOff + 24 + optSize;
        for (int i = 0; i < sectionCount; i++) {
            int s = sectionTable + i * 40;
            if (s + 40 > pe.length) break;
            int virtualSize = le32(pe, s + 8);
            int virtualAddress = le32(pe, s + 12);
            int rawSize = le32(pe, s + 16);
            int rawPtr = le32(pe, s + 20);
            int span = Math.max(virtualSize, rawSize);
            if (rva >= virtualAddress && rva < virtualAddress + span) {
                int off = rawPtr + (rva - virtualAddress);
                return off < pe.length ? off : -1;
            }
        }
        return -1;
    }

    private static int le16(byte[] d, int off) {
        return (d[off] & 0xff) | ((d[off + 1] & 0xff) << 8);
    }

    private static int le32(byte[] d, int off) {
        return (d[off] & 0xff) | ((d[off + 1] & 0xff) << 8)
            | ((d[off + 2] & 0xff) << 16) | ((d[off + 3] & 0xff) << 24);
    }
}
