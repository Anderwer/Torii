package com.winlator.torii.compat;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/** Kirikiri XP3 索引解析与 PSB XOR 变换写出的纯格式处理逻辑。 */
public final class ToriiXp3Transformer {
    private static final byte[] XP3_MAGIC = {
        'X', 'P', '3', '\r', '\n', ' ', '\n', 0x1A, (byte) 0x8B, 0x67, 0x01
    };
    private static final byte[] PSB_MAGIC = {'P', 'S', 'B', 0};
    public static final byte[] TRANSFORMED_PSB_PREFIX = {
        (byte) 0xC5, (byte) 0xC6, (byte) 0xD7, (byte) 0x95
    };
    private static final int BASE_KEY = 0x95;
    private static final int EXTRA_POS_1 = 36365;
    private static final int EXTRA_DELTA_1 = BASE_KEY ^ 0x28; // 0xBD
    private static final int EXTRA_POS_2 = 48532;
    private static final int EXTRA_DELTA_2 = BASE_KEY ^ 0x98; // 0x0D
    private static final int XP3_HEADER_SIZE = 19;
    private static final long MAX_INDEX_BYTES = 16L * 1024 * 1024;
    private static final int MAX_ENTRY_BYTES = 64 * 1024 * 1024;

    private static final class Segment {
        int flags;
        long offset;
        long size;
        long compressedSize;
    }

    /** 解析后的 XP3 File 条目。 */
    public static final class Entry {
        private byte[] info;
        private byte[] adlr = new byte[0];
        private final List<Segment> segments = new ArrayList<>();
    }

    private ToriiXp3Transformer() {}

    public static boolean startsWithTransformedPrefix(byte[] data) {
        return startsWith(data, TRANSFORMED_PSB_PREFIX);
    }

    public static boolean isPsb(byte[] data) {
        return startsWith(data, PSB_MAGIC);
    }

    public static List<Entry> readIndex(RandomAccessFile in) throws IOException {
        long fileLength = in.length();
        byte[] header = new byte[XP3_HEADER_SIZE];
        in.seek(0);
        in.readFully(header);
        for (int i = 0; i < XP3_MAGIC.length; i++) {
            if (header[i] != XP3_MAGIC[i]) throw new IOException("bad XP3 magic");
        }
        long indexOffset = readLe64(header, 11);
        if (indexOffset < 0 || indexOffset > fileLength - 9) {
            throw new IOException("bad index offset " + indexOffset);
        }
        in.seek(indexOffset);
        int flag = in.read();
        byte[] index;
        if (flag == 0x00) {
            long indexSize = readLe64(in);
            index = readIndexBytes(in, indexOffset + 9, indexSize, fileLength);
        }
        else if (flag == 0x80) {
            in.seek(indexOffset + 9);
            long v = readLe64(in);
            if (v < 0 || v >= fileLength) throw new IOException("bad index pointer " + v);
            in.seek(v);
            int t = in.read();
            if (t == 0x01) {
                long compressedSize = readLe64(in);
                long uncompressedSize = readLe64(in);
                if (uncompressedSize <= 0 || uncompressedSize > MAX_INDEX_BYTES) {
                    throw new IOException("bad compressed index size " + uncompressedSize);
                }
                byte[] compressed = readIndexBytes(in, v + 17, compressedSize, fileLength);
                byte[] plain = inflate(compressed, uncompressedSize);
                if (plain.length != uncompressedSize) {
                    throw new IOException("index inflate size mismatch");
                }
                index = plain;
            }
            else if (t == 0x00) {
                long size = readLe64(in);
                index = readIndexBytes(in, v + 9, size, fileLength);
            }
            else {
                throw new IOException("unknown index flag " + t);
            }
        }
        else {
            throw new IOException("unknown header flag " + flag);
        }
        return parseIndex(index, fileLength);
    }

    private static byte[] readIndexBytes(RandomAccessFile in, long offset, long size,
                                         long fileLength) throws IOException {
        if (size < 0 || size > MAX_INDEX_BYTES || offset < 0 || offset > fileLength - size) {
            throw new IOException("bad index size " + size);
        }
        byte[] data = new byte[(int) size];
        in.seek(offset);
        in.readFully(data);
        return data;
    }

    private static List<Entry> parseIndex(byte[] index, long fileLength) throws IOException {
        List<Entry> entries = new ArrayList<>();
        int pos = 0;
        while (pos + 12 <= index.length) {
            boolean isFile = equalsAscii(index, pos, "File");
            long size = readLe64(index, pos + 4);
            pos += 12;
            if (size < 0 || size > index.length - pos) {
                throw new IOException("bad index chunk size " + size);
            }
            if (isFile) entries.add(parseFileChunk(index, pos, (int) size, fileLength));
            pos += (int) size;
        }
        return entries;
    }

