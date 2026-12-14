package com.csb.bank.account.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** 账户流水：每次动账一行，带记账后余额，可直接还原任意时点余额。 */
@TableName("bank_txn")
@Getter
@Setter
@NoArgsConstructor
public class BankTxn {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 流水号。 */
    private String txnNo;

    /** 账号。 */
    private String accountNo;

    /** 方向：CREDIT / DEBIT。 */
    private String direction;

    /** 发生额（分，正数）。 */
    private Long amountMinor;

    /** 记账后余额（分）。 */
    private Long balanceAfterMinor;

    /** 币种。 */
    private String currency;

    /** 业务类型：OPENING / ACQUIRING_SETTLE / PAYOUT / PAYOUT_RETURN / TRANSFER / FEE / DEPOSIT。 */
    private String bizType;

    /** 对方户名。 */
    private String counterpartyName;

    /** 对方账号。 */
    private String counterpartyAccount;

    /** 关联业务号。 */
    private String refNo;

    /** 摘要。 */
    private String remark;

    /** 发生时间。 */
    private LocalDateTime occurredAt;

    /** 创建时间。 */
    private LocalDateTime createdAt;
}