package com.chaibank.acquiring.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** 卡交易流水：卡上每动一笔钱都留一行，卡片详情页据此对账。 */
@TableName("bank_card_txn")
@Getter
@Setter
@NoArgsConstructor
public class BankCardTxn {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 卡流水号。 */
    private String txnNo;

    /** 卡号掩码。 */
    private String cardNoMasked;

    /** AUTH / REFUND / TOPUP / CHARGEBACK。 */
    private String bizType;

    /** DEBIT 出账 / CREDIT 入账。 */
    private String direction;

    /** 金额（分）。 */
    private Long amountMinor;

    /** 记账后卡余额。 */
    private Long balanceAfterMinor;

    /** 币种。 */
    private String currency;

    /** 关联单号。 */
    private String refNo;

    /** 备注。 */
    private String remark;

    /** 创建时间。 */
    private LocalDateTime createdAt;
}