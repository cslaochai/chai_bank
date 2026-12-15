package com.chaibank.deposit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 对公定期存单：本金从活期户转出，到期或提前支取连本带息回活期。 */
@TableName("bank_time_deposit")
@Getter
@Setter
@NoArgsConstructor
public class BankTimeDeposit {

    /** 主键。 */
    @TableId(value = "deposit_id", type = IdType.ASSIGN_ID)
    private Long depositId;

    /** 存单编号。 */
    private String depositNo;

    /** 资金来源活期户。 */
    private String accountNo;

    /** 本金（分）。 */
    private Long amountMinor;

    /** 期限（月）。 */
    private Integer termMonths;

    /** 锁定年化利率。 */
    private BigDecimal annualRate;

    /** 到期利息（分）。 */
    private Long interestMinor;

    /** 起存日。 */
    private LocalDate startDate;

    /** 到期日。 */
    private LocalDate maturityDate;

    /** 是否自动转存。 */
    private Integer autoRenew;

    /** 状态：ACTIVE / MATURED / WITHDRAWN。 */
    private String status;

    /** 开立经办。 */
    private String operator;

    /** 支取经办。 */
    private String withdrawnBy;

    /** 支取时间。 */
    private LocalDateTime withdrawnAt;

    /** 实付利息（分）。 */
    private Long paidInterestMinor;

    /** 备注。 */
    private String remark;

    /** 开立时间。 */
    private LocalDateTime createdAt;
}