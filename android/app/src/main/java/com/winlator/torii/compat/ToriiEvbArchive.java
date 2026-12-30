package com.winlator.torii.compat;

import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Enigma Virtual Box 虚拟文件系统只读提取：定位 .enigma1 节、解析节点表、
 * 解出缺失数据文件，并处理根目录独立 EVB 打包的 {@code *.pck}。
 */
public final class ToriiEvbArchive {
    private static final String TAG = "ToriiEnigma";
    private static final String TMP_SUFFIX = ".torii_tmp";
    private static final String BAK_SUFFIX = ".torii-bak";
    private static final long MAX_EXE_BYTES = 512L * 1024 * 1024;
    private static final int MAX_OUTPUT_BYTES = 128 * 1024 * 1024;
    private static final int MAX_STORED_BYTES = 128 * 1024 * 1024;
    private static final int MAX_TABLE_BYTES = 16 * 1024 * 1024;
    private static final int MAGIC_CHUNK = 64 * 1024;
    private static final byte[] EVB_MAGIC = {'E', 'V', 'B', 0};
    private static final int NODE_FILE = 2;
    private static final int NODE_FOLDER = 3;

    // PE / EVB 表布局常量。
    private static final int PE_SECTION_HEADER_SIZE = 40;
    private static final int EVB_HEADER_OFFSET = 64;
    private static final int EVB_HEADER_SIZE = 16;
    private static final int EVB_OBJECTS_OFFSET = 12;
    private static final int EVB_TABLE_CURSOR_START = 15;
    private static final int EVB_TABLE_HEADER_EXTRA = 4;
    private static final int EVB_NODE_HEADER_SIZE = 16;
    private static final int EVB_FILE_NODE_FIXED_SIZE = 53;
    private static final int EVB_FOLDER_NODE_FIXED_SIZE = 25;
    private static final int EVB_FILE_ORIGINAL_SIZE_OFFSET = 2;
    private static final int EVB_FILE_STORED_SIZE_OFFSET = 49;
    private static final int MAX_NODE_DEPTH = 64;
    private static final int MIN_PACK_BYTES = EVB_HEADER_OFFSET + EVB_HEADER_SIZE;

    private static final class Node {
        String path;
        int type;
        int originalSize;
        int storedSize;
        long offset;
    }

    private ToriiEvbArchive() {}

    /** 只读 PE 头判断有没有 .enigma1 节，避免每次启动把大 exe 整个读进内存。 */
    public static boolean hasEnigma1(File exe) {
        return findEnigma1Section(exe) != null;
    }

    /** @return 新解出的文件数；不是 EVB 或没有缺失文件时返回 0。 */
    public static int extractMissingFiles(File exe, File outDir) {
        if (exe == null || !exe.isFile() || outDir == null || !outDir.isDirectory()) return 0;
        long exeLen = exe.length();
        if (exeLen <= 0 || exeLen > MAX_EXE_BYTES) return 0;
        long[] section = findEnigma1Section(exe);
        if (section == null) return 0;
        try (RandomAccessFile raf = new RandomAccessFile(exe, "r")) {
            long magic = findEvbMagic(raf, section[0], section[1], exeLen);
            if (magic < 0) return 0;
            raf.seek(magic + EVB_HEADER_OFFSET);
            byte[] header = new byte[EVB_HEADER_SIZE];
            raf.readFully(header);
            int mainSize = le32(header, 0);
            int mainObjects = le32(header, EVB_OBJECTS_OFFSET);
            List<Node> nodes = new ArrayList<>();
            if (!readNodes(raf, exeLen, magic + EVB_HEADER_OFFSET,
                mainSize, mainObjects, nodes)) {
                return 0;
            }

            int extracted = 0;
            for (Node node : nodes) {
                if (node.type != NODE_FILE || node.path == null || node.path.isEmpty()) continue;
                String lower = node.path.toLowerCase(Locale.ROOT);
                if (lower.endsWith(".exe")) continue;
                if (node.originalSize <= 0 || node.originalSize > MAX_OUTPUT_BYTES) continue;
                File target = ToriiCompatIo.resolveInside(outDir, node.path);
                if (target == null) {
                    Log.w(TAG, "unsafe EVB node path: " + node.path);
                    continue;
                }
                if (lower.endsWith(".dll")) {
                    // Hook/翻译 DLL（如 MyHook.dll）可能只存在于 EVB 虚拟文件系统；
                    // 只补磁盘缺失的，绝不覆盖游戏已有 DLL。
                    if (target.exists() || target.isDirectory()) continue;
                }
                else {
                    if (target.isFile() && target.length() >= node.originalSize) continue;
                    if (target.isDirectory()) continue;
                }
                if (extractNode(raf, exeLen, node, target)) extracted++;
            }
            return extracted;
        }
        catch (Throwable t) {
            Log.w(TAG, "extract missing EVB files failed: " + exe.getName() + " " + t);
            return 0;
        }
    }

