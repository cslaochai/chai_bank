package com.csb.bank.acquiring.iso;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;

/**
 * ISO 9797-1 MAC 算法 3（演示实现）。
 *
 * <p>卡组织（Visa / 银联）的报文完整性靠 MAC：把 MTI、位图与 1~63 域拼成待签串，
 * 单 DES-CBC 迭代取最后一块，再用双倍长密钥做「解密-加密」收尾，截取 8 字节作为 MAC，
 * 放在 DE64（或 DE128）。收单方与发卡方各自算一遍，对不上整笔报文直接拒绝。
 *
 * <p>这里用 JDK 自带 DES/DESede，不引第三方库；密钥固定从配置读，演示环境不做真实密钥交换。
 */
public final class IsoMac {

    private IsoMac() {
    }

    /**
     * 计算 MAC。
     *
     * @param dataHex 待签串（报文十六进制串，不含 MAC 域本身）
     * @param keyHex  32 位十六进制密钥（16 字节，前 8 字节 K1、后 8 字节 K2）
     * @return 16 位十六进制 MAC
     */
    public static String mac(String dataHex, String keyHex) {
        byte[] key = fromHex(keyHex);
        byte[] data = dataHex.getBytes(StandardCharsets.US_ASCII);
        byte[] padded = padding(data);
        try {
            // 第一步：K1 做 DES-CBC，取最后一块
            Cipher cbc = Cipher.getInstance("DES/CBC/NoPadding");
            cbc.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, 0, 8, "DES"),
                    new javax.crypto.spec.IvParameterSpec(new byte[8]));
            byte[] enc = cbc.doFinal(padded);
            byte[] last = new byte[8];
            System.arraycopy(enc, enc.length - 8, last, 0, 8);

            // 第二步：K2 解密、K1 再加密（双倍长密钥收尾）
            Cipher des = Cipher.getInstance("DES/ECB/NoPadding");
            des.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, 8, 8, "DES"));
            byte[] mid = des.doFinal(last);
            des.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, 0, 8, "DES"));
            return toHex(des.doFinal(mid));
        } catch (Exception e) {
            throw new IllegalStateException("MAC 计算失败：" + e.getMessage(), e);
        }
    }

    /**
     * 校验 MAC。
     *
     * @param dataHex 待签串
     * @param keyHex  密钥
     * @param macHex  报文里带的 MAC
     * @return 是否一致
     */
    public static boolean verify(String dataHex, String keyHex, String macHex) {
        if (macHex == null) {
            return false;
        }
        return mac(dataHex, keyHex).equalsIgnoreCase(macHex.trim());
    }

    /** ISO 9797-1 padding method 1：补 0x00 到 8 的整数倍。 */
    private static byte[] padding(byte[] data) {
        int len = (data.length + 7) / 8 * 8;
        byte[] out = new byte[len == 0 ? 8 : len];
        System.arraycopy(data, 0, out, 0, data.length);
        return out;
    }

    private static byte[] fromHex(String hex) {
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02X", b));
        }
        return sb.toString();
    }
}