package com.chaibank.transfer.clearing.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 报文签名密钥：一带版本号，轮换后旧公钥留档用于验历史报文。
 *
 * <p>私钥在本表明文存（演示环境），生产应放 HSM 或密钥管理服务。
 */
@Data
@TableName("bank_signing_key")
public class BankSigningKey {

    /** 雪花主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 版本号，从 1 递增。 */
    private Integer keyVersion;

    /** 签名算法。 */
    private String algorithm;

    /** 曲线。 */
    private String curve;

    /** X.509 公钥 Base64。 */
    private String publicKey;

    /** PKCS#8 私钥 Base64。 */
    private String privateKey;

    /** 公钥指纹。 */
    private String fingerprint;

    /** ACTIVE / RETIRED。 */
    private String status;

    /** 生成时间。 */
    private LocalDateTime createdAt;

    /** 停用时间。 */
    private LocalDateTime retiredAt;
}