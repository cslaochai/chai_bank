package com.chaibank.portal.pki;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 合作方客户端证书台账。
 *
 * <p>CA 只证明「这张证书是它签的」，不证明「这张证书属于 CHAIPAY」——中间这层绑定由本表承担：
 * 序列号必须登记在某个合作方名下，链验过但序列号不在册的一律拒，防止 CA 误签给别人的证书串用。
 */
@TableName("partner_cert")
@Getter
@Setter
@NoArgsConstructor
public class PartnerCert {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 合作方编码。 */
    private String partnerCode;

    /** 密钥标识，与 partner_key 对齐。 */
    private String keyId = "K1";

    /** 序列号，16 进制。 */
    private String serialHex;

    /** 主体 CN。 */
    private String subjectCn;

    /** 签发者 CN。 */
    private String issuerCn;

    /** 叶子证书 PEM。 */
    private String certPem;

    /** 生效时间。 */
    private LocalDateTime validFrom;

    /** 过期时间。 */
    private LocalDateTime validTo;

    /** ACTIVE / DISABLED。 */
    private String status = "ACTIVE";

    /** 停用时间。 */
    private LocalDateTime revokedAt;

    /** 停用原因。 */
    private String revokeReason;

    /** 登记时间。 */
    private LocalDateTime createdAt = LocalDateTime.now();
}