    /**
     * 把游戏根目录里独立 EVB 打包的 {@code *.pck} 节点解压覆盖到磁盘，并把处理完的 pck
     * 改名为 {@code *.torii-bak}。只看文件头 4 字节 {@code EVB\0}，跳过 video.pck 等
     * 普通数据包；任一节点失败不重命名 pck。
     */
    public static int extractExternalPacks(File gameDir) {
        if (gameDir == null || !gameDir.isDirectory()) return 0;
        File[] files = gameDir.listFiles();
        if (files == null) return 0;
        List<File> packs = new ArrayList<>();
        for (File f : files) {
            if (f == null || !f.isFile()) continue;
            if (!f.getName().toLowerCase(Locale.ROOT).endsWith(".pck")) continue;
            if (startsWithEvbMagic(f)) packs.add(f);
        }
        if (packs.isEmpty()) {
            Log.i(TAG, "external EVB packs: none pending");
            return 0;
        }
        int total = 0;
        for (File pack : packs) {
            int extracted = extractExternalPack(pack, gameDir);
            if (extracted > 0) {
                total += extracted;
                renameProcessedPack(pack);
            }
        }
        return total;
    }

    private static boolean startsWithEvbMagic(File file) {
        if (file == null || file.length() < MIN_PACK_BYTES) return false;
        byte[] prefix = ToriiCompatIo.readPrefix(file, EVB_MAGIC.length);
        if (prefix == null || prefix.length != EVB_MAGIC.length) return false;
        for (int i = 0; i < EVB_MAGIC.length; i++) {
            if (prefix[i] != EVB_MAGIC[i]) return false;
        }
        return true;
    }

