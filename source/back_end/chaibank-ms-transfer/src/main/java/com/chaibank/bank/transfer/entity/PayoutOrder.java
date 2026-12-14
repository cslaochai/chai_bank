package com.chaibank.transfer.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** 出款指令：受理 → 处理中 → 到账 / 退汇，退汇会反向生成入账流水。 */
@TableName("payout_order")
@Getter
@Setter
@NoArgsConstructor
public class PayoutOrder {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 出款指令号（付款方生成，天然幂等键）。 */
    private String payoutNo;

    /** 付款账号。 */
    private String payerAccountNo;

    /** 出款法人：取自付款账户所属机构。 */
    private String orgNo;

    /** 收款户名。 */
    private String payeeName;

    /** 收款账号。 */
    private String payeeAccountNo;

    /** 收款开户行。 */
    private String payeeBank;

    /** 金额（分）。 */
    private Long amountMinor;

    /** 币种。 */
    private String currency;

    /** 状态：ACCEPTED / PROCESSING / SUCCESS / RETURNED。 */
    private String status;

    /** 银行回执号。 */
    private String receiptNo;

    /** 失败码。 */
    private String failCode;

    /** 失败原因。 */
    private String failReason;

    /** 受理时间。 */
    private LocalDateTime submittedAt;

    /** 终态时间。 */
    private LocalDateTime completedAt;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}