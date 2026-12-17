package com.chaibank.portal.sign;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.common.BizException;
import com.chaibank.portal.pki.PkiCrypto;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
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
 * <p>防线一共五道，任一不过都抛业务异常、由过滤器统一转 401：
 * <ol>
 *   <li>合作方与密钥标识：未登记、已停用、Key-Id 对不上都拒；多把启用钥时必须带 Key-Id</li>
 *   <li>有效期：生效时间未到、失效时间已过都拒</li>
 *   <li>IP 白名单：配了 allowed_ips 就只认名单里的来源</li>
 *   <li>防重放：时间戳 5 分钟内、nonce 一次性</li>
 *   <li>签名：SHA256withECDSA，DER 与 P1363 两种编码都认</li>
 * </ol>
 *
 * <p>演示环境不做 CA，公钥登记在 partner_key 表；生产换成 CA 证书只需改公钥来源。
 */
@Service
public class ApiSignatureService extends ServiceImpl<PartnerKeyMapper, PartnerKey> {

    /** 时间戳允许的偏移，秒。 */
    private static final long MAX_SKEW_SECONDS = 300;

    /** 已用 nonce，演示放内存，生产换 Redis。 */
    private final Map<String, Long> usedNonces = new ConcurrentHashMap<>();

    /** 每个合作方当前的配额窗口，演示放内存，生产换 Redis 令牌桶。 */
    private final Map<String, Window> quotas = new ConcurrentHashMap<>();

    /** 按合作方编码与密钥标识取公钥，未带标识时只认唯一启用钥。 */
    public PartnerKey resolve(String partnerCode, String keyId) {
        List<PartnerKey> active = list(Wrappers.<PartnerKey>lambdaQuery()
                .eq(PartnerKey::getPartnerCode, partnerCode)
                .eq(PartnerKey::getStatus, "ACTIVE")
                .orderByAsc(PartnerKey::getKeyId));
        if (active.isEmpty()) {
            throw new BizException("合作方未登记或公钥已停用：" + partnerCode);
        }
        if (blank(keyId)) {
            if (active.size() > 1) {
                throw new BizException("该合作方有多把启用密钥，请在 X-Key-Id 指定");
            }
            return active.get(0);
        }
        return active.stream()
                .filter(k -> keyId.equals(k.getKeyId()))
                .findFirst()
                .orElseThrow(() -> new BizException("密钥标识不存在或已停用：" + keyId));
    }

