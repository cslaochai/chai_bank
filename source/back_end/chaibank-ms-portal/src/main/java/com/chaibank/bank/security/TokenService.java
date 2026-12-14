package com.chaibank.security;

import com.chaibank.common.BizException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

/**
 * 网银令牌：payload（登录名 + 过期时间）+ HMAC-SHA256 签名，无状态、不引第三方库。
 * 口令本身只在登录时校验一次，之后只认令牌。
 */
@Component
public class TokenService {

    private final byte[] secret;
    private final long hours;

    public TokenService(@Value("${chaibank.token-secret}") String secret,
                        @Value("${chaibank.token-hours:8}") long hours) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.hours = hours;
    }

    /**
     * 签发令牌。
     *
     * @param username 登录名
     * @return 令牌
     */
    public String issue(String username) {
        long expire = Instant.now().getEpochSecond() + hours * 3600;
        String payload = username + "|" + expire;
        String body = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        return body + "." + sign(body);
    }

    /**
     * 校验令牌并返回登录名。
     *
     * @param token 令牌
     * @return 登录名
     */
    public String verify(String token) {
        if (token == null || !token.contains(".")) {
            throw new BizException("未登录或登录已过期");
        }
        String[] parts = token.split("\\.");
        if (parts.length != 2 || !sign(parts[0]).equals(parts[1])) {
            throw new BizException("令牌校验失败，请重新登录");
        }
        String payload = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
        String[] fields = payload.split("\\|");
        if (fields.length != 2) {
            throw new BizException("令牌格式不正确");
        }
        if (Long.parseLong(fields[1]) < Instant.now().getEpochSecond()) {
            throw new BizException("登录已过期，请重新登录");
        }
        return fields[0];
    }

    /** 有效期（秒）。 */
    public long expiresInSeconds() {
        return hours * 3600;
    }

    private String sign(String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("令牌签名失败", e);
        }
    }
}