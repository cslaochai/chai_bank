package com.chaibank.acquiring.iso;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * ISO 8583 报文编解码（演示用的简化实现）。
 *
 * <p>结构与真实报文一致：MTI（4 位）+ 位图 + 按域号升序拼接的域值；域值前带 3 位十进制长度，
 * 整个报文最终以十六进制串落库，便于排查时逐域对照。
 *
 * <p>位图支持主位图 + 次位图：只要用到 65 域以上（如 0200/0420 的 DE90 原始数据元），
 * 第 1 位自动置 1 并追加 16 位十六进制的次位图。真实系统用 BCD / 二进制位图，这里只保留可读性。
 */
public final class Iso8583Codec {

    private Iso8583Codec() {
    }

    /**
     * 组包。
     *
     * @param mti    报文类型，如 0100
     * @param fields 域号 → 值
     * @return 十六进制报文
     */
    public static String pack(String mti, Map<Integer, String> fields) {
        boolean secondary = fields.keySet().stream().anyMatch(no -> no > 64);
        StringBuilder bits = new StringBuilder(128);
        for (int i = 1; i <= 128; i++) {
            if (i == 1) {
                // 第 1 位表示「后面还有次位图」
                bits.append(secondary ? '1' : '0');
                continue;
            }
            bits.append(fields.containsKey(i) ? '1' : '0');
        }
        String bitmap = toHexBitmap(bits.substring(0, 64))
                + (secondary ? toHexBitmap(bits.substring(64)) : "");
        StringBuilder body = new StringBuilder();
        new java.util.TreeMap<>(fields).forEach((no, v) -> {
            // 域名长度按字符计，与解包时的 substring 口径保持一致（中文商户名不会把长度算乱）
            body.append(String.format("%03d", v.length())).append(v);
        });
        String text = mti + bitmap + body;
        return toHex(text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 解包，用于展示与回归校验。
     *
     * @param hex 十六进制报文
     * @return 域号 → 值（含 0 号位放 MTI）
     */
    public static Map<Integer, String> unpack(String hex) {
        Map<Integer, String> out = new LinkedHashMap<>();
        if (hex == null || hex.length() < 20) {
            return out;
        }
        String text = new String(fromHex(hex), StandardCharsets.UTF_8);
        String mti = text.substring(0, 4);
        out.put(0, mti);
        String primary = text.substring(4, 20);
        StringBuilder bits = new StringBuilder(toBits(primary));
        int pos = 20;
        if (bits.charAt(0) == '1') {
            String secondary = text.substring(20, 36);
            bits.append(toBits(secondary));
            pos = 36;
        }
        for (int i = 2; i <= bits.length(); i++) {
            if (bits.charAt(i - 1) != '1') {
                continue;
            }
            int len = Integer.parseInt(text.substring(pos, pos + 3));
            pos += 3;
            out.put(i, text.substring(pos, pos + len));
            pos += len;
        }
        return out;
    }

    /** 16 位十六进制位图 → 64 个 0/1。 */
    private static String toBits(String hex) {
        StringBuilder bits = new StringBuilder(64);
        for (char c : hex.toCharArray()) {
            bits.append(String.format("%4s", Integer.toBinaryString(Integer.parseInt(String.valueOf(c), 16)))
                    .replace(' ', '0'));
        }
        return bits.toString();
    }

    /** 64 个 0/1 → 16 位十六进制。 */
    private static String toHexBitmap(String bits) {
        StringBuilder hex = new StringBuilder(16);
        for (int i = 0; i < 64; i += 4) {
            hex.append(Integer.toHexString(Integer.parseInt(bits.substring(i, i + 4), 2)).toUpperCase());
        }
        return hex.toString();
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02X", b));
        }
        return sb.toString();
    }

    private static byte[] fromHex(String hex) {
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }
}