package com.winlator.torii.compat;

import com.winlator.core.FileUtils;

import java.io.File;
import java.io.FileInputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * 轻量 PE/文件内容事实探测：只按文件字节/结构回答「是什么」，不依赖游戏标题或目录名。
 *
 * <p>节表、位数只读 DOS/PE 头与节表；尾部魔数只读末尾 4 字节；.NET SRL 代理检测限制在
 * 16MB 内的小 DLL；SHA-256 流式读取（512MB 上限）。任何 IO/解析异常都返回 false/null，
 * 不抛给调用方。
 */
public final class ToriiPeFacts {
    private static final int MAX_SECTIONS = 128;
    private static final int SECTION_HEADER_SIZE = 40;
    private static final long MAX_SRL_PROXY_SIZE = 16L * 1024 * 1024;
    private static final long MAX_SHA256_SIZE = 512L * 1024 * 1024;
    private static final int SHA256_BUFFER_SIZE = 8 * 1024;
    private static final byte[] BOXEDAPP_FOOTER = {
        (byte) 0xCA, (byte) 0xFE, (byte) 0xBA, (byte) 0xBE
    };

    private ToriiPeFacts() {}

    /**
     * 流式 SHA-256（小写十六进制），用 8KB 缓冲避免整文件读入内存；
     * 超过 512MB、非文件或 IO 异常返回 null。
     */
    public static String sha256(File file) {
        if (file == null || !file.isFile()) return null;
        try {
            if (file.length() > MAX_SHA256_SIZE) return null;
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[SHA256_BUFFER_SIZE];
            try (FileInputStream in = new FileInputStream(file)) {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    if (read > 0) digest.update(buffer, 0, read);
                }
            }
            byte[] bytes = digest.digest();
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(Character.forDigit((b >>> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        }
        catch (Throwable t) {
            return null;
        }
    }

    /** PE 节表里是否存在指定名字的节（大小写不敏感，忽略节名尾部空字节/空白）。 */
    public static boolean hasSection(File pe, String name) {
        String target = cleanSectionName(name);
        if (target.isEmpty()) return false;
        for (String section : readSectionNames(pe)) {
            if (section.equalsIgnoreCase(target)) return true;
        }
        return false;
    }

    /** 可选头 magic 是否为 PE32+（0x20B）。 */
    public static boolean is64Bit(File pe) {
        if (pe == null || !pe.isFile()) return false;
        try (RandomAccessFile raf = new RandomAccessFile(pe, "r")) {
            long len = raf.length();
            if (len < 0x40) return false;
            byte[] dos = new byte[0x40];
            raf.readFully(dos);
            if (dos[0] != 'M' || dos[1] != 'Z') return false;
            int peOff = le32(dos, 0x3C);
            if (peOff < 0 || (long) peOff + 26 > len) return false;
            byte[] peHeader = new byte[26];
            raf.seek(peOff);
            raf.readFully(peHeader);
            if (peHeader[0] != 'P' || peHeader[1] != 'E'
                || peHeader[2] != 0 || peHeader[3] != 0) return false;
            int magic = le16(peHeader, 24);
            return magic == 0x20B;
        }
        catch (Throwable t) {
            return false;
        }
    }

    /**
     * Themida 保护壳节特征：只认 .themida / .loadcon / .boot（及同前缀节名），
     * 不把 .detour / .enigma1 等其它壳节误判为 Themida。
     */
    public static boolean isThemidaProtected(File pe) {
        for (String section : readSectionNames(pe)) {
            String lower = section.toLowerCase(java.util.Locale.ROOT);
            if (lower.equals(".themida") || lower.startsWith(".themida")
                || lower.equals("themida") || lower.startsWith("themida")
                || lower.equals(".loadcon") || lower.startsWith(".loadcon")
                || lower.equals("loadcon") || lower.startsWith("loadcon")
                || lower.equals(".boot")) {
                return true;
            }
        }
        return false;
    }

    /** 文件末尾 len(magic) 字节是否等于给定魔数；只读尾部，不读整个文件。 */
    public static boolean footerMagic(File file, byte[] magic) {
        if (file == null || !file.isFile() || magic == null || magic.length == 0) return false;
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            long len = raf.length();
            if (len < magic.length) return false;
            byte[] tail = new byte[magic.length];
            raf.seek(len - magic.length);
            raf.readFully(tail);
            for (int i = 0; i < magic.length; i++) {
                if (tail[i] != magic[i]) return false;
            }
            return true;
        }
        catch (Throwable t) {
            return false;
        }
    }

    /** BoxedApp 重打包 exe 尾部魔数 CA FE BA BE。 */
    public static boolean hasBoxedAppFooter(File pe) {
        return footerMagic(pe, BOXEDAPP_FOOTER);
    }

    /**
     * d3d9.dll 是否为 .NET SRLWrapper 代理：PE 导入表导入 mscoree.dll（PE32/PE32+），
     * 或文件中显式含 mscoree ASCII/UTF-16LE 名字节兜底；仅处理 <=16MB 的 DLL。
     */
    public static boolean hasNetSrlProxy(File d3d9) {
        if (d3d9 == null || !d3d9.isFile()) return false;
        try {
            long len = d3d9.length();
            if (len < 64 || len > MAX_SRL_PROXY_SIZE) return false;
            byte[] data = FileUtils.read(d3d9);
            if (data == null || data.length < 64) return false;
            if (data[0] != 'M' || data[1] != 'Z') return false;
            if (importsMscoree(data)) return true;
            return containsMscoreeBytes(data);
        }
        catch (Throwable t) {
            return false;
        }
    }

    private static List<String> readSectionNames(File pe) {
        List<String> names = new ArrayList<>();
        if (pe == null || !pe.isFile()) return names;
        try (RandomAccessFile raf = new RandomAccessFile(pe, "r")) {
            long len = raf.length();
            if (len < 0x40) return names;
            byte[] dos = new byte[0x40];
            raf.readFully(dos);
            if (dos[0] != 'M' || dos[1] != 'Z') return names;
            int peOff = le32(dos, 0x3C);
            if (peOff < 0 || (long) peOff + 24 > len) return names;
            byte[] peHeader = new byte[24];
            raf.seek(peOff);
            raf.readFully(peHeader);
            if (peHeader[0] != 'P' || peHeader[1] != 'E'
                || peHeader[2] != 0 || peHeader[3] != 0) return names;
            int sectionCount = le16(peHeader, 6);
            int optSize = le16(peHeader, 20);
            if (sectionCount <= 0 || sectionCount > MAX_SECTIONS) return names;
            long table = (long) peOff + 24 + optSize;
            if (table < 0 || table + (long) sectionCount * SECTION_HEADER_SIZE > len) {
                return names;
            }
            byte[] sh = new byte[SECTION_HEADER_SIZE];
            for (int i = 0; i < sectionCount; i++) {
                raf.seek(table + (long) i * SECTION_HEADER_SIZE);
                raf.readFully(sh);
                String name = new String(sh, 0, 8, StandardCharsets.US_ASCII);
                name = cleanSectionName(name);
                if (!name.isEmpty()) names.add(name);
            }
        }
        catch (Throwable t) {
            return names;
        }
        return names;
    }

    private static String cleanSectionName(String name) {
        if (name == null) return "";
        int end = name.indexOf('\0');
        if (end >= 0) name = name.substring(0, end);
        return name.trim();
    }

    private static boolean importsMscoree(byte[] data) {
        try {
            int peOff = le32(data, 0x3C);
            if (peOff < 0 || peOff + 24 > data.length) return false;
            if (data[peOff] != 'P' || data[peOff + 1] != 'E'
                || data[peOff + 2] != 0 || data[peOff + 3] != 0) return false;
            int sectionCount = le16(data, peOff + 6);
            int optSize = le16(data, peOff + 20);
            int opt = peOff + 24;
            if (opt + 2 > data.length) return false;
            int magic = le16(data, opt);
            int dirOffset;
            if (magic == 0x10B) dirOffset = opt + 96;
            else if (magic == 0x20B) dirOffset = opt + 112;
            else return false;
            if (dirOffset + 16 > data.length) return false;
            int importRva = le32(data, dirOffset + 8);
            if (importRva <= 0) return false;

            int sectionTable = opt + optSize;
            if (sectionTable < 0 || sectionTable + sectionCount * 40 > data.length) {
                return false;
            }
            int importOff = rvaToOffset(data, sectionTable, sectionCount, importRva);
            if (importOff < 0) return false;

            for (int i = 0; i < 1024; i++) {
                int desc = importOff + i * 20;
                if (desc < 0 || desc + 20 > data.length) break;
                boolean allZero = true;
                for (int j = 0; j < 20; j++) {
                    if (data[desc + j] != 0) {
                        allZero = false;
                        break;
                    }
                }
                if (allZero) break;
                int nameRva = le32(data, desc + 12);
                if (nameRva <= 0) continue;
                int nameOff = rvaToOffset(data, sectionTable, sectionCount, nameRva);
                if (nameOff < 0) continue;
                String name = readAsciiZ(data, nameOff);
                if (name == null) continue;
                if (name.equalsIgnoreCase("mscoree.dll") || name.equalsIgnoreCase("mscoree")) {
                    return true;
                }
            }
            return false;
        }
        catch (Throwable t) {
            return false;
        }
    }

    private static int rvaToOffset(byte[] data, int sectionTable, int sectionCount, int rva) {
        for (int i = 0; i < sectionCount; i++) {
            int sec = sectionTable + i * 40;
            if (sec + 40 > data.length) return -1;
            int virtualSize = le32(data, sec + 8);
            int virtualAddress = le32(data, sec + 12);
            int rawSize = le32(data, sec + 16);
            int rawPtr = le32(data, sec + 20);
            int span = Math.max(virtualSize, rawSize);
            if (rva < virtualAddress || rva >= virtualAddress + span) continue;
            long off = (long) rawPtr + (rva - virtualAddress);
            if (off < 0 || off >= data.length) return -1;
            return (int) off;
        }
        return -1;
    }

    private static String readAsciiZ(byte[] data, int off) {
        if (off < 0 || off >= data.length) return null;
        int end = off;
        while (end < data.length && end - off < 128 && data[end] != 0) end++;
        if (end == off || end >= data.length) return null;
        return new String(data, off, end - off, StandardCharsets.US_ASCII);
    }

    private static boolean containsMscoreeBytes(byte[] data) {
        return containsIgnoreCase(data, "mscoree")
            || containsUtf16LeIgnoreCase(data, "mscoree");
    }

    private static boolean containsIgnoreCase(byte[] data, String s) {
        int n = s.length();
        if (n == 0 || data.length < n) return false;
        outer:
        for (int i = 0; i <= data.length - n; i++) {
            for (int j = 0; j < n; j++) {
                int a = data[i + j] & 0xFF;
                int b = s.charAt(j);
                if (a >= 'A' && a <= 'Z') a += 32;
                if (b >= 'A' && b <= 'Z') b += 32;
                if (a != b) continue outer;
            }
            return true;
        }
        return false;
    }

    private static boolean containsUtf16LeIgnoreCase(byte[] data, String s) {
        int n = s.length() * 2;
        if (n == 0 || data.length < n) return false;
        outer:
        for (int i = 0; i <= data.length - n; i += 1) {
            for (int j = 0; j < s.length(); j++) {
                int lo = data[i + j * 2] & 0xFF;
                int hi = data[i + j * 2 + 1] & 0xFF;
                int b = s.charAt(j);
                if (b >= 'A' && b <= 'Z') b += 32;
                if (lo >= 'A' && lo <= 'Z') lo += 32;
                if (hi != 0 || lo != b) continue outer;
            }
            return true;
        }
        return false;
    }

    private static int le16(byte[] data, int off) {
        return (data[off] & 0xFF) | ((data[off + 1] & 0xFF) << 8);
    }

    private static int le32(byte[] data, int off) {
        if (off < 0 || off + 4 > data.length) return -1;
        return (data[off] & 0xFF)
            | ((data[off + 1] & 0xFF) << 8)
            | ((data[off + 2] & 0xFF) << 16)
            | ((data[off + 3] & 0xFF) << 24);
    }
}
