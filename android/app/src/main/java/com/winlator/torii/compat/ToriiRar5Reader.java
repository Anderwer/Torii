package com.winlator.torii.compat;

import android.util.Log;

import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.zip.CRC32;

/**
 * RAR5 只读解析：识别存储（method 0）的正式 BGI 1.0 三文件条目。
 * 纯解析逻辑，不写文件。
 */
public final class ToriiRar5Reader {
    private static final String TAG = "ToriiBgi";
    private static final byte[] RAR5_SIGNATURE = {
        0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00
    };
    /** 正式 1.0 补丁落地到游戏根目录的三个文件名。 */
    public static final String[] TARGET_NAMES = {
        "BGI.chs.exe", "data01098.arc", "data02098.arc"
    };
    /** 正式 1.0 三文件的大小与 CRC32（用于没有 RAR 时也确认是同一份正式补丁）。 */
    public static final long[] TARGET_SIZES = {
        149906944L, 3976248L, 8724200L
    };
    public static final int[] TARGET_CRCS = {
        0x3ed25132, 0x091f7982, 0x17a8874f
    };

    private static final int MAX_BLOCKS = 100000;
    private static final long MAX_HEADER_SIZE = 1024L * 1024L;

    private static final int HEAD_TYPE_FILE = 2;
    private static final int HEAD_TYPE_END = 5;
    private static final long HFL_EXTRA = 0x0001L;
    private static final long HFL_DATA = 0x0002L;
    private static final long HFL_SPLIT = 0x0018L;
    private static final long FHFL_DIRECTORY = 0x0001L;
    private static final long FHFL_UTIME = 0x0002L;
    private static final long FHFL_CRC32 = 0x0004L;

    /** 解析出的存储文件条目。 */
    public static final class Entry {
        public final String name;
        public final long size;
        public final long dataOffset;
        public final int crc32;

        Entry(String name, long size, long dataOffset, int crc32) {
            this.name = name;
            this.size = size;
            this.dataOffset = dataOffset;
            this.crc32 = crc32;
        }
    }

    /** RAR5 头部字节游标（小端 32 位整数 + 7 位变长整数）。 */
    private static final class Cursor {
        final byte[] data;
        int pos;
        final int end;

        Cursor(byte[] data, int start, int end) {
            this.data = data;
            this.pos = start;
            this.end = end;
        }

        int remaining() {
            return end - pos;
        }

        long vint() throws IOException {
            long value = 0;
            for (int i = 0, shift = 0; i < 10; i++, shift += 7) {
                if (pos >= end) throw new IOException("truncated vint");
                int b = data[pos++] & 0xFF;
                value |= (long) (b & 0x7F) << shift;
                if ((b & 0x80) == 0) {
                    if (value < 0) throw new IOException("vint overflow");
                    return value;
                }
            }
            throw new IOException("vint too long");
        }

        long u32() throws IOException {
            if (remaining() < 4) throw new IOException("truncated u32");
            long value = (data[pos] & 0xFFL)
                | ((data[pos + 1] & 0xFFL) << 8)
                | ((data[pos + 2] & 0xFFL) << 16)
                | ((data[pos + 3] & 0xFFL) << 24);
            pos += 4;
            return value;
        }

        void skip(int count) throws IOException {
            if (count < 0 || remaining() < count) throw new IOException("truncated header");
            pos += count;
        }

        byte[] bytes(int count) throws IOException {
            if (count < 0 || remaining() < count) throw new IOException("truncated header");
            byte[] out = Arrays.copyOfRange(data, pos, pos + count);
            pos += count;
            return out;
        }
    }

    private ToriiRar5Reader() {}

