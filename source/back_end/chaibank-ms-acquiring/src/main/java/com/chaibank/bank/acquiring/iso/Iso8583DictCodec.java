package com.chaibank.acquiring.iso;

import com.chaibank.acquiring.entity.Iso8583Field;
import com.chaibank.common.BizException;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 按 {@code bank_iso8583_field} 字典真实组包与解析的 8583 编解码。
 *
 * <p>与 {@link Iso8583Codec} 的区别：那个是固定「3 位长度 + 值」的简化演示串，
 * 只能人眼看，接不了对端；这里按字典里每个域的 {@code dataType} 走真实报文口径：
 * <ul>
 *   <li>FIXED：定长。数字域左补 0，字符域右补空格；</li>
 *   <li>LLVAR：2 位长度前缀 + 值；LLLVAR：3 位长度前缀 + 值；</li>
 *   <li>BINARY：值以十六进制串传入，长度前缀按字节数计，定长域长度即字节数。</li>
 * </ul>
 *
 * <p>位图按需扩展：只用 1~64 域时只有主位图（16 位十六进制）；出现 65 域以上时主位图第 1 位置 1
 * 并追加次位图；出现 129 域以上再追加三级位图（字典目前最大 128，预留）。
 *
 * <p>报文整体以 ASCII 文本拼接（二进制域用十六进制字符表达），对外同时给 hex 串与可读串，
 * 与真实系统的字节流只差一层 hex/bytes 转换，方便排查时逐域对照。
 */
public final class Iso8583DictCodec {

    /** DE1 的标志位：置 1 表示后面还有下一张位图。 */
    private static final int BITMAP_SECONDARY_FLAG = 1;

    private Iso8583DictCodec() {
    }

    /**
     * 组包结果。
     *
     * @param message  可读报文（ASCII 文本，二进制域为十六进制字符）
     * @param hex      报文字节流的十六进制串
     * @param mti      报文类型
     * @param bitmap   主位图 + 次位图（十六进制）
     * @param fields   实际出现的域
     * @param mac      DE128 MAC，未带 MAC 时为空串
     * @param macInput MAC 待签串（hex），便于对端复算
     * @param bytes    报文字节数
     */
    public record Packed(String message, String hex, String mti, String bitmap,
                         Map<Integer, String> fields, String mac, String macInput, int bytes) {
    }

    /**
     * 解包结果。
     *
     * @param message  可读报文
     * @param mti      报文类型
     * @param bitmap   位图
     * @param fields   域号 → 值（按升序）
     * @param mac      DE128 里带的 MAC，未带为空串
     * @param macValid MAC 校验结论；未带 MAC 时为 null
     * @param bytes    报文字节数
     */
    public record Parsed(String message, String mti, String bitmap, Map<Integer, String> fields,
                         String mac, Boolean macValid, int bytes) {
    }

