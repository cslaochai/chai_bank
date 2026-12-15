package com.chaibank.deposit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 定期存款利率档：期限、年化、起存额与提前支取利率都挂这一张表。 */
@TableName("bank_deposit_rate")
@Getter
@Setter
@NoArgsConstructor
public class BankDepositRate {

    /** 主键。 */
    @TableId(value = "rate_id", type = IdType.ASSIGN_ID)
    private Long rateId;

    /** 期限（月）。 */
    private Integer termMonths;

    /** 期限名称。 */
    private String termName;

    /** 年化利率（百分数）。 */
    private BigDecimal annualRate;

    /** 起存金额（分）。 */
    private Long minAmountMinor;

    /** 提前支取按活期年化。 */
    private BigDecimal earlyRate;

    /** 是否在售：1 在售 / 0 停售。 */
    private Integer enabled;

    /** 维护时间。 */
    private LocalDateTime updatedAt;
}