    /**
     * 解析 RAR5 头，收集目标条目。只接受 method 0（存储）、未分卷、带 CRC 且
     * dataSize == unpackSize 的完整文件条目；要求大小与 CRC32 都匹配正式 1.0 常量；
     * 缺少任一目标或格式不符返回 null。
     */
    public static Map<String, Entry> scanArchive(File rar) throws IOException {
        Map<String, Entry> found = new HashMap<>();
        boolean endSeen = false;
        try (RandomAccessFile raf = new RandomAccessFile(rar, "r")) {
            long len = raf.length();
            if (len < RAR5_SIGNATURE.length + 5) return null;
            byte[] signature = new byte[RAR5_SIGNATURE.length];
            raf.readFully(signature);
            if (!Arrays.equals(signature, RAR5_SIGNATURE)) return null;

            for (int blocks = 0; blocks < MAX_BLOCKS && raf.getFilePointer() < len; blocks++) {
                long blockStart = raf.getFilePointer();
                if (len - blockStart < 5) return null;
                int headCrc = readInt32LE(raf);
                long headSizeStart = raf.getFilePointer();
                long headSize = readVint(raf);
                if (headSize <= 0 || headSize > MAX_HEADER_SIZE) return null;
                long sizeVintLen = raf.getFilePointer() - headSizeStart;
                long headerEnd = raf.getFilePointer() + headSize;
                if (headerEnd > len || headerEnd <= blockStart) return null;

                int rawLen = (int) (sizeVintLen + headSize);
                byte[] header = new byte[rawLen];
                raf.seek(headSizeStart);
                raf.readFully(header);
                CRC32 headerCrc = new CRC32();
                headerCrc.update(header, 0, header.length);
                if ((int) headerCrc.getValue() != headCrc) return null;

                Cursor cursor = new Cursor(header, (int) sizeVintLen, header.length);
                long headType = cursor.vint();
                long headFlags = cursor.vint();
                long extraSize = 0;
                long dataSize = 0;
                if ((headFlags & HFL_EXTRA) != 0) extraSize = cursor.vint();
                if ((headFlags & HFL_DATA) != 0) dataSize = cursor.vint();
                if (extraSize < 0 || extraSize > headSize) return null;

                if (headType == HEAD_TYPE_END) {
                    if (dataSize != 0) return null;
                    endSeen = true;
                    break;
                }

                if (headType == HEAD_TYPE_FILE) {
                    long fileFlags = cursor.vint();
                    long unpackSize = cursor.vint();
                    cursor.vint(); // attributes
                    if ((fileFlags & FHFL_UTIME) != 0) cursor.skip(4);
                    int fileCrc = -1;
                    if ((fileFlags & FHFL_CRC32) != 0) fileCrc = (int) cursor.u32();
                    long compInfo = cursor.vint();
                    cursor.vint(); // host OS
                    long nameLen = cursor.vint();
                    if (nameLen < 0 || nameLen > cursor.remaining()) return null;
                    String entryName = new String(cursor.bytes((int) nameLen), StandardCharsets.UTF_8);
                    boolean directory = (fileFlags & FHFL_DIRECTORY) != 0;
                    String canonical = canonicalTarget(baseName(entryName));
                    if (!directory && canonical != null) {
                        int method = (int) ((compInfo >> 7) & 0x07L);
                        boolean stored = method == 0;
                        boolean complete = (headFlags & HFL_SPLIT) == 0
                            && (headFlags & HFL_DATA) != 0
                            && fileCrc >= 0
                            && dataSize > 0
                            && dataSize == unpackSize
                            && dataSize <= len - headerEnd;
                        if (!stored || !complete || !matchesFormal(canonical, unpackSize, fileCrc)) {
                            Log.w(TAG, "reject " + rar.getName() + " entry " + canonical
                                + " method=" + method + " flags=" + headFlags);
                            return null;
                        }
                        String key = canonical.toLowerCase(Locale.ROOT);
                        if (!found.containsKey(key)) {
                            found.put(key, new Entry(canonical, unpackSize, headerEnd, fileCrc));
                        }
                    }
                }

                long next = headerEnd + dataSize;
                if (next <= blockStart || next > len) return null;
                raf.seek(next);
            }
        }
        if (!endSeen) return null;
        for (String name : TARGET_NAMES) {
            if (!found.containsKey(name.toLowerCase(Locale.ROOT))) return null;
        }
        return found;
    }

    private static boolean matchesFormal(String canonical, long size, int crc) {
        for (int i = 0; i < TARGET_NAMES.length; i++) {
            if (TARGET_NAMES[i].equalsIgnoreCase(canonical)) {
                return size == TARGET_SIZES[i] && crc == TARGET_CRCS[i];
            }
        }
        return false;
    }

    private static String baseName(String name) {
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        return slash >= 0 ? name.substring(slash + 1) : name;
    }

    private static String canonicalTarget(String baseName) {
        for (String target : TARGET_NAMES) {
            if (target.equalsIgnoreCase(baseName)) return target;
        }
        return null;
    }

    private static int readInt32LE(RandomAccessFile raf) throws IOException {
        int b0 = raf.read();
        int b1 = raf.read();
        int b2 = raf.read();
        int b3 = raf.read();
        if ((b0 | b1 | b2 | b3) < 0) throw new EOFException("truncated u32");
        return b0 | (b1 << 8) | (b2 << 16) | (b3 << 24);
    }

    private static long readVint(RandomAccessFile raf) throws IOException {
        long value = 0;
        for (int i = 0, shift = 0; i < 10; i++, shift += 7) {
            int b = raf.read();
            if (b < 0) throw new EOFException("truncated vint");
            value |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                if (value < 0) throw new IOException("vint overflow");
                return value;
            }
        }
        throw new IOException("vint too long");
    }
}