    /**
     * 组包。
     *
     * @param mti     报文类型，4 位数字，如 0200
     * @param values  域号 → 值；BINARY 域传十六进制串
     * @param dict    域字典（按域号升序）
     * @param macKey  MAC 密钥（32 位十六进制），为 null 表示不打 MAC
     * @return 组包结果
     */
    public static Packed pack(String mti, Map<Integer, String> values, List<Iso8583Field> dict, String macKey) {
        if (mti == null || !mti.matches("\\d{4}")) {
            throw new BizException("MTI 必须是 4 位数字");
        }
        Map<Integer, Iso8583Field> spec = index(dict);
        TreeMap<Integer, String> sorted = new TreeMap<>(values);
        // 传了密钥就按 DE128 打 MAC，128 域的值由本方法自己算，调用方不用传
        boolean withMac = macKey != null && !macKey.isBlank() && spec.containsKey(128);
        if (withMac) {
            sorted.put(128, "");
        }
        int maxNo = sorted.isEmpty() ? 0 : sorted.lastKey();
        if (maxNo > 192) {
            throw new BizException("域号超出 8583 三级位图上限：" + maxNo);
        }
        String bitmap = bitmapOf(sorted.keySet());

        StringBuilder body = new StringBuilder();
        for (Map.Entry<Integer, String> e : sorted.entrySet()) {
            Iso8583Field f = spec.get(e.getKey());
            if (f == null) {
                throw new BizException("域 " + e.getKey() + " 不在字典内，先补 bank_iso8583_field");
            }
            if (e.getKey() == 128) {
                continue;
            }
            body.append(encode(f, e.getValue()));
        }
        String prefix = mti + bitmap + body;
        String mac = "";
        String macInput = "";
        if (!sorted.isEmpty() && sorted.containsKey(128) && macKey != null) {
            macInput = toHex(prefix);
            mac = IsoMac.mac(macInput, macKey);
            body.append(mac);
        }
        String message = mti + bitmap + body;
        Map<Integer, String> echo = new LinkedHashMap<>(sorted);
        if (!mac.isEmpty()) {
            echo.put(128, mac);
        }
        return new Packed(message, toHex(message), mti, bitmap, echo, mac, macInput,
                message.getBytes(StandardCharsets.US_ASCII).length);
    }

    /**
     * 解包。
     *
     * @param hex     报文字节流十六进制串；也接受直接传可读报文
     * @param dict    域字典
     * @param macKey  MAC 密钥，为 null 表示不校验
     * @return 解包结果
     */
    public static Parsed parse(String hex, List<Iso8583Field> dict, String macKey) {
        return parse(hex, dict, macKey, null);
    }

    /**
     * 解包（可指定报文形态）。
     *
     * @param hex     报文
     * @param dict    域字典
     * @param macKey  MAC 密钥
     * @param format  hex / text / 空（自动判别）
     * @return 解包结果
     */
    public static Parsed parse(String hex, List<Iso8583Field> dict, String macKey, String format) {
        if (hex == null || hex.isBlank()) {
            throw new BizException("报文不能为空");
        }
        String text = normalize(hex, format);
        if (text.length() < 20) {
            throw new BizException("报文长度不足，至少 MTI 4 位 + 主位图 16 位");
        }
        Map<Integer, Iso8583Field> spec = index(dict);
        String mti = text.substring(0, 4);
        StringBuilder bits = new StringBuilder(toBits(text.substring(4, 20)));
        StringBuilder bitmap = new StringBuilder(text.substring(4, 20));
        int pos = 20;
        int level = 1;
        while (bits.charAt((level - 1) * 64) == '1' && level < 3) {
            if (text.length() < pos + 16) {
                throw new BizException("位图声明了扩展位图，但报文长度不足");
            }
            String next = text.substring(pos, pos + 16);
            bits.append(toBits(next));
            bitmap.append(next);
            pos += 16;
            level++;
        }
        Map<Integer, String> fields = new LinkedHashMap<>();
        String mac = "";
        String macInput = "";
        for (int no = 2; no <= bits.length(); no++) {
            if (bits.charAt(no - 1) != '1') {
                continue;
            }
            Iso8583Field f = spec.get(no);
            if (f == null) {
                throw new BizException("位图第 " + no + " 位置 1，但字典里没有该域");
            }
            int len;
            int prefixLen;
            if ("LLVAR".equalsIgnoreCase(f.getDataType())) {
                prefixLen = 2;
                require(text, pos, prefixLen);
                len = digits(text.substring(pos, pos + prefixLen));
            } else if ("LLLVAR".equalsIgnoreCase(f.getDataType())) {
                prefixLen = 3;
                require(text, pos, prefixLen);
                len = digits(text.substring(pos, pos + prefixLen));
            } else {
                prefixLen = 0;
                len = f.getMaxLen() == null ? 0 : f.getMaxLen();
            }
            pos += prefixLen;
            int chars = isBinary(f) ? len * 2 : len;
            require(text, pos, chars);
            String value = text.substring(pos, pos + chars);
            if (no == 128) {
                mac = value;
                macInput = toHex(text.substring(0, pos));
            } else {
                fields.put(no, isBinary(f) ? value.toUpperCase() : value.trim());
            }
            pos += chars;
        }
        Boolean macValid = null;
        if (!mac.isEmpty() && macKey != null) {
            macValid = IsoMac.verify(macInput, macKey, mac);
        }
        return new Parsed(text, mti, bitmap.toString(), fields, mac, macValid,
                text.getBytes(StandardCharsets.US_ASCII).length);
    }

