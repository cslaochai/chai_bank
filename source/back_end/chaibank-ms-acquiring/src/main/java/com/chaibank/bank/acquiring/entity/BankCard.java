package com.chaibank.acquiring.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 卡片账户：卡号只存哈希与掩码，授权时用明文算哈希反查。
 *
 * <p>借记卡看 {@code balance_minor}，贷记卡看「额度 - 已用额度」；
 * 状态 ACTIVE 可交易、FROZEN 冻结（挂失/风控）、CLOSED 销卡。
 */
@TableName("bank_card")
@Getter
@Setter
@NoArgsConstructor
public class BankCard {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 卡号 SHA-256。 */
    private String cardNoHash;

    /** 卡号掩码。 */
    private String cardNoMasked;

    /** 卡号后四位。 */
    private String cardLast4;

    /** BIN。 */
    private String bin;

    /** 归属法人。 */
    private String orgNo;

    /** 卡品牌。 */
    private String brand;

    /** 卡类型：DEBIT / CREDIT。 */
    private String cardType;

    /** 持卡人。 */
    private String holderName;

    /** 持卡人证件号（脱敏）。 */
    private String holderIdNo;

    /** 卡币种。 */
    private String currency;

    /** 借记卡可用余额（分）。 */
    private Long balanceMinor;

    /** 贷记卡额度（分）。 */
    private Long creditLimitMinor;

    /** 贷记卡已用额度（分）。 */
    private Long usedCreditMinor;

    /** 单笔限额（分）。 */
    private Long singleLimitMinor;

    /** 触发 3DS 的金额下限（分）。 */
    private Long threeDsThresholdMinor;

    /** 有效期月。 */
    private Integer expiryMonth;

    /** 有效期年。 */
    private Integer expiryYear;

    /** 状态：ACTIVE / FROZEN / CLOSED。 */
    private String status;

    /** 开卡时间。 */
    private LocalDateTime openedAt;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}