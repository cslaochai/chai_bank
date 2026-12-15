package com.chaibank.transfer.clearing.service;

import com.chaibank.common.BizException;
import com.chaibank.transfer.clearing.entity.BankSigningKey;
import com.chaibank.transfer.clearing.repository.BankSigningKeyRepository;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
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
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

/**
 * 清算报文非对称签名：HMAC 只能证明「我们俩有同一个密钥」，ECDSA 才能对外证明「这份报文是发报行签的」。
 *
 * <p>密钥带版本号存在 {@code bank_signing_key}：首次启动用配置里的密钥对（或随机生成）落成 v1 ACTIVE，
 * 轮换时生成新对升版本、旧对置 RETIRED 但保留公钥，历史报文仍可按 {@code sign_key_version} 复验。
 * 私钥在演示环境明文入库，生产应放 HSM。算法 SHA256withECDSA，曲线 P-256。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClearingSignatureService {

    private static final String ALGORITHM = "SHA256withECDSA";
    private static final String CURVE = "secp256r1";

    private final BankSigningKeyRepository keys;

    /** 首次落库用的私钥，可为空。 */
    @Value("${chaibank.clearing.sign-key:}")
    private String configuredPrivate;

    /** 首次落库用的公钥，可为空。 */
    @Value("${chaibank.clearing.sign-public-key:}")
    private String configuredPublic;

    /**
     * 启动时确保有一把 ACTIVE 密钥：表空则把配置密钥落成 v1，配置也空则随机生成一对。
     */
    @PostConstruct
    public void bootstrap() {
        try {
            if (keys.findActive().isPresent()) {
                log.info("清算签名密钥就绪，当前版本 {} 指纹 {}", activeVersion(), active().getFingerprint());
                return;
            }
            KeyPair pair = loadOrCreate();
            save(pair, keys.maxVersion() + 1);
            log.info("清算签名密钥初始化，版本 {} 指纹 {}", activeVersion(), active().getFingerprint());
        } catch (Exception e) {
            log.warn("清算签名密钥初始化失败：{}", e.getMessage());
        }
    }

    /** 对报文体签名，返回 Base64。 */
    public String sign(String payload) {
        try {
            Signature s = Signature.getInstance(ALGORITHM);
            s.initSign(parsePrivate(active().getPrivateKey()));
            s.update(payload.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(s.sign());
        } catch (Exception e) {
            throw new BizException("清算报文签名失败：" + e.getMessage());
        }
    }

    /** 用指定版本的公钥验签；版本为空取当前 ACTIVE。 */
    public boolean verify(String payload, String signatureBase64, Integer keyVersion) {
        if (signatureBase64 == null || signatureBase64.isBlank()) {
            return false;
        }
        try {
            BankSigningKey key = keyVersion == null
                    ? active()
                    : keys.findByVersion(keyVersion).orElseGet(this::active);
            Signature s = Signature.getInstance(ALGORITHM);
            s.initVerify(parsePublic(key.getPublicKey()));
            s.update(payload.getBytes(StandardCharsets.UTF_8));
            return s.verify(Base64.getDecoder().decode(signatureBase64));
        } catch (Exception e) {
            return false;
        }
    }

    /** 当前启用密钥。 */
    public BankSigningKey active() {
        return keys.findActive().orElseThrow(() -> new BizException("清算签名密钥未初始化"));
    }

    /** 当前版本号，取不到返回 null（报文照签，只是不带版本）。 */
    public Integer activeVersion() {
        return keys.findActive().map(BankSigningKey::getKeyVersion).orElse(null);
    }

    /** 当前公钥 Base64。 */
    public String publicKeyBase64() {
        return active().getPublicKey();
    }

    /** 当前公钥指纹。 */
    public String fingerprint() {
        return active().getFingerprint();
    }

    /** 全部密钥（含已停用）。 */
    public java.util.List<BankSigningKey> list() {
        return keys.listAll();
    }

    /**
     * 轮换：生成新密钥对升为 ACTIVE，旧密钥置 RETIRED 保留公钥。
     *
     * @param operator 操作人，仅记日志
     * @return 新密钥
     */
    public synchronized BankSigningKey rotate(String operator) {
        Optional<BankSigningKey> old = keys.findActive();
        int next = keys.maxVersion() + 1;
        KeyPair pair;
        try {
            KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
            gen.initialize(new ECGenParameterSpec(CURVE));
            pair = gen.generateKeyPair();
        } catch (Exception e) {
            throw new BizException("生成密钥对失败：" + e.getMessage());
        }
        old.ifPresent(k -> {
            k.setStatus("RETIRED");
            k.setRetiredAt(LocalDateTime.now());
            keys.updateById(k);
        });
        BankSigningKey created = save(pair, next);
        log.info("清算签名密钥轮换：v{} 停用 → v{} 启用，操作人 {}", old.map(BankSigningKey::getKeyVersion).orElse(0), next,
                operator == null ? "system" : operator);
        return created;
    }

    /** 落库一把密钥。 */
    private BankSigningKey save(KeyPair pair, int version) {
        BankSigningKey k = new BankSigningKey();
        k.setKeyVersion(version);
        k.setAlgorithm(ALGORITHM);
        k.setCurve(CURVE);
        k.setPublicKey(Base64.getEncoder().encodeToString(pair.getPublic().getEncoded()));
        k.setPrivateKey(Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded()));
        k.setFingerprint(fingerprintOf(pair.getPublic()));
        k.setStatus("ACTIVE");
        k.setCreatedAt(LocalDateTime.now());
        keys.save(k);
        return k;
    }

    /** 配置里有就用配置的，否则随机生成。 */
    private KeyPair loadOrCreate() throws Exception {
        if (configuredPrivate == null || configuredPrivate.isBlank()
                || configuredPublic == null || configuredPublic.isBlank()) {
            KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
            gen.initialize(new ECGenParameterSpec(CURVE));
            return gen.generateKeyPair();
        }
        KeyFactory kf = KeyFactory.getInstance("EC");
        PrivateKey priv = kf.generatePrivate(
                new PKCS8EncodedKeySpec(Base64.getDecoder().decode(configuredPrivate.trim())));
        PublicKey pub = kf.generatePublic(
                new X509EncodedKeySpec(Base64.getDecoder().decode(configuredPublic.trim())));
        return new KeyPair(pub, priv);
    }

    /** Base64 → 私钥。 */
    private PrivateKey parsePrivate(String base64) throws Exception {
        return KeyFactory.getInstance("EC")
                .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)));
    }

    /** Base64 → 公钥。 */
    private PublicKey parsePublic(String base64) throws Exception {
        return KeyFactory.getInstance("EC")
                .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(base64)));
    }

    /** 公钥指纹：SHA-256 前 32 位十六进制。 */
    private static String fingerprintOf(PublicKey key) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(key.getEncoded());
            return HexFormat.of().formatHex(digest).substring(0, 32);
        } catch (Exception e) {
            return "unknown";
        }
    }
}