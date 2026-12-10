package com.winlator.torii;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 极简 ISO9660 读取器（只做「列出目录树 + 按偏移读数据」两件事）。
 *
 * <p>日系 Galgame 的 パッケージ版 几乎都是 Windows 下用 Joliet 刻的盘：文件名用 UCS-2 存，
 * 日文原名、小写、长文件名都在。所以这里**优先走 Joliet**，没有才退回 ISO9660 Level 1/2
 * （那种情况文件名会被截成 8.3 且全大写，带 {@code ;1} 版本后缀）。
 *
 * <p>不解析 Rock Ridge：Windows 刻的盘不会有，而 Joliet 已经够用；真遇到只带 RR 的盘，
 * 退回去的主记录仍然能列出文件，只是名字难看，不影响解压。
 *
 * <p>只支持单区段镜像（绝大多数游戏盘），不处理多区段 / UDF / 2064 字节扇区以外的怪格式。
 */
public final class ToriiIso {
    private static final int VD_SECTOR = 16;
    private static final int VD_TYPE_PRIMARY = 1;
    private static final int VD_TYPE_SUPPLEMENTARY = 2;
    private static final int VD_TYPE_TERMINATOR = 255;

    public static final class Entry {
        /** 镜像里的相对路径，'{@code /}' 分隔，不带前导斜杠。 */
        public final String path;
        public final boolean directory;
        /** 数据在镜像文件里的绝对字节偏移。 */
        public final long offset;
        public final long size;

        Entry(String path, boolean directory, long offset, long size) {
            this.path = path;
            this.directory = directory;
            this.offset = offset;
            this.size = size;
        }

        @Override
        public String toString() {
            return (directory ? "D " : "F ") + path + (directory ? "" : " (" + size + ")");
        }
    }

    private final File file;
    private final int blockSize;
    private final boolean joliet;
    private long rootLba;
    private long rootSize;

    private ToriiIso(File file, int blockSize, boolean joliet, long rootLba, long rootSize) {
        this.file = file;
        this.blockSize = blockSize;
        this.joliet = joliet;
        this.rootLba = rootLba;
        this.rootSize = rootSize;
    }

    /** 打开镜像并挑一个可用的卷描述符。 */
    public static ToriiIso open(File iso) throws IOException {
        if (iso == null || !iso.isFile()) throw new IOException("no image");
        try (RandomAccessFile raf = new RandomAccessFile(iso, "r")) {
            long base = (long) VD_SECTOR * 2048L;
            byte[] vd = new byte[2048];
            boolean havePrimary = false;
            int primaryBlock = 2048;
            long primaryRootLba = 0, primaryRootSize = 0;

            for (int i = 0; i < 64; i++) {
                long at = base + (long) i * 2048L;
                if (at + vd.length > raf.length()) break;
                raf.seek(at);
                raf.readFully(vd);

                int type = vd[0] & 0xFF;
                if (type == VD_TYPE_TERMINATOR) break;
                if (type != VD_TYPE_PRIMARY && type != VD_TYPE_SUPPLEMENTARY) continue;

                int block = readLe16(vd, 128);
                if (block <= 0) block = 2048;
                long rootLba = readLe32(vd, 156 + 2);
                long rootSize = readLe32(vd, 156 + 10);

                if (type == VD_TYPE_SUPPLEMENTARY && isJoliet(vd)) {
                    // Joliet 优先，直接返回
                    return new ToriiIso(iso, block, true, rootLba, rootSize);
                }
                if (type == VD_TYPE_PRIMARY && !havePrimary) {
                    havePrimary = true;
                    primaryBlock = block;
                    primaryRootLba = rootLba;
                    primaryRootSize = rootSize;
                }
            }

            if (!havePrimary) throw new IOException("not an iso9660 image");
            return new ToriiIso(iso, primaryBlock, false, primaryRootLba, primaryRootSize);
        }
    }

    public boolean isJoliet() {
        return joliet;
    }