    private static Entry parseFileChunk(byte[] index, int offset, int length,
                                        long fileLength) throws IOException {
        int end = offset + length;
        int sub = offset;
        byte[] info = null;
        byte[] segm = null;
        byte[] adlr = null;
        while (sub + 12 <= end) {
            boolean isInfo = equalsAscii(index, sub, "info");
            boolean isSegm = equalsAscii(index, sub, "segm");
            boolean isAdlr = equalsAscii(index, sub, "adlr");
            long size = readLe64(index, sub + 4);
            sub += 12;
            if (size < 0 || size > end - sub) throw new IOException("bad File subchunk size");
            int chunkSize = (int) size;
            if (isInfo) info = copyOfRange(index, sub, sub + chunkSize);
            else if (isSegm) segm = copyOfRange(index, sub, sub + chunkSize);
            else if (isAdlr) adlr = copyOfRange(index, sub, sub + chunkSize);
            sub += chunkSize;
        }
        if (info == null || segm == null) throw new IOException("missing info/segm");
        if (info.length < 20) throw new IOException("info too short");

        Entry entry = new Entry();
        entry.info = info;
        entry.adlr = adlr != null ? adlr : new byte[0];
        for (int q = 0; q + 28 <= segm.length; q += 28) {
            Segment segment = new Segment();
            segment.flags = readLe32(segm, q);
            segment.offset = readLe64(segm, q + 4);
            segment.size = readLe64(segm, q + 12);
            segment.compressedSize = readLe64(segm, q + 20);
            int method = segment.flags & 7;
            if (method != 0 && method != 1) {
                throw new IOException("unsupported compression " + method);
            }
            if (segment.offset < 0 || segment.compressedSize < 0
                || segment.offset > fileLength - segment.compressedSize) {
                throw new IOException("segment outside file");
            }
            if (segment.size < 0 || segment.size > MAX_ENTRY_BYTES
                || segment.compressedSize > MAX_ENTRY_BYTES) {
                throw new IOException("segment too large");
            }
            entry.segments.add(segment);
        }
        if (entry.segments.isEmpty()) throw new IOException("empty segm");
        return entry;
    }

    public static byte[] readEntryPlain(RandomAccessFile in, Entry entry) throws IOException {
        long expected = 0;
        for (Segment segment : entry.segments) expected += segment.size;
        if (expected > MAX_ENTRY_BYTES) throw new IOException("entry too large " + expected);
        ByteArrayOutputStream out = new ByteArrayOutputStream(
            (int) Math.min(Math.max(expected, 64), 4L * 1024 * 1024));
        for (Segment segment : entry.segments) {
            byte[] compressed = new byte[(int) segment.compressedSize];
            in.seek(segment.offset);
            in.readFully(compressed);
            int method = segment.flags & 7;
            if (method == 0) {
                out.write(compressed);
            }
            else {
                byte[] plain = inflate(compressed, segment.size);
                if (plain.length != segment.size) throw new IOException("segment inflate mismatch");
                out.write(plain);
            }
            if (out.size() > MAX_ENTRY_BYTES) throw new IOException("entry too large");
        }
        return out.toByteArray();
    }

    public static long writeTransformed(RandomAccessFile in, List<Entry> entries,
                                        byte[] firstPlain, File tmp) throws IOException {
        byte[] header = new byte[XP3_HEADER_SIZE];
        System.arraycopy(XP3_MAGIC, 0, header, 0, XP3_MAGIC.length);

        long outOffset;
        ByteArrayOutputStream idxOut = new ByteArrayOutputStream(entries.size() * 160);
        try (FileOutputStream fos = new FileOutputStream(tmp);
             BufferedOutputStream out = new BufferedOutputStream(fos, 65536)) {
            out.write(header);
            outOffset = XP3_HEADER_SIZE;
            for (int i = 0; i < entries.size(); i++) {
                Entry entry = entries.get(i);
                byte[] plain = i == 0 ? firstPlain : readEntryPlain(in, entry);
                if (!startsWith(plain, PSB_MAGIC)) {
                    throw new IOException("non-PSB entry at " + i);
                }
                transformInPlace(plain);
                byte[] compressed = deflate(plain);
                long segOffset = outOffset;
                out.write(compressed);
                outOffset += compressed.length;

                byte[] info = entry.info.clone();
                writeLe64(info, 4, plain.length);
                writeLe64(info, 12, compressed.length);

                byte[] segm = new byte[28];
                writeLe32(segm, 0, 1);
                writeLe64(segm, 4, segOffset);
                writeLe64(segm, 12, plain.length);
                writeLe64(segm, 20, compressed.length);

                ByteArrayOutputStream payload = new ByteArrayOutputStream(
                    12 + info.length + 12 + segm.length + 12 + entry.adlr.length);
                writeChunk(payload, "info", info);
                writeChunk(payload, "segm", segm);
                writeChunk(payload, "adlr", entry.adlr);
                writeChunk(idxOut, "File", payload.toByteArray());
            }

            long indexOffset = outOffset;
            out.write(0x00);
            byte[] indexSize = new byte[8];
            writeLe64(indexSize, 0, idxOut.size());
            out.write(indexSize);
            out.write(idxOut.toByteArray());
            out.flush();
            fos.getFD().sync();

            long total = indexOffset + 9 + idxOut.size();
            if (tmp.length() != total) throw new IOException("temp length mismatch");
            writeHeaderIndexOffset(tmp, indexOffset);
            return total;
        }
    }

