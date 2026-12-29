package com.winlator.torii;

import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * 修正 KiriKiri 汉化版 {@code savedata/system.dat} 里从 PC 大桌面继承来的窗口缩放。
 *
 * <p>#30《求神太多我的未来糟糕了》的 {@code savedata/system.dat} 保存了
 * {@code windowZoom=137968}（137.968%）、{@code windowX=367}、{@code windowY=156}。
 * KiriKiri 按此创建 1765×993 窗口，超出 Torii 的 1280×720 桌面；全屏 fallback 只做视觉缩放，
 * 输入仍按原坐标被 Wine/桌面裁剪，表现为标题画面按钮全部点不到。启动前把
 * {@code windowZoom} 拉回 {@code 100000} 并把 {@code windowX/windowY} 设为 {@code -1}，
 * 窗口回到 1280×720，输入坐标恢复正常。
 *
 * <p>文件格式：5 字节 magic {@code FE FE 02 FF FE} + 小端 uint64 压缩长度 +
 * 小端 uint64 原始长度 + zlib 压缩的 UTF-16LE 文本。只在 magic、长度、zlib、UTF-16LE
 * 全部匹配且 {@code windowZoom > 100000} 时改写；其余字段、空白、CRLF 原样保留。
 * 改写前备份到 {@code .torii_backup/savedata/system.dat}（已存在不覆盖），写回走同目录
 * 临时文件原子替换；重复启动幂等。
 */
public final class ToriiKiriKiriSaveCompat {
    private static final String TAG = "ToriiKiriSave";
    private static final String SAVE_REL = "savedata/system.dat";
    private static final String BACKUP_REL = ".torii_backup/savedata/system.dat";
    private static final byte[] MAGIC = {(byte) 0xFE, (byte) 0xFE, 0x02, (byte) 0xFF, (byte) 0xFE};
    private static final int HEADER_BYTES = 21;
    private static final long MAX_COMPRESSED_BYTES = 16L * 1024 * 1024;
    private static final long MAX_ORIGINAL_BYTES = 64L * 1024 * 1024;
    private static final long MAX_WINDOW_ZOOM = 100000L;
    private static final String PATCHED_ZOOM = "100000";
    private static final String PATCHED_POS = "-1";

    private static final Pattern WINDOW_ZOOM = keyNumberPattern("windowZoom");
    private static final Pattern WINDOW_X = keyNumberPattern("windowX");
    private static final Pattern WINDOW_Y = keyNumberPattern("windowY");

    private ToriiKiriKiriSaveCompat() {}

    private static Pattern keyNumberPattern(String key) {
        return Pattern.compile("(?m)^([ \\t]*\"" + Pattern.quote(key)
            + "\"[ \\t]*=>[ \\t]*)(-?\\d+)(?=[ \\t]*,?[ \\t]*(?:\\r\\n|\\r|\\n|$))");
    }

    /**
     * 启动前检查并修正 {@code savedata/system.dat}。
     *
     * @return 本次是否改写了文件（无需处理或幂等跳过时返回 false）。
     */
    public static boolean prepare(File gameDir) {
        if (gameDir == null || !gameDir.isDirectory()) return false;
        try {
            File systemDat = new File(gameDir, SAVE_REL);
            if (!systemDat.isFile()) return false;
            long length = systemDat.length();
            if (length < HEADER_BYTES || length > HEADER_BYTES + MAX_COMPRESSED_BYTES) return false;
            byte[] data = readAll(systemDat);
            if (data == null || data.length < HEADER_BYTES) return false;
            if (!matchesMagic(data)) return false;

            long compressedLength = readLe64(data, 5);
            long originalLength = readLe64(data, 13);
            if (compressedLength <= 0 || compressedLength > MAX_COMPRESSED_BYTES) return false;
            if (originalLength <= 0 || originalLength > MAX_ORIGINAL_BYTES) return false;
            if (HEADER_BYTES + compressedLength != data.length) return false;

            byte[] raw = inflate(data, (int) compressedLength, (int) originalLength);
            if (raw == null) return false;
            String text = decodeUtf16Le(raw);
            if (text == null || text.isEmpty() || !text.contains("=>")) return false;

            long zoom = findMaxWindowZoom(text);
            if (zoom <= MAX_WINDOW_ZOOM) return false;

            String patched = replaceNumber(text, WINDOW_ZOOM, PATCHED_ZOOM);
            patched = replaceNumber(patched, WINDOW_X, PATCHED_POS);
            patched = replaceNumber(patched, WINDOW_Y, PATCHED_POS);
            if (patched.equals(text)) return false;

            File backup = new File(gameDir, BACKUP_REL);
            if (!backup.exists()) {
                if (!writeAtomically(backup, data)) {
                    Log.w(TAG, "backup failed: " + backup);
                    return false;
                }
            }
            else if (!backup.isFile()) {
                Log.w(TAG, "backup path is not a file: " + backup);
                return false;
            }

            byte[] encoded = encodeSystemDat(patched);
            if (!writeAtomically(systemDat, encoded)) {
                Log.w(TAG, "write failed: " + systemDat);
                return false;
            }
            Log.i(TAG, "savedata/system.dat windowZoom " + zoom + " -> " + PATCHED_ZOOM
                + ", windowX/windowY -> " + PATCHED_POS);
            return true;
        }
        catch (Throwable t) {
            Log.w(TAG, "prepare failed: " + t);
            return false;
        }
    }

