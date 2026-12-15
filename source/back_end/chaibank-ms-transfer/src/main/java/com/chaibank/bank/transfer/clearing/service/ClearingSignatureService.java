package com.chaibank.transfer.clearing.service;

import com.chaibank.common.BizException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.HexFormat;

/**
 * 清算报文非对称签名：HMAC 只能证明「我们俩有同一个密钥」，ECDSA 才能对外证明「这份报文是发报行签的」。
 *
 * <p>演示环境把 PKCS#8 私钥与 X.509 公钥明文写在配置里（`chaibank.clearing.sign-key` /
 * `chaibank.clearing.sign-public-key`），两者都为空则进程内随机生成一对，重启后旧报文验签会失败，
 * 仅用于本地联调。算法 SHA256withECDSA，曲线 P-256，签名走 Base64。
 */
@Slf4j
@Service
public class ClearingSignatureService {

    private final PrivateKey privateKey;
    private final PublicKey publicKey;
    private final String publicKeyBase64;
    private final String fingerprint;

    public ClearingSignatureService(@Value("${chaibank.clearing.sign-key:}") String configuredPrivate,
                                    @Value("${chaibank.clearing.sign-public-key:}") String configuredPublic) {
        KeyPair pair = loadOrCreate(configuredPrivate, configuredPublic);
        this.privateKey = pair.getPrivate();
        this.publicKey = pair.getPublic();
        this.publicKeyBase64 = Base64.getEncoder().encodeToString(publicKey.getEncoded());
        this.fingerprint = fingerprintOf(publicKey);
        log.info("清算报文签名密钥就绪，公钥指纹 {}", fingerprint);
    }

    /** 对报文体签名，返回 Base64。 */
    public String sign(String payload) {
        try {
            Signature s = Signature.getInstance("SHA256withECDSA");
            s.initSign(privateKey);
            s.update(payload.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(s.sign());
        } catch (Exception e) {
            throw new BizException("清算报文签名失败：" + e.getMessage());
        }
    }

    /** 用本行公钥验签；篡改一位即失败。 */
    public boolean verify(String payload, String signatureBase64) {
        if (signatureBase64 == null || signatureBase64.isBlank()) {
            return false;
        }
        try {
            Signature s = Signature.getInstance("SHA256withECDSA");
            s.initVerify(publicKey);
            s.update(payload.getBytes(StandardCharsets.UTF_8));
            return s.verify(Base64.getDecoder().decode(signatureBase64));
        } catch (Exception e) {
            return false;
        }
    }

    /** 公布用的公钥（X.509 SubjectPublicKeyInfo，Base64）。 */
    public String publicKeyBase64() {
        return publicKeyBase64;
    }

    /** 公钥指纹：SHA-256 前 32 位十六进制。 */
    public String fingerprint() {
        return fingerprint;
    }

    /** 从配置加载密钥对，任一为空则随机生成。 */
    private KeyPair loadOrCreate(String configuredPrivate, String configuredPublic) {
        try {
            if (configuredPrivate == null || configuredPrivate.isBlank()
                    || configuredPublic == null || configuredPublic.isBlank()) {
                KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
                gen.initialize(new ECGenParameterSpec("secp256r1"));
                return gen.generateKeyPair();
            }
            KeyFactory kf = KeyFactory.getInstance("EC");
            PrivateKey priv = kf.generatePrivate(
                    new PKCS8EncodedKeySpec(Base64.getDecoder().decode(configuredPrivate.trim())));
            PublicKey pub = kf.generatePublic(
                    new X509EncodedKeySpec(Base64.getDecoder().decode(configuredPublic.trim())));
            return new KeyPair(pub, priv);
        } catch (Exception e) {
            throw new IllegalStateException("清算报文签名密钥加载失败：" + e.getMessage(), e);
        }
    }

    /** 公钥指纹。 */
    private static String fingerprintOf(PublicKey key) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(key.getEncoded());
            return HexFormat.of().formatHex(digest).substring(0, 32);
        } catch (Exception e) {
            return "unknown";
        }
    }
}