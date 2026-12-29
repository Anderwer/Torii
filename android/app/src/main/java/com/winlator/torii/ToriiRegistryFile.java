package com.winlator.torii;

import android.util.Log;

import com.winlator.core.FileUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 字节安全的 Wine .reg 文本读写。
 *
 * <p>原有的 WineRegistryEditor 用字符偏移去改含非 ASCII 键名的 user.reg，会在替换值时把
 * 后面的行写坏（真机实测把 SerialCode 和后续注册表节名截断）。这里按行处理，并用
 * ISO-8859-1 保持原始字节不变，只对目标节/值做替换；非 ASCII 字符按 Wine 的 {@code \xNNNN}
 * 转义写回。
 */
public final class ToriiRegistryFile {
    private static final String TAG = "ToriiReg";

    private ToriiRegistryFile() {}

    /** 写入或更新一个字符串值；文件不存在或写入失败返回 false。 */
    public static boolean setStringValue(File file, String key, String name, String value) {
        return setStringValues(file, key, new String[]{name}, new String[]{value});
    }

    /** 一次读写成节内的多个字符串值；未见差异时不重写并返回 false。 */
    public static boolean setStringValues(File file, String key, String[] names, String[] values) {
        if (names == null || values == null || names.length != values.length || names.length == 0) {
            return false;
        }
        String[] lineValues = new String[values.length];
        for (int i = 0; i < values.length; i++) {
            lineValues[i] = "\"" + escapeWine(values[i]) + "\"";
        }
        return writeValues(file, key, names, lineValues);
    }

    /** 一次读写成节内的多个 DWORD 值；已有值按名称就地更新，缺失值补到节头后，
     * 只改动目标节内的目标行，其余字节原样保留。值全部一致时不重写并返回 false。
     */
    public static boolean setDwordValues(File file, String key, String[] names, int[] values) {
        if (names == null || values == null || names.length != values.length || names.length == 0) {
            return false;
        }
        String[] lineValues = new String[values.length];
        for (int i = 0; i < values.length; i++) {
            lineValues[i] = "dword:" + String.format(Locale.ENGLISH, "%08x", values[i] & 0xffffffffL);
        }
        return writeValues(file, key, names, lineValues);
    }

    /** 写入一个节里的多个值；valueLiterals 是等号右侧的原始文本（含引号或 dword: 前缀）。 */
    private static boolean writeValues(File file, String key, String[] names, String[] valueLiterals) {
        if (file == null || !file.isFile()) return false;
        if (names == null || valueLiterals == null || names.length != valueLiterals.length) return false;
        try {
            String text = new String(FileUtils.read(file), StandardCharsets.ISO_8859_1);
            String escapedKey = escapeWine(key);
            List<String> lines = splitLines(text);
            int sectionStart = -1;
            for (int i = 0; i < lines.size(); i++) {
                if (isSectionHeader(lines.get(i), escapedKey)) {
                    sectionStart = i;
                    break;
                }
            }
            boolean changed = false;
            if (sectionStart >= 0) {
                int sectionEnd = lines.size();
                for (int i = sectionStart + 1; i < lines.size(); i++) {
                    if (lines.get(i).startsWith("[")) {
                        sectionEnd = i;
                        break;
                    }
                }
                List<String> missing = new ArrayList<>();
                for (int v = 0; v < names.length; v++) {
                    String escapedName = escapeWine(names[v]);
                    String prefix = "\"" + escapedName + "\"=";
                    String lineValue = prefix + valueLiterals[v];
                    int valueLine = -1;
                    for (int i = sectionStart + 1; i < sectionEnd; i++) {
                        if (lines.get(i).startsWith(prefix)) {
                            valueLine = i;
                            break;
                        }
                    }
                    if (valueLine >= 0) {
                        if (!lines.get(valueLine).equals(lineValue)) {
                            lines.set(valueLine, lineValue);
                            changed = true;
                        }
                    }
                    else {
                        missing.add(lineValue);
                    }
                }
                if (!missing.isEmpty()) {
                    int insertAt = sectionStart + 1;
                    if (insertAt < sectionEnd && lines.get(insertAt).startsWith("#time=")) insertAt++;
                    lines.addAll(insertAt, missing);
                    changed = true;
                }
            }
            else {
                if (!lines.isEmpty() && !lines.get(lines.size() - 1).isEmpty()) lines.add("");
                lines.add("[" + escapedKey + "] " + (System.currentTimeMillis() / 1000L));
                lines.add("#time=1da000000000000");
                for (int v = 0; v < names.length; v++) {
                    lines.add("\"" + escapeWine(names[v]) + "\"=" + valueLiterals[v]);
                }
                lines.add("");
                changed = true;
            }
            if (!changed) return false;
            return writeLines(file, lines);
        }
        catch (Throwable t) {
            Log.w(TAG, "set " + key + " failed: " + t);
            return false;
        }
    }

    /** 节头匹配：`[escapedKey]` 后跟时间戳；Wine 键名大小写不敏感。 */
    private static boolean isSectionHeader(String line, String escapedKey) {
        if (line == null || !line.startsWith("[")) return false;
        int close = escapedKey.length() + 1;
        if (line.length() <= close || line.charAt(close) != ']') return false;
        return line.regionMatches(true, 1, escapedKey, 0, escapedKey.length());
    }