    /** 列出整棵目录树（含空目录，不含根自身）。 */
    public List<Entry> list() throws IOException {
        List<Entry> out = new ArrayList<>();
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            walk(raf, rootLba, rootSize, "", out, 0);
        }
        return out;
    }

    private void walk(RandomAccessFile raf, long lba, long size, String prefix,
                      List<Entry> out, int depth) throws IOException {
        if (depth > 32) return;
        long start = lba * blockSize;
        long end = start + size;
        long pos = start;
        byte[] buffer = new byte[blockSize];

        while (pos < end) {
            raf.seek(pos);
            int read = raf.read(buffer, 0, (int) Math.min(buffer.length, end - pos));
            if (read < 34) break;

            int offset = 0;
            while (offset + 34 <= read) {
                int len = buffer[offset] & 0xFF;
                if (len == 0) break;               // 记录不跨扇区，0 表示本扇区结束
                if (offset + len > read || len < 34) { offset = read; break; }

                int flags = buffer[offset + 25] & 0xFF;
                int nameLen = buffer[offset + 32] & 0xFF;
                if (33 + nameLen > len) { offset += len; continue; }

                int nameStart = offset + 33;
                boolean self = nameLen == 1 && ((buffer[nameStart] & 0xFF) == 0x00 || (buffer[nameStart] & 0xFF) == 0x01);
                if (!self) {
                    String name = joliet
                        ? new String(buffer, nameStart, nameLen, StandardCharsets.UTF_16BE)
                        : decodeAscii(buffer, nameStart, nameLen);
                    long childLba = readLe32(buffer, offset + 2);
                    long childSize = readLe32(buffer, offset + 10);
                    boolean dir = (flags & 0x02) != 0;
                    String path = prefix.isEmpty() ? name : prefix + "/" + name;
                    out.add(new Entry(path, dir, childLba * blockSize, childSize));
                    if (dir && childSize > 0) walk(raf, childLba, childSize, path, out, depth + 1);
                }
                offset += len;
            }
            pos += blockSize;
        }
    }

    /** 把某个文件条目的内容写到目标文件。 */
    public void extract(Entry entry, File target) throws IOException {
        if (entry.directory) return;
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("mkdir " + parent);

        File tmp = new File(target.getPath() + ".part");
        try (RandomAccessFile raf = new RandomAccessFile(file, "r");
             java.io.OutputStream out = new java.io.BufferedOutputStream(new java.io.FileOutputStream(tmp))) {
            raf.seek(entry.offset);
            byte[] buffer = new byte[64 * 1024];
            long left = entry.size;
            while (left > 0) {
                int want = (int) Math.min(buffer.length, left);
                int got = raf.read(buffer, 0, want);
                if (got <= 0) throw new IOException("short read " + entry.path);
                out.write(buffer, 0, got);
                left -= got;
            }
        }
        catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            throw e;
        }
        //noinspection ResultOfMethodCallIgnored
        target.delete();
        if (!tmp.renameTo(target)) throw new IOException("rename " + target);
    }

    // ------------------------------------------------------------------ 字段

    private static boolean isJoliet(byte[] vd) {
        // 转义序列在卷描述符偏移 88 处：%/@ %/C %/E 都是 Joliet
        return (vd[88] & 0xFF) == 0x25 && (vd[89] & 0xFF) == 0x2F
            && ((vd[90] & 0xFF) == 0x40 || (vd[90] & 0xFF) == 0x43 || (vd[90] & 0xFF) == 0x45);
    }

    private static int readLe16(byte[] b, int off) {
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8);
    }

    private static long readLe32(byte[] b, int off) {
        return (b[off] & 0xFFL) | ((b[off + 1] & 0xFFL) << 8)
            | ((b[off + 2] & 0xFFL) << 16) | ((b[off + 3] & 0xFFL) << 24);
    }

    /** ISO9660 主记录：ASCII 名字，去掉 {@code ;1} 版本后缀和结尾的点。 */
    private static String decodeAscii(byte[] b, int off, int len) {
        StringBuilder sb = new StringBuilder(len);
        for (int i = 0; i < len; i++) sb.append((char) (b[off + i] & 0xFF));
        String name = sb.toString();
        int semicolon = name.indexOf(';');
        if (semicolon >= 0) name = name.substring(0, semicolon);
        if (name.endsWith(".")) name = name.substring(0, name.length() - 1);
        return name;
    }
}