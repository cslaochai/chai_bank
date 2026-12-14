package com.chaibank.portal.sign;

import com.chaibank.common.BizException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

/**
 * 银行侧响应签名：银行用自己的私钥签，收单方按银行公钥验。
 *
 * <p>为什么要签响应：只签请求只能证明「谁调了我」，签响应才能证明「这单回复真的是我发的」，
 * 中间人改金额、改应答码都过不去。演示环境密钥放配置，生产走 HSM。
 */
@Component
public class BankSignatureService {

    /** 银行密钥标识，收单方据此选公钥。 */
    @Value("${chaibank.signing.key-id:chaibank}")
    private String keyId;

    /** 银行私钥（PKCS8 Base64），为空则不对响应签名。 */
    @Value("${chaibank.signing.private-key:}")
    private String privateKeyBase64;

    /** 银行公钥（X.509 Base64），对外公开供收单方验签。 */
    @Value("${chaibank.signing.public-key:}")
    private String publicKeyBase64;

    /** 是否启用响应签名。 */
    public boolean enabled() {
        return privateKeyBase64 != null && !privateKeyBase64.isBlank();
    }

    /** 密钥标识。 */
    public String keyId() {
        return keyId;
    }

    /** 对外公钥。 */
    public String publicKey() {
        return publicKeyBase64;
    }

    /** 签名算法。 */
    public String algorithm() {
        return "SHA256withECDSA";
    }

    /**
     * 对响应体签名。
     *
     * @param body 响应体原始字节
     * @return Base64 签名
     */
    public String sign(byte[] body) {
        try {
            PrivateKey key = KeyFactory.getInstance("EC")
                    .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(privateKeyBase64)));
            Signature signer = Signature.getInstance("SHA256withECDSA");
            signer.initSign(key);
            signer.update(body == null ? new byte[0] : body);
            return Base64.getEncoder().encodeToString(signer.sign());
        } catch (Exception e) {
            throw new BizException("响应签名失败：" + e.getMessage());
        }
    }
}