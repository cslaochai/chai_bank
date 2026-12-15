package com.chaibank.rate.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 账户利率协议：一个账户一段生效期内只挂一份，利率按签约时的快照走。 */
@TableName("bank_account_rate")
@Getter
@Setter
@NoArgsConstructor
public class BankAccountRate {

    /** 主键。 */
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;

    /** 协议编号。 */
    private String agreementNo;

    /** 账号。 */
    private String accountNo;

    /** 利率档位代码。 */
    private String productCode;

    /** 签约年化利率（%）。 */
    private BigDecimal annualRate;

    /** 生效日。 */
    private LocalDate effectiveFrom;

    /** 失效日，NULL 长期有效。 */
    private LocalDate effectiveTo;

    /** 状态：ACTIVE / CLOSED。 */
    private String status;

    /** 经办人。 */
    private String operator;

    /** 备注。 */
    private String remark;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}