    /** 单个域编码：定长按数字/字符分别补位，变长带长度前缀。 */
    private static String encode(Iso8583Field f, String raw) {
        String v = raw == null ? "" : raw;
        boolean binary = isBinary(f);
        int maxLen = f.getMaxLen() == null ? 0 : f.getMaxLen();
        String type = f.getDataType() == null ? "FIXED" : f.getDataType().toUpperCase();
        if (binary) {
            v = v.toUpperCase();
            if (v.length() % 2 != 0) {
                throw new BizException("域 " + f.getFieldNo() + " 是二进制域，十六进制串长度须为偶数");
            }
            int bytes = v.length() / 2;
            if (!"LLVAR".equals(type) && !"LLLVAR".equals(type)) {
                if (bytes != maxLen) {
                    throw new BizException("域 " + f.getFieldNo() + " 定长 " + maxLen + " 字节，实际 " + bytes);
                }
                return v;
            }
            if (bytes > maxLen) {
                throw new BizException("域 " + f.getFieldNo() + " 超过最大长度 " + maxLen);
            }
            return prefix(type, bytes) + v;
        }
        boolean numeric = f.getFormatDesc() != null && f.getFormatDesc().startsWith("n");
        if (!"LLVAR".equals(type) && !"LLLVAR".equals(type)) {
            if (v.length() > maxLen) {
                throw new BizException("域 " + f.getFieldNo() + " 超过定长 " + maxLen + "：" + v);
            }
            if (numeric) {
                if (!v.isEmpty() && !v.matches("\\d+")) {
                    throw new BizException("域 " + f.getFieldNo() + " 是数字域：" + v);
                }
                return "0".repeat(maxLen - v.length()) + v;
            }
            return v + " ".repeat(maxLen - v.length());
        }
        if (v.length() > maxLen) {
            throw new BizException("域 " + f.getFieldNo() + " 超过最大长度 " + maxLen + "：" + v);
        }
        if (numeric && !v.isEmpty() && !v.matches("\\d+")) {
            throw new BizException("域 " + f.getFieldNo() + " 是数字域：" + v);
        }
        return prefix(type, v.length()) + v;
    }

    private static String prefix(String type, int len) {
        String digits = type.equals("LLVAR") ? String.format("%02d", len) : String.format("%03d", len);
        if (len > 99 && type.equals("LLVAR")) {
            throw new BizException("LLVAR 长度不能超过 99：" + len);
        }
        if (len > 999) {
            throw new BizException("变长域长度不能超过 999：" + len);
        }
        return digits;
    }

    /**
     * 是否二进制域：类型标 BINARY 或格式说明以 b 开头（如 b8、b..999）。
     *
     * <p>卡组织的 IC 数据（DE55）在字典里类型写 LLLVAR、格式写 b..999，
     * 表示「长度以字节计、值按十六进制传」，按 b 前缀识别才不会把字节长度算成字符长度。
     */
    private static boolean isBinary(Iso8583Field f) {
        if ("BINARY".equalsIgnoreCase(f.getDataType())) {
            return true;
        }
        return f.getFormatDesc() != null && f.getFormatDesc().trim().toLowerCase().startsWith("b");
    }

