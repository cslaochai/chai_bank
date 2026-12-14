package com.csb.bank.portal.sign;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.csb.bank.common.ApiResult;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;

/**
 * 合作方公钥管理：登记、轮换、停用。
 *
 * <p>演示环境用它代替 CA：合作方把公钥交过来登记，之后所有机机报文都按这把公钥验签。
 */
@RestController
@RequestMapping("/api/bank/partner-keys")
@RequiredArgsConstructor
public class PartnerKeyController {

    private final ApiSignatureService signatures;

    /** 公钥列表，绑定前 24 位便于对指纹。 */
    @GetMapping
    public ApiResult<List<PartnerKey>> list() {
        return ApiResult.ok(signatures.list(Wrappers.<PartnerKey>lambdaQuery().orderByAsc(PartnerKey::getId)));
    }

    /** 登记或轮换公钥：同一合作方重复提交即换钥。 */
    @PostMapping
    public ApiResult<PartnerKey> register(@RequestBody RegisterDTO dto) {
        String fingerprint = fingerprint(dto.publicKey());
        PartnerKey key = signatures.getOne(Wrappers.<PartnerKey>lambdaQuery()
                .eq(PartnerKey::getPartnerCode, dto.partnerCode()));
        if (key == null) {
            key = new PartnerKey();
            key.setPartnerCode(dto.partnerCode());
        }
        key.setPartnerName(dto.partnerName());
        key.setKeyAlg(dto.keyAlg() == null || dto.keyAlg().isBlank() ? "SHA256withECDSA" : dto.keyAlg());
        key.setPublicKey(dto.publicKey());
        key.setFingerprint(fingerprint);
        key.setStatus("ACTIVE");
        signatures.saveOrUpdate(key);
        return ApiResult.ok(key);
    }

    /** 停用：合作方下线或疑似泄露时立刻掐掉。 */
    @PostMapping("/{partnerCode}/disable")
    public ApiResult<PartnerKey> disable(@PathVariable String partnerCode) {
        PartnerKey key = signatures.require(partnerCode);
        key.setStatus("DISABLED");
        signatures.updateById(key);
        return ApiResult.ok(key);
    }

    /** 公钥指纹：SHA-256 前 32 位十六进制。 */
    private String fingerprint(String publicKey) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(Base64.getDecoder().decode(publicKey));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.substring(0, 32);
        } catch (Exception e) {
            throw new com.csb.bank.common.BizException("公钥格式不对：" + e.getMessage());
        }
    }

    /**
     * 登记参数。
     *
     * @param partnerCode 合作方编码
     * @param partnerName 合作方名称
     * @param keyAlg      算法，默认 SHA256withECDSA
     * @param publicKey   公钥 Base64（X.509 DER）
     */
    public record RegisterDTO(String partnerCode, String partnerName, String keyAlg, String publicKey) {
    }
}