    /**
     * 只查时间戳与 nonce：证书模式下身份已由证书链证明，这里只挡重放。
     *
     * @param timestamp 秒级时间戳
     * @param nonce     一次性随机串
     */
    public void checkReplay(String timestamp, String nonce) {
        if (blank(timestamp) || blank(nonce)) {
            throw new BizException("缺少签名头：X-Timestamp / X-Nonce");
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
        if (usedNonces.putIfAbsent("nonce:" + nonce, ts) != null) {
            throw new BizException("nonce 已被使用，疑似重放");
        }
    }

    /**
     * 校验签名，任何一环不通过都抛业务异常，由过滤器统一转 401。
     *
     * @param partnerCode 合作方编码
     * @param keyId       密钥标识
     * @param clientIp    调用方 IP
     * @param timestamp   秒级时间戳
     * @param nonce       一次性随机串
     * @param method      HTTP 方法
     * @param path        路径含 query
     * @param body        请求体原始字节
     * @param signature   Base64 签名
     * @return 命中的公钥，供审计与最近使用时间回写
     */
    public PartnerKey verify(String partnerCode, String keyId, String clientIp, String timestamp, String nonce,
                             String method, String path, byte[] body, String signature) {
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

        PartnerKey key = resolve(partnerCode, keyId);
        LocalDateTime moment = LocalDateTime.now();
        if (!key.inWindow(moment)) {
            throw new BizException("公钥不在有效期内：" + partnerCode + "/" + key.getKeyId());
        }
        if (!ipAllowed(key, clientIp)) {
            throw new BizException("来源 IP " + clientIp + " 不在该合作方白名单内");
        }

        pruneNonces(now);
        if (usedNonces.putIfAbsent(partnerCode + ":" + key.getKeyId() + ":" + nonce, ts) != null) {
            throw new BizException("nonce 已被使用，疑似重放");
        }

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
                        return key;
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

    /**
     * 配额：按「合作方 + 密钥标识」秒级窗口计数，超过 QPS 返回 false。
     *
     * <p>按密钥而不是按合作方计，一个合作方挂了多把钥做灰度时才不会互相抢配额。
     *
     * @param key         公钥
     * @param defaultQps  未单独配置时的默认 QPS
     * @return 是否放行
     */
    public boolean acquire(PartnerKey key, int defaultQps) {
        int limit = key.getQps() == null || key.getQps() <= 0 ? defaultQps : key.getQps();
        if (limit <= 0) {
            return true;
        }
        long second = Instant.now().getEpochSecond();
        Window window = quotas.computeIfAbsent(key.getPartnerCode() + ":" + key.getKeyId(), k -> new Window());
        synchronized (window) {
            if (window.second != second) {
                window.second = second;
                window.count = 0;
            }
            window.count++;
            return window.count <= limit;
        }
    }

    /** 验签通过后回写最近使用时间；写失败不影响业务，审计里另有记录。 */
    public void touch(PartnerKey key) {
        try {
            key.setLastUsedAt(LocalDateTime.now());
            updateById(key);
        } catch (RuntimeException ignore) {
            // 最近使用时间只是运维字段，不因写失败拒绝业务
        }
    }

    /** IP 是否在白名单内，名单为空视为不限制。 */
    public boolean ipAllowed(PartnerKey key, String clientIp) {
        String list = key.getAllowedIps();
        if (list == null || list.isBlank()) {
            return true;
        }
        if (clientIp == null || clientIp.isBlank()) {
            return false;
        }
        String ip = normalizeIp(clientIp);
        for (String raw : list.split(",")) {
            String rule = raw.trim();
            if (rule.isEmpty()) {
                continue;
            }
            if (normalizeIp(rule).equals(ip)) {
                return true;
            }
            if (rule.contains("/") && cidrMatch(rule, clientIp)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 把 IP 归一到可比较形式：IPv6 补齐 8 段十六进制，IPv4 原样。
     *
     * <p>本机回环会被 JDK 报成 {@code 0:0:0:0:0:0:0:1}，白名单里写的却是 {@code ::1}，
     * 两边不归一就永远对不上。
     */
    private String normalizeIp(String ip) {
        String text = ip.trim().toLowerCase(Locale.ROOT);
        if (!text.contains(":")) {
            return text;
        }
        String[] head;
        String[] tail;
        int gap = text.indexOf("::");
        if (gap >= 0) {
            head = text.substring(0, gap).isEmpty() ? new String[0] : text.substring(0, gap).split(":");
            String rest = text.substring(gap + 2);
            tail = rest.isEmpty() ? new String[0] : rest.split(":");
        } else {
            head = text.split(":");
            tail = new String[0];
        }
        StringBuilder sb = new StringBuilder();
        for (String g : head) {
            if (sb.length() > 0) {
                sb.append(':');
            }
            sb.append(pad(g));
        }
        int fill = 8 - head.length - tail.length;
        for (int i = 0; i < fill; i++) {
            if (sb.length() > 0) {
                sb.append(':');
            }
            sb.append("0000");
        }
        for (String g : tail) {
            if (sb.length() > 0) {
                sb.append(':');
            }
            sb.append(pad(g));
        }
        return sb.toString();
    }

    /** 单个 IPv6 段补到 4 位。 */
    private String pad(String group) {
        String g = group.isEmpty() ? "0" : group;
        while (g.length() < 4) {
            g = "0" + g;
        }
        return g;
    }

    /** IPv4 CIDR 匹配，够用即可；IPv6 只支持精确匹配。 */
    private boolean cidrMatch(String cidr, String ip) {
        String[] parts = cidr.split("/");
        if (parts.length != 2) {
            return false;
        }
        long base = ipv4(parts[0]);
        long target = ipv4(ip);
        if (base < 0 || target < 0) {
            return false;
        }
        int bits;
        try {
            bits = Integer.parseInt(parts[1].trim());
        } catch (NumberFormatException e) {
            return false;
        }
        if (bits < 0 || bits > 32) {
            return false;
        }
        long mask = bits == 0 ? 0 : (0xFFFFFFFFL << (32 - bits)) & 0xFFFFFFFFL;
        return (base & mask) == (target & mask);
    }

    /** 点分十进制转长整型，格式不对返回 -1。 */
    private long ipv4(String text) {
        String[] seg = text.trim().split("\\.");
        if (seg.length != 4) {
            return -1;
        }
        long value = 0;
        for (String s : seg) {
            int n;
            try {
                n = Integer.parseInt(s);
            } catch (NumberFormatException e) {
                return -1;
            }
            if (n < 0 || n > 255) {
                return -1;
            }
            value = (value << 8) | n;
        }
        return value;
    }

    /** 拼接待签串，两边必须完全一致。 */
    public static String canonical(String method, String path, String timestamp, String nonce, byte[] body) {
        return method.toUpperCase(Locale.ROOT) + "\n" + path + "\n" + timestamp + "\n" + nonce + "\n" + sha256Hex(body);
    }

    /**
     * 用任意公钥验签：证书模式下的公钥从证书里取，可能是 RSA 也可能是 EC。
     *
     * @param publicKey 证书公钥
     * @param data      待签串字节
     * @param signature Base64 签名
     * @return 是否通过
     */
    public static boolean verifyWithKey(PublicKey publicKey, byte[] data, String signature) {
        byte[] sig;
        try {
            sig = Base64.getDecoder().decode(signature);
        } catch (IllegalArgumentException e) {
            return false;
        }
        // RSA 证书用 PKCS#1 v1.5 + SHA-256；EC 证书用 ECDSA，DER 与 P1363 两种编码都试；
        // 国密 SM2 证书走 SM3withSM2（BC 提供），SDF/HSM 出来的 SM3withRSA 也一起认
        String[] candidates;
        if ("RSA".equalsIgnoreCase(publicKey.getAlgorithm())) {
            candidates = new String[] {"SHA256withRSA", "SM3withRSA"};
        } else {
            candidates = new String[] {"SHA256withECDSA", "SHA256withECDSAinP1363Format", "SM3withSM2"};
        }
        PkiCrypto.ensureProvider();
        for (String alg : candidates) {
            try {
                Signature verifier = Signature.getInstance(alg);
                verifier.initVerify(publicKey);
                verifier.update(data);
                if (verifier.verify(sig)) {
                    return true;
                }
            } catch (Exception ignore) {
                // 换下一种编码再试
            }
        }
        return false;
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

    /** 秒级配额窗口。 */
    private static final class Window {
        private long second;
        private int count;
    }
}
