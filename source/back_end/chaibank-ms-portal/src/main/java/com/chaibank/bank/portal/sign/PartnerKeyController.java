package com.chaibank.portal.sign;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.chaibank.common.ApiResult;
import com.chaibank.common.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;

/**
 * 合作方公钥管理：登记、轮换、停用。
 *
 * <p>挂在网银面 /api/portal/**，走登录令牌；机机面 /api/bank/** 不再暴露改钥入口，
 * 免得合作方拿自己的签名就能给自己换钥。
 *
 * <p>演示环境用它代替 CA：合作方把公钥交过来登记，之后所有机机报文都按这把公钥验签。
 */
@RestController
@RequestMapping("/api/portal/partner-keys")
@RequiredArgsConstructor
public class PartnerKeyController {

    private final ApiSignatureService signatures;

    /** 公钥列表，含密钥标识、白名单、配额、有效期与最近使用时间。 */
    @GetMapping
    public ApiResult<List<PartnerKey>> list() {
        return ApiResult.ok(signatures.list(Wrappers.<PartnerKey>lambdaQuery()
                .orderByAsc(PartnerKey::getPartnerCode)
                .orderByAsc(PartnerKey::getKeyId)));
    }

    /**
     * 登记或更新公钥。
     *
     * <p>按 {@code partnerCode + keyId} 定位：已存在则覆盖公钥（同 kid 换钥），不存在则新增。
     * 轮换的标准动作是先登记新 kid、对方切完再停旧 kid，双钥并行期间两边都能验过。
     */
    @PostMapping
    public ApiResult<PartnerKey> register(@RequestBody RegisterDTO dto) {
        if (dto.partnerCode() == null || dto.partnerCode().isBlank()) {
            throw new BizException("合作方编码不能为空");
        }
        if (dto.publicKey() == null || dto.publicKey().isBlank()) {
            throw new BizException("公钥不能为空");
        }
        String keyId = dto.keyId() == null || dto.keyId().isBlank() ? "K1" : dto.keyId().trim();
        PartnerKey key = signatures.getOne(Wrappers.<PartnerKey>lambdaQuery()
                .eq(PartnerKey::getPartnerCode, dto.partnerCode())
                .eq(PartnerKey::getKeyId, keyId));
        if (key == null) {
            key = new PartnerKey();
            key.setPartnerCode(dto.partnerCode());
            key.setKeyId(keyId);
            key.setCreatedAt(LocalDateTime.now());
        }
        key.setPartnerName(dto.partnerName());
        key.setKeyAlg(dto.keyAlg() == null || dto.keyAlg().isBlank() ? "SHA256withECDSA" : dto.keyAlg());
        key.setPublicKey(dto.publicKey());
        key.setFingerprint(fingerprint(dto.publicKey()));
        key.setStatus("ACTIVE");
        key.setEffectiveFrom(parseTime(dto.effectiveFrom(), "生效时间"));
        key.setExpiresAt(parseTime(dto.expiresAt(), "失效时间"));
        key.setAllowedIps(dto.allowedIps());
        key.setQps(dto.qps());
        key.setRequireSignature(dto.requireSignature() == null || dto.requireSignature());
        signatures.saveOrUpdate(key);
        return ApiResult.ok(key);
    }

    /** 时间入参统一按字符串收，兼容「yyyy-MM-dd HH:mm:ss」与 ISO 的 T 分隔。 */
    private LocalDateTime parseTime(String text, String label) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String value = text.trim().replace('T', ' ');
        if (value.length() == 16) {
            value = value + ":00";
        }
        try {
            return LocalDateTime.parse(value.replace(' ', 'T'));
        } catch (Exception e) {
            throw new BizException(label + "格式不正确，应为 yyyy-MM-dd HH:mm:ss");
        }
    }

    /** 停用：合作方下线、疑似泄露或旧钥轮换完毕时立刻掐掉。 */
    @PostMapping("/{partnerCode}/{keyId}/disable")
    public ApiResult<PartnerKey> disable(@PathVariable String partnerCode, @PathVariable String keyId) {
        PartnerKey key = signatures.getOne(Wrappers.<PartnerKey>lambdaQuery()
                .eq(PartnerKey::getPartnerCode, partnerCode)
                .eq(PartnerKey::getKeyId, keyId));
        if (key == null) {
            throw new BizException("公钥不存在：" + partnerCode + "/" + keyId);
        }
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
            throw new BizException("公钥格式不对：" + e.getMessage());
        }
    }

    /**
     * 登记参数。
     *
     * @param partnerCode      合作方编码
     * @param partnerName      合作方名称
     * @param keyId            密钥标识，默认 K1
     * @param keyAlg           算法，默认 SHA256withECDSA
     * @param publicKey        公钥 Base64（X.509 DER）
     * @param effectiveFrom    生效时间，空表示立即
     * @param expiresAt        失效时间，空表示长期
     * @param allowedIps       IP 白名单，逗号分隔，支持 CIDR，空表示不限
     * @param qps              每秒配额，空取全局默认
     * @param requireSignature 是否强制签名
     */
    public record RegisterDTO(String partnerCode, String partnerName, String keyId, String keyAlg, String publicKey,
                              String effectiveFrom, String expiresAt, String allowedIps, Integer qps,
                              Boolean requireSignature) {
    }
}