    /** 域号集合 → 主/次/三级位图（十六进制，未用的位图整段不出现）。 */
    private static String bitmapOf(Iterable<Integer> nos) {
        boolean[] bits = new boolean[193];
        for (Integer no : nos) {
            if (no != null && no >= 2 && no <= 192) {
                bits[no] = true;
            }
        }
        boolean secondary = false;
        boolean tertiary = false;
        for (int i = 65; i <= 128; i++) {
            secondary |= bits[i];
        }
        for (int i = 129; i <= 192; i++) {
            tertiary |= bits[i];
        }
        bits[BITMAP_SECONDARY_FLAG] = secondary;
        if (secondary) {
            bits[65] = tertiary;
        }
        StringBuilder sb = new StringBuilder(48);
        sb.append(toHexBitmap(bits, 1, 64));
        if (secondary) {
            sb.append(toHexBitmap(bits, 65, 128));
        }
        if (tertiary) {
            sb.append(toHexBitmap(bits, 129, 192));
        }
        return sb.toString();
    }

    private static String toHexBitmap(boolean[] bits, int from, int to) {
        StringBuilder hex = new StringBuilder(16);
        for (int i = from; i <= to; i += 4) {
            int nibble = 0;
            for (int j = 0; j < 4; j++) {
                nibble = (nibble << 1) | (bits[i + j] ? 1 : 0);
            }
            hex.append(Integer.toHexString(nibble).toUpperCase());
        }
        return hex.toString();
    }

    private static String toBits(String hex) {
        StringBuilder bits = new StringBuilder(64);
        for (char c : hex.toCharArray()) {
            bits.append(String.format("%4s", Integer.toBinaryString(Integer.parseInt(String.valueOf(c), 16)))
                    .replace(' ', '0'));
        }
        return bits.toString();
    }

    private static int digits(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            throw new BizException("变长域长度前缀不是数字：" + s);
        }
    }

    private static void require(String text, int pos, int len) {
        if (text.length() < pos + len) {
            throw new BizException("报文在第 " + pos + " 位截断，需要 " + len + " 个字符");
        }
    }

    /**
     * 报文形态归一：显式给了 hex/text 就照办，没给就看解出来像不像 8583。
     *
     * <p>纯数字域拼出来的可读报文本身就全是十六进制字符（如 PAN、金额），
     * 光看字符集会把可读报文误当 hex 解，所以这里解一遍再看 MTI 与位图是否成立。
     */
    private static String normalize(String raw, String format) {
        String trimmed = raw.trim();
        String cleaned = trimmed.replaceAll("\\s", "");
        boolean hexLike = cleaned.matches("(?i)[0-9a-f]+") && cleaned.length() % 2 == 0;
        if ("text".equalsIgnoreCase(format)) {
            return trimmed;
        }
        if (!hexLike) {
            return trimmed;
        }
        String decoded = fromHex(cleaned);
        boolean looksLikeMessage = decoded.length() >= 20
                && decoded.substring(0, 4).matches("\\d{4}")
                && decoded.substring(4, 20).matches("(?i)[0-9a-f]{16}");
        if ("hex".equalsIgnoreCase(format)) {
            return looksLikeMessage ? decoded : trimmed;
        }
        return looksLikeMessage ? decoded : trimmed;
    }
    private static Map<Integer, Iso8583Field> index(List<Iso8583Field> dict) {
        Map<Integer, Iso8583Field> map = new LinkedHashMap<>();
        dict.forEach(f -> map.put(f.getFieldNo(), f));
        return map;
    }

    private static String toHex(String text) {
        StringBuilder sb = new StringBuilder(text.length() * 2);
        for (byte b : text.getBytes(StandardCharsets.US_ASCII)) {
            sb.append(String.format("%02X", b));
        }
        return sb.toString();
    }

    private static String fromHex(String hex) {
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return new String(out, StandardCharsets.US_ASCII);
    }
}