package com.chaibank.acquiring.iso;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * 网络管理报文（0800 / 0810）。
 *
 * <p>金融交易之外的「链路自身」报文：签约登录（101）、回声测试（301）、密钥交换（161）、
 * 签退（201）。卡组织靠这组报文判断受理方链路是否活着，链路不通时金融报文会被直接拒收，
 * 所以收单系统上线第一件事是打 0800。
 *
 * <p>与金融报文一样带 DE64 MAC，收单方拿到 0810 先验 MAC 再信任应答码。
 */
public final class IsoNetworkMessages {

    private static final DateTimeFormatter F7 = DateTimeFormatter.ofPattern("MMddHHmmss");

    /** 网络管理码：01 签约、30 回声、16 密钥交换、20 签退（DE70 取六位，前导补 0）。 */
    public static final Map<String, String> MANAGE_CODES = Map.of(
            "SIGN_ON", "001001",
            "ECHO", "001301",
            "KEY_EXCHANGE", "001161",
            "SIGN_OFF", "001201");

    private IsoNetworkMessages() {
    }

    /**
     * 组 0800 请求。
     *
     * @param manageCode 网络管理码，见 {@link #MANAGE_CODES}
     * @param stan       流水号 6 位
     * @param keyHex     MAC 密钥
     * @return 十六进制报文（含 DE64）
     */
    public static String networkRequest(String manageCode, String stan, String keyHex) {
        Map<Integer, String> f = base("0800", manageCode, stan);
        return withMac(f, keyHex);
    }

    /**
     * 组 0810 响应。
     *
     * @param manageCode 网络管理码
     * @param stan       与请求一致的流水号
     * @param responseCode 应答码，00 正常
     * @param keyHex     MAC 密钥
     * @return 十六进制报文（含 DE64）
     */
    public static String networkResponse(String manageCode, String stan, String responseCode, String keyHex) {
        Map<Integer, String> f = base("0810", manageCode, stan);
        f.put(39, responseCode == null ? "00" : responseCode);
        return withMac(f, keyHex);
    }

    /**
     * 取出报文中用于验 MAC 的待签串：MTI + 位图 + 1~63 域，去掉 DE64。
     *
     * <p>不能用「截掉末尾 16 位」的偷懒做法：0800 带 DE70，域号比 64 大，MAC 不在报文尾部。
     * 这里解包后剔除 DE64 再按域号升序重打一次，得到与对端完全一致的可读前缀。
     *
     * @param hex 完整报文
     * @return 待签串（十六进制）
     */
    public static String macSource(String hex) {
        Map<Integer, String> fields = Iso8583Codec.unpack(hex);
        String mti = fields.getOrDefault(0, "0800");
        fields.remove(0);
        fields.remove(64);
        return Iso8583Codec.pack(mti, fields);
    }

    /** 从报文里取 DE64。 */
    public static String extractMac(String hex) {
        return Iso8583Codec.unpack(hex).getOrDefault(64, "");
    }

    private static Map<Integer, String> base(String mti, String manageCode, String stan) {
        LocalDateTime now = LocalDateTime.now();
        Map<Integer, String> f = new LinkedHashMap<>();
        f.put(7, now.format(F7));
        f.put(11, stan);
        f.put(24, manageCode.substring(0, 3));
        f.put(70, manageCode);
        return f;
    }

    /**
     * 先塞一个占位 MAC 打包，保证位图与真实报文一致；再按占位报文的待签串算 MAC、
     * 用真 MAC 重打一次。两次打包的位图与域值完全一致，只有 DE64 的值不同。
     */
    private static String withMac(Map<Integer, String> fields, String keyHex) {
        Map<Integer, String> draft = new TreeMap<>(fields);
        draft.put(64, "0000000000000000");
        String packedDraft = Iso8583Codec.pack(mtiOf(fields), draft);
        String mac = IsoMac.mac(macSource(packedDraft), keyHex);
        draft.put(64, mac);
        return Iso8583Codec.pack(mtiOf(fields), draft);
    }

    private static String mtiOf(Map<Integer, String> fields) {
        return fields.containsKey(39) ? "0810" : "0800";
    }
}