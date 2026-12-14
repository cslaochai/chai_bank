package com.chaibank.account.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 记账分录：一条流水拆成借贷两腿，凭证号相同。
 *
 * <p>流水是「钱怎么动」，分录是「账怎么记」。只有分录才能出科目余额和试算平衡，
 * 这也是银行仿真里唯一能证明复式记账闭环的东西。
 */
@TableName("bank_ledger_entry")
@Getter
@Setter
@NoArgsConstructor
public class BankLedgerEntry {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 凭证号。 */
    private String voucherNo;

    /** 凭证内序号，1 借 2 贷。 */
    private Integer entryNo;

    /** 银行流水号。 */
    private String txnNo;

    /** 银行账户。 */
    private String accountNo;

    /** 科目号。 */
    private String ledgerCode;

    /** 科目名称。 */
    private String ledgerName;

    /** D 借 / C 贷。 */
    private String direction;

    /** 金额（分）。 */
    private Long amountMinor;

    /** 币种。 */
    private String currency;

    /** 业务类型。 */
    private String bizType;

    /** 业务单号。 */
    private String refNo;

    /** 发生时间。 */
    private LocalDateTime occurredAt;

    /** 记账时间。 */
    private LocalDateTime createdAt = LocalDateTime.now();
}