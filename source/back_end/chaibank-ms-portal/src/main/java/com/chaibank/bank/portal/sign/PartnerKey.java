package com.chaibank.portal.sign;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 合作方公钥：系统间接口签名用。
 *
 * <p>一个合作方可以同时挂多把钥（{@code partnerCode + keyId} 唯一），换钥时先登新钥、
 * 双方切完再把旧钥停用，中间不会出现「对方签名验不过」的空窗。
 *
 * <p>演示环境不走 CA，一方持私钥签名、另一方按这张表登记的公钥验签；
 * 生产换成 CA 证书时，把签发者与序列号落进来即可。
 */
@TableName("partner_key")
@Getter
@Setter
@NoArgsConstructor
public class PartnerKey {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 合作方编码，如 CHAIPAY。 */
    private String partnerCode;

    /** 合作方名称。 */
    private String partnerName;

    /** 密钥标识，请求头 X-Key-Id 带回；同一合作方下唯一。 */
    private String keyId = "K1";

    /** 签名算法，默认 SHA256withECDSA。 */
    private String keyAlg = "SHA256withECDSA";

    /** 公钥 Base64（X.509 DER）。 */
    private String publicKey;

    /** 公钥指纹，SHA-256 前 32 位。 */
    private String fingerprint;

    /** ACTIVE / DISABLED。 */
    private String status = "ACTIVE";

    /** 生效时间，空表示登记即生效。 */
    private LocalDateTime effectiveFrom;

    /** 失效时间，空表示长期。 */
    private LocalDateTime expiresAt;

    /** IP 白名单，逗号分隔，支持 CIDR；空表示不限制（生产建议必填）。 */
    private String allowedIps;

    /** 每秒配额，空取全局默认。 */
    private Integer qps;

    /** 是否强制签名。 */
    private Boolean requireSignature = Boolean.TRUE;

    /** 最近一次验签通过时间。 */
    private LocalDateTime lastUsedAt;

    /** 登记时间。 */
    private LocalDateTime createdAt = LocalDateTime.now();

    /** 有效期是否覆盖当前时刻。 */
    public boolean inWindow(LocalDateTime now) {
        if (effectiveFrom != null && now.isBefore(effectiveFrom)) {
            return false;
        }
        return expiresAt == null || now.isBefore(expiresAt);
    }
}