    private static boolean matchesMagic(byte[] data) {
        for (int i = 0; i < MAGIC.length; i++) {
            if (data[i] != MAGIC[i]) return false;
        }
        return true;
    }

    private static long readLe64(byte[] data, int offset) {
        long value = 0;
        for (int i = 0; i < 8; i++) {
            value |= (long) (data[offset + i] & 0xFF) << (i * 8);
        }
        return value;
    }

    private static byte[] inflate(byte[] data, int compressedLength, int originalLength) {
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(data, HEADER_BYTES, compressedLength);
            byte[] out = new byte[originalLength];
            int off = 0;
            byte[] probe = null;
            while (!inflater.finished()) {
                if (off < out.length) {
                    int n = inflater.inflate(out, off, out.length - off);
                    if (n <= 0) return null;
                    off += n;
                }
                else {
                    if (probe == null) probe = new byte[1];
                    int n = inflater.inflate(probe, 0, 1);
                    if (n != 0 || !inflater.finished()) return null;
                }
            }
            if (off != out.length || inflater.getRemaining() != 0) return null;
            return out;
        }
        catch (DataFormatException e) {
            return null;
        }
        finally {
            inflater.end();
        }
    }

    private static String decodeUtf16Le(byte[] raw) {
        if ((raw.length & 1) != 0) return null;
        try {
            return StandardCharsets.UTF_16LE.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(raw))
                .toString();
        }
        catch (CharacterCodingException e) {
            return null;
        }
    }

    private static long findMaxWindowZoom(String text) {
        Matcher m = WINDOW_ZOOM.matcher(text);
        long max = Long.MIN_VALUE;
        while (m.find()) {
            long value = parseLong(m.group(2));
            if (value > max) max = value;
        }
        return max;
    }

    private static long parseLong(String value) {
        try {
            return Long.parseLong(value);
        }
        catch (NumberFormatException e) {
            return Long.MIN_VALUE;
        }
    }

    /** 只替换捕获组 2 的数字，前缀、逗号、CRLF 和其余字段保持原样。 */
    private static String replaceNumber(String text, Pattern pattern, String value) {
        Matcher m = pattern.matcher(text);
        StringBuilder sb = null;
        int last = 0;
        while (m.find()) {
            if (sb == null) sb = new StringBuilder(text.length() + 16);
            sb.append(text, last, m.start(2));
            sb.append(value);
            last = m.end(2);
        }
        if (sb == null) return text;
        sb.append(text, last, text.length());
        return sb.toString();
    }

    private static byte[] encodeSystemDat(String text) throws IOException {
        byte[] raw = text.getBytes(StandardCharsets.UTF_16LE);
        Deflater deflater = new Deflater();
        byte[] compressed;
        try {
            deflater.setInput(raw);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(64, raw.length / 2));
            byte[] buf = new byte[8192];
            while (!deflater.finished()) {
                int n = deflater.deflate(buf);
                if (n <= 0) break;
                out.write(buf, 0, n);
            }
            if (!deflater.finished()) throw new IOException("deflate incomplete");
            compressed = out.toByteArray();
        }
        finally {
            deflater.end();
        }
        ByteBuffer header = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        header.put(MAGIC);
        header.putLong(compressed.length);
        header.putLong(raw.length);
        byte[] result = new byte[HEADER_BYTES + compressed.length];
        System.arraycopy(header.array(), 0, result, 0, HEADER_BYTES);
        System.arraycopy(compressed, 0, result, HEADER_BYTES, compressed.length);
        return result;
    }

    private static byte[] readAll(File file) throws IOException {
        long length = file.length();
        if (length <= 0 || length > Integer.MAX_VALUE) return null;
        byte[] data = new byte[(int) length];
        int off = 0;
        try (FileInputStream in = new FileInputStream(file)) {
            while (off < data.length) {
                int n = in.read(data, off, data.length - off);
                if (n < 0) break;
                off += n;
            }
        }
        if (off != data.length) return null;
        return data;
    }

    private static boolean writeAtomically(File target, byte[] data) {
        File parent = target.getParentFile();
        if (parent == null) return false;
        if (!parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory()) return false;
        File tmp = new File(parent, target.getName() + ".torii.tmp");
        try {
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(data);
            }
            target.setWritable(true);
            try {
                Files.move(tmp.toPath(), target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                return true;
            }
            catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                return true;
            }
        }
        catch (Throwable t) {
            Log.w(TAG, "atomic write failed: " + target.getName(), t);
            tmp.delete();
        }
        try {
            target.setWritable(true);
            try (FileOutputStream out = new FileOutputStream(target)) {
                out.write(data);
            }
            return true;
        }
        catch (Throwable t) {
            Log.w(TAG, "fallback write failed: " + target.getName(), t);
            return false;
        }
    }
}