    /** 删除指定节里「值数据等于给定文件名」的字符串值（用于清理别名字体残留的 Fonts 注册）。 */
    public static boolean removeStringValuesByData(File file, String key, java.util.Set<String> dataValues) {
        if (file == null || !file.isFile() || dataValues == null || dataValues.isEmpty()) return false;
        try {
            String text = new String(FileUtils.read(file), StandardCharsets.ISO_8859_1);
            String escapedKey = escapeWine(key);
            List<String> lines = splitLines(text);
            int sectionStart = -1;
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).startsWith("[" + escapedKey + "]")) {
                    sectionStart = i;
                    break;
                }
            }
            if (sectionStart < 0) return false;
            boolean changed = false;
            int i = sectionStart + 1;
            while (i < lines.size() && !lines.get(i).startsWith("[")) {
                String line = lines.get(i);
                if (line.startsWith("\"")) {
                    int eq = line.indexOf("\"=\"");
                    if (eq > 0 && line.endsWith("\"")) {
                        String data = line.substring(eq + 3, line.length() - 1);
                        if (dataValues.contains(data)) {
                            lines.remove(i);
                            changed = true;
                            continue;
                        }
                    }
                }
                i++;
            }
            if (!changed) return false;
            return writeLines(file, lines);
        }
        catch (Throwable t) {
            Log.w(TAG, "remove values failed: " + t);
            return false;
        }
    }

    /** 删除指定节里指定名字的字符串值。 */
    public static boolean removeStringValuesByName(File file, String key, java.util.Set<String> names) {
        if (file == null || !file.isFile() || names == null || names.isEmpty()) return false;
        try {
            String text = new String(FileUtils.read(file), StandardCharsets.ISO_8859_1);
            String escapedKey = escapeWine(key);
            List<String> lines = splitLines(text);
            int sectionStart = -1;
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).startsWith("[" + escapedKey + "]")) {
                    sectionStart = i;
                    break;
                }
            }
            if (sectionStart < 0) return false;
            boolean changed = false;
            int i = sectionStart + 1;
            while (i < lines.size() && !lines.get(i).startsWith("[")) {
                String line = lines.get(i);
                if (line.startsWith("\"")) {
                    int eq = line.indexOf("\"=");
                    if (eq > 1) {
                        String name = line.substring(1, eq);
                        if (names.contains(name)) {
                            lines.remove(i);
                            changed = true;
                            continue;
                        }
                    }
                }
                i++;
            }
            if (!changed) return false;
            return writeLines(file, lines);
        }
        catch (Throwable t) {
            Log.w(TAG, "remove values by name failed: " + t);
            return false;
        }
    }

    /** 修复旧 WineRegistryEditor 在 user.reg 上写坏的已知行。 */
    public static boolean repairKnownCorruption(File file) {
        if (file == null || !file.isFile()) return false;
        try {
            String text = new String(FileUtils.read(file), StandardCharsets.ISO_8859_1);
            String fixed = text
                .replace("\"Serial\"1000000008\"00008\"", "\"SerialCode\"=\"1000000008\"")
                .replace("[Softw\"1000000008\"\\\\kumanomisoft", "[Software\\\\kumanomisoft")
                .replace("[Softw\"1000000008\"Node", "[Software\\\\Wow6432Node");
            if (fixed.equals(text)) return false;
            file.setWritable(true);
            boolean ok = FileUtils.write(file, fixed.getBytes(StandardCharsets.ISO_8859_1));
            if (ok) Log.i(TAG, "repaired corrupted registry lines in " + file.getName());
            return ok;
        }
        catch (Throwable t) {
            Log.w(TAG, "repair failed: " + t);
            return false;
        }
    }

    private static List<String> splitLines(String text) {
        List<String> lines = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                String line = text.substring(start, i);
                if (line.endsWith("\r")) line = line.substring(0, line.length() - 1);
                lines.add(line);
                start = i + 1;
            }
        }
        if (start < text.length()) lines.add(text.substring(start));
        return lines;
    }

    private static boolean writeLines(File file, List<String> lines) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(lines.get(i));
        }
        if (lines.isEmpty() || !lines.get(lines.size() - 1).isEmpty()) sb.append('\n');
        file.setWritable(true);
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(sb.toString().getBytes(StandardCharsets.ISO_8859_1));
            return true;
        }
        catch (Throwable t) {
            Log.w(TAG, "write failed: " + t);
            return false;
        }
    }

    private static String escapeWine(String value) {
        if (value == null) return "";
        StringBuilder sb = new StringBuilder(value.length() + 8);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\\') sb.append("\\\\");
            else if (c == '"') sb.append("\\\"");
            else if (c == '\n') sb.append("\\n");
            else if (c == '\r') sb.append("\\r");
            else if (c < 0x20 || c > 0x7e) sb.append(String.format("\\x%04x", (int) c));
            else sb.append(c);
        }
        return sb.toString();
    }
}
