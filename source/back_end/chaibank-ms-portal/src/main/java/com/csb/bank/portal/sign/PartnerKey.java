package com.csb.bank.portal.sign;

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

    /** 签名算法，默认 SHA256withECDSA。 */
    private String keyAlg = "SHA256withECDSA";

    /** 公钥 Base64（X.509 DER）。 */
    private String publicKey;

    /** 公钥指纹，SHA-256 前 32 位。 */
    private String fingerprint;

    /** ACTIVE / DISABLED。 */
    private String status = "ACTIVE";

    /** 登记时间。 */
    private LocalDateTime createdAt = LocalDateTime.now();

    /** 到期时间，空表示长期。 */
    private LocalDateTime expiresAt;
}