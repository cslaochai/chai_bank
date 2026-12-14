package com.chaibank.portal.sign;

import com.chaibank.common.ApiResult;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.MessageDigest;
import java.util.Base64;

/**
 * 银行签名公钥对外公布：收单方首次接入时取一次、钉在配置里。
 *
 * <p>演示环境留这个口方便对指纹；生产一般走线下交换证书或 JWKS。
 */
@RestController
@RequestMapping("/api/bank/signing-key")
@RequiredArgsConstructor
public class SigningKeyController {

    private final BankSignatureService bankKeys;

    /** 当前生效的签名公钥。 */
    @GetMapping
    public ApiResult<SigningKeyVO> current() {
        return ApiResult.ok(new SigningKeyVO(bankKeys.keyId(), bankKeys.algorithm(),
                bankKeys.publicKey(), fingerprint(bankKeys.publicKey())));
    }

    private String fingerprint(String publicKey) {
        if (publicKey == null || publicKey.isBlank()) {
            return null;
        }
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(Base64.getDecoder().decode(publicKey));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.substring(0, 32);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 公钥信息。
     *
     * @param keyId       密钥标识
     * @param alg         算法
     * @param publicKey   公钥 Base64
     * @param fingerprint 指纹前 32 位
     */
    public record SigningKeyVO(String keyId, String alg, String publicKey, String fingerprint) {
    }
}