    private static void writeHeaderIndexOffset(File tmp, long indexOffset) throws IOException {
        byte[] bytes = new byte[8];
        writeLe64(bytes, 0, indexOffset);
        try (RandomAccessFile raf = new RandomAccessFile(tmp, "rw")) {
            raf.seek(11);
            raf.write(bytes);
        }
    }

    private static void transformInPlace(byte[] data) {
        for (int i = 0; i < data.length; i++) {
            data[i] ^= (byte) BASE_KEY;
        }
        if (data.length > EXTRA_POS_1) data[EXTRA_POS_1] ^= (byte) EXTRA_DELTA_1;
        if (data.length > EXTRA_POS_2) data[EXTRA_POS_2] ^= (byte) EXTRA_DELTA_2;
    }

    private static byte[] deflate(byte[] data) throws IOException {
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        try {
            deflater.setInput(data);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(64, data.length / 4));
            byte[] buf = new byte[8192];
            while (!deflater.finished()) {
                int n = deflater.deflate(buf);
                if (n <= 0) throw new IOException("deflate stalled");
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
        finally {
            deflater.end();
        }
    }

    private static byte[] inflate(byte[] data, long expected) throws IOException {
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(data);
            ByteArrayOutputStream out = new ByteArrayOutputStream(
                (int) Math.min(Math.max(expected, 64), 4L * 1024 * 1024));
            byte[] buf = new byte[8192];
            while (!inflater.finished()) {
                int n = inflater.inflate(buf);
                if (n <= 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) {
                        throw new IOException("truncated zlib stream");
                    }
                    throw new IOException("inflate stalled");
                }
                out.write(buf, 0, n);
                if (out.size() > MAX_ENTRY_BYTES) throw new IOException("inflated data too large");
            }
            return out.toByteArray();
        }
        catch (DataFormatException e) {
            throw new IOException("bad zlib data: " + e.getMessage());
        }
        finally {
            inflater.end();
        }
    }

    private static void writeChunk(ByteArrayOutputStream out, String tag, byte[] data) {
        byte[] tagBytes = new byte[4];
        for (int i = 0; i < 4; i++) tagBytes[i] = (byte) tag.charAt(i);
        out.write(tagBytes, 0, 4);
        byte[] size = new byte[8];
        writeLe64(size, 0, data.length);
        out.write(size, 0, 8);
        out.write(data, 0, data.length);
    }

    private static boolean equalsAscii(byte[] data, int offset, String text) {
        if (offset < 0 || offset + 4 > data.length) return false;
        for (int i = 0; i < 4; i++) {
            if (data[offset + i] != (byte) text.charAt(i)) return false;
        }
        return true;
    }

    private static boolean startsWith(byte[] data, byte[] prefix) {
        if (data == null || data.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if (data[i] != prefix[i]) return false;
        }
        return true;
    }

    private static byte[] copyOfRange(byte[] data, int from, int to) {
        byte[] out = new byte[to - from];
        System.arraycopy(data, from, out, 0, out.length);
        return out;
    }

    private static long readLe64(RandomAccessFile in) throws IOException {
        byte[] bytes = new byte[8];
        in.readFully(bytes);
        return readLe64(bytes, 0);
    }

    private static long readLe64(byte[] data, int offset) {
        long value = 0;
        for (int i = 0; i < 8; i++) {
            value |= (long) (data[offset + i] & 0xFF) << (i * 8);
        }
        return value;
    }

    private static int readLe32(byte[] data, int offset) {
        int value = 0;
        for (int i = 0; i < 4; i++) {
            value |= (data[offset + i] & 0xFF) << (i * 8);
        }
        return value;
    }

    private static void writeLe32(byte[] data, int offset, int value) {
        for (int i = 0; i < 4; i++) {
            data[offset + i] = (byte) (value >>> (i * 8));
        }
    }

    private static void writeLe64(byte[] data, int offset, long value) {
        for (int i = 0; i < 8; i++) {
            data[offset + i] = (byte) (value >>> (i * 8));
        }
    }
}
