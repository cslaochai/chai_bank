package com.chaibank.loan.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 流动资金贷款借据。 */
@TableName("bank_loan")
@Getter
@Setter
@NoArgsConstructor
public class BankLoan {

    /** 主键。 */
    @TableId(value = "loan_id", type = IdType.ASSIGN_ID)
    private Long loanId;

    /** 借据号。 */
    private String loanNo;

    /** 授信编号。 */
    private String creditNo;

    /** 放款入账账户。 */
    private String accountNo;

    /** 本金（分）。 */
    private Long amountMinor;

    /** 执行年化利率。 */
    private BigDecimal annualRate;

    /** 还款方式，见 Enums.RepayMethod。 */
    private String repayMethod;

    /** 期限（月），还款计划按期摊。 */
    private Integer termMonths;

    /** 放款日。 */
    private LocalDate drawdownDate;

    /** 到期日。 */
    private LocalDate dueDate;

    /** 已还本金（分）。 */
    private Long repaidMinor;

    /** 已付利息（分）。 */
    private Long paidInterestMinor;

    /** 状态：ACTIVE / OVERDUE / REPAID。 */
    private String status;

    /** 放款经办。 */
    private String operator;

    /** 结清时间。 */
    private LocalDateTime repaidAt;

    /** 备注。 */
    private String remark;

    /** 创建时间。 */
    private LocalDateTime createdAt;
}