package com.chaibank.portal.sign;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.common.BizException;

import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 合作方接口验签。
 *
 * <p>规则（与 ChaiPay 侧签名器一致）：
 * <pre>
 * canonical = method + "\n" + path(含 query) + "\n" + timestamp + "\n" + nonce + "\n" + sha256Hex(body)
 * signature = Base64( ECDSA-SHA256( canonical, 合作方私钥 ) )
 * </pre>
 *
 * <p>三个防重放约束：时间戳 5 分钟内、nonce 一次性、公钥状态必须 ACTIVE。
 * 演示环境不做 CA，公钥登记在 partner_key 表；生产换成 CA 证书只需改公钥来源。
 */
@Service
public class ApiSignatureService extends ServiceImpl<PartnerKeyMapper, PartnerKey> {

    /** 时间戳允许的偏移，秒。 */
    private static final long MAX_SKEW_SECONDS = 300;

    /** 已用 nonce，演示放内存，生产换 Redis。 */
    private final Map<String, Long> usedNonces = new ConcurrentHashMap<>();

    /** 按编码取公钥。 */
    public PartnerKey require(String partnerCode) {
        PartnerKey key = getOne(Wrappers.<PartnerKey>lambdaQuery()
                .eq(PartnerKey::getPartnerCode, partnerCode));
        if (key == null) {
            throw new BizException("未登记的合作方：" + partnerCode);
        }
        if (!"ACTIVE".equals(key.getStatus())) {
            throw new BizException("合作方公钥已停用：" + partnerCode);
        }
        return key;
    }

    /**
     * 校验签名，任何一环不通过都抛业务异常，由过滤器统一转 401。
     *
     * @param partnerCode 合作方编码
     * @param timestamp   秒级时间戳
     * @param nonce       一次性随机串
     * @param method      HTTP 方法
     * @param path        路径含 query
     * @param body        请求体原始字节
     * @param signature   Base64 签名
     */
    public void verify(String partnerCode, String timestamp, String nonce, String method,
                       String path, byte[] body, String signature) {
        if (blank(partnerCode) || blank(timestamp) || blank(nonce) || blank(signature)) {
            throw new BizException("缺少签名头：X-Partner-Id / X-Timestamp / X-Nonce / X-Signature");
        }
        long ts;
        try {
            ts = Long.parseLong(timestamp);
        } catch (NumberFormatException e) {
            throw new BizException("时间戳格式错误");
        }
        long now = Instant.now().getEpochSecond();
        if (Math.abs(now - ts) > MAX_SKEW_SECONDS) {
            throw new BizException("请求已过期，请校准系统时间");
        }
        pruneNonces(now);
        if (usedNonces.putIfAbsent(nonce, ts) != null) {
            throw new BizException("nonce 已被使用，疑似重放");
        }
        PartnerKey key = require(partnerCode);
        String canonical = canonical(method, path, timestamp, nonce, body);
        try {
            PublicKey publicKey = KeyFactory.getInstance("EC")
                    .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(key.getPublicKey())));
            byte[] signBytes = Base64.getDecoder().decode(signature);
            byte[] data = canonical.getBytes(StandardCharsets.UTF_8);
            // Java 签名是 DER 编码，.NET / JS 默认给 r||s（P1363），两种都认，接入方少踩坑
            for (String alg : new String[] {key.getKeyAlg(), key.getKeyAlg() + "inP1363Format"}) {
                try {
                    Signature verifier = Signature.getInstance(alg);
                    verifier.initVerify(publicKey);
                    verifier.update(data);
                    if (verifier.verify(signBytes)) {
                        return;
                    }
                } catch (Exception ignore) {
                    // DER 解析失败就换 P1363 再试，两种格式都不通过才算签名错误
                }
            }
            throw new BizException("签名校验不通过");
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("签名校验异常：" + e.getMessage());
        }
    }

    /** 拼接待签串，两边必须完全一致。 */
    public static String canonical(String method, String path, String timestamp, String nonce, byte[] body) {
        return method.toUpperCase() + "\n" + path + "\n" + timestamp + "\n" + nonce + "\n" + sha256Hex(body);
    }

    /** 请求体摘要。 */
    public static String sha256Hex(byte[] body) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(body == null ? new byte[0] : body);
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    /** 清掉过期 nonce，避免内存无限涨。 */
    private void pruneNonces(long now) {
        usedNonces.entrySet().removeIf(e -> now - e.getValue() > MAX_SKEW_SECONDS * 2);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}