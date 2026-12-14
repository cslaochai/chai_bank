package com.chaibank.acquiring.iso;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 授权报文的域拼装：把一笔授权翻译成 ISO 8583 的常用域。
 *
 * <p>只保留收单/发卡对账真正会看的域：卡号、处理码、金额、传输时间、STAN、RRN、
 * 受理终端与商户、币种、应答码。卡号用掩码后的形式，避免明文落库。
 */
public final class IsoAuthMessages {

    private static final DateTimeFormatter F7 = DateTimeFormatter.ofPattern("MMddHHmmss");
    private static final DateTimeFormatter F12 = DateTimeFormatter.ofPattern("HHmmss");
    private static final DateTimeFormatter F13 = DateTimeFormatter.ofPattern("MMdd");

    /** 币种 → ISO 4217 数字码。 */
    private static final Map<String, String> CURRENCY_NUMERIC = Map.of(
            "CNY", "156", "USD", "840", "SGD", "702", "HKD", "344",
            "EUR", "978", "KRW", "410", "JPY", "392", "GBP", "826");

    private IsoAuthMessages() {
    }

    /**
     * 组请求报文（0100）。
     *
     * @param authNo      授权流水号
     * @param cardMasked  掩码卡号
     * @param amountMinor 金额（分）
     * @param currency    币种
     * @param merchant    商户名称
     * @param mcc         商户类别码
     * @param channel     ECOM / POS
     * @return 十六进制报文
     */
    public static String request(String authNo, String cardMasked, long amountMinor, String currency,
                                 String merchant, String mcc, String channel) {
        return request("0100", authNo, cardMasked, amountMinor, currency, merchant, mcc, channel, "000000", null);
    }

    /**
     * 按指定报文类型组请求。0200 金融交易（请款）、0420 冲正（撤销）都走这里。
     *
     * @param mti           报文类型，0100 授权 / 0200 金融 / 0420 冲正
     * @param authNo        本笔流水号
     * @param cardMasked    掩码卡号
     * @param amountMinor   金额（分）
     * @param currency      币种
     * @param merchant      商户名称
     * @param mcc           商户类别码
     * @param channel       ECOM / POS
     * @param processingCode 处理码，消费与请款均为 000000
     * @param relatedAuthNo 原授权流水号，0200/0420 用它拼 DE90 原始数据元
     * @return 十六进制报文
     */
    public static String request(String mti, String authNo, String cardMasked, long amountMinor, String currency,
                                 String merchant, String mcc, String channel,
                                 String processingCode, String relatedAuthNo) {
        return Iso8583Codec.pack(mti, fields(mti, authNo, cardMasked, amountMinor, currency, merchant,
                mcc, channel, processingCode, relatedAuthNo));
    }

    /** 按指定报文类型组响应，多带 39 域应答码。 */
    public static String response(String mti, String authNo, String cardMasked, long amountMinor, String currency,
                                  String merchant, String mcc, String channel,
                                  String processingCode, String relatedAuthNo, String responseCode) {
        Map<Integer, String> f = fields(mti, authNo, cardMasked, amountMinor, currency, merchant,
                mcc, channel, processingCode, relatedAuthNo);
        f.put(39, responseCode == null ? "00" : responseCode);
        return Iso8583Codec.pack(mti, f);
    }

    /**
     * 组响应报文（0110），带应答码。
     *
     * @param authNo       授权流水号
     * @param cardMasked   掩码卡号
     * @param amountMinor  金额（分）
     * @param currency     币种
     * @param merchant     商户名称
     * @param mcc          商户类别码
     * @param channel      ECOM / POS
     * @param responseCode 应答码，00 表示批准
     * @return 十六进制报文
     */
    public static String response(String authNo, String cardMasked, long amountMinor, String currency,
                                 String merchant, String mcc, String channel, String responseCode) {
        Map<Integer, String> f = fields("0110", authNo, cardMasked, amountMinor, currency, merchant, mcc, channel,
                "000000", null);
        f.put(39, responseCode == null ? "00" : responseCode);
        return Iso8583Codec.pack("0110", f);
    }

    private static Map<Integer, String> fields(String mti, String authNo, String cardMasked, long amountMinor,
                                               String currency, String merchant, String mcc, String channel,
                                               String processingCode, String relatedAuthNo) {
        LocalDateTime now = LocalDateTime.now();
        Map<Integer, String> f = new LinkedHashMap<>();
        f.put(2, cardMasked);
        f.put(3, processingCode == null || processingCode.isBlank() ? "000000" : processingCode);
        f.put(4, String.format("%012d", amountMinor));
        f.put(7, now.format(F7));
        f.put(11, stan(authNo));
        f.put(12, now.format(F12));
        f.put(13, now.format(F13));
        f.put(18, mcc == null || mcc.isBlank() ? "5999" : mcc);
        f.put(22, "ECOM".equals(channel) ? "012" : "051");
        f.put(32, "chaibank01");
        f.put(37, rrn(authNo));
        f.put(41, "TERM0001");
        f.put(42, String.format("%-15s", truncate(merchant, 15)).replace(' ', '0'));
        f.put(49, CURRENCY_NUMERIC.getOrDefault(currency, "156"));
        // 0200 / 0420 必须带 DE90 原始数据元，否则发卡行无法把报文关联回原授权
        if (("0200".equals(mti) || "0420".equals(mti)) && relatedAuthNo != null) {
            f.put(90, "0100" + stan(relatedAuthNo) + now.format(F7) + "chaibank01");
        }
        return f;
    }

    /** STAN：取流水号后 6 位数字。 */
    private static String stan(String authNo) {
        String digits = authNo.replaceAll("\\D", "");
        if (digits.length() >= 6) {
            return digits.substring(digits.length() - 6);
        }
        return String.format("%06d", Math.abs(authNo.hashCode()) % 1_000_000);
    }

    /** RRN：流水号补足 12 位。 */
    private static String rrn(String authNo) {
        String digits = authNo.replaceAll("\\D", "");
        String tail = digits.length() > 12 ? digits.substring(digits.length() - 12) : digits;
        return String.format("%-12s", tail).replace(' ', '0');
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() > max ? s.substring(0, max) : s;
    }
}