package com.chaibank.portal.pki;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 信任锚：机机接口认哪些 CA 签出来的证书。
 *
 * <p>可以是 CA 根，也可以是二级 CA；一般两条都登记，链里缺中间证书时靠它补齐。
 * 手工粘贴或从 CA 的公开端点拉取，生产由运维在变更窗口维护。
 */
@TableName("api_trust_anchor")
@Getter
@Setter
@NoArgsConstructor
public class ApiTrustAnchor {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 名称。 */
    private String anchorName;

    /** ROOT / SUB_CA。 */
    private String anchorType = "ROOT";

    /** 主体 CN。 */
    private String subjectCn;

    /** 签发者 CN。 */
    private String issuerCn;

    /** 序列号，16 进制。 */
    private String serialHex;

    /** SHA-256 指纹前 32 位。 */
    private String fingerprint;

    /** 证书 PEM。 */
    private String certPem;

    /** 生效时间。 */
    private LocalDateTime validFrom;

    /** 过期时间。 */
    private LocalDateTime validTo;

    /** MANUAL / CA_PULL。 */
    private String source = "MANUAL";

    /** 拉取地址。 */
    private String sourceUrl;

    /** ACTIVE / DISABLED。 */
    private String status = "ACTIVE";

    /** 登记时间。 */
    private LocalDateTime createdAt = LocalDateTime.now();
}
