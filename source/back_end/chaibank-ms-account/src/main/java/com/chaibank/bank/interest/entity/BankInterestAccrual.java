package com.chaibank.interest.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 活期计提明细：一天一条，结息后回写流水号。 */
@TableName("bank_interest_accrual")
@Getter
@Setter
@NoArgsConstructor
public class BankInterestAccrual {

    /** 主键。 */
    @TableId(value = "accrual_id", type = IdType.ASSIGN_ID)
    private Long accrualId;

    /** 账号。 */
    private String accountNo;

    /** 币种。 */
    private String currency;

    /** 计提日。 */
    private LocalDate bizDate;

    /** 计息本金（分）。 */
    private Long principalMinor;

    /** 当日执行年化利率（%）。 */
    private BigDecimal annualRate;

    /** 计提利息（分）。 */
    private Long interestMinor;

    /** 状态：ACCRUED / SETTLED。 */
    private String status;

    /** 结息流水号。 */
    private String settleNo;

    /** 结息时间。 */
    private LocalDateTime settledAt;

    /** 创建时间。 */
    private LocalDateTime createdAt;
}