    private static int extractExternalPack(File pack, File gameDir) {
        long len = pack.length();
        if (len <= 0 || len > MAX_EXE_BYTES) {
            Log.w(TAG, "external EVB pack too large or empty: " + pack.getName());
            return 0;
        }
        List<File[]> staged = new ArrayList<>();
        try (RandomAccessFile raf = new RandomAccessFile(pack, "r")) {
            raf.seek(EVB_HEADER_OFFSET);
            byte[] header = new byte[EVB_HEADER_SIZE];
            raf.readFully(header);
            int mainSize = le32(header, 0);
            int mainObjects = le32(header, EVB_OBJECTS_OFFSET);
            List<Node> nodes = new ArrayList<>();
            if (!readNodes(raf, len, EVB_HEADER_OFFSET, mainSize, mainObjects, nodes)) {
                Log.w(TAG, "external EVB pack table invalid: " + pack.getName());
                return 0;
            }
            int index = 0;
            for (Node node : nodes) {
                if (node.type != NODE_FILE || node.path == null || node.path.isEmpty()) continue;
                String lower = node.path.toLowerCase(Locale.ROOT);
                if (lower.endsWith(".exe") || lower.endsWith(".dll")) continue;
                if (node.originalSize < 0 || node.originalSize > MAX_OUTPUT_BYTES) {
                    Log.w(TAG, "external EVB node unsupported size: " + node.path
                        + " " + node.originalSize);
                    cleanupStaged(staged);
                    return 0;
                }
                File target = ToriiCompatIo.resolveInside(gameDir, node.path);
                if (target == null) {
                    Log.w(TAG, "external EVB node unsafe path: " + node.path);
                    cleanupStaged(staged);
                    return 0;
                }
                File parent = target.getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                    Log.w(TAG, "external EVB mkdir failed: " + parent);
                    cleanupStaged(staged);
                    return 0;
                }
                File tmp = new File(parent, target.getName() + TMP_SUFFIX + index);
                index++;
                ToriiCompatIo.deleteQuietly(tmp);
                if (!extractNode(raf, len, node, tmp)) {
                    Log.w(TAG, "external EVB node extract failed: " + node.path);
                    ToriiCompatIo.deleteQuietly(tmp);
                    cleanupStaged(staged);
                    return 0;
                }
                staged.add(new File[]{tmp, target});
            }
            if (staged.isEmpty()) {
                Log.w(TAG, "external EVB pack has no file nodes: " + pack.getName());
                return 0;
            }
            for (File[] pair : staged) {
                if (!ToriiCompatIo.moveReplace(pair[0], pair[1])) {
                    Log.w(TAG, "external EVB replace failed: " + pair[1].getName());
                    cleanupStaged(staged);
                    return 0;
                }
            }
            Log.i(TAG, "extracted external EVB pack " + pack.getName() + " files=" + staged.size());
            return staged.size();
        }
        catch (Throwable t) {
            cleanupStaged(staged);
            Log.w(TAG, "external EVB pack failed: " + pack.getName() + " " + t);
            return 0;
        }
    }

    private static void cleanupStaged(List<File[]> staged) {
        for (File[] pair : staged) {
            if (pair != null) ToriiCompatIo.deleteQuietly(pair[0]);
        }
    }

    private static void renameProcessedPack(File pack) {
        File bak = ToriiCompatIo.uniqueBackupFile(pack, BAK_SUFFIX, 99);
        if (bak == null) {
            Log.w(TAG, "skip rename external EVB pack (backup exists): " + pack.getName());
            return;
        }
        if (pack.renameTo(bak)) {
            Log.i(TAG, "renamed " + pack.getName() + " -> " + bak.getName());
        }
        else {
            Log.w(TAG, "failed to rename external EVB pack: " + pack.getName());
        }
    }

    private static boolean readNodes(RandomAccessFile raf, long fileLen, long tableBase,
                                     int mainSize, int mainObjects, List<Node> out) throws Exception {
        if (mainSize < EVB_HEADER_SIZE || mainSize > MAX_TABLE_BYTES - EVB_TABLE_HEADER_EXTRA) {
            return false;
        }
        int tableLen = mainSize + EVB_TABLE_HEADER_EXTRA;
        if (tableBase < 0 || tableLen > fileLen - tableBase) return false;
        byte[] table = new byte[tableLen];
        raf.seek(tableBase);
        raf.readFully(table);
        int[] cursor = {EVB_TABLE_CURSOR_START};
        long[] absOffset = {tableBase + tableLen};
        return parseChildren(table, cursor, absOffset, mainObjects, "", 0, out)
            && !out.isEmpty();
    }

    // ------------------------------------------------------------------ EVB VFS

    /** @return {节原始偏移, 节原始大小}；没有 .enigma1 返回 null。 */
    private static long[] findEnigma1Section(File exe) {
        if (exe == null || !exe.isFile()) return null;
        try (RandomAccessFile raf = new RandomAccessFile(exe, "r")) {
            long len = raf.length();
            if (len < 0x40) return null;
            byte[] dos = new byte[0x40];
            raf.readFully(dos);
            int peOff = le32(dos, 0x3c);
            if (peOff < 0 || (long) peOff + 24 > len) return null;
            byte[] pe = new byte[24];
            raf.seek(peOff);
            raf.readFully(pe);
            if (pe[0] != 'P' || pe[1] != 'E' || pe[2] != 0 || pe[3] != 0) return null;
            int sectionCount = le16(pe, 6);
            int optSize = le16(pe, 20);
            if (sectionCount <= 0 || sectionCount > 128) return null;
            long table = (long) peOff + 24 + optSize;
            if (table + (long) sectionCount * PE_SECTION_HEADER_SIZE > len) return null;
            byte[] sh = new byte[PE_SECTION_HEADER_SIZE];
            for (int i = 0; i < sectionCount; i++) {
                raf.seek(table + (long) i * PE_SECTION_HEADER_SIZE);
                raf.readFully(sh);
                String name = new String(sh, 0, 8, StandardCharsets.US_ASCII);
                if (name.contains(".enigma1")) {
                    int raw = le32(sh, 20);
                    int rawSize = le32(sh, 16);
                    if (raw > 0) return new long[]{raw & 0xffffffffL, rawSize & 0xffffffffL};
                }
            }
        }
        catch (Throwable t) {
            return null;
        }
        return null;
    }

    private static long findEvbMagic(RandomAccessFile raf, long sectionRaw, long sectionSize, long fileLen)
        throws Exception {
        long end = sectionSize > 0 ? Math.min(fileLen, sectionRaw + sectionSize) : fileLen;
        if (sectionRaw < 0 || sectionRaw >= end) return -1;
        byte[] buf = new byte[MAGIC_CHUNK + 3];
        long pos = sectionRaw;
        int carry = 0;
        while (pos < end) {
            int want = (int) Math.min(MAGIC_CHUNK, end - pos);
            raf.seek(pos);
            raf.readFully(buf, carry, want);
            int total = carry + want;
            int idx = indexOf(buf, total, EVB_MAGIC, 0);
            if (idx >= 0) return pos - carry + idx;
            int keep = Math.min(3, total);
            System.arraycopy(buf, total - keep, buf, 0, keep);
            carry = keep;
            pos += want;
        }
        return -1;
    }

    private static boolean parseChildren(byte[] table, int[] cursor, long[] absOffset,
                                         int count, String parentPath, int depth,
                                         List<Node> out) {
        if (depth > MAX_NODE_DEPTH) return false;
        for (int i = 0; i < count; i++) {
            int pos = cursor[0];
            if (pos < 0 || pos > table.length - EVB_NODE_HEADER_SIZE) return false;
            int objects = le32(table, pos + EVB_OBJECTS_OFFSET);
            pos += EVB_NODE_HEADER_SIZE;

            StringBuilder name = new StringBuilder();
            while (pos + 1 < table.length) {
                int ch = (table[pos] & 0xff) | ((table[pos + 1] & 0xff) << 8);
                pos += 2;
                if (ch == 0) break;
                name.append((char) ch);
            }
            if (pos >= table.length) return false;
            int type = table[pos++] & 0xff;
            String nodeName = name.toString();
            if (nodeName.equals("%DEFAULT FOLDER%")) nodeName = "";

            if (type == NODE_FILE) {
                if (pos > table.length - EVB_FILE_NODE_FIXED_SIZE) return false;
                int originalSize = le32(table, pos + EVB_FILE_ORIGINAL_SIZE_OFFSET);
                int storedSize = le32(table, pos + EVB_FILE_STORED_SIZE_OFFSET);
                Node node = new Node();
                node.type = type;
                node.path = joinPath(parentPath, nodeName);
                node.originalSize = originalSize;
                node.storedSize = storedSize;
                node.offset = absOffset[0];
                out.add(node);
                absOffset[0] += storedSize;
                pos += EVB_FILE_NODE_FIXED_SIZE;
                cursor[0] = pos;
            }
            else if (type == NODE_FOLDER) {
                if (pos > table.length - EVB_FOLDER_NODE_FIXED_SIZE) return false;
                pos += EVB_FOLDER_NODE_FIXED_SIZE;
                cursor[0] = pos;
                if (!parseChildren(table, cursor, absOffset, objects,
                    joinPath(parentPath, nodeName), depth + 1, out)) {
                    return false;
                }
            }
            else {
                return false;
            }
        }
        return true;
    }

    private static String joinPath(String parent, String name) {
        if (name == null || name.isEmpty()) return parent;
        if (name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || name.indexOf(':') >= 0
            || name.equals("..") || name.equals(".")) {
            return parent;
        }
        return parent.isEmpty() ? name : parent + "/" + name;
    }

    private static boolean extractNode(RandomAccessFile raf, long fileLen, Node node, File target) {
        if (node.offset < 0 || node.storedSize < 0 || node.originalSize < 0
            || node.storedSize > MAX_STORED_BYTES || node.originalSize > MAX_OUTPUT_BYTES
            || node.offset > fileLen - node.storedSize) {
            return false;
        }
        try {
            byte[] decompressed = null;
            if (node.storedSize >= 8) {
                raf.seek(node.offset);
                byte[] head = new byte[8];
                raf.readFully(head);
                int blockSize = le32(head, 0);
                if (blockSize >= 8 && blockSize <= node.storedSize
                    && blockSize <= fileLen - node.offset) {
                    byte[] raw = new byte[node.storedSize];
                    raf.seek(node.offset);
                    raf.readFully(raw);
                    decompressed = tryReadCompressedNode(raw, 0, node.originalSize, node.storedSize);
                }
            }
            if (decompressed != null) {
                if (decompressed.length != node.originalSize) return false;
                return ToriiCompatIo.writeBytesAtomically(target, decompressed);
            }
            if (node.originalSize != node.storedSize) return false;
            File parent = target.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) return false;
            File tmp = new File(target.getPath() + TMP_SUFFIX);
            ToriiCompatIo.deleteQuietly(tmp);
            try {
                raf.seek(node.offset);
                try (FileOutputStream out = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[64 * 1024];
                    int remaining = node.storedSize;
                    while (remaining > 0) {
                        int n = raf.read(buf, 0, Math.min(buf.length, remaining));
                        if (n <= 0) throw new IOException("short read");
                        out.write(buf, 0, n);
                        remaining -= n;
                    }
                    out.flush();
                    out.getFD().sync();
                }
                if (tmp.length() != node.storedSize) throw new IOException("size mismatch");
                if (!ToriiCompatIo.moveReplace(tmp, target)) {
                    throw new IOException("replace failed");
                }
                return true;
            }
            catch (Throwable t) {
                ToriiCompatIo.deleteQuietly(tmp);
                return false;
            }
        }
        catch (Throwable t) {
            return false;
        }
    }

    private static byte[] tryReadCompressedNode(byte[] data, int dataOff, int originalSize,
                                                int storedSize) {
        if (originalSize <= 0 || originalSize > MAX_OUTPUT_BYTES) return null;
        if (dataOff < 0 || dataOff > data.length - 8) return null;
        int blockSize = le32(data, dataOff);
        if (blockSize < 8 || blockSize > data.length - dataOff) return null;
        int compressedTotal = storedSize - blockSize;
        if (compressedTotal < 0) return null;
        int compressedPos = dataOff + blockSize;
        int compressedEnd = compressedPos + compressedTotal;
        if (compressedTotal > data.length - compressedPos) return null;

        List<Integer> chunkSizes = new ArrayList<>();
        int metaEnd = dataOff + blockSize;
        for (int p = dataOff + 8; p + 4 <= metaEnd; p += 12) {
            chunkSizes.add(le32(data, p));
        }
        if (chunkSizes.isEmpty()) return null;

        byte[] out = new byte[originalSize];
        int written = 0;
        int read = 0;
        for (int chunkSize : chunkSizes) {
            if (chunkSize <= 0 || chunkSize > compressedEnd - compressedPos) return null;
            byte[] chunk = ToriiAplib.decompress(data, compressedPos, chunkSize, originalSize - written);
            if (chunk == null) return null;
            if (written + chunk.length > out.length) return null;
            System.arraycopy(chunk, 0, out, written, chunk.length);
            written += chunk.length;
            compressedPos += chunkSize;
            read += chunkSize;
            if (read >= compressedTotal) break;
        }
        if (written != originalSize) return null;
        return out;
    }

    // ------------------------------------------------------------------ PE / bytes

    private static int indexOf(byte[] data, int length, byte[] needle, int from) {
        if (needle.length == 0) return from;
        outer:
        for (int i = Math.max(0, from); i <= length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (data[i + j] != needle[j]) continue outer;
            }
            return i;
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
