package com.chaibank.operator.service;

import com.chaibank.common.BizException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/** 口令散列：与 bank_user 同一口径，SHA-256 小写十六进制。 */
public final class Sha {

    private Sha() {
    }

    /**
     * 计算散列。
     *
     * @param raw 明文
     * @return 64 位十六进制
     */
    public static String hash(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new BizException("口令散列失败");
        }
    }
}