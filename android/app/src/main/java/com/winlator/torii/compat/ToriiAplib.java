package com.winlator.torii.compat;

/** aPLib 解压器（mos9527/evbunpack 只读提取子集）。 */
public final class ToriiAplib {
    private static final int MAX_OUTPUT_BYTES = 128 * 1024 * 1024;

    private ToriiAplib() {}

    private static final class Buf {
        byte[] data;
        int len;
        final int limit;

        Buf(int cap, int limit) {
            this.limit = limit;
            data = new byte[Math.max(16, Math.min(cap, limit))];
        }

        void write(int b) {
            if (len == data.length) {
                int nextLen = (int) Math.min((long) data.length * 2, limit);
                if (nextLen <= data.length) {
                    throw new IllegalStateException("aPLib buffer limit exceeded");
                }
                byte[] next = new byte[nextLen];
                System.arraycopy(data, 0, next, 0, len);
                data = next;
            }
            data[len++] = (byte) b;
        }

        int get(int index) {
            return data[index] & 0xff;
        }
    }

    private static final class Bits {
        final byte[] src;
        final int end;
        int pos;
        int tag;
        int bitCount;

        Bits(byte[] src, int pos, int len) {
            this.src = src;
            this.pos = pos;
            this.end = pos + len;
        }

        int getBit() {
            bitCount--;
            if (bitCount < 0) {
                if (pos >= end) return 0;
                tag = src[pos++] & 0xff;
                bitCount = 7;
            }
            int bit = (tag >> 7) & 1;
            tag = (tag << 1) & 0xff;
            return bit;
        }

        long getGamma() {
            long result = 1;
            while (true) {
                result = (result << 1) + getBit();
                if (result > 0xffffffffL) return -1;
                if (getBit() == 0) break;
            }
            return result;
        }
    }

    /**
     * 解压一段 aPLib 数据，输出严格不超过本次 {@code maxOut}；超限或数据损坏返回 null。
     */
    public static byte[] decompress(byte[] src, int off, int len, int maxOut) {
        if (src == null || off < 0 || len <= 0 || off > src.length - len
            || maxOut <= 0 || maxOut > MAX_OUTPUT_BYTES) {
            return null;
        }
        Bits bits = new Bits(src, off, len);
        if (bits.pos >= bits.end) return null;
        Buf out = new Buf(Math.min(maxOut, 1 << 16), maxOut);
        out.write(src[bits.pos++] & 0xff);
        int r0 = -1;
        int lwm = 0;

        while (out.len < maxOut) {
            if (bits.pos >= bits.end && bits.bitCount < 0) break;
            if (bits.getBit() != 0) {
                if (bits.getBit() != 0) {
                    if (bits.getBit() != 0) {
                        int offs = 0;
                        for (int i = 0; i < 4; i++) offs = (offs << 1) + bits.getBit();
                        if (offs != 0) {
                            if (!copyMatch(out, offs, 1, maxOut)) return null;
                        }
                        else out.write(0);
                        lwm = 0;
                    }
                    else {
                        if (bits.pos >= bits.end) break;
                        int offs = src[bits.pos++] & 0xff;
                        int length = 2 + (offs & 1);
                        offs >>= 1;
                        if (offs != 0) {
                            if (!copyMatch(out, offs, length, maxOut)) return null;
                        }
                        else break;
                        r0 = offs;
                        lwm = 1;
                    }
                }
                else {
                    long gamma = bits.getGamma();
                    if (gamma < 0) return null;
                    int offs = (int) gamma;
                    if (lwm == 0 && offs == 2) {
                        offs = r0;
                        long length = bits.getGamma();
                        if (length < 0 || !copyMatch(out, offs, length, maxOut)) return null;
                    }
                    else {
                        offs = lwm == 0 ? offs - 3 : offs - 2;
                        offs <<= 8;
                        if (bits.pos >= bits.end) break;
                        offs += src[bits.pos++] & 0xff;
                        long length = bits.getGamma();
                        if (length < 0) return null;
                        if (offs >= 32000) length++;
                        if (offs >= 1280) length++;
                        if (offs < 128) length += 2;
                        if (!copyMatch(out, offs, length, maxOut)) return null;
                        r0 = offs;
                    }
                    lwm = 1;
                }
            }
            else {
                if (bits.pos >= bits.end) break;
                out.write(src[bits.pos++] & 0xff);
                lwm = 0;
            }
        }
        if (out.len == 0) return null;
        byte[] result = new byte[out.len];
        System.arraycopy(out.data, 0, result, 0, out.len);
        return result;
    }

    private static boolean copyMatch(Buf out, int offs, long length, int maxOut) {
        if (offs <= 0 || offs > out.len || length < 0) return false;
        if (length > maxOut - out.len) return false;
        int count = (int) length;
        for (int i = 0; i < count; i++) out.write(out.get(out.len - offs));
        return true;
    }
}
